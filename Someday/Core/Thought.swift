import Foundation

enum Kind: String, Codable, CaseIterable, Identifiable {
    case call, buy, errand, home, make, learn, goOut, watch, health, admin, idea
    var id: String { rawValue }
    var label: String {
        switch self {
        case .call: "Call"
        case .buy: "Buy"
        case .errand: "Errand"
        case .home: "Home"
        case .make: "Make"
        case .learn: "Learn"
        case .goOut: "Go out"
        case .watch: "Read & watch"
        case .health: "Health"
        case .admin: "Admin"
        case .idea: "Idea"
        }
    }
    var icon: String {
        switch self {
        case .call: "phone.fill"
        case .buy: "cart.fill"
        case .errand: "shippingbox.fill"
        case .home: "hammer.fill"
        case .make: "paintbrush.fill"
        case .learn: "graduationcap.fill"
        case .goOut: "map.fill"
        case .watch: "book.fill"
        case .health: "heart.fill"
        case .admin: "doc.text.fill"
        case .idea: "lightbulb.fill"
        }
    }
}

/// One clean task pulled out of something the user said.
struct Thought: Equatable {
    var title: String
    var notes = ""
    var kind = Kind.idea
    var minutes: Int?
    var when: When?
    /// The words the date came from, such as "by Friday".
    var whenWords = ""
}

/// One quick thing to ask when a note could be read two ways.
struct Question: Codable, Hashable, Identifiable {
    struct Choice: Codable, Hashable {
        var label: String
        var date: Date?
        /// Set when the question is about something already on the list.
        var itemID: UUID?
    }
    enum Act: String, Codable { case done, move, drop }
    /// The recording it is about, unless `capture` is set.
    var id: UUID
    var text: String
    var itemIDs: [UUID]
    var choices: [Choice]
    // Only for questions about something already on the list.
    var act: Act?
    var capture: UUID?
    /// What was said, kept if the answer is "none of these".
    var words: String?
    var move: Move?
}

enum Tidy {
    static let efforts = [5, 15, 30, 60, 120, 240]

    /// Checks one task from the language model against what was really said.
    /// A date it made up is dropped, because nobody asked for that deadline.
    static func thought(title: String, notes: String, when: String, kind: Kind, minutes: Int,
                        said: String, onlyOne: Bool, parser: WhenParser) -> Thought? {
        let clean = sentence(withoutDate(without(when, title), parser: parser)
            .replacingOccurrences(of: "^(remind me|remember|don't forget) to (?=\\w)", with: "", options: [.regularExpression, .caseInsensitive]))
        guard !clean.isEmpty, wasSaid(clean, in: said, enough: 0.5) else { return nil }
        var found: When?
        var words = when
        if wasSaid(when, in: said), numbers(when).isSubset(of: numbers(said)) { found = parser.parse(when) }
        if found == nil, onlyOne { found = parser.parse(said); words = said }
        let extra = sentence(notes)
        let useful = !extra.isEmpty && wasSaid(extra, in: said) && !wasSaid(extra, in: clean) && !wasSaid(extra, in: when)
            && extra.split(separator: " ").count > 1 && !(onlyOne && said.count < extra.count + 12)
        return Thought(title: clean, notes: useful ? extra : "", kind: kind,
                       minutes: efforts.min { abs($0 - minutes) < abs($1 - minutes) }, when: found,
                       whenWords: found == nil ? "" : words)
    }

    /// Drops repeats, and falls back to the person's own words if nothing is left.
    static func checked(_ thoughts: [Thought], said: String, parser: WhenParser) -> [Thought] {
        var seen = Set<String>()
        let unique = thoughts.filter { seen.insert($0.title.lowercased()).inserted }
        return unique.isEmpty ? [plain(said, parser: parser)] : mergeShopping(shareDay(unique, said: said, parser: parser))
    }

