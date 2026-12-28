package app.somedaybox.core

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

object DueText {
    /** Set from the phone's clock setting when the app starts. */
    var use24Hours = false

    private fun LocalDateTime.text(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))

    /** "Today", "Tomorrow, 5 PM", "Friday", "Mar 3". */
    fun short(due: LocalDateTime, hasTime: Boolean, now: LocalDateTime = LocalDateTime.now()): String {
        val day = when (ChronoUnit.DAYS.between(now.toLocalDate(), due.toLocalDate())) {
            0L -> "Today"
            1L -> "Tomorrow"
            -1L -> "Yesterday"
            in 2L..6L -> due.text("EEEE")
            else -> due.text("MMM d")
        }
        return if (hasTime) "$day, ${time(due)}" else day
    }

    fun time(t: LocalDateTime): String = t.text(if (use24Hours) "HH:mm" else if (t.minute == 0) "h a" else "h:mm a")
    fun monthDay(t: LocalDateTime): String = t.text("MMM d")
    fun longDay(t: LocalDateTime): String = t.text("MMMM d")
}
