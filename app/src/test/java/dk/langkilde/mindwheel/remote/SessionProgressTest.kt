package dk.langkilde.mindwheel.remote

import dk.langkilde.mindwheel.ui.SessionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionProgressTest {
    private fun progress(json: String) = SessionProgress.parse(parseJsonObject(json))

    @Test fun aSessionCarriesItsProgress() {
        val s = SessionInfo.parse(parseJsonObject(
            """{"id":"a","title":"Login","space":"build","busy":true,"progress":{"steps":["Read the code","Write the fix",
               "Run the tests","Open a pull request"],"current":1,"now":"Editing Login.kt","next":"Run the tests","done":false}}""",
        )!!)
        val p = s.progress!!
        assertEquals(listOf("Read the code", "Write the fix", "Run the tests", "Open a pull request"), p.steps)
        assertEquals(1, p.current)
        assertEquals("Editing Login.kt", p.now)
        assertEquals("Run the tests", p.next)
        assertFalse(p.done)
    }

    @Test fun oldMacsAndBrokenProgressGiveNone() {
        assertNull(SessionInfo.parse(parseJsonObject("""{"id":"b","space":"plan"}""")!!).progress)
        assertNull(SessionInfo.parse(parseJsonObject("""{"id":"b","progress":"soon"}""")!!).progress)
        assertNull(SessionProgress.parse(null))
        assertNull(progress("""{"current":0,"now":"x"}"""))
        assertNull(progress("""{"steps":["Only one"],"current":0}"""))
        assertNull(progress("""{"steps":["One","  ",""],"current":0}"""))
    }

    @Test fun currentIsKeptInRange() {
        assertEquals(2, progress("""{"steps":["A","B","C"],"current":9}""")!!.current)
        assertEquals(0, progress("""{"steps":["A","B","C"],"current":-3}""")!!.current)
        assertEquals(0, progress("""{"steps":["A","B","C"]}""")!!.current)
        assertEquals(0, progress("""{"steps":["A","B","C"],"current":"later"}""")!!.current)
    }

    @Test fun blanksAreTrimmedAway() {
        val p = progress("""{"steps":[" A ","","B"],"current":1,"now":"  ","next":"   "}""")!!
        assertEquals(listOf("A", "B"), p.steps)
        assertEquals("", p.now)
        assertNull(p.next)
        assertFalse(p.done)
    }

    @Test fun theHeadlineSaysWhichStep() {
        val p = progress("""{"steps":["Plan","Build","Test","Ship","Tidy","Report"],"current":1,"now":"x"}""")!!
        assertEquals("Step 2 of 6 · Build", p.headline)
        assertEquals("Done · 6 steps", p.copy(done = true).headline)
    }

    @Test fun theDetailSaysNowOrLastAndNext() {
        val p = progress("""{"steps":["A","B"],"current":0,"now":"Reading Login.kt","next":"Write the fix"}""")!!
        assertEquals("Now: Reading Login.kt · Next: Write the fix", p.detail(working = true))
        assertEquals("Last: Reading Login.kt · Next: Write the fix", p.detail(working = false))
        assertEquals("Now: Reading Login.kt", p.copy(next = null).detail(working = true))
        assertEquals("Next: Write the fix", p.copy(now = "").detail(working = true))
        assertEquals("", p.copy(now = "", next = null).detail(working = true))
        assertEquals("", p.copy(done = true).detail(working = true))
    }

    @Test fun eachStepKnowsWhereItStands() {
        val p = progress("""{"steps":["A","B","C"],"current":1}""")!!
        assertEquals(listOf(SessionProgress.Step.DONE, SessionProgress.Step.CURRENT, SessionProgress.Step.LATER), p.steps.indices.map(p::stateOf))
        val done = p.copy(done = true)
        assertTrue(done.steps.indices.all { done.stateOf(it) == SessionProgress.Step.DONE })
    }
}
