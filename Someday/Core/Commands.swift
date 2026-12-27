import Foundation

/// A new day or time for a task that's already on the list.
struct Move: Codable, Hashable {
    var date: Date
    var hasTime: Bool
    /// "Move it to 6": the day stays the same.
    var timeOnly = false
    var repeats: Repeats?
}

/// Finds "I called the dentist", "move the gym to Friday" and "forget about the desk"
/// in a note, and matches them to the list. Plain rules rather than the language model:
/// they work at once on the lock screen, and a wrong guess here would cost a task.
/// Anything unclear becomes a question, and anything else is left for the sorter.
enum Commands {
    enum Act: Hashable {
        case done(UUID), move(UUID, Move), drop(UUID)
        /// Something finished that was never on the list.
        case log(String)
    }
    struct Reading: Equatable {
        var acts: [Act] = []
        var asks: [Question] = []
        /// What's left to sort as new tasks.
        var rest = ""
    }

    /// Nil when the note has no commands in it, so it's handled as before.
    static func read(_ said: String, items: [Item], parser: WhenParser) -> Reading? {
        let pieces = split(said)
        var heads = pieces.map { head($0.text, parser: parser) }
        // "I called the plumber but he didn't answer" isn't finished.
        for i in pieces.indices where i > 0 && heads[i] == nil {
            if case .done = heads[i - 1]?.kind, pieces[i].joiner == "but" || matches("\\b(didn't|did not|wasn't|couldn't|not yet|no answer|voicemail)\\b", pieces[i].text) {
                heads[i - 1] = nil
            }
        }
        var open = items.filter { $0.doneAt == nil }
        var out = Reading()
        var left: [(index: Int, text: String)] = []
        var i = 0
        while i < pieces.count {
            let start = i
            i += 1
            guard var command = heads[start] else { left.append((start, pieces[start].text)); continue }
            // "bought milk and eggs", "move the dentist and the gym to Friday"
            var objects = [command.object]
            while i < pieces.count, heads[i] == nil {
                if case .move(_, nil) = command.kind, let (object, move) = destination("x " + pieces[i].text, parser: parser) {
                    let name = String(object.dropFirst(2))
                    guard !name.isEmpty else { break }
                    objects.append(name)
                    command.kind = .move("move", move)
                    i += 1
                    break
                }
                guard continues(pieces[i].text) else { break }
                objects.append(pieces[i].text)
                i += 1
            }
            var found = resolve(command, objects, open: open, parser: parser)
            // "finished the report and need to send it": say what "it" is.
            if i < pieces.count, heads[i] == nil, matches("\\b(it|them)\\b", pieces[i].text), !command.object.isEmpty {
                let named = pieces[i].text.replacingOccurrences(of: "\\b(it|them)\\b", with: command.object, options: [.regularExpression, .caseInsensitive])
                left.append((i, named))
                i += 1
            }
            if found.left.count == objects.count, found.acts.isEmpty, found.asks.isEmpty {
                left.append((start, objects.count == 1 ? pieces[start].text : pieces[start..<start + objects.count].map(\.text).joined(separator: " and ")))
                continue
            }
            left += found.left.map { (start, $0) }
            let used = Set(found.acts.compactMap(\.target) + found.asks.flatMap { $0.choices.compactMap(\.itemID) })
            open.removeAll { used.contains($0.id) }
            out.acts += found.acts
            out.asks += found.asks
            found.left = []
        }
        guard !out.acts.isEmpty || !out.asks.isEmpty else { return nil }
        out.rest = left.sorted { $0.index < $1.index }.map(\.text).joined(separator: ", ")
        return out
    }

    // MARK: Reading one piece

    private struct Head: Equatable {
        enum Kind: Equatable {
            /// `strong`: surely finished, even if it isn't on the list.
            case done(verb: String?, strong: Bool)
            case move(String, Move?)
            case drop(sure: Bool)
        }
        var kind: Kind
        var object: String
        /// The words to keep if it turns out not to be on the list.
        var phrase: String
    }

