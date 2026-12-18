package dk.langkilde.mindwheel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ViewKanban
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.Answers
import dk.langkilde.mindwheel.remote.TrackerAsk
import kotlinx.coroutines.launch

/**
 * The session asks whether to move its work item on the board (`trackerAsk`), laid out calmly: a header with a board
 * icon and a close X (closes it without moving anything), the item's title, a quiet line with its type, state, column
 * and tracker, what happened, and why it asks although a rule matched. Then the primary "Move to <column> (stays
 * <state>)" or "Set to <state>", "Another column or state…" (the board's columns and the type's states, or a field
 * when the tracker is reached only through Claude), Leave It; and under them whether to remember the choice.
 * Answered with `session.tracker`; [onDone] once the Mac has it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrackerAskCard(session: String, ask: TrackerAsk, modifier: Modifier = Modifier, onDone: () -> Unit) {
    val app = LocalApp.current
    var busy by remember(session, ask) { mutableStateOf(false) }
    var other by remember(session, ask) { mutableStateOf(false) }
    var typed by rememberSaveable(session, ask.workItem) { mutableStateOf("") }
    var remember by remember(session, ask) { mutableStateOf<TrackerAsk.Remember?>(null) }
    fun send(params: kotlinx.serialization.json.JsonObject) {
        busy = true
        app.scope.launch {
            try {
                app.call("session.tracker", params)
                onDone()
            } catch (e: Exception) {
                if (e is dk.langkilde.mindwheel.remote.RemoteException && e.isUnknownMethod) app.problem("Update MindWheel on the Mac to answer this here.")
                else app.notSent(e)
            } finally {
                busy = false
            }
        }
    }
    val x = extras
    Surface(color = x.needsYou.container, contentColor = x.needsYou.content, shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ViewKanban, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Move #${ask.workItem} on the board?", style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f).padding(start = 8.dp).semantics { heading() })
                IconButton(onClick = { send(TrackerAsk.answer(session, null, false, null, dismiss = true)) }, enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = "Close without moving" }) {
                    Icon(Icons.Default.Close, contentDescription = null)
                }
            }
            Column(Modifier.padding(end = 12.dp).semantics(mergeDescendants = true) { contentDescription = ask.question }) {
                if (ask.title.isNotBlank()) Text(ask.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (ask.context.isNotBlank()) Text(ask.context, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = 0.72f),
                    modifier = Modifier.padding(top = 2.dp))
                ask.happened?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
                ask.reason?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp)) }
            }
            Column(Modifier.padding(end = 12.dp)) {
                if (busy) {
                    Loading(Modifier.padding(top = 8.dp), text = "Telling ${app.connection.pairedMacName ?: "the Mac"}…")
                    return@Column
                }
                ChipFlow(Modifier.padding(top = 10.dp)) {
                    val primary = TrackerAsk.primary(session, ask, remember)
                    ask.primaryTitle?.let { t -> if (primary != null) Button(onClick = { send(primary) }) { Text(t) } }
                    OutlinedButton(onClick = { other = !other }) { Text("Another column or state…") }
                    OutlinedButton(onClick = { send(TrackerAsk.answer(session, null, true, remember)) }) { Text("Leave It") }
                }
                AnimatedVisibility(other, enter = CalmEnter, exit = CalmExit) {
                    Column(Modifier.padding(top = 6.dp)) {
                        val columns = ask.otherColumns.filter { it.name != ask.suggestedColumn }
                        val states = ask.otherStates.filter { ask.suggestedColumn != null || it != ask.suggested }
                        if (columns.isNotEmpty()) {
                            Text("Columns", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 2.dp))
                            ChipFlow(Modifier.padding(top = 2.dp)) {
                                columns.forEach { c ->
                                    OutlinedButton(onClick = { send(TrackerAsk.answer(session, null, false, remember, column = c.name)) }) {
                                        Text(c.name + if (c.state.isNotBlank() && c.state != c.name) " (${c.state})" else "")
                                    }
                                }
                            }
                        }
                        if (states.isNotEmpty()) {
                            Text("States", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                            ChipFlow(Modifier.padding(top = 2.dp)) {
                                states.forEach { st -> OutlinedButton(onClick = { send(TrackerAsk.answer(session, st, false, remember)) }) { Text(st) } }
                            }
                        }
                        if (columns.isEmpty() && states.isEmpty()) {
                            OutlinedTextField(typed, { typed = it }, label = { Text("State") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextButton(enabled = typed.isNotBlank(), onClick = { send(TrackerAsk.answer(session, typed.trim(), false, remember)) }) { Text("Move") }
                        }
                    }
                }
                if (ask.remember.isNotEmpty()) {
                    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        Text("Remember:", style = MaterialTheme.typography.labelMedium)
                        FilterChip(selected = remember == null, onClick = { remember = null }, label = { Text("Just this once") })
                        ask.remember.forEach { r -> FilterChip(selected = remember == r, onClick = { remember = r }, label = { Text(r.title) }) }
                    }
                }
            }
        }
    }
}

/**
 * What a session that needs the user waits on, when its transcript has nothing to answer (the question came as
 * prose, from an older reply, or the transcript isn't in yet): the question with its options, Yes and No for a
 * yes-or-no one, and the message box below for an answer of one's own. With no question at all it says what it
 * waits for, so a "needs you" never opens onto nothing.
 */
@Composable
fun WaitingQuestionCard(
    question: WaitingQuestion?, waitsFor: String?, enabled: Boolean, onAnswer: (String) -> Unit, onDismiss: (() -> Unit)?,
    onPreviews: (dk.langkilde.mindwheel.remote.ChatPreviews) -> Unit = {},
) {
    val text = question?.text?.takeIf { it.isNotBlank() } ?: waitsFor ?: "It waits for your reply."
    val options = Answers.options(text, question?.options.orEmpty())
    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(top = 6.dp).heightAtMost(0.45f)) {
        NeedsYouCard(
            title = if (options.isEmpty()) "It waits for your reply" else "It asks you",
            text = text,
            modifier = Modifier.verticalScroll(rememberScrollState()),
            previews = question?.previews, onPreviews = onPreviews,
            dismiss = if (onDismiss != null) CardDismiss.DISMISS else null,
            onDismiss = { onDismiss?.invoke() },
        ) {
            if (options.isNotEmpty()) {
                ChipFlow(Modifier.padding(top = 8.dp)) {
                    val parsed = options.map(dk.langkilde.mindwheel.remote.ReplyParts::option)
                    val lead = parsed.indexOfFirst { it.recommended }.takeIf { it >= 0 } ?: 0
                    parsed.forEachIndexed { i, o ->
                        if (i == lead) Button(enabled = enabled, onClick = { onAnswer(options[i]) }) { Text(o.label) }
                        else OutlinedButton(enabled = enabled, onClick = { onAnswer(options[i]) }) { Text(o.label) }
                    }
                }
            }
            Text(if (options.isEmpty()) "Write your answer below." else "Or write your own answer below.",
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
