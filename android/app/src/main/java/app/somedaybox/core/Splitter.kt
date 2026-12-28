package app.somedaybox.core

/**
 * Turns one ramble into separate tasks. The iPhone app asks Apple's language model
 * for this; Android phones don't share one, so this works from the words alone.
 * It never adds anything that wasn't said.
 */
object Splitter {
    fun sort(said: String, parser: WhenParser): List<Thought> = Tidy.checked(find(said, parser), forDates(said), parser)

    /** One question about the same note, worded from the same text. */
    fun question(thoughts: List<Thought>, said: String, parser: WhenParser) = Tidy.question(thoughts, forDates(said), parser)

    private class Draft(var title: String, var words: String, var date: When?, var dateWords: String, var hasVerb: Boolean, val notes: MutableList<String> = mutableListOf())

    /** Puts a comma where a new sentence clearly starts, because phones often leave them out. */
    private fun forDates(said: String): String {
        var s = said.replace("\u2019", "'").replace(Regex("\\s+"), " ").trim()
        s = re("\\b([ap])\\.m\\.?").replace(s, "$1m")
        s = re("\\b(u+m+|u+h+|erm?|hmm+)\\b[,.]?\\s*").replace(s, "")
        s = re("\\b(you know|i guess|i think|kind of|sort of|basically|like),\\s*").replace(s, "")
        // "by Wednesday, no wait, Tuesday" stays in one piece.
        s = re("[,.]?\\s*\\b(no wait|wait no|no sorry|sorry no|scratch that|i mean|no actually|actually no)\\b[,.]?\\s*").replace(s, " no wait ")
        s = re("[,.]\\s*(?:no|actually|sorry),?\\s+(?=(?:by |on |at |make it )?(?:$DAYISH)\\b)").replace(s, " no wait ")
        s = re("(?<=[a-z0-9])(?<!\\b(?:if|when|because|that|think|thinking|and|so|but|then|also|oh|said|or|what|where|maybe|probably|really|just|until|after|before|once|where|how|hope|wish|day|point))\\s+(?=$START)").replace(s, ", ")
        return s.trim()
    }

    /** "I need to", "remind me to" and so on: the start of another task. */
    private const val START = "(?:(?:i|we) (?:really |also |still |just )?(?:need to|have to|want to|should|must|gotta|got to|wanna|would like to|would love to)|(?:i|we)'(?:d like to|d love to|ve got to|ll)|" +
        "remind me to|don't forget to|remember to|make sure (?:to|i)|let's)\\b"
    private const val DAYISH = "today|tomorrow|tonight|sunday|monday|tuesday|wednesday|thursday|friday|saturday|next|this|the \\d|\\d"

    private fun find(said: String, parser: WhenParser): List<Thought> {
        val drafts = mutableListOf<Draft>()
        var waiting = "" // a date said on its own before the first task
        for (piece in Commands.split(forDates(said))) {
            val words = correct(piece.text, drafts, parser) ?: continue
            val (rest, dateWords) = takeDate(words, parser)
            // "I need milk" is something to get.
            val need = re("^(?:(?:$LEAD)*)(?:i|we)(?: really| also| still| just)* need (?!to\\b)").containsMatchIn(rest)
            val title = clean(rest).let { if (need && it.isNotEmpty() && !startsWithVerb(it)) "Get $it" else it }
            val date = if (dateWords.isEmpty()) null else parser.parse(words) ?: parser.parse(dateWords)
            val last = drafts.lastOrNull()
            if (title.isEmpty() || re("^(it's|it is|that's|due|it's due|which is|so|for|at|by|on|in|from|to|the|a|and|or)$").containsMatchIn(title)) {
                if (dateWords.isEmpty()) continue
                if (last != null && last.date == null && piece.joiner != "then") { last.date = date; last.dateWords = dateWords }
                else waiting = dateWords
                continue
            }
            val intent = re("^(?:$LEAD)*(?:$START)").containsMatchIn(words.trim())
            val verb = startsWithVerb(title)
            if (last != null && !intent && !verb) {
                if (isRemark(title)) { last.notes += words; continue }
                if (date == null && belongsTo(last, title, piece.joiner)) {
                    last.title += (if (piece.joiner in setOf("and", "plus", "also")) " and " else ", ") + title
                    last.words += " $title"
                    continue
                }
                // "milk and eggs tomorrow": the day is for the whole list.
                if (date != null && last.date == null && piece.joiner == "and" && last.hasVerb && belongsTo(last, title, piece.joiner) && !isEvent(title)) {
                    last.title += " and $title"; last.words += " $words"; last.date = date; last.dateWords = dateWords
                    continue
                }
            }
            var found = date
            var from = dateWords
            if (found == null && waiting.isNotEmpty()) { found = parser.parse(waiting); from = waiting }
            waiting = ""
            drafts += Draft(title, words, found, from, verb || intent)
        }
        return drafts.map { d ->
            val title = Tidy.sentence(oxford(d.title))
            val kind = kindOf(title)
            Thought(title, d.notes.joinToString(". ") { Tidy.sentence(it) }, kind, minutesFor(title, kind), d.date, if (d.date == null) "" else d.dateWords)
        }
    }

