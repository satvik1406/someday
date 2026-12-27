import Foundation

enum DueText {
    /// "Today", "Tomorrow, 5 PM", "Fri", "Mar 3".
    static func short(_ due: Date, hasTime: Bool, now: Date = .now, calendar: Calendar = .current) -> String {
        let gap = calendar.dateComponents([.day], from: calendar.startOfDay(for: now), to: calendar.startOfDay(for: due)).day ?? 0
        let day: String
        switch gap {
        case 0: day = "Today"
        case 1: day = "Tomorrow"
        case -1: day = "Yesterday"
        case 2...6: day = due.formatted(.dateTime.weekday(.wide))
        default: day = due.formatted(.dateTime.month(.abbreviated).day())
        }
        guard hasTime else { return day }
        let onHour = calendar.component(.minute, from: due) == 0
        let time = due.formatted(onHour ? .dateTime.hour() : .dateTime.hour().minute())
        return "\(day), \(time)"
    }
}
