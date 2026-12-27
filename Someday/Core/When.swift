import Foundation

enum Repeats: String, Codable, CaseIterable, Identifiable {
    case daily, weekly, monthly, yearly
    var id: String { rawValue }
    var label: String {
        switch self {
        case .daily: "Every day"
        case .weekly: "Every week"
        case .monthly: "Every month"
        case .yearly: "Every year"
        }
    }
    var unit: Calendar.Component {
        switch self {
        case .daily: .day
        case .weekly: .weekOfYear
        case .monthly: .month
        case .yearly: .year
        }
    }
}

/// A date someone said out loud, like "by next Friday at 5".
struct When: Equatable {
    var date: Date
    var hasTime = false
    var repeats: Repeats?
}

/// Turns spoken dates into real ones. The language model only picks out the
/// words; the calendar maths happens here, where it can be tested.
struct WhenParser {
    var now: Date
    var calendar: Calendar

    private static let days = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"]
    private static let months = ["january", "february", "march", "april", "may", "june", "july",
                                 "august", "september", "october", "november", "december"]
    private static let numbers = ["one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "seven": 7,
                                  "eight": 8, "nine": 9, "ten": 10, "eleven": 11, "twelve": 12, "a": 1, "an": 1,
                                  "a couple of": 2, "a couple": 2, "couple of": 2, "a few": 3]
    private static let dayWord = "(sunday|monday|tuesday|wednesday|thursday|friday|saturday)s?"
    private static let monthWord = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private static let count = "(\\d+|a couple of|a couple|couple of|a few|an|a|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)"

    private var today: Date { calendar.startOfDay(for: now) }

    func parse(_ words: String) -> When? {
        var s = words.lowercased().replacingOccurrences(of: "’", with: "'").replacingOccurrences(of: "tmrw", with: "tomorrow")
        s = s.replacingOccurrences(of: "\\b(like|um+|uh+|maybe|probably|about) ", with: "", options: .regularExpression)
        // "tomorrow, no wait, Sunday": only what follows the correction counts.
        for fix in ["no wait", "no sorry", "scratch that", "i mean", "actually"] {
            if let r = s.range(of: fix, options: .backwards), day(String(s[r.upperBound...])) != nil { s = String(s[r.upperBound...]) }
        }
        for (word, n) in ["first": "1st", "second": "2nd", "third": "3rd", "fifth": "5th", "tenth": "10th", "fifteenth": "15th", "twentieth": "20th"] {
            s = s.replacingOccurrences(of: "\\bthe \(word)\\b(?= of|$)", with: "the \(n)", options: .regularExpression)
        }
        let repeats = repeating(s)
        let time = clock(s)

        if let m = match("\\b(?:in|within) \(Self.count) (minute|min|hour)s?\\b", s)
            ?? match("\\b\(Self.count) (minute|min|hour)s? from now\\b", s) {
            let unit: Calendar.Component = m[2] == "hour" ? .hour : .minute
            return calendar.date(byAdding: unit, value: number(m[1]), to: now).map { When(date: $0, hasTime: true) }
        }
        if let day = day(s) {
            guard let time else { return When(date: day, repeats: repeats) }
            return at(time, on: day).map { When(date: $0, hasTime: true, repeats: repeats) }
        }
        if let time, let date = at(time, on: today) {
            let next = date > now ? date : calendar.date(byAdding: .day, value: 1, to: date)!
            return When(date: next, hasTime: true, repeats: repeats)
        }
        if let repeats { return When(date: today, repeats: repeats) }
        return nil
    }

    // MARK: Pieces

    private func repeating(_ s: String) -> Repeats? {
        if has("\\b(every ?day|daily|each day|every (morning|night|evening))\\b", s) { return .daily }
        if has("\\b(every|each) (week|\(Self.dayWord))\\b|\\bweekly\\b", s) { return .weekly }
        if has("\\b(every|each) month\\b|\\bmonthly\\b|\\bof (every|each) month\\b", s) { return .monthly }
        if has("\\b(every|each) year\\b|\\b(yearly|annually)\\b", s) { return .yearly }
        return nil
    }

