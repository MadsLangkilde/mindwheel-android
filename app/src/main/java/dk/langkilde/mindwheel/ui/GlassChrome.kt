package dk.langkilde.mindwheel.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import kotlinx.coroutines.launch

/**
 * The glass around the screens: the top bar and the floating tab bar lie over the content and blur what scrolls under
 * them ([haze]). [top] and [bottom] are how much of each screen they cover, for lists that scroll under them; zero on a
 * wide window, where the bars sit beside the content. [topScrolled]: the screen on view has something under the top bar
 * now, so the bar shows its tint and hairline.
 */
@Stable
class Chrome {
    var top by mutableStateOf(0.dp)
    var bottom by mutableStateOf(0.dp)
    var topScrolled by mutableStateOf(false)
    val haze = HazeState()
}

val LocalChrome = staticCompositionLocalOf<Chrome?> { null }

/** What a screen's own scrolling content takes care of: the room under the top bar, the tab bar, or both. */
@Stable
class BarClaim {
    var top by mutableStateOf(false)
    var bottom by mutableStateOf(false)
}

val LocalBarClaim = compositionLocalOf<BarClaim?> { null }

/** False inside a screen with something fixed under its list (a composer): the list then leaves the tab bar alone. */
val LocalClaimBottom = compositionLocalOf { true }

/**
 * Keeps a screen clear of the bars: its content starts under the top bar and ends above the tab bar, unless its list
 * scrolls under them itself ([claimBars]).
 */
fun Modifier.clearOfBars(claim: BarClaim, chrome: Chrome?): Modifier = layout { m, c ->
    val t = if (chrome == null || claim.top) 0 else chrome.top.roundToPx()
    val b = if (chrome == null || claim.bottom) 0 else chrome.bottom.roundToPx()
    val p = m.measure(c.offset(vertical = -(t + b)))
    layout(p.width, (p.height + t + b).coerceIn(c.minHeight, c.maxHeight.takeIf { it != Constraints.Infinity } ?: Int.MAX_VALUE)) { p.place(0, t) }
}

/**
 * The room the bars take, for a screen's list to pad its content by so it scrolls under them; the screen then isn't
 * kept clear of them as a whole. [top] false: something sits above the list, so only the tab bar is claimed.
 */
@Composable
fun claimBars(top: Boolean = true, bottom: Boolean = true): PaddingValues {
    val claim = LocalBarClaim.current ?: return PaddingValues()
    val chrome = LocalChrome.current ?: return PaddingValues()
    @Suppress("NAME_SHADOWING") val bottom = bottom && LocalClaimBottom.current
    SideEffect {
        if (top) claim.top = true
        if (bottom) claim.bottom = true
    }
    return PaddingValues(top = if (top) chrome.top else 0.dp, bottom = if (bottom) chrome.bottom else 0.dp)
}

/** A scrolling column's own room for the bars, inside the scroll, so its content scrolls under them. */
fun Modifier.underBars(top: Boolean = true, bottom: Boolean = true): Modifier = composed {
    val p = claimBars(top = top, bottom = bottom)
    this.padding(p)
}

/** Tells the top bar whether something is scrolled under it, while this screen is the one on view. */
@Composable
fun ReportScrolledUnder(scrolled: () -> Boolean) {
    val chrome = LocalChrome.current ?: return
    val active = LocalPageActive.current
    LaunchedEffect(chrome, active) {
        snapshotFlow { active.value to scrolled() }.collect { (on, s) -> if (on) chrome.topScrolled = s }
    }
    DisposableEffect(chrome) { onDispose { chrome.topScrolled = false } }
}

@Composable
fun ReportScrolledUnder(list: LazyListState) = ReportScrolledUnder { list.canScrollBackward }

@Composable
fun ReportScrolledUnder(scroll: ScrollState) = ReportScrolledUnder { scroll.value > 0 }

/** How the glass is tinted: frosted white on light, smoky graphite on dark. */
object GlassTint {
    fun bar(dark: Boolean): Color = if (dark) Color(0xFF151B20).copy(alpha = 0.58f) else Color(0xFFF8FAFB).copy(alpha = 0.58f)

    /** Below Android 12 there is no blur: a denser tint so text stays readable. */
    fun fallback(dark: Boolean): Color = if (dark) Color(0xFF151B20).copy(alpha = 0.94f) else Color(0xFFF8FAFB).copy(alpha = 0.95f)

    fun highlight(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.95f)

    fun hairline(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.07f)
}

/** Whether the phone blurs what lies under glass (Android 12 and later). */
val blursBackdrop: Boolean get() = Build.VERSION.SDK_INT >= 31

/**
 * Real glass: what lies under it in [haze], blurred, with a light tint. [tintAlpha] fades the tint (0 to 1) while
 * nothing is under the glass. Below Android 12 a denser translucent tint and no blur.
 */
