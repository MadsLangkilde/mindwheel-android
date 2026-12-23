package dk.langkilde.mindwheel.ui

import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.IntSize

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.ChatItem
import dk.langkilde.mindwheel.remote.ChatPreviews
import dk.langkilde.mindwheel.remote.ChatRow
import dk.langkilde.mindwheel.remote.ChatRows
import dk.langkilde.mindwheel.remote.ChoiceOption
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.FolderAnswer
import dk.langkilde.mindwheel.remote.PastedText
import dk.langkilde.mindwheel.remote.Meter
import dk.langkilde.mindwheel.remote.ReplyPart
import dk.langkilde.mindwheel.remote.SlashCommand
import dk.langkilde.mindwheel.remote.ReplyLinks
import dk.langkilde.mindwheel.remote.RemoteException
import dk.langkilde.mindwheel.remote.ReplyParts
import dk.langkilde.mindwheel.remote.ReplyPreviews
import dk.langkilde.mindwheel.remote.RetryOffer
import dk.langkilde.mindwheel.remote.SkillInfo
import dk.langkilde.mindwheel.remote.SlashSkills
import dk.langkilde.mindwheel.remote.ToolSteps
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.text
import dk.langkilde.mindwheel.remote.userMessage
import dk.langkilde.mindwheel.voice.ContinuousRecognizer
import dk.langkilde.mindwheel.voice.LiveChat
import dk.langkilde.mindwheel.voice.VoiceConfig
import dk.langkilde.mindwheel.voice.VoiceUi
import dk.langkilde.mindwheel.voice.VoiceConversation
import dk.langkilde.mindwheel.voice.LivePhase
import dk.langkilde.mindwheel.voice.LiveUi
import kotlinx.coroutines.CancellationException
import dk.langkilde.mindwheel.voice.PhaseDisplay
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.wrapContentWidth
import dk.langkilde.mindwheel.remote.ChatTime
import androidx.compose.ui.semantics.heading
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.produceState
import kotlinx.coroutines.launch
import java.util.Locale

/** Speech to text for a text field: one utterance at a time, on the phone. */
class Dictation {
    var listening by mutableStateOf(false)
        internal set
    var partial by mutableStateOf("")
        internal set
    internal var startFn: () -> Unit = {}
    internal var stopFn: () -> Unit = {}
    fun toggle() = if (listening) stopFn() else startFn()
}

@Composable
fun rememberDictation(onText: (String) -> Unit): Dictation {
    val app = LocalApp.current
    val context = LocalContext.current
    val d = remember { Dictation() }
    val recognizer = remember {
        ContinuousRecognizer(context, object : ContinuousRecognizer.Listener {
            override fun onPartial(text: String) { d.partial = text }
            override fun onFinal(text: String) {
                d.partial = ""
                if (text.isNotBlank()) onText(text)
                d.stopFn()
            }
            override fun onProblem(message: String) {
                d.listening = false
                d.partial = ""
                app.problem(message)
            }
        })
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { d.listening = true; recognizer.start(app.voiceLocale()) } else app.problem("MindWheel needs the microphone for dictation.")
    }
    d.startFn = {
        when {
            app.voice.ui.value.active || app.liveChat.active -> app.problem("End the conversation first: both need the microphone.")
            app.meeting.isLive -> app.problem("A meeting is recording on the phone: it has the microphone.")
            context.hasPermission(Manifest.permission.RECORD_AUDIO) -> { d.listening = true; recognizer.start(app.voiceLocale()) }
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    d.stopFn = { d.listening = false; d.partial = ""; recognizer.stop() }
    DisposableEffect(Unit) { onDispose { recognizer.release() } }
    return d
}

/**
 * Starts live chat once the phone may use the microphone (and show the notification that keeps it going with the
 * screen off). Not while a voice conversation or a meeting on the phone has the microphone.
 */
@Composable
fun rememberLiveStarter(): (() -> Unit) -> Unit {
    val app = LocalApp.current
    val context = LocalContext.current
    val settings by app.settings.collectAsState()
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.RECORD_AUDIO] == true) pending?.invoke()
        else app.problem("MindWheel needs the microphone to talk live.")
        pending = null
    }
    return { start ->
        when {
            app.meeting.isLive -> app.problem("A meeting is recording on the phone. Stop it first: both need the microphone.")
            app.voice.ui.value.active -> app.problem("End the voice conversation first: both need the microphone.")
            else -> {
                val wanted = buildList {
                    add(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    if (Build.VERSION.SDK_INT >= 31 && settings.routeToHeadset) add(Manifest.permission.BLUETOOTH_CONNECT)
                }
                if (wanted.all { context.hasPermission(it) }) start() else {
                    pending = start
                    permissions.launch(wanted.toTypedArray())
                }
            }
        }
    }
}

/** Where the message box's slash list comes from: a session's skills, or (no session yet) a scope's. */
data class SlashSource(val session: String?, val scope: String?)

/**
 * The skills for [source] (`skills.list`): what the app had at once, then asked again each time a slash is typed and on
 * `skills.changed`.
 */
@Composable
private fun rememberSlashSkills(source: SlashSource?, wanted: Boolean): List<SkillInfo> {
    val app = LocalApp.current
    val version by app.skillsVersion.collectAsState()
    var skills by remember(source) { mutableStateOf(emptyList<SkillInfo>()) }
    // Read once when the box shows, so the first `/` lists them at once; again, fresh, when a `/` is typed.
    LaunchedEffect(source, version, wanted) {
        if (source == null || (!wanted && skills.isNotEmpty())) return@LaunchedEffect
        if (!wanted) {
            skills = runCatching { app.skillsFor(source.session, source.scope) }.getOrDefault(skills)
            return@LaunchedEffect
        }
        skills = runCatching { app.skillsFor(source.session, source.scope) }.getOrDefault(skills)
        skills = runCatching { app.skillsFor(source.session, source.scope, fresh = true) }.getOrDefault(skills)
    }
    return skills
}

/**
 * The one message box of every session and of a new one. Empty, its button starts live chat (talking, with the reply
 * read aloud); with text, it sends. While live chat runs here the button ends it. Typing `/` lists the skills of
 * [slash] above it, in the layout; picking one puts its command in the box. While a usage limit is reached nothing
 * can be sent: what is typed stays, and a line above the box says until when. [giveBack] is a message that wasn't
 * sent, put back in the box (then [onGivenBack]). A long paste doesn't fill the box: it becomes a token where it went
 * in (`[Pasted text #1 · 23 lines]`), kept whole, and is sent in its place as a pasted block ([PastedText]).
 */
