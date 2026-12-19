package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** One series over time, oldest first, in the colour that means something for it. */
@Immutable
data class VizSeries(val name: String, val values: List<Int>, val color: Color)

/** One part of a breakdown. */
@Immutable
data class VizPart(val name: String, val value: Int, val color: Color)

/** A breakdown for one of several things: a factory's lanes, a day's builds. */
@Immutable
data class VizGroup(val name: String, val parts: List<Int>)

/**
 * The numbers behind a tile, whatever visual draws them: a [count], [series] per day from [from], a breakdown in
 * [parts], [groups] that break each of several things down by the same parts, a value against its limit ([limit], 0 to
 * 1, with [limitLabel]). [said] is the spoken summary.
 */
@Immutable
data class VizData(
    val count: Int? = null,
    val series: List<VizSeries> = emptyList(),
    val from: LocalDate? = null,
    val parts: List<VizPart> = emptyList(),
    val groups: List<VizGroup> = emptyList(),
    /** What each group's parts are, when not the same as [parts]: names, colours and totals, for the legend. */
    val groupKeys: List<VizPart> = emptyList(),
    val limit: Float? = null,
    val limitLabel: String = "",
    val said: String = "",
)

/** A tile's options while it is drawn, for the visuals and rows inside it. */
val LocalTileOptions = compositionLocalOf { TileOptions() }

/** A colour of the set in this light or dark. */
fun TileColor.tone(dark: Boolean): Color = Color(if (dark) this.dark else this.light)

/**
 * [content] with the tile's colour as the accent (Auto keeps the mode's) and its options at hand. Text and the rest of
 * the palette stay as they are.
 */
@Composable
fun TileLook(o: TileOptions, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val dark = base.background.luminance() < 0.5f
    val scheme = remember(base, o.color, dark) {
        if (o.color == TileColor.AUTO) base
        else {
            val c = o.color.tone(dark)
            base.copy(
                primary = c, onPrimary = if (dark) Color(0xFF0B0F12) else Color.White,
                primaryContainer = lerp(base.background, c, if (dark) 0.28f else 0.16f), onPrimaryContainer = base.onSurface,
            )
        }
    }
    CompositionLocalProvider(LocalTileOptions provides o) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content)
    }
}

/** A breakdown's colours, as the tile's palette says: by meaning ([meaning]), in shades of its colour, or many colours. */
@Composable
fun paletteOf(meaning: List<Color>): List<Color> {
    val o = LocalTileOptions.current
    val cs = MaterialTheme.colorScheme
    val dark = cs.background.luminance() < 0.5f
    return when (o.palette) {
        TilePalette.MEANING -> meaning
        TilePalette.SHADES -> TilePalettes.shadeSteps(meaning.size).map { lerp(cs.primary, cs.background, it) }
        TilePalette.MULTI -> TilePalettes.multi(if (o.color == TileColor.AUTO) TileColor.TEAL else o.color, meaning.size).mapIndexed { i, c ->
            if (i == 0) cs.primary else c.tone(dark)
        }
    }
}

/** The number style of tiles: big Space Grotesk, light, with tabular digits. */
val TileNumberStyle: androidx.compose.ui.text.TextStyle
    @Composable get() = MaterialTheme.typography.displayMedium.copy(
        fontFamily = SpaceGrotesk, fontWeight = FontWeight.Light, fontSize = 40.sp, lineHeight = 44.sp, fontFeatureSettings = "tnum",
    )

/** Whether [visual] goes in a small tile's corner (round things) rather than across it above the number. */
fun TileVisual.inCorner(): Boolean = this == TileVisual.RING || this == TileVisual.GAUGE

/**
 * A small tile's mini visual for [visual], from [viz]: null when the visual has none (a number, a list).
 */
