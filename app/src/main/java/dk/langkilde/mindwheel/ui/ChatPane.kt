package dk.langkilde.mindwheel.ui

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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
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
        if (ok) { d.listening = true; recognizer.start(Locale.getDefault()) } else app.problem("MindWheel needs the microphone for dictation.")
    }
    d.startFn = {
        when {
            app.voice.ui.value.active || app.liveChat.active -> app.problem("End the conversation first: both need the microphone.")
            app.meeting.isLive -> app.problem("A meeting is recording on the phone: it has the microphone.")
            context.hasPermission(Manifest.permission.RECORD_AUDIO) -> { d.listening = true; recognizer.start(Locale.getDefault()) }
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
 * sent, put back in the box (then [onGivenBack]). A long paste doesn't fill the box: it shows above it as a chip and
 * goes after what was typed ([PastedText]); [onSend] gets the message and, with pastes, what the conversation shows
 * instead (`display`), else null.
 */
@Composable
fun Composer(
    onSend: (text: String, display: String?) -> Unit,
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
    var pastes by rememberSaveable(draftKey) { mutableStateOf(listOf<String>()) }
    LaunchedEffect(giveBack) {
        val back = giveBack ?: return@LaunchedEffect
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
        if (pastes.isNotEmpty()) PastedChips(pastes) { i -> pastes = pastes.filterIndexed { k, _ -> k != i } }
        ComposerRow(
            draft,
            setDraft = { v ->
                val taken = PastedText.takeLongInsert(draft.text, v.text)
                if (taken != null) pastes = pastes + taken.second else draft = v
            },
            placeholder,
            canSend = draft.text.isNotBlank() || pastes.isNotEmpty(),
            onSend = {
                val message = PastedText.message(draft.text, pastes)
                val display = if (pastes.isEmpty()) null else PastedText.display(draft.text, pastes)
                draft = TextFieldValue("")
                pastes = emptyList()
                if (message.isNotEmpty()) onSend(message, display)
            },
            liveHere, onLive, onEndLive, locked = lock != null, canLive = canLive,
        )
    }
}

/** The long texts pasted into the message box, one chip each, wrapping whole: a tap shows the text, the cross removes it. */
@Composable
private fun PastedChips(pastes: List<String>, onRemove: (Int) -> Unit) {
    var shown by remember { mutableStateOf<Int?>(null) }
    val cs = MaterialTheme.colorScheme
    ChipFlow(Modifier.padding(top = 6.dp)) {
        pastes.forEachIndexed { i, text ->
            val label = PastedText.label(text)
            Surface(shape = RoundedCornerShape(10.dp), color = cs.surfaceContainerHigh) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.clickable(onClickLabel = "Show the pasted text") { shown = i }
                            .heightIn(min = 40.dp).padding(start = 10.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
                        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
                    }
                    IconButton(onClick = { if (shown == i) shown = null; onRemove(i) }) {
                        Icon(Icons.Default.Close, contentDescription = "Remove $label", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
    shown?.let { i ->
        val text = pastes.getOrNull(i) ?: return@let
        AlertDialog(
            onDismissRequest = { shown = null },
            title = { Text(PastedText.label(text)) },
            text = {
                SelectionContainer {
                    Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = { TextButton(onClick = { shown = null }) { Text("Close") } },
            dismissButton = { TextButton(onClick = { shown = null; onRemove(i) }) { Text("Remove") } },
        )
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
        )
        val button = when {
            canSend || !canLive -> 0
            liveHere -> 1
            else -> 2
        }
        Crossfade(button, Modifier.padding(start = 6.dp), animationSpec = tween(180), label = "composer") { b ->
            when (b) {
                0 -> FilledIconButton(enabled = !locked && canSend, onClick = onSend) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send") }
                1 -> FilledIconButton(
                    onClick = onEndLive,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Icon(Icons.Default.Stop, contentDescription = "End live chat") }
                else -> FilledTonalIconButton(enabled = !locked, onClick = onLive) { Icon(Icons.Default.GraphicEq, contentDescription = "Talk live") }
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

private enum class LiveShow { STARTING, HEARD, LISTENING, THINKING, WORKING, SPEAKING, PAUSED }

/** What the user must see at once: their own words, a reply being read, and listening once it has started. */
private fun liveAtOnce(shown: LiveShow, next: LiveShow) =
    next == LiveShow.HEARD || next == LiveShow.SPEAKING || (next == LiveShow.LISTENING && shown == LiveShow.STARTING)

/**
 * Live chat inside the conversation: what is heard so far shows as the next message of yours, with "Listening…";
 * once sent it is in the chat like a typed message. While the session works or a reply is read out, a quiet line
 * says how to stop it. A problem shows as a notice. Ending live chat is the message box's stop button. Each state
 * fades into the next in a place of its own, and one that lasts only a moment doesn't show.
 */
@Composable
fun LiveTurn(live: LiveChat, ui: LiveUi) {
    val cs = MaterialTheme.colorScheme
    val heard = listOf(ui.draft, ui.partial).filter { it.isNotBlank() }.joinToString(" ")
    val now = when {
        heard.isNotEmpty() -> LiveShow.HEARD
        ui.phase == LivePhase.SPEAKING -> LiveShow.SPEAKING
        ui.phase == LivePhase.PAUSED -> LiveShow.PAUSED
        ui.working -> LiveShow.WORKING
        ui.phase == LivePhase.LISTENING -> LiveShow.LISTENING
        else -> LiveShow.STARTING
    }
    val show = rememberSteady(now, atOnce = ::liveAtOnce)
    val words = rememberLast(heard.takeIf { it.isNotEmpty() }).orEmpty()
    Column(Modifier.fillMaxWidth()) {
        LiveNotice(ui.notice) { live.dismissNotice() }
        LiveArea(show) { s ->
            when (s) {
                LiveShow.HEARD -> HeardBubble(words) {
                    ChipFlow {
                        LiveLabel(if (ui.partial.isBlank()) "Sends when you pause" else "Listening…", cs.onPrimaryContainer)
                        TextButton(onClick = { live.sendHeard() }) { Text("Send now") }
                        FadeSlot(ui.draft.isNotEmpty()) { on -> TextButton(enabled = on, onClick = { live.clearHeard() }) { Text("Clear") } }
                    }
                }
                LiveShow.SPEAKING -> LiveLine("Reading the reply. Talk to interrupt.", "Stop reading") { live.stopSpeaking() }
                LiveShow.PAUSED -> LiveLine("Paused while another app has the audio.", "Resume") { live.resume() }
                LiveShow.WORKING, LiveShow.THINKING ->
                    LiveLine("It's working. Say “stop” to stop it; what else you say waits until it's done.", "Stop") { live.stopWork() }
                LiveShow.LISTENING -> Box(Modifier.fillMaxWidth(), contentAlignment = BiasAlignment(1f, 0f)) {
                    LiveLabel("Listening… · ${VoiceConfig.ON_PHONE}", cs.primary)
                }
                LiveShow.STARTING -> LiveLine("Starting…")
            }
        }
    }
}

/**
 * Live voice in the session through the Mac's voice API: only what is being said right now, since the Mac writes
 * what was said into the session's transcript. What the voice model hears shows as your next message with
 * "Listening…", what it says as its reply so far, then a line for the state. With [showSaid] (no session yet, or a
 * Mac that doesn't write live voice into the transcript) what was said shows here too. States that last only a
 * moment (the voice API bounces between them) don't show.
 */
@Composable
fun ApiLiveTurn(voice: VoiceConversation, ui: VoiceUi, showSaid: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    val kind = PhaseDisplay.kind(ui.phase)
    val speaking = ui.speaking.takeIf { !ui.starting }
    val now = when {
        ui.starting -> LiveShow.STARTING
        ui.partial.isNotBlank() -> LiveShow.HEARD
        ui.paused -> LiveShow.PAUSED
        kind == PhaseDisplay.Kind.SPEAKING || speaking != null -> LiveShow.SPEAKING
        kind == PhaseDisplay.Kind.THINKING -> LiveShow.THINKING
        else -> LiveShow.LISTENING
    }
    val show = rememberSteady(now, atOnce = ::liveAtOnce)
    val words = rememberLast(ui.partial.takeIf { it.isNotBlank() }).orEmpty()
    val said = rememberLast(speaking).orEmpty()
    Column(Modifier.fillMaxWidth()) {
        LiveNotice(ui.notice) { voice.dismissNotice() }
        if (showSaid) {
            ui.bubbles.filter { it.final && (it.role == "user" || it.role.startsWith("assistant")) }.forEach { b ->
                ChatBubble(if (b.role == "user") "user" else "assistant", b.text, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
        AnimatedVisibility(speaking != null, enter = CalmEnter, exit = CalmExit) {
            ChatBubble("assistant", said, label = "Speaking…", modifier = Modifier.padding(bottom = 8.dp))
        }
        LiveArea(show) { s ->
            when (s) {
                LiveShow.STARTING -> LiveLine("Starting ${ui.engineLabel.takeIf { it.isNotBlank() } ?: "the voice"}…")
                LiveShow.HEARD -> HeardBubble(words) { LiveLabel("Listening…", cs.onPrimaryContainer) }
                LiveShow.SPEAKING -> LiveLine("Speaking. Talk to interrupt.", "Stop") { voice.stopSpeaking() }
                LiveShow.THINKING, LiveShow.WORKING -> LiveLine("Thinking…")
                LiveShow.PAUSED -> LiveLine("Paused while another app has the audio.")
                LiveShow.LISTENING -> Box(Modifier.fillMaxWidth(), contentAlignment = BiasAlignment(1f, 0f)) {
                    LiveLabel("Listening… · ${ui.engineLabel}", cs.primary)
                }
            }
        }
    }
}

/** A live state's place: never shorter than one line, each state fading into the next, its height changing calmly. */
@Composable
private fun LiveArea(show: LiveShow, content: @Composable (LiveShow) -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).animateContentSize(tween(240))) {
        Crossfade(show, animationSpec = tween(220), label = "live") { content(it) }
    }
}

@Composable
private fun LiveNotice(notice: String?, onDismiss: () -> Unit) {
    val text = rememberLast(notice)
    AnimatedVisibility(notice != null, enter = CalmEnter, exit = CalmExit) {
        text?.let { NoticeBar(it, Modifier.padding(bottom = 4.dp), error = true, onDismiss = onDismiss) }
    }
}

/** What is heard so far, drawn exactly as the message it becomes, so nothing jumps when it is sent. */
@Composable
private fun HeardBubble(text: String, below: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = BiasAlignment(1f, 0f)) {
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(start = 40.dp)) {
            Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 2.dp)) {
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
                below()
            }
        }
    }
}

@Composable
private fun LiveLabel(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 40.dp).padding(end = 8.dp)) {
        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun LiveLine(text: String, action: String? = null, onAction: () -> Unit = {}) {
    ChipFlow(Modifier.fillMaxWidth()) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.heightIn(min = 40.dp).wrapContentHeight(Alignment.CenterVertically))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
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
    var giveBack by remember(id) { mutableStateOf<String?>(null) }
    val listState = remember(id) { LazyListState() }
    var answered by remember(id) { mutableStateOf<SessionAsk?>(null) }
    val openOutside = rememberBrowserOpener()
    val openLink = rememberLinkOpener()

    fun send(text: String, display: String? = null) {
        val asked = log.session?.let(SessionInfo::parse)?.asks
        if (asked != null) answered = asked
        scope.launch {
            try {
                chat.send(text, display = display)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (asked != null) answered = null
                giveBack = text
                app.notSent(e)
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
                app.notSent(e)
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
                app.notSent(e)
            }
        }
    }

    var trustBusy by remember(id) { mutableStateOf(false) }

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
                app.call("session.retry", jsonOf("id" to id))
                chat.fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                retriedAt = null
                if (e is RemoteException && e.isUnknownMethod) app.problem("Update MindWheel on the Mac to try again here.")
                else app.notSent(e)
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
                app.notSent(e)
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
    val retryOffer = remember(chat, version) {
        RetryOffer.of(items, canRetry = session?.canRetry == true, connectionLost = session?.connectionLost == true, busy = busy)
    }
    val queued = remember(chat, version) { log.queued }
    val voiceWritten = app.connection.hello?.writesLiveVoice == true ||
        remember(chat, version) { items.any { it.spoken || it.from?.kind == "voice" } }
    val loaded = chat.loaded
    val problem = chat.problem
    val lastIsSteps = rows.lastOrNull() is ChatRow.Steps
    // Opening a session lands at the end at once; only what arrives afterwards glides into view.
    var shownCount by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(items.size, busy) {
        if (items.isEmpty()) return@LaunchedEffect
        // The list may not have laid the new rows out yet; past the end lands on the last one.
        val last = maxOf(listState.layoutInfo.totalItemsCount - 1, rows.size + 8)
        if (shownCount == 0 || items.size - shownCount > 2) listState.scrollToItem(last)
        else listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        shownCount = items.size
    }
    val voiceUi by app.voice.ui.collectAsState()
    val apiHere = (voiceUi.active || voiceUi.starting) && voiceUi.session == id
    val liveHere = (live.active && live.session == id) || apiHere
    val liveHeard = live.draft.isNotEmpty() || live.partial.isNotEmpty() || voiceUi.partial.isNotEmpty()
    LaunchedEffect(liveHere) {
        if (liveHere) listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
    }
    // Rows still settle after opening (pictures, cards below the last reply): stay at the end until they have.
    var settling by remember(id) { mutableStateOf(true) }
    LaunchedEffect(id, loaded) { if (loaded) { delay(2_500); settling = false } }
    StickToEnd(listState, enabled = liveHere || settling)
    val asks = session?.asks?.takeIf { it != answered && it != askDismissed && !log.busy }
    val shownAsk = rememberLast(asks)

    val keeping = remember(version) { log.session.text("keeping") }

    Column(modifier.fillMaxSize()) {
        IncognitoLine(keeping)
        session?.progress?.let { SessionProgressBar(it, working = busy, key = id) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "head") { Column(Modifier.fillMaxWidth()) { header(session) } }
            if (!loaded) item(key = "loading") { SkeletonRows(3) }
            else if (items.isEmpty()) item(key = "empty") { ListEmptyState(emptyText) }
            items(rows, key = { it.key }) { row ->
                when (row) {
                    is ChatRow.Steps -> StepsRow(row, running = busy && row == rows.last())
                    is ChatRow.Message -> {
                        val item = row.item
                        when {
                            item.local -> PhoneNote(item.text)
                            retryOffer != null && row.index == retryOffer.index -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ChatBubble(item)
                                RetryLine(retryOffer, retrying = retriedAt == version, onRetry = ::retry)
                            }
                            item.from != null -> SenderMessage(item)
                            item.role == "assistant" && (item.dismissed || row.index == dismissedAt) -> DismissedQuestion(item.text)
                            item.role == "assistant" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val showLinks: (Int) -> Unit = { start -> openScreen(Screen.LinkViewer(id, item.text.hashCode(), start)) }
                                val answerable = row.index == active && !locked
                                val p = remember(item) { ReplyParts.previewsOf(item) }
                                if (p is ReplyPreviews.Slideshow) PreviewsCard(p.previews) { openScreen(previewScreen(p.previews)) }
                                AssistantMessage(item.text, if (answerable) { t: String -> send(t) } else null,
                                    onDismiss = if (row.index == waiting && !locked) ({ dismissQuestion(row.index, null) }) else null, onLink = { url ->
                                    val at = ReplyLinks.of(item.text).links.indexOfFirst { it.url == url }
                                    if (at >= 0) openLink(url) { showLinks(at) } else openOutside(url)
                                }, onCapture = { url -> openScreen(Screen.Capture(id, url)) })
                                if (p is ReplyPreviews.Links) LinkPreviewsCard(p.links, p.files) { i -> openLink(p.links[i].url) { showLinks(i) } }
                            }
                            item.role == "status" -> QuietLine(item.text)
                            item.role == "limit" -> LimitLine(item.text)
                            item.role == "user" -> UserMessage(item, onResend = ::resend, onDiscard = chat::discard)
                            else -> ChatBubble(item)
                        }
                    }
                }
            }
            if (suggestions.isNotEmpty()) {
                item(key = "suggestions") { SuggestionCards(suggestions, onChanged = { scope.launch { chat.fetch() } }) }
            }
            if (apiHere) item(key = "live") { ApiLiveTurn(app.voice, voiceUi, showSaid = !voiceWritten) }
            else if (liveHere) item(key = "live") { LiveTurn(app.liveChat, live) }
            if (busy && !lastIsSteps) {
                item(key = "working") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Working…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        problem?.let { ErrorState(it, onRetry = { scope.launch { chat.fetch() } }, compact = true) }
        val background = session?.background != null
        if (log.state == "blocked" && !busy && !background) PermissionCard(id, log.denials)
        val asksArchive = session?.asksArchive == true && !archiveAnswered && !log.busy
        AnimatedVisibility(asksArchive, enter = CalmEnter, exit = CalmExit) {
            ArchiveAskCard(enabled = !locked, onAnswer = ::answerArchive)
        }
        session?.trustAsk?.let { TrustAskCard(it, enabled = !trustBusy, onAnswer = ::answerTrust) }
        AnimatedVisibility(asks != null, enter = CalmEnter, exit = CalmExit) {
            shownAsk?.let { a ->
                AskCard(a, enabled = !locked && asks != null, onAnswer = { send(it) },
                    onDismiss = { dismissQuestion(active, a) })
            }
        }
        if (queued > 0) QueuedLine(queued)
        if (background) BackgroundSessionCard(id, state = session?.state?.ifEmpty { null } ?: log.state,
            prompt = session?.background?.prompt, onChanged = { scope.launch { chat.fetch() } })
        Composer(
            placeholder = placeholder, draftKey = id, slash = SlashSource(id, null),
            onSend = { text, display -> send(text, display) },
            liveHere = liveHere,
            onLive = { startLive { app.startLive(id) } },
            onEndLive = { app.endLive() },
            giveBack = giveBack,
            onGivenBack = { giveBack = null },
            // Live voice runs MindWheel's own chat; Claude Code runs a background session, so only typed messages go.
            canLive = !background,
        )
    }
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
                    Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.padding(top = 1.dp).size(16.dp))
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
                    Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.padding(top = 2.dp).size(18.dp))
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
private fun AskCard(ask: SessionAsk, enabled: Boolean, onAnswer: (String) -> Unit, onDismiss: (() -> Unit)? = null) {
    val colors = statusColors(Status.NEEDS_YOU)
    Surface(
        color = colors.container, contentColor = colors.content, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).heightAtMost(0.45f),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.QuestionAnswer, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("It asks the overview, and you can answer", style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 8.dp).weight(1f))
                if (onDismiss != null) DismissQuestionButton(enabled, onDismiss = onDismiss)
            }
            SelectionContainer {
                Text(markdownish(ask.question), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
            }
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

/** Claude was refused a tool and waits: what it wanted, and Allow for this session (the `session.allow` action). */
@Composable
private fun PermissionCard(session: String, denials: List<String>) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var busy by remember(session, denials) { mutableStateOf(false) }
    val brain = app.connection.hello?.brain ?: "Claude"
    val colors = statusColors(Status.NEEDS_YOU)
    Surface(
        color = colors.container, contentColor = colors.content, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PanTool, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    if (denials.isEmpty()) "$brain needs your permission to go on." else "$brain wasn't allowed to run:",
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp),
                )
            }
            denials.forEach { d ->
                Text(d, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
            ChipFlow(Modifier.padding(top = 6.dp)) {
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        app.runAndReport("session.allow", jsonOf("id" to session))
                        busy = false
                    }
                }) { Text("Allow for this session") }
            }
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
                else Icon(Icons.Default.Build, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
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
        Icon(Icons.Default.PhoneAndroid, contentDescription = "Said by the phone", tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 6.dp))
    }
}

