package dk.langkilde.mindwheel.voice

/**
 * What a voice conversation shows about where it is. The engines change state faster than reads well (the voice API
 * can go thinking, listening, speaking within a few hundred milliseconds), so a new state must last [HOLD_MS] before it
 * shows, except the ones the user must see at once.
 */
object PhaseDisplay {
    const val HOLD_MS = 250L

    enum class Kind { IDLE, STARTING, LISTENING, THINKING, SPEAKING, PAUSED, OTHER }

    /** A phase as [VoiceConversation] or the Mac's `voice.state` words it ("Listening", "thinking"…). */
    fun kind(phase: String): Kind {
        val p = phase.trim().lowercase()
        return when {
            p.startsWith("listen") -> Kind.LISTENING
            p.startsWith("think") || p.startsWith("sending") || p.startsWith("working") -> Kind.THINKING
            p.startsWith("speak") -> Kind.SPEAKING
            p.startsWith("pause") -> Kind.PAUSED
            p.startsWith("start") || p.startsWith("connect") -> Kind.STARTING
            p.isEmpty() || p.startsWith("not talking") || p == "idle" -> Kind.IDLE
            else -> Kind.OTHER
        }
    }

    /** Speaking shows at once, and listening when a conversation has just started; every other change waits. */
    fun showsAtOnce(shown: Kind, next: Kind): Boolean =
        next == Kind.SPEAKING || (next == Kind.LISTENING && (shown == Kind.IDLE || shown == Kind.STARTING))

    fun title(kind: Kind, phase: String): String = when (kind) {
        Kind.IDLE -> "Not talking"
        Kind.STARTING -> "Starting…"
        Kind.LISTENING -> "Listening"
        Kind.THINKING -> "Thinking…"
        Kind.SPEAKING -> "Speaking"
        Kind.PAUSED -> "Paused"
        Kind.OTHER -> phase.trim().replaceFirstChar { it.uppercase() }
    }
}
