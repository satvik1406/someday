package app.somedaybox.core

import kotlinx.serialization.Serializable

/** A new day or time for a task that's already on the list. */
@Serializable
data class Move(
    val date: Date,
    val hasTime: Boolean,
    /** "Move it to 6": the day stays the same. */
    val timeOnly: Boolean = false,
    val repeats: Repeats? = null,
)

/**
 * Finds "I called the dentist", "move the gym to Friday" and "forget about the desk"
 * in a note, and matches them to the list. The same rules as the iPhone app.
 * Anything unclear becomes a question, and anything else is left for the sorter.
 */
object Commands {
    sealed interface Act {
        val target: String? get() = null
        data class Done(val id: String) : Act { override val target get() = id }
        data class Shift(val id: String, val to: Move) : Act { override val target get() = id }
        data class Drop(val id: String) : Act { override val target get() = id }
        /** Something finished that was never on the list. */
        data class Log(val words: String) : Act
    }

    /** `rest` is what's left to sort as new tasks. */
    data class Reading(val acts: List<Act>, val asks: List<Question>, val rest: String)

    /** Null when the note has no commands in it. */
    fun read(said: String, items: List<Item>, parser: WhenParser): Reading? {
        val pieces = split(said)
        val heads = pieces.map { head(it.text, parser) }.toMutableList()
        // "I called the plumber but he didn't answer" isn't finished.
        for (i in 1..pieces.lastIndex) if (heads[i] == null && heads[i - 1]?.kind is Doing.Done &&
            (pieces[i].joiner == "but" || matches("\\b(didn't|did not|wasn't|couldn't|not yet|no answer|voicemail)\\b", pieces[i].text))) heads[i - 1] = null
        var open = items.filter { it.doneAt == null }
        val acts = mutableListOf<Act>()
        val asks = mutableListOf<Question>()
        val left = mutableListOf<Pair<Int, String>>()
        var i = 0
        while (i < pieces.size) {
            val start = i++
            val opened = heads[start]
            if (opened == null) { left += start to pieces[start].text; continue }
            var command: Head = opened
            // "bought milk and eggs", "move the dentist and the gym to Friday"
            val objects = mutableListOf(command.thing)
            while (i < pieces.size && heads[i] == null) {
                val kind = command.kind
                if (kind is Doing.Shift && kind.to == null) {
                    val found = destination("x " + pieces[i].text, parser)
                    if (found != null) {
                        val name = found.first.drop(2)
                        if (name.isEmpty()) break
                        objects += name
                        command = command.copy(kind = Doing.Shift("move", found.second))
                        i++
                        break
                    }
                }
                if (!continues(pieces[i].text)) break
                objects += pieces[i].text
                i++
            }
            val found = resolve(command, objects, open, parser)
            // "finished the report and need to send it": say what "it" is.
            if (i < pieces.size && heads[i] == null && matches("\\b(it|them)\\b", pieces[i].text) && command.thing.isNotEmpty()) {
                val thing = command.thing
                left += i to regex("\\b(it|them)\\b").replace(pieces[i].text) { thing }
                i++
            }
            if (found.left.size == objects.size && found.acts.isEmpty() && found.asks.isEmpty()) {
                left += start to if (objects.size == 1) pieces[start].text else pieces.subList(start, start + objects.size).joinToString(" and ") { it.text }
                continue
            }
            left += found.left.map { start to it }
            val used = (found.acts.mapNotNull { it.target } + found.asks.flatMap { q -> q.choices.mapNotNull { it.itemID } }).toSet()
            open = open.filter { it.id !in used }
            acts += found.acts
            asks += found.asks
        }
        if (acts.isEmpty() && asks.isEmpty()) return null
        return Reading(acts, asks, left.sortedBy { it.first }.joinToString(", ") { it.second })
    }

    // Reading one piece

    private sealed interface Doing {
        /** `strong`: surely finished, even if it isn't on the list. */
        data class Done(val verb: String?, val strong: Boolean) : Doing
        data class Shift(val verb: String, val to: Move?) : Doing
        data class Drop(val sure: Boolean) : Doing
    }

    /** `phrase` is what to keep if it turns out not to be on the list. */
    private data class Head(val kind: Doing, val thing: String, val phrase: String)

    data class Piece(val joiner: String, val text: String)

