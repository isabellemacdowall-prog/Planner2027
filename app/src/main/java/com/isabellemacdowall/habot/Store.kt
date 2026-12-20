package com.isabellemacdowall.habot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** One custom habit the person adds in Settings. type: "count" (goal + step) or "check". */
data class Habit(val id: String, val name: String, val type: String, val goal: Int = 1, val step: Int = 1, val unit: String = "")

data class Reminder(
    val id: Int,
    val label: String,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true,
    val onlyIfNotLogged: Boolean = true,
    val message: String,
)

/** A calendar feed from a secret iCal address. mode: "show", "summary" or "hide". */
data class Feed(
    val id: String,
    val name: String,
    val url: String,
    val color: Int,
    val mode: String = "show",
    val enabled: Boolean = true,
)

data class DayLog(
    val water: Int = 0,
    val walk: Int = 0,
    val workout: Boolean = false,
    val mood: Int = -1,
    val custom: Map<String, Int> = emptyMap(),
)

data class Settings(
    val name: String = "Isabelle",
    val waterGoal: Int = 2000,
    val waterStep: Int = 500,
    val walkGoal: Int = 30,
    val walkStep: Int = 10,
    val workoutOn: Boolean = true,
    val moodOn: Boolean = true,
    val habits: List<Habit> = emptyList(),
    val habotHabits: Boolean = true,
    val habotRunSheet: Boolean = true,
    val habotInNotifications: Boolean = true,
    /** 0 gentle, 1 normal, 2 full Duolingo */
    val pushiness: Int = 1,
    val skipGarbled: Boolean = true,
    /** "split" (neon by day, space at night), "neon", "space", "random" */
    val world: String = "split",
    /** "system", "light", "dark" */
    val appearance: String = "system",
    val holidays: Set<String> = setOf("christmas", "nye", "valentine", "easter", "lunar", "stpatrick", "halloween", "birthday", "summer"),
    /** "MM-dd" or "" */
    val birthday: String = "",
    val deviceCalendarsOn: Boolean = true,
    /** device calendar id -> "show" | "summary" | "hide" */
    val deviceModes: Map<String, String> = emptyMap(),
)

val MOODS = listOf("Low", "Meh", "Okay", "Good", "Great")

val DEFAULT_REMINDERS = listOf(
    Reminder(1, "Morning water", 8, 30, true, false, "Morning! Start the day with a glass of water."),
    Reminder(2, "Midday nudge", 12, 0, true, true, "Nothing logged yet today. Quick check-in?"),
    Reminder(3, "Keep your streak", 17, 0, true, true, "Keep your streak going: log today."),
    Reminder(4, "Last call", 21, 0, true, true, "Last call! Log today before midnight."),
)

/** Everything the app keeps, in one private SharedPreferences file. Feed addresses never leave the phone. */
object Store {
    private const val FILE = "habot"
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---------- day logs ----------
    fun day(ctx: Context, date: LocalDate = LocalDate.now()): DayLog {
        val s = prefs(ctx).getString("day_$date", null) ?: return DayLog()
        return try {
            val o = JSONObject(s)
            val custom = mutableMapOf<String, Int>()
            o.optJSONObject("custom")?.let { c -> c.keys().forEach { k -> custom[k] = c.optInt(k) } }
            DayLog(o.optInt("water"), o.optInt("walk"), o.optBoolean("workout"), o.optInt("mood", -1), custom)
        } catch (e: Exception) {
            DayLog()
        }
    }

    fun saveDay(ctx: Context, date: LocalDate, d: DayLog) {
        val o = JSONObject()
            .put("water", d.water).put("walk", d.walk).put("workout", d.workout).put("mood", d.mood)
            .put("custom", JSONObject(d.custom as Map<*, *>))
        prefs(ctx).edit().putString("day_$date", o.toString()).apply()
    }

    fun update(ctx: Context, date: LocalDate = LocalDate.now(), f: (DayLog) -> DayLog) {
        saveDay(ctx, date, f(day(ctx, date)))
    }

    fun logged(ctx: Context, date: LocalDate = LocalDate.now()): Boolean = isLogged(day(ctx, date))

    fun isLogged(d: DayLog) = d.water > 0 || d.walk > 0 || d.workout || d.mood >= 0 || d.custom.values.any { it > 0 }

