package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.ActionOutcome
import dk.langkilde.mindwheel.remote.RemoteException
import dk.langkilde.mindwheel.remote.jsonOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolPatternTest {
    @Test fun patternsReadAsPlainWords() {
        assertEquals("git commands", ToolPattern.describe("Bash(git:*)"))
        assertEquals("npm run commands", ToolPattern.describe("Bash(npm run *)"))
        assertEquals("The command “ls -la”", ToolPattern.describe("Bash(ls -la)"))
        assertEquals("Any command", ToolPattern.describe("Bash"))
        assertEquals("WebFetch", ToolPattern.describe("WebFetch(domain:github.com)"))
        assertEquals("Edit", ToolPattern.describe("Edit"))
        assertEquals("search (github)", ToolPattern.describe("mcp__github__search"))
    }

    @Test fun theListAndWhatIsLeftAfterRemovingOne() {
        val l = ToolPattern.list(jsonOf("tools" to listOf("Bash(git:*)", "", "Edit")))
        assertEquals(listOf("Bash(git:*)", "Edit"), l)
        assertEquals(listOf("Edit"), ToolPattern.without(l, "Bash(git:*)"))
        assertEquals(emptyList<String>(), ToolPattern.list(jsonOf()))
    }

    @Test fun anOlderMacSaysItCantDoIt() {
        assertTrue(ToolPattern.isUnknown(ActionOutcome(ActionOutcome.Status.FAILED, "I can't do session.allow_always."), "session.allow_always"))
        assertFalse(ToolPattern.isUnknown(ActionOutcome(ActionOutcome.Status.FAILED, "The session is gone."), "session.allow_always"))
        assertFalse(ToolPattern.isUnknown(ActionOutcome(ActionOutcome.Status.DONE, "Done."), "session.allow_always"))
        assertTrue(ToolPattern.isUnknown(RemoteException("unknown_method", "no")))
        assertFalse(ToolPattern.isUnknown(RemoteException("offline", "no")))
    }
}