/** How many messages wait for the turn under way, above the message box. */
@Composable
private fun QueuedLine(count: Int) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.HourglassTop, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Text(
            if (count == 1) "1 waiting: it gets to it when it's done" else "$count waiting: it gets to them when it's done",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 6.dp),
        )
    }
}

/** A message of the user's, on the right: said out loud (a microphone), on its way, or not sent, to send again. */
@Composable
private fun UserMessage(item: ChatItem, onResend: (Long) -> Unit, onDiscard: (Long) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val waiting = item.pending && !item.failed
    Box(Modifier.fillMaxWidth(), contentAlignment = BiasAlignment(1f, 0f)) {
        Surface(
            color = if (item.failed) cs.errorContainer else cs.primaryContainer, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.padding(start = 40.dp),
        ) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = if (item.failed) 2.dp else 8.dp)) {
                SelectionContainer {
                    Text(withCommand(item.body, cs.primary), style = MaterialTheme.typography.bodyMedium, color = if (waiting) cs.onSurfaceVariant else Color.Unspecified)
                }
                val status = when {
                    item.failed -> "Not sent"
                    item.pending -> "Sending…"
                    else -> null
                }
                if (item.spoken || status != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                        if (item.spoken) Icon(Icons.Default.Mic, contentDescription = "Said out loud", modifier = Modifier.size(14.dp))
                        status?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = if (item.spoken) 4.dp else 0.dp))
                        }
                    }
                }
                val key = item.key
                if (item.failed && key != null) {
                    val colors = ButtonDefaults.textButtonColors(contentColor = cs.onErrorContainer)
                    ChipFlow {
                        TextButton(onClick = { onResend(key) }, colors = colors) { Text("Send again") }
                        TextButton(onClick = { onDiscard(key) }, colors = colors) { Text("Remove") }
                    }
                }
            }
        }
    }
}