    fun split(said: String): List<Piece> {
        var text = said.replace("\u2019", "'")
        text = regex("\\b([ap])\\.m\\.?").replace(text, "$1m")
        text = regex("\\b(um+|uh+|er|like,)\\b,?\\s*").replace(text, "")
        val pieces = mutableListOf<Piece>()
        var from = 0
        var joiner = ""
        fun add(end: Int) {
            val t = text.substring(from, end).trim()
            if (t.isNotEmpty() && !matches("^((so|ok|okay|well|yeah|yes|right|alright|hey)\\s*)+$", t)) { pieces += Piece(joiner, t); joiner = "" }
        }
        for (m in regex("\\s*([.,;!?]+(?=\\s|$)|\\b(?:and|then|also|plus|but|oh|so(?= (?:i|we|i'll|i'm|remind|now|please|can|let's)\\b))\\b)\\s*").findAll(text)) {
            add(m.range.first)
            if (joiner != "but") joiner = m.groupValues[1].lowercase()
            from = m.range.last + 1
        }
        add(text.length)
        return pieces
    }

    private const val OPENING = "^(?:(?:so|ok|okay|well|yeah|yes|hey|alright|actually|finally|today|yesterday|earlier|just now|last night|this (?:morning|afternoon|evening))\\s+)*"
    private const val POLITE = "^(?:please |can you |could you |let's |just |i (?:need|want|have) to )?"
    private const val LIST = "(?:my|the|that) (?:to-?do )?list"

    private fun head(piece: String, parser: WhenParser): Head? {
        val s = regex(OPENING).replace(piece, "")

        // Finished
        groups("^(?:please |can you )?(?:mark|check|tick|cross) (off )?(.+?)( off)?(?: (?:as )?(done|complete|completed|finished))?(?: (?:from |off |on )?$LIST)?$", s)?.let { m ->
            if (m[0] != null || m[2] != null || m[3] != null) return Head(Doing.Done(null, false), m[1]!!, m[1]!!)
        }
        groups("^(?:i'm|i am|we're|we are|all)?\\s*(?:just |finally |already |all )*(?:done|through|finished) with (.+)$", s)?.let { m ->
            return done(null, true, m[0]!!, "Finished " + m[0])
        }
        groups("^(.+?)(?: is| are|'s| has been| have been) (?:all |now |already |finally )*(?:done|finished|complete|completed|taken care of)$", s)?.let { m ->
            val thing = m[0]!!
            if (!matches("^(when|once|if|after|until|before|make|need|get|have|want|i|we|remind|see|check|what|who|so|that|this|it|everything)\\b", thing) &&
                (stem(thing.lowercase().substringBefore(" ")) !in verbs || matches("^\\w+ing\\b", thing))) return done(null, true, thing, "$thing is done")
        }
        groups("^(?:i|we) (?:just |already |finally )*got (.+) done$", s)?.let { m -> return done(null, true, m[0]!!, "Finished " + m[0]) }
        groups("^(?:(i|we)(?:'ve| have)?\\s+)?(?:(?:just|already|finally|also|now|actually)\\s+)*(took care of|dealt with|knocked out|wrapped up|picked up|dropped off|took out|\\w+)(?:\\s+(.+))?$", s)?.let { m ->
            val word = m[1]!!.lowercase()
            val thing = m[2] ?: ""
            if (word == "did" && matches("^(i|you|he|she|we|they|it)\\b", thing)) return null // a question
            val phrase = if (thing.isEmpty()) word else "$word $thing"
            if (word in finishers) return done(null, word != "did", thing, phrase)
            if (word == "got" && matches("^(to|an? idea|a feeling|a call|a text|an email)\\b", thing)) return null
            base(word, m[0] != null)?.let { verb -> return done(verb, word in strongWords, thing, phrase) }
        }

        // Taken off the list
        for (pattern in listOf("$POLITE(?:forget(?: about)?|never ?mind(?: about)?|scratch) (.+)$",
            "$POLITE(?:take|remove|delete|drop|scratch|cross) (.+?) (?:off|from)(?: of)? $LIST$",
            "^(?:i|we) (?:don't|do not|no longer) (?:need|have|want) to (.+?)(?: any ?more)?$")) {
            val thing = groups(pattern, s)?.get(0)
            if (thing != null && !matches("^(to|it|that|this)\\b", thing)) return Head(Doing.Drop(true), thing, s)
        }
        groups("$POLITE(?:cancel|delete|remove) (.+)$", s)?.get(0)?.let { return Head(Doing.Drop(false), it, s) }

        // Moved
        groups("$POLITE(move|push|reschedule|postpone|shift|delay|bump|change) (.+)$", s)?.let { m ->
            val verb = m[0]!!.lowercase()
            val found = destination(m[1]!!, parser) ?: return Head(Doing.Shift(verb, null), m[1]!!, s)
            return Head(Doing.Shift(verb, found.second), found.first, s)
        }
        return null
    }

