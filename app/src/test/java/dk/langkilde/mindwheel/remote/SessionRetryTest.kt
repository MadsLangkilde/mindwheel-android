package dk.langkilde.mindwheel.remote

import dk.langkilde.mindwheel.ui.SessionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRetryTest {
    private val items = listOf(
        ChatItem("user", "Fix the login"),
        ChatItem("error", "Overloaded"),
        ChatItem("user", "Try once more"),
        ChatItem("error", "Couldn't reach Claude"),
        ChatItem("status", "Tried again by itself"),
    )

    @Test fun aSessionCarriesBothFields() {
        val s = SessionInfo.parse(parseJsonObject("""{"id":"a","title":"Login","connectionLost":true,"canRetry":true}""")!!)
        assertTrue(s.connectionLost)
        assertTrue(s.canRetry)
    }

    @Test fun olderMacsSendNeitherAndNothingShows() {
        val s = SessionInfo.parse(parseJsonObject("""{"id":"a","title":"Login"}""")!!)
        assertFalse(s.connectionLost)
        assertFalse(s.canRetry)
        assertNull(RetryOffer.of(items, s.canRetry, s.connectionLost, busy = false))
    }

    @Test fun theButtonGoesUnderTheLastError() {
        assertEquals(3, RetryOffer.of(items, canRetry = true, connectionLost = false, busy = false)!!.index)
        assertEquals(3, RetryOffer.of(items, canRetry = false, connectionLost = true, busy = false)!!.index)
    }

    @Test fun nothingWhileItWorksOrWithoutAnError() {
        assertNull(RetryOffer.of(items, canRetry = true, connectionLost = true, busy = true))
        assertNull(RetryOffer.of(items.filter { it.role != "error" }, canRetry = true, connectionLost = true, busy = false))
        assertNull(RetryOffer.of(emptyList(), canRetry = true, connectionLost = false, busy = false))
    }

    @Test fun thePhonesOwnNotesAreNotTheSessionsError() {
        val withNote = items + ChatItem("error", "Not sent", local = true)
        assertEquals(3, RetryOffer.of(withNote, canRetry = true, connectionLost = false, busy = false)!!.index)
    }
}
