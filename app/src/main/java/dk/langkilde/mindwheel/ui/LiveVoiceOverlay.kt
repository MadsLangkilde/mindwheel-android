package dk.langkilde.mindwheel.ui

import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import dk.langkilde.mindwheel.voice.LiveLine
import dk.langkilde.mindwheel.voice.LiveOverlay
import kotlin.math.sin
import kotlinx.coroutines.delay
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
 * Live voice takes the whole screen: a pane of glass over the app, which blurs behind it, with what was said out loud
 * as a live transcript (the user's words as they talk, replies word by word as they are said), the soft teal orb that
 * follows the voice, and Stop speaking, Stop the work and End voice. Talking interrupts the reply at any time, and so
 * does tapping it. Back, the close button and End voice end it.
 */
@Composable
fun LiveVoiceOverlay(state: LiveOverlay, level: Float, actions: LiveOverlayActions) {
    Dialog(
        onDismissRequest = actions.end,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
    ) {
        val blurs = glassWindow()
        val shown = remember { MutableTransitionState(false) }.apply { targetState = true }
        AnimatedVisibility(shown, enter = fadeIn(tween(320)) + scaleIn(tween(360), initialScale = 1.04f)) {
            LiveStage(state, level, actions, blurs)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveStage(state: LiveOverlay, level: Float, actions: LiveOverlayActions, blurs: Boolean) {
    val cs = MaterialTheme.colorScheme
    val dark = cs.background.luminance() < 0.5f
    val tint = if (dark) Color(0xFF0D1317) else Color(0xFFF4F7F8)
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = if (blurs) 0.50f else 0.94f), tint.copy(alpha = if (blurs) 0.80f else 0.98f))))
            .background(Brush.verticalGradient(listOf(Color.Transparent, cs.primary.copy(alpha = if (dark) 0.14f else 0.10f)))),
    ) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.engine, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                IconButton(onClick = actions.end, modifier = Modifier.semantics { contentDescription = "End voice" }) {
                    Icon(MwIcons.Close, contentDescription = null)
                }
            }
            state.notice?.let { NoticeBar(it, Modifier.padding(top = 4.dp), error = true, onDismiss = actions.dismissNotice) }
            Transcript(state, onTap = if (state.state == LiveOverlay.State.SPEAKING) actions.stopSpeaking else null,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp))
            Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                VoiceOrb(state.state, level, Modifier.size(112.dp))
                Text(state.state.title, style = MaterialTheme.typography.titleMedium, color = cs.primary,
                    modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
                Text(state.hint, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 2.dp))
                TurnCountdown(state.lastWordsAt, state.turnEndsAt, Modifier.padding(top = 10.dp).widthIn(max = 320.dp))
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (state.canSend) {
                        Button(onClick = actions.sendNow) {
                            Icon(MwIcons.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Send now", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    if (state.canDiscard) OutlinedButton(onClick = actions.discard) { Text("Cancel") }
                    when (state.state) {
                        LiveOverlay.State.SPEAKING -> OutlinedButton(onClick = actions.stopSpeaking) {
                            Icon(MwIcons.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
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
}

/**
 * What was said out loud, top down, the newest at full strength and kept in view; earlier lines fade back. The user's
 * lines sit on the right, replies on the left, and new words fade in as they come.
 */
@Composable
private fun Transcript(state: LiveOverlay, onTap: (() -> Unit)?, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    val lines = state.lines
    LaunchedEffect(lines.size, lines.lastOrNull()?.text?.length) { scroll.animateScrollTo(scroll.maxValue, tween(260)) }
    val tap = onTap?.let { Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Stop speaking") { it() } } ?: Modifier
    Column(modifier.then(tap).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (lines.isEmpty()) {
            Text(
                if (state.state == LiveOverlay.State.STARTING) "Getting the microphone ready…" else "Go ahead, I'm listening.",
                style = MaterialTheme.typography.headlineSmall, color = cs.onSurfaceVariant,
            )
        }
        lines.forEachIndexed { i, line ->
            key(line.key, line.user) {
                val current = i == lines.lastIndex || (line.live && !line.user)
                val strength by animateFloatAsState(if (current) 1f else 0.55f, tween(420), label = "lineStrength")
                val rise = remember { Animatable(1f) }
                LaunchedEffect(Unit) { rise.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)) }
                val px = with(LocalDensity.current) { 18.dp.toPx() }
                GrowingText(
                    line,
                    style = if (line.user) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                    color = if (line.user) cs.onSurfaceVariant else cs.onSurface,
                    modifier = Modifier.fillMaxWidth()
                        .graphicsLayer { alpha = strength * (1f - rise.value); translationY = rise.value * px }
                        .animateContentSize(tween(200)),
                )
            }
        }
    }
}

/** A line whose new words fade in as they are added. */
@Composable
private fun GrowingText(line: LiveLine, style: TextStyle, color: Color, modifier: Modifier) {
    val text = line.text
    val previous = remember { mutableStateOf("") }
    val from = remember(text) { previous.value.commonPrefixWith(text).length }
    val fade = remember(text) { Animatable(if (from < text.length) 0f else 1f) }
    LaunchedEffect(text) {
        previous.value = text
        fade.animateTo(1f, tween(260))
    }
    Text(
        buildAnnotatedString {
            append(text.substring(0, from))
            withStyle(SpanStyle(color = color.copy(alpha = color.alpha * fade.value))) { append(text.substring(from)) }
        },
        style = style, color = color, textAlign = if (line.user) TextAlign.End else TextAlign.Start,
        modifier = modifier.semantics { if (line.live) liveRegion = LiveRegionMode.Polite },
    )
}

/** The dialog's window as glass: no dimming, and the app behind it blurred where the phone blurs across windows. */
@Composable
private fun glassWindow(): Boolean {
    val view = LocalView.current
    val density = LocalDensity.current
    val window = remember(view) {
        generateSequence<Any>(view) { (it as? View)?.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
    }
    val blurs = remember(window) { window != null && Build.VERSION.SDK_INT >= 31 && window.windowManager.isCrossWindowBlurEnabled }
    DisposableEffect(window, blurs) {
        window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.Transparent.toArgb()))
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            if (blurs && Build.VERSION.SDK_INT >= 31) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                w.attributes = w.attributes.apply { blurBehindRadius = with(density) { 30.dp.roundToPx() } }
            }
        }
        onDispose { }
    }
    return blurs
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
        LinearProgressIndicator(
            progress = { progress }, modifier = modifier.fillMaxWidth().height(3.dp),
            strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
        )
    }
}

