package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import dk.langkilde.mindwheel.remote.QuickWork
import dk.langkilde.mindwheel.remote.Scope
import dk.langkilde.mindwheel.remote.Scopes
import kotlinx.coroutines.launch

/** The New task form's choices, apart from the screen. */
internal object NewTaskRules {
    /**
     * The project the form starts in: the phone's, unless the factory it was opened from doesn't work there; then the
     * first project that factory works in.
     */
    fun startScope(current: String?, factory: Factory?, scopes: List<Scope>): String? {
        if (factory == null || factory.scopes.isEmpty()) return current
        if (Factory.relevant(listOf(factory), current, scopes).isNotEmpty()) return current
        return factory.scopes.firstOrNull { s -> scopes.isEmpty() || scopes.any { it.id == s } } ?: current
    }

    /** The factories to queue in: those of the project, and the one the form was opened from wherever it works. */
    fun choices(inProject: List<Factory>, opened: Factory?): List<Factory> =
        if (opened == null || inProject.any { it.id == opened.id }) inProject else listOf(opened) + inProject

    /** Starting it is offered while the factory isn't taking work. */
    fun offersStart(f: Factory): Boolean = f.status != "running"

    fun startLabel(f: Factory): String = if (f.status == "paused") "Resume ${f.name}" else "Start ${f.name}"

    fun startDetail(f: Factory): String = when (f.status) {
        "paused" -> "It's paused."
        "windingDown" -> "It's finishing up, then it stops."
        "never" -> "It hasn't run yet."
        else -> "It isn't running."
    }
}

/**
 * New tasks without a session: each line of the titles field becomes a task (or bug) in the project's tracker,
 * assigned to the user (`work.create`), optionally queued first in one of the project's factories, which can be
 * started at the same time. [factory]: opened from that factory's board, it is picked to begin with. What the Mac did
 * shows in the notice under the top bar.
 */
@Composable
fun NewTaskScreen(nav: Nav, factory: String? = null, factoryName: String? = null) {
    val app = LocalApp.current
    val ui = rememberCoroutineScope()
    val hello by app.connection.lastHello.collectAsState()
    val scopes = hello?.scopes.orEmpty()
    val current = rememberCurrentScope()

    var project by rememberSaveable { mutableStateOf(current) }
    var projectPicked by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var bug by rememberSaveable { mutableStateOf(false) }
    var queueIn by rememberSaveable { mutableStateOf(factory) }
    var start by rememberSaveable { mutableStateOf(true) }
    var creating by remember { mutableStateOf(false) }

    val (opened, _) = rememberLoad(factory) { if (factory == null) null else loadFactories(app, null).firstOrNull { it.id == factory } }
    LaunchedEffect(opened.value) {
        val f = opened.value ?: return@LaunchedEffect
        if (!projectPicked) project = NewTaskRules.startScope(current, f, scopes)
    }
    val (inProject, retryFactories) = rememberLoad(project) { loadFactories(app, project) }
    val factories = NewTaskRules.choices(inProject.value.orEmpty(), opened.value)
    val chosen = factories.firstOrNull { it.id == queueIn }
    val titles = QuickWork.titles(text)

    fun create() {
        if (creating || titles.isEmpty()) return
        creating = true
        ui.launch {
            try {
                val params = QuickWork.params(project, text, bug, description, chosen?.id ?: queueIn, start && chosen?.let(NewTaskRules::offersStart) == true)
                val r = QuickWork.Result.parse(app.call("work.create", params, timeoutMs = 5 * 60_000L))
                if (r.anyFailed) app.problem(r.text) else app.show(r.text)
                app.bumpRefresh()
                if (r.created.isNotEmpty()) {
                    text = ""
                    description = ""
                    nav.back()
                }
            } catch (e: Exception) {
                app.problem(e)
            } finally {
                creating = false
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Text(
            "Each line is a task. They go straight into the project's tracker, assigned to you, without starting a session.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        if (!QuickWork.supported(hello)) {
            NoticeBar("Update MindWheel on the Mac to make tasks from the phone.", Modifier.padding(vertical = 4.dp))
        }

        if (scopes.isNotEmpty()) {
            SectionTitle("Project")
            val groups = Scopes.grouped(scopes)
            groups.forEach { g ->
                if (g.title != null && groups.size > 1) {
                    Text(g.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
                }
                ChipFlow {
                    g.scopes.forEach { s ->
                        Choice(s.title, s.id == project) {
                            project = s.id
                            projectPicked = true
                            if (queueIn != null && queueIn != opened.value?.id) queueIn = null
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            text, { text = it },
            label = { Text("Tasks, one per line") },
            placeholder = { Text("Fix the login timeout\nAdd a logout button") },
            supportingText = { Text(if (titles.size > 1) "${titles.size} tasks" else "Each line becomes a task of its own.") },
            minLines = 3, maxLines = 10, enabled = !creating,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
        if (QuickWork.takesDescription(text)) {
            OutlinedTextField(
                description, { description = it },
                label = { Text("Description (optional)") },
                minLines = 2, maxLines = 8, enabled = !creating,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        ChipFlow(Modifier.padding(top = 8.dp)) {
            Choice("Task", !bug) { bug = false }
            Choice("Bug", bug) { bug = true }
        }

        SectionTitle("Queue in a factory")
        ChipFlow {
            Choice("Don't queue", queueIn == null) { queueIn = null }
            factories.forEach { f -> Choice(f.name, f.id == queueIn) { queueIn = f.id } }
            if (factories.none { it.id == queueIn } && queueIn != null && opened.value == null) {
                Choice(factoryName ?: "This factory", true) {}
            }
        }
        LoadStatus(inProject, retryFactories, skeletonRows = 1)
        if (inProject.value?.isEmpty() == true && opened.value == null) {
            ListEmptyState("No factory works in this project.")
        }
        chosen?.let { f ->
            Text("It takes them first, before what its rules pick.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            if (NewTaskRules.offersStart(f)) {
                SwitchRow(NewTaskRules.startLabel(f), start, { start = it }, detail = NewTaskRules.startDetail(f),
                    enabled = !creating)
            }
        }

        if (creating) {
            Loading(Modifier.padding(top = 12.dp), text = if (titles.size > 1) "Creating ${titles.size} tasks…" else "Creating the task…")
        } else {
            ChipFlow(Modifier.padding(top = 12.dp)) {
                Button(onClick = ::create, enabled = titles.isNotEmpty() && QuickWork.supported(hello)) { Text(QuickWork.createLabel(titles.size)) }
            }
        }
    }
}

/** Whether the Mac makes tasks without a session and queues them in factories (`quickWork`). */
@Composable
fun rememberQuickWork(): Boolean {
    val hello by LocalApp.current.connection.lastHello.collectAsState()
    return QuickWork.supported(hello)
}
