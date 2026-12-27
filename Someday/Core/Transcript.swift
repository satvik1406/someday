import Foundation

/// Joins speech results into one text. After a pause, on-device recognition can
/// start again from nothing, which would otherwise lose the words before it.
struct Transcript {
    private(set) var committed = ""
    private(set) var current = ""

    var text: String {
        [committed, current].filter { !$0.isEmpty }.joined(separator: " ")
    }

    mutating func receive(_ new: String) {
        guard !new.isEmpty else { return }
        if !committed.isEmpty, new.lowercased().hasPrefix(committed.lowercased()) {
            committed = ""
        } else if restarted(new) {
            commit()
        }
        current = new
    }

    mutating func commit() {
        committed = text
        current = ""
    }

    private func restarted(_ new: String) -> Bool {
        func words(_ s: String) -> [String] { s.lowercased().split(separator: " ").map(String.init) }
        let old = words(current), fresh = words(new)
        return old.count >= 2 && fresh.count * 2 <= old.count && old.first != fresh.first
    }
}
