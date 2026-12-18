package dk.langkilde.mindwheel.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text in the brand palette reads at 4.5:1 or better (WCAG AA) in light and dark. */
class ThemeContrastTest {
    private fun check(name: String, bg: Color, fg: Color, min: Double = 4.5) {
        val r = Contrast.ratio(bg.toArgb(), fg.toArgb())
        assertTrue("$name: %.2f < $min".format(r), r >= min)
    }

    @Test
    fun schemePairsRead() {
        listOf("light" to Brand.Light, "dark" to Brand.Dark).forEach { (n, cs) ->
            check("$n primary", cs.primary, cs.onPrimary)
            check("$n primary text on background", cs.background, cs.primary)
            check("$n primaryContainer", cs.primaryContainer, cs.onPrimaryContainer)
            check("$n secondaryContainer", cs.secondaryContainer, cs.onSecondaryContainer)
            check("$n tertiaryContainer", cs.tertiaryContainer, cs.onTertiaryContainer)
            check("$n errorContainer", cs.errorContainer, cs.onErrorContainer)
            check("$n surface", cs.surface, cs.onSurface)
            check("$n variant text on surface", cs.surface, cs.onSurfaceVariant)
            check("$n variant text on highest container", cs.surfaceContainerHighest, cs.onSurfaceVariant)
            check("$n inverse", cs.inverseSurface, cs.inverseOnSurface)
        }
    }

    @Test
    fun statusChipsAndTheAskCardRead() {
        listOf("light" to LightExtras, "dark" to DarkExtras).forEach { (n, x) ->
            listOf(x.needsYou, x.running, x.done, x.failed, x.idle, x.waiting).forEachIndexed { i, s -> check("$n status $i", s.container, s.content) }
            check("$n waiting icon", x.waiting.container, x.waiting.dot, min = 3.0)
        }
        (AskCardLight + AskCardDark).forEach { stop ->
            check("Ask card stop", stop, Color.White, 7.0)
        }
    }

    @Test
    fun buildsVioletReadsOnBothBackgrounds() {
        listOf(Triple("light", ModeAccent.BuildLight, Brand.Light), Triple("dark", ModeAccent.BuildDark, Brand.Dark)).forEach { (n, a, cs) ->
            check("$n violet button", a.primary, a.onPrimary)
            check("$n violet text on background", cs.background, a.primary)
            check("$n violet container", a.container, a.onContainer)
        }
        assertTrue(ModeAccent.BuildDark.primary == Color(0xFFA78BFA) && ModeAccent.BuildLight.primary == Color(0xFF6D28D9))
    }

    @Test
    fun noAmberOrOrangeIsLeft() {
        fun warm(c: Color): Boolean {
            val r = c.red; val g = c.green; val b = c.blue
            return r > 0.6f && g in 0.3f..0.85f && b < 0.35f && r - b > 0.4f
        }
        val all = listOf(LightExtras, DarkExtras).flatMap { x -> listOf(x.needsYou, x.running, x.done, x.failed, x.idle, x.waiting) }
            .flatMap { listOf(it.container, it.content, it.dot) } +
            listOf(ModeAccent.BuildLight, ModeAccent.BuildDark).flatMap { listOf(it.primary, it.container, it.onContainer) }
        all.forEach { assertTrue("warm colour $it", !warm(it)) }
    }
}
