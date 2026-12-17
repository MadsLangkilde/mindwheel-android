package dk.langkilde.mindwheel.remote

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ResponseCacheTest {
    private var now = 1_000_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val studio = ResponseCache.Owner("aaaa", "main")
    private val laptop = ResponseCache.Owner("bbbb", "main")
    private val list = jsonOf("archived" to true)

    private fun cache(disk: CacheDisk? = null) = ResponseCache(scope, disk, clock = { now }, saveDelayMs = 0).apply { use(studio) }

    private fun answer(n: Int) = jsonOf("n" to n)

    @Test fun keysAreTheSameWhateverTheOrderOfTheParamsAndIgnoreNulls() {
        assertEquals(
            ResponseCache.key("sessions.list", jsonOf("scope" to "a", "archived" to true)),
            ResponseCache.key("sessions.list", jsonOf("archived" to true, "scope" to "a", "x" to null)),
        )
        assertTrue(ResponseCache.key("sessions.list", jsonOf("scope" to "a")) != ResponseCache.key("sessions.list", jsonOf("scope" to "b")))
        assertTrue(ResponseCache.key("a", jsonOf("p" to jsonOf("y" to 1, "x" to 2))) == ResponseCache.key("a", jsonOf("p" to jsonOf("x" to 2, "y" to 1))))
    }

    @Test fun readsWritesAndLiveReadsAreToldApart() {
        assertEquals(ResponseCache.Kind.CACHED, ResponseCache.kind("sessions.list", list))
        assertEquals(ResponseCache.Kind.CACHED, ResponseCache.kind("session.get", jsonOf("id" to "s")))
        assertEquals(ResponseCache.Kind.READ, ResponseCache.kind("session.get", jsonOf("id" to "s", "since" to 4)))
        assertEquals(ResponseCache.Kind.CACHED, ResponseCache.kind("action.run", jsonOf("name" to "reminders.list", "params" to jsonOf())))
        assertEquals(ResponseCache.Kind.WRITE, ResponseCache.kind("action.run", jsonOf("name" to "reminders.add")))
        assertEquals(ResponseCache.Kind.WRITE, ResponseCache.kind("action.run", jsonOf("name" to "session.allow_always")))
        assertEquals(ResponseCache.Kind.WRITE, ResponseCache.kind("action.run", jsonOf("name" to "goals.list", "voice" to true)))
        assertEquals(ResponseCache.Kind.WRITE, ResponseCache.kind("session.send", jsonOf("id" to "s")))
        assertEquals(ResponseCache.Kind.READ, ResponseCache.kind("hello", jsonOf()))
        assertEquals(ResponseCache.Kind.READ, ResponseCache.kind("voice.say", jsonOf()))
    }

    @Test fun aFreshAnswerIsServedWithoutAskingAgainForFiveSecondsUnlessPulled() = runBlocking {
        val c = cache()
        val calls = AtomicInteger()
        suspend fun read(force: Boolean = false) = c.read("sessions.list", list, force = force) { answer(calls.incrementAndGet()) }
        assertEquals(answer(1), read())
        now += 4_000
        assertEquals(answer(1), read())
        assertEquals(1, calls.get())
        assertEquals(answer(2), read(force = true))
        now += 5_000
        assertEquals(answer(3), read())
        assertEquals(3, calls.get())
    }

    @Test fun identicalReadsInFlightAreOneRequest() = runBlocking {
        val c = cache()
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val a = async { c.read("sessions.list", list) { calls.incrementAndGet(); gate.await(); answer(7) } }
        val b = async { c.read("sessions.list", list) { calls.incrementAndGet(); gate.await(); answer(8) } }
        repeat(20) { yield() }
        gate.complete(Unit)
        assertEquals(answer(7), a.await())
        assertEquals(answer(7), b.await())
        assertEquals(1, calls.get())
    }

    @Test fun eachMacInstanceHasItsOwnAnswersAndNeverSeesAnothers() = runBlocking {
        val c = cache()
        c.read("sessions.list", list) { answer(1) }
        c.use(laptop)
        assertNull(c.peek("sessions.list", list))
        try {
            c.read("sessions.list", list, peek = true) { answer(9) }
            fail("Another Mac's answer showed")
        } catch (_: CacheMiss) {
        }
        assertEquals(answer(2), c.read("sessions.list", list) { answer(2) })
        c.use(studio.copy(instance = "other"))
        assertNull(c.peek("sessions.list", list))
        c.use(studio)
        assertEquals(answer(1), c.peek("sessions.list", list))
        c.forget("aaaa")
        assertNull(c.peek("sessions.list", list))
        c.use(laptop)
        assertEquals(answer(2), c.peek("sessions.list", list))
    }

    @Test fun aChangeMakesTheNextReadAskWhileTheOldAnswerStillShows() = runBlocking {
        val c = cache()
        c.read("sessions.list", list) { answer(1) }
        c.read("test.status", jsonOf()) { answer(1) }
        c.invalidate(ResponseCache.affectedBy("session.changed"))
        assertEquals(answer(1), c.peek("sessions.list", list))
        assertEquals(answer(2), c.read("sessions.list", list) { answer(2) })
        assertEquals(answer(1), c.read("test.status", jsonOf()) { answer(2) })
        assertFalse(ResponseCache.affectedBy("voice.sentence")("sessions.list"))
        assertTrue(ResponseCache.affectedBy("something.new")("anything"))
    }

    @Test fun aSlowOldAnswerNeverOverwritesANewerOne() = runBlocking {
        val c = cache()
        val slow = CompletableDeferred<Unit>()
        val old = async { c.read("sessions.list", list) { slow.await(); answer(1) } }
        repeat(20) { yield() }
        c.put("sessions.list", list, answer(2))
        slow.complete(Unit)
        assertEquals(answer(1), old.await())
        assertEquals(answer(2), c.peek("sessions.list", list))
    }

    @Test fun theDiskKeepsListsAndTheLastEightSessionsButNoIncognito() = runBlocking {
        val saved = HashMap<String, Map<String, ResponseCache.Entry>>()
        val disk = object : CacheDisk {
            override fun load() = saved.toMap()
            override fun save(owner: String, entries: Map<String, ResponseCache.Entry>) { saved[owner] = entries }
        }
        val c = cache(disk)
        repeat(10) { i ->
            now += 1
            c.put("session.get", jsonOf("id" to "s$i"), jsonOf("session" to jsonOf("id" to "s$i"), "items" to JsonArray(emptyList())))
        }
        c.put("session.get", jsonOf("id" to "secret"), jsonOf("session" to jsonOf("id" to "secret", "keeping" to "incognito")))
        c.put("sessions.list", list, jsonOf("sessions" to listOf(jsonOf("id" to "a"), jsonOf("id" to "secret", "keeping" to "incognito"))))
        c.put("entry.get", jsonOf("id" to "e"), answer(1))
        c.flush()
        val m = saved.getValue(studio.id)
        val sessions = m.keys.filter { it.startsWith("session.get ") }
        assertEquals(8, sessions.size)
        assertFalse(sessions.any { "secret" in it || "\"s0\"" in it || "\"s1\"" in it })
        assertFalse(m.keys.any { it.startsWith("entry.get") })
        val kept = m.getValue(ResponseCache.key("sessions.list", list)).value["sessions"] as JsonArray
        assertEquals(listOf("a"), kept.map { (it as JsonObject).text("id") })
        assertTrue(m.values.all { it.stale })

        val again = ResponseCache(scope, disk, clock = { now }).apply { use(studio) }
        assertEquals(1, (again.peek("sessions.list", list)!!["sessions"] as JsonArray).size)
        assertEquals("main", again.lastInstance("aaaa"))
        assertEquals(answer(5), again.read("sessions.list", list) { answer(5) })
    }

    @Test fun nothingIsCachedBeforeTheMacIsKnown() = runBlocking {
        val c = ResponseCache(scope, clock = { now })
        assertEquals(answer(1), c.read("sessions.list", list) { answer(1) })
        assertEquals(answer(2), c.read("sessions.list", list) { answer(2) })
        assertNull(c.peek("sessions.list", list))
    }
}