    private val finishers = setOf("did", "finished", "completed", "handled", "took care of", "dealt with", "knocked out", "wrapped up")

    private fun done(verb: String?, strong: Boolean, thing: String, phrase: String): Head? {
        if (matches("\\b(half|part of|most of|some of|almost|nearly|not|never|\\w+n't)\\b", thing) ||
            matches("\\b(i|he|she|they|we|you)('d|'ll|'m| would| will| should| could| need| have| was)", thing)) return null // "I told Sam I'd finish it"
        val words = thing.lowercase().split(" ")
        if (words.size > 1 && words[0] == "to" && stem(words[1]) in verbs) return null // "I called to book the dentist"
        return Head(Doing.Done(verb, strong), thing, phrase)
    }

    /** Splits "the gym to Friday at 6" into the task and the new date. */
    private fun destination(s: String, parser: WhenParser): Pair<String, Move>? {
        for (m in regex(" (?:back |up |out |over )?(?:to|until|till|for) ").findAll(s)) {
            val after = s.substring(m.range.last + 1)
            val clock = matches("^(at )?(\\d{1,2}(:\\d\\d)?( ?[ap]m)?|noon|(one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)( ?[ap]m)?)( o'clock)?$", after)
            if (after.split(" ").size > 6) continue
            val date = parser.parse(if (clock && !after.lowercase().startsWith("at ")) "at $after" else after) ?: continue
            return s.substring(0, m.range.first) to Move(date.date, date.hasTime, date.hasTime && clock, date.repeats)
        }
        return null
    }

    private val cues = setOf("i", "i'm", "i'll", "i've", "i'd", "we", "he", "she", "they", "it", "that", "this", "remind", "don't", "need", "have", "gotta", "gonna", "maybe", "someday", "today", "tomorrow",
        "tonight", "next", "later", "on", "by", "at", "in", "to", "for", "so", "now", "please", "still", "should", "let's", "also", "every")

    /** A short bit with no verb of its own belongs to the command before it. */
    private fun continues(piece: String): Boolean {
        val words = piece.lowercase().split(" ").filter { it.isNotEmpty() }
        val first = words.firstOrNull() ?: return false
        if (words.size > 4) return false
        if (first in setOf("the", "a", "an", "some", "my")) return true
        return words.size <= 2 && first !in cues && stem(first) !in verbs
    }

    // Matching to the list

    private class Found { val acts = mutableListOf<Act>(); val asks = mutableListOf<Question>(); val left = mutableListOf<String>() }

