package app.somedaybox.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.somedaybox.MainActivity
import app.somedaybox.R
import app.somedaybox.Recorder
import app.somedaybox.Store
import app.somedaybox.core.DueText
import app.somedaybox.core.Item
import app.somedaybox.core.Kind
import app.somedaybox.someday
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What's open on top of the list. */
sealed interface Page {
    data class One(val id: String) : Page
    data class Caught(val capture: String) : Page
    data object WhatNow : Page
    data object Done : Page
    data object Settings : Page
    data object Welcome : Page
}

fun effort(minutes: Int) = if (minutes < 60) "$minutes min" else "${minutes / 60} hr"

@Composable
fun HomeScreen(activity: MainActivity) {
    val store = activity.someday.store
    val recorder = activity.someday.recorder
    var filter by rememberSaveable { mutableStateOf<Kind?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    /** Null when not selecting. */
    var selection by remember { mutableStateOf<Set<String>?>(null) }
    val feel = LocalHapticFeedback.current

    fun shown(items: List<Item>) = items.filter { i -> (filter == null || i.kind == filter) && (search.isBlank() || listOf(i.text, i.notes, i.said).any { it?.contains(search.trim(), true) == true }) }
    val today = shown(store.today)
    val soon = shown(store.comingUp)
    val whenever = shown(store.someday)
    // Only what's on screen counts, so a filter never hides something about to be deleted.
    val visible = (today + soon + whenever).map { it.id }.toSet()
    val picked = selection.orEmpty() intersect visible

    LaunchedEffect(recorder.captured) { recorder.captured?.let { activity.page = Page.Caught(it); recorder.captured = null } }
    LaunchedEffect(recorder.phase) { if (recorder.phase == Recorder.Phase.Listening) feel.performHapticFeedback(HapticFeedbackType.LongPress) }
    BackHandler(selection != null) { selection = null }

    val insets = WindowInsets.safeDrawing.asPaddingValues()
    Box(Modifier.fillMaxSize().background(colors.paper)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, insets.calculateTopPadding() + 4.dp, 16.dp, insets.calculateBottomPadding() + 150.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("top") { TopBar(activity, store, selection != null, visible.isNotEmpty(), { selection = emptySet() }, { selection = null }) }
            if (store.problem != null) item("problem") { Text(store.problem!!, color = colors.late, fontWeight = FontWeight.SemiBold) }
            item("search") { Field(search, { search = it }, "Search", R.drawable.ic_search, Modifier.fillMaxWidth()) }
            item("summary") { Summary(store) }
            store.box.openQuestion?.let { q -> item("question" + q.id) { QuestionCard(q, store, Modifier.animateItem()) } }
            val kinds = Kind.entries.filter { k -> (store.today + store.comingUp + store.someday).any { it.kind == k } }
            if (kinds.size > 1) item("filters") {
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { for (k in kinds) Filter(k, filter == k) { filter = if (filter == k) null else k } }
            }
            val pick: (String) -> Unit = { id -> selection = selection?.let { if (id in it) it - id else it + id } }
            section("Today", today, selection, pick, store, activity)
            section("Coming up", soon, selection, pick, store, activity)
            section("Whenever", whenever, selection, pick, store, activity)
            if (visible.isEmpty()) item("empty") {
                val clear = search.isBlank() && filter == null
                Column(Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                    ThoughtBox(if (clear) Stage.Shut else Stage.Missed, 0, 0f, 130.dp)
                    Text(if (clear) "Nothing on your mind?" else "Nothing matches", style = display(22))
                    Text(if (clear) "Tap the mic and just talk. Say several things at once, with dates or without." else "Try another word or filter.", color = colors.softInk, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        // Solid behind the bar, so the list never shows through it.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to colors.paper.copy(alpha = 0f), 0.22f to colors.paper)).navigationBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
            if (selection != null) SelectBar(picked, visible, { selection = if (it) visible else emptySet() }, { store.erase(picked); selection = null }) { store.remove(picked); selection = null }
            else { UndoBar(store); CaptureBar(activity, store) }
        }
        Reveal(recorder.phase != Recorder.Phase.Idle && activity.someday.recorder.let { it.startedAt > 0 }) { RecordingView(recorder) }
    }

    when (val page = activity.page) {
        is Page.One -> ItemSheet(page.id, store) { if (activity.page == page) activity.page = null }
        is Page.Caught -> CaughtSheet(page.capture, store, { activity.page = Page.One(it) }) { if (activity.page == page) activity.page = null }
        Page.WhatNow -> WhatNowSheet(store) { activity.page = null }
        Page.Done -> DoneSheet(store) { activity.page = null }
        Page.Settings -> SettingsSheet(activity, store) { activity.page = null }
        Page.Welcome -> WelcomeScreen(activity) { activity.page = null }
        null -> {}
    }
    recorder.error?.let { AlertDialog({ recorder.error = null }, { TextButton({ recorder.error = null }) { Text("OK") } }, text = { Text(it, fontSize = 16.sp) }, containerColor = colors.card) }
}

/** Opens the recording screen out of the mic button, and closes it back in. */
@Composable
private fun Reveal(on: Boolean, content: @Composable () -> Unit) {
    val part = remember { Animatable(0f) }
    LaunchedEffect(on) { part.animateTo(if (on) 1f else 0f, tween(if (on) 480 else 380)) }
    if (on || part.value > 0f) Box(Modifier.fillMaxSize().graphicsLayer { clip = part.value < 1f; shape = CircleFromMic(part.value) }) { content() }
}

private class CircleFromMic(val part: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = with(density) {
        val at = Offset(size.width - 48.dp.toPx(), size.height - 74.dp.toPx())
        Outline.Generic(Path().apply { addOval(Rect(at, hypot(size.width, size.height) * part)) })
    }
}

@Composable
private fun TopBar(activity: MainActivity, store: Store, selecting: Boolean, any: Boolean, select: () -> Unit, stop: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Someday", Modifier.weight(1f).semantics { heading() }, style = display(34))
        if (selecting) { TextButton(stop) { Text("Cancel", fontWeight = FontWeight.Bold) }; return@Row }
        IconButton({ store.undo() }, enabled = store.history.isNotEmpty()) { Icon(R.drawable.ic_undo, colors.accent.copy(alpha = if (store.history.isEmpty()) 0.35f else 1f), label = "Undo") }
        Box {
            IconButton({ menu = true }) { Icon(R.drawable.ic_more, colors.accent, label = "More") }
            DropdownMenu(menu, { menu = false }, containerColor = colors.card) {
                store.history.lastOrNull()?.let { Text("Last change: ${it.label}", Modifier.padding(horizontal = 12.dp, vertical = 8.dp).size(width = 220.dp, height = 40.dp), colors.softInk, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                DropdownMenuItem({ Text("Select") }, { menu = false; select() }, leadingIcon = { Icon(R.drawable.ic_checklist) }, enabled = any)
                DropdownMenuItem({ Text("Done and deleted") }, { menu = false; activity.page = Page.Done }, leadingIcon = { Icon(R.drawable.ic_check_circle) })
                DropdownMenuItem({ Text("Settings") }, { menu = false; activity.page = Page.Settings }, leadingIcon = { Icon(R.drawable.ic_settings) })
            }
        }
    }
}

@Composable
private fun Summary(store: Store) {
    val late = store.today.count(store::isLate)
    val left = store.today.size
    val parts = listOfNotNull(if (late > 0) "$late late" else null, if (left - late > 0) "${left - late} for today" else null, if (store.doneThisWeek > 0) "${store.doneThisWeek} done this week" else null)
    Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        DayRing(store.doneToday, left)
        Text(if (left == 0 && store.doneToday > 0) "All done for today" else if (parts.isEmpty()) "Nothing pressing today" else parts.joinToString(", "), color = colors.softInk, fontSize = 16.sp)
    }
}

@Composable
private fun Filter(kind: Kind, on: Boolean, onClick: () -> Unit) {
    val back by animateColorAsState(if (on) kind.color else colors.card, label = "filter")
    val size by animateFloatAsState(if (on) 1.04f else 1f, spring(0.5f, 400f), label = "filter")
    Row(Modifier.scale(size).clip(CircleShape).background(back).clickable(role = Role.Button, onClick = onClick).semantics { selected = on }.heightIn(min = 44.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(kind.icon, if (on) colors.paper else kind.color, 17.dp)
        Text(kind.label, color = if (on) colors.paper else colors.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

private fun LazyListScope.section(name: String, items: List<Item>, selection: Set<String>?, pick: (String) -> Unit, store: Store, activity: MainActivity) {
    if (items.isEmpty()) return
    item(name) { Text(name, Modifier.padding(top = 14.dp).animateItem().semantics { heading() }, style = display(20)) }
    items(items, { it.id }) { ItemRow(it, selection?.contains(it.id), { pick(it.id) }, store, { activity.page = Page.One(it.id) }, Modifier.animateItem()) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(item: Item, picked: Boolean?, pick: () -> Unit, store: Store, open: () -> Unit, modifier: Modifier) {
    val feel = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var ticked by remember(item.due, item.doneAt) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var dates by remember { mutableStateOf(false) }
    val state = rememberSwipeToDismissBoxState()
    val tint = (item.kind ?: Kind.idea).color
    val shape = RoundedCornerShape(20.dp)
    SwipeToDismissBox(state, {
        val done = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
        if (state.dismissDirection != SwipeToDismissBoxValue.Settled) Row(Modifier.fillMaxSize().clip(shape).background(if (done) Color(0xFF7A2A5C) else Color(0xFFB3260A)).padding(horizontal = 22.dp), if (done) Arrangement.Start else Arrangement.End, Alignment.CenterVertically) {
            Icon(if (done) R.drawable.ic_check else R.drawable.ic_delete, Color.White, 26.dp)
        }
    }, modifier, gesturesEnabled = picked == null && !ticked, onDismiss = { way ->
        feel.performHapticFeedback(HapticFeedbackType.LongPress)
        if (way == SwipeToDismissBoxValue.StartToEnd) store.finish(item.id) else store.remove(setOf(item.id))
        scope.launch { state.snapTo(SwipeToDismissBoxValue.Settled) } // a repeating task stays on the list
    }) {
        Row(Modifier.fillMaxWidth().clip(shape).background(colors.card).then(if (picked == true) Modifier.border(2.dp, colors.accent, shape) else Modifier)
            .combinedClickable(onClick = { if (picked != null) pick() else open() }, onLongClick = { if (picked == null) menu = true }).semantics { if (picked != null) selected = picked }
            .padding(horizontal = 10.dp, vertical = 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (picked != null) Icon(if (picked) R.drawable.ic_check_circle else R.drawable.ic_circle, if (picked) colors.accent else colors.softInk, 26.dp)
            Tick(item, ticked, tint, picked == null) {
                if (ticked) return@Tick
                ticked = true
                feel.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch { delay(620); store.finish(item.id) }
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text(item.text, color = colors.ink.copy(alpha = if (ticked) 0.5f else 1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp, textDecoration = if (ticked) TextDecoration.LineThrough else null)
                Details(item, store.isLate(item))
            }
            Box {
                DropdownMenu(menu, { menu = false }, containerColor = colors.card) {
                    val isToday = item.todaySince != null
                    DropdownMenuItem({ Text(if (isToday) "Take out of Today" else "Do it today") }, { menu = false; store.setToday(item.id, !isToday) }, leadingIcon = { Icon(R.drawable.ic_sunny) })
                    DropdownMenuItem({ Text("Set a date") }, { menu = false; dates = true }, leadingIcon = { Icon(R.drawable.ic_calendar) })
                    DropdownMenuItem({ Text("Delete", color = colors.late) }, { menu = false; store.remove(setOf(item.id)) }, leadingIcon = { Icon(R.drawable.ic_delete, colors.late) })
                }
                DueMenu(dates, { dates = false }) { store.setDue(listOf(item.id), it) }
            }
        }
    }
}

@Composable
private fun Tick(item: Item, on: Boolean, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    val burst by animateFloatAsState(if (on) 1f else 0f, if (on) tween(500) else tween(0), label = "burst")
    val size by animateFloatAsState(if (on) 1.08f else 1f, spring(0.4f, 400f), label = "tick")
    val back by animateColorAsState(if (on) tint else tint.copy(alpha = 0.16f), label = "tick")
    val record = colors.record
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = "Finish ${item.text}" }, Alignment.Center) {
        if (burst > 0f && burst < 1f) Canvas(Modifier.size(40.dp).graphicsLayer { clip = false }) {
            for (i in 0 until 10) {
                val a = Math.toRadians(i * 36.0)
                val r = 8.dp.toPx() + 28.dp.toPx() * burst
                drawCircle(if (i % 2 == 0) tint else record, (if (i % 2 == 0) 3.5.dp else 2.5.dp).toPx(), center + Offset((sin(a) * r).toFloat(), (-cos(a) * r).toFloat()), 1 - burst)
            }
        }
        Box(Modifier.size(40.dp).scale(size).background(back, CircleShape), Alignment.Center) {
            AnimatedContent(on, transitionSpec = { (scaleIn(spring(0.5f, 500f)) + fadeIn()) togetherWith fadeOut(tween(80)) }, label = "tick") { Icon(if (it) R.drawable.ic_check else (item.kind ?: Kind.idea).icon, if (it) colors.paper else tint, 20.dp) }
        }
    }
}

@Composable
private fun Details(item: Item, late: Boolean) {
    val due = item.due
    if (due == null && item.steps.isEmpty() && item.minutes == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        @Composable fun bit(icon: Int, text: String, color: Color = colors.softInk, strong: Boolean = false) = Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, color, 14.dp)
            Text(text, color = color, fontSize = 13.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
        }
        if (due != null) bit(if (item.repeats == null) R.drawable.ic_calendar else R.drawable.ic_repeat, DueText.short(due, item.hasTime), if (late) colors.late else colors.accent, true)
        if (item.steps.isNotEmpty()) bit(R.drawable.ic_checklist, "${item.steps.count { it.done }}/${item.steps.size}")
        item.minutes?.let { bit(R.drawable.ic_clock, effort(it)) }
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, icon: Int?, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null) = BasicTextField(value, onChange,
    modifier.heightIn(min = 52.dp).background(colors.card, CircleShape).border(1.dp, colors.softInk.copy(alpha = 0.35f), CircleShape).padding(horizontal = 18.dp, vertical = 14.dp).semantics { contentDescription = hint },
    textStyle = TextStyle(colors.ink, 16.sp), cursorBrush = SolidColor(colors.accent), singleLine = true,
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = if (onDone == null) ImeAction.Search else ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
    decorationBox = { inner ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, colors.softInk, 20.dp)
            Box(Modifier.weight(1f)) { if (value.isEmpty()) Text(hint, color = colors.softInk, fontSize = 16.sp); inner() }
            if (icon != null && value.isNotEmpty()) Icon(R.drawable.ic_close, colors.softInk, 20.dp, Modifier.clickable { onChange("") }, "Clear")
        }
    })

@Composable
private fun UndoBar(store: Store) {
    var visible by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }
    LaunchedEffect(store.actionCount) {
        val last = store.history.lastOrNull()
        if (store.actionCount == 0 || last == null || !store.canUndoLast) { visible = false; return@LaunchedEffect }
        label = last.label
        visible = true
        delay(6000)
        visible = false
    }
    AnimatedVisibility(visible, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Row(Modifier.fillMaxWidth().background(colors.card, CircleShape).background(colors.accent.copy(alpha = 0.18f), CircleShape).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton({ store.undo() }) { Text("Undo", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun CaptureBar(activity: MainActivity, store: Store) {
    var draft by rememberSaveable { mutableStateOf("") }
    var rolls by remember { mutableStateOf(0f) }
    val spin by animateFloatAsState(rolls, spring(0.6f, 90f), label = "dice")
    fun add() { if (draft.isNotBlank()) { store.add(draft); store.sortPending() }; draft = "" }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(colors.card).border(1.dp, colors.softInk.copy(alpha = 0.35f), CircleShape).clickable(role = Role.Button) { rolls += 360f; activity.page = Page.WhatNow }
            .semantics { contentDescription = "What should I do now?" }, Alignment.Center) { Icon(R.drawable.ic_dice, colors.ink, 26.dp, Modifier.rotate(spin)) }
        Field(draft, { draft = it }, "Type anything", null, Modifier.weight(1f), ::add)
        Box(contentAlignment = Alignment.Center) {
            if (draft.isEmpty()) Breathing(Modifier.size(64.dp))
            Box(Modifier.size(64.dp).clip(CircleShape).background(colors.record).clickable(role = Role.Button) { if (draft.isEmpty()) activity.record() else add() }
                .semantics { contentDescription = if (draft.isEmpty()) "Record a thought" else "Add" }, Alignment.Center) {
                AnimatedContent(draft.isEmpty(), label = "mic") { Icon(if (it) R.drawable.ic_mic else R.drawable.ic_up, OnRecord, 30.dp) }
            }
        }
    }
}

/** Takes the place of the usual bottom bar while picking several things. */
@Composable
fun SelectBar(picked: Set<String>, all: Set<String>, pickAll: (Boolean) -> Unit, erase: () -> Unit, softDelete: (() -> Unit)?) {
    var asking by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WideButton(if (picked == all) "Select none" else "Select all", Modifier.weight(1f)) { pickAll(picked != all) }
        WideButton(if (picked.isEmpty()) "Delete" else "Delete ${picked.size}", Modifier.weight(1f), true, picked.isNotEmpty()) { asking = true }
    }
    if (asking) Sure("Delete ${picked.size} ${if (picked.size == 1) "thing" else "things"}?", "Delete forever can't be undone.", "Delete forever", softDelete?.let { "Move to Recently deleted" to it }, erase) { asking = false }
}