    /** "buy milk, no wait, eggs" and "call mom, scratch that, call dad". Returns what's still to be read. */
    private fun correct(text: String, drafts: MutableList<Draft>, parser: WhenParser): String? {
        val at = text.lastIndexOf("no wait ", ignoreCase = true)
        if (at < 0) return if (text.trim().equals("no wait", true)) null else text
        val before = text.substring(0, at).replace("no wait ", "", true).trim()
        val after = text.substring(at + 8).trim()
        if (after.isEmpty()) return before.ifEmpty { null }
        val (left, date) = takeDate(after, parser)
        if (date.isNotEmpty()) {
            // Only the date changed. Take the first one out and put the new one in.
            val (kept, old) = takeDate(before, parser)
            val limit = re("\\b(by|before|until|due)\\b").find(old)?.value
            val now = if (limit != null && !re("\\b(by|before|until|due)\\b").containsMatchIn(date)) "$limit $date" else date
            if (clean(left).isEmpty()) return if (before.isEmpty()) now else "$kept $now"
            return if (startsWithVerb(clean(left)) || before.isEmpty()) after else "$kept $left $now"
        }
        if (startsWithVerb(clean(after)) || before.isEmpty()) return after
        return clean(before).substringBefore(" ") + " " + after // "Buy" + "eggs"
    }

    /** Does a few words without a verb carry on the task before, or are they something new? */
    private fun belongsTo(last: Draft, title: String, joiner: String): Boolean {
        val words = title.split(" ")
        if (words.size > 5 || isEvent(title) && !isEvent(last.title)) return false
        if (joiner in setOf("then", "so", "but", "oh") || joiner.startsWith(".")) return false
        if (!last.hasVerb) return joiner == "and" && last.title.contains(", ") // "gym, laundry, groceries" are three things
        if (joiner == "and" || joiner == "plus") return true
        return last.title.substringBefore(" ").lowercase() in listVerbs || last.title.contains(",")
    }

    private val listVerbs = setOf("buy", "get", "grab", "order", "pick", "call", "text", "email", "message", "invite", "pack", "bring", "ask", "tell", "clean", "wash", "return", "print", "find", "take", "send", "visit")

    private fun isRemark(title: String) =
        re("^(it|it's|its|that|that's|this|he|he's|she|she's|they|they're|because|cause|since|which|who|there(?:'s| is)(?: an?\\b)?|if|when|make sure it|not too|or|with|without|for|about|at|near|around|like|but|something|somewhere|maybe the|preferably|ideally|i was|i am|i'm|we were|i already|my \\w+ (?:is|was|has|said|asked|wants|needs))\\b").containsMatchIn(title)

    private const val EVENTS = "appointment|meeting|interview|birthday|party|class|lesson|flight|exam|wedding|concert|game|practice|rehearsal|reservation|play|recital|checkup|check-up|deadline|dinner|lunch|brunch|breakfast"