@Composable
fun Composer(
    onSend: (text: String) -> Unit,
    liveHere: Boolean,
    onLive: () -> Unit,
    onEndLive: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Message",
    draftKey: String = "",
    slash: SlashSource? = null,
    giveBack: String? = null,
    onGivenBack: () -> Unit = {},
    canLive: Boolean = true,
) {
    var draft by rememberSaveable(draftKey, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    // Paste n of this message is pastes[n - 1]; a deleted token leaves its paste unsent.
    var pastes by rememberSaveable(draftKey) { mutableStateOf(listOf<String>()) }
    LaunchedEffect(giveBack) {
        val (back, backPastes) = PastedText.tokenize(giveBack ?: return@LaunchedEffect, pastes.size + 1)
        pastes = pastes + backPastes
        val text = if (draft.text.isBlank()) back else back + "\n" + draft.text
        draft = TextFieldValue(text, TextRange(text.length))
        onGivenBack()
    }
    val lock = sendLock()
    val query = SlashSkills.query(draft.text)
    val skills = rememberSlashSkills(slash, wanted = query != null)
    val matches = remember(skills, query) { if (query == null) emptyList() else SlashSkills.matches(skills, query) }
    Column(modifier.fillMaxWidth()) {
        if (matches.isNotEmpty()) {
            SlashList(matches) { s ->
                val text = SlashSkills.insert(s)
                draft = TextFieldValue(text, TextRange(text.length))
            }
        }
        lock?.let { LimitLine(it, Modifier.padding(top = 4.dp)) }
        ComposerRow(
            draft,
            setDraft = { v ->
                val pasted = PastedText.insertToken(draft.text, v.text, pastes.size + 1, cursor = v.selection.end)
                val whole = if (pasted == null) PastedText.keepTokensWhole(draft.text, v.text) else null
                draft = when {
                    pasted != null -> { pastes = pastes + pasted.third; TextFieldValue(pasted.first, TextRange(pasted.second)) }
                    whole != null -> TextFieldValue(whole.first, TextRange(whole.second))
                    else -> v
                }
            },
            placeholder,
            canSend = draft.text.isNotBlank(),
            onSend = {
                val message = PastedText.message(draft.text, pastes.withIndex().associate { (i, t) -> i + 1 to t })
                draft = TextFieldValue("")
                pastes = emptyList()
                if (message.isNotEmpty()) onSend(message)
            },
            liveHere, onLive, onEndLive, locked = lock != null, canLive = canLive,
        )
    }
}

/** Pasted-text tokens in the message box drawn as quiet chips in the accent. */
@Composable
private fun rememberPasteTokens(): VisualTransformation {
    val accent = MaterialTheme.colorScheme.primary
    return remember(accent) {
        VisualTransformation { text ->
            val ranges = PastedText.tokenRanges(text.text)
            if (ranges.isEmpty()) TransformedText(text, OffsetMapping.Identity)
            else TransformedText(
                buildAnnotatedString {
                    append(text)
                    ranges.forEach {
                        addStyle(SpanStyle(color = accent, background = accent.copy(alpha = 0.12f), fontWeight = FontWeight.Medium), it.first, it.last + 1)
                    }
                },
                OffsetMapping.Identity,
            )
        }
    }
}

@Composable
private fun ComposerRow(
    draft: TextFieldValue,
    setDraft: (TextFieldValue) -> Unit,
    placeholder: String,
    canSend: Boolean,
    onSend: () -> Unit,
    liveHere: Boolean,
    onLive: () -> Unit,
    onEndLive: () -> Unit,
    locked: Boolean,
    canLive: Boolean = true,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            draft, setDraft, placeholder = { Text(placeholder) },
            modifier = Modifier.weight(1f), maxLines = 6, shape = RoundedCornerShape(20.dp),
            visualTransformation = rememberPasteTokens(),
        )
        val button = when {
            canSend || !canLive -> 0
            liveHere -> 1
            else -> 2
        }
        Crossfade(button, Modifier.padding(start = 6.dp), animationSpec = tween(180), label = "composer") { b ->
            when (b) {
                0 -> FilledIconButton(enabled = !locked && canSend, onClick = onSend) { Icon(MwIcons.Send, contentDescription = "Send") }
                1 -> FilledIconButton(
                    onClick = onEndLive,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Icon(MwIcons.Stop, contentDescription = "End live chat") }
                else -> FilledTonalIconButton(enabled = !locked, onClick = onLive) { Icon(MwIcons.Voice, contentDescription = "Talk live") }
            }
        }
    }
}

