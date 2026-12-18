package dk.langkilde.mindwheel.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.AppUpdate
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.UpdateCheck
import dk.langkilde.mindwheel.remote.UpdateRun
import kotlinx.coroutines.launch

/** The running version on the Mac, as the last check or `hello` said. */
@Composable
private fun runningVersion(): String? {
    val app = LocalApp.current
    val check by app.updater.check.collectAsState()
    val hello by app.connection.lastHello.collectAsState()
    return check?.running?.takeIf { it.isNotBlank() } ?: hello?.appVersion
}

/**
 * "Update MindWheel" with the version running on the Mac, for Settings and More; only on a Mac that can update itself
 * from the phone. Says when a newer one is there.
 */
@Composable
fun UpdateMindWheelRow(nav: Nav, divider: Boolean = false) {
    val app = LocalApp.current
    val hello by app.connection.lastHello.collectAsState()
    if (hello?.canUpdate != true) return
    val check by app.updater.check.collectAsState()
    val running = runningVersion()
    val mac = app.connection.pairedMacName ?: "the Mac"
    val offer = check?.offer
    ListRow(
        "Update MindWheel",
        subtitle = when {
            offer != null -> "MindWheel ${offer.version} is available"
            running != null -> "MindWheel $running on $mac"
            else -> "Check for a new version on $mac"
        },
        onClick = { nav.go(Screen.UpdateMindWheel) }, divider = divider,
        leading = { IconBadge(Icons.Default.SystemUpdateAlt, size = 36.dp) },
        trailing = if (offer != null) ({ SparkBadge(1) }) else null,
    )
}

/**
 * Updating MindWheel on the Mac: the version it runs, a check when the screen opens and Check now, and when a newer
 * one is there, its notes and Update, which asks first. The update itself shows full screen ([UpdateProgressLayer]).
 */
@Composable
fun UpdateMindWheelScreen(nav: Nav) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val conn by app.connection.state.collectAsState()
    val check by app.updater.check.collectAsState()
    val checking by app.updater.checking.collectAsState()
    val problem by app.updater.problem.collectAsState()
    val running = runningVersion()
    val mac = app.connection.pairedMacName ?: "the Mac"
    var confirm by remember { mutableStateOf<UpdateCheck.Latest?>(null) }
    val connected = conn is ConnectionState.Connected
    LaunchedEffect(connected) { if (connected) app.updater.check() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
        item(key = "running") {
            SectionCard {
                Text(running?.let { "MindWheel $it" } ?: "MindWheel", style = MaterialTheme.typography.titleLarge)
                Text("Running on $mac", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ChipFlow(Modifier.padding(top = 10.dp)) {
                    if (checking) Loading(text = "Checking for a new version…")
                    else OutlinedButton(enabled = connected, onClick = { scope.launch { app.updater.check() } }) { Text("Check now") }
                }
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            }
        }
        val c = check
        val offer = c?.offer
        item(key = "state") {
            when {
                c == null -> Unit
                offer != null -> SectionCard {
                    Text("MindWheel ${offer.version} is available", style = MaterialTheme.typography.titleMedium)
                    offer.title?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp)) }
                    if (offer.beta) Box(Modifier.padding(top = 6.dp)) { InfoChip("Beta") }
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        offer.notes.forEach { n -> Text("• $n", style = MaterialTheme.typography.bodyMedium) }
                    }
                    Button(enabled = connected && !c.busy, onClick = { confirm = offer }, modifier = Modifier.padding(top = 12.dp).fillMaxWidth()) {
                        Text("Update and Restart")
                    }
                    if (c.busy) Text("An update is already under way on $mac.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
                c.available && !c.canInstall -> SectionCard {
                    Text("MindWheel ${c.latest?.version ?: ""} is available".replace("  ", " "), style = MaterialTheme.typography.titleMedium)
                    Text(c.reason ?: "This MindWheel can't update itself. Update it on $mac.", style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 4.dp))
                }
                else -> SectionCard {
                    Row2(Icons.Default.CheckCircle, "MindWheel is up to date", c.reason)
                }
            }
        }
    }

    confirm?.let { o ->
        ConfirmDialog(
            "Update MindWheel on $mac to ${o.version}?",
            "It restarts when it's done. Sessions that are working stop; they carry on when you send them a message.",
            "Update and Restart",
            onConfirm = { app.updater.install(o.version) },
            onDismiss = { confirm = null },
            destructive = false,
        )
    }
}

