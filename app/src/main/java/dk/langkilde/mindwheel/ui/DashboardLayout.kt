package dk.langkilde.mindwheel.ui

/** How much of the grid a tile takes: small 1×1, wide 2×1, large 2×2 (columns × rows). */
enum class TileSize(val id: String, val title: String, val cols: Int, val rows: Int) {
    SMALL("small", "Small", 1, 1),
    WIDE("wide", "Wide", 2, 1),
    LARGE("large", "Large", 2, 2);

    companion object {
        fun of(id: String?): TileSize? = entries.firstOrNull { it.id == id }
    }
}

private val BOTH = setOf(Mode.PLAN, Mode.BUILD)
private val PLAN = setOf(Mode.PLAN)
private val BUILD = setOf(Mode.BUILD)

/**
 * A tile a mode's Home can show, by its stable id (the same on iOS). Every tile comes in all three sizes, each drawn its
 * own way ([TileMetrics]); [defaultSize] is the one it gets when added or migrated.
 */
enum class TileKind(
    val id: String,
    val title: String,
    val about: String,
    val defaultSize: TileSize,
    val modes: Set<Mode>,
) {
    NEEDS_YOU("needsYou", "Needs you", "Questions and sessions that wait for you", TileSize.LARGE, BOTH),
    ASK("ask", "Ask MindWheel", "The questions you asked lately; tap it to ask another", TileSize.WIDE, BOTH),
    USAGE("usage", "Usage", "How much of your AI plan is used", TileSize.SMALL, BOTH),
    CONNECTION("connection", "Connection", "Whether the Mac is online, with retry", TileSize.SMALL, BOTH),
    RECENT_PLAN("recentPlan", "Recent Plan sessions", "The Plan sessions you were in last", TileSize.WIDE, PLAN),
    FACTS("facts", "Facts to approve", "New facts waiting for your yes or no", TileSize.SMALL, PLAN),
    TODAY("today", "Today and meetings", "What's still on your calendar today", TileSize.WIDE, PLAN),
    FOLLOWUPS("followups", "Follow-ups", "Actions and questions you own", TileSize.SMALL, PLAN),
    REMINDERS("reminders", "Reminders", "Your open reminders", TileSize.SMALL, PLAN),
    GOALS("goals", "Goals", "Your goals, and how they are going", TileSize.WIDE, PLAN),
    MEETING_NOTES("meetingNotes", "Meeting notes", "Notes from today's meetings", TileSize.WIDE, PLAN),
    WORKING("working", "Working now", "Build sessions working right now", TileSize.WIDE, BUILD),
    FACTORIES("factories", "Factories", "Each factory's status and what waits", TileSize.WIDE, BUILD),
    PULL_REQUESTS("pullRequests", "Pull requests", "Reviews waiting for you", TileSize.SMALL, BUILD),
    MY_WORK("myWork", "My work", "Work items assigned to you", TileSize.WIDE, BUILD),
    LATEST_BUILD("latestBuild", "Latest build", "The newest test build and its state", TileSize.SMALL, BUILD),
    BACKLOG("backlog", "Backlog", "Open work items in the project", TileSize.SMALL, BUILD),
    OUTSIDE("outside", "Outside sessions", "Sessions started in a terminal or Claude desktop", TileSize.WIDE, BUILD),
    STATISTICS("statistics", "Statistics", "What happened lately, as the chart you choose", TileSize.WIDE, BOTH),
    ;

    /** Every tile can be customised: its visual where it has a choice, its colour and its card ([TileOptions]). */
    val hasOptions: Boolean get() = true

    /** Small, wide and large, in the order the size control cycles through them. */
    val sizes: List<TileSize> get() = TileSize.entries

    fun fits(size: TileSize) = size in sizes

    /** The next size this tile supports, round to the first: what a tap on the size control does. */
    fun nextSize(size: TileSize): TileSize = sizes[(sizes.indexOf(size) + 1).mod(sizes.size)]

    companion object {
        fun of(id: String?): TileKind? = entries.firstOrNull { it.id == id }

        fun forMode(mode: Mode): List<TileKind> = entries.filter { mode in it.modes }
    }
}