    /** "Dentist appointment", but not "Priya to dinner". */
    private fun isEvent(title: String) = re("(?<!\\b(?:to|for|after|before|at) )\\b(?:$EVENTS)\\b").containsMatchIn(title)

    /** Words people start with that aren't part of the task. */
    private const val LEAD = "(?:so|ok|okay|well|yeah|yes|hey|oh|also|then|and|but|maybe|probably|actually|basically|just|next|first|firstly|second|secondly|third|lastly|finally|after that|afterwards|after which|later on|hopefully|please|" +
        "one day|some ?day|at some point|sometime|eventually|whenever|no rush but|in the future|i also|the other thing is|another thing is|and another thing|oh and)[,]?\\s+"
    private const val WISH = "(?:(?:i|we)(?: really| also| still| just| probably| definitely)* (?:need|have|want|got|ought|plan|hope|am going|are going|am trying|would like|would love|will have|will need) to|" +
        "(?:i|we)(?:'d| would)(?: really)? (?:like|love) to|(?:i|we)'(?:ve got|m going|re going|ll need|ll have|m trying|m planning|m supposed) to|(?:i|we)(?: really| also| still| just| probably| definitely)* (?:should|must|gotta|wanna|will|can|could|might|may)(?: probably| really| also)?|" +
        "(?:i|we)'(?:ll|m gonna|re gonna)|(?:i|we)(?:'ve)? gotta|i(?:'m| am| was)? (?:thinking|thinking about|thinking of)(?: i should)?|remind me(?: that i (?:need|have) to| to| about)|(?:please )?remember to|" +
        "(?:please )?(?:don't|do not) (?:let me )?forget(?: to| about)?|make sure (?:to|i|we)|can you|could you|let's|let me|(?:i|we) need|it would be (?:nice|good|great|cool) to|need to|have to|want to|gotta|got to|going to|gonna|" +
        "add(?= .+ to (?:my|the) list)|there(?:'s| is)(?: an?\\b)?|(?:i|we) have(?! (?:to|been|had|no|never|always|not)\\b)(?: an?\\b)?)\\s+"

    private fun clean(text: String): String {
        var s = text.trim { it.isWhitespace() || it in ".,;:!?-" }
        while (true) {
            val next = re("^(?:$LEAD|$WISH)").replace("$s ", "").trim()
            if (next == s) break
            s = next
        }
        s = re("\\s+to (?:my|the) (?:to-?do )?list$").replace(s, "")
        s = re("[,\\s]+(?:please|or something|or whatever|and stuff|too|as well|soon|asap|as soon as possible|urgently|later|some ?day|one day|eventually|at some point|sometime|some time|whenever|no rush|i guess|i think|if i can|if possible|though|for sure|you know)$").replace(s, "")
        s = re("^(?:to|be|get to)\\s+(?=\\w)").replace(s, "")
        s = re("\\bmyself$").replace(s, "myself").replace(Regex("\\s+"), " ")
        return s.trim { it.isWhitespace() || it in ".,;:!?-" }
    }

    // Dates