    fun allDone(s: Settings, d: DayLog): Boolean =
        d.water >= s.waterGoal && d.walk >= s.walkGoal &&
            (!s.workoutOn || d.workout) && (!s.moodOn || d.mood >= 0) &&
            s.habits.all { h -> (d.custom[h.id] ?: 0) >= (if (h.type == "check") 1 else h.goal) }

    /** Days in a row with something logged. Today counts once logged; an empty today does not break it yet. */
    fun streak(ctx: Context, today: LocalDate = LocalDate.now()): Int {
        var d = if (logged(ctx, today)) today else today.minusDays(1)
        var n = 0
        while (n < 3660 && logged(ctx, d)) { n++; d = d.minusDays(1) }
        return n
    }

    /** True when yesterday broke a streak of 2+ days and nothing is logged yet today. */
    fun streakJustLost(ctx: Context, today: LocalDate = LocalDate.now()): Boolean =
        !logged(ctx, today) && !logged(ctx, today.minusDays(1)) &&
            logged(ctx, today.minusDays(2)) && logged(ctx, today.minusDays(3))

    // ---------- settings ----------
    fun settings(ctx: Context): Settings {
        val s = prefs(ctx).getString("settings", null) ?: return Settings()
        return try {
            val o = JSONObject(s)
            val d = Settings()
            val habits = mutableListOf<Habit>()
            o.optJSONArray("habits")?.let { a ->
                for (i in 0 until a.length()) {
                    val h = a.getJSONObject(i)
                    habits += Habit(h.getString("id"), h.getString("name"), h.optString("type", "check"), h.optInt("goal", 1), h.optInt("step", 1), h.optString("unit"))
                }
            }
            val modes = mutableMapOf<String, String>()
            o.optJSONObject("deviceModes")?.let { m -> m.keys().forEach { k -> modes[k] = m.getString(k) } }
            val hol = mutableSetOf<String>()
            o.optJSONArray("holidays")?.let { a -> for (i in 0 until a.length()) hol += a.getString(i) }
            Settings(
                name = o.optString("name", d.name),
                waterGoal = o.optInt("waterGoal", d.waterGoal),
                waterStep = o.optInt("waterStep", d.waterStep),
                walkGoal = o.optInt("walkGoal", d.walkGoal),
                walkStep = o.optInt("walkStep", d.walkStep),
                workoutOn = o.optBoolean("workoutOn", d.workoutOn),
                moodOn = o.optBoolean("moodOn", d.moodOn),
                habits = habits,
                habotHabits = o.optBoolean("habotHabits", d.habotHabits),
                habotRunSheet = o.optBoolean("habotRunSheet", d.habotRunSheet),
                habotInNotifications = o.optBoolean("habotInNotifications", d.habotInNotifications),
                pushiness = o.optInt("pushiness", d.pushiness),
                skipGarbled = o.optBoolean("skipGarbled", d.skipGarbled),
                world = o.optString("world", d.world),
                appearance = o.optString("appearance", d.appearance),
                holidays = if (o.has("holidays")) hol else d.holidays,
                birthday = o.optString("birthday", d.birthday),
                deviceCalendarsOn = o.optBoolean("deviceCalendarsOn", d.deviceCalendarsOn),
                deviceModes = modes,
            )
        } catch (e: Exception) {
            Settings()
        }
    }

    fun saveSettings(ctx: Context, s: Settings) {
        val habits = JSONArray()
        s.habits.forEach { h ->
            habits.put(JSONObject().put("id", h.id).put("name", h.name).put("type", h.type).put("goal", h.goal).put("step", h.step).put("unit", h.unit))
        }
        val o = JSONObject()
            .put("name", s.name).put("waterGoal", s.waterGoal).put("waterStep", s.waterStep)
            .put("walkGoal", s.walkGoal).put("walkStep", s.walkStep)
            .put("workoutOn", s.workoutOn).put("moodOn", s.moodOn).put("habits", habits)
            .put("habotHabits", s.habotHabits).put("habotRunSheet", s.habotRunSheet)
            .put("habotInNotifications", s.habotInNotifications)
            .put("pushiness", s.pushiness).put("skipGarbled", s.skipGarbled)
            .put("world", s.world).put("appearance", s.appearance)
            .put("holidays", JSONArray(s.holidays.toList())).put("birthday", s.birthday)
            .put("deviceCalendarsOn", s.deviceCalendarsOn).put("deviceModes", JSONObject(s.deviceModes as Map<*, *>))
        prefs(ctx).edit().putString("settings", o.toString()).apply()
    }