/** The skills matching what follows the slash, right above the message box: it scrolls, and never covers the box. */
@Composable
private fun SlashList(skills: List<SkillInfo>, onPick: (SkillInfo) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightAtMost(0.4f)) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 232.dp)) {
            items(skills, key = { it.command }) { s ->
                Column(
                    Modifier.fillMaxWidth().clickable(onClickLabel = "Use ${s.command}") { onPick(s) }
                        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val hint = s.argumentHint?.takeIf { it.length <= 40 }
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = cs.primary, fontWeight = FontWeight.Medium)) { append(s.command) }
                                if (hint != null) withStyle(SpanStyle(color = cs.onSurfaceVariant)) { append(" $hint") }
                            },
                            style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f),
                        )
                        Text(s.sourceLabel, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                    }
                    if (s.description.isNotBlank()) {
                        Text(s.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

/**
 * One session's chat: loads with `session.get`, follows `session.changed`, and sends with `session.send`, on the
 * transcript it shares with live chat ([dk.langkilde.mindwheel.voice.LiveChat.chats]). The steps Claude takes fold into
 * one row between messages; messages from others than the user (another session, MindWheel, a factory, live voice)
 * show on the left with who sent them; the last reply's options are buttons while the session waits; a refused tool
 * can be allowed here; messages that wait for the turn under way are counted above the message box. [header] goes
 * above the messages (inside the list, so it scrolls away), with the session as the Mac last described it.
 */
@Composable
fun ChatPane(
    id: String,
    emptyText: String,
    modifier: Modifier = Modifier,
    placeholder: String = "Message",
    onTitle: (String) -> Unit = {},
    openScreen: (Screen) -> Unit = {},
    header: @Composable ColumnScope.(session: SessionInfo?) -> Unit = {},
) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val conn by app.connection.state.collectAsState()
    val live by app.liveChat.ui.collectAsState()
    val startLive = rememberLiveStarter()
    val chats = app.liveChat.chats
    val chat = remember(id) { chats.acquire(id) }
    DisposableEffect(chat) { onDispose { chats.release(chat.id) } }
    val version by chat.version.collectAsState()
    val log = chat.log
    val listState = remember(id) { LazyListState() }
    var answered by remember(id) { mutableStateOf<SessionAsk?>(null) }
    val openOutside = rememberBrowserOpener()
    val openLink = rememberLinkOpener()

    // Said for this session only: one the Mac no longer has turns the screen to saying so, without an error.
    fun notSent(e: Throwable) {
        if (!SessionArchive.goneIf(id, e)) app.notSent(e)
    }

    fun send(text: String) {
        val asked = log.session?.let(SessionInfo::parse)?.asks
        if (asked != null) answered = asked
        scope.launch {
            try {
                chat.send(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (asked != null) answered = null
                notSent(e)
            }
        }
    }

    /** Index of the reply whose question the user dismissed here, hidden until the Mac says so too. */
    var dismissedAt by remember(id) { mutableStateOf<Int?>(null) }
    var askDismissed by remember(id) { mutableStateOf<SessionAsk?>(null) }
    val canDismiss = "dismissQuestion" in (app.connection.hello?.features ?: emptySet())

    fun dismissQuestion(at: Int?, ask: SessionAsk?) {
        dismissedAt = at
        askDismissed = ask
        scope.launch {
            try {
                // A Mac from before dismissing is told in words instead, which settles the question all the same.
                if (canDismiss) app.call("session.dismissQuestion", jsonOf("id" to id))
                else chat.send("(Dismissed: that question needs no answer any more. Don't ask it again; carry on.)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dismissedAt = null
                askDismissed = null
                notSent(e)
            }
        }
    }

    var archiveAnswered by remember(id) { mutableStateOf(false) }

    fun answerArchive(archive: Boolean) {
        archiveAnswered = true
        scope.launch {
            try {
                app.call("session.archiveAnswer", jsonOf("id" to id, "archive" to archive))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                archiveAnswered = false
                notSent(e)
            }
        }
    }

    var trustBusy by remember(id) { mutableStateOf(false) }
    var folderAnswered by remember(id) { mutableStateOf<String?>(null) }
    var trackerAnswered by remember(id) { mutableStateOf<dk.langkilde.mindwheel.remote.TrackerAsk?>(null) }
    var questionAnswered by remember(id) { mutableStateOf<String?>(null) }
    // Refusals dismissed here, hidden until the Mac's answer says what is left.
    var leftDenials by remember(id) { mutableStateOf<List<String>?>(null) }

    fun answerTrust(trust: Boolean) {
        trustBusy = true
        scope.launch {
            try {
                app.call("session.trust", jsonOf("id" to id, "trust" to trust))
                chat.fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is RemoteException && e.isUnknownMethod) app.problem("Update MindWheel on the Mac to answer this here.")
                else app.problem(e)
            } finally {
                trustBusy = false
            }
        }
    }

    var retriedAt by remember(id) { mutableStateOf<Int?>(null) }

    fun retry() {
        retriedAt = chat.version.value
        scope.launch {
            try {
                val o = app.runAction("session.retry", jsonOf("id" to id))
                if (o.ok) chat.fetch()
                else {
                    retriedAt = null
                    app.problem(o.speech.ifBlank { "Update MindWheel on the Mac to try again here." })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                retriedAt = null
                notSent(e)
            }
        }
    }

    fun resend(key: Long) {
        scope.launch {
            try {
                chat.resend(key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notSent(e)
            }
        }
    }

    LaunchedEffect(id, conn is ConnectionState.Connected) { if (conn is ConnectionState.Connected) chat.fetch() }
    LaunchedEffect(id) {
        app.events.collect { e ->
            if (e.name == "session.changed" && e.data.text("id") == id) chat.fetch()
        }
    }
    LaunchedEffect(chat, version) { log.title?.let(onTitle) }
    val items = remember(chat, version) { log.items }
    val session = remember(chat, version) { log.session?.let(SessionInfo::parse) }
    val locked = sendLock() != null
    val rows = remember(chat, version) { ChatRows.group(items) }
    val times = rememberChatTime()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    val dayBreaks = remember(rows, times) {
        val stamps = rows.map { r -> (r as? ChatRow.Message)?.item?.takeIf(MessageTimes::shows)?.at }
        times.dayBreaks(stamps).map { rows[it].key }.toSet()
    }
    val suggestions = remember(chat, version) { log.suggestions }
    val follows = app.connection.hello?.followsAsking == true
    val asking = remember(chat, version, follows) { log.asking(follows) }
    // The reply the session waits on the user for, with or without options to tap: it gets the cross that dismisses it.
    // A Mac that names it keeps it open while Claude goes on by itself, so it doesn't wait for needsYou then.
    val waiting = remember(chat, version, dismissedAt, follows) {
        val waits = session?.let { !it.asksArchive && (follows || it.needsYou && !it.questionLeftBehind) } == true
        if (waits) ReplyParts.waitingIndex(items, log.busy, asking)?.takeIf { it != dismissedAt } else null
    }
    val active = remember(chat, version, dismissedAt, follows) {
        ReplyParts.activeIndex(items, log.busy, session?.questionLeftBehind == true, asking)?.takeIf { it != dismissedAt }
    }
    val busy = remember(chat, version) { log.busy }
    val signIn by app.claudeSignIn.collectAsState()
    // Its turn failed because Claude isn't signed in on the Mac: the sign-in card goes under that error, not Try Again.
    val signInAt = remember(chat, version, session?.needsSignIn, signIn?.shows) {
        if (session?.needsSignIn == true && signIn?.shows == true && !busy) items.indexOfLast { it.role == "error" && !it.local }.takeIf { it >= 0 } else null
    }
    val retryOffer = remember(chat, version) {
        RetryOffer.of(items, canRetry = session?.canRetry == true, connectionLost = session?.connectionLost == true, busy = busy)
    }
    val queued = remember(chat, version) { log.queued }
    val voiceWritten = app.connection.hello?.writesLiveVoice == true ||
        remember(chat, version) { items.any { it.spoken || it.from?.kind == "voice" } }
    val loaded = chat.loaded
    FirstContent("session.get $id", loaded)
    val problem = chat.problem
    val lastIsSteps = rows.lastOrNull() is ChatRow.Steps
    // Opening a session lands at the end at once; only what arrives afterwards glides into view.
    var shownCount by remember(id) { mutableIntStateOf(0) }
    // Coming back to a session with nothing new lands where the user was; with new activity, at the end.
    var settling by remember(id) { mutableStateOf(true) }
    DisposableEffect(chat) {
        onDispose { chat.scroll = Triple(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, chat.log.items.size) }
    }
    LaunchedEffect(items.size, busy) {
        if (items.isEmpty()) return@LaunchedEffect
        val back = chat.scroll
        if (shownCount == 0 && back != null && back.third == items.size) {
            listState.scrollToItem(back.first, back.second)
            settling = false
            shownCount = items.size
            return@LaunchedEffect
        }
        // The list may not have laid the new rows out yet; past the end lands on the last one.
        val last = maxOf(listState.layoutInfo.totalItemsCount - 1, rows.size + 8)
        if (shownCount == 0 || items.size - shownCount > 2) listState.scrollToItem(last)
        else listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        shownCount = items.size
    }
    val voiceUi by app.voice.ui.collectAsState()
    val apiHere = (voiceUi.active || voiceUi.starting) && voiceUi.session == id
    val liveHere = (live.active && live.session == id) || apiHere
    var overlayPx by remember(id) { mutableIntStateOf(0) }
    val density = LocalDensity.current
    LaunchedEffect(liveHere) {
        if (liveHere) listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
    }
    // Rows still settle after opening (pictures, cards below the last reply): stay at the end until they have.
    LaunchedEffect(id, loaded) { if (loaded) { delay(2_500); settling = false } }
    StickToEnd(listState, enabled = liveHere || settling)
    val asks = session?.asks?.takeIf { it != answered && it != askDismissed && !log.busy }
    val shownAsk = rememberLast(asks)

    val keeping = remember(version) { log.session.text("keeping") }

    val background = session?.background != null
    val denials = remember(chat, version) { log.denials }
    LaunchedEffect(denials) { if (denials != leftDenials) leftDenials = null }
    val refused = (denials.isNotEmpty() || log.state == "blocked") && !busy && !background && denials != leftDenials
    val shownDenials = rememberLast(denials.takeIf { refused })
    val asksArchive = session?.asksArchive == true && !archiveAnswered && !log.busy
    val folder = session?.foreignFolder?.takeIf { it != folderAnswered }
    val trackerAsk = session?.trackerAsk?.takeIf { it != trackerAnswered && !busy }
    // Needs you, yet nothing in the transcript to answer: what it waits on, with buttons, never a card onto nothing.
    val unanswerable = session != null && session.needsYou && !busy && !background && waiting == null && asks == null && !asksArchive &&
        trackerAsk == null && session.trustAsk == null && session.foreignFolder == null && denials.isEmpty() && log.state != "blocked" &&
        session.prOutcome?.asks != true && session.question?.text != questionAnswered
    val shownFolder = rememberLast(folder)
    val shownTracker = rememberLast(trackerAsk)
    // A card that comes up while the user is at the end of the conversation scrolls into view; reading further up stays put.
    val cards = listOf(problem != null, refused, asksArchive, session?.trustAsk != null, folder != null, trackerAsk != null, unanswerable,
        asks != null, queued > 0, background)
    LaunchedEffect(cards) {
        if (cards.none { it }) return@LaunchedEffect
        delay(120)
        val info = listState.layoutInfo
        val last = info.totalItemsCount - 1
        if (last >= 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= last - 2) listState.animateScrollToItem(last)
    }

    Column(modifier.fillMaxSize()) {
        IncognitoLine(keeping)
        session?.progress?.let { SessionProgressBar(it, working = busy, key = id) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        // Live voice takes the stage: the conversation behind it blurs (or dims, where the phone can't blur) until it ends.
        val liveBlur by androidx.compose.animation.core.animateDpAsState(if (liveHere) 18.dp else 0.dp, androidx.compose.animation.core.tween(320), label = "liveBlur")
        LazyColumn(
            Modifier.fillMaxSize().fadingEdges(listState)
                .let { if (liveBlur > 0.dp && android.os.Build.VERSION.SDK_INT >= 31) it.blur(liveBlur) else it },
            state = listState, verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = if (liveHere) with(density) { overlayPx.toDp() } + 12.dp else 0.dp),
        ) {
            item(key = "head") { Column(Modifier.fillMaxWidth()) { header(session) } }
            if (!loaded) item(key = "loading") { SkeletonRows(3) }
            else if (items.isEmpty()) item(key = "empty") { ListEmptyState(emptyText) }
            items(rows, key = { it.key }) { row ->
                val stamp = (row as? ChatRow.Message)?.item?.let { m -> m.at.takeIf { MessageTimes.shows(m) } }
                Column(Modifier.fillMaxWidth()) {
                if (row.key in dayBreaks && stamp != null) DaySeparator(times.dayTitle(stamp, now))
                when (row) {
                    is ChatRow.Steps -> StepsRow(row, running = busy && row == rows.last())
                    is ChatRow.Message -> {
                        val item = row.item
                        val time = stamp?.let { times.label(it, now) }
                        when {
                            item.local -> PhoneNote(item.text)
                            signInAt != null && row.index == signInAt -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ChatBubble(item)
                                MessageTime(time, end = false)
                                SessionSignInCard()
                            }
                            retryOffer != null && row.index == retryOffer.index -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ChatBubble(item)
                                MessageTime(time, end = false)
                                RetryLine(retryOffer, retrying = retriedAt == version, onRetry = ::retry)
                            }
                            item.outside -> UserMessage(item, time, onResend = ::resend, onDiscard = chat::discard)
                            item.from != null -> SenderMessage(item, time)
                            item.role == "assistant" && (item.dismissed || row.index == dismissedAt) -> DismissedQuestion(item.text)
                            item.role == "assistant" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val showLinks: (Int) -> Unit = { start -> openScreen(Screen.LinkViewer(id, item.text.hashCode(), start)) }
                                val answerable = (row.index == active || row.index == waiting) && !locked
                                val p = remember(item) { ReplyParts.previewsOf(item) }
                                if (p is ReplyPreviews.Slideshow) PreviewsCard(p.previews) { openScreen(previewScreen(p.previews)) }
                                AssistantMessage(item.text, if (answerable) { t: String -> send(t) } else null,
                                    onDismiss = if (row.index == waiting && !locked) ({ dismissQuestion(row.index, null) }) else null, onLink = { url ->
                                    val at = ReplyLinks.of(item.text).links.indexOfFirst { it.url == url }
                                    if (at >= 0) openLink(url) { showLinks(at) } else openOutside(url)
                                }, onCapture = { url -> openScreen(Screen.Capture(id, url)) })
                                if (p is ReplyPreviews.Links) LinkPreviewsCard(p.links, p.files) { i -> openLink(p.links[i].url) { showLinks(i) } }
                                MessageTime(time, end = false)
                            }
                            item.role == "status" -> QuietLine(item.text)
                            item.role == "limit" -> LimitLine(item.text)
                            item.role == "user" -> UserMessage(item, time, onResend = ::resend, onDiscard = chat::discard,
                                flyFrom = if (liveHere && item.pending && item.spoken) overlayPx * 0.6f else 0f)
                            else -> Column(Modifier.fillMaxWidth()) {
                                ChatBubble(item)
                                MessageTime(time, end = item.role == "user")
                            }
                        }
                    }
                }
                }
            }
            if (suggestions.isNotEmpty()) {
                item(key = "suggestions") { SuggestionCards(suggestions, onChanged = { scope.launch { chat.fetch() } }) }
            }
            if (apiHere && !voiceWritten) {
                item(key = "live-said") {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        voiceUi.bubbles.filter { it.final && (it.role == "user" || it.role.startsWith("assistant")) }.forEach { b ->
                            ChatBubble(if (b.role == "user") "user" else "assistant", b.text)
                        }
                    }
                }
            }
            if (busy && !lastIsSteps) {
                item(key = "working") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Working…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            item(key = "answer-cards") {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    problem?.let { ErrorState(it, onRetry = { scope.launch { chat.fetch() } }, compact = true) }
                    AnimatedVisibility(refused, enter = CalmEnter, exit = CalmExit) {
                        PermissionCard(id, shownDenials ?: denials, onDone = { dismissed ->
                            if (dismissed) leftDenials = denials
                            scope.launch { chat.fetch() }
                        })
                    }
                    AnimatedVisibility(asksArchive, enter = CalmEnter, exit = CalmExit) {
                        ArchiveAskCard(enabled = !locked, onAnswer = ::answerArchive)
                    }
                    session?.trustAsk?.let { TrustAskCard(it, enabled = !trustBusy, onAnswer = ::answerTrust) }
                    AnimatedVisibility(folder != null, enter = CalmEnter, exit = CalmExit) {
                        shownFolder?.let { f -> ForeignFolderCard(id, f, onDone = { folderAnswered = f; scope.launch { chat.fetch() } }) }
                    }
                    AnimatedVisibility(trackerAsk != null, enter = CalmEnter, exit = CalmExit) {
                        shownTracker?.let { t -> TrackerAskCard(id, t) { trackerAnswered = t; scope.launch { chat.fetch() } } }
                    }
                    AnimatedVisibility(unanswerable, enter = CalmEnter, exit = CalmExit) {
                        WaitingQuestionCard(session?.question, session?.waitsFor, enabled = !locked,
                            onAnswer = { questionAnswered = session?.question?.text; send(it) },
                            onDismiss = { questionAnswered = session?.question?.text; scope.launch { runCatching { app.dismissQuestion(id) }; chat.fetch() } },
                            onPreviews = { openScreen(previewScreen(it)) })
                    }
                    AnimatedVisibility(asks != null, enter = CalmEnter, exit = CalmExit) {
                        shownAsk?.let { a ->
                            val askPreviews = remember(chat, version, active) {
                                (active?.let { items.getOrNull(it) }?.let(ReplyParts::previewsOf) as? ReplyPreviews.Slideshow)?.previews
                            }
                            AskCard(a, enabled = !locked && asks != null, onAnswer = { send(it) },
                                onDismiss = { dismissQuestion(active, a) }, previews = askPreviews,
                                onPreviews = { openScreen(previewScreen(it)) }, onLink = openOutside)
                        }
                    }
                    if (queued > 0) QueuedLine(queued)
                    if (background) BackgroundSessionCard(id, state = session?.state?.ifEmpty { null } ?: log.state,
                        prompt = session?.background?.prompt, onChanged = { scope.launch { chat.fetch() } })
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(liveHere, Modifier.matchParentSize(), enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200))) {
            LiveScrim()
        }
        androidx.compose.animation.AnimatedVisibility(liveHere, Modifier.align(Alignment.BottomCenter), enter = OverlayEnter, exit = OverlayExit) {
            LiveVoiceOverlayFor(apiHere, Modifier.onSizeChanged { overlayPx = it.height })
        }
        }
        // The live overlay has its own buttons; the message box comes back when voice ends.
        AnimatedVisibility(!liveHere, enter = CalmEnter, exit = CalmExit) {
            Composer(
                placeholder = placeholder, draftKey = id, slash = SlashSource(id, null),
                onSend = { text -> send(text) },
                liveHere = liveHere,
                onLive = { startLive { app.startLive(id) } },
                onEndLive = { app.endLive() },
                // Live voice runs MindWheel's own chat; Claude Code runs a background session, so only typed messages go.
                canLive = !background,
            )
        }
    }
}