    static func split(_ said: String) -> [(joiner: String, text: String)] {
        var text = said.replacingOccurrences(of: "\u{2019}", with: "'")
        text = text.replacingOccurrences(of: "\\b([ap])\\.m\\.?", with: "$1m", options: [.regularExpression, .caseInsensitive])
        text = text.replacingOccurrences(of: "\\b(um+|uh+|er|like,)\\b,?\\s*", with: "", options: [.regularExpression, .caseInsensitive])
        let regex = try! NSRegularExpression(pattern: "\\s*([.,;!?]+(?=\\s|$)|\\b(?:and|then|also|plus|but|oh|so(?= (?:i|we|i'll|i'm|remind|now|please|can|let's)\\b))\\b)\\s*", options: .caseInsensitive)
        let whole = text as NSString
        var pieces: [(String, String)] = [], from = 0, joiner = ""
        func add(_ end: Int) {
            let t = whole.substring(with: NSRange(location: from, length: end - from)).trimmingCharacters(in: .whitespacesAndNewlines)
            if !t.isEmpty, !matches("^((so|ok|okay|well|yeah|yes|right|alright|hey)\\s*)+$", t) { pieces.append((joiner, t)); joiner = "" }
        }
        for m in regex.matches(in: text, range: NSRange(location: 0, length: whole.length)) {
            add(m.range.location)
            let word = whole.substring(with: m.range(at: 1)).lowercased()
            if joiner != "but" { joiner = word }
            from = m.range.location + m.range.length
        }
        add(whole.length)
        return pieces
    }

    private static let opening = "^(?:(?:so|ok|okay|well|yeah|yes|hey|alright|actually|finally|today|yesterday|earlier|just now|last night|this (?:morning|afternoon|evening))\\s+)*"

    private static func head(_ piece: String, parser: WhenParser) -> Head? {
        let s = piece.replacingOccurrences(of: opening, with: "", options: [.regularExpression, .caseInsensitive])
        let polite = "^(?:please |can you |could you |let's |just |i (?:need|want|have) to )?"
        let list = "(?:my|the|that) (?:to-?do )?list"

        // Finished
        if let m = groups("^(?:please |can you )?(?:mark|check|tick|cross) (off )?(.+?)( off)?(?: (?:as )?(done|complete|completed|finished))?(?: (?:from |off |on )?\(list))?$", s),
           m[0] != nil || m[2] != nil || m[3] != nil, let object = m[1] {
            return Head(kind: .done(verb: nil, strong: false), object: object, phrase: object)
        }
        if let m = groups("^(?:i'm|i am|we're|we are|all)?\\s*(?:just |finally |already |all )*(?:done|through|finished) with (.+)$", s), let object = m[0] {
            return done(nil, true, object, "Finished " + object)
        }
        if let m = groups("^(.+?)(?: is| are|'s| has been| have been) (?:all |now |already |finally )*(?:done|finished|complete|completed|taken care of)$", s), let object = m[0],
           !matches("^(when|once|if|after|until|before|make|need|get|have|want|i|we|remind|see|check|what|who|so|that|this|it|everything)\\b", object),
           !verbs.contains(stem(object.lowercased().split(separator: " ").first.map(String.init) ?? "")) || matches("^\\w+ing\\b", object) {
            return done(nil, true, object, object + " is done")
        }
        if let m = groups("^(?:i|we) (?:just |already |finally )*got (.+) done$", s), let object = m[0] { return done(nil, true, object, "Finished " + object) }
        if let m = groups("^(?:(i|we)(?:'ve| have)?\\s+)?(?:(?:just|already|finally|also|now|actually)\\s+)*(took care of|dealt with|knocked out|wrapped up|picked up|dropped off|took out|\\w+)(?:\\s+(.+))?$", s), let word = m[1]?.lowercased() {
            let object = m[2] ?? ""
            if word == "did", matches("^(i|you|he|she|we|they|it)\\b", object) { return nil } // a question
            let phrase = word + (object.isEmpty ? "" : " " + object)
            if ["did", "finished", "completed", "handled", "took care of", "dealt with", "knocked out", "wrapped up"].contains(word) {
                return done(nil, word != "did", object, phrase)
            }
            if word == "got", matches("^(to|an? idea|a feeling|a call|a text|an email)\\b", object) { return nil }
            if let verb = base(ofPast: word, spokenBy: m[0] != nil) {
                return done(verb, strong.contains(word), object, phrase)
            }
        }

        // Taken off the list
        for pattern in ["\(polite)(?:forget(?: about)?|never ?mind(?: about)?|scratch) (.+)$",
                        "\(polite)(?:take|remove|delete|drop|scratch|cross) (.+?) (?:off|from)(?: of)? \(list)$",
                        "^(?:i|we) (?:don't|do not|no longer) (?:need|have|want) to (.+?)(?: any ?more)?$"] {
            if let object = groups(pattern, s)?[0], !matches("^(to|it|that|this)\\b", object) { return Head(kind: .drop(sure: true), object: object, phrase: s) }
        }
        if let object = groups("\(polite)(?:cancel|delete|remove) (.+)$", s)?[0] { return Head(kind: .drop(sure: false), object: object, phrase: s) }

        // Moved
        if let m = groups("\(polite)(move|push|reschedule|postpone|shift|delay|bump|change) (.+)$", s), let verb = m[0]?.lowercased(), let rest = m[1] {
            if let (object, move) = destination(rest, parser: parser) { return Head(kind: .move(verb, move), object: object, phrase: s) }
            return Head(kind: .move(verb, nil), object: rest, phrase: s)
        }
        return nil
    }

