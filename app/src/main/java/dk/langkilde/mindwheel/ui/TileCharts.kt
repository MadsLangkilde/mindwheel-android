package dk.langkilde.mindwheel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Values that grow in from nothing the first time and glide from the old to the new ones when they change. Read
 * [at] while drawing only, so the motion redraws and recomposes nothing. Snaps with the phone's animations off.
 */
class Morph internal constructor(initial: Int) {
    internal var from: List<Float> = List(initial) { 0f }
    internal var to: List<Float> = List(initial) { 0f }
    internal val t = Animatable(0f)

    fun at(): List<Float> {
        val p = t.value
        return to.mapIndexed { i, v -> val f = from.getOrElse(i) { 0f }; f + (v - f) * p }
    }

    fun at(i: Int): Float = at().getOrElse(i) { 0f }

    /** How far the first growing in has come, 0 to 1; for things that sweep or draw in rather than change. */
    val progress: Float get() = t.value
}

@Composable
fun rememberMorph(values: List<Float>, durationMs: Int = 700): Morph {
    val reduce = rememberReducedMotion()
    val m = remember { Morph(values.size) }
    LaunchedEffect(values) {
        val now = if (m.t.value > 0f) m.at() else List(values.size) { 0f }
        m.from = now
        m.to = values
        m.t.snapTo(0f)
        if (reduce) m.t.snapTo(1f) else m.t.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing))
    }
    return m
}

/** A slow endless turn, 0 to 360 degrees, while [on] and something may move; otherwise still. */
@Composable
fun rememberSpin(on: Boolean, periodMs: Int = 9_000): State<Float> {
    if (!on || !rememberLive()) return remember { mutableStateOf(0f) }
    val t = rememberInfiniteTransition(label = "spin")
    return t.animateFloat(0f, 360f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "deg")
}

/** A sweep from left to right and round again, 0 to 1, while [on] and something may move. */
@Composable
fun rememberSweep(on: Boolean, periodMs: Int = 1_400): State<Float> {
    if (!on || !rememberLive()) return remember { mutableStateOf(-1f) }
    val t = rememberInfiniteTransition(label = "sweep")
    return t.animateFloat(-0.3f, 1.3f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "x")
}

