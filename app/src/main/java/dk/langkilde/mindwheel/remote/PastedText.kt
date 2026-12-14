package dk.langkilde.mindwheel.remote

/**
 * A long text pasted into a message box shows above it as a chip ("Pasted text · 42 lines") instead of filling it,
 * and goes after what was typed when the message is sent. The same rules as the Mac's (`PastedText` in KBCore).
 */
object PastedText {
    const val MIN_LINES = 8
    const val MIN_CHARACTERS = 800

    fun isLong(text: String): Boolean = lineCount(text) >= MIN_LINES || text.length >= MIN_CHARACTERS

    fun lineCount(text: String): Int {
        val trimmed = trimNewlines(text)
        return if (trimmed.isEmpty()) 0 else trimmed.split("\n").size
    }

    fun label(text: String): String = lineCount(text).let { if (it == 1) "Pasted text · 1 line" else "Pasted text · $it lines" }

    /** What is sent: what was typed, then each pasted text, a blank line apart. */
    fun message(typed: String, pastes: List<String>): String =
        (listOf(typed.trim()) + pastes.map(::trimNewlines)).filter { it.isNotEmpty() }.joinToString("\n\n")

    /** What the conversation shows for it: what was typed, then a line per pasted text instead of its contents. */
    fun display(typed: String, pastes: List<String>): String =
        (listOf(typed.trim()) + pastes.map { "📋 " + label(it) }).filter { it.isNotEmpty() }.joinToString("\n")

    /**
     * Text that just went into a box, found by comparing it before ([old]) and after ([new]): when one run came in
     * and it is long, what the box keeps (its old text) and the run taken out of it. Null otherwise.
     */
    fun takeLongInsert(old: String, new: String): Pair<String, String>? {
        if (new.length <= old.length) return null
        var start = 0
        while (start < old.length && old[start] == new[start]) start++
        var endOld = old.length
        var endNew = new.length
        while (endOld > start && endNew > start && old[endOld - 1] == new[endNew - 1]) { endOld--; endNew-- }
        if (endOld != start) return null
        val inserted = new.substring(start, endNew)
        return if (isLong(inserted)) old to inserted else null
    }

    private fun trimNewlines(text: String) = text.trim('\n', '\r')
}
