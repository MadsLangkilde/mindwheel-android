package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.Scope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewTaskRulesTest {
    private val scopes = listOf(
        Scope("app", "App", project = "p1", projectTitle = "App", wide = true),
        Scope("android", "Android", project = "p1", projectTitle = "App"),
        Scope("web", "Web", project = "p2", projectTitle = "Web", wide = true),
    )

    private fun factory(id: String, status: String = "running", vararg scopes: String) =
        Factory(id, id.uppercase(), status, null, 1, emptyList(), emptyList(), scopes = scopes.toList())

    @Test fun theFormStartsInThePhonesProjectUnlessItsFactoryWorksElsewhere() {
        assertEquals("android", NewTaskRules.startScope("android", null, scopes))
        assertEquals("android", NewTaskRules.startScope("android", factory("f", "running", "android"), scopes))
        assertEquals("android", NewTaskRules.startScope("android", factory("f", "running", "app"), scopes))
        assertEquals("web", NewTaskRules.startScope("android", factory("f", "running", "web"), scopes))
        assertEquals("android", NewTaskRules.startScope("android", factory("f"), scopes))
        assertEquals("android", NewTaskRules.startScope("android", factory("f", "running", "gone"), scopes))
    }

    @Test fun theFactoryItWasOpenedFromIsAChoiceWhereverItWorks() {
        val a = factory("a")
        val b = factory("b")
        assertEquals(listOf(a, b), NewTaskRules.choices(listOf(a, b), null))
        assertEquals(listOf(a, b), NewTaskRules.choices(listOf(a, b), b))
        val elsewhere = factory("c", "paused", "web")
        assertEquals(listOf(elsewhere, a), NewTaskRules.choices(listOf(a), elsewhere))
    }

    @Test fun startingIsOfferedWhileItIsntTakingWork() {
        assertFalse(NewTaskRules.offersStart(factory("f", "running")))
        listOf("paused", "stopped", "never", "windingDown").forEach { assertTrue(it, NewTaskRules.offersStart(factory("f", it))) }
        assertEquals("Resume F", NewTaskRules.startLabel(factory("f", "paused")))
        assertEquals("Start F", NewTaskRules.startLabel(factory("f", "stopped")))
    }
}
