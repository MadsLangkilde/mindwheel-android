package dk.langkilde.mindwheel.remote

/** One option of a ```choices block: its text without "(Recommended)", and whether Claude recommends it. */
data class ChoiceOption(val label: String, val recommended: Boolean)

/** What a reply shows of its options to look at; see [ReplyParts.previewsOf]. */
sealed interface ReplyPreviews {
    /** The Mac made a slideshow of them: open it in the preview web view. */
    data class Slideshow(val previews: ChatPreviews) : ReplyPreviews

    /**
     * The Mac sent no `previews`, so the phone shows what the reply links to itself ([links], in its own viewer) and
     * names the [files] on the Mac it can't fetch. [macTooOld]: the reply has a ```previews block, so the Mac's
     * MindWheel is too old to serve them.
     */
    data class Links(val links: List<ReplyLink>, val files: List<MacFile>, val macTooOld: Boolean) : ReplyPreviews
}

/**
 * Which reply's question waits on the user. A Mac with the `asking` feature names it ([follows]; [at] is its index in
 * the items at hand, null when nothing waits). An older one doesn't ([LAST]): then it is the last reply.
 */
data class Asking(val follows: Boolean, val at: Int? = null) {
    companion object {
        val LAST = Asking(false)

        fun of(follows: Boolean, at: Int?): Asking = if (follows) Asking(true, at) else LAST
    }
}

/** A Claude reply cut into what the phone draws differently: Markdown text, and the options to answer with. */
sealed interface ReplyPart {
    data class Text(val markdown: String) : ReplyPart

    /** A ```choices block (```choices multi: several answers), or a ```strategy block of strategy slugs. */
    data class Choices(val multi: Boolean, val options: List<ChoiceOption>, val strategies: Boolean = false) : ReplyPart

    /**
     * A ```capture block: pages Claude asks the user to open on the phone, where they are signed in, and share with
     * the session (`session.capture`).
     */
    data class Capture(val urls: List<String>) : ReplyPart
}

/**
 * Claude asks the user with a fenced ```choices block, one option per line, the recommended one first and marked
 * "(Recommended)"; the Mac shows them as buttons (`MarkdownBlocks` in the kb repo). This is the phone's reading of
 * the same text, as `session.get` sends it. A ```previews block (`title | path` per line) is for the Mac: the phone
 * shows the previews from the item's `previews`, so the block itself is left out. A ```capture block (one URL per
 * line) becomes the pages to open and share.
 */
object ReplyParts {
    private val fence = Regex("^\\s*```")

