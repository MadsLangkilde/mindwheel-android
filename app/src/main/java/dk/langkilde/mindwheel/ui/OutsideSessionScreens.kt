package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.MindWheelApp
import dk.langkilde.mindwheel.remote.OutsideConversation
import dk.langkilde.mindwheel.remote.OutsideSession
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.text
import kotlinx.coroutines.launch

/**
 * `outside.list`: the sessions started in a terminal, Claude desktop or another app in the projects' folders. A Mac
 * that doesn't know it (older than outside sessions) gives none, and nothing shows.
 */
internal suspend fun loadOutsideSessions(app: MindWheelApp): List<OutsideSession> {
    val o = runCatching { app.runAction("outside.list") }.getOrNull() ?: return emptyList()
    return if (o.ok) OutsideSession.list(o.data) else emptyList()
}

/**
 * Carries [o] on in MindWheel (`outside.continue`): [carry] together or takeOver, [message] sent to it at once. Opens
 * the new session, says what became of the original, and is true when it worked; otherwise the Mac's words show.
 */
internal suspend fun continueOutside(app: MindWheelApp, nav: Nav, o: OutsideSession, carry: String, message: String? = null, replace: Boolean = false): Boolean {
    val r = app.runAndReport("outside.continue", jsonOf("id" to o.id, "carry" to carry, "message" to message?.takeIf { it.isNotBlank() }))
    if (r?.ok != true) return false
    val session = r.data.text("session")?.takeIf { it.isNotBlank() }
    app.show(o.continuedText(carry))
    app.bumpRefresh()
    if (session != null) {
        val screen = Screen.SessionChat(session, o.title)
        if (replace) nav.replace(screen) else nav.go(screen)
    }
    return true
}

/** Ignores [o], or shows it again (`outside.ignore`); true when the Mac took it. */
internal suspend fun ignoreOutside(app: MindWheelApp, o: OutsideSession, ignored: Boolean): Boolean {
    val r = app.runAndReport("outside.ignore", jsonOf("id" to o.id, "ignored" to ignored))
    if (r?.ok != true) return false
    val scopeTitle = o.scope?.let { s -> app.connection.hello?.scopes?.firstOrNull { it.id == s }?.title ?: s }
    app.show(if (ignored) o.ignoredText else o.shownAgainText(scopeTitle))
    return true
}

fun outsideIcon(origin: String): ImageVector = when (origin) {
    "terminal" -> Icons.Default.Terminal
    "desktop" -> Icons.Default.DesktopWindows
    else -> Icons.Default.Apps
}

/**
 * A session started outside MindWheel in Build's session list, under its scope: tap opens it to read; long-press
 * offers to work on it together, take it over, or ignore it (or show it again).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OutsideSessionRow(o: OutsideSession, indent: Int, nav: Nav) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var busy by remember(o.id) { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme

    fun act(block: suspend () -> Unit) {
        busy = true
        scope.launch { try { block() } finally { busy = false } }
    }

    Box {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth()
                    .combinedClickable(
                        onClickLabel = "Open ${o.title}", onLongClickLabel = "Session options",
                        onClick = { nav.go(Screen.OutsideSession(o.id, o.title)) }, onLongClick = { menu = true },
                    )
                    .heightIn(min = 56.dp)
                    .padding(start = (4 + indent * 20).dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(outsideIcon(o.origin), contentDescription = null, tint = cs.onSurfaceVariant,
                    modifier = Modifier.padding(end = 10.dp).size(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(o.title, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                    Text(o.caption(), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                if (busy) CircularProgressIndicator(Modifier.padding(start = 8.dp).size(16.dp), strokeWidth = 2.dp)
            }
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Open") }, onClick = { menu = false; nav.go(Screen.OutsideSession(o.id, o.title)) })
            DropdownMenuItem(text = { Text("Work on It Together") },
                onClick = { menu = false; act { continueOutside(app, nav, o, OutsideSession.TOGETHER) } })
            DropdownMenuItem(text = { Text("Take It Over") },
                onClick = { menu = false; act { continueOutside(app, nav, o, OutsideSession.TAKE_OVER) } })
            DropdownMenuItem(text = { Text(if (o.ignored) "Show Again" else "Ignore") },
                onClick = { menu = false; act { ignoreOutside(app, o, !o.ignored) } })
        }
    }
}

/**
 * A session started outside MindWheel: what was said in it (`outside.get`, read-only), and the choice to work on it
 * together, take it over, or ignore it. Writing in the box under it works on it together, with that message.
 */
