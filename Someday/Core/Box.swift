import Foundation

struct Step: Codable, Identifiable, Hashable {
    var id = UUID()
    var text: String
    var done = false
}

/// One thing the user wants to do. Everything after `lastNudged` was added in
/// version 2 and is optional, so lists saved by version 1 still open.
struct Item: Codable, Identifiable, Hashable {
    var id = UUID()
    var text: String
    var added: Date
    /// Set while the user has picked the item for today.
    var todaySince: Date?
    var doneAt: Date?
    var lastNudged: Date?

    var notes: String?
    /// The user's exact words, before anything was tidied.
    var said: String?
    var kind: Kind?
    var minutes: Int?
    var due: Date?
    var dueHasTime: Bool?
    var repeats: Repeats?
    var steps: [Step]?
    /// Shared by everything that came from one recording.
    var capture: UUID?
    var needsSorting: Bool?
    /// The note is new tasks only, so don't look for "I did this" in it.
    var tasksOnly: Bool?

    var hasTime: Bool { dueHasTime ?? false }
    var stepList: [Step] { steps ?? [] }
}

enum NudgeFrequency: String, Codable, CaseIterable, Identifiable {
    case daily, weekly, monthly, never
    var id: String { rawValue }
    var label: String {
        switch self {
        case .daily: "Every morning"
        case .weekly: "Sunday mornings"
        case .monthly: "Once a month"
        case .never: "Never"
        }
    }
}

/// The evening "how did it go?".
struct CheckIn: Codable, Hashable {
    var on = true
    var hour = 20
    var minute = 30
}

struct PlannedNudge: Codable, Hashable {
    var date: Date
    var itemID: UUID
}

struct Reminder: Hashable {
    enum Moment { case dayBefore, thatDay, hourBefore, now }
    var date: Date
    var itemID: UUID
    var moment: Moment
}

struct Trashed: Codable, Hashable, Identifiable {
    var item: Item
    var removed: Date
    var id: UUID { item.id }
}

/// Everything the app saves. Pure rules only, so it can be tested without a phone.
struct Box: Codable {
    var items: [Item] = []
    var frequency: NudgeFrequency = .weekly
    var nudgeHour = 10
    var nudgeMinute = 0
    var plan: [PlannedNudge] = []
    /// Unanswered questions about recent recordings. Optional so older lists still open.
    var questions: [Question]?
    /// Everything removed in the last 30 days, however it was removed.
    var trash: [Trashed]?
    var checkIn: CheckIn?

    // MARK: Lists. Every unfinished item is in exactly one of these.

    func today(now: Date, calendar: Calendar) -> [Item] {
        items.filter { $0.doneAt == nil && ($0.todaySince != nil || isDue($0, now: now, calendar: calendar)) }
            .sorted { ($0.due ?? .distantFuture, $1.added) < ($1.due ?? .distantFuture, $0.added) }
    }

    func comingUp(now: Date, calendar: Calendar) -> [Item] {
        items.filter { $0.doneAt == nil && $0.todaySince == nil && $0.due != nil && !isDue($0, now: now, calendar: calendar) }
            .sorted { $0.due! < $1.due! }
    }

    var someday: [Item] { items.filter { $0.doneAt == nil && $0.todaySince == nil && $0.due == nil } }

    var done: [Item] { items.filter { $0.doneAt != nil }.sorted { $0.doneAt! > $1.doneAt! } }

    private func isDue(_ item: Item, now: Date, calendar: Calendar) -> Bool {
        guard let due = item.due else { return false }
        return due < calendar.startOfDay(for: calendar.date(byAdding: .day, value: 1, to: now)!)
    }

    func isLate(_ item: Item, now: Date, calendar: Calendar) -> Bool {
        guard let due = item.due, item.doneAt == nil else { return false }
        return item.hasTime ? due < now : due < calendar.startOfDay(for: now)
    }

    /// Things that fit in the time available. Ones with a close deadline come first.
    func choices(minutes: Int?, now: Date, calendar: Calendar) -> [Item] {
        let soon = calendar.date(byAdding: .day, value: 3, to: now)!
        let open = items.filter { item in
            item.doneAt == nil && (minutes == nil || (item.minutes ?? 30) <= minutes!)
        }
        let urgent = open.filter { $0.due.map { $0 <= soon } ?? false }.sorted { $0.due! < $1.due! }
        return urgent + open.filter { !($0.due.map { $0 <= soon } ?? false) }
    }

    // MARK: Changes

    /// Compares with the list before a change and keeps whatever went missing.
    mutating func keepRemoved(from old: [Item], now: Date) {
        let here = Set(items.map(\.id))
        var kept = (trash ?? []).filter { !here.contains($0.id) && now.timeIntervalSince($0.removed) < 30 * 86_400 }
        let known = Set(kept.map(\.id))
        kept += old.filter { !here.contains($0.id) && !known.contains($0.id) }.map { Trashed(item: $0, removed: now) }
        trash = kept.isEmpty ? nil : kept
    }

