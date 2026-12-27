import SwiftUI

/// Fills the screen while listening.
struct RecordingView: View {
    @Environment(Recorder.self) private var recorder
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        ZStack {
            VoiceBackground(level: recorder.level)
            VStack(spacing: 24) {
                HStack {
                    Text(recorder.phase == .saving ? "Saving" : "Listening")
                    Spacer()
                    Text(recorder.startedAt, style: .timer).monospacedDigit().multilineTextAlignment(.trailing)
                }
                .font(.headline)

                ScrollView {
                    Group {
                        if recorder.text.isEmpty {
                            Text("Just talk. Say as many things as you like, and when you need them done.").opacity(0.75).transition(.blurReplace)
                        } else {
                            HeardWords(text: recorder.text)
                        }
                    }
                    .font(.display(.largeTitle))
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .animation(.smooth, value: recorder.text.isEmpty)
                }
                .defaultScrollAnchor(.bottom, for: .sizeChanges)

                Waveform(level: recorder.level)
                Button { Task { await recorder.finish() } } label: {
                    ZStack {
                        if !still {
                            Circle().fill(Color.record.opacity(0.25)).frame(width: 112, height: 112)
                                .scaleEffect(1 + recorder.level * 0.9)
                            Circle().fill(Color.record.opacity(0.4)).frame(width: 112, height: 112)
                                .scaleEffect(1 + recorder.level * 0.45)
                        }
                        Circle().fill(Color.record).frame(width: 112, height: 112)
                        Image(systemName: "checkmark").font(.largeTitle.weight(.bold)).foregroundStyle(Color.onRecord)
                    }
                    .animation(.easeOut(duration: 0.12), value: recorder.level)
                }
                .accessibilityLabel("Done")
                .frame(height: 190)
                Text("Tap when you're done").font(.headline)
                Button("Cancel") { Task { await recorder.cancel() } }.frame(minWidth: 88, minHeight: 44).fontWeight(.semibold)
            }
            .padding(24)
            .disabled(recorder.phase != .listening)
        }
        .buttonStyle(.plain)
        .foregroundStyle(.white)
    }
}

/// What was found in a recording, ready to check.
struct CaptureView: View {
    let capture: UUID
    @Environment(Store.self) private var store
    @Environment(Router.self) private var router
    @Environment(\.dismiss) private var dismiss

    private var items: [Item] { store.box.items.filter { $0.capture == capture && $0.doneAt == nil } }
    private var waiting: Bool { items.contains { $0.needsSorting == true } }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(waiting ? "Tidying up" : items.count == 1 ? "Got it" : "Got \(items.count) things")
                .font(.display(.largeTitle)).contentTransition(.numericText())
            if waiting, let said = items.first?.said {
                Text(said).font(.title3).foregroundStyle(Color.softInk).modifier(Shimmer())
                Label("Finding tasks and dates. It's already saved, so you can close this.", systemImage: "wand.and.stars")
                    .symbolEffect(.pulse).foregroundStyle(Color.accent)
                Spacer()
            } else {
                if let q = store.box.question(for: capture) { QuestionCard(question: q) }
                ScrollView {
                    VStack(spacing: 8) {
                        ForEach(Array(items.enumerated()), id: \.element.id) { index, item in
                            HStack {
                                Button { router.sheet = .item(item.id) } label: {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Label { Text(item.text) } icon: {
                                            Image(systemName: (item.kind ?? .idea).icon).foregroundStyle((item.kind ?? .idea).color)
                                        }
                                        .font(.headline)
                                            .multilineTextAlignment(.leading)
                                        if let notes = item.notes { Text(notes).font(.subheadline).foregroundStyle(Color.softInk) }
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                }
                                .buttonStyle(.plain)
                                Menu {
                                    ForEach(DuePreset.all) { p in Button(p.name) { store.setDue(item.id, p.date) } }
                                    Button("No date") { store.setDue(item.id, nil) }
                                } label: {
                                    Text(item.due.map { DueText.short($0, hasTime: item.hasTime) } ?? "Add date")
                                        .font(.subheadline.weight(.semibold)).contentTransition(.numericText())
                                        .padding(.horizontal, 12).frame(minHeight: 40)
                                        .background(Color.accent.opacity(0.14), in: Capsule())
                                }
                            }
                            .padding(14)
                            .background(Color.card, in: RoundedRectangle(cornerRadius: 20))
                            .modifier(Staggered(index: index))
                        }
                    }
                }
                if items.count > 1 {
                    Menu {
                        ForEach(DuePreset.all) { p in Button(p.name) { store.setDue(all: items.map(\.id), p.date) } }
                        Button("No date") { store.setDue(all: items.map(\.id), nil) }
                    } label: {
                        Label("Same day for all", systemImage: "calendar").fontWeight(.semibold).frame(maxWidth: .infinity, minHeight: 44)
                    }
                }
                HStack(spacing: 10) {
                    Button("Delete all") { dismiss(); withAnimation { store.removeCapture(capture) } }.buttonStyle(WideButton())
                    Button("Looks good") { dismiss() }.buttonStyle(WideButton(main: true))
                }
                if items.contains(where: { $0.said != nil && $0.text != Tidy.sentence($0.said!) }) {
                    Button("Keep my exact words instead") { withAnimation { store.useOwnWords(capture) } }
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
            }
        }
        .animation(.smooth, value: items)
        .padding(20)
        .padding(.top, 12)
        .presentationBackground(Color.paper)
        .presentationDetents(items.count > 2 ? [.large] : [.medium, .large])
        .presentationDragIndicator(.visible)
        .sensoryFeedback(.success, trigger: waiting) { $0 && !$1 }
        .onChange(of: items.isEmpty) { _, empty in if empty { dismiss() } }
    }
}

