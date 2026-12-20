package com.tingxia.app.ui.theme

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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Pure Studio Light ("听匣 · 纯境") palette:
 * Crisp #FFFFFF canvas, hairline #EAECEF dividers, quiet #F4F5F7 architectural section bands,
 * deep studio ink #111214 in light mode, and velvety obsidian #0C0D10 / pure OLED #000000 in dark mode.
 */
private val Ink = Color(0xFF121316)
private val InkMuted = Color(0xFF686D76)
private val CanvasWhite = Color(0xFFFFFFFF)
private val MistPage = Color(0xFFF5F6F8)
private val MistSubtle = Color(0xFFF1F2F5)
private val MistHigh = Color(0xFFE6E8ED)
private val MistHighest = Color(0xFFD8DCE3)
private val StudioPrimary = Color(0xFF121316)
private val StudioPrimaryContainer = Color(0xFFF1F2F5)
private val StudioPrimaryInk = Color(0xFF121316)
private val SlateSecondary = Color(0xFF525763)

private val DarkCanvas = Color(0xFF0B0C0F)
private val DarkGroupedPage = Color(0xFF0B0C0F)
private val DarkSection = Color(0xFF15171C)
private val DarkContainer = Color(0xFF1D2027)
private val DarkHigh = Color(0xFF272B34)
private val DarkHighest = Color(0xFF323743)
private val DarkInk = Color(0xFFF4F5F7)
private val DarkMuted = Color(0xFF949AA6)
private val StudioPrimaryDark = Color(0xFFF4F5F7)
private val StudioPrimaryContainerDark = Color(0xFF232731)

/** Native calm emerald reserved for standard ON toggle switches. */
val TxSwitchEmerald = Color(0xFF25A25A)

/** Muted crimson reserved exclusively for Heart / Favorite controls. */
val TxHeartRed = Color(0xFFD93848)

private val LightColors = lightColorScheme(
    primary = StudioPrimary,
    onPrimary = Color.White,
    primaryContainer = StudioPrimaryContainer,
    onPrimaryContainer = StudioPrimaryInk,
    secondary = SlateSecondary,
    onSecondary = Color.White,
    secondaryContainer = MistPage,
    onSecondaryContainer = Color(0xFF26282D),
    tertiary = Color(0xFF3B669C),
    onTertiary = Color.White,
    background = CanvasWhite,
    onBackground = Ink,
    surface = CanvasWhite,
    onSurface = Ink,
    surfaceVariant = MistSubtle,
    onSurfaceVariant = InkMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = CanvasWhite,
    surfaceContainerLow = MistPage,
    surfaceContainer = MistSubtle,
    surfaceContainerHigh = MistHigh,
    surfaceContainerHighest = MistHighest,
    outline = Color(0xFFD0D5DD),
    outlineVariant = Color(0xFFEBEDF0),
    error = Color(0xFFC93B3B),
    onError = Color.White,
    errorContainer = Color(0xFFFCECEC),
    onErrorContainer = Color(0xFF8C1D18),
    inverseSurface = Color(0xFF181A1F),
    inverseOnSurface = DarkInk,
    inversePrimary = StudioPrimaryDark,
)

private val DarkColors = darkColorScheme(
    primary = StudioPrimaryDark,
    onPrimary = DarkCanvas,
    primaryContainer = StudioPrimaryContainerDark,
    onPrimaryContainer = DarkInk,
    secondary = Color(0xFFA2A5AE),
    onSecondary = DarkCanvas,
    secondaryContainer = DarkContainer,
    onSecondaryContainer = Color(0xFFE6E7EB),
    tertiary = Color(0xFF7CA3C8),
    onTertiary = Color(0xFF0E1D2D),
    background = DarkCanvas,
    onBackground = DarkInk,
    surface = DarkCanvas,
    onSurface = DarkInk,
    surfaceVariant = DarkContainer,
    onSurfaceVariant = DarkMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = DarkGroupedPage,
    surfaceContainerLow = DarkSection,
    surfaceContainer = DarkContainer,
    surfaceContainerHigh = DarkHigh,
    surfaceContainerHighest = DarkHighest,
    outline = Color(0xFF353944),
    outlineVariant = Color(0xFF23262E),
    error = Color(0xFFF26D6D),
    onError = Color(0xFF5F1414),
    errorContainer = Color(0xFF421919),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = DarkInk,
    inverseOnSurface = DarkCanvas,
    inversePrimary = StudioPrimary,
)