    private static func done(_ verb: String?, _ strong: Bool, _ object: String, _ phrase: String) -> Head? {
        guard !matches("\\b(half|part of|most of|some of|almost|nearly|not|never|\\w+n't)\\b", object),
              !matches("\\b(i|he|she|they|we|you)('d|'ll|'m| would| will| should| could| need| have| was)", object) else { return nil } // "I told Sam I'd finish it"
        let words = object.lowercased().split(separator: " ").map(String.init)
        if words.count > 1, words[0] == "to", verbs.contains(stem(words[1])) { return nil } // "I called to book the dentist"
        return Head(kind: .done(verb: verb, strong: strong), object: object, phrase: phrase)
    }

    /// Splits "the gym to Friday at 6" into the task and the new date.
    private static func destination(_ s: String, parser: WhenParser) -> (String, Move)? {
        let regex = try! NSRegularExpression(pattern: " (?:back |up |out |over )?(?:to|until|till|for) ", options: .caseInsensitive)
        let whole = s as NSString
        for m in regex.matches(in: s, range: NSRange(location: 0, length: whole.length)) {
            let after = whole.substring(from: m.range.location + m.range.length)
            let clock = matches("^(at )?(\\d{1,2}(:\\d\\d)?( ?[ap]m)?|noon|(one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)( ?[ap]m)?)( o'clock)?$", after)
            guard after.split(separator: " ").count <= 6, let when = parser.parse(clock && !after.lowercased().hasPrefix("at ") ? "at " + after : after) else { continue }
            let timeOnly = when.hasTime && clock
            return (whole.substring(to: m.range.location), Move(date: when.date, hasTime: when.hasTime, timeOnly: timeOnly, repeats: when.repeats))
        }
        return nil
    }

    /// A short bit with no verb of its own belongs to the command before it.
    private static func continues(_ piece: String) -> Bool {
        let words = piece.lowercased().split(separator: " ").map(String.init)
        guard let first = words.first, words.count <= 4 else { return false }
        if ["the", "a", "an", "some", "my"].contains(first) { return true }
        let cues: Set = ["i", "i'm", "i'll", "i've", "i'd", "we", "he", "she", "they", "it", "that", "this", "remind", "don't", "need", "have", "gotta", "gonna", "maybe", "someday", "today", "tomorrow", "tonight", "next", "later", "on", "by", "at", "in", "to", "for", "so", "now", "please", "still", "should", "let's", "also", "every"]
        return words.count <= 2 && !cues.contains(first) && !verbs.contains(stem(first))
    }

