package dk.langkilde.mindwheel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.voice.LiveOverlay
import kotlin.math.sin
import kotlinx.coroutines.launch

/** What the overlay's buttons do. */
class LiveOverlayActions(
    val sendNow: () -> Unit = {},
    val discard: () -> Unit = {},
    val end: () -> Unit = {},
    val stopSpeaking: () -> Unit = {},
    val stopWork: () -> Unit = {},
    val resume: () -> Unit = {},
    val dismissNotice: () -> Unit = {},
)

/**
 * Live voice over the lower part of the chat, like talking live in Claude's or Gemini's app: a soft teal orb that moves
 * with the microphone, the words as they are recognised (large, the newest emphasised), a thin line counting down the
 * pause before they go, and Send now, Cancel and End voice. Thinking and Speaking show the same way; the reply being
 * read shows small, and tapping it stops the reading. The one thing in the app that floats over content, as asked.
 */
@Composable
fun LiveVoiceOverlay(state: LiveOverlay, level: Float, actions: LiveOverlayActions, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
        color = cs.surfaceContainerHigh,
        shadowElevation = 12.dp,
        tonalElevation = 3.dp,
    ) {
        Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 12.dp).animateContentSize(tween(220))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VoiceOrb(state.state, level, Modifier.size(52.dp))
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(state.state.title, style = MaterialTheme.typography.titleMedium, color = cs.primary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    if (state.engine.isNotBlank()) {
                        Text(state.engine, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                }
                IconButton(onClick = actions.end, modifier = Modifier.semantics { contentDescription = "End voice" }) {
                    Icon(Icons.Default.Close, contentDescription = null)
                }
            }
            state.notice?.let { NoticeBar(it, Modifier.padding(top = 8.dp, end = 8.dp), error = true, onDismiss = actions.dismissNotice) }
            LiveWords(state, Modifier.padding(top = 10.dp, end = 8.dp))
            TurnCountdown(state.lastWordsAt, state.turnEndsAt, Modifier.padding(top = 10.dp, end = 8.dp))
            state.speaking?.let { said ->
                Text(
                    said, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp, end = 8.dp).fillMaxWidth()
                        .clickable(onClickLabel = "Stop speaking") { actions.stopSpeaking() },
                )
            }
            ChipFlow(Modifier.padding(top = 10.dp)) {
                if (state.canSend) {
                    Button(onClick = actions.sendNow) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Send now", modifier = Modifier.padding(start = 8.dp))
                    }
                }
                if (state.canDiscard) OutlinedButton(onClick = actions.discard) { Text("Cancel") }
                when (state.state) {
                    LiveOverlay.State.SPEAKING -> OutlinedButton(onClick = actions.stopSpeaking) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Stop speaking", modifier = Modifier.padding(start = 6.dp))
                    }
                    LiveOverlay.State.PAUSED -> OutlinedButton(onClick = actions.resume) { Text("Resume") }
                    else -> if (state.canStopWork) OutlinedButton(onClick = actions.stopWork) { Text("Stop the work") }
                }
                TextButton(onClick = actions.end) { Text("End voice") }
            }
        }
    }
}