    private const val PART = "(?:morning|afternoon|evening|night)"
    private const val CLOCK = "(?:(?:at|by|around|before|from) )?(?:\\d{1,2}(?::\\d{2})? ?[ap]m\\b|\\d{1,2}:\\d{2}\\b|noon\\b)|(?:at|by|around|before) \\d{1,2}(?: o'?clock)?\\b(?! ?(?:st|nd|rd|th|minute|min|hour|day|week|month|dollar|percent|people))"
    private val DATE = Regex("(?<![\\w'-])(?:(?:is |are )?(?:due |starting |sometime |some time |early |late |first thing |right )?(?:on |by |before |until |for |around |over |in )?(?:" +
        "(?:the )?day after tomorrow(?: $PART)?|tomorrow(?: $PART)?|today|tonight|this $PART|" +
        "(?:the )?end of (?:the |this |next )?(?:day|week|month|year)|(?:every|each) (?:single )?(?:day|$PART|week|weekend|month|year)|everyday|daily|weekly|monthly|yearly|annually|" +
        "(?:next|this) (?:week|weekend|month|year)|the weekend|(?:next |this |every |each )?(?:sun|mon|tues|wednes|thurs|fri|satur)days?(?: $PART)?|" +
        "christmas(?: eve| day)?|new year'?s?(?: eve| day)?|valentine'?s(?: day)?|halloween|" +
        "${WhenParser.MONTH} (?:the )?\\d{1,2}(?:st|nd|rd|th)?(?:,? \\d{4})?|(?:the )?\\d{1,2}(?:st|nd|rd|th)? (?:of )?${WhenParser.MONTH})(?!')\\b" +
        "|(?:in|within) (?:the next |like |about )?${WhenParser.COUNT} (?:minute|min|hour|day|week|month|year)s?\\b|${WhenParser.COUNT} (?:minute|hour|day|week|month|year)s? from now\\b" +
        "|(?:on |by |before |until )?the (?:\\d{1,2}(?:st|nd|rd|th)|first|second|third|fifth|tenth|fifteenth|twentieth) of (?:the|every|each) month\\b|(?:on|by|before|until) the \\d{1,2}(?:st|nd|rd|th)\\b|(?:in|by|before|until) ${WhenParser.MONTH}\\b(?!')|in the $PART\\b|$CLOCK)", RegexOption.IGNORE_CASE)

    /** Takes the date words out, and says what they were. */
    private fun takeDate(text: String, parser: WhenParser): Pair<String, String> {
        val found = DATE.findAll(text).filter { parser.parse(it.value.trim()) != null }.toList()
        if (found.isEmpty()) return text to ""
        val rest = StringBuilder()
        var from = 0
        for (m in found) { rest.append(text, from, m.range.first).append(' '); from = m.range.last + 1 }
        rest.append(text, from, text.length)
        // Kept as one stretch of the note, so it can be found in it again.
        val words = text.substring(found.first().range.first, found.last().range.last + 1).trim()
        return rest.toString().replace(Regex("\\s+"), " ").trim() to words
    }

    // Kinds

    private val moreVerbs = ("add adjust aim air archive assemble be book-keep borrow break brush burn catch celebrate choose clear collect compare confirm connect cover decide decorate deliver design dig discuss draw drive dry eat " +
        "email empty enroll enter explore figure finalize follow forward freeze frame gather give google groom hand harvest have help hike host invite invoice join jog keep label lay leave lend let lift list listen load lock log " +
        "maintain manage measure memorize negotiate notify paint pause photograph pickup plant polish post pray present process publish pull push put quit refill refund register reheat remove rent request research reschedule rest resume " +
        "revise ride rinse sand save scan search secure setup sew share shave shop show shovel sign skip sleep solve spend spray stack stock stop store subscribe switch sync tape teach thank throw tighten touch track train translate " +
        "travel treat turn type unload unpack unplug upgrade use vote wait warm wear weed wipe work wrap").split(" ").toSet()

    private fun startsWithVerb(title: String): Boolean {
        val words = title.lowercase().split(" ")
        val first = words[0].trim(',')
        if (words.size == 1) return first in setOf("exercise", "meditate", "stretch", "vacuum", "swim", "run", "iron", "mop", "dust", "pray", "journal", "declutter", "pack", "sweep")
        // "work meeting", "drive test", "water bottle" and "light bulbs" are things, not doing words.
        if (first in twoWays && words[1] in nounAfter && words.size <= 3) return false
        if (first.endsWith("s") && first !in setOf("discuss", "process", "dress")) return false
        return first in moreVerbs || Commands.stem(first) in Commands.groupOf && !first.endsWith("ed") && !first.endsWith("ing")
    }
    private val twoWays = setOf("work", "water", "test", "post", "play", "book", "tape", "record", "air", "light", "check", "paint", "phone", "drive", "wash", "study", "run", "swim", "face", "hand", "change", "pack", "file")
    private val nounAfter = setOf("bottle", "bottles", "filter", "filters", "meeting", "test", "shoes", "bag", "bags", "card", "cards", "book", "books", "sheet", "sheets", "party", "guide", "list", "mat", "mats", "machine", "towels", "cream", "oil", "board")