/**
 * A tile on Home at its size, with its own [options] (the Statistics tile's chart, metric and range; which factory or
 * build target a tile follows), kept with the layout.
 */
data class Tile(val kind: TileKind, val size: TileSize = kind.defaultSize, val options: Map<String, String> = emptyMap()) {
    fun option(key: String): String? = options[key]?.takeIf { it.isNotEmpty() }
}

/** The Statistics tile's choices, from its options; what isn't set or isn't known takes the default. */
data class StatOptions(val chart: StatChart = StatChart.BARS, val metrics: List<StatMetric> = listOf(StatMetric.SESSIONS), val days: Int = 14) {
    fun toOptions(): Map<String, String> = mapOf("chart" to chart.id, "metric" to metrics.joinToString("+") { it.id }, "days" to "$days")

    companion object {
        fun of(t: Tile): StatOptions = StatOptions(
            chart = StatChart.of(t.option("chart")) ?: StatChart.BARS,
            metrics = t.option("metric")?.split('+')?.mapNotNull(StatMetric::of)?.distinct()?.take(2)?.ifEmpty { null } ?: listOf(StatMetric.SESSIONS),
            days = t.option("days")?.toIntOrNull()?.takeIf { it in StatRanges } ?: 14,
        )
    }
}

/** A tile where packing put it: its top row and left column. */
data class PlacedTile(val tile: Tile, val row: Int, val col: Int) {
    val cols: Int get() = tile.size.cols
    val rows: Int get() = tile.size.rows
}

object Grid {
    /** 2 columns on a phone, 4 on a wide window. */
    fun columns(width: WidthClass): Int = if (width == WidthClass.COMPACT) 2 else 4

    /**
     * First-fit packing: each tile in order goes to the first place, row by row and left to right, where it fits.
     * The order is the position; a later small tile fills a hole a wider one left, so there are never gaps.
     */
    fun pack(tiles: List<Tile>, columns: Int): List<PlacedTile> =
        packSizes(tiles.map { it.size }, columns).mapIndexed { i, (r, c) -> PlacedTile(tiles[i], r, c) }

    /** [pack] for sizes alone: each one's top row and left column. */
    fun packSizes(sizes: List<TileSize>, columns: Int): List<Pair<Int, Int>> {
        val cols = columns.coerceAtLeast(2)
        val taken = mutableListOf<BooleanArray>()
        fun free(r: Int, c: Int) = r >= taken.size || !taken[r][c]
        return sizes.map { size ->
            val w = size.cols.coerceAtMost(cols)
            val h = size.rows
            var row = 0
            var at: Pair<Int, Int>? = null
            while (at == null) {
                for (c in 0..cols - w) {
                    if ((row until row + h).all { r -> (c until c + w).all { free(r, it) } }) {
                        at = row to c
                        break
                    }
                }
                if (at == null) row++
            }
            val (r0, c0) = at
            while (taken.size < r0 + h) taken.add(BooleanArray(cols))
            for (r in r0 until r0 + h) for (c in c0 until c0 + w) taken[r][c] = true
            at
        }
    }

    fun rowCount(placed: List<PlacedTile>): Int = placed.maxOfOrNull { it.row + it.rows } ?: 0
}

/** Where a tile is drawn, in pixels. */
data class TileRect(val x: Int, val y: Int, val width: Int, val height: Int) {
    val right get() = x + width
    val bottom get() = y + height
}

/**
 * The fixed geometry of tiles: a grid row is one square cell high, so a small tile is square, a wide one is two cells
 * across and half as high as it is wide, and a large one is square across two rows. A tile never grows with its data;
 * only an accessibility text size makes rows taller.
 */
object TileMetrics {
    /** At most this many lines: wide shows 2 compact ones, large 6 with a second line each, small none. */
    fun lines(size: TileSize): Int = when (size) {
        TileSize.SMALL -> 0
        TileSize.WIDE -> 2
        TileSize.LARGE -> 6
    }

    /** One cell's width for [columns] across [width] with [gap] between them. */
    fun cell(width: Int, columns: Int, gap: Int): Int {
        val cols = columns.coerceAtLeast(2)
        return ((width - gap * (cols - 1)) / cols).coerceAtLeast(0)
    }