    // MARK: Matching to the list

    private struct Found { var acts: [Act] = []; var asks: [Question] = []; var left: [String] = [] }

    private static func resolve(_ command: Head, _ objects: [String], open: [Item], parser: WhenParser) -> Found {
        var out = Found()
        var spoken: String?
        var strict = true, strong = false
        if case .done(let verb, let s) = command.kind { spoken = verb; strict = false; strong = s }
        if case .move(let verb, nil) = command.kind, !["reschedule", "postpone", "push", "delay"].contains(verb) { out.left = objects; return out }

        // One task that has everything in it, such as "Buy milk and eggs", wins over several.
        var parts = objects
        if objects.count > 1 {
            let all = nouns(objects.joined(separator: " "), verb: spoken)
            if case .one(_, sure: true) = match(all, open, strict: true, finishing: !strict) { parts = [objects.joined(separator: " and ")] }
        }
        var used = Set<UUID>()
        for (n, part) in parts.enumerated() {
            let phrase = n == 0 && parts.count == 1 && objects.count == 1 ? command.phrase
                : n == 0 ? command.phrase : (spokenWord(command) + part)
            let result = match(nouns(part, verb: spoken), open.filter { !used.contains($0.id) }, strict: strict, finishing: !strict)
            switch result {
            case .one(let item, let sure):
                used.insert(item.id)
                let name = "\u{201C}\(short(item.text))\u{201D}"
                switch command.kind {
                case .done:
                    if sure { out.acts.append(.done(item.id)) } else {
                        out.asks.append(yesNo("Did you finish \(name)?", "Yes", "No", item, .done, words: Tidy.sentence(phrase)))
                    }
                case .move(_, let move?):
                    if sure { out.acts.append(.move(item.id, move)) } else {
                        var q = yesNo("Move \(name) to \(say(move, parser))?", "Yes", "No", item, .move, words: Tidy.sentence(phrase))
                        q.move = move
                        out.asks.append(q)
                    }
                case .move(_, nil):
                    let days = [("Tomorrow", "tomorrow"), ("This weekend", "this weekend"), ("Next week", "next week")]
                    out.asks.append(Question(id: UUID(), text: "When should \(name) be?", itemIDs: [item.id],
                                             choices: days.map { .init(label: $0, date: parser.parse($1)?.date, itemID: item.id) }, act: .move))
                case .drop(let certain):
                    if sure && certain { out.acts.append(.drop(item.id)) } else {
                        out.asks.append(yesNo("Take \(name) off your list?", "Take it off", "No, keep it", item, .drop, words: Tidy.sentence(phrase)))
                    }
                }
            case .partly(let item):
                used.insert(item.id)
                out.asks.append(yesNo("Is all of \u{201C}\(short(item.text))\u{201D} done?", "Yes, all", "Not yet", item, .done, words: nil))
            case .several(let items):
                let labels = labels(items, parser: parser)
                var q = Question(id: UUID(), text: "", itemIDs: items.map(\.id),
                                 choices: zip(items, labels).map { .init(label: $1, date: nil, itemID: $0.id) } + [.init(label: "Neither", date: nil)],
                                 act: .done, words: Tidy.sentence(phrase))
                if items.count > 2 { q.choices[items.count].label = "None of these" }
                switch command.kind {
                case .done: q.text = "Which one did you finish?"
                case .drop: q.text = "Which one should go?"; q.act = .drop
                case .move(_, let move):
                    guard let move else { out.left.append(part); continue }
                    q.text = "Which one moves to \(say(move, parser))?"; q.act = .move; q.move = move
                }
                out.asks.append(q)
            case .nothing:
                if strong, !nouns(part, verb: spoken).nouns.isEmpty { out.acts.append(.log(Tidy.sentence(phrase))) }
                else if n > 0, case .done = command.kind { continue } // "called mom and dad": not a new task
                else { out.left.append(parts.count == 1 && objects.count == 1 ? command.phrase : part) }
            }
        }
        // Nothing on the list for any of it: keep it as one line.
        let logs = out.acts.filter { if case .log = $0 { true } else { false } }
        if logs.count > 1, logs.count == parts.count { out.acts = [.log(Tidy.sentence(command.phrase + " and " + objects.dropFirst().joined(separator: " and ")))] }
        // Only partly on the list: don't lose the rest of a move or removal.
        return out
    }