// Clean native sans-serif hierarchy throughout UI chrome, with tabular figures for
// timestamps, counters, and durations. Serif is reserved exclusively for prose reading.
private const val UI_SANS_FEATURES = "tnum"

private val TingXiaTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = UI_SANS_FEATURES,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.05.sp,
        fontFeatureSettings = UI_SANS_FEATURES,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = UI_SANS_FEATURES,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.05.sp,
        fontFeatureSettings = UI_SANS_FEATURES,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = UI_SANS_FEATURES,
    ),
)

/** Crisp sans-serif title tokens for media items across shelves and players. */
object BookType {
    val title = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.2).sp,
    )
    val titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.45).sp,
    )
}

/** Crisp architectural radii across cards, inputs, and sheets. */
private val TingXiaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** Corner radii for artwork, proportional to thumbnail vs hero scale. */
object CoverCorner {
    val Mini = 6.dp
    val Grid = 10.dp
    val Card = 10.dp
    val Detail = 12.dp
    val Hero = 12.dp
}

/** Unified crisp pure-audio artwork corner shape (zero reading-app book-spine asymmetry). */
fun bookCoverShape(corner: Dp): RoundedCornerShape = RoundedCornerShape(corner)

/** High-contrast ink colour for text/icons sitting on a cover-extracted accent surface. */
fun Color.contrastInk(): Color = if (luminance() < 0.46f) Color.White else Color(0xFF141416)

/** Unified 1:1 square pure-audio artwork ratio across audiobooks, shows, and music. */
const val COVER_RATIO_AUDIO = 1f

/** Legacy alias kept at 1:1 square for pure-audio visual unity across all screens. */
const val COVER_RATIO_PORTRAIT = COVER_RATIO_AUDIO

/** Dignified monograph cover fallbacks when remote or embedded artwork is absent. */
val CoverPalette = listOf(
    Color(0xFF7E342C),
    Color(0xFF21473C),
    Color(0xFF2D3138),
    Color(0xFF1D2634),
    Color(0xFF47543E),
    Color(0xFF5A4331),
    Color(0xFF4A3846),
    Color(0xFF394656),
)

val dynamicColorSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

val LocalAppDarkTheme = staticCompositionLocalOf { false }

val LocalAppOledBlack = staticCompositionLocalOf { false }

val LocalTxAccentKey = staticCompositionLocalOf<String?> { null }

/**
 * In-app text scale multiplier chosen in Settings (0.85f..1.30f). Multiplies the system font scale
 * so accessibility sizing is respected while allowing independent app-level fine tuning.
 */
val LocalTxTextScale = staticCompositionLocalOf { 1f }

/**
 * Original system font scale captured before [TingXiaTheme] applies [LocalTxTextScale], so sheet
 * windows stay stable across in-app slider adjustments without wiping out system accessibility scale.
 */
internal val LocalTxSystemFontScale = staticCompositionLocalOf<Float?> { null }

/**
 * Re-applies [LocalTxTextScale] inside a bottom sheet or dialog window, which receives its own
 * [LocalDensity] carrying only the system font scale.
 */
@Composable
fun TxSheetTextScale(content: @Composable () -> Unit) {
    val scale = LocalTxTextScale.current
    val density = LocalDensity.current
    val baseFontScale = LocalTxSystemFontScale.current ?: density.fontScale
    val targetFontScale = baseFontScale * scale
    if (kotlin.math.abs(density.fontScale - targetFontScale) < 0.0001f) {
        content()
        return
    }
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, targetFontScale),
        content = content,
    )
}

/**
 * Keeps a sheet window stable while the user adjusts [LocalTxTextScale] from inside the sheet:
 * stripping only [LocalTxTextScale] (while preserving the real system accessibility fontScale)
 * prevents ModalBottomSheet from tearing down on every slider step while [TxSheetTextScale]
 * updates the sheet's inner content live.
 */
