package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Build
import dk.langkilde.mindwheel.delivery.Delivery
import dk.langkilde.mindwheel.remote.BuildSource
import dk.langkilde.mindwheel.remote.TestTarget
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.string
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dk.langkilde.mindwheel.Notice
import dk.langkilde.mindwheel.R
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.PairingInvite
import dk.langkilde.mindwheel.remote.LaunchState
import dk.langkilde.mindwheel.remote.RestartState
import dk.langkilde.mindwheel.remote.canRestartMindWheel
import dk.langkilde.mindwheel.remote.canStartMindWheel
import dk.langkilde.mindwheel.remote.macName
import dk.langkilde.mindwheel.remote.message
import dk.langkilde.mindwheel.remote.RemoteException
import dk.langkilde.mindwheel.remote.bool
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.obj
import dk.langkilde.mindwheel.remote.userMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/**
 * The app's frame. Navigation is a [NavState] owned here (saved across rotation and process death) and drawn by
 * Navigation 3 in [MindWheelNavDisplay]; see [NavState] for the back rules. [open] is a screen a notification asked
 * for: the frame switches to its mode and tab first, then opens it ([PhoneNav.destination]).
 */
@Composable
fun MindWheelRoot(open: Screen? = null, onOpened: () -> Unit = {}) {
    val app = LocalApp.current
    val conn by app.connection.state.collectAsState()
    val settings by app.settings.collectAsState()
    val navigator = rememberSaveable(saver = Navigator.saver { NavState.initial(Mode.of(settings.mode)) }) {
        Navigator(NavState.initial(Mode.of(settings.mode)))
    }
    val mode = navigator.state.mode
    LaunchedEffect(mode) { if (settings.mode != mode.id) app.updateSettings { it.copy(mode = mode.id) } }

    val activeMac by app.activeMac.collectAsState()
    var shownMac by rememberSaveable { mutableStateOf(activeMac) }
    val hello by app.connection.lastHello.collectAsState()
    val instance = hello?.instance?.id
    var shownInstance by rememberSaveable { mutableStateOf(instance) }
    if (shownMac != activeMac) {
        shownMac = activeMac
        shownInstance = null
        navigator.restart()
        SessionArchive.overrides.clear()
    }
    if (instance != null && instance != shownInstance) {
        if (shownInstance != null) {
            val onInstances = navigator.state.top == Screen.Instances
            navigator.restart()
            SessionArchive.overrides.clear()
            if (onInstances) navigator.go(Screen.Instances)
        }
        shownInstance = instance
    }

    if (conn is ConnectionState.NotPaired || conn is ConnectionState.Unauthorized) {
        PairingScreen((conn as? ConnectionState.Unauthorized)?.message)
        return
    }
    val pairings by app.connection.pairings.collectAsState()
    var chosen by rememberSaveable { mutableStateOf(false) }
    var everConnected by rememberSaveable { mutableStateOf(false) }
    if (conn is ConnectionState.Connected && !everConnected) everConnected = true
    val options = MacChoice.options(pairings.macs, settings.macUsed, settings.macInstances)
    if (!chosen && MacChoice.asksAtLaunch(options, settings.rememberMac, pairings.active?.fingerprint, MacChoice.unreachable(conn, everConnected))) {
        MacChooserScreen(onPicked = { chosen = true }, onPair = { chosen = true; navigator.go(Screen.PairMac()) })
        return
    }
    key(activeMac) { MacFrame(navigator, conn, open, onOpened) }
    ConfirmationDialog()
}

/**
 * The MindWheel mark: teal with the coral spark, in its dark-mode colours at night. [onBrand] draws it white for the
 * teal Ask card, keeping the spark coral.
 */
@Composable
fun BrandMark(modifier: Modifier = Modifier, onBrand: Boolean = false) {
    Image(
        painterResource(if (onBrand) R.drawable.mindwheel_mark_white else R.drawable.mindwheel_mark),
        contentDescription = null,
        modifier = modifier,
    )
}

/**
 * A session's own menu in the top bar: archive it or bring it back, show it on the Mac, and in Build, deliver what
 * it made to test (`test.status` for the session's project, then `test.deliver` for the picked target).
 */
