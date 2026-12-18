package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.ActionOutcome
import dk.langkilde.mindwheel.remote.int
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.obj
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.text
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One count on the dashboard: what it is, how many, where it leads, and how urgent it is. */
private data class Stat(val label: String, val count: Int, val icon: ImageVector, val status: Status, val screen: Screen)

/**
 * Build's overview, like My Work on the Mac: sessions waiting for you, what's working, your work items. [embedded] in
 * the Work tab, whose strip already counts and whose segments already lead on, it leaves out its greeting, counts and
 * shortcuts to those places.
 */
@Composable
fun MyWorkScreen(nav: Nav, embedded: Boolean = false) {
    val app = LocalApp.current
    val (sessions, retrySessions) = rememberSessions()
    val (work, retryWork) = rememberLoad(rememberCurrentScope()) {
        app.call("tracker.items", jsonOf("scope" to app.currentScope, "mine" to true)).objects("items").map(WorkItem::parse)
    }
    val (reviews, retryReviews) = rememberLoad { (app.readAction("prs.reviews") { null } as? kotlinx.serialization.json.JsonObject)?.objects("reviews").orEmpty() }
    val (pending, retryPending) = rememberPendingFacts()
    val quickWork = rememberQuickWork()
    val all = SessionGroups.withOverrides(sessions.value.orEmpty(), SessionArchive.overrides).filter { it.id !in SessionArchive.gone }
    val waiting = SessionFilter.NEEDS_YOU.pick(all, Mode.BUILD)
    val running = SessionFilter.WORKING.pick(all, Mode.BUILD)
    val toApprove = pending.value?.takeIf { it.supported }?.entries?.size ?: 0
    RefreshList(sessions.refreshing || work.refreshing, { retrySessions(); retryWork(); retryReviews(); retryPending() }) {
        if (!embedded) item(key = "hero") {
            val loaded = sessions.value != null
            Greeting(
                if (!loaded) null else listOf(
                    when (waiting.size) { 0 -> "No Build session waits for you"; 1 -> "1 session waits for you"; else -> "${waiting.size} sessions wait for you" },
                    when (running.size) { 0 -> "none is working"; 1 -> "1 is working"; else -> "${running.size} are working" },
                ).joinToString(", ") + ".",
                waiting.size + toApprove,
            )
        }
        item(key = "quick") {
            QuickActions(
                listOf(
                    QuickAction("New session", Icons.Default.Add) { nav.go(Screen.NewSession(Mode.BUILD.id, ask = false)) },
                    QuickAction("New task", Icons.Default.AddTask) { nav.go(Screen.NewTask()) }.takeIf { quickWork },
                    QuickAction("Factories", Icons.Default.PrecisionManufacturing) { nav.go(Screen.Factories) }.takeIf { !embedded },
                    QuickAction("Test", Icons.Default.Science) { nav.go(Screen.Test) }.takeIf { !embedded },
                    QuickAction("Pull requests", Icons.AutoMirrored.Filled.MergeType) { nav.go(Screen.PullRequests) }.takeIf { !embedded },
                ).filterNotNull(),
            )
        }
        if (!embedded) item(key = "stats") {
            if (sessions.value != null) {
                StatGrid(
                    listOfNotNull(
                        Stat("Need you", waiting.size, Icons.AutoMirrored.Filled.Chat, if (waiting.isEmpty()) Status.IDLE else Status.NEEDS_YOU,
                            Screen.Sessions(Mode.BUILD.id, SessionFilter.NEEDS_YOU.id)),
                        factsToApprove(toApprove).takeIf { toApprove > 0 },
                        Stat("Working now", running.size, Icons.Default.PrecisionManufacturing, if (running.isEmpty()) Status.IDLE else Status.RUNNING,
                            Screen.Sessions(Mode.BUILD.id, SessionFilter.WORKING.id)),
                        Stat("Your work items", work.value?.size ?: 0, Icons.AutoMirrored.Filled.List, Status.IDLE, Screen.Backlog),
                        Stat("To review", reviews.value?.size ?: 0, Icons.AutoMirrored.Filled.MergeType,
                            if (reviews.value.isNullOrEmpty()) Status.IDLE else Status.NEEDS_YOU, Screen.PullRequests),
                    ),
                    Modifier.padding(top = 12.dp),
                ) { nav.go(it) }
            }
        }
        item(key = "waiting-title") {
            SectionTitle("Sessions waiting for you")
            LoadStatus(sessions, retrySessions, skeletonRows = 2)
            if (sessions.value != null && waiting.isEmpty()) ListEmptyState("No Build session waits for you.")
        }
        items(waiting, key = { "w-" + it.id }) { s -> Box(Modifier.listMotion(this)) { SessionLine(s, Status.NEEDS_YOU, nav) } }
        if (running.isNotEmpty()) {
            item(key = "running-title") { SectionTitle("Working now") }
            items(running, key = { "r-" + it.id }) { s -> SessionLine(s, Status.RUNNING, nav) }
        }
        item(key = "work-title") {
            SectionTitle("Your work items")
            LoadStatus(work, retryWork, skeletonRows = 3)
            if (work.value?.isEmpty() == true) ListEmptyState("Nothing is assigned to you.")
        }
        items(work.value.orEmpty(), key = { "i-" + it.id }) { w ->
            ListRow(
                "#${w.id} ${w.title}",
                subtitle = listOf(w.type, w.state, w.sprintName).filter { it.isNotBlank() }.joinToString(" · "),
                onClick = { nav.go(Screen.WorkItemDetail(w.raw)) },
            )
        }
    }
}

