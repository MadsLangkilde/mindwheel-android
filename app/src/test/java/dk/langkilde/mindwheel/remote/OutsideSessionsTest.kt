package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutsideSessionsTest {
    private val list = parseJsonObject("""{"sessions":[
        {"id":"a","title":"Fix login","origin":"terminal","originTitle":"Terminal","scope":"web","cwd":"/Users/me/web",
         "updated":1000,"activeNow":false,"ignored":false},
        {"id":"b","title":"Old idea","origin":"desktop","originTitle":"Claude desktop","scope":"web","updated":3000,"activeNow":true,"ignored":true},
        {"id":"c","origin":"other","updated":2000},
        {"id":"a","title":"duplicate"},
        {"title":"no id"}
    ],"sources":["desktop","terminal"]}""")

    @Test fun parsesOutsideListNewestFirst() {
        val s = OutsideSession.list(list)
        assertEquals(listOf("b", "c", "a"), s.map { it.id })
        val a = s.single { it.id == "a" }
        assertEquals("Terminal", a.originTitle)
        assertEquals("web", a.scope)
        assertEquals("/Users/me/web", a.cwd)
        assertFalse(a.ignored)
        val b = s.single { it.id == "b" }
        assertTrue(b.ignored)
        assertTrue(b.activeNow)
        val c = s.single { it.id == "c" }
        assertEquals("Session", c.title)
        assertEquals("another app", c.originTitle)
        assertNull(c.scope)
        assertTrue(OutsideSession.list(parseJsonObject("{}")).isEmpty())
        assertTrue(OutsideSession.list(null).isEmpty())
    }

    @Test fun captionSaysWhereAndWhen() {
        val a = OutsideSession.list(list).single { it.id == "a" }
        assertEquals("Started in Terminal · 5m ago", a.caption(nowSeconds = 1000.0 + 300))
        assertEquals("Started in Terminal · just now", a.caption(nowSeconds = 1010.0))
        assertEquals("Started in Terminal · active now", a.copy(activeNow = true).caption(nowSeconds = 99_999.0))
        assertEquals("3h ago", TimeText.ago(0.0, 3 * 3600.0 + 59))
        assertEquals("2d ago", TimeText.ago(0.0, 2 * 86_400.0))
        assertEquals("just now", TimeText.ago(100.0, 50.0))
    }

    @Test fun explainsTogetherAndTakeOver() {
        val a = OutsideSession.list(list).single { it.id == "a" }
        assertTrue("shares this same session with Terminal" in a.togetherText)
        assertTrue("opened there again" in a.togetherText)
        assertTrue("copy" in a.takeOverText && "stays as it was" in a.takeOverText)
        assertTrue("last two minutes" in a.activeWarning)
        assertTrue("shared with Terminal" in a.continuedText(OutsideSession.TOGETHER))
        assertTrue("takes “Fix login” over" in a.continuedText(OutsideSession.TAKE_OVER))
        assertTrue("Ignored" in a.ignoredText)
        assertEquals("“Fix login” shows with Web shop's sessions again.", a.shownAgainText("Web shop"))
    }

    @Test fun parsesAConversation() {
        val c = OutsideConversation.parse(parseJsonObject("""{"session":{"id":"a","title":"Fix login","origin":"terminal"},
            "items":[{"role":"user","text":"Fix it","at":5},{"role":"tool","text":"Bash\tgradle test"},{"role":"tool","text":"Read"},
                     {"role":"assistant","text":"Done."},{"role":"assistant","text":"  "}]}"""))
        assertEquals("a", c.session?.id)
        assertEquals(listOf("user", "tool", "tool", "assistant"), c.items.map { it.role })
        assertEquals(5.0, c.items[0].at)
        assertEquals("gradle test", c.items[1].toolText)
        assertEquals("Read", c.items[2].toolText)
        val gone = OutsideConversation.parse(null)
        assertNull(gone.session)
        assertTrue(gone.items.isEmpty())
    }
}