@Composable
fun GenericMini(visual: TileVisual, viz: VizData): (@Composable () -> Unit)? {
    val accent = MaterialTheme.colorScheme.primary
    val colors = paletteOf(viz.parts.map { it.color })
    val first = viz.series.firstOrNull()
    return when (visual) {
        TileVisual.NUMBER, TileVisual.LIST, TileVisual.TIMELINE -> null
        TileVisual.SPARK, TileVisual.LINE -> first?.let { s -> { Spark(s.values, accent, Modifier.fillMaxSize(), SparkStyle.LINE, description = viz.said) } }
        TileVisual.AREA -> first?.let { s -> { Spark(s.values, accent, Modifier.fillMaxSize(), SparkStyle.AREA, description = viz.said) } }
        TileVisual.BARS -> first?.let { s -> { Spark(s.values, accent, Modifier.fillMaxSize(), SparkStyle.BARS, description = viz.said) } }
        TileVisual.HEATMAP -> first?.let { s -> { HeatmapView(heatCells(s.values, viz.from), accent, Modifier.fillMaxSize(), viz.said) } }
        TileVisual.RING -> when {
            viz.parts.any { it.value > 0 } -> ({ RingChart(viz.parts.map { it.value }, colors, Modifier.size(44.dp), thickness = 6.dp, description = viz.said) })
            viz.limit != null -> ({ LimitRing(viz.limit, accent, Modifier.size(44.dp), 6.dp, viz.said) })
            else -> null
        }
        TileVisual.GAUGE -> viz.limit?.let { f -> { Gauge(f, accent, Modifier.size(44.dp), viz.said) } }
        TileVisual.PROGRESS -> viz.limit?.let { f -> { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ProgressBar(f, accent, Modifier.fillMaxWidth().height(8.dp), viz.said) } } }
        TileVisual.SEGMENTED, TileVisual.HBARS -> if (viz.parts.none { it.value > 0 }) null else ({
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SegmentBar(viz.parts.map { it.value }, colors, Modifier.fillMaxWidth().height(10.dp), viz.said) }
        })
        TileVisual.STACKED -> if (viz.groups.isEmpty()) null else ({ StackedBars(viz.groups.takeLast(10), paletteOf(viz.groupKeys.ifEmpty { viz.parts }.map { it.color }), Modifier.fillMaxSize(), viz.said) })
        TileVisual.WAFFLE -> ({ WaffleView(viz.parts.map { it.value }.ifEmpty { listOf(viz.count ?: 0) }, colors.ifEmpty { listOf(accent) }, Modifier.fillMaxSize(), rows = 2, description = viz.said) })
    }
}

