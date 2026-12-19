package dk.langkilde.mindwheel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.launch

/** What a [TileGrid] shows for one tile: its key, its size, and whether it is the one being dragged. */
data class GridTile<K>(val key: K, val size: TileSize)

/**
 * Tiles packed into [columns] columns ([TileMetrics.layout]): every tile has the fixed shape of its size (small square,
 * wide half as high as it is wide, large square across two rows), whatever it shows; only larger accessibility text
 * makes rows taller. [background] draws a tile's card, [content] what is in it, both at the tile's size.
 *
 * A long press lifts a tile (and asks for edit mode through [onLift]); dragging moves it, the others reflow around it,
 * animated; letting go calls [onMoved] with the new order. While [frozen] (the Mac is away and the offline overlay is
 * up) a tile being dragged is dropped where it is, and nothing new lifts. Taps go to the tiles themselves.
 */
@Composable
fun <K : Any> TileGrid(
    tiles: List<GridTile<K>>,
    columns: Int,
    onLift: () -> Unit,
    onMoved: (List<K>) -> Unit,
    modifier: Modifier = Modifier,
    gap: Dp = 12.dp,
    frozen: Boolean = false,
    rowRatio: Float = 1f,
    onMenu: ((K) -> Unit)? = null,
    background: @Composable (key: K, lifted: Boolean) -> Unit,
    content: @Composable (key: K) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var order by remember { mutableStateOf<List<GridTile<K>>?>(null) }
    var lifted by remember { mutableStateOf<K?>(null) }
    var dragAt by remember { mutableStateOf(IntOffset.Zero) }
    val rects = remember { mutableMapOf<K, IntRect>() }
    val shown = order ?: tiles
    val latestTiles by rememberUpdatedState(tiles)
    val latestMoved by rememberUpdatedState(onMoved)
    val latestLift by rememberUpdatedState(onLift)
    val latestMenu by rememberUpdatedState(onMenu)
    val isFrozen by rememberUpdatedState(frozen)
    val gapPx = with(LocalDensity.current) { gap.roundToPx() }
    val fontScale = LocalDensity.current.fontScale

    fun drop() {
        val o = order
        val k = lifted
        lifted = null
        order = null
        if (k != null) haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        if (o != null && o.map { it.key } != latestTiles.map { it.key }) latestMoved(o.map { it.key })
    }
    LaunchedEffect(frozen) { if (frozen && lifted != null) drop() }

    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val long = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            if (isFrozen) return@awaitEachGesture
            val at = long.position.round()
            val hit = rects.entries.firstOrNull { it.value.contains(at) }?.key ?: return@awaitEachGesture
            // With a menu, a long press that lets go without moving opens it; edit mode starts only once it moves.
            val menu = latestMenu
            if (menu == null) latestLift()
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            order = latestTiles
            lifted = hit
            dragAt = rects.getValue(hit).topLeft
            var lastTarget: K? = null
            var moved = 0f
            var editing = menu == null
            while (lifted == hit) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == long.id } ?: break
                if (!change.pressed) {
                    change.consume()
                    if (!editing && menu != null) {
                        lifted = null
                        order = null
                        menu(hit)
                        return@awaitEachGesture
                    }
                    break
                }
                moved += change.positionChange().getDistance()
                if (!editing && moved > viewConfiguration.touchSlop) {
                    editing = true
                    latestLift()
                }
                dragAt += change.positionChange().round()
                change.consume()
                val size = rects[hit]?.size ?: continue
                val center = Offset(dragAt.x + size.width / 2f, dragAt.y + size.height / 2f).round()
                val target = rects.entries.firstOrNull { it.key != hit && it.value.contains(center) }?.key
                if (target != null && target != lastTarget) {
                    val list = (order ?: latestTiles).toMutableList()
                    val from = list.indexOfFirst { it.key == hit }
                    val to = list.indexOfFirst { it.key == target }
                    if (from >= 0 && to >= 0) {
                        list.add(to, list.removeAt(from))
                        order = list
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                }
                lastTarget = target
            }
            if (lifted == hit) drop()
        }
    }

    Layout(
        contents = listOf(
            { shown.forEach { t -> key(t.key) { Box0(Modifier.animatePlacement(snap = lifted == t.key).lift(lifted == t.key)) { background(t.key, lifted == t.key) } } } },
            { shown.forEach { t -> key(t.key) { Box0(Modifier.animatePlacement(snap = lifted == t.key).lift(lifted == t.key)) { content(t.key) } } } },
        ),
        modifier = modifier.then(gestures),
    ) { (backs, fronts), constraints ->
        val width = constraints.maxWidth
        val cols = columns.coerceAtLeast(2)
        val placed = TileMetrics.layout(shown.map { it.size }, cols, width, gapPx, fontScale, rowRatio)
        val back = backs.mapIndexed { i, m -> m.measure(Constraints.fixed(placed[i].width, placed[i].height)) }
        val front = fronts.mapIndexed { i, m -> m.measure(Constraints.fixed(placed[i].width, placed[i].height)) }
        rects.clear()
        placed.forEachIndexed { i, p -> rects[shown[i].key] = IntRect(p.x, p.y, p.right, p.bottom) }
        layout(width, TileMetrics.totalHeight(placed)) {
            placed.forEachIndexed { i, _ ->
                val k = shown[i].key
                val at = if (k == lifted) dragAt else rects.getValue(k).topLeft
                val z = if (k == lifted) 1f else 0f
                back[i].place(at, z)
                front[i].place(at, z)
            }
        }
    }
}

/** A lifted tile grows a little with a spring, and settles back when dropped. */
private fun Modifier.lift(on: Boolean): Modifier = composed {
    val scale by animateFloatAsState(if (on) 1.04f else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "lift")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

private data class Cell(val row: Int, val col: Int, val cols: Int, val rows: Int)

@Composable
private fun Box0(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { ms, c ->
        val p = ms.map { it.measure(c) }
        val w = p.maxOfOrNull { it.width } ?: c.minWidth
        val h = p.maxOfOrNull { it.height } ?: c.minHeight
        layout(w, h) { p.forEach { it.place(0, 0) } }
    }
}

/**
 * Moves to where the layout places it with a spring instead of jumping, so tiles reflow around one being dragged.
 * With [snap] (the dragged tile itself) it follows at once.
 */
fun Modifier.animatePlacement(snap: Boolean): Modifier = composed {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(IntOffset.Zero) }
    var anim by remember { mutableStateOf<Animatable<IntOffset, *>?>(null) }
    val snapNow by rememberUpdatedState(snap)
    this
        .onPlaced { target = it.positionInParent().round() }
        .offset {
            val a = anim ?: Animatable(target, IntOffset.VectorConverter).also { anim = it }
            if (a.targetValue != target) {
                scope.launch {
                    if (snapNow) a.snapTo(target) else a.animateTo(target, spring(stiffness = Spring.StiffnessMediumLow))
                }
            }
            if (snapNow) IntOffset.Zero else a.value - target
        }
}