    private static func spokenWord(_ c: Head) -> String {
        guard case .done = c.kind, let word = c.phrase.split(separator: " ").first else { return "" }
        return word + " "
    }

    private static func yesNo(_ text: String, _ yes: String, _ no: String, _ item: Item, _ act: Question.Act, words: String?) -> Question {
        Question(id: UUID(), text: text, itemIDs: [item.id], choices: [.init(label: yes, date: nil, itemID: item.id), .init(label: no, date: nil)], act: act, words: words)
    }

    static func say(_ move: Move, _ parser: WhenParser) -> String {
        let s = DueText.short(move.date, hasTime: move.hasTime, now: parser.now, calendar: parser.calendar)
        if move.timeOnly, let comma = s.lastIndex(of: ",") { return s[s.index(after: comma)...].trimmingCharacters(in: .whitespaces) }
        return ["Today", "Tomorrow"].contains { s.hasPrefix($0) } ? s.prefix(1).lowercased() + s.dropFirst() : s
    }

    private enum Match { case one(Item, sure: Bool), partly(Item), several([Item]), nothing }
    private struct Words { var verb: String?; var nouns: [String] }

    private static func match(_ heard: Words, _ items: [Item], strict: Bool, finishing: Bool) -> Match {
        guard !heard.nouns.isEmpty else { return .nothing }
        struct Score { var item: Item; var tier: Int; var sure: Bool; var heard: Double; var covered: Double; var partly: Bool }
        var scores: [Score] = []
        for item in items {
            let title = nouns(item.text, verb: nil)
            guard !title.nouns.isEmpty else { continue }
            // "I started the report" doesn't finish it, but it does finish "Start the report".
            if let v = heard.verb, title.verb != v, ["start", "try", "tell", "ask", "look", "plan"].contains(v) { continue }
            let hits = heard.nouns.filter { h in title.nouns.contains { alike($0, h) } || title.verb.map { alike($0, h) } ?? false }.count
            let covered = title.nouns.filter { t in heard.nouns.contains { alike($0, t) } }.count
            guard hits > 0, !strict || hits == heard.nouns.count else { continue }
            let p = Double(hits) / Double(heard.nouns.count), c = Double(covered) / Double(title.nouns.count)
            let tier = heard.verb == nil || title.verb == heard.verb ? 1 : title.verb == nil ? 2 : 3
            let list = item.text.contains(",") || item.text.lowercased().contains(" and ")
            var sure: Bool
            switch tier {
            case 1: sure = p == 1 || (c == 1 && !strict)
            case 2: sure = p == 1
            default: sure = false
            }
            guard sure || (tier < 3 ? p >= 0.5 && c >= 0.5 : p == 1 && c >= 0.5) else { continue }
            if c < 0.3 { sure = false }
            scores.append(Score(item: item, tier: tier, sure: sure, heard: p, covered: c, partly: finishing && list && c < 1 && p == 1))
        }
        guard !scores.isEmpty else { return .nothing }
        var best = scores.filter(\.sure)
        let sure = !best.isEmpty
        if best.isEmpty { best = scores }
        let tier = best.map(\.tier).min()!
        best = best.filter { $0.tier == tier }
        let top = best.map(\.heard).max()!
        best = best.filter { $0.heard == top }
        // "The gym" is "Gym", not "Try the bouldering gym with Alex".
        let exact = best.filter { $0.covered == 1 && $0.heard == 1 }
        if exact.count == 1, best.allSatisfy({ $0.covered == 1 || $0.covered < 0.5 }) { best = exact }
        // The same task twice: the earlier one.
        if best.count > 1, Set(best.map { $0.item.text.lowercased() }).count == 1, Set(best.map(\.item.due)).count > 1 {
            best = [best.min { ($0.item.due ?? .distantFuture) < ($1.item.due ?? .distantFuture) }!]
        }
        if best.count > 1 {
            return .several(best.map(\.item).sorted { ($0.due ?? .distantFuture, $1.added) < ($1.due ?? .distantFuture, $0.added) }.prefix(3).map { $0 })
        }
        return best[0].partly ? .partly(best[0].item) : .one(best[0].item, sure: sure)
    }

