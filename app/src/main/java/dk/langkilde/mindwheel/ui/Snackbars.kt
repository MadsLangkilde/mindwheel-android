package dk.langkilde.mindwheel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.LaunchState
import dk.langkilde.mindwheel.remote.RestartState
import dk.langkilde.mindwheel.remote.message
import kotlinx.coroutines.delay

/** A message that comes up from the bottom for a while: what it says, and what tapping its action or close does. */
data class Snack(
    val key: Any,
    val text: String,
    val error: Boolean = false,
    val action: String? = null,
    val onAction: (() -> Unit)? = null,
    val onDismiss: () -> Unit,
)

object SnackTiming {
    /**
     * How long a snack stays: long enough to read what it shows (two lines, or all of it once [expanded]), longer for
     * an error or one with something to tap, and never for good.
     */
    fun millis(text: String, error: Boolean, hasAction: Boolean, expanded: Boolean = false): Long {
        val base = when {
            hasAction -> 10_000L
            error -> 7_000L
            else -> 4_500L
        }
        val shown = if (expanded) text.length else minOf(text.length, SnackText.TWO_LINES)
        val reading = (shown / 30) * 1_000L
        return (base + reading).coerceAtMost(if (expanded) 20_000L else 14_000L)
    }
}

/** What a snack says: two lines at most, the rest on a tap. */
object SnackText {
    /** About what two lines of a snack hold on a narrow phone. */
    const val TWO_LINES = 110

    /** Whether [text] is likely more than two lines, so a tap shows the rest. */
    fun isLong(text: String): Boolean = text.length > TWO_LINES || text.count { it == '\n' } >= 2
}

/**
 * The one snack on screen: how a restart or start of MindWheel asked from the phone went, else the app's latest notice
 * ([MindWheelApp.notice]: an error, a reached limit, someone asking to join). It goes by itself after [SnackTiming]
 * or with its close button.
 */
@Composable
fun SnackbarHost(nav: Nav, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val notice by app.notice.collectAsState()
    val restart by app.connection.restart.collectAsState()
    val launch by app.connection.launch.collectAsState()
    val conn by app.connection.state.collectAsState()
    val dismissRestart = { app.connection.dismissRestart() }
    val snack: Snack? = when (val r = restart) {
        is RestartState.Unsaved -> Snack(r, "${r.macName} didn't restart: ${r.reason.trimEnd().removeSuffix(".")}. Restarting anyway loses those changes.",
            action = "Restart anyway", onAction = { app.connection.restartMac(force = true) }, onDismiss = dismissRestart)
        is RestartState.Failed -> Snack(r, r.message, error = true, onDismiss = dismissRestart)
        is RestartState.Done -> Snack(r, "MindWheel restarted on ${r.macName}.", onDismiss = dismissRestart)
        else -> null
    } ?: (launch as? LaunchState.Failed)?.takeIf { conn !is ConnectionState.Connected }?.let { l ->
        Snack(l, l.result.message(l.macName), error = true, onDismiss = { app.connection.dismissLaunch() })
    } ?: notice?.let { n ->
        Snack(n.id, n.text, error = n.error, action = n.action,
            onAction = n.route?.let { r -> { app.dismissNotice(); nav.follow(r) } }, onDismiss = { app.dismissNotice() })
    }
    var expanded by remember(snack?.key) { mutableStateOf(false) }
    // Every snack goes by itself, one with an action too; showing all of a long one gives it the time to read that.
    LaunchedEffect(snack?.key, expanded) {
        val s = snack ?: return@LaunchedEffect
        delay(SnackTiming.millis(s.text, s.error, s.action != null, expanded))
        s.onDismiss()
    }
    val shown = rememberLast(snack)
    AnimatedVisibility(
        snack != null, modifier,
        enter = slideInVertically(tween(240)) { it / 2 } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(200)) { it / 2 } + fadeOut(tween(160)),
    ) {
        shown?.let { SnackCard(it, expanded) { expanded = !expanded } }
    }
}

/** Two lines at most; a tap on a longer one shows all of it, and another folds it again. */
@Composable
private fun SnackCard(s: Snack, expanded: Boolean, onToggle: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = if (s.error) cs.errorContainer to cs.onErrorContainer else cs.inverseSurface to cs.inverseOnSurface
    val long = SnackText.isLong(s.text)
    Surface(
        color = bg, contentColor = fg, shape = MaterialTheme.shapes.large, shadowElevation = 6.dp, tonalElevation = 2.dp,
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (s.error) MwIcons.Failed else MwIcons.Info, contentDescription = null, modifier = Modifier.size(20.dp))
            Column(
                Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
                    .let { if (long) it.clickable(onClickLabel = if (expanded) "Show less" else "Show all", onClick = onToggle) else it }
                    .animateContentSize(),
            ) {
                Text(
                    s.text, style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (s.action != null && s.onAction != null) {
                TextButton(onClick = s.onAction) {
                    Text(s.action, color = if (s.error) fg else cs.inversePrimary, fontWeight = FontWeight.SemiBold)
                }
            }
            IconButton(onClick = s.onDismiss) { Icon(MwIcons.Close, contentDescription = "Close") }
        }
    }
}