    private func day(_ s: String) -> Date? {
        if has("\\bday after tomorrow\\b", s) { return add(2) }
        if has("\\btomorrow\\b", s) { return add(1) }
        if has("\\b(today|tonight|this (morning|afternoon|evening)|end of (the )?day)\\b", s) { return today }
        if let m = match("\\b(?:in|within) \(Self.count) (day|week|month|year)s?\\b", s)
            ?? match("\\b\(Self.count) (day|week|month|year)s? from (?:now|today)\\b", s) {
            let units: [String: Calendar.Component] = ["day": .day, "week": .weekOfYear, "month": .month, "year": .year]
            return calendar.date(byAdding: units[m[2]]!, value: number(m[1]), to: today)
        }
        if let m = match("\\b\(Self.monthWord)\\.? (?:the )?(\\d{1,2})(?:st|nd|rd|th)?\\b(?!:)(?:,? (\\d{4}))?", s) {
            return date(month: m[1], day: Int(m[2])!, year: Int(m[3]))
        }
        if let m = match("\\b(\\d{1,2})(?:st|nd|rd|th)? (?:of )?\(Self.monthWord)\\b", s) {
            return date(month: m[2], day: Int(m[1])!, year: nil)
        }
        if let m = match("\\bnext \(Self.dayWord)\\b", s) {
            let near = weekday(m[1], allowToday: false)
            return near < nextMonday ? calendar.date(byAdding: .day, value: 7, to: near) : near
        }
        if let m = match("\\b(this )?\(Self.dayWord)\\b", s) {
            return weekday(m[2], allowToday: !m[1].isEmpty)
        }
        if has("\\bend of next week\\b", s) { return calendar.date(byAdding: .day, value: 4, to: nextMonday) }
        if has("\\bnext weekend\\b", s) { return calendar.date(byAdding: .day, value: 5, to: nextMonday) }
        if has("\\bweekend\\b", s) {
            return calendar.isDateInWeekend(now) ? today : weekday("saturday", allowToday: true)
        }
        if has("\\bnext week\\b", s) {
            // On a Sunday the coming Monday is tomorrow, which isn't what "next week" sounds like.
            return calendar.component(.weekday, from: now) == 1 ? calendar.date(byAdding: .day, value: 7, to: nextMonday) : nextMonday
        }
        if has("\\b(this week|end of (the |this )?week)\\b", s) {
            let friday = weekday("friday", allowToday: true)
            return friday < nextMonday ? friday : calendar.date(byAdding: .day, value: -1, to: nextMonday)
        }
        if has("\\bend of next month\\b", s) { return monthStart(2).flatMap { calendar.date(byAdding: .day, value: -1, to: $0) } }
        if has("\\b(this month|end of (the |this )?month)\\b", s) { return monthStart(1).flatMap { calendar.date(byAdding: .day, value: -1, to: $0) } }
        if has("\\bnext month\\b", s) { return monthStart(1) }
        if has("\\b(this year|end of (the |this )?year)\\b", s) { return date(month: "december", day: 31, year: nil) }
        if has("\\bchristmas eve\\b", s) { return date(month: "december", day: 24, year: nil) }
        if has("\\bchristmas\\b", s) { return date(month: "december", day: 25, year: nil) }
        if has("\\bnew year'?s eve\\b", s) { return date(month: "december", day: 31, year: nil) }
        if has("\\bnew year'?s?\\b", s) { return date(month: "january", day: 1, year: nil) }
        if has("\\bvalentine'?s\\b", s) { return date(month: "february", day: 14, year: nil) }
        if has("\\bhalloween\\b", s) { return date(month: "october", day: 31, year: nil) }
        if let m = match("\\b(?:on|by|before|until) the (\\d{1,2})(?:st|nd|rd|th)\\b", s) ?? match("^the (\\d{1,2})(?:st|nd|rd|th)\\b", s) {
            return calendar.nextDate(after: today.addingTimeInterval(-1), matching: DateComponents(day: Int(m[1])!, hour: 0), matchingPolicy: .nextTime)
        }
        if let m = match("\\b(?:in|by|before|until|end of) \(Self.monthWord)\\b", s) {
            guard let first = date(month: m[1], day: 1, year: nil) else { return nil }
            return s.contains("end of") ? calendar.date(byAdding: DateComponents(month: 1, day: -1), to: first) : first
        }
        return nil
    }

