package dk.langkilde.mindwheel.remote

import dk.langkilde.mindwheel.store.MemoryKv
import dk.langkilde.mindwheel.store.PairingStore
import dk.langkilde.mindwheel.store.Pairings
import dk.langkilde.mindwheel.store.StoredPairing
import dk.langkilde.mindwheel.store.XorCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The connection against a busy Mac: slow answers, many requests at once, a socket that dies in the background. It
 * stays connected through all of it, and only a closed socket counts as offline.
 */
class ConnectionUnderLoadTest {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val store = PairingStore(MemoryKv(), XorCipher())
    private lateinit var mac: BusyMac

    @After
    fun tearDown() {
        scope.cancel()
        runCatching { mac.close() }
        executor.shutdownNow()
    }

    private suspend fun <T> onMain(block: suspend () -> T): T = withContext(main) { block() }

    private suspend fun connect(): Pair<RemoteConnection, MutableList<ConnectionState>> {
        mac = BusyMac()
        store.savePairings(Pairings().paired(mac.stored()))
        val conn = RemoteConnection(store, scope)
        val seen = CopyOnWriteArrayList<ConnectionState>()
        onMain { conn.start() }
        withTimeout(10_000) { conn.state.first { it is ConnectionState.Connected } }
        scope.launch { conn.state.collect { seen += it } }
        delay(100)
        return conn to seen
    }

    private fun List<ConnectionState>.allConnected() = all { it is ConnectionState.Connected }

    @Test
    fun aSlowAnswerFailsOnlyItsRequestNotTheConnection() = runBlocking<Unit> {
        val (conn, seen) = connect()
        mac.delayMs["slow.thing"] = 6_000
        val e = runCatching { onMain { conn.rpc.call("slow.thing", timeoutMs = 1_000) } }.exceptionOrNull() as RemoteException
        assertEquals(ErrorCodes.TIMEOUT, e.code)
        assertEquals("ok", onMain { conn.rpc.call("quick") }.string("answer"))
        delay(6_000)
        assertTrue("stayed connected: $seen", seen.allConnected())
        assertEquals(1, mac.hellos.get())
    }

    @Test
    fun manyAnswersAndSendsAtOnceKeepItConnected() = runBlocking<Unit> {
        val (conn, seen) = connect()
        val requests = Requests(conn.rpc, conn::awaitConnected, { RemoteException(ErrorCodes.OFFLINE, "away", unsent = true) })
        mac.randomDelayMs = 400
        val calls = (1..300).map { i ->
            async(main) {
                when (i % 3) {
                    0 -> requests.write("session.send", jsonOf("id" to "s${i % 7}", "text" to "answer $i"), 30_000)
                    1 -> requests.read("sessions.list", jsonOf(), 30_000)
                    else -> requests.read("session.get", jsonOf("id" to "s${i % 7}"), 30_000)
                }
            }
        }
        val answers = withTimeout(60_000) { calls.awaitAll() }
        assertEquals(300, answers.size)
        assertTrue(answers.all { it.string("answer") == "ok" })
        assertEquals("each send went out once", 100, mac.count("session.send"))
        assertTrue("never more than 4 reads at once on the Mac: ${mac.mostReadsAtOnce}", mac.mostReadsAtOnce <= 4)
        assertTrue("stayed connected: $seen", seen.allConnected())
        assertEquals(1, mac.hellos.get())
    }

    @Test
    fun backFromTheBackgroundItMovesToAFreshSocketWithoutEverLookingOffline() = runBlocking<Unit> {
        val (conn, seen) = connect()
        mac.deafen()
        onMain { conn.onForeground(hiddenForMs = 5 * 60_000, keptAwake = false) }
        withTimeout(5_000) { conn.relinked.first { it == 1 } }
        assertEquals("ok", withTimeout(3_000) { onMain { conn.rpc.call("quick") } }.string("answer"))
        assertTrue("never offline: $seen", seen.allConnected())
        assertEquals(2, mac.hellos.get())
    }

