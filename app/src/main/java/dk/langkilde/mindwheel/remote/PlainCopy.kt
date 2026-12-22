package dk.langkilde.mindwheel.remote

/** One item of a Markdown list: [marker] is "•" for a bullet, "N." for a numbered one, "" for a bulleted checkbox. */
data class MarkdownListItem(val indent: Int, val marker: String, val checked: Boolean?, val text: String)

/** A stretch of a reply's Markdown text: lists, tables and code are drawn apart from the prose, each with a copy button. */
sealed interface MarkdownRun {
    data class Prose(val markdown: String) : MarkdownRun

    /** Consecutive list items, nested ones included; blank lines between them don't end the list. */
    data class Items(val items: List<MarkdownListItem>) : MarkdownRun

    data class Table(val header: List<String>, val rows: List<List<String>>) : MarkdownRun

    data class Code(val language: String, val code: String) : MarkdownRun
}

/** Cuts Markdown into [MarkdownRun]s with the same rules as the Mac's `MarkdownBlocks`. */
object MarkdownRuns {
    fun split(markdown: String): List<MarkdownRun> {
        val lines = markdown.replace("\r\n", "\n").split("\n")
        val out = mutableListOf<MarkdownRun>()
        val prose = mutableListOf<String>()
        val items = mutableListOf<MarkdownListItem>()
        fun flushProse() {
            val text = prose.joinToString("\n").trim('\n')
            if (text.isNotBlank()) out += MarkdownRun.Prose(text)
            prose.clear()
        }
        fun flushItems() {
            if (items.isNotEmpty()) out += MarkdownRun.Items(items.toList())
            items.clear()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val t = line.trim()
            when {
                t.startsWith("```") -> {
                    flushProse(); flushItems()
                    val body = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) body += lines[i++]
                    i++
                    out += MarkdownRun.Code(t.drop(3).trim(), body.joinToString("\n"))
                    continue
                }
                t.isEmpty() -> {
                    if (items.isNotEmpty()) {
                        var j = i
                        while (j < lines.size && lines[j].isBlank()) j++
                        if (j < lines.size && listItem(lines[j]) != null) { i = j; continue }
                        flushItems()
                    }
                    prose += line
                }
                t.startsWith("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1]) -> {
                    flushProse(); flushItems()
                    val header = cells(t)
                    val rows = mutableListOf<List<String>>()
                    i += 2
                    while (i < lines.size && lines[i].trim().startsWith("|")) rows += cells(lines[i++].trim())
                    out += MarkdownRun.Table(header, rows)
                    continue
                }
                else -> {
                    val item = listItem(line)
                    if (item == null) {
                        flushItems()
                        prose += line
                    } else {
                        flushProse()
                        var text = item.text
                        i++
                        while (i < lines.size) {
                            val next = lines[i]
                            val nt = next.trim()
                            if (nt.isEmpty() || listItem(next) != null || isHeading(nt) || nt.startsWith("```") ||
                                !(next.startsWith("  ") || next.startsWith("\t"))) break
                            text += " $nt"
                            i++
                        }
                        items += item.copy(text = text)
                        continue
                    }
                }
            }
            i++
        }
        flushProse(); flushItems()
        return out
    }

    fun listItem(line: String): MarkdownListItem? {
        val leading = line.takeWhile { it == ' ' || it == '\t' }
        val indent = leading.sumOf { if (it == '\t') 4 else 1 } / 2
        val t = line.drop(leading.length)
        var marker: String
        var rest: String
        if (t.length >= 2 && t[0] in "-*+" && t[1] == ' ') {
            marker = "•"
            rest = t.drop(2)
        } else {
            val digits = t.takeWhile { it.isDigit() }
            if (digits.isEmpty() || digits.length >= 4) return null
            val after = t.drop(digits.length)
            if (after.length < 2 || after[0] !in ".)" || after[1] != ' ') return null
            marker = "$digits."
            rest = after.drop(2)
        }
        var checked: Boolean? = null
        if (rest.startsWith("[ ] ")) { checked = false; rest = rest.drop(4) }
        else if (rest.startsWith("[x] ") || rest.startsWith("[X] ")) { checked = true; rest = rest.drop(4) }
        if (checked != null && marker == "•") marker = ""
        return MarkdownListItem(indent, marker, checked, rest.trim())
    }

    fun isHeading(t: String): Boolean {
        val hashes = t.takeWhile { it == '#' }.length
        return hashes in 1..6 && t.getOrNull(hashes) == ' '
    }

    private fun isTableSeparator(line: String): Boolean {
        val t = line.trim()
        return t.startsWith("|") && '-' in t && t.all { it in "|-: " }
    }

    private fun cells(row: String): List<String> = row.removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
}

