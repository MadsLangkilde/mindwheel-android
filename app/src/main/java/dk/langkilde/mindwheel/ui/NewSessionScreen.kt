package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.text
import dk.langkilde.mindwheel.voice.NewSessionSpec
import kotlinx.coroutines.launch

private val planExamples = listOf(
    "What needs me today?",
    "Start my next meeting on the Mac and transcribe it",
    "Make a factory for the bugs in this project",
    "What did we decide about login?",
)

private val factoryExamples = listOf(
    "Why is it stuck?",
    "What is it working on now?",
    "Add a work item for it",
)

private val buildExamples = listOf(
    "Find and fix the failing tests",
    "What changed in this project this week?",
    "Review my open pull request",
)

private val buildQuestions = listOf(
    "What changed in this project this week?",
    "How does signing in work in this code?",
    "Why might the tests be failing?",
)

/**
 * Ask MindWheel: what it can do and some things to try. Nothing is made until the user writes or says something;
 * then `session.new` starts a session with it as the first message, in the mode's space and the phone's project, and
 * the session opens in place of this screen. In Plan it is an assistant session, which can do anything MindWheel can;
 * with [factory] (asked from a factory's screen) a Build session about that factory, in its scope. Incognito can be
 * switched on before anything is written. Talking live starts the session from the first thing said and keeps
 * talking in it: through the Mac's voice API (Gemini, OpenAI…) when it has one, else with the phone's own speech.
 *
 * [ask]: a question (`ask`), kept like any session but listed apart from the work. Without it (New session in a
 * sessions list) it is a work session.
 */
@Composable
fun NewSessionScreen(nav: Nav, mode: Mode, ask: Boolean = true, factory: String? = null, factoryName: String? = null) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val question = ask && factory == null
    val live by app.liveChat.ui.collectAsState()
    val startLive = rememberLiveStarter()
    var starting by remember { mutableStateOf(false) }
    var giveBack by remember { mutableStateOf<String?>(null) }
    var incognito by rememberSaveable { mutableStateOf(false) }
    val spec = NewSessionSpec(
        if (factory != null) Mode.BUILD.id else mode.id,
        assistant = mode == Mode.PLAN && factory == null,
        ask = question,
        incognito = incognito,
        factory = factory,
    )
    fun opened(id: String, title: String) {
        app.bumpRefresh()
        nav.replace(Screen.SessionChat(id, title))
    }
    val locked = sendLock() != null
    val brain = app.connection.hello?.brain ?: "Claude"
    val voiceUi by app.voice.ui.collectAsState()
    val apiHere = (voiceUi.active || voiceUi.starting) && voiceUi.newSession != null && voiceUi.session == null
    val liveHere = live.active && live.fromNew || apiHere

    LaunchedEffect(live.session, live.fromNew) {
        val id = live.session
        if (live.active && live.fromNew && id != null) {
            app.liveChat.handedOver()
            opened(id, "New session")
        }
    }
    LaunchedEffect(voiceUi.session, voiceUi.newSession) {
        val id = voiceUi.session
        if (voiceUi.active && voiceUi.newSession != null && id != null) opened(id, "New session")
    }

    fun start(text: String) {
        if (starting) return
        starting = true
        scope.launch {
            try {
                val r = app.call("session.new", jsonOf(
                    "space" to spec.space, "scope" to (if (factory != null) null else app.currentScope), "message" to text,
                    "assistant" to (if (spec.assistant) true else null),
                    "ask" to (if (spec.ask) true else null),
                    "incognito" to (if (spec.incognito) true else null),
                    "factory" to factory,
                ))
                val id = r.text("id") ?: throw IllegalStateException("The Mac didn't start a session.")
                opened(id, text.lineSequence().first().take(60))
            } catch (e: Exception) {
                giveBack = text
                app.notSent(e)
            } finally {
                starting = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(
                when {
                    factory != null -> "Ask about ${factoryName ?: "this factory"} or tell it what to change: its work items, how it runs, why " +
                        "something is stuck. $brain works in the factory's project and asks before anything risky."
                    mode == Mode.PLAN -> "Ask for anything MindWheel can do: start a meeting, find a decision, change a factory, answer a question. " +
                        "It asks before anything risky; answer it in the session."
                    question -> "Ask about the project and its code. $brain looks in the code and answers; it is kept under Questions, " +
                        "apart from the work sessions."
                    else -> "Describe the work: a bug to fix, a feature to build, a question about the code. $brain works in the " +
                        "project's code and asks before anything leaves the Mac."
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            SwitchRow(
                "Incognito", incognito, { incognito = it },
                detail = "Never saved, nothing from it goes into the knowledge base, and it's gone when MindWheel closes on the Mac.",
                enabled = !starting && !liveHere,
            )
            SectionTitle("Try")
            ChipFlow {
                when {
                    factory != null -> factoryExamples
                    mode == Mode.PLAN -> planExamples
                    question -> buildQuestions
                    else -> buildExamples
                }.forEach { e ->
                    SuggestionChip(onClick = { start(e) }, enabled = !starting && !locked, label = { Text(e) })
                }
            }
            if (starting) Loading(Modifier.padding(top = 12.dp), text = "Starting the session…")
        }
        if (apiHere) {
            ApiLiveTurn(app.voice, voiceUi)
        } else if (liveHere) {
            LiveTurn(app.liveChat, live)
        }
        Composer(
            placeholder = when {
                factory != null -> "Ask about ${factoryName ?: "the factory"}…"
                mode == Mode.PLAN -> "Ask MindWheel…"
                question -> "Ask about the project…"
                else -> "What should it build or fix?"
            },
            draftKey = "new-" + (factory?.let { "factory-$it" } ?: (mode.id + if (question) "" else "-work")),
            slash = SlashSource(null, app.currentScope),
            onSend = { text, _ -> start(text) },
            liveHere = liveHere,
            onLive = { startLive { app.startLiveNew(spec, if (factory != null) null else app.currentScope) } },
            onEndLive = { app.endLive() },
            giveBack = giveBack,
            onGivenBack = { giveBack = null },
        )
    }
}
