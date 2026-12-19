package dk.langkilde.mindwheel.ui

/**
 * What a tile's data is, so only visuals that can draw it are offered: a [COUNT] (one number), a [SERIES] over time
 * (a value per day), a [BREAKDOWN] by category, a [LIST] of rows, a value against a [LIMIT] (a goal or a cap), or a
 * [SCHEDULE] (things placed across the day), or [GROUPS]: a breakdown for each of several things (lanes per factory,
 * ok and failed per day).
 */
enum class DataShape { COUNT, SERIES, BREAKDOWN, GROUPS, LIST, LIMIT, SCHEDULE }

/**
 * Every way a tile can draw its data, defined once. [needs]: the data shapes it can draw (any one is enough); [band]:
 * it is a thin strip that leaves room for rows under it on a wide or large tile, instead of filling the tile.
 */
enum class TileVisual(val id: String, val title: String, val needs: Set<DataShape>, val band: Boolean = false) {
    NUMBER("number", "Number", setOf(DataShape.COUNT, DataShape.LIMIT)),
    SPARK("spark", "Number + sparkline", setOf(DataShape.SERIES)),
    BARS("bars", "Bars", setOf(DataShape.SERIES)),
    HBARS("hbars", "Bars across", setOf(DataShape.BREAKDOWN)),
    LINE("line", "Line", setOf(DataShape.SERIES)),
    AREA("area", "Area", setOf(DataShape.SERIES)),
    RING("ring", "Ring", setOf(DataShape.BREAKDOWN, DataShape.LIMIT)),
    GAUGE("gauge", "Gauge", setOf(DataShape.LIMIT)),
    SEGMENTED("segmented", "Segmented bar", setOf(DataShape.BREAKDOWN), band = true),
    STACKED("stacked", "Stacked bars", setOf(DataShape.GROUPS)),
    WAFFLE("waffle", "Dot grid", setOf(DataShape.COUNT, DataShape.BREAKDOWN), band = true),
    HEATMAP("heatmap", "Calendar", setOf(DataShape.SERIES)),
    LIST("list", "List", setOf(DataShape.LIST)),
    PROGRESS("progress", "Progress", setOf(DataShape.LIMIT), band = true),
    TIMELINE("timeline", "Day line", setOf(DataShape.SCHEDULE), band = true),
    ;

    /** Whether this visual can draw data of [shapes]. */
    fun fits(shapes: Set<DataShape>): Boolean = needs.any { it in shapes }

    companion object {
        fun of(id: String?): TileVisual? = entries.firstOrNull { it.id == id }
    }
}

/**
 * About ten colours that read on glass in light and dark, and Auto: the mode's accent. No orange or amber. [light] is
 * the tone on a light background, [dark] the brighter one on dark, both as ARGB.
 */
enum class TileColor(val id: String, val title: String, val light: Long, val dark: Long) {
    AUTO("auto", "Auto", 0, 0),
    TEAL("teal", "Teal", 0xFF0B6E7D, 0xFF2CC2D1),
    CYAN("cyan", "Cyan", 0xFF0E7490, 0xFF22D3EE),
    SKY("sky", "Sky", 0xFF0369A1, 0xFF38BDF8),
    BLUE("blue", "Blue", 0xFF1D4ED8, 0xFF60A5FA),
    INDIGO("indigo", "Indigo", 0xFF4338CA, 0xFF818CF8),
    VIOLET("violet", "Violet", 0xFF6D28D9, 0xFFA78BFA),
    ROSE("rose", "Rose", 0xFFBE123C, 0xFFFB7185),
    GREEN("green", "Green", 0xFF15803D, 0xFF4ADE80),
    LIME("lime", "Lime", 0xFF4D7C0F, 0xFFA3E635),
    SLATE("slate", "Slate", 0xFF475569, 0xFF94A3B8),
    ;

    companion object {
        fun of(id: String?): TileColor? = entries.firstOrNull { it.id == id }

        /** The curated colours, without Auto: what a breakdown's multi-colour palette steps through. */
        val curated: List<TileColor> get() = entries.filter { it != AUTO }
    }
}

/** How a breakdown is coloured: by meaning (green done, red failed…), in shades of the tile's colour, or many colours. */
enum class TilePalette(val id: String, val title: String) {
    MEANING("meaning", "By meaning"), SHADES("shades", "Shades"), MULTI("multi", "Many colours");

    companion object {
        fun of(id: String?): TilePalette? = entries.firstOrNull { it.id == id }
    }
}

