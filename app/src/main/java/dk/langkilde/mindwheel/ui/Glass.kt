package dk.langkilde.mindwheel.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.R

/** Space Grotesk, the brand's heading face (SIL OFL), from its variable font: screen titles, big numbers, the mode switch. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val SpaceGrotesk: FontFamily = FontFamily(
    listOf(300, 400, 500, 600, 700).map { w ->
        Font(R.font.space_grotesk, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

/**
 * The glass of cards and tiles: a translucent fill that is a little brighter at the top, a 1 px highlight along the top
 * edge that fades down the sides, and a soft shadow outside it only. Frosted white on light, smoky graphite on dark.
 */
object Glass {
    @Composable
    fun fill(lifted: Boolean = false): Color {
        val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        return when {
            dark && lifted -> Color.White.copy(alpha = 0.10f)
            dark -> Color.White.copy(alpha = 0.055f)
            lifted -> Color.White
            else -> Color.White.copy(alpha = 0.74f)
        }
    }

    /** The fill as a soft vertical gradient: [top] at the top, a little less towards the foot. */
    fun fillBrush(dark: Boolean, lifted: Boolean, tint: Color? = null): Brush {
        val (a, b) = when {
            dark && lifted -> 0.12f to 0.07f
            dark -> 0.075f to 0.035f
            lifted -> 0.98f to 0.88f
            else -> 0.80f to 0.62f
        }
        val base = Color.White
        if (tint == null) return Brush.verticalGradient(listOf(base.copy(alpha = a), base.copy(alpha = b)))
        // Tinted glass: still see-through, washed lightly in the tile's colour.
        return if (dark) Brush.verticalGradient(listOf(tint.copy(alpha = a + 0.10f), tint.copy(alpha = b + 0.07f)))
        else Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(base, tint, 0.10f).copy(alpha = a), androidx.compose.ui.graphics.lerp(base, tint, 0.13f).copy(alpha = b)))
    }

    /** The edge: a highlight along the top that fades out, and a faint line round the rest. */
    @Composable
    fun edge(): Brush {
        val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        return edgeBrush(dark)
    }

    fun edgeBrush(dark: Boolean): Brush {
        val top = if (dark) Color.White.copy(alpha = 0.15f) else Color.White
        val rest = if (dark) Color.White.copy(alpha = 0.045f) else Color.Black.copy(alpha = 0.055f)
        return Brush.verticalGradient(0f to top, 0.35f to rest, 1f to rest)
    }

    /** A solid card in [color]: deep on dark, soft on light; text on it keeps its normal colours. */
    fun solid(color: Color, dark: Boolean): Color =
        if (dark) androidx.compose.ui.graphics.lerp(Brand.Ink, color, 0.26f) else androidx.compose.ui.graphics.lerp(Color.White, color, 0.20f)
}

/** How a card is filled: frosted glass, glass washed with a colour, or a solid colour. */
enum class GlassLook { GLASS, TINTED, SOLID }

/**
 * A frosted card: a translucent fill, a 1 px highlight along its top edge, a soft shadow outside it, no heavy borders.
 * [glow] adds a faint accent glow around it (a tile being dragged). [look] and [tint]: washed with a colour, or solid.
 */
fun Modifier.glass(shape: Shape, lifted: Boolean = false, glow: Boolean = false, look: GlassLook = GlassLook.GLASS, tint: Color? = null): Modifier = composed {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = MaterialTheme.colorScheme.primary
    val glowAlpha by animateFloatAsState(if (glow) 0.22f else 0f, label = "glow")
    val fill = remember(dark, lifted, look, tint) {
        when (look) {
            GlassLook.GLASS -> Glass.fillBrush(dark, lifted)
            GlassLook.TINTED -> Glass.fillBrush(dark, lifted, tint ?: accent)
            GlassLook.SOLID -> androidx.compose.ui.graphics.SolidColor(Glass.solid(tint ?: accent, dark))
        }
    }
    val edge = remember(dark) { Glass.edgeBrush(dark) }
    val shadow = if (dark) 0.08f else 0.026f
    this
        .drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            val corner = (outline as? androidx.compose.ui.graphics.Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
            // A soft shadow, just outside and a little below; never under the glass itself.
            val inside = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }
            clipPath(inside, androidx.compose.ui.graphics.ClipOp.Difference) {
                for (i in 1..8) {
                    val grow = i * 1.4.dp.toPx()
                    drawRoundRect(
                        Color.Black.copy(alpha = shadow * 0.42f * (1f - i / 9f)),
                        topLeft = Offset(-grow * 0.5f, -grow * 0.25f + 1.dp.toPx()),
                        size = androidx.compose.ui.geometry.Size(size.width + grow, size.height + grow),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner + grow),
                    )
                }
            }
            if (glowAlpha > 0f) {
                val step = 3.dp.toPx()
                for (i in 1..7) {
                    val grow = i * step
                    drawRoundRect(
                        accent.copy(alpha = glowAlpha / 7f * (1f - i / 8f)),
                        topLeft = Offset(-grow, -grow),
                        size = androidx.compose.ui.geometry.Size(size.width + 2 * grow, size.height + 2 * grow),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner + grow),
                    )
                }
            }
        }
        .clip(shape)
        .background(fill, shape)
        .border(1.dp, edge, shape)
}

