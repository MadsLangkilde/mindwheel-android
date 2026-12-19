package dk.langkilde.mindwheel.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.InstanceSwitch
import dk.langkilde.mindwheel.remote.LaunchState
import dk.langkilde.mindwheel.remote.RestartState
import dk.langkilde.mindwheel.remote.canRestartMindWheel
import dk.langkilde.mindwheel.remote.canStartMindWheel
import kotlinx.coroutines.delay

/**
 * When the offline overlay shows: only once the Mac has been away for [delayMs], so a blip (a quick reconnect, the
 * fresh socket after the background) never flashes it, and never before pairing. Coming back to the front starts the
 * wait over ([shown]): what happened in the background doesn't show at once. Everything under it stays as it was.
 */
data class OverlayGate(val since: Long? = null, val delayMs: Long = DELAY_MS) {
    /** The connection is [away] (or back) at [now]. */
    fun update(away: Boolean, now: Long): OverlayGate = when {
        !away -> copy(since = null)
        since == null -> copy(since = now)
        else -> this
    }

    fun shows(now: Long): Boolean = since != null && now - since >= delayMs

    /** The app came to the front at [now]: a Mac that is away gets the full delay from now to come back. */
    fun shown(now: Long): OverlayGate = if (since != null) copy(since = now) else this

    /** How long until it shows, or null while the Mac is there. */
    fun showsIn(now: Long): Long? = since?.let { (it + delayMs - now).coerceAtLeast(0) }

    companion object {
        const val DELAY_MS = 4_000L

        /**
         * Whether [state] counts as the Mac being away: not connected, but paired and allowed in, and not while
         * MindWheel restarts for an update the phone started ([restartingQuietly]), which shows its own progress.
         */
        fun away(state: ConnectionState, restartingQuietly: Boolean = false): Boolean =
            !restartingQuietly && state !is ConnectionState.Connected && state !is ConnectionState.NotPaired && state !is ConnectionState.Unauthorized
    }
}

/** What the overlay's card says: a title, a quieter line, and which buttons it offers. */
data class OverlayText(val title: String, val detail: String?, val start: Boolean = false, val restart: Boolean = false, val connect: Boolean = false) {
    companion object {
        fun of(state: ConnectionState, mac: String, switching: InstanceSwitch?, restart: RestartState, launch: LaunchState, canStart: Boolean, canRestart: Boolean): OverlayText {
            switching?.let { return OverlayText("Switching to ${it.name}…", "MindWheel restarts on $mac, and the phone reconnects by itself.") }
            when (restart) {
                is RestartState.Asking -> return OverlayText("Asking $mac to restart MindWheel…", null)
                is RestartState.Restarting -> return OverlayText("Restarting MindWheel on $mac…", "The phone reconnects by itself.")
                else -> Unit
            }
            when (launch) {
                is LaunchState.Asking -> return OverlayText("Starting MindWheel on $mac…", null)
                is LaunchState.Starting -> return OverlayText(
                    if (launch.wasRunning) "Connecting to $mac…" else "Starting MindWheel on $mac…",
                    if (launch.wasRunning) "MindWheel is running there." else "It takes a few seconds.",
                )
                else -> Unit
            }
            return when (state) {
                is ConnectionState.MacClosed -> when {
                    state.notAnswering && state.canStart -> OverlayText("MindWheel doesn't answer on $mac",
                        "It may be stuck, or closed. Restart it from here, or open it on $mac.", start = true, restart = true, connect = true)
                    !state.canStart -> OverlayText("MindWheel isn't running on $mac", "Open it there, and the phone connects by itself.", connect = true)
                    else -> OverlayText("MindWheel is closed on $mac", "Start it from here, or open it there.", start = true, connect = true)
                }
                is ConnectionState.Unreachable -> OverlayText("Can't reach $mac", state.problem.message(mac), start = canStart, restart = canRestart)
                is ConnectionState.Reconnecting -> OverlayText("Reconnecting to $mac…", state.problem.message(mac), restart = canRestart)
                is ConnectionState.Connecting -> OverlayText(if (state.wasConnected) "Reconnecting to $mac…" else "Connecting to $mac…", null)
                else -> OverlayText("Reconnecting to $mac…", null)
            }
        }
    }
}

/**
 * Lays [content] out as always and, once the Mac has been away for a moment ([OverlayGate]), a translucent blurred
 * scrim over it with a small card: what is happening, a quiet indicator, Retry now, Choose another MindWheel when there
 * are several, and "Your changes are kept". It takes taps meant for what is under it, but changes nothing there:
 * scroll, edit mode, drafts and open sheets stay as they are. The one place something floats over content, as asked.
 */