/**
 * The full visual on a wide or large tile, from [viz]: it fills the room under the title. A band visual (a segmented
 * bar, a dot grid, a progress bar) is drawn at its natural height for rows to follow.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenericVisual(visual: TileVisual, viz: VizData, size: TileSize, number: String?, label: String, fill: Boolean = false) {
    val o = LocalTileOptions.current
    val accent = MaterialTheme.colorScheme.primary
    val large = size == TileSize.LARGE
    val partColors = paletteOf(viz.parts.map { it.color })
    // One series takes the tile's colour when one is chosen; several keep their palette so they stay apart.
    val seriesColors = paletteOf(viz.series.map { it.color }).let { c ->
        if (o.color != TileColor.AUTO && viz.series.size == 1) listOf(accent) else c
    }
    val legend = o.legend
    @Composable
    fun partLegend(modifier: Modifier = Modifier) {
        if (legend && viz.parts.isNotEmpty()) TileLegend(viz.parts.mapIndexed { i, p -> Triple(partColors[i], p.name, p.value) }.filter { large || it.third > 0 }, o.values, modifier)
    }
    when (visual) {
        TileVisual.NUMBER -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
            FitText(number ?: viz.count?.toString() ?: "–", TileNumberStyle.copy(fontSize = if (large) 64.sp else 44.sp, lineHeight = if (large) 68.sp else 48.sp),
                MaterialTheme.colorScheme.onSurface)
            if (o.subtitle && label.isNotBlank()) FitText(label, MaterialTheme.typography.bodyMedium, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TileVisual.SPARK -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.padding(end = 12.dp)) {
                FitText(number ?: viz.count?.toString() ?: "–", TileNumberStyle.copy(fontSize = if (large) 52.sp else 34.sp, lineHeight = if (large) 56.sp else 38.sp),
                    MaterialTheme.colorScheme.onSurface)
                if (o.subtitle && label.isNotBlank()) Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            viz.series.firstOrNull()?.let { s -> Spark(s.values, accent, Modifier.weight(1f).fillMaxHeight(if (large) 0.6f else 0.8f), SparkStyle.AREA, description = viz.said) }
        }
        TileVisual.BARS, TileVisual.LINE, TileVisual.AREA -> Column(Modifier.fillMaxSize()) {
            val style = when (visual) { TileVisual.BARS -> SparkStyle.BARS; TileVisual.LINE -> SparkStyle.LINE; else -> SparkStyle.AREA }
            val a = viz.series.getOrNull(0)
            val b = viz.series.getOrNull(1)
            if (a != null) Spark(a.values, seriesColors.getOrElse(0) { accent }, Modifier.weight(1f).fillMaxWidth(), style,
                second = b?.values, secondColor = seriesColors.getOrElse(1) { accent }, description = viz.said)
            if (o.values && viz.from != null && a != null) Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                TileCaption(viz.from.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)))
                Spacer(Modifier.weight(1f))
                TileCaption("today")
            }
            if (legend && viz.series.size > 1) TileLegend(viz.series.mapIndexed { i, s -> Triple(seriesColors[i], s.name, s.values.sum()) }, o.values, Modifier.padding(top = 2.dp))
        }
        TileVisual.HEATMAP -> Column(Modifier.fillMaxSize()) {
            viz.series.firstOrNull()?.let { s ->
                HeatmapView(heatCells(s.values, viz.from), accent, Modifier.weight(1f).fillMaxWidth(), viz.said)
                if (legend) TileCaption("${s.name}: ${s.values.sum()} in ${s.values.size} days", Modifier.padding(top = 2.dp))
            }
        }
        TileVisual.RING -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            val ringSize = Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)
            val center: @Composable () -> Unit = {
                if (o.values) Text(number ?: "${viz.parts.sumOf { it.value }}", style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                    fontFamily = SpaceGrotesk, maxLines = 1)
            }
            if (viz.parts.any { it.value > 0 }) RingChart(viz.parts.map { it.value }, partColors, ringSize, thickness = if (large) 11.dp else 7.dp, description = viz.said) { center() }
            else LimitRing(viz.limit ?: 0f, accent, ringSize, if (large) 11.dp else 7.dp, viz.said) { center() }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                partLegend()
                if (viz.parts.isEmpty() && o.subtitle && viz.limitLabel.isNotBlank()) TileCaption(viz.limitLabel)
            }
        }
        TileVisual.GAUGE -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Gauge(viz.limit ?: 0f, accent, Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true), viz.said) {
                if (o.values) Text(number ?: "${((viz.limit ?: 0f) * 100).toInt()}%", style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                    fontFamily = SpaceGrotesk, maxLines = 1)
            }
        }
        TileVisual.PROGRESS -> Column(Modifier.fillMaxWidth().let { if (fill) it.fillMaxHeight() else it.padding(bottom = 8.dp) }, verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.Bottom) {
                if (o.values) Text("${((viz.limit ?: 0f) * 100).toInt()}%", style = MaterialTheme.typography.titleLarge, fontFamily = SpaceGrotesk, maxLines = 1)
                if (o.subtitle && viz.limitLabel.isNotBlank()) TileCaption(viz.limitLabel, Modifier.padding(start = 8.dp, bottom = 3.dp))
            }
            ProgressBar(viz.limit ?: 0f, accent, Modifier.padding(top = 6.dp).fillMaxWidth().height(if (large) 12.dp else 9.dp), viz.said)
        }
        TileVisual.SEGMENTED -> Column(Modifier.fillMaxWidth().let { if (fill) it.fillMaxHeight() else it.padding(bottom = 8.dp) }, verticalArrangement = Arrangement.Center) {
            SegmentBar(viz.parts.map { it.value }, partColors, Modifier.fillMaxWidth().height(if (large || fill) 14.dp else 9.dp), viz.said)
            partLegend(Modifier.padding(top = 5.dp))
        }
        TileVisual.HBARS -> HBars(viz.parts, partColors, o.rowsAt(size).coerceAtLeast(2), o.values, Modifier.fillMaxSize(), viz.said)
        TileVisual.STACKED -> Column(Modifier.fillMaxSize()) {
            val keys = viz.groupKeys.ifEmpty { viz.parts }
            val keyColors = paletteOf(keys.map { it.color })
            StackedBars(viz.groups, keyColors, Modifier.weight(1f).fillMaxWidth(), viz.said, labels = o.values && large)
            if (legend) TileLegend(keys.mapIndexed { i, p -> Triple(keyColors[i], p.name, p.value) }.filter { large || it.third > 0 }, o.values, Modifier.padding(top = 4.dp))
        }
        TileVisual.WAFFLE -> Column(Modifier.fillMaxWidth().let { if (fill) it.fillMaxHeight() else it.padding(bottom = 8.dp) }) {
            val values = viz.parts.map { it.value }.ifEmpty { listOf(viz.count ?: 0) }
            val rows = if (large) 6 else if (fill) 4 else 2
            WaffleView(values, partColors.ifEmpty { listOf(accent) },
                Modifier.fillMaxWidth().let { if (fill) it.weight(1f) else it.height(if (large) 56.dp else 26.dp) }, rows = rows, description = viz.said)
            partLegend(Modifier.padding(top = 5.dp))
        }
        TileVisual.LIST, TileVisual.TIMELINE -> {}
    }
}

/** A chart's legend: a dot in each colour with its name and, with [values], its number; wraps whole. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TileLegend(items: List<Triple<Color, String, Int>>, values: Boolean = true, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { (c, name, n) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(c, CircleShape))
                Text(if (values) "$name $n" else name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp), maxLines = 1)
            }
        }
    }
}

@Composable
fun TileCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/** A series as calendar cells from [from] (today when unknown). */
fun heatCells(values: List<Int>, from: LocalDate?): List<Heatmap.Cell> {
    val start = from ?: LocalDate.now().minusDays((values.size - 1).toLong().coerceAtLeast(0))
    val days = values.mapIndexed { i, v -> StatDay(start.plusDays(i.toLong()), mapOf(StatMetric.SESSIONS to v)) }
    return Heatmap.cells(days, StatMetric.SESSIONS)
}

