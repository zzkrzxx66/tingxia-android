package com.tingxia.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pure neutral canvas leaves colour to the book and album covers. */
private val Ink = Color(0xFF111315)
private val InkMuted = Color(0xFF646A73)
private val PureWhite = Color(0xFFFFFFFF)
private val NeutralLow = Color(0xFFF5F6F8)
private val NeutralContainer = Color(0xFFF1F2F5)
private val NeutralHigh = Color(0xFFECEDF0)
private val NeutralHighest = Color(0xFFE4E6EB)
private val BrandSpruce = Color(0xFF1E5643)
private val BrandSpruceContainer = Color(0xFFE6F0EC)
private val BrandSpruceInk = Color(0xFF143D2F)
private val SlateSecondary = Color(0xFF50565F)

private val NightCanvas = Color(0xFF0E0F11)
private val NightSurface = Color(0xFF0E0F11)
private val NightLow = Color(0xFF17191D)
private val NightContainer = Color(0xFF1C1F24)
private val NightHigh = Color(0xFF22252B)
private val NightHighest = Color(0xFF2B2F37)
private val NightInk = Color(0xFFF2F3F5)
private val NightMuted = Color(0xFF989FA9)
private val BrandSpruceDark = Color(0xFF63A890)
private val BrandSpruceDarkContainer = Color(0xFF1E3830)

private val LightColors = lightColorScheme(
    primary = BrandSpruce,
    onPrimary = Color.White,
    primaryContainer = BrandSpruceContainer,
    onPrimaryContainer = BrandSpruceInk,
    secondary = SlateSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEF0F3),
    onSecondaryContainer = Color(0xFF2C3138),
    tertiary = Color(0xFF2E5B88),
    onTertiary = Color.White,
    background = PureWhite,
    onBackground = Ink,
    surface = PureWhite,
    onSurface = Ink,
    surfaceVariant = NeutralContainer,
    onSurfaceVariant = InkMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = NeutralLow,
    surfaceContainer = NeutralContainer,
    surfaceContainerHigh = NeutralHigh,
    surfaceContainerHighest = NeutralHighest,
    outline = Color(0xFFC5CBD4),
    outlineVariant = Color(0xFFEAECEF),
    error = Color(0xFFD93B3B),
    onError = Color.White,
    errorContainer = Color(0xFFFDECEC),
    onErrorContainer = Color(0xFF8C1D1D),
    inverseSurface = Color(0xFF181A1E),
    inverseOnSurface = NightInk,
    inversePrimary = BrandSpruceDark,
)

private val DarkColors = darkColorScheme(
    primary = BrandSpruceDark,
    onPrimary = NightCanvas,
    primaryContainer = BrandSpruceDarkContainer,
    onPrimaryContainer = Color(0xFFD8EDE5),
    secondary = Color(0xFFA9B0BA),
    onSecondary = NightCanvas,
    secondaryContainer = Color(0xFF242830),
    onSecondaryContainer = Color(0xFFE1E4E8),
    tertiary = Color(0xFF72A6DB),
    onTertiary = Color(0xFF102033),
    background = NightCanvas,
    onBackground = NightInk,
    surface = NightSurface,
    onSurface = NightInk,
    surfaceVariant = NightContainer,
    onSurfaceVariant = NightMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color(0xFF090A0B),
    surfaceContainerLow = NightLow,
    surfaceContainer = NightContainer,
    surfaceContainerHigh = NightHigh,
    surfaceContainerHighest = NightHighest,
    outline = Color(0xFF454B55),
    outlineVariant = Color(0xFF23262C),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF5F1414),
    errorContainer = Color(0xFF4A1818),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = NightInk,
    inverseOnSurface = NightCanvas,
    inversePrimary = BrandSpruce,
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
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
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
        letterSpacing = 0.sp,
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
        letterSpacing = 0.sp,
        fontFeatureSettings = UI_SANS_FEATURES,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp,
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
        letterSpacing = 0.sp,
    )
    val titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
    )
}

/** Clean native surface radii across cards, inputs, and sheets. */
private val TingXiaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

/** Corner radii for artwork, proportional to thumbnail vs hero scale. */
object CoverCorner {
    val Mini = 5.dp
    val Grid = 7.dp
    val Card = 6.dp
    val Detail = 8.dp
    val Hero = 10.dp
}

/** Physical book-binding corner shape: tighter on the left spine, softer on the page edge. */
fun bookCoverShape(corner: Dp): RoundedCornerShape = RoundedCornerShape(
    topStart = corner * 0.5f,
    bottomStart = corner * 0.5f,
    topEnd = corner,
    bottomEnd = corner,
)

/** High-contrast ink colour for text/icons sitting on a cover-extracted accent surface. */
fun Color.contrastInk(): Color = if (luminance() < 0.46f) Color.White else Color(0xFF111315)

/** Portrait book artwork is 3:4; square is reserved for music and chrome thumbnails. */
const val COVER_RATIO_PORTRAIT = 0.75f

/** Dignified monograph cover fallbacks when remote or embedded artwork is absent. */
val CoverPalette = listOf(
    Color(0xFF8C352B),
    Color(0xFF1F4B3E),
    Color(0xFF2E343D),
    Color(0xFF1A2433),
    Color(0xFF4A5B40),
    Color(0xFF2B5B53),
    Color(0xFF4E3B4A),
    Color(0xFF3D4B5E),
)

val dynamicColorSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

val LocalAppDarkTheme = androidx.compose.runtime.staticCompositionLocalOf { false }

val playerScrim: Color
    @Composable get() = if (LocalAppDarkTheme.current) {
        Color.Black.copy(alpha = 0.56f)
    } else {
        Color(0xFF0A0B0E).copy(alpha = 0.48f)
    }

@Composable
fun TingXiaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && dynamicColorSupported ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalAppDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TingXiaTypography,
            shapes = TingXiaShapes,
            content = content,
        )
    }
}