/**
 * The live visual: a soft brand-teal orb that swells with the microphone while listening, breathes while it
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

/** How the overlay enters and leaves. */
val OverlayEnter = slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(200))
val OverlayExit = slideOutVertically(tween(220)) { it / 2 } + fadeOut(tween(160))

/**
 * The overlay for whichever live voice runs: through the Mac's voice API ([api]), or the phone's own recogniser and
 * speech. It is a window of its own over the whole screen; [modifier] only places nothing where it is called.
 */
@Composable
fun LiveVoiceOverlayFor(api: Boolean, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    Box(modifier)
    // The transcript follows the speech: it is worked out again many times a second while voice runs.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60)
            value = System.currentTimeMillis()
        }
    }
    if (api) {
        val ui by app.voice.ui.collectAsState()
        val voice = app.voice
        val t = rememberInfiniteTransition(label = "apiLevel")
        val wobble by t.animateFloat(0.15f, 0.45f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "wobble")
        val state = remember(ui, now) { LiveOverlay.of(ui, voice.replyPlaying(), voice::heard) }
        LiveVoiceOverlay(
            state, if (ui.userSpeaking || ui.partial.isNotBlank()) wobble else 0.1f,
            LiveOverlayActions(end = { app.endLive() }, stopSpeaking = { voice.stopSpeaking() }, resume = { voice.resume() },
                dismissNotice = { voice.dismissNotice() }),
        )
    } else {
        val ui by app.liveChat.ui.collectAsState()
        val level by app.liveChat.level.collectAsState()
        val live = app.liveChat
        val state = remember(ui, now) { LiveOverlay.of(ui, dk.langkilde.mindwheel.voice.VoiceConfig.ON_PHONE, now) }
        LiveVoiceOverlay(
            state, level,
            LiveOverlayActions(
                sendNow = { live.sendHeard() }, discard = { live.clearHeard() }, end = { app.endLive() },
                stopSpeaking = { live.stopSpeaking() }, stopWork = { live.stopWork() }, resume = { live.resume() },
                dismissNotice = { live.dismissNotice() },
            ),
        )
    }
}
