package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnswersTest {
    @Test fun aYesOrNoQuestionGetsButtons() {
        assertEquals(listOf("Yes", "No"), Answers.yesNo("I fixed the tests.\n\nShould I open a pull request?"))
        assertEquals(listOf("Yes", "No"), Answers.yesNo("All green. So, do you want me to merge it now?"))
        assertEquals(listOf("Ja", "Nej"), Answers.yesNo("Testene kører nu. Skal jeg lave en pull request?"))
    }

    @Test fun otherQuestionsDont() {
        assertNull("either-or", Answers.yesNo("Should it be teal or violet?"))
        assertNull("open question", Answers.yesNo("Which colour should the button use?"))
        assertNull("not a question", Answers.yesNo("Done. The build passes."))
        assertNull("the question isn't at the end", Answers.yesNo("Should I merge? I went ahead and merged it."))
        assertNull("in code", Answers.yesNo("Here:\n```\nShould I?\n```"))
    }

    @Test fun givenOptionsWin() {
        assertEquals(listOf("Merge", "Wait"), Answers.options("Should I merge?", listOf("Merge", "Wait")))
        assertEquals(listOf("Yes", "No"), Answers.options("Can I delete the old branch?", emptyList()))
        assertEquals(emptyList<String>(), Answers.options("What next?", emptyList()))
    }
}

class TrackerAskTest {
    private val json = parseJsonObject("""
        {"workItem":4211,"title":"Apple Pay in checkout","type":"Product Backlog Item","event":"start","current":"New",
         "suggested":"Active","states":[{"name":"New","category":"Proposed"},{"name":"Active","category":"InProgress"},
         {"name":"Resolved","category":"Resolved"},{"name":"Removed","category":"Removed"}],"tags":["web"],"scope":"shop",
         "scopeTitle":"Shop","tracker":"Azure DevOps","question":"Implementation started on #4211. Move it on the board?",
         "remember":[{"title":"Every time for PBIs in Shop"},{"title":"Every time for PBIs tagged web in Shop","tag":"web"}],
         "reason":"Your rule names a state PBIs don't have."}
    """.trimIndent())!!

    @Test fun parsesTheAsk() {
        val a = TrackerAsk.parse(json)!!
        assertEquals(4211, a.workItem)
        assertEquals("Active", a.suggested)
        assertEquals(listOf("Active", "Resolved"), a.otherStates)
        assertEquals("web", a.remember[1].tag)
        assertEquals("Your rule names a state PBIs don't have.", a.reason)
    }

    @Test fun answers() {
        val a = TrackerAsk.parse(json)!!
        val move: JsonObject = TrackerAsk.answer("s1", "Active", leave = false, remember = a.remember[1])
        assertEquals("Active", move.string("state"))
        assertEquals("always", move.string("remember"))
        assertEquals("web", move.string("tag"))
        val leave = TrackerAsk.answer("s1", null, leave = true, remember = null)
        assertEquals(true, leave.bool("leave"))
        assertEquals("once", leave.string("remember"))
        assertNull(leave.string("state"))
    }

    private val board = parseJsonObject("""
        {"workItem":7311,"title":"Login fails offline","type":"Bug","event":"pr","current":"In Progress","tracker":"Azure DevOps",
         "states":[{"name":"New","category":"Proposed"},{"name":"In Progress","category":"InProgress"},{"name":"Resolved","category":"Resolved"}],
         "column":"Active","columns":[{"name":"New","state":"New"},{"name":"Active","state":"In Progress"},{"name":"In PR","state":"In Progress"},
         {"name":"Resolved","state":"Resolved"}],"suggestedColumn":"In PR","remember":[]}
    """.trimIndent())!!

    @Test fun aBoardColumnKeepsTheState() {
        val a = TrackerAsk.parse(board)!!
        assertEquals("Active", a.column)
        assertEquals("In PR", a.suggestedColumn)
        assertEquals("Move to In PR (stays In Progress)", a.primaryTitle)
        assertEquals(listOf("New", "In PR", "Resolved"), a.otherColumns.map { it.name })
        assertEquals("Bug · In Progress · column Active · Azure DevOps", a.context)
        assertEquals("A pull request was made", a.happened)
        assertEquals("Move #7311 on the board? · Login fails offline · Bug · In Progress · column Active", a.line)
        val move = TrackerAsk.primary("s1", a, null)!!
        assertEquals("In PR", move.string("column"))
        assertNull(move.string("state"))
        assertEquals("once", move.string("remember"))
        val toResolved = TrackerAsk.parse(parseJsonObject("""{"workItem":1,"current":"In Progress","suggestedColumn":"Resolved","columns":[{"name":"Resolved","state":"Resolved"}]}"""))!!
        assertEquals("Move to Resolved", toResolved.primaryTitle)
        assertEquals("Set to Active", TrackerAsk.parse(json)!!.primaryTitle)
        assertEquals("Active", TrackerAsk.primary("s1", TrackerAsk.parse(json)!!, null)!!.string("state"))
    }

    @Test fun closingSendsOnlyDismiss() {
        val d = TrackerAsk.answer("s1", null, leave = false, remember = null, dismiss = true)
        assertEquals(true, d.bool("dismiss"))
        assertEquals(setOf("id", "dismiss"), d.keys)
    }

    @Test fun aQuestionIsMadeWhenTheMacSendsNone() {
        assertEquals("Move #7 “Login” (New) on the board?", TrackerAsk.parse(parseJsonObject("""{"workItem":7,"title":"Login","current":"New"}"""))!!.question)
        assertNull(TrackerAsk.parse(parseJsonObject("""{"title":"no number"}""")))
    }
}