/** The screen's ground: deep ink (or soft off-white) with a faint glow of the mode's accent at the top. */
fun Modifier.backdrop(tint: Color? = null): Modifier = composed {
    val bg = MaterialTheme.colorScheme.background
    val accent = tint ?: MaterialTheme.colorScheme.primary
    val alpha = if (bg.luminance() < 0.5f) 0.10f else 0.07f
    val view = androidx.compose.ui.platform.LocalView.current
    var at by remember { mutableStateOf(Offset.Zero) }
    this.onGloballyPositioned { at = it.positionInRoot() }.background(bg).drawBehind {
        val w = view.width.toFloat().takeIf { it > 0f } ?: size.width
        drawRect(
            Brush.radialGradient(
                listOf(accent.copy(alpha = alpha), accent.copy(alpha = alpha * 0.35f), Color.Transparent),
                center = Offset(w * 0.5f - at.x, -w * 0.15f - at.y),
                radius = w * 1.05f,
            ),
        )
        // A second, fainter light low on the other side, so glass over it has something to catch.
        val h = view.height.toFloat().takeIf { it > 0f } ?: size.height
        drawRect(
            Brush.radialGradient(
                listOf(accent.copy(alpha = alpha * 0.55f), Color.Transparent),
                center = Offset(w * 0.05f - at.x, h * 0.78f - at.y),
                radius = w * 0.9f,
            ),
        )
    }
}

/** A small status dot with a soft halo of its own colour. */
@Composable
fun GlowDot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(
        modifier.size(size * 2.2f).drawBehind {
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent)), radius = this.size.minDimension / 2)
            drawCircle(color, radius = size.toPx() / 2)
        },
    )
}

/**
 * A status dot that breathes: its halo swells and fades about every [breathMs] (1.6 s), gently, for something that
 * runs right now. With the phone's animations off it is a plain [GlowDot].
 */
@Composable
fun PulsingDot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp, breathMs: Int = 1_600) {
    if (!rememberLive()) return GlowDot(color, modifier, size)
    val t = rememberInfiniteTransition(label = "breath")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(breathMs, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Box(
        modifier.size(size * 2.2f).drawBehind {
            val r = this.size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.25f + 0.35f * p), Color.Transparent)), radius = r * (0.7f + 0.3f * p))
            drawCircle(color.copy(alpha = 0.8f + 0.2f * p), radius = size.toPx() / 2 * (0.9f + 0.12f * p))
        },
    )
}

/**
 * Fades what scrolls under the top or bottom edge out over [length] instead of cutting it off. Each fade shows only
 * once something is actually under that edge, so a list at rest at the top has a crisp first row.
 */
fun Modifier.fadingEdges(state: ScrollableState, length: Dp = 32.dp, top: Boolean = true, bottom: Boolean = true): Modifier = composed {
    val topAlpha by animateFloatAsState(if (top && state.canScrollBackward) 1f else 0f, tween(180), label = "fadeTop")
    val bottomAlpha by animateFloatAsState(if (bottom && state.canScrollForward) 1f else 0f, tween(180), label = "fadeBottom")
    val px = with(LocalDensity.current) { length.toPx() }
    this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (topAlpha > 0f) {
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - topAlpha), Color.Black), startY = 0f, endY = px),
                    size = androidx.compose.ui.geometry.Size(size.width, px),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (bottomAlpha > 0f) {
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - bottomAlpha)), startY = size.height - px, endY = size.height),
                    topLeft = Offset(0f, size.height - px),
                    size = androidx.compose.ui.geometry.Size(size.width, px),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}

/** A thin line under the top bar while something already on screen refreshes quietly. It always takes its 2 dp, so nothing moves. */
@Composable
fun RefreshHairline(on: Boolean, modifier: Modifier = Modifier) {
    val alpha by animateFloatAsState(if (on) 1f else 0f, tween(250), label = "hairline")
    val accent = MaterialTheme.colorScheme.primary
    Box(modifier.fillMaxWidth().height(2.dp)) {
        if (alpha > 0f) {
            val t = rememberInfiniteTransition(label = "hairlineMove")
            val x by t.animateFloat(-0.4f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Restart), label = "x")
            Box(
                Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.drawBehind {
                    val w = size.width * 0.4f
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, accent, Color.Transparent), startX = x * size.width, endX = x * size.width + w))
                },
            )
        }
    }
}

/** A skeleton block that breathes while what goes there loads. */
@Composable
fun ShimmerBox(modifier: Modifier, shape: Shape = CircleShape) {
    val tone = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    if (!rememberLive()) return Box(modifier.graphicsLayer { alpha = 0.55f }.background(tone, shape))
    val t = rememberInfiniteTransition(label = "shimmer")
    val a = t.animateFloat(0.35f, 0.75f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Box(modifier.graphicsLayer { alpha = a.value }.background(tone, shape))
}

/** Content laid on the [backdrop]. */
@Composable
fun Backdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().backdrop(), content = content)
}

/** The user asked Android for less motion (animations off): springs and glides snap instead. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** One line that steps its size down to fit its width rather than being cut off; only past half its size does it end in "…". */
@Composable
fun FitText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color = androidx.compose.ui.graphics.Color.Unspecified,
    modifier: Modifier = Modifier,
) {
    val c = if (color == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else color
    androidx.compose.foundation.text.BasicText(
        text, modifier, style = style.merge(androidx.compose.ui.text.TextStyle(color = c)), maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = style.fontSize * 0.5f, maxFontSize = style.fontSize),
    )
}