/** One value against its limit as a ring: the track, and the arc filled to [fraction]. */
@Composable
fun LimitRing(fraction: Float, color: Color, modifier: Modifier, thickness: Dp, description: String? = null, content: @Composable () -> Unit = {}) {
    val f = fraction.coerceIn(0f, 1f)
    val parts = listOf((f * 1000).toInt(), ((1f - f) * 1000).toInt())
    RingChart(parts, listOf(color, Color.Transparent), modifier, thickness = thickness, gap = 0f, description = description) { content() }
}

/** A fat bar filled to [fraction], growing in. */
@Composable
fun ProgressBar(fraction: Float, color: Color, modifier: Modifier, description: String? = null) {
    val morph = rememberMorph(listOf(fraction.coerceIn(0f, 1f)))
    val track = chartTrack()
    Canvas(modifier.let { m -> description?.let { d -> m.clearAndSetSemantics { contentDescription = d } } ?: m }) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val w = size.width * morph.at(0)
        if (w > 0f) drawRoundRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(color.copy(alpha = 0.75f), color), endX = w.coerceAtLeast(1f)),
            size = Size(w.coerceAtLeast(size.height), size.height), cornerRadius = r)
    }
}

/** Bars across, one per part: its name, the bar and its number; as many as fit, at most [max]. */
@Composable
fun HBars(parts: List<VizPart>, colors: List<Color>, max: Int, values: Boolean, modifier: Modifier, description: String) {
    val top = (parts.maxOfOrNull { it.value } ?: 0).coerceAtLeast(1)
    val morph = rememberMorph(parts.map { it.value.toFloat() / top })
    val track = chartTrack()
    Column(modifier.clearAndSetSemantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.take(max).forEachIndexed { i, p ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (values) Text("${p.value}", style = MaterialTheme.typography.labelMedium, fontFamily = SpaceGrotesk, maxLines = 1)
                }
                Canvas(Modifier.padding(top = 3.dp).fillMaxWidth().height(7.dp)) {
                    val r = CornerRadius(size.height / 2)
                    drawRoundRect(track, cornerRadius = r)
                    val w = size.width * morph.at(i)
                    if (w > 0f) drawRoundRect(colors.getOrElse(i) { colors.lastOrNull() ?: Color.Gray }, size = Size(w.coerceAtLeast(size.height), size.height), cornerRadius = r)
                }
            }
        }
    }
}

