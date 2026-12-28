package app.somedaybox.core

import java.time.LocalDateTime
import kotlinx.serialization.Serializable

@Serializable
enum class Kind(val label: String) {
    call("Call"), buy("Buy"), errand("Errand"), home("Home"), make("Make"), learn("Learn"), goOut("Go out"),
    watch("Read & watch"), health("Health"), admin("Admin"), idea("Idea")
}

/** One clean task pulled out of something the user said. */
data class Thought(
    val title: String,
    val notes: String = "",
    val kind: Kind = Kind.idea,
    val minutes: Int? = null,
    val `when`: When? = null,
    /** The words the date came from, such as "by Friday". */
    val whenWords: String = "",
)

/** One quick thing to ask when a note could be read two ways. */
@Serializable
data class Question(
    /** The recording it is about, unless `capture` is set. */
    val id: String,
    val text: String,
    val itemIDs: List<String>,
    val choices: List<Choice>,
    // Only for questions about something already on the list.
    val act: Act? = null,
    val capture: String? = null,
    /** What was said, kept if the answer is "none of these". */
    val words: String? = null,
    val move: Move? = null,
) {
    /** `itemID` is set when the question is about something already on the list. */
    @Serializable
    data class Choice(val label: String, val date: Date? = null, val itemID: String? = null)

    @Serializable
    enum class Act { done, move, drop }
}

object Tidy {
    val efforts = listOf(5, 15, 30, 60, 120, 240)

    data class Ask(val tasks: List<Int>, val text: String, val choices: List<Question.Choice>)

    /**
     * Checks one suggested task against what was really said.
     * A date that wasn't said is dropped, because nobody asked for that deadline.
     */
    fun thought(title: String, notes: String, whenWords: String, kind: Kind, minutes: Int, said: String, onlyOne: Boolean, parser: WhenParser): Thought? {
        val clean = sentence(withoutDate(without(whenWords, title), parser)
            .replace(Regex("^(remind me|remember|don't forget) to (?=\\w)", RegexOption.IGNORE_CASE), ""))
        if (clean.isEmpty() || !wasSaid(clean, said, 0.5)) return null
        var found: When? = null
        var words = whenWords
        if (wasSaid(whenWords, said) && numbers(said).containsAll(numbers(whenWords))) found = parser.parse(whenWords)
        if (found == null && onlyOne) { found = parser.parse(said); words = said }
        val extra = sentence(notes)
        val useful = extra.isNotEmpty() && wasSaid(extra, said) && !wasSaid(extra, clean) && !wasSaid(extra, whenWords) &&
            extra.split(" ").size > 1 && !(onlyOne && said.length < extra.length + 12)
        return Thought(clean, if (useful) extra else "", kind, efforts.minBy { kotlin.math.abs(it - minutes) }, found, if (found == null) "" else words)
    }

    /** Drops repeats, and falls back to the person's own words if nothing is left. */
    fun checked(thoughts: List<Thought>, said: String, parser: WhenParser): List<Thought> {
        val unique = thoughts.distinctBy { it.title.lowercase() }
        return if (unique.isEmpty()) listOf(plain(said, parser)) else mergeShopping(shareDay(unique, said, parser))
    }