@Composable
internal fun SessionMenu(s: Screen.SessionChat, go: (Screen) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    val (loaded, _) = rememberLoad(s.id) {
        app.call("session.get", jsonOf("id" to s.id, "since" to Int.MAX_VALUE)).obj("session")
    }
    val session = loaded.value
    val archived = SessionArchive.overrides[s.id] ?: session?.bool("archived") ?: s.archived
    val incognito = session?.string("keeping") == "incognito" || session?.bool("incognito") == true
    val build = session?.string("space") == "build"
    val sessionScope = session?.string("scope")
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Session options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.widthIn(max = 320.dp)) {
            if (build && open) {
                TestMenuItems(s.id, session.string("title") ?: s.title, sessionScope, close = { open = false }, go = go)
                HorizontalDivider()
            }
            DropdownMenuItem(
                text = { Text(if (archived) "Unarchive" else if (incognito) "Delete" else "Archive") },
                onClick = { open = false; SessionArchive.toggle(app, scope, s.id, s.title, !archived, incognito = incognito) },
            )
            DropdownMenuItem(
                text = { Text("Show on the Mac") },
                onClick = { open = false; scope.launch { app.runAndReport("app.show", jsonOf("screen" to "session", "id" to s.id)) } },
            )
        }
    }
}

/**
 * Test, in a Build session's menu: one "Deliver …" per target of the session's project, or why it can't; having the
 * session fix its last build when that went wrong; and Test, set to build this session's version.
 */
@Composable
private fun TestMenuItems(session: String, title: String, scopeId: String?, close: () -> Unit, go: (Screen) -> Unit) {
    val app = LocalApp.current
    val ui = rememberCoroutineScope()
    val currentScope = rememberCurrentScope()
    var tick by remember { mutableIntStateOf(0) }
    // The session's scope first; when that has nothing this phone can test (a scope with no repository of its own),
    // the scope the Test screen shows, as building a session's version from there works the same.
    val (loaded, retry) = rememberLoad(session, scopeId, currentScope, trigger = tick) {
        val own = app.call("test.status", jsonOf("scope" to scopeId))
        val ownTargets = TestTarget.list(own).filter { TestTarget.forAndroid(it.type) }
        if (ownTargets.isEmpty() && own.bool("checking") != true && currentScope != null && currentScope != scopeId) {
            currentScope to app.call("test.status", jsonOf("scope" to currentScope))
        } else {
            scopeId to own
        }
    }
    val testScope = loaded.value?.first ?: scopeId
    val answer = loaded.value?.second
    // Right after the Mac starts it is still looking at its tools and nothing is ready yet: ask again, as Test does.
    LaunchedEffect(answer) {
        if (answer?.bool("checking") == true) {
            delay(3_000)
            tick++
        }
    }
    val status = Loaded(answer?.let { TestTarget.list(it).filter { t -> TestTarget.forAndroid(t.type) } }, loaded.loading, loaded.error, loaded.waiting, loaded.pulled)
    val checking = answer?.bool("checking") == true
    val broken = answer.objects("deliveries").mapNotNull(Delivery::parse).filter { it.session == session }
        .maxByOrNull { it.created ?: Double.NEGATIVE_INFINITY }
        ?.takeIf { it.wentWrong && it.fix?.pending != true && it.fix?.underway != true }
    val openTest = {
        close()
        app.buildFrom.pick(testScope, BuildSource(session, title))
        go(Screen.Test)
    }
    Text("Test", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp).semantics { heading() })
    val targets = status.value
    when {
        targets == null && status.error != null -> DropdownMenuItem(
            text = { MenuText("Couldn't check testing", status.error) }, onClick = { retry() },
        )
        targets == null || (checking && targets.none { it.canDeliver }) -> DropdownMenuItem(
            text = { MenuText("Checking what can be tested…", null) }, onClick = {}, enabled = false,
            leadingIcon = { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) },
        )
        targets.isEmpty() -> DropdownMenuItem(
            text = { MenuText("Nothing to test here yet", "This project has no test targets. Set one up on the Test screen.") },
            leadingIcon = { Icon(Icons.Default.Science, contentDescription = null) },
            onClick = openTest,
        )
        else -> targets.forEach { t ->
            val why = t.whyNot
            DropdownMenuItem(
                text = { MenuText("Deliver ${t.title}", why?.let { "$it. Open Test to set it up." }) },
                leadingIcon = { Icon(Icons.Default.Science, contentDescription = null) },
                onClick = {
                    if (why != null) openTest() else {
                        close()
                        app.requestTestBuild(t, testScope, session)
                    }
                },
            )
        }
    }
    broken?.let { d ->
        DropdownMenuItem(
            text = { MenuText("Fix the failed build", "${d.label ?: d.title}: this session fixes it, then the Mac builds it again.") },
            leadingIcon = { Icon(Icons.Default.Build, contentDescription = null) },
            onClick = {
                close()
                ui.launch { app.fixTestBuild(d, null, newSession = false) }
            },
        )
    }
    if (!targets.isNullOrEmpty()) {
        DropdownMenuItem(text = { Text("Open Test") }, onClick = openTest)
    }
}

