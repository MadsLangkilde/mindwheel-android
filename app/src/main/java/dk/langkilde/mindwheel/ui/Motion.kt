package dk.langkilde.mindwheel.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import kotlinx.coroutines.launch

/** The app's motion: a short, calm spring (about a third of a second) for things that appear, leave and move. */
internal fun <T> calmSpring(visibility: T? = null) = spring<T>(dampingRatio = 0.92f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = visibility)

/** Something new in a list: it grows into place and fades in, sliding down a little from above. */
val ItemEnter: EnterTransition = fadeIn(calmSpring()) + expandVertically(calmSpring(IntSize(1, 1))) +
    slideInVertically(calmSpring(IntOffset(1, 1))) { -it / 4 }

/** Something leaving a list: it fades and folds away, and what is below moves up. */
val ItemExit: ExitTransition = fadeOut(calmSpring()) + shrinkVertically(calmSpring(IntSize(1, 1)))

/** One item of a list as it is shown now, with whether it is coming, there, or leaving. */
class Shown<T> internal constructor(val key: Any, item: T, val state: MutableTransitionState<Boolean>) {
    var item: T = item
        internal set
}

private class ShownHolder<T> {
    var order: List<Any> = emptyList()
    val tracked = LinkedHashMap<Any, Shown<T>>()
    var first = true
}

/**
 * [items] with the ones that just left kept in their place until they have animated out, each with the state its
 * [AnimatedVisibility] follows. What is there the first time shows at once; later arrivals animate in.
 */
@Composable
fun <T> rememberShown(items: List<T>, key: (T) -> Any): List<Shown<T>> {
    val holder = remember { ShownHolder<T>() }
    val reduce = rememberReducedMotion()
    return remember(items) {
        val keys = items.map(key)
        val now = keys.toHashSet()
        items.forEach { item ->
            val k = key(item)
            val t = holder.tracked[k]
            if (t == null) holder.tracked[k] = Shown(k, item, MutableTransitionState(holder.first || reduce).apply { targetState = true })
            else {
                t.item = item
                t.state.targetState = true
            }
        }
        holder.tracked.entries.removeAll { (k, t) -> k !in now && (reduce || (t.state.isIdle && !t.state.currentState)) }
        holder.tracked.forEach { (k, t) -> if (k !in now) t.state.targetState = false }
        val order = keys.toMutableList()
        holder.order.forEachIndexed { i, k -> if (k !in now && holder.tracked.containsKey(k)) order.add(minOf(i, order.size), k) }
        holder.order = order
        holder.first = false
        order.mapNotNull { holder.tracked[it] }
    }
}

/** A column's items that animate in when they arrive and out when they leave; see [rememberShown]. */
@Composable
fun <T> AnimatedItems(
    items: List<T>,
    key: (T) -> Any,
    enter: EnterTransition = ItemEnter,
    exit: ExitTransition = ItemExit,
    content: @Composable AnimatedVisibilityScope.(T) -> Unit,
) {
    rememberShown(items, key).forEach { s ->
        key(s.key) { AnimatedVisibility(s.state, enter = enter, exit = exit) { content(s.item) } }
    }
}

/**
 * Moves to where the layout puts it with the calm spring rather than jumping: a row below one that left slides up.
 * Snaps with the phone's animations off.
 */
fun Modifier.animatePlacement(): Modifier = composed {
    if (rememberReducedMotion()) return@composed this
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(IntOffset.Zero) }
    var anim by remember { mutableStateOf<Animatable<IntOffset, AnimationVector2D>?>(null) }
    this
        .onPlaced { c -> target = c.positionInParent().round() }
        .offset {
            val a = anim ?: Animatable(target, IntOffset.VectorConverter).also { anim = it }
            if (a.targetValue != target) scope.launch { a.animateTo(target, calmSpring(IntOffset(1, 1))) }
            a.value - target
        }
}

/**
 * A number that rolls to its new value: up when it grows, down when it shrinks, with a quick fade; any other text
 * (a state, "–") crossfades. Plain with the phone's animations off.
 */
@Composable
fun RollingNumber(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, fit: Boolean = true) {
    if (rememberReducedMotion()) {
        if (fit) FitText(text, style, color, modifier) else androidx.compose.material3.Text(text, style = style, color = color, modifier = modifier, maxLines = 1)
        return
    }
    AnimatedContent(
        targetState = text,
        modifier = modifier,
        transitionSpec = {
            val from = initialState.filter(Char::isDigit).toLongOrNull()
            val to = targetState.filter(Char::isDigit).toLongOrNull()
            val dir = when {
                from == null || to == null -> 0
                to > from -> 1
                to < from -> -1
                else -> 0
            }
            if (dir == 0) fadeIn(calmSpring()) togetherWith fadeOut(calmSpring())
            else (slideInVertically(calmSpring(IntOffset(1, 1))) { h -> h * dir } + fadeIn(calmSpring())) togetherWith
                (slideOutVertically(calmSpring(IntOffset(1, 1))) { h -> -h * dir } + fadeOut(calmSpring())) using SizeTransform(clip = true)
        },
        label = "number",
    ) { t ->
        if (fit) FitText(t, style, color) else androidx.compose.material3.Text(t, style = style, color = color, maxLines = 1)
    }
}

/** A lazy list's row that fades in, folds away and moves to its new place with the calm spring. */
@Composable
fun Modifier.listMotion(scope: androidx.compose.foundation.lazy.LazyItemScope): Modifier =
    if (rememberReducedMotion()) this
    else with(scope) { this@listMotion.animateItem(fadeInSpec = calmSpring(), placementSpec = calmSpring(IntOffset(1, 1)), fadeOutSpec = calmSpring()) }