    /** A row's height: a square cell, taller only with text larger than normal (up to twice), never shorter. */
    fun rowHeight(cell: Int, fontScale: Float, ratio: Float = 1f): Int = (cell * ratio * fontScale.coerceIn(1f, 2f)).toInt()

    fun height(size: TileSize, row: Int, gap: Int): Int = row * size.rows + gap * (size.rows - 1)

    fun width(size: TileSize, cell: Int, gap: Int, columns: Int): Int {
        val cols = size.cols.coerceAtMost(columns.coerceAtLeast(2))
        return cell * cols + gap * (cols - 1)
    }

    /**
     * Every tile's rectangle, packed first-fit ([Grid.packSizes]); each depends only on its size, never its data.
     * [rowRatio] makes rows shorter than square (the small strips atop Factories and Work).
     */
    fun layout(sizes: List<TileSize>, columns: Int, width: Int, gap: Int, fontScale: Float = 1f, rowRatio: Float = 1f): List<TileRect> {
        val cols = columns.coerceAtLeast(2)
        val cell = cell(width, cols, gap)
        val row = rowHeight(cell, fontScale, rowRatio)
        return Grid.packSizes(sizes, cols).mapIndexed { i, (r, c) ->
            TileRect(c * (cell + gap), r * (row + gap), width(sizes[i], cell, gap, cols), height(sizes[i], row, gap))
        }
    }

    /** How tall the whole grid is. */
    fun totalHeight(rects: List<TileRect>): Int = rects.maxOfOrNull { it.bottom } ?: 0
}

/**
 * A mode's Home: its tiles in order (the order is the position). Stored on the phone as `needsYou:large,today:wide`;
 * unknown tiles, tiles of the other mode and repeats are dropped, a size the tile doesn't support becomes its default.
 */
data class DashboardLayout(val mode: Mode, val tiles: List<Tile>) {
    val kinds: List<TileKind> get() = tiles.map { it.kind }

    operator fun contains(kind: TileKind) = tiles.any { it.kind == kind }

    fun indexOf(kind: TileKind) = tiles.indexOfFirst { it.kind == kind }

    /** The tile at [from] moved to [to]; the others close up around it. */
    fun move(from: Int, to: Int): DashboardLayout {
        if (from !in tiles.indices) return this
        val list = tiles.toMutableList()
        val t = list.removeAt(from)
        list.add(to.coerceIn(0, list.size), t)
        return copy(tiles = list)
    }

    fun move(kind: TileKind, to: Int) = move(indexOf(kind), to)

    /** [kind] at [size], when it supports that size. */
    fun resize(kind: TileKind, size: TileSize): DashboardLayout =
        if (!kind.fits(size)) this else copy(tiles = tiles.map { if (it.kind == kind) it.copy(size = size) else it })

    fun cycleSize(kind: TileKind): DashboardLayout =
        tiles.firstOrNull { it.kind == kind }?.let { resize(kind, kind.nextSize(it.size)) } ?: this

    fun hide(kind: TileKind) = copy(tiles = tiles.filter { it.kind != kind })

    /** [kind]'s options set to [options]; empty values are dropped. */
    fun withOptions(kind: TileKind, options: Map<String, String>): DashboardLayout =
        copy(tiles = tiles.map { if (it.kind == kind) it.copy(options = options.filterValues { v -> v.isNotEmpty() }) else it })

    /** Adds [kind] at [size] (its default when it doesn't support that), at [at] or last; never twice, never the other mode's. */
    fun add(kind: TileKind, size: TileSize = kind.defaultSize, at: Int = tiles.size): DashboardLayout {
        if (kind in this || mode !in kind.modes) return this
        val list = tiles.toMutableList()
        list.add(at.coerceIn(0, list.size), Tile(kind, if (kind.fits(size)) size else kind.defaultSize))
        return copy(tiles = list)
    }

    /** The tiles of the mode not on this Home, in catalogue order. */
    fun missing(): List<TileKind> = TileKind.forMode(mode).filter { it !in this }

    val isDefault: Boolean get() = this == default(mode)

    /** `kind:size`, then `:key=value;key=value` for a tile with options (values URL-encoded). */
    fun encode(): String = tiles.joinToString(",") { t ->
        "${t.kind.id}:${t.size.id}" + if (t.options.isEmpty()) "" else ":" + t.options.entries.sortedBy { it.key }
            .joinToString(";") { (k, v) -> "$k=${java.net.URLEncoder.encode(v, "UTF-8")}" }
    }

