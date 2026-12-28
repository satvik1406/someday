package app.somedaybox.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Rambles, and the tasks that should come out: "Title @date #kind (notes)". */
class SplitterTest {
    private val parser = WhenParser(at(2027, 1, 6, 10)) // a Wednesday
    private fun sort(said: String) = Splitter.sort(said, parser).joinToString("; ") { t ->
        t.title + (t.`when`?.let { " @" + DueText.short(it.date, it.hasTime, parser.now) + (it.repeats?.let { r -> " ${r.name}" } ?: "") } ?: "") + if (t.notes.isEmpty()) "" else " (${t.notes})"
    }

    private val rambles = listOf(
        // One thing
        "call the dentist" to "Call the dentist",
        "I need to call the dentist tomorrow" to "Call the dentist @Tomorrow",
        "remind me to email Priya by Friday" to "Email Priya @Friday",
        "um so I really need to renew my passport" to "Renew my passport",
        "don't forget to take out the trash every Monday night" to "Take out the trash @Monday, 7 PM weekly",
        "tomorrow at 6 I have gym" to "Gym @Tomorrow, 6 PM",
        "one day I'd love to see Japan" to "See Japan",
        "dentist appointment Thursday at 3:30" to "Dentist appointment @Tomorrow, 3:30 PM",
        "I have a dentist appointment on Thursday at 3:30 pm" to "Dentist appointment @Tomorrow, 3:30 PM",
        "plan the day" to "Plan the day",
        "I should probably clean the garage at some point" to "Clean the garage",
        "email Sam tomorrow about the contract" to "Email Sam about the contract @Tomorrow",
        "gym" to "Gym",
        "learn to make fresh pasta" to "Learn to make fresh pasta",
        "help mom move on Saturday" to "Help mom move @Saturday",
        "call mom at 5 p.m." to "Call mom @Today, 5 PM",
        "buy a gift for Christmas" to "Buy a gift @Dec 25",
        "watch the World Cup final" to "Watch the World Cup final",
        "add batteries to my list" to "Batteries",
        // Lists stay together
        "buy milk and eggs" to "Buy milk and eggs",
        "buy milk, eggs, bread and butter" to "Buy milk, eggs, bread and butter",
        "get wrapping paper and tape tomorrow" to "Get wrapping paper and tape @Tomorrow",
        "call mom and dad" to "Call mom and dad",
        "go to the store and buy milk and eggs" to "Go to the store; Buy milk and eggs",
        "invite Sam, Alex and Priya to dinner on Saturday" to "Invite Sam, Alex and Priya to dinner @Saturday",
        // Several things
        "call the dentist and buy milk" to "Call the dentist; Buy milk",
        "gym, laundry, groceries" to "Gym; Laundry; Groceries",
        "I need to call the dentist I need to buy milk and I have to fix the desk" to "Call the dentist; Buy milk; Fix the desk",
        "call mom then clean the kitchen then go for a run" to "Call mom; Clean the kitchen; Go for a run",
        "Email the landlord about the broken heater by Wednesday, no wait, Tuesday, and get wrapping paper and tape, oh and I'd love to learn some guitar" to
            "Email the landlord about the broken heater @Tuesday; Get wrapping paper and tape; Learn some guitar",
        "I gotta email Sam the contract by Tuesday no sorry Friday it needs both signatures and get batteries and tape" to "Email Sam the contract it needs both signatures @Friday; Get batteries and tape",
        "email Sam the contract by Friday, it needs both signatures, and get batteries" to "Email Sam the contract @Friday (It needs both signatures); Get batteries",
        "I want to I want to go to the gym tomorrow, and after that, I need to, uh, see for dance options. I need to do some returns and maybe watch a movie." to
            "Go to the gym @Tomorrow; See for dance options @Tomorrow; Do some returns @Tomorrow; Watch a movie @Tomorrow",
        "tomorrow clean the car and vacuum, Saturday see Alex and buy shoes" to "Clean the car @Tomorrow; Vacuum @Tomorrow; See Alex @Saturday; Buy shoes @Saturday",
        "tomorrow I need to go to the gym, call mom and buy milk" to "Go to the gym @Tomorrow; Call mom @Tomorrow; Buy milk @Tomorrow",
        "tomorrow, gym, laundry, and call the bank" to "Gym @Tomorrow; Laundry @Tomorrow; Call the bank @Tomorrow",
        "call the dentist by Friday and buy milk" to "Call the dentist @Friday; Buy milk",
        "the school play is on Friday at 7 so I need to finish the costume by Thursday" to "The school play @Friday, 7 PM; Finish the costume @Tomorrow",
        "pay rent on the first of the month and water the plants every Sunday" to "Pay rent @Feb 1; Water the plants @Sunday weekly",
        "buy milk, no wait, eggs" to "Buy eggs",
        "call mom, scratch that, call dad" to "Call dad",
        "book flights to Boston and pack a bag, then text Alex" to "Book flights to Boston; Pack a bag; Text Alex",
        "buy dog food and also buy paper towels" to "Buy dog food and paper towels",
        "I need milk, bread and eggs" to "Get milk, bread and eggs",
        "Take my car to the shop on Monday. Pick up the dry cleaning." to "Take my car to the shop @Monday; Pick up the dry cleaning @Monday",
        // Harder ones
        "there's a meeting with Priya next Tuesday at 2 and I need to print the slides before that" to "Meeting with Priya @Tuesday, 2 PM; Print the slides before that",
        "I have to pick up the kids at 3 and make dinner" to "Pick up the kids @Today, 3 PM; Make dinner",
        "okay so tomorrow morning I want to go running and then shower and then finish the slides for Monday's meeting" to "Go running @Tomorrow, 9 AM; Shower @Tomorrow; Finish the slides for Monday's meeting @Tomorrow",
        "get a haircut, renew my gym membership and look into flights to Denver in March" to "Get a haircut; Renew my gym membership; Look into flights to Denver @Mar 1",
        "remind me to call Alex back and to send Sam the photos" to "Call Alex back; Send Sam the photos",
        "buy running shoes and a water bottle" to "Buy running shoes and a water bottle",
        "wash the car this weekend, it's really dirty" to "Wash the car @Saturday (It's really dirty)",
        "I was thinking maybe I should learn to play the piano" to "Learn to play the piano",
        "work meeting Friday at 10" to "Work meeting @Friday, 10 AM",
        "we need a new couch" to "Get a new couch",
        "fix the sink because it's leaking and call the plumber if that doesn't work" to "Fix the sink because it's leaking; Call the plumber if that doesn't work",
        "Mom's birthday is on March 3rd, buy her flowers" to "Mom's birthday @Mar 3; Buy her flowers @Mar 3",
        "drop off the package, pick up my prescription and get gas" to "Drop off the package; Pick up my prescription; Get gas",
        "tonight watch a movie with Alex, order pizza" to "Watch a movie with Alex @Today, 8 PM; Order pizza @Today",
        "meditate every day and read for 20 minutes" to "Meditate @Today daily; Read for 20 minutes",
        "schedule the dentist for next month and the vet for next week" to "Schedule the dentist @Feb 1; The vet @Monday",
        "clean the kitchen the bathroom and the living room" to "Clean the kitchen the bathroom and the living room",
        "submit the report by end of day" to "Submit the report @Today",
        "in two weeks check on the garden" to "Check on the garden @Jan 20",
    )

