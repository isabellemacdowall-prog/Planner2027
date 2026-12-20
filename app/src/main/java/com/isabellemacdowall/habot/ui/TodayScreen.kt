package com.isabellemacdowall.habot.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isabellemacdowall.habot.Calendars
import com.isabellemacdowall.habot.DayLog
import com.isabellemacdowall.habot.Event
import com.isabellemacdowall.habot.MOODS
import com.isabellemacdowall.habot.MainActivity
import com.isabellemacdowall.habot.Poses
import com.isabellemacdowall.habot.RunSheetWidget
import com.isabellemacdowall.habot.Store
import com.isabellemacdowall.habot.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun TodayScreen(act: MainActivity, rev: Int, onSettings: () -> Unit) {
    val p = LocalPal.current
    val s = remember(rev) { Store.settings(act) }
    val today = LocalDate.now()
    val d = remember(rev) { Store.day(act, today) }
    val streak = remember(rev) { Store.streak(act, today) }
    val mood = remember(rev) { Poses.habitMood(act) }
    val pose = remember(rev) { Poses.habitPose(act, mood) }
    var sheetDay by remember { mutableStateOf(today) }
    var events by remember { mutableStateOf<List<Event>?>(null) }
    LaunchedEffect(rev, sheetDay) { events = withContext(Dispatchers.IO) { Calendars.eventsFor(act, sheetDay) } }
    fun save(f: (DayLog) -> DayLog) { Store.update(act, today, f); act.bump() }
    val hour = LocalTime.now().hour
    val greet = if (hour < 12) "Good morning" else if (hour < 17) "Good afternoon" else "Good evening"

    LazyColumn(
        Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")))
                    Text("$greet, ${s.name}.", color = p.ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 36.sp)
                }
                Pill("Settings", onClick = onSettings)
            }
        }

        // Habot and how the day is going
        item {
            Glass {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painterResource(pose), "Habot",
                        Modifier.size(128.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Crop,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(Poses.habitLine(act, mood), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(if (streak > 0) "🔥 $streak-day streak" else "Start a streak today", color = p.ink, fontSize = 15.sp)
                        val total = 2 + (if (s.workoutOn) 1 else 0) + (if (s.moodOn) 1 else 0) + s.habits.size
                        val done = listOf(d.water >= s.waterGoal, d.walk >= s.walkGoal).count { it } +
                            (if (s.workoutOn && d.workout) 1 else 0) + (if (s.moodOn && d.mood >= 0) 1 else 0) +
                            s.habits.count { h -> (d.custom[h.id] ?: 0) >= (if (h.type == "check") 1 else h.goal) }
                        Text("$done of $total done today", color = p.soft, fontSize = 14.sp)
                    }
                }
            }
        }

        // Water
        item {
            Glass {
                Label("Water")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Widgets.litres(d.water), color = p.ink, fontWeight = FontWeight.Bold, fontSize = 34.sp)
                    Text("  of ${Widgets.litres(s.waterGoal)}", color = p.soft, fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
                Spacer(Modifier.height(8.dp))
                Segments(d.water, s.waterGoal, s.waterStep)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("+${s.waterStep} ml", filled = true) { save { it.copy(water = (it.water + s.waterStep).coerceAtMost(9999)) } }
                    Pill("Undo", enabled = d.water > 0) { save { it.copy(water = (it.water - s.waterStep).coerceAtLeast(0)) } }
                }
            }
        }

        // Walking
        item {
            Glass {
                Label("Walking")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${d.walk} min", color = p.ink, fontWeight = FontWeight.Bold, fontSize = 34.sp)
                    Text("  of ${s.walkGoal}", color = p.soft, fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
                Spacer(Modifier.height(8.dp))
                Segments(d.walk, s.walkGoal, s.walkStep)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("+${s.walkStep} min", filled = true) { save { it.copy(walk = (it.walk + s.walkStep).coerceAtMost(999)) } }
                    Pill("Undo", enabled = d.walk > 0) { save { it.copy(walk = (it.walk - s.walkStep).coerceAtLeast(0)) } }
                }
            }
        }

        // Workout, custom habits and mood
        item {
            Glass {
                if (s.workoutOn) CheckRow("Workout", d.workout) { v -> save { it.copy(workout = v) } }
                s.habits.forEach { h ->
                    val v = d.custom[h.id] ?: 0
                    if (h.type == "check") CheckRow(h.name, v > 0) { on -> save { it.copy(custom = it.custom + (h.id to if (on) 1 else 0)) } }
                    else Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.name, color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text("$v of ${h.goal} ${h.unit}".trim(), color = p.soft, fontSize = 14.sp)
                        }
                        Pill("+${h.step}", filled = true) { save { it.copy(custom = it.custom + (h.id to v + h.step)) } }
                        Spacer(Modifier.width(6.dp))
                        Pill("Undo", enabled = v > 0) { save { it.copy(custom = it.custom + (h.id to (v - h.step).coerceAtLeast(0))) } }
                    }
                }
                if (s.moodOn) {
                    Spacer(Modifier.height(6.dp))
                    Text("Mood" + if (d.mood >= 0) ": ${MOODS[d.mood]}" else "", color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MOODS.forEachIndexed { i, m ->
                            val on = d.mood == i
                            Box(
                                Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                                    .background(if (on) p.accent else p.card)
                                    .clickable { save { it.copy(mood = if (it.mood == i) -1 else i) } },
                                contentAlignment = Alignment.Center,
                            ) { Text(m, color = if (on) p.onAccent else p.ink, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal) }
                        }
                    }
                }
            }
        }

        // Run sheet
        item {
            RunSheet(act, s.deviceCalendarsOn, sheetDay, events, onDay = { sheetDay = it })
        }

        // Last 7 days
        item { Week(act, rev) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun CheckRow(name: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onChange(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = on, onCheckedChange = { onChange(it) })
        Column {
            Text(name, color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(if (on) "Done" else "Not yet", color = p.soft, fontSize = 14.sp)
        }
    }
}

/** A bar cut into steps toward the goal, lit as they fill. */
@Composable
fun Segments(value: Int, goal: Int, step: Int) {
    val p = LocalPal.current
    val n = (goal / step.coerceAtLeast(1)).coerceIn(1, 12)
    val lit = (value * n / goal.coerceAtLeast(1)).coerceAtMost(n)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(n) { i -> Box(Modifier.weight(1f).height(12.dp).clip(CircleShape).background(if (i < lit) p.accent else p.band)) }
    }
}

