package app.somedaybox

import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.somedaybox.core.Box
import app.somedaybox.core.Commands
import app.somedaybox.core.Item
import app.somedaybox.core.Question
import app.somedaybox.core.Splitter
import app.somedaybox.core.Tidy
import app.somedaybox.core.WhenParser
import java.io.File
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/** Holds the box, saves every change on the phone, sorts new notes, and can undo anything. Main thread only. */
class Store(private val file: File) {
    class Past(val label: String, val items: List<Item>, val group: String?)
    class Heard(val line: String, val ticked: Int)

    var box by mutableStateOf(Box())
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    val history = mutableStateListOf<Past>()
    /** Changes with every undoable action, so the undo bar can reappear. */
    var actionCount by mutableIntStateOf(0)
        private set
    /** False after a note that only led to a question, since nothing has changed yet. */
    var canUndoLast by mutableStateOf(true)
        private set

    var beforeChange: (Box) -> Unit = {}
    var onChange: (Box) -> Unit = {}
    private var canSave = true
    private val now: LocalDateTime get() = LocalDateTime.now()

    init {
        if (file.exists() || File(file.path + ".bak").exists() || File(file.path + ".new").exists()) try {
            box = Box.from(AtomicFile(file).openRead().use { it.readBytes().decodeToString() })
        } catch (e: Exception) {
            val copy = File(file.parentFile, "box-unreadable-${System.currentTimeMillis()}.json")
            canSave = file.renameTo(copy)
            problem = if (canSave) "Your saved list couldn't be read. The old file was kept, and a new list was started."
                else "Your saved list couldn't be read, so changes aren't being saved."
        }
    }

    // Saving

    private fun change(erasing: Set<String> = emptySet(), edit: (Box) -> Unit) {
        beforeChange(box)
        val next = box.copy()
        edit(next)
        next.keepRemoved(box.items.filter { it.id !in erasing }, now)
        next.replan(now)
        box = next
        save()
        onChange(next)
    }

    private fun save() {
        if (!canSave) return
        val atomic = AtomicFile(file)
        val out = try { atomic.startWrite() } catch (e: Exception) { problem = "Couldn't save: ${e.localizedMessage}"; return }
        try {
            out.write(box.json().encodeToByteArray())
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            problem = "Couldn't save: ${e.localizedMessage}"
        }
    }

    // Lists

    val today: List<Item> get() = box.today(now)
    val comingUp: List<Item> get() = box.comingUp(now)
    val someday: List<Item> get() = box.someday
    val doneToday: Int get() = now.toLocalDate().let { day -> box.items.count { it.doneAt?.toLocalDate() == day } }
    val doneThisWeek: Int get() {
        val start = now.toLocalDate().with(TemporalAdjusters.previousOrSame(WeekFields.of(Locale.getDefault()).firstDayOfWeek))
        return box.items.count { it.doneAt != null && it.doneAt.toLocalDate() >= start }
    }
    fun item(id: String): Item? = box.items.firstOrNull { it.id == id }
    fun isLate(item: Item): Boolean = box.isLate(item, now)

    // Undo

    /** `group` joins several edits into one undo, such as everything done in one visit to an item. */
    private fun remember(label: String, group: String? = null, items: List<Item> = box.items) {
        if (group != null && history.lastOrNull()?.group == group) return
        history += Past(label, items, group)
        if (history.size > 50) history.removeAt(0)
        canUndoLast = true
        actionCount++
    }

    fun undo() {
        val past = history.removeLastOrNull2() ?: return
        change { it.items = past.items }
        actionCount++
    }

    // Actions

    /** Call whenever the app comes to the front. */
    fun refresh() {
        change { it.returnStaleToday(now) }
        sortPending()
    }

    fun add(text: String): String? {
        val before = box.items
        var id: String? = null
        change { id = it.add(text, now) }
        if (id != null) remember("Added", items = before)
        return id
    }

    fun edit(id: String, label: String, group: String? = null, update: (Item) -> Item) {
        if (item(id) == null) return
        remember(label, group)
        change { it.update(id) { i -> update(i).copy(needsSorting = false) } }
    }

    fun finish(id: String) {
        val item = item(id) ?: return
        if (item.doneAt != null) return
        remember("Done: ${item.text}")
        change { it.finish(id, now) }
    }

    fun remove(ids: Set<String>) {
        val gone = box.items.filter { it.id in ids }
        if (gone.isEmpty()) return
        remember(if (gone.size == 1) "Deleted: ${gone[0].text}" else "Deleted ${gone.size} things")
        change { it.items = it.items.filter { i -> i.id !in ids } }
    }

    /** Deletes for good, and cleans the undo history so nothing can bring these back. */
    fun erase(ids: Set<String>) {
        if (ids.isEmpty()) return
        val clean = history.map { p -> Past(p.label, p.items.filter { it.id !in ids }, p.group) }
        history.clear()
        history += clean
        change(ids) { it.erase(ids) }
    }

    fun setToday(id: String, on: Boolean) = edit(id, if (on) "Moved to Today" else "Moved out of Today") { it.copy(todaySince = if (on) now else null) }

    fun setDue(ids: List<String>, due: LocalDateTime?, hasTime: Boolean = false, group: String? = null) {
        remember(if (ids.size > 1) "Changed ${ids.size} dates" else if (due == null) "Removed the date" else "Changed the date", group)
        change { box ->
            for (id in ids) box.update(id) { it.copy(due = due, hasTime = due != null && hasTime, repeats = if (due == null) null else it.repeats, todaySince = null, needsSorting = false) }
        }
    }

