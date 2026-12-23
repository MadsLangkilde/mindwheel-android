package dk.langkilde.mindwheel.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dk.langkilde.mindwheel.remote.ActionOutcome
import dk.langkilde.mindwheel.remote.int
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.obj
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.string
import dk.langkilde.mindwheel.remote.text
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

@Composable
fun BacklogScreen(nav: Nav) {
    val app = LocalApp.current
    var mine by rememberSaveable { mutableStateOf(true) }
    var stateFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val (state, retry) = rememberLoad(rememberCurrentScope(), mine) {
        app.call("tracker.items", jsonOf("scope" to app.currentScope, "mine" to mine))
    }
    val items = state.value?.objects("items")?.map(WorkItem::parse).orEmpty()
    val states = items.map { it.state }.filter { it.isNotBlank() }.distinct()
    val shown = items.filter { (stateFilter == null || it.state == stateFilter) && (query.isBlank() || "#${it.id} ${it.title}".contains(query.trim(), true)) }
    RefreshList(state.refreshing, retry) {
        item {
            ChipFlow(Modifier.padding(top = 4.dp)) {
                Choice("Mine", mine) { mine = true }
                Choice("Everyone's", !mine) { mine = false }
            }
            if (states.size > 1) {
                ChipFlow(Modifier.padding(top = 4.dp)) {
                    Choice("Any state", stateFilter == null) { stateFilter = null }
                    states.forEach { s -> Choice(s, stateFilter == s) { stateFilter = if (stateFilter == s) null else s } }
                }
            }
            if (items.size > 8) {
                SearchField(query, { query = it }, "Filter by title or number", Modifier.padding(vertical = 4.dp))
            }
            ChipFlow(Modifier.padding(top = 4.dp)) {
                OutlinedButton(onClick = { nav.go(Screen.RunAction("workitem.create")) }) { Text("New work item") }
                TextButton(onClick = { nav.go(Screen.PullRequests) }) { Text("Pull requests") }
            }
            LoadStatus(state, retry)
            if (state.value != null && shown.isEmpty()) {
                EmptyState(
                    when {
                        query.isNotBlank() || stateFilter != null -> "Nothing matches the filter."
                        mine -> "Nothing is assigned to you."
                        else -> "No work items in this project."
                    },
                    actionLabel = if (mine && query.isBlank()) "Show everyone's" else null,
                    onAction = { mine = false },
                )
            }
        }
        items(shown, key = { it.id }) { w ->
            ListRow(
                "#${w.id} ${w.title}",
                subtitle = listOf(w.type, w.state, w.assignee.ifBlank { "Unassigned" }, w.sprintName).filter { it.isNotBlank() }.joinToString(" · "),
                onClick = { nav.go(Screen.WorkItemDetail(w.raw)) },
            )
        }
    }
}

