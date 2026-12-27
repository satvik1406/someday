import AppIntents
import SwiftUI
import WidgetKit

struct UpNextEntry: TimelineEntry {
    var date: Date
    var list: UpNext
}

struct UpNextProvider: TimelineProvider {
    func placeholder(in context: Context) -> UpNextEntry {
        UpNextEntry(date: .now, list: UpNext(entries: [
            .init(id: UUID(), title: "Call the dentist", icon: "phone.fill", due: .now, hasTime: false, tint: 0x8AD4EC),
            .init(id: UUID(), title: "Learn to make fresh pasta", icon: "graduationcap.fill", due: nil, hasTime: false, tint: 0xCDB0FF)
        ], total: 2))
    }
    func getSnapshot(in context: Context, completion: @escaping (UpNextEntry) -> Void) {
        completion(context.isPreview ? placeholder(in: context) : UpNextEntry(date: .now, list: .load()))
    }
    func getTimeline(in context: Context, completion: @escaping (Timeline<UpNextEntry>) -> Void) {
        let list = UpNext.load()
        // A second entry at midnight, so "Tomorrow" turns into "Today".
        let midnight = Calendar.current.startOfDay(for: Date.now.addingTimeInterval(86_400))
        completion(Timeline(entries: [UpNextEntry(date: .now, list: list), UpNextEntry(date: midnight, list: list)], policy: .atEnd))
    }
}

struct UpNextWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "app.somedaybox.upnext", provider: UpNextProvider()) { UpNextView(entry: $0) }
            .configurationDisplayName("Up next")
            .description("Your next few things. Tick them off right here.")
            .supportedFamilies([.systemSmall, .systemMedium, .systemLarge, .accessoryRectangular, .accessoryInline])
    }
}

struct UpNextView: View {
    let entry: UpNextEntry
    @Environment(\.widgetFamily) private var family

    private var first: UpNext.Entry? { entry.list.entries.first }

    var body: some View {
        Group {
            switch family {
            case .accessoryInline: Text(first?.title ?? "Nothing planned")
            case .accessoryRectangular: lockScreen
            default: UpNextCard(list: entry.list, now: entry.date, compact: family == .systemSmall, rows: family == .systemLarge ? 7 : 3)
            }
        }
        .containerBackground(for: .widget) { UpNextCard.background }
    }

    private func due(_ e: UpNext.Entry) -> String? {
        e.due.map { DueText.short($0, hasTime: e.hasTime, now: entry.date) }
    }

    private var lockScreen: some View {
        VStack(alignment: .leading, spacing: 1) {
            if let first {
                Text(first.title).font(.headline).lineLimit(2)
                Text(due(first) ?? "Whenever you like").font(.caption)
            } else {
                Text("Nothing planned").font(.headline)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
