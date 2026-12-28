package app.somedaybox.ui

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import app.somedaybox.Alerts
import app.somedaybox.MainActivity
import app.somedaybox.R
import app.somedaybox.RecordTile
import app.somedaybox.Store
import app.somedaybox.core.CheckIn
import app.somedaybox.core.DueText
import app.somedaybox.core.Item
import app.somedaybox.core.Kind
import app.somedaybox.core.NudgeFrequency
import app.somedaybox.core.Repeats
import app.somedaybox.core.Step
import app.somedaybox.core.Tidy
import app.somedaybox.core.newId
import app.somedaybox.someday
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.delay

// Shared bits

@Composable
private fun Header(title: String, action: String = "Close", onAction: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f).semantics { heading() }, style = display(26))
    TextButton(onAction) { Text(action, fontWeight = FontWeight.Bold) }
}

@Composable
private fun Group(title: String?, foot: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp)) {
    if (title != null) Text(title, Modifier.padding(start = 6.dp).semantics { heading() }, style = display(17))
    Column(Modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 6.dp), content = content)
    if (foot != null) Text(foot, Modifier.padding(horizontal = 6.dp), colors.softInk, fontSize = 13.sp)
}

@Composable
private fun Line(label: String, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick) else Modifier).heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(vertical = 8.dp), fontSize = 16.sp)
        trailing()
    }

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Line(label, { onChange(!on) }) {
    Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = colors.accent, checkedThumbColor = colors.paper, uncheckedTrackColor = colors.paper))
}

