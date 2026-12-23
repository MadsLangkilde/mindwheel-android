package dk.langkilde.mindwheel.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnackTimingTest {
    @Test fun longEnoughToReadLongerForErrorsAndActionsNeverForever() {
        assertEquals(4_500L, SnackTiming.millis("Saved.", error = false, hasAction = false))
        assertEquals(7_000L, SnackTiming.millis("Not sent.", error = true, hasAction = false))
        assertEquals(10_000L, SnackTiming.millis("New build to test", error = false, hasAction = true))
        assertEquals(7_500L, SnackTiming.millis("a".repeat(95), error = false, hasAction = false))
        assertEquals(20_000L, SnackTiming.millis("a".repeat(1_000), error = true, hasAction = true, expanded = true))
    }

    @Test fun aLongSnackIsTimedByTheTwoLinesItShowsUntilItIsOpened() {
        val long = "a".repeat(600)
        assertEquals(SnackTiming.millis("a".repeat(SnackText.TWO_LINES), error = true, hasAction = false),
            SnackTiming.millis(long, error = true, hasAction = false))
        assertTrue(SnackTiming.millis(long, error = true, hasAction = false) <= 14_000L)
        assertTrue(SnackTiming.millis(long, error = true, hasAction = false, expanded = true) > SnackTiming.millis(long, error = true, hasAction = false))
    }

    @Test fun onlyALongSnackOpensOnATap() {
        assertFalse(SnackText.isLong("Not sent: the Mac didn't answer in time."))
        assertTrue(SnackText.isLong("a".repeat(SnackText.TWO_LINES + 1)))
        assertTrue(SnackText.isLong("one\ntwo\nthree"))
    }
}