private fun senderIcon(kind: String): ImageVector = when (kind) {
    "overview" -> Icons.Default.Dashboard
    "app" -> Icons.Default.Notifications
    "factory" -> Icons.Default.PrecisionManufacturing
    "voice" -> Icons.Default.RecordVoiceOver
    "cli" -> Icons.Default.Terminal
    "person" -> Icons.Default.Person
    else -> Icons.Default.Forum
}

/**
 * A message the session got from someone other than the user (another session, the overview, MindWheel, a factory,
 * live voice, the command line, a person): on the left like a reply, in a colour of its own, with an icon for the
 * kind and who sent it above it. A long one starts folded.
 */
@Composable
private fun SenderMessage(item: ChatItem) {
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
                        Icon(Icons.Default.Mic, contentDescription = "Said out loud", modifier = Modifier.padding(start = 6.dp).size(14.dp))
                    }
                }
                if (body.isNotEmpty()) {
                    SelectionContainer {
                        Text(markdownish(shown), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (long) {
                    TextButton(onClick = { open = !open }, colors = ButtonDefaults.textButtonColors(contentColor = fg)) {
                        Text(if (open) "Show less" else "Show all")
                    }
                }
            }
        }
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
    val linkColor = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth(), contentAlignment = BiasAlignment(-1f, 0f)) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(end = 24.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(
                    Modifier.weight(1f, fill = false).padding(start = 12.dp, end = if (onDismiss != null) 0.dp else 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    parts.forEach { part ->
                        when (part) {
                            is ReplyPart.Text -> SelectionContainer { Text(markdownish(part.markdown, onLink, linkColor), style = MaterialTheme.typography.bodyMedium) }
                            is ReplyPart.Choices -> if (onChoose != null && part == trailing) ChoiceButtons(part, onChoose) else ChoiceList(part)
                            is ReplyPart.Capture -> if (onCapture != null) part.urls.forEach { CaptureButton(it) { onCapture(it) } }
                                else Text(markdownish(part.urls.joinToString("\n"), onLink, linkColor), style = MaterialTheme.typography.bodyMedium)
                            is ReplyPart.Meters -> MetersCard(part.meters)
                        }
                    }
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
                val tint = if (m.fraction >= 0.9) Color(0xFFE8890C) else cs.primary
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
        Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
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
            modifier = Modifier.padding(start = if (mine) 40.dp else 0.dp, end = if (mine) 0.dp else 24.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                SelectionContainer {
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