@Composable
private fun <T> Choose(label: String, value: T, options: List<Pair<T, String>>, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Line(label, { open = true }) {
        Text(options.firstOrNull { it.first == value }?.second ?: "", color = colors.accent, fontWeight = FontWeight.SemiBold)
        DropdownMenu(open, { open = false }, containerColor = colors.card) { for ((v, name) in options) DropdownMenuItem({ Text(name, fontWeight = if (v == value) FontWeight.Bold else null) }, { open = false; onPick(v) }) }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(modifier.clip(CircleShape).background(if (on) colors.accent else colors.accent.copy(alpha = 0.14f))
    .clickable(role = Role.Button, onClick = onClick).semantics { selected = on }.heightIn(min = 44.dp).padding(horizontal = 14.dp), Alignment.Center) {
    Text(label, color = if (on) colors.paper else colors.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickTime(at: LocalTime, onClose: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(at.hour, at.minute, DueText.use24Hours)
    DatePickerDialog(onClose, { TextButton({ onClose(); onPick(LocalTime.of(state.hour, state.minute)) }) { Text("Set") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) { TimePicker(state) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickDate(at: LocalDate, onClose: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(at.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    DatePickerDialog(onClose, { TextButton({ onClose(); state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } }) { Text("Set") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } }) { DatePicker(state) }
}

@Composable
private fun Write(value: String, hint: String, style: TextStyle, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null, onChange: (String) -> Unit) = BasicTextField(value, onChange, modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 10.dp).semantics { contentDescription = hint },
    textStyle = style.copy(color = colors.ink), cursorBrush = SolidColor(colors.accent), singleLine = onDone != null, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default),
    keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }), decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, color = colors.softInk, style = style); inner() } })

// One task

@Composable
fun ItemSheet(id: String, store: Store, onClose: () -> Unit) {
    val item = store.item(id) ?: return LaunchedEffect(Unit) { onClose() }
    val visit = remember(id) { newId() } // everything changed in one visit is one undo
    var title by rememberSaveable(id) { mutableStateOf(item.text) }
    var notes by rememberSaveable(id) { mutableStateOf(item.notes ?: "") }
    var newStep by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf(false) }
    fun saveText() {
        val now = store.item(id) ?: return
        val clean = title.trim()
        if (clean.isEmpty() || clean == now.text && notes == (now.notes ?: "")) return
        store.edit(id, "Edited", visit) { it.copy(text = clean, notes = notes.ifBlank { null }) }
    }
    val save by rememberUpdatedState(::saveText)
    DisposableEffect(id) { onDispose { save() } }
    fun change(label: String, edit: (Item) -> Item) = store.edit(id, label, visit, edit)

    Sheet(onClose) {
        Header(item.kind?.label ?: "Task", onAction = onClose)
        Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 24.dp), Arrangement.spacedBy(18.dp)) {
            Group(null) {
                Write(title, "What is it?", display(22)) { title = it }
                Write(notes, "Notes", TextStyle(fontSize = 16.sp)) { notes = it }
            }
            Group("When") {
                val due = item.due
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                    for (p in DuePreset.all) {
                        val on = due?.toLocalDate() == p.date.toLocalDate()
                        Chip(p.label, on) { store.setDue(listOf(id), if (on) null else p.date, group = visit) }
                    }
                }
                Toggle("Deadline", due != null) { store.setDue(listOf(id), if (it) LocalDate.now().plusDays(1).atStartOfDay() else null, group = visit) }
                if (due != null) {
                    Line("Date", { date = true }) { Text(DueText.short(due, false), color = colors.accent, fontWeight = FontWeight.SemiBold) }
                    Toggle("At a set time", item.hasTime) { on -> change("Changed the time") { it.copy(hasTime = on, due = if (on) due.toLocalDate().atTime(9, 0) else due.toLocalDate().atStartOfDay()) } }
                    if (item.hasTime) Line("Time", { time = true }) { Text(DueText.time(due), color = colors.accent, fontWeight = FontWeight.SemiBold) }
                    Choose("Repeat", item.repeats, listOf<Pair<Repeats?, String>>(null to "Never") + Repeats.entries.map { it to it.label }) { r -> change("Changed the repeat") { it.copy(repeats = r) } }
                }
            }
            Group("Steps") {
                for (step in item.steps) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Checkbox) { change("Ticked a step") { it.copy(steps = it.steps.map { s -> if (s.id == step.id) s.copy(done = !s.done) else s }) } }.heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Icon(if (step.done) R.drawable.ic_check_circle else R.drawable.ic_circle, colors.accent)
                    Text(step.text, Modifier.weight(1f), if (step.done) colors.softInk else colors.ink, textDecoration = if (step.done) TextDecoration.LineThrough else null)
                    Icon(R.drawable.ic_close, colors.softInk, 18.dp, Modifier.clip(CircleShape).clickable { change("Deleted a step") { it.copy(steps = it.steps.filter { s -> s.id != step.id }) } }.padding(14.dp), "Delete ${step.text}")
                }
                Write(newStep, "Add a step", TextStyle(fontSize = 16.sp), onDone = {
                    val words = newStep.trim()
                    newStep = ""
                    if (words.isNotEmpty()) change("Added a step") { it.copy(steps = it.steps + Step(words)) }
                }) { newStep = it }
            }
            Group(null) {
                Choose("Type", item.kind, listOf<Pair<Kind?, String>>(null to "None") + Kind.entries.map { it to it.label }) { k -> change("Changed the type") { it.copy(kind = k) } }
                Choose("Effort", item.minutes, listOf<Pair<Int?, String>>(null to "Not sure") + Tidy.efforts.map { it to effort(it) }) { m -> change("Changed the effort") { it.copy(minutes = m) } }
            }
            Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
                WideButton("Delete", Modifier.weight(1f)) { onClose(); store.remove(setOf(id)) }
                WideButton("Mark done", Modifier.weight(1f), true) { saveText(); onClose(); store.finish(id) }
            }
        }
    }
    if (date) PickDate(item.due?.toLocalDate() ?: LocalDate.now(), { date = false }) { d -> change("Changed the date") { it.copy(due = d.atTime(it.due?.toLocalTime() ?: LocalTime.MIDNIGHT), todaySince = null) } }
    if (time) PickTime(item.due?.toLocalTime() ?: LocalTime.of(9, 0), { time = false }) { t -> change("Changed the time") { it.copy(due = it.due?.toLocalDate()?.atTime(t)) } }
}

// After recording

