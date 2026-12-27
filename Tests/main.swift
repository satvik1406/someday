import Foundation

var failures = 0
func check(_ ok: Bool, _ name: String) {
    print(ok ? "pass  \(name)" : "FAIL  \(name)")
    if !ok { failures += 1 }
}

var cal = Calendar(identifier: .gregorian)
cal.timeZone = TimeZone(identifier: "America/New_York")!
func at(_ y: Int, _ m: Int, _ d: Int, _ h: Int = 0, _ min: Int = 0) -> Date {
    cal.date(from: DateComponents(year: y, month: m, day: d, hour: h, minute: min))!
}
let now = at(2027, 1, 6, 10) // a Wednesday
let parser = WhenParser(now: now, calendar: cal)

// Spoken dates
let dates: [(String, Date?, Bool, Repeats?)] = [
    ("today", at(2027, 1, 6), false, nil), ("tomorrow", at(2027, 1, 7), false, nil),
    ("tomorrow morning", at(2027, 1, 7, 9), true, nil), ("tonight", at(2027, 1, 6, 20), true, nil),
    ("by Friday", at(2027, 1, 8), false, nil), ("this Friday", at(2027, 1, 8), false, nil),
    ("next Friday", at(2027, 1, 15), false, nil), ("next Tuesday at 2", at(2027, 1, 12, 14), true, nil),
    ("on Wednesday", at(2027, 1, 13), false, nil), ("this weekend", at(2027, 1, 9), false, nil),
    ("next weekend", at(2027, 1, 16), false, nil), ("next week", at(2027, 1, 11), false, nil),
    ("by the end of the week", at(2027, 1, 8), false, nil), ("end of the month", at(2027, 1, 31), false, nil),
    ("next month", at(2027, 2, 1), false, nil), ("end of next month", at(2027, 2, 28), false, nil),
    ("in two weeks", at(2027, 1, 20), false, nil), ("in like two weeks", at(2027, 1, 20), false, nil),
    ("in 3 days", at(2027, 1, 9), false, nil), ("in an hour", at(2027, 1, 6, 11), true, nil),
    ("an hour from now", at(2027, 1, 6, 11), true, nil),
    ("January 15th at 5pm", at(2027, 1, 15, 17), true, nil), ("by the 15th", at(2027, 1, 15), false, nil),
    ("the first of the month", at(2027, 2, 1), false, nil), ("on March 3rd", at(2027, 3, 3), false, nil),
    ("January 2nd", at(2028, 1, 2), false, nil), ("June 5 2028", at(2028, 6, 5), false, nil),
    ("before Christmas", at(2027, 12, 25), false, nil), ("in June", at(2027, 6, 1), false, nil),
    ("at 6", at(2027, 1, 6, 18), true, nil), ("at 9", at(2027, 1, 7, 9), true, nil), ("at 5:30 pm", at(2027, 1, 6, 17, 30), true, nil),
    ("every Monday at 6", at(2027, 1, 11, 18), true, .weekly), ("every day", at(2027, 1, 6), false, .daily),
    ("every month", at(2027, 1, 6), false, .monthly),
    ("tomorrow no wait actually on Sunday", at(2027, 1, 10), false, nil),
    ("someday", nil, false, nil), ("I may march over", nil, false, nil), ("buy 2 eggs", nil, false, nil),
    ("February 30", nil, false, nil), ("", nil, false, nil)
]
for (words, date, time, repeats) in dates {
    let got = parser.parse(words)
    check(got == date.map { When(date: $0, hasTime: time, repeats: repeats) }, "\"\(words)\"\(got?.date == date ? "" : " got \(String(describing: got))")")
}
let saturday = WhenParser(now: at(2027, 1, 9, 10), calendar: cal)
check(saturday.parse("this weekend")?.date == at(2027, 1, 9), "\"this weekend\" on a Saturday is today")
check(saturday.parse("next Friday")?.date == at(2027, 1, 15), "\"next Friday\" on a Saturday is 6 days away")

