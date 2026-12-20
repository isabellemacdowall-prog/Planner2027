package com.isabellemacdowall.habot

import java.time.LocalDateTime

/** How the day's check-in is going, which sets the widget's tone and the nudge wording. */
enum class Mood { CELEBRATE, WORKOUT, ACTIVE, MORNING, MIDDAY, AFTERNOON, EVENING, LAST_CALL, LOST }

object Nudges {
    fun mood(ctx: android.content.Context, now: LocalDateTime = LocalDateTime.now()): Mood {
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
        // Gentle never goes past the midday nudge.
        return if (s.pushiness == 0 && m.ordinal > Mood.MIDDAY.ordinal) Mood.MIDDAY else m
    }

    /** True when the widget should switch to its warmer "you haven't logged" colours. */
    fun urgent(ctx: android.content.Context, m: Mood = mood(ctx)) =
        m in setOf(Mood.EVENING, Mood.LAST_CALL, Mood.LOST) && Store.settings(ctx).pushiness > 0

    fun line(ctx: android.content.Context, m: Mood = mood(ctx)): String {
        val s = Store.settings(ctx)
        val streak = Store.streak(ctx)
        val full = s.pushiness == 2
        return when (m) {
            Mood.CELEBRATE -> if (streak >= 7 && streak % 7 == 0) "$streak days in a row. Written in the stars." else "Everything done today ✦"
            Mood.WORKOUT -> "Workout done. Shining."
            Mood.ACTIVE -> "Nice start. Keep going."
            Mood.MORNING -> "Good morning. Start with a glass of water."
            Mood.MIDDAY -> "Nothing logged yet today."
            Mood.AFTERNOON -> if (full) "The afternoon is slipping away…" else "Still time to check in."
            Mood.EVENING -> if (streak > 0) "Keep your $streak-day streak alight." else "Time to log today."
            Mood.LAST_CALL -> if (full) "Last call before midnight. Don't let it burn out." else "Last call for today."
            Mood.LOST -> if (full) "Streak reset. New moon, new start." else "Streak reset. Start a new one today."
        }
    }
}