/** What was found in a recording, ready to check. */
@Composable
fun CaughtSheet(capture: String, store: Store, open: (String) -> Unit, onClose: () -> Unit) {
    val items = store.box.items.filter { it.capture == capture && it.doneAt == null }
    LaunchedEffect(items.isEmpty()) { if (items.isEmpty()) onClose() }
    var all by remember { mutableStateOf(false) }
    Sheet(onClose) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), Arrangement.spacedBy(14.dp)) {
            Text(if (items.size == 1) "Got it" else "Got ${items.size} things", Modifier.semantics { heading() }, style = display(32))
            store.box.question(capture)?.let { QuestionCard(it, store) }
            LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(items, { _, i -> i.id }) { n, item ->
                    val here = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { delay(n * 90L); here.animateTo(1f, spring(0.7f, 250f)) }
                    var menu by remember { mutableStateOf(false) }
                    Row(Modifier.graphicsLayer { alpha = here.value.coerceIn(0f, 1f); translationY = (1 - here.value) * 36.dp.toPx() }.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.card).clickable { open(item.id) }.padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Icon((item.kind ?: Kind.idea).icon, (item.kind ?: Kind.idea).color, 22.dp)
                        Column(Modifier.weight(1f)) {
                            Text(item.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            item.notes?.let { Text(it, color = colors.softInk, fontSize = 14.sp) }
                        }
                        Box {
                            Chip(item.due?.let { DueText.short(it, item.hasTime) } ?: "Add date", false) { menu = true }
                            DueMenu(menu, { menu = false }) { store.setDue(listOf(item.id), it) }
                        }
                    }
                }
            }
            if (items.size > 1) Box(Modifier.fillMaxWidth(), Alignment.Center) {
                TextButton({ all = true }) { Icon(R.drawable.ic_calendar, colors.accent, 18.dp); Text("  Same day for all", fontWeight = FontWeight.SemiBold) }
                DueMenu(all, { all = false }) { store.setDue(items.map { i -> i.id }, it) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WideButton(if (items.size == 1) "Delete" else "Delete all", Modifier.weight(1f)) { onClose(); store.remove(items.map { it.id }.toSet()) }
                WideButton("Looks good", Modifier.weight(1f), true, onClick = onClose)
            }
            if (items.any { it.said != null && it.text != Tidy.sentence(it.said) }) TextButton({ store.useOwnWords(capture) }, Modifier.fillMaxWidth()) { Text("Keep my exact words instead") }
        }
    }
}

// What now

/** Picks something that fits the time you have. */
@Composable
fun WhatNowSheet(store: Store, onClose: () -> Unit) {
    var minutes by remember { mutableStateOf<Int?>(30) }
    var position by remember { mutableIntStateOf(0) }
    val choices = store.box.choices(minutes, LocalDateTime.now())
    Sheet(onClose) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), Arrangement.spacedBy(16.dp)) {
            Text("How long have you got?", Modifier.semantics { heading() }, style = display(26))
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { for ((m, name) in listOf(5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "1 hr", null to "Any")) Chip(name, minutes == m) { minutes = m; position = 0 } }
            if (choices.isEmpty()) Column(Modifier.fillMaxWidth().heightIn(min = 260.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Nothing that short", style = display(22)); Text("Try a bit more time.", color = colors.softInk)
            } else {
                AnimatedContent(position to choices[position % choices.size], transitionSpec = { (scaleIn(spring(0.7f, 250f), 0.86f) + fadeIn()) togetherWith (slideOutHorizontally(tween(320)) { -it } + fadeOut(tween(320))) }, label = "pick") { (_, item) ->
                    Column(Modifier.fillMaxWidth().heightIn(min = 320.dp).background(Color((item.kind ?: Kind.idea).pastel), RoundedCornerShape(32.dp)).padding(24.dp), Arrangement.spacedBy(12.dp)) {
                        Icon((item.kind ?: Kind.idea).icon, OnRecord, 40.dp)
                        Spacer(Modifier.heightIn(min = 70.dp))
                        Text(item.text, color = OnRecord, style = display(32))
                        val lines = listOfNotNull(item.due?.let { "Due: " + DueText.short(it, item.hasTime) }, item.minutes?.let { "About " + effort(it) }, item.steps.firstOrNull { !it.done }?.let { "Start with: " + it.text })
                        Text(lines.joinToString("\n"), color = OnRecord, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WideButton("Another", Modifier.weight(1f), enabled = choices.size > 1) { position++ }
                    WideButton("I'll do it", Modifier.weight(1f), true) { store.setToday(choices[position % choices.size].id, true); onClose() }
                }
            }
        }
    }
}

// Done and deleted

@Composable
fun DoneSheet(store: Store, onClose: () -> Unit) {
    var selection by remember { mutableStateOf<Set<String>?>(null) }
    var emptying by remember { mutableStateOf(false) }
    val done = store.box.done
    val trash = store.box.trash.reversed()
    val all = (done.map { it.id } + trash.map { it.item.id }).toSet()
    val picked = selection.orEmpty() intersect all

    @Composable fun row(item: Item, detail: String, action: String, perform: () -> Unit) {
        val on = selection?.contains(item.id)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.card).then(if (on != null) Modifier.clickable { selection = selection!!.let { if (item.id in it) it - item.id else it + item.id } } else Modifier).semantics { if (on != null) selected = on }.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (on != null) Icon(if (on) R.drawable.ic_check_circle else R.drawable.ic_circle, if (on) colors.accent else colors.softInk)
            Column(Modifier.weight(1f)) { Text(item.text, fontWeight = FontWeight.SemiBold); Text(detail, color = colors.softInk, fontSize = 13.sp) }
            if (on == null) TextButton(perform) { Text(action, fontWeight = FontWeight.SemiBold) }
        }
    }

    Sheet(onClose) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Done", Modifier.weight(1f).padding(start = 20.dp).semantics { heading() }, style = display(26))
            if (all.isNotEmpty()) TextButton({ selection = if (selection == null) emptySet() else null }) { Text(if (selection == null) "Select" else "Cancel", fontWeight = FontWeight.Bold) }
            TextButton(onClose, Modifier.padding(end = 8.dp)) { Text("Close", fontWeight = FontWeight.Bold) }
        }
        LazyColumn(Modifier.weight(1f, false).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
            if (all.isEmpty()) item { Text("Things you finish show up here.", Modifier.padding(24.dp), colors.softInk) }
            items(done, { it.id }) { row(it, "Done ${DueText.longDay(it.doneAt!!)}", "Put back") { store.reopen(it.id) } }
            if (trash.isNotEmpty()) {
                item { Text("Recently deleted", Modifier.padding(top = 14.dp).semantics { heading() }, style = display(18)) }
                items(trash, { "trash" + it.item.id }) { row(it.item, "Deleted ${DueText.longDay(it.removed)}", "Restore") { store.restore(it.item.id) } }
                if (selection == null) item { TextButton({ emptying = true }) { Icon(R.drawable.ic_delete, colors.late, 20.dp); Text("  Delete all of these forever", color = colors.late, fontWeight = FontWeight.SemiBold) } }
                item { Text("Kept for 30 days, then deleted forever.", color = colors.softInk, fontSize = 13.sp) }
            }
        }
        if (selection != null) Box(Modifier.padding(16.dp)) { SelectBar(picked, all, { selection = if (it) all else emptySet() }, { store.erase(picked); selection = null }, null) }
    }
    if (emptying) Sure("Empty Recently deleted?", "This can't be undone.", "Delete ${trash.size} forever", onYes = { store.erase(trash.map { it.item.id }.toSet()) }) { emptying = false }
}