// Checking the language model
func tidy(_ title: String, _ notes: String, _ when: String, _ said: String, one: Bool = true) -> Thought? {
    Tidy.thought(title: title, notes: notes, when: when, kind: .buy, minutes: 20, said: said, onlyOne: one, parser: parser)
}
check(tidy("Buy groceries", "", "", "call mom on Sunday", one: false) == nil, "an invented task is dropped")
check(tidy("Fix the desk", "", "by Friday", "fix the desk")?.when == nil, "an invented deadline is dropped")
check(tidy("Trash", "", "every Monday at 6", "trash every Monday night")?.when?.date == at(2027, 1, 11, 19), "an invented time is dropped")
check(tidy("Pay rent on Friday", "", "Friday", "pay rent on Friday")?.title == "Pay rent", "the date is taken out of the title")
check(tidy("Take out the trash every Monday night", "", "", "take out the trash every Monday night")?.title == "Take out the trash", "a repeat is taken out of the title")
check(tidy("Plan the day", "", "", "plan the day")?.title == "Plan the day", "ordinary titles are left alone")
check(tidy("Remind me to email Priya", "", "tomorrow", "remind me to email Priya tomorrow")?.title == "Email Priya", "\"remind me to\" is left out of titles")
for (day, want) in [(9, 11), (10, 18), (11, 18)] { // Saturday, Sunday, Monday
    let p = WhenParser(now: at(2027, 1, day, 10), calendar: cal)
    check(p.parse("next week")?.date == at(2027, 1, want), "\"next week\" said on January \(day)")
}
let shop = ["Buy dog food", "Buy paper towels", "Buy soap"].map { Thought(title: $0, kind: .buy) }
check(Tidy.checked(shop, said: "", parser: parser).map(\.title) == ["Buy dog food, paper towels and soap"], "shopping is one task")
check(Tidy.checked([], said: "call Sam tomorrow", parser: parser).first?.when?.date == at(2027, 1, 7), "your own words are kept if nothing else works")

// One day for a whole plan
func plan(_ said: String, _ tasks: [(String, String)]) -> [Date?] {
    let t = tasks.compactMap { Tidy.thought(title: $0.0, notes: "", when: $0.1, kind: .idea, minutes: 15, said: said, onlyOne: false, parser: parser) }
    return Tidy.checked(t, said: said, parser: parser).map { $0.when?.date }
}
let tmrw = at(2027, 1, 7), fri = at(2027, 1, 8), sat = at(2027, 1, 9)
check(plan("I want to I want to go to the gym tomorrow, and after that, I need to, uh, see for dance options. I need to do some returns and maybe watch a movie.",
           [("Go to the gym", "tomorrow"), ("See for dance options", ""), ("Do some returns", ""), ("Watch a movie", "")]) == [tmrw, tmrw, tmrw, tmrw], "\"tomorrow\" covers the whole plan")
check(plan("tomorrow at 6 I have gym then do returns", [("Gym", "tomorrow at 6"), ("Do returns", "")]) == [at(2027, 1, 7, 18), tmrw], "the day carries over but not the time")
check(plan("call the dentist by Friday and buy milk", [("Call the dentist", "by Friday"), ("Buy milk", "")]) == [fri, nil], "a deadline stays with its own task")
check(plan("email Sam by Wednesday no wait Friday, and get tape", [("Email Sam", "Friday"), ("Get tape", "")]) == [fri, nil], "a corrected deadline does too")
check(plan("tomorrow clean the car, and at some point learn guitar", [("Clean the car", "tomorrow"), ("Learn guitar", "")]) == [tmrw, nil], "\"at some point\" stays open")
check(plan("tomorrow clean the car and vacuum, Saturday see Alex and buy shoes", [("Clean the car", "tomorrow"), ("Vacuum", ""), ("See Alex", "Saturday"), ("Buy shoes", "")]) == [tmrw, tmrw, sat, sat], "a new day takes over from there")
check(plan("dentist appointment Thursday at 3:30 and fix the desk", [("Dentist appointment", "Thursday at 3:30"), ("Fix the desk", "")]) == [at(2027, 1, 7, 15, 30), nil], "an appointment stays by itself")
check(plan("trash every Monday and buy soap", [("Trash", "every Monday"), ("Buy soap", "")]) == [at(2027, 1, 11), nil], "a repeat stays by itself")

