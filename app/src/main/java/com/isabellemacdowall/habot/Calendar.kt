package com.isabellemacdowall.habot

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** One event on the run sheet, from a phone calendar or an iCal feed. */
data class Event(
    val key: String,
    val title: String,
    val location: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean,
    val color: Int,
    val source: String,
    val mode: String,
    /** "d:<id>" phone calendar, "f:<id>" feed, "sky" moon and meteors */
    val calKey: String = "",
)

/** A calendar that can be shown on the run sheet, for Settings. */
data class CalSource(val id: String, val name: String, val account: String, val color: Int)

object Calendars {
    // ---------- phone calendars ----------
    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun deviceCalendars(ctx: Context): List<CalSource> {
        if (!hasPermission(ctx)) return emptyList()
        val out = mutableListOf<CalSource>()
        val proj = arrayOf(
            CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.CALENDAR_COLOR,
        )
        try {
            ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) out += CalSource(c.getLong(0).toString(), (c.getString(1) ?: "Calendar").let { if (it.contains('@')) "Personal" else it }, c.getString(2) ?: "", c.getInt(3))
            }
        } catch (e: SecurityException) { }
        return out
    }

    fun defaultModeFor(name: String) = if (name.contains("work", ignoreCase = true)) "summary" else "show"

    private fun deviceEvents(ctx: Context, s: Settings, from: Long, to: Long): List<Event> {
        if (!s.deviceCalendarsOn || !hasPermission(ctx)) return emptyList()
        val out = mutableListOf<Event>()
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, from)
        ContentUris.appendId(b, to)
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_COLOR, CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.CALENDAR_ID, CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        )
        try {
            ctx.contentResolver.query(b.build(), proj, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
                while (c.moveToNext()) {
                    val calId = c.getLong(8).toString()
                    val name = (c.getString(7) ?: "Calendar").let { if (it.contains('@')) "Personal" else it }
                    val mode = s.deviceModes[calId] ?: defaultModeFor(name)
                    if (mode == "hide") continue
                    if (c.getInt(9) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val allDay = c.getInt(5) == 1
                    var start = c.getLong(3)
                    var end = c.getLong(4)
                    if (allDay) { // stored as UTC midnights: move to local midnights
                        start = utcMidnightToLocal(start); end = utcMidnightToLocal(end)
                    }
                    out += Event("d${c.getLong(0)}_${c.getLong(3)}", c.getString(1) ?: "Busy", c.getString(2) ?: "", start, end, allDay, c.getInt(6), name, mode, "d:$calId")
                }
            }
        } catch (e: SecurityException) { }
        return out
    }

    private fun utcMidnightToLocal(ms: Long): Long =
        Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    // ---------- iCal feeds ----------
    private fun feedFile(ctx: Context, id: String) = File(File(ctx.filesDir, "feeds").apply { mkdirs() }, "$id.ics")

    private val parsed = mutableMapOf<String, Pair<Long, List<Ics.VEvent>>>()

    /** Downloads every switched-on feed. Returns how many worked. Call off the main thread. */
    fun refreshFeeds(ctx: Context): Int {
        var ok = 0
        for (f in Store.feeds(ctx)) {
            if (!f.enabled) continue
            try {
                val url = URL(f.url.trim().replaceFirst(Regex("^webcal://", RegexOption.IGNORE_CASE), "https://"))
                val con = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000; readTimeout = 30000
                    setRequestProperty("User-Agent", "CelestialPlanner/1.0 (Android)")
                    instanceFollowRedirects = true
                }
                val code = con.responseCode
                if (code !in 200..299) throw Exception("HTTP $code")
                val text = con.inputStream.bufferedReader().use { it.readText() }
                if (!text.contains("BEGIN:VCALENDAR")) throw Exception("not an iCal file")
                feedFile(ctx, f.id).writeText(text)
                synchronized(parsed) { parsed.remove(f.id) }
                Store.setFeedStatus(ctx, f.id, "Synced " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMM, h:mm a")))
                ok++
            } catch (e: Exception) {
                Store.setFeedStatus(ctx, f.id, "Couldn't sync: " + (e.message ?: e.javaClass.simpleName).take(80))
            }
        }
        return ok
    }

    fun deleteFeedCache(ctx: Context, id: String) {
        feedFile(ctx, id).delete(); synchronized(parsed) { parsed.remove(id) }
    }

    private fun feedEvents(ctx: Context, from: Long, to: Long): List<Event> {
        val out = mutableListOf<Event>()
        for (f in Store.feeds(ctx)) {
            if (!f.enabled || f.mode == "hide") continue
            val file = feedFile(ctx, f.id)
            if (!file.exists()) continue
            val events = synchronized(parsed) {
                val cached = parsed[f.id]
                if (cached != null && cached.first == file.lastModified()) cached.second
                else Ics.parse(file.readText()).also { parsed[f.id] = file.lastModified() to it }
            }
            for ((ev, s, e) in Ics.occurrences(events, from, to)) {
                out += Event("f${f.id}_${ev.uid}_$s", ev.summary.ifBlank { "Busy" }, ev.location, s, e, ev.allDay, f.color, f.name, f.mode, "f:${f.id}")
            }
        }
        return out
    }

    /** The moon's principal phases and meteor shower peaks on this day, as all-day events. */
    private fun skyEvents(date: LocalDate, from: Long, to: Long): List<Event> {
        val gold = 0xFFE8C77A.toInt()
        val out = Sky.phases(from, to).map { p ->
            Event("sky_${p.kind}_${p.ms}", (if (Sky.isSupermoon(p)) "Supermoon" else p.name) + " · " + Widgets.time(p.ms), "", from, to, true, gold, "Sky", "show", "sky")
        }.toMutableList()
        val retroToday = Sky.mercuryRetro(date)
        if (retroToday != Sky.mercuryRetro(date.minusDays(1)))
            out += Event("sky_merc_$date", if (retroToday) "Mercury retrograde begins" else "Mercury retrograde ends", "", from, to, true, gold, "Sky", "show", "sky")
        return out + Sky.showersOn(date).map { n -> Event("sky_$n", "$n (peak night)", "", from, to, true, gold, "Sky", "show", "sky") }
    }

    /** Blocked-date periods that hide something on this day. */
    fun blackoutsOn(ctx: Context, date: LocalDate) = Store.blackouts(ctx).filter { it.covers(date) }

    /** Every event that touches this day, merged and sorted: all-day first, then by start. */
    fun eventsFor(ctx: Context, date: LocalDate): List<Event> {
        val zone = ZoneId.systemDefault()
        val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val s = Store.settings(ctx)
        val blocked = blackoutsOn(ctx, date)
        val all = (deviceEvents(ctx, s, from, to) + feedEvents(ctx, from, to)).filter { e -> blocked.none { it.hides(e.calKey) } } +
            (if (s.skyOnRunSheet) skyEvents(date, from, to) else emptyList())
        return all.filter { it.end > from && it.start < to || (it.start == it.end && it.start in from until to) }
            .distinctBy { it.key }
            .sortedWith(compareBy<Event>({ !it.allDay }, { it.start }))
    }
}

