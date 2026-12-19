package dk.langkilde.mindwheel.remote

/**
 * A long text pasted into a message box becomes a token where it was pasted (`[Pasted text #1 · 23 lines]`), and the
 * message sent has the text in its place in a `<pasted-text lines="23">` block on lines of its own. Conversations find
 * the blocks again ([segments]) and show each as a pill that opens. The same rules as KBCore's `PastedText` on the Mac.
 */
object PastedText {
    const val MIN_LINES = 8
    const val MIN_CHARACTERS = 800

    private const val CLOSE = "</pasted-text>"
    private const val CLOSE_ESCAPED = "<\\/pasted-text>"
    private val TOKEN = Regex("""\[Pasted text #(\d+) · \d+ lines?]""")
    private val BLOCK = Regex("""<pasted-text lines="(\d+)">\r?\n([\s\S]*?)\r?\n</pasted-text>""")

    /** A piece of a message: what was typed, or a text that was pasted. */
    sealed interface Segment {
        data class Typed(val text: String) : Segment
        data class Pasted(val text: String, val lines: Int) : Segment
    }

    fun isLong(text: String): Boolean = lineCount(text) >= MIN_LINES || text.length >= MIN_CHARACTERS

    fun lineCount(text: String): Int {
        val trimmed = trimNewlines(text)
        return if (trimmed.isEmpty()) 0 else trimmed.split("\n").size
    }

    fun label(lines: Int): String = if (lines == 1) "Pasted text · 1 line" else "Pasted text · $lines lines"

    fun label(text: String): String = label(lineCount(text))

    /** The token for paste [number] (1, 2… per message) in the message box. */
    fun token(number: Int, text: String): String = lineCount(text).let { n -> "[Pasted text #$number · $n ${if (n == 1) "line" else "lines"}]" }

    /** The block sent for [text], exactly as pasted, with `</pasted-text>` in it escaped. */
    fun block(text: String): String = "<pasted-text lines=\"${lineCount(text)}\">\n${text.replace(CLOSE, CLOSE_ESCAPED)}\n$CLOSE"

    /**
     * What is sent for the box's text [withTokens]: each token whose paste is in [pastes] (by number) replaced in place
     * by its block, on lines of its own. A token without its paste stays as typed.
     */
    fun message(withTokens: String, pastes: Map<Int, String>): String {
        val out = StringBuilder()
        var last = 0
        var afterBlock = false
        fun typed(part: String) {
            var p = part
            if (afterBlock) p = p.trimStart(' ', '\t').let { if (it.isEmpty() || it.startsWith("\n")) it else "\n$it" }
            out.append(p)
        }
        for (m in TOKEN.findAll(withTokens)) {
            val paste = pastes[m.groupValues[1].toInt()] ?: continue
            typed(withTokens.substring(last, m.range.first))
            while (out.isNotEmpty() && (out.last() == ' ' || out.last() == '\t')) out.setLength(out.length - 1)
            if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
            out.append(block(paste))
            afterBlock = true
            last = m.range.last + 1
        }
        typed(withTokens.substring(last))
        return out.toString().trim()
    }

    /** A message cut into what was typed and the texts pasted, in order; typed parts trimmed at the blocks' edges. */
    fun segments(message: String): List<Segment> {
        val out = mutableListOf<Segment>()
        var last = 0
        fun typed(s: String, afterBlock: Boolean, beforeBlock: Boolean) {
            var t = trimNewlines(s)
            if (afterBlock) t = t.trimStart()
            if (beforeBlock) t = t.trimEnd()
            if (t.isNotBlank()) out += Segment.Typed(t)
        }
        for (m in BLOCK.findAll(message)) {
            typed(message.substring(last, m.range.first), afterBlock = last > 0, beforeBlock = true)
            val text = m.groupValues[2].replace(CLOSE_ESCAPED, CLOSE)
            out += Segment.Pasted(text, m.groupValues[1].toIntOrNull() ?: lineCount(text))
            last = m.range.last + 1
        }
        typed(message.substring(last), afterBlock = last > 0, beforeBlock = false)
        return out
    }

