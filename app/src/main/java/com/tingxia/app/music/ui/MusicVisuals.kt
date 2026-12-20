package com.tingxia.app.music.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.secureMusicArtworkUrl
import com.tingxia.app.ui.theme.CoverPalette
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.cardBorderColor
import com.tingxia.app.ui.theme.cardSurfaceColor
import androidx.compose.material.icons.outlined.MusicNote

/** Muted crimson reserved exclusively for liked songs (matches V4 TxHeartRed). */
internal val LikedHeartColor = Color(0xFFD93848)

/**
 * Clean square music cover with a crisp 0.5dp optical hairline rim so light covers stay
 * defined on pure white studio surfaces without heavy glare or bubbly corners.
 */
@Composable
internal fun MusicAlbumCover(
    title: String,
    coverUrl: String,
    modifier: Modifier = Modifier,
    corner: Dp = 8.dp,
    framed: Boolean = true,
    activeOverlay: Boolean = false,
    isPlaying: Boolean = false,
    durationBadge: String? = null,
    heroMode: Boolean = false,
) {
    val shape = RoundedCornerShape(corner)
    val darkTheme = LocalAppDarkTheme.current
    val rimColor = if (darkTheme || heroMode) {
        Color.White.copy(alpha = if (heroMode) 0.12f else 0.10f)
    } else {
        Color.Black.copy(alpha = 0.06f)
    }
    Box(
        modifier = modifier.clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        StudioFallbackCover(
            title = title,
            heroMode = heroMode,
            modifier = Modifier.fillMaxSize(),
        )
        if (coverUrl.isNotBlank()) {
            AsyncImage(
                model = coverUrl.secureMusicArtworkUrl(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (activeOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.44f)),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedEqualizerBars(
                    isPlaying = isPlaying,
                    color = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (!durationBadge.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp),
            ) {
                Text(
                    text = durationBadge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp),
                )
            }
        }
        if (framed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val stroke = 0.5.dp.toPx()
                        val radius = corner.toPx()
                        drawRoundRect(
                            color = rimColor,
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = Size(
                                (size.width - stroke).coerceAtLeast(0f),
                                (size.height - stroke).coerceAtLeast(0f),
                            ),
                            cornerRadius = CornerRadius(radius, radius),
                            style = Stroke(width = stroke),
                        )
                    },
            )
        }
    }
}

@Composable
internal fun MusicArt(
    item: MusicItem,
    modifier: Modifier = Modifier,
    corner: Dp = 6.dp,
    activeOverlay: Boolean = false,
    isPlaying: Boolean = false,
    durationBadge: String? = null,
    heroMode: Boolean = false,
) {
    MusicAlbumCover(
        title = item.title,
        coverUrl = item.cover,
        modifier = modifier,
        corner = corner,
        activeOverlay = activeOverlay,
        isPlaying = isPlaying,
        durationBadge = durationBadge,
        heroMode = heroMode,
    )
}

@Composable
private fun StudioFallbackCover(
    title: String,
    heroMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val base = CoverPalette[(title.hashCode() and Int.MAX_VALUE) % CoverPalette.size]
    val top = lerp(base, Color.White, 0.06f)
    val bottom = lerp(base, Color.Black, 0.18f)
    Box(
        modifier = modifier.background(Brush.verticalGradient(listOf(top, bottom))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxSize(if (heroMode) 0.26f else 0.38f),
        )
    }
}

/**
 * 2x2 mosaic cover for playlists when >= 4 distinct covers exist, or single cover / minimal
 * placeholder otherwise.
 */
