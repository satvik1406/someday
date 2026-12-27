import AppIntents
import SwiftUI
import UIKit

@main
struct SomedayApp: App {
    @State private var store: Store
    @State private var recorder: Recorder
    @State private var router = Router()
    private let nudges: Nudges
    @Environment(\.scenePhase) private var scenePhase

    init() {
        #if DEBUG
        let store = Demo.isOn ? Demo.store() : Store()
        #else
        let store = Store()
        #endif
        let nudges = Nudges(store: store)
        let recorder = Recorder(store: store, nudges: nudges)
        let router = Router()
        _store = State(initialValue: store)
        _recorder = State(initialValue: recorder)
        _router = State(initialValue: router)
        self.nudges = nudges

        nudges.onRecordRequested = { Task { await recorder.startInApp() } }
        nudges.onOpenItem = { router.sheet = .item($0) }
        let bridge = IntentBridge.shared
        bridge.toggle = { await recorder.toggleFromLockScreen() }
        bridge.openAndRecord = { router.sheet = nil; await recorder.startInApp() }
        bridge.finish = { await recorder.finish() }
        bridge.cancel = { await recorder.cancel() }
        bridge.answer = { await recorder.answer($0, choice: $1) }
        bridge.finishItem = { store.finish($0) }
        #if DEBUG
        if Demo.isOn { Demo.stage(store, recorder, router) }
        #endif
    }

    @ViewBuilder private var root: some View {
        #if DEBUG
        if CommandLine.arguments.contains("cards") { CardPreview() } else { HomeView(nudges: nudges) }
        #else
        HomeView(nudges: nudges)
        #endif
    }

    var body: some Scene {
        WindowGroup {
            root
                .environment(store)
                .environment(recorder)
                .environment(router)
                .tint(.accent)
                .onAppear { Look.saved.apply() }
        }
        .onChange(of: scenePhase, initial: true) {
            guard scenePhase == .active else { return }
            Look.saved.apply()
            store.refresh()
            Task { await recorder.clearOldCards() }
            Task { await SpeechEngines.prepare() }
        }
    }
}

@MainActor @Observable
final class Router {
    enum Sheet: Identifiable, Hashable {
        case item(UUID), capture(UUID), whatNow, done, settings, welcome
        var id: Self { self }
    }
    var sheet: Sheet?
}

/// Makes recording available to Siri, Shortcuts and the Action button.
struct SomedayShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: RecordThoughtIntent(),
                    phrases: ["Record a thought in \(.applicationName)"],
                    shortTitle: "Record a thought", systemImageName: "mic.fill")
        AppShortcut(intent: OpenAndRecordIntent(),
                    phrases: ["Open \(.applicationName) and record"],
                    shortTitle: "Open and record", systemImageName: "mic.badge.plus")
    }
}

#if DEBUG
/// The lock screen card and widget, shown in the app so they can be checked.
/// Each card is the same moment played later, so one screenshot shows the motion.
private struct CardPreview: View {
    typealias State = RecordingAttributes.ContentState
    static let talk = State(phase: .listening, text: "Call the dentist by Friday and also buy milk and eggs, and learn to make pasta", bars: [2, 6, 3, 8, 5])
    @SwiftUI.State private var states = [State](repeating: State(phase: .listening, text: ""), count: 5)
    private let widget = CommandLine.arguments.contains("widget")

