package dk.langkilde.mindwheel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SharedLoadsTest {
    /** Like the app's scope: a failed load fails only its own callers. */
    private fun TestScope.appScope() = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext[Job]))

    @Test fun aLoadFinishesAndIsKeptAfterItsScreenLeft() = runTest {
        val last = LastLoaded()
        val loads = SharedLoads(appScope(), last)
        val mac = CompletableDeferred<String>()
        val screen = launch { loads.load<String>("home", join = true) { mac.await() } }
        advanceUntilIdle()
        screen.cancel()
        mac.complete("overview")
        advanceUntilIdle()
        assertEquals("overview", last["home"])
    }

    @Test fun comingBackJoinsTheLoadUnderWay() = runTest {
        val loads = SharedLoads(appScope(), LastLoaded())
        var calls = 0
        val mac = CompletableDeferred<String>()
        val first = async { loads.load("board") { calls++; mac.await() } }
        advanceUntilIdle()
        val again = async { loads.load("board", join = true) { calls++; "second" } }
        advanceUntilIdle()
        mac.complete("first")
        assertEquals("first", first.await())
        assertEquals("first", again.await())
        assertEquals(1, calls)
    }

    @Test fun aReloadAfterAChangeStartsAnewAndAnOlderAnswerDoesNotOverwriteIt() = runTest {
        val last = LastLoaded()
        val loads = SharedLoads(appScope(), last)
        val old = CompletableDeferred<String>()
        val stale = async { loads.load("sessions", join = false) { old.await() } }
        advanceUntilIdle()
        assertEquals("new", loads.load("sessions", join = false) { "new" })
        old.complete("old")
        assertEquals("old", stale.await())
        assertEquals("new", last["sessions"])
    }

    @Test fun aFailedLoadKeepsTheLastValueAndTheNextOneRunsAgain() = runTest {
        val last = LastLoaded()
        val loads = SharedLoads(appScope(), last)
        assertEquals("one", loads.load("k", join = true) { "one" })
        runCatching { loads.load("k", join = true) { error("offline") } }
        assertEquals("one", last["k"])
        assertEquals("two", loads.load("k", join = true) { "two" })
        assertEquals("two", last["k"])
    }

    @Test fun anotherMacsLoadsWriteNothing() = runTest {
        val last = LastLoaded()
        val loads = SharedLoads(appScope(), last)
        val mac = CompletableDeferred<String>()
        val pending = async { loads.load("home", join = true) { mac.await() } }
        advanceUntilIdle()
        loads.clear()
        mac.complete("from the last Mac")
        pending.await()
        assertNull(last["home"])
    }
}