@Composable
private fun MenuText(title: String, detail: String?) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private fun Nav.follow(route: Any?) {
    when (route) {
        is Screen -> go(route)
        "test" -> go(Screen.Test)
        is Function0<*> -> route.invoke()
    }
}

@Composable
internal fun AppNotice(nav: Nav) {
    val app = LocalApp.current
    val notice by app.notice.collectAsState()
    val n = notice ?: return
    NoticeBar(
        n.text, Modifier.padding(vertical = 4.dp),
        actionLabel = n.action,
        onAction = n.route?.let { r -> { app.dismissNotice(); nav.follow(r) } },
        onDismiss = { app.dismissNotice() },
        error = n.error,
    )
}

/**
 * Live voice talks in one session: once that session isn't on the way back any more (the user went back from it,
 * or to another section or mode), it stops talking and listening. A new chat being started live counts as its session.
 */
@Composable
internal fun EndLiveWhenLeft(navigator: Navigator) {
    val app = LocalApp.current
    val live by app.liveChat.ui.collectAsState()
    val voiceUi by app.voice.ui.collectAsState()
    val voiceOn = voiceUi.active || voiceUi.starting
    val talking = live.session.takeIf { live.active } ?: voiceUi.session.takeIf { voiceOn }
    val startingNew = (live.active && live.fromNew && live.session == null) || (voiceOn && voiceUi.newSession != null && voiceUi.session == null)
    val state = navigator.state
    LaunchedEffect(talking, startingNew, state, app.livePlaces.toList()) {
        val onNew = state.top is Screen.NewSession
        val open = when {
            talking != null -> onNew || talking in app.livePlaces || state.history.any { (it.screen as? Screen.SessionChat)?.id == talking }
            startingNew -> onNew || app.liveNewOwner?.let { "new:$it" in app.livePlaces } == true
            else -> true
        }
        if (!open) app.endLive()
    }
}

