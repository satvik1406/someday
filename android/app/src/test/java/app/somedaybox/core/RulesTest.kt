package app.somedaybox.core

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

internal fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): LocalDateTime = LocalDateTime.of(y, m, d, h, min)

/** The same checks as Tests/main.swift. */
class RulesTest {
    private val now = at(2027, 1, 6, 10) // a Wednesday
    private val parser = WhenParser(now)
    private val failed = mutableListOf<String>()
    private var count = 0
    private fun check(ok: Boolean, name: String) { count++; if (!ok) failed += name }
    private fun finish() { println("$count checks"); assertEquals("", failed.joinToString("\n")) }

    @Test fun spokenDates() {
        for ((words, want) in Sentences.dates) { val got = parser.parse(words); check(got == want, "\"$words\" got $got, wanted $want") }
        val saturday = WhenParser(at(2027, 1, 9, 10))
        check(saturday.parse("this weekend")?.date == at(2027, 1, 9), "\"this weekend\" on a Saturday is today")
        check(saturday.parse("next Friday")?.date == at(2027, 1, 15), "\"next Friday\" on a Saturday is 6 days away")
        for ((day, want) in listOf(9 to 11, 10 to 18, 11 to 18)) {
            check(WhenParser(at(2027, 1, day, 10)).parse("next week")?.date == at(2027, 1, want), "\"next week\" said on January $day")
        }
        finish()
    }

    private fun tidy(title: String, notes: String, date: String, said: String, one: Boolean = true) = Tidy.thought(title, notes, date, Kind.buy, 20, said, one, parser)

    @Test fun suggestedTasksAreChecked() {
        check(tidy("Buy groceries", "", "", "call mom on Sunday", one = false) == null, "an invented task is dropped")
        check(tidy("Fix the desk", "", "by Friday", "fix the desk")?.`when` == null, "an invented deadline is dropped")
        check(tidy("Trash", "", "every Monday at 6", "trash every Monday night")?.`when`?.date == at(2027, 1, 11, 19), "an invented time is dropped")
        check(tidy("Pay rent on Friday", "", "Friday", "pay rent on Friday")?.title == "Pay rent", "the date is taken out of the title")
        check(tidy("Take out the trash every Monday night", "", "", "take out the trash every Monday night")?.title == "Take out the trash", "a repeat is taken out of the title")
        check(tidy("Plan the day", "", "", "plan the day")?.title == "Plan the day", "ordinary titles are left alone")
        check(tidy("Remind me to email Priya", "", "tomorrow", "remind me to email Priya tomorrow")?.title == "Email Priya", "\"remind me to\" is left out")
        val shop = listOf("Buy dog food", "Buy paper towels", "Buy soap").map { Thought(it, kind = Kind.buy) }
        check(Tidy.checked(shop, "", parser).map { it.title } == listOf("Buy dog food, paper towels and soap"), "shopping is one task")
        check(Tidy.checked(emptyList(), "call Sam tomorrow", parser).first().`when`?.date == at(2027, 1, 7), "your own words are kept if nothing else works")
        finish()
    }

    private fun thoughts(said: String, tasks: List<Pair<String, String>>, one: Boolean) =
        Tidy.checked(tasks.mapNotNull { Tidy.thought(it.first, "", it.second, Kind.idea, 15, said, one, parser) }, said, parser)
    private fun plan(said: String, vararg tasks: Pair<String, String>) = thoughts(said, tasks.toList(), false).map { it.`when`?.date }