    /// "Tomorrow I'll go to the gym, then do some returns": the day covers the whole
    /// plan. It carries forward until another date, and skips "someday" things.
    /// A deadline ("by Friday"), a repeat or an appointment belongs to one task only.
    static func shareDay(_ thoughts: [Thought], said: String, parser: WhenParser) -> [Thought] {
        let calendar = parser.calendar
        let text = said.lowercased()
        let parts = clauses(text)
        let places = thoughts.map { place(of: $0.title, in: parts) }
        let inOrder = has("\\b(then|after that|afterwards|after which|later on)\\b", text)
        var thoughts = thoughts
        for i in thoughts.indices {
            guard let mine = places[i] else { continue }
            if thoughts[i].when != nil {
                // The model borrowed a date said later on, though an earlier one covers this task.
                let said = parts.indices.filter { parts[$0].contains(thoughts[i].whenWords.lowercased()) }
                if let first = said.first, first > mine, parts[..<mine].contains(where: { parser.parse($0) != nil }) || (mine > 0 && parser.parse(parts[mine]) != nil) {
                    thoughts[i].when = nil
                    thoughts[i].whenWords = ""
                }
            }
            // The model missed a date said in the same breath as the task.
            if thoughts[i].when == nil, !has(openEnded, parts[mine]), let when = parser.parse(parts[mine]) {
                thoughts[i].when = when
                thoughts[i].whenWords = parts[mine]
            }
        }
        var result = thoughts
        for i in thoughts.indices where thoughts[i].when == nil {
            guard let mine = places[i], !has(openEnded, parts[mine]) else { continue }
            let before = thoughts.indices.filter { thoughts[$0].when != nil && (places[$0] ?? .max) <= mine }
            guard let source = before.max(by: { (places[$0]!, $0) < (places[$1]!, $1) }), let when = thoughts[source].when,
                  when.repeats == nil, !when.hasTime || inOrder || !has("\\d|noon", thoughts[source].whenWords),
                  !isDeadline(thoughts[source].whenWords, in: text) else { continue }
            result[i].when = When(date: calendar.startOfDay(for: when.date))
        }
        return result
    }

    private static let openEnded = "\\b(some ?day|one day|at some point|some ?time|eventually|no rush|whenever|in the future)\\b"

    /// At most one question for each note, and only when the answer isn't clear.
    static func question(_ thoughts: [Thought], said: String, parser: WhenParser)
        -> (tasks: [Int], text: String, choices: [Question.Choice])? {
        let text = said.lowercased()
        let parts = clauses(text)
        let places = thoughts.map { place(of: $0.title, in: parts) }
        let open = thoughts.indices.filter { i in thoughts[i].when == nil && !(places[i].map { has(openEnded, parts[$0]) } ?? false) }
        func name(_ tasks: [Int]) -> String {
            "\u{201C}\(thoughts[tasks[0]].title)\u{201D}" + (tasks.count > 1 ? " and \(tasks.count - 1) more" : "")
        }
        let vague = open.filter { i in places[i].map { has("\\b(soon|asap|urgent(ly)?|later|next few days|shortly)\\b", parts[$0]) } ?? false }
        if !vague.isEmpty {
            let choices = [("Today", "today"), ("Tomorrow", "tomorrow"), ("Next week", "next week")]
                .map { Question.Choice(label: $0, date: parser.parse($1)?.date) }
            return (vague, "When is \(name(vague))?", choices)
        }
        guard !open.isEmpty else { return nil }
        // Something in the note has a day. Is it for the rest too?
        let dated = thoughts.indices.filter { i in
            thoughts[i].when.map { $0.repeats == nil } ?? false && !isDeadline(thoughts[i].whenWords, in: text)
        }
        guard let source = dated.last(where: { $0 < open[0] }) ?? dated.first, let when = thoughts[source].when else { return nil }
        let day = parser.calendar.startOfDay(for: when.date)
        let label = DueText.short(day, hasTime: false, now: parser.now, calendar: parser.calendar)
        let shown = ["Today", "Tomorrow", "Yesterday"].contains(label) ? label.lowercased() : label
        return (open, "\(open.count > 1 ? "Are" : "Is") \(name(open)) for \(shown) too?",
                [.init(label: "Yes, \(shown)", date: day), .init(label: "No date", date: nil)])
    }

    /// A quick check before sorting: could this note need a question?
    static func mightAsk(_ said: String, parser: WhenParser) -> Bool {
        let text = said.lowercased()
        return has("\\b(soon|asap|urgent(ly)?|later|next few days|shortly)\\b", text)
            || (clauses(text).count > 1 && parser.parse(text) != nil)
    }

    private static func isDeadline(_ words: String, in text: String) -> Bool {
        let limit = "\\b(by|before|until|due|deadline|no later than|within|in (the )?next)\\b"
        if has(limit, words.lowercased()) { return true }
        // "by Wednesday no wait Tuesday" is still a deadline.
        guard let r = text.range(of: words.lowercased()) else { return false }
        return has(limit, String(text[..<r.lowerBound].suffix(28)))
    }