    companion object {
        fun default(mode: Mode): DashboardLayout = DashboardLayout(mode, when (mode) {
            Mode.PLAN -> listOf(
                Tile(TileKind.NEEDS_YOU, TileSize.LARGE), Tile(TileKind.TODAY, TileSize.WIDE), Tile(TileKind.FACTS, TileSize.SMALL),
                Tile(TileKind.FOLLOWUPS, TileSize.SMALL), Tile(TileKind.RECENT_PLAN, TileSize.WIDE),
                Tile(TileKind.STATISTICS, TileSize.WIDE, TileOptions(visual = TileVisual.AREA).toOptions()),
            )
            Mode.BUILD -> listOf(
                Tile(TileKind.NEEDS_YOU, TileSize.LARGE), Tile(TileKind.WORKING, TileSize.WIDE), Tile(TileKind.FACTORIES, TileSize.WIDE),
                Tile(TileKind.PULL_REQUESTS, TileSize.SMALL), Tile(TileKind.LATEST_BUILD, TileSize.SMALL),
                Tile(TileKind.STATISTICS, TileSize.WIDE, TileOptions(visual = TileVisual.BARS, metrics = listOf(StatMetric.BUILDS_OK, StatMetric.BUILDS_FAILED)).toOptions()),
            )
        })

        fun parse(mode: Mode, s: String?): DashboardLayout? {
            if (s == null) return null
            val tiles = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { part ->
                val bits = part.split(':', limit = 3)
                val kind = TileKind.of(bits[0])?.takeIf { mode in it.modes } ?: return@mapNotNull null
                val options = bits.getOrNull(2).orEmpty().split(';').mapNotNull { kv ->
                    val (k, v) = kv.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                    k.trim().takeIf { it.isNotEmpty() }?.let { it to runCatching { java.net.URLDecoder.decode(v, "UTF-8") }.getOrDefault(v) }
                }.toMap()
                Tile(kind, TileSize.of(bits.getOrNull(1))?.takeIf(kind::fits) ?: kind.defaultSize, options)
            }.distinctBy { it.kind }
            return DashboardLayout(mode, tiles)
        }
    }
}

/**
 * Where Home layouts and tile strips are kept on the phone: one map of strings, keyed per mode and per paired Mac
 * instance (`home.plan@<instance>`), with the mode's last saved layout (`home.plan`) as the fallback for a Mac that
 * has none yet, and the defaults after that.
 */
object LayoutStore {
    fun homeKey(mode: Mode, instance: String? = null) = "home.${mode.id}" + (instance?.let { "@$it" } ?: "")

    fun stripKey(strip: String, instance: String? = null) = "strip.$strip" + (instance?.let { "@$it" } ?: "")

    fun home(stored: Map<String, String>, mode: Mode, instance: String?): DashboardLayout =
        (instance?.let { DashboardLayout.parse(mode, stored[homeKey(mode, it)]) })
            ?: DashboardLayout.parse(mode, stored[homeKey(mode)])
            ?: DashboardLayout.default(mode)

    /** Saves [layout] for this Mac and as the mode's fallback. */
    fun saveHome(stored: Map<String, String>, instance: String?, layout: DashboardLayout): Map<String, String> {
        val v = layout.encode()
        return stored + (homeKey(layout.mode) to v) + (instance?.let { mapOf(homeKey(layout.mode, it) to v) } ?: emptyMap())
    }

    /** Back to the defaults for this Mac and as the mode's fallback. */
    fun resetHome(stored: Map<String, String>, instance: String?, mode: Mode): Map<String, String> =
        stored - homeKey(mode) - listOfNotNull(instance?.let { homeKey(mode, it) }).toSet()

    fun strip(stored: Map<String, String>, strip: String, instance: String?): StripLayout =
        (instance?.let { stored[stripKey(strip, it)] } ?: stored[stripKey(strip)])?.let(StripLayout::parse) ?: StripLayout()

