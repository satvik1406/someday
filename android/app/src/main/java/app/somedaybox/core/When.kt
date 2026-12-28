package app.somedaybox.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.serialization.Serializable

@Serializable
enum class Repeats(val label: String) {
    daily("Every day"), weekly("Every week"), monthly("Every month"), yearly("Every year");

    fun after(date: LocalDateTime, n: Long): LocalDateTime = when (this) {
        daily -> date.plusDays(n)
        weekly -> date.plusWeeks(n)
        monthly -> date.plusMonths(n)
        yearly -> date.plusYears(n)
    }
}

/** A date someone said out loud, like "by next Friday at 5". */
data class When(val date: LocalDateTime, val hasTime: Boolean = false, val repeats: Repeats? = null)

/** Turns spoken dates into real ones. The same rules as the iPhone app. */
class WhenParser(val now: LocalDateTime) {
    private val today: LocalDate get() = now.toLocalDate()

    fun parse(words: String): When? {
        var s = words.lowercase().replace("\u2019", "'").replace("tmrw", "tomorrow")
        s = s.replace(Regex("\\b(like|um+|uh+|maybe|probably|about) "), "")
        // "tomorrow, no wait, Sunday": only what follows the correction counts.
        for (fix in listOf("no wait", "no sorry", "scratch that", "i mean", "actually")) {
            val at = s.lastIndexOf(fix)
            if (at >= 0 && day(s.substring(at + fix.length)) != null) s = s.substring(at + fix.length)
        }
        for ((word, n) in ordinals) s = s.replace(Regex("\\bthe $word\\b(?= of|$)"), "the $n")
        val repeats = repeating(s)
        val time = clock(s)

        (match("\\b(?:in|within) $COUNT (minute|min|hour)s?\\b", s) ?: match("\\b$COUNT (minute|min|hour)s? from now\\b", s))?.let { m ->
            val n = number(m[1])
            return When(if (m[2] == "hour") now.plusHours(n) else now.plusMinutes(n), true)
        }
        day(s)?.let { d ->
            return if (time == null) When(d.atStartOfDay(), false, repeats) else When(d.atTime(time), true, repeats)
        }
        if (time != null) {
            val date = today.atTime(time)
            return When(if (date > now) date else date.plusDays(1), true, repeats)
        }
        return repeats?.let { When(today.atStartOfDay(), false, it) }
    }

    private fun repeating(s: String): Repeats? = when {
        has("\\b(every ?day|daily|each day|every (morning|night|evening))\\b", s) -> Repeats.daily
        has("\\b(every|each) (week|$DAY)\\b|\\bweekly\\b", s) -> Repeats.weekly
        has("\\b(every|each) month\\b|\\bmonthly\\b|\\bof (every|each) month\\b", s) -> Repeats.monthly
        has("\\b(every|each) year\\b|\\b(yearly|annually)\\b", s) -> Repeats.yearly
        else -> null
    }

    private fun day(s: String): LocalDate? {
        if (has("\\bday after tomorrow\\b", s)) return today.plusDays(2)
        if (has("\\btomorrow\\b", s)) return today.plusDays(1)
        if (has("\\b(today|tonight|this (morning|afternoon|evening)|end of (the )?day)\\b", s)) return today
        (match("\\b(?:in|within) $COUNT (day|week|month|year)s?\\b", s)
            ?: match("\\b$COUNT (day|week|month|year)s? from (?:now|today)\\b", s))?.let { m ->
            val n = number(m[1])
            return when (m[2]) { "day" -> today.plusDays(n); "week" -> today.plusWeeks(n); "month" -> today.plusMonths(n); else -> today.plusYears(n) }
        }
        match("\\b$MONTH\\.? (?:the )?(\\d{1,2})(?:st|nd|rd|th)?\\b(?!:)(?:,? (\\d{4}))?", s)?.let { m ->
            return date(m[1], m[2].toInt(), m[3].toIntOrNull())
        }
        match("\\b(\\d{1,2})(?:st|nd|rd|th)? (?:of )?$MONTH\\b", s)?.let { m -> return date(m[2], m[1].toInt(), null) }
        match("\\bnext $DAY\\b(?!')", s)?.let { m ->
            val near = weekday(m[1], false)
            return if (near < nextMonday) near.plusDays(7) else near
        }
        match("\\b(this )?$DAY\\b(?!')", s)?.let { m -> return weekday(m[2], m[1].isNotEmpty()) }
        if (has("\\bend of next week\\b", s)) return nextMonday.plusDays(4)
        if (has("\\bnext weekend\\b", s)) return nextMonday.plusDays(5)
        if (has("\\bweekend\\b", s)) {
            return if (now.dayOfWeek == DayOfWeek.SATURDAY || now.dayOfWeek == DayOfWeek.SUNDAY) today else weekday("saturday", true)
        }
        // On a Sunday the coming Monday is tomorrow, which isn't what "next week" sounds like.
        if (has("\\bnext week\\b", s)) return if (now.dayOfWeek == DayOfWeek.SUNDAY) nextMonday.plusDays(7) else nextMonday
        if (has("\\b(this week|end of (the |this )?week)\\b", s)) {
            val friday = weekday("friday", true)
            return if (friday < nextMonday) friday else nextMonday.minusDays(1)
        }
        if (has("\\bend of next month\\b", s)) return monthStart(2).minusDays(1)
        if (has("\\b(this month|end of (the |this )?month)\\b", s)) return monthStart(1).minusDays(1)
        if (has("\\bnext month\\b", s)) return monthStart(1)
        if (has("\\b(this year|end of (the |this )?year)\\b", s)) return date("december", 31, null)
        if (has("\\bchristmas eve\\b", s)) return date("december", 24, null)
        if (has("\\bchristmas\\b", s)) return date("december", 25, null)
        if (has("\\bnew year'?s eve\\b", s)) return date("december", 31, null)
        if (has("\\bnew year'?s?\\b", s)) return date("january", 1, null)
        if (has("\\bvalentine'?s\\b", s)) return date("february", 14, null)
        if (has("\\bhalloween\\b", s)) return date("october", 31, null)
        (match("\\b(?:on|by|before|until) the (\\d{1,2})(?:st|nd|rd|th)\\b", s) ?: match("^the (\\d{1,2})(?:st|nd|rd|th)\\b", s))?.let { m ->
            val wanted = m[1].toInt()
            return (0L..62L).map { today.plusDays(it) }.firstOrNull { it.dayOfMonth == wanted }
        }
        match("\\b(?:in|by|before|until|end of) $MONTH\\b", s)?.let { m ->
            val first = date(m[1], 1, null) ?: return null
            return if (s.contains("end of")) first.plusMonths(1).minusDays(1) else first
        }
        return null
    }

