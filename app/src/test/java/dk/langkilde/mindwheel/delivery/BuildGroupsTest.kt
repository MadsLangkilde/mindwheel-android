package dk.langkilde.mindwheel.delivery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildGroupsTest {
    private fun d(id: String, target: String?, created: Double?, state: String = "sent") =
        Delivery(id, "s", target, "apk", "App", null, 1, state = state, created = created)

    @Test
    fun olderBuildsGoUnderTheirTargetNewestFirstAndTheCardsOwnStaysOut() {
        val all = listOf(d("a1", "app", 1.0), d("a3", "app", 3.0), d("a2", "app", 2.0), d("w1", "web", 5.0), d("x", "gone", 4.0))
        val older = BuildGroups.older(listOf("app", "web"), all, onCard = setOf("a3", "w1"))
        assertEquals(listOf("a2", "a1"), older["app"]?.map { it.id })
        assertEquals(null, older["web"])
        assertEquals(listOf("x"), older[null]?.map { it.id })
    }

    @Test
    fun aBuildInProgressIsNeverDeleted() {
        val builds = listOf(d("a", "app", 1.0), d("b", "app", 2.0, state = "building"))
        assertEquals(listOf("a"), BuildGroups.deletable(builds).map { it.id })
    }

    @Test
    fun buildWaitsForBothAnswersAndNeverFlashesASpinnerAtOnce() {
        assertEquals(TestReadiness.QUIET, TestReadiness.of(false, false, false, false, waitedAMoment = false))
        assertEquals(TestReadiness.WAITING, TestReadiness.of(true, false, true, false, waitedAMoment = true))
        assertEquals(TestReadiness.CHECKING, TestReadiness.of(false, false, true, true, waitedAMoment = true))
        assertTrue(TestReadiness.CHECKING.locked)
        assertEquals(TestReadiness.READY, TestReadiness.of(true, true, true, true, waitedAMoment = false))
        assertFalse(TestReadiness.READY.locked)
    }
}
