package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.GuestConnection
import dk.langkilde.mindwheel.remote.MemberRole
import dk.langkilde.mindwheel.remote.SharedFactory
import dk.langkilde.mindwheel.remote.TaskAdding
import dk.langkilde.mindwheel.remote.TaskRequest
import dk.langkilde.mindwheel.remote.TaskRequests
import dk.langkilde.mindwheel.remote.userMessage
import kotlinx.coroutines.launch

/** A request's status in a chip: waiting for approval, approved, declined, withdrawn, or couldn't be made. */
@Composable
fun RequestStatusChip(s: TaskRequest.Status, modifier: Modifier = Modifier) = StatusChip(s.title, when (s) {
    TaskRequest.Status.PENDING -> Status.WAITING
    TaskRequest.Status.APPROVED -> Status.DONE
    TaskRequest.Status.DECLINED, TaskRequest.Status.FAILED -> Status.FAILED
    TaskRequest.Status.WITHDRAWN -> Status.IDLE
}, modifier)

/** What a request adds, a line each, the first few with "and N more". */
@Composable
private fun RequestWhat(r: TaskRequest) {
    val shown = r.what.take(5)
    shown.forEach { t ->
        Text("• $t", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (r.what.size > shown.size) {
        Text("and ${r.what.size - shown.size} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    r.description?.takeIf { it.isNotBlank() && r.titles.size == 1 }?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

/**
 * One request that waits for the user's word: who wants to add what to which factory, a note to send with the
 * answer, Approve and Decline. [decide] answers it; it throws the Mac's sentence when that fails.
 */
@Composable
fun ApprovalCard(r: TaskRequest, modifier: Modifier = Modifier, decide: suspend (approve: Boolean, note: String?) -> Unit) {
    val scope = rememberCoroutineScope()
    var note by rememberSaveable(r.id) { mutableStateOf("") }
    var noting by rememberSaveable(r.id) { mutableStateOf(false) }
    var busy by remember(r.id) { mutableStateOf<Boolean?>(null) }
    var problem by remember(r.id) { mutableStateOf<String?>(null) }
    fun go(approve: Boolean) {
        busy = approve
        problem = null
        scope.launch {
            try { decide(approve, note) } catch (e: Exception) { problem = e.userMessage() } finally { busy = null }
        }
    }
    GroupCard(modifier.padding(bottom = 8.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(r.headline, style = MaterialTheme.typography.titleMedium)
            Text(r.who, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
            RequestWhat(r)
            if (noting) {
                OutlinedTextField(note, { note = it }, label = { Text("Note to ${r.byName.ifBlank { "them" }} (optional)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
            ChipFlow(Modifier.padding(top = 8.dp)) {
                Button(onClick = { go(true) }, enabled = busy == null) { Text(if (busy == true) "Approving…" else "Approve") }
                OutlinedButton(onClick = { go(false) }, enabled = busy == null) { Text(if (busy == false) "Declining…" else "Decline") }
                if (!noting) TextButton(onClick = { noting = true }, enabled = busy == null) { Text("Add a note") }
            }
        }
    }
}

/** A decided (or own) request in a list: what it was, how it went and the approver's note. */
@Composable
fun RequestRow(r: TaskRequest, divider: Boolean, withdraw: (suspend () -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    var busy by remember(r.id) { mutableStateOf(false) }
    var problem by remember(r.id) { mutableStateOf<String?>(null) }
    ListRow(
        if (r.mine) r.what.joinToString(", ").ifBlank { r.headline } else r.headline,
        subtitle = listOfNotNull(if (r.mine) r.factoryName else r.who, r.outcome.takeIf { !r.isPending }, problem).joinToString(" · "),
        divider = divider,
        below = {
            ChipFlow {
                RequestStatusChip(r.status)
                if (withdraw != null && r.isPending && r.mine) {
                    TextButton(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try { withdraw() } catch (e: Exception) { problem = e.userMessage() } finally { busy = false }
                        }
                    }) { Text(if (busy) "Withdrawing…" else "Withdraw") }
                }
            }
        },
    )
}

/**
 * On Home: task requests from other people that wait for the user's word, answerable right here. Nothing shows while
 * none wait, or on a Mac without approvals.
 */
@Composable
fun ApprovalsOnHome(nav: Nav) {
    val app = LocalApp.current
    if (!TaskRequests.supported(app.connection.hello)) return
    val tick = rememberEventTick(TaskRequests.CHANGED)
    val (state, reload) = rememberLoad("approvals-home", trigger = tick) {
        TaskRequest.list(app.call("factory.requests", TaskRequests.listParams(pendingOnly = true)))
    }
    val waiting = TaskRequests.needsYou(state.value.orEmpty())
    if (waiting.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        SectionTitle("Waiting for your approval · ${waiting.size}") {
            if (waiting.size > 2) TextButton(onClick = { nav.go(Screen.Approvals()) }) { Text("See all") }
        }
        waiting.take(2).forEach { r ->
            ApprovalCard(r) { approve, note ->
                app.call("factory.request.decide", TaskRequests.decideParams(r.id, approve, note))
                reload()
            }
        }
    }
}

/** On the phone's own factory: how many task requests wait on it, opening them. */
@Composable
fun FactoryApprovalsLine(factory: String, name: String, nav: Nav) {
    val app = LocalApp.current
    if (!TaskRequests.supported(app.connection.hello)) return
    val tick = rememberEventTick(TaskRequests.CHANGED)
    val (state, _) = rememberLoad("approvals", factory, trigger = tick) {
        TaskRequest.list(app.call("factory.requests", TaskRequests.listParams(factory, pendingOnly = true)))
    }
    val n = TaskRequests.needsYou(state.value.orEmpty()).size
    if (n == 0) return
    ChipFlow(Modifier.padding(top = 8.dp)) {
        OutlinedButton(onClick = { nav.go(Screen.Approvals(factory, name)) }) {
            Text(if (n == 1) "1 request waiting for approval" else "$n requests waiting for approval")
        }
    }
}

/** Every task request on the phone's Mac (or one factory's): the waiting ones to answer, then what was decided. */
@Composable
fun ApprovalsScreen(nav: Nav, factory: String?) {
    val app = LocalApp.current
    val tick = rememberEventTick(TaskRequests.CHANGED)
    val (state, reload) = rememberLoad("approvals-all", factory, trigger = tick) {
        TaskRequest.list(app.call("factory.requests", TaskRequests.listParams(factory)))
    }
    val all = TaskRequests.ordered(state.value.orEmpty())
    val waiting = TaskRequests.needsYou(all)
    val rest = all.filter { it !in waiting }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { LoadStatus(state, reload) }
        if (state.value != null) {
            item {
                SectionTitle("Waiting for your approval")
                if (waiting.isEmpty()) ListEmptyState("Nothing waits for your approval.")
            }
            items(waiting, key = { it.id }) { r ->
                ApprovalCard(r) { approve, note ->
                    app.call("factory.request.decide", TaskRequests.decideParams(r.id, approve, note))
                    reload()
                }
            }
            if (rest.isNotEmpty()) {
                item { SectionTitle("Decided") }
                item {
                    GroupCard {
                        rest.forEachIndexed { i, r -> RequestRow(r, divider = i < rest.lastIndex) }
                    }
                }
            }
            item {
                Text("People with a Member role add tasks for approval by default; an Admin adds directly and approves others'. Change it per factory in Share…, and roles in Network.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

// MARK: On someone else's MindWheel

/**
 * Adding tasks to a factory someone else shares: one per line. Straight in or sent for approval, as its owner lets
 * the phone's user; the Mac's line says which.
 */
@Composable
fun GuestAddTasks(c: GuestConnection, f: SharedFactory, onAdded: () -> Unit) {
    if (!f.mayAdd) return
    val scope = rememberCoroutineScope()
    var open by rememberSaveable(f.id) { mutableStateOf(false) }
    var text by rememberSaveable(f.id) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val titles = dk.langkilde.mindwheel.remote.QuickWork.titles(text)
    if (!open) {
        ChipFlow(Modifier.padding(top = 8.dp)) {
            OutlinedButton(onClick = { open = true; said = null }) {
                Text(if (f.adding == TaskAdding.APPROVAL) "Add tasks for approval" else "Add tasks")
            }
        }
        said?.let { (line, failed) ->
            Text(line, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
        }
        return
    }
    SectionTitle("Add tasks")
    OutlinedTextField(text, { text = it }, label = { Text("One task per line") }, minLines = 3, enabled = !busy,
        modifier = Modifier.fillMaxWidth())
    Text(if (f.adding == TaskAdding.APPROVAL) "They wait until the owner or an admin approves them." else "They go into the factory at once.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    ChipFlow(Modifier.padding(top = 8.dp)) {
        Button(enabled = titles.isNotEmpty() && !busy, onClick = {
            busy = true
            scope.launch {
                try {
                    val added = TaskRequests.added(c.rpc.call("work.create", TaskRequests.addParams(f.id, text), 60_000))
                    said = added.text to false
                    text = ""
                    open = false
                    c.refresh()
                    onAdded()
                } catch (e: Exception) {
                    said = e.userMessage() to true
                } finally { busy = false }
            }
        }) { Text(if (busy) "Sending…" else if (titles.size > 1) "Add ${titles.size} tasks" else "Add task") }
        TextButton(onClick = { open = false }, enabled = !busy) { Text("Cancel") }
    }
    said?.takeIf { it.second }?.let { Text(it.first, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
}

/**
 * Task requests on a factory someone else shares: the phone's own (with Withdraw while they wait) and, for an admin,
 * the others' waiting ones to approve or decline.
 */
@Composable
fun GuestRequests(c: GuestConnection, f: SharedFactory, role: MemberRole?) {
    val tick by c.requestsTick.collectAsState()
    val (state, reload) = rememberLoad("guest-requests", c.link.value.id, f.id, trigger = tick) {
        TaskRequest.list(c.rpc.call("factory.requests", TaskRequests.listParams(f.id)))
    }
    val all = TaskRequests.ordered(state.value.orEmpty())
    val toDecide = if (role == MemberRole.ADMIN) TaskRequests.needsYou(all) else emptyList()
    val mine = all.filter { it.mine }
    if (toDecide.isEmpty() && mine.isEmpty()) return
    if (toDecide.isNotEmpty()) {
        SectionTitle("Waiting for your approval · ${toDecide.size}")
        toDecide.forEach { r ->
            ApprovalCard(r) { approve, note ->
                c.rpc.call("factory.request.decide", TaskRequests.decideParams(r.id, approve, note))
                reload()
            }
        }
    }
    if (mine.isNotEmpty()) {
        SectionTitle("Your requests")
        GroupCard {
            mine.forEachIndexed { i, r ->
                RequestRow(r, divider = i < mine.lastIndex, withdraw = {
                    c.rpc.call("factory.request.withdraw", TaskRequests.withdrawParams(r.id))
                    reload()
                })
            }
        }
    }
}

/**
 * In a factory's sharing: how each role adds tasks to it, and exceptions for the people its rules name ([people],
 * key ids, named by [name]).
 */
@Composable
fun AddingTasksSection(
    adding: dk.langkilde.mindwheel.remote.FactoryAdding,
    people: List<String>,
    name: (String) -> String,
    onChange: (dk.langkilde.mindwheel.remote.FactoryAdding) -> Unit,
) {
    val ways = TaskAdding.entries.map { it.id to it.title }
    SectionTitle("Adding tasks")
    MemberRole.entries.forEach { r ->
        ChoiceField(r.title, adding.mode(r).id, ways) { id -> TaskAdding.of(id)?.let { onChange(adding.withRole(r, it)) } }
    }
    Text("You always add directly. With Needs approval, their tasks wait for you or an admin.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    if (people.isNotEmpty()) {
        SectionTitle("Exceptions")
        val choices = listOf("" to "As their role says") + ways
        people.forEach { id ->
            ChoiceField(name(id), adding.people[id]?.id ?: "", choices) { v -> onChange(adding.withPerson(id, TaskAdding.of(v))) }
        }
    }
}