    @Test fun oneDayForAWholePlan() {
        val tmrw = at(2027, 1, 7); val fri = at(2027, 1, 8); val sat = at(2027, 1, 9)
        check(plan("I want to I want to go to the gym tomorrow, and after that, I need to, uh, see for dance options. I need to do some returns and maybe watch a movie.",
            "Go to the gym" to "tomorrow", "See for dance options" to "", "Do some returns" to "", "Watch a movie" to "") == listOf(tmrw, tmrw, tmrw, tmrw), "\"tomorrow\" covers the whole plan")
        check(plan("tomorrow at 6 I have gym then do returns", "Gym" to "tomorrow at 6", "Do returns" to "") == listOf(at(2027, 1, 7, 18), tmrw), "the day carries over but not the time")
        check(plan("call the dentist by Friday and buy milk", "Call the dentist" to "by Friday", "Buy milk" to "") == listOf(fri, null), "a deadline stays with its own task")
        check(plan("email Sam by Wednesday no wait Friday, and get tape", "Email Sam" to "Friday", "Get tape" to "") == listOf(fri, null), "a corrected deadline does too")
        check(plan("tomorrow clean the car, and at some point learn guitar", "Clean the car" to "tomorrow", "Learn guitar" to "") == listOf(tmrw, null), "\"at some point\" stays open")
        check(plan("tomorrow clean the car and vacuum, Saturday see Alex and buy shoes", "Clean the car" to "tomorrow", "Vacuum" to "", "See Alex" to "Saturday", "Buy shoes" to "") == listOf(tmrw, tmrw, sat, sat), "a new day takes over from there")
        check(plan("dentist appointment Thursday at 3:30 and fix the desk", "Dentist appointment" to "Thursday at 3:30", "Fix the desk" to "") == listOf(at(2027, 1, 7, 15, 30), null), "an appointment stays by itself")
        check(plan("trash every Monday and buy soap", "Trash" to "every Monday", "Buy soap" to "") == listOf(at(2027, 1, 11), null), "a repeat stays by itself")
        check(plan("this weekend visit grandma water the garden", "Visit grandma" to "", "Water the garden" to "") == listOf(sat, sat), "a missed date is found")
        check(plan("today reply to Mark and book a table, tomorrow drop off the laundry", "Reply to Mark" to "today", "Book a table" to "tomorrow", "Drop off the laundry" to "tomorrow") == listOf(at(2027, 1, 6), at(2027, 1, 6), tmrw), "a day said later doesn't apply to earlier tasks")
        finish()
    }

    private fun asks(said: String, vararg tasks: Pair<String, String>): String? = Tidy.question(thoughts(said, tasks.toList(), tasks.size == 1), said, parser)?.text

    @Test fun questions() {
        check(asks("dentist appointment Thursday at 3:30 and fix the desk", "Dentist appointment" to "Thursday at 3:30", "Fix the desk" to "") == "Is “Fix the desk” for tomorrow too?", "asks if an appointment's day covers the rest")
        check(asks("buy milk and call mom tomorrow", "Buy milk" to "", "Call mom" to "tomorrow") == "Is “Buy milk” for tomorrow too?", "asks when the day comes last")
        check(asks("renew my license soon", "Renew my license" to "") == "When is “Renew my license”?", "asks what \"soon\" means")
        check(asks("call the dentist by Friday and buy milk", "Call the dentist" to "by Friday", "Buy milk" to "") == null, "doesn't ask about clear deadlines")
        check(asks("learn pasta and fix the desk", "Learn pasta" to "", "Fix the desk" to "") == null, "doesn't ask when no day was mentioned")
        check(asks("tomorrow clean the car, and someday learn guitar", "Clean the car" to "tomorrow", "Learn guitar" to "") == null, "doesn't ask about \"someday\"")
        check(Tidy.mightAsk("dentist Thursday at 3:30 and fix the desk", parser) && Tidy.mightAsk("renew it soon", parser) && !Tidy.mightAsk("learn to surf", parser) && !Tidy.mightAsk("buy milk and fix the desk", parser), "only waits when it might ask")
        fun ask() = Box().also { b ->
            val id = b.add("buy milk and call mom tomorrow", now)!!
            val t = listOf(Thought("Buy milk", kind = Kind.buy), Thought("Call mom", kind = Kind.call, `when` = When(at(2027, 1, 7)), whenWords = "tomorrow"))
            b.sort(id, t)
            b.ask(Tidy.question(t, "buy milk and call mom tomorrow", parser)!!, id, id, 2)
        }
        val yes = ask(); yes.answer(yes.questions[0].id, 0, now)
        val no = ask(); no.answer(no.questions[0].id, 1, now)
        check(yes.items.map { it.due } == listOf(at(2027, 1, 7), at(2027, 1, 7)) && yes.openQuestion == null, "yes sets the date and clears the question")
        check(no.items.map { it.due } == listOf(null, at(2027, 1, 7)) && no.openQuestion == null, "no leaves it open and clears the question")
        finish()
    }

