import ActivityKit
import Foundation

/// What the lock screen shows while recording. iOS stops a background
/// recording unless one of these is on screen.
struct RecordingAttributes: ActivityAttributes {
    enum Phase: String, Codable, Hashable { case listening, saving, saved, failed }

    struct ContentState: Codable, Hashable {
        var phase: Phase
        var text: String
        var itemID: UUID?
        /// Set when the note could be read two ways.
        var question: String?
        var choices: [String]?
        /// Recent loudness, 0 to 10, for the moving bars.
        var bars: [Int]?
        /// What was ticked off, moved or removed.
        var line: String?
        var ticked: Int?
    }

    var startedAt: Date
}