    /// Deletes for good, from the list and from recently deleted.
    mutating func erase(_ ids: Set<UUID>) {
        items.removeAll { ids.contains($0.id) }
        trash?.removeAll { ids.contains($0.id) }
        if trash?.isEmpty == true { trash = nil }
    }

    mutating func restore(_ id: UUID) {
        guard let t = trash?.first(where: { $0.id == id }), !items.contains(where: { $0.id == id }) else { return }
        items.append(t.item)
        items.sort { $0.added > $1.added }
        trash?.removeAll { $0.id == id }
    }

    @discardableResult
    mutating func add(_ text: String, today: Bool = false, now: Date) -> UUID? {
        let clean = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return nil }
        var item = Item(text: Tidy.sentence(clean), added: now, todaySince: today ? now : nil)
        item.said = clean
        item.capture = item.id
        item.needsSorting = true
        items.insert(item, at: 0)
        return item.id
    }

    mutating func update(_ id: UUID, _ change: (inout Item) -> Void) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        change(&items[i])
    }

    /// Replaces a raw note with the tasks found in it. Does nothing if the user
    /// has edited, finished or removed the note in the meantime.
    @discardableResult
    mutating func sort(_ id: UUID, into thoughts: [Thought]) -> Bool {
        guard let i = items.firstIndex(where: { $0.id == id }), items[i].needsSorting == true, !thoughts.isEmpty else { return false }
        let raw = items[i]
        let sorted = thoughts.enumerated().map { n, t in
            var item = raw
            if n > 0 { item.id = UUID() }
            item.text = t.title
            item.notes = t.notes.isEmpty ? nil : t.notes
            item.kind = t.kind
            item.minutes = t.minutes
            item.due = t.when?.date
            item.dueHasTime = t.when?.hasTime
            item.repeats = t.when?.repeats
            item.needsSorting = nil
            return item
        }
        items.replaceSubrange(i...i, with: sorted)
        return true
    }

    mutating func ask(_ q: (tasks: [Int], text: String, choices: [Question.Choice]), about capture: UUID, first id: UUID, count: Int) {
        guard let start = items.firstIndex(where: { $0.id == id }), start + count <= items.count else { return }
        let ids = q.tasks.map { items[start + $0].id }
        questions = (questions ?? []).filter { $0.id != capture } + [Question(id: capture, text: q.text, itemIDs: ids, choices: q.choices)]
    }

    /// The question about a recording, if the tasks it asks about still have no date.
    func question(for id: UUID) -> Question? {
        questions?.first { ($0.id == id || $0.capture == id) && isOpen($0) }
    }

    var openQuestion: Question? { questions?.last(where: isOpen) }

    private func isOpen(_ q: Question) -> Bool {
        items.contains { q.itemIDs.contains($0.id) && $0.doneAt == nil && (q.act != nil || $0.due == nil) }
    }

    mutating func answer(_ id: UUID, choice: Int, now: Date = .now, calendar: Calendar = .current) {
        guard let q = question(for: id), q.choices.indices.contains(choice) else { return }
        defer { questions = questions?.filter { $0.id != q.id && isOpen($0) } }
        if let act = q.act {
            let pick = q.choices[choice]
            if let item = pick.itemID {
                switch act {
                case .done: finish(item, now: now, calendar: calendar)
                case .drop: items.removeAll { $0.id == item }
                case .move: if let to = q.move ?? pick.date.map({ Move(date: $0, hasTime: false) }) { move(item, to, calendar: calendar) }
                }
            } else if let words = q.words {
                if act == .done { log(words, now: now) } else if act == .move || !words.isEmpty, let new = add(words, now: now) {
                    update(new) { $0.tasksOnly = true }
                }
            }
            return
        }
        for id in q.itemIDs where q.choices[choice].date != nil {
            update(id) { if $0.due == nil { $0.due = q.choices[choice].date; $0.dueHasTime = false } }
        }
    }

    /// Carries out what was heard in a note, and keeps only what's left of it to sort.
    mutating func obey(_ reading: Commands.Reading, note id: UUID, now: Date, calendar: Calendar) {
        for act in reading.acts {
            switch act {
            case .done(let item): finish(item, now: now, calendar: calendar)
            case .drop(let item): items.removeAll { $0.id == item }
            case .move(let item, let to): move(item, to, calendar: calendar)
            case .log(let words): log(words, now: now)
            }
        }
        questions = (questions ?? []).filter(isOpen) + reading.asks.map { var q = $0; q.capture = id; return q }
        if reading.rest.isEmpty { items.removeAll { $0.id == id } } else {
            update(id) { $0.said = reading.rest; $0.text = Tidy.sentence(reading.rest); $0.tasksOnly = true }
        }
    }

    mutating func move(_ id: UUID, _ to: Move, calendar: Calendar) {
        update(id) { item in
            let clock = calendar.dateComponents([.hour, .minute], from: to.timeOnly || to.hasTime ? to.date : item.due ?? to.date)
            let keepsTime = to.hasTime || (item.hasTime && item.due != nil)
            let day = to.timeOnly ? item.due ?? to.date : to.date
            item.due = keepsTime ? calendar.date(bySettingHour: clock.hour!, minute: clock.minute!, second: 0, of: day) : calendar.startOfDay(for: day)
            item.dueHasTime = keepsTime
            if let repeats = to.repeats { item.repeats = repeats }
            item.todaySince = nil
        }
    }

    /// Something finished that was never on the list.
    mutating func log(_ words: String, now: Date) {
        items.insert(Item(text: Tidy.sentence(words), added: now, doneAt: now), at: 0)
    }

    /// Finishes an item. A repeating one moves to its next date and leaves a copy in Done.
    mutating func finish(_ id: UUID, now: Date, calendar: Calendar) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        items[i].needsSorting = nil
        guard let repeats = items[i].repeats, let due = items[i].due else { items[i].doneAt = now; return }
        var copy = items[i]
        copy.id = UUID()
        copy.repeats = nil
        copy.doneAt = now
        let tomorrow = calendar.startOfDay(for: calendar.date(byAdding: .day, value: 1, to: now)!)
        var n = 1
        var next = calendar.date(byAdding: repeats.unit, value: n, to: due)!
        while next < tomorrow { // counted from the first date, so the 31st doesn't drift to the 28th
            n += 1
            next = calendar.date(byAdding: repeats.unit, value: n, to: due)!
        }
        items[i].due = next
        items[i].todaySince = nil
        items[i].steps = items[i].steps?.map { Step(text: $0.text) }
        items.append(copy)
    }

    mutating func returnStaleToday(now: Date, calendar: Calendar) {
        let start = calendar.startOfDay(for: now)
        for i in items.indices where items[i].doneAt == nil {
            if let since = items[i].todaySince, since < start { items[i].todaySince = nil }
        }
    }

    // MARK: Notifications

    /// Deadline reminders, soonest first.
    func reminders(now: Date, calendar: Calendar) -> [Reminder] {
        var all: [Reminder] = []
        for item in items where item.doneAt == nil {
            guard let due = item.due else { continue }
            if item.hasTime {
                all.append(Reminder(date: due.addingTimeInterval(-3600), itemID: item.id, moment: .hourBefore))
                all.append(Reminder(date: due, itemID: item.id, moment: .now))
            } else {
                let before = calendar.date(byAdding: .day, value: -1, to: due)!
                if item.repeats != .daily, let d = calendar.date(bySettingHour: 18, minute: 0, second: 0, of: before) {
                    all.append(Reminder(date: d, itemID: item.id, moment: .dayBefore))
                }
                if let d = calendar.date(bySettingHour: 9, minute: 0, second: 0, of: due) {
                    all.append(Reminder(date: d, itemID: item.id, moment: .thatDay))
                }
            }
        }
        return Array(all.filter { $0.date > now }.sorted { $0.date < $1.date }.prefix(35)) // iOS keeps 64 in total
    }

    /// The next week of evening check-ins, with what will still be open. None on days with nothing to do.
    func checkIns(now: Date, calendar: Calendar) -> [(date: Date, items: [Item])] {
        let c = checkIn ?? CheckIn()
        guard c.on else { return [] }
        return (0..<7).compactMap { n in
            let day = calendar.date(byAdding: .day, value: n, to: calendar.startOfDay(for: now))!
            guard let date = calendar.date(bySettingHour: c.hour, minute: c.minute, second: 0, of: day), date > now else { return nil }
            let open = n == 0 ? today(now: now, calendar: calendar) : items.filter { $0.doneAt == nil && isDue($0, now: day, calendar: calendar) }.sorted { $0.due! < $1.due! }
            return open.isEmpty ? nil : (date, open)
        }
    }

    /// Gentle nudges are only for things without a deadline.
    /// Order: never nudged first, then least recently nudged, oldest item first.
    mutating func replan(now: Date, calendar: Calendar) {
        for nudge in plan where nudge.date <= now {
            update(nudge.itemID) { $0.lastNudged = max($0.lastNudged ?? .distantPast, nudge.date) }
        }
        plan = []
        let queue = someday.sorted {
            ($0.lastNudged ?? .distantPast, $0.added) < ($1.lastNudged ?? .distantPast, $1.added)
        }
        guard !queue.isEmpty else { return }
        plan = nudgeDates(after: now, calendar: calendar).enumerated().map { n, date in
            PlannedNudge(date: date, itemID: queue[n % queue.count].id)
        }
    }

    func nudgeDates(after now: Date, calendar: Calendar) -> [Date] {
        var match = DateComponents(hour: nudgeHour, minute: nudgeMinute)
        let count: Int
        switch frequency {
        case .never: return []
        case .daily: count = 20
        case .weekly: match.weekday = 1; count = 12
        case .monthly: match.day = 1; count = 12
        }
        var dates: [Date] = []
        var cursor = now
        while dates.count < count,
              let next = calendar.nextDate(after: cursor, matching: match, matchingPolicy: .nextTime) {
            dates.append(next)
            cursor = next
        }
        return dates
    }

    /// Adds items from an exported file, skipping ones already here.
    mutating func merge(_ other: Box) {
        let known = Set(items.map(\.id))
        items += other.items.filter { !known.contains($0.id) }
        items.sort { $0.added > $1.added }
    }
}
