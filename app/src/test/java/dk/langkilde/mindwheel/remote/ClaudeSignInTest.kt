package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeSignInTest {
    private fun parse(json: String) = ClaudeSignIn.parse(parseJsonObject(json)!!)

    @Test fun readsTheSignInTheMacNeeds() {
        val s = parse(
            """
            {"needed": true, "phase": "waitingForCode", "machine": "Mac", "headline": "Claude needs you to sign in again",
             "reason": "Failed to authenticate: this login reached its time limit and cannot be renewed.", "since": 1797000000,
             "sessions": [{"id": "s1", "title": "Fix the login", "factory": "Alpha"}, {"title": "no id: left out"}],
             "url": "https://claude.ai/oauth/authorize?abc", "startedFrom": "phone"}
            """.trimIndent(),
        )
        assertTrue(s.needed && s.running && s.shows)
        assertEquals(ClaudeSignIn.Phase.WAITING_FOR_CODE, s.phase)
        assertEquals("https://claude.ai/oauth/authorize?abc", s.url)
        assertEquals(listOf("s1"), s.sessions.map { it.id })
        assertEquals("Alpha", s.sessions[0].factory)
        assertEquals("1 session waits for it and carries on once you have: Fix the login.", s.detail())
        assertEquals("phone", s.startedFrom)
    }

    @Test fun anOlderOrQuietMacShowsNothing() {
        val s = parse("""{"needed": false, "phase": "idle", "sessions": []}""")
        assertFalse(s.shows)
        assertEquals("Claude needs you to sign in again", s.headline)
        assertEquals("Mac", s.machine)
        assertNull(s.detail())
        assertEquals(ClaudeSignIn.Phase.IDLE, parse("""{"phase": "something new"}""").phase)
        assertNull(parse("""{"url": "http://example.com"}""").url)
    }

    @Test fun aFailureShowsUntilItIsTriedAgain() {
        val s = parse("""{"needed": true, "phase": "failed", "message": "That code wasn't accepted."}""")
        assertTrue(s.shows)
        assertFalse(s.running)
        val many = parse(
            """{"needed": true, "phase": "idle", "sessions": [{"id": "a", "title": "A"}, {"id": "b", "title": "B"},
               {"id": "c", "title": "C"}, {"id": "d", "title": "D"}, {"id": "e", "title": "E"}]}""",
        )
        assertEquals("5 sessions wait for it and carry on once you have: A, B, C and 2 more.", many.detail())
    }

    @Test fun saysWhoItSignedIn() {
        val s = parse("""{"needed": false, "phase": "done", "account": "me@example.com", "sessions": []}""")
        assertFalse(s.shows)
        assertEquals("Claude is signed in again as me@example.com.", s.doneLine())
    }

    @Test fun cleansThePastedCodeAsTheMacDoes() {
        assertEquals("abc123#state456", ClaudeSignIn.cleanCode("  abc123#state456 \n"))
        assertEquals("abc123#state", ClaudeSignIn.cleanCode("abc\n123#st ate"))
        assertEquals("abc#xyz", ClaudeSignIn.cleanCode("https://platform.claude.com/oauth/code/callback?code=abc&state=xyz"))
        assertEquals("abc", ClaudeSignIn.cleanCode("https://platform.claude.com/oauth/code/callback?code=abc"))
        assertNull(ClaudeSignIn.cleanCode(" \n "))
    }
}
