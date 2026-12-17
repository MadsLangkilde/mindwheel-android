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
        assertFalse(g.shows(1_499))
        g = g.update(away = false, now = 1_200)
        assertFalse(g.shows(5_000))
        assertNull(g.showsIn(5_000))
    }

    @Test fun itShowsAfterTheDelayAndHidesWhenTheMacIsBack() {
        var g = OverlayGate().update(away = true, now = 100)
        assertEquals(1_500L, g.showsIn(100))
        g = g.update(away = true, now = 900)
        assertEquals(700L, g.showsIn(900))
        assertTrue(g.shows(1_600))
        g = g.update(away = false, now = 2_000)
        assertFalse(g.shows(2_000))
        g = g.update(away = true, now = 3_000)
        assertFalse(g.shows(4_000))
        assertTrue(g.shows(4_500))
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
}
