package dk.langkilde.mindwheel.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DashboardSessionsTest {
    private fun s(id: String, updated: Double, needs: Boolean = false, busy: Boolean = false, archived: Boolean = false) =
        SessionInfo(id, id, "plan", "solo", if (needs) "waiting" else "idle", busy, updated, 0, archived = archived, needsYouFlag = needs)

    @Test
    fun eachCardTakesItsOwnSessions() {
        val all = listOf(s("a", 1.0, needs = true), s("b", 5.0, busy = true), s("c", 3.0), s("d", 4.0), s("x", 9.0, archived = true))
        assertEquals(listOf("a"), DashboardSessions.needsYou(all).map { it.id })
        assertEquals(listOf("b"), DashboardSessions.working(all).map { it.id })
        assertEquals(listOf("d", "c"), DashboardSessions.recent(all).map { it.id })
    }

    @Test
    fun theWaitingQuestionComesWithTheSessionsList() {
        val o = Json.parseToJsonElement("""{"id":"s","title":"T","needsYou":true,"question":{"text":"Which?","options":["A","B"],"previews":{"id":"p","titles":["A","B"]}}}""").jsonObject
        val q = SessionInfo.parse(o).question!!
        assertEquals("Which?", q.text)
        assertEquals(listOf("A", "B"), q.options)
        assertEquals("p", q.previews?.id)
        assertNull(SessionInfo.parse(Json.parseToJsonElement("""{"id":"s","title":"T"}""").jsonObject).question)
    }
}