    @Test
    fun aShortTripToTheBackgroundLeavesTheSocketAlone() = runBlocking<Unit> {
        val (conn, _) = connect()
        onMain { conn.onForeground(hiddenForMs = 3_000, keptAwake = false) }
        delay(1_000)
        assertEquals(0, conn.relinked.value)
        assertEquals(1, mac.hellos.get())
    }

    @Test
    fun afterAShortBreakAPingThatComesBackKeepsTheSocket() = runBlocking<Unit> {
        val (conn, seen) = connect()
        mac.delayMs["slow.thing"] = 6_000
        repeat(6) { async(main) { runCatching { conn.rpc.call("slow.thing", timeoutMs = 20_000) } } }
        onMain { conn.onForeground(hiddenForMs = 8_000, keptAwake = false) }
        withTimeout(3_000) { while (mac.count("ping") == 0) delay(20) }
        delay(PING_TIMEOUT_MS + 500)
        assertEquals("the busy Mac answered ping: same socket", 0, conn.relinked.value)
        assertTrue(seen.allConnected())
    }

    @Test
    fun afterAShortBreakAnUnansweredPingMovesToAFreshSocket() = runBlocking<Unit> {
        val (conn, seen) = connect()
        mac.deafen()
        onMain { conn.onForeground(hiddenForMs = 8_000, keptAwake = false) }
        withTimeout(PING_TIMEOUT_MS + 5_000) { conn.relinked.first { it == 1 } }
        assertTrue("never offline: $seen", seen.allConnected())
        assertEquals(2, mac.hellos.get())
    }

    @Test
    fun anAnswerDueOnTheOldSocketStillArrivesAfterTheMove() = runBlocking<Unit> {
        val (conn, _) = connect()
        mac.delayMs["slow.thing"] = 1_500
        val slow = async(main) { conn.rpc.call("slow.thing", timeoutMs = 10_000) }
        delay(200)
        onMain { conn.onForeground(hiddenForMs = 60_000, keptAwake = false) }
        withTimeout(5_000) { conn.relinked.first { it == 1 } }
        assertEquals("ok", withTimeout(5_000) { slow.await() }.string("answer"))
    }

    @Test
    fun writesMadeWhileAwayWaitAndGoOutOnceInOrder() = runBlocking<Unit> {
        val (conn, _) = connect()
        val requests = Requests(conn.rpc, conn::awaitConnected, { RemoteException(ErrorCodes.OFFLINE, "away", unsent = true) })
        mac.refuseConnections = true
        mac.dropAll()
        withTimeout(5_000) { conn.state.first { it !is ConnectionState.Connected } }
        val sends = (1..5).map { i ->
            async(main) { requests.write("session.send", jsonOf("id" to "s1", "text" to "message $i"), 30_000) }.also { delay(30) }
        }
        delay(500)
        assertEquals(0, mac.count("session.send"))
        mac.refuseConnections = false
        onMain { conn.retryNow() }
        withTimeout(20_000) { sends.awaitAll() }
        assertEquals((1..5).map { "message $it" }, mac.sentTexts)
    }

    @Test
    fun writesWaitingOnManyThreadsGoOutInTheOrderMade() = runBlocking<Unit> {
        val (conn, _) = connect()
        val requests = Requests(conn.rpc, conn::awaitConnected, { RemoteException(ErrorCodes.OFFLINE, "away", unsent = true) })
        mac.refuseConnections = true
        mac.dropAll()
        withTimeout(5_000) { conn.state.first { it !is ConnectionState.Connected } }
        val sends = (1..12).map { i ->
            async(kotlinx.coroutines.Dispatchers.Default) { requests.write("session.send", jsonOf("id" to "s1", "text" to "message $i"), 30_000) }
                .also { delay(20) }
        }
        delay(300)
        mac.refuseConnections = false
        onMain { conn.retryNow() }
        withTimeout(20_000) { sends.awaitAll() }
        assertEquals((1..12).map { "message $it" }, mac.sentTexts)
    }

