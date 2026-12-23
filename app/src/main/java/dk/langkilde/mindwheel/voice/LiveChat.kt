package dk.langkilde.mindwheel.voice

import dk.langkilde.mindwheel.remote.Sender
import dk.langkilde.mindwheel.remote.SessionChat
import dk.langkilde.mindwheel.remote.SessionChats
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.text
import dk.langkilde.mindwheel.remote.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import java.util.Locale

data class LiveUi(
    val active: Boolean = false,
    val phase: LivePhase = LivePhase.IDLE,
    /** The session it talks in; null until a new one is made from the first thing said. */
    val session: String? = null,
    /** Started from the new-session screen, which opens the session once it exists. */
    val fromNew: Boolean = false,
    val partial: String = "",
    /** Heard and not sent yet: sent after a pause, or with the send button. */
    val draft: String = "",
    /** The session works, so it can be stopped, and what is said now waits for it. */
    val working: Boolean = false,
    val notice: String? = null,
    /** What was said first, on its way while the new session is being made; then it is in the session's chat. */
    val sending: String? = null,
    /** The recogniser really listens (not just starting, or off while the phone speaks). */
    val ready: Boolean = false,
    /** When the user's last words came and when their turn goes if they say nothing more (epoch ms), while that runs. */
    val lastWordsAt: Long? = null,
    val turnEndsAt: Long? = null,
    /** What the phone is reading out now, when it speaks a reply. */
    val speaking: String? = null,
    /** When it began saying [speaking], and how far in it is when the phone's voice says (the end of the last word). */
    val speakingSince: Long? = null,
    val spokenTo: Int? = null,
    /** What was said out loud so far, both ways, the newest last. */
    val lines: List<LiveLine> = emptyList(),
    /** How fast the phone speaks (1 = normal). */
    val rate: Float = 1f,
)

/** The phone's own voice settings live chat follows: its language (over the Mac's `auto`) and the end-of-turn pause. */
data class LivePrefs(
    val language: String = VoiceLocale.AUTO,
    val pauseMs: Long = TurnTimer.DEFAULT_MS,
    val preferred: List<Locale> = listOf(Locale.getDefault()),
)

/**
 * Live chat in a session, on the phone: recognise speech until the user pauses, send it with `session.send` (or
 * `session.new` for a new session), say a short acknowledgement at once, keep listening while the session works
 * (more is sent and waits there for the turn under way, "stop" stops it), and speak every reply that comes, in order.
 * It works on the same transcript as the session's chat ([chats]), so what is said shows there at once, stays there
 * to send again if it fails, and what the phone says besides the replies shows as notes. The turn-taking is
 * [LiveChatMachine]; this wires it to the phone's speech and the Mac.
 */