check(plan("this weekend visit grandma water the garden", [("Visit grandma", ""), ("Water the garden", "")]) == [sat, sat], "a date the model missed is found")
check(plan("today reply to Mark and book a table, tomorrow drop off the laundry", [("Reply to Mark", "today"), ("Book a table", "tomorrow"), ("Drop off the laundry", "tomorrow")]) == [at(2027, 1, 6), at(2027, 1, 6), tmrw], "a day said later doesn't apply to earlier tasks")

// Questions
func asks(_ said: String, _ tasks: [(String, String)]) -> String? {
    let t = Tidy.checked(tasks.compactMap { Tidy.thought(title: $0.0, notes: "", when: $0.1, kind: .idea, minutes: 15, said: said, onlyOne: tasks.count == 1, parser: parser) }, said: said, parser: parser)
    return Tidy.question(t, said: said, parser: parser)?.text
}
check(asks("dentist appointment Thursday at 3:30 and fix the desk", [("Dentist appointment", "Thursday at 3:30"), ("Fix the desk", "")]) == "Is \u{201C}Fix the desk\u{201D} for tomorrow too?", "asks if an appointment's day covers the rest")
check(asks("buy milk and call mom tomorrow", [("Buy milk", ""), ("Call mom", "tomorrow")]) == "Is \u{201C}Buy milk\u{201D} for tomorrow too?", "asks when the day comes last")
check(asks("renew my license soon", [("Renew my license", "")]) == "When is \u{201C}Renew my license\u{201D}?", "asks what \"soon\" means")
check(asks("call the dentist by Friday and buy milk", [("Call the dentist", "by Friday"), ("Buy milk", "")]) == nil, "doesn't ask about clear deadlines")
check(asks("learn pasta and fix the desk", [("Learn pasta", ""), ("Fix the desk", "")]) == nil, "doesn't ask when no day was mentioned")
check(asks("tomorrow clean the car, and someday learn guitar", [("Clean the car", "tomorrow"), ("Learn guitar", "")]) == nil, "doesn't ask about \"someday\"")
check(Tidy.mightAsk("dentist Thursday at 3:30 and fix the desk", parser: parser) && Tidy.mightAsk("renew it soon", parser: parser) && !Tidy.mightAsk("learn to surf", parser: parser) && !Tidy.mightAsk("buy milk and fix the desk", parser: parser), "the card only waits when it might ask")
var qb = Box()
let qid = qb.add("buy milk and call mom tomorrow", now: now)!
let qt = [Thought(title: "Buy milk", kind: .buy), Thought(title: "Call mom", kind: .call, when: When(date: tmrw), whenWords: "tomorrow")]
qb.sort(qid, into: qt)
qb.ask(Tidy.question(qt, said: "buy milk and call mom tomorrow", parser: parser)!, about: qid, first: qid, count: 2)
var no = qb
qb.answer(qid, choice: 0); no.answer(qid, choice: 1)
check(qb.items.map(\.due) == [tmrw, tmrw] && qb.question(for: qid) == nil, "yes sets the date and clears the question")
check(no.items.map(\.due) == [nil, tmrw] && no.question(for: qid) == nil, "no leaves it open and clears the question")

// Lists
var box = Box()
check(box.add("  \n ", now: now) == nil && box.items.isEmpty, "blank text is not added")
let note = box.add("call mom Sunday and learn pasta", now: at(2027, 1, 2))!
let sorted = [Thought(title: "Call mom", kind: .call, minutes: 15, when: When(date: at(2027, 1, 10))), Thought(title: "Learn pasta", kind: .learn)]
check(box.sort(note, into: sorted) && box.items.count == 2, "one note becomes two tasks")
check(Set(box.items.map(\.capture)).count == 1 && Set(box.items.map(\.id)).count == 2, "tasks from one note stay linked")
check(box.items.allSatisfy { $0.said == "call mom Sunday and learn pasta" }, "your exact words are kept")
check(!box.sort(note, into: sorted), "a note is only sorted once")
check(box.comingUp(now: now, calendar: cal).map(\.text) == ["Call mom"] && box.someday.map(\.text) == ["Learn pasta"], "dated and undated are separate")
check(box.today(now: at(2027, 1, 10, 8), calendar: cal).map(\.text) == ["Call mom"], "it shows in Today on the day")
check(!box.isLate(box.items[0], now: at(2027, 1, 10, 23), calendar: cal) && box.isLate(box.items[0], now: at(2027, 1, 11, 1), calendar: cal), "late only once the day is over")
let pasta = box.items[1].id
box.update(pasta) { $0.todaySince = at(2027, 1, 5, 23) }
box.returnStaleToday(now: now, calendar: cal)
check(box.someday.map(\.id) == [pasta], "yesterday's pick goes back")
check(box.choices(minutes: 15, now: at(2027, 1, 9), calendar: cal).map(\.text) == ["Call mom"], "15 minutes only offers short things")

