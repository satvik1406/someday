import Foundation
import Observation
import WidgetKit

/// Holds the box, saves every change on the phone, tidies new notes with the
/// language model, and can undo anything.
@MainActor @Observable
final class Store {
    struct Past {
        var label: String
        var items: [Item]
        var group: UUID?
    }

    private(set) var box = Box()
    private(set) var problem: String?
    private(set) var history: [Past] = []
    /// Changes with every undoable action, so the undo bar can reappear.
    private(set) var actionCount = 0
    /// False after a note that only led to a question, since nothing has changed yet.
    private(set) var canUndoLast = true
    private(set) var sorting = false

    @ObservationIgnored private var loaded = false
    @ObservationIgnored private let url: URL
    @ObservationIgnored private var failures: [UUID: Int] = [:]
    @ObservationIgnored private var sortJob: Task<Void, Never>?
    @ObservationIgnored var onChange: ((Box) -> Void)?

    init(url: URL = URL.applicationSupportDirectory.appending(path: "box.json")) {
        self.url = url
        load()
    }

    // MARK: Saving

    private func load() {
        guard !loaded else { return }
        guard FileManager.default.fileExists(atPath: url.path) else { loaded = true; return }
        // Right after a restart the file is locked until the first unlock.
        // Leave `loaded` false so save() can't overwrite it with an empty box.
        guard let data = try? Data(contentsOf: url) else { return }
        do {
            var saved = try JSONDecoder().decode(Box.self, from: data)
            saved.merge(box)
            box = saved
        } catch {
            let copy = url.deletingLastPathComponent()
                .appending(path: "box-unreadable-\(Int(Date.now.timeIntervalSince1970)).json")
            do {
                try FileManager.default.moveItem(at: url, to: copy)
                problem = "Your saved list couldn't be read. The old file was kept, and a new list was started."
            } catch {
                problem = "Your saved list couldn't be read, so changes aren't being saved."
                return
            }
        }
        loaded = true
    }

    private func change(erasing gone: Set<UUID> = [], _ edit: (inout Box) -> Void) {
        load()
        let old = box.items.filter { !gone.contains($0.id) }
        edit(&box)
        box.keepRemoved(from: old, now: .now)
        box.replan(now: .now, calendar: .current)
        save()
        updateWidgets()
        onChange?(box)
    }

    private func save() {
        guard loaded else { return }
        do {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(box).write(to: url, options: .atomic)
        } catch {
            problem = "Couldn't save: \(error.localizedDescription)"
        }
    }

    private func updateWidgets() {
        let next = today + comingUp + someday
        UpNext(entries: next.prefix(8).map {
            .init(id: $0.id, title: $0.text, icon: ($0.kind ?? .idea).icon, due: $0.due, hasTime: $0.hasTime, tint: ($0.kind ?? .idea).pastelHex)
        }, total: next.count).save()
        WidgetCenter.shared.reloadAllTimelines()
    }

    // MARK: Lists

    var today: [Item] { box.today(now: .now, calendar: .current) }
    var comingUp: [Item] { box.comingUp(now: .now, calendar: .current) }
    var someday: [Item] { box.someday }
    var doneThisWeek: Int {
        guard let week = Calendar.current.dateInterval(of: .weekOfYear, for: .now) else { return 0 }
        return box.done.filter { week.contains($0.doneAt!) }.count
    }
    var doneToday: Int { box.items.filter { $0.doneAt.map(Calendar.current.isDateInToday) ?? false }.count }
    func item(_ id: UUID) -> Item? { box.items.first { $0.id == id } }
    func isLate(_ item: Item) -> Bool { box.isLate(item, now: .now, calendar: .current) }

    // MARK: Undo

    /// `group` joins several edits into one undo, such as everything done in one visit to an item.
    private func remember(_ label: String, group: UUID? = nil, items: [Item]? = nil) {
        load()
        if let group, history.last?.group == group { return }
        history.append(Past(label: label, items: items ?? box.items, group: group))
        if history.count > 50 { history.removeFirst() }
        canUndoLast = true
        actionCount += 1
    }

    func undo() {
        guard let past = history.popLast() else { return }
        change { $0.items = past.items }
        actionCount += 1
        sortSoon()
    }

    // MARK: Actions

    /// Call whenever the app comes to the front.
    func refresh() {
        change { $0.returnStaleToday(now: .now, calendar: .current) }
        failures = [:]
        sortSoon()
    }

    @discardableResult
    func add(_ text: String, today: Bool = false) -> UUID? {
        load() // or Undo could bring back a list that was never read
        let before = box.items
        var id: UUID?
        change { id = $0.add(text, today: today, now: .now) }
        if id != nil { remember("Added", items: before) }
        return id
    }

    func edit(_ id: UUID, _ label: String, group: UUID? = nil, _ update: (inout Item) -> Void) {
        guard item(id) != nil else { return }
        remember(label, group: group)
        change { $0.update(id) { update(&$0); $0.needsSorting = nil } }
    }