/**
 * Over the conversation while live voice runs: a veil that deepens towards the voice panel, so the panel stands out
 * and what is behind reads as paused. It takes the taps meant for the blurred conversation.
 */
@Composable
private fun LiveScrim() {
    val base = MaterialTheme.colorScheme.surface
    val blurs = android.os.Build.VERSION.SDK_INT >= 31
    val top = base.copy(alpha = if (blurs) 0.25f else 0.7f)
    val bottom = base.copy(alpha = if (blurs) 0.75f else 0.92f)
    Box(
        Modifier.fillMaxSize()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(top, bottom)))
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
    )
}

/**
 * Above the message box of a Claude Code background session a project's skill started: its lead talks to it, and what
 * the user writes goes to it too (the Mac types it in). While blocked it shows what it waits for (`background.prompt`,
 * answered with `session.backgroundAnswer`), or that it waits for a reply. Stop stops it (`session.stop`).
 */
@Composable
private fun BackgroundSessionCard(session: String, state: String, prompt: BackgroundPrompt?, onChanged: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var stopping by remember(session) { mutableStateOf(false) }
    var answering by remember(session, prompt) { mutableStateOf(false) }
    val blocked = state == "blocked"
    val shownPrompt = prompt?.takeIf { blocked }
    val colors = statusColors(if (blocked) Status.NEEDS_YOU else Status.IDLE)

    fun answer(option: Int) {
        answering = true
        scope.launch {
            try {
                app.call("session.backgroundAnswer", jsonOf("id" to session, "option" to option))
                onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                when {
                    e is RemoteException && e.code == "gone" -> onChanged()
                    e is RemoteException && e.isUnknownMethod -> app.problem("Update MindWheel on the Mac to answer this here.")
                    else -> app.problem(e)
                }
            }
            answering = false
        }
    }

    Surface(
        color = colors.container, contentColor = colors.content, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            if (shownPrompt != null) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(MwIcons.OutsideSessions, contentDescription = null, modifier = Modifier.padding(top = 1.dp).size(16.dp))
                    Text(if (shownPrompt.permission) "It asks for your permission" else "It asks you",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp).weight(1f))
                }
                if (shownPrompt.title.isNotEmpty()) {
                    SelectionContainer {
                        Text(shownPrompt.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp))
                    }
                }
                if (shownPrompt.detail.isNotEmpty()) {
                    SelectionContainer {
                        if (shownPrompt.permission) {
                            Text(shownPrompt.detail,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(top = 6.dp).fillMaxWidth()
                                    .background(colors.content.copy(alpha = 0.08f), RoundedCornerShape(6.dp)).padding(8.dp))
                        } else {
                            Text(shownPrompt.detail, style = MaterialTheme.typography.bodySmall,
                                color = colors.content.copy(alpha = 0.8f), modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shownPrompt.options.forEachIndexed { i, option ->
                        OutlinedButton(enabled = !answering, onClick = { answer(i) }, modifier = Modifier.fillMaxWidth()) {
                            Text(option, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(MwIcons.OutsideSessions, contentDescription = null, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                    Column(Modifier.padding(start = 8.dp).weight(1f)) {
                        if (blocked) Text("It finished and waits for a reply. Write it below.",
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("Claude Code runs this session in the background, and its lead talks to it. What you write below goes to it too.",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (state != "stopped") {
                ChipFlow(Modifier.padding(top = 8.dp)) {
                    OutlinedButton(enabled = !stopping, onClick = {
                        stopping = true
                        scope.launch {
                            try {
                                try {
                                    app.call("session.stop", jsonOf("id" to session))
                                } catch (e: dk.langkilde.mindwheel.remote.RemoteException) {
                                    if (!e.isUnknownMethod) throw e
                                    app.runAndReport("session.stop", jsonOf("id" to session))
                                }
                                onChanged()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                app.problem(e)
                            }
                            stopping = false
                        }
                    }) { Text(if (stopping) "Stopping…" else "Stop") }
                }
            }
        }
    }
}

/**
 * A question the session put to the overview session, above the message box: the user may answer it too, with one
 * of its options or in their own words below. The Mac tells both the session and the overview.
 */
@Composable
private fun AskCard(
    ask: SessionAsk, enabled: Boolean, onAnswer: (String) -> Unit, onDismiss: (() -> Unit)? = null,
    previews: ChatPreviews? = null, onPreviews: (ChatPreviews) -> Unit = {}, onLink: ((String) -> Unit)? = null,
) {
    Box(Modifier.fillMaxWidth().padding(top = 6.dp).heightAtMost(0.45f)) {
        NeedsYouCard(
            title = "It asks the overview, and you can answer",
            text = ask.question,
            modifier = Modifier.verticalScroll(rememberScrollState()),
            previews = previews, onPreviews = onPreviews, onLink = onLink,
            dismiss = if (onDismiss != null) CardDismiss.DISMISS else null,
            onDismiss = { onDismiss?.invoke() },
        ) {
            if (ask.options.isNotEmpty()) {
                ChipFlow(Modifier.padding(top = 8.dp)) {
                    ask.options.forEach { o ->
                        val label: @Composable () -> Unit = {
                            Column {
                                Text(o.label)
                                if (o.recommended) Text("Recommended", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (o.recommended) Button(enabled = enabled, onClick = { onAnswer(o.label) }) { label() }
                        else OutlinedButton(enabled = enabled, onClick = { onAnswer(o.label) }) { label() }
                    }
                }
            }
            Text("Or write your own answer below.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Previews the session made of the options it asks about: how many, their titles, and a button to look at them. */
@Composable
private fun PreviewsCard(previews: ChatPreviews, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val n = previews.titles.size
    Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(end = 24.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Slideshow, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                Text(
                    when (n) { 0 -> "Review the options"; 1 -> "Review 1 option"; else -> "Review $n options" },
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp),
                )
            }
            previews.titles.forEach { t ->
                Text(t, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            }
            FilledTonalButton(onClick = onOpen, modifier = Modifier.padding(top = 8.dp)) { Text("Look at them") }
        }
    }
}

/**
 * What Claude was refused, and the choice: Allow for this session (`session.allow`), Always Allow
 * (`session.allow_always`, hidden when the Mac doesn't know it) or Dismiss (`session.dismiss_denials`),
 * which leaves it as it is so the session no longer waits on the user. A refusal stays through the user's replies
 * until one of them, so the card shows whatever the Mac says is refused. [onDone] gets whether it was dismissed.
 */
@Composable
private fun PermissionCard(session: String, denials: List<String>, onDone: (dismissed: Boolean) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var busy by remember(session, denials) { mutableStateOf<String?>(null) }
    val brain = app.connection.hello?.brain ?: "Claude"
    val colors = statusColors(Status.NEEDS_YOU)

    fun answer(action: String) {
        busy = action
        scope.launch {
            val o = app.runAndReport(action, jsonOf("id" to session))
            busy = null
            if (o?.ok == true) onDone(action == "session.dismiss_denials")
        }
    }

    Surface(
        color = colors.container, contentColor = colors.content, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(MwIcons.Refusal, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    if (denials.isEmpty()) "$brain needs your permission to go on." else "$brain wasn't allowed to run:",
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp),
                )
            }
            denials.forEach { d ->
                Text(d, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
            val alwaysAllow = rememberAlwaysAllow()
            val outlined = ButtonDefaults.outlinedButtonColors(contentColor = colors.content)
            val outline = androidx.compose.foundation.BorderStroke(1.dp, colors.content.copy(alpha = 0.45f))
            ChipFlow(Modifier.padding(top = 6.dp)) {
                Button(enabled = busy == null, onClick = { answer("session.allow") }) { Text("Allow for this session") }
                if (alwaysAllow.offered && denials.isNotEmpty()) OutlinedButton(enabled = busy == null, colors = outlined, border = outline, onClick = {
                    busy = ToolPattern.ALLOW_ALWAYS
                    scope.launch {
                        val ok = alwaysAllow.allow(session)
                        busy = null
                        if (ok) onDone(false)
                    }
                }) { Text("Always Allow") }
                OutlinedButton(enabled = busy == null, colors = outlined, border = outline, onClick = { answer("session.dismiss_denials") }) { Text("Dismiss") }
                if (busy != null) CircularProgressIndicator(Modifier.padding(top = 10.dp).size(18.dp), strokeWidth = 2.dp)
            }
            Text("Dismiss leaves it as it is: nothing is said to $brain, and it no longer waits on you.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** The steps Claude took between two messages, in one line (the latest and how many); open it to see them all. */
@Composable
private fun StepsRow(steps: ChatRow.Steps, running: Boolean) {
    var open by rememberSaveable(steps.key) { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val count = if (steps.count == 1) "1 step" else "${steps.count} steps"
    Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                    .clickable(onClickLabel = if (open) "Hide the steps" else "Show the steps", role = Role.Button) { open = !open }
                    .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (running) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(MwIcons.AllActions, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(if (running) "Working… · $count" else count, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    if (!open) Text(steps.latest, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FoldChevron(open, tint = cs.onSurfaceVariant)
            }
            if (open) {
                Column(Modifier.padding(start = 38.dp, end = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    steps.items.forEach { item ->
                        val step = ToolSteps.step(item)
                        Text(step.title, style = MaterialTheme.typography.bodySmall)
                        step.code?.let { code ->
                            Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                                SelectionContainer {
                                    Text(code, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 8,
                                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A note from the app in the transcript (stopped, cancelled), quietly. */
@Composable
private fun QuietLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp))
}

/** What live chat said on the phone besides the replies ("Got it…", "Stopped."), quietly; the Mac doesn't have it. */
@Composable
private fun PhoneNote(text: String) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(MwIcons.Phone, contentDescription = "Said by the phone", tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 6.dp))
    }
}

/** How many messages wait for the turn under way, above the message box. */
@Composable
private fun QueuedLine(count: Int) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(MwIcons.Thinking, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Text(
            if (count == 1) "1 waiting: it gets to it when it's done" else "$count waiting: it gets to them when it's done",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 6.dp),
        )
    }
}

/**
 * A message of the user's, on the right, never wider than [MessageTimes.MINE_WIDTH] of the chat so the space on its
 * left tells it from the replies: said out loud (a microphone), on its way, waiting for the Mac's copy, or not sent,
 * to try again. One written in the session's terminal or Claude desktop app says so under it.
 */
@Composable
private fun UserMessage(item: ChatItem, time: String?, onResend: (Long) -> Unit, onDiscard: (Long) -> Unit, flyFrom: Float = 0f) {
    val cs = MaterialTheme.colorScheme
    val waiting = item.pending && !item.failed
    Column(Modifier.fillMaxWidth().flyInFromOverlay(flyFrom > 0f, flyFrom), horizontalAlignment = Alignment.End) {
        Box(Modifier.fillMaxWidth(MessageTimes.MINE_WIDTH), contentAlignment = BiasAlignment(1f, 0f)) {
            Surface(color = if (item.failed) cs.errorContainer else cs.primaryContainer, shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = if (item.failed) 2.dp else 8.dp)) {
                    val tone = if (waiting && !item.delivered) cs.onSurfaceVariant else Color.Unspecified
                    val parts = remember(item.body) { if (PastedText.hasPastes(item.body)) PastedText.segments(item.body) else null }
                    if (parts == null) {
                        SelectionContainer {
                            Text(withCommand(item.body, cs.primary), style = MaterialTheme.typography.bodyMedium, color = tone)
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            parts.forEachIndexed { i, part ->
                                when (part) {
                                    is PastedText.Segment.Typed -> SelectionContainer {
                                        Text(if (i == 0) withCommand(part.text, cs.primary) else markdownish(part.text),
                                            style = MaterialTheme.typography.bodyMedium, color = tone)
                                    }
                                    is PastedText.Segment.Pasted -> PastedBlock(part)
                                }
                            }
                        }
                    }
                    val conn by LocalApp.current.connection.state.collectAsState()
                    val status = when {
                        item.failed -> "Not sent"
                        item.pending && item.delivered -> "Waiting…"
                        item.pending && conn !is ConnectionState.Connected -> "Sends when connected"
                        item.pending -> "Sending…"
                        else -> null
                    }
                    if (item.spoken || status != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                            if (item.spoken) Icon(MwIcons.Mic, contentDescription = "Said out loud", modifier = Modifier.size(14.dp))
                            status?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = if (item.spoken) 4.dp else 0.dp))
                            }
                        }
                    }
                    val key = item.key
                    if (item.failed && key != null) {
                        val colors = ButtonDefaults.textButtonColors(contentColor = cs.onErrorContainer)
                        ChipFlow {
                            TextButton(onClick = { onResend(key) }, colors = colors) { Text("Try again") }
                            TextButton(onClick = { onDiscard(key) }, colors = colors) { Text("Remove") }
                        }
                    }
                }
            }
        }
        item.from?.takeIf { item.outside }?.let { from ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp, end = 4.dp)) {
                Icon(MessageTimes.outsideIcon(from.name), contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Text("From ${from.name}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp))
            }
        }
        MessageTime(time, end = true)
    }
}

/**
 * A text pasted into a message, where it was pasted: collapsed, a pill with the paste icon, "Pasted text · n lines"
 * and its first line faded; tapped, the whole text in a quiet inset block that wraps (its own scroll past about 20
 * lines) with Collapse and Copy.
 */
@Composable
private fun PastedBlock(part: PastedText.Segment.Pasted) {
    val cs = MaterialTheme.colorScheme
    var open by rememberSaveable(part.text) { mutableStateOf(false) }
    val label = PastedText.label(part.lines)
    val shape = RoundedCornerShape(12.dp)
    val inset = cs.onPrimaryContainer.copy(alpha = 0.07f)
    val edge = cs.onPrimaryContainer.copy(alpha = 0.12f)
    Column(Modifier.fillMaxWidth().clip(shape).background(inset).border(1.dp, edge, shape).animateContentSize(tween(220))) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Collapse the pasted text" else "Show the pasted text") { open = !open }
                .heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MwIcons.Copy, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer, maxLines = 1)
                if (!open) {
                    val first = part.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                    if (first.isNotEmpty()) Text(first, style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer.copy(alpha = 0.6f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(if (open) MwIcons.ChevronUp else MwIcons.ChevronDown, contentDescription = null, tint = cs.onPrimaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp))
        }
        if (open) {
            val clipboard = LocalClipboardManager.current
            HorizontalDivider(color = edge)
            SelectionContainer(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(part.text, style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(part.text)) }) {
                    Icon(MwIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Copy", modifier = Modifier.padding(start = 6.dp))
                }
                TextButton(onClick = { open = false }) {
                    Icon(MwIcons.ChevronUp, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Collapse", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

/** When a message was written, small and quiet under it, on its side. */
@Composable
private fun MessageTime(time: String?, end: Boolean) {
    if (time == null) return
    Text(
        time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = if (end) TextAlign.End else TextAlign.Start,
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, start = 4.dp, end = 4.dp),
    )
}

/** Where a new day starts in the conversation. */
@Composable
private fun DaySeparator(title: String) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = cs.outlineVariant)
        Text(title, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp).semantics { heading() })
        HorizontalDivider(Modifier.weight(1f), color = cs.outlineVariant)
    }
}

/** The phone's clock settings for message times. */
@Composable
fun rememberChatTime(): ChatTime {
    val context = LocalContext.current
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    return remember(is24) { ChatTime(is24Hour = is24) }
}

private fun senderIcon(kind: String): ImageVector = when (kind) {
    "overview" -> MwIcons.Work
    "app" -> MwIcons.Reminders
    "factory" -> MwIcons.Factory
    "voice" -> MwIcons.Voice
    "cli" -> MwIcons.OutsideSessions
    "person" -> MwIcons.Person
    else -> MwIcons.Sessions
}

/**
 * A message the session got from someone other than the user (another session, the overview, MindWheel, a factory,
 * live voice, the command line, a person): on the left like a reply, in a colour of its own, with an icon for the
 * kind and who sent it above it. A long one starts folded.
 */
@Composable
private fun SenderMessage(item: ChatItem, time: String? = null) {
    val from = item.from ?: return
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = Contrast.pick(
        listOf(
            cs.tertiaryContainer to cs.onTertiaryContainer,
            cs.secondaryContainer to cs.onSecondaryContainer,
            cs.surfaceContainerHighest to cs.onSurface,
        ),
        argb = { it.toArgb() },
    )
    val body = item.body.trim()
    val long = body.length > FOLD_CHARS || body.lines().size > FOLD_LINES
    var open by rememberSaveable(body) { mutableStateOf(!long) }
    val shown = if (open) body else body.lines().take(FOLD_LINES / 2).joinToString("\n").take(FOLD_CHARS / 2).trimEnd() + "…"
    Column(Modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth(), contentAlignment = BiasAlignment(-1f, 0f)) {
        Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(end = 24.dp).animateContentSize()) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = if (long) 2.dp else 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(senderIcon(from.kind), contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        from.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false).padding(start = 6.dp),
                    )
                    if (item.spoken) {
                        Icon(MwIcons.Mic, contentDescription = "Said out loud", modifier = Modifier.padding(start = 6.dp).size(14.dp))
                    }
                }
                if (body.isNotEmpty()) ReplyMarkdown(shown, Modifier.padding(top = 4.dp))
                if (long) {
                    TextButton(onClick = { open = !open }, colors = ButtonDefaults.textButtonColors(contentColor = fg)) {
                        Text(if (open) "Show less" else "Show all")
                    }
                }
            }
        }
    }
    MessageTime(time, end = false)
    }
}

private const val FOLD_CHARS = 700
private const val FOLD_LINES = 14

/**
 * A reply: Markdown, with its ```choices blocks as buttons when [onChoose] is given (the latest reply, while the
 * session waits for the user); otherwise the options are listed as plain text. A ```capture block's pages are buttons
 * that open them to share with MindWheel ([onCapture]); without it, links.
 */
@Composable
private fun AssistantMessage(
    text: String, onChoose: ((String) -> Unit)?, onDismiss: (() -> Unit)? = null, onLink: ((String) -> Unit)? = null,
    onCapture: ((String) -> Unit)? = null,
) {
    val parts = remember(text) { ReplyParts.parse(text) }
    val trailing = remember(text) { ReplyParts.trailing(text) }
    // A yes-or-no question asked in prose still gets its two buttons; the message box takes any other answer.
    val yesNo = remember(text) { dk.langkilde.mindwheel.remote.Answers.yesNo(text)?.let { o -> ReplyPart.Choices(false, o.map { ChoiceOption(it, false) }) } }
    val linkColor = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth(), contentAlignment = BiasAlignment(-1f, 0f)) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(end = 24.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(
                    Modifier.weight(1f, fill = false).animateContentSize(calmSpring(IntSize(1, 1)))
                        .padding(start = 12.dp, end = if (onDismiss != null) 0.dp else 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    parts.forEach { part ->
                        when (part) {
                            is ReplyPart.Text -> ReplyMarkdown(part.markdown, onLink = onLink, linkColor = linkColor)
                            is ReplyPart.Choices -> if (onChoose != null && part == trailing) ChoiceButtons(part, onChoose) else ChoiceList(part)
                            is ReplyPart.Capture -> if (onCapture != null) part.urls.forEach { CaptureButton(it) { onCapture(it) } }
                                else Text(markdownish(part.urls.joinToString("\n"), onLink, linkColor), style = MaterialTheme.typography.bodyMedium)
                            is ReplyPart.Meters -> MetersCard(part.meters)
                        }
                    }
                    if (onChoose != null && trailing == null) yesNo?.let { ChoiceButtons(it, onChoose) }
                }
                if (onDismiss != null) DismissQuestionButton(true, onDismiss = onDismiss)
            }
        }
    }
}

/** A ```meters block: each amount as a bar, with its label, the amount as written, and what it says beside it. */
@Composable
private fun MetersCard(meters: List<Meter>) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            meters.forEach { m ->
                val tint = if (m.fraction >= 0.9) cs.error else cs.primary
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(markdownish(m.label), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
                        Text(m.amount, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = tint, modifier = Modifier.padding(start = 8.dp))
                    }
                    LinearProgressIndicator(
                        progress = { m.fraction.toFloat() }, color = tint, trackColor = cs.onSurface.copy(alpha = 0.12f),
                        drawStopIndicator = {}, gapSize = 0.dp,
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                    )
                    m.detail?.let { Text(markdownish(it), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
                }
            }
        }
    }
}

/** A page the reply asks the user to open where they are signed in, and share with the session. */
@Composable
private fun CaptureButton(url: String, onOpen: () -> Unit) {
    OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Icon(MwIcons.Research, contentDescription = null, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text("Open and share with MindWheel")
            Text(url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
    }
}

/** A session that tried to archive itself without the user's word: nothing is archived until they say so. */
@Composable
private fun ArchiveAskCard(enabled: Boolean, onAnswer: (Boolean) -> Unit) {
    val colors = statusColors(Status.NEEDS_YOU)
    Surface(color = colors.container, contentColor = colors.content, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("Archive this session?", style = MaterialTheme.typography.titleSmall)
            Text("It thinks its work is done. Nothing is archived until you say so.", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 2.dp))
            ChipFlow(Modifier.padding(top = 8.dp)) {
                Button(enabled = enabled, onClick = { onAnswer(true) }) { Text("Archive") }
                OutlinedButton(enabled = enabled, onClick = { onAnswer(false) }) { Text("Keep it open") }
            }
        }
    }
}

/** A session asks to have folders trusted in Claude Code (`claude --bg` refuses the others): one tap answers. */
@Composable
private fun TrustAskCard(ask: TrustAsk, enabled: Boolean, onAnswer: (Boolean) -> Unit) {
    val colors = statusColors(Status.NEEDS_YOU)
    Surface(color = colors.container, contentColor = colors.content, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(ask.title, style = MaterialTheme.typography.titleSmall)
            SelectionContainer {
                Column(Modifier.padding(top = 2.dp)) {
                    ask.folders.forEach { f ->
                        Text(TrustAsk.tilde(f), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
            Text(ask.caption, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
            ChipFlow(Modifier.padding(top = 8.dp)) {
                Button(enabled = enabled, onClick = { onAnswer(true) }) { Text("Trust") }
                OutlinedButton(enabled = enabled, onClick = { onAnswer(false) }) { Text("Not Now") }
            }
        }
    }
}

/**
 * The session works in [folder], a repository that isn't a project in MindWheel (`foreignFolder`): add it as a project,
 * also to the scope picked on the phone, or not (`session.folder`). [onDone] runs once the Mac took the answer.
 */
@Composable
private fun ForeignFolderCard(session: String, folder: String, onDone: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val scopeId = rememberCurrentScope()
    val scopeTitle = app.connection.hello?.scopes?.firstOrNull { it.id == scopeId }?.title ?: scopeId
    var busy by remember(session, folder) { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme

    fun answer(choice: FolderAnswer) {
        busy = true
        scope.launch {
            val o = app.runAndReport("session.folder", choice.params(session))
            busy = false
            if (o?.ok == true) {
                if (choice.add) app.show(o.speech.ifBlank { "Added ${FolderAnswer.name(folder)} as a project." })
                onDone()
            }
        }
    }

    Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(MwIcons.Projects, contentDescription = null, modifier = Modifier.padding(top = 1.dp).size(18.dp))
                Text(
                    "This session works in ${TrustAsk.tilde(folder)}, which isn't a project in MindWheel.",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp),
                )
            }
            ChipFlow(Modifier.padding(top = 8.dp)) {
                Button(enabled = !busy, onClick = { answer(FolderAnswer.AddAsProject) }) { Text("Add as a Project") }
                if (scopeId != null) {
                    OutlinedButton(enabled = !busy, onClick = { answer(FolderAnswer.AddTo(scopeId)) }) { Text("Add to $scopeTitle") }
                }
                OutlinedButton(enabled = !busy, onClick = { answer(FolderAnswer.NotNow) }) { Text("Not Now") }
                OutlinedButton(enabled = !busy, onClick = { answer(FolderAnswer.Never) }) { Text("Never for This Folder") }
                if (busy) CircularProgressIndicator(Modifier.padding(top = 10.dp).size(18.dp), strokeWidth = 2.dp)
            }
        }
    }
}

/** A question the user dismissed: kept in the conversation, small and greyed out, so it doesn't take focus. */
@Composable
private fun DismissedQuestion(text: String) {
    val condensed = remember(text) { ReplyParts.condensed(text) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics(mergeDescendants = true) {}) {
        Text("You dismissed this question", style = MaterialTheme.typography.labelSmall, color = quiet)
        Text(condensed, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 6,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** Options to answer with, as buttons that wrap whole; the recommended one stands out. Several picks: tick, then send. */
@Composable
private fun ChoiceButtons(choices: ReplyPart.Choices, onChoose: (String) -> Unit) {
    val options = if (choices.strategies && choices.options.none { it.label.equals("No strategy", true) }) {
        choices.options + ChoiceOption("No strategy", false)
    } else choices.options
    var picked by remember(choices) { mutableStateOf(listOf<ChoiceOption>()) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ChipFlow {
            options.forEach { o ->
                val on = o in picked
                val label: @Composable () -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (choices.multi) {
                            Icon(if (on) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank, contentDescription = null,
                                modifier = Modifier.padding(end = 6.dp).size(18.dp))
                        }
                        Column {
                            Text(o.label)
                            if (o.recommended) Text("Recommended", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                val click = {
                    if (choices.multi) picked = if (on) picked - o else picked + o
                    else onChoose(ReplyParts.answer(choices, listOf(o)))
                }
                if (o.recommended || on) Button(onClick = click) { label() } else OutlinedButton(onClick = click) { label() }
            }
        }
        if (choices.multi) {
            Button(enabled = picked.isNotEmpty(), onClick = { onChoose(ReplyParts.answer(choices, options.filter { it in picked })) }) {
                Text(if (picked.isEmpty()) "Pick one or more" else "Send ${picked.size} picked")
            }
        }
        Text("Or write your own answer below.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Options of an earlier reply, or of one that no longer waits: as they were offered, not to tap. */
@Composable
private fun ChoiceList(choices: ReplyPart.Choices) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        choices.options.forEach { o ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.RadioButtonUnchecked, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp))
                Text(o.label + if (o.recommended) " (recommended)" else "", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
fun ChatBubble(m: ChatItem) = ChatBubble(m.role, m.body, m.pending)

/** A plain message bubble: the user's on the right, anything else on the left; [label] under it (else "Sending…" while [pending]). */
@Composable
fun ChatBubble(role: String, text: String, pending: Boolean = false, label: String? = null, modifier: Modifier = Modifier) {
    val mine = role == "user"
    val quiet = role == "status" || role == "tool"
    val color = when {
        mine -> MaterialTheme.colorScheme.primaryContainer
        role == "error" -> MaterialTheme.colorScheme.errorContainer
        quiet -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Box(modifier.fillMaxWidth(), contentAlignment = if (mine) BiasAlignment(1f, 0f) else BiasAlignment(-1f, 0f)) {
        Surface(
            color = color, shape = RoundedCornerShape(14.dp),
            modifier = if (mine) Modifier.fillMaxWidth(MessageTimes.MINE_WIDTH).wrapContentWidth(Alignment.End) else Modifier.padding(end = 24.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (role == "assistant" && !pending) ReplyMarkdown(text)
                else SelectionContainer {
                    Text(
                        if (quiet) AnnotatedString(text) else markdownish(text),
                        style = if (quiet) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = if (pending) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                    )
                }
                (label ?: "Sending…".takeIf { pending })?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Basic Markdown for chat: headings, **bold**, `code`, and bullets; the rest stays plain text. With [onLink], links
 * (Markdown links and images, `<…>` and bare http(s) URLs) show as their text in [linkColor] and call it when tapped.
 */
/** The message as [markdownish] draws it, with a slash command it starts with marked as the skill or command it runs. */
fun withCommand(text: String, tint: Color): AnnotatedString {
    val (command, rest) = SlashCommand.leading(text) ?: return markdownish(text)
    return buildAnnotatedString {
        withStyle(SpanStyle(color = tint, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, background = tint.copy(alpha = 0.14f))) {
            append(command)
        }
        append(markdownish(rest))
    }
}

fun markdownish(text: String, onLink: ((String) -> Unit)? = null, linkColor: Color = Color.Unspecified): AnnotatedString = buildAnnotatedString {
    val lines = text.lines()
    var inCode = false
    lines.forEachIndexed { i, raw ->
        if (raw.trimStart().startsWith("```")) {
            inCode = !inCode
            return@forEachIndexed
        }
        if (inCode) {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(raw) }
        } else {
            var line = raw
            val heading = Regex("^#{1,6}\\s+").find(line)
            if (heading != null) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(line.removeRange(heading.range), onLink, linkColor) }
            } else {
                Regex("^(\\s*)[-*]\\s+").find(line)?.let { m -> line = m.groupValues[1] + "• " + line.substring(m.range.last + 1) }
                inline(line, onLink, linkColor)
            }
        }
        if (i < lines.lastIndex) append('\n')
    }
}

private val inlineLinks = Regex(
    "(!?)\\[([^\\]]*)\\]\\(\\s*<?([^)\\s>]+)>?(?:\\s+\"[^\"]*\")?\\s*\\)|\\*\\*(.+?)\\*\\*|`([^`]+)`|<(https?://[^>\\s]+)>|(https?://[^\\s<>\"'`\\[\\]{}|\\\\^]+)",
    RegexOption.IGNORE_CASE,
)

private fun AnnotatedString.Builder.inline(s: String, onLink: ((String) -> Unit)? = null, linkColor: Color = Color.Unspecified) {
    val pattern = if (onLink == null) Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`") else inlineLinks
    fun link(url: String, shown: String, code: Boolean = false) {
        val style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline, fontFamily = if (code) FontFamily.Monospace else null)
        withLink(LinkAnnotation.Clickable(url, TextLinkStyles(style)) { onLink?.invoke(url) }) { append(shown) }
    }
    var at = 0
    for (m in pattern.findAll(s)) {
        if (m.range.first < at) continue
        append(s.substring(at, m.range.first))
        at = m.range.last + 1
        val g = m.groupValues
        if (onLink == null) {
            if (m.groups[1] != null) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[1]) }
            else withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(g[2]) }
            continue
        }
        when {
            m.groups[3] != null -> {
                val url = g[3]
                val shown = g[2].replace("**", "").replace("`", "").ifBlank { ReplyLinks.fallbackTitle(url) }
                if (ReplyLinks.isWebUrl(url)) link(url, shown) else append(shown)
            }
            m.groups[4] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(g[4], onLink, linkColor) }
            m.groups[5] != null -> {
                val code = g[5].trim()
                if (ReplyLinks.isWebUrl(code) && code.none { it.isWhitespace() }) link(code, g[5], code = true)
                else withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(g[5]) }
            }
            m.groups[6] != null -> link(g[6], g[6])
            else -> {
                val url = ReplyLinks.cleanUrl(g[7])
                link(url, url)
                at = m.range.first + url.length
            }
        }
    }
    append(s.substring(at))
}