    private fun resolve(command: Head, objects: List<String>, open: List<Item>, parser: WhenParser): Found {
        val out = Found()
        val kind = command.kind
        val finishing = kind is Doing.Done
        val spoken = (kind as? Doing.Done)?.verb
        val strong = (kind as? Doing.Done)?.strong ?: false
        if (kind is Doing.Shift && kind.to == null && kind.verb !in listOf("reschedule", "postpone", "push", "delay")) { out.left += objects; return out }

        // One task that has everything in it, such as "Buy milk and eggs", wins over several.
        var parts = objects
        if (objects.size > 1) {
            val all = match(nouns(objects.joinToString(" "), spoken), open, true, finishing)
            if (all is Match.One && all.sure) parts = listOf(objects.joinToString(" and "))
        }
        val used = mutableSetOf<String>()
        for ((n, part) in parts.withIndex()) {
            val phrase = if (n == 0) command.phrase else spokenWord(command) + part
            fun q(text: String, yes: String, no: String, item: Item, act: Question.Act, words: String?) =
                Question(newId(), text, listOf(item.id), listOf(Question.Choice(yes, itemID = item.id), Question.Choice(no)), act, words = words)
            when (val result = match(nouns(part, spoken), open.filter { it.id !in used }, !finishing, finishing)) {
                is Match.One -> {
                    val item = result.item
                    used += item.id
                    val name = "\u201C${short(item.text)}\u201D"
                    val words = Tidy.sentence(phrase)
                    when (kind) {
                        is Doing.Done -> if (result.sure) out.acts += Act.Done(item.id) else out.asks += q("Did you finish $name?", "Yes", "No", item, Question.Act.done, words)
                        is Doing.Shift -> when {
                            kind.to == null -> out.asks += Question(newId(), "When should $name be?", listOf(item.id),
                                listOf("Tomorrow", "This weekend", "Next week").map { Question.Choice(it, parser.parse(it)?.date, item.id) }, Question.Act.move)
                            result.sure -> out.acts += Act.Shift(item.id, kind.to)
                            else -> out.asks += q("Move $name to ${say(kind.to, parser)}?", "Yes", "No", item, Question.Act.move, words).copy(move = kind.to)
                        }
                        is Doing.Drop -> if (result.sure && kind.sure) out.acts += Act.Drop(item.id) else out.asks += q("Take $name off your list?", "Take it off", "No, keep it", item, Question.Act.drop, words)
                    }
                }
                is Match.Partly -> {
                    used += result.item.id
                    out.asks += q("Is all of \u201C${short(result.item.text)}\u201D done?", "Yes, all", "Not yet", result.item, Question.Act.done, null)
                }
                is Match.Several -> {
                    val labels = labels(result.items, parser)
                    val base = Question(newId(), "", result.items.map { it.id },
                        result.items.zip(labels) { i, l -> Question.Choice(l, itemID = i.id) } + Question.Choice(if (result.items.size > 2) "None of these" else "Neither"),
                        Question.Act.done, words = Tidy.sentence(phrase))
                    when (kind) {
                        is Doing.Done -> out.asks += base.copy(text = "Which one did you finish?")
                        is Doing.Drop -> out.asks += base.copy(text = "Which one should go?", act = Question.Act.drop)
                        is Doing.Shift -> if (kind.to == null) out.left += part
                            else out.asks += base.copy(text = "Which one moves to ${say(kind.to, parser)}?", act = Question.Act.move, move = kind.to)
                    }
                }
                Match.Nothing -> when {
                    strong && nouns(part, spoken).nouns.isNotEmpty() -> out.acts += Act.Log(Tidy.sentence(phrase))
                    n > 0 && finishing -> {} // "called mom and dad": not a new task
                    else -> out.left += if (parts.size == 1 && objects.size == 1) command.phrase else part
                }
            }
        }
        // Nothing on the list for any of it: keep it as one line.
        val logs = out.acts.count { it is Act.Log }
        if (logs > 1 && logs == parts.size) {
            out.acts.clear()
            out.acts += Act.Log(Tidy.sentence(command.phrase + " and " + objects.drop(1).joinToString(" and ")))
        }
        return out
    }

    private fun spokenWord(c: Head) = if (c.kind is Doing.Done) c.phrase.substringBefore(" ") + " " else ""

    fun say(move: Move, parser: WhenParser): String {
        val s = DueText.short(move.date, move.hasTime, parser.now)
        if (move.timeOnly && s.contains(",")) return s.substringAfterLast(",").trim()
        return if (s.startsWith("Today") || s.startsWith("Tomorrow")) s.replaceFirstChar { it.lowercase() } else s
    }

    private sealed interface Match {
        data class One(val item: Item, val sure: Boolean) : Match
        data class Partly(val item: Item) : Match
        data class Several(val items: List<Item>) : Match
        data object Nothing : Match
    }
    private class Words(val verb: String?, val nouns: List<String>)
    private class Score(val item: Item, val tier: Int, val sure: Boolean, val heard: Double, val covered: Double, val partly: Boolean)

