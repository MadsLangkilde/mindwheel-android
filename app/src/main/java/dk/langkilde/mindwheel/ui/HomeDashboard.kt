package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.bool
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.obj
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.string
import dk.langkilde.mindwheel.remote.text
import dk.langkilde.mindwheel.voice.NewSessionSpec
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.LocalTime

/**
 * Home: a short greeting, then the cards the user picked, in their order (Customise, at the bottom). By default Ask
 * MindWheel, Needs you (only while something waits), Working now, Recent sessions and Factories. Navigation lives in
 * the drawer, so there are no shortcut tiles here.
 */
@Composable
fun HomeScreen(nav: Nav) {
    val app = LocalApp.current
    val settings by app.settings.collectAsState()
    val config = remember(settings.dashboard) { DashboardConfig.parse(settings.dashboard) }
    val (sessions, retrySessions) = rememberSessions()
    val all = SessionGroups.withOverrides(sessions.value.orEmpty(), SessionArchive.overrides).filter { it.id !in SessionArchive.gone }
    val scopeId = rememberCurrentScope()
    val factoryTick = rememberEventTick("factory.changed", "session.changed", gapMs = 3_000)
    val wantsFactories = config.isOn(DashboardCard.FACTORIES) || config.isOn(DashboardCard.NEEDS_YOU)
    val (factories, retryFactories) = rememberLoad(scopeId, wantsFactories, trigger = factoryTick) {
        if (wantsFactories) loadFactories(app, scopeId) else emptyList()
    }
    val waiting = DashboardSessions.needsYou(all).filter { app.notNow["session-${it.id}"] != NeedsYou.fingerprint(it.updated) }
    val questions = factories.value.orEmpty().flatMap { f -> f.questions.map { f to it } }
        .filter { (_, q) -> app.notNow["question-${q.id}"] == null }
    val waitCount = waiting.size + questions.size

    RefreshList(sessions.refreshing, { retrySessions(); retryFactories() }) {
        item(key = "hero") { Greeting(null, waitCount) }
        config.shown.forEach { card ->
            when (card) {
                DashboardCard.ASK -> item(key = card.id) { AskHomeCard(nav) }
                DashboardCard.NEEDS_YOU -> if (waitCount > 0) item(key = card.id) { NeedsYouHomeCard(waiting, questions, nav) }
                DashboardCard.WORKING -> item(key = card.id) { WorkingHomeCard(DashboardSessions.working(all), sessions, retrySessions, nav) }
                DashboardCard.RECENT -> item(key = card.id) { RecentHomeCard(DashboardSessions.recent(all), sessions, retrySessions, nav) }
                DashboardCard.FACTORIES -> item(key = card.id) { FactoriesHomeCard(factories, retryFactories, nav) }
                DashboardCard.TODAY -> item(key = card.id) { TodayHomeCard(nav) }
                DashboardCard.FACTS -> item(key = card.id) { FactsHomeCard(nav) }
                DashboardCard.BUILDS -> item(key = card.id) { BuildsHomeCard(nav) }
                DashboardCard.USAGE -> item(key = card.id) { UsageHomeCard() }
                DashboardCard.PULL_REQUESTS -> item(key = card.id) { PullRequestsHomeCard(nav) }
                DashboardCard.REMINDERS -> item(key = card.id) { RemindersHomeCard(nav) }
                DashboardCard.MEETINGS -> item(key = card.id) { MeetingsHomeCard(nav) }
            }
        }
        item(key = "nearby") { NearbyMindWheels(nav) }
        item(key = "customise") {
            TextButton(onClick = { nav.go(Screen.CustomiseHome) }, modifier = Modifier.padding(top = 12.dp)) {
                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Customise", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** One of Home's cards: a title, an optional link to all of it, and what it holds. */
@Composable
private fun DashCard(
    title: String,
    modifier: Modifier = Modifier,
    allLabel: String = "All",
    onAll: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 10.dp)) {
            Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                onAll?.let { TextButton(onClick = it) { Text(allLabel) } }
            }
            Column(Modifier.padding(end = 8.dp), content = content)
        }
    }
}

