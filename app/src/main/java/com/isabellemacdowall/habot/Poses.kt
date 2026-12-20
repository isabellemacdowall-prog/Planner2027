package com.isabellemacdowall.habot

import android.content.Context
import android.content.res.Configuration
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.MonthDay
import java.time.temporal.TemporalAdjusters

/** How Habot feels about your habits right now. */
enum class Mood { CELEBRATE, WORKOUT, ACTIVE, MORNING, MIDDAY, AFTERNOON, EVENING, LAST_CALL, LOST }

/** How Habot feels about your calendar day. */
enum class DayMood { PACKED, IN_EVENT, SOON, FREE, EMPTY, DONE, TOMORROW }

/**
 * Habot's poses. Drawables are named habot_<world>_rRR_cCC, where world is
 * n (neon sunset), s (space camp) or h (holidays), and rRR/cCC is the pose's
 * place in its 10 x 10 sheet.
 */
object Poses {
    private val GARBLED = setOf("n_6_8", "n_10_1", "n_10_2", "n_10_10", "s_10_2")
    private val NEVER = setOf("s_1_9", "s_1_10", "h_9_10")

    private fun row(w: String, r: Int) = (1..10).map { Triple(w, r, it) }
    private fun rows(w: String, vararg r: Int) = r.flatMap { row(w, it) }
    private fun cells(w: String, vararg rc: Pair<Int, Int>) = rc.map { Triple(w, it.first, it.second) }

    private val HABIT_ROWS = mapOf(
        Mood.CELEBRATE to intArrayOf(1, 2), Mood.WORKOUT to intArrayOf(3), Mood.ACTIVE to intArrayOf(4),
        Mood.MORNING to intArrayOf(5), Mood.MIDDAY to intArrayOf(6), Mood.AFTERNOON to intArrayOf(7),
        Mood.EVENING to intArrayOf(8), Mood.LAST_CALL to intArrayOf(9), Mood.LOST to intArrayOf(10),
    )

    private val DAY_NEON = mapOf(
        DayMood.PACKED to cells("n", 4 to 6, 4 to 10, 5 to 6, 5 to 7),
        DayMood.IN_EVENT to cells("n", 5 to 2, 5 to 3, 5 to 4, 6 to 4),
        DayMood.SOON to cells("n", 4 to 9, 4 to 10),
        DayMood.FREE to cells("n", 2 to 2, 2 to 3, 2 to 5, 2 to 6, 2 to 10),
        DayMood.EMPTY to cells("n", 2 to 1, 2 to 4, 2 to 7, 2 to 9),
        DayMood.DONE to cells("n", 1 to 3, 1 to 4, 1 to 5),
        DayMood.TOMORROW to cells("n", 5 to 4),
    )
    private val DAY_SPACE = mapOf(
        DayMood.PACKED to cells("s", 5 to 2, 5 to 7, 5 to 8, 3 to 3),
        DayMood.IN_EVENT to cells("s", 5 to 3, 5 to 4, 6 to 4),
        DayMood.SOON to cells("s", 5 to 2, 5 to 7),
        DayMood.FREE to cells("s", 2 to 1, 2 to 2, 2 to 4, 3 to 10),
        DayMood.EMPTY to cells("s", 1 to 2, 1 to 3, 1 to 4),
        DayMood.DONE to cells("s", 2 to 3, 2 to 10),
        DayMood.TOMORROW to cells("s", 5 to 4),
    )

    // ---------- holidays (Australian dates) ----------
    val HOLIDAYS = listOf(
        "christmas" to "Christmas (1–26 Dec)",
        "nye" to "New Year (31 Dec – 1 Jan)",
        "summer" to "Summer (Jan – Feb)",
        "valentine" to "Valentine's Day",
        "lunar" to "Lunar New Year",
        "stpatrick" to "St Patrick's Day",
        "easter" to "Easter (Good Friday – Monday)",
        "halloween" to "Halloween",
        "thanksgiving" to "Thanksgiving (US)",
        "birthday" to "Your birthday",
    )

    private val LUNAR = setOf(LocalDate.of(2027, 2, 6), LocalDate.of(2028, 1, 26), LocalDate.of(2029, 2, 13), LocalDate.of(2030, 2, 3))

    private fun easterSunday(y: Int): LocalDate {
        val a = y % 19; val b = y / 100; val c = y % 100; val d = b / 4; val e = b % 4
        val f = (b + 8) / 25; val g = (b - f + 1) / 3; val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4; val l = (32 + 2 * e + 2 * i - h - k) % 7; val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31; val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(y, month, day)
    }

    /** The holiday on this date, if it is switched on, most specific first. */
    fun holiday(s: Settings, date: LocalDate): String? {
        val on = s.holidays
        val md = MonthDay.from(date)
        if ("birthday" in on && s.birthday.length == 5 && runCatching { MonthDay.parse("--" + s.birthday) }.getOrNull() == md) return "birthday"
        if ("nye" in on && (md == MonthDay.of(12, 31) || md == MonthDay.of(1, 1))) return "nye"
        if ("valentine" in on && md == MonthDay.of(2, 14)) return "valentine"
        if ("lunar" in on && date in LUNAR) return "lunar"
        if ("stpatrick" in on && md == MonthDay.of(3, 17)) return "stpatrick"
        if ("halloween" in on && md == MonthDay.of(10, 31)) return "halloween"
        if ("easter" in on) {
            val e = easterSunday(date.year)
            if (!date.isBefore(e.minusDays(2)) && !date.isAfter(e.plusDays(1))) return "easter"
        }
        if ("thanksgiving" in on && date.monthValue == 11 &&
            date == date.withDayOfMonth(1).with(TemporalAdjusters.dayOfWeekInMonth(4, DayOfWeek.THURSDAY))) return "thanksgiving"
        if ("christmas" in on && date.monthValue == 12 && date.dayOfMonth <= 26) return "christmas"
        if ("summer" in on && ((date.monthValue == 12 && date.dayOfMonth in 27..30) || date.monthValue == 1 || date.monthValue == 2)) return "summer"
        return null
    }