    private fun match(heard: Words, items: List<Item>, strict: Boolean, finishing: Boolean): Match {
        if (heard.nouns.isEmpty()) return Match.Nothing
        val scores = mutableListOf<Score>()
        for (item in items) {
            val title = nouns(item.text, null)
            if (title.nouns.isEmpty()) continue
            // "I started the report" doesn't finish it, but it does finish "Start the report".
            if (heard.verb != null && title.verb != heard.verb && heard.verb in setOf("start", "try", "tell", "ask", "look", "plan")) continue
            val hits = heard.nouns.count { h -> title.nouns.any { alike(it, h) } || title.verb?.let { alike(it, h) } ?: false }
            val covered = title.nouns.count { t -> heard.nouns.any { alike(it, t) } }
            if (hits == 0 || (strict && hits != heard.nouns.size)) continue
            val p = hits.toDouble() / heard.nouns.size
            val c = covered.toDouble() / title.nouns.size
            val tier = if (heard.verb == null || title.verb == heard.verb) 1 else if (title.verb == null) 2 else 3
            val list = item.text.contains(",") || item.text.lowercase().contains(" and ")
            var sure = when (tier) { 1 -> p == 1.0 || (c == 1.0 && !strict); 2 -> p == 1.0; else -> false }
            if (!sure && !(if (tier < 3) p >= 0.5 && c >= 0.5 else p == 1.0 && c >= 0.5)) continue
            if (c < 0.3) sure = false
            scores += Score(item, tier, sure, p, c, finishing && list && c < 1 && p == 1.0)
        }
        if (scores.isEmpty()) return Match.Nothing
        var best = scores.filter { it.sure }
        val sure = best.isNotEmpty()
        if (!sure) best = scores
        val tier = best.minOf { it.tier }
        best = best.filter { it.tier == tier }
        val top = best.maxOf { it.heard }
        best = best.filter { it.heard == top }
        // "The gym" is "Gym", not "Try the bouldering gym with Alex".
        val exact = best.filter { it.covered == 1.0 && it.heard == 1.0 }
        if (exact.size == 1 && best.all { it.covered == 1.0 || it.covered < 0.5 }) best = exact
        // The same task twice: the earlier one.
        if (best.size > 1 && best.map { it.item.text.lowercase() }.toSet().size == 1 && best.map { it.item.due }.toSet().size > 1) {
            best = listOf(best.minWith(compareBy(nullsLast()) { it.item.due }))
        }
        if (best.size > 1) return Match.Several(best.map { it.item }.sortedWith(compareBy<Item, java.time.LocalDateTime?>(nullsLast()) { it.due }.thenByDescending { it.added }).take(3))
        return if (best[0].partly) Match.Partly(best[0].item) else Match.One(best[0].item, sure)
    }

    /** What makes each one different: "Call the dentist for Mia" and "Call the dentist about the crown" are "Mia" and "Crown". */
    private fun labels(items: List<Item>, parser: WhenParser): List<String> {
        val all = items.map { i -> i.text.split(Regex("[^\\p{L}\\p{N}']+")).filter { it.isNotEmpty() } }
        val common = all.map { words -> words.map { stem(it.lowercase()) }.toSet() }.reduce { a, b -> a intersect b }
        val unique = all.map { words -> words.filter { stem(it.lowercase()) !in common && it.lowercase() !in filler }.joinToString(" ") }
        return items.indices.map { i ->
            if (unique[i].isNotEmpty() && unique.count { it == unique[i] } == 1) short(Tidy.sentence(unique[i]))
            else if (items.count { it.text == items[i].text } > 1) items[i].due?.let { DueText.short(it, items[i].hasTime, parser.now) } ?: "No date"
            else short(items[i].text)
        }
    }

    private fun short(s: String) = if (s.length <= 34) s else s.take(32).trim() + "\u2026"

    // Words

    private val filler = setOf("a", "an", "the", "to", "of", "for", "and", "it", "my", "our", "i", "some", "with", "about", "at", "in", "on", "from", "this", "that", "these", "those", "today", "yesterday",
        "morning", "afternoon", "evening", "tonight", "last", "night", "now", "already", "finally", "earlier", "all", "up", "out", "back", "off", "thing", "things", "stuff", "task", "one", "just", "ago", "is", "are", "s")

