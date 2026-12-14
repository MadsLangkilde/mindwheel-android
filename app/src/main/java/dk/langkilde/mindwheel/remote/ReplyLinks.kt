package dk.langkilde.mindwheel.remote

import java.net.URI
import java.net.URLDecoder

/** How the phone's viewer shows a link: a picture to zoom, a video to play, or a web page. */
enum class LinkKind { IMAGE, VIDEO, PAGE }

/** A web link in a reply the phone can show itself: where it goes, what to call it, and what it is. */
data class ReplyLink(val url: String, val title: String, val kind: LinkKind)

/**
 * A file a reply names on the Mac (`/Users/…/a.png`, `~/…/b.html`): the phone can't fetch it from a Mac without
 * previews. [title] is what the reply calls it, when it says.
 */
data class MacFile(val path: String, val name: String, val title: String? = null)

/** A reply's links and Mac files, in the order the reply has them, each once. */
data class LinkSet(val links: List<ReplyLink>, val files: List<MacFile>) {
    val isEmpty get() = links.isEmpty() && files.isEmpty()
}

/**
 * The things a reply points at that the user may want to look at, for when the Mac sent no `previews` (an older
 * MindWheel, or a reply that only links): Markdown links and images, `<…>` links and bare http(s) URLs, each with a
 * title (the link's text, a label before a bare URL, else the file or site name) and a [LinkKind]; and paths of
 * viewable files on the Mac. A ```previews block (`Title | path or URL`) counts too; ```choices blocks and code in a
 * programming language don't.
 */
