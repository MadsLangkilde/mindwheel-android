package dk.langkilde.mindwheel.remote

import dk.langkilde.mindwheel.delivery.Delivery
import dk.langkilde.mindwheel.delivery.DeliveryLists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Reminders and test builds keep to the chosen scope (remote-api.md, Only the selected scope). */
class ScopedListsTest {
    private val scopes = listOf(
        Scope("everything", "Overview", "acme", "Acme", wide = true, all = true),
        Scope("mobile", "Mobile", "acme", "Acme", shows = listOf("mobile", "android", "ios")),
        Scope("android", "Android", "acme", "Acme", shows = listOf("android")),
        Scope("web", "Web", "shop", "Shop", shows = listOf("web")),
    )

    private val reminders = parseJsonObject(
        """
        {"reminders":[{"id":"reminders/a","title":"Ship the beta","scope":"android","due":"2026-12-24"},
                      {"id":"reminders/b","title":"Call the dentist","scope":null},
                      {"id":"reminders/c","title":"Renew the domain","scope":"web"}]}
        """.trimIndent(),
    )!!

    @Test
    fun aReminderShowsInItsScopeAndOneOfNoScopeOnlyWithEverything() {
        val all = reminders.objects("reminders")
        val mobile = Scopes.visible("mobile", scopes)
        assertEquals(listOf("Ship the beta"), ScopedReminders.keep(all, mobile).map { it.string("title") })
        assertEquals(listOf("Renew the domain"), ScopedReminders.keep(all, Scopes.visible("web", scopes)).map { it.string("title") })
        assertEquals(3, ScopedReminders.keep(all, Scopes.visible("everything", scopes)).size)
        assertEquals(3, ScopedReminders.keep(all, null).size)
    }

    @Test
    fun anOlderMacsAnswerIsKeptToTheScopeAndCountedAgain() {
        val o = ActionOutcome(ActionOutcome.Status.DONE, "3 reminders. The first: Call the dentist.", reminders, dataElement = reminders)
        val kept = ScopedReminders.keep(o, Scopes.visible("mobile", scopes))
        assertEquals("1 reminder. The first: Ship the beta, due 2026-12-24.", kept.speech)
        assertEquals(listOf("reminders/a"), kept.data.objects("reminders").map { it.string("id") })
        assertEquals(o, ScopedReminders.keep(o, null))
        assertEquals("No reminders in this scope.", ScopedReminders.keep(o, setOf("ios")).speech)
    }

    @Test
    fun theRemindersOfNoScopeAreInTheScopeThatShowsEverything() {
        assertEquals("Overview", ScopedReminders.elsewhere("android", scopes))
        assertNull(ScopedReminders.elsewhere("everything", scopes))
        assertNull(ScopedReminders.elsewhere("android", scopes.drop(1)))
    }

    @Test
    fun aTargetSaysItsScopeAndTheAnswerWhoseBuildsItLists() {
        val status = parseJsonObject(
            """{"targets":[{"id":"a1","scope":"android","type":"android"},{"id":"w1","type":"web"}],"scopes":["android","ios","mobile"],"all":false}""",
        )
        assertEquals(listOf("android", null), TestTarget.list(status).map { it.scope })
        assertEquals(setOf("android", "ios", "mobile"), TestTarget.covers(status, "mobile"))
        assertNull(TestTarget.covers(parseJsonObject("""{"targets":[],"scopes":["web"],"all":true}"""), "everything"))
        assertEquals(setOf("mobile"), TestTarget.covers(parseJsonObject("""{"targets":[]}"""), "mobile"))
        assertEquals(emptySet<String>(), TestTarget.covers(parseJsonObject("""{"targets":[]}"""), null))
    }

    private fun build(id: String, scope: String?) = Delivery(id, scope, "t", "apk", id, null, null)

    @Test
    fun theBuildsOfTheScopesAnAnswerCoversFollowItAndOthersStay() {
        val old = listOf(build("gone", "android"), build("web", "web"), build("loose", null), build("kept", "ios"))
        val fresh = listOf(build("kept", "ios"))
        assertEquals(listOf("kept", "web"), DeliveryLists.replaced(old, setOf("android", "ios", "mobile"), fresh).map { it.id })
        assertEquals(listOf("kept"), DeliveryLists.replaced(old, null, fresh).map { it.id })
        assertEquals(listOf("kept", "gone", "web"), DeliveryLists.replaced(old, setOf("mobile"), fresh).map { it.id })
    }
}