@Composable
fun TxSheetWindow(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val appScale = LocalTxTextScale.current.coerceAtLeast(0.5f)
    val systemFontScale = LocalTxSystemFontScale.current ?: (density.fontScale / appScale)
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, systemFontScale),
        content = content,
    )
}

/**
 * Curated accent palettes layered onto TingXia's neutral white / deep-matte / OLED canvases.
 * [CALM_BLUE] preserves TingXia's signature brand color; [EMERALD] reflects Listen Time's iconic hue.
 */
enum class TxAccentPreset(
    val key: String,
    val label: String,
    val swatch: Color,
    val lightPrimary: Color,
    val lightOnPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
) {
    STUDIO(
        key = "studio",
        label = "纯境素墨",
        swatch = Color(0xFF121316),
        lightPrimary = Color(0xFF121316),
        lightOnPrimary = Color.White,
        lightPrimaryContainer = Color(0xFFF1F2F5),
        lightOnPrimaryContainer = Color(0xFF121316),
        darkPrimary = Color(0xFFF4F5F7),
        darkOnPrimary = Color(0xFF0B0C0F),
        darkPrimaryContainer = Color(0xFF232731),
        darkOnPrimaryContainer = Color(0xFFF4F5F7),
    ),
    CALM_BLUE(
        key = "calm_blue",
        label = "雾蓝",
        swatch = Color(0xFF2F5B94),
        lightPrimary = Color(0xFF2F5B94),
        lightOnPrimary = Color.White,
        lightPrimaryContainer = Color(0xFFEDF2FC),
        lightOnPrimaryContainer = Color(0xFF163578),
        darkPrimary = Color(0xFF7CA7E0),
        darkOnPrimary = Color(0xFF0C1726),
        darkPrimaryContainer = Color(0xFF192640),
        darkOnPrimaryContainer = Color(0xFFD6E4FF),
    ),
    EMERALD(
        key = "emerald",
        label = "松绿",
        swatch = Color(0xFF1F6A52),
        lightPrimary = Color(0xFF1F6A52),
        lightOnPrimary = Color.White,
        lightPrimaryContainer = Color(0xFFDDF5EA),
        lightOnPrimaryContainer = Color(0xFF00382A),
        darkPrimary = Color(0xFF5CC49E),
        darkOnPrimary = Color(0xFF003823),
        darkPrimaryContainer = Color(0xFF005234),
        darkOnPrimaryContainer = Color(0xFF9CF6C6),
    ),
    AMBER(
        key = "amber",
        label = "暖琥珀",
        swatch = Color(0xFFD4810F),
        lightPrimary = Color(0xFFB56600),
        lightOnPrimary = Color.White,
        lightPrimaryContainer = Color(0xFFFFF0DB),
        lightOnPrimaryContainer = Color(0xFF472500),
        darkPrimary = Color(0xFFFFBA66),
        darkOnPrimary = Color(0xFF442400),
        darkPrimaryContainer = Color(0xFF5D3400),
        darkOnPrimaryContainer = Color(0xFFFFDDB7),
    ),
    CORAL(
        key = "coral",
        label = "珊瑚红",
        swatch = Color(0xFFD84B3E),
        lightPrimary = Color(0xFFC94034),
        lightOnPrimary = Color.White,
        lightPrimaryContainer = Color(0xFFFFEBE8),
        lightOnPrimaryContainer = Color(0xFF5E1610),
        darkPrimary = Color(0xFFFF867A),
        darkOnPrimary = Color(0xFF57100A),
        darkPrimaryContainer = Color(0xFF731E16),
        darkOnPrimaryContainer = Color(0xFFFFDAD6),
    ),
    INDIGO(
        key = "indigo",
        label = "鸢尾靛",
        swatch = Color(0xFF4F5FD4),
        lightPrimary = Color(0xFF4353C5),
        lightOnPrimary = Color.White,
        lightPrimaryContainer = Color(0xFFECEEFF),
        lightOnPrimaryContainer = Color(0xFF161F69),
        darkPrimary = Color(0xFF9AA7FF),
        darkOnPrimary = Color(0xFF141D63),
        darkPrimaryContainer = Color(0xFF283482),
        darkOnPrimaryContainer = Color(0xFFDFE2FF),
    ),
    PLUM(
        key = "plum",
        label = "梅子紫",
        swatch = Color(0xFF8354B0),
        lightPrimary = Color(0xFF7747A3),
        lightOnPrimary = Color.White,
        lightPrimaryContainer = Color(0xFFF3EAFF),
        lightOnPrimaryContainer = Color(0xFF341452),
        darkPrimary = Color(0xFFD1A4FF),
        darkOnPrimary = Color(0xFF39155B),
        darkPrimaryContainer = Color(0xFF512877),
        darkOnPrimaryContainer = Color(0xFFEEDCFF),
    ),
    TEAL(
        key = "teal",
        label = "湖水青",
        swatch = Color(0xFF0B858E),
        lightPrimary = Color(0xFF00767F),
        lightOnPrimary = Color.White,
        lightPrimaryContainer = Color(0xFFD9F3F5),
        lightOnPrimaryContainer = Color(0xFF003539),
        darkPrimary = Color(0xFF4EDAE3),
        darkOnPrimary = Color(0xFF00363A),
        darkPrimaryContainer = Color(0xFF004F55),
        darkOnPrimaryContainer = Color(0xFFA2F2F8),
    ),
    ESPRESSO(
        key = "espresso",
        label = "浓缩棕",
        swatch = Color(0xFF8E5B3E),
        lightPrimary = Color(0xFF845134),
        lightOnPrimary = Color.White,
        lightPrimaryContainer = Color(0xFFF7ECE5),
        lightOnPrimaryContainer = Color(0xFF3C1F0E),
        darkPrimary = Color(0xFFE5AE8F),
        darkOnPrimary = Color(0xFF42210E),
        darkPrimaryContainer = Color(0xFF5C341D),
        darkOnPrimaryContainer = Color(0xFFFFDFCD),
    );

    companion object {
        fun fromKey(key: String?): TxAccentPreset =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: STUDIO
    }
}

