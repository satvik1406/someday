import Foundation

/// The short list the app writes for its widgets to read.
struct UpNext: Codable {
    struct Entry: Codable, Identifiable, Hashable {
        var id: UUID
        var title: String
        var icon: String
        var due: Date?
        var hasTime: Bool
        /// The colour of its kind.
        var tint: UInt32?
    }
    var entries: [Entry] = []
    var total = 0

    /// Storage the app and its widgets share. Set from APP_ID in Config/App.xcconfig.
    static let group = Bundle.main.object(forInfoDictionaryKey: "AppGroup") as? String ?? ""
    private static var file: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)?.appending(path: "upnext.json")
    }
    static func load() -> UpNext {
        guard let file, let data = try? Data(contentsOf: file) else { return UpNext() }
        return (try? JSONDecoder().decode(UpNext.self, from: data)) ?? UpNext()
    }
    func save() {
        guard let file = Self.file else { return }
        try? JSONEncoder().encode(self).write(to: file, options: .atomic)
    }
}