// Repeats
var rep = Box(items: [Item(text: "Rent", added: now, due: at(2027, 1, 31), repeats: .monthly, steps: [Step(text: "a", done: true)])])
rep.finish(rep.items[0].id, now: at(2027, 1, 31, 12), calendar: cal)
check(rep.items[0].due == at(2027, 2, 28) && rep.items[0].doneAt == nil && rep.done.count == 1, "a repeat moves to the next date")
check(rep.items[0].stepList.allSatisfy { !$0.done }, "its steps start fresh")
var late = Box(items: [Item(text: "Plants", added: now, due: at(2027, 1, 1), repeats: .daily)])
late.finish(late.items[0].id, now: now, calendar: cal)
check(late.items[0].due == at(2027, 1, 7), "a missed repeat skips to tomorrow")

// Reminders and nudges
let r = box.reminders(now: now, calendar: cal)
check(r.map(\.date) == [at(2027, 1, 9, 18), at(2027, 1, 10, 9)], "a deadline reminds the evening before and that morning")
var timed = Box(items: [Item(text: "Gym", added: now, due: at(2027, 1, 6, 10, 30), dueHasTime: true)])
check(timed.reminders(now: now, calendar: cal).map(\.date) == [at(2027, 1, 6, 10, 30)], "reminders in the past are skipped")
timed.finish(timed.items[0].id, now: now, calendar: cal)
check(timed.reminders(now: now, calendar: cal).isEmpty, "finished things don't remind")
box.replan(now: now, calendar: cal)
check(box.plan.count == 12 && box.plan[0].date == at(2027, 1, 10, 10) && box.plan.allSatisfy { $0.itemID == pasta }, "nudges are only for things with no deadline")
check(box.plan.map(\.date).contains(at(2027, 3, 14, 10)), "still 10:00 on the clock-change Sunday")
let old = box.add("old", now: at(2026, 12, 1))!
box.replan(now: at(2027, 1, 11), calendar: cal)
check(box.plan[0].itemID == old, "a nudged item goes to the back")
box.frequency = .never; box.replan(now: now, calendar: cal)
check(box.plan.isEmpty, "never plans nothing")

// Saving
let copy = try JSONDecoder().decode(Box.self, from: JSONEncoder().encode(box))
check(copy.items == box.items, "saving and loading keeps everything")
box.merge(copy)
check(box.items.count == 3, "importing twice makes no duplicates")
let v1 = #"{"items":[{"id":"6F9619FF-8B86-D011-B42D-00C04FC964FF","text":"Old one","added":790000000,"todaySince":790000001}],"frequency":"weekly","nudgeHour":10,"nudgeMinute":0,"plan":[{"date":790000002,"itemID":"6F9619FF-8B86-D011-B42D-00C04FC964FF"}]}"#
check((try? JSONDecoder().decode(Box.self, from: Data(v1.utf8)))?.items.first?.text == "Old one", "a list saved by version 1 still opens")

// Nothing disappears
var bin = Box(items: [Item(text: "a", added: now), Item(text: "b", added: now)])
let all = bin.items
bin.items = []
bin.keepRemoved(from: all, now: now)
check(bin.trash?.count == 2, "even an emptied list is kept")
bin.restore(all[0].id)
check(bin.items.map(\.text) == ["a"] && bin.trash?.map(\.item.text) == ["b"], "deleted things can be restored")
bin.keepRemoved(from: bin.items, now: now.addingTimeInterval(31 * 86_400))
check(bin.trash == nil, "deleted things go after 30 days")