    fun parse(markdown: String): List<ReplyPart> {
        val parts = mutableListOf<ReplyPart>()
        val text = mutableListOf<String>()
        fun flush() {
            val t = text.joinToString("\n").trim('\n')
            if (t.isNotBlank()) parts += ReplyPart.Text(t)
            text.clear()
        }
        val lines = markdown.replace("\r\n", "\n").split("\n")
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (!fence.containsMatchIn(line)) { text += line; i++; continue }
            val words = line.trim().removePrefix("```").trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            var end = i + 1
            while (end < lines.size && !fence.containsMatchIn(lines[end])) end++
            val body = lines.subList(i + 1, minOf(end, lines.size))
            val kind = words.firstOrNull()
            if (kind == "choices" || kind == "strategy" || kind == "strategies") {
                val options = body.map(::option).filter { it.label.isNotEmpty() }
                if (options.isNotEmpty()) {
                    flush()
                    parts += ReplyPart.Choices(multi = kind == "choices" && "multi" in words, options = options, strategies = kind != "choices")
                }
            } else if (kind == "capture") {
                val urls = captureUrls(body)
                if (urls.isNotEmpty()) {
                    flush()
                    parts += ReplyPart.Capture(urls)
                }
            } else if (kind != "previews" && kind != "preview") {
                text += lines.subList(i, minOf(end + 1, lines.size))
            }
            i = end + 1
        }
        flush()
        return parts
    }

    /**
     * What a reply shows of the things it asks the user to look at: the Mac's slideshow when the item carries
     * `previews` (whether or not the reply also has choices, and on older replies too); without it, the links the
     * reply has, for the phone's own viewer, and the files on the Mac it names, which a Mac with previews would serve
     * (a ```previews block without `previews` says the Mac's MindWheel is older than the phone). Null for everything
     * else.
     */
    fun previewsOf(item: ChatItem): ReplyPreviews? {
        if (item.role != "assistant") return null
        item.previews?.let { return ReplyPreviews.Slideshow(it) }
        val found = ReplyLinks.of(item.text)
        val block = previewBlocks(item.text) != null
        if (found.isEmpty && !block) return null
        return ReplyPreviews.Links(found.links, found.files, macTooOld = block)
    }

    /** The titles in a reply's ```previews blocks (`Title | path`, or a bare path titled by its file name); null without one. */
    fun previewBlocks(markdown: String): List<String>? {
        val lines = markdown.replace("\r\n", "\n").split("\n")
        val titles = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            if (!fence.containsMatchIn(lines[i])) { i++; continue }
            val kind = lines[i].trim().removePrefix("```").trim().lowercase().split(Regex("\\s+")).firstOrNull()
            var end = i + 1
            while (end < lines.size && !fence.containsMatchIn(lines[end])) end++
            if (kind == "previews" || kind == "preview") titles += lines.subList(i + 1, minOf(end, lines.size)).mapNotNull(::previewTitle)
            i = end + 1
        }
        return titles.takeIf { it.isNotEmpty() }
    }

    /** The web addresses of a ```capture block's lines, each once: bullets, backticks and `<…>` taken off. */
    fun captureUrls(lines: List<String>): List<String> = lines.map { raw ->
        cleanOption(raw).trim().trim('`', '<', '>', '"', '\'').trim()
    }.filter { ReplyLinks.isWebUrl(it) && it.none(Char::isWhitespace) }.distinct()

    private fun previewTitle(raw: String): String? {
        var line = raw.trim()
        for (marker in listOf("- ", "* ", "• ")) if (line.startsWith(marker)) line = line.removePrefix(marker)
        if (line.isEmpty()) return null
        val parts = line.split("|").map { it.trim() }
        val path = (if (parts.size > 1) parts.drop(1).joinToString("|") else parts[0]).trim(' ', '`', '"', '\'')
        if (path.isEmpty()) return null
        return parts[0].takeIf { parts.size > 1 && it.isNotEmpty() } ?: path.substringAfterLast('/')
    }

    /**
     * The options of a reply that ends by asking: its last choices block, with only plain paragraphs after it (as the
     * Mac's `trailingChoices`). Null when the reply doesn't end with one.
     */
    fun trailing(markdown: String): ReplyPart.Choices? {
        val parts = parse(markdown)
        val at = parts.indexOfLast { it is ReplyPart.Choices }
        if (at < 0) return null
        val after = parts.drop(at + 1).filterIsInstance<ReplyPart.Text>().flatMap { it.markdown.lines() }
        return if (after.all(::isPlainLine)) parts[at] as ReplyPart.Choices else null
    }

    private fun isPlainLine(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty()) return true
        return !(t.startsWith("#") || t.startsWith("```") || t.startsWith("|") || t.startsWith(">") ||
            t == "---" || t == "***" || t == "___" || Regex("^([-*+]|\\d{1,3}[.)])\\s").containsMatchIn(t))
    }

    fun option(line: String): ChoiceOption {
        val clean = cleanOption(line)
        val recommended = clean.contains("(recommended)", ignoreCase = true)
        val label = clean.replace(Regex("\\(recommended\\)", RegexOption.IGNORE_CASE), "").replace(Regex("\\s{2,}"), " ").trim()
        return ChoiceOption(label, recommended)
    }

    /** "- [ ] a", "* a", "• a", "1. a" and "2) a" are all "a". */
    fun cleanOption(line: String): String {
        var t = line.trim()
        for (prefix in listOf("- [ ] ", "- ", "* ", "• ")) {
            if (t.startsWith(prefix)) { t = t.removePrefix(prefix); break }
        }
        val digits = t.takeWhile { it.isDigit() }
        if (digits.isNotEmpty() && t.length > digits.length && (t[digits.length] == '.' || t[digits.length] == ')')) {
            t = t.substring(digits.length + 1).trim()
        }
        return t
    }

    /** What a tap sends: the option itself; a strategy as the Mac words it. */
    fun answer(choices: ReplyPart.Choices, picked: List<ChoiceOption>): String = when {
        choices.strategies -> picked.firstOrNull()?.let { o ->
            if (o.label.equals("No strategy", ignoreCase = true)) "No strategy." else "Use the “${o.label}” strategy (${o.label})."
        } ?: "No strategy."
        else -> picked.joinToString(", ") { it.label }
    }

    /** A reply as a dismissed question keeps it: its words, then its options as plain lines. */
    fun condensed(markdown: String): String = parse(markdown).joinToString("\n") { part ->
        when (part) {
            is ReplyPart.Text -> part.markdown.trim()
            is ReplyPart.Choices -> part.options.joinToString("\n") { "• " + it.label }
            is ReplyPart.Capture -> part.urls.joinToString("\n")
        }
    }.trim()

    /**
     * The reply the session waits on the user for, with or without options. A Mac that names it ([asking]) says which;
     * it stays answerable while Claude goes on by itself, until someone writes to Claude. Before that, it is the last
     * reply, when it is the last thing in the session (steps and app notes aside) and the session isn't working.
     */
    fun waitingIndex(items: List<ChatItem>, busy: Boolean, asking: Asking = Asking.LAST): Int? {
        if (asking.follows) {
            val at = asking.at ?: return null
            val reply = items.getOrNull(at) ?: return null
            if (reply.role != "assistant" || reply.pending) return null
            return at.takeIf { items.drop(at + 1).none { it.role == "user" || it.role == "error" } }
        }
        if (busy) return null
        val at = items.indexOfLast { it.role != "tool" && it.role != "status" }
        if (at < 0) return null
        val last = items[at]
        return at.takeIf { last.role == "assistant" && !last.pending }
    }

    /** The previews of the reply the session waits on the user for, when it has some. */
    fun waitingPreviews(items: List<ChatItem>, busy: Boolean = false, asking: Asking = Asking.LAST): ChatPreviews? =
        waitingIndex(items, busy, asking)?.let { items[it].previews }

    /**
     * `session.get`'s `since` for the last [tail] of a session's [count] items: enough to find the reply it waits on,
     * and back to [asking] when the Mac names an earlier one.
     */
    fun tailSince(count: Int, tail: Int = 12, asking: Int? = null): Int =
        minOf((count - tail).coerceAtLeast(0), asking ?: Int.MAX_VALUE)

    /**
     * Which message's options can be answered now: the reply the session waits on ([waitingIndex]), when it ends with
     * options. Other replies' options are history, and so are its own when the Mac says the user has left that
     * question behind ([leftBehind]).
     */
    fun activeIndex(items: List<ChatItem>, busy: Boolean, leftBehind: Boolean = false, asking: Asking = Asking.LAST): Int? {
        if (leftBehind) return null
        val at = waitingIndex(items, busy, asking) ?: return null
        return at.takeIf { trailing(items[it].text) != null }
    }
}
