package dk.langkilde.mindwheel.voice

import java.util.Locale

/**
 * The one language speech is recognised and spoken in. The recogniser never detects or switches language by itself:
 * it hears Danish as Danish even when a word sounds Swedish or German. The Mac's `voice.config` language wins when it
 * isn't `auto`; then the phone's own choice in its voice settings; then the first of the phone's preferred languages
 * the recogniser supports.
 */
object VoiceLocale {
    const val AUTO = "auto"

    /** What the phone's voice settings offer: the tag and its name in its own language. */
    val CHOICES = listOf(
        AUTO to "Auto (the phone's language)",
        "da-DK" to "Dansk",
        "en-US" to "English (US)",
        "en-GB" to "English (UK)",
        "de-DE" to "Deutsch",
        "sv-SE" to "Svenska",
        "nb-NO" to "Norsk",
        "fi-FI" to "Suomi",
        "nl-NL" to "Nederlands",
        "fr-FR" to "Français",
        "es-ES" to "Español",
        "it-IT" to "Italiano",
    )

    private val REGIONS = mapOf(
        "da" to "DK", "en" to "US", "de" to "DE", "sv" to "SE", "nb" to "NO", "no" to "NO", "nn" to "NO", "fi" to "FI",
        "nl" to "NL", "fr" to "FR", "es" to "ES", "it" to "IT", "pt" to "PT", "pl" to "PL", "is" to "IS",
    )

    fun isAuto(tag: String?) = tag.isNullOrBlank() || tag == AUTO

    fun title(tag: String?): String = CHOICES.firstOrNull { it.first == (tag?.takeIf { !isAuto(it) } ?: AUTO) }?.second
        ?: Locale.forLanguageTag(tag.orEmpty()).let { it.getDisplayName(it) }

    /**
     * The language to use and, after it, the others to fall back on when the recogniser turns it down. [supported]:
     * tags the recogniser has, when known.
     */
    fun candidates(mac: String?, phone: String?, preferred: List<Locale>, supported: Set<String>? = null): List<Locale> {
        val fixed = listOfNotNull(mac?.takeIf { !isAuto(it) }, phone?.takeIf { !isAuto(it) }).map(Locale::forLanguageTag)
        val device = preferred.map(::withRegion)
        val usable = device.filter { supported == null || it.toLanguageTag() in supported || supported.any { s -> s.startsWith(it.language) } }
        return (fixed + usable + device + Locale.US).distinctBy { it.toLanguageTag() }
    }

    fun pick(mac: String?, phone: String?, preferred: List<Locale>, supported: Set<String>? = null): Locale =
        candidates(mac, phone, preferred, supported).first()

    /** A language as the recogniser wants it: with its country (`da` → `da-DK`). */
    fun withRegion(l: Locale): Locale {
        if (l.country.isNotEmpty()) return Locale.Builder().setLanguage(l.language).setRegion(l.country).build()
        val region = REGIONS[l.language] ?: return l
        return Locale.Builder().setLanguage(l.language).setRegion(region).build()
    }
}

/**
 * When the user's turn ends: after real words, a pause of [pauseMs] with no new ones, however the recogniser cut the
 * utterances meanwhile. Sounds without words don't move it. Times are rounded to a tenth of a second.
 */
class TurnTimer(private val pauseMs: () -> Long, private val now: () -> Long) {
    private var lastWords: Long? = null

    /** When words came last, or null before the first. */
    val lastWordsAt: Long? get() = lastWords

    fun words() { lastWords = now() }

    fun reset() { lastWords = null }

    /** How long is left of the pause from now, never less than a little. */
    fun remaining(): Long {
        val pause = pauseMs()
        val last = lastWords ?: return pause
        val elapsed = (now() - last).coerceAtLeast(0) / 100 * 100
        return (pause - elapsed).coerceAtLeast(MIN_MS)
    }

    companion object {
        const val MIN_MS = 150L
        const val DEFAULT_MS = 2_500L
        val RANGE_MS = 1_000L..5_000L
    }
}
