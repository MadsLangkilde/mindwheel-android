package dk.langkilde.mindwheel.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import dk.langkilde.mindwheel.voice.PhaseDisplay
import kotlinx.coroutines.delay

/** How things come and go where they must take room: a fade with a calm unfold, never a jump. */
val CalmEnter: EnterTransition = fadeIn(tween(220)) + expandVertically(tween(260))
val CalmExit: ExitTransition = fadeOut(tween(180)) + shrinkVertically(tween(260))

/**
 * [value], but a change shows only once it has lasted [holdMs], so quick back-and-forth never flickers; [atOnce] says
 * which changes show straight away.
 */
@Composable
fun <T> rememberSteady(value: T, holdMs: Long = PhaseDisplay.HOLD_MS, atOnce: (shown: T, next: T) -> Boolean = { _, _ -> false }): T {
    var shown by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value == shown) return@LaunchedEffect
        if (!atOnce(shown, value)) delay(holdMs)
        shown = value
    }
    return shown
}

private class Last<T>(var value: T?)

/** The last [value] that wasn't null: what something going away keeps showing while it fades. */
@Composable
fun <T : Any> rememberLast(value: T?): T? {
    val last = remember { Last<T>(null) }
    if (value != null) last.value = value
    return last.value
}

/**
 * Keeps a list at its end while [enabled]: what grows at the bottom stays in view, as long as the user hasn't
 * scrolled up away from it.
 */
@Composable
fun StickToEnd(state: LazyListState, enabled: Boolean) {
    val on by rememberUpdatedState(enabled)
    var atEnd by remember { mutableStateOf(true) }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect { moving -> if (!moving) atEnd = !state.canScrollForward }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.canScrollForward }.collect { more ->
            if (more && on && atEnd && !state.isScrollInProgress) state.scrollBy(100_000f)
        }
    }
}

/**
 * Something that keeps its place whether it shows or not, so nothing around it moves: hidden, it fades out, can't be
 * used, and TalkBack skips it.
 */
@Composable
fun FadeSlot(visible: Boolean, modifier: Modifier = Modifier, content: @Composable (enabled: Boolean) -> Unit) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(200), label = "slot")
    Box(modifier.alpha(alpha).then(if (visible) Modifier else Modifier.clearAndSetSemantics { })) { content(visible) }
}