@Composable
fun OutsideSessionScreen(nav: Nav, id: String, title: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val tick = rememberEventTick("outside.changed")
    val (state, retry) = rememberLoad(id, trigger = tick) {
        val o = app.runAction("outside.get", jsonOf("id" to id))
        if (o.ok) OutsideConversation.parse(o.data) else OutsideConversation(null, emptyList())
    }
    var busy by remember(id) { mutableStateOf<String?>(null) }
    var ignoredHere by remember(id) { mutableStateOf<Boolean?>(null) }
    var draft by rememberSaveable(id) { mutableStateOf("") }
    val conversation = state.value
    val o = conversation?.session?.let { s -> ignoredHere?.let { s.copy(ignored = it) } ?: s }

    fun act(what: String, block: suspend () -> Unit) {
        busy = what
        scope.launch { try { block() } finally { busy = null } }
    }

    fun send(o: OutsideSession) {
        val text = draft.trim()
        if (text.isEmpty()) return
        act("send") {
            if (continueOutside(app, nav, o, OutsideSession.TOGETHER, message = text, replace = true)) draft = ""
        }
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "head") {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(o?.title ?: title, style = MaterialTheme.typography.titleMedium)
                    LoadStatus(state, retry, skeletonRows = 3)
                    if (conversation != null && o == null) {
                        ListEmptyState("This session isn't found any more. It was carried on in MindWheel, its source is turned off " +
                            "in the Mac's Settings, or it is older than two weeks.")
                    }
                    if (o != null) OutsideHeader(o, busy, scope = app.connection.hello?.scopes?.firstOrNull { it.id == o.scope }?.title ?: o.scope,
                        onTogether = { act("together") { continueOutside(app, nav, o, OutsideSession.TOGETHER, replace = true) } },
                        onTakeOver = { act("takeOver") { continueOutside(app, nav, o, OutsideSession.TAKE_OVER, replace = true) } },
                        onIgnore = {
                            act("ignore") { if (ignoreOutside(app, o, !o.ignored)) ignoredHere = !o.ignored }
                        })
                }
            }
            if (o != null && conversation?.items.isNullOrEmpty()) {
                item(key = "empty") { ListEmptyState("Nothing to show from its conversation.") }
            }
            if (o != null) {
                itemsIndexed(conversation?.items.orEmpty(), key = { i, _ -> "i$i" }) { _, item ->
                    when (item.role) {
                        "tool" -> ChatBubble("tool", item.toolText)
                        "user" -> ChatBubble("user", item.text)
                        else -> ChatBubble("assistant", item.text)
                    }
                }
            }
        }
        if (o != null) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it }, enabled = busy == null,
                    placeholder = { Text("Write to it here to work on it together…") },
                    maxLines = 6, modifier = Modifier.weight(1f),
                )
                Button(enabled = busy == null && draft.isNotBlank(), onClick = { send(o) }, modifier = Modifier.padding(start = 8.dp)) {
                    if (busy == "send") CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Send")
                }
            }
        }
    }
}

@Composable
private fun OutsideHeader(o: OutsideSession, busy: String?, scope: String?, onTogether: () -> Unit, onTakeOver: () -> Unit, onIgnore: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(outsideIcon(o.origin), contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
            Text(o.caption(), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
        }
        val where = listOfNotNull(scope, o.cwd.takeIf { it.isNotBlank() }?.let(TrustAsk::tilde)).joinToString(" · ")
        if (where.isNotEmpty()) {
            SelectionContainer { Text(where, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
        }
        if (o.ignored) Text("Ignored: it shows under Ignored in the session list.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        ChipFlow(Modifier.padding(top = 2.dp)) {
            Button(enabled = busy == null, onClick = onTogether) { Text("Work on It Together") }
            OutlinedButton(enabled = busy == null, onClick = onTakeOver) { Text("Take It Over") }
            OutlinedButton(enabled = busy == null, onClick = onIgnore) { Text(if (o.ignored) "Show Again" else "Ignore") }
            if (busy != null && busy != "send") CircularProgressIndicator(Modifier.padding(top = 10.dp).size(18.dp), strokeWidth = 2.dp)
        }
        Text(o.togetherText, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Text(o.takeOverText, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        if (o.activeNow) {
            val warn = statusColors(Status.WAITING)
            Surface(color = warn.container, contentColor = warn.content, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.padding(top = 1.dp).size(16.dp))
                    Text(o.activeWarning, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        HorizontalDivider(Modifier.padding(top = 6.dp))
    }
}