    func finish(_ id: UUID) {
        guard let item = item(id), item.doneAt == nil else { return }
        remember("Done: \(item.text)")
        change { $0.finish(id, now: .now, calendar: .current) }
    }

    func remove(_ id: UUID) {
        guard let item = item(id) else { return }
        remember("Deleted: \(item.text)")
        change { $0.items.removeAll { $0.id == id } }
    }

    func remove(all ids: Set<UUID>) {
        guard !ids.isEmpty else { return }
        remember("Deleted \(ids.count) \(ids.count == 1 ? "thing" : "things")")
        change { $0.items.removeAll { ids.contains($0.id) } }
    }

    /// Deletes for good. Also cleans the undo history and the last backup made
    /// for sharing, so nothing can bring these back.
    func erase(_ ids: Set<UUID>) {
        load()
        guard loaded, !ids.isEmpty else { return }
        for i in history.indices { history[i].items.removeAll { ids.contains($0.id) } }
        change(erasing: ids) { $0.erase(ids) }
        try? FileManager.default.removeItem(at: Self.backupFile)
    }

    func removeCapture(_ capture: UUID) {
        guard box.items.contains(where: { $0.capture == capture }) else { return }
        remember("Deleted a recording")
        change { $0.items.removeAll { $0.capture == capture } }
    }

    func setToday(_ id: UUID, _ on: Bool) {
        edit(id, on ? "Moved to Today" : "Moved out of Today") { $0.todaySince = on ? .now : nil }
    }

    func setDue(_ id: UUID, _ due: Date?, hasTime: Bool = false, group: UUID? = nil) {
        edit(id, due == nil ? "Removed the date" : "Changed the date", group: group) {
            $0.due = due
            $0.dueHasTime = due == nil ? nil : hasTime
            if due == nil { $0.repeats = nil }
            $0.todaySince = nil
        }
    }

    var openQuestion: Question? { box.openQuestion }

    /// Returns how many things it finished.
    @discardableResult
    func answer(_ id: UUID, choice: Int) -> Int {
        load()
        guard let q = box.question(for: id), q.choices.indices.contains(choice) else { return 0 }
        let target = q.choices[choice].itemID.flatMap(item)
        switch (q.act, target) {
        case (.done?, let t?): remember("Ticked off: \(t.text)")
        case (.drop?, let t?): remember("Deleted: \(t.text)")
        case (.move?, let t?): remember("Moved: \(t.text)")
        case (_?, nil): if q.words != nil { remember(q.act == .done ? "Saved under Done" : "Added") }
        case (nil, _): if q.choices[choice].date != nil { remember("Set the date") }
        }
        change { $0.answer(id, choice: choice) }
        sortSoon()
        return q.act == .done && target != nil ? 1 : 0
    }

    // MARK: Voice commands

    struct Heard {
        /// Such as "Ticked off: Call the dentist".
        var line: String
        var ticked: Int
    }

    /// Ticks off, moves or removes what a new note says to, and leaves the rest of it to be sorted.
    /// Nil if the note had nothing like that in it.
    @discardableResult
    func obey(_ id: UUID) -> Heard? {
        load()
        guard let note = item(id), note.needsSorting == true, note.tasksOnly != true else { return nil }
        let others = box.items.filter { $0.id != id }
        let parser = WhenParser(now: note.added, calendar: .current)
        guard let reading = Commands.read(note.said ?? note.text, items: others, parser: parser) else { return nil }

        func title(_ id: UUID) -> String { item(id)?.text ?? "" }
        var ticked: [String] = [], parts: [String] = [], logged = false
        for act in reading.acts {
            switch act {
            case .done(let id): ticked.append(title(id))
            case .move(let id, let to): parts.append("Moved \(title(id)) to \(Commands.say(to, parser))")
            case .drop(let id): parts.append("Removed: \(title(id))")
            case .log: logged = true
            }
        }
        if !ticked.isEmpty { parts.insert("Ticked off: \(ticked.joined(separator: ", "))", at: 0) }
        if logged { parts.append("Not on your list, so it's saved under Done") }
        let line = parts.joined(separator: ". ")
        if reading.rest.isEmpty, history.last?.label == "Added" { history.removeLast() } // replaced by what it did
        if reading.acts.isEmpty { canUndoLast = !reading.rest.isEmpty }
        // Undo brings the list back without the "I called the dentist" note itself.
        if !reading.acts.isEmpty {
            remember(line, items: box.items.compactMap { old in
                guard old.id == id else { return old }
                guard !reading.rest.isEmpty else { return nil }
                var rest = old
                rest.said = reading.rest
                rest.text = Tidy.sentence(reading.rest)
                rest.tasksOnly = true
                return rest
            })
        }
        change(erasing: [id]) { $0.obey(reading, note: id, now: .now, calendar: .current) }
        return Heard(line: line, ticked: ticked.count)
    }

