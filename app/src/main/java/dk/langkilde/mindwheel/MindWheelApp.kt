package dk.langkilde.mindwheel

import dk.langkilde.mindwheel.remote.Guests
import dk.langkilde.mindwheel.ui.Screen
import dk.langkilde.mindwheel.remote.JoinProof
import dk.langkilde.mindwheel.remote.NetworkInfo
import dk.langkilde.mindwheel.remote.PersonSigner
import dk.langkilde.mindwheel.store.KeystoreSigner
import dk.langkilde.mindwheel.store.NsdNearbyBrowser
import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import dk.langkilde.mindwheel.delivery.BuildProblem
import dk.langkilde.mindwheel.delivery.BuildProgress
import dk.langkilde.mindwheel.delivery.BuildsStarting
import dk.langkilde.mindwheel.delivery.Deliveries
import dk.langkilde.mindwheel.delivery.Delivery
import dk.langkilde.mindwheel.meeting.LiveMeeting
import dk.langkilde.mindwheel.remote.ActionInfo
import dk.langkilde.mindwheel.remote.ActionOutcome
import dk.langkilde.mindwheel.remote.ActionRunner
import dk.langkilde.mindwheel.remote.BinaryFrame
import dk.langkilde.mindwheel.remote.BuildFromPicks
import dk.langkilde.mindwheel.remote.ClaudeSignIn
import dk.langkilde.mindwheel.remote.SignInCallbackServer
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.EmptyJson
import dk.langkilde.mindwheel.remote.ErrorCodes
import dk.langkilde.mindwheel.remote.InstanceList
import dk.langkilde.mindwheel.remote.InstanceSwitchAnswer
import dk.langkilde.mindwheel.remote.RemoteConnection
import dk.langkilde.mindwheel.remote.RemoteException
import dk.langkilde.mindwheel.remote.RemoteMessage
import dk.langkilde.mindwheel.remote.RpcChannel
import dk.langkilde.mindwheel.remote.SessionGone
import dk.langkilde.mindwheel.remote.Scopes
import dk.langkilde.mindwheel.remote.SkillInfo
import dk.langkilde.mindwheel.remote.TestSources
import dk.langkilde.mindwheel.remote.TestTarget
import dk.langkilde.mindwheel.remote.Usage
import dk.langkilde.mindwheel.remote.bool
import dk.langkilde.mindwheel.remote.FixAsked
import dk.langkilde.mindwheel.remote.deliverTest
import dk.langkilde.mindwheel.remote.fixBuild
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.MindWheelLink
import dk.langkilde.mindwheel.remote.PairOfferListener
import dk.langkilde.mindwheel.remote.TailnetComputer
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.string
import dk.langkilde.mindwheel.remote.text
import dk.langkilde.mindwheel.remote.userMessage
import dk.langkilde.mindwheel.store.AppSettings
import dk.langkilde.mindwheel.store.KeystoreCipher
import dk.langkilde.mindwheel.store.PairingStore
import dk.langkilde.mindwheel.store.PrefsKeyValueStore
import dk.langkilde.mindwheel.voice.AndroidApiAudio
import dk.langkilde.mindwheel.voice.AndroidKeylessDevice
import dk.langkilde.mindwheel.voice.LiveChat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dk.langkilde.mindwheel.voice.LivePrefs
import dk.langkilde.mindwheel.voice.VoiceLocale
import dk.langkilde.mindwheel.voice.NewSessionSpec
import dk.langkilde.mindwheel.voice.SayResult
import dk.langkilde.mindwheel.voice.VoiceConfig
import dk.langkilde.mindwheel.voice.VoiceApi
import dk.langkilde.mindwheel.voice.VoiceConversation
import dk.langkilde.mindwheel.voice.VoiceEngine
import dk.langkilde.mindwheel.voice.VoiceRemote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import dk.langkilde.mindwheel.remote.CacheMiss
import dk.langkilde.mindwheel.remote.CacheMode
import dk.langkilde.mindwheel.remote.ResponseCache
import dk.langkilde.mindwheel.store.CacheFiles
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import dk.langkilde.mindwheel.remote.coalesce
import kotlinx.serialization.json.JsonObject

/**
 * A message for the user, in the layout under the top bar; [route] is
 * where [action] leads (a `ui.Screen`, or "test").
 */
data class Notice(
    val text: String,
    val action: String? = null,
    val route: Any? = null,
    val error: Boolean = false,
    val id: Long = System.nanoTime(),
)

/** The last value each place on screen loaded, for the most recent places only. */
class LastLoaded(private val max: Int = 120) {
    private val values = object : LinkedHashMap<String, Any?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any?>?) = size > max
    }

    @Synchronized operator fun get(key: String): Any? = values[key]
    @Synchronized operator fun set(key: String, value: Any?) { values[key] = value }
    @Synchronized fun clear() = values.clear()
}

/**
 * Loads under way, by [LastLoaded] key. Each runs in [scope], so it finishes and fills [last] even when the screen that
 * asked has closed; a screen coming back joins the one under way instead of starting over. Only the newest load for a
 * key writes its value.
 */
class SharedLoads(private val scope: CoroutineScope, private val last: LastLoaded) {
    private class Run(val id: Long, val result: Deferred<Any?>)

    private val running = HashMap<String, Run>()
    private var next = 0L
    private val _active = MutableStateFlow(0)
    /** How many loads are under way: a thin line under the top bar shows while one takes a moment. */
    val active: StateFlow<Int> = _active

    /** [join]: wait for a load of [key] already under way rather than start another. */
    @Suppress("UNCHECKED_CAST")
    suspend fun <T> load(key: String, join: Boolean = false, context: CoroutineContext = EmptyCoroutineContext, load: suspend () -> T): T {
        val run = synchronized(this) {
            running[key]?.takeIf { join && it.result.isActive } ?: run {
                val id = ++next
                Run(id, scope.async(context, start = CoroutineStart.LAZY) {
                    _active.update { it + 1 }
                    try {
                        load().also { v -> synchronized(this@SharedLoads) { if (running[key]?.id == id) last[key] = v } }
                    } finally {
                        _active.update { it - 1 }
                        synchronized(this@SharedLoads) { if (running[key]?.id == id) running.remove(key) }
                    }
                }).also { running[key] = it }
            }
        }
        run.result.start()
        return run.result.await() as T
    }

