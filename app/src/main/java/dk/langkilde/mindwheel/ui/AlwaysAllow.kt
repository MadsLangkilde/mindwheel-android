package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.ActionOutcome
import dk.langkilde.mindwheel.remote.RemoteException
import dk.langkilde.mindwheel.remote.jsonOf
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The always-allowed tools in plain words, and how to tell that a Mac doesn't know `session.allow_always` yet. */
object ToolPattern {
    const val ALLOW_ALWAYS = "session.allow_always"
    const val ALWAYS_ALLOWED = "tools.always_allowed"

    /**
     * A permission pattern as people say it: `Bash(git:*)` → "git commands", `Bash(npm test)` → "the command
     * “npm test”", `Bash` → "Any command", an MCP tool by its tool and server, any other tool by its name.
     */
    fun describe(pattern: String): String {
        val p = pattern.trim()
        val open = p.indexOf('(')
        val name = if (open > 0 && p.endsWith(")")) p.substring(0, open) else p
        val arg = if (open > 0 && p.endsWith(")")) p.substring(open + 1, p.length - 1).trim() else null
        if (name == "Bash") {
            if (arg.isNullOrEmpty() || arg == "*") return "Any command"
            val prefix = when {
                arg.endsWith(":*") -> arg.dropLast(2)
                arg.endsWith(" *") -> arg.dropLast(2)
                arg.endsWith("*") -> arg.dropLast(1)
                else -> return "The command “$arg”"
            }.trim()
            return "$prefix commands"
        }
        if (name.startsWith("mcp__")) {
            val parts = name.removePrefix("mcp__").split("__", limit = 2)
            return if (parts.size == 2) "${parts[1]} (${parts[0]})" else parts[0]
        }
        return name
    }

    /** What `tools.always_allowed` answers, from the outcome's data. */
    fun list(data: JsonObject): List<String> =
        (data["tools"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }

    /** The list after removing [pattern], for `set`. */
    fun without(list: List<String>, pattern: String): List<String> = list.filter { it != pattern }

    /** An older Mac answers an action it doesn't have with a failure that says it can't do it, or no such method. */
    fun isUnknown(outcome: ActionOutcome?, name: String): Boolean =
        outcome?.status == ActionOutcome.Status.FAILED && outcome.speech.startsWith("I can't do $name")

    fun isUnknown(e: Throwable): Boolean = e is RemoteException && (e.isMissingOnMac || e.code == dk.langkilde.mindwheel.remote.ErrorCodes.NOT_FOUND)
}

/** "Always Allow" for a refused session: offered unless the Mac has said it doesn't know `session.allow_always`. */
class AlwaysAllow(val offered: Boolean, val allow: suspend (session: String) -> Boolean)

@Composable
fun rememberAlwaysAllow(): AlwaysAllow {
    val app = LocalApp.current
    val mac by app.activeMac.collectAsState()
    var known by remember(mac) { mutableStateOf<Boolean?>(app.allowAlwaysKnown[mac]) }
    LaunchedEffect(mac) {
        if (known != null) return@LaunchedEffect
        runCatching { app.actionCatalog().first }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { list ->
            known = list.any { it.name == ToolPattern.ALLOW_ALWAYS }.also { app.allowAlwaysKnown[mac] = it }
        }
    }
    return AlwaysAllow(known != false) { id ->
        try {
            val o = app.runAction(ToolPattern.ALLOW_ALWAYS, jsonOf("id" to id))
            when {
                o.ok -> true
                ToolPattern.isUnknown(o, ToolPattern.ALLOW_ALWAYS) -> {
                    known = false
                    app.allowAlwaysKnown[mac] = false
                    app.problem("The Mac's MindWheel can't always allow yet. Update MindWheel on the Mac.")
                    false
                }
                else -> {
                    app.problem(o.speech.ifBlank { "That didn't work." })
                    false
                }
            }
        } catch (e: Exception) {
            if (ToolPattern.isUnknown(e)) {
                known = false
                app.allowAlwaysKnown[mac] = false
            }
            app.problem(e)
            false
        }
    }
}

/** Settings → Always allowed: what Claude may run in every session without asking, each with a way to take it back. */
@Composable
fun AlwaysAllowedScreen() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var removing by remember { mutableStateOf<String?>(null) }
    var override by remember { mutableStateOf<List<String>?>(null) }
    val (state, retry) = rememberLoad {
        val o = app.runAction(ToolPattern.ALWAYS_ALLOWED)
        when {
            o.ok -> ToolPattern.list(o.data)
            ToolPattern.isUnknown(o, ToolPattern.ALWAYS_ALLOWED) -> null
            else -> throw IllegalStateException(o.speech.ifBlank { "The Mac couldn't say." })
        }
    }
    val tools = override ?: state.value
    val list = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().fadingEdges(list), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "about") {
            Text(
                "Claude runs these in every session without asking. Allow one with Always Allow where a session was refused; remove it here to be asked again.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
        }
        item(key = "list") {
            when {
                tools == null && state.loading -> SkeletonRows(3)
                tools == null && state.error != null -> ErrorState(state.error, onRetry = retry)
                tools == null && state.value == null && !state.loading && state.error == null ->
                    ListEmptyState("The Mac's MindWheel can't list them yet. Update MindWheel on the Mac.")
                tools.isNullOrEmpty() -> ListEmptyState("Nothing is always allowed.")
                else -> GroupCard {
                    tools.forEachIndexed { i, t ->
                        val words = ToolPattern.describe(t)
                        ListRow(
                            words, subtitle = t.takeIf { it != words }, divider = i < tools.lastIndex,
                            trailing = {
                                if (removing == t) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
                                else IconButton(enabled = removing == null, onClick = {
                                    removing = t
                                    scope.launch {
                                        val rest = ToolPattern.without(tools, t)
                                        val o = app.runAndReport(ToolPattern.ALWAYS_ALLOWED, jsonOf("set" to JsonArray(rest.map(::JsonPrimitive))))
                                        if (o?.ok == true) override = ToolPattern.list(o.data).takeIf { o.data.containsKey("tools") } ?: rest
                                        removing = null
                                    }
                                }) {
                                    Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = "Remove $words", tint = MaterialTheme.colorScheme.error)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Allow for this session and Always Allow, for a refused session shown outside its chat (a Needs you card). */
@Composable
fun AllowButtons(session: String, modifier: Modifier = Modifier, onDone: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val alwaysAllow = rememberAlwaysAllow()
    var busy by remember(session) { mutableStateOf(false) }
    fun run(block: suspend () -> Boolean) {
        busy = true
        scope.launch {
            val ok = block()
            busy = false
            if (ok) onDone()
        }
    }
    ChipFlow(modifier) {
        androidx.compose.material3.Button(enabled = !busy, onClick = { run { app.runAndReport("session.allow", jsonOf("id" to session))?.ok == true } }) {
            Text("Allow for this session")
        }
        if (alwaysAllow.offered) androidx.compose.material3.OutlinedButton(enabled = !busy, onClick = { run { alwaysAllow.allow(session) } }) {
            Text("Always Allow")
        }
        if (busy) CircularProgressIndicator(Modifier.padding(top = 10.dp).size(18.dp), strokeWidth = 2.dp)
    }
}
