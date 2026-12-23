package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.LaunchState
import dk.langkilde.mindwheel.remote.RestartState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayGateTest {
    @Test fun aBlipShorterThanTheDelayNeverShowsIt() {
        var g = OverlayGate().update(away = true, now = 0)
        assertFalse(g.shows(3_999))
        g = g.update(away = false, now = 3_500)
        assertFalse(g.shows(5_000))
        assertNull(g.showsIn(5_000))
    }

    @Test fun itShowsAfterTheDelayAndHidesWhenTheMacIsBack() {
        var g = OverlayGate().update(away = true, now = 100)
        assertEquals(4_000L, g.showsIn(100))
        g = g.update(away = true, now = 900)
        assertEquals(3_200L, g.showsIn(900))
        assertTrue(g.shows(4_100))
        g = g.update(away = false, now = 5_000)
        assertFalse(g.shows(5_000))
        g = g.update(away = true, now = 6_000)
        assertFalse(g.shows(9_000))
        assertTrue(g.shows(10_000))
    }

    @Test fun comingBackToTheFrontGivesTheReconnectItsFullDelay() {
        var g = OverlayGate().update(away = true, now = 0)
        assertTrue(g.shows(60_000))
        g = g.shown(60_000)
        assertFalse(g.shows(63_000))
        assertTrue(g.shows(64_000))
        assertNull(OverlayGate().shown(5).since)
    }

    @Test fun aRestartForAnUpdateIsNotAway() {
        val connecting = ConnectionState.Connecting("Studio", null, 1, wasConnected = true)
        assertTrue(OverlayGate.away(connecting))
        assertFalse(OverlayGate.away(connecting, restartingQuietly = true))
    }

    @Test fun onlyAPairedMacThatIsAwayCounts() {
        assertTrue(OverlayGate.away(ConnectionState.Connecting("Studio", null, 0, wasConnected = true)))
        assertTrue(OverlayGate.away(ConnectionState.MacClosed("Studio", canStart = true, declined = false)))
        assertFalse(OverlayGate.away(ConnectionState.NotPaired))
        assertFalse(OverlayGate.away(ConnectionState.Unauthorized("no")))
    }

    @Test fun theCardNamesTheMacAndWhatHappens() {
        fun text(s: ConnectionState) = OverlayText.of(s, "Studio", null, RestartState.Idle, LaunchState.Idle, canStart = true, canRestart = true)
        assertEquals("Reconnecting to Studio…", text(ConnectionState.Connecting("Studio", null, 2, wasConnected = true)).title)
        assertEquals("Connecting to Studio…", text(ConnectionState.Connecting("Studio", null, 0, wasConnected = false)).title)
        val closed = text(ConnectionState.MacClosed("Studio", canStart = true, declined = false))
        assertEquals("MindWheel is closed on Studio", closed.title)
        assertTrue(closed.start)
        assertFalse(text(ConnectionState.MacClosed("Studio", canStart = false, declined = false)).start)
    }

    @Test fun aRetryTapSaysTryingUntilItsTryIsOverThenThatItGotNoAnswer() {
        var f = TryFeedback().tapped(now = 1_000, tries = 4)
        assertTrue(f.trying(1_100, tries = 4))
        assertTrue("at least a moment, even when the try fails at once", f.trying(1_500, tries = 5))
        assertTrue(f.trying(5_000, tries = 4))
        assertFalse(f.trying(5_000, tries = 5))
        assertFalse("never longer than the most", f.trying(1_000 + TryFeedback.MAX_MS, tries = 4))
        f = f.ended(5_000)
        assertFalse(f.trying(5_100, tries = 4))
        assertTrue(f.saysNoAnswer(5_100))
        assertFalse(f.saysNoAnswer(5_000 + TryFeedback.SAY_MS))
        assertNull(TryFeedback().nextChangeIn(0, 0))
    }

    @Test fun theCardSaysTryingAndHowTheLastTryWent() {
        val away = ConnectionState.Unreachable("Mac", dk.langkilde.mindwheel.remote.ConnectionProblem(dk.langkilde.mindwheel.remote.ConnectionProblem.Kind.TIMEOUT), 2, 0)
        val trying = OverlayText.of(away, "Mac", null, RestartState.Idle, LaunchState.Idle, canStart = true, canRestart = false, trying = true)
        assertTrue(trying.busy)
        assertTrue(trying.title.startsWith("Trying"))
        val after = OverlayText.of(away, "Mac", null, RestartState.Idle, LaunchState.Idle, canStart = true, canRestart = false, triedJustNow = true)
        assertFalse(after.busy)
        assertTrue(after.note!!.startsWith("Tried just now"))
        assertNull(OverlayText.of(away, "Mac", null, RestartState.Idle, LaunchState.Idle, canStart = true, canRestart = false).note)
    }
}