@Composable
fun WorkItemScreen(raw: JsonObject) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val item = remember(raw) { WorkItem.parse(raw) }
    var busy by remember { mutableStateOf(false) }
    var comment by rememberSaveable { mutableStateOf("") }
    var assignee by rememberSaveable { mutableStateOf("") }
    var newState by rememberSaveable { mutableStateOf("") }
    var currentState by remember { mutableStateOf(item.state) }
    val (details, retryDetails) = rememberLoad(item.id) { app.runAction("workitem.get", jsonOf("id" to item.id)).data.string("text") }

    fun update(vararg change: Pair<String, Any?>, after: () -> Unit = {}) {
        busy = true
        scope.launch {
            val o = app.runAndReport("workitem.update", jsonOf("id" to item.id, "scope" to app.currentScope, *change))
            if (o?.ok == true) after()
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().scrollUnderBars().padding(bottom = 16.dp)) {
        Text("#${item.id} ${item.title}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 6.dp))
        ChipFlow {
            listOf(item.type, currentState, item.assignee.ifBlank { "Unassigned" }, item.sprintName).filter { it.isNotBlank() }
                .forEach { InfoChip(it) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))

        SectionTitle("State")
        val common = (listOf("New", "Active", "Resolved", "Closed") + item.state).filter { it.isNotBlank() }.distinct()
        ChipFlow {
            common.forEach { s -> Choice(s, s == currentState) { if (!busy && s != currentState) update("state" to s) { currentState = s } } }
        }
        SectionTitle("Assign")
        Button(onClick = { update("assignee" to "me") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Assign to me") }
        SectionTitle("Comment")
        OutlinedTextField(comment, { comment = it }, label = { Text("A comment for the tracker") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Button(
            onClick = { update("comment" to comment.trim()) { comment = "" } },
            enabled = !busy && comment.isNotBlank(), modifier = Modifier.padding(top = 8.dp),
        ) { Text("Post comment") }

        if (item.tasks.isNotEmpty()) {
            SectionTitle("Tasks")
            item.tasks.forEach { t -> ListRow(t.title, subtitle = listOf(t.state, t.assignee).filter { it.isNotBlank() }.joinToString(" · ")) }
        }
        MoreOptions {
            OutlinedTextField(assignee, { assignee = it }, label = { Text("Assign to (name or email)") }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { update("assignee" to assignee.trim()) }, enabled = !busy && assignee.isNotBlank()) { Text("Assign") }
            OutlinedTextField(newState, { newState = it }, label = { Text("Another state") }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { val s = newState.trim(); update("state" to s) { currentState = s } }, enabled = !busy && newState.isNotBlank()) { Text("Set state") }
            if (item.url.isNotBlank()) {
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, item.url.toUri())) }
                }) { Text("Open in the tracker") }
            }
        }
        SectionTitle("Details")
        LoadStatus(details, retryDetails, skeletonRows = 3)
        details.value?.takeIf { it.isNotBlank() }?.let {
            Card(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Text(markdownish(it), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
        }
    }
}

@Composable
fun FactoriesScreen(nav: Nav, only: String? = null) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { app.events.collect { if (it.name == "factory.changed") tick++ } }
    val scopeId = rememberCurrentScope()
    val (state, retry) = rememberLoad(scopeId, trigger = tick) { loadFactories(app, scopeId) }
    val factories = state.value.orEmpty().filter { f ->
        when (only) {
            "running" -> f.status == "running"
            "questions" -> f.questions.isNotEmpty()
            else -> true
        }
    }
    var deleting by remember { mutableStateOf<Factory?>(null) }
    var pending by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun run(action: String, params: JsonObject) {
        val id = params.text("factory")
        if (id != null && action in FACTORY_CONTROLS) pending = id to action
        scope.launch {
            try {
                app.runAndReport(action, params)
                retry()
            } finally {
                pending = null
            }
        }
    }

    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    ScrollToTopEffect { list.animateScrollToItem(0) }
    RefreshList(state.refreshing, retry, state = list) {
        item {
            Text(
                "A factory takes work items, builds them in sessions and opens pull requests, asking you when it needs to.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            ChipFlow(Modifier.padding(vertical = 4.dp)) {
                Button(onClick = { nav.go(Screen.FactoryEditor(null)) }) { Text("New factory") }
                TextButton(onClick = { nav.go(Screen.AllActions("Factories")) }) { Text("Factory actions") }
            }
            LoadStatus(state, retry)
            if (state.value != null && factories.isEmpty() && only != null) {
                ListEmptyState(if (only == "running") "No factory is running right now." else "No factory asks you anything right now.")
            } else if (state.value != null && factories.isEmpty()) {
                EmptyState(
                    if (scopeId == null) "No factories yet." else "No factory works in this project yet.", "Create one",
                    { nav.go(Screen.FactoryEditor(null)) },
                )
            }
        }
        items(factories, key = { it.id }) { f ->
            FactoryCard(f, nav, pending?.takeIf { it.first == f.id }?.second, ::run, onDelete = { deleting = f })
        }
    }
    deleting?.let { f ->
        ConfirmDialog(
            "Delete ${f.name}?",
            "The factory and its settings go away. If it is running, it stops first; sessions it started keep their work.",
            "Delete",
            onConfirm = { scope.launch { if (deleteFactory(app, f.id, f.name)) retry() } },
            onDismiss = { deleting = null },
        )
    }
}

/**
 * A factory in the list: its name, its state where the eye lands first (Running, Paused, Hasn't run…) with what needs
 * the user and what works, then what's in main. Tapping it opens its board; the options button holds starting,
 * pausing or stopping it, and Edit, Duplicate and Delete.
 */
@Composable
private fun FactoryCard(f: Factory, nav: Nav, pending: String?, run: (String, JsonObject) -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val open = { nav.go(Screen.FactoryBoard(f.id, f.name)) }
    val control = { action: String -> menu = false; run(action, jsonOf("factory" to f.id)) }
    Card(onClick = open, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.titleMedium)
                ChipFlow(Modifier.padding(top = 6.dp)) {
                    if (pending != null) Loading(text = factoryPendingText(pending))
                    else StatusChip(factoryStatusTitle(f.status), factoryStatus(f.status))
                    val needs = maxOf(f.lanes["needsYou"] ?: 0, f.questions.size)
                    if (needs > 0) StatusChip(if (needs == 1) "1 needs you" else "$needs need you", Status.NEEDS_YOU)
                    val counts = listOf("working" to "working", "review" to "in review", "done" to "done")
                        .mapNotNull { (k, label) -> f.lanes[k]?.takeIf { it > 0 }?.let { n -> "$n $label" } }
                    counts.forEach { InfoChip(it) }
                    if (counts.isEmpty() && f.tasks.isNotEmpty()) InfoChip("${f.tasks.size} working")
                }
                if (f.status == "windingDown" && pending == null) {
                    Text("Finishing the steps it's on, then it stops.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
                f.mainText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
            }
            androidx.compose.foundation.layout.Box {
                IconButton(onClick = { menu = true }, enabled = pending == null) { Icon(MwIcons.Ellipsis, contentDescription = "Options for ${f.name}") }
                GlassDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    when (f.status) {
                        "running" -> {
                            DropdownMenuItem(text = { Text("Pause") }, onClick = { control("factory.pause") })
                            DropdownMenuItem(text = { Text("Stop") }, onClick = { control("factory.stop") })
                        }
                        "paused" -> {
                            DropdownMenuItem(text = { Text("Resume") }, onClick = { control("factory.resume") })
                            DropdownMenuItem(text = { Text("Stop") }, onClick = { control("factory.stop") })
                        }
                        "windingDown" -> {
                            DropdownMenuItem(text = { Text("Keep Running") }, onClick = { control("factory.start") })
                            DropdownMenuItem(text = { Text("Stop Now") }, onClick = { control("factory.stop") })
                        }
                        else -> DropdownMenuItem(text = { Text("Start") }, onClick = { control("factory.start") })
                    }
                    androidx.compose.material3.HorizontalDivider()
                    DropdownMenuItem(text = { Text("Open the board") }, onClick = { menu = false; open() })
                    DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(MwIcons.Edit, null) },
                        onClick = { menu = false; nav.go(Screen.FactoryEditor(f.id)) })
                    DropdownMenuItem(text = { Text("Duplicate") }, leadingIcon = { Icon(MwIcons.Copy, null) },
                        onClick = { menu = false; nav.go(Screen.FactoryEditor(f.id, duplicate = true)) })
                    DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(MwIcons.Trash, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

/**
 * The software factories that work in [scopeId] (`factories.status` with `scope`; every one without). A Mac that
 * ignores `scope` sends them all, so they are also picked here by the scopes each says it works in.
 */
suspend fun loadFactories(app: dk.langkilde.mindwheel.MindWheelApp, scopeId: String?): List<Factory> {
    val o = app.runAction("factories.status", jsonOf("scope" to scopeId))
    if (!o.ok) throw IllegalStateException(o.speech.ifBlank { "The Mac couldn't list its factories." })
    val all = o.data.objects("factories").map(Factory::parse)
    return Factory.relevant(all, scopeId, app.connection.hello?.scopes.orEmpty())
}