fun Modifier.glassBlur(haze: HazeState, dark: Boolean, tintAlpha: () -> Float = { 1f }, radius: Dp = 22.dp): Modifier = composed {
    val style = remember(dark, radius) {
        HazeBlurStyle {
            val tint = GlassTint.bar(dark)
            blurRadius(radius)
            noiseFactor(if (dark) 0.06f else 0.04f)
            colorEffects(listOf(HazeColorEffect.tint(tint.copy(alpha = tint.alpha * tintAlpha().coerceIn(0f, 1f)))))
            fallbackColorEffect(HazeColorEffect.tint(GlassTint.fallback(dark).let { it.copy(alpha = it.alpha * tintAlpha().coerceIn(0.35f, 1f)) }))
        }
    }
    // The blur is strong, so blurring a smaller copy looks the same and costs far less while scrolling.
    this.hazeBlur(HazeInput.Sources(haze), style, performanceMode = dev.chrisbanes.haze.HazePerformanceMode.Performance)
}

/**
 * The top of the screen as glass, under the status bar too: it blurs what scrolls under it, with a hairline along its
 * lower edge once something is under it. At rest at the top of a list it is clear, so nothing looks boxed in.
 */
@Composable
fun TopGlass(chrome: Chrome, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val under by animateFloatAsState(if (chrome.topScrolled) 1f else 0f, tween(220), label = "topGlass")
    val line = GlassTint.hairline(dark)
    Box(
        modifier
            .glassBlur(chrome.haze, dark, tintAlpha = { under })
            .drawWithContent {
                drawContent()
                if (under > 0f) drawRect(line.copy(alpha = line.alpha * under), Offset(0f, size.height - 1f), Size(size.width, 1f))
            },
    ) { content() }
}

/** One place on the tab bar. */
data class GlassTab(val key: Any, val title: String, val icon: ImageVector, val selectedIcon: ImageVector, val badge: Int, val description: String)

/**
 * The mode's tabs as a floating glass capsule inset from the screen's edges: it blurs what scrolls under it, a hairline
 * of light runs along its top, a soft inner shadow along its foot. Behind the selected tab a small liquid pill slides
 * from tab to tab: its leading edge springs ahead and its trailing edge follows, so it stretches as it goes and settles.
 * The selected icon turns to its filled variant with a soft glow and grows a little. Labels sit under every icon.
 * A long press anywhere on it is [onLongPress] (editing the tab bar).
 */
@Composable
fun GlassTabBar(tabs: List<GlassTab>, selected: Int, onTab: (Int) -> Unit, modifier: Modifier = Modifier, haze: HazeState?, onLongPress: (() -> Unit)? = null) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = MaterialTheme.colorScheme.primary
    val container = MaterialTheme.colorScheme.primaryContainer
    val reduce = rememberReducedMotion()
    val shape = RoundedCornerShape(percent = 50)
    val highlight = GlassTint.highlight(dark)
    val edge = GlassTint.hairline(dark)
    val n = tabs.size.coerceAtLeast(1)
    val left = remember { Animatable(selected.toFloat()) }
    val right = remember { Animatable(selected + 1f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(selected) {
        val to = selected.toFloat()
        if (reduce) {
            left.snapTo(to); right.snapTo(to + 1f)
            return@LaunchedEffect
        }
        val forward = to > left.value
        val fast = spring<Float>(dampingRatio = 0.78f, stiffness = 520f)
        val slow = spring<Float>(dampingRatio = 0.86f, stiffness = 210f)
        scope.launch { left.animateTo(to, if (forward) slow else fast) }
        scope.launch { right.animateTo(to + 1f, if (forward) fast else slow) }
    }
    Box(
        modifier
            .height(64.dp)
            .drawBehind {
                // A soft shadow under the capsule only, so the glass doesn't look dirty from within.
                val r = size.height / 2
                for (i in 1..6) {
                    val g = i * 2.2.dp.toPx()
                    drawRoundRect(
                        Color.Black.copy(alpha = (if (dark) 0.10f else 0.035f) * (1f - i / 7f)),
                        Offset(-g * 0.6f, -g * 0.2f + 3.dp.toPx()), Size(size.width + g * 1.2f, size.height + g * 0.9f), CornerRadius(r + g),
                    )
                }
            }
            .clip(shape)
            .let { m -> if (haze != null) m.glassBlur(haze, dark, radius = 26.dp) else m.drawBehind { drawRect(GlassTint.fallback(dark)) } }
            .drawWithContent {
                val r = CornerRadius(size.height / 2)
                // The liquid pill behind the selected tab.
                val slot = size.width / n
                val inset = 5.dp.toPx()
                val l = left.value * slot + inset
                val rr = right.value * slot - inset
                val top = inset
                val h = size.height - inset * 2
                val stretch = ((rr - l) / (slot - inset * 2) - 1f).coerceIn(0f, 1f)
                val squash = h * 0.06f * stretch
                drawRoundRect(
                    Brush.radialGradient(listOf(accent.copy(alpha = if (dark) 0.34f else 0.14f), Color.Transparent), Offset((l + rr) / 2, size.height / 2), (rr - l) * 0.75f),
                    Offset(l - inset, 0f), Size(rr - l + inset * 2, size.height), r,
                )
                drawRoundRect(if (dark) accent.copy(alpha = 0.22f) else container.copy(alpha = 0.85f), Offset(l, top + squash), Size(rr - l, h - squash * 2), CornerRadius((h - squash * 2) / 2))
                drawRoundRect(accent.copy(alpha = if (dark) 0.40f else 0.22f), Offset(l, top + squash), Size(rr - l, h - squash * 2),
                    CornerRadius((h - squash * 2) / 2), style = Stroke(1.dp.toPx()))
                drawContent()
                // A hairline of light along the top edge, fading out to the sides, and a faint edge all round.
                drawRoundRect(edge, cornerRadius = r, style = Stroke(1.dp.toPx()))
                drawRoundRect(
                    Brush.verticalGradient(0f to highlight, 0.45f to highlight.copy(alpha = 0f), endY = size.height),
                    cornerRadius = r, style = Stroke(1.dp.toPx()),
                )
                // A soft inner shadow along the foot.
                drawRoundRect(
                    Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = if (dark) 0.22f else 0.06f)),
                    cornerRadius = r,
                )
            },
    ) {
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            tabs.forEachIndexed { i, t ->
                val on = i == selected
                val scale by animateFloatAsState(if (on) 1.08f else 1f, if (reduce) tween(0) else spring(dampingRatio = 0.6f, stiffness = 500f), label = "tabScale")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab,
                            onLongClickLabel = if (onLongPress != null) "Edit tab bar" else null, onLongClick = onLongPress,
                        ) { onTab(i) }
                        .semantics(mergeDescendants = true) { this.selected = on; contentDescription = t.description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (on) t.selectedIcon else t.icon, contentDescription = null,
                            tint = if (on) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp).graphicsLayer { scaleX = scale; scaleY = scale }.let {
                                if (on) it.drawBehind {
                                    drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent)), radius = size.maxDimension * 0.95f)
                                } else it
                            },
                        )
                        if (t.badge > 0) SparkBadge(t.badge, Modifier.align(Alignment.TopEnd).layout { m, c ->
                            val p = m.measure(c)
                            layout(0, 0) { p.place(-p.width / 3, -p.height / 2) }
                        })
                    }
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalContentColor provides if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        TabBarLabel(t.title, on)
                    }
                }
            }
        }
    }
}