/** Stacked bars, one per group (oldest or first left), each cut by its parts in [colors]; they grow in. */
@Composable
fun StackedBars(groups: List<VizGroup>, colors: List<Color>, modifier: Modifier, description: String, labels: Boolean = false) {
    val top = (groups.maxOfOrNull { it.parts.sum() } ?: 0).coerceAtLeast(1)
    val grow = rememberMorph(listOf(1f), 800)
    val track = chartTrack()
    Column(modifier.clearAndSetSemantics { contentDescription = description }) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val n = groups.size.coerceAtLeast(1)
            val slot = size.width / n
            val w = (slot - (slot * 0.28f).coerceAtMost(10.dp.toPx())).coerceAtMost(30.dp.toPx())
            val gap = slot - w
            val p = grow.at(0)
            drawLine(track, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx())
            groups.forEachIndexed { gi, g ->
                var y = size.height
                val x = gi * slot + gap / 2
                g.parts.forEachIndexed { pi, v ->
                    if (v <= 0) return@forEachIndexed
                    val h = size.height * v / top * p
                    drawRoundRect(colors.getOrElse(pi) { colors.lastOrNull() ?: Color.Gray }, Offset(x, y - h), Size(w, (h - 1.5f).coerceAtLeast(1f)),
                        CornerRadius(minOf(w / 2, 3.dp.toPx())))
                    y -= h
                }
            }
        }
        if (labels && groups.size <= 8) Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            groups.forEach { g -> Text(g.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
    }
}

/**
 * A dot grid: one dot per thing (or per few, when there are many), in rows of [rows], coloured by part, filling in
 * one after the other.
 */
@Composable
fun WaffleView(values: List<Int>, colors: List<Color>, modifier: Modifier, rows: Int = 2, description: String? = null) {
    val track = chartTrack()
    val grow = rememberMorph(listOf(1f), 700)
    BoxWithConstraints(modifier.let { m -> description?.let { d -> m.clearAndSetSemantics { contentDescription = d } } ?: m }) {
        val gapDp = 4.dp
        val side = ((maxHeight - gapDp * (rows - 1)) / rows).coerceAtMost(18.dp).coerceAtLeast(4.dp)
        val cols = ((maxWidth + gapDp) / (side + gapDp)).toInt().coerceAtLeast(1)
        val cells = remember(values, cols, rows) { Waffle.cells(values, cols * rows) }
        Canvas(Modifier.fillMaxSize()) {
            val s = side.toPx()
            val g = gapDp.toPx()
            val p = grow.at(0)
            cells.forEachIndexed { i, part ->
                val c = i / rows
                val r = i % rows
                val o = Offset(c * (s + g), r * (s + g))
                if (part < 0) drawCircle(track, s / 2, Offset(o.x + s / 2, o.y + s / 2))
                else {
                    val shown = (p * (cells.size + 4) - i).coerceIn(0f, 1f) * 0.6f + if (p >= 1f) 0.4f else 0.4f * p
                    drawCircle(colors.getOrElse(part) { colors.lastOrNull() ?: Color.Gray }, s / 2 * shown.coerceIn(0.4f, 1f), Offset(o.x + s / 2, o.y + s / 2))
                }
            }
        }
    }
}