@Composable
private fun RunSheet(act: MainActivity, deviceOn: Boolean, day: LocalDate, events: List<Event>?, onDay: (LocalDate) -> Unit) {
    val p = LocalPal.current
    val today = LocalDate.now()
    val noSources = !Calendars.hasPermission(act) && Store.feeds(act).isEmpty()
    Glass {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Run sheet")
                Heading(
                    when (day) {
                        today -> "Today"
                        today.plusDays(1) -> "Tomorrow"
                        today.minusDays(1) -> "Yesterday"
                        else -> day.format(DateTimeFormatter.ofPattern("EEE d MMM"))
                    },
                )
            }
            Pill("‹") { onDay(day.minusDays(1)) }
            Spacer(Modifier.width(6.dp))
            Pill("›") { onDay(day.plusDays(1)) }
        }
        Spacer(Modifier.height(8.dp))
        if (events == null) { Label("Loading…"); return@Glass }
        if (day == today && Store.settings(act).habotRunSheet) {
            val (main, sub) = RunSheetWidget.headline(events)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(Poses.dayPose(act, RunSheetWidget.dayMood(act, events))), "Habot", Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(main, color = p.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(sub, color = p.accent, fontSize = 13.sp, maxLines = 2)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (noSources) {
            Text("Add a calendar to see your day here.", color = p.soft, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            if (deviceOn) Pill("Allow phone calendars", filled = true) { act.requestCalendar() }
            return@Glass
        }
        if (events.isEmpty()) Text("Nothing on the calendar.", color = p.soft, fontSize = 15.sp)
        val now = System.currentTimeMillis()
        events.forEach { e ->
            val past = day == today && !e.allDay && e.end < now
            val current = day == today && !e.allDay && now in e.start until e.end
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (current) p.line else Color.Transparent)
                    .clickable(enabled = e.location.isNotBlank() && e.mode != "summary") {
                        act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(e.location))))
                    }
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (e.allDay) "All day" else Widgets.time(e.start), color = p.soft, fontSize = 13.sp, modifier = Modifier.width(66.dp))
                Dot(Color(e.color or 0xFF000000.toInt()), Modifier.size(10.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    val summary = e.mode == "summary"
                    Text(if (summary) "${e.source} block" else e.title, color = if (past) p.soft else p.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = if (e.allDay) e.source else if (summary) "until ${Widgets.time(e.end)} · ${Widgets.hours(e.end - e.start)}"
                    else listOf("until ${Widgets.time(e.end)}", e.location, e.source).filter { it.isNotBlank() }.joinToString(" · ")
                    Text(meta, color = p.soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Week(act: MainActivity, rev: Int) {
    val p = LocalPal.current
    val s = remember(rev) { Store.settings(act) }
    val today = LocalDate.now()
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val logs = remember(rev) { days.map { Store.day(act, it) } }
    val rows = buildList {
        add("Water" to logs.map { it.water >= s.waterGoal })
        add("Walking" to logs.map { it.walk >= s.walkGoal })
        if (s.workoutOn) add("Workout" to logs.map { it.workout })
        if (s.moodOn) add("Mood" to logs.map { it.mood >= 0 })
    }
    Glass {
        Label("Last 7 days")
        Spacer(Modifier.height(8.dp))
        Row {
            Spacer(Modifier.width(80.dp))
            days.forEach { dd ->
                Text(dd.format(DateTimeFormatter.ofPattern("EEEEE")), Modifier.weight(1f), color = if (dd == today) p.ink else p.soft,
                    fontWeight = if (dd == today) FontWeight.Bold else FontWeight.Normal, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        rows.forEach { (name, marks) ->
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.width(80.dp), color = p.ink, fontSize = 14.sp)
                marks.forEach { m -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Dot(if (m) p.accent else p.band, Modifier.size(16.dp)) } }
            }
        }
    }
}
