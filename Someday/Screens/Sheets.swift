import SwiftUI
import UniformTypeIdentifiers

struct WideButton: ButtonStyle {
    var main = false
    @Environment(\.isEnabled) private var enabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.fontWeight(.bold)
            .frame(maxWidth: .infinity, minHeight: 54)
            .foregroundStyle(main ? Color.onRecord : Color.ink)
            .background(main ? Color.record : Color.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 20))
            .opacity(!enabled ? 0.4 : configuration.isPressed ? 0.7 : 1)
    }
}

struct DoneView: View {
    @Environment(Store.self) private var store
    @Environment(\.dismiss) private var dismiss
    /// Nil when not selecting.
    @State private var selection: Set<UUID>?
    @State private var emptying = false

    private var trash: [Trashed] { store.box.trash ?? [] }
    private var all: Set<UUID> { Set(store.box.done.map(\.id) + trash.map(\.id)) }
    private var picked: Set<UUID> { (selection ?? []).intersection(all) }

    var body: some View {
        NavigationStack {
            List {
                ForEach(store.box.done) { item in
                    row(item, item.doneAt.map { "Done \($0.formatted(.dateTime.month(.wide).day()))" }, "Put back") { store.reopen(item.id) }
                }
                if !trash.isEmpty {
                    Section {
                        ForEach(trash.reversed()) { t in
                            row(t.item, "Deleted \(t.removed.formatted(.dateTime.month(.wide).day()))", "Restore") { store.restore(t.id) }
                        }
                        if selection == nil {
                            Button("Delete all of these forever", systemImage: "trash", role: .destructive) { emptying = true }
                                .frame(minHeight: 44)
                                .listRowBackground(Color.card)
                                .confirmationDialog("Empty Recently deleted?", isPresented: $emptying, titleVisibility: .visible) {
                                    Button("Delete \(trash.count) forever", role: .destructive) { withAnimation { store.erase(Set(trash.map(\.id))) } }
                                    Button("Cancel", role: .cancel) {}
                                } message: { Text("This can't be undone.") }
                        }
                    } header: { Text("Recently deleted") } footer: { Text("Kept for 30 days, then deleted forever.") }
                }
            }
            .overlay {
                if all.isEmpty { Text("Things you finish show up here.").foregroundStyle(Color.softInk) }
            }
            .scrollContentBackground(.hidden)
            .background(Color.paper)
            .navigationTitle("Done")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    if selection != nil {
                        Button("Cancel") { withAnimation(.snappy) { selection = nil } }
                    } else if !all.isEmpty {
                        Button("Select") { withAnimation(.snappy) { selection = [] } }
                    }
                }
                ToolbarItem(placement: .topBarTrailing) { Button("Close") { dismiss() } }
            }
            .safeAreaInset(edge: .bottom) {
                if selection != nil {
                    SelectBar(picked: picked, all: all,
                              erase: { let ids = picked; withAnimation { selection = nil; store.erase(ids) } },
                              pickAll: { selection = $0 ? all : [] })
                        .padding(.top, 10)
                        .background(Color.paper)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            #if DEBUG
            .onAppear { if CommandLine.arguments.contains("pick") { selection = Set(trash.map(\.id)) } }
            #endif
        }
    }

    private func row(_ item: Item, _ detail: String?, _ action: String, perform: @escaping () -> Void) -> some View {
        HStack(spacing: 12) {
            if let selection { PickMark(picked: selection.contains(item.id)) }
            VStack(alignment: .leading, spacing: 2) {
                Text(item.text).font(.body.weight(.semibold))
                if let detail { Text(detail).font(.footnote).foregroundStyle(Color.softInk) }
            }
            Spacer()
            if selection == nil {
                Button(action) { withAnimation { perform() } }.buttonStyle(.borderless).fontWeight(.semibold).frame(minHeight: 44)
            }
        }
        .modifier(Pickable(name: item.text, picked: selection.map { $0.contains(item.id) }) { selection?.toggle(item.id) })
        .listRowBackground(Color.card)
    }
}

struct LockScreenSteps: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("1. Touch and hold your lock screen, then tap Customize.")
            Text("2. Tap the minus on the flashlight or camera button.")
            Text("3. Tap the plus, search for Someday, and pick Record a thought.")
        }
    }
}

struct WelcomeView: View {
    let nudges: Nudges
    @AppStorage("welcomed") private var welcomed = false
    @Environment(\.dismiss) private var dismiss
    @State private var asked = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Text(asked ? "Put the mic on your lock screen" : "Just say it")
                    .font(.display(.largeTitle))
                if asked {
                    LockScreenSteps()
                    Button("Start") { welcomed = true; dismiss() }.buttonStyle(WideButton(main: true))
                } else {
                    Text("Talk the way you think. Someday splits it into separate tasks, spots the deadlines, and reminds you in time.")
                    Text("Things with no date are fine too. They wait quietly, and now and then you get a gentle nudge.")
                    Text("Someday needs the microphone and speech recognition to hear you, and notifications to remind you. It all happens on this phone.")
                    Button("Allow access") {
                        Task {
                            _ = await Recorder.askPermission()
                            _ = await nudges.askPermission()
                            asked = true
                        }
                    }
                    .buttonStyle(WideButton(main: true))
                }
            }
            .padding(24)
            .padding(.top, 24)
        }
        .interactiveDismissDisabled()
        .presentationBackground(Color.paper)
    }
}

