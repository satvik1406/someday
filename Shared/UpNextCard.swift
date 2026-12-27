import AppIntents
import SwiftUI
import WidgetKit

/// The Up next widget on the home screen.
struct UpNextCard: View {
    static let background = LinearGradient(colors: [Color(hex: 0x43183C), Color(hex: 0x24102F)], startPoint: .topLeading, endPoint: .bottomTrailing)
    let list: UpNext
    let now: Date
    let compact: Bool
    let rows: Int
    @Environment(\.widgetRenderingMode) private var mode

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .bottom) {
                Text("Up next").font(.display(.headline))
                Spacer()
                // Tap the box to drop something in it.
                Button(intent: OpenAndRecordIntent()) {
                    if mode == .fullColor {
                        ThoughtBox(stage: list.entries.isEmpty ? .caught : .shut).small(compact ? 30 : 34)
                    } else {
                        Image(systemName: "mic.fill").font(.title3).frame(width: 34, height: 34)
                    }
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Record a thought")
            }
            if list.entries.isEmpty {
                Text("All clear. Tap the box to add something.").font(.subheadline).foregroundStyle(.white.opacity(0.75))
            }
            ForEach(list.entries.prefix(compact ? 2 : rows)) { e in
                HStack(spacing: 9) {
                    Toggle(isOn: false, intent: FinishItemIntent(itemID: e.id)) { EmptyView() }
                        .toggleStyle(Tick(icon: e.icon, color: Color(hex: e.tint ?? 0xE9B8FF))) // fills in at once, before the list updates
                        .accessibilityLabel("Finish \(e.title)")
                    if compact {
                        Text(e.title).font(.footnote.weight(.semibold)).lineLimit(2)
                    } else {
                        Text(e.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                        Spacer(minLength: 4)
                        if let due = e.due {
                            Text(DueText.short(due, hasTime: e.hasTime, now: now))
                                .font(.caption.weight(.medium)).foregroundStyle(.white.opacity(0.75)).lineLimit(1).layoutPriority(1)
                        }
                    }
                }
                .id(e.id)
                .transition(.push(from: .bottom))
            }
            Spacer(minLength: 0)
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct Tick: ToggleStyle {
    var icon: String
    var color: Color
    func makeBody(configuration: Configuration) -> some View {
        Image(systemName: configuration.isOn ? "checkmark" : icon)
            .font(.system(size: 11, weight: .bold))
            .contentTransition(.symbolEffect(.replace))
            .foregroundStyle(configuration.isOn ? Color(hex: 0x2A0F26) : color)
            .frame(width: 25, height: 25)
            .background(color.opacity(configuration.isOn ? 1 : 0.2), in: RoundedRectangle(cornerRadius: 8))
    }
}