var gone = Box()
gone.items = all
gone.keepRemoved(from: all, now: now)
gone.items = [all[0]]
gone.keepRemoved(from: all, now: now)
gone.erase([all[1].id])
check(gone.trash == nil && gone.items.map(\.text) == ["a"], "erasing clears recently deleted and leaves the rest")
gone.erase([all[0].id])
gone.keepRemoved(from: [], now: now)
check(gone.items.isEmpty && gone.trash == nil, "erased things aren't kept anywhere")

// Voice commands
let sampleTitles = ["Call the dentist", "Buy milk and eggs", "Go to the gym", "Finish the report", "Fix the wobbly desk", "Learn to make fresh pasta", "Pay the electric bill", "Watch the new Dune movie", "Water the plants", "Email Sam the contract"]
func list(_ titles: [String], due: Date? = nil) -> [Item] { titles.enumerated().map { Item(text: $1, added: now.addingTimeInterval(Double(-$0)), due: due) } }
let sample = list(sampleTitles)
/// Describes what a note did, such as "done:Call the dentist; ask:Which one?[A|B]; rest:buy soap".
func hear(_ said: String, _ items: [Item] = sample) -> String {
    guard let r = Commands.read(said, items: items, parser: parser) else { return "-" }
    func name(_ id: UUID) -> String { items.first { $0.id == id }!.text }
    var out = r.acts.map { act -> String in
        switch act {
        case .done(let id): "done:" + name(id)
        case .drop(let id): "drop:" + name(id)
        case .move(let id, let m): "move:" + name(id) + ">" + Commands.say(m, parser)
        case .log(let w): "log:" + w
        }
    }
    out += r.asks.map { "ask:\($0.text)[\($0.choices.map(\.label).joined(separator: "|"))]" }
    if !r.rest.isEmpty { out.append("rest:" + r.rest) }
    return out.joined(separator: "; ").replacingOccurrences(of: "\u{202F}", with: " ")
}
let spoken: [(String, String)] = [
    // Finished
    ("I called the dentist", "done:Call the dentist"), ("called the dentist this morning", "done:Call the dentist"),
    ("um okay so I just called the dentist", "done:Call the dentist"), ("I've already paid the electric bill", "done:Pay the electric bill"),
    ("I went to the gym", "done:Go to the gym"), ("the report is done", "done:Finish the report"), ("I'm done with the report", "done:Finish the report"),
    ("mark the desk as done", "done:Fix the wobbly desk"), ("check off the gym", "done:Go to the gym"), ("I finished watching Dune", "done:Watch the new Dune movie"),
    ("I watered the plants and paid the electric bill", "done:Water the plants; done:Pay the electric bill"),
    ("I bought milk and eggs", "done:Buy milk and eggs"), ("I got the milk and the eggs", "done:Buy milk and eggs"),
    ("yesterday I emailed Sam the contract", "done:Email Sam the contract"), ("I sent Sam the contract", "done:Email Sam the contract"),
    ("I called the dentist about my tooth", "done:Call the dentist"),
    // Finished and new, together
    ("I called the dentist and bought milk and eggs, and remind me to email Priya tomorrow", "done:Call the dentist; done:Buy milk and eggs; rest:remind me to email Priya tomorrow"),
    ("I need to buy soap and I called the dentist", "done:Call the dentist; rest:I need to buy soap"),
    ("I finished the report and need to send it to Priya", "done:Finish the report; rest:need to send the report to Priya"),
    ("I called the dentist and defrost the chicken", "done:Call the dentist; rest:defrost the chicken"),
    // Not finished
    ("I need to finish the report", "-"), ("I have to call the dentist", "-"), ("finish the report by Friday", "-"), ("call the dentist", "-"),
    ("I haven't called the dentist", "-"), ("I didn't go to the gym", "-"), ("I almost finished the report", "-"), ("I finished half of the report", "-"),
    ("don't forget to call the dentist", "-"), ("when the report is done email Priya", "-"), ("once I've paid the electric bill check the balance", "-"),
    ("I called the dentist but he didn't answer", "-"), ("I called the dentist, no answer", "-"), ("I should have called the dentist", "-"),
    ("make sure the report is done by Friday", "-"), ("I got to call the dentist", "-"), ("get the report done by Friday", "-"), ("read the report", "-"),
    ("I want to have finished the report by Monday", "-"), ("did I call the dentist", "-"), ("I got an idea for an app about plants", "-"), ("I will have paid the electric bill", "-"),
    ("I finished it", "-"), ("I had a dream about the gym", "-"), ("remind me I called the dentist", "-"),
    // Never on the list
    ("I paid the parking ticket", "log:Paid the parking ticket"), ("I read an article about sleep", "-"), ("I bought soap and shampoo", "log:Bought soap and shampoo"),
    // Unsure
    ("I went to the dentist", "ask:Did you finish “Call the dentist”?[Yes|No]"), ("I bought milk", "ask:Is all of “Buy milk and eggs” done?[Yes, all|Not yet]"),
    // Moving
    ("move the gym to Friday", "move:Go to the gym>Friday"), ("can you push the dentist to next Tuesday at 3", "move:Call the dentist>Tuesday, 3 PM"),
    ("move the dentist and the gym to Friday", "move:Call the dentist>Friday; move:Go to the gym>Friday"),
    ("move the couch to the garage", "-"), ("move to Boston by Friday", "-"), ("change the oil by Friday", "-"), ("move the piano to Friday", "-"),
    ("postpone the gym", "ask:When should “Go to the gym” be?[Tomorrow|This weekend|Next week]"),
    ("I finished the report and move the gym to tomorrow", "done:Finish the report; move:Go to the gym>tomorrow"),
    // Taking off the list
    ("forget about the desk", "drop:Fix the wobbly desk"), ("take the pasta off my list", "drop:Learn to make fresh pasta"), ("I don't need to call the dentist anymore", "drop:Call the dentist"),
    ("never mind the desk", "drop:Fix the wobbly desk"), ("forget about the desk and the pasta", "drop:Fix the wobbly desk; drop:Learn to make fresh pasta"),
    ("cancel the gym", "ask:Take “Go to the gym” off your list?[Take it off|No, keep it]"), ("cancel my gym membership", "-"), ("delete the old photos", "-"), ("forget about the opera", "-")
]
for (said, want) in spoken { let got = hear(said); check(got == want, "\"\(said)\"" + (got == want ? "" : " gave \(got), wanted \(want)")) }

