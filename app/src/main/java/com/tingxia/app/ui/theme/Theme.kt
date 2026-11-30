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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Quiet neutral chrome leaves colour to the books and music. */
private val Ink = Color(0xFF25382E)
private val InkMuted = Color(0xFF616A62)
private val PaperWhite = Color(0xFFF9F8F4)
private val NeutralLow = Color(0xFFF4F3ED)
private val NeutralContainer = Color(0xFFEEEEE6)
private val NeutralHigh = Color(0xFFE7E7E2)
private val NeutralHighest = Color(0xFFDEDED8)
private val Action = Color(0xFF25382E)
private val ActionInk = Color(0xFF25382E)
private val ActionContainer = Color(0xFFE7E7E2)
private val Graphite = Color(0xFF51564F)

private val StudioBlack = Color(0xFF131715)
private val StudioSurface = Color(0xFF171C19)
private val StudioLow = Color(0xFF1C221F)
private val StudioContainer = Color(0xFF222925)
private val StudioHigh = Color(0xFF2A322D)
private val StudioHighest = Color(0xFF343D37)
private val Chalk = Color(0xFFECEEE8)
private val ChalkMuted = Color(0xFFA3ABA4)
private val ActionDark = Color(0xFFECEEE8)
private val ActionDarkContainer = Color(0xFF2E3631)

private val LightColors = lightColorScheme(
    primary = Action,
    onPrimary = Color.White,
    primaryContainer = ActionContainer,
    onPrimaryContainer = ActionInk,
    secondary = Graphite,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8EBE3),
    onSecondaryContainer = Color(0xFF30372F),
    tertiary = Color(0xFF4A5868),
    onTertiary = Color.White,
    background = PaperWhite,
    onBackground = Ink,
    surface = PaperWhite,
    onSurface = Ink,
    surfaceVariant = NeutralContainer,
    onSurfaceVariant = InkMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = PaperWhite,
    surfaceContainerLow = NeutralLow,
    surfaceContainer = NeutralContainer,
    surfaceContainerHigh = NeutralHigh,
    surfaceContainerHighest = NeutralHighest,
    outline = Color(0xFFBDBFB4),
    outlineVariant = Color(0xFFE0E2D9),
    error = Color(0xFFD72C2C),
    onError = Color.White,
    errorContainer = Color(0xFFFDE8E8),
    onErrorContainer = Color(0xFF7F1D1D),
    inverseSurface = Color(0xFF1C1C20),
    inverseOnSurface = Chalk,
    inversePrimary = ActionDark,
)

private val DarkColors = darkColorScheme(
    primary = ActionDark,
    onPrimary = Color(0xFF131715),
    primaryContainer = ActionDarkContainer,
    onPrimaryContainer = Color(0xFFECEEE8),
    secondary = Color(0xFFB3BCB4),
    onSecondary = Color(0xFF171C19),
    secondaryContainer = Color(0xFF2B332E),
    onSecondaryContainer = Color(0xFFDFE5DF),
    tertiary = Color(0xFFA2B6C8),
    onTertiary = Color(0xFF162432),
    background = StudioBlack,
    onBackground = Chalk,
    surface = StudioSurface,
    onSurface = Chalk,
    surfaceVariant = StudioContainer,
    onSurfaceVariant = ChalkMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color(0xFF0D100E),
    surfaceContainerLow = StudioLow,
    surfaceContainer = StudioContainer,
    surfaceContainerHigh = StudioHigh,
    surfaceContainerHighest = StudioHighest,
    outline = Color(0xFF525A54),
    outlineVariant = Color(0xFF2C332F),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF5F1414),
    errorContainer = Color(0xFF4A1818),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Chalk,
    inverseOnSurface = StudioSurface,
    inversePrimary = Action,
)

// Clean modern sans-serif hierarchy with zero artificial tracking for CJK and tabular figures
// for timestamps, counters, and durations.
private const val UI_SANS_FEATURES = "tnum"

private val TingXiaTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 38.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 27.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp,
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
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = UI_SANS_FEATURES,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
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
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = UI_SANS_FEATURES,
    ),
)

/** Crisp sans-serif title tokens for media items across shelves and players. */
object BookType {
    val title = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    )
    val titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.2).sp,
    )
}

/** Controls and grouped surfaces share a compact radius; artwork keeps a book-like edge. */
private val TingXiaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

/** Corner radii for artwork, proportional to thumbnail vs hero scale. */
object CoverCorner {
    val Mini = 4.dp
    val Grid = 3.dp
    val Card = 4.dp
    val Detail = 4.dp
    val Hero = 5.dp
}

/** Portrait book artwork is 3:4; square is reserved for music and chrome thumbnails. */
const val COVER_RATIO_PORTRAIT = 0.75f

/** Restrained studio cover fallbacks when remote or embedded artwork is absent. */
val CoverPalette = listOf(
    Color(0xFF454A43),
    Color(0xFF54524D),
    Color(0xFF424D4D),
    Color(0xFF5B5149),
    Color(0xFF4B5057),
    Color(0xFF57504F),
    Color(0xFF4C544A),
    Color(0xFF50514D),
)

val dynamicColorSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

val LocalAppDarkTheme = androidx.compose.runtime.staticCompositionLocalOf { false }

val playerScrim: Color
    @Composable get() = if (LocalAppDarkTheme.current) {
        Color.Black.copy(alpha = 0.56f)
    } else {
        Color(0xFF0A0A0D).copy(alpha = 0.46f)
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
