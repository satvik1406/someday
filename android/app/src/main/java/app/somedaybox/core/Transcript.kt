package app.somedaybox.core

/**
 * Joins speech results into one text. Android stops listening at every pause and
 * has to be started again, which would otherwise lose the words before it.
 */
class Transcript {
    private var committed = ""
    private var current = ""

    val text: String get() = listOf(committed, current).filter { it.isNotEmpty() }.joinToString(" ")

    fun receive(new: String) {
        if (new.isEmpty()) return
        if (committed.isNotEmpty() && new.lowercase().startsWith(committed.lowercase())) committed = ""
        else if (restarted(new)) commit()
        current = new
    }

    fun commit() {
        committed = text
        current = ""
    }

    private fun restarted(new: String): Boolean {
        fun words(s: String) = s.lowercase().split(" ").filter { it.isNotEmpty() }
        val old = words(current)
        val fresh = words(new)
        return old.size >= 2 && fresh.size * 2 <= old.size && old.firstOrNull() != fresh.firstOrNull()
    }
}