@Composable
internal fun MusicPlaylistMosaic(
    name: String,
    covers: List<String>,
    modifier: Modifier = Modifier,
    corner: Dp = 6.dp,
) {
    val distinct = remember(covers) { covers.filter { it.isNotBlank() }.distinct() }
    val shape = RoundedCornerShape(corner)
    val darkTheme = LocalAppDarkTheme.current
    val rimColor = if (darkTheme) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.08f)
    if (distinct.size >= 4) {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.5.dp, rimColor),
            modifier = modifier,
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    AsyncImage(
                        model = distinct[0].secureMusicArtworkUrl(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    AsyncImage(
                        model = distinct[1].secureMusicArtworkUrl(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    AsyncImage(
                        model = distinct[2].secureMusicArtworkUrl(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    AsyncImage(
                        model = distinct[3].secureMusicArtworkUrl(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    } else {
        MusicAlbumCover(
            title = name,
            coverUrl = distinct.firstOrNull().orEmpty(),
            modifier = modifier,
            corner = corner,
        )
    }
}

/**
 * Rhythmic 3-bar audio equalizer. Only wakes the animation clock when [isPlaying] is true.
 */
@Composable
internal fun AnimatedEqualizerBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val b1: Float
    val b2: Float
    val b3: Float
    if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "eq")
        val a1 by transition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(tween(460, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "eq1",
        )
        val a2 by transition.animateFloat(
            initialValue = 0.88f,
            targetValue = 0.30f,
            animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), RepeatMode.Reverse),
            label = "eq2",
        )
        val a3 by transition.animateFloat(
            initialValue = 0.36f,
            targetValue = 0.98f,
            animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "eq3",
        )
        b1 = a1
        b2 = a2
        b3 = a3
    } else {
        b1 = 0.34f
        b2 = 0.60f
        b3 = 0.42f
    }

    Canvas(modifier = modifier) {
        val stroke = (size.width * 0.20f).coerceAtLeast(2.dp.toPx())
        val gap = (size.width - stroke * 3f) / 2f
        val heights = floatArrayOf(b1, b2, b3)
        for (i in 0..2) {
            val x = stroke / 2f + i * (stroke + gap)
            val barH = (size.height * heights[i]).coerceAtLeast(stroke)
            drawLine(
                color = color,
                start = Offset(x, size.height - stroke / 2f),
                end = Offset(x, (size.height - barH + stroke / 2f).coerceAtLeast(stroke / 2f)),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Blurred album-art ambient backdrop (Apple Music style) on API 31+, with a velvety
 * cover-accent gradient fallback on API <31 or while artwork is loading.
 */
@Composable
internal fun MusicPlayerBackdrop(
    coverUrl: String,
    title: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val fallback = CoverPalette[(title.hashCode() and Int.MAX_VALUE) % CoverPalette.size]
    val resolvedAccent = if (accent == MaterialTheme.colorScheme.primary) fallback else accent
    val base = Color(0xFF0E1012)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(0.dp))
            .background(
                Brush.verticalGradient(
                    0f to lerp(base, resolvedAccent, 0.44f),
                    0.48f to lerp(base, resolvedAccent, 0.22f),
                    1f to lerp(base, resolvedAccent, 0.08f),
                ),
            ),
    ) {
        if (coverUrl.isNotBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AsyncImage(
                model = coverUrl.secureMusicArtworkUrl(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.24f)
                    .blur(56.dp)
                    .alpha(0.68f),
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.42f),
                        0.5f to Color.Black.copy(alpha = 0.54f),
                        1f to Color.Black.copy(alpha = 0.80f),
                    ),
                ),
        )
    }
}

/**
 * Feathered top & bottom fade mask using offscreen DstIn alpha compositing.
 */
internal fun Modifier.verticalEdgeFade(
    topFadeFraction: Float = 0.08f,
    bottomFadeFraction: Float = 0.10f,
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                topFadeFraction.coerceIn(0.01f, 0.35f) to Color.Black,
                (1f - bottomFadeFraction.coerceIn(0.01f, 0.35f)) to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * Flat editorial underline tabs anchored to a single 0.5dp architectural baseline.
 */
@Composable
internal fun MusicSegmentedSwitch(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val baselineColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier = modifier
            .height(44.dp)
            .drawBehind {
                val stroke = 0.5.dp.toPx()
                drawLine(
                    color = baselineColor,
                    start = Offset(0f, size.height - stroke / 2f),
                    end = Offset(size.width, size.height - stroke / 2f),
                    strokeWidth = stroke,
                )
            },
        horizontalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val textColor by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(180),
                label = "tabTextColor",
            )
            Box(
                Modifier
                    .fillMaxHeight()
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) })
                    .drawBehind {
                        if (selected) {
                            val indicatorH = 2.dp.toPx()
                            val inset = 2.dp.toPx()
                            drawRoundRect(
                                color = textColor,
                                topLeft = Offset(inset, size.height - indicatorH),
                                size = Size((size.width - inset * 2f).coerceAtLeast(12.dp.toPx()), indicatorH),
                                cornerRadius = CornerRadius(indicatorH / 2f, indicatorH / 2f),
                            )
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = textColor,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * V4 Pure Studio Light bare typographic selector for music sources, search types, and presets.
 * Zero grey capsule pills — pure bold ink vs muted secondary ink hierarchy.
 */
@Composable
internal fun MusicPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val fg by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            selected -> MaterialTheme.colorScheme.onBackground
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
        },
        animationSpec = tween(150),
        label = "pillChipFg",
    )
    Box(
        modifier = modifier
            .height(32.dp)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

/**
 * Ensures dark ModalBottomSheets inside the full-screen dark Music Player tint their dialog
 * window's navigation bar dark even when the user's app theme is Light.
 */
@Composable
internal fun DarkSheetSystemBars() {
    val view = LocalView.current
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.argb(
            255,
            (surfaceColor.red * 255).toInt(),
            (surfaceColor.green * 255).toInt(),
            (surfaceColor.blue * 255).toInt(),
        )
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = false
    }
}