let twins = list(["Call the dentist about the crown", "Call the dentist for Mia", "Buy running shoes", "Buy school shoes", "Plan the party", "Gym"])
let confusing: [(String, String)] = [
    ("I called the dentist", "ask:Which one did you finish?[Crown|Mia|Neither]"), ("I called the dentist for Mia", "done:Call the dentist for Mia"),
    ("I bought shoes", "ask:Which one did you finish?[Running|School|Neither]"), ("I bought milk for the party", "log:Bought milk for the party"),
    ("I bought a gym bag", "ask:Did you finish “Gym”?[Yes|No]"), ("I went to the gym", "done:Gym"), ("move the dentist to Friday", "ask:Which one moves to Friday?[Crown|Mia|Neither]"),
    ("forget about the shoes", "ask:Which one should go?[Running|School|Neither]"), ("I called Alex", "log:Called Alex")
]
for (said, want) in confusing { let got = hear(said, twins); check(got == want, "\"\(said)\" with lookalikes" + (got == want ? "" : " gave \(got), wanted \(want)")) }

check(hear("I went to the gym", list(["Gym", "Try the bouldering gym with Alex"])) == "done:Gym", "an exact match beats a loose one")
check(hear("I called the dentist", list(["Call the dentist", "Call the dentist for Mia"])).contains("Which one"), "two close matches always ask")
check(hear("I called mom", []) == "log:Called mom", "an empty list is fine")
for story in ["I was thinking I should call the dentist", "I told Sam I'd finish the report", "I wish I had paid the electric bill", "I hope the report is done soon", "Sam said he called the dentist",
              "I tried to fix the desk", "I forgot to call the dentist", "I missed the gym", "I started the report", "I planned to go to the gym", "I never went to the gym", "I might have finished the report",
              "tell Sam the report is done", "I called to book the dentist", "I thought about the report", "I was supposed to water the plants", "I wanted to go to the gym"] {
    let got = hear(story); check(!got.contains("done:"), "not done: \"\(story)\"" + (got.contains("done:") ? " gave \(got)" : ""))
}

