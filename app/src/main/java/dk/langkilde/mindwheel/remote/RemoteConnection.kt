package dk.langkilde.mindwheel.remote

import dk.langkilde.mindwheel.store.PairingStore
import dk.langkilde.mindwheel.store.Pairings
import dk.langkilde.mindwheel.store.StoredPairing
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class HelloInfo(
    val name: String,
    val version: Int,
    val brain: String,
    val scope: String?,
    val scopes: List<Scope>,
    val sections: List<String>,
    /** The MindWheel instance open on the Mac; null from a Mac older than instances. */
    val instance: InstanceRef? = null,
    /** The launcher's port when it may start MindWheel on the Mac; null when it is off or the Mac is older. */
    val launcherPort: Int? = null,
    /** What the Mac can do that older ones couldn't (`liveVoiceTranscript`, `queue`, …); empty from older Macs. */
    val features: Set<String> = emptySet(),
    /** The MindWheel version running on the Mac ("1.4.2"), when `hello` says; see [UpdateCheck.running]. */
    val appVersion: String? = null,
    /** What its owner named this MindWheel ("Acme build server"); null from a Mac before names, which goes by [name]. */
    val title: String? = null,
    /** Whose MindWheel it is, as `owner.name` says. */
    val ownerName: String? = null,
) {
    /** What to call this MindWheel: its [title], else the computer's [name]. */
    val shownName: String get() = title ?: name

    /** It can update itself from the phone (`app.update.*`). */
    val canUpdate: Boolean get() = "update" in features

    /** Live voice writes what is said into the session, so the chat shows it from there. */
    val writesLiveVoice: Boolean get() = "liveVoiceTranscript" in features

    /** Sessions name the reply whose question waits on the user (`asking`), also one Claude went on after. */
    val followsAsking: Boolean get() = "asking" in features

    /** Claude can be signed in again from the phone (`claude.signIn.*`), and sessions say `needsSignIn`. */
    val signsInClaude: Boolean get() = "claudeSignIn" in features

    companion object {
        fun parse(o: JsonObject) = HelloInfo(
            name = o.string("name") ?: "Mac",
            version = o.int("version") ?: 1,
            brain = o.string("brain") ?: "Claude",
            scope = o.string("scope"),
            scopes = o.objects("scopes").mapNotNull(Scope::parse),
            sections = o.strings("sections"),
            instance = InstanceRef.parse(o.obj("instance")),
            launcherPort = o.obj("launcher").int("port")?.takeIf { it in 1..65535 },
            features = o.strings("features").toSet(),
            appVersion = (o.string("appVersion") ?: o.string("version"))?.takeIf { it.isNotBlank() },
            title = o.string("title")?.trim()?.takeIf { it.isNotBlank() },
            ownerName = o.obj("owner").string("name")?.trim()?.takeIf { it.isNotBlank() },
        )
    }
}

/**
 * The one WebSocket to the active Mac: tries its hosts in order, says hello with the device token, and reconnects
 * with backoff when the socket drops. [ConnectionMachine] decides what to show and how long to wait. The phone can be
 * paired with several Macs ([pairings]) and talks to one at a time; [switchTo] moves to another.
 */
