package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FactoryReviewTest {
    private val hello = HelloInfo("Mac", 1, "Claude", null, emptyList(), emptyList())
    private val review = FactoryBoard.Waits("review", "Pull request !42 waits for your review.", emptyList(), null,
        pr = FactoryBoard.ReviewPR(42, "https://github.com/o/r/pull/42", "Add the chest"))

    @Test fun reviewButtonsShowOnlyForAReviewOnAMacThatTakesThem() {
        val newer = hello.copy(features = setOf("quickWork", "factoryReview"))
        assertFalse(FactoryReview.supported(null))
        assertFalse(FactoryReview.supported(hello.copy(features = setOf("quickWork"))))
        assertTrue(FactoryReview.supported(newer))
        assertTrue(FactoryReview.showsButtons(review, newer))
        assertFalse(FactoryReview.showsButtons(review, hello))
        assertFalse(FactoryReview.showsButtons(review.copy(kind = "session"), newer))
        assertFalse(FactoryReview.showsButtons(null, newer))
    }

    @Test fun paramsNameTheDecisionAndANoteOnlyForChanges() {
        assertEquals(
            jsonOf("factory" to "f1", "work_item" to 31, "decision" to "approve"),
            FactoryReview.params("f1", 31, FactoryReview.Decision.APPROVE, note = "ignored"),
        )
        assertEquals(
            jsonOf("factory" to "f1", "work_item" to 31, "decision" to "changes", "note" to "Rename the button"),
            FactoryReview.params("f1", 31, FactoryReview.Decision.CHANGES, note = "  Rename the button \n"),
        )
        assertEquals(listOf("approve", "changes", "claude", "others"), FactoryReview.Decision.entries.map { it.id })
        assertEquals("Approving…", FactoryReview.Decision.APPROVE.pending)
    }

    @Test fun aClaudeReviewNamesItsSession() {
        assertEquals("s9", FactoryReview.reviewSession(parseJsonObject("""{"session": "s9"}""")!!))
        assertEquals("s9", FactoryReview.reviewSession(parseJsonObject("""{"session": {"id": "s9"}}""")!!))
        assertNull(FactoryReview.reviewSession(parseJsonObject("""{"session": ""}""")!!))
        assertNull(FactoryReview.reviewSession(EmptyJson))
    }
}