    fun toTomorrow(id: String) {
        val item = item(id) ?: return
        val day = now.toLocalDate().plusDays(1)
        setDue(listOf(id), if (item.hasTime && item.due != null) day.atTime(item.due.toLocalTime()) else day.atStartOfDay(), item.hasTime)
    }

    /** Quietly comes back in an hour. */
    fun remindAgain(id: String) = change { it.again = it.again + app.somedaybox.core.PlannedNudge(now.plusHours(1).withNano(0), id) }

    /** Returns how many things it finished. */
    fun answer(id: String, choice: Int): Int {
        val q = box.question(id) ?: return 0
        val pick = q.choices.getOrNull(choice) ?: return 0
        val target = pick.itemID?.let(::item)
        when {
            q.act == null -> if (pick.date != null) remember("Set the date")
            target != null -> remember(when (q.act) { Question.Act.done -> "Ticked off: "; Question.Act.drop -> "Deleted: "; Question.Act.move -> "Moved: " } + target.text)
            q.words != null -> remember(if (q.act == Question.Act.done) "Saved under Done" else "Added")
        }
        change { it.answer(id, choice, now) }
        sortPending()
        return if (q.act == Question.Act.done && target != null) 1 else 0
    }

    fun restore(id: String) { remember("Restored"); change { it.restore(id) } }
    fun reopen(id: String) = edit(id, "Put back") { it.copy(doneAt = null, todaySince = null) }

    /** Puts the user's own words back in place of the sorted tasks. */
    fun useOwnWords(capture: String) {
        val first = box.items.firstOrNull { it.capture == capture } ?: return
        val said = first.said ?: return
        remember("Used your own words")
        change {
            val at = it.items.indexOfFirst { i -> i.capture == capture }
            val kept = it.items.filter { i -> i.capture != capture || i.doneAt != null }
            val raw = Item(Tidy.sentence(said), first.added, said = said, capture = capture)
            it.items = kept.take(at) + raw + kept.drop(at)
        }
    }

    // Voice commands

    /**
     * Ticks off, moves or removes what a new note says to, and leaves the rest of it to be sorted.
     * Null if the note had nothing like that in it.
     */
    fun obey(id: String): Heard? {
        val note = item(id) ?: return null
        if (!note.needsSorting || note.tasksOnly) return null
        val parser = WhenParser(note.added)
        val reading = Commands.read(note.said ?: note.text, box.items.filter { it.id != id }, parser) ?: return null
        fun title(id: String) = item(id)?.text ?: ""
        val ticked = reading.acts.filterIsInstance<Commands.Act.Done>().map { title(it.id) }
        val line = (listOfNotNull(if (ticked.isEmpty()) null else "Ticked off: ${ticked.joinToString(", ")}") + reading.acts.mapNotNull {
            when (it) {
                is Commands.Act.Shift -> "Moved ${title(it.id)} to ${Commands.say(it.to, parser)}"
                is Commands.Act.Drop -> "Removed: ${title(it.id)}"
                else -> null
            }
        } + listOfNotNull(if (reading.acts.any { it is Commands.Act.Log }) "Not on your list, so it's saved under Done" else null)).joinToString(". ")
        if (reading.rest.isEmpty() && history.lastOrNull()?.label == "Added") history.removeLastOrNull2() // replaced by what it did
        if (reading.acts.isEmpty()) canUndoLast = reading.rest.isNotEmpty()
        // Undo brings the list back without the "I called the dentist" note itself.
        else remember(line, items = box.items.mapNotNull { old ->
            if (old.id != id) old else if (reading.rest.isEmpty()) null else old.copy(said = reading.rest, text = Tidy.sentence(reading.rest), tasksOnly = true)
        })
        change(setOf(id)) { it.obey(reading, id, now) }
        return Heard(line, ticked.size)
    }

    /** Sorts every note that's waiting. */
    fun sortPending() {
        while (true) {
            val waiting = box.items.firstOrNull { it.needsSorting } ?: return
            obey(waiting.id)
            val note = item(waiting.id) ?: continue // it was only commands
            val said = note.said ?: note.text
            val parser = WhenParser(note.added)
            val thoughts = runCatching { Splitter.sort(said, parser) }.getOrElse { listOf(Tidy.plain(said, parser)) }
            val question = runCatching { Splitter.question(thoughts, said, parser) }.getOrNull()
            if (thoughts.size > 1 || thoughts[0].title != note.text) {
                remember(if (thoughts.size > 1) "Sorted into ${thoughts.size} things" else "Tidied up", items = box.items.map { if (it.id == note.id) it.copy(needsSorting = false) else it })
            }
            change {
                val sorted = it.sort(note.id, thoughts)
                if (sorted && question != null) it.ask(question, note.capture ?: note.id, note.id, thoughts.size)
                if (!sorted) it.update(note.id) { i -> i.copy(needsSorting = false) }
            }
        }
    }

    // Settings and backup

    fun settings(edit: (Box) -> Unit) = change(edit = edit)

    /** Throws if the text isn't a Someday backup. */
    fun merge(json: String) {
        val other = Box.from(json)
        remember("Brought in a backup")
        change { it.merge(other) }
    }

    private fun <T> MutableList<T>.removeLastOrNull2(): T? = if (isEmpty()) null else removeAt(lastIndex) // removeLast() crashes before Android 15
}