    fun saveStrip(stored: Map<String, String>, strip: String, instance: String?, layout: StripLayout): Map<String, String> {
        val v = layout.encode()
        return stored + (stripKey(strip) to v) + (instance?.let { mapOf(stripKey(strip, it) to v) } ?: emptyMap())
    }

    /**
     * Puts [kind] at the end of every stored Home that can show it, once ([flag] marks that it was done), so a tile that
     * is new reaches Homes laid out before it. Null when it was done already.
     */
    fun addOnce(stored: Map<String, String>, kind: TileKind, size: TileSize = kind.defaultSize, flag: String = "added.${kind.id}"): Map<String, String>? {
        if (stored.containsKey(flag)) return null
        val homes = stored.filterKeys { it.startsWith("home.") }.mapValues { (key, v) ->
            val mode = Mode.entries.firstOrNull { key == homeKey(it) || key.startsWith(homeKey(it) + "@") } ?: return@mapValues v
            DashboardLayout.parse(mode, v)?.add(kind, size)?.encode() ?: v
        }
        return stored + homes + (flag to "1")
    }

    /** The card ids Home used before tiles, and the tile each became. */
    private val LEGACY = mapOf(
        "ask" to TileKind.ASK, "needsYou" to TileKind.NEEDS_YOU, "working" to TileKind.WORKING, "recent" to TileKind.RECENT_PLAN,
        "factories" to TileKind.FACTORIES, "today" to TileKind.TODAY, "facts" to TileKind.FACTS, "builds" to TileKind.LATEST_BUILD,
        "usage" to TileKind.USAGE, "pullRequests" to TileKind.PULL_REQUESTS, "reminders" to TileKind.REMINDERS,
        "meetings" to TileKind.TODAY,
    )

    /**
     * The old Home card setting turned into both modes' layouts, once: the cards that were on become tiles in the same
     * order at each tile's default size, in the modes that offer them. A mode left with none takes its default. Null
     * when there is nothing to migrate (no old setting, or layouts are already stored).
     */
    fun migrate(stored: Map<String, String>, legacy: String?): Map<String, String>? {
        if (legacy.isNullOrBlank() || stored.keys.any { it.startsWith("home.") }) return null
        val shown = DashboardConfig.parse(legacy).shown.mapNotNull { LEGACY[it.id] }
        return Mode.entries.fold(stored) { acc, m ->
            val kinds = shown.filter { m in it.modes }.distinct()
            val layout = if (kinds.isEmpty()) DashboardLayout.default(m) else DashboardLayout(m, kinds.map { Tile(it) })
            acc + (homeKey(m) to layout.encode())
        }
    }
}

/**
 * The small tiles at the top of Factories and Work: the user's order, the ones they hid, and whether the strip is one
 * row or two. Tiles it doesn't know yet (a new factory) come after the known ones, in the order they come. Stored as
 * `2|a,b,c|x,y` (rows, order, hidden).
 */
data class StripLayout(val order: List<String> = emptyList(), val hidden: Set<String> = emptySet(), val rows: Int = 1) {
    /** The tiles shown, in order, from those [available] now. */
    fun arrange(available: List<String>): List<String> =
        (order.filter { it in available } + available.filter { it !in order }).filter { it !in hidden }

    /** Hidden tiles that could be shown again. */
    fun hiddenOf(available: List<String>): List<String> = available.filter { it in hidden }

    fun move(id: String, to: Int, available: List<String>): StripLayout {
        val shown = arrange(available).toMutableList()
        if (!shown.remove(id)) return this
        shown.add(to.coerceIn(0, shown.size), id)
        return copy(order = shown + order.filter { it !in shown })
    }

    fun hide(id: String) = copy(hidden = hidden + id)

    fun show(id: String) = copy(hidden = hidden - id)

    fun withRows(n: Int) = copy(rows = n.coerceIn(1, 2))

    fun encode(): String = "$rows|${order.joinToString(",")}|${hidden.joinToString(",")}"

    companion object {
        fun parse(s: String): StripLayout {
            val parts = s.split('|')
            fun list(i: Int) = parts.getOrNull(i)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            return StripLayout(list(1).distinct(), list(2).toSet(), parts.getOrNull(0)?.toIntOrNull()?.coerceIn(1, 2) ?: 1)
        }
    }
}