/** The words as they come: what is kept quieter, the newest words full strength; a hint until there are any. */
@Composable
private fun LiveWords(state: LiveOverlay, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    LaunchedEffect(state.words) { scroll.animateScrollTo(scroll.maxValue) }
    Box(modifier.fillMaxWidth().heightIn(min = 36.dp, max = 168.dp).verticalScroll(scroll)) {
        if (state.words.isEmpty()) {
            Text(
                when (state.state) {
                    LiveOverlay.State.LISTENING -> "Go ahead, I'm listening."
                    LiveOverlay.State.STARTING -> "Getting the microphone ready…"
                    LiveOverlay.State.THINKING, LiveOverlay.State.WORKING -> "Say more any time; it waits for the turn under way."
                    LiveOverlay.State.SPEAKING -> "Talk to interrupt."
                    LiveOverlay.State.PAUSED -> "Another app has the audio."
                },
                style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant,
            )
        } else {
            Text(
                buildAnnotatedString {
                    if (state.earlier.isNotBlank()) withStyle(SpanStyle(color = cs.onSurface.copy(alpha = 0.72f))) { append(state.earlier) }
                    if (state.earlier.isNotBlank() && state.latest.isNotBlank()) append(" ")
                    if (state.latest.isNotBlank()) withStyle(SpanStyle(color = cs.onSurface, fontWeight = FontWeight.SemiBold)) { append(state.latest) }
                },
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** A thin line filling up through the pause after the last words; full, the turn goes. */
@Composable
private fun TurnCountdown(from: Long?, until: Long?, modifier: Modifier) {
    AnimatedVisibility(from != null && until != null, enter = fadeIn(), exit = fadeOut()) {
        val progress by produceState(0f, from, until) {
            if (from == null || until == null || until <= from) return@produceState
            while (true) {
                val now = withFrameMillis { System.currentTimeMillis() }
                value = ((now - from).toFloat() / (until - from)).coerceIn(0f, 1f)
                if (value >= 1f) break
            }
        }
        Column(modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { progress }, modifier = Modifier.fillMaxWidth().height(3.dp),
                strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
            )
            Text("Sends when you pause", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/**
 * The live visual: a soft brand-teal orb that swells with the microphone while listening, breathes while the phone
 * speaks, and turns a thin arc while it thinks.
 */
@Composable
fun VoiceOrb(state: LiveOverlay.State, level: Float, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val teal = cs.primary
    val listening = state == LiveOverlay.State.LISTENING
    val swell by animateFloatAsState(if (listening) level else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "swell")
    val t = rememberInfiniteTransition(label = "orb")
    val phase by t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(2_400, easing = LinearEasing)), label = "phase")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1_100, easing = LinearEasing), RepeatMode.Restart), label = "spin")
    val dim = state == LiveOverlay.State.STARTING || state == LiveOverlay.State.PAUSED
    Canvas(modifier.semantics { contentDescription = state.title }) {
        val r = size.minDimension / 2f
        val breathe = when (state) {
            LiveOverlay.State.SPEAKING -> 0.08f + 0.06f * sin(phase * 2)
            LiveOverlay.State.LISTENING -> 0.03f * sin(phase)
            else -> 0f
        }
        val scale = 0.62f + 0.3f * swell + breathe
        drawCircle(
            Brush.radialGradient(listOf(teal.copy(alpha = if (dim) 0.12f else 0.28f), Color.Transparent), center, r),
            radius = r,
        )
        drawCircle(
            Brush.radialGradient(listOf(teal.copy(alpha = if (dim) 0.45f else 0.95f), teal.copy(alpha = if (dim) 0.25f else 0.6f)), center, r * scale),
            radius = r * scale,
        )
        drawCircle(Color.White.copy(alpha = 0.22f), radius = r * scale * 0.38f, center = center + Offset(-r * 0.16f, -r * 0.18f))
        if (state == LiveOverlay.State.THINKING || state == LiveOverlay.State.WORKING || state == LiveOverlay.State.STARTING) {
            drawArc(teal, spin, 90f, useCenter = false, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/**
 * The user's words leaving the overlay for their bubble: the bubble starts lower down and a little larger, where the
 * overlay showed the words, and settles into place.
 */
@Composable
fun Modifier.flyInFromOverlay(enabled: Boolean, fromPx: Float): Modifier {
    if (!enabled || fromPx <= 0f) return this
    val y = remember { Animatable(fromPx) }
    val s = remember { Animatable(1.12f) }
    LaunchedEffect(Unit) {
        launch { y.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow)) }
        launch { s.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)) }
    }
    return graphicsLayer {
        translationY = y.value
        scaleX = s.value
        scaleY = s.value
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
    }
}

/** How the overlay enters and leaves: up from the bottom, and back down. */
val OverlayEnter = slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(200))
val OverlayExit = slideOutVertically(tween(220)) { it / 2 } + fadeOut(tween(160))

/**
 * The overlay for whichever live voice runs: through the Mac's voice API ([api]), or the phone's own recogniser and
 * speech.
 */
@Composable
fun LiveVoiceOverlayFor(api: Boolean, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    if (api) {
        val ui by app.voice.ui.collectAsState()
        val t = rememberInfiniteTransition(label = "apiLevel")
        val wobble by t.animateFloat(0.15f, 0.45f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "wobble")
        LiveVoiceOverlay(
            LiveOverlay.of(ui), if (ui.partial.isNotBlank()) wobble else 0.1f,
            LiveOverlayActions(end = { app.endLive() }, stopSpeaking = { app.voice.stopSpeaking() }, resume = { app.voice.resume() },
                dismissNotice = { app.voice.dismissNotice() }),
            modifier,
        )
    } else {
        val ui by app.liveChat.ui.collectAsState()
        val level by app.liveChat.level.collectAsState()
        val live = app.liveChat
        LiveVoiceOverlay(
            LiveOverlay.of(ui, dk.langkilde.mindwheel.voice.VoiceConfig.ON_PHONE), level,
            LiveOverlayActions(
                sendNow = { live.sendHeard() }, discard = { live.clearHeard() }, end = { app.endLive() },
                stopSpeaking = { live.stopSpeaking() }, stopWork = { live.stopWork() }, resume = { live.resume() },
                dismissNotice = { live.dismissNotice() },
            ),
            modifier,
        )
    }
}
