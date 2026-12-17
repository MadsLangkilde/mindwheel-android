package dk.langkilde.mindwheel.voice

/** What the live voice overlay shows: one state, the user's words as they come, and the reply being read. */
data class LiveOverlay(
    val state: State,
    /** Words heard and kept for this turn. */
    val earlier: String = "",
    /** The words being recognised right now, shown emphasised after [earlier]. */
    val latest: String = "",
    /** The user's last words and when the turn goes without more (epoch ms), while that pause runs. */
    val lastWordsAt: Long? = null,
    val turnEndsAt: Long? = null,
    /** The reply being read out, small. */
    val speaking: String? = null,
    val notice: String? = null,
    /** Which voice talks: the phone's own or the Mac's voice API. */
    val engine: String = "",
    /** The turn can be sent now / thrown away (the phone's own recogniser only). */
    val canSend: Boolean = false,
    val canDiscard: Boolean = false,
    /** The session works on something and can be stopped. */
    val canStopWork: Boolean = false,
) {
    enum class State(val title: String) {
        STARTING("Starting…"),
        LISTENING("Listening"),
        THINKING("Thinking…"),
        WORKING("Thinking…"),
        SPEAKING("Speaking"),
        PAUSED("Paused"),
    }

    val words: String get() = listOf(earlier, latest).filter { it.isNotBlank() }.joinToString(" ")

    companion object {
        /**
         * Live chat on the phone: listening only once the recogniser really listens; thinking from the moment a turn
         * is sent until the session works on it or a reply is read.
         */
        fun of(ui: LiveUi, engine: String): LiveOverlay {
            val heard = ui.draft.isNotBlank() || ui.partial.isNotBlank()
            val state = when {
                ui.phase == LivePhase.PAUSED -> State.PAUSED
                ui.phase == LivePhase.SPEAKING && !heard -> State.SPEAKING
                heard -> State.LISTENING
                ui.sending != null -> State.THINKING
                ui.phase == LivePhase.WAITING && ui.working -> State.WORKING
                !ui.ready -> State.STARTING
                else -> State.LISTENING
            }
            return LiveOverlay(
                state = state,
                earlier = ui.draft,
                latest = ui.partial,
                lastWordsAt = ui.lastWordsAt.takeIf { ui.turnEndsAt != null },
                turnEndsAt = ui.turnEndsAt,
                speaking = ui.speaking?.takeIf { state == State.SPEAKING },
                notice = ui.notice,
                engine = engine,
                canSend = heard,
                canDiscard = ui.draft.isNotBlank(),
                canStopWork = ui.working,
            )
        }

        /** Live voice through the Mac's voice API: the Mac decides when a turn ends, so there is no pause to show. */
        fun of(ui: VoiceUi): LiveOverlay {
            val kind = PhaseDisplay.kind(ui.phase)
            val state = when {
                ui.starting -> State.STARTING
                ui.partial.isNotBlank() -> State.LISTENING
                ui.paused -> State.PAUSED
                kind == PhaseDisplay.Kind.SPEAKING || ui.speaking != null -> State.SPEAKING
                kind == PhaseDisplay.Kind.THINKING -> State.THINKING
                else -> State.LISTENING
            }
            return LiveOverlay(
                state = state,
                latest = ui.partial,
                speaking = ui.speaking?.takeIf { state == State.SPEAKING },
                notice = ui.notice,
                engine = ui.engineLabel,
            )
        }
    }
}
