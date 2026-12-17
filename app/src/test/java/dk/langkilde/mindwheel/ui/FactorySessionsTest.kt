package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.Scope
import dk.langkilde.mindwheel.remote.parseJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FactorySessionsTest {
    private fun s(id: String, scope: String? = "app", about: String? = null, lead: String? = null, archived: Boolean = false, updated: Double = 0.0) =
        SessionInfo(id, id, "build", "solo", "idle", false, updated, 0, scope, archived = archived, lead = lead, aboutFactoryId = about)

    private fun f(id: String, vararg scopes: String) = Factory(id, id, "running", null, 1, emptyList(), emptyList(), scopes = scopes.toList())

    @Test fun readsTheFactoryASessionIsAbout() {
        val p = SessionInfo.parse(parseJsonObject("""{"id":"a","space":"build","aboutFactory":{"id":"bugs","name":"Bug fixer"}}""")!!)
        assertEquals("bugs", p.aboutFactoryId)
        assertEquals("Bug fixer", p.aboutFactoryName)
        assertNull(SessionInfo.parse(parseJsonObject("""{"id":"b","space":"build"}""")!!).aboutFactoryId)
    }

    @Test fun readsWhereAFactoryWorksAsIdsOrObjects() {
        assertEquals(listOf("a", "b"), Factory.parse(parseJsonObject("""{"id":"x","scopes":["a","b"]}""")!!).scopes)
        assertEquals(listOf("a"), Factory.parse(parseJsonObject("""{"id":"x","scopes":[{"id":"a","title":"A"}]}""")!!).scopes)
        assertEquals(emptyList<String>(), Factory.parse(parseJsonObject("""{"id":"x"}""")!!).scopes)
    }

    @Test fun sessionsAboutAListedFactoryGoUnderItAndNowhereElse() {
        val g = SessionGroups.build(
            listOf(s("plain"), s("about", about = "bugs", updated = 2.0), s("helper", lead = "about"), s("other", about = "elsewhere")),
            listOf("app" to "App"),
            listOf(f("bugs"), f("empty")),
        )
        assertEquals(listOf("bugs", "empty"), g.factories.map { it.factory.id })
        assertEquals(listOf("about" to 1, "helper" to 2), g.factories[0].rows.map { it.session.id to it.indent })
        assertTrue(g.factories[1].rows.isEmpty())
        assertEquals(setOf("plain", "other"), g.groups.single().rows.map { it.session.id }.toSet())
    }

    @Test fun archivedSessionsAboutAFactoryStayInTheArchive() {
        val g = SessionGroups.build(listOf(s("old", about = "bugs", archived = true)), emptyList(), listOf(f("bugs")))
        assertTrue(g.factories.single().rows.isEmpty())
        assertEquals(listOf("old"), g.archived.map { it.id })
    }

    @Test fun onlyFactoriesThatWorkInTheProjectAreRelevant() {
        val scopes = listOf(
            Scope("shop", "Shop", project = "shop", wide = true), Scope("shop-ios", "iOS", project = "shop"), Scope("shop-web", "Web", project = "shop"),
            Scope("blog", "Blog", project = "blog", wide = true),
        )
        val all = listOf(f("ios", "shop-ios"), f("web", "shop-web"), f("wide", "shop"), f("blog", "blog"), f("old"))
        assertEquals(all, Factory.relevant(all, null, scopes))
        assertEquals(listOf("ios", "wide", "old"), Factory.relevant(all, "shop-ios", scopes).map { it.id })
        assertEquals(listOf("ios", "web", "wide", "old"), Factory.relevant(all, "shop", scopes).map { it.id })
        assertEquals(listOf("blog", "old"), Factory.relevant(all, "blog", scopes).map { it.id })
    }

    @Test fun startingFromAFactoryMakesABuildSessionAboutIt() {
        assertEquals(Screen.NewSession("build", factory = "bugs", factoryName = "Bug fixer"), newSessionFrom(Screen.FactoryBoard("bugs", "Bug fixer"), Mode.PLAN))
        assertEquals(Screen.NewSession("build", factory = "bugs"), newSessionFrom(Screen.FactoryItem("bugs", 7, "Fix it"), Mode.PLAN))
        assertEquals(Screen.NewSession("plan"), newSessionFrom(Screen.FactoryEditor(null), Mode.PLAN))
        assertEquals(Screen.NewSession("build"), newSessionFrom(Screen.Factories, Mode.BUILD))
        assertEquals(Screen.NewSession("plan"), newSessionFrom(Screen.Home(), Mode.PLAN))
    }

    @Test fun restoreSaysWhetherTheSessionIsBackOrGone() {
        val back = RestoreOutcome.parse(parseJsonObject("""{"restored":true,"session":{"id":"a","title":"Fix login","space":"build"}}""")!!)
        assertEquals("Fix login", (back as RestoreOutcome.Restored).session?.title)
        val gone = RestoreOutcome.parse(parseJsonObject("""{"gone":true,"message":"Its copy of the code was deleted."}""")!!)
        assertEquals(RestoreOutcome.Gone("Its copy of the code was deleted."), gone)
        assertTrue(RestoreOutcome.parse(parseJsonObject("""{"gone":true}""")!!) is RestoreOutcome.Gone)
    }

    @Test fun aLinkedConversationSaysWhereItLives() {
        val meeting = SessionInfo.parse(parseJsonObject("""{"id":"link:meeting:x","link":{"screen":"meeting","id":"x"}}""")!!)
        assertEquals("It lives with its meeting.", RestoreOutcome.linkHome(meeting))
        val ask = SessionInfo.parse(parseJsonObject("""{"id":"link:ask:shop"}""")!!)
        assertEquals("It lives in Ask on the Mac.", RestoreOutcome.linkHome(ask))
    }
}