fun Screen.title(): String = when (this) {
    is Screen.Home -> "Home"
    Screen.MyWork -> "My work"
    Screen.Work -> "Work"
    Screen.Usage -> "Usage"
    Screen.Backlog -> "Backlog"
    is Screen.Sessions -> SessionFilter.of(filter)?.title ?: "Sessions"
    Screen.Voice -> "Voice"
    Screen.More -> "More"
    Screen.Customise -> "Customise"
    Screen.AlwaysAllowed -> "Always allowed"
    is Screen.NewSession -> when {
        factory != null -> "New session" + (factoryName?.let { " about $it" } ?: "")
        ask -> "Ask MindWheel"
        else -> "New session"
    }
    is Screen.NewTask -> "New task"
    is Screen.Facts -> if (proposed) "Proposed facts" else sectionTitle(section)
    Screen.FactsToApprove -> "Facts to approve"
    is Screen.Followups -> "Follow-ups"
    Screen.Meetings -> "Meetings"
    Screen.MacMeeting -> "Meeting on the Mac"
    Screen.MeetingNotes -> "Meeting notes"
    is Screen.MeetingNote -> title
    Screen.Factories -> "Factories"
    is Screen.FactoriesOnly -> if (filter == "running") "Factories running" else "Factory questions"
    is Screen.FactoryEditor -> if (id == null) "New factory" else if (duplicate) "Duplicate factory" else "Edit factory"
    is Screen.FactoryBoard -> name
    is Screen.FactoryItem -> "#$workItem"
    Screen.Test -> "Test"
    Screen.Connection -> "Settings"
    Screen.UpdateMindWheel -> "Update MindWheel"
    is Screen.PairMac -> if (fingerprint.isBlank()) "Pair another Mac" else "Pair with $name"
    Screen.Projects -> "Projects"
    is Screen.ProjectEditor -> if (id == null) "New project" else "Edit project"
    Screen.Instances -> "Instances"
    is Screen.Diagram -> title
    is Screen.OtherMindWheels -> "Other MindWheels"
    is Screen.GuestMindWheel -> "MindWheel"
    is Screen.GuestFactory -> name
    Screen.Network -> "Network and sharing"
    is Screen.FactorySharing -> "Share $name"
    is Screen.AllActions -> area?.let { dk.langkilde.mindwheel.remote.ActionInfo.areaTitle(it) } ?: "All actions"
    is Screen.RunAction -> dk.langkilde.mindwheel.remote.humanize(name.replace('.', ' '))
    Screen.Knowledge -> "Knowledge"
    is Screen.NewEntry -> "New ${sectionTitle(section).lowercase().removeSuffix("s")}"
    Screen.PullRequests -> "Pull requests"
    is Screen.PullRequest -> "Pull request !$id"
    Screen.Discussions -> "Discussions"
    Screen.People -> "People"
    Screen.Tags -> "Tags"
    is Screen.Command -> title
    is Screen.ActionView -> title
    is Screen.WorkItemDetail -> "Work item"
    is Screen.Entry -> "Entry"
    is Screen.SessionChat -> "Session"
    is Screen.OutsideSession -> "Started outside"
    is Screen.MeetingDetail -> "Meeting"
    Screen.LiveMeeting -> "Meeting on this phone"
    is Screen.Web -> title
    is Screen.LinkViewer -> "Preview"
    is Screen.Capture -> "Share a page"
    is Screen.BuildLog -> "Build log"
    is Screen.SkillsTools -> "Skills and tools"
    is Screen.SkillEditor -> name ?: "New skill"
    is Screen.SharingDefaults -> "Private and shared"
}

/** Lists whose rows open a detail: on a wide screen the detail opens beside the list. */
fun Screen.isListScreen(): Boolean = when (this) {
    is Screen.Sessions, Screen.Backlog, Screen.Meetings, Screen.MeetingNotes, is Screen.Facts, Screen.PullRequests, Screen.Discussions,
    Screen.Knowledge, Screen.Tags, Screen.MyWork, Screen.Factories, is Screen.FactoriesOnly, Screen.Projects -> true
    else -> false
}

/** What a list pane says until something is picked. */
fun Screen.pickHint(): String = when (this) {
    is Screen.Sessions -> "Choose a session to read and answer it here."
    Screen.Backlog -> "Choose a work item to see it here."
    Screen.Meetings -> "Choose a meeting to see its notes here."
    Screen.MeetingNotes -> "Choose a meeting's notes to read or edit them here."
    Screen.PullRequests -> "Choose a pull request to see it here."
    Screen.Factories, is Screen.FactoriesOnly -> "Choose a factory to see its board here."
    Screen.Projects -> "Choose a project to edit it here."
    Screen.MyWork -> "What you open shows here."
    else -> "Choose one to see it here."
}


/** The current mode and its sections, for screens that list them. */
data class NavContext(
    val mode: Mode = Mode.PLAN,
    val sections: List<NavSection> = emptyList(),
    val kbSections: List<String> = emptyList(),
    val width: WidthClass = WidthClass.COMPACT,
)

val LocalNavContext = staticCompositionLocalOf { NavContext() }