    /** Another Mac: loads under way for the last one write nothing. */
    @Synchronized fun clear() = running.clear()
}

/** A yes-or-no the Mac asked before a risky action. */
class ConfirmationBroker {
    data class Question(val text: String, val answer: CompletableDeferred<Boolean>)

    private val _pending = MutableStateFlow<Question?>(null)
    val pending: StateFlow<Question?> = _pending

    suspend fun ask(text: String): Boolean {
        val q = Question(text, CompletableDeferred())
        _pending.value = q
        return try { q.answer.await() } finally { if (_pending.value === q) _pending.value = null }
    }

    fun answer(yes: Boolean) { _pending.value?.answer?.complete(yes) }
}

private class RpcVoiceRemote(private val rpc: RpcChannel, private val loadConfig: suspend () -> VoiceConfig) : VoiceRemote {
    override suspend fun config() = loadConfig()
    override suspend fun start(scope: String?, forceKeyless: Boolean, session: String?, newSession: NewSessionSpec?): Pair<String, VoiceEngine?> {
        val r = rpc.call("voice.start", jsonOf(
            "scope" to scope, "engine" to if (forceKeyless) "keyless" else null, "session" to session,
            "newSession" to newSession?.let {
                jsonOf(
                    "space" to it.space, "assistant" to it.assistant, "ask" to it.ask.takeIf { a -> a },
                    "incognito" to it.incognito.takeIf { i -> i }, "factory" to it.factory,
                )
            },
        ))
        val conv = r.text("conversation") ?: throw RemoteException("failed", "The Mac didn't start a conversation.")
        if (newSession != null && r.bool("newSession") != true) {
            runCatching { rpc.call("voice.end", jsonOf("conversation" to conv)) }
            throw RemoteException("unavailable", "Update MindWheel on the Mac to talk live with its voice API in a new chat.")
        }
        return conv to VoiceEngine.from(r.string("engine"))
    }
    override suspend fun say(conversation: String, text: String) =
        rpc.call("voice.say", jsonOf("conversation" to conversation, "text" to text)).let { SayResult(it.text("turn"), it.bool("queued")) }
    override suspend fun interrupt(conversation: String) { rpc.call("voice.interrupt", jsonOf("conversation" to conversation)) }
    override suspend fun end(conversation: String) { rpc.call("voice.end", jsonOf("conversation" to conversation)) }
    override fun sendFrame(frame: BinaryFrame) = rpc.sendFrame(frame)
}

/** How many reads may wait on the Mac at once. */
const val MAX_READS = 4

/** How long a write made while the connection is away waits for it before it fails. */
const val WRITE_WAIT_MS = 120_000L

/** A burst of the Mac's change events reloads lists once, this long after the last of them... */
const val REFRESH_QUIET_MS = 300L

/** ...or after this long when they keep coming. */
const val REFRESH_MAX_WAIT_MS = 2_000L

/** A test build runs the project's tests and builds it on the Mac: allow for a slow one. */
const val TEST_BUILD_TIMEOUT_MS = 45 * 60_000L

class MindWheelApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var store: PairingStore
    lateinit var connection: RemoteConnection
    lateinit var voice: VoiceConversation
    lateinit var voiceDevice: AndroidKeylessDevice
    /** Talking live in a session (the message box's live button); see [LiveChat]. */
    lateinit var liveChat: LiveChat
    lateinit var meeting: LiveMeeting
    lateinit var deliveries: Deliveries
    val confirmations = ConfirmationBroker()
    /** Updating MindWheel on the Mac from the phone. */
    val updater by lazy { MacUpdater(this) }
    lateinit var actions: ActionRunner
    /** Other people's MindWheels the phone joins as a guest. */
    lateinit var guests: Guests

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings

    /** The active Mac's certificate fingerprint: what lists on screen belong to. Null before pairing. */
    lateinit var activeMac: StateFlow<String?>
        private set

    /** The scope the phone chose on the active Mac (kept per Mac), before checking the Mac still has it. */
    lateinit var chosenScope: StateFlow<String?>
        private set

    private val _refresh = MutableStateFlow(0)
    /** Bumps on `index.changed` and on reconnect: screens reload their lists. */
    val refresh: StateFlow<Int> = _refresh

    private val _events = MutableSharedFlow<RemoteMessage.Event>(extraBufferCapacity = 256)
    /** Every event from the Mac, on the main thread. */
    val events: SharedFlow<RemoteMessage.Event> = _events

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice

    private val _shown = MutableStateFlow(0L)
    /** When the app last came to the front: the offline message waits its full delay from then. */
    val shownAt: StateFlow<Long> = _shown

    private val indexChanged = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    private var micForVoice = false
    private var micForLive: Pair<Boolean, String?> = false to null
    private var micForMeeting = false

    val rpc: RpcChannel get() = connection.rpc

    override fun onCreate() {
        super.onCreate()
        store = PairingStore(PrefsKeyValueStore(this), KeystoreCipher())
        _settings.value = store.loadSettings()
        connection = RemoteConnection(store, scope)
        cache = ResponseCache(scope, CacheFiles(java.io.File(cacheDir, "responses"), KeystoreCipher("mindwheel.cache")))
        activeMac = connection.pairings.map { it.active?.fingerprint }.distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, connection.active?.fingerprint)
        chosenScope = connection.pairings.map { it.active?.scope }.distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, connection.active?.scope)
        actions = ActionRunner({ m, p -> call(m, p) }, confirmations::ask)
        voiceDevice = AndroidKeylessDevice(this) { settings.value.routeToHeadset }
        voice = VoiceConversation(RpcVoiceRemote(rpc) { fetchVoiceConfig() }, voiceDevice, AndroidApiAudio(this), scope)
        liveChat = LiveChat({ m, p -> call(m, p) }, AndroidKeylessDevice(this) { settings.value.routeToHeadset }, scope, ::bumpRefresh,
            prefs = { LivePrefs(settings.value.voiceLanguage, settings.value.endOfTurnMs, preferredLocales()) },
            cachedConfig = { _voiceConfig.value })
        voice.pickLocale = { c -> VoiceLocale.pick(c.language, settings.value.voiceLanguage, preferredLocales()) }
        meeting = LiveMeeting(this, rpc, scope) { on -> micForMeeting = on; updateMic() }
        voice.onSessionFallback = { id, why ->
            liveChat.startInSession(id)
            problem(why)
        }
        voice.onUserSaid = { id, text -> if (connection.hello?.writesLiveVoice == true) liveChat.chats[id]?.echo(text) }
        voice.onNewSessionFallback = { spec, why ->
            liveChat.startNew(spec, currentScope)
            problem(why)
        }
        deliveries = Deliveries(this, rpc, scope)
        guests = Guests(store, scope, NsdNearbyBrowser(this), ::personSigner, ::deviceName,
            { connection.pairings.value.macs.map { it.fingerprint }.toSet() }, confirmations::ask)
        guests.resume()

        activeMac.value?.let { m -> cache.use(ResponseCache.Owner(m.take(16), cache.lastInstance(m.take(16)))) }
        liveChat.chats.snapshots = object : dk.langkilde.mindwheel.remote.ChatSnapshots {
            override fun load(id: String) = cache.peek("session.get", jsonOf("id" to id))
            override fun save(id: String, snapshot: JsonObject) = cache.put("session.get", jsonOf("id" to id), snapshot)
        }
        rpc.addEventListener { e ->
            cache.invalidate(ResponseCache.affectedBy(e.name))
            scope.launch { handle(e) }
        }
        scope.launch {
            kotlinx.coroutines.flow.combine(activeMac, connection.lastHello) { mac, hello -> mac to hello }.collect { (mac, hello) ->
                val owner = mac?.let { m ->
                    ResponseCache.Owner(m.take(16), if (hello != null) hello.instance?.id else cache.lastInstance(m.take(16)))
                }
                if (owner != cache.owner) {
                    val before = cache.owner
                    cache.use(owner)
                    if (before != null && owner != null && before.mac == owner.mac && hello != null) forgetInstanceData()
                }
            }
        }
        rpc.addFrameListener { f -> if (f.kind == "voice") scope.launch { voice.onFrame(f) } }

        scope.launch {
            voice.ui.collect { ui ->
                val on = ui.active || ui.starting
                if (on != micForVoice) { micForVoice = on; updateMic() }
            }
        }
        scope.launch {
            liveChat.ui.collect { ui ->
                val now = ui.active to ui.session
                if (now != micForLive) { micForLive = now; updateMic() }
            }
        }
        scope.launch {
            var wasConnected = false
            connection.state.collect { s ->
                updater.onConnection(s)
                val connected = s is ConnectionState.Connected
                if (connected && !wasConnected) {
                    _refresh.update { it + 1 }
                    catalog = null
                    forgetSkills()
                    _instancesMissing.value = false
                    if (connection.active?.scope == null) s.hello.scope?.let { setScope(it) }
                    scope.launch { runCatching { fetchVoiceConfig() } }
                    scope.launch { loadUsage() }
                    scope.launch { loadClaudeSignIn() }
                    connection.active?.fingerprint?.let { fp ->
                        updateSettings { it.copy(macUsed = it.macUsed + (fp to System.currentTimeMillis().toString())) }
                        if (s.hello.instance != null) scope.launch {
                            runCatching { instances() }.getOrNull()?.let { l ->
                                updateSettings { it.copy(macInstances = it.macInstances + (fp to dk.langkilde.mindwheel.ui.KnownInstances.of(l).encode())) }
                            }
                        }
                    }
                }
                if (!connected && wasConnected && voice.ui.value.active) voice.end()
                if (!connected && wasConnected) liveChat.end()
                wasConnected = connected
            }
        }
        getSystemService(ConnectivityManager::class.java)?.let { cm ->
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                private var last: Network? = null
                override fun onAvailable(network: Network) {
                    val changed = last != null && last != network
                    last = network
                    scope.launch { connection.onNetworkChanged(true, changed) }
                }
                override fun onLost(network: Network) {
                    scope.launch { if (cm.activeNetwork == null) connection.onNetworkChanged(false) }
                }
            })
        }
        scope.launch { activeMac.drop(1).collect { forgetMacData() } }
        scope.launch {
            connection.relinked.drop(1).collect {
                cache.invalidate { true }
                _refresh.update { it + 1 }
            }
        }
        scope.launch { coalesce(indexChanged, REFRESH_QUIET_MS, REFRESH_MAX_WAIT_MS) { _refresh.update { it + 1 } } }
        connection.start()
    }

    /** The scope requests go to: the phone's own choice on this Mac while the Mac still has it, else the Mac's current one. */
    val currentScope: String?
        get() {
            val hello = connection.lastHello.value
            return Scopes.resolve(connection.active?.scope, hello?.scope, hello?.scopes)
        }

    /**
     * The scopes whose sessions, factories, pull requests and builds show in [currentScope]; null shows everything
     * ([Scopes.visible]).
     */
    val visibleScopes: Set<String>?
        get() = Scopes.visible(currentScope, connection.lastHello.value?.scopes)

    /** The Mac keeps lists to the scope asked for (Macs from 2026-12-23, whose `hello` says what each scope shows). */
    val macFiltersByScope: Boolean
        get() = connection.lastHello.value?.scopes.orEmpty().any { it.shows != null || it.all }

    /** Makes [id] the phone's scope on this Mac; with [alsoOnMac], the Mac's current one too (`project.select`). */
    fun setScope(id: String, alsoOnMac: Boolean = false) {
        connection.setScope(id)
        if (alsoOnMac) {
            scope.launch {
                runAndReport("project.select", jsonOf("scope" to id))
                runCatching { connection.refreshState() }
            }
        }
    }

    /**
     * Talks to another paired Mac from now on. Not while this phone records a meeting for the current one: that
     * would cut the meeting off. Lists on screen start over for the new Mac (see [activeMac]).
     */
    fun switchMac(fingerprint: String): Boolean {
        if (connection.active?.isMac(fingerprint) == true) return true
        if (meeting.isLive) {
            problem("Stop the meeting on this phone before switching Macs.")
            return false
        }
        connection.switchTo(fingerprint)
        return true
    }

    /**
     * Talks live in session [id]: through the Mac's voice API (Gemini, OpenAI…) when it has one, so the voice model
     * talks and says the session's progress; otherwise with the phone's own speech.
     */
    fun startLive(id: String) {
        scope.launch {
            val config = runCatching { fetchVoiceConfig() }.getOrNull() ?: _voiceConfig.value
            if (config?.engine == VoiceEngine.API && !settings.value.keylessOnly) {
                voice.begin(currentScope, keylessOnly = false, session = id)
                if (voice.ui.value.active) return@launch
                voice.ui.value.notice?.let { problem("The voice API didn't start, so the phone's own voice is used: $it") }
                voice.dismissNotice()
            }
            liveChat.startInSession(id)
        }
    }

    /** Ends live voice in a session, whichever kind runs. */
    fun endLive() {
        if (voice.ui.value.session != null || voice.ui.value.newSession != null) voice.end()
        liveChat.end()
    }

    /**
     * Talks live in a new chat ([space], Plan's [assistant] or Build): through the Mac's voice API when it has one, so
     * the voice model starts the session with the first thing said and carries on in it; otherwise with the phone's
     * own speech, which does the same.
     */
    fun startLiveNew(spec: NewSessionSpec, scopeId: String?) {
        scope.launch {
            val config = runCatching { fetchVoiceConfig() }.getOrNull() ?: _voiceConfig.value
            if (config?.engine == VoiceEngine.API && !settings.value.keylessOnly) {
                voice.begin(scopeId, keylessOnly = false, newSession = spec)
                if (voice.ui.value.active) return@launch
                voice.ui.value.notice?.let { problem("The voice API didn't start, so the phone's own voice is used: $it") }
                voice.dismissNotice()
            }
            liveChat.startNew(spec, scopeId)
        }
    }

    /** Forgets a paired Mac; when it is the active one, the phone moves on to another or back to pairing. */
    fun removeMac(fingerprint: String) {
        if (connection.active?.isMac(fingerprint) == true && voice.ui.value.active) voice.end()
        connection.remove(fingerprint)
        cache.forget(fingerprint.take(16))
    }

    /** What belonged to the instance the Mac just left (it opened another): nothing of it may show for the next one. */
    private fun forgetInstanceData() {
        _notice.value = null
        lastLoaded.clear()
        loads.clear()
        deliveries.clear()
        _buildsStarting.value = emptySet()
        askedAt.clear()
        _buildProblems.value = emptyMap()
        buildFrom.clear()
        _refresh.update { it + 1 }
    }

    /** What belonged to the Mac the phone just left: nothing of it may show for the next one. */
    private fun forgetMacData() {
        if (voice.ui.value.active) voice.end()
        liveChat.end()
        confirmations.answer(false)
        catalog = null
        _voiceConfig.value = null
        forgetSkills()
        _usage.value = null
        _claudeSignIn.value = null
        signInPageWanted = false
        stopSignInListener()
        _notice.value = null
        lastLoaded.clear()
        loads.clear()
        deliveries.clear()
        _buildsStarting.value = emptySet()
        askedAt.clear()
        _buildProblems.value = emptyMap()
        buildFrom.clear()
        updater.forget()
        _instancesMissing.value = false
        _refresh.update { it + 1 }
    }

    private val _instancesMissing = MutableStateFlow(false)
    /** The Mac answered `unknown_method` for instances: it is older than them, and the phone shows nothing about them. */
    val instancesMissing: StateFlow<Boolean> = _instancesMissing

    /** `instances.list`, or null from a Mac older than instances. */
    suspend fun instances(): InstanceList? = try {
        InstanceList.parse(call("instances.list"))
    } catch (e: RemoteException) {
        if (!e.isUnknownMethod) throw e
        _instancesMissing.value = true
        null
    }

    /**
     * Opens the instance [id] on the Mac. MindWheel restarts there and the connection closes; until it is back the
     * phone says it is switching. False when it was open already.
     */
    suspend fun switchInstance(id: String, name: String): Boolean =
        restarting(id, name) { InstanceSwitchAnswer.parse(call("instance.switch", jsonOf("id" to id))) }.switching

    /** Makes an instance called [name] in the Mac folder [path] (`instance.create`); with [open], the Mac switches to it. */
    suspend fun createInstance(name: String, path: String, open: Boolean): InstanceSwitchAnswer =
        restarting(null, name.trim(), assumeOnDrop = open) { InstanceSwitchAnswer.parse(call("instance.create", InstanceList.createParams(name, path, open))) }

    /** The Mac can close the connection to restart before its answer arrives: that counts as switching. */
    private suspend fun restarting(
        id: String?, name: String, assumeOnDrop: Boolean = true, ask: suspend () -> InstanceSwitchAnswer,
    ): InstanceSwitchAnswer {
        val wasOpen = rpc.isOpen
        val answer = try {
            ask()
        } catch (e: RemoteException) {
            if (!(wasOpen && assumeOnDrop && e.code == ErrorCodes.OFFLINE)) throw e
            InstanceSwitchAnswer(id, switching = true)
        }
        if (answer.switching) connection.instanceSwitching(answer.id ?: id, name)
        return answer
    }

    fun updateSettings(change: (AppSettings) -> AppSettings) {
        val s = change(_settings.value)
        _settings.value = s
        store.saveSettings(s)
    }

    /** The phone's MindWheel identity for joining other people's MindWheels; null where the Keystore can't make a key. */
    fun personSigner(): PersonSigner? = runCatching {
        val s = settings.value
        KeystoreSigner(s.personName.ifBlank { deviceName() }, s.personEmail).also { it.publicKey }
    }.getOrNull()

    /** The four words others see for the phone's key. */
    fun personWords(): String? = personSigner()?.let { JoinProof.words(JoinProof.keyId(it.publicKey)) }

    fun deviceName(): String = listOfNotNull(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL)
        .distinct().joinToString(" ").ifBlank { "Android phone" }

    fun show(text: String, action: String? = null, route: Any? = null) { _notice.value = Notice(text, action, route) }
    fun dismissNotice() { _notice.value = null }

    /**
     * Something the user asked for didn't work: said under the top bar until dismissed or the next one. Nothing is
     * said for work cancelled because its screen closed.
     */
    fun problem(text: String, action: String? = null, route: Any? = null) {
        _notice.value = Notice(text, action, route, error = true)
    }

    fun problem(e: Throwable) {
        if (e !is CancellationException) problem(e.userMessage())
    }

    /** What each place on screen loaded last, so going back to it shows that at once while it loads again. */
    val lastLoaded = LastLoaded()

    /** Loads under way for [lastLoaded]; see [SharedLoads]. */
    val loads = SharedLoads(scope, lastLoaded)

    /** Lists on screen load again, as after `index.changed`. */
    fun bumpRefresh() = _refresh.update { it + 1 }

    /**
     * A request to the Mac that waits a little for the connection when it is between tries, then fails with a
     * sentence the user can act on instead of hanging.
     */
    suspend fun call(method: String, params: JsonObject = EmptyJson, timeoutMs: Long = 30_000): JsonObject {
        val mode = currentCoroutineContext()[CacheMode]
        return when (ResponseCache.kind(method, params)) {
            ResponseCache.Kind.CACHED -> cache.read(method, params, force = mode?.force == true, peek = mode?.peek == true) { callMac(method, params, timeoutMs) }
            ResponseCache.Kind.READ -> if (mode?.peek == true) throw CacheMiss() else callMac(method, params, timeoutMs)
            ResponseCache.Kind.WRITE -> {
                if (mode?.peek == true) throw CacheMiss()
                try {
                    writeMac(method, params, timeoutMs)
                } finally {
                    cache.invalidate()
                }
            }
        }
    }

    /**
     * What [load] gives from what the phone has cached alone, without asking the Mac, or null: a screen's first frame
     * then shows its last data at once, before the refresh is back.
     */
    fun <T> peekLoad(load: suspend () -> T): T? = try {
        runBlocking(CacheMode.PEEK) { withTimeoutOrNull(60) { load() } }
    } catch (e: Exception) {
        null
    }

    /** The answers the phone keeps from the Mac; see [ResponseCache]. */
    lateinit var cache: ResponseCache
        private set

    /** How reads and writes go out; see [Requests]. */
    private val requests by lazy {
        dk.langkilde.mindwheel.remote.Requests(rpc, connection::awaitConnected, ::offline, MAX_READS, writeWaitMs = WRITE_WAIT_MS,
            server = { connection.active?.let { "${it.fingerprint.lowercase()}/${it.instance.orEmpty()}" } })
    }

    private suspend fun callMac(method: String, params: JsonObject, timeoutMs: Long): JsonObject = requests.read(method, params, timeoutMs)

    private suspend fun writeMac(method: String, params: JsonObject, timeoutMs: Long): JsonObject = requests.write(method, params, timeoutMs)

    private fun offline(kept: Boolean = false): RemoteException {
        val name = connection.pairedMacName ?: "the Mac"
        return RemoteException(ErrorCodes.OFFLINE,
            if (kept) "Couldn't reach $name for a while, so this wasn't sent. Try again when it's back."
            else "Can't reach $name right now. Check the connection and try again.", unsent = true)
    }

    suspend fun runAction(name: String, params: JsonObject = EmptyJson): ActionOutcome = actions.run(name, params)

    /** Asks the Mac for the MindWheels it finds on its network and tailnet; an older Mac without it is left alone. */
    suspend fun lookViaMac(refresh: Boolean = false) {
        if (connection.state.value !is ConnectionState.Connected) return
        val r = runCatching { rpc.call("network.nearby", jsonOf("refresh" to refresh), 30_000) }.getOrNull() ?: return
        guests.foundByMac(r.objects("mindwheels").mapNotNull(MindWheelLink::fromNearby), r.objects("computers").mapNotNull(TailnetComputer::fromJson))
    }

    /** Macs on the tailnet offering to pair reach the phone here while the app is open. */
    val offerListener by lazy { PairOfferListener(::deviceName, { o -> scope.launch { guests.offered(o) } }) }

    @Volatile private var hiddenAt: Long? = null

    /**
     * The app came to the front: the connection checks its socket (a fresh one after a while in the background, see
     * [RemoteConnection.onForeground]); look on Wi-Fi (Bonjour), listen for offers, and ask the tailnet computers known.
     */
    fun appShown() {
        val hidden = hiddenAt?.let { System.currentTimeMillis() - it } ?: 0L
        hiddenAt = null
        val awake = voice.ui.value.active || liveChat.ui.value.active || meeting.isLive
        connection.onForeground(hidden, awake)
        _shown.value = System.currentTimeMillis()
        guests.startBrowsing()
        offerListener.start()
        scope.launch { guests.searchTailnet() }
    }

    fun appHidden() {
        hiddenAt = System.currentTimeMillis()
        guests.stopBrowsing()
        offerListener.stop()
    }

    /** Runs an action; when it fails, says why under the top bar. */
    suspend fun runAndReport(name: String, params: JsonObject = EmptyJson): ActionOutcome? = try {
        actions.run(name, params).also { o ->
            when (o.status) {
                ActionOutcome.Status.FAILED -> if (!sessionGone(name, params, SessionGone.of(o))) problem(o.speech.ifBlank { "That didn't work." })
                else -> Unit
            }
        }
    } catch (e: Exception) {
        if (!sessionGone(name, params, SessionGone.of(e))) problem(e)
        null
    }

    /** A session action on a session the Mac no longer has: no error, the session is marked gone everywhere. */
    private fun sessionGone(name: String, params: JsonObject, gone: Boolean): Boolean {
        val id = params.string("id")?.takeIf { gone && name.startsWith("session.") } ?: return false
        dk.langkilde.mindwheel.ui.SessionArchive.markGone(id)
        return true
    }

    /** The Test screen's "Build from" per scope, until the app stops or another Mac is active. */
    val buildFrom = BuildFromPicks()

    /**
     * Sessions shown inside another screen (a factory's, Home's Ask card), by the place that shows them; live voice
     * goes on while one of them shows, and the place shows its conversation again on coming back.
     */
    val inlineSessions = androidx.compose.runtime.mutableStateMapOf<String, String>()
    /** Places on screen now that show an inline session or start one live (`new:<place>`). */
    val livePlaces = androidx.compose.runtime.mutableStateListOf<String>()
    /**
     * Needs-you cards the user put off with Not now, by card, with what they said then: hidden until that changes.
     */
    val notNow = androidx.compose.runtime.mutableStateMapOf<String, String>()

    /** Per Mac (fingerprint): whether it knows `session.allow_always`, once its action list or an answer has said. */
    val allowAlwaysKnown = mutableMapOf<String?, Boolean>()
    /** The place that started live voice for a new session, which takes the session in when it exists. */
    var liveNewOwner by androidx.compose.runtime.mutableStateOf<String?>(null)

    /** `test.sources`, or [TestSources.MISSING] from a Mac older than it. Slow: the Mac asks git. */
    suspend fun testSources(scopeId: String?): TestSources = TestSources.load(scopeId) { m, p -> call(m, p, 60_000) }

    private val _buildsStarting = MutableStateFlow<Set<String>>(emptySet())
    /** Test targets the phone asked the Mac to build, until the Mac answers. */
    val buildsStarting: StateFlow<Set<String>> = _buildsStarting

    /** When the phone asked for each build in [buildsStarting]. */
    private val askedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val _buildProblems = MutableStateFlow<Map<String, BuildProblem>>(emptyMap())
    /** Why asking the Mac for a build failed before it made one, per target, until the next ask. */
    val buildProblems: StateFlow<Map<String, BuildProblem>> = _buildProblems

    /** Test is on screen: its cards show how builds go, so no notice repeats it. */
    @Volatile var testScreenVisible = false

    /**
     * Asks the Mac to build [target] and deliver it to test (`test.deliver`). A build takes minutes, so the answer is
     * awaited far longer than other requests; meanwhile the Test screen lists it as building.
     */
    fun requestTestBuild(target: TestTarget, scopeId: String?, session: String? = null) {
        val mac = connection.pairedMacName ?: "the Mac"
        if (target.id in _buildsStarting.value) return
        val asked = System.currentTimeMillis()
        askedAt[target.id] = asked
        _buildsStarting.update { it + target.id }
        _buildProblems.update { it - target.id }
        fun noBuild(why: String) {
            val latest = BuildProgress.latest(target.id, deliveries.list.value.filter { Scopes.shows(visibleScopes, it.scope, unscoped = true) })
            _buildProblems.update { it + (target.id to BuildProblem.of(why, latest)) }
        }
        scope.launch {
            kotlinx.coroutines.delay(1_500)
            bumpRefresh()
        }
        scope.launch {
            var sent = false
            val runner = ActionRunner({ m, p ->
                if (rpc.isOpen || connection.awaitConnected(8_000)) sent = true
                call(m, p, TEST_BUILD_TIMEOUT_MS)
            }, confirmations::ask)
            try {
                val o = runner.deliverTest(target.id, target.scope ?: scopeId, session)
                val id = o.data.text("id")
                val failed = o.data.string("state") == "failed"
                if (o.status == ActionOutcome.Status.DONE && id != null && !failed && (o.data.string("kind") ?: target.kind) == "apk") {
                    deliveries.installWhenReady(id)
                }
                if (o.status == ActionOutcome.Status.FAILED && id == null) noBuild(o.speech.ifBlank { "Building ${target.title} didn't work." })
                val broke = failed || o.status == ActionOutcome.Status.FAILED
                if (!testScreenVisible && broke) problem(o.speech.ifBlank { "Building ${target.title} didn't work." }, "Open Test", "test")
            } catch (e: Exception) {
                noBuild(
                    if (sent && e is RemoteException && e.code == ErrorCodes.OFFLINE) "The connection to $mac closed before it answered. " +
                        "It may still be building: Test shows how it went once the phone is connected again."
                    else e.userMessage(),
                )
                if (!testScreenVisible) problem(e.userMessage(), "Open Test", "test")
            } finally {
                if (askedAt.remove(target.id, asked)) _buildsStarting.update { it - target.id }
                bumpRefresh()
            }
        }
    }

    /**
     * Asks the Mac to have a session fix [d] (`test.fix`), which then builds it again; an APK's fixed version installs
     * here as soon as it is built. Null when asking failed, which [problem] already said.
     */
    suspend fun fixTestBuild(d: Delivery, note: String?, newSession: Boolean): FixAsked? = try {
        fixBuild(d.id, note, newSession) { m, p -> call(m, p, 60_000) }.also { asked ->
            if (asked != null && d.kind == "apk") deliveries.installFixOf(d.id)
            bumpRefresh()
        }
    } catch (e: RemoteException) {
        problem(if (e.isMissingOnMac) FixAsked.UPDATE_MAC else e.userMessage())
        null
    } catch (e: Exception) {
        problem(e)
        null
    }

    /**
     * After `test.status`: a build the phone still waits on that the Mac doesn't list as building (its answer got
     * lost, MindWheel restarted) isn't starting any more, so the card stops saying it builds.
     */
    fun reconcileBuilds(status: JsonObject) {
        val stale = BuildsStarting.stale(askedAt.toMap(), TestTarget.building(status), TestTarget.saysStates(status), System.currentTimeMillis())
        if (stale.isEmpty()) return
        stale.forEach { askedAt.remove(it) }
        _buildsStarting.update { it - stale }
    }

    private val _usage = MutableStateFlow<Usage?>(null)
    /** `usage.get` as last heard, kept fresh by `usage.changed`; null until the Mac answers, and from a Mac older than it. */
    val usage: StateFlow<Usage?> = _usage

    private var limitNotice: Long? = null

    /** A usage limit is reached: nothing can be sent to a session until it resets. */
    val limited: Boolean get() = _usage.value?.limited == true

    /** `usage.get`. A Mac without it has no usage to show, which isn't a problem to tell the user about. */
    suspend fun loadUsage() {
        try {
            heardUsage(Usage.parse(call("usage.get")))
        } catch (e: RemoteException) {
            if (e.isUnknownMethod) _usage.value = null
        } catch (_: Exception) {
        }
    }

    /**
     * New usage from the Mac. A limit just reached is said once in a snackbar (which limit, until when); the snackbar
     * goes when the limit lifts, if it still shows.
     */
    private fun heardUsage(u: Usage) {
        val was = _usage.value?.limited == true
        _usage.value = u
        when {
            u.limited && !was && limitNotice == null -> {
                val (title, rest) = u.banner() ?: ("${u.brain}'s limit is reached" to "")
                show(listOf(title, rest).filter { it.isNotBlank() }.joinToString(". "))
                limitNotice = _notice.value?.id
            }
            !u.limited -> {
                if (limitNotice != null && _notice.value?.id == limitNotice) dismissNotice()
                limitNotice = null
            }
        }
    }

    /**
     * Says why a message wasn't sent, in a snackbar: a reached usage limit (and the message boxes catch up), as anything
     * else is. Nothing for a send cancelled because its screen closed.
     */
    fun notSent(e: Throwable) {
        if (e is CancellationException) return
        if (e is RemoteException && e.isLimited) {
            show(e.userMessage())
            limitNotice = _notice.value?.id
            scope.launch { loadUsage() }
        } else {
            problem("Not sent: ${e.userMessage()}")
        }
    }

    private val _claudeSignIn = MutableStateFlow<ClaudeSignIn?>(null)
    /** Claude's sign-in on the Mac as last heard, kept fresh by `claude.signIn.changed`; null from a Mac without it. */
    val claudeSignIn: StateFlow<ClaudeSignIn?> = _claudeSignIn
    /** This phone started a sign-in: its page opens once the Mac has it. */
    private var signInPageWanted = false
    /** Listens for the sign-in page's answer while the page is open in a Custom Tab. */
    private var signInListener: SignInCallbackServer? = null
    private val _signInByCode = MutableStateFlow(false)
    /** The sign-in that runs goes by the code to paste: asked for, or the phone couldn't listen for the answer. */
    val signInByCode: StateFlow<Boolean> = _signInByCode

    /** A sign-in page to open: in a Custom Tab whose answer comes back to the phone ([comesBack]), or the browser. */
    data class SignInPage(val url: String, val comesBack: Boolean)

    suspend fun loadClaudeSignIn() {
        if (connection.hello?.signsInClaude != true) {
            _claudeSignIn.value = null
            return
        }
        try {
            heardClaudeSignIn(ClaudeSignIn.parse(call("claude.signIn.get")))
        } catch (e: RemoteException) {
            if (e.isMissingOnMac) _claudeSignIn.value = null
        } catch (_: Exception) {
        }
    }

    /**
     * New sign-in state from the Mac. Sessions starting to wait for it are said once in a snackbar; a sign-in that
     * worked is said in one too, and put away on the Mac.
     */
    private fun heardClaudeSignIn(s: ClaudeSignIn) {
        val was = _claudeSignIn.value
        _claudeSignIn.value = s
        when {
            s.phase == ClaudeSignIn.Phase.DONE && was?.phase != ClaudeSignIn.Phase.DONE -> {
                signInPageWanted = false
                show(s.doneLine())
                scope.launch { runCatching { call("claude.signIn.dismiss") } }
            }
            s.needed && was != null && !was.needed -> show("${s.headline}: sessions wait until you do. Home has the sign-in.")
        }
        if (!s.running) {
            signInPageWanted = false
            _signInByCode.value = false
            stopSignInListener()
        }
    }

    /** The sign-in page to open now, once, for a sign-in this phone started; null otherwise. */
    fun takeSignInPage(): SignInPage? {
        val s = _claudeSignIn.value ?: return null
        if (!signInPageWanted || s.phase != ClaudeSignIn.Phase.WAITING_FOR_CODE) return null
        signInPageWanted = false
        return signInPage(s)
    }

    /**
     * The page to sign in on: the one that comes back to the phone by itself when the Mac gives it and the phone can
     * listen on its port, else the one that ends on a code to paste ([codePage]).
     */
    fun signInPage(s: ClaudeSignIn, codePage: Boolean = false): SignInPage? {
        val browserUrl = s.browserUrl
        if (!codePage && browserUrl != null && listenForSignIn(s)) return SignInPage(browserUrl, comesBack = true)
        stopSignInListener()
        _signInByCode.value = true
        return s.url?.let { SignInPage(it, comesBack = false) }
    }

    private fun listenForSignIn(s: ClaudeSignIn): Boolean {
        val port = s.callbackPort ?: return false
        val state = s.state ?: return false
        signInListener?.let { if (it.isListening && it.port == port && it.state == state) return true }
        stopSignInListener()
        val listener = SignInCallbackServer(port, state, onAnswer = { query -> scope.launch { signInAnswered(query) } })
        if (!listener.start()) return false
        signInListener = listener
        return true
    }

    private fun stopSignInListener() {
        signInListener?.stop()
        signInListener = null
    }

    /** The page's answer reached the phone: the Mac's `claude auth login` gets it, and says how it went. */
    private fun signInAnswered(query: String) {
        signInListener = null
        _claudeSignIn.value?.takeIf { it.running }?.let { _claudeSignIn.value = it.copy(phase = ClaudeSignIn.Phase.FINISHING) }
        signInCall("claude.signIn.callback", jsonOf("query" to query), onFail = { scope.launch { loadClaudeSignIn() } })
    }

    private fun signInCall(method: String, params: kotlinx.serialization.json.JsonObject = EmptyJson, onFail: () -> Unit = {}) {
        scope.launch {
            try {
                heardClaudeSignIn(ClaudeSignIn.parse(call(method, params, timeoutMs = 60_000)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFail()
                problem(e)
            }
        }
    }

    /** Starts `claude auth login` on the Mac; its page opens here when it is ready. */
    fun startClaudeSignIn() {
        signInPageWanted = true
        _signInByCode.value = false
        signInCall("claude.signIn.start", onFail = { signInPageWanted = false })
    }

    fun sendClaudeSignInCode(code: String) = signInCall("claude.signIn.code", jsonOf("code" to code))
    fun cancelClaudeSignIn() {
        signInPageWanted = false
        stopSignInListener()
        signInCall("claude.signIn.cancel")
    }
    fun checkClaudeSignIn() = signInCall("claude.signIn.check")

    private val _voiceConfig = MutableStateFlow<VoiceConfig?>(null)
    /** The Mac's voice settings as last heard (`voice.config`, `voice.changed`): which engine the next conversation uses. */
    val voiceConfig: StateFlow<VoiceConfig?> = _voiceConfig

    /** The phone's preferred languages, first first. */
    fun preferredLocales(): List<java.util.Locale> {
        val list = android.os.LocaleList.getDefault()
        return (0 until list.size()).map { list[it] }
    }

    /** The one language speech is recognised and spoken in now; see [VoiceLocale]. */
    fun voiceLocale(): java.util.Locale = VoiceLocale.pick(_voiceConfig.value?.language, settings.value.voiceLanguage, preferredLocales())

    /** `voice.config`, kept for showing which voice is used. */
    suspend fun fetchVoiceConfig(): VoiceConfig = VoiceConfig.parse(call("voice.config")).also { _voiceConfig.value = it }

    /** The Mac's voice API keys and which one is used, set from the phone; see [VoiceApi]. */
    val voiceApi = VoiceApi { m, p -> call(m, p) }

    private val skillsCache = java.util.concurrent.ConcurrentHashMap<String, List<SkillInfo>>()
    @Volatile private var skillsMissing = false
    private val _skillsVersion = MutableStateFlow(0)
    /** Bumps on `skills.changed`: lists of skills, plugins and tools load again. */
    val skillsVersion: StateFlow<Int> = _skillsVersion

    /**
     * `skills.list` for a session (or a scope), kept until `skills.changed`; [fresh] asks again, since a skill can
     * appear in a repository at any time. Empty from a Mac that doesn't know it, which isn't asked again on this
     * connection.
     */
    suspend fun skillsFor(session: String?, scopeId: String?, fresh: Boolean = false): List<SkillInfo> {
        if (skillsMissing) return emptyList()
        val key = session?.let { "s:$it" } ?: "c:${scopeId.orEmpty()}"
        if (!fresh) skillsCache[key]?.let { return it }
        return try {
            SkillInfo.list(call("skills.list", jsonOf("session" to session, "scope" to if (session == null) scopeId else null)))
                .also { skillsCache[key] = it }
        } catch (e: RemoteException) {
            if (e.isUnknownMethod) skillsMissing = true
            emptyList()
        }
    }

    private fun forgetSkills() {
        skillsCache.clear()
        skillsMissing = false
        _skillsVersion.update { it + 1 }
    }

    @Volatile private var catalog: Pair<List<ActionInfo>, List<String>>? = null

    /** `actions.list`, kept until the connection changes. */
    suspend fun actionCatalog(force: Boolean = false): Pair<List<ActionInfo>, List<String>> {
        if (!force) catalog?.let { return it }
        val r = call("actions.list")
        return (ActionInfo.list(r) to ActionInfo.areaOrder(r)).also { catalog = it }
    }

    private fun updateMic() = MicService.update(this, micForVoice, micForMeeting, micForLive.first, micForLive.second)

    private fun handle(e: RemoteMessage.Event) {
        when (e.name) {
            "index.changed" -> indexChanged.trySend(Unit)
            "projects.changed" -> scope.launch {
                runCatching { connection.refreshState() }
                _refresh.update { it + 1 }
            }
            "test.delivery" -> Delivery.parse(e.data)?.let { d ->
                deliveries.arrived(d)
                if (!testScreenVisible && d.target !in _buildsStarting.value && Scopes.shows(visibleScopes, d.scope, unscoped = true)) {
                    show("New ${if (d.kind == "apk") "build" else "preview"} to test: ${d.title}", "Open Test", "test")
                }
            }
            "test.removed" -> e.data.text("id")?.let(deliveries::removed)
            "session.changed" -> liveChat.onSessionChanged(e.data.text("id"))
            "voice.changed" -> VoiceConfig.parse(e.data).let { c ->
                _voiceConfig.value = c
                voice.configChanged(c)
            }
            "skills.changed" -> forgetSkills()
            "network.changed" -> scope.launch {
                val waiting = runCatching { NetworkInfo.parse(call("network.get")).requests.filter { it.waiting } }.getOrNull().orEmpty()
                waiting.firstOrNull()?.let { r ->
                    show("${r.name.ifBlank { "Someone" }} wants to join ${connection.pairedMacName ?: "your Mac"}" +
                        if (waiting.size > 1) " (and ${waiting.size - 1} more)" else "", "Open", Screen.Network)
                }
            }
            dk.langkilde.mindwheel.remote.TaskRequests.CHANGED -> if (e.data.text("status") == "pending") scope.launch {
                val r = runCatching {
                    dk.langkilde.mindwheel.remote.TaskRequest.list(call("factory.requests", dk.langkilde.mindwheel.remote.TaskRequests.listParams(pendingOnly = true)))
                }.getOrNull()?.firstOrNull { it.id == e.data.text("id") && it.canDecide }
                if (r != null) show(r.headline, "Open", Screen.Approvals())
            }
            "usage.changed" -> heardUsage(Usage.parse(e.data))
            "claude.signIn.changed" -> heardClaudeSignIn(ClaudeSignIn.parse(e.data))
            "app.update.progress" -> updater.onEvent(e)
            else -> if (e.name.startsWith("voice.")) voice.onEvent(e.name, e.data)
        }
        _events.tryEmit(e)
    }
}
