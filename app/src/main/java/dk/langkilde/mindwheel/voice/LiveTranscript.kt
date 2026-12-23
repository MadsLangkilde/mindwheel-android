package dk.langkilde.mindwheel.voice

/**
 * How much of the voice API's audio has played: pieces play one after another, so what has played follows from how
 * much was queued and when. Gaps in what arrives are gaps in what plays.
 */
class PlaybackClock(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var playsUntil = 0L
    private var started = false

    /** Milliseconds queued since [reset]. */
    var queuedMs = 0L
        private set

    /** [bytes] of 24 kHz 16-bit mono audio were queued to play. */
    fun queued(bytes: Int) {
        val now = clock()
        val ms = bytes / BYTES_PER_MS
        playsUntil = (if (started) maxOf(now, playsUntil) else now) + ms
        started = true
        queuedMs += ms
    }

    /** Milliseconds played since [reset]. */
    fun playedMs(): Long = if (!started) 0 else queuedMs - maxOf(0L, playsUntil - clock())

    /** Whether queued audio still plays. */
    fun playing(): Boolean = started && clock() < playsUntil

    /** The player was emptied: what was queued counts as played. */
    fun cleared() {
        playsUntil = minOf(playsUntil, clock())
    }

    fun reset() {
        playsUntil = 0
        started = false
        queuedMs = 0
    }

    companion object {
        const val BYTES_PER_MS = 48
    }
}

/** A reply's words appear as they are said: as far into the text as its audio has played, whole words at a time. */
object SpokenReveal {
    /**
     * The part of [text] heard after [playedMs] of the [audioMs] that came with it so far. The text and the audio
     * arrive together, so the share of the audio played is about the share of the text said.
     */
    fun visible(text: String, playedMs: Long, audioMs: Long, done: Boolean = false): String {
        if (done && playedMs >= audioMs) return text
        if (audioMs <= 0 || playedMs <= 0) return ""
        val share = (playedMs.toDouble() / audioMs).coerceIn(0.0, 1.0)
        return toWordEnd(text, Math.ceil(text.length * share).toInt())
    }

    /** The phone's own speech: [chars] per second since it began, or the [rangeEnd] its engine reported. */
    fun byTime(text: String, elapsedMs: Long, charsPerSecond: Double, rangeEnd: Int? = null): String {
        if (rangeEnd != null) return toWordEnd(text, rangeEnd)
        return toWordEnd(text, (elapsedMs / 1000.0 * charsPerSecond).toInt())
    }

    /** [text] up to the end of the word at [chars]. */
    fun toWordEnd(text: String, chars: Int): String {
        if (chars <= 0) return ""
        if (chars >= text.length) return text
        var end = chars
        while (end < text.length && !text[end].isWhitespace()) end++
        return text.substring(0, end).trimEnd()
    }

    /** About how fast the phone's voice speaks at [rate] (1 = normal), in characters per second. */
    fun phoneCharsPerSecond(rate: Float): Double = 14.5 * rate.coerceIn(0.5f, 2f)
}

/** One line of the live transcript: what the user said, or what was said back, as people say it. */
data class LiveLine(val user: Boolean, val text: String, val live: Boolean = false, val key: Long = 0)

/** The live voice overlay's transcript: only what was said out loud, the newest last. */
object LiveTranscript {
    const val KEEP = 8

    /**
     * From live voice through the Mac's voice API: the user's words and the replies, without the phone's own notes,
     * errors and cards. The reply being said shows as far as it has been heard ([heard]); the user's words still
     * coming in ([partial]) close it.
     */
    fun of(bubbles: List<Bubble>, partial: String, heard: (Bubble) -> String = { it.text }): List<LiveLine> {
        val lines = bubbles.mapNotNull { b ->
            when {
                b.role == "user" -> LiveLine(true, b.text.trim(), live = !b.final, key = b.at)
                b.role == "assistant" || b.role.startsWith("assistant:") -> LiveLine(false, heard(b).trim(), live = !b.final, key = b.at)
                else -> null
            }
        }.filter { it.text.isNotEmpty() }
        val talking = partial.trim().takeIf { it.isNotEmpty() && lines.none { l -> l.user && l.live } }
            ?.let { listOf(LiveLine(true, it, live = true, key = Long.MAX_VALUE)) }.orEmpty()
        return (lines + talking).takeLast(KEEP)
    }

    /** A line said, onto the [lines] of the phone's own live chat: what follows the same side joins its line. */
    fun add(lines: List<LiveLine>, user: Boolean, text: String, key: Long): List<LiveLine> {
        val t = text.trim()
        if (t.isEmpty()) return lines
        val last = lines.lastOrNull()
        val joined = if (last != null && last.user == user) lines.dropLast(1) + last.copy(text = last.text + " " + t)
        else lines + LiveLine(user, t, key = key)
        return joined.takeLast(KEEP)
    }
}
