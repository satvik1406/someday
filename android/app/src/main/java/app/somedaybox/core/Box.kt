package app.somedaybox.core

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json

object DateText : KSerializer<LocalDateTime> {
    override val descriptor = PrimitiveSerialDescriptor("date", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDateTime) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDateTime = LocalDateTime.parse(decoder.decodeString())
}
typealias Date = @Serializable(with = DateText::class) LocalDateTime

fun newId(): String = UUID.randomUUID().toString()

@Serializable
data class Step(val text: String, val done: Boolean = false, val id: String = newId())

/** One thing the user wants to do. */
@Serializable
data class Item(
    val text: String,
    val added: Date,
    val id: String = newId(),
    /** Set while the user has picked the item for today. */
    val todaySince: Date? = null,
    val doneAt: Date? = null,
    val lastNudged: Date? = null,
    val notes: String? = null,
    /** The user's exact words, before anything was tidied. */
    val said: String? = null,
    val kind: Kind? = null,
    val minutes: Int? = null,
    val due: Date? = null,
    val hasTime: Boolean = false,
    val repeats: Repeats? = null,
    val steps: List<Step> = emptyList(),
    /** Shared by everything that came from one recording. */
    val capture: String? = null,
    val needsSorting: Boolean = false,
    /** The note is new tasks only, so don't look for "I did this" in it. */
    val tasksOnly: Boolean = false,
)

@Serializable
enum class NudgeFrequency(val label: String) {
    daily("Every morning"), weekly("Sunday mornings"), monthly("Once a month"), never("Never")
}

/** The evening "how did it go?". */
@Serializable
data class CheckIn(val on: Boolean = true, val hour: Int = 20, val minute: Int = 30)

@Serializable
data class PlannedNudge(val date: Date, val itemID: String)

data class Reminder(val date: LocalDateTime, val itemID: String, val moment: Moment) {
    enum class Moment(val text: String) { dayBefore("Due tomorrow"), thatDay("Due today"), hourBefore("In an hour"), now("Now") }
}

@Serializable
data class Trashed(val item: Item, val removed: Date)

/** Something that should pop up as a notification. */
sealed interface Alert {
    val date: LocalDateTime
    data class Nudge(override val date: LocalDateTime, val item: Item) : Alert
    data class Due(override val date: LocalDateTime, val item: Item, val text: String) : Alert
    data class Evening(override val date: LocalDateTime, val items: List<Item>) : Alert
}

/**
 * Everything the app saves. Pure rules only, so it can be tested without a phone.
 * Change a `copy()`, never the one on screen.
 */