    private fun nouns(s: String, verb: String?): Words {
        val words = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in filler }.map(::stem)
        if (words.isEmpty()) return if (verb != null) Words(null, listOf(verb)) else Words(null, words) // "I meditated"
        val group = groupOf[words[0]]
        if (group != null && verb == null) return if (words.size == 1) Words(null, words) else Words(group, words.drop(1)) // "Meditate"
        return Words(verb, words)
    }

    private fun alike(a: String, b: String) = a == b || (minOf(a.length, b.length) >= 5 && (a.startsWith(b) || b.startsWith(a)))

    fun stem(word: String): String {
        var w = word
        if (w.length > 5 && w.endsWith("ing")) w = undouble(w.dropLast(3))
        else if (w.length > 4 && w.endsWith("ied")) w = w.dropLast(3) + "y"
        else if (w.length > 4 && w.endsWith("ed")) w = undouble(w.dropLast(2))
        else if (w.length > 4 && w.endsWith("ies")) w = w.dropLast(3) + "y"
        else if (w.length > 4 && listOf("shes", "ches", "xes", "sses", "zes").any(w::endsWith)) w = w.dropLast(2)
        else if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) w = w.dropLast(1)
        if (w.length > 3 && w.endsWith("e")) w = w.dropLast(1)
        if (w.length > 3 && w.endsWith("y")) w = w.dropLast(1) + "i"
        return w
    }
    private fun undouble(w: String) = if (w.length > 3 && w[w.length - 2] == w.last() && w.last() !in "lsz") w.dropLast(1) else w

    /** Words that mean about the same when it comes to a task. The first one names the group. */
    private val sameVerbs = ("buy get grab pick order purchase|call phone ring speak talk|message email text send write reply respond|go visit attend see meet|" +
        "clean tidy wash vacuum mop scrub dust organize declutter|fix repair mend|take drop bring return mail ship put|make cook bake prepare build create|" +
        "book schedule reserve arrange plan|learn study practice|watch|read|pay|finish complete do submit|water|feed|walk|run|renew|file|cancel|print|charge|" +
        "pack|paint|install|update|review|check|move|sign|fill|find|sell|set|hang|replace|change|start|open|close|try|play|sort|iron|fold|mow|trim|sweep|test|back|meditate|" +
        "exercise|swim|stretch|ask|tell|look|register|apply|cut|defrost|donate|deposit|transfer|upload|download").split("|").map { it.split(" ") }
    internal val groupOf: Map<String, String> = HashMap<String, String>().apply { for (g in sameVerbs) for (v in g) putIfAbsent(stem(v), g[0]) }
    private val verbs = groupOf.keys
    private val irregular = mapOf("bought" to "buy", "got" to "get", "went" to "go", "gone" to "go", "saw" to "see", "met" to "meet", "paid" to "pay", "sent" to "send", "wrote" to "write", "written" to "write",
        "took" to "take", "taken" to "take", "picked up" to "pick", "dropped off" to "drop", "took out" to "take", "made" to "make", "built" to "build", "fed" to "feed", "ran" to "run",
        "spoke" to "speak", "rang" to "ring", "brought" to "bring", "found" to "find", "sold" to "sell", "hung" to "hang", "swept" to "sweep", "swam" to "swim", "told" to "tell", "tried" to "try")
    /** Past tense looks the same as "to do" here, so these only count after "I". */
    private val unchanged = setOf("read", "put", "set", "cut")
    /** Clearly finished, even when nothing on the list matches. */
    private val strongWords = setOf("bought", "called", "phoned", "emailed", "texted", "paid", "cleaned", "washed", "vacuumed", "mopped", "fixed", "repaired", "booked", "submitted", "renewed", "returned", "mailed",
        "cooked", "watered", "dropped off", "picked up", "took out", "sent")

    private fun base(word: String, spokenByMe: Boolean): String? {
        irregular[word]?.let { return groupOf[stem(it)] }
        if (word in unchanged) return if (spokenByMe) groupOf[stem(word)] else null
        return if (word.endsWith("ed") && word.length > 4) groupOf[stem(word)] else null
    }

    private val cache = HashMap<String, Regex>()
    private fun regex(p: String) = synchronized(cache) { cache.getOrPut(p) { Regex(p, RegexOption.IGNORE_CASE) } }
    private fun matches(pattern: String, s: String) = regex(pattern).containsMatchIn(s)
    private fun groups(pattern: String, s: String): List<String?>? = regex(pattern).find(s)?.groups?.drop(1)?.map { it?.value }
}