/** A small iCal reader: VEVENTs with time zones, all-day dates, RRULE, EXDATE and moved occurrences. */
object Ics {
    data class VEvent(
        val uid: String,
        val summary: String,
        val location: String,
        val allDay: Boolean,
        val zone: ZoneId,
        val startLocal: LocalDateTime,
        val duration: Duration,
        val rrule: Map<String, String>?,
        val exdates: Set<Long>,
        val recurrenceId: Long?,
        val cancelled: Boolean,
    )

    private val WINDOWS_ZONES = mapOf(
        "AUS Eastern Standard Time" to "Australia/Sydney", "E. Australia Standard Time" to "Australia/Brisbane",
        "Cen. Australia Standard Time" to "Australia/Adelaide", "AUS Central Standard Time" to "Australia/Darwin",
        "W. Australia Standard Time" to "Australia/Perth", "Tasmania Standard Time" to "Australia/Hobart",
        "New Zealand Standard Time" to "Pacific/Auckland", "Korea Standard Time" to "Asia/Seoul",
        "Tokyo Standard Time" to "Asia/Tokyo", "Singapore Standard Time" to "Asia/Singapore",
        "GMT Standard Time" to "Europe/London", "Pacific Standard Time" to "America/Los_Angeles",
        "Eastern Standard Time" to "America/New_York", "UTC" to "UTC", "Coordinated Universal Time" to "UTC",
    )

    private fun zoneOf(tzid: String?): ZoneId {
        if (tzid.isNullOrBlank()) return ZoneId.systemDefault()
        val t = tzid.trim('"')
        return runCatching { ZoneId.of(t) }.getOrNull()
            ?: WINDOWS_ZONES[t]?.let { ZoneId.of(it) }
            ?: ZoneId.systemDefault()
    }

    private class Prop(val name: String, val params: Map<String, String>, val value: String)

