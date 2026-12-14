package dk.langkilde.mindwheel.remote

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PendingFactsTest {
    private val answer = parseJsonObject(
        """
        {"entries": [
          {"id": "p1", "title": "We ship on Fridays", "scope": "billing", "kind": "new", "text": "Releases go out on Friday.",
           "reason": "Said in the sync", "proposedBy": "Sync meeting"},
          {"id": "p2", "title": "Card fees are 1.4%", "scope": "payments", "kind": "change", "text": "1.4% now.",
           "updates": "payments/facts/card-fees", "updatesTitle": "Card fees", "question": "Is 1.4% right?"},
          {"id": "p3", "title": "", "scope": "billing"},
          {"id": "p4", "title": "Loose", "scope": ""},
          {"title": "no id: skipped", "scope": "billing"}
        ]}
        """.trimIndent(),
    )!!

    @Test fun parsesNewFactsAndChangesToFacts() {
        val p = PendingFacts.parse(answer)
        assertTrue(p.supported)
        assertEquals(listOf("p1", "p2", "p3", "p4"), p.entries.map { it.id })
        val new = p.entries[0]
        assertFalse(new.isChange)
        assertEquals("Said in the sync", new.reason)
        assertEquals("Sync meeting", new.proposedBy)
        assertNull(new.updates)
        val change = p.entries[1]
        assertTrue(change.isChange)
        assertEquals("payments/facts/card-fees", change.updates)
        assertEquals("Card fees", change.updatesTitle)
        assertEquals("Is 1.4% right?", change.question)
        assertEquals("Untitled fact", p.entries[2].title)
        assertNull(p.entries[2].text)
    }

    @Test fun groupsByScopeInTheMacsOrderThenUnknownThenNone() {
        val groups = PendingFacts.parse(answer).byScope(listOf("payments", "billing", "other"))
        assertEquals(listOf("payments", "billing", ""), groups.map { it.first })
        assertEquals(listOf("p1", "p3"), groups[1].second.map { it.id })
        assertEquals(listOf("zeta", "payments", "billing", ""), PendingFacts.parse(answer).copy(
            entries = PendingFacts.parse(answer).entries + PendingFact("z", "Z", "zeta", false),
        ).byScope(listOf("zeta", "payments", "billing")).map { it.first })
    }

    @Test fun anOlderMacHasNoPendingFactsButOtherErrorsAreErrors() = runTest {
        assertEquals(PendingFacts.MISSING, PendingFacts.load { _, _ -> throw RemoteException(ErrorCodes.UNKNOWN_METHOD, "no") })
        try {
            PendingFacts.load { _, _ -> throw RemoteException("failed", "boom") }
            fail("a failure isn't an older Mac")
        } catch (e: RemoteException) {
            assertEquals("failed", e.code)
        }
        var asked: String? = null
        val r = PendingFacts.load { m, _ -> asked = m; answer }
        assertEquals("facts.pending", asked)
        assertEquals(4, r.entries.size)
    }

    @Test fun decidingSaysWhatTheMacSaidOrWhatBecameOfIt() = runTest {
        val p = PendingFacts.parse(answer)
        var sent: kotlinx.serialization.json.JsonObject? = null
        val said = PendingFacts.decide(p.entries[0], approve = true) { m, params ->
            assertEquals("facts.decide", m)
            sent = params
            jsonOf("done" to true, "message" to "Added to Billing.")
        }
        assertEquals("Added to Billing.", said)
        assertEquals("p1", sent.text("id"))
        assertEquals("approve", sent.string("decision"))
        val kept = PendingFacts.decide(p.entries[1], approve = false) { _, params ->
            assertEquals("decline", params.string("decision"))
            jsonOf("done" to true)
        }
        assertEquals("Kept “Card fees” as it is.", kept)
        assertEquals("Updated “Card fees”.", PendingFacts.doneText(p.entries[1], true))
        assertEquals("Declined “We ship on Fridays”.", PendingFacts.doneText(p.entries[0], false))
    }
}
