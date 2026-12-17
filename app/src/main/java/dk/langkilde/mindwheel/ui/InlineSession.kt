package dk.langkilde.mindwheel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.text
import dk.langkilde.mindwheel.voice.NewSessionSpec
import kotlinx.coroutines.launch

/**
 * A session started from inside a screen, which carries on in that screen instead of opening one of its own: the
 * first message (typed, or the first thing said live) starts it with `session.new`, and from then on the place shows
 * its chat. [place] names where it shows; live voice keeps going while it does.
 */
class InlineSessionState internal constructor(
    val place: String,
    private val idState: MutableState<String?>,
    private val onStarted: (String) -> Unit,
) {
    var id: String?
        get() = idState.value
        internal set(value) {
            idState.value = value
            if (value != null) onStarted(value)
        }
    var title by mutableStateOf("New session")
        internal set
    var starting by mutableStateOf(false)
        internal set
    var giveBack by mutableStateOf<String?>(null)
        internal set
    internal var startFn: (String) -> Unit = {}
    internal var startLiveFn: () -> Unit = {}
    internal var closeFn: () -> Unit = {}

    fun start(text: String) = startFn(text)
    fun startLive() = startLiveFn()
    /** Back to an empty message box; the session stays on the Mac and in the lists. */
    fun close() = closeFn()
}

/**
 * The state of an inline session at [place]. With [keep], the place shows the same conversation on coming back
 * (Home, a factory's screen); without, each visit of the screen starts afresh (Ask MindWheel).
 */
@Composable
fun rememberInlineSession(place: String, spec: NewSessionSpec, scopeId: String?, keep: Boolean, onStarted: (String) -> Unit = {}): InlineSessionState {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val local = androidx.compose.runtime.saveable.rememberSaveable(place) { mutableStateOf<String?>(null) }
    val kept = remember(place) {
        object : MutableState<String?> {
            override var value: String?
                get() = app.inlineSessions[place]
                set(v) { if (v == null) app.inlineSessions.remove(place) else app.inlineSessions[place] = v }
            override fun component1() = value
            override fun component2(): (String?) -> Unit = { value = it }
        }
    }
    val state = remember(place) { InlineSessionState(place, if (keep) kept else local, onStarted) }
    val live by app.liveChat.ui.collectAsState()
    val voiceUi by app.voice.ui.collectAsState()

    state.startFn = start@{ text ->
        if (state.starting) return@start
        state.starting = true
        scope.launch {
            try {
                val r = app.call("session.new", jsonOf(
                    "space" to spec.space, "scope" to scopeId, "message" to text,
                    "assistant" to (if (spec.assistant) true else null),
                    "ask" to (if (spec.ask) true else null),
                    "incognito" to (if (spec.incognito) true else null),
                    "factory" to spec.factory,
                ))
                val id = r.text("id") ?: throw IllegalStateException("The Mac didn't start a session.")
                state.title = text.lineSequence().first().take(60)
                app.bumpRefresh()
                state.id = id
            } catch (e: Exception) {
                state.giveBack = text
                app.notSent(e)
            } finally {
                state.starting = false
            }
        }
    }
    state.startLiveFn = {
        app.liveNewOwner = place
        app.startLiveNew(spec, scopeId)
    }
    state.closeFn = {
        val id = state.id
        if (id != null && (live.session == id || voiceUi.session == id)) app.endLive()
        state.id = null
    }

    LaunchedEffect(live.session, live.fromNew) {
        val id = live.session
        if (live.active && live.fromNew && id != null && app.liveNewOwner == place) {
            app.liveChat.handedOver()
            app.liveNewOwner = null
            app.bumpRefresh()
            state.id = id
        }
    }
    LaunchedEffect(voiceUi.session, voiceUi.newSession) {
        val id = voiceUi.session
        if (voiceUi.active && voiceUi.newSession != null && id != null && app.liveNewOwner == place) {
            app.liveNewOwner = null
            app.bumpRefresh()
            state.id = id
        }
    }
    val mark = state.id ?: "new:$place"
    DisposableEffect(mark) {
        app.livePlaces += mark
        onDispose { app.livePlaces.remove(mark) }
    }
    return state
}