@Composable
private fun Row2(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String?) {
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = extras.done.dot, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Column(Modifier.padding(start = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/**
 * The update in progress, full screen over the app while it runs: the phase, a bar while it downloads, "Restarting
 * MindWheel…" while the phone waits for it (no offline message for this restart), then "MindWheel is updated to X"
 * with Done, which goes back to where the user was. A failure says what happened in plain words, with Try again.
 */
@Composable
fun UpdateProgressLayer(content: @Composable () -> Unit) {
    val app = LocalApp.current
    val run by app.updater.run.collectAsState()
    Box(Modifier.fillMaxSize()) {
        content()
        AnimatedVisibility(run.shows, enter = fadeIn(tween(220)), exit = fadeOut(tween(220))) {
            val shown = remember { mutableStateOf(run) }
            if (run.shows) shown.value = run
            ChromeTheme { UpdateProgressView(shown.value) }
        }
    }
}

@Composable
private fun UpdateProgressView(run: UpdateRun) {
    val app = LocalApp.current
    val mac = app.connection.pairedMacName ?: "the Mac"
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                while (true) {
                    val e = awaitPointerEvent()
                    e.changes.forEach { it.consume() }
                    if (e.changes.none { it.pressed }) break
                }
            }
        }.backdrop().systemBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(horizontal = 32.dp).widthIn(max = 440.dp).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(run::class, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "update-icon") { k ->
                when (k) {
                    UpdateRun.Done::class -> Icon(Icons.Default.CheckCircle, contentDescription = null, tint = extras.done.dot, modifier = Modifier.size(64.dp))
                    UpdateRun.Failed::class -> Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(64.dp))
                    else -> BrandMark(Modifier.size(64.dp))
                }
            }
            val version = when (run) {
                is UpdateRun.Starting -> run.version
                is UpdateRun.Going -> run.version
                is UpdateRun.Restarting -> run.version
                is UpdateRun.Done -> run.version
                is UpdateRun.Failed -> run.version
                UpdateRun.Idle -> ""
            }
            if (run !is UpdateRun.Done && run !is UpdateRun.Failed) {
                Text("Updating MindWheel to $version", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 18.dp))
            }
            Text(
                AppUpdate.phaseTitle(run),
                style = if (run is UpdateRun.Done || run is UpdateRun.Failed) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                color = if (run is UpdateRun.Done || run is UpdateRun.Failed) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = if (run is UpdateRun.Done || run is UpdateRun.Failed) 18.dp else 6.dp),
            )
            Box(Modifier.fillMaxWidth().padding(top = 18.dp).height(6.dp)) {
                val going = run as? UpdateRun.Going
                val fraction = going?.fraction
                when {
                    fraction != null -> {
                        val p by animateFloatAsState(fraction.toFloat(), tween(300), label = "fraction")
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(6.dp), drawStopIndicator = {})
                    }
                    run is UpdateRun.Starting || run is UpdateRun.Going || run is UpdateRun.Restarting ->
                        LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp))
                    else -> Unit
                }
            }
            val detail = when (run) {
                is UpdateRun.Going -> run.message.ifBlank { null } ?: run.fraction?.let { "${(it * 100).toInt()}%" }
                is UpdateRun.Restarting -> "MindWheel on $mac restarts with the new version, and the phone reconnects by itself."
                is UpdateRun.Done -> "The phone is connected to it again."
                is UpdateRun.Failed -> run.message
                else -> null
            }
            Text(detail.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, minLines = 2, modifier = Modifier.padding(top = 12.dp))
            Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (run) {
                    is UpdateRun.Done -> Button(onClick = { app.updater.dismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
                    is UpdateRun.Failed -> {
                        if (run.version.isNotBlank()) Button(onClick = { app.updater.dismiss(); app.updater.install(run.version) }, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                        TextButton(onClick = { app.updater.dismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Close") }
                    }
                    else -> Text("Keep the app open, or come back to it: it picks up where it is.", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
