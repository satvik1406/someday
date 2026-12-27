import SwiftUI

struct HomeView: View {
    let nudges: Nudges
    @Environment(Store.self) private var store
    @Environment(Recorder.self) private var recorder
    @Environment(Router.self) private var router
    @AppStorage("welcomed") private var welcomed = false
    @State private var filter: Kind?
    @State private var search = ""
    /// Nil when not selecting.
    @State private var selection: Set<UUID>?
    @Namespace private var zoom

    /// Only what's on screen counts, so a filter never hides something about to be deleted.
    private var visible: Set<UUID> { Set(shown(store.today + store.comingUp + store.someday).map(\.id)) }
    private var picked: Set<UUID> { (selection ?? []).intersection(visible) }

    private func shown(_ items: [Item]) -> [Item] {
        items.filter { item in
            (filter == nil || item.kind == filter)
                && (search.isEmpty || [item.text, item.notes, item.said].contains { $0?.localizedCaseInsensitiveContains(search) ?? false })
        }
    }

    var body: some View {
        @Bindable var router = router
        NavigationStack {
            list
                .navigationTitle("Someday")
                .toolbar {
                    ToolbarItemGroup(placement: .topBarTrailing) {
                        if selection != nil {
                            Button("Cancel") { withAnimation(.snappy) { selection = nil } }
                        } else {
                        Button("Undo", systemImage: "arrow.uturn.backward") { withAnimation(.snappy) { store.undo() } }
                            .symbolEffect(.bounce.up, value: store.actionCount)
                            .disabled(store.history.isEmpty)
                        Menu("More", systemImage: "ellipsis") {
                            if let last = store.history.last { Text("Last change: \(last.label)") }
                            Button("Select", systemImage: "checklist") { withAnimation(.snappy) { selection = [] } }
                                .disabled(visible.isEmpty)
                            Button("Done and deleted", systemImage: "checkmark.circle") { router.sheet = .done }
                            Button("Tidy older items", systemImage: "wand.and.stars") { store.tidyEverything() }
                            Button("Settings", systemImage: "gearshape") { router.sheet = .settings }
                        }
                        }
                    }
                }
                .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .automatic), prompt: "Search")
        }
        .safeAreaInset(edge: .bottom) {
            VStack(spacing: 8) {
                if selection != nil {
                    SelectBar(picked: picked, all: visible,
                              softDelete: { let ids = picked; withAnimation { selection = nil; store.remove(all: ids) } },
                              erase: { let ids = picked; withAnimation { selection = nil; store.erase(ids) } },
                              pickAll: { selection = $0 ? visible : [] })
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                } else {
                    UndoBar()
                    CaptureBar()
                }
            }
            .padding(.top, 20)
            .background {
                // Solid behind the bar, so the list never shows through it.
                LinearGradient(stops: [.init(color: Color.paper.opacity(0), location: 0), .init(color: Color.paper, location: 0.22)],
                               startPoint: .top, endPoint: .bottom)
                    .ignoresSafeArea()
                    .allowsHitTesting(false)
            }
        }
        .overlay {
            if recorder.phase != .idle { RecordingView().transition(FromMic()) }
        }
        .animation(.smooth(duration: 0.55), value: recorder.phase == .idle)
        .environment(\.zoomSpace, zoom)
        .sheet(item: $router.sheet) { sheet in
            Group {
                switch sheet {
                case .item(let id): ItemView(id: id).navigationTransition(.zoom(sourceID: id.uuidString, in: zoom))
                case .capture(let id): CaptureView(capture: id)
                case .whatNow: WhatNowView().navigationTransition(.zoom(sourceID: "dice", in: zoom))
                case .done: DoneView()
                case .settings: SettingsView(nudges: nudges)
                case .welcome: WelcomeView(nudges: nudges)
                }
            }
            .tint(.accent)
            .foregroundStyle(Color.ink)
        }
        .onAppear {
            #if DEBUG
            if CommandLine.arguments.contains("select") { selection = Set(store.someday.prefix(2).map(\.id) + store.today.prefix(1).map(\.id)) }
            #endif
        }
        .onAppear { if !welcomed { router.sheet = .welcome } }
        .onChange(of: recorder.captured) { _, id in
            if let id { router.sheet = .capture(id); recorder.captured = nil }
        }
        .onShake { if !store.history.isEmpty { withAnimation { store.undo() } } }
        .sensoryFeedback(.success, trigger: store.box.done.count) { $1 > $0 }
        .sensoryFeedback(.impact, trigger: recorder.phase == .listening)
        .alert("Something went wrong", isPresented: Binding(
            get: { recorder.errorText != nil }, set: { if !$0 { recorder.errorText = nil } })
        ) { Button("OK") {} } message: { Text(recorder.errorText ?? "") }
    }

    private var list: some View {
        let today = shown(store.today), soon = shown(store.comingUp), someday = shown(store.someday)
        return List {
            Section {
                if let problem = store.problem { Text(problem).font(.subheadline.weight(.semibold)) }
                summary
                if let q = store.openQuestion { QuestionCard(question: q).padding(.trailing, 20).id(q.id).transition(.blurReplace) }
                filters
            }
            .listRowSeparator(.hidden)
            .listRowBackground(Color.clear)
            .listRowInsets(EdgeInsets(top: 0, leading: 20, bottom: 8, trailing: 0))
            section("Today", today)
            section("Coming up", soon)
            section("Whenever", someday)
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .background(Color.paper)
        .scrollDismissesKeyboard(.immediately)
        .overlay {
            if today.isEmpty && soon.isEmpty && someday.isEmpty {
                ContentUnavailableView(
                    search.isEmpty && filter == nil ? "Nothing on your mind?" : "Nothing matches",
                    systemImage: "shippingbox",
                    description: Text(search.isEmpty && filter == nil ? "Tap the mic and just talk. Say several things at once, with dates or without." : "Try another word or filter."))
            }
        }
    }

    private var summary: some View {
        let late = store.today.filter(store.isLate).count
        let parts = [late > 0 ? "\(late) late" : nil,
                     store.today.count - late > 0 ? "\(store.today.count - late) for today" : nil,
                     store.doneThisWeek > 0 ? "\(store.doneThisWeek) done this week" : nil].compactMap { $0 }
        return HStack(spacing: 14) {
            DayRing(done: store.doneToday, left: store.today.count)
            Text(store.today.isEmpty && store.doneToday > 0 ? "All done for today" : parts.isEmpty ? "Nothing pressing today" : parts.joined(separator: ", "))
                .foregroundStyle(Color.softInk)
                .contentTransition(.numericText())
        }
        .padding(.vertical, 4)
    }

    @ViewBuilder private var filters: some View {
        let kinds = Kind.allCases.filter { k in (store.today + store.comingUp + store.someday).contains { $0.kind == k } }
        if kinds.count > 1 {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(kinds) { kind in
                        Button { withAnimation(.spring(duration: 0.4, bounce: 0.35)) { filter = filter == kind ? nil : kind } } label: {
                            Label { Text(kind.label) } icon: {
                                Image(systemName: kind.icon).foregroundStyle(filter == kind ? Color.paper : kind.color)
                                    .symbolEffect(.bounce, value: filter == kind)
                            }
                            .labelStyle(TightLabel()).font(.subheadline.weight(.semibold))
                                .padding(.horizontal, 14).frame(minHeight: 40)
                                .foregroundStyle(filter == kind ? Color.paper : Color.ink)
                                .background(filter == kind ? kind.color : Color.card, in: Capsule())
                                .scaleEffect(filter == kind ? 1.05 : 1)
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(filter == kind ? .isSelected : [])
                    }
                }
                .padding(.trailing, 20)
            }
        }
    }

    @ViewBuilder private func section(_ name: String, _ items: [Item]) -> some View {
        if !items.isEmpty {
            Section {
                ForEach(items) { item in
                    ItemRow(item: item, picked: selection.map { $0.contains(item.id) }) { selection?.toggle(item.id) }
                }
            } header: {
                Text(name).font(.display(.title3)).foregroundStyle(Color.ink)
            }
            .listRowSeparator(.hidden)
            .listRowBackground(Color.clear)
            .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
        }
    }
}

