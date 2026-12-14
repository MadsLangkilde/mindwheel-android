package dk.langkilde.mindwheel.remote

/** Where a link in a reply opens: ask each time, the app's own viewer, or the phone's default browser. */
enum class OpenLinks(val id: String, val title: String) {
    ASK("ask", "Ask"),
    APP("app", "In the app"),
    BROWSER("browser", "In the browser");

    companion object {
        fun of(id: String?): OpenLinks = entries.firstOrNull { it.id == id } ?: ASK

        /**
         * What to call the phone's default browser: its [label] as the system resolves `https` links, or "Browser"
         * when there is none or the system would ask (its chooser, [packageName] `android`, answers instead).
         */
        fun browserName(label: String?, packageName: String?): String =
            label?.trim()?.takeIf { it.isNotEmpty() && packageName != null && packageName != "android" } ?: "Browser"
    }
}

/** What fetched bytes are, by their first bytes, since sites often send pictures with the wrong type or none. */
enum class Sniffed { PNG, JPEG, GIF, WEBP, BMP, SVG, HTML, UNKNOWN;

    val isRaster get() = this == PNG || this == JPEG || this == GIF || this == WEBP || this == BMP

    companion object {
        fun of(bytes: ByteArray, contentType: String? = null): Sniffed {
            fun at(i: Int) = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1
            fun ascii(from: Int, s: String) = s.indices.all { at(from + it) == s[it].code }
            when {
                at(0) == 0x89 && ascii(1, "PNG") -> return PNG
                at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF -> return JPEG
                ascii(0, "GIF8") -> return GIF
                ascii(0, "RIFF") && ascii(8, "WEBP") -> return WEBP
                ascii(0, "BM") && bytes.size > 26 -> return BMP
            }
            val head = String(bytes, 0, minOf(bytes.size, 1024), Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t').lowercase()
            return when {
                head.startsWith("<svg") || ("<svg" in head && "<html" !in head && "<body" !in head) -> SVG
                head.startsWith("<!doctype html") || head.startsWith("<html") || "<head" in head || "<body" in head -> HTML
                contentType?.lowercase()?.contains("svg") == true -> SVG
                else -> UNKNOWN
            }
        }
    }
}
