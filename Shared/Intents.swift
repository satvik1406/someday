import AppIntents
import Foundation

/// The widget needs to know these intents exist, but only the app can run them.
/// The app fills these in when it launches, including in the background.
@MainActor
final class IntentBridge {
    static let shared = IntentBridge()
    var toggle: (() async -> Void)?
    var openAndRecord: (() async -> Void)?
    var finish: (() async -> Void)?
    var cancel: (() async -> Void)?
    var answer: ((UUID, Int) async -> Void)?
    var finishItem: ((UUID) async -> Void)?
}

/// Records without opening the app. Pressing it again finishes.
struct RecordThoughtIntent: AudioRecordingIntent, LiveActivityIntent {
    static let title: LocalizedStringResource = "Record a thought"
    static let description = IntentDescription("Listens and drops what you say in your box.")

    func perform() async throws -> some IntentResult {
        await IntentBridge.shared.toggle?()
        return .result()
    }
}

/// The dependable fallback: opens the app, already recording.
struct OpenAndRecordIntent: AppIntent {
    static let title: LocalizedStringResource = "Open and record"
    static let openAppWhenRun = true

    func perform() async throws -> some IntentResult {
        await IntentBridge.shared.openAndRecord?()
        return .result()
    }
}

struct FinishRecordingIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Finish recording"
    static let isDiscoverable = false

    func perform() async throws -> some IntentResult {
        await IntentBridge.shared.finish?()
        return .result()
    }
}

struct CancelRecordingIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Cancel recording"
    static let isDiscoverable = false

    func perform() async throws -> some IntentResult {
        await IntentBridge.shared.cancel?()
        return .result()
    }
}

/// The tick on a widget. A Live Activity intent runs inside the app, so only
/// the app ever writes to the list.
struct FinishItemIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Finish"
    static let isDiscoverable = false

    @Parameter(title: "Item") var itemID: String

    init() {}
    init(itemID: UUID) { self.itemID = itemID.uuidString }

    func perform() async throws -> some IntentResult {
        if let id = UUID(uuidString: itemID) { await IntentBridge.shared.finishItem?(id) }
        return .result()
    }
}

/// Answers the question on the lock screen card.
struct AnswerIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Answer"
    static let isDiscoverable = false

    @Parameter(title: "Recording") var capture: String
    @Parameter(title: "Choice") var choice: Int

    init() {}
    init(capture: UUID, choice: Int) { self.capture = capture.uuidString; self.choice = choice }

    func perform() async throws -> some IntentResult {
        if let id = UUID(uuidString: capture) { await IntentBridge.shared.answer?(id, choice) }
        return .result()
    }
}