    private val kinds: List<Pair<Kind, Regex>> = listOf(
        Kind.health to "gym|workout|work out|exercise|doctor|dentist appointment|doctor's|physical|therapy|therapist|checkup|check-up|vaccine|flu shot|prescription|medicine|vitamins|meditate|yoga|jog|swim|stretch|go for a (?:run|walk)|go running|blood test|eye exam",
        Kind.call to "^(?:call|phone|ring|text|email|message|reply|respond|write (?:to|back)|speak|talk|ask|tell|thank|invite|facetime|get back to|check in with|follow up)",
        Kind.errand to "^(?:drop|return|pick up my|pick up the (?:kids|package|laundry|dry)|mail|ship|collect|deliver|take .+ to (?:the|a) )|\\b(?:returns|post office|dry cleaning|dry cleaner)\\b",
        Kind.buy to "^(?:buy|get|grab|order|purchase|pick up|shop)\\b|\\bgroceries\\b|\\bgrocery\\b",
        Kind.admin to "^(?:pay|renew|file|sign|submit|register|apply|cancel|book|schedule|reserve|fill|print|scan|transfer|deposit|update|finish the|review|send|prepare|confirm|invoice|vote|back up)\\b|\\b(?:bill|taxes|tax|passport|license|insurance|rent|invoice|report|resume|form|bank|visa|meeting|interview)\\b",
        Kind.home to "^(?:clean|tidy|wash|vacuum|mop|scrub|dust|organize|declutter|fix|repair|mend|water|sweep|mow|trim|iron|fold|hang|replace|install|paint the|empty|unload|load|change the|take out)\\b|\\b(?:laundry|dishes|dishwasher|trash|garden|lawn|garage|closet)\\b",
        Kind.make to "^(?:make|cook|bake|build|create|draw|paint|sew|knit|design|write|record|decorate|wrap)\\b",
        Kind.learn to "^(?:learn|study|practice|research|memorize|take a class)\\b|\\b(?:lesson|course|homework|exam|class)\\b",
        Kind.watch to "^(?:watch|read|listen)\\b|\\b(?:movie|podcast|book club)\\b",
        Kind.goOut to "^(?:go|visit|see|meet|attend|try|hike|travel|explore|have (?:dinner|lunch|brunch|coffee|drinks))\\b|\\b(?:trip|dinner|lunch|brunch|party|concert|wedding|birthday|vacation|flight|picnic|date night|museum|beach)\\b",
        Kind.health to "\\b(?:dentist|run|walk|appointment)\\b",
    ).map { it.first to Regex(it.second, RegexOption.IGNORE_CASE) }

    fun kindOf(title: String): Kind = kinds.firstOrNull { it.second.containsMatchIn(title) }?.first ?: Kind.idea

    private fun minutesFor(title: String, kind: Kind): Int {
        val t = title.lowercase()
        return when {
            re("^(text|message|reply|respond|water|feed|pay|sign|print|charge|take out|thank|confirm|cancel|set|turn|check)\\b").containsMatchIn(t) -> 5
            re("\\b(trip|vacation|wedding|hike|garage|taxes|paint the|build|assemble|move house)\\b").containsMatchIn(t) -> 240
            re("\\b(report|movie|laundry|dinner|party|concert|essay|bake)\\b").containsMatchIn(t) -> 120
            else -> when (kind) {
                Kind.call, Kind.admin -> 15
                Kind.buy, Kind.errand, Kind.home, Kind.idea -> 30
                Kind.make, Kind.learn, Kind.health, Kind.watch -> 60
                Kind.goOut -> 120
            }
        }
    }

    /** "Buy milk, eggs, bread" reads better as "Buy milk, eggs and bread". */
    private fun oxford(title: String): String {
        val at = title.lastIndexOf(", ")
        return if (at < 0 || title.contains(" and ", true)) title else title.substring(0, at) + " and " + title.substring(at + 2)
    }

    private val cache = HashMap<String, Regex>()
    private fun re(p: String) = synchronized(cache) { cache.getOrPut(p) { Regex(p, RegexOption.IGNORE_CASE) } }
}
