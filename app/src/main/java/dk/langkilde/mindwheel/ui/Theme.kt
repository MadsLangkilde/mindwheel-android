package dk.langkilde.mindwheel.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * MindWheel's palette: calm and precise, with a little light. Dark first: deep ink with graphite glass; light: a soft
 * off-white. Plan's accent is the brand teal (brightened on dark so it reads), Build's a warm amber ([ModeAccent]).
 * Coral is the spark for the one most urgent thing on a screen; sea green marks what runs, green what's done, amber
 * what is held up but not by you (a usage limit, code not in main yet).
 */
object Brand {
    val Teal = Color(0xFF0B4F5C)
    /** The brand teal brightened for dark backgrounds. */
    val TealTint = Color(0xFF19A7B8)
    val Paper = Color(0xFFF6F7F8)
    val Ink = Color(0xFF0B0F12)
    val Coral = Color(0xFFE8613C)
    val CoralTint = Color(0xFFFF8A65)
    /** The badge on a place with things that wait for the user ([AttentionBadge]): the coral spark. */
    val Attention = Color(0xFFE8613C)

    val Light = lightColorScheme(
        primary = Teal, onPrimary = Color.White,
        primaryContainer = Color(0xFFD3EEF1), onPrimaryContainer = Color(0xFF032A31),
        inversePrimary = TealTint,
        secondary = Color(0xFF4F5B63), onSecondary = Color.White,
        secondaryContainer = Color(0xFFE2E7EA), onSecondaryContainer = Color(0xFF172025),
        tertiary = Color(0xFF2F6A5B), onTertiary = Color.White,
        tertiaryContainer = Color(0xFFCDEEE2), onTertiaryContainer = Color(0xFF0A3A2E),
        error = Color(0xFFB3261E), onError = Color.White,
        errorContainer = Color(0xFFFDE2DE), onErrorContainer = Color(0xFF410002),
        background = Paper, onBackground = Color(0xFF14191D),
        surface = Paper, onSurface = Color(0xFF14191D),
        surfaceVariant = Color(0xFFE6EAED), onSurfaceVariant = Color(0xFF515D66),
        surfaceTint = Teal,
        inverseSurface = Color(0xFF242B30), inverseOnSurface = Color(0xFFEEF1F3),
        outline = Color(0xFF7B868E), outlineVariant = Color(0xFFDCE1E5),
        scrim = Color.Black,
        surfaceBright = Color.White, surfaceDim = Color(0xFFE4E8EB),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBFCFC),
        surfaceContainer = Color(0xFFF0F2F4), surfaceContainerHigh = Color(0xFFEAEDEF),
        surfaceContainerHighest = Color(0xFFE3E7EA),
    )

    val Dark = darkColorScheme(
        primary = TealTint, onPrimary = Color(0xFF00242A),
        primaryContainer = Color(0xFF0E3A42), onPrimaryContainer = Color(0xFFBDEFF5),
        inversePrimary = Teal,
        secondary = Color(0xFFB9C4CB), onSecondary = Color(0xFF233038),
        secondaryContainer = Color(0xFF1F2A31), onSecondaryContainer = Color(0xFFD6E0E6),
        tertiary = Color(0xFF8FD9C2), onTertiary = Color(0xFF00382D),
        tertiaryContainer = Color(0xFF173F36), onTertiaryContainer = Color(0xFFC6ECDD),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
        errorContainer = Color(0xFF5C1712), onErrorContainer = Color(0xFFFFDAD6),
        background = Ink, onBackground = Color(0xFFE6EAED),
        surface = Ink, onSurface = Color(0xFFE6EAED),
        surfaceVariant = Color(0xFF1E262D), onSurfaceVariant = Color(0xFF9DA9B1),
        surfaceTint = TealTint,
        inverseSurface = Color(0xFFE6EAED), inverseOnSurface = Color(0xFF1B2227),
        outline = Color(0xFF5F6D77), outlineVariant = Color(0xFF232D35),
        scrim = Color.Black,
        surfaceBright = Color(0xFF283139), surfaceDim = Ink,
        surfaceContainerLowest = Color(0xFF080B0D), surfaceContainerLow = Color(0xFF11171B),
        surfaceContainer = Color(0xFF151C21), surfaceContainerHigh = Color(0xFF1B2329),
        surfaceContainerHighest = Color(0xFF222B32),
    )
}

/** A status's chip: its fill, its text, and the dot before the text. */
@Immutable
data class StatusColors(val container: Color, val content: Color, val dot: Color)

/** Colours Material's scheme has no role for: statuses and the brand card. */
@Immutable
data class MindWheelExtras(
    val needsYou: StatusColors,
    val running: StatusColors,
    val done: StatusColors,
    val failed: StatusColors,
    val idle: StatusColors,
    /** Amber: held up, but not by you. A usage limit, or code that isn't in main yet. */
    val waiting: StatusColors,
    /** The Ask MindWheel card, a teal gradient; white text on it reads at 7:1 or better from end to end. */
    val brand: Brush,
    val onBrand: Color,
)

/** The Ask card's gradient stops: deep teal to the brand teal and a little past it. */
internal val AskCardLight = listOf(Color(0xFF083F4A), Color(0xFF0F5E6D))
internal val AskCardDark = listOf(Color(0xFF062F37), Brand.Teal)