/** The track charts draw on: the text colour, faint. */
@Composable
fun chartTrack(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

/**
 * A ring of arcs, one per value in its colour, that sweeps in; zeros take no room. With [spin] the whole ring turns
 * slowly (something runs). [content] goes in the middle.
 */
@Composable
fun RingChart(
    values: List<Int>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    thickness: Dp = 6.dp,
    gap: Float = 5f,
    spin: Boolean = false,
    description: String? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val track = chartTrack()
    val arcs = remember(values, gap) { Ring.arcs(values, gap) }
    val grow = rememberMorph(listOf(1f), 900)
    val turn = rememberSpin(spin)
    Box(modifier.let { m -> description?.let { d -> m.clearAndSetSemantics { contentDescription = d } } ?: m }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = turn.value }) {
            val w = thickness.toPx()
            val d = size.minDimension - w
            val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(w))
            val p = grow.at(0)
            arcs.forEach { a ->
                drawArc(colors.getOrElse(a.index) { colors.last() }, a.start, a.sweep * p, false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

/** A bar cut into segments by [counts], each in its colour, with small gaps; lanes with anything stay visible. */
@Composable
fun SegmentBar(counts: List<Int>, colors: List<Color>, modifier: Modifier = Modifier, description: String? = null) {
    val track = chartTrack()
    val fractions = remember(counts) { Lanes.fractions(counts) }
    val morph = rememberMorph(fractions)
    Canvas(modifier.let { m -> description?.let { d -> m.clearAndSetSemantics { contentDescription = d } } ?: m }) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val gapPx = 2.dp.toPx()
        var x = 0f
        val fs = morph.at()
        val shown = fs.count { it > 0.0001f }
        val room = size.width - gapPx * (shown - 1).coerceAtLeast(0)
        fs.forEachIndexed { i, f ->
            if (f <= 0.0001f) return@forEachIndexed
            val w = room * f
            drawRoundRect(colors.getOrElse(i) { colors.last() }, Offset(x, 0f), Size(w.coerceAtLeast(size.height), size.height), r)
            x += w + gapPx
        }
    }
}

/** How a series is drawn. */
enum class SparkStyle { LINE, AREA, BARS }

/** A small chart of [values] (oldest left): a line, a filled area, or bars; it draws in from the left or grows. */
@Composable
fun Spark(
    values: List<Int>,
    color: Color,
    modifier: Modifier = Modifier,
    style: SparkStyle = SparkStyle.LINE,
    second: List<Int>? = null,
    secondColor: Color = color,
    description: String? = null,
) {
    val max = ((values + (second ?: emptyList())).maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
    val norm = remember(values, max) { values.map { it / max } }
    val norm2 = remember(second, max) { second?.map { it / max } ?: emptyList() }
    val morph = rememberMorph(norm + norm2)
    val track = chartTrack()
    Canvas(modifier.let { m -> description?.let { d -> m.clearAndSetSemantics { contentDescription = d } } ?: m }) {
        val all = morph.at()
        val a = all.take(norm.size)
        val b = all.drop(norm.size)
        drawLine(track, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx())
        when (style) {
            SparkStyle.BARS -> {
                bars(a, color, if (b.isEmpty()) 1f else 0.5f, 0f)
                if (b.isNotEmpty()) bars(b, secondColor, 0.5f, 0.5f)
            }
            else -> {
                if (b.isNotEmpty()) line(b, secondColor, style == SparkStyle.AREA)
                line(a, color, style == SparkStyle.AREA)
            }
        }
    }
}

private fun DrawScope.bars(v: List<Float>, color: Color, share: Float, shift: Float) {
    if (v.isEmpty()) return
    val slot = size.width / v.size
    val gap = (slot * 0.25f).coerceAtMost(4.dp.toPx())
    val w = ((slot - gap) * share).coerceAtLeast(1f)
    val minH = 2.dp.toPx()
    v.forEachIndexed { i, f ->
        val h = if (f > 0f) (size.height * f).coerceAtLeast(minH) else 0f
        if (h > 0f) drawRoundRect(color, Offset(i * slot + gap / 2 + (slot - gap) * shift, size.height - h), Size(w, h), CornerRadius(minOf(w / 2, 3.dp.toPx())))
    }
}

private fun DrawScope.line(v: List<Float>, color: Color, area: Boolean) {
    if (v.isEmpty()) return
    val stroke = 2.dp.toPx()
    val top = stroke
    val h = size.height - stroke * 1.5f
    val step = if (v.size > 1) size.width / (v.size - 1) else 0f
    fun y(f: Float) = top + h * (1f - f)
    val path = Path().apply {
        v.forEachIndexed { i, f -> if (i == 0) moveTo(0f, y(f)) else lineTo(i * step, y(f)) }
    }
    if (area) {
        val fill = Path().apply {
            addPath(path)
            lineTo((v.size - 1) * step, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0.03f))))
    }
    drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    if (v.size == 1) drawCircle(color, stroke * 1.5f, Offset(size.width / 2, y(v[0])))
    else drawCircle(color, stroke * 1.4f, Offset((v.size - 1) * step, y(v.last())))
}

/** A calendar of [cells]: a column per week, Monday at the top, each day's square darker the more happened. */
@Composable
fun HeatmapView(cells: List<Heatmap.Cell>, color: Color, modifier: Modifier = Modifier, description: String? = null) {
    val max = (cells.maxOfOrNull { it.value } ?: 0).coerceAtLeast(1)
    val columns = (cells.maxOfOrNull { it.column } ?: 0) + 1
    val grow = rememberMorph(listOf(1f), 800)
    val track = chartTrack()
    Canvas(modifier.let { m -> description?.let { d -> m.clearAndSetSemantics { contentDescription = d } } ?: m }) {
        val gap = 3.dp.toPx()
        val cell = minOf((size.width - gap * (columns - 1)) / columns, (size.height - gap * 6) / 7).coerceAtLeast(2f)
        val x0 = 0f
        val p = grow.at(0)
        cells.forEach { c ->
            val o = Offset(x0 + c.column * (cell + gap), c.row * (cell + gap))
            val shown = (p * (columns + 2) - c.column).coerceIn(0f, 1f)
            drawRoundRect(track, o, Size(cell, cell), CornerRadius(cell / 4))
            if (c.value > 0) drawRoundRect(color.copy(alpha = (0.25f + 0.75f * c.value / max) * shown), o, Size(cell, cell), CornerRadius(cell / 4))
        }
    }
}

/** The last builds as squares: green worked, red failed, violet building with a light that moves, grey sent. */
@Composable
fun BuildStripView(cells: List<BuildStrip.Cell>, modifier: Modifier = Modifier) {
    val ok = extras.done.dot
    val failed = MaterialTheme.colorScheme.error
    val building = ModeAccent.BuildDark.primary.takeIf { androidx.compose.foundation.isSystemInDarkTheme() } ?: ModeAccent.BuildLight.primary
    val sent = extras.idle.dot
    val track = chartTrack()
    val sweep = rememberSweep(cells.any { it == BuildStrip.Cell.BUILDING })
    val grow = rememberMorph(listOf(1f), 600)
    Canvas(modifier.clearAndSetSemantics { contentDescription = BuildStrip.spoken(cells) }) {
        val n = cells.size.coerceAtLeast(1)
        val gap = 4.dp.toPx()
        val side = minOf((size.width - gap * (n - 1)) / n, size.height)
        val y = (size.height - side) / 2
        val p = grow.at(0)
        cells.forEachIndexed { i, c ->
            val o = Offset(i * (side + gap), y)
            val r = CornerRadius(side / 4)
            val shown = (p * (n + 3) - i).coerceIn(0f, 1f)
            when (c) {
                BuildStrip.Cell.EMPTY -> drawRoundRect(track, o, Size(side, side), r)
                else -> {
                    val col = when (c) {
                        BuildStrip.Cell.OK -> ok
                        BuildStrip.Cell.FAILED -> failed
                        BuildStrip.Cell.BUILDING -> building
                        else -> sent
                    }
                    drawRoundRect(track, o, Size(side, side), r)
                    val s = side * (0.6f + 0.4f * shown)
                    val so = Offset(o.x + (side - s) / 2, o.y + (side - s) / 2)
                    drawRoundRect(col.copy(alpha = col.alpha * shown), so, Size(s, s), r)
                    if (c == BuildStrip.Cell.BUILDING && sweep.value >= -0.3f) {
                        clipRect(o.x, o.y, o.x + side, o.y + side) {
                            val x = o.x + side * sweep.value
                            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), x - side * 0.4f, x + side * 0.4f), o, Size(side, side))
                        }
                    }
                }
            }
        }
    }
}

