package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickWorkTest {
    @Test fun eachNonEmptyLineIsATaskWithoutItsListMarker() {
        val text = """
            Fix the login timeout
              - Add a logout button
            * Dark mode
            • Bigger icons

            1. Faster sync
            2) Offline notes
            - [ ] Export as PDF
        """.trimIndent()
        assertEquals(
            listOf("Fix the login timeout", "Add a logout button", "Dark mode", "Bigger icons", "Faster sync", "Offline notes", "Export as PDF"),
            QuickWork.titles(text),
        )
        assertEquals(emptyList<String>(), QuickWork.titles(" \n\n  "))
        assertEquals(listOf("2026 plan"), QuickWork.titles("2026 plan"))
    }

    @Test fun aDescriptionIsOfferedForOneTaskOnly() {
        assertTrue(QuickWork.takesDescription(""))
        assertTrue(QuickWork.takesDescription("One\n\n"))
        assertFalse(QuickWork.takesDescription("One\nTwo"))
        assertEquals("Create task", QuickWork.createLabel(1))
        assertEquals("Create 3 tasks", QuickWork.createLabel(3))
    }

    @Test fun paramsSendTheTextAndOnlyWhatApplies() {
        val one = QuickWork.params("android", "Fix it", bug = true, description = "  It times out. ", factory = null, start = true)
        assertEquals("android", one.string("scope"))
        assertEquals("Fix it", one.string("text"))
        assertEquals("bug", one.string("kind"))
        assertEquals("It times out.", one.string("description"))
        assertNull(one["factory"])
        assertNull(one["start"])

        val many = QuickWork.params(null, "One\nTwo", bug = false, description = "left over", factory = "f1", start = true)
        assertNull(many["scope"])
        assertEquals("pbi", many.string("kind"))
        assertNull(many["description"])
        assertEquals("f1", many.string("factory"))
        assertEquals(true, many.bool("start"))

        assertNull(QuickWork.params(null, "One", false, "", "f1", start = false)["start"])
        assertNull(QuickWork.params(null, "One", false, "   ", null, false)["description"])
    }

    @Test fun queueParamsListWorkItemsAsStrings() {
        val q = QuickWork.queueParams("f1", listOf(12, 7))
        assertEquals("f1", q.string("factory"))
        assertEquals(JsonArray(listOf(JsonPrimitive("12"), JsonPrimitive("7"))), q["work_items"])
        assertNull(q["remove"])
        assertEquals(true, QuickWork.queueParams("f1", listOf(12), remove = true).bool("remove"))
    }

    @Test fun theResultIsShownAsTheMacSaysIt() {
        val r = QuickWork.Result.parse(parseJsonObject(
            """{"created": [{"id": 41, "title": "One"}, {"title": "Two"}], "failed": [], "queuedIn": "Pixel", "started": true,
               "text": "Created 2 tasks (#41), queued in Pixel, and started it."}""",
        )!!)
        assertEquals(listOf(QuickWork.Created(41, "One"), QuickWork.Created(null, "Two")), r.created)
        assertEquals("Pixel", r.queuedIn)
        assertTrue(r.started)
        assertFalse(r.anyFailed)
        assertEquals("Created 2 tasks (#41), queued in Pixel, and started it.", r.text)
    }

    @Test fun failuresAreSaidEvenWithoutText() {
        val r = QuickWork.Result.parse(parseJsonObject("""{"created": [], "failed": [{"title": "One", "error": "No tracker"}], "started": false}""")!!)
        assertTrue(r.anyFailed)
        assertEquals("Couldn't create “One”: No tracker", r.text)
        assertEquals("Created 1 task.", QuickWork.Result.parse(parseJsonObject("""{"created": [{"title": "A"}]}""")!!).text)
    }

    @Test fun onlyMacsWithTheFeatureHaveIt() {
        val hello = HelloInfo("Mac", 1, "Claude", null, emptyList(), emptyList())
        assertFalse(QuickWork.supported(null))
        assertFalse(QuickWork.supported(hello))
        assertFalse(QuickWork.supported(hello.copy(features = setOf("queue", "senders"))))
        assertTrue(QuickWork.supported(hello.copy(features = setOf("queue", "quickWork"))))
    }
}