/** A little preview of [visual] drawn from made-up data, for the options sheet's row of choices. */
@Composable
fun VisualSample(visual: TileVisual, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val cs = MaterialTheme.colorScheme
    val meaning = listOf(accent, extras.running.dot, extras.waiting.dot, extras.done.dot)
    val colors = paletteOf(meaning)
    val series = remember { listOf(3, 5, 2, 6, 4, 7, 5, 8, 6, 9) }
    Box(modifier, contentAlignment = Alignment.Center) {
        when (visual) {
            TileVisual.NUMBER -> Text("42", style = TileNumberStyle.copy(fontSize = 26.sp, lineHeight = 28.sp), color = cs.onSurface)
            TileVisual.SPARK -> Row(verticalAlignment = Alignment.Bottom) {
                Text("42", style = TileNumberStyle.copy(fontSize = 18.sp, lineHeight = 20.sp), color = cs.onSurface)
                Spark(series, accent, Modifier.padding(start = 4.dp).width(30.dp).height(16.dp), SparkStyle.LINE)
            }
            TileVisual.BARS -> Spark(series, accent, Modifier.fillMaxSize(0.8f), SparkStyle.BARS)
            TileVisual.LINE -> Spark(series, accent, Modifier.fillMaxSize(0.8f), SparkStyle.LINE)
            TileVisual.AREA -> Spark(series, accent, Modifier.fillMaxSize(0.8f), SparkStyle.AREA)
            TileVisual.HBARS -> Column(Modifier.fillMaxWidth(0.8f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(1f, 0.6f, 0.8f).forEachIndexed { i, f -> Box(Modifier.fillMaxWidth(f).height(5.dp).background(colors[i], CircleShape)) }
            }
            TileVisual.RING -> RingChart(listOf(4, 3, 2), colors.take(3), Modifier.size(34.dp), thickness = 5.dp)
            TileVisual.GAUGE -> Gauge(0.66f, accent, Modifier.size(36.dp))
            TileVisual.SEGMENTED -> SegmentBar(listOf(4, 3, 2, 3), colors, Modifier.fillMaxWidth(0.8f).height(8.dp))
            TileVisual.STACKED -> StackedBars(List(6) { VizGroup("", listOf(2 + it % 3, 1 + it % 2, it % 2)) }, colors, Modifier.fillMaxSize(0.8f), "")
            TileVisual.WAFFLE -> WaffleView(listOf(7, 4, 3), colors, Modifier.fillMaxWidth(0.82f).height(22.dp), rows = 2)
            TileVisual.HEATMAP -> HeatmapView(heatCells(List(28) { (it * 7) % 5 }, null), accent, Modifier.fillMaxSize(0.8f))
            TileVisual.LIST -> Column(Modifier.fillMaxWidth(0.8f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { i ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(5.dp).background(accent, CircleShape))
                        Box(Modifier.padding(start = 4.dp).fillMaxWidth(if (i == 1) 0.6f else 0.9f).height(4.dp).background(cs.onSurface.copy(alpha = 0.25f), CircleShape))
                    }
                }
            }
            TileVisual.PROGRESS -> ProgressBar(0.62f, accent, Modifier.fillMaxWidth(0.8f).height(8.dp))
            TileVisual.TIMELINE -> DayLineView(listOf(DayLine.Block(0.15f, 0.3f, false), DayLine.Block(0.5f, 0.62f, true)), 0.55f, accent, Modifier.fillMaxWidth(0.8f).height(16.dp))
        }
    }
}