internal val LightExtras = MindWheelExtras(
    needsYou = StatusColors(Color(0xFFFDE4DC), Color(0xFF5C1A08), Brand.Coral),
    running = StatusColors(Color(0xFFC6ECDD), Color(0xFF0A3A2E), Color(0xFF2F8A70)),
    done = StatusColors(Color(0xFFD3EDBE), Color(0xFF163A05), Color(0xFF4C8A2B)),
    failed = StatusColors(Color(0xFFFFDAD6), Color(0xFF410002), Color(0xFFBA1A1A)),
    idle = StatusColors(Color(0xFFE6EAED), Color(0xFF39444C), Color(0xFF8A959D)),
    waiting = StatusColors(Color(0xFFFFE8C2), Color(0xFF4A2800), Color(0xFFA86200)),
    brand = Brush.linearGradient(AskCardLight),
    onBrand = Color.White,
)

internal val DarkExtras = MindWheelExtras(
    needsYou = StatusColors(Color(0xFF4A1F14), Color(0xFFFFDAD0), Brand.CoralTint),
    running = StatusColors(Color(0xFF123A31), Color(0xFFC6ECDD), Color(0xFF5FE0B8)),
    done = StatusColors(Color(0xFF1F3A14), Color(0xFFD3EDBE), Color(0xFF9BD57A)),
    failed = StatusColors(Color(0xFF5C1712), Color(0xFFFFDAD6), Color(0xFFFFB4AB)),
    idle = StatusColors(Color(0xFF1E262D), Color(0xFFD9E0E5), Color(0xFF7D8A93)),
    waiting = StatusColors(Color(0xFF45300A), Color(0xFFFFDDB0), Color(0xFFFFB74D)),
    brand = Brush.linearGradient(AskCardDark),
    onBrand = Color.White,
)

val LocalExtras = staticCompositionLocalOf { LightExtras }

val extras: MindWheelExtras
    @Composable @ReadOnlyComposable get() = LocalExtras.current

private val BaseType = Typography()

private val Tabular = "tnum"

/** Headings and big numbers in Space Grotesk with slightly tighter tracking; body in the system font with tabular digits. */
val MindWheelType = BaseType.copy(
    displayLarge = BaseType.displayLarge.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Light, letterSpacing = (-1).sp),
    displayMedium = BaseType.displayMedium.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Light, letterSpacing = (-0.8).sp),
    displaySmall = BaseType.displaySmall.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.6).sp),
    headlineLarge = BaseType.headlineLarge.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, letterSpacing = (-0.5).sp),
    headlineMedium = BaseType.headlineMedium.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, letterSpacing = (-0.4).sp),
    headlineSmall = BaseType.headlineSmall.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    titleLarge = BaseType.titleLarge.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = BaseType.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleSmall = BaseType.titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    labelLarge = BaseType.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = Tabular),
    labelMedium = BaseType.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = Tabular),
    labelSmall = BaseType.labelSmall.copy(fontFeatureSettings = Tabular),
    bodyLarge = BaseType.bodyLarge.copy(lineHeight = 24.sp),
    bodyMedium = BaseType.bodyMedium.copy(fontFeatureSettings = Tabular),
    bodySmall = BaseType.bodySmall.copy(fontFeatureSettings = Tabular),
)

val MindWheelShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** The brand palette, or the wallpaper's colours when the user turns that on (Android 12 and later). */
@Composable
fun MindWheelTheme(wallpaperColours: Boolean = false, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme: ColorScheme = when {
        wallpaperColours && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Brand.Dark
        else -> Brand.Light
    }
    CompositionLocalProvider(LocalExtras provides if (dark) DarkExtras else LightExtras) {
        MaterialTheme(colorScheme = scheme, typography = MindWheelType, shapes = MindWheelShapes, content = content)
    }
}

/**
 * Each mode's accent: Plan keeps the brand teal, Build takes a warm amber that sits beside it. It colours the mode
 * switch, the selected tab, primary buttons and the tab bar's indicator; the rest of the palette stays the same.
 */
object ModeAccent {
    val BuildLight = AccentRoles(Color(0xFFB45309), Color.White, Color(0xFFFDE8CC), Color(0xFF3A1C00))
    val BuildDark = AccentRoles(Color(0xFFF59E0B), Color(0xFF2A1700), Color(0xFF3D2A08), Color(0xFFFFE2B8))

    /** [base] with [mode]'s accent; with the wallpaper's colours, Build takes the scheme's tertiary roles instead. */
    fun scheme(base: ColorScheme, mode: Mode, dark: Boolean, wallpaper: Boolean): ColorScheme {
        if (mode == Mode.PLAN) return base
        val a = if (wallpaper) AccentRoles(base.tertiary, base.onTertiary, base.tertiaryContainer, base.onTertiaryContainer)
        else if (dark) BuildDark else BuildLight
        return base.copy(
            primary = a.primary, onPrimary = a.onPrimary, primaryContainer = a.container, onPrimaryContainer = a.onContainer,
            surfaceTint = a.primary,
        )
    }
}

@Immutable
data class AccentRoles(val primary: Color, val onPrimary: Color, val container: Color, val onContainer: Color)

/** The app inside, in [mode]'s accent; switching mode moves the accent colours over in about 200 ms. */
@Composable
fun ModeTheme(mode: Mode, wallpaper: Boolean, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val target = ModeAccent.scheme(base, mode, isSystemInDarkTheme(), wallpaper)
    val spec = androidx.compose.animation.core.tween<Color>(200)
    val primary by androidx.compose.animation.animateColorAsState(target.primary, spec, label = "primary")
    val onPrimary by androidx.compose.animation.animateColorAsState(target.onPrimary, spec, label = "onPrimary")
    val container by androidx.compose.animation.animateColorAsState(target.primaryContainer, spec, label = "container")
    val onContainer by androidx.compose.animation.animateColorAsState(target.onPrimaryContainer, spec, label = "onContainer")
    MaterialTheme(
        colorScheme = target.copy(primary = primary, onPrimary = onPrimary, primaryContainer = container, onPrimaryContainer = onContainer),
        typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content,
    )
}