/** How tightly a tile lays out its rows. */
enum class TileDensity(val id: String, val title: String) {
    COMFORTABLE("comfortable", "Comfortable"), COMPACT("compact", "Compact");

    companion object {
        fun of(id: String?): TileDensity? = entries.firstOrNull { it.id == id }
    }
}

/** The card a tile is drawn on: glass, glass washed in the tile's colour, or a solid colour. */
enum class TileStyle(val id: String, val title: String) {
    GLASS("glass", "Glass"), TINTED("tinted", "Tinted glass"), SOLID("solid", "Solid");

    companion object {
        fun of(id: String?): TileStyle? = entries.firstOrNull { it.id == id }
    }
}

/** What each tile can show: its data shapes, its default visual and which details apply to it. */
object TileVisuals {
    /** The shapes of each tile's data. */
    fun shapes(kind: TileKind): Set<DataShape> = when (kind) {
        TileKind.NEEDS_YOU -> setOf(DataShape.COUNT, DataShape.BREAKDOWN, DataShape.LIST)
        TileKind.ASK -> emptySet()
        TileKind.USAGE -> setOf(DataShape.LIMIT)
        TileKind.CONNECTION -> setOf(DataShape.LIST)
        TileKind.RECENT_PLAN -> setOf(DataShape.COUNT, DataShape.SERIES, DataShape.LIST)
        TileKind.FACTS -> setOf(DataShape.COUNT, DataShape.BREAKDOWN, DataShape.LIST)
        TileKind.TODAY -> setOf(DataShape.COUNT, DataShape.SCHEDULE, DataShape.LIST)
        TileKind.FOLLOWUPS -> setOf(DataShape.COUNT, DataShape.SERIES, DataShape.LIST)
        TileKind.REMINDERS -> setOf(DataShape.COUNT, DataShape.BREAKDOWN, DataShape.SERIES, DataShape.LIST)
        TileKind.GOALS -> setOf(DataShape.COUNT, DataShape.LIMIT, DataShape.LIST)
        TileKind.MEETING_NOTES -> setOf(DataShape.COUNT, DataShape.LIST)
        TileKind.WORKING -> setOf(DataShape.COUNT, DataShape.LIST)
        TileKind.FACTORIES -> setOf(DataShape.COUNT, DataShape.BREAKDOWN, DataShape.GROUPS, DataShape.SERIES, DataShape.LIST)
        TileKind.PULL_REQUESTS -> setOf(DataShape.COUNT, DataShape.BREAKDOWN, DataShape.LIST)
        TileKind.MY_WORK -> setOf(DataShape.COUNT, DataShape.BREAKDOWN, DataShape.GROUPS, DataShape.LIST)
        TileKind.LATEST_BUILD -> setOf(DataShape.COUNT, DataShape.BREAKDOWN, DataShape.GROUPS, DataShape.SERIES, DataShape.LIST)
        TileKind.BACKLOG -> setOf(DataShape.COUNT, DataShape.BREAKDOWN, DataShape.GROUPS, DataShape.LIST)
        TileKind.OUTSIDE -> setOf(DataShape.COUNT, DataShape.BREAKDOWN, DataShape.LIST)
        TileKind.STATISTICS -> setOf(DataShape.COUNT, DataShape.SERIES, DataShape.BREAKDOWN, DataShape.GROUPS)
    }

    /** The visuals a tile can take, in the order they are offered. */
    fun allowed(kind: TileKind): List<TileVisual> {
        val shapes = shapes(kind)
        return TileVisual.entries.filter { v ->
            v.fits(shapes) && when (v) {
                // A sparkline needs a number to go with it.
                TileVisual.SPARK -> DataShape.COUNT in shapes
                else -> true
            }
        }
    }

    /** What a tile shows when the user hasn't chosen: varied across Home, not rings everywhere. */
    fun default(kind: TileKind): TileVisual? = when (kind) {
        TileKind.NEEDS_YOU -> TileVisual.LIST
        TileKind.ASK -> null
        TileKind.USAGE -> TileVisual.GAUGE
        TileKind.CONNECTION -> TileVisual.LIST
        TileKind.RECENT_PLAN -> TileVisual.LIST
        TileKind.FACTS -> TileVisual.SEGMENTED
        TileKind.TODAY -> TileVisual.TIMELINE
        TileKind.FOLLOWUPS -> TileVisual.LIST
        TileKind.REMINDERS -> TileVisual.LIST
        TileKind.GOALS -> TileVisual.PROGRESS
        TileKind.MEETING_NOTES -> TileVisual.LIST
        TileKind.WORKING -> TileVisual.LIST
        TileKind.FACTORIES -> TileVisual.HBARS
        TileKind.PULL_REQUESTS -> TileVisual.RING
        TileKind.MY_WORK -> TileVisual.SEGMENTED
        TileKind.LATEST_BUILD -> TileVisual.WAFFLE
        TileKind.BACKLOG -> TileVisual.STACKED
        TileKind.OUTSIDE -> TileVisual.LIST
        TileKind.STATISTICS -> TileVisual.BARS
    }