// Settings

@Composable
fun SettingsSheet(activity: MainActivity, store: Store, onClose: () -> Unit) {
    val box = store.box
    var nudgeTime by remember { mutableStateOf(false) }
    var eveningTime by remember { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(Alerts.allowed(activity)) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) { delay(1000); allowed = Alerts.allowed(activity) } } // may be changed in the phone's settings
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to: Uri? ->
        if (to != null) backupMessage = runCatching { activity.contentResolver.openOutputStream(to, "wt")!!.use { it.write(store.box.json().encodeToByteArray()) }; "Backup saved." }.getOrElse { "Couldn't save a backup there." }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from: Uri? ->
        if (from != null) backupMessage = runCatching { store.merge(activity.contentResolver.openInputStream(from)!!.use { it.readBytes().decodeToString() }); "Backup added to your list." }.getOrElse { "That file couldn't be read as a Someday backup." }
    }
    Sheet(onClose) {
        Header("Settings", onAction = onClose)
        Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 28.dp), Arrangement.spacedBy(20.dp)) {
            Group("Theme") { Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) { for (l in Look.entries) Chip(l.label, activity.look == l, Modifier.weight(1f)) { activity.choose(l) } } }
            Group("Quick ways in") { LockScreenChoices(activity) }
            Group("Reminders", testMessage ?: "Nudges are for things with no date. Deadlines remind you the evening before and at 9 that morning, or an hour before a set time.") {
                if (!allowed) Line("Notifications are off", { notificationSettings(activity) }) { Text("Turn on", color = colors.late, fontWeight = FontWeight.Bold) }
                Choose("Nudge me", box.frequency, NudgeFrequency.entries.map { it to it.label }) { f -> store.settings { it.frequency = f } }
                if (box.frequency != NudgeFrequency.never) Line("Nudge at", { nudgeTime = true }) { TimeText(box.nudgeHour, box.nudgeMinute) }
                Line("Send a test nudge", {
                    val item = store.someday.lastOrNull() ?: store.comingUp.firstOrNull() ?: store.today.firstOrNull()
                    testMessage = if (!allowed) "Notifications are off. Turn them on first." else if (item == null) "Add something first." else { Alerts.nudge(activity, item); "Sent. Pull down from the top to see it." }
                })
            }
            Group("Evening check-in", "Asks how the day went if anything's left. Tap it and say what you did.") {
                Toggle("Ask in the evening", box.checkIn.on) { on -> store.settings { it.checkIn = it.checkIn.copy(on = on) } }
                if (box.checkIn.on) Line("Ask at", { eveningTime = true }) { TimeText(box.checkIn.hour, box.checkIn.minute) }
            }
            Group("Things you can say", "If two tasks could match, you'll be asked which one. Undo works on all of these.") { for (s in listOf("I called the dentist and bought the milk", "Move the gym to Friday", "Forget about the desk")) Line("\u201C$s\u201D") }
            Group("Privacy") {
                Text("Your list stays on this phone. This app has no internet access, no account and no tracking.", Modifier.padding(vertical = 8.dp))
                Text(if (activity.someday.recorder.usesPhoneOnly) "Speech is turned into text on this phone." else "Speech is turned into text by your phone's own speech service, usually Google's. Depending on your phone, it may send the sound to its maker.", Modifier.padding(bottom = 8.dp))
                if (activity.someday.recorder.canDownload) Line("Download English to keep speech on this phone", { activity.someday.recorder.download() }) { Icon(R.drawable.ic_add, colors.accent) }
            }
            Group("Backup", backupMessage) {
                Line("Save a backup", { save.launch("Someday backup.json") })
                Line("Bring in a backup", { load.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
            }
        }
    }
    if (nudgeTime) PickTime(LocalTime.of(box.nudgeHour, box.nudgeMinute), { nudgeTime = false }) { t -> store.settings { it.nudgeHour = t.hour; it.nudgeMinute = t.minute } }
    if (eveningTime) PickTime(LocalTime.of(box.checkIn.hour, box.checkIn.minute), { eveningTime = false }) { t -> store.settings { it.checkIn = CheckIn(true, t.hour, t.minute) } }
}