class RemoteConnection(
    private val store: PairingStore,
    private val scope: CoroutineScope,
    private val launcher: MacLauncher = MacLauncher(),
) {
    val rpc = RpcChannel()

    private val _pairings = MutableStateFlow(store.loadPairings())
    /** Every paired Mac and which one is active, as stored. */
    val pairings: StateFlow<Pairings> = _pairings

    /** The Mac the phone talks to. */
    val active: StoredPairing? get() = pairings.value.active

    private val _state = MutableStateFlow<ConnectionState>(
        active?.let { ConnectionState.Connecting(it.macName, null, 0, false) } ?: ConnectionState.NotPaired,
    )
    val state: StateFlow<ConnectionState> = _state

    private val _lastHello = MutableStateFlow<HelloInfo?>(null)
    /** What the active Mac said last, kept while the connection is down so its scopes stay pickable. */
    val lastHello: StateFlow<HelloInfo?> = _lastHello

    private var loop: Job? = null
    @Volatile private var link: Link? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var cachedClient: Pair<String, OkHttpClient>? = null
    private var machine: ConnectionMachine? = null

    private val _switching = MutableStateFlow<InstanceSwitch?>(null)
    /** Set while the Mac restarts MindWheel on another instance the phone asked for, until it is back. */
    val switching: StateFlow<InstanceSwitch?> = _switching

    private val _launch = MutableStateFlow<LaunchState>(LaunchState.Idle)
    /** Asking the active Mac's launcher to start MindWheel, and what it said. */
    val launch: StateFlow<LaunchState> = _launch

    private val _restart = MutableStateFlow<RestartState>(RestartState.Idle)
    /** Restarting MindWheel on the active Mac from the phone, and how it went; see [restartMac]. */
    val restart: StateFlow<RestartState> = _restart

    /** The launcher said MindWheel runs, yet it doesn't take the connection: it may be stuck. Until it connects. */
    @Volatile private var startSaidRunning = false
    /** A fresh socket being opened beside the current one; see [freshSocket]. */
    @Volatile private var candidate: Link? = null
    private val liveness = Liveness()

    private val _tries = MutableStateFlow(0)
    /** Moves on each time a try to connect is over without getting in: the overlay's "Trying…" ends with it. */
    val tries: StateFlow<Int> = _tries

    private val _relinked = MutableStateFlow(0)
    /** Moves on each time the connection moved to a fresh socket without dropping: lists may have missed events. */
    val relinked: StateFlow<Int> = _relinked

    private val _quietUntil = MutableStateFlow(0L)
    /**
     * Until when (ms since 1970) MindWheel is expected to restart by itself (an update the phone started): the phone
     * retries every second and shows no offline message for it.
     */
    val quietUntil: StateFlow<Long> = _quietUntil
    /** Counts the `hello`s that got through, so a restart can tell a new connection from the one it began on. */
    @Volatile private var hellos = 0

    /** The user said not now to starting MindWheel on the Mac; until it connects again. */
    @Volatile private var declined = false
    /** The next try shows itself (the user asked to connect) even while MindWheel is known to be closed. */
    @Volatile private var loud = false

    /** False while Android says there is no network at all; set by the app's network callback. */
    @Volatile var networkAvailable = true
        private set

    val hello: HelloInfo? get() = (state.value as? ConnectionState.Connected)?.hello

    val pairedMacName: String? get() = active?.macName

    private fun save(p: Pairings) {
        store.savePairings(p)
        _pairings.value = p
    }

    fun start() {
        if (loop?.isActive == true) return
        val pairing = active ?: run { _state.value = ConnectionState.NotPaired; return }
        loop = scope.launch { runLoop(pairing) }
    }

    fun stop() {
        loop?.cancel()
        loop = null
        closeLink()
    }

    /**
     * The Mac said it restarts MindWheel on the instance [id] ([name]): the connection is about to close. Until the
     * next `hello` the phone says it is switching rather than that it can't reach the Mac.
     */
    fun instanceSwitching(id: String?, name: String) {
        val s = InstanceSwitch(id, name, System.currentTimeMillis())
        _switching.value = s
        machine?.reset()
        scope.launch {
            delay(SWITCH_PATIENCE_MS)
            if (_switching.value === s) _switching.value = null
        }
    }

    /**
     * Starts MindWheel on the active Mac: first just connects, in case it was opened there meanwhile; only then asks the
     * Mac's launcher to open it, and keeps trying while it starts.
     */
    fun startMac() {
        val pairing = active ?: return
        val port = pairing.launcherPort ?: return
        if (_launch.value is LaunchState.Asking) return
        _launch.value = LaunchState.Asking(pairing.macName)
        declined = false
        scope.launch {
            machine?.reset()
            loud = true
            retryNow()
            if (withTimeoutOrNull(3_000) { state.first { it is ConnectionState.Connected } } != null) {
                _launch.value = LaunchState.Idle
                return@launch
            }
            val result = launcher.start(pairing.orderedHosts, port, pairing.token)
            if (active?.isMac(pairing.fingerprint) != true) return@launch
            if (result == LaunchResult.RUNNING) startSaidRunning = true
            if (result.ok) {
                val starting = LaunchState.Starting(pairing.macName, result == LaunchResult.RUNNING, System.currentTimeMillis())
                _launch.value = starting
                machine?.reset()
                retryNow()
                delay(START_PATIENCE_MS)
                if (_launch.value === starting) _launch.value = LaunchState.Idle
            } else {
                _launch.value = LaunchState.Failed(pairing.macName, result)
            }
        }
    }

    /** The user doesn't want MindWheel started on the Mac now: a plain disconnected state, still checking quietly. */
    fun declineStart() {
        declined = true
        (state.value as? ConnectionState.MacClosed)?.let { _state.value = it.copy(declined = true) }
    }

    /** Connect now, for when MindWheel was opened on the Mac by hand: the try shows itself. */
    fun connectNow() {
        machine?.reset()
        loud = true
        retryNow()
    }

    fun dismissLaunch() {
        if (_launch.value is LaunchState.Failed) _launch.value = LaunchState.Idle
    }

    /**
     * Restarts MindWheel on the active Mac: `app.restart` while it answers ([force] even with changes not saved there),
     * else the Mac's launcher (`RESTART`), else it says to restart it on the Mac. While it restarts the phone says so,
     * reconnects by itself, and gives up after a minute.
     */
    fun restartMac(force: Boolean = false) {
        val pairing = active ?: return
        val now = _restart.value
        if (now is RestartState.Asking || now is RestartState.Restarting) return
        _restart.value = RestartState.Asking(pairing.macName)
        scope.launch {
            val answer = askAppToRestart(force)
            if (active?.isMac(pairing.fingerprint) != true) return@launch
            val begun = hellos
            val port = pairing.launcherPort
            var step = RestartFlow.afterApp(answer, port != null, pairing.macName)
            if (step == RestartStep.UseLauncher && port != null) {
                val result = launcher.restart(pairing.orderedHosts, port, pairing.token)
                if (active?.isMac(pairing.fingerprint) != true) return@launch
                step = RestartFlow.afterLauncher(result, pairing.macName)
                if (result.ok && hellos == begun && state.value is ConnectionState.Connected) closeLink()
            }
            when (val s = step) {
                RestartStep.Reconnect -> awaitRestart(pairing.macName, begun)
                is RestartStep.AskForce -> _restart.value = RestartState.Unsaved(pairing.macName, s.reason)
                is RestartStep.Explain -> _restart.value = RestartState.Failed(pairing.macName, s.message)
                RestartStep.UseLauncher -> _restart.value = RestartState.Idle
            }
        }
    }

    private suspend fun askAppToRestart(force: Boolean): AppRestartAnswer {
        if (state.value !is ConnectionState.Connected || !rpc.isOpen) return AppRestartAnswer.NoAnswer
        return try {
            AppRestartAnswer.parse(rpc.call("app.restart", jsonOf("force" to force.takeIf { it }), APP_RESTART_TIMEOUT_MS))
        } catch (e: RemoteException) {
            AppRestartAnswer.from(e, wasOpen = true)
        }
    }

    /** [begun]: [hellos] when the restart began; a later one means MindWheel is back. */
    private fun awaitRestart(mac: String, begun: Int) {
        fun back() = hellos != begun && state.value is ConnectionState.Connected
        if (back()) return restarted(mac)
        val r = RestartState.Restarting(mac, System.currentTimeMillis())
        _restart.value = r
        machine?.reset()
        declined = false
        loud = true
        retryNow()
        scope.launch {
            delay(SWITCH_PATIENCE_MS)
            if (_restart.value !== r) return@launch
            if (back()) restarted(mac)
            else _restart.value = RestartState.Failed(mac, RestartFlow.gaveUp(mac, neverLeft = hellos == begun && state.value is ConnectionState.Connected))
        }
    }

    /** Clears what restarting said (a reason to confirm, a failure, that it is back). */
    fun dismissRestart() {
        when (_restart.value) {
            is RestartState.Unsaved, is RestartState.Failed, is RestartState.Done -> _restart.value = RestartState.Idle
            else -> Unit
        }
    }

    /** MindWheel restarts by itself within [ms] (an update): reconnect quickly and quietly until then. */
    fun expectRestart(ms: Long) {
        _quietUntil.value = System.currentTimeMillis() + ms
        machine?.reset()
        declined = false
    }

    fun endQuietRestart() { _quietUntil.value = 0L }

    private val quiet: Boolean get() = System.currentTimeMillis() < _quietUntil.value

    /** Try again now instead of waiting out the backoff. Does nothing while connected. */
    fun retryNow() {
        when (state.value) {
            is ConnectionState.Unauthorized, is ConnectionState.Connected -> return
            else -> if (loop?.isActive != true) start() else wake.trySend(Unit)
        }
    }

    /**
     * The app came to the foreground after [hiddenForMs] in the background ([keptAwake]: live voice or a meeting kept
     * it running): see [ForegroundPolicy].
     */
    fun onForeground(hiddenForMs: Long = 0, keptAwake: Boolean = false) {
        when (ForegroundPolicy.step(state.value is ConnectionState.Connected, hiddenForMs, keptAwake)) {
            ForegroundStep.NOTHING -> Unit
            ForegroundStep.PING -> probe()
            ForegroundStep.FRESH_SOCKET -> freshSocket()
            ForegroundStep.RETRY_NOW -> {
                machine?.reset()
                retryNow()
            }
        }
    }

    /**
     * Asks the Mac `ping`, which it answers at once however busy it is (an older Mac answers `unknown_method`, which
     * also proves the socket works). No answer within [PING_TIMEOUT_MS]: the socket is dead though it looks open, so
     * move to a fresh one, without showing anything.
     */
    private fun probe() {
        if (state.value !is ConnectionState.Connected || probing) return
        probing = true
        scope.launch {
            val alive = try {
                rpc.call("ping", EmptyJson, PING_TIMEOUT_MS)
                true
            } catch (e: RemoteException) {
                e.code != ErrorCodes.TIMEOUT && e.code != ErrorCodes.OFFLINE
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                false
            } finally {
                probing = false
            }
            if (!alive) freshSocket()
        }
    }

    /** [changed]: the phone moved to another network (Wi-Fi to mobile data), so the socket may be dead. */
    fun onNetworkChanged(available: Boolean, changed: Boolean = true) {
        networkAvailable = available
        if (!available) return
        machine?.reset()
        if (state.value is ConnectionState.Connected) { if (changed) freshSocket() } else retryNow()
    }

    /**
     * Opens a fresh socket beside the current one, says hello on it and moves over, so the app never shows itself
     * offline for a socket that may have died unnoticed (after the background, on another network). Calls under way
     * on the old socket still get their answers there. When no fresh socket opens, the old one is closed and the
     * usual reconnecting takes over.
     */
    fun freshSocket() {
        val now = state.value as? ConnectionState.Connected ?: return
        val pairing = active ?: return
        if (candidate != null || freshening) return
        freshening = true
        scope.launch {
            try { openFresh(now, pairing) } finally { freshening = false }
        }
    }

    @Volatile private var freshening = false
    @Volatile private var probing = false

    private suspend fun openFresh(now: ConnectionState.Connected, pairing: StoredPairing) {
        run {
            val problems = mutableListOf<ConnectionProblem>()
            val hosts = listOf(now.host) + pairing.orderedHosts.filter { it != now.host }
            val opened = openFirst(hosts, pairing.port, pairing.fingerprint, problems, report = null, adopt = false)
            if (opened == null) {
                if (state.value === now) closeLink()
                return
            }
            val (fresh, host) = opened
            try {
                val info = HelloInfo.parse(rpc.call("hello", jsonOf("token" to pairing.token, "platform" to PLATFORM), 10_000, via = fresh.send))
                val old = link
                if (state.value !is ConnectionState.Connected || candidate !== fresh || old == null) {
                    fresh.retire()
                    return
                }
                candidate = null
                link = fresh
                rpc.sender = fresh.send
                rpc.binarySender = fresh.sendBytes
                rpc.heard()
                _lastHello.value = info
                hellos++
                _state.value = machine?.connected(host, info) ?: ConnectionState.Connected(now.macName, host, info)
                _relinked.value += 1
                old.drain()
            } catch (e: RemoteException) {
                if (candidate === fresh) candidate = null
                fresh.retire()
                if (e.isUnauthorized || e.code == ErrorCodes.OFFLINE) {
                    if (state.value === now) closeLink()
                }
            }
        }
    }

    /** Waits up to [timeoutMs] for a connection; false when there is none by then. */
    suspend fun awaitConnected(timeoutMs: Long): Boolean {
        if (state.value is ConnectionState.Connected && rpc.isOpen) return true
        retryNow()
        return withTimeoutOrNull(timeoutMs) { state.first { it is ConnectionState.Connected || it is ConnectionState.NotPaired } }
            ?.let { it is ConnectionState.Connected } ?: false
    }

    /** Disconnects from the active Mac and connects to [fingerprint], a paired one. */
    fun switchTo(fingerprint: String) {
        val target = pairings.value.find(fingerprint) ?: return
        if (active?.isMac(fingerprint) == true && loop?.isActive == true) return
        stop()
        save(pairings.value.activate(target.fingerprint))
        restartForActive()
    }

    /** Forgets a paired Mac. When it was the active one, the phone moves on to another, or back to pairing. */
    fun remove(fingerprint: String) {
        val wasActive = active?.isMac(fingerprint) == true
        if (wasActive) stop()
        save(pairings.value.removed(fingerprint))
        if (wasActive) restartForActive()
    }

    /** The phone's own scope on the active Mac. */
    fun setScope(scopeId: String?) {
        val a = active ?: return
        if (a.scope == scopeId) return
        save(pairings.value.updated(a.fingerprint) { it.copy(scope = scopeId) })
    }

    private fun restartForActive() {
        machine = null
        _lastHello.value = null
        _switching.value = null
        _launch.value = LaunchState.Idle
        _restart.value = RestartState.Idle
        startSaidRunning = false
        declined = false
        val next = active
        _state.value = next?.let { ConnectionState.Connecting(it.macName, null, 0, false) } ?: ConnectionState.NotPaired
        if (next != null) start()
    }

    suspend fun refreshState() {
        val current = state.value as? ConnectionState.Connected ?: return
        val info = HelloInfo.parse(rpc.call("state"))
        if (state.value !== current) return
        _lastHello.value = info
        _state.value = current.copy(hello = info)
    }

    /**
     * Pairs with the code shown on the Mac, stores what's needed to come back, and connects to it. Other paired Macs
     * stay; pairing one of them again replaces its entry. When pairing fails, the phone goes back to the Mac it had.
     */
    suspend fun pair(invite: PairingInvite, code: String, deviceName: String): StoredPairing {
        val shut = state.value as? ConnectionState.Unauthorized
        stop()
        if (active != null && shut == null) _state.value = ConnectionState.Connecting(invite.name, null, 0, false)
        var paired = false
        try {
            val problems = mutableListOf<ConnectionProblem>()
            val opened = openFirst(invite.hosts, invite.port, invite.fingerprint, problems, report = null)
                ?: throw PairingFailed(ConnectionProblem.mostTelling(problems) ?: ConnectionProblem(ConnectionProblem.Kind.TIMEOUT), invite.name)
            val r = rpc.call("pair", jsonOf("code" to code.trim(), "name" to deviceName, "platform" to PLATFORM), 15_000)
            val token = r.string("token")?.takeIf { it.isNotEmpty() }
                ?: throw RemoteException(ErrorCodes.FAILED, "The Mac didn't send a device token.")
            val p = StoredPairing(invite.name, invite.hosts, invite.port, invite.fingerprint, token, opened.second)
            save(pairings.value.paired(p))
            paired = true
            return p
        } finally {
            closeLink()
            when {
                paired -> restartForActive()
                shut != null -> _state.value = shut
                active != null -> {
                    machine = null
                    start()
                }
            }
        }
    }

    private suspend fun runLoop(initial: StoredPairing) {
        val m = machine?.takeIf { it.macName == initial.macName } ?: ConnectionMachine(initial.macName).also { machine = it }
        while (coroutineContext.isActive) {
            val pairing = pairings.value.find(initial.fingerprint) ?: initial
            val problem: ConnectionProblem
            val quiet = _state.value is ConnectionState.MacClosed && !loud
            loud = false
            if (!networkAvailable) {
                problem = ConnectionProblem(ConnectionProblem.Kind.NO_NETWORK)
            } else {
                if (!quiet) _state.value = m.trying(pairing.lastHost)
                val problems = mutableListOf<ConnectionProblem>()
                val opened = openFirst(pairing.orderedHosts, pairing.port, pairing.fingerprint, problems,
                    if (quiet) null else ({ host: String -> _state.value = m.trying(host) }))
                if (opened != null) {
                    var (l, host) = opened
                    try {
                        val hello = rpc.call("hello", jsonOf("token" to pairing.token, "platform" to PLATFORM), 10_000)
                        val info = HelloInfo.parse(hello)
                        val known = pairings.value.find(pairing.fingerprint)
                        val next = known?.afterHello(host, hello.string("name"), info)
                        if (next != null && next != known) save(pairings.value.updated(pairing.fingerprint) { next })
                        _switching.value = null
                        _launch.value = LaunchState.Idle
                        _lastHello.value = info
                        declined = false
                        startSaidRunning = false
                        hellos++
                        if (_restart.value is RestartState.Restarting) restarted(pairing.macName)
                        _state.value = m.connected(host, info)
                        rpc.heard()
                        val stalled = watchStalls()
                        try {
                            while (true) {
                                l.closed.await()
                                val next = link
                                if (next == null || next === l) break
                                l = next
                            }
                        } finally {
                            stalled.cancel()
                        }
                        problems += if (stalledOut) ConnectionProblem(ConnectionProblem.Kind.NOT_ANSWERING) else ConnectionProblem(ConnectionProblem.Kind.DROPPED)
                        stalledOut = false
                    } catch (e: RemoteException) {
                        if (e.isUnauthorized) {
                            closeLink()
                            _state.value = ConnectionState.Unauthorized(
                                "${pairing.macName} doesn't know this phone any more. Pair again to connect.",
                            )
                            return
                        }
                        problems += if (e.code == ErrorCodes.TIMEOUT) ConnectionProblem(ConnectionProblem.Kind.NOT_ANSWERING)
                        else ConnectionProblem(ConnectionProblem.Kind.OTHER, e.userMessage())
                    }
                }
                problem = if (opened != null) problems.last() else ConnectionProblem.mostTelling(problems)
                    ?: ConnectionProblem(ConnectionProblem.Kind.TIMEOUT)
            }
            closeLink()
            _tries.update { it + 1 }
            val launcherPort = pairing.launcherPort
            val greets = problem.kind != ConnectionProblem.Kind.REFUSED && launcherPort != null && networkAvailable &&
                !problem.needsUser && launcher.awake(pairing.orderedHosts, launcherPort)
            val restarting = _restart.value is RestartState.Restarting || quiet
            if (quiet && networkAvailable) {
                _state.value = m.failed(problem, System.currentTimeMillis()).first
                withTimeoutOrNull(1_000) { wake.receive() }
                continue
            }
            if (networkAvailable && mindwheelClosed(problem, greets)) {
                m.reset()
                val notAnswering = (greets && problem.kind == ConnectionProblem.Kind.TIMEOUT) || startSaidRunning
                _state.value = ConnectionState.MacClosed(pairing.macName, launcherPort != null, declined, notAnswering)
                val starting = _launch.value is LaunchState.Starting || restarting
                withTimeoutOrNull(if (starting) 2_000 else CLOSED_RECHECK_MS) { wake.receive() }
                continue
            }
            val (st, delay) = m.failed(problem, System.currentTimeMillis())
            _state.value = st
            withTimeoutOrNull(if (restarting) minOf(delay, 2_000) else delay) { wake.receive() }
        }
    }

    private fun restarted(mac: String) {
        val done = RestartState.Done(mac)
        _restart.value = done
        scope.launch {
            delay(RESTARTED_NOTICE_MS)
            if (_restart.value === done) _restart.value = RestartState.Idle
        }
    }

    @Volatile private var stalledOut = false

    /** Closes the socket when MindWheel has sent nothing for long while requests wait; see [Liveness]. */
    private fun watchStalls(): Job = scope.launch {
        while (isActive) {
            delay(5_000)
            if (liveness.stalled(System.currentTimeMillis(), rpc.lastHeardAt, rpc.oldestWaitingSince)) {
                stalledOut = true
                closeLink()
                return@launch
            }
        }
    }

    /** [adopt]: make it the connection's socket while it opens; a fresh one beside the current socket isn't. */
    private suspend fun openFirst(
        hosts: List<String>, port: Int, fingerprint: String, problems: MutableList<ConnectionProblem>,
        report: ((String) -> Unit)?, adopt: Boolean = true,
    ): Pair<Link, String>? {
        val client = clientFor(fingerprint) ?: run {
            problems += ConnectionProblem(ConnectionProblem.Kind.CERTIFICATE)
            return null
        }
        for (host in hosts) {
            report?.invoke(host)
            val l = Link()
            if (adopt) link = l else candidate = l
            val url = "wss://${if (':' in host) "[$host]" else host}:$port/"
            l.socket = client.newWebSocket(Request.Builder().url(url).build(), l)
            val ok = withTimeoutOrNull(4_000) { runCatching { l.opened.await() }.isSuccess } ?: false
            if (ok && (adopt || candidate === l)) {
                if (adopt) {
                    rpc.sender = l.send
                    rpc.binarySender = l.sendBytes
                }
                return l to host
            }
            problems += l.problem ?: ConnectionProblem(ConnectionProblem.Kind.TIMEOUT)
            if (link === l) link = null
            if (candidate === l) candidate = null
            l.socket?.cancel()
            if (!adopt && !ok) continue
            if (!adopt) return null
        }
        return null
    }

    private fun clientFor(fingerprint: String): OkHttpClient? {
        cachedClient?.let { (fp, c) -> if (fp == fingerprint) return c }
        val tm = runCatching { PinnedTrustManager(fingerprint) }.getOrNull() ?: return null
        val c = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(PING_INTERVAL_S, TimeUnit.SECONDS)
            .sslSocketFactory(tm.socketFactory(), tm)
            .hostnameVerifier { _, _ -> true }
            .build()
        cachedClient = fingerprint to c
        return c
    }

    private fun closeLink() {
        candidate?.let { c ->
            candidate = null
            c.retire()
        }
        val l = link ?: return
        link = null
        rpc.failAll()
        l.socket?.close(1000, null)
        l.closed.complete(Unit)
    }

    private inner class Link : WebSocketListener() {
        var socket: WebSocket? = null
        val opened = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        @Volatile var problem: ConnectionProblem? = null
        @Volatile private var retired = false
        val send: (String) -> Boolean = { text -> socket?.send(text) ?: false }
        val sendBytes: (ByteArray) -> Boolean = { bytes -> socket?.send(bytes.toByteString()) ?: false }

        /** No longer used: close it and fail what still waits on it. */
        fun retire() {
            retired = true
            rpc.failVia(send)
            socket?.close(1000, null)
            closed.complete(Unit)
        }

        /** Replaced by a fresh socket: let the answers still due arrive, then close it. */
        fun drain() {
            retired = true
            scope.launch {
                withTimeoutOrNull(DRAIN_MS) { while (rpc.waitingOn(send) > 0) delay(100) }
                rpc.failVia(send)
                socket?.close(1000, null)
            }
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            opened.complete(Unit)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            when {
                link === this -> rpc.onText(text)
                candidate === this || retired -> rpc.onText(text, events = false)
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (link === this) rpc.onBinary(bytes.toByteArray())
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = ended()

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            problem = ConnectionProblem.from(t)
            opened.completeExceptionally(t)
            ended()
        }

        private fun ended() {
            if (link === this) rpc.failAll() else rpc.failVia(send)
            closed.complete(Unit)
        }
    }
}

/** Pairing couldn't reach the Mac at all. */
class PairingFailed(val problem: ConnectionProblem, val macName: String) : Exception(problem.message(macName))

/** Sent with `pair` and `hello`, so the Mac sends this phone only builds it can install. */
const val PLATFORM = "android"

/**
 * Whether to offer starting MindWheel on [mac]: the phone can't reach it, the network is there, it is the Mac the phone
 * paired with (no certificate trouble), and the Mac said it has a launcher.
 */
fun canStartMindWheel(mac: StoredPairing?, state: ConnectionState): Boolean {
    if (state is ConnectionState.MacClosed) return mac?.launcherPort != null
    val problem = when (state) {
        is ConnectionState.Unreachable -> state.problem
        is ConnectionState.Reconnecting -> state.problem
        else -> return false
    }
    return mac?.launcherPort != null && problem.kind != ConnectionProblem.Kind.NO_NETWORK && !problem.needsUser
}

/** How long the phone says MindWheel is restarting on another instance before it shows the plain connection state again. */
const val SWITCH_PATIENCE_MS = 60_000L

/** How often the phone checks quietly whether MindWheel was opened on a Mac where it is closed. */
const val CLOSED_RECHECK_MS = 10_000L

/** How long the phone says MindWheel is starting after the launcher said OK. */
const val START_PATIENCE_MS = 45_000L

/** `app.restart` answers at once from a MindWheel that works; one that doesn't within this may hang. */
const val APP_RESTART_TIMEOUT_MS = 8_000L

/**
 * How often the socket pings the Mac. A pong missing by the next ping means the socket is dead: that, or the socket
 * closing, is what counts as offline.
 */
const val PING_INTERVAL_S = 15L
const val PING_TIMEOUT_MS = 4_000L

/** How long a socket replaced by a fresh one stays open for the answers still due on it. */
const val DRAIN_MS = 30_000L

/** How long "MindWheel restarted" stays once the phone is back. */
const val RESTARTED_NOTICE_MS = 8_000L

/** Restarting MindWheel on the active Mac from the phone. */
sealed interface RestartState {
    data object Idle : RestartState
    /** Asking MindWheel (`app.restart`) or the Mac's launcher. */
    data class Asking(val macName: String) : RestartState
    /** It restarts; the phone reconnects. */
    data class Restarting(val macName: String, val sinceMillis: Long) : RestartState
    /** MindWheel has changes that aren't saved, so it didn't: show [reason] and offer "Restart anyway". */
    data class Unsaved(val macName: String, val reason: String) : RestartState
    data class Failed(val macName: String, val message: String) : RestartState
    /** It restarted and the phone is connected again. */
    data class Done(val macName: String) : RestartState
}

/** Asking a Mac's launcher to start MindWheel there. */
sealed interface LaunchState {
    data object Idle : LaunchState
    data class Asking(val macName: String) : LaunchState
    /** The launcher said OK; [wasRunning] when MindWheel ran already. */
    data class Starting(val macName: String, val wasRunning: Boolean, val sinceMillis: Long) : LaunchState
    data class Failed(val macName: String, val result: LaunchResult) : LaunchState
}