@Serializable
data class Box(
    var items: List<Item> = emptyList(),
    var frequency: NudgeFrequency = NudgeFrequency.weekly,
    var nudgeHour: Int = 10,
    var nudgeMinute: Int = 0,
    var plan: List<PlannedNudge> = emptyList(),
    /** Unanswered questions about recent recordings. */
    var questions: List<Question> = emptyList(),
    /** Everything removed in the last 30 days, however it was removed. */
    var trash: List<Trashed> = emptyList(),
    var checkIn: CheckIn = CheckIn(),
    /** "Remind me in an hour". */
    var again: List<PlannedNudge> = emptyList(),
) {
    // Lists. Every unfinished item is in exactly one of these.

    fun today(now: LocalDateTime): List<Item> =
        items.filter { it.doneAt == null && (it.todaySince != null || isDue(it, now)) }
            .sortedWith(compareBy<Item> { it.due ?: FAR }.thenByDescending { it.added })

    fun comingUp(now: LocalDateTime): List<Item> =
        items.filter { it.doneAt == null && it.todaySince == null && it.due != null && !isDue(it, now) }.sortedBy { it.due }

    val someday: List<Item> get() = items.filter { it.doneAt == null && it.todaySince == null && it.due == null }
    val done: List<Item> get() = items.filter { it.doneAt != null }.sortedByDescending { it.doneAt }

    private fun isDue(item: Item, now: LocalDateTime) = item.due?.let { it.toLocalDate() <= now.toLocalDate() } ?: false

    fun isLate(item: Item, now: LocalDateTime): Boolean {
        val due = item.due ?: return false
        if (item.doneAt != null) return false
        return if (item.hasTime) due < now else due.toLocalDate() < now.toLocalDate()
    }

    /** Things that fit in the time available. Ones with a close deadline come first. */
    fun choices(minutes: Int?, now: LocalDateTime): List<Item> {
        val open = items.filter { it.doneAt == null && (minutes == null || (it.minutes ?: 30) <= minutes) }
        val (urgent, rest) = open.partition { it.due != null && it.due <= now.plusDays(3) }
        return urgent.sortedBy { it.due } + rest
    }

    // Changes

    /** Compares with the list before a change and keeps whatever went missing. */
    fun keepRemoved(old: List<Item>, now: LocalDateTime) {
        val here = items.map { it.id }.toSet()
        val kept = trash.filter { it.item.id !in here && Duration.between(it.removed, now).toDays() < 30 }
        val known = kept.map { it.item.id }.toSet()
        trash = kept + old.filter { it.id !in here && it.id !in known }.map { Trashed(it, now) }
    }

    /** Deletes for good, from the list and from recently deleted. */
    fun erase(ids: Set<String>) {
        items = items.filter { it.id !in ids }
        trash = trash.filter { it.item.id !in ids }
    }

    fun restore(id: String) {
        val t = trash.firstOrNull { it.item.id == id } ?: return
        if (items.any { it.id == id }) return
        items = (items + t.item).sortedByDescending { it.added }
        trash = trash.filter { it.item.id != id }
    }

    fun add(text: String, now: LocalDateTime): String? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        val id = newId()
        items = listOf(Item(Tidy.sentence(clean), now, id, said = clean, capture = id, needsSorting = true)) + items
        return id
    }

    fun update(id: String, change: (Item) -> Item) {
        items = items.map { if (it.id == id) change(it) else it }
    }

    fun remove(id: String) { items = items.filter { it.id != id } }

    /**
     * Replaces a raw note with the tasks found in it. Does nothing if the user
     * has edited, finished or removed the note in the meantime.
     */
    fun sort(id: String, thoughts: List<Thought>): Boolean {
        val i = items.indexOfFirst { it.id == id }
        if (i < 0 || !items[i].needsSorting || thoughts.isEmpty()) return false
        val raw = items[i]
        val sorted = thoughts.mapIndexed { n, t ->
            raw.copy(id = if (n > 0) newId() else raw.id, text = t.title, notes = t.notes.ifEmpty { null }, kind = t.kind, minutes = t.minutes,
                due = t.`when`?.date, hasTime = t.`when`?.hasTime ?: false, repeats = t.`when`?.repeats, needsSorting = false)
        }
        items = items.take(i) + sorted + items.drop(i + 1)
        return true
    }

    fun ask(q: Tidy.Ask, capture: String, first: String, count: Int) {
        val start = items.indexOfFirst { it.id == first }
        if (start < 0 || start + count > items.size) return
        questions = questions.filter { it.id != capture } + Question(capture, q.text, q.tasks.map { items[start + it].id }, q.choices)
    }

    /** The question about a recording, if the tasks it asks about still have no date. */
    fun question(id: String): Question? = questions.firstOrNull { (it.id == id || it.capture == id) && isOpen(it) }
    val openQuestion: Question? get() = questions.lastOrNull(::isOpen)

    private fun isOpen(q: Question) = items.any { it.id in q.itemIDs && it.doneAt == null && (q.act != null || it.due == null) }

    fun answer(id: String, choice: Int, now: LocalDateTime) {
        val q = question(id) ?: return
        val pick = q.choices.getOrNull(choice) ?: return
        if (q.act != null) {
            if (pick.itemID != null) when (q.act) {
                Question.Act.done -> finish(pick.itemID, now)
                Question.Act.drop -> remove(pick.itemID)
                Question.Act.move -> (q.move ?: pick.date?.let { Move(it, false) })?.let { move(pick.itemID, it) }
            } else if (q.words != null) {
                if (q.act == Question.Act.done) log(q.words, now)
                else add(q.words, now)?.let { new -> update(new) { it.copy(tasksOnly = true) } }
            }
        } else if (pick.date != null) {
            q.itemIDs.forEach { i -> update(i) { if (it.due == null) it.copy(due = pick.date, hasTime = false) else it } }
        }
        questions = questions.filter { it.id != q.id && isOpen(it) }
    }

    /** Carries out what was heard in a note, and keeps only what's left of it to sort. */
    fun obey(reading: Commands.Reading, note: String, now: LocalDateTime) {
        for (act in reading.acts) when (act) {
            is Commands.Act.Done -> finish(act.id, now)
            is Commands.Act.Drop -> remove(act.id)
            is Commands.Act.Shift -> move(act.id, act.to)
            is Commands.Act.Log -> log(act.words, now)
        }
        questions = questions.filter(::isOpen) + reading.asks.map { it.copy(capture = note) }
        if (reading.rest.isEmpty()) remove(note)
        else update(note) { it.copy(said = reading.rest, text = Tidy.sentence(reading.rest), tasksOnly = true) }
    }

    fun move(id: String, to: Move) = update(id) { item ->
        val clock = (if (to.timeOnly || to.hasTime) to.date else item.due ?: to.date).toLocalTime()
        val keepsTime = to.hasTime || (item.hasTime && item.due != null)
        val day = (if (to.timeOnly) item.due ?: to.date else to.date).toLocalDate()
        item.copy(due = if (keepsTime) day.atTime(LocalTime.of(clock.hour, clock.minute)) else day.atStartOfDay(), hasTime = keepsTime,
            repeats = to.repeats ?: item.repeats, todaySince = null)
    }

    /** Something finished that was never on the list. */
    fun log(words: String, now: LocalDateTime) { items = listOf(Item(Tidy.sentence(words), now, doneAt = now)) + items }

    /** Finishes an item. A repeating one moves to its next date and leaves a copy in Done. */
    fun finish(id: String, now: LocalDateTime) {
        val item = items.firstOrNull { it.id == id } ?: return
        if (item.repeats == null || item.due == null) {
            update(id) { it.copy(needsSorting = false, doneAt = now) }
            return
        }
        var n = 1L // counted from the first date, so the 31st doesn't drift to the 28th
        while (item.repeats.after(item.due, n).toLocalDate() <= now.toLocalDate()) n++
        update(id) { it.copy(needsSorting = false, due = item.repeats.after(item.due, n), todaySince = null, steps = it.steps.map { s -> Step(s.text) }) }
        items = items + item.copy(id = newId(), needsSorting = false, repeats = null, doneAt = now)
    }

    fun returnStaleToday(now: LocalDateTime) {
        items = items.map { if (it.doneAt == null && it.todaySince != null && it.todaySince.toLocalDate() < now.toLocalDate()) it.copy(todaySince = null) else it }
    }

    // Notifications

    /** Deadline reminders, soonest first. */
    fun reminders(now: LocalDateTime): List<Reminder> = items.filter { it.doneAt == null && it.due != null }.flatMap { item ->
        val due = item.due!!
        if (item.hasTime) listOf(Reminder(due.minusHours(1), item.id, Reminder.Moment.hourBefore), Reminder(due, item.id, Reminder.Moment.now))
        else listOfNotNull(
            if (item.repeats != Repeats.daily) Reminder(due.toLocalDate().minusDays(1).atTime(18, 0), item.id, Reminder.Moment.dayBefore) else null,
            Reminder(due.toLocalDate().atTime(9, 0), item.id, Reminder.Moment.thatDay))
    }.filter { it.date > now }.sortedBy { it.date }.take(35)

    /** The next week of evening check-ins, with what will still be open. None on days with nothing to do. */
    fun checkIns(now: LocalDateTime): List<Pair<LocalDateTime, List<Item>>> {
        if (!checkIn.on) return emptyList()
        return (0L..6L).mapNotNull { n ->
            val day = now.toLocalDate().plusDays(n)
            val date = day.atTime(checkIn.hour, checkIn.minute)
            if (date <= now) return@mapNotNull null
            val open = if (n == 0L) today(now) else items.filter { it.doneAt == null && isDue(it, day.atStartOfDay()) }.sortedBy { it.due }
            if (open.isEmpty()) null else date to open
        }
    }

    /**
     * Gentle nudges are only for things without a deadline.
     * Order: never nudged first, then least recently nudged, oldest item first.
     */
    fun replan(now: LocalDateTime) {
        for (nudge in plan) if (nudge.date <= now) update(nudge.itemID) { it.copy(lastNudged = maxOf(it.lastNudged ?: PAST, nudge.date)) }
        again = again.filter { it.date > now && items.any { i -> i.id == it.itemID && i.doneAt == null } }
        val queue = someday.sortedWith(compareBy<Item> { it.lastNudged ?: PAST }.thenBy { it.added })
        plan = if (queue.isEmpty()) emptyList() else nudgeDates(now).mapIndexed { n, d -> PlannedNudge(d, queue[n % queue.size].id) }
    }

    fun nudgeDates(now: LocalDateTime): List<LocalDateTime> {
        val count = when (frequency) { NudgeFrequency.never -> return emptyList(); NudgeFrequency.daily -> 20; else -> 12 }
        return generateSequence(now.toLocalDate()) { it.plusDays(1) }
            .filter { d -> when (frequency) { NudgeFrequency.weekly -> d.dayOfWeek.value == 7; NudgeFrequency.monthly -> d.dayOfMonth == 1; else -> true } }
            .map { it.atTime(nudgeHour, nudgeMinute) }.filter { it > now }.take(count).toList()
    }

    /** Everything to show after `since`, soonest first. The phone is woken for the first one, then asked again. */
    fun alerts(since: LocalDateTime): List<Alert> {
        fun find(id: String) = items.firstOrNull { it.id == id && it.doneAt == null }
        return (plan.filter { it.date > since }.mapNotNull { p -> find(p.itemID)?.let { Alert.Nudge(p.date, it) } } +
            again.filter { it.date > since }.mapNotNull { p -> find(p.itemID)?.let { Alert.Due(p.date, it, "You asked me to remind you") } } +
            reminders(since).mapNotNull { r -> find(r.itemID)?.let { Alert.Due(r.date, it, r.moment.text) } } +
            checkIns(since).map { Alert.Evening(it.first, it.second) }).sortedBy { it.date }
    }

    /** Adds items from a backup, skipping ones already here. */
    fun merge(other: Box) {
        val known = items.map { it.id }.toSet()
        items = (items + other.items.filter { it.id !in known }).sortedByDescending { it.added }
    }

    fun json(): String = format.encodeToString(serializer(), this)

    companion object {
        private val FAR = LocalDateTime.of(9999, 1, 1, 0, 0)
        private val PAST = LocalDateTime.of(1970, 1, 1, 0, 0)
        private val format = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
        fun from(json: String): Box = format.decodeFromString(serializer(), json)
    }
}
