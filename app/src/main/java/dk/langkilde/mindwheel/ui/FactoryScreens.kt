package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.string
import androidx.compose.material.icons.filled.DoneAll
import dk.langkilde.mindwheel.voice.NewSessionSpec
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dk.langkilde.mindwheel.remote.ActionOutcome
import dk.langkilde.mindwheel.remote.BuildSource
import dk.langkilde.mindwheel.remote.ChatPreviews
import dk.langkilde.mindwheel.remote.FactoryBoard
import dk.langkilde.mindwheel.remote.FactoryReview
import dk.langkilde.mindwheel.remote.QuickWork
import dk.langkilde.mindwheel.remote.jsonOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/**
 * `factory.board`, again when the factory or a session changes (at most every few seconds) and every minute. The board
 * and its items share what was loaded last, so each opens with the other's latest.
 */
@Composable
private fun rememberBoard(id: String): Triple<Loaded<FactoryBoard?>, String?, (Boolean) -> Unit> {
    val app = LocalApp.current
    var minute by remember { mutableIntStateOf(0) }
    val force = remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val changed = rememberEventTick("factory.changed", "session.changed", gapMs = 3_000)
    LaunchedEffect(id) {
        while (true) {
            delay(60_000)
            minute++
        }
    }
    val (state, retry) = rememberLoad(id, trigger = changed to minute, shared = "factory.board/$id") {
        val refresh = force.value
        force.value = false
        val o = app.runAction("factory.board", jsonOf("factory" to id, "refresh" to refresh))
        failure = if (o.ok) null else o.speech.ifBlank { "The Mac couldn't show this factory's board." }
        if (o.ok) FactoryBoard.parse(o.data) else null
    }
    return Triple(state, failure) { pulled ->
        force.value = pulled
        retry()
    }
}

/** One factory as the Mac shows it: what it does now, what's in main, and its board, as lanes or as one list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FactoryBoardScreen(nav: Nav, id: String) {
    val app = LocalApp.current
    val settings by app.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val (state, failure, reload) = rememberBoard(id)
    val (moved, finishing, finish) = rememberFinisher(id) { reload(false) }
    val board = state.value?.movedToDone(moved)
    var pending by remember(id) { mutableStateOf<String?>(null) }
    val quickWork = rememberQuickWork()
    var queuedNow by remember(id) { mutableStateOf(mapOf<Int, Boolean>()) }
    var queueing by remember(id) { mutableStateOf(setOf<Int>()) }
    LaunchedEffect(board) { queuedNow = queuedNow.filterKeys { it in queueing } }
    fun run(action: String, params: JsonObject) {
        if (action in FACTORY_CONTROLS) pending = action
        scope.launch {
            try {
                app.runAndReport(action, params)
                reload(false)
            } finally {
                pending = null
            }
        }
    }
    val queue = if (!quickWork) null else QueueActions(
        queued = { c -> queuedNow[c.workItem] ?: c.queued },
        busy = { c -> c.workItem in queueing },
        toggle = { c, on ->
            queueing = queueing + c.workItem
            queuedNow = queuedNow + (c.workItem to on)
            scope.launch {
                val o = app.runAndReport("factory.queue", QuickWork.queueParams(id, listOf(c.workItem), remove = !on))
                if (o?.ok != true) queuedNow = queuedNow - c.workItem
                queueing = queueing - c.workItem
                reload(false)
            }
        },
    )

    WithInlineSession(panel = {
        InlineSessionPanel(
            place = "factory-$id",
            spec = NewSessionSpec(Mode.BUILD.id, assistant = false, factory = id),
            scopeId = null,
            placeholder = "Ask about ${board?.name ?: "this factory"}…",
            nav = nav,
            modifier = Modifier.padding(top = 4.dp),
        )
    }) {
    PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = { reload(true) }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            LoadStatus(state, { reload(true) }, skeletonRows = 4)
            if (state.value == null && !state.loading && failure != null) ErrorState(failure, { reload(true) })
            if (board != null) {
                BoardHeader(board, nav, pending, ::run, onRequeueAll = { run("factory.item.requeue", jsonOf("factory" to board.id, "all" to true)) },
                    onAddTasks = if (quickWork) ({ nav.go(Screen.NewTask(board.id, board.name)) }) else null)
                MainCard(board)
                HowItWorks(board)
                SectionTitle("Board") {
                    Choice("Lanes", !settings.factoryBoardList) { app.updateSettings { it.copy(factoryBoardList = false) } }
                    Box(Modifier.width(8.dp))
                    Choice("List", settings.factoryBoardList) { app.updateSettings { it.copy(factoryBoardList = true) } }
                }
                val open: (FactoryBoard.Card) -> Unit = { c -> nav.go(Screen.FactoryItem(board.id, c.workItem, c.title)) }
                val actions = CardActions(board.id, nav, { reload(false) }, finish = finish, finishing = { it.workItem in finishing })
                BoardMotion {
                    if (settings.factoryBoardList) BoardList(board, queue, actions, open) else BoardLanes(board, open, queue, actions)
                }
            }
        }
    }
    }
}

@Composable
private fun BoardHeader(
    b: FactoryBoard,
    nav: Nav,
    pending: String?,
    run: (String, JsonObject) -> Unit,
    onRequeueAll: () -> Unit,
    onAddTasks: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text("Yours · runs on ${LocalApp.current.connection.pairedMacName ?: "your Mac"}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
            StatusChip(factoryStatusTitle(b.status), factoryStatus(b.status))
            Text(b.summary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More for ${b.name}") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("New session about it") }, onClick = { menu = false; nav.go(Screen.NewSession(Mode.BUILD.id, factory = b.id, factoryName = b.name)) })
                DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; nav.go(Screen.FactoryEditor(b.id)) })
                DropdownMenuItem(text = { Text("Share…") }, onClick = { menu = false; nav.go(Screen.FactorySharing(b.id, b.name)) })
                DropdownMenuItem(text = { Text("Move all back to Up next…") }, onClick = { menu = false; onRequeueAll() })
                DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; nav.go(Screen.FactoryEditor(b.id, duplicate = true)) })
            }
        }
    }
    FactoryControls(b.status, pending, { a -> run(a, jsonOf("factory" to b.id)) }, Modifier.padding(top = 8.dp)) {
        onAddTasks?.let { OutlinedButton(onClick = it) { Text("Add tasks") } }
    }
}

/**
 * Queueing Up next cards first (`factory.queue`): [queued] as the user last asked, before the board catches up;
 * [busy] while the Mac hasn't answered.
 */