class LiveChat(
    private val call: suspend (String, JsonObject) -> JsonObject,
    private val device: KeylessDevice,
    private val scope: CoroutineScope,
    /** A session was just started here, so lists of sessions can show it. */
    private val onCreated: () -> Unit = {},
    private val prefs: () -> LivePrefs = { LivePrefs() },
    /** The Mac's voice settings as last heard, so listening starts at once instead of after asking. */
    private val cachedConfig: () -> VoiceConfig? = { null },
) : DeviceEvents {
    private val _ui = MutableStateFlow(LiveUi())
    val ui: StateFlow<LiveUi> = _ui

    private val _level = MutableStateFlow(0f)
    /** The microphone's level from 0 to 1 while it listens, for the voice overlay's visual. */
    val level: StateFlow<Float> = _level

    /** The session transcripts open on the phone, shared by the chat screens and live chat. */
    val chats = SessionChats(call)

    private var chat: SessionChat? = null
    private val onChat: () -> Unit = { onChatChanged() }
    private val follower = ReplyFollower()
    private val sendLock = Mutex()
    private var newSpec = NewSessionSpec("plan", assistant = false)
    private var newScope: String? = null
    private var config = VoiceConfig()
    private var sendTimer: Job? = null
    private var confirmTimer: Job? = null
    private var generation = 0
    private var inFlight = 0
    private var awaitingAnswer = false
    /** Notes said before the session existed, for its chat once it does. */
    private val unplaced = mutableListOf<String>()
    /** What the phone's voice has to say, in order; the first is being said. */
    private val saying = ArrayDeque<Pair<String, String>>()
    private var lineKey = 0L

    private val machine: LiveChatMachine = LiveChatMachine(object : LiveEffects {
        override fun startListening() = device.startDictating()
        override fun stopListening() {
            device.stopListening()
            _ui.update { it.copy(ready = false) }
            _level.value = 0f
        }
        override fun speak(text: String, utteranceId: String) {
            saying.addLast(utteranceId to text)
            if (saying.size == 1) _ui.update { it.copy(speaking = text, speakingSince = System.currentTimeMillis(), spokenTo = null) }
            device.speak(text, utteranceId)
        }
        override fun stopSpeaking() {
            device.stopSpeaking()
            cutSaying()
        }
        override fun startBargeInWatch(strict: Boolean) = device.startBargeInWatch(strict)
        override fun stopBargeInWatch() = device.stopBargeInWatch()
        override fun send(text: String) = sendNow(text)
        override fun stopSession() = stopSessionNow()
        override fun startSendTimer(ms: Long) {
            sendTimer?.cancel()
            sendTimer = scope.launch {
                delay(ms)
                sendTimer = null
                machine.pauseOver()
                sync()
            }
        }
        override fun cancelSendTimer() {
            sendTimer?.cancel()
            sendTimer = null
        }
        override fun startConfirmTimer(ms: Long) {
            confirmTimer?.cancel()
            confirmTimer = scope.launch {
                delay(ms)
                confirmTimer = null
                machine.confirmOver()
                sync()
            }
        }
        override fun cancelConfirmTimer() {
            confirmTimer?.cancel()
            confirmTimer = null
        }
        override fun note(text: String) {
            chat?.note(text) ?: run { unplaced += text }
        }
    }, pauseMs = { prefs().pauseMs.coerceIn(TurnTimer.RANGE_MS) }, onPhase = { p ->
        val keepsPartial = p == LivePhase.LISTENING || p == LivePhase.WAITING
        _ui.update { it.copy(phase = p, partial = if (keepsPartial) it.partial else "", speaking = if (p == LivePhase.SPEAKING) it.speaking else null) }
    })

    init {
        device.events = this
    }

    val active: Boolean get() = _ui.value.active

    /** Talks live in the session [id]. */
    fun startInSession(id: String) = begin(LiveUi(active = true, session = id))

    /** Listens for the first thing to say, which starts a new session as [spec] says, in [scopeId]. */
    fun startNew(spec: NewSessionSpec, scopeId: String?) {
        newSpec = spec
        newScope = scopeId
        begin(LiveUi(active = true, fromNew = true))
    }

    /**
     * Starts listening at once, with the Mac's voice settings as last heard, so the first words aren't lost while it
     * asks for them; what the Mac says now applies as soon as it answers.
     */
    private fun begin(start: LiveUi) {
        if (active) end()
        val run = ++generation
        follower.reset()
        unplaced.clear()
        inFlight = 0
        awaitingAnswer = false
        saying.clear()
        _ui.value = start.copy(phase = LivePhase.LISTENING)
        config = cachedConfig() ?: VoiceConfig()
        applyConfig()
        device.begin()
        start.session?.let { attachNow(it) }
        machine.start()
        sync()
        scope.launch {
            start.session?.let { follow(it, fromStart = false) }
            val fresh = runCatching { VoiceConfig.parse(call("voice.config", jsonOf())) }.getOrNull()
            if (run != generation || fresh == null || fresh == config) return@launch
            config = fresh
            applyConfig()
        }
    }

    /** One language for listening and speaking; see [VoiceLocale]. */
    private fun applyConfig() {
        val p = prefs()
        val all = VoiceLocale.candidates(config.language, p.language, p.preferred)
        val locale = all.first()
        machine.language = LiveLanguage.of(locale.toLanguageTag())
        device.configure(config.rate, locale, config.voice)
        _ui.update { it.copy(rate = config.rate) }
        (device as? AndroidKeylessDevice)?.let { d ->
            d.fallbackLocales = all.drop(1)
            d.silenceMs = p.pauseMs.coerceIn(TurnTimer.RANGE_MS)
        }
    }

    fun end() {
        if (!_ui.value.active) return
        generation++
        machine.end()
        device.finish()
        follower.reset()
        sendTimer?.cancel()
        confirmTimer?.cancel()
        detach()
        unplaced.clear()
        saying.clear()
        _ui.update { it.copy(active = false, phase = LivePhase.IDLE, partial = "", draft = "", working = false, ready = false,
            lastWordsAt = null, turnEndsAt = null, speaking = null, speakingSince = null, spokenTo = null, sending = null, lines = emptyList()) }
        _level.value = 0f
    }

    /** The new-session screen opened the session it made. */
    fun handedOver() = _ui.update { it.copy(fromNew = false) }

    /** The stop button while it speaks: stop talking and listen. */
    fun stopSpeaking() { machine.stopSpeaking(); sync() }

    /** Stop the session's work. */
    fun stopWork() { machine.stopWork(); sync() }

    /** Carry on after another app had the audio. */
    fun resume() { machine.resume(); sync() }

    /** Send what was heard now instead of waiting for the pause. */
    fun sendHeard() {
        val partial = _ui.value.partial
        _ui.update { it.copy(partial = "") }
        machine.sendNow(partial)
        sync()
    }

    /** Throw away what was heard and not sent. */
    fun clearHeard() {
        if (_ui.value.draft.isEmpty()) return
        machine.discardDraft()
        sync()
    }

    private fun sync() = _ui.update {
        it.copy(draft = machine.draft, working = machine.working, lastWordsAt = machine.lastWordsAt, turnEndsAt = machine.turnEndsAt)
    }

    private fun attachNow(id: String): SessionChat {
        chat?.takeIf { it.id == id }?.let { return it }
        val c = chats.acquire(id)
        chat = c
        c.addListener(onChat)
        return c
    }

    /** Follows the session's replies from now on ([fromStart]: all of them, for a session made here). */
    private suspend fun follow(id: String, fromStart: Boolean) {
        val c = chat?.takeIf { it.id == id } ?: return
        c.fetch()
        if (chat !== c) return
        follower.start(if (fromStart) 0 else c.log.confirmedItems.size)
        unplaced.forEach(c::note)
        unplaced.clear()
        onChatChanged()
    }

    private suspend fun attach(id: String, fromStart: Boolean, said: String? = null) {
        val c = attachNow(id)
        said?.let { c.log.deliveredPending(c.queue(it, spoken = true)) }
        follow(id, fromStart)
    }

    private fun detach() {
        val c = chat ?: return
        chat = null
        c.removeListener(onChat)
        chats.release(c.id)
    }

    private fun stopSessionNow() {
        val id = _ui.value.session ?: return
        scope.launch {
            try {
                call("session.stop", jsonOf("id" to id))
            } catch (_: Exception) {
                // An older Mac has session.stop only as an action, which asks first; saying "stop" was the answer.
                runCatching {
                    val r = call("action.run", jsonOf("name" to "session.stop", "params" to mapOf("id" to id), "voice" to true))
                    r.text("token")?.let { call("action.confirm", jsonOf("token" to it)) }
                }.onFailure { e -> _ui.update { it.copy(notice = "Couldn't stop the session: ${(e as? Exception)?.userMessage() ?: e.message}") } }
            }
            chat?.takeIf { it.id == id }?.fetch()
        }
    }

    fun dismissNotice() = _ui.update { it.copy(notice = null) }

    /** `session.changed` from the Mac. */
    fun onSessionChanged(id: String?) {
        val c = chat ?: return
        if (active && id == c.id) scope.launch { c.fetch() }
    }

    /**
     * Sends what was said, one at a time so more said while a new session is being made goes to that session. In a
     * session it shows in the chat at once, before it goes.
     */
    private fun sendNow(text: String) {
        inFlight++
        awaitingAnswer = true
        _ui.update { it.copy(lines = LiveTranscript.add(it.lines, user = true, text, ++lineKey)) }
        val shown = chat?.let { it to it.queue(text, spoken = true) }
        if (shown == null) _ui.update { it.copy(sending = text) }
        scope.launch {
            sendLock.withLock {
                try {
                    val target = shown ?: chat?.let { it to it.queue(text, spoken = true) }
                    if (target != null) target.first.deliver(target.second, text, spoken = true)
                    else startSession(text)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    awaitingAnswer = false
                    if (active) {
                        _ui.update { it.copy(notice = "Not sent: ${e.userMessage()}") }
                        if (chat == null) machine.giveBack(text)
                        machine.failed(LivePhrases.notSent(machine.language))
                    }
                } finally {
                    inFlight--
                    _ui.update { it.copy(sending = null) }
                    onChatChanged()
                    sync()
                }
            }
        }
    }

    private suspend fun startSession(text: String) {
        if (!active) return
        val r = call("session.new", jsonOf(
            "space" to newSpec.space, "scope" to newScope, "message" to text, "spoken" to true,
            "assistant" to (if (newSpec.assistant) true else null),
            "ask" to (if (newSpec.ask) true else null),
            "incognito" to (if (newSpec.incognito) true else null),
            "factory" to newSpec.factory,
        ))
        onCreated()
        val made = r.text("id") ?: throw IllegalStateException("The Mac didn't start a session.")
        if (!active) return
        _ui.update { it.copy(session = made) }
        attach(made, fromStart = true, said = text)
    }

    /** The transcript changed: speak what is new, in order, and tell the machine whether the session works. */
    private fun onChatChanged() {
        if (!active) return
        val c = chat ?: run {
            machine.sessionWorking(inFlight > 0)
            return
        }
        if (!follower.following) return
        val replies = follower.follow(c.log.confirmedItems)
        val language = machine.language
        replies.forEach { r ->
            val item = r.item
            val said = if (item.role == "error") {
                item.body.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { LivePhrases.problem(language) }
            } else SpokenText.of(item.body, language)
            val about = if (r.about.isEmpty()) "" else LivePhrases.about(r.about.map(Sender::name), language) + " "
            machine.reply(about + said)
        }
        if (replies.isNotEmpty()) awaitingAnswer = false
        val busy = inFlight > 0 || c.log.busy || c.log.queued > 0
        if (!busy && awaitingAnswer) {
            awaitingAnswer = false
            machine.notice(LivePhrases.noAnswer(language))
        }
        machine.sessionWorking(busy)
        sync()
    }

    override fun partial(text: String) {
        _ui.update { it.copy(partial = text, ready = true) }
        machine.partial(text)
        sync()
    }

    override fun heard(text: String) {
        _ui.update { it.copy(partial = "") }
        machine.heard(text)
        sync()
    }

    override fun heardNothing() {
        _ui.update { it.copy(partial = "") }
        machine.heardNothing()
        sync()
    }

    override fun ready() = _ui.update { it.copy(ready = true) }

    override fun level(rmsDb: Float) {
        _level.value = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
    }

    override fun utteranceDone(utteranceId: String) {
        said(utteranceId)
        machine.utteranceDone(utteranceId)
        sync()
    }

    override fun spokenTo(utteranceId: String, end: Int) {
        if (saying.firstOrNull()?.first != utteranceId) return
        _ui.update { if (end == 0) it.copy(speakingSince = System.currentTimeMillis(), spokenTo = null) else it.copy(spokenTo = end) }
    }

    /** Everything up to [utteranceId] has been said: it joins the transcript, and the next starts. */
    private fun said(utteranceId: String) {
        val at = saying.indexOfFirst { it.first == utteranceId }
        if (at < 0) return
        val done = (0..at).map { saying.removeFirst().second }
        val next = saying.firstOrNull()?.second
        _ui.update { u ->
            u.copy(lines = done.fold(u.lines) { l, t -> LiveTranscript.add(l, user = false, t, ++lineKey) },
                speaking = next ?: u.speaking, speakingSince = if (next != null) System.currentTimeMillis() else u.speakingSince, spokenTo = null)
        }
    }

    /** The phone stopped speaking before the end: what was heard of the sentence stays, the rest wasn't said. */
    private fun cutSaying() {
        val (_, text) = saying.firstOrNull() ?: return
        saying.clear()
        _ui.update { u ->
            val heard = u.speakingSince?.let { since ->
                SpokenReveal.byTime(text, System.currentTimeMillis() - since, SpokenReveal.phoneCharsPerSecond(u.rate), u.spokenTo)
            }.orEmpty()
            val kept = if (heard.isNotBlank() && heard.length < text.length) "$heard…" else heard
            u.copy(lines = LiveTranscript.add(u.lines, user = false, kept, ++lineKey), speaking = null, speakingSince = null, spokenTo = null)
        }
    }

    override fun userStartedTalking() { machine.soundWhileSpeaking(); sync() }

    override fun deviceProblem(message: String) = _ui.update { it.copy(notice = message) }

    override fun focusLost() { machine.pause(); sync() }

    override fun focusGained() { machine.resume(); sync() }

}
