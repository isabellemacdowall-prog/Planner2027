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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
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
import com.isabellemacdowall.habot.Nudges
import com.isabellemacdowall.habot.Sky
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import com.isabellemacdowall.habot.RunSheetWidget
import com.isabellemacdowall.habot.Store
import com.isabellemacdowall.habot.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun TodayScreen(act: MainActivity, rev: Int, onSettings: () -> Unit, onArrange: () -> Unit) {
    val p = LocalPal.current
    val s = remember(rev) { Store.settings(act) }
    val today = LocalDate.now()
    val d = remember(rev) { Store.day(act, today) }
    val streak = remember(rev) { Store.streak(act, today) }
    val mood = remember(rev) { Nudges.mood(act) }
    val nowMs = remember(rev) { System.currentTimeMillis() }
    val moon = remember(rev, p) { Sky.moonBitmap(360, nowMs, s.lat).asImageBitmap() }
    val stars = remember { val r = java.util.Random(11); List(90) { Triple(r.nextFloat(), r.nextFloat(), 0.6f + r.nextFloat() * 1.8f) } }
    val workoutsThisMonth = remember(rev) { (1..today.dayOfMonth).count { Store.day(act, today.withDayOfMonth(it)).workout } }
    var sheetDay by remember { mutableStateOf(today) }
    var events by remember { mutableStateOf<List<Event>?>(null) }
    LaunchedEffect(rev, sheetDay) { events = withContext(Dispatchers.IO) { Calendars.eventsFor(act, sheetDay) } }
    fun save(f: (DayLog) -> DayLog) { Store.update(act, today, f); act.bump() }
    val hour = LocalTime.now().hour
    val greet = if (hour < 12) "Good morning" else if (hour < 17) "Good afternoon" else "Good evening"
    val total = 2 + (if (s.workoutOn) 1 else 0) + (if (s.moodOn) 1 else 0) + s.habits.size
    val done = listOf(d.water >= s.waterGoal, d.walk >= s.walkGoal).count { it } +
        (if (s.workoutOn && d.workout) 1 else 0) + (if (s.moodOn && d.mood >= 0) 1 else 0) +
        s.habits.count { h -> (d.custom[h.id] ?: 0) >= (if (h.type == "check") 1 else h.goal) }

    LazyColumn(
        Modifier.fillMaxSize()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(p.bg, p.band)))
            .drawBehind { stars.forEach { (x, y, r) -> drawCircle(p.accent.copy(alpha = 0.35f), r, Offset(x * size.width, y * size.height)) } }
            .statusBarsPadding().navigationBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header: date, greeting, three stats
        item {
            Glass(pad = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), color = p.soft, fontSize = 12.sp)
                        Text("$greet, ${s.name}.", color = p.ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Pill("Arrange", small = true, onClick = onArrange)
                    Spacer(Modifier.width(6.dp))
                    Pill("Settings", small = true, onClick = onSettings)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("$streak", "day streak", Modifier.weight(1f))
                    Stat("$workoutsThisMonth", "workouts", Modifier.weight(1f))
                    Stat(Widgets.litres(d.water), "water today", Modifier.weight(1f))
                }
            }
        }

        // Sections in the order chosen on the Arrange screen
        val order = Store.layout(act)
        val hiddenSet = Store.hidden(act)
        for (section in order) {
            if (section in hiddenSet) continue
            when (section) {
                "moon" -> {
                // Tonight's moon and how the day is going
                item {
                    Glass(pad = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(moon, "Tonight's moon", Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(Sky.phaseName(nowMs) + " · ${Math.round(Sky.illumination(nowMs) * 100)}% lit", color = p.soft, fontSize = 12.sp)
                                Text(Nudges.line(act, mood), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("$done of $total done today", color = p.soft, fontSize = 13.sp)
                            }
                        }
                        val highlights = remember(rev) { Sky.highlights() }
                        if (highlights.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            highlights.forEach { h ->
                                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("✦", color = p.accent, fontSize = 13.sp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(h, color = p.ink, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }

                }
                "water_walk" -> {
                // Water and walking side by side
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CountTile("Water", Widgets.litres(d.water), "of ${Widgets.litres(s.waterGoal)}", d.water, s.waterGoal, s.waterStep, "+${s.waterStep} ml", Modifier.weight(1f),
                            onAdd = { save { it.copy(water = (it.water + s.waterStep).coerceAtMost(9999)) } },
                            onUndo = { save { it.copy(water = (it.water - s.waterStep).coerceAtLeast(0)) } })
                        CountTile("Walking", "${d.walk} min", "of ${s.walkGoal}", d.walk, s.walkGoal, s.walkStep, "+${s.walkStep} min", Modifier.weight(1f),
                            onAdd = { save { it.copy(walk = (it.walk + s.walkStep).coerceAtMost(999)) } },
                            onUndo = { save { it.copy(walk = (it.walk - s.walkStep).coerceAtLeast(0)) } })
                    }
                }

                }
                "workout_mood" -> {
                // Workout and mood side by side
                if (s.workoutOn || s.moodOn) item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                        if (s.workoutOn) Glass(Modifier.weight(1f), pad = 12.dp) {
                            Text("Workout", color = p.soft, fontSize = 12.sp)
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable { save { it.copy(workout = !it.workout) } },
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = d.workout, onCheckedChange = { v -> save { it.copy(workout = v) } })
                                Text(if (d.workout) "Done" else "Not yet", color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            }
                        }
                        if (s.moodOn) Glass(Modifier.weight(1f), pad = 12.dp) {
                            Text("Mood" + if (d.mood >= 0) " · ${MOODS[d.mood]}" else "", color = p.soft, fontSize = 12.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                MOODS.forEachIndexed { i, m ->
                                    val on = d.mood == i
                                    Box(
                                        Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp))
                                            .background(if (on) p.accent else p.band)
                                            .clickable { save { it.copy(mood = if (it.mood == i) -1 else i) } },
                                        contentAlignment = Alignment.Center,
                                    ) { Text(m.take(1), color = if (on) p.onAccent else p.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }
                }

                }
                "custom" -> {
                // Your own habits, two to a row
                s.habits.chunked(2).forEach { pair ->
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { h ->
                                val v = d.custom[h.id] ?: 0
                                if (h.type == "check") Glass(Modifier.weight(1f), pad = 12.dp) {
                                    Text(h.name, color = p.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { save { it.copy(custom = it.custom + (h.id to if (v > 0) 0 else 1)) } }, verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = v > 0, onCheckedChange = { on -> save { it.copy(custom = it.custom + (h.id to if (on) 1 else 0)) } })
                                        Text(if (v > 0) "Done" else "Not yet", color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    }
                                } else CountTile(h.name, "$v", "of ${h.goal} ${h.unit}".trim(), v, h.goal, h.step, "+${h.step}", Modifier.weight(1f),
                                    onAdd = { save { it.copy(custom = it.custom + (h.id to v + h.step)) } },
                                    onUndo = { save { it.copy(custom = it.custom + (h.id to (v - h.step).coerceAtLeast(0))) } })
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }

                }
                "week" -> item { WeekBars(act, rev) }
                "heat" -> item { Heat(act, rev) }
                "runsheet" -> item { RunSheet(act, s.deviceCalendarsOn, sheetDay, events, onDay = { sheetDay = it }) }
                "sky" -> item { SkyCard(act, rev) }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(p.card).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(value, color = p.ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, maxLines = 1)
        Text(label, color = p.soft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CountTile(
    name: String, value: String, of: String, n: Int, goal: Int, step: Int, addLabel: String, modifier: Modifier,
    onAdd: () -> Unit, onUndo: () -> Unit,
) {
    val p = LocalPal.current
    Glass(modifier, pad = 12.dp) {
        Text(name, color = p.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = p.ink, fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 1)
            Text(" $of", color = p.soft, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(bottom = 4.dp))
        }
        Spacer(Modifier.height(6.dp))
        Segments(n, goal, step)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(addLabel, Modifier.weight(1f), filled = true, small = true, onClick = onAdd)
            Pill("−", enabled = n > 0, small = true, onClick = onUndo)
        }
    }
}

/** This week: a bar for each day, as full as the day was. */
@Composable
private fun WeekBars(act: MainActivity, rev: Int) {
    val p = LocalPal.current
    val today = LocalDate.now()
    val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
    val s = remember(rev) { Store.settings(act) }
    val scores = remember(rev) {
        (0..6).map { i ->
            val day = monday.plusDays(i.toLong())
            if (day.isAfter(today)) -1f else score(s, Store.day(act, day))
        }
    }
    val total = 2 + (if (s.workoutOn) 1 else 0) + (if (s.moodOn) 1 else 0) + s.habits.size
    val doneSum = scores.filter { it >= 0 }.sumOf { Math.round(it * total).toInt() }
    val possible = scores.count { it >= 0 } * total
    Glass(pad = 14.dp) {
        Row {
            Text("This week", Modifier.weight(1f), color = p.soft, fontSize = 12.sp)
            Text("$doneSum of $possible done", color = p.soft, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            scores.forEach { sc ->
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
                    val f = sc.coerceAtLeast(0f)
                    if (f < 1f) Box(Modifier.fillMaxWidth().weight(1f - f + 0.0001f).clip(RoundedCornerShape(8.dp)).background(if (sc < 0) p.line else p.band))
                    if (f > 0f) Box(Modifier.fillMaxWidth().weight(f).clip(RoundedCornerShape(8.dp)).background(p.accent))
                }
            }
        }
        Row(Modifier.padding(top = 6.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { i, l ->
                Text(l, Modifier.weight(1f), color = if (i == today.dayOfWeek.value - 1) p.ink else p.soft,
                    fontWeight = if (i == today.dayOfWeek.value - 1) FontWeight.Bold else FontWeight.Normal, fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

private fun score(s: com.isabellemacdowall.habot.Settings, d: DayLog): Float {
    val parts = mutableListOf(d.water >= s.waterGoal, d.walk >= s.walkGoal)
    if (s.workoutOn) parts += d.workout
    if (s.moodOn) parts += d.mood >= 0
    s.habits.forEach { h -> parts += (d.custom[h.id] ?: 0) >= (if (h.type == "check") 1 else h.goal) }
    return parts.count { it }.toFloat() / parts.size
}

/** The last two weeks: one square per habit per day, and the share done. */
@Composable
private fun Heat(act: MainActivity, rev: Int) {
    val p = LocalPal.current
    val s = remember(rev) { Store.settings(act) }
    val today = LocalDate.now()
    val days = (13 downTo 0).map { today.minusDays(it.toLong()) }
    val logs = remember(rev) { days.map { Store.day(act, it) } }
    val rows = buildList<Pair<String, List<Float>>> {
        add("Water" to logs.map { (it.water.toFloat() / s.waterGoal).coerceAtMost(1f) })
        add("Walk" to logs.map { (it.walk.toFloat() / s.walkGoal).coerceAtMost(1f) })
        if (s.workoutOn) add("Workout" to logs.map { if (it.workout) 1f else 0f })
        if (s.moodOn) add("Mood" to logs.map { if (it.mood >= 0) 1f else 0f })
    }
    val pct = if (rows.isEmpty()) 0 else Math.round(rows.sumOf { r -> r.second.count { it >= 1f } }.toFloat() * 100 / (rows.size * days.size))
    Glass(pad = 14.dp) {
        Row {
            Text("Habits", Modifier.weight(1f), color = p.soft, fontSize = 12.sp)
            Text("last 2 weeks", color = p.soft, fontSize = 12.sp)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$pct%", color = p.ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 40.sp)
            Text("  of habits done", color = p.soft, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
        rows.forEach { (name, vals) ->
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.width(56.dp), color = p.soft, fontSize = 11.sp, maxLines = 1)
                vals.forEach { v ->
                    Box(Modifier.weight(1f).padding(1.5.dp).aspectRatio(1f).clip(RoundedCornerShape(4.dp))
                        .background(if (v <= 0f) p.band else p.accent.copy(alpha = 0.35f + 0.65f * v)))
                }
            }
        }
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
            Pill("‹", small = true) { onDay(day.minusDays(1)) }
            Spacer(Modifier.width(6.dp))
            Pill("›", small = true) { onDay(day.plusDays(1)) }
        }
        Spacer(Modifier.height(8.dp))
        if (events == null) { Label("Loading…"); return@Glass }
        if (day == today) {
            val (main, sub) = RunSheetWidget.headline(events)
            Text(main, color = p.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(sub, color = p.accent, fontSize = 13.sp, maxLines = 2)
            Spacer(Modifier.height(8.dp))
        }
        Calendars.blackoutsOn(act, day).forEach { b ->
            Text("${b.name}: " + (if (b.calendars.isEmpty()) "all calendars" else "some calendars") + " hidden until ${b.end.format(DateTimeFormatter.ofPattern("d MMM"))}", color = p.soft, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
        }
        if (noSources) {
            Text("Add a calendar to see your day here.", color = p.soft, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            if (deviceOn) Pill("Allow phone calendars", filled = true) { act.requestCalendar() }
            return@Glass
        }
        var dayView by remember { mutableStateOf(Store.flag(act, "timeline")) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("List", filled = !dayView, small = true) { dayView = false; Store.setFlag(act, "timeline", false) }
            Pill("Day", filled = dayView, small = true) { dayView = true; Store.setFlag(act, "timeline", true) }
        }
        Spacer(Modifier.height(8.dp))
        if (dayView) { Timeline(events, day == today); return@Glass }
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


/** Moon phases ahead, the next meteor shower and what's up tonight. */
@Composable
private fun SkyCard(act: MainActivity, rev: Int) {
    val p = LocalPal.current
    val s = remember(rev) { Store.settings(act) }
    val phases = remember(rev) { Sky.nextPhases(4) }
    val shower = remember(rev) { Sky.nextShower() }
    val at = remember(rev) { Sky.tonightMs(s.skyHour) }
    val up = remember(rev) { Sky.visible(at, s.lat, s.lon).take(8) }
    val day = DateTimeFormatter.ofPattern("EEE d MMM")
    Glass(pad = 14.dp) {
        Text("The sky", color = p.soft, fontSize = 12.sp)
        Heading("Moon and stars")
        Spacer(Modifier.height(8.dp))
        phases.forEach { ph ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(ph.name, Modifier.weight(1f), color = p.ink, fontSize = 14.sp)
                Text(java.time.Instant.ofEpochMilli(ph.ms).atZone(java.time.ZoneId.systemDefault()).format(day) + ", " + Widgets.time(ph.ms), color = p.soft, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(shower.first.removeSuffix(" meteor shower") + " meteors", Modifier.weight(1f), color = p.ink, fontSize = 14.sp)
            Text("peak around " + shower.second.format(day), color = p.soft, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        val atText = Widgets.time(at)
        Text("Up at $atText from ${s.placeName}", color = p.soft, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        if (up.isEmpty()) Text("Nothing notable above 20° then.", color = p.soft, fontSize = 14.sp)
        up.forEach { v ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(p.accent, Modifier.size(6.dp))
                Spacer(Modifier.width(8.dp))
                Text(v.name, Modifier.weight(1f), color = p.ink, fontSize = 14.sp)
                Text((if (v.altitude > 60) "high " else if (v.altitude > 35) "well up " else "low ") + v.direction, color = p.soft, fontSize = 13.sp)
            }
        }
    }
}

/** A Google-style day: hour lines, events as blocks by time, overlaps side by side, a line for now. */
@Composable
private fun Timeline(events: List<Event>, isToday: Boolean) {
    val p = LocalPal.current
    val zone = java.time.ZoneId.systemDefault()
    val allDay = events.filter { it.allDay }
    val timed = events.filter { !it.allDay }.sortedBy { it.start }
    fun hourOf(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zone).let { it.hour + it.minute / 60f }
    val startHour = 0
    val endHour = 24
    val hourDp = 56.dp
    val labelW = 46.dp

    // overlapping events share the width: each gets a column within its cluster
    val col = IntArray(timed.size); val cols = IntArray(timed.size)
    var i = 0
    while (i < timed.size) {
        var j = i; var clusterEnd = timed[i].end
        val ends = mutableListOf<Long>()
        while (j < timed.size && (j == i || timed[j].start < clusterEnd)) {
            val e = timed[j]
            val free = ends.indexOfFirst { it <= e.start }
            if (free >= 0) { col[j] = free; ends[free] = e.end } else { col[j] = ends.size; ends += e.end }
            clusterEnd = maxOf(clusterEnd, e.end); j++
        }
        for (k in i until j) cols[k] = ends.size
        i = j
    }

    allDay.forEach { e ->
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(RoundedCornerShape(8.dp)).background(Color(e.color or 0xFF000000.toInt()).copy(alpha = 0.22f)).padding(horizontal = 8.dp, vertical = 5.dp)) {
            Text(if (e.mode == "summary") "${e.source} block" else e.title, color = p.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (timed.isEmpty() && allDay.isEmpty()) Text("Nothing on the calendar.", color = p.soft, fontSize = 15.sp)

    // A fixed window onto the whole day, midnight to midnight, opening at now (or the first event).
    val scroll = androidx.compose.foundation.rememberScrollState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val focusHour = if (isToday) hourOf(System.currentTimeMillis()) - 1f else (timed.firstOrNull()?.let { hourOf(it.start) - 0.5f } ?: 8f)
    LaunchedEffect(events, isToday) { scroll.scrollTo(with(density) { (hourDp * focusHour.coerceIn(0f, 24f)).roundToPx() }) }
    Box(
        Modifier.fillMaxWidth().height(400.dp).clip(RoundedCornerShape(12.dp))
            .background(p.bg.copy(alpha = 0.35f)).verticalScroll(scroll).padding(top = 8.dp, bottom = 8.dp),
    ) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(hourDp * (endHour - startHour))) {
        val area = maxWidth - labelW
        for (h in startHour until endHour) {
            val y = hourDp * (h - startHour)
            Text(
                if (h == 0) "12 am" else java.time.LocalTime.of(h % 24, 0).format(DateTimeFormatter.ofPattern("h a")).lowercase(),
                Modifier.offset(y = y - 7.dp).width(labelW), color = p.soft, fontSize = 11.sp,
            )
            Box(Modifier.offset(x = labelW, y = y).width(area).height(1.dp).background(p.line))
        }
        timed.forEachIndexed { k, e ->
            val top = hourDp * (hourOf(e.start).coerceAtLeast(startHour.toFloat()) - startHour)
            val endH = hourOf(e.end).let { if (it < hourOf(e.start)) 24f else it }.coerceAtMost(endHour.toFloat())
            val height = (hourDp * (endH - hourOf(e.start).coerceAtLeast(startHour.toFloat()))).coerceAtLeast(24.dp)
            val w = area / cols[k]
            val c = Color(e.color or 0xFF000000.toInt())
            val past = isToday && e.end < System.currentTimeMillis()
            Column(
                Modifier.offset(x = labelW + w * col[k], y = top).width(w).height(height).padding(1.dp)
                    .clip(RoundedCornerShape(8.dp)).background(c.copy(alpha = if (past) 0.35f else 0.85f))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            ) {
                Text(if (e.mode == "summary") "${e.source} block" else e.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = if (height > 40.dp) 2 else 1, overflow = TextOverflow.Ellipsis)
                if (height > 44.dp) Text(Widgets.time(e.start) + " – " + Widgets.time(e.end), color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1)
            }
        }
        if (isToday) {
            val nowH = hourOf(System.currentTimeMillis())
            if (nowH >= startHour && nowH <= endHour) {
                val y = hourDp * (nowH - startHour)
                Box(Modifier.offset(x = labelW - 4.dp, y = y - 4.dp).size(8.dp).clip(CircleShape).background(p.accent))
                Box(Modifier.offset(x = labelW, y = y - 1.dp).width(area).height(2.dp).background(p.accent))
            }
        }
    }
    }
}