    private fun holidayCells(h: String): List<Triple<String, Int, Int>> = when (h) {
        "christmas" -> rows("h", 1, 2)
        "nye" -> rows("h", 3)
        "valentine" -> rows("h", 4)
        "easter" -> rows("h", 5)
        "birthday" -> rows("h", 6)
        "halloween" -> rows("h", 7)
        "thanksgiving" -> rows("h", 8)
        "summer" -> rows("h", 9)
        "lunar" -> cells("h", 10 to 2, 10 to 3)
        "stpatrick" -> cells("h", 10 to 5)
        else -> emptyList()
    }

    // ---------- choosing ----------
    fun isNight(ctx: Context): Boolean {
        val s = Store.settings(ctx)
        return when (s.appearance) {
            "dark" -> true
            "light" -> false
            else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun world(ctx: Context, s: Settings, date: LocalDate): String = when (s.world) {
        "neon" -> "n"
        "space" -> "s"
        "random" -> if (date.toEpochDay() % 2L == 0L) "n" else "s"
        else -> if (isNight(ctx)) "s" else "n"
    }

    private fun usable(s: Settings, t: Triple<String, Int, Int>): Boolean {
        val k = "${t.first}_${t.second}_${t.third}"
        return k !in NEVER && !(s.skipGarbled && k in GARBLED)
    }

    private fun resOf(ctx: Context, t: Triple<String, Int, Int>): Int =
        ctx.resources.getIdentifier("habot_%s_r%02d_c%02d".format(t.first, t.second, t.third), "drawable", ctx.packageName)

    private fun pick(ctx: Context, s: Settings, list: List<Triple<String, Int, Int>>, seed: Long): Int {
        val ok = list.filter { usable(s, it) }.map { resOf(ctx, it) }.filter { it != 0 }
        if (ok.isEmpty()) return R.drawable.habot_fallback
        return ok[Math.floorMod(seed, ok.size.toLong()).toInt()]
    }

    /** Habot's mood for the habits, from the clock and what is logged. */
    fun habitMood(ctx: Context, now: LocalDateTime = LocalDateTime.now()): Mood {
        val s = Store.settings(ctx)
        val today = now.toLocalDate()
        val d = Store.day(ctx, today)
        if (Store.allDone(s, d)) return Mood.CELEBRATE
        if (Store.isLogged(d)) return if (d.workout) Mood.WORKOUT else Mood.ACTIVE
        if (Store.streakJustLost(ctx, today) && s.pushiness > 0) return Mood.LOST
        val h = now.hour
        val m = when {
            h >= 21 -> Mood.LAST_CALL
            h >= 17 -> Mood.EVENING
            h >= 15 -> Mood.AFTERNOON
            h >= 12 -> Mood.MIDDAY
            else -> Mood.MORNING
        }
        // Gentle: never past the midday nudge. Normal: no jail before 9 pm. Full: everything.
        return if (s.pushiness == 0 && m.ordinal > Mood.MIDDAY.ordinal) Mood.MIDDAY else m
    }

    fun habitPose(ctx: Context, mood: Mood = habitMood(ctx), now: LocalDateTime = LocalDateTime.now()): Int {
        val s = Store.settings(ctx)
        val date = now.toLocalDate()
        val seed = date.toEpochDay() * 31 + mood.ordinal * 7 + now.hour / 3
        val calm = mood in setOf(Mood.CELEBRATE, Mood.WORKOUT, Mood.ACTIVE, Mood.MORNING)
        holiday(s, date)?.let { h -> if (calm) return pick(ctx, s, holidayCells(h), seed) }
        val w = world(ctx, s, date)
        return pick(ctx, s, rows(w, *HABIT_ROWS.getValue(mood)), seed)
    }

    fun dayPose(ctx: Context, mood: DayMood, now: LocalDateTime = LocalDateTime.now()): Int {
        val s = Store.settings(ctx)
        val date = now.toLocalDate()
        val seed = date.toEpochDay() * 17 + mood.ordinal * 5
        if (mood in setOf(DayMood.FREE, DayMood.EMPTY, DayMood.DONE)) holiday(s, date)?.let { h -> return pick(ctx, s, holidayCells(h), seed) }
        val map = if (world(ctx, s, date) == "s") DAY_SPACE else DAY_NEON
        return pick(ctx, s, map.getValue(mood), seed)
    }

    /** The words that go with Habot's habit mood. */
    fun habitLine(ctx: Context, mood: Mood): String {
        val s = Store.settings(ctx)
        val streak = Store.streak(ctx)
        val full = s.pushiness == 2
        return when (mood) {
            Mood.CELEBRATE -> if (streak >= 7 && streak % 7 == 0) "$streak days in a row. Legend." else "Everything done today!"
            Mood.WORKOUT -> "Workout done. Strong."
            Mood.ACTIVE -> "Nice start. Keep going."
            Mood.MORNING -> "Morning! Start with a glass of water."
            Mood.MIDDAY -> "Nothing logged yet today."
            Mood.AFTERNOON -> if (full) "Habot is getting worried…" else "Still time to check in."
            Mood.EVENING -> if (streak > 0) "Keep your $streak-day streak alive!" else "Time to log today."
            Mood.LAST_CALL -> if (full) "LAST CALL. Habot is not okay." else "Last call for today."
            Mood.LOST -> if (full) "Streak busted. Habot needs you back." else "Streak reset. Start a new one today."
        }
    }
}