/** Archive changes made on this phone, shown at once while the Mac's list catches up. */
object SessionArchive {
    val overrides = mutableStateMapOf<String, Boolean>()

    /** `session.archive`, or the action of that name on a Mac that has no method for it. */
    suspend fun set(app: dk.langkilde.mindwheel.MindWheelApp, id: String, archived: Boolean) {
        overrides[id] = archived
        try {
            try {
                app.call("session.archive", jsonOf("id" to id, "archived" to archived))
            } catch (e: RemoteException) {
                if (!e.isUnknownMethod) throw e
                val o = app.runAction("session.archive", jsonOf("id" to id, "archived" to archived))
                if (o.status == dk.langkilde.mindwheel.remote.ActionOutcome.Status.FAILED) throw RemoteException("failed", o.speech)
            }
        } catch (e: Exception) {
            overrides.remove(id)
            throw e
        }
    }

    /** Sessions the Mac said it could no longer bring back: they stay out of the lists. */
    val gone = mutableStateMapOf<String, Boolean>()

    /**
     * Brings an archived session back: `session.restore`, or on a Mac without it `session.archive` (as for a linked
     * conversation, which lives in its own place and is only taken out of the archive).
     */
    suspend fun restore(app: dk.langkilde.mindwheel.MindWheelApp, s: SessionInfo): RestoreOutcome {
        if (s.isLink) {
            set(app, s.id, false)
            return RestoreOutcome.Restored(s.copy(archived = false))
        }
        overrides[s.id] = false
        val outcome = try {
            RestoreOutcome.parse(app.call("session.restore", jsonOf("id" to s.id)))
        } catch (e: RemoteException) {
            if (!e.isUnknownMethod) {
                overrides.remove(s.id)
                throw e
            }
            set(app, s.id, false)
            RestoreOutcome.Restored(null)
        } catch (e: Exception) {
            overrides.remove(s.id)
            throw e
        }
        if (outcome is RestoreOutcome.Gone) {
            overrides.remove(s.id)
            gone[s.id] = true
        }
        return outcome
    }

    /**
     * Archives or restores [id]; archiving an [incognito] session deletes it. The lists show the change.
     */
    fun toggle(
        app: dk.langkilde.mindwheel.MindWheelApp, scope: kotlinx.coroutines.CoroutineScope, id: String, title: String, archive: Boolean,
        incognito: Boolean = false,
    ) {
        scope.launch {
            try {
                set(app, id, archive)
            } catch (e: Exception) {
                app.problem(e)
            }
        }
    }
}

/** `app.structure`, kept fresh; the built-in structure when the Mac is older or hasn't answered yet. */
@Composable
internal fun rememberStructure(): AppStructure {
    val app = LocalApp.current
    val conn by app.connection.state.collectAsState()
    val refresh by app.refresh.collectAsState()
    val hello = (conn as? ConnectionState.Connected)?.hello
    val lastHello by app.connection.lastHello.collectAsState()
    var loaded by remember { mutableStateOf<AppStructure?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        app.events.collectLatest { e ->
            if (e.name == "session.changed" || e.name == "structure.changed") {
                delay(1_500)
                tick++
            }
        }
    }
    val scopeId = rememberCurrentScope()
    LaunchedEffect(hello != null, scopeId, refresh, tick) {
        if (hello == null) return@LaunchedEffect
        try {
            loaded = AppStructure.parse(app.call("app.structure", jsonOf("scope" to app.currentScope)))
        } catch (e: RemoteException) {
            if (e.isUnknownMethod) loaded = null
        } catch (_: Exception) {
        }
    }
    val kb = lastHello?.sections.orEmpty()
    return remember(loaded, kb) { (loaded ?: AppStructure.default(kb)).forPhone(kb) }
}


/**
 * How what the user asked of the connection went, in the layout: a restart that didn't happen or failed, a restart that
 * worked, a start that failed. Whether the Mac is there at all shows in the offline overlay, which moves nothing.
 */
