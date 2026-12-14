package dk.langkilde.mindwheel.voice

import dk.langkilde.mindwheel.voice.PhaseDisplay.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhaseDisplayTest {
    @Test fun readsThePhasesBothEnginesSay() {
        assertEquals(Kind.LISTENING, PhaseDisplay.kind("Listening"))
        assertEquals(Kind.LISTENING, PhaseDisplay.kind("listening"))
        assertEquals(Kind.THINKING, PhaseDisplay.kind("Thinking"))
        assertEquals(Kind.SPEAKING, PhaseDisplay.kind("Speaking"))
        assertEquals(Kind.PAUSED, PhaseDisplay.kind("Paused"))
        assertEquals(Kind.STARTING, PhaseDisplay.kind("Starting…"))
        assertEquals(Kind.IDLE, PhaseDisplay.kind("Not talking"))
        assertEquals(Kind.IDLE, PhaseDisplay.kind(""))
        assertEquals(Kind.OTHER, PhaseDisplay.kind("reconnecting"))
        assertEquals("Reconnecting", PhaseDisplay.title(Kind.OTHER, "reconnecting"))
        assertEquals("Thinking…", PhaseDisplay.title(Kind.THINKING, "thinking"))
    }

    @Test fun onlyWhatTheUserMustSeeAtOnceSkipsTheWait() {
        assertTrue(PhaseDisplay.showsAtOnce(Kind.THINKING, Kind.SPEAKING))
        assertTrue(PhaseDisplay.showsAtOnce(Kind.LISTENING, Kind.SPEAKING))
        assertTrue(PhaseDisplay.showsAtOnce(Kind.STARTING, Kind.LISTENING))
        assertTrue(PhaseDisplay.showsAtOnce(Kind.IDLE, Kind.LISTENING))
        assertFalse("the API's listening between thinking and speaking is a bounce", PhaseDisplay.showsAtOnce(Kind.THINKING, Kind.LISTENING))
        assertFalse(PhaseDisplay.showsAtOnce(Kind.SPEAKING, Kind.LISTENING))
        assertFalse(PhaseDisplay.showsAtOnce(Kind.LISTENING, Kind.THINKING))
        assertFalse(PhaseDisplay.showsAtOnce(Kind.SPEAKING, Kind.PAUSED))
    }
}