/** A gauge: a 240° arc filled to [fraction], in [color], with [content] in the middle. */
@Composable
fun Gauge(fraction: Float, color: Color, modifier: Modifier = Modifier, description: String? = null, content: @Composable BoxScope.() -> Unit = {}) {
    val track = chartTrack()
    val morph = rememberMorph(listOf(fraction.coerceIn(0f, 1f)), 900)
    Box(modifier.let { m -> description?.let { d -> m.clearAndSetSemantics { contentDescription = d } } ?: m }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 7.dp.toPx()
            val d = size.minDimension - w
            val tl = Offset((size.width - d) / 2, (size.height - d) / 2 + d * 0.08f)
            drawArc(track, 150f, 240f, false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
            val f = morph.at(0)
            if (f > 0f) drawArc(color, 150f, 240f * f, false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

/** The working day as a bar: meetings as blocks (the live one brighter), and a marker where now is. */
@Composable
fun DayLineView(blocks: List<DayLine.Block>, now: Float, color: Color, modifier: Modifier = Modifier, description: String? = null) {
    val track = chartTrack()
    val marker = MaterialTheme.colorScheme.onSurface
    val grow = rememberMorph(listOf(1f), 700)
    val nowMorph = rememberMorph(listOf(now), 900)
    Canvas(modifier.let { m -> description?.let { d -> m.clearAndSetSemantics { contentDescription = d } } ?: m }) {
        val barH = (size.height * 0.45f).coerceAtMost(14.dp.toPx())
        val y = (size.height - barH) / 2
        val r = CornerRadius(barH / 2)
        drawRoundRect(track, Offset(0f, y), Size(size.width, barH), r)
        val p = grow.at(0)
        blocks.forEach { b ->
            val x = size.width * b.start
            val w = (size.width * (b.end - b.start)).coerceAtLeast(3.dp.toPx()) * p
            drawRoundRect(color.copy(alpha = if (b.live) 1f else 0.55f), Offset(x, y), Size(w, barH), CornerRadius(minOf(barH / 2, w / 2)))
        }
        val nx = size.width * nowMorph.at(0)
        drawLine(marker, Offset(nx, 0f), Offset(nx, size.height), 1.5.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(marker, 3.dp.toPx(), Offset(nx, 1.5.dp.toPx()))
    }
}

/**
 * Icons for what waits, overlapping like a small stack of cards, the first on top; [color] fills them. The counts are
 * said beside it.
 */
@Composable
fun KindStack(kinds: List<Pair<ImageVector, Int>>, color: Color, modifier: Modifier = Modifier, size: Dp = 30.dp) {
    val grow = rememberMorph(listOf(1f), 600)
    val ring = MaterialTheme.colorScheme.surface
    val on = MaterialTheme.colorScheme.onPrimary
    val step = size * 0.7f
    Box(modifier.size(width = step * (kinds.size - 1).coerceAtLeast(0) + size, height = size)) {
        kinds.forEachIndexed { i, (icon, _) ->
            Box(
                Modifier.offset(x = step * i).zIndex((kinds.size - i).toFloat()).size(size).graphicsLayer {
                    val p = ((grow.at(0) * (kinds.size + 1)) - i).coerceIn(0f, 1f)
                    alpha = p
                    translationY = (1f - p) * 8.dp.toPx()
                }.background(ring, CircleShape).padding(1.5.dp).background(color.copy(alpha = 1f - 0.18f * i), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = on, modifier = Modifier.size(size * 0.52f))
            }
        }
    }
}
