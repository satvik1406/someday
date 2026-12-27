import AppIntents
import SwiftUI

/// The lock screen card. The box stays put while the words beside it change.
struct RecordingCard: View {
    static let background = Color(hex: 0x2A0F26)
    let state: RecordingAttributes.ContentState

    private var stage: ThoughtBox.Stage { state.stage }

    var body: some View {
        HStack(spacing: 14) {
            ThoughtBox(stage: stage, notes: state.notes, bars: state.bars ?? [])
                // Settles in the middle once the flaps are down.
                .offset(y: stage == .listening || stage == .asking || stage == .cheering ? 0 : -24)
                .animation(.spring(duration: 0.5, bounce: 0.35).delay(stage == .caught ? 0.55 : 0), value: stage)
            Group {
                switch state.phase {
                case .listening: listening
                case .saving: line("Got it")
                case .failed: line(state.text)
                case .saved:
                    if let question = state.question, let id = state.itemID { ask(question, id) } else { line(state.line ?? "All set") }
                }
            }
            .transition(.blurReplace)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .animation(.smooth(duration: 0.45), value: stage)
        .foregroundStyle(.white)
    }

    private func line(_ text: String) -> some View { Text(text).font(.display(text.count > 24 ? .headline : .title2)).lineLimit(4).minimumScaleFactor(0.85) }

    private var listening: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(state.text.isEmpty ? "What's on your mind?" : state.latest)
                .font(.display(.headline)).lineLimit(2, reservesSpace: true)
                .contentTransition(.interpolate)
            HStack(spacing: 8) {
                Button(intent: CancelRecordingIntent()) { Image(systemName: "xmark").frame(width: 54, height: 54) }
                    .buttonStyle(CardButton(filled: false)).accessibilityLabel("Cancel")
                Button(intent: FinishRecordingIntent()) {
                    Text("Done").font(.headline).frame(maxWidth: .infinity, minHeight: 54)
                }
                .buttonStyle(CardButton(filled: true))
            }
        }
    }

    private func ask(_ question: String, _ id: UUID) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(question).font(.display(.headline)).lineLimit(2).minimumScaleFactor(0.8)
            HStack(spacing: 8) {
                ForEach(Array((state.choices ?? []).prefix(3).enumerated()), id: \.offset) { n, label in
                    Button(intent: AnswerIntent(capture: id, choice: n)) {
                        Text(label).padding(.horizontal, 6).frame(maxWidth: .infinity, minHeight: 54)
                    }
                    .buttonStyle(CardButton(filled: n == 0))
                }
            }
            .lineLimit(2).minimumScaleFactor(0.7)
        }
    }
}

extension RecordingAttributes.ContentState {
    var stage: ThoughtBox.Stage {
        switch phase {
        case .listening: bars == nil ? .shut : .listening // opens on the first sound
        case .saving: .caught
        case .saved: question != nil ? .asking : (ticked ?? 0) > 0 ? .cheering : .caught
        case .failed: .missed
        }
    }
    /// The last few whole words, about two lines.
    var latest: String {
        var out = ""
        for word in text.split(separator: " ").reversed() {
            if out.count + word.count > 40 { return "…" + out }
            out = out.isEmpty ? String(word) : word + " " + out
        }
        return out
    }
    /// Another note pops up every few words.
    var notes: Int { min(5, 1 + text.split(separator: " ").count / 3) }
}

private struct CardButton: ButtonStyle {
    let filled: Bool
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.subheadline.weight(.bold))
            .foregroundStyle(filled ? RecordingCard.background : .white)
            .background(filled ? Color(hex: 0xE9B8FF) : .white.opacity(0.14), in: Capsule())
            .contentShape(Capsule())
    }
}
