package dk.langkilde.mindwheel.delivery

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How a test build is named on Test, so builds of the same app can be told apart. */
object BuildLabel {
    /**
     * "Build 12 · today 14:32", or "Build 12 · 1 Dec 14:32" on another day (with the year when it isn't this one).
     * Without a number only the time; null when there is neither.
     */
    fun of(number: Int?, created: Double?, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String? {
        val time = created?.let { s ->
            val at = Instant.ofEpochMilli((s * 1000).toLong()).atZone(zone)
            val today = now.atZone(zone).toLocalDate()
            val pattern = when {
                at.toLocalDate() == today -> "'today' HH:mm"
                at.year == today.year -> "d MMM HH:mm"
                else -> "d MMM yyyy HH:mm"
            }
            DateTimeFormatter.ofPattern(pattern, Locale.UK).format(at)
        }
        val build = number?.let { "Build $it" }
        return listOfNotNull(build, time).joinToString(" · ").ifEmpty { null }
    }

    /** "Version 1.4.0 · code 52", or whichever of the two is known; null with neither. */
    fun version(name: String?, code: String?): String? =
        listOfNotNull(name?.let { "Version $it" }, code?.let { "code $it" }).joinToString(" · ").ifEmpty { null }
}