    /**
     * "Tomorrow I'll go to the gym, then do some returns": the day covers the whole
     * plan. It carries forward until another date, and skips "someday" things.
     * A deadline ("by Friday"), a repeat or an appointment belongs to one task only.
     */
    fun shareDay(given: List<Thought>, said: String, parser: WhenParser): List<Thought> {
        val text = said.lowercase()
        val parts = clauses(text)
        val places = given.map { place(it.title, parts) }
        val inOrder = has("\\b(then|after that|afterwards|after which|later on)\\b", text)
        val thoughts = given.toMutableList()
        for (i in thoughts.indices) {
            val mine = places[i] ?: continue
            if (thoughts[i].`when` != null) {
                // The date was borrowed from later on, though an earlier one covers this task.
                val first = parts.indices.firstOrNull { parts[it].contains(thoughts[i].whenWords.lowercase()) }
                if (first != null && first > mine && (parts.take(mine).any { parser.parse(it) != null } || (mine > 0 && parser.parse(parts[mine]) != null))) {
                    thoughts[i] = thoughts[i].copy(`when` = null, whenWords = "")
                }
            }
            // A date said in the same breath as the task.
            if (thoughts[i].`when` == null && !has(OPEN_ENDED, parts[mine])) parser.parse(parts[mine])?.let {
                thoughts[i] = thoughts[i].copy(`when` = it, whenWords = parts[mine])
            }
        }
        val result = thoughts.toMutableList()
        for (i in thoughts.indices) {
            if (thoughts[i].`when` != null) continue
            val mine = places[i] ?: continue
            if (has(OPEN_ENDED, parts[mine])) continue
            val source = thoughts.indices.filter { thoughts[it].`when` != null && (places[it] ?: Int.MAX_VALUE) <= mine }
                .maxWithOrNull(compareBy<Int> { places[it]!! }.thenBy { it }) ?: continue
            val day = thoughts[source].`when`!!
            if (day.repeats != null || (day.hasTime && !inOrder && has("\\d|noon", thoughts[source].whenWords)) ||
                isDeadline(thoughts[source].whenWords, text)) continue
            result[i] = result[i].copy(`when` = When(day.date.toLocalDate().atStartOfDay()))
        }
        return result
    }

    private const val OPEN_ENDED = "\\b(some ?day|one day|at some point|some ?time|eventually|no rush|whenever|in the future)\\b"

    /** At most one question for each note, and only when the answer isn't clear. */
    fun question(thoughts: List<Thought>, said: String, parser: WhenParser): Ask? {
        val text = said.lowercase()
        val parts = clauses(text)
        val places = thoughts.map { place(it.title, parts) }
        val open = thoughts.indices.filter { i -> thoughts[i].`when` == null && !(places[i]?.let { has(OPEN_ENDED, parts[it]) } ?: false) }
        fun name(tasks: List<Int>) = "\u201C${thoughts[tasks[0]].title}\u201D" + if (tasks.size > 1) " and ${tasks.size - 1} more" else ""
        val vague = open.filter { i -> places[i]?.let { has("\\b$VAGUE\\b", parts[it]) } ?: false }
        if (vague.isNotEmpty()) {
            return Ask(vague, "When is ${name(vague)}?", listOf("Today", "Tomorrow", "Next week").map { Question.Choice(it, parser.parse(it)?.date) })
        }
        if (open.isEmpty()) return null
        // Something in the note has a day. Is it for the rest too?
        val dated = thoughts.indices.filter { i -> thoughts[i].`when`.let { it != null && it.repeats == null } && !isDeadline(thoughts[i].whenWords, text) }
        val source = dated.lastOrNull { it < open[0] } ?: dated.firstOrNull() ?: return null
        val day = thoughts[source].`when`!!.date.toLocalDate().atStartOfDay()
        val label = DueText.short(day, false, parser.now)
        val shown = if (label in listOf("Today", "Tomorrow", "Yesterday")) label.lowercase() else label
        return Ask(open, "${if (open.size > 1) "Are" else "Is"} ${name(open)} for $shown too?",
            listOf(Question.Choice("Yes, $shown", day), Question.Choice("No date")))
    }

    private const val VAGUE = "(soon|asap|urgent(ly)?|later|next few days|shortly)"

    /** A quick check before sorting: could this note need a question? */
    fun mightAsk(said: String, parser: WhenParser): Boolean {
        val text = said.lowercase()
        return has("\\b$VAGUE\\b", text) || (clauses(text).size > 1 && parser.parse(text) != null)
    }

