package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/**
 * Where a session is in its work (`progress` on a session, Macs with the `progress` feature): the steps of the whole
 * job, the one it is on ([current], an index into [steps]), what it does [now] and what comes [next]. The Mac works it
 * out as the session goes; the phone shows it in one line at the top of the session and never in the conversation.
 */
data class SessionProgress(
    val steps: List<String>,
    val current: Int,
    val now: String,
    val next: String?,
    val done: Boolean,
) {
    enum class Step { DONE, CURRENT, LATER }

    fun stateOf(index: Int): Step = when {
        done || index < current -> Step.DONE
        index == current -> Step.CURRENT
        else -> Step.LATER
    }

    /** "Step 2 of 6 · Write the tests", or "Done · 6 steps". */
    val headline: String
        get() = if (done) "Done · ${steps.size} steps"
        else "Step ${minOf(current + 1, steps.size)} of ${steps.size} · ${steps[current]}"

    /** "Now: Running the tests · Next: Open a pull request" (`Last:` while it doesn't work); empty once done. */
    fun detail(working: Boolean): String {
        if (done) return ""
        return listOfNotNull(
            now.takeIf { it.isNotEmpty() }?.let { (if (working) "Now: " else "Last: ") + it },
            next?.let { "Next: $it" },
        ).joinToString(" · ")
    }

    companion object {
        fun parse(o: JsonObject?): SessionProgress? {
            if (o == null) return null
            val steps = o.strings("steps").map { it.trim() }.filter { it.isNotEmpty() }
            if (steps.size < 2) return null
            return SessionProgress(
                steps = steps,
                current = (o.int("current") ?: 0).coerceIn(0, steps.size - 1),
                now = o.string("now")?.trim().orEmpty(),
                next = o.string("next")?.trim()?.takeIf { it.isNotEmpty() },
                done = o.bool("done") == true,
            )
        }
    }
}