struct ItemRow: View {
    let item: Item
    var picked: Bool?
    var toggle: () -> Void = {}
    @Environment(Store.self) private var store
    @Environment(Router.self) private var router
    @State private var ticked = false
    @Environment(\.zoomSpace) private var zoom
    private var tint: Color { (item.kind ?? .idea).color }

    private var late: Bool { store.isLate(item) }

    var body: some View {
        HStack(spacing: 12) {
            if let picked { PickMark(picked: picked).transition(.move(edge: .leading).combined(with: .opacity)) }
            Button {
                guard !ticked else { return }
                withAnimation(.spring(duration: 0.35, bounce: 0.5)) { ticked = true }
                Task {
                    try? await Task.sleep(for: .milliseconds(620))
                    withAnimation(.smooth) { store.finish(item.id) }
                    ticked = false
                }
            } label: {
                ZStack {
                    Burst(on: ticked, color: tint)
                    Circle().fill(ticked ? tint : tint.opacity(0.16)).scaleEffect(ticked ? 1.08 : 1)
                    Image(systemName: ticked ? "checkmark" : (item.kind ?? .idea).icon)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(ticked ? Color.paper : tint)
                        .contentTransition(.symbolEffect(.replace))
                }
                .frame(width: 40, height: 40)
                .frame(minWidth: 44, minHeight: 44)
            }
            .accessibilityLabel("Finish \(item.text)")

            Button { router.sheet = .item(item.id) } label: {
                VStack(alignment: .leading, spacing: 3) {
                    Text(item.text).font(.body.weight(.semibold)).strikethrough(ticked)
                        .opacity(ticked ? 0.5 : 1)
                        .contentTransition(.interpolate)
                        .multilineTextAlignment(.leading)
                    details
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
        }
        .buttonStyle(.plain)
        .foregroundStyle(Color.ink)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(Color.card, in: RoundedRectangle(cornerRadius: 20))
        .overlay { if picked == true { RoundedRectangle(cornerRadius: 20).strokeBorder(Color.accent, lineWidth: 2) } }
        .modifier(Pickable(name: item.text, picked: picked, toggle: toggle))
        .modifier(ZoomSource(id: item.id.uuidString, space: zoom))
        .swipeActions(edge: .leading, allowsFullSwipe: true) {
            if picked == nil { Button("Done", systemImage: "checkmark") { withAnimation { store.finish(item.id) } }.tint(Color(light: 0x7A2A5C, dark: 0x7A2A5C)) }
        }
        .swipeActions(edge: .trailing) {
            if picked == nil {
            Button("Delete", systemImage: "trash", role: .destructive) { withAnimation { store.remove(item.id) } }
            Button("Tomorrow", systemImage: "sunrise") {
                withAnimation { store.setDue(item.id, DueChoice.moved(item.due, days: 1), hasTime: item.hasTime) }
            }
            .tint(Color(light: 0xB3260A, dark: 0xB3260A))
            }
        }
        .contextMenu {
            if picked == nil {
            Button(item.todaySince == nil ? "Do it today" : "Take out of Today", systemImage: "sun.max") {
                withAnimation { store.setToday(item.id, item.todaySince == nil) }
            }
            DueMenu { due in withAnimation { store.setDue(item.id, due) } }
            Button("Delete", systemImage: "trash", role: .destructive) { withAnimation { store.remove(item.id) } }
            }
        }
    }

    @ViewBuilder private var details: some View {
        if item.needsSorting == true {
            Label("Tidying up", systemImage: "wand.and.stars").font(.footnote.weight(.medium))
                .foregroundStyle(Color.accent).modifier(Shimmer())
        } else {
            let done = item.stepList.filter(\.done).count
            HStack(spacing: 10) {
                if let due = item.due {
                    Label(DueText.short(due, hasTime: item.hasTime), systemImage: item.repeats == nil ? "calendar" : "repeat")
                        .foregroundStyle(late ? Color.late : Color.accent).fontWeight(.semibold)
                }
                if !item.stepList.isEmpty { Label("\(done)/\(item.stepList.count)", systemImage: "checklist") }
                if let minutes = item.minutes { Label(Effort.label(minutes), systemImage: "clock") }
            }
            .labelStyle(TightLabel())
            .font(.footnote)
            .foregroundStyle(Color.softInk)
        }
    }
}

struct TightLabel: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 4) { configuration.icon.imageScale(.small); configuration.title }
    }
}