@Composable
private fun TimeText(hour: Int, minute: Int) = Text(DueText.time(LocalDate.now().atTime(hour, minute)), color = colors.accent, fontWeight = FontWeight.SemiBold)

private fun notificationSettings(activity: MainActivity) = activity.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))

@Composable
private fun LockScreenChoices(activity: MainActivity) {
    var on by remember { mutableStateOf(activity.someday.prefs.getBoolean("lockMic", false)) }
    Toggle("Keep a mic on the lock screen", on) { on = it; activity.someday.prefs.edit { putBoolean("lockMic", it) }; Alerts.showMic(activity) }
    Text("A quiet notification that stays there. Tap it and talk, no unlocking needed.", Modifier.padding(bottom = 8.dp), colors.softInk, fontSize = 14.sp)
    if (Build.VERSION.SDK_INT >= 33) Line("Add a mic to Quick Settings", {
        activity.getSystemService(StatusBarManager::class.java).requestAddTileService(ComponentName(activity, RecordTile::class.java), activity.getString(R.string.record),
            android.graphics.drawable.Icon.createWithResource(activity, R.drawable.ic_mic), activity.mainExecutor) {}
    }) { Icon(R.drawable.ic_add, colors.accent) }
    else Text("Or swipe down twice from the top, tap the pencil, and drag in Record a thought.", Modifier.padding(bottom = 8.dp), colors.softInk, fontSize = 14.sp)
    val widgets = android.appwidget.AppWidgetManager.getInstance(activity)
    if (widgets?.isRequestPinAppWidgetSupported == true) Line("Add the Up next widget", { widgets.requestPinAppWidget(ComponentName(activity, app.somedaybox.UpNextWidget::class.java), null, null) }) { Icon(R.drawable.ic_add, colors.accent) }
}

// First time

@Composable
fun WelcomeScreen(activity: MainActivity, onClose: () -> Unit) {
    var asked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked = true; activity.someday.recorder.checkSpeech(offerDownload = true) }
    BackHandler {}
    Box(Modifier.fillMaxSize().background(colors.paper).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(18.dp)) {
            ThoughtBox(if (asked) Stage.Caught else Stage.Listening, 5, 0.3f, 170.dp, Modifier.align(Alignment.CenterHorizontally))
            Text(if (asked) "Put the mic within reach" else "Just say it", Modifier.semantics { heading() }, style = display(34))
            if (asked) {
                Column(Modifier.background(colors.card, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 6.dp)) { LockScreenChoices(activity) }
                Text("You can change these later in Settings.", color = colors.softInk)
                WideButton("Start", main = true) { activity.someday.prefs.edit { putBoolean("welcomed", true) }; onClose() }
            } else {
                Text("Talk the way you think. Someday splits it into separate tasks, spots the deadlines, and reminds you in time.", fontSize = 17.sp)
                Text("Things with no date are fine too. They wait quietly, and now and then you get a gentle nudge.", fontSize = 17.sp)
                Text("Someday needs the microphone to hear you and notifications to remind you. Your list stays on this phone.", fontSize = 17.sp)
                WideButton("Allow access", main = true) { ask.launch(listOfNotNull(Manifest.permission.RECORD_AUDIO, if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null).toTypedArray()) }
            }
        }
    }
}
