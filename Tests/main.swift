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