    func setDue(all ids: [UUID], _ due: Date?) {
        remember("Changed \(ids.count) dates")
        change { box in
            for id in ids { box.update(id) { $0.due = due; $0.dueHasTime = due == nil ? nil : false; if due == nil { $0.repeats = nil } } }
        }
    }

    func restore(_ id: UUID) {
        remember("Restored")
        change { $0.restore(id) }
    }

    func reopen(_ id: UUID) { edit(id, "Put back") { $0.doneAt = nil; $0.todaySince = nil } }

    /// Puts the user's own words back in place of the tidied tasks.
    func useOwnWords(_ capture: UUID) {
        guard let first = box.items.first(where: { $0.capture == capture }), let said = first.said else { return }
        remember("Used your own words")
        change {
            let i = $0.items.firstIndex { $0.capture == capture } ?? 0
            $0.items.removeAll { $0.capture == capture && $0.doneAt == nil }
            var raw = Item(text: Tidy.sentence(said), added: first.added)
            raw.said = said
            raw.capture = capture
            $0.items.insert(raw, at: min(i, $0.items.count))
        }
    }

    // MARK: Tidying with the language model

    private func sortSoon() { Task { await sortPending() } }

    /// Sorts every note that's waiting. Notes that fail, for example because iOS
    /// limits the model in the background, stay as they are and are tried again later.
    func sortPending() async {
        if let sortJob { await sortJob.value }
        guard sortJob == nil, box.items.contains(where: { $0.needsSorting == true }) else { return }
        let job = Task { await sortAll(); sortJob = nil }
        sortJob = job
        await job.value
    }

    private func sortAll() async {
        sorting = true
        defer { sorting = false }
        while let note = box.items.first(where: { $0.needsSorting == true && failures[$0.id, default: 0] < 2 }) {
            obey(note.id)
            guard let note = item(note.id) else { continue } // it was only commands
            let said = note.said ?? note.text
            let parser = WhenParser(now: note.added, calendar: .current)
            var thoughts: [Thought]
            switch Brain.status {
            case .ready:
                do { thoughts = try await Brain.sort(said, parser: parser) } catch {
                    failures[note.id, default: 0] += 1
                    continue
                }
            case .gettingReady:
                failures[note.id] = 2 // try again next time the app opens
                continue
            case .turnedOff, .unsupported:
                thoughts = [Tidy.plain(said, parser: parser)]
            }
            guard item(note.id)?.needsSorting == true else { continue }
            var before = box.items
            for i in before.indices where before[i].id == note.id { before[i].needsSorting = nil }
            let changed = thoughts.count > 1 || thoughts[0].title != note.text
            if changed { remember(thoughts.count > 1 ? "Sorted into \(thoughts.count) things" : "Tidied up", items: before) }
            let question = Tidy.question(thoughts, said: said, parser: parser)
            change { box in
                if box.sort(note.id, into: thoughts), let question {
                    box.ask(question, about: note.capture ?? note.id, first: note.id, count: thoughts.count)
                }
            }
        }
    }

    func tidyEverything() {
        let ids = (today + comingUp + someday).filter { $0.kind == nil }.map(\.id)
        guard !ids.isEmpty else { return }
        failures = [:]
        change { box in
            for id in ids { box.update(id) { $0.said = $0.said ?? $0.text; $0.capture = $0.capture ?? $0.id; $0.needsSorting = true; $0.tasksOnly = true } }
        }
        sortSoon()
    }

    func breakDown(_ id: UUID, group: UUID?) async -> Bool {
        guard let item = item(id), let steps = try? await Brain.steps(for: item.text, notes: item.notes ?? ""), !steps.isEmpty else { return false }
        edit(id, "Added steps", group: group) { $0.steps = $0.stepList + steps.map { Step(text: $0) } }
        return true
    }

    // MARK: Settings and backup

    func setNudges(_ frequency: NudgeFrequency) { change { $0.frequency = frequency } }

    func setNudgeTime(_ date: Date) {
        let parts = Calendar.current.dateComponents([.hour, .minute], from: date)
        change { $0.nudgeHour = parts.hour ?? 10; $0.nudgeMinute = parts.minute ?? 0 }
    }

    var checkIn: CheckIn {
        get { box.checkIn ?? CheckIn() }
        set { change { $0.checkIn = newValue } }
    }

    func importBox(from file: URL) throws {
        let access = file.startAccessingSecurityScopedResource()
        defer { if access { file.stopAccessingSecurityScopedResource() } }
        let other = try JSONDecoder().decode(Box.self, from: Data(contentsOf: file))
        remember("Brought in a backup")
        change { $0.merge(other) }
    }

    private static let backupFile = URL.temporaryDirectory.appending(path: "Someday backup.json")

    func exportFile() throws -> URL {
        let file = Self.backupFile
        try JSONEncoder().encode(box).write(to: file, options: .atomic)
        return file
    }
}
