package dk.langkilde.mindwheel.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardLayoutTest {
    private fun t(kind: TileKind, size: TileSize = kind.defaultSize) = Tile(kind, size)
    private fun cells(tiles: List<Tile>, columns: Int = 2) = Grid.pack(tiles, columns).map { Triple(it.tile.kind.id, it.row, it.col) }

    @Test fun packingIsFirstFitInOrderAndFillsHoles() {
        val tiles = listOf(t(TileKind.FACTS, TileSize.SMALL), t(TileKind.TODAY, TileSize.WIDE), t(TileKind.FOLLOWUPS, TileSize.SMALL))
        assertEquals(listOf(Triple("facts", 0, 0), Triple("today", 1, 0), Triple("followups", 0, 1)), cells(tiles))
        val large = listOf(t(TileKind.NEEDS_YOU, TileSize.LARGE), t(TileKind.FACTS), t(TileKind.FOLLOWUPS), t(TileKind.REMINDERS))
        assertEquals(listOf(Triple("needsYou", 0, 0), Triple("facts", 2, 0), Triple("followups", 2, 1), Triple("reminders", 3, 0)), cells(large))
        assertEquals(4, Grid.rowCount(Grid.pack(large, 2)))
    }

    @Test fun fourColumnsPutTilesBesideALargeOne() {
        val tiles = listOf(t(TileKind.NEEDS_YOU, TileSize.LARGE), t(TileKind.TODAY, TileSize.WIDE), t(TileKind.FACTS), t(TileKind.FOLLOWUPS))
        assertEquals(listOf(Triple("needsYou", 0, 0), Triple("today", 0, 2), Triple("facts", 1, 2), Triple("followups", 1, 3)), cells(tiles, 4))
        assertEquals(2, Grid.columns(WidthClass.COMPACT))
        assertEquals(4, Grid.columns(WidthClass.MEDIUM))
    }

    @Test fun nothingOverlaps() {
        val kinds = TileKind.forMode(Mode.PLAN)
        val tiles = kinds.mapIndexed { i, k -> Tile(k, k.sizes[i % k.sizes.size]) }
        listOf(2, 4).forEach { cols ->
            val taken = mutableSetOf<Pair<Int, Int>>()
            Grid.pack(tiles, cols).forEach { p ->
                for (r in p.row until p.row + p.rows) for (c in p.col until p.col + p.cols) assertTrue(taken.add(r to c))
                assertTrue(p.col + p.cols <= cols)
            }
        }
    }

    @Test fun theDefaultsAreTheSpecsOrder() {
        assertEquals(listOf("needsYou:large", "today:wide", "facts:small", "followups:small", "recentPlan:wide", "statistics:wide:visual=area"),
            DashboardLayout.default(Mode.PLAN).encode().split(","))
        assertEquals(listOf("needsYou:large", "working:wide", "factories:wide", "pullRequests:small", "latestBuild:small",
            "statistics:wide:metric=buildsOk%2BbuildsFailed;visual=bars"),
            DashboardLayout.default(Mode.BUILD).encode().split(","))
    }

    @Test fun moveResizeHideAddAndReset() {
        var l = DashboardLayout.default(Mode.PLAN)
        l = l.move(TileKind.RECENT_PLAN, 0)
        assertEquals(TileKind.RECENT_PLAN, l.kinds.first())
        l = l.resize(TileKind.FACTS, TileSize.WIDE)
        assertEquals(TileSize.WIDE, l.tiles.first { it.kind == TileKind.FACTS }.size)
        l = l.cycleSize(TileKind.FACTS)
        assertEquals(TileSize.LARGE, l.tiles.first { it.kind == TileKind.FACTS }.size)
        l = l.cycleSize(TileKind.FACTS)
        assertEquals(TileSize.SMALL, l.tiles.first { it.kind == TileKind.FACTS }.size)
        l = l.hide(TileKind.TODAY)
        assertFalse(TileKind.TODAY in l)
        assertTrue(TileKind.TODAY in l.missing())
        l = l.add(TileKind.TODAY, TileSize.LARGE, at = 1)
        assertEquals(Tile(TileKind.TODAY, TileSize.LARGE), l.tiles[1])
        assertEquals(l, l.add(TileKind.TODAY))
        assertEquals(l, l.add(TileKind.WORKING))
        assertEquals(TileSize.SMALL, l.add(TileKind.GOALS, TileSize.SMALL).tiles.last().size)
        assertFalse(l.isDefault)
        assertEquals(l, DashboardLayout.parse(Mode.PLAN, l.encode()))
        assertEquals(DashboardLayout.default(Mode.PLAN), LayoutStore.home(LayoutStore.resetHome(LayoutStore.saveHome(emptyMap(), "mac", l), "mac", Mode.PLAN), Mode.PLAN, "mac"))
    }

    @Test fun tileOptionsAreKeptWithTheLayout() {
        val l = DashboardLayout.default(Mode.PLAN)
            .withOptions(TileKind.STATISTICS, StatOptions(StatChart.HEATMAP, listOf(StatMetric.MESSAGES, StatMetric.QUESTIONS), 30).toOptions())
        val back = DashboardLayout.parse(Mode.PLAN, l.encode())!!
        assertEquals(l, back)
        val o = StatOptions.of(back.tiles.first { it.kind == TileKind.STATISTICS })
        assertEquals(StatChart.HEATMAP, o.chart)
        assertEquals(listOf(StatMetric.MESSAGES, StatMetric.QUESTIONS), o.metrics)
        assertEquals(30, o.days)
        val odd = DashboardLayout.parse(Mode.BUILD, "factories:wide:factory=a%2Cb%3Ac,statistics:large:chart=pie;days=12;metric=nope")!!
        assertEquals("a,b:c", odd.tiles[0].option("factory"))
        assertEquals(StatOptions(), StatOptions.of(odd.tiles[1]))
        assertEquals(odd, DashboardLayout.parse(Mode.BUILD, odd.encode()))
    }

    @Test fun aNewTileReachesStoredHomesOnce() {
        val stored = mapOf(LayoutStore.homeKey(Mode.PLAN) to "facts:small", LayoutStore.homeKey(Mode.BUILD, "mac") to "working:wide,statistics:large", "strip.work" to "1||")
        val once = LayoutStore.addOnce(stored, TileKind.STATISTICS)!!
        assertEquals("facts:small,statistics:wide", once[LayoutStore.homeKey(Mode.PLAN)])
        assertEquals("working:wide,statistics:large", once[LayoutStore.homeKey(Mode.BUILD, "mac")])
        assertEquals("1||", once["strip.work"])
        assertNull(LayoutStore.addOnce(once, TileKind.STATISTICS))
    }

    @Test fun parsingDropsUnknownOtherModeAndRepeatedTilesAndBadSizes() {
        val l = DashboardLayout.parse(Mode.PLAN, "facts:huge,gone:small,working:wide,facts:large,today:large")!!
        assertEquals(listOf(Tile(TileKind.FACTS, TileSize.SMALL), Tile(TileKind.TODAY, TileSize.LARGE)), l.tiles)
        assertNull(DashboardLayout.parse(Mode.PLAN, null))
        assertEquals(emptyList<Tile>(), DashboardLayout.parse(Mode.PLAN, "")!!.tiles)
    }

    @Test fun layoutsArePerModeAndMacWithTheModesLastAsFallback() {
        val plan = DashboardLayout.default(Mode.PLAN).hide(TileKind.FACTS)
        val stored = LayoutStore.saveHome(emptyMap(), "mac-a", plan)
        assertEquals(plan, LayoutStore.home(stored, Mode.PLAN, "mac-a"))
        assertEquals(plan, LayoutStore.home(stored, Mode.PLAN, "mac-b"))
        assertEquals(DashboardLayout.default(Mode.BUILD), LayoutStore.home(stored, Mode.BUILD, "mac-a"))
        val other = DashboardLayout.default(Mode.PLAN).hide(TileKind.TODAY)
        val both = LayoutStore.saveHome(stored, "mac-b", other)
        assertEquals(plan, LayoutStore.home(both, Mode.PLAN, "mac-a"))
        assertEquals(other, LayoutStore.home(both, Mode.PLAN, "mac-b"))
        assertEquals(other, LayoutStore.home(both, Mode.PLAN, "mac-c"))
    }

    @Test fun theOldHomeCardsBecomeTilesOnce() {
        val m = LayoutStore.migrate(emptyMap(), "today,needsYou,-ask,builds,-working,-recent,-factories")!!
        assertEquals("today:wide,needsYou:large", m[LayoutStore.homeKey(Mode.PLAN)])
        assertEquals("needsYou:large,latestBuild:small", m[LayoutStore.homeKey(Mode.BUILD)])
        assertNull(LayoutStore.migrate(m, "today"))
        assertNull(LayoutStore.migrate(emptyMap(), ""))
        val planOnly = LayoutStore.migrate(emptyMap(), "reminders,-ask,-needsYou,-working,-recent,-factories")!!
        assertEquals("reminders:small", planOnly[LayoutStore.homeKey(Mode.PLAN)])
        assertEquals(DashboardLayout.default(Mode.BUILD).encode(), planOnly[LayoutStore.homeKey(Mode.BUILD)])
        val defaultsOn = LayoutStore.migrate(emptyMap(), "meetings")!!
        assertEquals("today:wide,ask:wide,needsYou:large,recentPlan:wide", defaultsOn[LayoutStore.homeKey(Mode.PLAN)])
    }

    @Test fun stripsKeepTheUsersOrderHideAndRows() {
        val available = listOf("a", "b", "c")
        var s = StripLayout()
        assertEquals(available, s.arrange(available))
        s = s.move("c", 0, available).hide("b").withRows(2)
        assertEquals(listOf("c", "a"), s.arrange(available))
        assertEquals(listOf("c", "a", "d"), s.arrange(available + "d"))
        assertEquals(listOf("b"), s.hiddenOf(available))
        assertEquals(s, StripLayout.parse(s.encode()))
        assertEquals(2, s.rows)
        assertEquals(1, StripLayout().withRows(5).withRows(0).rows)
        assertEquals(listOf("c", "a", "b"), s.show("b").arrange(available))
        val stored = LayoutStore.saveStrip(emptyMap(), "factories", "mac", s)
        assertEquals(s, LayoutStore.strip(stored, "factories", "other"))
    }

    @Test fun everyTileHasAStableIdAndSupportsItsDefaultSize() {
        assertEquals(
            listOf("needsYou", "ask", "usage", "connection", "recentPlan", "facts", "today", "followups", "reminders", "goals",
                "meetingNotes", "working", "factories", "pullRequests", "myWork", "latestBuild", "backlog", "outside", "statistics"),
            TileKind.entries.map { it.id },
        )
        TileKind.entries.forEach { assertTrue(it.fits(it.defaultSize)) }
        assertEquals(TileSize.LARGE, TileKind.NEEDS_YOU.nextSize(TileSize.WIDE))
        assertEquals(TileSize.SMALL, TileKind.NEEDS_YOU.nextSize(TileSize.LARGE))
        assertEquals(TileSize.WIDE, TileKind.NEEDS_YOU.nextSize(TileSize.SMALL))
    }

    @Test fun everyTileOffersAllThreeSizesAndCyclesThroughThem() {
        TileKind.entries.forEach { k ->
            assertEquals(listOf(TileSize.SMALL, TileSize.WIDE, TileSize.LARGE), k.sizes)
            var s = k.defaultSize
            val seen = mutableSetOf<TileSize>()
            repeat(3) { seen += s; s = k.nextSize(s) }
            assertEquals(TileSize.entries.toSet(), seen)
            assertEquals(k.defaultSize, s)
        }
    }

    @Test fun tileSizesHaveFixedShapes() {
        val gap = 12
        val rects = TileMetrics.layout(listOf(TileSize.SMALL, TileSize.WIDE, TileSize.LARGE), columns = 2, width = 332, gap = gap)
        val cell = TileMetrics.cell(332, 2, gap)
        assertEquals(160, cell)
        val (small, wide, large) = rects
        assertEquals(TileRect(0, 0, 160, 160), small)
        assertEquals(TileRect(0, 172, 332, 160), wide)
        assertEquals(TileRect(0, 344, 332, 332), large)
        assertEquals(wide.width, 2 * wide.height + gap)
        assertEquals(large.width, large.height)
        assertEquals(676, TileMetrics.totalHeight(rects))
        assertEquals(listOf(0, 2, 6), TileSize.entries.map(TileMetrics::lines))
    }

    @Test fun packingWithRealHeightsLeavesNoHolesAndOnlyLargeTextGrowsRows() {
        val sizes = listOf(TileSize.LARGE, TileSize.SMALL, TileSize.WIDE, TileSize.SMALL, TileSize.SMALL)
        val rects = TileMetrics.layout(sizes, columns = 2, width = 332, gap = 12)
        assertEquals(listOf(0, 344, 516, 344, 688), rects.map { it.y })
        assertEquals(listOf(0, 0, 0, 172, 0), rects.map { it.x })
        rects.forEachIndexed { i, a -> rects.forEachIndexed { j, b ->
            if (i < j) assertFalse("$i overlaps $j", a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom)
        } }
        val four = TileMetrics.layout(sizes, columns = 4, width = 700, gap = 12)
        assertEquals(listOf(0, 0, 178, 0, 356), four.map { it.y })
        assertEquals(TileMetrics.layout(sizes, 2, 332, 12, fontScale = 0.85f), rects)
        val big = TileMetrics.layout(sizes, 2, 332, 12, fontScale = 1.5f)
        assertEquals(240, big[1].height)
        assertEquals(160, big[1].width)
    }
}