    private static func clauses(_ text: String) -> [String] {
        text.replacingOccurrences(of: "[.,;!?]+|\\b(and|then|also|oh|plus)\\b", with: "|", options: .regularExpression)
            .split(separator: "|").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    }

    /// Which part of the note a task came from.
    private static func place(of title: String, in parts: [String]) -> Int? {
        let wanted = meaning(title)
        let scores = parts.map { part in let heard = meaning(part); return wanted.filter { w in heard.contains { alike($0, w) } }.count }
        guard let best = scores.max(), best > 0 else { return nil }
        return scores.firstIndex(of: best)
    }

    private static func has(_ pattern: String, _ s: String) -> Bool { s.range(of: pattern, options: .regularExpression) != nil }

    /// "Buy dog food" and "Buy paper towels" are one trip.
    private static func mergeShopping(_ thoughts: [Thought]) -> [Thought] {
        var result: [Thought] = []
        for t in thoughts {
            if t.kind == .buy, t.title.hasPrefix("Buy "),
               let i = result.firstIndex(where: { $0.kind == .buy && $0.title.hasPrefix("Buy ") && $0.when == t.when }) {
                let things = result[i].title.dropFirst(4).replacingOccurrences(of: " and ", with: ", ")
                result[i].title = "Buy \(things) and \(t.title.dropFirst(4))"
                result[i].minutes = max(result[i].minutes ?? 0, t.minutes ?? 0)
                if result[i].notes == t.notes { result[i].notes = "" }
            } else {
                result.append(t)
            }
        }
        return result
    }

    /// Cuts a date off the end of a title: "Take out the trash every Monday".
    static func withoutDate(_ title: String, parser: WhenParser) -> String {
        let words = title.split(separator: " ")
        let starts: Set = ["by", "on", "before", "this", "next", "every", "tomorrow", "today", "tonight", "at"]
        for i in words.indices where i >= 2 && words.count - i <= 5 && starts.contains(words[i].lowercased()) {
            let rest = words[..<i].joined(separator: " ")
            if parser.parse(words[i...].joined(separator: " ")) != nil, parser.parse(rest) == nil { return rest }
        }
        return title
    }

    private static func numbers(_ s: String) -> Set<String> {
        Set(s.split { !$0.isNumber }.map(String.init))
    }

    /// Takes the date back out of a title, so it isn't shown twice.
    static func without(_ when: String, _ title: String) -> String {
        guard when.count > 3, let r = title.range(of: when, options: [.caseInsensitive, .backwards]),
              r.upperBound == title.endIndex, r.lowerBound > title.startIndex else { return title }
        let rest = title[..<r.lowerBound].trimmingCharacters(in: .whitespaces)
        let joiners = [" by", " on", " at", " before", " in", " for"]
        return joiners.first { rest.hasSuffix($0) }.map { String(rest.dropLast($0.count)) } ?? rest
    }

    /// Used when the language model isn't available.
    static func plain(_ said: String, parser: WhenParser) -> Thought {
        Thought(title: sentence(said), when: parser.parse(said))
    }

    static func sentence(_ s: String) -> String {
        let t = s.trimmingCharacters(in: CharacterSet.whitespacesAndNewlines.union(CharacterSet(charactersIn: ".,;")))
        return t.prefix(1).uppercased() + t.dropFirst()
    }

    private static func meaning(_ s: String) -> [String] {
        let filler: Set = ["a", "an", "the", "to", "by", "on", "at", "in", "of", "for", "and", "it", "my", "i", "need", "want", "some"]
        return s.lowercased().split { !$0.isLetter && !$0.isNumber }.map(String.init).filter { !filler.contains($0) }
    }

    private static func alike(_ a: String, _ b: String) -> Bool {
        a == b || (min(a.count, b.count) >= 4 && (a.hasPrefix(b) || b.hasPrefix(a)))
    }

    /// True if most of the meaningful words appear in what was said.
    static func wasSaid(_ phrase: String, in said: String, enough: Double = 0.6) -> Bool {
        let wanted = meaning(phrase)
        guard !wanted.isEmpty else { return false }
        let heard = meaning(said)
        return Double(wanted.filter { w in heard.contains { alike($0, w) } }.count) / Double(wanted.count) >= enough
    }
}
