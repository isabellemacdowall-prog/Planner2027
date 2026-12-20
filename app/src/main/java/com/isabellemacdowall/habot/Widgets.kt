package com.isabellemacdowall.habot

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Widgets {
    fun updateAll(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx)
        val habits = m.getAppWidgetIds(ComponentName(ctx, HabitsWidget::class.java))
        if (habits.isNotEmpty()) HabitsWidget.render(ctx, m, habits)
        val sheet = m.getAppWidgetIds(ComponentName(ctx, RunSheetWidget::class.java))
        if (sheet.isNotEmpty()) {
            RunSheetWidget.render(ctx, m, sheet)
            m.notifyAppWidgetViewDataChanged(sheet, R.id.list)
        }
    }

    fun openApp(ctx: Context, code: Int = 0): PendingIntent = PendingIntent.getActivity(
        ctx, code, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun broadcast(ctx: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, ActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun litres(ml: Int): String {
        val l = Math.round(ml / 100.0) / 10.0
        return (if (l % 1.0 == 0.0) l.toInt().toString() else l.toString()) + " L"
    }

    private val TIME = DateTimeFormatter.ofPattern("h:mm a")
    fun time(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(TIME).lowercase()

    fun hours(ms: Long): String {
        val mins = ms / 60000
        val h = mins / 60; val m = mins % 60
        return if (m == 0L) "${h}h" else if (h == 0L) "${m}m" else "${h}h ${m}m"
    }
}

/** Habot and today's habits, with quick buttons. Habot gets more dramatic as the day goes on with nothing logged. */
class HabitsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) {
        render(ctx, m, ids)
        Scheduler.scheduleTick(ctx)
    }

    companion object {
        fun render(ctx: Context, m: AppWidgetManager, ids: IntArray) {
            val s = Store.settings(ctx)
            val d = Store.day(ctx)
            val mood = Poses.habitMood(ctx)
            val streak = Store.streak(ctx)
            val hot = mood in setOf(Mood.EVENING, Mood.LAST_CALL, Mood.LOST) && s.pushiness > 0
            for (id in ids) {
                val v = RemoteViews(ctx.packageName, R.layout.widget_habits)
                v.setInt(R.id.root, "setBackgroundResource", if (hot) R.drawable.widget_bg_alert else R.drawable.widget_bg)
                if (s.habotHabits) {
                    v.setViewVisibility(R.id.habot_frame, View.VISIBLE)
                    v.setImageViewResource(R.id.habot, Poses.habitPose(ctx, mood))
                } else v.setViewVisibility(R.id.habot_frame, View.GONE)
                v.setTextViewText(R.id.line, Poses.habitLine(ctx, mood))
                fun bar(key: Int, bar: Int, value: Int, max: Int, text: String) {
                    v.setProgressBar(bar, 100, if (max <= 0) 0 else (value * 100 / max).coerceIn(0, 100), false)
                    v.setTextViewText(key, text)
                }
                bar(R.id.val_water, R.id.bar_water, d.water, s.waterGoal, Widgets.litres(d.water).removeSuffix(" L") + "/" + Widgets.litres(s.waterGoal))
                bar(R.id.val_walk, R.id.bar_walk, d.walk, s.walkGoal, "${d.walk}/${s.walkGoal}m")
                v.setViewVisibility(R.id.row_workout, if (s.workoutOn) View.VISIBLE else View.GONE)
                bar(R.id.val_workout, R.id.bar_workout, if (d.workout) 1 else 0, 1, if (d.workout) "Done" else "–")
                v.setViewVisibility(R.id.row_mood, if (s.moodOn) View.VISIBLE else View.GONE)
                bar(R.id.val_mood, R.id.bar_mood, d.mood + 1, MOODS.size, if (d.mood >= 0) MOODS[d.mood] else "–")
                v.setTextViewText(R.id.streak, if (streak > 0) "🔥 $streak-day streak" else "Start a streak today")
                v.setTextViewText(R.id.btn_water, "+${s.waterStep} ml")
                v.setTextViewText(R.id.btn_walk, "+${s.walkStep} min")
                v.setTextViewText(R.id.btn_workout, if (d.workout) "Workout ✓" else "Workout")
                v.setViewVisibility(R.id.btn_workout, if (s.workoutOn) View.VISIBLE else View.GONE)
                v.setOnClickPendingIntent(R.id.btn_water, Widgets.broadcast(ctx, ActionReceiver.ADD_WATER, 11))
                v.setOnClickPendingIntent(R.id.btn_walk, Widgets.broadcast(ctx, ActionReceiver.ADD_WALK, 12))
                v.setOnClickPendingIntent(R.id.btn_workout, Widgets.broadcast(ctx, ActionReceiver.TOGGLE_WORKOUT, 13))
                v.setOnClickPendingIntent(R.id.root, Widgets.openApp(ctx, 14))
                m.updateAppWidget(id, v)
            }
        }
    }
}