    /**
     * The other way round: [message]'s blocks back as tokens numbered from [firstNumber], for putting a message back
     * in the box. The box's text and the pastes in token order.
     */
    fun tokenize(message: String, firstNumber: Int = 1): Pair<String, List<String>> {
        val pastes = mutableListOf<String>()
        val text = BLOCK.replace(message) { m ->
            val paste = m.groupValues[2].replace(CLOSE_ESCAPED, CLOSE)
            pastes += paste
            token(firstNumber + pastes.size - 1, paste)
        }
        return text to pastes
    }

    /** Whether [message] has a pasted block. */
    fun hasPastes(message: String): Boolean = BLOCK.containsMatchIn(message)

    /**
     * A long paste into the box ([old] became [new]) as token [number] at the place it went in: the box's new text,
     * where the cursor goes (after the token) and the text pasted. [cursor]: where the box's cursor is after the paste,
     * which settles where the paste went when the text around it repeats. Null when nothing long came in.
     */
    fun insertToken(old: String, new: String, number: Int, cursor: Int? = null): Triple<String, Int, String>? {
        val (at, text) = longInsert(old, new, cursor) ?: return null
        val token = token(number, text)
        return Triple(old.substring(0, at) + token + old.substring(at), at + token.length, text)
    }

    /**
     * An edit from [old] to [new] that cuts into a token is widened to the whole token, so a token goes or stays whole:
     * a backspace at its end deletes it, typing inside it goes after it. The box's text and cursor, or null when the
     * edit leaves tokens alone.
     */
    fun keepTokensWhole(old: String, new: String): Pair<String, Int>? {
        if (old == new) return null
        var start = 0
        while (start < old.length && start < new.length && old[start] == new[start]) start++
        var endOld = old.length
        var endNew = new.length
        while (endOld > start && endNew > start && old[endOld - 1] == new[endNew - 1]) { endOld--; endNew-- }
        val inserted = new.substring(start, endNew)
        val tokens = TOKEN.findAll(old).map { it.range.first until it.range.last + 1 }.toList()
        if (endOld == start) {
            // Only typed: inside a token it goes after the token.
            val inside = tokens.firstOrNull { start > it.first && start < it.last + 1 } ?: return null
            val at = inside.last + 1
            return (old.substring(0, at) + inserted + old.substring(at)) to at + inserted.length
        }
        var from = start
        var to = endOld
        var widened = false
        for (t in tokens) {
            val overlaps = from < t.last + 1 && to > t.first
            val whole = from <= t.first && to >= t.last + 1
            if (overlaps && !whole) {
                from = minOf(from, t.first); to = maxOf(to, t.last + 1); widened = true
            }
        }
        if (!widened) return null
        return (old.substring(0, from) + inserted + old.substring(to)) to from + inserted.length
    }

    /** Token spans in [text], for drawing them as chips. */
    fun tokenRanges(text: String): List<IntRange> = TOKEN.findAll(text).map { it.range }.toList()

    private fun longInsert(old: String, new: String, cursor: Int? = null): Pair<Int, String>? {
        if (new.length <= old.length) return null
        if (cursor != null) {
            val start = cursor - (new.length - old.length)
            if (start >= 0 && cursor <= new.length && new.startsWith(old.substring(0, start)) && new.endsWith(old.substring(start))) {
                val inserted = new.substring(start, cursor)
                return if (isLong(inserted)) start to inserted else null
            }
        }
        var start = 0
        while (start < old.length && old[start] == new[start]) start++
        var endOld = old.length
        var endNew = new.length
        while (endOld > start && endNew > start && old[endOld - 1] == new[endNew - 1]) { endOld--; endNew-- }
        if (endOld != start) return null
        val inserted = new.substring(start, endNew)
        return if (isLong(inserted)) start to inserted else null
    }

    private fun trimNewlines(text: String) = text.trim('\n', '\r')
}
