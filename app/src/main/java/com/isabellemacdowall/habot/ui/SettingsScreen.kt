package com.isabellemacdowall.habot.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isabellemacdowall.habot.Calendars
import com.isabellemacdowall.habot.Feed
import com.isabellemacdowall.habot.Habit
import com.isabellemacdowall.habot.MainActivity
import com.isabellemacdowall.habot.Notifier
import com.isabellemacdowall.habot.Poses
import com.isabellemacdowall.habot.Reminder
import com.isabellemacdowall.habot.Scheduler
import com.isabellemacdowall.habot.Settings
import com.isabellemacdowall.habot.Store

const val RELEASES_URL = "https://github.com/isabellemacdowall-prog/Planner2027/releases/latest"

private val FEED_COLORS = listOf(0xFFB23F69, 0xFF8A5CC7, 0xFFE0915A, 0xFF4F9A8A, 0xFF5B7FD1, 0xFFC7A33A).map { it.toInt() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(act: MainActivity, rev: Int, onBack: () -> Unit) {
    val p = LocalPal.current
    val s = remember(rev) { Store.settings(act) }
    val reminders = remember(rev) { Store.reminders(act) }
    val feeds = remember(rev) { Store.feeds(act) }
    val devCals = remember(rev) { Calendars.deviceCalendars(act) }
    fun set(n: Settings) { Store.saveSettings(act, n); act.bump() }

    var editReminder by remember { mutableStateOf<Reminder?>(null) }
    var editFeed by remember { mutableStateOf<Feed?>(null) }
    var addHabit by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            act.contentResolver.openOutputStream(uri)?.use { it.write(Store.export(act).toByteArray()) }
            Toast.makeText(act, "Saved your backup", Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(act, "Couldn't save the backup", Toast.LENGTH_LONG).show() }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val text = act.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: ""
            val n = Store.import(act, text)
            Scheduler.scheduleAll(act); act.bump()
            Toast.makeText(act, "Imported $n days", Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(act, "That file isn't a Habot backup", Toast.LENGTH_LONG).show() }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill("‹ Back", onClick = onBack)
                Spacer(Modifier.width(12.dp))
                Text("Settings", color = p.ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 26.sp)
            }
        }

        // ---------- Reminders ----------
        item {
            Glass {
                Heading("Reminders")
                if (!Notifier.canPost(act)) {
                    Spacer(Modifier.height(6.dp))
                    Text("Notifications are off for Habot.", color = p.accent, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    Pill("Allow notifications", filled = true) { act.requestNotifications() }
                }
                if (!Scheduler.canExact(act) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(Modifier.height(6.dp))
                    Text("Reminders may arrive a few minutes late until you allow exact alarms.", color = p.soft, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    Pill("Allow exact alarms") {
                        runCatching { act.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + act.packageName))) }
                    }
                }
                reminders.sortedBy { it.hour * 60 + it.minute }.forEach { r ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { editReminder = r }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("%d:%02d %s · %s".format(if (r.hour % 12 == 0) 12 else r.hour % 12, r.minute, if (r.hour < 12) "am" else "pm", r.label), color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(if (r.onlyIfNotLogged) "Only if nothing's logged" else "Every day", color = p.soft, fontSize = 14.sp)
                        }
                        Switch(checked = r.enabled, onCheckedChange = { on ->
                            val list = reminders.map { if (it.id == r.id) it.copy(enabled = on) else it }
                            Store.saveReminders(act, list); Scheduler.scheduleOne(act, r.copy(enabled = on)); act.bump()
                        })
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Add reminder", filled = true) {
                        editReminder = Reminder((reminders.maxOfOrNull { it.id } ?: 0) + 1, "", 19, 0, true, true, "")
                    }
                    Pill("Send a test") { Notifier.test(act) }
                }
            }
        }

        // ---------- Calendar feeds ----------
        item {
            Glass {
                Heading("Calendar feeds")
                Text("Paste a calendar's secret iCal address. It stays on this phone only.", color = p.soft, fontSize = 14.sp)
                feeds.forEach { f ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { editFeed = f }, verticalAlignment = Alignment.CenterVertically) {
                        Dot(Color(f.color), Modifier.size(12.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name, color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(modeName(f.mode) + " · " + Store.feedStatus(act, f.id), color = p.soft, fontSize = 13.sp, maxLines = 2)
                        }
                        Switch(checked = f.enabled, onCheckedChange = { on ->
                            Store.saveFeeds(act, feeds.map { if (it.id == f.id) it.copy(enabled = on) else it }); act.bump()
                        })
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Add a feed", filled = true) {
                        editFeed = Feed("f" + System.currentTimeMillis().toString(36), "", "", FEED_COLORS[feeds.size % FEED_COLORS.size])
                    }
                    if (feeds.isNotEmpty()) Pill("Refresh now") {
                        Toast.makeText(act, "Syncing…", Toast.LENGTH_SHORT).show()
                        act.refreshFeeds { n -> Toast.makeText(act, "$n of ${feeds.count { it.enabled }} synced", Toast.LENGTH_SHORT).show() }
                    }
                }
            }
        }

        // ---------- Phone calendars ----------
        item {
            Glass {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Heading("Phone calendars")
                        Text("Calendars already synced to this phone", color = p.soft, fontSize = 14.sp)
                    }
                    Switch(checked = s.deviceCalendarsOn, onCheckedChange = { set(s.copy(deviceCalendarsOn = it)) })
                }
                if (s.deviceCalendarsOn) {
                    if (!Calendars.hasPermission(act)) {
                        Spacer(Modifier.height(8.dp))
                        Pill("Allow calendar access", filled = true) { act.requestCalendar() }
                    }
                    devCals.forEach { c ->
                        val mode = s.deviceModes[c.id] ?: Calendars.defaultModeFor(c.name)
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Dot(Color(c.color or 0xFF000000.toInt()), Modifier.size(12.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(c.name, color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                if (c.account.isNotBlank() && c.account != c.name) Text(c.account, color = p.soft, fontSize = 13.sp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Choice(MODES, mode) { m -> set(s.copy(deviceModes = s.deviceModes + (c.id to m))) }
                    }
                }
            }
        }

        // ---------- Habits ----------
        item {
            Glass {
                Heading("Habits and goals")
                Spacer(Modifier.height(8.dp))
                NumberField("Water goal (ml)", s.waterGoal) { set(s.copy(waterGoal = it.coerceIn(100, 9000))) }
                NumberField("Water step (ml)", s.waterStep) { set(s.copy(waterStep = it.coerceIn(50, 2000))) }
                NumberField("Walking goal (min)", s.walkGoal) { set(s.copy(walkGoal = it.coerceIn(1, 600))) }
                NumberField("Walking step (min)", s.walkStep) { set(s.copy(walkStep = it.coerceIn(1, 120))) }
                SwitchRow("Workout", s.workoutOn) { set(s.copy(workoutOn = it)) }
                SwitchRow("Mood", s.moodOn) { set(s.copy(moodOn = it)) }
                s.habits.forEach { h ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.name, color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(if (h.type == "check") "Done or not" else "Goal ${h.goal} ${h.unit}, steps of ${h.step}", color = p.soft, fontSize = 13.sp)
                        }
                        Pill("Remove") { set(s.copy(habits = s.habits.filter { it.id != h.id })) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Pill("Add a habit", filled = true) { addHabit = true }
                Spacer(Modifier.height(8.dp))
                TextSetting("Your name", s.name) { set(s.copy(name = it.trim().ifBlank { "you" })) }
            }
        }

        // ---------- Habot ----------
        item {
            Glass {
                Heading("Habot")
                SwitchRow("In the habits widget", s.habotHabits) { set(s.copy(habotHabits = it)) }
                SwitchRow("In the run sheet widget", s.habotRunSheet) { set(s.copy(habotRunSheet = it)) }
                SwitchRow("In notifications", s.habotInNotifications) { set(s.copy(habotInNotifications = it)) }
                SwitchRow("Hide poses with jumbled signs", s.skipGarbled) { set(s.copy(skipGarbled = it)) }
                Spacer(Modifier.height(8.dp))
                Text("How pushy", color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Choice(listOf(0 to "Gentle", 1 to "Normal", 2 to "Full Duolingo"), s.pushiness) { set(s.copy(pushiness = it)) }
                Spacer(Modifier.height(12.dp))
                Text("Habot's world", color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Choice(listOf("split" to "Neon by day, space at night", "neon" to "Neon sunset", "space" to "Space camp", "random" to "Random each day"), s.world) { set(s.copy(world = it)) }
                Spacer(Modifier.height(12.dp))
                Text("Holiday outfits", color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Poses.HOLIDAYS.forEach { (key, label) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable {
                        set(s.copy(holidays = if (key in s.holidays) s.holidays - key else s.holidays + key))
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = key in s.holidays, onCheckedChange = { on -> set(s.copy(holidays = if (on) s.holidays + key else s.holidays - key)) })
                        Text(label, color = p.ink, fontSize = 15.sp)
                    }
                }
                TextSetting("Your birthday (MM-DD, e.g. 07-14)", s.birthday) { v ->
                    val ok = Regex("^\\d{2}-\\d{2}$").matches(v.trim()) || v.isBlank()
                    if (ok) set(s.copy(birthday = v.trim())) else Toast.makeText(act, "Use MM-DD, like 07-14", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // ---------- Appearance ----------
        item {
            Glass {
                Heading("Appearance")
                Spacer(Modifier.height(8.dp))
                Choice(listOf("system" to "Follow phone", "light" to "Rose glass", "dark" to "Midnight bloom"), s.appearance) { set(s.copy(appearance = it)) }
            }
        }

        // ---------- Data ----------
        item {
            Glass {
                Heading("Data")
                Text("Backups hold your check-ins, settings and reminders. Feed addresses are left out.", color = p.soft, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Export backup", filled = true) { exporter.launch("habot-backup-${java.time.LocalDate.now()}.json") }
                    Pill("Import backup") { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }
                    Pill("Reset today") { Store.resetDay(act); act.bump() }
                    Pill("Clear everything") { confirmClear = true }
                }
            }
        }

        // ---------- About ----------
        item {
            Glass {
                Heading("About")
                val v = runCatching { act.packageManager.getPackageInfo(act.packageName, 0).versionName }.getOrNull() ?: "?"
                Text("Habot Planner $v", color = p.ink, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                Pill("Latest download") { runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL))) } }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    editReminder?.let { r ->
        ReminderDialog(r, isNew = reminders.none { it.id == r.id }, onDismiss = { editReminder = null },
            onSave = { n ->
                val list = if (reminders.any { it.id == n.id }) reminders.map { if (it.id == n.id) n else it } else reminders + n
                Store.saveReminders(act, list); Scheduler.scheduleOne(act, n); act.bump(); editReminder = null
            },
            onDelete = {
                Store.saveReminders(act, reminders.filter { it.id != r.id }); Scheduler.cancel(act, r.id); act.bump(); editReminder = null
            })
    }
    editFeed?.let { f ->
        FeedDialog(f, isNew = feeds.none { it.id == f.id }, onDismiss = { editFeed = null },
            onSave = { n ->
                Store.saveFeeds(act, if (feeds.any { it.id == n.id }) feeds.map { if (it.id == n.id) n else it } else feeds + n)
                editFeed = null; act.refreshFeeds()
            },
            onDelete = {
                Store.saveFeeds(act, feeds.filter { it.id != f.id }); Calendars.deleteFeedCache(act, f.id); act.bump(); editFeed = null
            })
    }
    if (addHabit) HabitDialog(onDismiss = { addHabit = false }) { h -> set(s.copy(habits = s.habits + h)); addHabit = false }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear everything?") },
        text = { Text("This deletes every check-in, setting, reminder and feed on this phone. It can't be undone unless you have a backup.") },
        confirmButton = { TextButton(onClick = { Store.clearAll(act); Scheduler.scheduleAll(act); act.bump(); confirmClear = false }) { Text("Clear everything") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

private val MODES = listOf("show" to "Show", "summary" to "Summary", "hide" to "Hide")
private fun modeName(m: String) = MODES.firstOrNull { it.first == m }?.second ?: "Show"

@Composable
private fun SwitchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = p.ink, fontSize = 16.sp)
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun NumberField(label: String, value: Int, onDone: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { t -> text = t.filter { it.isDigit() }.take(5) },
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Pill("Save", enabled = text != value.toString() && text.toIntOrNull() != null) { text.toIntOrNull()?.let(onDone) }
    }
}

@Composable
private fun TextSetting(label: String, value: String, onSave: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value = text, onValueChange = { text = it.take(60) }, label = { Text(label) }, singleLine = true, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Pill("Save", enabled = text != value) { onSave(text) }
    }
}

@Composable
private fun ReminderDialog(r: Reminder, isNew: Boolean, onDismiss: () -> Unit, onSave: (Reminder) -> Unit, onDelete: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var label by remember { mutableStateOf(r.label) }
    var message by remember { mutableStateOf(r.message) }
    var hour by remember { mutableStateOf(r.hour) }
    var minute by remember { mutableStateOf(r.minute) }
    var only by remember { mutableStateOf(r.onlyIfNotLogged) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New reminder" else "Edit reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(label, { label = it.take(40) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(message, { message = it.take(140) }, label = { Text("Message") }, modifier = Modifier.fillMaxWidth())
                Pill("Time: %d:%02d %s".format(if (hour % 12 == 0) 12 else hour % 12, minute, if (hour < 12) "am" else "pm")) {
                    TimePickerDialog(ctx, { _, h, m -> hour = h; minute = m }, hour, minute, false).show()
                }
                Row(Modifier.fillMaxWidth().clickable { only = !only }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = only, onCheckedChange = { only = it })
                    Text("Only if nothing's logged yet")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = label.isNotBlank(), onClick = {
                onSave(r.copy(label = label.trim(), message = message.trim().ifBlank { "Time to check in with Habot." }, hour = hour, minute = minute, onlyIfNotLogged = only))
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeedDialog(f: Feed, isNew: Boolean, onDismiss: () -> Unit, onSave: (Feed) -> Unit, onDelete: () -> Unit) {
    val p = LocalPal.current
    var name by remember { mutableStateOf(f.name) }
    var url by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(f.color) }
    var mode by remember { mutableStateOf(f.mode) }
    val finalUrl = if (url.isBlank()) f.url else url.trim()
    val valid = name.isNotBlank() && Regex("^(https|webcal)://\\S+$", RegexOption.IGNORE_CASE).matches(finalUrl)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add a calendar feed" else "Edit feed") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(30) }, label = { Text("Name, e.g. Work") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    url, { url = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (isNew) "Secret iCal address" else "New address (leave empty to keep)") },
                    placeholder = { Text("https://…/basic.ics") },
                    visualTransformation = PasswordVisualTransformation(),
                )
                Text("Colour", color = p.soft, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FEED_COLORS.forEach { c ->
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                                .border(if (c == color) 3.dp else 0.dp, p.ink, CircleShape)
                                .clickable { color = c },
                        )
                    }
                }
                Text("Show on the run sheet as", color = p.soft, fontSize = 14.sp)
                Choice(MODES, mode) { mode = it }
                if (url.isNotBlank() && !valid) Text("That doesn't look like an iCal address (https:// or webcal://).", color = p.accent, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onSave(f.copy(name = name.trim(), url = finalUrl, color = color, mode = mode)) }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun HabitDialog(onDismiss: () -> Unit, onAdd: (Habit) -> Unit) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("check") }
    var goal by remember { mutableStateOf("1") }
    var step by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a habit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(30) }, label = { Text("Name, e.g. Stretch") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Choice(listOf("check" to "Done or not", "count" to "Count to a goal"), type) { type = it }
                if (type == "count") {
                    OutlinedTextField(goal, { goal = it.filter(Char::isDigit).take(4) }, label = { Text("Daily goal") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(step, { step = it.filter(Char::isDigit).take(4) }, label = { Text("Each tap adds") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(unit, { unit = it.take(12) }, label = { Text("Unit, e.g. pages") }, singleLine = true)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onAdd(Habit("h" + System.currentTimeMillis().toString(36), name.trim(), type, (goal.toIntOrNull() ?: 1).coerceAtLeast(1), (step.toIntOrNull() ?: 1).coerceAtLeast(1), unit.trim()))
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