@Composable
fun OfflineOverlayHost(onChooseMac: () -> Unit, content: @Composable (offline: Boolean) -> Unit) {
    val app = LocalApp.current
    val conn by app.connection.state.collectAsState()
    val switching by app.connection.switching.collectAsState()
    val restart by app.connection.restart.collectAsState()
    val launch by app.connection.launch.collectAsState()
    val pairings by app.connection.pairings.collectAsState()
    val quietUntil by app.connection.quietUntil.collectAsState()
    val shownAt by app.shownAt.collectAsState()
    var gate by remember { mutableStateOf(OverlayGate()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val away = OverlayGate.away(conn, restartingQuietly = quietUntil > System.currentTimeMillis())
    LaunchedEffect(quietUntil) {
        val left = quietUntil - System.currentTimeMillis()
        if (left > 0) {
            delay(left)
            now = System.currentTimeMillis()
        }
    }
    LaunchedEffect(away, shownAt) {
        gate = gate.update(away, System.currentTimeMillis()).let { if (shownAt > 0) it.shown(maxOf(shownAt, it.since ?: 0)) else it }
        now = System.currentTimeMillis()
        gate.showsIn(now)?.let { wait ->
            delay(wait)
            now = System.currentTimeMillis()
        }
    }
    val shows = gate.shows(now)
    val blur by animateFloatAsState(if (shows) 24f else 0f, tween(260), label = "blur")
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().let { if (blur > 0f && Build.VERSION.SDK_INT >= 31) it.blur(blur.dp) else it }) { content(shows) }
        AnimatedVisibility(shows, enter = fadeIn(tween(260)), exit = fadeOut(tween(220))) { ChromeTheme {
            val mac = (conn as? ConnectionState.MacClosed)?.macName ?: pairings.active?.macName ?: "your Mac"
            val text = OverlayText.of(conn, mac, switching, restart, launch, canStartMindWheel(pairings.active, conn), canRestartMindWheel(pairings.active, conn))
            // A full-screen message over the kept screen. Its own buttons get taps first (the scrim only takes what they
            // leave, in the Main pass); nothing reaches the screen beneath.
            // Frosted over the blurred screen where the phone blurs; nearly solid where it can't, so the text still reads.
            val blurs = Build.VERSION.SDK_INT >= 31
            val scrim = if (androidx.compose.foundation.isSystemInDarkTheme()) Color(0xFF0B0F12).copy(alpha = if (blurs) 0.62f else 0.92f)
            else Color(0xFFF6F7F8).copy(alpha = if (blurs) 0.58f else 0.93f)
            Box(
                Modifier.fillMaxSize().background(scrim).pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        while (true) {
                            val e = awaitPointerEvent()
                            e.changes.forEach { it.consume() }
                            if (e.changes.none { it.pressed }) break
                        }
                    }
                }.systemBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
                OverlayCard(text, several = pairings.macs.size > 1, onChooseMac = onChooseMac)
            }
        } }
    }
}

@Composable
private fun OverlayCard(text: OverlayText, several: Boolean, onChooseMac: () -> Unit) {
    val app = LocalApp.current
    val launch by app.connection.launch.collectAsState()
    Column(
        Modifier.padding(horizontal = 20.dp).widthIn(max = 420.dp).fillMaxWidth()
            .glass(androidx.compose.foundation.shape.RoundedCornerShape(Radii.tile), lifted = true)
            .padding(horizontal = 22.dp, vertical = 26.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PulseRing()
        Text(text.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
        text.detail?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp))
        }
        Column(Modifier.fillMaxWidth().padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val asking = launch is LaunchState.Asking || launch is LaunchState.Starting
            if (text.start) {
                Button(enabled = !asking, onClick = { app.connection.startMac() }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (asking) "Starting…" else "Start MindWheel")
                }
            }
            if (text.restart) RestartMindWheelButton(outlined = text.start, short = true)
            val retry = { if (text.connect) app.connection.connectNow() else app.connection.retryNow() }
            if (text.start || text.restart) OutlinedButton(onClick = retry, modifier = Modifier.fillMaxWidth()) { Text("Retry now") }
            else Button(onClick = retry, modifier = Modifier.fillMaxWidth()) { Text("Retry now") }
            if (several) TextButton(onClick = onChooseMac) { Text("Choose another MindWheel") }
        }
        Text("Your changes are kept", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp))
    }
}

/** A calm indicator: a dot in the accent with a ring that breathes out from it. */
@Composable
private fun PulseRing() {
    val accent = MaterialTheme.colorScheme.primary
    val t = rememberInfiniteTransition(label = "pulse")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "p")
    Box(Modifier.size(72.dp).drawBehind {
        drawCircle(accent.copy(alpha = (1f - p) * 0.45f), radius = size.minDimension / 2 * (0.35f + 0.65f * p))
        drawCircle(accent, radius = 8.dp.toPx())
    })
}