    /** Whether the tile's data runs over time, so a range (7 to 90 days) applies. */
    fun hasRange(kind: TileKind): Boolean = DataShape.SERIES in shapes(kind)

    /** Whether the range applies with this visual: only visuals that draw a series use it. */
    fun usesRange(kind: TileKind, visual: TileVisual?): Boolean =
        hasRange(kind) && (kind == TileKind.STATISTICS || visual in SERIES_VISUALS)

    private val SERIES_VISUALS = setOf(TileVisual.SPARK, TileVisual.BARS, TileVisual.LINE, TileVisual.AREA, TileVisual.HEATMAP)

    /** Whether a legend can be shown: a breakdown or two series. */
    fun hasLegend(visual: TileVisual?): Boolean = visual in setOf(
        TileVisual.RING, TileVisual.SEGMENTED, TileVisual.STACKED, TileVisual.HBARS, TileVisual.WAFFLE, TileVisual.BARS, TileVisual.LINE, TileVisual.AREA,
    )

    /** The metrics a tile can count, where it has a choice. */
    fun metrics(kind: TileKind): List<StatMetric> = when (kind) {
        TileKind.STATISTICS -> StatMetric.entries
        TileKind.FACTORIES -> listOf(StatMetric.FACTORY_DONE, StatMetric.PRS_MERGED)
        else -> emptyList()
    }

    /** The default metrics when the user hasn't chosen. */
    fun defaultMetrics(kind: TileKind): List<StatMetric> = when (kind) {
        TileKind.FACTORIES -> listOf(StatMetric.FACTORY_DONE)
        TileKind.LATEST_BUILD -> listOf(StatMetric.BUILDS_OK, StatMetric.BUILDS_FAILED)
        else -> listOf(StatMetric.SESSIONS)
    }

    /** The rows a tile shows at most by default at [size] (the user can choose 1 to 8). */
    fun defaultRows(size: TileSize): Int = when (size) {
        TileSize.SMALL -> 1
        TileSize.WIDE -> 2
        TileSize.LARGE -> 6
    }
}

/**
 * A tile's options, read from what is kept with the layout (`Tile.options`, plain strings) and written back the same
 * way, so they are saved per mode and per Mac with it. What isn't set takes the default; [toOptions] writes only what
 * differs from it, so a tile left alone stays as small as before. Older options carry over: the Statistics tile's
 * `chart` is its visual now.
 */