    var body: some View {
        VStack(spacing: 8) {
            if widget {
                let list = UpNext.demo
                UpNextCard(list: list, now: .now, compact: false, rows: 3).padding(16).frame(width: 338, height: 158)
                    .background(UpNextCard.background, in: RoundedRectangle(cornerRadius: 24))
                HStack {
                    ForEach([list, UpNext()], id: \.total) { l in
                        UpNextCard(list: l, now: .now, compact: true, rows: 3).padding(16).frame(width: 158, height: 158)
                            .background(UpNextCard.background, in: RoundedRectangle(cornerRadius: 24))
                    }
                }
                ForEach([State(phase: .saved, text: "", line: "Ticked off: Call the dentist, Buy milk and eggs", ticked: 2),
                         State(phase: .saved, text: "", itemID: UUID(), question: "Which one did you finish?", choices: ["Crown", "Mia", "Neither"]),
                         State(phase: .saved, text: "", itemID: UUID(), question: "Is fixing the desk for Thursday too?", choices: ["Thursday", "No date"]),
                         State(phase: .failed, text: "I didn't catch anything.")], id: \.self) { card($0) }
                if false { HStack(spacing: 30) { ThoughtBox(stage: .shut).small(22); ThoughtBox(stage: .listening).small(22); ThoughtBox(stage: .caught).small(22) }
                    .padding(10).background(.black, in: Capsule()) }
            } else {
                ForEach(states.indices, id: \.self) { card(states[$0]) }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity).background(Color(hex: 0x6E8FA8))
        .task {
            // The screenshot is at 2 s: closing started 1.2, 0.65, 0.35 and 0.15 s earlier.
            try? await Task.sleep(for: .seconds(0.4))
            for i in states.indices { states[i] = Self.talk }
            for (i, wait) in [(4, 0.4), (3, 0.55), (2, 0.3), (1, 0.2)] {
                try? await Task.sleep(for: .seconds(wait))
                states[i] = State(phase: .saving, text: Self.talk.text)
            }
        }
    }
    private func card(_ s: State) -> some View {
        RecordingCard(state: s).padding(.horizontal, 16).padding(.vertical, 14)
            .background(RecordingCard.background, in: RoundedRectangle(cornerRadius: 24)).padding(.horizontal, 14)
    }
}

private extension UpNext {
    static let demo = UpNext(entries: [
        .init(id: UUID(), title: "Call the dentist", icon: "phone.fill", due: .now, hasTime: false, tint: 0x8AD4EC),
        .init(id: UUID(), title: "Buy milk and eggs", icon: "cart.fill", due: .now.addingTimeInterval(86400), hasTime: false, tint: 0xFFB27A),
        .init(id: UUID(), title: "Learn how to make fresh pasta", icon: "graduationcap.fill", due: nil, hasTime: false, tint: 0xCDB0FF)
    ], total: 3)
}

/// Sample data for screenshots. Uses its own file, never the real list.
@MainActor
enum Demo {
    static var isOn: Bool { CommandLine.arguments.contains("-demo") }
    static func store() -> Store {
        let file = URL.temporaryDirectory.appending(path: "demo-\(UUID()).json")
        let cal = Calendar.current, day = cal.startOfDay(for: .now)
        func on(_ d: Int, _ h: Int = 0) -> Date { cal.date(byAdding: .hour, value: h, to: cal.date(byAdding: .day, value: d, to: day)!)! }
        let trip = UUID()
        let said = "um so I need to call the dentist by Friday and also uh buy milk and eggs and then someday I want to learn how to make fresh pasta"
        let items = [
            Item(text: "Submit the tax documents to Priya", added: on(-3), notes: "It's the W2 and the bank statement", kind: .admin, minutes: 30, due: on(-1)),
            Item(text: "Gym", added: on(-1), kind: .health, minutes: 60, due: on(0, 18), dueHasTime: true, repeats: .weekly),
            Item(text: "Call the dentist", added: .now, said: said, kind: .call, minutes: 15, due: on(3), capture: trip),
            Item(text: "Buy milk and eggs", added: .now, todaySince: .now, said: said, kind: .buy, minutes: 15, capture: trip),
            Item(text: "Renew my passport", added: on(-2), kind: .admin, minutes: 60, due: on(12), steps: [Step(text: "Take new photos", done: true), Step(text: "Fill in the form"), Step(text: "Book the appointment")]),
            Item(text: "Learn how to make fresh pasta", added: .now, said: said, kind: .learn, minutes: 120, capture: trip),
            Item(text: "Fix the wobbly desk", added: on(-14), kind: .home, minutes: 30),
            Item(text: "Watch the new Dune movie", added: on(-4), kind: .watch, minutes: 120),
            Item(text: "Try the bouldering gym with Alex", added: on(-9), kind: .goOut, minutes: 120),
            Item(text: "Sort the old family photos", added: on(-20), doneAt: .now, kind: .home)
        ]
        try? JSONEncoder().encode(Box(items: items)).write(to: file)
        return Store(url: file)
    }
    static func stage(_ store: Store, _ recorder: Recorder, _ router: Router) {
        UserDefaults.standard.register(defaults: ["welcomed": true])
        let args = CommandLine.arguments
        if args.contains("record") { recorder.pretend("Call the dentist by Friday and also buy milk and eggs") }
        if args.contains("item") { router.sheet = .item(store.comingUp.last!.id) }
        if args.contains("capture") { router.sheet = .capture(store.comingUp.first!.capture!) }
        if args.contains("whatnow") { router.sheet = .whatNow }
        if args.contains("voice") {
            _ = store.add("Call the dentist for Mia")
            let twin = store.box.items[0].id
            store.edit(twin, "x") { _ in }
            func say(_ s: String) -> Store.Heard? { store.add(s).flatMap { store.obey($0) } }
            var log = ["\(store.box.items.count) items"]
            log.append("1: " + (say("I bought milk and eggs and move the gym to Friday")?.line ?? "nil") + " done=\(store.box.done.count)")
            store.undo(); log.append("undo: done=\(store.box.done.count) items=\(store.box.items.count) trash=\(store.box.trash?.count ?? 0)")
            _ = say("I finished fixing the desk")
            _ = say("I called the dentist")
            log.append("ask: \(store.openQuestion?.text ?? "none") \(store.openQuestion?.choices.map(\.label) ?? [])")
            try? log.joined(separator: "\n").write(to: .temporaryDirectory.appending(path: "voice-check.txt"), atomically: true, encoding: .utf8)
        }
        if args.contains("trash") {
            let kept = store.someday[0].id, gone = store.someday[1].id
            store.remove(store.someday.last!.id)
            store.remove(kept)
            store.erase([gone])
            while !store.history.isEmpty { store.undo() }
            let ok = store.item(gone) == nil && store.item(kept) != nil && !(store.box.trash ?? []).contains { $0.id == gone }
            try? (ok ? "ok" : "BROKEN").write(to: .temporaryDirectory.appending(path: "erase-check.txt"), atomically: true, encoding: .utf8)
            store.remove(store.someday.last!.id)
            store.remove(kept)
            router.sheet = .done
        }
        if let i = args.firstIndex(of: "theme"), i + 1 < args.count { UserDefaults.standard.register(defaults: [Look.key: args[i + 1]]) }
        if args.contains("settings") { router.sheet = .settings }
        if args.contains("welcome") { router.sheet = .welcome }
        if args.contains("undo") { store.finish(store.today.last!.id) }
        if args.contains("sort"), let id = store.add("um okay so email the landlord about the broken heater by Wednesday no wait Tuesday, and get wrapping paper and tape, oh and at some point I'd love to learn some guitar") {
            router.sheet = .capture(id)
        }
        if args.contains("ask"), let id = store.add("dentist appointment Thursday at 3:30 and I need to fix the desk") { if args.contains("sheet") { router.sheet = .capture(id) } }
        guard let i = args.firstIndex(of: "-demo"), i + 1 < args.count else { return }
        let name = args[(i + 1)...].joined(separator: "-")
        Task {
            try? await Task.sleep(for: .seconds(args.contains("sort") || args.contains("ask") ? 12 : 2))
            if args.contains("sort") || args.contains("ask") { while store.sorting { try? await Task.sleep(for: .seconds(1)) } }
            guard let window = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first else { return }
            if args.contains("light"), !args.contains("theme") { window.overrideUserInterfaceStyle = .light; try? await Task.sleep(for: .seconds(0.6)) }
            let image = UIGraphicsImageRenderer(bounds: window.bounds).image { _ in window.drawHierarchy(in: window.bounds, afterScreenUpdates: true) }
            try? image.pngData()?.write(to: URL.temporaryDirectory.appending(path: "shot-\(name).png"))
        }
    }
}
#endif
