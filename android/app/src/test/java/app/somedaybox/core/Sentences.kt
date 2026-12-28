package app.somedaybox.core

// Copied from Tests/main.swift, so both apps are held to the same sentences.
// Regenerate by hand if that file changes.
internal object Sentences {
    private fun t(words: String, date: java.time.LocalDateTime?, hasTime: Boolean, repeats: Repeats?) = words to date?.let { When(it, hasTime, repeats) }
    private fun t(said: String, want: String) = said to want

    val dates = listOf(
    t("today", at(2027, 1, 6), false, null), t("tomorrow", at(2027, 1, 7), false, null),
    t("tomorrow morning", at(2027, 1, 7, 9), true, null), t("tonight", at(2027, 1, 6, 20), true, null),
    t("by Friday", at(2027, 1, 8), false, null), t("this Friday", at(2027, 1, 8), false, null),
    t("next Friday", at(2027, 1, 15), false, null), t("next Tuesday at 2", at(2027, 1, 12, 14), true, null),
    t("on Wednesday", at(2027, 1, 13), false, null), t("this weekend", at(2027, 1, 9), false, null),
    t("next weekend", at(2027, 1, 16), false, null), t("next week", at(2027, 1, 11), false, null),
    t("by the end of the week", at(2027, 1, 8), false, null), t("end of the month", at(2027, 1, 31), false, null),
    t("next month", at(2027, 2, 1), false, null), t("end of next month", at(2027, 2, 28), false, null),
    t("in two weeks", at(2027, 1, 20), false, null), t("in like two weeks", at(2027, 1, 20), false, null),
    t("in 3 days", at(2027, 1, 9), false, null), t("in an hour", at(2027, 1, 6, 11), true, null),
    t("an hour from now", at(2027, 1, 6, 11), true, null),
    t("January 15th at 5pm", at(2027, 1, 15, 17), true, null), t("by the 15th", at(2027, 1, 15), false, null),
    t("the first of the month", at(2027, 2, 1), false, null), t("on March 3rd", at(2027, 3, 3), false, null),
    t("January 2nd", at(2028, 1, 2), false, null), t("June 5 2028", at(2028, 6, 5), false, null),
    t("before Christmas", at(2027, 12, 25), false, null), t("in June", at(2027, 6, 1), false, null),
    t("at 6", at(2027, 1, 6, 18), true, null), t("at 9", at(2027, 1, 7, 9), true, null), t("at 5:30 pm", at(2027, 1, 6, 17, 30), true, null),
    t("every Monday at 6", at(2027, 1, 11, 18), true, Repeats.weekly), t("every day", at(2027, 1, 6), false, Repeats.daily),
    t("every month", at(2027, 1, 6), false, Repeats.monthly),
    t("tomorrow no wait actually on Sunday", at(2027, 1, 10), false, null),
    t("someday", null, false, null), t("I may march over", null, false, null), t("buy 2 eggs", null, false, null),
    t("February 30", null, false, null), t("", null, false, null)
    )
    val spoken = listOf(
    // Finished
    t("I called the dentist", "done:Call the dentist"), t("called the dentist this morning", "done:Call the dentist"),
    t("um okay so I just called the dentist", "done:Call the dentist"), t("I've already paid the electric bill", "done:Pay the electric bill"),
    t("I went to the gym", "done:Go to the gym"), t("the report is done", "done:Finish the report"), t("I'm done with the report", "done:Finish the report"),
    t("mark the desk as done", "done:Fix the wobbly desk"), t("check off the gym", "done:Go to the gym"), t("I finished watching Dune", "done:Watch the new Dune movie"),
    t("I watered the plants and paid the electric bill", "done:Water the plants; done:Pay the electric bill"),
    t("I bought milk and eggs", "done:Buy milk and eggs"), t("I got the milk and the eggs", "done:Buy milk and eggs"),
    t("yesterday I emailed Sam the contract", "done:Email Sam the contract"), t("I sent Sam the contract", "done:Email Sam the contract"),
    t("I called the dentist about my tooth", "done:Call the dentist"),
    // Finished and new, together
    t("I called the dentist and bought milk and eggs, and remind me to email Priya tomorrow", "done:Call the dentist; done:Buy milk and eggs; rest:remind me to email Priya tomorrow"),
    t("I need to buy soap and I called the dentist", "done:Call the dentist; rest:I need to buy soap"),
    t("I finished the report and need to send it to Priya", "done:Finish the report; rest:need to send the report to Priya"),
    t("I called the dentist and defrost the chicken", "done:Call the dentist; rest:defrost the chicken"),
    // Not finished
    t("I need to finish the report", "-"), t("I have to call the dentist", "-"), t("finish the report by Friday", "-"), t("call the dentist", "-"),
    t("I haven't called the dentist", "-"), t("I didn't go to the gym", "-"), t("I almost finished the report", "-"), t("I finished half of the report", "-"),
    t("don't forget to call the dentist", "-"), t("when the report is done email Priya", "-"), t("once I've paid the electric bill check the balance", "-"),
    t("I called the dentist but he didn't answer", "-"), t("I called the dentist, no answer", "-"), t("I should have called the dentist", "-"),
    t("make sure the report is done by Friday", "-"), t("I got to call the dentist", "-"), t("get the report done by Friday", "-"), t("read the report", "-"),
    t("I want to have finished the report by Monday", "-"), t("did I call the dentist", "-"), t("I got an idea for an app about plants", "-"), t("I will have paid the electric bill", "-"),
    t("I finished it", "-"), t("I had a dream about the gym", "-"), t("remind me I called the dentist", "-"),
    // Never on the list
    t("I paid the parking ticket", "log:Paid the parking ticket"), t("I read an article about sleep", "-"), t("I bought soap and shampoo", "log:Bought soap and shampoo"),
    // Unsure
    t("I went to the dentist", "ask:Did you finish “Call the dentist”?[Yes|No]"), t("I bought milk", "ask:Is all of “Buy milk and eggs” done?[Yes, all|Not yet]"),
    // Moving
    t("move the gym to Friday", "move:Go to the gym>Friday"), t("can you push the dentist to next Tuesday at 3", "move:Call the dentist>Tuesday, 3 PM"),
    t("move the dentist and the gym to Friday", "move:Call the dentist>Friday; move:Go to the gym>Friday"),
    t("move the couch to the garage", "-"), t("move to Boston by Friday", "-"), t("change the oil by Friday", "-"), t("move the piano to Friday", "-"),
    t("postpone the gym", "ask:When should “Go to the gym” be?[Tomorrow|This weekend|Next week]"),
    t("I finished the report and move the gym to tomorrow", "done:Finish the report; move:Go to the gym>tomorrow"),
    // Taking off the list
    t("forget about the desk", "drop:Fix the wobbly desk"), t("take the pasta off my list", "drop:Learn to make fresh pasta"), t("I don't need to call the dentist anymore", "drop:Call the dentist"),
    t("never mind the desk", "drop:Fix the wobbly desk"), t("forget about the desk and the pasta", "drop:Fix the wobbly desk; drop:Learn to make fresh pasta"),
    t("cancel the gym", "ask:Take “Go to the gym” off your list?[Take it off|No, keep it]"), t("cancel my gym membership", "-"), t("delete the old photos", "-"), t("forget about the opera", "-")
    )
    val confusing = listOf(
    t("I called the dentist", "ask:Which one did you finish?[Crown|Mia|Neither]"), t("I called the dentist for Mia", "done:Call the dentist for Mia"),
    t("I bought shoes", "ask:Which one did you finish?[Running|School|Neither]"), t("I bought milk for the party", "log:Bought milk for the party"),
    t("I bought a gym bag", "ask:Did you finish “Gym”?[Yes|No]"), t("I went to the gym", "done:Gym"), t("move the dentist to Friday", "ask:Which one moves to Friday?[Crown|Mia|Neither]"),
    t("forget about the shoes", "ask:Which one should go?[Running|School|Neither]"), t("I called Alex", "log:Called Alex")
    )
    val stories = listOf("I was thinking I should call the dentist", "I told Sam I'd finish the report", "I wish I had paid the electric bill", "I hope the report is done soon", "Sam said he called the dentist",
              "I tried to fix the desk", "I forgot to call the dentist", "I missed the gym", "I started the report", "I planned to go to the gym", "I never went to the gym", "I might have finished the report",
              "tell Sam the report is done", "I called to book the dentist", "I thought about the report", "I was supposed to water the plants", "I wanted to go to the gym")
}