data class TileOptions(
    val visual: TileVisual? = null,
    val color: TileColor = TileColor.AUTO,
    val palette: TilePalette = TilePalette.MEANING,
    val rows: Int? = null,
    val legend: Boolean = true,
    val values: Boolean = true,
    val subtitle: Boolean = true,
    val days: Int = 14,
    val metrics: List<StatMetric> = emptyList(),
    val factory: String? = null,
    val target: String? = null,
    val density: TileDensity = TileDensity.COMFORTABLE,
    val style: TileStyle = TileStyle.GLASS,
) {
    /** The visual to draw for [kind]: the chosen one when the tile allows it, else the tile's default. */
    fun visualFor(kind: TileKind): TileVisual? = visual?.takeIf { it in TileVisuals.allowed(kind) } ?: TileVisuals.default(kind)

    /** At most this many rows at [size]: the chosen number (1 to 8), else the size's default. */
    fun rowsAt(size: TileSize): Int = rows ?: TileVisuals.defaultRows(size)

    /** The metrics to count for [kind]: the chosen ones it can count, else its defaults. */
    fun metricsFor(kind: TileKind): List<StatMetric> {
        val allowed = TileVisuals.metrics(kind)
        return metrics.filter { allowed.isEmpty() || it in allowed }.ifEmpty { TileVisuals.defaultMetrics(kind) }
    }

    fun toOptions(): Map<String, String> = buildMap {
        visual?.let { put("visual", it.id) }
        if (color != TileColor.AUTO) put("color", color.id)
        if (palette != TilePalette.MEANING) put("palette", palette.id)
        rows?.let { put("rows", "$it") }
        if (!legend) put("legend", "0")
        if (!this@TileOptions.values) put("values", "0")
        if (!subtitle) put("subtitle", "0")
        if (days != 14) put("days", "$days")
        if (metrics.isNotEmpty()) put("metric", metrics.joinToString("+") { it.id })
        factory?.let { put("factory", it) }
        target?.let { put("target", it) }
        if (density != TileDensity.COMFORTABLE) put("density", density.id)
        if (style != TileStyle.GLASS) put("style", style.id)
    }

    companion object {
        /** The visual each of the Statistics tile's old charts became. */
        private val CHARTS = mapOf("bars" to TileVisual.BARS, "line" to TileVisual.LINE, "area" to TileVisual.AREA, "ring" to TileVisual.RING, "heatmap" to TileVisual.HEATMAP)

        fun of(options: Map<String, String>): TileOptions {
            fun get(k: String) = options[k]?.takeIf { it.isNotEmpty() }
            fun flag(k: String) = get(k)?.let { it != "0" && it != "false" } ?: true
            return TileOptions(
                visual = TileVisual.of(get("visual")) ?: CHARTS[get("chart")],
                color = TileColor.of(get("color")) ?: TileColor.AUTO,
                palette = TilePalette.of(get("palette")) ?: TilePalette.MEANING,
                rows = get("rows")?.toIntOrNull()?.coerceIn(1, 8),
                legend = flag("legend"),
                values = flag("values"),
                subtitle = flag("subtitle"),
                days = get("days")?.toIntOrNull()?.takeIf { it in StatRanges } ?: 14,
                metrics = get("metric")?.split('+')?.mapNotNull(StatMetric::of)?.distinct()?.take(2).orEmpty(),
                factory = get("factory"),
                target = get("target"),
                density = TileDensity.of(get("density")) ?: TileDensity.COMFORTABLE,
                style = TileStyle.of(get("style")) ?: TileStyle.GLASS,
            )
        }

        fun of(tile: Tile): TileOptions = of(tile.options)
    }
}

/** A dot grid's cells: which part each dot belongs to, and how many dots stand for one thing. */
object Waffle {
    /**
     * [cells] dots for [values] in order, each part's dots together; with more things than dots each dot stands for
     * several, rounded so a part with anything keeps at least one dot. Dots beyond the total are empty (-1).
     */
    fun cells(values: List<Int>, cells: Int): List<Int> {
        val total = values.sum()
        if (total <= 0 || cells <= 0) return List(cells.coerceAtLeast(0)) { -1 }
        if (total <= cells) return values.flatMapIndexed { i, v -> List(v.coerceAtLeast(0)) { i } } + List(cells - total) { -1 }
        val raw = values.map { it.toDouble() * cells / total }
        val counts = raw.map { kotlin.math.floor(it).toInt() }.toMutableList()
        values.forEachIndexed { i, v -> if (v > 0 && counts[i] == 0) counts[i] = 1 }
        var left = cells - counts.sum()
        val order = raw.indices.sortedByDescending { raw[it] - kotlin.math.floor(raw[it]) }
        var k = 0
        while (left > 0 && order.isNotEmpty()) { counts[order[k % order.size]]++; left--; k++ }
        while (left < 0) {
            val i = counts.indices.filter { counts[it] > 1 }.maxByOrNull { counts[it] } ?: break
            counts[i]--; left++
        }
        return counts.flatMapIndexed { i, n -> List(n) { i } }.take(cells)
    }

    /** How many things one dot stands for, rounded up. */
    fun per(total: Int, cells: Int): Int = if (cells <= 0 || total <= cells) 1 else (total + cells - 1) / cells
}

/** Colours for a breakdown with [n] parts, picked by the tile's palette. */
object TilePalettes {
    /** The curated colours for many-colour breakdowns, starting from [start] so the first part keeps the tile's colour. */
    fun multi(start: TileColor, n: Int): List<TileColor> {
        val list = TileColor.curated
        val from = list.indexOf(start).coerceAtLeast(0)
        // Every third colour, so neighbours differ clearly.
        return List(n) { i -> list[(from + i * 3) % list.size] }
    }

    /** How far each of [n] shades is mixed towards the background: the first is the colour itself, the last 60% faded. */
    fun shadeSteps(n: Int): List<Float> = if (n <= 1) listOf(0f) else List(n) { i -> 0.6f * i / (n - 1) }
}
