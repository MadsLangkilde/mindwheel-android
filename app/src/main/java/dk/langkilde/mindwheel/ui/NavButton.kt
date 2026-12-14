package dk.langkilde.mindwheel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The top bar's one navigation button. On a section's root (a drawer destination) it is the menu, which opens the
 * drawer; anywhere deeper it is a back arrow, one level up. The three bars turn into the arrow as the user goes in
 * and back into bars on the way out, in the same place and size. With no drawer to open ([openDrawer] null: it is
 * always shown beside a wide window) the button is there only while there is somewhere to go up to.
 */
@Composable
fun NavButton(up: Boolean, openDrawer: (() -> Unit)?, back: () -> Unit) {
    val progress by animateFloatAsState(if (up) 1f else 0f, tween(320, easing = FastOutSlowInEasing), label = "navArrow")
    val button = @Composable { arrow: Float ->
        IconButton(
            onClick = { if (up) back() else openDrawer?.invoke() },
            modifier = Modifier.semantics { contentDescription = if (up) "Back" else "Open navigation" },
        ) { MenuArrow(arrow, Modifier.size(24.dp)) }
    }
    if (openDrawer != null) button(progress)
    else AnimatedVisibility(up, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) { button(1f) }
}

/**
 * Three bars at [progress] 0, Material's back arrow at 1, and every shape between: the middle bar shortens into the
 * shaft, the outer ones swing in to make the head, and the whole turns half a circle. Drawn on Material's 24 dp grid.
 */
@Composable
private fun MenuArrow(progress: Float, modifier: Modifier = Modifier) {
    val color = LocalContentColor.current
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier) {
        val u = size.minDimension / 24f
        val thickness = 2f * u
        val p = progress.coerceIn(0f, 1f)
        val bar = 18f * u
        val headBar = lerp(bar, 8f * u * sqrt(2f), p)
        val shaft = lerp(bar, 16f * u, p)
        val shaftCut = lerp(0f, thickness / 2f, p)
        val angle = Math.toRadians(lerp(0f, 45f, p).toDouble())
        val dx = (headBar * cos(angle)).toFloat()
        val dy = (headBar * sin(angle)).toFloat()
        val spread = lerp(5f * u, 0f, p)
        val c = center
        val edge = c.x - shaft / 2f
        val path = Path().apply {
            moveTo(edge + shaftCut, c.y)
            lineTo(edge + shaft, c.y)
            moveTo(edge, c.y - spread)
            lineTo(edge + dx, c.y - spread - dy)
            moveTo(edge, c.y + spread)
            lineTo(edge + dx, c.y + spread + dy)
        }
        rotate((1f - p) * 180f, c) {
            scale(if (mirrored) -1f else 1f, 1f, Offset(c.x, c.y)) {
                drawPath(path, color, style = Stroke(width = thickness, cap = StrokeCap.Butt))
            }
        }
    }
}

private fun lerp(from: Float, to: Float, t: Float) = from + (to - from) * t