object ReplyLinks {
    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "svg")
    private val VIDEO_EXTENSIONS = setOf("mp4", "webm")
    /** What a Mac file must be for a preview to make sense; other paths in a reply are code talk. */
    private val VIEWABLE_FILES = IMAGE_EXTENSIONS + VIDEO_EXTENSIONS + setOf("mov", "html", "htm", "pdf")
    private val IMAGE_HOSTS = setOf(
        "i.imgur.com", "images.unsplash.com", "pbs.twimg.com", "i.redd.it", "media.giphy.com", "placehold.co",
        "picsum.photos", "via.placeholder.com", "user-images.githubusercontent.com",
        "private-user-images.githubusercontent.com", "lh3.googleusercontent.com",
    )
    /** Code fences whose lines are read like text: no language, or plain text. */
    private val TEXT_FENCES = setOf(null, "text", "txt", "plain", "plaintext", "md", "markdown")

    private val fence = Regex("^\\s*```")
    private val markdownLink = Regex("(!?)\\[([^\\]]*)\\]\\(\\s*<?([^)\\s>]+)>?(?:\\s+\"[^\"]*\")?\\s*\\)")
    private val angleLink = Regex("<(https?://[^>\\s]+)>")
    private val bareUrl = Regex("https?://[^\\s<>\"'`\\[\\]{}|\\\\^]+", RegexOption.IGNORE_CASE)
    private val filePath = Regex("(?<![\\w:/.~])(?:file://)?(~?/[^\\s`'\"<>()\\[\\]|,;*]+)")
    private val codeSpan = Regex("`([^`]+)`")

    fun of(markdown: String): LinkSet {
        val links = linkedMapOf<String, Pair<ReplyLink, Boolean>>()
        val files = linkedMapOf<String, MacFile>()
        fun addLink(url: String, title: String?, image: Boolean) {
            val known = links[url]
            val named = !title.isNullOrBlank()
            if (known != null && (known.second || !named)) return
            val kind = if (known != null) known.first.kind else kind(url, image)
            links[url] = ReplyLink(url, if (named) title else fallbackTitle(url), kind) to named
        }
        fun addFile(raw: String, title: String?, listed: Boolean = false) {
            val path = raw.removePrefix("file://").trim().trimEnd('.', ',', ';', ':', '!', '?')
            if (!listed && extension(path) !in VIEWABLE_FILES) return
            val name = path.substringAfterLast('/')
            if (name.isEmpty()) return
            val known = files[path]
            if (known == null || (known.title == null && !title.isNullOrBlank())) files[path] = MacFile(path, name, title?.takeIf { it.isNotBlank() })
        }

        val lines = markdown.replace("\r\n", "\n").split("\n")
        var i = 0
        while (i < lines.size) {
            if (!fence.containsMatchIn(lines[i])) {
                readLine(lines[i], ::addLink) { path, title -> addFile(path, title) }
                i++
                continue
            }
            val kind = lines[i].trim().removePrefix("```").trim().lowercase().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotEmpty() }
            var end = i + 1
            while (end < lines.size && !fence.containsMatchIn(lines[end])) end++
            val body = lines.subList(i + 1, minOf(end, lines.size))
            when (kind) {
                "previews", "preview" -> body.forEach { line -> previewLine(line)?.let { (title, target) ->
                    if (isWebUrl(target)) addLink(target, title, false) else addFile(target, title, true)
                } }
                in TEXT_FENCES -> body.forEach { line -> readLine(line, ::addLink) { path, title -> addFile(path, title) } }
                else -> Unit
            }
            i = end + 1
        }
        return LinkSet(links.values.map { it.first }, files.values.toList())
    }

    private fun readLine(line: String, addLink: (String, String?, Boolean) -> Unit, addFile: (String, String?) -> Unit) {
        val taken = mutableListOf<IntRange>()
        fun free(r: IntRange) = taken.none { it.first <= r.last && r.first <= it.last }

        for (m in markdownLink.findAll(line)) {
            taken += m.range
            val image = m.groupValues[1] == "!"
            val text = plain(m.groupValues[2])
            val target = m.groupValues[3]
            val title = text.takeIf { it.isNotEmpty() && !isWebUrl(it) }
            when {
                isWebUrl(target) -> addLink(target, title, image)
                target.startsWith("/") || target.startsWith("~/") || target.startsWith("file://") -> addFile(target, title)
            }
        }
        for (m in angleLink.findAll(line)) if (free(m.range)) {
            taken += m.range
            addLink(m.groupValues[1], label(line, m.range.first, taken), false)
        }
        for (m in bareUrl.findAll(line)) if (free(m.range)) {
            val url = cleanUrl(m.value)
            val range = m.range.first until m.range.first + url.length
            taken += range
            addLink(url, label(line, m.range.first, taken), false)
        }
        for (m in codeSpan.findAll(line)) {
            val inside = m.groupValues[1].trim()
            if ((inside.startsWith("/") || inside.startsWith("~/") || inside.startsWith("file://")) && free(m.range)) {
                taken += m.range
                addFile(inside, label(line, m.range.first, taken))
            }
        }
        for (m in filePath.findAll(line)) if (free(m.range)) {
            taken += m.range
            addFile(m.groupValues[1], label(line, m.range.first, taken))
        }
    }

    /**
     * What the reply calls the thing at [at]: the words before it on the line, back to the previous link, when they
     * read as a label ("- **Rounded**: https://…", "Flat — https://…", "Outline (https://…)").
     */
    private fun label(line: String, at: Int, taken: List<IntRange>): String? {
        val from = taken.filter { it.last < at }.maxOfOrNull { it.last + 1 } ?: 0
        var before = line.substring(from, at)
        before = before.replace(Regex("^\\s*(?:[-*+•]|\\d{1,3}[.)])\\s+"), "")
        val trimmed = before.trimEnd()
        val separated = trimmed.isNotEmpty() && trimmed.last() in ":-–—|(=>"
        val core = trimmed.trimEnd(':', '-', '–', '—', '|', '(', '=', '>', ' ')
        val emphasised = Regex("^(\\*\\*|__|`)(.+)\\1$").matches(core.trim())
        if (!separated && !emphasised) return null
        val text = plain(core).replace(Regex("^[\\s,;.]*(?:(?:and|or)\\b)?[\\s,;.]*", RegexOption.IGNORE_CASE), "")
        return text.takeIf { it.isNotEmpty() && it.length <= 60 }
    }

    private fun plain(s: String) = s.replace("**", "").replace("__", "").replace("`", "").trim().trim('"', '“', '”')

    /** A ```previews line as (title, path or URL); a bare path is titled by its file name. */
    private fun previewLine(raw: String): Pair<String?, String>? {
        var line = raw.trim()
        for (marker in listOf("- ", "* ", "• ")) if (line.startsWith(marker)) line = line.removePrefix(marker)
        if (line.isEmpty()) return null
        val parts = line.split("|").map { it.trim() }
        val target = (if (parts.size > 1) parts.drop(1).joinToString("|") else parts[0]).trim(' ', '`', '"', '\'')
        if (target.isEmpty()) return null
        return parts[0].takeIf { parts.size > 1 && it.isNotEmpty() } to target
    }

    /** A bare URL without what ends the sentence around it: trailing punctuation, and a ")" it doesn't open. */
    fun cleanUrl(raw: String): String {
        var url = raw
        while (url.isNotEmpty()) {
            val last = url.last()
            url = when {
                last in ".,;:!?*_~'\"" -> url.dropLast(1)
                last == ')' && url.count { it == '(' } < url.count { it == ')' } -> url.dropLast(1)
                else -> return url
            }
        }
        return url
    }

    fun isWebUrl(s: String) = s.startsWith("http://", ignoreCase = true) || s.startsWith("https://", ignoreCase = true)

    /** What [url] is: by its file extension, then a Markdown image ([image]) or a host that only serves pictures. */
    fun kind(url: String, image: Boolean = false): LinkKind {
        val ext = extension(path(url))
        return when {
            ext in IMAGE_EXTENSIONS -> LinkKind.IMAGE
            ext in VIDEO_EXTENSIONS -> LinkKind.VIDEO
            image -> LinkKind.IMAGE
            host(url) in IMAGE_HOSTS -> LinkKind.IMAGE
            host(url) == "github.com" && path(url).startsWith("/user-attachments/assets/") -> LinkKind.IMAGE
            else -> LinkKind.PAGE
        }
    }

    /**
     * Where the file behind a picture link is, for links to a site's page about the file rather than the file:
     * GitHub's `blob` pages (the raw file), Dropbox shares (`raw=1`) and Google Drive files (the file's view URL).
     * Anything else is [url] as it is.
     */
    fun directUrl(url: String): String {
        val u = uri(url) ?: return url
        val host = host(url)
        val segments = u.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        return when {
            host == "github.com" && segments.size >= 5 && segments[2] == "blob" ->
                "https://raw.githubusercontent.com/" + (listOf(segments[0], segments[1]) + segments.drop(3)).joinToString("/")
            host == "dropbox.com" || host.endsWith(".dropbox.com") -> {
                val query = u.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() && !it.startsWith("dl=") && !it.startsWith("raw=") }
                url.substringBefore('?').substringBefore('#') + "?" + (query + "raw=1").joinToString("&")
            }
            host == "drive.google.com" && segments.size >= 3 && segments[0] == "file" && segments[1] == "d" ->
                "https://drive.google.com/uc?export=view&id=" + segments[2]
            else -> url
        }
    }

    /** A title for a link the reply doesn't name: its file name when it has one, a Figma file's name, else the site. */
    fun fallbackTitle(url: String): String {
        val host = host(url)
        val segments = path(url).split('/').filter { it.isNotEmpty() }.map(::decode)
        val last = segments.lastOrNull()
        if (last != null && extension(last).isNotEmpty() && extension(last) !in setOf("php", "aspx", "jsp")) return last
        if (host.endsWith("figma.com") && segments.size >= 3 && segments[0] in setOf("file", "design", "proto", "board", "slides")) {
            return segments[2].replace('-', ' ').trim().ifEmpty { "Figma" }
        }
        return host.ifEmpty { url }
    }

    /**
     * The option of [options] a link titled [title] (at [url]) shows: the one its title or file name is, or else
     * the longest one either contains (case aside). Null when none does.
     */
    fun optionFor(title: String, url: String?, options: List<ChoiceOption>): ChoiceOption? {
        val names = listOfNotNull(title, url?.let { stem(decode(path(it).substringAfterLast('/'))) })
            .map(::norm).filter { it.isNotEmpty() }.distinct()
        var best: ChoiceOption? = null
        var score = 0
        for (o in options) {
            val label = norm(o.label)
            if (label.isEmpty()) continue
            for (n in names) {
                val s = when {
                    n == label -> 1_000
                    label.length >= 3 && contains(n, label) -> label.length
                    n.length >= 3 && contains(label, n) -> n.length
                    else -> 0
                }
                if (s > score) { score = s; best = o }
            }
        }
        return best
    }

    /** The option a file on the Mac shows, by the reply's title for it or its file name. */
    fun optionFor(file: MacFile, options: List<ChoiceOption>): ChoiceOption? =
        optionFor(file.title ?: stem(file.name), null, options) ?: optionFor(stem(file.name), null, options)

    /** The options a reply asks to choose from: its trailing ```choices block, else its last one. */
    fun choicesOf(markdown: String): ReplyPart.Choices? =
        ReplyParts.trailing(markdown) ?: ReplyParts.parse(markdown).filterIsInstance<ReplyPart.Choices>().lastOrNull()

    /** Whole words only, so "Red" isn't found in "Redesign". */
    private fun contains(text: String, word: String) = Regex("(^|\\W)" + Regex.escape(word) + "($|\\W)").containsMatchIn(text)

    private fun norm(s: String) = s.lowercase()
        .replace(Regex("[*`\"“”‘’]"), "")
        .replace(Regex("[-_]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim().trimEnd('.', ':', '!', '?')

    private fun stem(name: String) = name.substringBeforeLast('.', name)

    private fun extension(path: String): String {
        val name = path.substringAfterLast('/')
        return if ('.' in name) name.substringAfterLast('.').lowercase() else ""
    }

    private fun uri(url: String): URI? = runCatching { URI(url.replace(" ", "%20")) }.getOrNull()

    private fun host(url: String) = (uri(url)?.host ?: url.substringAfter("://").substringBefore('/').substringBefore('?'))
        .lowercase().removePrefix("www.")

    private fun path(url: String): String = uri(url)?.rawPath
        ?: if (isWebUrl(url)) "/" + url.substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#') else url

    private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
}
