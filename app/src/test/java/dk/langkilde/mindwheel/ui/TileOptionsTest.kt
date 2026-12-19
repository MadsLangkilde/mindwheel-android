package dk.langkilde.mindwheel.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TileOptionsTest {
    @Test fun onlyVisualsThatFitTheDataAreOffered() {
        assertEquals(listOf(TileVisual.NUMBER, TileVisual.RING, TileVisual.GAUGE, TileVisual.PROGRESS), TileVisuals.allowed(TileKind.USAGE))
        val factories = TileVisuals.allowed(TileKind.FACTORIES)
        listOf(TileVisual.SEGMENTED, TileVisual.STACKED, TileVisual.RING, TileVisual.HBARS, TileVisual.LIST).forEach { assertTrue("$it", it in factories) }
        assertFalse(TileVisual.GAUGE in factories)
        val builds = TileVisuals.allowed(TileKind.LATEST_BUILD)
        listOf(TileVisual.WAFFLE, TileVisual.STACKED, TileVisual.RING, TileVisual.LIST, TileVisual.BARS).forEach { assertTrue("$it", it in builds) }
        assertTrue(TileVisuals.allowed(TileKind.ASK).isEmpty())
        assertEquals(listOf(TileVisual.LIST), TileVisuals.allowed(TileKind.CONNECTION))
        TileKind.entries.forEach { k ->
            val allowed = TileVisuals.allowed(k)
            allowed.forEach { v -> assertTrue("$k $v", v.fits(TileVisuals.shapes(k))) }
            TileVisuals.default(k)?.let { assertTrue("$k default $it", it in allowed) }
        }
    }

    @Test fun defaultsAreVariedAcrossHome() {
        listOf(Mode.PLAN, Mode.BUILD).forEach { m ->
            val shown = DashboardLayout.default(m).tiles.mapNotNull { t -> TileOptions.of(t).visualFor(t.kind) }.filter { it != TileVisual.LIST }.toSet()
            assertTrue("$m: $shown", shown.size >= 3)
        }
    }

    @Test fun aVisualThatNoLongerFitsFallsBackToTheDefault() {
        assertEquals(TileVisual.GAUGE, TileOptions(visual = TileVisual.HEATMAP).visualFor(TileKind.USAGE))
        assertEquals(TileVisual.PROGRESS, TileOptions(visual = TileVisual.PROGRESS).visualFor(TileKind.USAGE))
    }

    @Test fun optionsRoundTripWithTheLayout() {
        val o = TileOptions(
            visual = TileVisual.STACKED, color = TileColor.ROSE, palette = TilePalette.MULTI, rows = 5, legend = false, values = false,
            subtitle = false, days = 30, metrics = listOf(StatMetric.PRS_MERGED), factory = "a,b:c", target = "app", density = TileDensity.COMPACT,
            style = TileStyle.TINTED,
        )
        val l = DashboardLayout.default(Mode.BUILD).withOptions(TileKind.FACTORIES, o.toOptions())
        val back = DashboardLayout.parse(Mode.BUILD, l.encode())!!
        assertEquals(o, TileOptions.of(back.tiles.first { it.kind == TileKind.FACTORIES }))
        assertEquals(TileVisual.STACKED, TileOptions.of(back.tiles.first { it.kind == TileKind.FACTORIES }).visualFor(TileKind.FACTORIES))
        assertEquals(emptyMap<String, String>(), TileOptions().toOptions())
        val saved = LayoutStore.saveHome(emptyMap(), "mac", back)
        assertEquals(o, TileOptions.of(LayoutStore.home(saved, Mode.BUILD, "mac").tiles.first { it.kind == TileKind.FACTORIES }))
    }

    @Test fun olderOptionsCarryOver() {
        val old = DashboardLayout.default(Mode.PLAN)
            .withOptions(TileKind.STATISTICS, StatOptions(StatChart.HEATMAP, listOf(StatMetric.MESSAGES, StatMetric.QUESTIONS), 30).toOptions())
        val o = TileOptions.of(DashboardLayout.parse(Mode.PLAN, old.encode())!!.tiles.first { it.kind == TileKind.STATISTICS })
        assertEquals(TileVisual.HEATMAP, o.visual)
        assertEquals(listOf(StatMetric.MESSAGES, StatMetric.QUESTIONS), o.metrics)
        assertEquals(30, o.days)
        val odd = DashboardLayout.parse(Mode.BUILD, "factories:wide:factory=x,latestBuild:small:target=app,statistics:large:chart=pie;days=12;metric=nope;rows=40;color=orange")!!
        assertEquals("x", TileOptions.of(odd.tiles[0]).factory)
        assertEquals("app", TileOptions.of(odd.tiles[1]).target)
        val s = TileOptions.of(odd.tiles[2])
        assertNull(s.visual)
        assertEquals(14, s.days)
        assertEquals(8, s.rows)
        assertEquals(TileColor.AUTO, s.color)
        assertEquals(TileVisuals.defaultMetrics(TileKind.STATISTICS), s.metricsFor(TileKind.STATISTICS))
        assertEquals(listOf(StatMetric.BUILDS_OK, StatMetric.BUILDS_FAILED), TileOptions.of(DashboardLayout.default(Mode.BUILD).tiles.first { it.kind == TileKind.STATISTICS }).metrics)
    }

    @Test fun coloursAreCuratedAndReadOnGlass() {
        assertEquals(TileColor.AUTO, TileColor.entries.first())
        assertEquals(10, TileColor.curated.size)
        assertTrue(TileColor.entries.none { it.id in setOf("orange", "amber", "yellow") })
        TileColor.curated.forEach { c ->
            val hue = hue(Color(c.light))
            assertFalse("${c.id} is orange or amber ($hue)", hue in 20f..60f)
            // Light tones as text on frosted white, dark ones on smoky graphite: WCAG AA.
            listOf(Color(0xFFF6F7F8), Color.White).forEach { bg -> check("${c.id} light", bg, Color(c.light), 4.5) }
            listOf(Color(0xFF0B0F12), Color(0xFF1B2024)).forEach { bg -> check("${c.id} dark", bg, Color(c.dark), 4.5) }
            check("${c.id} on primary light", Color(c.light), Color.White, 4.5)
            check("${c.id} on primary dark", Color(c.dark), Color(0xFF0B0F12), 4.5)
        }
        // Text keeps AA on a solid tile in every colour.
        TileColor.curated.forEach { c ->
            check("${c.id} solid light", Glass.solid(Color(c.light), false), Brand.Light.onSurfaceVariant, 4.5)
            check("${c.id} solid dark", Glass.solid(Color(c.dark), true), Brand.Dark.onSurfaceVariant, 4.5)
        }
        assertEquals(TileColor.ROSE, TilePalettes.multi(TileColor.ROSE, 4).first())
        assertEquals(4, TilePalettes.multi(TileColor.TEAL, 4).distinct().size)
    }

    @Test fun waffleCellsKeepEveryPart() {
        assertEquals(listOf(0, 0, 1, -1), Waffle.cells(listOf(2, 1), 4))
        assertEquals(List(5) { -1 }, Waffle.cells(emptyList(), 5))
        val big = Waffle.cells(listOf(500, 1, 30), 20)
        assertEquals(20, big.size)
        assertTrue(1 in big && 2 in big)
        assertEquals(listOf(0, 1, 2), big.distinct())
        assertEquals(26, Waffle.per(520, 20))
    }

    private fun check(name: String, bg: Color, fg: Color, min: Double) {
        val r = Contrast.ratio(bg.toArgb(), fg.toArgb())
        assertTrue("$name: %.2f < $min".format(r), r >= min)
    }

    private fun hue(c: Color): Float {
        val hsv = FloatArray(3)
        val max = maxOf(c.red, c.green, c.blue)
        val min = minOf(c.red, c.green, c.blue)
        val d = max - min
        if (d == 0f) return -1f
        val h = when (max) {
            c.red -> 60f * (((c.green - c.blue) / d) % 6f)
            c.green -> 60f * ((c.blue - c.red) / d + 2f)
            else -> 60f * ((c.red - c.green) / d + 4f)
        }
        hsv[0] = if (h < 0) h + 360f else h
        return hsv[0]
    }
}