    /// What makes each one different: "Call the dentist for Mia" and "Call the dentist about the crown" are "Mia" and "Crown".
    private static func labels(_ items: [Item], parser: WhenParser) -> [String] {
        let all = items.map { i in i.text.split { !$0.isLetter && !$0.isNumber && $0 != "'" }.map(String.init) }
        let stems = all.map { Set($0.map { stem($0.lowercased()) }) }
        let common = stems.dropFirst().reduce(stems[0]) { $0.intersection($1) }
        let unique = all.map { words in words.filter { !common.contains(stem($0.lowercased())) && !filler.contains($0.lowercased()) }.joined(separator: " ") }
        return items.indices.map { i in
            if !unique[i].isEmpty, unique.filter({ $0 == unique[i] }).count == 1 { return short(Tidy.sentence(unique[i])) }
            let due = items[i].due.map { DueText.short($0, hasTime: items[i].hasTime, now: parser.now, calendar: parser.calendar) }
            let same = items.filter { $0.text == items[i].text }.count > 1
            return same ? due ?? "No date" : short(items[i].text)
        }
    }

    private static func short(_ s: String) -> String { s.count <= 34 ? s : s.prefix(32).trimmingCharacters(in: .whitespaces) + "\u{2026}" }

    // MARK: Words

    private static let filler: Set = ["a", "an", "the", "to", "of", "for", "and", "it", "my", "our", "i", "some", "with", "about", "at", "in", "on", "from", "this", "that", "these", "those", "today", "yesterday", "morning", "afternoon", "evening", "tonight", "last", "night", "now", "already", "finally", "earlier", "all", "up", "out", "back", "off", "thing", "things", "stuff", "task", "one", "just", "ago", "is", "are", "s"]

    private static func nouns(_ s: String, verb: String?) -> Words {
        var words = s.lowercased().split { !$0.isLetter && !$0.isNumber }.map(String.init).filter { !filler.contains($0) }.map(stem)
        var verb = verb
        if let first = words.first, let group = groupOf[first], verb == nil || words.count > 1 && verb == nil {
            verb = group
            words.removeFirst()
            if words.isEmpty { return Words(verb: nil, nouns: [first]) } // "Meditate"
        } else if words.isEmpty, let v = verb {
            return Words(verb: nil, nouns: [v]) // "I meditated"
        }
        return Words(verb: verb, nouns: words)
    }

    private static func alike(_ a: String, _ b: String) -> Bool { a == b || (min(a.count, b.count) >= 5 && (a.hasPrefix(b) || b.hasPrefix(a))) }

    static func stem(_ word: String) -> String {
        var w = word
        if w.count > 5, w.hasSuffix("ing") { w = undouble(String(w.dropLast(3))) }
        else if w.count > 4, w.hasSuffix("ied") { w = w.dropLast(3) + "y" }
        else if w.count > 4, w.hasSuffix("ed") { w = undouble(String(w.dropLast(2))) }
        else if w.count > 4, w.hasSuffix("ies") { w = w.dropLast(3) + "y" }
        else if w.count > 4, ["shes", "ches", "xes", "sses", "zes"].contains(where: w.hasSuffix) { w = String(w.dropLast(2)) }
        else if w.count > 3, w.hasSuffix("s"), !w.hasSuffix("ss") { w = String(w.dropLast()) }
        if w.count > 3, w.hasSuffix("e") { w = String(w.dropLast()) }
        if w.count > 3, w.hasSuffix("y") { w = w.dropLast() + "i" }
        return w
    }
    private static func undouble(_ w: String) -> String {
        guard let last = w.last, w.count > 3, w.dropLast().last == last, !"lsz".contains(last) else { return w }
        return String(w.dropLast())
    }