@Composable
private fun TabBarLabel(text: String, on: Boolean) {
    val style = MaterialTheme.typography.labelSmall.merge(
        androidx.compose.ui.text.TextStyle(
            color = LocalContentColor.current,
            fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        ),
    )
    androidx.compose.foundation.text.BasicText(
        text, maxLines = 1, style = style, modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp),
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 8.5.sp, maxFontSize = style.fontSize),
    )
}

/** Reports a bar's height as it is laid out, for the bars to tell the screens how much they cover. */
fun Modifier.reportHeight(onHeight: (Dp) -> Unit): Modifier = composed {
    val density = androidx.compose.ui.platform.LocalDensity.current
    this.then(Modifier.onSizeChanged { onHeight(with(density) { it.height.toDp() }) })
}

/** A screen's scrolling column that scrolls under the bars, telling the top bar when something is under it. */
fun Modifier.scrollUnderBars(top: Boolean = true, bottom: Boolean = true): Modifier = composed {
    val s = androidx.compose.foundation.rememberScrollState()
    ReportScrolledUnder(s)
    this.verticalScroll(s).underBars(top, bottom)
}

/** A sheet's glass: frosted white on light, smoky graphite on dark, translucent over the blurred app behind. */
@Composable
fun glassSheetColor(): Color {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val blur = blursBackdrop
    return if (dark) Color(0xFF161D22).copy(alpha = if (blur) 0.80f else 0.97f) else Color(0xFFF7F9FA).copy(alpha = if (blur) 0.84f else 0.98f)
}

/**
 * Put first in a sheet or dialog: the app behind it blurs (Android 12 and later, where the phone blurs across windows),
 * so the sheet's translucent glass sits over a soft version of the screen.
 */
@Composable
fun GlassSheetEffect(radius: Int = 48) {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view) {
        var p: android.view.ViewParent? = view.parent
        var window: android.view.Window? = null
        while (p != null && window == null) {
            window = (p as? androidx.compose.ui.window.DialogWindowProvider)?.window
            p = p.parent
        }
        val w = window
        if (w != null && Build.VERSION.SDK_INT >= 31 && w.windowManager.isCrossWindowBlurEnabled) {
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            w.attributes = w.attributes.apply { blurBehindRadius = radius }
        }
        onDispose { }
    }
}

/** A menu on glass: translucent, rounded like cards, with a hairline edge. */
@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: androidx.compose.ui.unit.DpOffset = androidx.compose.ui.unit.DpOffset(0.dp, 0.dp),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    androidx.compose.material3.DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier, offset = offset,
        shape = RoundedCornerShape(Radii.card),
        containerColor = if (dark) Color(0xFF1A2228) else Color(0xFFFBFCFC),
        tonalElevation = 0.dp, shadowElevation = 10.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, GlassTint.hairline(dark)),
        content = content,
    )
}