@Composable
fun ConnectionNotices() {
    val app = LocalApp.current
    val restart by app.connection.restart.collectAsState()
    val launch by app.connection.launch.collectAsState()
    val conn by app.connection.state.collectAsState()
    val dismissRestart = { app.connection.dismissRestart() }
    when (val r = restart) {
        is RestartState.Unsaved -> NoticeBar(
            "MindWheel on ${r.macName} didn't restart: ${r.reason.trimEnd().removeSuffix(".")}. Restarting anyway loses those changes.",
            Modifier.padding(vertical = 4.dp),
            actionLabel = "Restart anyway", onAction = { app.connection.restartMac(force = true) }, onDismiss = dismissRestart,
        )
        is RestartState.Failed -> NoticeBar(r.message, Modifier.padding(vertical = 4.dp), error = true, onDismiss = dismissRestart)
        is RestartState.Done -> NoticeBar("MindWheel restarted on ${r.macName}.", Modifier.padding(vertical = 4.dp), onDismiss = dismissRestart)
        else -> Unit
    }
    val l = launch
    if (l is LaunchState.Failed && conn !is ConnectionState.Connected) {
        NoticeBar(l.result.message(l.macName), Modifier.padding(vertical = 4.dp), error = true, onDismiss = { app.connection.dismissLaunch() })
    }
}

/**
 * "Restart MindWheel on <Mac>" ([short]: "Restart MindWheel"): through MindWheel while it answers, else the Mac's launcher;
 * how it goes shows in the offline overlay and [ConnectionNotices].
 */
@Composable
fun RestartMindWheelButton(outlined: Boolean = true, short: Boolean = false) {
    val app = LocalApp.current
    val restart by app.connection.restart.collectAsState()
    val pairings by app.connection.pairings.collectAsState()
    val mac = pairings.active?.macName ?: return
    val busy = restart is RestartState.Asking || restart is RestartState.Restarting
    val label = when (restart) {
        is RestartState.Asking -> "Asking $mac…"
        is RestartState.Restarting -> "Restarting…"
        else -> if (short) "Restart MindWheel" else "Restart MindWheel on $mac"
    }
    if (outlined) {
        OutlinedButton(enabled = !busy, onClick = { app.connection.restartMac() }) { Text(label) }
    } else {
        Button(enabled = !busy, onClick = { app.connection.restartMac() }) { Text(label) }
    }
}

/** "Start MindWheel on <Mac>", when the phone can't reach the Mac and the Mac said it has a launcher. */
@Composable
fun StartMindWheelButton(conn: ConnectionState, outlined: Boolean = true) {
    val app = LocalApp.current
    val pairings by app.connection.pairings.collectAsState()
    val launch by app.connection.launch.collectAsState()
    val mac = pairings.active ?: return
    if (!canStartMindWheel(mac, conn)) return
    val busy = launch is LaunchState.Asking || launch is LaunchState.Starting
    val label = if (launch is LaunchState.Asking) "Asking ${mac.macName}…" else "Start MindWheel on ${mac.macName}"
    if (outlined) {
        OutlinedButton(enabled = !busy, onClick = { app.connection.startMac() }) { Text(label) }
    } else {
        Button(enabled = !busy, onClick = { app.connection.startMac() }) { Text(label) }
    }
}


