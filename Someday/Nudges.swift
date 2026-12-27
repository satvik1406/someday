import Foundation
import UserNotifications

/// Deadline reminders and gentle nudges, with buttons that work from the lock screen.
@MainActor
final class Nudges: NSObject, UNUserNotificationCenterDelegate {
    private let center = UNUserNotificationCenter.current()
    private let store: Store
    private var job: Task<Void, Never>?
    var onRecordRequested: (() -> Void)?
    var onOpenItem: ((UUID) -> Void)?

    init(store: Store) {
        self.store = store
        super.init()
        center.delegate = self
        center.setNotificationCategories([
            UNNotificationCategory(identifier: "nudge", actions: [
                UNNotificationAction(identifier: "today", title: "Do today"),
                UNNotificationAction(identifier: "later", title: "Not now"),
                UNNotificationAction(identifier: "drop", title: "Let it go", options: .destructive)
            ], intentIdentifiers: []),
            UNNotificationCategory(identifier: "deadline", actions: [
                UNNotificationAction(identifier: "done", title: "Done"),
                UNNotificationAction(identifier: "hour", title: "Remind me in an hour"),
                UNNotificationAction(identifier: "tomorrow", title: "Move to tomorrow")
            ], intentIdentifiers: [])
        ])
        store.onChange = { [weak self] in self?.schedule($0) }
    }

    func askPermission() async -> Bool {
        (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
    }

    private func schedule(_ box: Box) {
        let previous = job
        previous?.cancel()
        job = Task {
            await previous?.value
            guard !Task.isCancelled else { return }
            let old = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix("nudge-") || $0.hasPrefix("due-") || $0.hasPrefix("evening-") }
            center.removePendingNotificationRequests(withIdentifiers: old)
            for (n, nudge) in box.plan.enumerated() {
                guard !Task.isCancelled else { return }
                if let item = box.items.first(where: { $0.id == nudge.itemID }) {
                    await add("nudge-\(n)", content(item, "No rush. Feel like it today?", "nudge"), at: nudge.date)
                }
            }
            for (n, r) in box.reminders(now: .now, calendar: .current).enumerated() {
                guard !Task.isCancelled else { return }
                guard let item = box.items.first(where: { $0.id == r.itemID }) else { continue }
                let body = switch r.moment {
                case .dayBefore: "Due tomorrow"
                case .thatDay: "Due today"
                case .hourBefore: "In an hour"
                case .now: "Now"
                }
                await add("due-\(n)", content(item, body, "deadline"), at: r.date)
            }
            for (n, c) in box.checkIns(now: .now, calendar: .current).enumerated() {
                guard !Task.isCancelled else { return }
                await add("evening-\(n)", Self.evening(c.items), at: c.date)
            }
        }
    }

    /// Tapping it starts listening, so "I did the first two, move the gym to Friday" is all it takes.
    static func evening(_ items: [Item]) -> UNNotificationContent {
        let content = UNMutableNotificationContent()
        content.title = items.count == 1 ? "1 thing left today. How did it go?" : "\(items.count) things left today. How did it go?"
        content.body = items.prefix(3).map(\.text).joined(separator: ", ") + (items.count > 3 ? " and \(items.count - 3) more" : "") + ". Tap and say what you did."
        content.userInfo = ["record": true]
        content.sound = .default
        return content
    }

    private func add(_ id: String, _ content: UNNotificationContent, at date: Date) async {
        let parts = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: date)
        try? await center.add(UNNotificationRequest(identifier: id, content: content,
                                                    trigger: UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)))
    }

    /// Sends a real nudge in five seconds. Returns false if there's nothing to nudge about.
    func sendTest() async -> Bool {
        guard let item = store.someday.last ?? store.comingUp.first ?? store.today.first else { return false }
        return (try? await center.add(UNNotificationRequest(
            identifier: "test", content: content(item, "No rush. Feel like it today?", "nudge"),
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)))) != nil
    }

    func recordingCouldNotStart() async {
        let content = UNMutableNotificationContent()
        content.title = "Couldn't start listening"
        content.body = "Tap to open Someday and record."
        content.userInfo = ["record": true]
        content.sound = .default
        try? await center.add(UNNotificationRequest(identifier: "record-failed", content: content, trigger: nil))
    }

    private func content(_ item: Item, _ body: String, _ category: String) -> UNNotificationContent {
        let content = UNMutableNotificationContent()
        content.title = item.text
        content.body = body
        content.categoryIdentifier = category
        content.userInfo = ["item": item.id.uuidString]
        content.sound = .default
        return content
    }

    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter,
                                            willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .sound]
    }

    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter,
                                            didReceive response: UNNotificationResponse) async {
        let info = response.notification.request.content.userInfo
        let id = (info["item"] as? String).flatMap(UUID.init)
        let wantsRecording = info["record"] != nil
        let action = response.actionIdentifier
        await handle(action: action, item: id, wantsRecording: wantsRecording)
    }

    private func handle(action: String, item: UUID?, wantsRecording: Bool) async {
        if wantsRecording { onRecordRequested?(); return }
        guard let item else { return }
        switch action {
        case "today": store.setToday(item, true)
        case "drop": store.remove(item)
        case "done": store.finish(item)
        case "hour":
            if let i = store.item(item) {
                let content = content(i, "You asked me to remind you", "deadline")
                try? await center.add(UNNotificationRequest(identifier: "again-\(item)", content: content,
                                                            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 3600, repeats: false)))
            }
        case "tomorrow":
            if let i = store.item(item) { store.setDue(item, DueChoice.moved(i.due, days: 1), hasTime: i.hasTime) }
        case UNNotificationDefaultActionIdentifier: onOpenItem?(item)
        default: break
        }
        await job?.value
    }
}

enum DueChoice {
    /// The same time of day, a number of days from today.
    static func moved(_ due: Date?, days: Int, calendar: Calendar = .current) -> Date {
        let day = calendar.date(byAdding: .day, value: days, to: calendar.startOfDay(for: .now))!
        guard let due else { return day }
        let t = calendar.dateComponents([.hour, .minute], from: due)
        return calendar.date(bySettingHour: t.hour ?? 0, minute: t.minute ?? 0, second: 0, of: day) ?? day
    }
}