/** Today's run sheet from all calendars, with Habot reacting to the day. */
class RunSheetWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) {
        render(ctx, m, ids)
        m.notifyAppWidgetViewDataChanged(ids, R.id.list)
        Scheduler.scheduleTick(ctx)
    }

    companion object {
        fun dayMood(ctx: Context, events: List<Event>, now: Long = System.currentTimeMillis()): DayMood {
            val timed = events.filter { !it.allDay }
            val busy = timed.sumOf { (it.end - it.start).coerceAtLeast(0) }
            val hour = LocalDateTime.now().hour
            if (timed.isEmpty()) {
                if (hour >= 20 && Calendars.eventsFor(ctx, LocalDate.now().plusDays(1)).any { !it.allDay && Instant.ofEpochMilli(it.start).atZone(ZoneId.systemDefault()).hour < 10 }) return DayMood.TOMORROW
                return DayMood.EMPTY
            }
            if (timed.any { now in it.start until it.end }) return if (timed.size >= 5 || busy >= 8 * 3600000L) DayMood.PACKED else DayMood.IN_EVENT
            val next = timed.filter { it.start > now }.minByOrNull { it.start }
            if (next != null && next.start - now <= 15 * 60000L) return DayMood.SOON
            if (next == null) {
                if (hour >= 20 && Calendars.eventsFor(ctx, LocalDate.now().plusDays(1)).any { !it.allDay && Instant.ofEpochMilli(it.start).atZone(ZoneId.systemDefault()).hour < 10 }) return DayMood.TOMORROW
                return DayMood.DONE
            }
            if (timed.size >= 5 || busy >= 8 * 3600000L) return DayMood.PACKED
            return DayMood.FREE
        }

        fun headline(events: List<Event>, now: Long = System.currentTimeMillis()): Pair<String, String> {
            val timed = events.filter { !it.allDay }
            val cur = timed.firstOrNull { now in it.start until it.end }
            val next = timed.filter { it.start > now }.minByOrNull { it.start }
            val title = { e: Event -> if (e.mode == "summary") "${e.source} block" else e.title }
            val main = when {
                cur != null -> "Now: ${title(cur)}"
                next != null -> {
                    val mins = (next.start - now) / 60000
                    val inTxt = if (mins < 60) "in $mins min" else "at ${Widgets.time(next.start)}"
                    "Next: ${title(next)} $inTxt"
                }
                timed.isEmpty() -> if (events.isEmpty()) "Nothing on today" else "All-day only today"
                else -> "All done for today"
            }
            val summaries = timed.filter { it.mode == "summary" }.groupBy { it.source }.map { (src, list) ->
                "$src ${Widgets.hours(list.sumOf { it.end - it.start })}"
            }
            val freeAfter = timed.maxOfOrNull { it.end }?.takeIf { it > now }?.let { "free after ${Widgets.time(it)}" }
            val sub = listOfNotNull("${events.size} event${if (events.size == 1) "" else "s"}", summaries.joinToString(" · ").ifBlank { null }, freeAfter).joinToString(" · ")
            return main to sub
        }

        fun dayLabel(date: LocalDate): String {
            val today = LocalDate.now()
            return when (date) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                today.minusDays(1) -> "Yesterday"
                else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
            }
        }

        fun render(ctx: Context, m: AppWidgetManager, ids: IntArray) {
            val s = Store.settings(ctx)
            val offset = Store.sheetOffset(ctx)
            val date = LocalDate.now().plusDays(offset.toLong())
            val events = Calendars.eventsFor(ctx, date)
            val (main, sub) = if (offset == 0) headline(events) else {
                val timed = events.filter { !it.allDay }
                val summaries = timed.filter { it.mode == "summary" }.groupBy { it.source }.map { (src, list) -> "$src ${Widgets.hours(list.sumOf { it.end - it.start })}" }
                val first = timed.minByOrNull { it.start }?.let { "first at ${Widgets.time(it.start)}" }
                dayLabel(date) to listOfNotNull(
                    if (events.isEmpty()) "Nothing on" else "${events.size} event${if (events.size == 1) "" else "s"}",
                    summaries.joinToString(" · ").ifBlank { null }, first,
                ).joinToString(" · ")
            }
            val mood = if (offset == 0) dayMood(ctx, events) else {
                val busy = events.filter { !it.allDay }.sumOf { it.end - it.start }
                when { events.none { !it.allDay } -> DayMood.EMPTY; events.size >= 5 || busy >= 8 * 3600000L -> DayMood.PACKED; else -> DayMood.FREE }
            }
            val pose = Poses.dayPose(ctx, mood)
            for (id in ids) {
                val v = RemoteViews(ctx.packageName, R.layout.widget_runsheet)
                v.setTextViewText(R.id.date, date.format(DateTimeFormatter.ofPattern("EEEE d MMMM")))
                v.setTextViewText(R.id.headline, main)
                v.setTextViewText(R.id.sub, sub)
                v.setViewVisibility(R.id.btn_today, if (offset == 0) View.GONE else View.VISIBLE)
                v.setOnClickPendingIntent(R.id.btn_prev, Widgets.broadcast(ctx, ActionReceiver.SHEET_PREV, 23))
                v.setOnClickPendingIntent(R.id.btn_next, Widgets.broadcast(ctx, ActionReceiver.SHEET_NEXT, 24))
                v.setOnClickPendingIntent(R.id.btn_today, Widgets.broadcast(ctx, ActionReceiver.SHEET_TODAY, 25))
                v.setTextViewText(R.id.empty, if (offset == 0) "A free day. Habot approves." else "Nothing on the calendar.")
                if (s.habotRunSheet) {
                    v.setViewVisibility(R.id.habot_frame, View.VISIBLE)
                    v.setImageViewResource(R.id.habot, pose)
                } else v.setViewVisibility(R.id.habot_frame, View.GONE)
                val svc = Intent(ctx, RunSheetService::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
                v.setRemoteAdapter(R.id.list, svc)
                v.setEmptyView(R.id.list, R.id.empty)
                v.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(
                    ctx, 20, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                ))
                v.setOnClickPendingIntent(R.id.header, Widgets.openApp(ctx, 21))
                v.setOnClickPendingIntent(R.id.empty, Widgets.openApp(ctx, 22))
                m.updateAppWidget(id, v)
            }
        }
    }
}

class RunSheetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = RunSheetFactory(applicationContext)
}

class RunSheetFactory(private val ctx: Context) : RemoteViewsService.RemoteViewsFactory {
    private var events: List<Event> = emptyList()

    override fun onCreate() {}
    override fun onDataSetChanged() { events = Calendars.eventsFor(ctx, LocalDate.now().plusDays(Store.sheetOffset(ctx).toLong())) }
    override fun onDestroy() {}
    override fun getCount() = events.size
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 3
    override fun getItemId(position: Int) = events.getOrNull(position)?.key?.hashCode()?.toLong() ?: position.toLong()
    override fun hasStableIds() = true

    override fun getViewAt(position: Int): RemoteViews {
        val e = events.getOrNull(position) ?: return RemoteViews(ctx.packageName, R.layout.widget_runsheet_item)
        val now = System.currentTimeMillis()
        val past = !e.allDay && e.end < now
        val current = !e.allDay && now in e.start until e.end
        val layout = when {
            current -> R.layout.widget_runsheet_item_now
            past -> R.layout.widget_runsheet_item_past
            else -> R.layout.widget_runsheet_item
        }
        val v = RemoteViews(ctx.packageName, layout)
        v.setTextViewText(R.id.time, if (e.allDay) "All day" else Widgets.time(e.start))
        val summary = e.mode == "summary"
        v.setTextViewText(R.id.title, if (summary) "${e.source} block" else e.title)
        val meta = when {
            e.allDay -> e.source
            summary -> "until ${Widgets.time(e.end)} · ${Widgets.hours(e.end - e.start)}"
            else -> listOf("until ${Widgets.time(e.end)}", e.location, e.source).filter { it.isNotBlank() }.joinToString(" · ")
        }
        v.setTextViewText(R.id.meta, meta)
        v.setInt(R.id.dot, "setColorFilter", e.color or 0xFF000000.toInt())
        v.setOnClickFillInIntent(R.id.item_root, Intent().putExtra("event", e.key))
        return v
    }
}