/** A compact line on a card: a status dot, a title and one line under it. */
@Composable
private fun DashLine(title: String, detail: String?, dot: Color?, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(dot ?: Color.Transparent, CircleShape))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun CardEmpty(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
}

/** Ask MindWheel: the composer, with voice; what is asked opens right here, with Open full screen. */
@Composable
private fun AskHomeCard(nav: Nav) {
    val app = LocalApp.current
    val x = extras
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)) {
                Box(Modifier.size(32.dp).background(x.brand, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = x.onBrand, modifier = Modifier.size(18.dp))
                }
                Text("Ask MindWheel", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp).semantics { heading() })
            }
            InlineSessionPanel(
                place = "home-ask",
                spec = NewSessionSpec(Mode.PLAN.id, assistant = true, ask = true),
                scopeId = app.currentScope,
                placeholder = "Ask anything…",
                nav = nav,
                hint = {
                    Text("Anything the Mac can do: start a meeting, find a decision, set up a factory. Type or talk.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                },
            )
        }
    }
}

/**
 * What waits for the user: sessions with a question (dismissed with `session.dismissQuestion`; one that was refused
 * something gets Not now) and factories' questions (`factory.question.skip` lets the factory decide). Each goes as
 * soon as the Mac says it no longer waits.
 */
@Composable
private fun NeedsYouHomeCard(waiting: List<SessionInfo>, questions: List<Pair<Factory, Factory.FactoryQuestion>>, nav: Nav) {
    val app = LocalApp.current
    val openLink = rememberBrowserOpener()
    var dismissing by remember { mutableStateOf(setOf<String>()) }
    var answering by remember { mutableStateOf(setOf<String>()) }
    val shownSessions = waiting.take(5)
    DashCard("Needs you", onAll = if (waiting.size > 5) ({ nav.go(Screen.Sessions(Mode.PLAN.id, SessionFilter.NEEDS_YOU.id)) }) else null,
        allLabel = "All ${waiting.size}") {
        shownSessions.forEach { s ->
            val key = "session-${s.id}"
            val previews = rememberWaitingPreviews(s)
            val blocked = s.state == "blocked"
            NeedsYouCard(
                title = s.title,
                text = s.question?.text?.takeIf { it.isNotBlank() } ?: s.waitsFor ?: if (s.asksArchive) "Asks to be archived." else SessionGroups.stateTitle(s.state),
                modifier = Modifier.padding(vertical = 4.dp),
                previews = previews,
                onPreviews = { nav.go(previewScreen(it)) },
                onLink = openLink,
                dismiss = if (blocked) CardDismiss.NOT_NOW else CardDismiss.DISMISS,
                dismissing = key in dismissing,
                onDismiss = {
                    if (blocked) app.notNow[key] = NeedsYou.fingerprint(s.updated)
                    else {
                        dismissing = dismissing + key
                        app.scope.launch {
                            try {
                                app.dismissQuestion(s.id)
                                app.notNow[key] = NeedsYou.fingerprint(s.updated)
                            } catch (e: Exception) {
                                app.notSent(e)
                            } finally {
                                dismissing = dismissing - key
                            }
                        }
                    }
                },
                onClick = { nav.go(Screen.SessionChat(s.id, s.title)) },
            ) {
                s.factoryText?.let {
                    Text("Factory: $it", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                }
                val options = s.question?.options.orEmpty()
                if (options.isNotEmpty()) {
                    if (key in answering) Loading(Modifier.padding(top = 6.dp), text = "Sending…")
                    else Column(Modifier.padding(top = 8.dp)) {
                        options.forEach { o ->
                            OutlinedButton(onClick = {
                                answering = answering + key
                                app.scope.launch {
                                    try {
                                        app.call("session.send", jsonOf("id" to s.id, "text" to o))
                                        app.notNow[key] = NeedsYou.fingerprint(s.updated)
                                    } catch (e: Exception) {
                                        app.notSent(e)
                                    } finally {
                                        answering = answering - key
                                    }
                                }
                            }, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) { Text(o) }
                        }
                    }
                }
            }
        }
        questions.take(5).forEach { (f, q) ->
            val key = "question-${q.id}"
            NeedsYouCard(
                title = f.name + (q.workItem?.let { " · #$it" } ?: ""),
                text = q.text,
                modifier = Modifier.padding(vertical = 4.dp),
                onLink = openLink,
                dismissing = key in dismissing,
                onDismiss = {
                    dismissing = dismissing + key
                    app.scope.launch {
                        try {
                            if (app.runAndReport("factory.question.skip", jsonOf("question" to q.id))?.ok == true) app.notNow[key] = q.id
                        } finally {
                            dismissing = dismissing - key
                        }
                    }
                },
                onClick = { nav.go(q.workItem?.let { Screen.FactoryItem(f.id, it, f.name) } ?: Screen.FactoryBoard(f.id, f.name)) },
            ) {
                if (key in answering) Loading(Modifier.padding(top = 6.dp), text = "Answering…")
                else if (q.options.isNotEmpty()) {
                    Column(Modifier.padding(top = 8.dp)) {
                        q.options.forEach { o ->
                            OutlinedButton(onClick = {
                                answering = answering + key
                                app.scope.launch {
                                    try {
                                        if (app.runAndReport("factory.answer", jsonOf("question" to q.id, "answer" to o))?.ok == true) app.notNow[key] = q.id
                                    } finally {
                                        answering = answering - key
                                    }
                                }
                            }, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) { Text(o) }
                        }
                    }
                }
            }
        }
    }
}

private fun sessionDetail(s: SessionInfo): String = listOfNotNull(
    s.factoryText?.let { "Factory: $it" } ?: s.kindTitle,
    s.updatedText.takeIf { it.isNotBlank() },
).joinToString(" · ")

@Composable
private fun WorkingHomeCard(working: List<SessionInfo>, state: Loaded<List<SessionInfo>>, retry: () -> Unit, nav: Nav) {
    DashCard("Working now", onAll = if (working.size > 5) ({ nav.go(Screen.Sessions(Mode.BUILD.id, SessionFilter.WORKING.id)) }) else null) {
        if (state.value == null) LoadStatus(state, retry, skeletonRows = 2)
        else if (working.isEmpty()) CardEmpty("No session is working right now.")
        working.take(5).forEach { s ->
            DashLine(s.title, s.progress?.let { "Working" } ?: sessionDetail(s).ifBlank { "Working" }, extras.running.dot, { nav.go(Screen.SessionChat(s.id, s.title)) })
        }
    }
}

@Composable
private fun RecentHomeCard(recent: List<SessionInfo>, state: Loaded<List<SessionInfo>>, retry: () -> Unit, nav: Nav) {
    DashCard("Recent sessions", onAll = { nav.go(Screen.Sessions(Mode.PLAN.id)) }) {
        if (state.value == null) LoadStatus(state, retry, skeletonRows = 3)
        else if (recent.isEmpty()) CardEmpty("No sessions yet. Ask MindWheel to start one.")
        recent.forEach { s ->
            DashLine(s.title, sessionDetail(s), if (s.canBeArchived) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                { nav.go(Screen.SessionChat(s.id, s.title)) })
        }
    }
}

/** One line per factory: what it does and how many items wait in each lane. */
@Composable
private fun FactoriesHomeCard(state: Loaded<List<Factory>>, retry: () -> Unit, nav: Nav) {
    val list = state.value.orEmpty()
    DashCard("Factories", onAll = { nav.go(Screen.Factories) }) {
        if (state.value == null) LoadStatus(state, retry, skeletonRows = 2)
        else if (list.isEmpty()) CardEmpty("No factories in this project.")
        list.forEach { f ->
            val counts = listOfNotNull(
                (f.lanes["working"] ?: f.tasks.size).takeIf { it > 0 }?.let { "$it working" },
                (f.lanes["needsYou"] ?: f.questions.size).takeIf { it > 0 }?.let { "$it need you" },
                f.lanes["review"]?.takeIf { it > 0 }?.let { "$it in review" },
                f.lanes["done"]?.takeIf { it > 0 }?.let { "$it done" },
            )
            val state = when (f.status) {
                "running" -> "Running"
                "paused" -> "Paused"
                "windingDown" -> "Finishing up"
                "never" -> "Not started"
                else -> "Stopped"
            }
            val dot = when {
                f.questions.isNotEmpty() || (f.lanes["needsYou"] ?: 0) > 0 -> extras.needsYou.dot
                f.status == "running" -> extras.running.dot
                else -> MaterialTheme.colorScheme.outlineVariant
            }
            DashLine(f.name, (listOf(state) + counts).joinToString(" · "), dot, { nav.go(Screen.FactoryBoard(f.id, f.name)) })
        }
    }
}

/** Today's calendar: what's still to come, the next with Start on Mac. */
@Composable
private fun TodayHomeCard(nav: Nav) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val (state, retry) = rememberLoad(rememberCurrentScope()) { app.runAction("calendar.upcoming", jsonOf("days" to 1)).takeIf { it.ok } }
    val data = state.value?.data
    val now = LocalTime.now()
    val events = data?.objects("events").orEmpty().map(CalendarEvent::parse)
        .filter { it.status != "cancelled" && it.status != "filed" }
        .filter { ev ->
            ev.status == "live" || ev.date != LocalDate.now().toString() ||
                runCatching { LocalTime.parse(CalendarEvent.clock(ev.end).padStart(5, '0')) }.getOrNull()?.isAfter(now) != false
        }
        .distinctBy { it.title to it.start }
    val nextId = data?.obj("next")?.text("id") ?: data?.text("next")
    DashCard("Today", onAll = { nav.go(Screen.MacMeeting) }) {
        if (state.value == null && state.loading) LoadStatus(state, retry, skeletonRows = 2)
        else if (events.isEmpty()) CardEmpty("Nothing more on your calendar today.")
        events.take(4).forEachIndexed { i, ev ->
            val isNext = ev.id == nextId || ev.status == "live" || (nextId == null && i == 0)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.widthIn(min = 56.dp).padding(end = 12.dp)) {
                    Text(CalendarEvent.clock(ev.start), style = MaterialTheme.typography.titleMedium,
                        color = if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    Text(CalendarEvent.clock(ev.end), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.weight(1f)) {
                    Text(ev.title, style = MaterialTheme.typography.bodyLarge)
                    if (ev.status == "live") {
                        Button(onClick = { nav.go(Screen.MacMeeting) }, modifier = Modifier.padding(top = 6.dp)) { Text("Open the live meeting") }
                    } else if (isNext && ev.canStart) {
                        Button(onClick = {
                            scope.launch { if (app.runAndReport("meeting.mac.start", jsonOf("event" to ev.id))?.ok == true) nav.go(Screen.MacMeeting) }
                        }, modifier = Modifier.padding(top = 6.dp)) {
                            Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Start on Mac", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FactsHomeCard(nav: Nav) {
    val (pending, retry) = rememberPendingFacts()
    val n = pending.value?.takeIf { it.supported }?.entries?.size
    DashCard("Facts to approve", onAll = { nav.go(Screen.FactsToApprove) }) {
        when {
            pending.value == null -> LoadStatus(pending, retry, skeletonRows = 1)
            n == null -> CardEmpty("Update MindWheel on the Mac to approve facts from here.")
            n == 0 -> CardEmpty("No facts wait for your yes or no.")
            else -> DashLine(if (n == 1) "1 fact to approve" else "$n facts to approve", "New facts proposed in your sessions", extras.needsYou.dot,
                { nav.go(Screen.FactsToApprove) })
        }
    }
}

@Composable
private fun BuildsHomeCard(nav: Nav) {
    val app = LocalApp.current
    val deliveries by app.deliveries.list.collectAsState()
    val latest = deliveries.maxByOrNull { it.created ?: Double.NEGATIVE_INFINITY }
    DashCard("Builds", onAll = { nav.go(Screen.Test) }, allLabel = "Testing") {
        if (latest == null) CardEmpty("No test builds yet.")
        else {
            val (words, dot) = when {
                latest.isBuilding -> "Building" to extras.running.dot
                latest.hasFailed -> "Build failed" to MaterialTheme.colorScheme.error
                latest.state == "installed" -> "Installed" to extras.done.dot
                else -> "Ready" to extras.done.dot
            }
            DashLine(latest.title, listOfNotNull(words, latest.label, latest.versionLabel).joinToString(" · "), dot, { nav.go(Screen.Test) })
        }
    }
}

@Composable
private fun UsageHomeCard() {
    val app = LocalApp.current
    val usage by app.usage.collectAsState()
    DashCard("Usage") {
        usage?.let { UsageSummary(it, Modifier.padding(vertical = 6.dp)) } ?: CardEmpty("The Mac hasn't said how much is used yet.")
    }
}

@Composable
private fun PullRequestsHomeCard(nav: Nav) {
    val app = LocalApp.current
    val (state, retry) = rememberLoad { (app.readAction("prs.reviews") { null } as? JsonObject)?.objects("reviews").orEmpty() }
    val reviews = state.value.orEmpty()
    DashCard("Pull requests", onAll = { nav.go(Screen.PullRequests) }) {
        if (state.value == null) LoadStatus(state, retry, skeletonRows = 2)
        else if (reviews.isEmpty()) CardEmpty("No pull request waits for your review.")
        reviews.take(5).forEach { r ->
            val id = r.text("id").orEmpty()
            DashLine("!$id ${r.string("title").orEmpty()}",
                listOfNotNull(r.string("author")?.takeIf { it.isNotBlank() }?.let { "by $it" }, r.string("repo"),
                    "draft".takeIf { r.bool("draft") == true }).joinToString(" · "),
                if (r.bool("required") == true) extras.needsYou.dot else MaterialTheme.colorScheme.outlineVariant,
                { nav.go(Screen.PullRequests) })
        }
    }
}

@Composable
private fun RemindersHomeCard(nav: Nav) {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.runAction("reminders.list", jsonOf("status" to "open")).takeIf { it.ok }?.data?.objects("reminders").orEmpty()
    }
    val open = Screen.ActionView("Reminders", "reminders.list", "Reminders and Goals", listOf("reminder", "list"), "Your open reminders.")
    val list = state.value.orEmpty()
    DashCard("Reminders", onAll = { nav.go(open) }) {
        if (state.value == null) LoadStatus(state, retry, skeletonRows = 2)
        else if (list.isEmpty()) CardEmpty("No open reminders.")
        list.take(5).forEach { r ->
            val due = r.string("due")?.takeIf { it.isNotBlank() }
            val overdue = due != null && runCatching { LocalDate.parse(due.take(10)).isBefore(LocalDate.now().plusDays(1)) }.getOrDefault(false)
            DashLine(r.string("title").orEmpty(), due?.let { "Due $it" }, if (overdue) extras.needsYou.dot else MaterialTheme.colorScheme.outlineVariant,
                { nav.go(open) })
        }
    }
}

@Composable
private fun MeetingsHomeCard(nav: Nav) {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.runAction("meetings.list", jsonOf("day" to LocalDate.now().toString(), "scope" to app.currentScope)).takeIf { it.ok }
    }
    val entries = state.value?.let { EntrySummary.list(it.data) }.orEmpty()
    DashCard("Meetings", onAll = { nav.go(Screen.Meetings) }) {
        if (state.value == null && state.loading) LoadStatus(state, retry, skeletonRows = 2)
        else if (entries.isEmpty()) CardEmpty("No meeting notes from today.")
        entries.take(5).forEach { e ->
            DashLine(e.title, e.summary.takeIf { it.isNotBlank() }, MaterialTheme.colorScheme.outlineVariant, { nav.go(Screen.Entry(e.id)) })
        }
    }
}

/** Customise: which cards Home shows and in what order, stored on the phone; Reset to default. */
@Composable
fun CustomiseHomeScreen() {
    val app = LocalApp.current
    val settings by app.settings.collectAsState()
    val config = remember(settings.dashboard) { DashboardConfig.parse(settings.dashboard) }
    fun save(c: DashboardConfig) = app.updateSettings { it.copy(dashboard = c.encode()) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text("Pick the cards Home shows and drag them into the order you want. Navigation stays in the menu.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        ReorderableCards(config, onToggle = { c, on -> save(config.toggled(c, on)) }, onMove = { c, to -> save(config.moved(c, to)) })
        OutlinedButton(onClick = { save(DashboardConfig.DEFAULT) }, enabled = !config.isDefault, modifier = Modifier.padding(vertical = 16.dp)) {
            Text("Reset to default")
        }
    }
}

/**
 * Every card with its switch, in order; drag one by its handle to move it. Screen readers get Move up and Move down
 * on each row instead.
 */
@Composable
private fun ReorderableCards(config: DashboardConfig, onToggle: (DashboardCard, Boolean) -> Unit, onMove: (DashboardCard, Int) -> Unit) {
    var order by remember(config) { mutableStateOf(config.cards) }
    var dragging by remember { mutableStateOf<DashboardCard?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableMapOf<DashboardCard, Int>() }
    fun indexOf(c: DashboardCard) = order.indexOfFirst { it.first == c }
    fun swap(a: Int, b: Int) {
        val l = order.toMutableList()
        val t = l[a]; l[a] = l[b]; l[b] = t
        order = l
    }
    fun finish(c: DashboardCard) {
        val to = indexOf(c)
        dragging = null
        offset = 0f
        if (to != config.cards.indexOfFirst { it.first == c }) onMove(c, to)
    }
    GroupCard {
        order.forEachIndexed { i, (card, on) ->
            key(card.id) {
                val lifted = dragging == card
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        .zIndex(if (lifted) 1f else 0f)
                        .graphicsLayer { translationY = if (lifted) offset else 0f; shadowElevation = if (lifted) 8f else 0f }
                        .background(if (lifted) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent, MaterialTheme.shapes.medium)
                        .onSizeChanged { heights[card] = it.height }
                        .semantics(mergeDescendants = true) {
                            customActions = listOfNotNull(
                                CustomAccessibilityAction("Move up") { onMove(card, i - 1); true }.takeIf { i > 0 },
                                CustomAccessibilityAction("Move down") { onMove(card, i + 1); true }.takeIf { i < order.lastIndex },
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp).padding(12.dp).pointerInput(card) {
                            detectDragGestures(
                                onDragStart = { dragging = card; offset = 0f },
                                onDragEnd = { finish(card) },
                                onDragCancel = { finish(card) },
                            ) { change, amount ->
                                change.consume()
                                offset += amount.y
                                val at = indexOf(card)
                                if (offset > 0 && at < order.lastIndex) {
                                    val h = heights[order[at + 1].first] ?: return@detectDragGestures
                                    if (offset > h / 2f) { swap(at, at + 1); offset -= h }
                                } else if (offset < 0 && at > 0) {
                                    val h = heights[order[at - 1].first] ?: return@detectDragGestures
                                    if (-offset > h / 2f) { swap(at, at - 1); offset += h }
                                }
                            }
                        },
                    )
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(card.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.Medium else null)
                        Text(card.about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = on, onCheckedChange = { onToggle(card, it) }, modifier = Modifier.padding(start = 8.dp))
                }
                if (i < order.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}