    /// Words that mean about the same when it comes to a task. The first one names the group.
    private static let sameVerbs = [
        ["buy", "get", "grab", "pick", "order", "purchase"], ["call", "phone", "ring", "speak", "talk"],
        ["message", "email", "text", "send", "write", "reply", "respond"], ["go", "visit", "attend", "see", "meet"],
        ["clean", "tidy", "wash", "vacuum", "mop", "scrub", "dust", "organize", "declutter"], ["fix", "repair", "mend"],
        ["take", "drop", "bring", "return", "mail", "ship", "put"], ["make", "cook", "bake", "prepare", "build", "create"],
        ["book", "schedule", "reserve", "arrange", "plan"], ["learn", "study", "practice"], ["watch"], ["read"], ["pay"],
        ["finish", "complete", "do", "submit"], ["water"], ["feed"], ["walk"], ["run"], ["renew"], ["file"], ["cancel"], ["print"], ["charge"],
        ["pack"], ["paint"], ["install"], ["update"], ["review"], ["check"], ["move"], ["sign"], ["fill"], ["find"], ["sell"], ["set"], ["hang"], ["replace"],
        ["change"], ["start"], ["open"], ["close"], ["try"], ["play"], ["sort"], ["iron"], ["fold"], ["mow"], ["trim"], ["sweep"], ["test"], ["back"], ["meditate"],
        ["exercise"], ["swim"], ["stretch"], ["ask"], ["tell"], ["look"], ["register"], ["apply"], ["cut"], ["defrost"], ["donate"], ["deposit"], ["transfer"], ["upload"], ["download"]
    ]
    private static let groupOf: [String: String] = Dictionary(sameVerbs.flatMap { g in g.map { (stem($0), g[0]) } }, uniquingKeysWith: { a, _ in a })
    private static let verbs = Set(groupOf.keys)
    private static let irregular = ["bought": "buy", "got": "get", "went": "go", "gone": "go", "saw": "see", "met": "meet", "paid": "pay", "sent": "send", "wrote": "write", "written": "write",
                                    "took": "take", "taken": "take", "picked up": "pick", "dropped off": "drop", "took out": "take", "made": "make", "built": "build", "fed": "feed", "ran": "run",
                                    "spoke": "speak", "rang": "ring", "brought": "bring", "found": "find", "sold": "sell", "hung": "hang", "swept": "sweep", "swam": "swim", "told": "tell", "tried": "try"]
    /// Past tense looks the same as "to do" here, so these only count after "I".
    private static let unchanged: Set = ["read", "put", "set", "cut"]
    /// Clearly finished, even when nothing on the list matches.
    private static let strong: Set = ["bought", "called", "phoned", "emailed", "texted", "paid", "cleaned", "washed", "vacuumed", "mopped", "fixed", "repaired", "booked", "submitted", "renewed", "returned", "mailed", "cooked", "watered", "dropped off", "picked up", "took out", "sent"]

    private static func base(ofPast word: String, spokenBy person: Bool) -> String? {
        if let v = irregular[word] { return groupOf[stem(v)] }
        if unchanged.contains(word) { return person ? groupOf[stem(word)] : nil }
        guard word.hasSuffix("ed"), word.count > 4 else { return nil }
        return groupOf[stem(word)]
    }

    private static func matches(_ pattern: String, _ s: String) -> Bool { s.range(of: pattern, options: [.regularExpression, .caseInsensitive]) != nil }

    private static func groups(_ pattern: String, _ s: String) -> [String?]? {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive),
              let m = regex.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) else { return nil }
        return (1..<m.numberOfRanges).map { Range(m.range(at: $0), in: s).map { String(s[$0]) } }
    }
}

extension Commands.Act {
    var target: UUID? {
        switch self {
        case .done(let id), .drop(let id), .move(let id, _): id
        case .log: nil
        }
    }
}