/// Asked only when a note could be read two ways.
struct QuestionCard: View {
    let question: Question
    @Environment(Store.self) private var store

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(question.text).font(.headline)
            HStack(spacing: 8) {
                ForEach(Array(question.choices.enumerated()), id: \.offset) { n, choice in
                    Button(choice.label) { withAnimation { store.answer(question.id, choice: n) } }
                        .buttonStyle(.plain)
                        .fontWeight(.semibold).lineLimit(1).minimumScaleFactor(0.7)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(Color.onRecord.opacity(0.12), in: Capsule())
                }
            }
        }
        .foregroundStyle(Color.onRecord)
        .padding(16)
        .background(Color(light: 0xFFB8A3, dark: 0xFFB8A3), in: RoundedRectangle(cornerRadius: 20))
    }
}

struct Tilt: ViewModifier {
    var degrees: Double
    func body(content: Content) -> some View { content.rotationEffect(.degrees(degrees), anchor: .bottom) }
}

/// Picks something that fits the time you have.
struct WhatNowView: View {
    @Environment(Store.self) private var store
    @Environment(\.dismiss) private var dismiss
    @State private var minutes: Int? = 30
    @State private var position = 0

    private var choices: [Item] { store.box.choices(minutes: minutes, now: .now, calendar: .current) }

    var body: some View {
        let choices = choices
        VStack(alignment: .leading, spacing: 18) {
            Text("How long have you got?").font(.display(.title))
            Picker("Time", selection: $minutes) {
                Text("5 min").tag(Int?.some(5))
                Text("15 min").tag(Int?.some(15))
                Text("30 min").tag(Int?.some(30))
                Text("1 hr").tag(Int?.some(60))
                Text("Any").tag(Int?.none)
            }
            .pickerStyle(.segmented)
            if choices.isEmpty {
                ContentUnavailableView("Nothing that short", systemImage: "clock", description: Text("Try a bit more time."))
            } else {
                let item = choices[position % choices.count]
                VStack(alignment: .leading, spacing: 12) {
                    Image(systemName: (item.kind ?? .idea).icon).font(.largeTitle).foregroundStyle(Color.onRecord)
                    Spacer()
                    Text(item.text).font(.display(.largeTitle)).minimumScaleFactor(0.6)
                    Text([item.due.map { "Due: \(DueText.short($0, hasTime: item.hasTime))" }, item.minutes.map { "About \(Effort.label($0))" },
                          item.stepList.first { !$0.done }.map { "Start with: \($0.text)" }].compactMap { $0 }.joined(separator: "\n"))
                        .font(.headline)
                }
                .foregroundStyle(Color.onRecord)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                .padding(24)
                .background((item.kind ?? .idea).pastel, in: RoundedRectangle(cornerRadius: 32))
                .id(position)
                .transition(.asymmetric(insertion: .scale(scale: 0.86).combined(with: .opacity),
                                        removal: .offset(x: -420).combined(with: .modifier(active: Tilt(degrees: -14), identity: Tilt(degrees: 0)))))
                .zIndex(Double(-position))
                HStack(spacing: 10) {
                    Button("Another") { withAnimation(.spring(duration: 0.5, bounce: 0.25)) { position += 1 } }.buttonStyle(WideButton()).disabled(choices.count < 2)
                    Button("I'll do it") { store.setToday(item.id, true); dismiss() }.buttonStyle(WideButton(main: true))
                }
            }
        }
        .padding(20)
        .padding(.top, 12)
        .presentationBackground(Color.paper)
        .presentationDragIndicator(.visible)
        .onChange(of: minutes) { position = 0 }
        .sensoryFeedback(.selection, trigger: position)
    }
}