    private fun isDeadline(words: String, text: String): Boolean {
        val limit = "\\b(by|before|until|due|deadline|no later than|within|in (the )?next)\\b"
        if (has(limit, words.lowercase())) return true
        // "by Wednesday no wait Tuesday" is still a deadline.
        val at = text.indexOf(words.lowercase())
        return at >= 0 && has(limit, text.substring(0, at).takeLast(28))
    }

    private fun clauses(text: String): List<String> =
        text.split(Regex("[.,;!?]+|\\b(?:and|then|also|oh|plus)\\b")).map { it.trim() }.filter { it.isNotEmpty() }

    /** Which part of the note a task came from. */
    private fun place(title: String, parts: List<String>): Int? {
        val wanted = meaning(title)
        val scores = parts.map { p -> val heard = meaning(p); wanted.count { w -> heard.any { alike(it, w) } } }
        val best = scores.maxOrNull() ?: return null
        return if (best > 0) scores.indexOf(best) else null
    }

    private fun has(pattern: String, s: String) = WhenParser.has(pattern, s)

    /** "Buy dog food" and "Buy paper towels" are one trip. */
    private fun mergeShopping(thoughts: List<Thought>): List<Thought> {
        val result = mutableListOf<Thought>()
        for (t in thoughts) {
            fun shopping(x: Thought) = x.kind == Kind.buy && x.title.startsWith("Buy ")
            val i = if (shopping(t)) result.indexOfFirst { shopping(it) && it.`when` == t.`when` } else -1
            if (i < 0) { result += t; continue }
            val r = result[i]
            result[i] = r.copy(title = "Buy ${r.title.drop(4).replace(" and ", ", ")} and ${t.title.drop(4)}",
                minutes = maxOf(r.minutes ?: 0, t.minutes ?: 0), notes = if (r.notes == t.notes) "" else r.notes)
        }
        return result
    }

    /** Cuts a date off the end of a title: "Take out the trash every Monday". */
    fun withoutDate(title: String, parser: WhenParser): String {
        val words = title.split(" ").filter { it.isNotEmpty() }
        val starts = setOf("by", "on", "before", "this", "next", "every", "tomorrow", "today", "tonight", "at")
        for (i in words.indices) if (i >= 2 && words.size - i <= 5 && words[i].lowercase() in starts) {
            val rest = words.take(i).joinToString(" ")
            if (parser.parse(words.drop(i).joinToString(" ")) != null && parser.parse(rest) == null) return rest
        }
        return title
    }

    private fun numbers(s: String) = s.split(Regex("\\D+")).filter { it.isNotEmpty() }.toSet()

    /** Takes the date back out of a title, so it isn't shown twice. */
    fun without(date: String, title: String): String {
        if (date.length <= 3 || !title.endsWith(date, ignoreCase = true) || title.length == date.length) return title
        val rest = title.dropLast(date.length).trim()
        val joiner = listOf(" by", " on", " at", " before", " in", " for").firstOrNull { rest.endsWith(it) } ?: return rest
        return rest.removeSuffix(joiner)
    }

    fun plain(said: String, parser: WhenParser) = Thought(sentence(said), `when` = parser.parse(said))

    fun sentence(s: String): String = s.trim { it.isWhitespace() || it in ".,;" }.replaceFirstChar { it.uppercase() }

    private val filler = setOf("a", "an", "the", "to", "by", "on", "at", "in", "of", "for", "and", "it", "my", "i", "need", "want", "some")
    private fun meaning(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in filler }
    private fun alike(a: String, b: String) = a == b || (minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a)))

    /** True if most of the meaningful words appear in what was said. */
    fun wasSaid(phrase: String, said: String, enough: Double = 0.6): Boolean {
        val wanted = meaning(phrase)
        if (wanted.isEmpty()) return false
        val heard = meaning(said)
        return wanted.count { w -> heard.any { alike(it, w) } }.toDouble() / wanted.size >= enough
    }
}