    @Test fun lists() {
        val box = Box()
        check(box.add("  \n ", now) == null && box.items.isEmpty(), "blank text is not added")
        val note = box.add("call mom Sunday and learn pasta", at(2027, 1, 2))!!
        val sorted = listOf(Thought("Call mom", kind = Kind.call, minutes = 15, `when` = When(at(2027, 1, 10))), Thought("Learn pasta", kind = Kind.learn))
        check(box.sort(note, sorted) && box.items.size == 2, "one note becomes two tasks")
        check(box.items.map { it.capture }.toSet().size == 1 && box.items.map { it.id }.toSet().size == 2, "tasks from one note stay linked")
        check(box.items.all { it.said == "call mom Sunday and learn pasta" }, "your exact words are kept")
        check(!box.sort(note, sorted), "a note is only sorted once")
        check(box.comingUp(now).map { it.text } == listOf("Call mom") && box.someday.map { it.text } == listOf("Learn pasta"), "dated and undated are separate")
        check(box.today(at(2027, 1, 10, 8)).map { it.text } == listOf("Call mom"), "it shows in Today on the day")
        check(!box.isLate(box.items[0], at(2027, 1, 10, 23)) && box.isLate(box.items[0], at(2027, 1, 11, 1)), "late only once the day is over")
        val pasta = box.items[1].id
        box.update(pasta) { it.copy(todaySince = at(2027, 1, 5, 23)) }
        box.returnStaleToday(now)
        check(box.someday.map { it.id } == listOf(pasta), "yesterday's pick goes back")
        check(box.choices(15, at(2027, 1, 9)).map { it.text } == listOf("Call mom"), "15 minutes only offers short things")

        val rep = Box(listOf(Item("Rent", now, due = at(2027, 1, 31), repeats = Repeats.monthly, steps = listOf(Step("a", true)))))
        rep.finish(rep.items[0].id, at(2027, 1, 31, 12))
        check(rep.items[0].due == at(2027, 2, 28) && rep.items[0].doneAt == null && rep.done.size == 1, "a repeat moves to the next date")
        check(rep.items[0].steps.all { !it.done }, "its steps start fresh")
        val late = Box(listOf(Item("Plants", now, due = at(2027, 1, 1), repeats = Repeats.daily)))
        late.finish(late.items[0].id, now)
        check(late.items[0].due == at(2027, 1, 7), "a missed repeat skips to tomorrow")

        check(box.reminders(now).map { it.date } == listOf(at(2027, 1, 9, 18), at(2027, 1, 10, 9)), "a deadline reminds the evening before and that morning")
        val timed = Box(listOf(Item("Gym", now, due = at(2027, 1, 6, 10, 30), hasTime = true)))
        check(timed.reminders(now).map { it.date } == listOf(at(2027, 1, 6, 10, 30)), "reminders in the past are skipped")
        timed.finish(timed.items[0].id, now)
        check(timed.reminders(now).isEmpty(), "finished things don't remind")
        box.replan(now)
        check(box.plan.size == 12 && box.plan[0].date == at(2027, 1, 10, 10) && box.plan.all { it.itemID == pasta }, "nudges are only for things with no deadline")
        val old = box.add("old", at(2026, 12, 1))!!
        box.replan(at(2027, 1, 11))
        check(box.plan[0].itemID == old, "a nudged item goes to the back")
        box.frequency = NudgeFrequency.never; box.replan(now)
        check(box.plan.isEmpty(), "never plans nothing")

        val copy = Box.from(box.json())
        check(copy == box, "saving and loading keeps everything")
        box.merge(copy)
        check(box.items.size == 3, "importing twice makes no duplicates")
        check(Box.from("""{"items":[{"text":"Old one","added":"2026-12-01T00:00","id":"x","new":1}]}""").items.first().text == "Old one", "a list with missing or unknown parts still opens")
        finish()
    }

