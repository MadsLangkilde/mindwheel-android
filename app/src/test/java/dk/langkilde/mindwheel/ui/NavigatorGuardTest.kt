package dk.langkilde.mindwheel.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigatorGuardTest {
    private val chat = Screen.SessionChat("s1", "Question")

    @Test
    fun aGuardedScreenIsLeftOnlyOnceAnswered() {
        val n = Navigator(NavState.initial(Mode.PLAN))
        n.go(chat)
        var pending: (() -> Unit)? = null
        n.guard = LeaveGuard { leave -> pending = leave; true }
        assertTrue(n.back())
        assertEquals(chat, n.state.top)
        pending!!()
        assertEquals(Screen.Home(), n.state.top)
        assertEquals(null, n.guard)
    }

    @Test
    fun aGuardThatDoesNotAskLetsTheUserLeave() {
        val n = Navigator(NavState.initial(Mode.PLAN))
        n.go(chat)
        n.guard = LeaveGuard { false }
        n.selectTab(Screen.Backlog)
        assertEquals(Screen.Backlog, n.state.top)
    }
}