    private fun prop(line: String): Prop? {
        var inQ = false
        var colon = -1
        for (i in line.indices) {
            val ch = line[i]
            if (ch == '"') inQ = !inQ
            if (ch == ':' && !inQ) { colon = i; break }
        }
        if (colon < 0) return null
        val head = line.substring(0, colon).split(';')
        val params = head.drop(1).mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1] } }.toMap()
        return Prop(head[0].uppercase(), params, line.substring(colon + 1))
    }

    private fun unescape(s: String) = s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    /** Parses a date or date-time value into (local date-time, zone, isDate). */
    private fun parseWhen(p: Prop): Triple<LocalDateTime, ZoneId, Boolean>? {
        val v = p.value.trim()
        return try {
            if (p.params["VALUE"] == "DATE" || v.length == 8) {
                Triple(LocalDate.parse(v.take(8), DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay(), ZoneId.systemDefault(), true)
            } else {
                val ldt = LocalDateTime.parse(v.take(15), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"))
                if (v.endsWith("Z")) Triple(ldt, ZoneOffset.UTC, false) else Triple(ldt, zoneOf(p.params["TZID"]), false)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun parseDuration(v: String): Duration? = try {
        val w = Regex("^([+-]?)P(\\d+)W$").find(v.trim())
        if (w != null) Duration.ofDays(7L * w.groupValues[2].toLong()) else Duration.parse(v.trim())
    } catch (e: Exception) {
        null
    }

    fun parse(text: String): List<VEvent> {
        // unfold lines
        val lines = mutableListOf<String>()
        for (raw in text.split("\r\n", "\n")) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && lines.isNotEmpty()) lines[lines.size - 1] = lines.last() + raw.substring(1)
            else lines += raw
        }
        val out = mutableListOf<VEvent>()
        var cur: MutableList<Prop>? = null
        var depth = 0
        for (l in lines) {
            when {
                l == "BEGIN:VEVENT" -> { cur = mutableListOf(); depth = 0 }
                l.startsWith("BEGIN:") && cur != null -> depth++   // VALARM etc.
                l.startsWith("END:") && cur != null && depth > 0 -> depth--
                l == "END:VEVENT" -> { cur?.let { build(it)?.let { e -> out += e } }; cur = null }
                cur != null && depth == 0 -> { val c = cur; prop(l)?.let { c.add(it) } }
            }
        }
        return out
    }

    private fun build(props: List<Prop>): VEvent? {
        val get = { n: String -> props.firstOrNull { it.name == n } }
        val dtstart = get("DTSTART")?.let { parseWhen(it) } ?: return null
        val (startLocal, zone, isDate) = dtstart
        val dur = get("DTEND")?.let { parseWhen(it) }?.let { (e, ez, _) ->
            Duration.between(startLocal.atZone(zone), e.atZone(ez)).let { if (it.isNegative) Duration.ZERO else it }
        } ?: get("DURATION")?.let { parseDuration(it.value) }
        ?: if (isDate) Duration.ofDays(1) else Duration.ZERO
        val rrule = get("RRULE")?.value?.split(';')?.mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1] } }?.toMap()
        val ex = mutableSetOf<Long>()
        props.filter { it.name == "EXDATE" }.forEach { p ->
            p.value.split(',').forEach { v ->
                parseWhen(Prop("EXDATE", p.params, v))?.let { (l, z, _) -> ex += l.atZone(z).toInstant().toEpochMilli() }
            }
        }
        val rid = get("RECURRENCE-ID")?.let { parseWhen(it) }?.let { (l, z, _) -> l.atZone(z).toInstant().toEpochMilli() }
        return VEvent(
            uid = get("UID")?.value ?: (startLocal.toString() + (get("SUMMARY")?.value ?: "")),
            summary = unescape(get("SUMMARY")?.value ?: ""),
            location = unescape(get("LOCATION")?.value ?: ""),
            allDay = isDate,
            zone = zone,
            startLocal = startLocal,
            duration = dur,
            rrule = rrule,
            exdates = ex,
            recurrenceId = rid,
            cancelled = get("STATUS")?.value.equals("CANCELLED", ignoreCase = true),
        )
    }

    private fun startMs(e: VEvent, local: LocalDateTime): Long =
        if (e.allDay) local.toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        else local.atZone(e.zone).toInstant().toEpochMilli()

    private val DAYS = mapOf("MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY, "TH" to DayOfWeek.THURSDAY, "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY, "SU" to DayOfWeek.SUNDAY)

    /** Every occurrence (event, start ms, end ms) that overlaps [from, to). */
    fun occurrences(events: List<VEvent>, from: Long, to: Long): List<Triple<VEvent, Long, Long>> {
        val out = mutableListOf<Triple<VEvent, Long, Long>>()
        val moved = events.filter { it.recurrenceId != null }.groupBy { it.uid }
        for (e in events) {
            if (e.recurrenceId != null) {
                if (!e.cancelled) add(out, e, startMs(e, e.startLocal), from, to)
                continue
            }
            if (e.cancelled) continue
            val skip = e.exdates + (moved[e.uid]?.mapNotNull { it.recurrenceId } ?: emptyList())
            if (e.rrule == null) { add(out, e, startMs(e, e.startLocal), from, to); continue }
            expand(e, to) { local ->
                val s = startMs(e, local)
                if (s !in skip) add(out, e, s, from, to)
                s
            }
        }
        return out
    }

    private fun add(out: MutableList<Triple<VEvent, Long, Long>>, e: VEvent, s: Long, from: Long, to: Long) {
        val end = s + e.duration.toMillis()
        if ((end > from && s < to) || (end == s && s in from until to)) out += Triple(e, s, end)
    }

    /** Walks the RRULE in the event's own zone; [emit] returns the start in ms. Stops at UNTIL, COUNT or past [to]. */
    private fun expand(e: VEvent, to: Long, emit: (LocalDateTime) -> Long) {
        val r = e.rrule ?: return
        val freq = r["FREQ"] ?: return
        val interval = (r["INTERVAL"]?.toIntOrNull() ?: 1).coerceAtLeast(1)
        val count = r["COUNT"]?.toIntOrNull()
        val until = r["UNTIL"]?.let { u ->
            parseWhen(Prop("UNTIL", if (u.endsWith("Z")) emptyMap() else mapOf("TZID" to e.zone.id), u))?.let { (l, z, d) ->
                if (d) l.toLocalDate().plusDays(1).atStartOfDay(z).toInstant().toEpochMilli() - 1 else l.atZone(z).toInstant().toEpochMilli()
            }
        }
        val byDay = r["BYDAY"]?.split(',')?.mapNotNull { t ->
            val m = Regex("^([+-]?\\d+)?([A-Z]{2})$").find(t.trim().uppercase()) ?: return@mapNotNull null
            (m.groupValues[1].toIntOrNull()) to (DAYS[m.groupValues[2]] ?: return@mapNotNull null)
        }
        val byMonthDay = r["BYMONTHDAY"]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }
        val time = e.startLocal.toLocalTime()
        val first = e.startLocal
        var n = 0
        var guard = 0

        fun take(local: LocalDateTime): Boolean { // false = stop
            if (local.isBefore(first)) return true
            val ms = emit(local)
            n++
            if (count != null && n >= count) return false
            if (until != null && ms > until) return false
            return ms < to
        }
        fun okUntil(local: LocalDateTime): Boolean {
            if (until == null) return true
            val ms = if (e.allDay) local.toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() else local.atZone(e.zone).toInstant().toEpochMilli()
            return ms <= until
        }

        when (freq) {
            "DAILY" -> {
                var d = first
                while (guard++ < 40000 && okUntil(d)) { if (!take(d)) return; d = d.plusDays(interval.toLong()) }
            }
            "WEEKLY" -> {
                val days = byDay?.map { it.second }?.sortedBy { it.value } ?: listOf(first.dayOfWeek)
                var weekStart = first.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                while (guard++ < 20000) {
                    for (dw in days) {
                        val local = LocalDateTime.of(weekStart.with(TemporalAdjusters.nextOrSame(dw)), time)
                        if (!okUntil(local)) return
                        if (!take(local)) return
                    }
                    weekStart = weekStart.plusWeeks(interval.toLong())
                }
            }
            "MONTHLY" -> {
                var month = first.toLocalDate().withDayOfMonth(1)
                while (guard++ < 5000) {
                    val dates = when {
                        byMonthDay != null -> byMonthDay.mapNotNull { md ->
                            val len = month.lengthOfMonth()
                            val dd = if (md < 0) len + md + 1 else md
                            if (dd in 1..len) month.withDayOfMonth(dd) else null
                        }
                        byDay != null -> byDay.mapNotNull { (ord, dw) ->
                            when {
                                ord == null -> null
                                ord > 0 -> month.with(TemporalAdjusters.dayOfWeekInMonth(ord, dw)).takeIf { it.month == month.month }
                                else -> month.with(TemporalAdjusters.lastInMonth(dw)).minusWeeks((-ord - 1).toLong()).takeIf { it.month == month.month }
                            }
                        }
                        else -> listOfNotNull(first.dayOfMonth.takeIf { it <= month.lengthOfMonth() }?.let { month.withDayOfMonth(it) })
                    }.sorted()
                    for (d in dates) {
                        val local = LocalDateTime.of(d, time)
                        if (!okUntil(local)) return
                        if (!take(local)) return
                    }
                    month = month.plusMonths(interval.toLong())
                }
            }
            "YEARLY" -> {
                var y = first
                while (guard++ < 300 && okUntil(y)) { if (!take(y)) return; y = y.plusYears(interval.toLong()) }
            }
        }
    }

    @Suppress("unused")
    private fun atTime(d: LocalDate, t: LocalTime) = LocalDateTime.of(d, t)
}