    @Test fun nothingDisappears() {
        val all = listOf(Item("a", now), Item("b", now))
        val bin = Box(all)
        bin.items = emptyList(); bin.keepRemoved(all, now)
        check(bin.trash.size == 2, "even an emptied list is kept")
        bin.restore(all[0].id)
        check(bin.items.map { it.text } == listOf("a") && bin.trash.map { it.item.text } == listOf("b"), "deleted things can be restored")
        bin.keepRemoved(bin.items, now.plusDays(31))
        check(bin.trash.isEmpty(), "deleted things go after 30 days")
        val gone = Box(listOf(all[0]))
        gone.keepRemoved(all, now)
        gone.erase(setOf(all[1].id))
        check(gone.trash.isEmpty() && gone.items.map { it.text } == listOf("a"), "erasing clears recently deleted and leaves the rest")
        finish()
    }

    // Voice commands

    private fun list(titles: List<String>, due: LocalDateTime? = null) = titles.mapIndexed { n, t -> Item(t, now.minusSeconds(n.toLong()), due = due) }
    private val sample = list(listOf("Call the dentist", "Buy milk and eggs", "Go to the gym", "Finish the report", "Fix the wobbly desk", "Learn to make fresh pasta", "Pay the electric bill", "Watch the new Dune movie", "Water the plants", "Email Sam the contract"))
    private val twins = list(listOf("Call the dentist about the crown", "Call the dentist for Mia", "Buy running shoes", "Buy school shoes", "Plan the party", "Gym"))

    /** Describes what a note did, such as "done:Call the dentist; rest:buy soap". */
    private fun hear(said: String, items: List<Item> = sample): String {
        val r = Commands.read(said, items, parser) ?: return "-"
        fun name(id: String) = items.first { it.id == id }.text
        return (r.acts.map { when (it) {
            is Commands.Act.Done -> "done:" + name(it.id)
            is Commands.Act.Drop -> "drop:" + name(it.id)
            is Commands.Act.Shift -> "move:" + name(it.id) + ">" + Commands.say(it.to, parser)
            is Commands.Act.Log -> "log:" + it.words
        } } + r.asks.map { "ask:${it.text}[${it.choices.joinToString("|") { c -> c.label }}]" } + if (r.rest.isEmpty()) emptyList() else listOf("rest:" + r.rest)).joinToString("; ")
    }

    @Test fun voiceCommands() {
        for ((said, want) in Sentences.spoken) { val got = hear(said); check(got == want, "\"$said\" gave $got, wanted $want") }
        for ((said, want) in Sentences.confusing) { val got = hear(said, twins); check(got == want, "\"$said\" with lookalikes gave $got, wanted $want") }
        for (story in Sentences.stories) { val got = hear(story); check(!got.contains("done:"), "not done: \"$story\" gave $got") }
        check(hear("I went to the gym", list(listOf("Gym", "Try the bouldering gym with Alex"))) == "done:Gym", "an exact match beats a loose one")
        check(hear("I called the dentist", list(listOf("Call the dentist", "Call the dentist for Mia"))).contains("Which one"), "two close matches always ask")
        check(hear("I called mom", emptyList()) == "log:Called mom", "an empty list is fine")
        check(hear("I finished work late so remind me to go to the gym tomorrow") == "log:Finished work late; rest:remind me to go to the gym tomorrow", "\"so remind me\" starts something new")
        finish()
    }

    private fun after(said: String, items: List<Item>, answer: Int? = null) = Box(items).also { b ->
        val id = b.add(said, now)!!
        Commands.read(said, items, parser)?.let { b.obey(it, id, now) }
        if (answer != null) b.question(id)?.let { b.answer(it.id, answer, now) }
    }