/**
 * Pure black OLED variant: every full-bleed background drops to #000000 while elevated containers
 * preserve distinct charcoal steps so floating cards, sheets, and spliced groups still separate.
 */
fun ColorScheme.withOledSurfaces(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0B0A),
    surfaceContainer = Color(0xFF111211),
    surfaceContainerHigh = Color(0xFF1A1C1B),
    surfaceContainerHighest = Color(0xFF242625),
    outlineVariant = Color(0xFF1F2120),
)

/**
 * Keeps the accents (primary/secondary/tertiary) from this scheme while locking every page,
 * surface, container, outline, and error token to [base] so wallpapers or accents never muddy
 * TingXia's neutral white, deep-matte, or OLED canvases.
 */
fun ColorScheme.withAccentsOf(base: ColorScheme): ColorScheme = copy(
    background = base.background,
    onBackground = base.onBackground,
    surface = base.surface,
    onSurface = base.onSurface,
    surfaceVariant = base.surfaceVariant,
    onSurfaceVariant = base.onSurfaceVariant,
    surfaceTint = Color.Transparent,
    surfaceBright = base.surfaceBright,
    surfaceDim = base.surfaceDim,
    surfaceContainerLowest = base.surfaceContainerLowest,
    surfaceContainerLow = base.surfaceContainerLow,
    surfaceContainer = base.surfaceContainer,
    surfaceContainerHigh = base.surfaceContainerHigh,
    surfaceContainerHighest = base.surfaceContainerHighest,
    outline = base.outline,
    outlineVariant = base.outlineVariant,
    inverseSurface = base.inverseSurface,
    inverseOnSurface = base.inverseOnSurface,
    error = base.error,
    onError = base.onError,
    errorContainer = base.errorContainer,
    onErrorContainer = base.onErrorContainer,
    scrim = base.scrim,
)

/** Applies a curated [TxAccentPreset] onto a neutral [base] scheme. */
fun ColorScheme.withAccentPreset(preset: TxAccentPreset, darkTheme: Boolean): ColorScheme =
    if (darkTheme) {
        copy(
            primary = preset.darkPrimary,
            onPrimary = preset.darkOnPrimary,
            primaryContainer = preset.darkPrimaryContainer,
            onPrimaryContainer = preset.darkOnPrimaryContainer,
            inversePrimary = preset.lightPrimary,
        )
    } else {
        copy(
            primary = preset.lightPrimary,
            onPrimary = preset.lightOnPrimary,
            primaryContainer = preset.lightPrimaryContainer,
            onPrimaryContainer = preset.lightOnPrimaryContainer,
            inversePrimary = preset.darkPrimary,
        )
    }