    @Test
    fun aWriteMadeForOneMindWheelNeverGoesToTheNext() = runBlocking<Unit> {
        val (conn, _) = connect()
        val server = java.util.concurrent.atomic.AtomicReference("aaaa/main")
        val requests = Requests(conn.rpc, conn::awaitConnected, { RemoteException(ErrorCodes.OFFLINE, "away", unsent = true) }, server = { server.get() })
        mac.refuseConnections = true
        mac.dropAll()
        withTimeout(5_000) { conn.state.first { it !is ConnectionState.Connected } }
        val send = async(main) { runCatching { requests.write("session.send", jsonOf("id" to "s1", "text" to "for the first"), 30_000) } }
        delay(300)
        server.set("bbbb/main")
        mac.refuseConnections = false
        onMain { conn.retryNow() }
        val outcome = withTimeout(20_000) { send.await() }
        assertEquals(Requests.SWITCHED, (outcome.exceptionOrNull() as? RemoteException)?.code)
        assertEquals(0, mac.count("session.send"))
    }

    @Test
    fun aRequestIsForTheMacAndInstanceItWasMadeFor() {
        assertTrue(Requests.sameServer("aaaa/main", "aaaa/main"))
        assertTrue(Requests.sameServer("aaaa/", "aaaa/main"))
        assertFalse(Requests.sameServer("aaaa/main", "aaaa/client-a"))
        assertFalse(Requests.sameServer("aaaa/main", "bbbb/main"))
        assertFalse(Requests.sameServer("aaaa/main", null))
    }
}

/** A MindWheel that answers everything "ok", after a delay, and can stop hearing a socket or refuse new ones. */
private class BusyMac : AutoCloseable {
    val token = "busy-token"
    val hellos = AtomicInteger()
    val delayMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile var randomDelayMs = 0
    @Volatile var refuseConnections = false
    val sentTexts = CopyOnWriteArrayList<String>()
    private val methods = CopyOnWriteArrayList<String>()
    private val readsNow = AtomicInteger()
    @Volatile var mostReadsAtOnce = 0
    private val sockets = CopyOnWriteArrayList<WebSocket>()
    private val deaf = CopyOnWriteArrayList<WebSocket>()
    private val timer = ScheduledThreadPoolExecutor(8)
    private val held = HeldCertificate.Builder().commonName("Busy").addSubjectAlternativeName("127.0.0.1").build()
    private val fingerprint: String = MessageDigest.getInstance("SHA-256").digest(held.certificate.encoded).joinToString("") { "%02x".format(it) }
    private val server = MockWebServer()

    init {
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(held).build().sslSocketFactory())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (refuseConnections) MockResponse.Builder().code(503).build()
                else MockResponse.Builder().webSocketUpgrade(Phone()).build()
        }
        server.start(InetAddress.getLoopbackAddress(), 0)
    }

    fun stored() = StoredPairing("Busy", listOf("127.0.0.1"), server.port, fingerprint, token)

    fun count(method: String) = methods.count { it == method }

    /** The sockets open now stop hearing the phone, as a socket the network dropped while the phone slept. */
    fun deafen() { deaf += sockets }

    fun dropAll() = sockets.forEach { it.close(1001, "going away") }

    override fun close() {
        timer.shutdownNow()
        server.close()
    }

    private inner class Phone : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) { sockets += webSocket }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (webSocket in deaf) return
            val r = RemoteMessage.decode(text) as RemoteMessage.Request
            methods += r.method
            if (r.method == "hello") {
                hellos.incrementAndGet()
                webSocket.send("""{"id":"${r.id}","result":{"name":"Busy","version":1,"brain":"Claude","scopes":[],"sections":[]}}""")
                return
            }
            if (r.method == "session.send") sentTexts += r.params.string("text").orEmpty()
            val read = r.method != "session.send"
            if (read) {
                val n = readsNow.incrementAndGet()
                synchronized(this@BusyMac) { if (n > mostReadsAtOnce) mostReadsAtOnce = n }
            }
            val wait = (delayMs[r.method] ?: 0L) + if (randomDelayMs > 0) (0..randomDelayMs).random().toLong() else 0L
            timer.schedule({
                if (read) readsNow.decrementAndGet()
                webSocket.send("""{"id":"${r.id}","result":{"answer":"ok"}}""")
            }, wait, TimeUnit.MILLISECONDS)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            sockets -= webSocket
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { sockets -= webSocket }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { sockets -= webSocket }
    }
}