    // ---------- reminders ----------
    fun reminders(ctx: Context): List<Reminder> {
        val s = prefs(ctx).getString("reminders", null) ?: return DEFAULT_REMINDERS
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { i ->
                val r = a.getJSONObject(i)
                Reminder(r.getInt("id"), r.getString("label"), r.getInt("hour"), r.getInt("minute"), r.optBoolean("enabled", true), r.optBoolean("onlyIfNotLogged", true), r.optString("message"))
            }
        } catch (e: Exception) {
            DEFAULT_REMINDERS
        }
    }

    fun saveReminders(ctx: Context, list: List<Reminder>) {
        val a = JSONArray()
        list.forEach { r ->
            a.put(JSONObject().put("id", r.id).put("label", r.label).put("hour", r.hour).put("minute", r.minute).put("enabled", r.enabled).put("onlyIfNotLogged", r.onlyIfNotLogged).put("message", r.message))
        }
        prefs(ctx).edit().putString("reminders", a.toString()).apply()
    }

    // ---------- feeds ----------
    fun feeds(ctx: Context): List<Feed> {
        val s = prefs(ctx).getString("feeds", null) ?: return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { i ->
                val f = a.getJSONObject(i)
                Feed(f.getString("id"), f.getString("name"), f.getString("url"), f.getInt("color"), f.optString("mode", "show"), f.optBoolean("enabled", true))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveFeeds(ctx: Context, list: List<Feed>) {
        val a = JSONArray()
        list.forEach { f ->
            a.put(JSONObject().put("id", f.id).put("name", f.name).put("url", f.url).put("color", f.color).put("mode", f.mode).put("enabled", f.enabled))
        }
        prefs(ctx).edit().putString("feeds", a.toString()).apply()
    }

    fun feedStatus(ctx: Context, id: String): String = prefs(ctx).getString("feedstatus_$id", "Not synced yet") ?: ""
    fun setFeedStatus(ctx: Context, id: String, status: String) = prefs(ctx).edit().putString("feedstatus_$id", status).apply()

    // ---------- export / import (feed addresses are left out on purpose) ----------
    fun export(ctx: Context): String {
        val days = JSONObject()
        prefs(ctx).all.forEach { (k, v) -> if (k.startsWith("day_") && v is String) days.put(k.removePrefix("day_"), JSONObject(v)) }
        return JSONObject()
            .put("app", "Habot Planner").put("version", 1)
            .put("days", days)
            .put("settings", JSONObject(prefs(ctx).getString("settings", "{}") ?: "{}"))
            .put("reminders", JSONArray(prefs(ctx).getString("reminders", "[]") ?: "[]"))
            .toString(2)
    }

    /** Returns the number of days imported. */
    fun import(ctx: Context, text: String): Int {
        val o = JSONObject(text)
        val e = prefs(ctx).edit()
        var n = 0
        o.optJSONObject("days")?.let { d -> d.keys().forEach { k -> e.putString("day_$k", d.getJSONObject(k).toString()); n++ } }
        o.optJSONObject("settings")?.let { if (it.length() > 0) e.putString("settings", it.toString()) }
        o.optJSONArray("reminders")?.let { if (it.length() > 0) e.putString("reminders", it.toString()) }
        e.apply()
        return n
    }

    fun resetDay(ctx: Context, date: LocalDate = LocalDate.now()) = prefs(ctx).edit().remove("day_$date").apply()

    fun clearAll(ctx: Context) = prefs(ctx).edit().clear().apply()

    // run sheet widget day: an offset from today that falls back to today after 3 hours untouched
    fun sheetOffset(ctx: Context): Int {
        val p = prefs(ctx)
        if (System.currentTimeMillis() - p.getLong("sheet_offset_at", 0) > 3 * 3600_000L) return 0
        return p.getInt("sheet_offset", 0)
    }

    fun setSheetOffset(ctx: Context, offset: Int) =
        prefs(ctx).edit().putInt("sheet_offset", offset.coerceIn(-30, 60)).putLong("sheet_offset_at", System.currentTimeMillis()).apply()

    // small flags
    fun flag(ctx: Context, key: String) = prefs(ctx).getBoolean("flag_$key", false)
    fun setFlag(ctx: Context, key: String, v: Boolean = true) = prefs(ctx).edit().putBoolean("flag_$key", v).apply()
}