/**
 * What a copy button puts on the clipboard: Markdown as simple text, as on the Mac (`PlainCopy` in KBCore). Lists keep
 * their dashes and numbers, a table becomes tab-separated rows (they paste into a spreadsheet as cells), and the marks
 * (`**`, `` ` ``, links) go.
 */
object PlainCopy {
    /** A whole reply: list items on lines of their own, other blocks a blank line apart. */
    fun of(markdown: String): String = MarkdownRuns.split(markdown).mapNotNull(::of).filter { it.isNotEmpty() }.joinToString("\n\n")

    fun of(run: MarkdownRun): String? = when (run) {
        is MarkdownRun.Prose -> prose(run.markdown)
        is MarkdownRun.Items -> items(run.items)
        is MarkdownRun.Table -> table(run.header, run.rows)
        is MarkdownRun.Code -> run.code
    }

    fun items(items: List<MarkdownListItem>): String = items.joinToString("\n") { item ->
        val mark = item.checked?.let { if (it) "[x]" else "[ ]" } ?: if (item.marker.firstOrNull()?.isDigit() == true) item.marker else "-"
        "  ".repeat(item.indent) + mark + " " + inline(item.text)
    }

    fun table(header: List<String>, rows: List<List<String>>): String =
        (listOf(header) + rows).joinToString("\n") { row -> row.joinToString("\t") { inline(it) } }

    /** Headings, paragraphs and quotes, each without its marks; rules go. */
    fun prose(markdown: String): String {
        val blocks = mutableListOf<String>()
        val current = mutableListOf<String>()
        var quoting = false
        fun flush() {
            val text = current.joinToString("\n").trim()
            if (text.isNotEmpty()) blocks += inline(text)
            current.clear()
        }
        for (line in markdown.split("\n")) {
            val t = line.trim()
            when {
                t.isEmpty() || t == "---" || t == "***" || t == "___" -> flush()
                MarkdownRuns.isHeading(t) -> { flush(); blocks += inline(t.dropWhile { it == '#' }.trim()) }
                t.startsWith(">") -> {
                    if (!quoting) flush()
                    quoting = true
                    current += t.drop(1).trim()
                    continue
                }
                else -> {
                    if (quoting) flush()
                    current += line
                }
            }
            quoting = false
        }
        flush()
        return blocks.joinToString("\n\n")
    }

    private const val WORD = "\\p{L}\\p{N}_"
    private val link = Regex("""\[([^\]]+)\]\(([^)\s]*)\)""")
    private val code = Regex("`([^`]*)`")
    private val paired = Regex("""(\*\*|__|~~)(?=\S)(.+?)(?<=\S)\1""")
    private val star = Regex("""(?<![$WORD*])\*(?=\S)(.+?)(?<=\S)\*(?![$WORD*])""")
    private val underscore = Regex("""(?<![$WORD])_(?=\S)(.+?)(?<=\S)_(?![$WORD])""")

    /** One line without its marks: a link keeps its text, and its address when that differs. */
    fun inline(text: String): String {
        var s = link.replace(text) { m ->
            val (shown, url) = m.destructured
            if (shown == url || url.isEmpty()) shown else "$shown ($url)"
        }
        s = code.replace(s) { it.groupValues[1] }
        s = paired.replace(s) { it.groupValues[2] }
        s = star.replace(s) { it.groupValues[1] }
        s = underscore.replace(s) { it.groupValues[1] }
        return s
    }
}