internal class QueueActions(
    val queued: (FactoryBoard.Card) -> Boolean,
    val busy: (FactoryBoard.Card) -> Boolean,
    val toggle: (FactoryBoard.Card, Boolean) -> Unit,
)

/** What a card on the user's own board can do beyond opening: show a question's previews, answer a review. */
internal class CardActions(
    val factory: String,
    val nav: Nav,
    val reload: () -> Unit,
    /** Moving a card to Done by hand (`factory.item.done`), and whether that is under way for one. */
    val finish: ((FactoryBoard.Card) -> Unit)? = null,
    val finishing: (FactoryBoard.Card) -> Boolean = { false },
)

/**
 * Move to Done, quietly among an item's own actions: merged work moves to Done by itself on the Mac, and a factory
 * that asks first does so with a question, whose buttons show instead. A spinner while it goes.
 */
@Composable
internal fun MoveToDoneButton(c: FactoryBoard.Card, finishing: Boolean, onFinish: () -> Unit, modifier: Modifier = Modifier) {
    if (!c.canFinish || (c.lane != FactoryBoard.REVIEW && c.lane != FactoryBoard.NEEDS_YOU)) return
    if (finishing) Loading(modifier, text = "Moving to Done…")
    else TextButton(onClick = onFinish, modifier = modifier) {
        Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
        Text("Move to Done", modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * Moves a card to Done by hand: at once on the board, then `factory.item.done`, whose words go in the notice line. If
 * the Mac says no, the card goes back where it was.
 */
@Composable
internal fun rememberFinisher(factory: String, reload: () -> Unit): Triple<Set<Int>, Set<Int>, (FactoryBoard.Card) -> Unit> {
    val app = LocalApp.current
    var moved by remember(factory) { mutableStateOf(setOf<Int>()) }
    var going by remember(factory) { mutableStateOf(setOf<Int>()) }
    val finish: (FactoryBoard.Card) -> Unit = { c ->
        going = going + c.workItem
        moved = moved + c.workItem
        app.scope.launch {
            try {
                val o = app.runAndReport("factory.item.done", jsonOf("factory" to factory, "work_item" to c.workItem))
                if (o?.ok == true) (o.data?.string("text") ?: o.speech).takeIf { it.isNotBlank() }?.let { app.show(it) }
                else moved = moved - c.workItem
            } finally {
                going = going - c.workItem
                reload()
            }
        }
    }
    return Triple(moved, going, finish)
}

/** What testing the default branch gives: the answer to "what's in main?". */
@Composable
private fun MainCard(b: FactoryBoard) {
    if (b.main.text.isBlank()) return
    SectionCard("What's in ${b.main.branch}") {
        ChipFlow {
            StatusChip("In ${b.main.branch}: ${b.main.inMain.size}", if (b.main.inMain.isEmpty()) Status.IDLE else Status.DONE)
            if (b.main.waiting.isNotEmpty()) StatusChip("Waiting to merge: ${b.main.waiting.size}", Status.RUNNING)
            if (b.main.branchOnly.isNotEmpty()) StatusChip("Only on a branch: ${b.main.branchOnly.size}", Status.IDLE)
        }
        Text(b.main.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    }
}

/** The lanes in words, and what happens to the code, for whoever wonders what the factory does. */
@Composable
private fun HowItWorks(b: FactoryBoard) {
    MoreOptions("How this factory works") {
        Column(Modifier.padding(bottom = 4.dp)) {
            Text(
                "It takes work items from Up next, a few at a time, and starts a Claude session on each. ${b.delivers}",
                style = MaterialTheme.typography.bodyMedium,
            )
            b.lanes.forEach { lane ->
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                    Icon(laneIcon(lane.id), contentDescription = null, tint = laneColor(lane.id), modifier = Modifier.size(18.dp).padding(top = 2.dp))
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(lane.title, style = MaterialTheme.typography.labelLarge)
                        Text(lane.caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** The lanes side by side, like the Mac's board: slide sideways between lanes and down along each. */
@Composable
private fun BoardLanes(b: FactoryBoard, open: (FactoryBoard.Card) -> Unit, queue: QueueActions?, actions: CardActions?) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        b.lanes.forEach { lane ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large,
                modifier = Modifier.width(276.dp),
            ) {
                Column(Modifier.padding(10.dp)) { LaneBody(lane, open, queue, actions) }
            }
        }
    }
}

/** The lanes one after another, to scroll only up and down. */
@Composable
internal fun BoardList(b: FactoryBoard, queue: QueueActions? = null, actions: CardActions? = null, open: (FactoryBoard.Card) -> Unit) {
    b.lanes.forEach { lane ->
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) { LaneBody(lane, open, queue, actions) }
    }
}

@Composable
private fun LaneBody(lane: FactoryBoard.Lane, open: (FactoryBoard.Card) -> Unit, queue: QueueActions?, actions: CardActions?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(laneIcon(lane.id), contentDescription = null, tint = laneColor(lane.id), modifier = Modifier.size(18.dp))
        Text(lane.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 6.dp).semantics { heading() })
        Text("${lane.count}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp))
    }
    Text(lane.caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp))
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(2.dp).background(laneColor(lane.id).copy(alpha = 0.6f)))
    if (lane.cards.isEmpty()) {
        Text(lane.empty, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp))
    }
    AnimatedItems(lane.cards, { it.workItem }) { c ->
        BoardCard(c, onClick = { open(c) }, queue = queue?.takeIf { c.inUpNext }, actions = actions, modifier = Modifier.movingCard(c.workItem, this))
    }
    if (lane.more > 0) {
        Text("and ${lane.more} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp))
    }
}

/**
 * The board's cards move between lanes as one: a card that leaves one lane and arrives in another in the same update
 * flies across ([movingCard]), while the lanes make and close room for it. New cards slide in, done ones fold away.
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun BoardMotion(content: @Composable () -> Unit) {
    if (rememberReducedMotion()) return content()
    androidx.compose.animation.SharedTransitionLayout {
        androidx.compose.runtime.CompositionLocalProvider(LocalBoardMotion provides this) { Column(Modifier.fillMaxWidth()) { content() } }
    }
}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
private val LocalBoardMotion = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.animation.SharedTransitionScope?> { null }

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.movingCard(workItem: Int, scope: androidx.compose.animation.AnimatedVisibilityScope): Modifier {
    val shared = LocalBoardMotion.current ?: return this
    return with(shared) {
        this@movingCard.sharedElement(
            rememberSharedContentState("card-$workItem"), scope,
            boundsTransform = { _, _ -> calmSpring(androidx.compose.ui.geometry.Rect(0.5f, 0.5f, 0.5f, 0.5f)) },
        )
    }
}

@Composable
private fun BoardCard(c: FactoryBoard.Card, onClick: () -> Unit, queue: QueueActions? = null, actions: CardActions? = null, modifier: Modifier = Modifier) {
    val w = c.waits
    val needs = w != null
    val reviews = rememberFactoryReview()
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (needs) 2.dp else 1.dp, if (needs) extras.needsYou.dot else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)
            .semantics { contentDescription = "#${c.workItem} ${c.title}" + if (needs) ", needs you" else "" },
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (c.bug) Icons.Default.BugReport else Icons.Default.Description, contentDescription = if (c.bug) "Bug" else null,
                    tint = if (c.bug) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Text("#${c.workItem}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp).weight(1f))
                CardState(c)
            }
            Text(c.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 4,
                modifier = Modifier.padding(top = 4.dp))
            if (actions != null) w?.previews?.let { p ->
                ReviewOptionsButton(p, Modifier.padding(top = 6.dp)) { actions.nav.go(previewScreen(p)) }
            }
            val line = w?.line ?: c.now ?: "Its session isn't running right now.".takeIf { FactoryBoard.CardState.of(c) == FactoryBoard.CardState.WAITING }
            if (!line.isNullOrBlank()) {
                Text(line, style = MaterialTheme.typography.bodySmall, maxLines = 3,
                    color = if (needs) extras.needsYou.content else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
            }
            if (actions != null && w != null && w.isReview && reviews) {
                ReviewActions(actions.factory, c, w, actions.nav, actions.reload, Modifier.padding(top = 6.dp))
            }
            val queued = queue?.queued?.invoke(c) ?: c.queued
            ChipFlow(Modifier.padding(top = 6.dp)) {
                if (queued) StatusChip("Queued", Status.RUNNING)
                c.landing?.let { LandingChip(it) }
                if (c.unassigned) InfoChip("Unassigned")
                if (c.continues) InfoChip("Continues it")
                c.strategy?.let { InfoChip(it) }
                if (c.helpers > 0) InfoChip("+${c.helpers} session${if (c.helpers == 1) "" else "s"}")
            }
            queue?.let { q ->
                if (q.busy(c)) Loading(text = if (queued) "Queueing…" else "Unqueueing…")
                else TextButton(onClick = { q.toggle(c, !queued) }) { Text(if (queued) "Unqueue" else "Queue first") }
            }
        }
    }
}

/**
 * What a task does now, beside its number: a green dot that breathes while its session runs ("Working"), else in the
 * Working lane a still dot and "Waiting" (the card's line says what for). Nothing for cards that aren't tasks.
 */
@Composable
private fun CardState(c: FactoryBoard.Card) {
    val state = FactoryBoard.CardState.of(c) ?: return
    when (state) {
        FactoryBoard.CardState.WORKING -> PulsingDot(extras.running.dot, size = 7.dp)
        FactoryBoard.CardState.WAITING -> GlowDot(extras.idle.dot, size = 7.dp)
    }
    Text(state.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 2.dp))
}

/** Where an item's or a session's code is: in main green, a pull request blue, only on a branch slate, else grey. */
@Composable
fun LandingChip(l: FactoryBoard.Landing, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val colors = when (l.state) {
        "main" -> extras.done
        "pullRequest" -> StatusColors(cs.primaryContainer, cs.onPrimaryContainer, cs.primary)
        "pushed", "local", "mergedElsewhere" -> extras.waiting
        else -> extras.idle
    }
    StatusChip(l.title, colors, modifier)
}

/**
 * Start, pause, resume and stop, as the factory's [status] allows. While it finishes up (`windingDown`), Keep Running
 * (`factory.start`: the run goes on) and Stop Now (`factory.stop`: it stops at once). [pending] is the action just
 * asked for: until the Mac has answered, it shows in place of the buttons. [extra] goes after the buttons.
 */
@Composable
internal fun FactoryControls(
    status: String,
    pending: String?,
    run: (String) -> Unit,
    modifier: Modifier = Modifier,
    extra: @Composable () -> Unit = {},
) {
    Column(modifier) {
        if (status == "windingDown" && pending == null) {
            Text(
                "Finishing the steps it's on, then it stops. Keep it running, or stop it now.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        ChipFlow {
            if (pending != null) {
                Loading(text = factoryPendingText(pending))
            } else when (status) {
                "running" -> {
                    OutlinedButton(onClick = { run("factory.pause") }) { Text("Pause") }
                    OutlinedButton(onClick = { run("factory.stop") }) { Text("Stop") }
                }
                "paused" -> {
                    Button(onClick = { run("factory.resume") }) { Text("Resume") }
                    OutlinedButton(onClick = { run("factory.stop") }) { Text("Stop") }
                }
                "windingDown" -> {
                    Button(onClick = { run("factory.start") }) { Text("Keep Running") }
                    OutlinedButton(onClick = { run("factory.stop") }) { Text("Stop Now") }
                }
                else -> Button(onClick = { run("factory.start") }) { Text("Start") }
            }
            extra()
        }
    }
}

internal val FACTORY_CONTROLS = setOf("factory.start", "factory.pause", "factory.resume", "factory.stop")

private fun factoryPendingText(action: String) = when (action) {
    "factory.start" -> "Starting…"
    "factory.pause" -> "Pausing…"
    "factory.resume" -> "Resuming…"
    "factory.stop" -> "Stopping…"
    else -> "Working…"
}

private fun factoryStatus(status: String) = when (status) {
    "running" -> Status.RUNNING
    "paused", "windingDown" -> Status.NEEDS_YOU
    else -> Status.IDLE
}

private fun laneIcon(id: String): ImageVector = when (id) {
    "upNext" -> Icons.Default.Inbox
    "working" -> Icons.Default.PrecisionManufacturing
    FactoryBoard.NEEDS_YOU -> Icons.Default.PanTool
    "review" -> Icons.Default.Visibility
    else -> Icons.Default.CheckCircle
}

@Composable
private fun laneColor(id: String): Color = when (id) {
    "upNext" -> MaterialTheme.colorScheme.primary
    "working" -> extras.running.dot
    FactoryBoard.NEEDS_YOU -> extras.needsYou.dot
    "review" -> MaterialTheme.colorScheme.tertiary
    else -> extras.done.dot
}

/** One item on the board: why it needs you, where its code is and how to try it, and what you can do with it. */
@Composable
fun FactoryItemScreen(nav: Nav, factory: String, workItem: Int) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (state, failure, reload) = rememberBoard(factory)
    val (moved, finishing, finish) = rememberFinisher(factory) { reload(false) }
    val board = state.value?.movedToDone(moved)
    val card = board?.card(workItem)
    var confirm by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val lock = sendLock()
    val quickWork = rememberQuickWork()
    val reviews = rememberFactoryReview()
    var queuedNow by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(board) { if (!busy) queuedNow = null }

    fun run(action: String, params: JsonObject, after: (ActionOutcome) -> Unit = {}) {
        busy = true
        scope.launch {
            app.runAndReport(action, params)?.let(after)
            busy = false
            reload(false)
        }
    }
    fun send(session: String, text: String) {
        busy = true
        scope.launch {
            try {
                app.call("session.send", jsonOf("id" to session, "text" to text))
            } catch (e: Exception) {
                app.notSent(e)
            }
            busy = false
            reload(false)
        }
    }
    fun openUrl(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) } }

    PullToRefreshBoxCompat(state.refreshing, { reload(true) }) {
        LoadStatus(state, { reload(true) }, skeletonRows = 3)
        if (state.value == null && !state.loading && failure != null) ErrorState(failure, { reload(true) })
        if (board != null && card == null) ListEmptyState("#$workItem isn't on ${board.name}'s board any more.")
        if (board == null || card == null) return@PullToRefreshBoxCompat
        val lane = board.lane(card.lane)
        Text("#${card.workItem} ${card.title}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 6.dp))
        ChipFlow {
            lane?.let { StatusChip(it.title, laneStatus(it.id)) }
            if (queuedNow ?: card.queued) StatusChip("Queued", Status.RUNNING)
            card.landing?.let { LandingChip(it) }
            if (card.bug) InfoChip("Bug")
            card.strategy?.let { InfoChip(it) }
        }
        lane?.let { Text(it.caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
        card.waits?.let { w -> WaitsCard(w, card, busy, lock.takeIf { w.kind != "question" }, onAnswer = { answer ->
            if (w.kind == "question" && w.question != null) run("factory.answer", jsonOf("question" to w.question, "answer" to answer))
            else card.session?.let { send(it, answer) }
        }, onLetItDecide = w.question?.let { q -> { run("factory.question.skip", jsonOf("question" to q)) } },
            onOpenSession = card.session?.let { s -> { nav.go(Screen.SessionChat(s, card.sessionTitle ?: card.title)) } },
            onPreviews = { p -> nav.go(previewScreen(p)) },
            review = if (reviews) ({ ReviewActions(factory, card, w, nav, { reload(false) }, Modifier.padding(top = 8.dp)) }) else null,
            factory = factory, onTrackerDone = { reload(false) }) }

        card.landing?.let { l ->
            SectionCard("Where the work is") {
                Text(l.detail, style = MaterialTheme.typography.bodyMedium)
                l.branch?.let { Text("Branch: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
                if (l.unpushed > 0) Text("${l.unpushed} commit${if (l.unpushed == 1) "" else "s"} not pushed yet.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                ChipFlow(Modifier.padding(top = 8.dp)) {
                    if (l.testOwnVersion && card.session != null) {
                        FilledTonalButton(onClick = {
                            app.buildFrom.pick(app.currentScope, BuildSource(card.session, card.sessionTitle ?: card.title, l.branch))
                            nav.go(Screen.Test)
                        }) { Text("Test this version") }
                    }
                    l.prUrl?.let { u -> OutlinedButton(onClick = { openUrl(u) }) { Text("Open pull request #${l.prNumber}") } }
                    if (l.state == "pullRequest" && card.session != null) {
                        TextButton(enabled = lock == null, onClick = { confirm = "merge" }) { Text("Tell it to merge") }
                    }
                }
            }
        }

        SectionCard("What it does") {
            Text(card.now ?: if (card.isTask) "Nothing to report yet." else "Not started: the factory takes it when a place is free.",
                style = MaterialTheme.typography.bodyMedium)
            ChipFlow(Modifier.padding(top = 8.dp)) {
                card.session?.let { s -> OutlinedButton(onClick = { nav.go(Screen.SessionChat(s, card.sessionTitle ?: card.title)) }) { Text("Open session") } }
                card.url?.let { u -> TextButton(onClick = { openUrl(u) }) { Text("Open work item") } }
            }
        }

        ChipFlow(Modifier.padding(top = 8.dp)) {
            if (card.canFinish && card.waits == null) MoveToDoneButton(card, card.workItem in finishing, { finish(card) })
            if (card.isTask) {
                TextButton(onClick = { run("factory.item.requeue", jsonOf("factory" to factory, "work_items" to listOf(workItem.toString()))) }, enabled = !busy) {
                    Text("Back to Up next")
                }
            }
            else TextButton(onClick = { run("factory.item.skip", jsonOf("factory" to board.id, "work_item" to card.workItem)) }, enabled = !busy) { Text("Skip this run") }
            if (quickWork && card.inUpNext) {
                val queued = queuedNow ?: card.queued
                TextButton(onClick = {
                    queuedNow = !queued
                    run("factory.queue", QuickWork.queueParams(board.id, listOf(card.workItem), remove = queued)) { o -> if (!o.ok) queuedNow = null }
                }, enabled = !busy) {
                    Text(if (queued) "Unqueue" else "Queue first")
                }
            }
        }
    }

    when (confirm) {
        "merge" -> ConfirmDialog(
            "Merge it into ${card?.landing?.main ?: "main"}?",
            "Its session merges pull request #${card?.landing?.prNumber} with the repository's merge policy, if nothing blocks it, and tells you how it went.",
            "Merge",
            destructive = false,
            onConfirm = {
                val c = card ?: return@ConfirmDialog
                c.session?.let { s ->
                    send(s, "I approve pull request #${c.landing?.prNumber}: merge it into ${c.landing?.main ?: "main"} now with the repo's merge policy, if nothing blocks it. Then tell me in one line how it went.")
                }
            },
            onDismiss = { confirm = null },
        )
    }
}

@Composable
private fun WaitsCard(
    w: FactoryBoard.Waits,
    card: FactoryBoard.Card,
    busy: Boolean,
    /** Why an answer to its session can't be sent now (a usage limit); null when it can. */
    lock: String?,
    onAnswer: (String) -> Unit,
    onLetItDecide: (() -> Unit)?,
    onOpenSession: (() -> Unit)?,
    onPreviews: (ChatPreviews) -> Unit,
    /** The review buttons, for a `review` wait on a Mac that takes `factory.review`; null shows its text only. */
    review: (@Composable () -> Unit)?,
    factory: String,
    /** A [FactoryBoard.Waits.trackerAsk] was answered on its card: load the board again. */
    onTrackerDone: () -> Unit = {},
) {
    val app = LocalApp.current
    // Its session asks whether to move the work item on the board: the same card as in the session, never a field.
    val session = card.session
    if (w.trackerAsk != null && session != null) {
        var answered by remember(card.workItem) { mutableStateOf<dk.langkilde.mindwheel.remote.TrackerAsk?>(null) }
        val ask = w.trackerAsk.takeIf { it != answered }
        AnimatedVisibility(ask != null, enter = CalmEnter, exit = CalmExit) {
            rememberLast(ask)?.let { t ->
                TrackerAskCard(session, t, Modifier.padding(vertical = 8.dp)) { answered = t; onTrackerDone() }
            }
        }
        return
    }
    val openLink = rememberBrowserOpener()
    var answer by rememberSaveable(card.workItem, w.text) { mutableStateOf("") }
    val key = "factory-$factory-${card.workItem}"
    val fingerprint = NeedsYou.fingerprint(w.kind, w.text, w.question)
    var dismissing by remember(card.workItem, w.text) { mutableStateOf(false) }
    if (app.notNow[key] == fingerprint) return
    val kind = when (w.kind) {
        "question" -> if (w.question != null) CardDismiss.DISMISS else CardDismiss.NOT_NOW
        "session" -> if (card.session != null) CardDismiss.DISMISS else CardDismiss.NOT_NOW
        else -> CardDismiss.NOT_NOW
    }
    fun dismiss() {
        if (kind == CardDismiss.NOT_NOW) {
            app.notNow[key] = fingerprint
            return
        }
        dismissing = true
        app.scope.launch {
            try {
                val done = if (w.kind == "question") app.runAndReport("factory.question.skip", jsonOf("question" to w.question))?.ok == true
                else card.session?.let { app.dismissQuestion(it); true } == true
                if (done) app.notNow[key] = fingerprint
            } catch (e: Exception) {
                app.notSent(e)
            } finally {
                dismissing = false
            }
        }
    }
    NeedsYouCard(
        title = "Needs you: ${w.title.lowercase()}",
        text = if (w.isReview) w.line else w.text,
        modifier = Modifier.padding(vertical = 8.dp),
        previews = w.previews,
        onPreviews = onPreviews,
        onLink = openLink,
        dismiss = kind,
        dismissing = dismissing,
        onDismiss = ::dismiss,
    ) {
        if (w.isReview) {
            w.pr?.title?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
            }
            review?.invoke()
            return@NeedsYouCard
        }
        if (w.kind == "blocked") {
            val session = card.session
            if (session != null) AllowButtons(session, Modifier.padding(top = 8.dp)) { app.notNow[key] = fingerprint }
            onOpenSession?.let { TextButton(onClick = it, modifier = Modifier.padding(top = 4.dp)) { Text("Open the session") } }
            return@NeedsYouCard
        }
        val options = dk.langkilde.mindwheel.remote.Answers.options(w.text, w.options)
        if (options.isNotEmpty()) {
            Column(Modifier.padding(top = 8.dp)) {
                val parsed = options.map(dk.langkilde.mindwheel.remote.ReplyParts::option)
                val lead = parsed.indexOfFirst { it.recommended }.takeIf { it >= 0 } ?: 0
                parsed.forEachIndexed { i, o ->
                    val m = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    if (i == lead) Button(onClick = { onAnswer(options[i]) }, enabled = !busy && lock == null, modifier = m) { Text(o.label) }
                    else OutlinedButton(onClick = { onAnswer(options[i]) }, enabled = !busy && lock == null, modifier = m) { Text(o.label) }
                }
            }
        }
        lock?.let { LimitLine(it, Modifier.padding(top = 6.dp)) }
        OutlinedTextField(answer, { answer = it }, label = { Text("Your answer") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), minLines = 2)
        ChipFlow(Modifier.padding(top = 6.dp)) {
            Button(onClick = { onAnswer(answer.trim()); answer = "" }, enabled = !busy && lock == null && answer.isNotBlank()) { Text("Answer") }
            onLetItDecide?.let { TextButton(onClick = it, enabled = !busy) { Text("Let it decide") } }
            onOpenSession?.let { TextButton(onClick = it) { Text("Open session") } }
        }
    }
}

/** Whether the Mac answers factory reviews (`factory.review`). */
@Composable
private fun rememberFactoryReview(): Boolean {
    val hello by LocalApp.current.connection.lastHello.collectAsState()
    return FactoryReview.supported(hello)
}

/**
 * Answers the factory's request to review [card]'s open pull request: approve and complete it, ask its session for
 * changes (a line of text), have Claude review it (opening the review session), open it, or leave it to someone
 * else. What was asked shows at once; the Mac's answer goes in the notice bar, then the board loads again.
 */
@Composable
private fun ReviewActions(
    factory: String,
    card: FactoryBoard.Card,
    w: FactoryBoard.Waits,
    nav: Nav,
    reload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = LocalApp.current
    val context = LocalContext.current
    var pending by remember(factory, card.workItem) { mutableStateOf<FactoryReview.Decision?>(null) }
    var asking by rememberSaveable(factory, card.workItem) { mutableStateOf(false) }
    var note by rememberSaveable(factory, card.workItem) { mutableStateOf("") }
    fun decide(d: FactoryReview.Decision) {
        pending = d
        val params = FactoryReview.params(factory, card.workItem, d, note)
        app.scope.launch {
            try {
                val o = app.runAndReport("factory.review", params)
                if (o?.ok == true) {
                    if (o.speech.isNotBlank()) app.show(o.speech)
                    if (d == FactoryReview.Decision.CHANGES) {
                        note = ""
                        asking = false
                    }
                    if (d == FactoryReview.Decision.CLAUDE) FactoryReview.reviewSession(o.data)?.let { s ->
                        nav.go(Screen.SessionChat(s, w.pr?.let { "Review of #${it.number}" } ?: "Review of #${card.workItem}"))
                    }
                }
            } finally {
                pending = null
                reload()
            }
        }
    }
    Column(modifier) {
        pending?.let {
            Loading(text = it.pending)
            return@Column
        }
        ChipFlow {
            Button(onClick = { decide(FactoryReview.Decision.APPROVE) }) { Text("Approve and complete") }
            OutlinedButton(onClick = { asking = !asking }) { Text("Ask for changes") }
            OutlinedButton(onClick = { decide(FactoryReview.Decision.CLAUDE) }) { Text("Review with Claude") }
            w.pr?.url?.let { u ->
                OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, u.toUri())) } }) { Text("Open") }
            }
            TextButton(onClick = { decide(FactoryReview.Decision.OTHERS) }) { Text("Someone else reviews it") }
        }
        if (asking) {
            OutlinedTextField(note, { note = it }, label = { Text("What should change?") },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp), minLines = 2)
            ChipFlow(Modifier.padding(top = 6.dp)) {
                Button(onClick = { decide(FactoryReview.Decision.CHANGES) }, enabled = note.isNotBlank()) { Text("Send") }
                TextButton(onClick = { asking = false }) { Text("Cancel") }
            }
        }
    }
}

private fun laneStatus(id: String) = when (id) {
    "working" -> Status.RUNNING
    FactoryBoard.NEEDS_YOU -> Status.NEEDS_YOU
    "done" -> Status.DONE
    else -> Status.IDLE
}

/** A scrolling column that refreshes when pulled down. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PullToRefreshBoxCompat(refreshing: Boolean, onRefresh: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp), content = content)
    }
}