    @Test fun commandsChangeTheList() {
        var v = after("I called the dentist", twins)
        check(v.done.isEmpty() && v.openQuestion != null && v.items.size == twins.size, "nothing is ticked off until you pick")
        v = after("I called the dentist", twins, 1)
        check(v.done.map { it.text } == listOf("Call the dentist for Mia") && v.openQuestion == null, "picking one finishes only that one")
        v = after("I called the dentist", twins, 2)
        check(v.done.map { it.text } == listOf("Called the dentist") && v.items.count { it.doneAt == null } == twins.size, "picking neither keeps what you said")
        v = after("cancel the gym", sample, 1)
        check(v.items.first().said == "Cancel the gym" && v.items.first().tasksOnly && v.items.size == sample.size + 1, "\"no, keep it\" makes it a new task")
        v = after("forget about the shoes", twins, 0)
        check(v.items.map { it.text }.let { "Buy school shoes" in it && "Buy running shoes" !in it }, "picking one to remove removes only that one")
        v = after("I called the dentist and I need to buy soap", sample)
        check(v.items.first { it.needsSorting }.said == "I need to buy soap" && v.done.size == 1, "the rest of the note still gets sorted")
        val six = listOf(Item("Gym", now, due = at(2027, 1, 7, 18), hasTime = true))
        check(after("move the gym to Friday", six).items[0].due == at(2027, 1, 8, 18), "moving to a day keeps the time")
        check(after("move the gym to 7", six).items[0].due == at(2027, 1, 7, 19), "moving to a time keeps the day")
        check(after("I called the dentist and bought shoes", twins).questions.size == 2, "two unclear things are two questions")
        finish()
    }

    @Test fun eveningAndAlerts() {
        val eve = Box(list(listOf("Gym"), at(2027, 1, 6)) + list(listOf("Report"), at(2027, 1, 8)) + list(listOf("Pasta")))
        val ins = eve.checkIns(now)
        check(ins.first().first == at(2027, 1, 6, 20, 30) && ins.first().second.map { it.text } == listOf("Gym"), "the check-in lists what's left today")
        check(ins.first { it.first == at(2027, 1, 8, 20, 30) }.second.size == 2, "later check-ins count what's due by then")
        check(Box(list(listOf("Pasta"))).checkIns(now).isEmpty(), "no check-in when nothing is planned")
        eve.replan(now)
        val alerts = eve.alerts(now)
        check(alerts.map { it.date } == alerts.map { it.date }.sorted(), "alerts come in order")
        check(alerts.first().let { it is Alert.Evening && it.date == at(2027, 1, 6, 20, 30) }, "the first alert is tonight's check-in")
        check(alerts.any { it is Alert.Due && it.item.text == "Report" && it.text == "Due tomorrow" && it.date == at(2027, 1, 7, 18) }, "a deadline is announced the evening before")
        check(alerts.any { it is Alert.Nudge && it.item.text == "Pasta" }, "undated things get a nudge")
        eve.again = listOf(PlannedNudge(at(2027, 1, 6, 11), eve.items[0].id))
        check(eve.alerts(now).first().let { it is Alert.Due && it.date == at(2027, 1, 6, 11) }, "\"in an hour\" comes back in an hour")
        eve.finish(eve.items[0].id, now); eve.replan(now)
        check(eve.again.isEmpty() && eve.alerts(now).none { it is Alert.Due && it.item.text == "Gym" }, "not once it's done")
        eve.checkIn = CheckIn(on = false)
        check(eve.checkIns(now).isEmpty(), "the check-in can be turned off")
        finish()
    }

    @Test fun speechAcrossPauses() {
        val t = Transcript()
        listOf("Build", "Build a", "Build a bookshelf for", "Build a book shelf for the hall").forEach(t::receive)
        check(t.text == "Build a book shelf for the hall", "live corrections replace earlier words")
        listOf("and", "and paint", "and paint it white").forEach(t::receive)
        check(t.text == "Build a book shelf for the hall and paint it white", "words before a pause are kept")
        t.receive("Build a book shelf for the hall and paint it white")
        check(t.text == "Build a book shelf for the hall and paint it white", "a full final result is not doubled")
        finish()
    }
}
