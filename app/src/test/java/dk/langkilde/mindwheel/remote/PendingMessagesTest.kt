package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingMessagesTest {
    private fun answer(count: Int, vararg items: Pair<String, String>) = jsonOf(
        "session" to jsonOf("id" to "s1"),
        "items" to items.map { (r, t) -> jsonOf("role" to r, "text" to t) },
        "count" to count,
    )

    @Test fun aRefreshBeforeTheMacHasItKeepsThePendingMessage() {
        val log = ChatLog { 1_000L }
        log.apply(answer(1, "assistant" to "Hi"), 0)
        val key = log.addPending("kan du høre mig?", spoken = true)
        log.deliveredPending(key)
        log.apply(answer(1), log.since)
        log.apply(answer(2, "assistant" to "Something else"), log.since)
        val shown = log.items.last()
        assertTrue(shown.pending)
        assertTrue(shown.delivered)
        assertEquals(1_000L, shown.at)
        log.apply(answer(3, "user" to "Kan du høre mig"), log.since)
        assertTrue(log.items.none { it.pending })
        assertEquals(3, log.items.size)
    }

    @Test fun aSpokenMessageMatchesTheMacsCopyWithTheSpokenNote() {
        val log = ChatLog()
        log.addPending("Make a list of tasks", spoken = true)
        log.apply(answer(1, "user" to "Make a list of tasks\n\n(Said out loud on the phone, and everything you write is read aloud.)"), 0)
        assertTrue(log.items.none { it.pending })
    }

    @Test fun anOlderIdenticalMessageIsNotTakenForTheNewOne() {
        val log = ChatLog()
        log.apply(answer(2, "user" to "yes", "assistant" to "Done"), 0)
        log.addPending("yes")
        log.apply(answer(2, "user" to "yes", "assistant" to "Done"), 0)
        assertTrue(log.items.last().pending)
        log.apply(answer(3, "user" to "yes"), log.since)
        assertTrue(log.items.none { it.pending })
    }

    @Test fun afterTheSessionWasClearedAnyCopyCounts() {
        val log = ChatLog()
        log.apply(answer(3, "user" to "a", "assistant" to "b", "user" to "c"), 0)
        log.addPending("again")
        assertTrue(log.apply(answer(1), 3))
        log.apply(answer(1, "user" to "again"), 0)
        assertTrue(log.items.none { it.pending })
    }

    @Test fun aFailedMessageStaysAndCanBeTriedAgain() {
        val log = ChatLog()
        val key = log.addPending("hello")
        log.failPending(key)
        assertTrue(log.items.single().failed)
        assertEquals("hello" to false, log.retryPending(key))
        assertFalse(log.items.single().failed)
        assertFalse(log.items.single().delivered)
    }

    @Test fun whatLiveVoiceHeardShowsUntilTheMacWritesIt() {
        val log = ChatLog()
        log.apply(answer(1, "assistant" to "Hi"), 0)
        assertTrue(log.addEcho("What is it doing?") != null)
        assertNull(log.addEcho("what is it doing"))
        val echo = log.items.last()
        assertTrue(echo.pending && echo.spoken && echo.delivered)
        assertNull(echo.key)
        log.apply(answer(2, "user" to "What is it doing?"), log.since)
        assertTrue(log.items.none { it.pending })
    }

    @Test fun messagesFromOthersNeverStandInForTheUsers() {
        val log = ChatLog()
        log.addPending("Run the tests")
        log.apply(jsonOf("items" to listOf(jsonOf("role" to "user", "text" to "Run the tests", "from" to jsonOf("name" to "Terminal", "kind" to "outside"))), "count" to 1), 0)
        assertTrue(log.items.last().pending)
        assertTrue(log.items.first().outside)
    }

    @Test fun matchingSetsCaseSpacingAndPunctuationAside() {
        assertTrue(PendingMatch.matches("Kan du høre mig?", "kan du  høre mig"))
        assertFalse(PendingMatch.matches("yes", "no"))
        assertFalse(PendingMatch.matches("", ""))
        assertTrue(PendingMatch.matches("Make a list of tasks for the factory", "Make a list of tasks for the factory, please"))
    }

    @Test fun itemsCarryTheirTime() {
        val item = ChatItem.parse(jsonOf("role" to "user", "text" to "hi", "at" to "2026-12-17T13:32:00Z"))
        assertEquals(java.time.Instant.parse("2026-12-17T13:32:00Z").toEpochMilli(), item.at)
        assertNull(ChatItem.parse(jsonOf("role" to "user", "text" to "hi")).at)
    }
}