/// Light, dark, or whatever the phone is set to.
enum Look: String, CaseIterable, Identifiable {
    case automatic, light, dark
    static let key = "look"
    var id: Self { self }
    var label: String { rawValue.capitalized }

    static var saved: Look { UserDefaults.standard.string(forKey: key).flatMap(Look.init) ?? .automatic }

    /// Set on the window, so open sheets change too.
    @MainActor func apply(animated: Bool = false) {
        let style: UIUserInterfaceStyle = switch self { case .automatic: .unspecified; case .light: .light; case .dark: .dark }
        for window in UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).flatMap(\.windows) {
            guard animated else { window.overrideUserInterfaceStyle = style; continue }
            UIView.transition(with: window, duration: 0.35, options: .transitionCrossDissolve) { window.overrideUserInterfaceStyle = style }
        }
    }
}

struct SettingsView: View {
    let nudges: Nudges
    @Environment(Store.self) private var store
    @Environment(\.dismiss) private var dismiss
    @AppStorage(Recorder.lastProblemKey) private var lastProblem = ""
    @AppStorage(Look.key) private var look = Look.automatic
    @State private var testMessage = ""
    @State private var importing = false
    @State private var backup: URL?
    @State private var backupMessage = ""

    private var time: Binding<Date> {
        Binding {
            Calendar.current.date(bySettingHour: store.box.nudgeHour, minute: store.box.nudgeMinute, second: 0, of: .now) ?? .now
        } set: { store.setNudgeTime($0) }
    }

    private var evening: Binding<Date> {
        Binding {
            Calendar.current.date(bySettingHour: store.checkIn.hour, minute: store.checkIn.minute, second: 0, of: .now) ?? .now
        } set: {
            let parts = Calendar.current.dateComponents([.hour, .minute], from: $0)
            store.checkIn.hour = parts.hour ?? 20
            store.checkIn.minute = parts.minute ?? 30
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Theme", selection: $look) {
                        ForEach(Look.allCases) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: look) { look.apply(animated: true) }
                } header: { Text("Theme") } footer: { Text("Automatic follows your iPhone.") }
                Section("Tidying up") {
                    switch Brain.status {
                    case .ready: Label("On. Your notes are tidied on this phone.", systemImage: "checkmark.circle.fill")
                    case .gettingReady: Text("Apple Intelligence is still downloading. Notes are saved as you said them and tidied once it's ready.")
                    case .turnedOff: Text("Turn on Apple Intelligence in the Settings app to split notes into tasks. Until then, only dates are picked out.")
                    case .unsupported: Text("This phone can't run Apple Intelligence, so only dates are picked out.")
                    }
                }
                Section {
                    Picker("Nudge me", selection: Binding { store.box.frequency } set: { store.setNudges($0) }) {
                        ForEach(NudgeFrequency.allCases) { Text($0.label).tag($0) }
                    }
                    if store.box.frequency != .never {
                        DatePicker("At", selection: time, displayedComponents: .hourAndMinute)
                    }
                    Button("Send a test nudge") {
                        Task {
                            guard await nudges.askPermission() else {
                                testMessage = "Notifications are off. Turn them on in Settings > Apps > Someday."
                                return
                            }
                            testMessage = await nudges.sendTest() ? "Lock your phone. It arrives in 5 seconds."
                                                                  : "Add something first."
                        }
                    }
                } footer: {
                    Text(testMessage.isEmpty ? "Nudges are for things with no date. Deadlines remind you the evening before and at 9 that morning, or an hour before a set time." : testMessage)
                }
                Section {
                    Toggle("Evening check-in", isOn: Binding { store.checkIn.on } set: { store.checkIn.on = $0 })
                    if store.checkIn.on {
                        DatePicker("At", selection: evening, displayedComponents: .hourAndMinute)
                    }
                } footer: { Text("Asks how the day went if anything's left. Tap it and say what you did.") }
                Section {
                    ForEach(["\u{201C}I called the dentist and bought the milk\u{201D}", "\u{201C}Move the gym to Friday\u{201D}", "\u{201C}Forget about the desk\u{201D}"], id: \.self) { Text($0) }
                } header: { Text("Things you can say") } footer: { Text("If two tasks could match, you'll be asked which one. Undo works on all of these.") }
                Section("Lock screen button") {
                    LockScreenSteps()
                    Text("If recording doesn't start from the lock screen, use Open and record instead.")
                    if !lastProblem.isEmpty { Text("Last problem: \(lastProblem)").font(.footnote).textSelection(.enabled) }
                }
                Section {
                    if let backup { ShareLink("Save a backup", item: backup) }
                    Button("Bring in a backup") { importing = true }
                } footer: { Text(backupMessage) }
            }
            .scrollContentBackground(.hidden)
            .background(Color.paper)
            .navigationTitle("Settings")
            .toolbar { Button("Close") { dismiss() } }
            .onAppear {
                do { backup = try store.exportFile() } catch { backupMessage = "Couldn't prepare a backup." }
            }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.json]) { result in
                do {
                    try store.importBox(from: result.get())
                    backupMessage = "Backup added to your list."
                } catch { backupMessage = "That file couldn't be read as a Someday backup." }
            }
        }
    }
}