check(hear("I finished work late so remind me to go to the gym tomorrow") == "log:Finished work late; rest:remind me to go to the gym tomorrow", "\"so remind me\" starts something new")

func after(_ said: String, _ items: [Item], answer: Int? = nil) -> Box {
    var b = Box(items: items)
    let id = b.add(said, now: now)!
    if let r = Commands.read(said, items: items, parser: parser) { b.obey(r, note: id, now: now, calendar: cal) }
    if let answer, let q = b.question(for: id) { b.answer(q.id, choice: answer, now: now, calendar: cal) }
    return b
}
var v = after("I called the dentist", twins)
check(v.done.isEmpty && v.openQuestion != nil && v.items.count == twins.count, "nothing is ticked off until you pick")
v = after("I called the dentist", twins, answer: 1)
check(v.done.map(\.text) == ["Call the dentist for Mia"] && v.openQuestion == nil, "picking one finishes only that one")
v = after("I called the dentist", twins, answer: 2)
check(v.done.map(\.text) == ["Called the dentist"] && v.items.filter { $0.doneAt == nil }.count == twins.count, "picking neither keeps what you said and touches nothing")
v = after("cancel the gym", sample, answer: 1)
check(v.items.first?.said == "Cancel the gym" && v.items.first?.tasksOnly == true && v.items.count == sample.count + 1, "\"no, keep it\" makes it a new task")
v = after("forget about the shoes", twins, answer: 0)
check(v.items.map(\.text).contains("Buy school shoes") && !v.items.map(\.text).contains("Buy running shoes"), "picking one to remove removes only that one")
v = after("I called the dentist and I need to buy soap", sample)
check(v.items.first { $0.needsSorting == true }?.said == "I need to buy soap" && v.done.count == 1, "the rest of the note still gets sorted")
let six = [Item(text: "Gym", added: now, due: at(2027, 1, 7, 18), dueHasTime: true)]
check(after("move the gym to Friday", six).items[0].due == at(2027, 1, 8, 18), "moving to a day keeps the time")
check(after("move the gym to 7", six).items[0].due == at(2027, 1, 7, 19), "moving to a time keeps the day")
check(after("I called the dentist and bought shoes", twins).questions?.count == 2, "two unclear things are two questions")

// Evening check-in
var eve = Box(items: list(["Gym"], due: at(2027, 1, 6)) + list(["Report"], due: at(2027, 1, 8)) + list(["Pasta"]))
let ins = eve.checkIns(now: now, calendar: cal)
check(ins.first?.date == at(2027, 1, 6, 20, 30) && ins.first?.items.map(\.text) == ["Gym"], "the check-in lists what's left today")
check(ins.first { $0.date == at(2027, 1, 8, 20, 30) }?.items.count == 2, "later check-ins count what's due by then")
check(Box(items: list(["Pasta"])).checkIns(now: now, calendar: cal).isEmpty, "no check-in when nothing is planned")
eve.checkIn = CheckIn(on: false)
check(eve.checkIns(now: now, calendar: cal).isEmpty, "the check-in can be turned off")

// Speech joined across pauses
var t = Transcript()
["Build", "Build a", "Build a bookshelf for", "Build a book shelf for the hall"].forEach { t.receive($0) }
check(t.text == "Build a book shelf for the hall", "live corrections replace earlier words")
["and", "and paint", "and paint it white"].forEach { t.receive($0) }
check(t.text == "Build a book shelf for the hall and paint it white", "words before a pause are kept")
t.receive("Build a book shelf for the hall and paint it white")
check(t.text == "Build a book shelf for the hall and paint it white", "a full final result is not doubled")

print(failures == 0 ? "\nAll passed" : "\n\(failures) failed")
exit(failures == 0 ? 0 : 1)