/** Live voice is starting a new session from [state]'s place: whether through the Mac's voice API, or null when not. */
@Composable
fun liveNewAt(state: InlineSessionState): Boolean? {
    val app = LocalApp.current
    val live by app.liveChat.ui.collectAsState()
    val voiceUi by app.voice.ui.collectAsState()
    if (state.id != null || app.liveNewOwner != state.place) return null
    return when {
        (voiceUi.active || voiceUi.starting) && voiceUi.newSession != null && voiceUi.session == null -> true
        live.active && live.fromNew -> false
        else -> null
    }
}

/** What was said first while live voice makes the new session, shown as the user's message on its way. */
@Composable
fun FirstWordsOnTheirWay(api: Boolean, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val live by app.liveChat.ui.collectAsState()
    val voiceUi by app.voice.ui.collectAsState()
    Column(modifier.fillMaxWidth()) {
        if (api) {
            voiceUi.bubbles.filter { it.final && (it.role == "user" || it.role.startsWith("assistant")) }.forEach { b ->
                ChatBubble(if (b.role == "user") "user" else "assistant", b.text, modifier = Modifier.padding(bottom = 8.dp))
            }
        } else {
            live.sending?.let { ChatBubble("user", it, pending = true, modifier = Modifier.padding(bottom = 8.dp)) }
        }
    }
}

/** The message box that starts [state]'s session, typed or live. */
@Composable
fun InlineSessionComposer(state: InlineSessionState, placeholder: String, draftKey: String, slash: SlashSource?, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val startLive = rememberLiveStarter()
    val liveNew = liveNewAt(state)
    Composer(
        placeholder = placeholder, draftKey = draftKey, slash = slash,
        onSend = { text, _ -> state.start(text) },
        liveHere = liveNew != null,
        onLive = { startLive { state.startLive() } },
        onEndLive = { app.endLive() },
        giveBack = state.giveBack,
        onGivenBack = { state.giveBack = null },
        modifier = modifier,
    )
}

/** A conversation shown inside another screen: its title, Open full screen, and Close back to an empty message box. */
@Composable
fun InlineChat(state: InlineSessionState, id: String, nav: Nav, modifier: Modifier = Modifier, closable: Boolean = true) {
    var title by remember(id) { mutableStateOf(state.title) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() })
            TextButton(onClick = { nav.go(Screen.SessionChat(id, title)) }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Open full screen", modifier = Modifier.padding(start = 6.dp))
            }
            if (closable) {
                IconButton(onClick = { state.close() }) { Icon(Icons.Default.Close, contentDescription = "Close this conversation here") }
            }
        }
        ChatPane(id, emptyText = "Starting…", modifier = Modifier.weight(1f), onTitle = { title = it }, openScreen = { nav.go(it) })
    }
}

/**
 * Asking from inside a screen (a factory's, Home): a message box at the bottom of the screen; once something is sent
 * or said, the conversation opens right there, [height] tall, with the screen still above it.
 */
@Composable
fun InlineSessionPanel(
    place: String,
    spec: NewSessionSpec,
    scopeId: String?,
    placeholder: String,
    nav: Nav,
    modifier: Modifier = Modifier,
    height: Dp = 420.dp,
    hint: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val state = rememberInlineSession(place, spec, scopeId, keep = true)
    val id = state.id
    val liveNew = liveNewAt(state)
    Column(modifier.fillMaxWidth().animateContentSize()) {
        if (id != null) {
            val screen = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
            InlineChat(state, id, nav, Modifier.fillMaxWidth().height(minOf(height, screen * 0.6f)))
        } else {
            hint?.invoke(this)
            if (liveNew != null) {
                FirstWordsOnTheirWay(liveNew)
                LiveVoiceOverlayFor(liveNew, Modifier.padding(bottom = 8.dp))
            }
            AnimatedVisibility(state.starting) { Loading(Modifier.padding(vertical = 6.dp), text = "Starting the session…") }
            if (liveNew == null) InlineSessionComposer(state, placeholder, draftKey = "inline-$place", slash = SlashSource(null, scopeId))
        }
    }
}

/** Where [InlineSessionPanel] goes in a screen that fills the height: the screen above, the panel below. */
@Composable
fun WithInlineSession(panel: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) { Column(Modifier.fillMaxSize()) { content() } }
        panel()
    }
}