    private func clock(_ s: String) -> (Int, Int)? {
        if let m = match("\\b(\\d{1,2})(?::(\\d{2}))? ?(a\\.?m\\b|p\\.?m\\b)", s), let h = Int(m[1]), (1...12).contains(h) {
            return (h % 12 + (m[3].hasPrefix("p") ? 12 : 0), Int(m[2]) ?? 0)
        }
        if let m = match("\\b(?:at|by|before|around) (\\d{1,2})(?::(\\d{2}))?(?: o'?clock)?\\b(?! ?(?:st|nd|rd|th|minute|min|hour|day|week|month|dollar|percent|people))", s)
            ?? match("\\b(\\d{1,2}):(\\d{2})\\b", s), let h = Int(m[1]), h < 24 {
            let evening = has("\\b(tonight|evening|night|afternoon)\\b", s), morning = s.contains("morning")
            let late = h < 12 && !morning && (evening || (1...7).contains(h))
            return (late ? h + 12 : h, Int(m[2]) ?? 0)
        }
        if has("\\bnoon\\b", s) { return (12, 0) }
        if has("\\btonight\\b", s) { return (20, 0) }
        if has("\\bmorning\\b", s) { return (9, 0) }
        if has("\\bafternoon\\b", s) { return (15, 0) }
        if has("\\b(evening|night)\\b", s) { return (19, 0) }
        return nil
    }

    // MARK: Helpers

    private func add(_ days: Int) -> Date? { calendar.date(byAdding: .day, value: days, to: today) }

    private func at(_ time: (Int, Int), on day: Date) -> Date? {
        calendar.date(bySettingHour: time.0, minute: time.1, second: 0, of: day)
    }

    private func weekday(_ name: String, allowToday: Bool) -> Date {
        let target = Self.days.firstIndex(of: name)! + 1
        var gap = (target - calendar.component(.weekday, from: now) + 7) % 7
        if gap == 0, !allowToday { gap = 7 }
        return calendar.date(byAdding: .day, value: gap, to: today)!
    }

    private var nextMonday: Date { weekday("monday", allowToday: false) }

    private func monthStart(_ ahead: Int) -> Date? {
        calendar.date(from: calendar.dateComponents([.year, .month], from: now))
            .flatMap { calendar.date(byAdding: .month, value: ahead, to: $0) }
    }

    private func date(month: String, day: Int, year: Int?) -> Date? {
        guard let m = Self.months.firstIndex(where: { $0.hasPrefix(month.prefix(3)) }) else { return nil }
        func make(_ y: Int) -> Date? {
            let parts = DateComponents(year: y, month: m + 1, day: day)
            guard let d = calendar.date(from: parts), calendar.component(.day, from: d) == day else { return nil }
            return d
        }
        if let year { return make(year) }
        let y = calendar.component(.year, from: now)
        guard let this = make(y) else { return make(y + 1) }
        return this >= today ? this : make(y + 1)
    }

    private func number(_ s: String) -> Int { Int(s) ?? Self.numbers[s] ?? 1 }
    private func has(_ pattern: String, _ s: String) -> Bool { s.range(of: pattern, options: .regularExpression) != nil }

    private func match(_ pattern: String, _ s: String) -> [String]? {
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let m = regex.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) else { return nil }
        return (0..<max(m.numberOfRanges, 4)).map { i in
            i < m.numberOfRanges ? Range(m.range(at: i), in: s).map { String(s[$0]) } ?? "" : ""
        }
    }
}