enum Effort {
    static func label(_ minutes: Int) -> String { minutes < 60 ? "\(minutes) min" : "\(minutes / 60) hr" }
}

struct DueMenu: View {
    let pick: (Date?) -> Void
    var body: some View {
        Menu("Set a date", systemImage: "calendar") {
            ForEach(DuePreset.all) { p in Button(p.label) { pick(p.date) } }
            Button("No date") { pick(nil) }
        }
    }
}

struct DuePreset: Identifiable {
    var name: String
    var date: Date
    var id: String { name }
    /// "Next week, Jan 4", so it's clear which day is being picked.
    var label: String {
        ["Today", "Tomorrow"].contains(name) ? name : "\(name), \(date.formatted(.dateTime.month(.abbreviated).day()))"
    }
    static var all: [DuePreset] {
        let parser = WhenParser(now: .now, calendar: .current)
        return [("Today", "today"), ("Tomorrow", "tomorrow"), ("This weekend", "this weekend"), ("Next week", "next week"), ("End of month", "end of the month")]
            .compactMap { name, words in parser.parse(words).map { DuePreset(name: name, date: $0.date) } }
    }
}

struct UndoBar: View {
    @Environment(Store.self) private var store
    @State private var visible = false

    var body: some View {
        VStack(spacing: 0) { // not a Group: an empty Group would never start the task below
            if visible, store.canUndoLast, let last = store.history.last {
                HStack {
                    Text(last.label).lineLimit(1)
                    Spacer()
                    Button("Undo") { withAnimation { store.undo() } }.fontWeight(.bold).frame(minHeight: 44)
                }
                .padding(.horizontal, 20)
                .background(Color.accent.opacity(0.18), in: Capsule())
                .background(Color.card, in: Capsule())
                .padding(.horizontal, 16)
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .foregroundStyle(Color.ink)
        .task(id: store.actionCount) {
            guard store.actionCount > 0 else { return }
            withAnimation { visible = true }
            try? await Task.sleep(for: .seconds(6))
            if !Task.isCancelled { withAnimation { visible = false } }
        }
    }
}

struct CaptureBar: View {
    @Environment(Store.self) private var store
    @Environment(Recorder.self) private var recorder
    @Environment(Router.self) private var router
    @State private var draft = ""
    @State private var rolls = 0.0
    @Environment(\.zoomSpace) private var zoom

    var body: some View {
        HStack(spacing: 10) {
            Button {
                withAnimation(.spring(duration: 0.6, bounce: 0.4)) { rolls += 1 }
                router.sheet = .whatNow
            } label: {
                Image(systemName: "dice.fill").font(.title3).rotationEffect(.degrees(rolls * 360)).frame(width: 52, height: 52).contentShape(Circle())
            }
            .background(Color.card, in: Circle())
            .overlay(Circle().strokeBorder(Color.softInk.opacity(0.35)))
            .modifier(ZoomSource(id: "dice", space: zoom))
            .accessibilityLabel("What should I do now?")

            TextField("Type anything", text: $draft, prompt: Text("Type anything").foregroundStyle(Color.softInk))
                .submitLabel(.done)
                .onSubmit(add)
                .padding(.horizontal, 18)
                .frame(minHeight: 52)
                .background(Color.card, in: Capsule())
                .overlay(Capsule().strokeBorder(Color.softInk.opacity(0.35)))

            Button {
                if draft.isEmpty { Task { await recorder.startInApp() } } else { add() }
            } label: {
                Image(systemName: draft.isEmpty ? "mic.fill" : "arrow.up").font(.title2.weight(.bold))
                    .foregroundStyle(Color.onRecord)
                    .contentTransition(.symbolEffect(.replace))
                    .frame(width: 64, height: 64)
                    .background(Color.record, in: Circle())
                    .background { if draft.isEmpty { Breathing() } }
            }
            .accessibilityLabel(draft.isEmpty ? "Record a thought" : "Add")
        }
        .buttonStyle(.plain)
        .foregroundStyle(Color.ink)
        .padding(.horizontal, 16)
        .padding(.bottom, 8)
    }

    private func add() {
        let words = draft
        draft = ""
        withAnimation { _ = store.add(words) }
        Task { await store.sortPending() }
    }
}

extension EnvironmentValues { @Entry var zoomSpace: Namespace.ID? }

/// Marks what a sheet grows out of.
struct ZoomSource: ViewModifier {
    var id: String
    var space: Namespace.ID?
    func body(content: Content) -> some View {
        if let space { content.matchedTransitionSource(id: id, in: space) } else { content }
    }
}

extension View {
    func onShake(_ action: @escaping () -> Void) -> some View {
        onReceive(NotificationCenter.default.publisher(for: .shaken)) { _ in action() }
    }
}

extension Notification.Name { static let shaken = Notification.Name("app.somedaybox.shaken") }

extension UIWindow {
    open override func motionEnded(_ motion: UIEvent.EventSubtype, with event: UIEvent?) {
        super.motionEnded(motion, with: event)
        if motion == .motionShake { NotificationCenter.default.post(name: .shaken, object: nil) }
    }
}