@Composable
internal fun ScreenContent(nav: Nav, screen: Screen) {
    when (val s = screen) {
        is Screen.Home -> HomeScreen(nav, Mode.of(s.space))
        Screen.MyWork -> MyWorkScreen(nav)
        Screen.Work -> WorkScreen(nav)
        Screen.Usage -> UsageScreen()
        Screen.Backlog -> BacklogScreen(nav)
        is Screen.Sessions -> SessionsScreen(nav, Mode.of(s.space), SessionFilter.of(s.filter))
        Screen.Voice -> VoiceScreen(nav)
        Screen.More -> MoreScreen(nav)
        Screen.Customise -> CustomiseScreen(nav)
        Screen.AlwaysAllowed -> AlwaysAllowedScreen()
        is Screen.NewSession -> NewSessionScreen(nav, Mode.of(s.space), ask = s.ask, factory = s.factory, factoryName = s.factoryName, voice = s.voice)
        is Screen.NewTask -> NewTaskScreen(nav, s.factory, s.factoryName)
        is Screen.Facts -> FactsScreen(nav, s.proposed, s.section)
        Screen.FactsToApprove -> FactsToApproveScreen(nav)
        is Screen.Followups -> FollowupsScreen(s.filter)
        Screen.Meetings -> MeetingsScreen(nav)
        Screen.MacMeeting -> MacMeetingScreen(nav)
        Screen.MeetingNotes -> MeetingNotesScreen(nav)
        is Screen.MeetingNote -> MeetingNoteScreen(nav, s.id, s.title, s.date, s.scope)
        Screen.Factories -> FactoriesScreen(nav)
        is Screen.FactoriesOnly -> FactoriesScreen(nav, s.filter)
        is Screen.FactoryEditor -> FactoryEditorScreen(nav, s.id, s.duplicate)
        is Screen.FactoryBoard -> FactoryBoardScreen(nav, s.id)
        is Screen.FactoryItem -> FactoryItemScreen(nav, s.factory, s.workItem)
        Screen.Test -> TestScreen(nav)
        Screen.Connection -> ConnectionScreen(nav)
        Screen.UpdateMindWheel -> UpdateMindWheelScreen(nav)
        is Screen.PairMac -> PairingScreen(reason = null, embedded = true, onPaired = { nav.back() },
            start = s.fingerprint.takeIf { it.isNotBlank() }?.let { PairingInvite(s.hosts, s.port, it, "", s.name) })
        Screen.Projects -> ProjectsScreen(nav)
        is Screen.ProjectEditor -> ProjectEditorScreen(nav, s.id)
        Screen.Instances -> InstancesScreen()
        is Screen.AllActions -> AllActionsScreen(nav, s.area)
        is Screen.RunAction -> RunActionScreen(nav, s.name, s.defaults)
        Screen.Knowledge -> KnowledgeScreen(nav)
        is Screen.NewEntry -> NewEntryScreen(nav, s.section)
        Screen.PullRequests -> PullRequestsScreen(nav)
        is Screen.PullRequest -> PullRequestScreen(nav, s.id, s.title)
        Screen.Discussions -> DiscussionsScreen(nav)
        Screen.People -> PeopleScreen()
        Screen.Tags -> TagsScreen(nav)
        is Screen.Command -> CommandScreen(s.args, s.about)
        is Screen.ActionView -> ActionViewScreen(nav, s.action, s.area, s.fallbackArgs, s.about)
        is Screen.WorkItemDetail -> WorkItemScreen(s.item)
        is Screen.Entry -> EntryScreen(nav, s.id)
        is Screen.SessionChat -> SessionChatScreen(nav, s.id, s.title)
        is Screen.OutsideSession -> OutsideSessionScreen(nav, s.id, s.title)
        is Screen.MeetingDetail -> MeetingDetailScreen(nav, s.id, s.title)
        Screen.LiveMeeting -> LiveMeetingScreen(nav)
        is Screen.Web -> WebScreen(s.title, s.url, s.preview)
        is Screen.LinkViewer -> LinkViewerScreen(nav, s.session, s.reply, s.start)
        is Screen.Capture -> CaptureScreen(nav, s.session, s.url)
        is Screen.BuildLog -> BuildLogScreen(s.delivery, s.title)
        is Screen.SkillsTools -> SkillsToolsScreen(nav, s.tab)
        is Screen.SkillEditor -> SkillEditorScreen(nav, s.name, s.location, s.scope)
        is Screen.SharingDefaults -> SharingDefaultsScreen(s.scope)
        is Screen.Diagram -> DiagramScreen(s.source)
        is Screen.OtherMindWheels -> OtherMindWheelsScreen(nav, s.invite)
        is Screen.GuestMindWheel -> GuestMindWheelScreen(nav, s.id)
        is Screen.GuestFactory -> GuestFactoryScreen(nav, s.mindwheel, s.factory)
        Screen.Network -> NetworkScreen(nav)
        is Screen.FactorySharing -> FactorySharingScreen(nav, s.id)
    }
}
