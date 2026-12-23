package dk.langkilde.mindwheel.voice

/**
 * What the live voice overlay shows: one state, the transcript of what was said out loud (the user's words as they
 * talk, replies as far as they have been said), and what can be done now.
 */
data class LiveOverlay(
    val state: State,
    /** Words heard and kept for this turn. */
    val earlier: String = "",
    /** The words being recognised right now, shown emphasised after [earlier]. */
    val latest: String = "",
    /** The user's last words and when the turn goes without more (epoch ms), while that pause runs. */
    val lastWordsAt: Long? = null,
    val turnEndsAt: Long? = null,
    /** The reply being read out. */
    val speaking: String? = null,
    val notice: String? = null,
    /** Which voice talks: the phone's own or the Mac's voice API. */
    val engine: String = "",
    /** The turn can be sent now / thrown away (the phone's own recogniser only). */
    val canSend: Boolean = false,
    val canDiscard: Boolean = false,
    /** The session works on something and can be stopped. */
    val canStopWork: Boolean = false,
    /** What was said out loud, both ways, the newest last; the last lines may still be growing. */
    val lines: List<LiveLine> = emptyList(),
    /** The user is talking right now. */
    val hearing: Boolean = false,
) {
    enum class State(val title: String) {
        STARTING("Starting…"),
        LISTENING("Listening"),
        THINKING("Thinking…"),
        WORKING("Working on it…"),
        SPEAKING("Speaking"),
        PAUSED("Paused"),
    }

    val words: String get() = listOf(earlier, latest).filter { it.isNotBlank() }.joinToString(" ")

    /** One line under the state: what the user can do now. */
    val hint: String
        get() = when (state) {
            State.STARTING -> "Getting the microphone ready…"
            State.LISTENING -> when {
                hearing -> "I'm listening."
                lastWordsAt != null && turnEndsAt != null -> "Sends when you pause."
                canStopWork -> "Still working. Say more any time."
                else -> "Go ahead, I'm listening."
            }
            State.THINKING -> "Say more any time."
            State.WORKING -> "Say more any time; it comes next."
            State.SPEAKING -> "Talk any time to interrupt."
            State.PAUSED -> "Another app has the audio."
        }

    companion object {
        /**
         * Live chat on the phone: listening only once the recogniser really listens; thinking from the moment a turn
         * is sent until the session works on it or a reply is read. [now] places the sentence being read.
         */
        fun of(ui: LiveUi, engine: String, now: Long = System.currentTimeMillis()): LiveOverlay {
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
            var lines = ui.lines
            val saying = ui.speaking?.takeIf { ui.phase == LivePhase.SPEAKING }
            if (saying != null) {
                val since = ui.speakingSince ?: now
                val said = SpokenReveal.byTime(saying, now - since, SpokenReveal.phoneCharsPerSecond(ui.rate), ui.spokenTo)
                if (said.isNotBlank()) {
                    lines = LiveTranscript.add(lines, user = false, said, Long.MAX_VALUE - 1).let { l -> l.dropLast(1) + l.last().copy(live = true) }
                }
            }
            val talking = listOf(ui.draft, ui.partial).filter { it.isNotBlank() }.joinToString(" ")
            if (talking.isNotBlank()) {
                lines = (lines + LiveLine(true, talking, live = true, key = Long.MAX_VALUE)).takeLast(LiveTranscript.KEEP)
            }
            return LiveOverlay(
                state = state,
                earlier = ui.draft,
                latest = ui.partial,
                lastWordsAt = ui.lastWordsAt.takeIf { ui.turnEndsAt != null },
                turnEndsAt = ui.turnEndsAt,
                speaking = saying?.takeIf { state == State.SPEAKING },
                notice = ui.notice,
                engine = engine,
                canSend = heard,
                canDiscard = ui.draft.isNotBlank(),
                canStopWork = ui.working,
                lines = lines,
                hearing = ui.partial.isNotBlank(),
            )
        }

        /**
         * Live voice through the Mac's voice API: the Mac decides when a turn ends, so there is no pause to show.
         * [playing]: the reply's audio still plays; [heard] gives the part of a reply said so far.
         */
        fun of(ui: VoiceUi, playing: Boolean = false, heard: (Bubble) -> String = { it.text }): LiveOverlay {
            val kind = PhaseDisplay.kind(ui.phase)
            val hearing = ui.userSpeaking || ui.partial.isNotBlank()
            val state = when {
                ui.starting -> State.STARTING
                hearing -> State.LISTENING
                ui.paused -> State.PAUSED
                playing || kind == PhaseDisplay.Kind.SPEAKING || ui.speaking != null -> State.SPEAKING
                kind == PhaseDisplay.Kind.THINKING -> State.THINKING
                else -> State.LISTENING
            }
            return LiveOverlay(
                state = state,
                latest = ui.partial,
                speaking = ui.speaking?.takeIf { state == State.SPEAKING },
                notice = ui.notice,
                engine = ui.engineLabel,
                lines = LiveTranscript.of(ui.bubbles, ui.partial, heard),
                hearing = hearing,
            )
        }
    }
}