/** Pure helper so unit tests can resolve Light / Dark / OLED + Accent without Android context. */
internal fun resolveBaseColorScheme(
    darkTheme: Boolean,
    oledBlack: Boolean = false,
    accentKey: String? = null,
): ColorScheme {
    val neutral = when {
        darkTheme -> if (oledBlack) DarkColors.withOledSurfaces() else DarkColors
        else -> LightColors
    }
    val preset = TxAccentPreset.fromKey(accentKey)
    return if (preset == TxAccentPreset.STUDIO) neutral else neutral.withAccentPreset(preset, darkTheme)
}

/** Pure studio open architectural canvas (#FFFFFF light, #0C0D10 dark, #000000 OLED). */
@Composable
fun groupedPageBackground(): Color = MaterialTheme.colorScheme.background

/** Quiet 8dp pale-mist architectural section divider band (#F5F6F8 light, #15171C dark, #101114 OLED). */
@Composable
fun txSectionBandColor(): Color = when {
    LocalAppOledBlack.current -> Color(0xFF101114)
    LocalAppDarkTheme.current -> Color(0xFF15171C)
    else -> Color(0xFFF5F6F8)
}

/** Clean surface matching the open canvas so utility groups avoid heavy grey card boxes. */
@Composable
fun cardSurfaceColor(): Color = MaterialTheme.colorScheme.surface

/** Razor-sharp 0.5dp structural hairline rim for cards, tiles, and floating capsules. */
@Composable
fun cardBorderColor(): Color = if (LocalAppDarkTheme.current) {
    Color.White.copy(alpha = 0.075f)
} else {
    Color(0xFF16171A).copy(alpha = 0.055f)
}

val playerScrim: Color
    @Composable get() = if (LocalAppDarkTheme.current) {
        Color.Black.copy(alpha = 0.56f)
    } else {
        Color(0xFF0A0A0C).copy(alpha = 0.48f)
    }

@Composable
fun TingXiaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    oledBlack: Boolean = false,
    dynamicColor: Boolean = false,
    accentKey: String? = null,
    textScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val base = when {
        darkTheme -> if (oledBlack) DarkColors.withOledSurfaces() else DarkColors
        else -> LightColors
    }
    val colorScheme = when {
        dynamicColor && dynamicColorSupported -> {
            val wallpaper = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            wallpaper.withAccentsOf(base)
        }
        else -> resolveBaseColorScheme(
            darkTheme = darkTheme,
            oledBlack = oledBlack,
            accentKey = accentKey,
        )
    }
    val clampedScale = textScale.coerceIn(0.85f, 1.30f)
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalAppDarkTheme provides darkTheme,
        LocalAppOledBlack provides (darkTheme && oledBlack),
        LocalTxTextScale provides clampedScale,
        LocalTxSystemFontScale provides density.fontScale,
        LocalTxAccentKey provides accentKey,
        LocalDensity provides Density(density.density, density.fontScale * clampedScale),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TingXiaTypography,
            shapes = TingXiaShapes,
            content = content,
        )
    }
}

/**
 * Cohesive smoked-obsidian dark theme for full-screen cover-colored player stages and every
 * popup, bottom sheet, dropdown menu, and dialog launched from inside them, preventing harsh
 * pure-white slabs from slapping onto a dark atmospheric cover stage while in Light Mode.
 */
@Composable
fun TxDarkStageTheme(content: @Composable () -> Unit) {
    val accentKey = LocalTxAccentKey.current
    val darkScheme = resolveBaseColorScheme(
        darkTheme = true,
        oledBlack = false,
        accentKey = accentKey,
    )
    CompositionLocalProvider(
        LocalAppDarkTheme provides true,
        LocalAppOledBlack provides false,
    ) {
        MaterialTheme(
            colorScheme = darkScheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = content,
        )
    }
}