    @Test fun rambles() {
        val wrong = rambles.mapNotNull { (said, want) -> val got = sort(said); if (got == want) null else "\"$said\"\n   gave   $got\n   wanted $want" }
        println("${rambles.size} rambles")
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun kinds() {
        val want = mapOf("Call the dentist" to Kind.call, "Buy milk" to Kind.buy, "Go to the gym" to Kind.health, "Pay the electric bill" to Kind.admin, "Clean the kitchen" to Kind.home,
            "Learn guitar" to Kind.learn, "Watch the new Dune movie" to Kind.watch, "Return the shoes" to Kind.errand, "Bake a cake" to Kind.make, "Visit grandma" to Kind.goOut, "Dentist appointment" to Kind.health, "Something odd" to Kind.idea)
        assertEquals(want, want.mapValues { Splitter.kindOf(it.key) })
    }

    @Test fun neverInventsOrLosesWords() {
        // Every word in a title or note was really said, and odd input never crashes it.
        for (said in rambles.map { it.first } + listOf("", " ", ",,,", "and", "no wait", "tomorrow", "um", "i need to", "to", "no wait tuesday", "...and then", "🎸 lessons", "買い物", "a".repeat(5000), "buy ".repeat(400))) {
            val tasks = Splitter.sort(said, parser)
            assertEquals(said, true, tasks.isNotEmpty())
            val heard = said.lowercase()
            for (word in tasks.flatMap { (it.title + " " + it.notes).lowercase().split(Regex("[^\\p{L}\\p{N}']+")) }) assertEquals("\"$word\" in \"$said\"", true, word == "and" || word == "get" || heard.contains(word))
        }
    }
}