    private fun clock(s: String): LocalTime? {
        match("\\b(\\d{1,2})(?::(\\d{2}))? ?(a\\.?m\\b|p\\.?m\\b)", s)?.let { m ->
            val h = m[1].toInt()
            if (h in 1..12) return time(h % 12 + if (m[3].startsWith("p")) 12 else 0, m[2])
        }
        (match("\\b(?:at|by|before|around) (\\d{1,2})(?::(\\d{2}))?(?: o'?clock)?\\b(?! ?(?:st|nd|rd|th|minute|min|hour|day|week|month|dollar|percent|people))", s)
            ?: match("\\b(\\d{1,2}):(\\d{2})\\b", s))?.let { m ->
            val h = m[1].toInt()
            if (h < 24) {
                val evening = has("\\b(tonight|evening|night|afternoon)\\b", s)
                val late = h < 12 && !s.contains("morning") && (evening || h in 1..7)
                return time(if (late) h + 12 else h, m[2])
            }
        }
        return when {
            has("\\bnoon\\b", s) -> LocalTime.of(12, 0)
            has("\\btonight\\b", s) -> LocalTime.of(20, 0)
            has("\\bmorning\\b", s) -> LocalTime.of(9, 0)
            has("\\bafternoon\\b", s) -> LocalTime.of(15, 0)
            has("\\b(evening|night)\\b", s) -> LocalTime.of(19, 0)
            else -> null
        }
    }

    private fun time(h: Int, minute: String): LocalTime? {
        val m = minute.toIntOrNull() ?: 0
        return if (h in 0..23 && m in 0..59) LocalTime.of(h, m) else null
    }

    private fun weekday(name: String, allowToday: Boolean): LocalDate {
        val gap = (days.indexOf(name) + 1 - now.dayOfWeek.value + 7) % 7
        return today.plusDays(if (gap == 0 && !allowToday) 7L else gap.toLong())
    }

    private val nextMonday: LocalDate get() = weekday("monday", false)
    private fun monthStart(ahead: Long): LocalDate = today.withDayOfMonth(1).plusMonths(ahead)

    private fun date(month: String, day: Int, year: Int?): LocalDate? {
        val m = months.indexOfFirst { it.startsWith(month.take(3)) } + 1
        if (m == 0) return null
        fun make(y: Int) = runCatching { LocalDate.of(y, m, day) }.getOrNull()
        if (year != null) return make(year)
        val here = make(today.year) ?: return make(today.year + 1)
        return if (here >= today) here else make(today.year + 1)
    }

    private fun number(s: String): Long = s.toLongOrNull()?.coerceAtMost(9999) ?: numbers[s] ?: 1

    companion object {
        private val days = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
        private val months = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
        private val ordinals = mapOf("first" to "1st", "second" to "2nd", "third" to "3rd", "fifth" to "5th", "tenth" to "10th", "fifteenth" to "15th", "twentieth" to "20th")
        private val numbers = mapOf("one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L, "five" to 5L, "six" to 6L, "seven" to 7L, "eight" to 8L, "nine" to 9L,
            "ten" to 10L, "eleven" to 11L, "twelve" to 12L, "a" to 1L, "an" to 1L, "a couple of" to 2L, "a couple" to 2L, "couple of" to 2L, "a few" to 3L)
        const val DAY = "(sunday|monday|tuesday|wednesday|thursday|friday|saturday)s?"
        const val MONTH = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
        const val COUNT = "(\\d+|a couple of|a couple|couple of|a few|an|a|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)"

        private val cache = HashMap<String, Regex>()
        private fun regex(p: String) = synchronized(cache) { cache.getOrPut(p) { Regex(p) } }
        internal fun has(pattern: String, s: String) = regex(pattern).containsMatchIn(s)
        private fun match(pattern: String, s: String): List<String>? =
            regex(pattern).find(s)?.let { m -> List(maxOf(m.groups.size, 4)) { i -> if (i < m.groups.size) m.groups[i]?.value ?: "" else "" } }
    }
}