private fun factsToApprove(n: Int) = Stat("Facts to approve", n, Icons.Default.Lightbulb, Status.NEEDS_YOU, Screen.FactsToApprove)

/** Every session, reloaded when one changes. */
@Composable
internal fun rememberSessions(): Pair<Loaded<List<SessionInfo>>, () -> Unit> {
    val app = LocalApp.current
    val tick = rememberEventTick("session.changed")
    return rememberLoad(trigger = tick) { app.call("sessions.list").objects("sessions").map(SessionInfo::parse) }
}

@Composable
private fun SessionLine(s: SessionInfo, status: Status, nav: Nav) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var dismissed by remember(s.id, s.updated) { mutableStateOf(false) }
    if (dismissed && status == Status.NEEDS_YOU) return
    ListRow(
        s.title,
        subtitle = listOf(
            s.factoryText?.let { "Factory: $it" } ?: (if (s.ask) "Question" else s.space.replaceFirstChar { it.uppercase() }),
            if (s.incognito) "Incognito" else "",
            s.updatedText,
        ).filter { it.isNotBlank() }.joinToString(" · "),
        onClick = { nav.go(Screen.SessionChat(s.id, s.title)) },
        leading = {
            val c = statusColors(status)
            IconBadge(if (s.incognito) Icons.Default.VisibilityOff else Icons.AutoMirrored.Filled.Chat, c.container, c.content, size = 36.dp)
        },
        trailing = if (status == Status.NEEDS_YOU && s.state != "blocked") ({
            DismissQuestionButton {
                dismissed = true
                scope.launch { runCatching { app.dismissQuestion(s.id) }.onFailure { dismissed = false; app.notSent(it) } }
            }
        }) else null,
        below = {
            Column {
                StatusChip(if (status == Status.RUNNING) "Working" else if (s.asksArchive) "Asks to be archived" else SessionGroups.stateTitle(s.state), status)
                if (status == Status.NEEDS_YOU) {
                    WaitingPreviewsButton(s, nav, Modifier.padding(top = 6.dp))
                    s.waitsFor?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
        },
    )
}

/** The day at a glance: a greeting in the brand's serif, the date, and the Mac's summary in a sentence. */
@Composable
internal fun Greeting(summary: String?, needsYou: Int) {
    val hour = LocalTime.now().hour
    val hello = when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)) {
        Text(
            LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
        Text(hello, style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(top = 2.dp).semantics { heading() })
        if (summary != null) {
            Text(summary, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp))
        }
        if (needsYou > 0) {
            StatusChip(if (needsYou == 1) "1 thing needs you" else "$needsYou things need you", Status.NEEDS_YOU, Modifier.padding(top = 10.dp))
        }
    }
}

private data class QuickAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/** Big tonal buttons that wrap whole onto the next line. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickActions(actions: List<QuickAction>) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        actions.forEach { a ->
            FilledTonalButton(
                onClick = a.onClick,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(a.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(a.label, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Counts as tiles, as many per row as fit the space they get. */
@Composable
private fun StatGrid(stats: List<Stat>, modifier: Modifier = Modifier, open: (Screen) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = (maxWidth / (150.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 4)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            stats.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { s -> StatTile(s, Modifier.weight(1f).fillMaxHeight()) { open(s.screen) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun StatTile(s: Stat, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val c = if (s.status == Status.NEEDS_YOU) StatusColors(cs.primaryContainer, cs.onPrimaryContainer, extras.needsYou.dot) else statusColors(s.status)
    Surface(
        onClick = onClick, shape = MaterialTheme.shapes.large, color = c.container, contentColor = c.content,
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "${s.label}: ${s.count}" },
    ) {
        Column(Modifier.padding(14.dp).heightIn(min = 72.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(s.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(8.dp).background(c.dot, CircleShape))
            }
            Text("${s.count}", style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(top = 8.dp))
            Text(s.label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
