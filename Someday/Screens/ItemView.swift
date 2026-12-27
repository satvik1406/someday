import SwiftUI

struct ItemView: View {
    let id: UUID
    @Environment(Store.self) private var store
    @Environment(\.dismiss) private var dismiss
    @State private var visit = UUID() // everything changed in one visit is one undo
    @State private var title = ""
    @State private var notes = ""
    @State private var newStep = ""
    @State private var thinking = false
    @State private var stepsFailed = false

    var body: some View {
        NavigationStack {
            if let item = store.item(id) {
                Form {
                    Section {
                        TextField("What is it?", text: $title, axis: .vertical).font(.display(.title2))
                        TextField("Notes", text: $notes, axis: .vertical)
                    }
                    when(item)
                    steps(item)
                    Section {
                        Picker("Type", selection: bind(item.kind, "Changed the type") { $0.kind = $1 }) {
                            Text("None").tag(Kind?.none)
                            ForEach(Kind.allCases) { Label($0.label, systemImage: $0.icon).tag(Kind?.some($0)) }
                        }
                        Picker("Effort", selection: bind(item.minutes, "Changed the effort") { $0.minutes = $1 }) {
                            Text("Not sure").tag(Int?.none)
                            ForEach(Tidy.efforts, id: \.self) { Text(Effort.label($0)).tag(Int?.some($0)) }
                        }
                    }
                    if let said = item.said, let capture = item.capture, item.text != Tidy.sentence(said) {
                        Section("What you said") {
                            Text(said).textSelection(.enabled)
                            Button("Use my exact words") { saveText(); dismiss(); store.useOwnWords(capture) }
                        }
                    }
                    Section {
                        Button("Delete", role: .destructive) { dismiss(); withAnimation { store.remove(id) } }
                    }
                }
                .scrollContentBackground(.hidden)
                .background(Color.paper)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Mark done", systemImage: "checkmark") { saveText(); dismiss(); withAnimation { store.finish(id) } }
                            .tint(Color(light: 0x7A2A5C, dark: 0x7A2A5C))
                    }
                }
                .onAppear { title = item.text; notes = item.notes ?? "" }
            }
        }
        .onDisappear(perform: saveText)
        .presentationDragIndicator(.visible)
    }

    private func bind<T>(_ value: T, _ label: String, _ set: @escaping (inout Item, T) -> Void) -> Binding<T> {
        Binding { value } set: { new in store.edit(id, label, group: visit) { set(&$0, new) } }
    }

    private func saveText() {
        guard let item = store.item(id), !title.isEmpty else { return }
        let clean = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty, clean != item.text || notes != item.notes ?? "" else { return }
        store.edit(id, "Edited", group: visit) { $0.text = clean; $0.notes = notes.isEmpty ? nil : notes }
    }

    @ViewBuilder private func when(_ item: Item) -> some View {
        Section("When") {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(DuePreset.all) { p in
                        let on = item.due.map { Calendar.current.isDate($0, inSameDayAs: p.date) } ?? false
                        Button(p.label) { store.setDue(id, on ? nil : p.date, group: visit) }
                            .font(.subheadline.weight(.semibold))
                            .padding(.horizontal, 14).frame(minHeight: 40)
                            .foregroundStyle(on ? Color.paper : Color.ink)
                            .background(on ? Color.accent : Color.accent.opacity(0.14), in: Capsule())
                    }
                }
                .buttonStyle(.plain)
            }
            Toggle("Deadline", isOn: Binding { item.due != nil } set: {
                store.setDue(id, $0 ? DueChoice.moved(nil, days: 1) : nil, group: visit)
            })
            if let due = item.due {
                DatePicker("Date", selection: bind(due, "Changed the date") { $0.due = $1 },
                           displayedComponents: item.hasTime ? [.date, .hourAndMinute] : [.date])
                Toggle("At a set time", isOn: bind(item.hasTime, "Changed the time") { item, on in
                    item.dueHasTime = on
                    let day = Calendar.current.startOfDay(for: due)
                    item.due = on ? Calendar.current.date(bySettingHour: 9, minute: 0, second: 0, of: day) : day
                })
                Picker("Repeat", selection: bind(item.repeats, "Changed the repeat") { $0.repeats = $1 }) {
                    Text("Never").tag(Repeats?.none)
                    ForEach(Repeats.allCases) { Text($0.label).tag(Repeats?.some($0)) }
                }
            }
        }
    }

    @ViewBuilder private func steps(_ item: Item) -> some View {
        Section {
            ForEach(item.stepList) { step in
                Button {
                    withAnimation(.snappy) {
                        store.edit(id, "Ticked a step", group: visit) { item in
                            if let i = item.steps?.firstIndex(where: { $0.id == step.id }) { item.steps![i].done.toggle() }
                        }
                    }
                } label: {
                    Label { Text(step.text).strikethrough(step.done).foregroundStyle(step.done ? Color.softInk : Color.ink) } icon: {
                        Image(systemName: step.done ? "checkmark.circle.fill" : "circle").foregroundStyle(Color.accent)
                            .contentTransition(.symbolEffect(.replace))
                    }
                }
            }
            .onDelete { gone in store.edit(id, "Deleted a step", group: visit) { $0.steps?.remove(atOffsets: gone) } }
            TextField("Add a step", text: $newStep).submitLabel(.done).onSubmit {
                let words = newStep.trimmingCharacters(in: .whitespaces)
                newStep = ""
                if !words.isEmpty { store.edit(id, "Added a step", group: visit) { $0.steps = $0.stepList + [Step(text: words)] } }
            }
            if Brain.status == .ready, item.stepList.isEmpty {
                Button {
                    thinking = true
                    Task {
                        saveText()
                        stepsFailed = await !store.breakDown(id, group: visit)
                        thinking = false
                    }
                } label: {
                    Label(thinking ? "Thinking" : "Break it into small steps", systemImage: "wand.and.stars")
                        .symbolEffect(.pulse, isActive: thinking)
                }
                .disabled(thinking)
            }
        } header: { Text("Steps") } footer: {
            if stepsFailed { Text("Couldn't come up with steps. Try again in a moment.") }
        }
    }
}
