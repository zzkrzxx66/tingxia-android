package com.tingxia.app.ui.components

import android.os.Build
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.SolidColor
import com.tingxia.app.ui.theme.bookCoverShape
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import coil.compose.AsyncImage
import com.tingxia.app.R
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_PORTRAIT
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.CoverPalette
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.rememberCoverAccent
import java.io.File

/**
 * Book artwork.
 *
 * @param size fixed width. Height follows [ratio]; omit to fill the available width instead.
 * @param ratio width / height. 1f is a square thumbnail, [com.tingxia.app.ui.theme.COVER_RATIO_PORTRAIT]
 *   is the 3:4 shape real book covers are authored at — cropping those to a square cuts off faces.
 * @param framed draw a subtle edge around artwork.
 */
@Composable
fun BookCover(
    title: String,
    coverPath: String?,
    modifier: Modifier = Modifier,
    size: Dp? = null,
    corner: Dp = CoverCorner.Card,
    ratio: Float = 1f,
    framed: Boolean = false,
) {
    val isPortraitBook = ratio < 0.9f
    val shape = if (isPortraitBook) bookCoverShape(corner) else RoundedCornerShape(corner)
    val sized = if (size != null) {
        modifier.width(size).height(size / ratio)
    } else {
        modifier.aspectRatio(ratio)
    }
    BoxWithConstraints(sized.clearAndSetSemantics { }.clip(shape)) {
        val compact = maxWidth < 104.dp
        val model: Any? = when {
            coverPath.isNullOrBlank() -> null
            coverPath.startsWith("content:") || coverPath.startsWith("file:") ||
                coverPath.startsWith("http") -> coverPath
            else -> File(coverPath)
        }
        FallbackCover(title = title, compact = compact, modifier = Modifier.fillMaxSize())
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (framed) CoverFinish(isPortraitBook = isPortraitBook)
    }
}

/** Subtle physical spine crease (for portrait books) and a fine 0.5dp rim. */
@Composable
private fun CoverFinish(
    isPortraitBook: Boolean,
    modifier: Modifier = Modifier,
) {
    val dark = LocalAppDarkTheme.current
    val edge = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.12f)
    Box(modifier.fillMaxSize()) {
        if (isPortraitBook) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color.Black.copy(alpha = 0.20f),
                            0.025f to Color.White.copy(alpha = 0.16f),
                            0.045f to Color.Black.copy(alpha = 0.06f),
                            0.08f to Color.Transparent,
                        ),
                    ),
            )
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                val stroke = 0.5.dp.toPx()
                drawRect(
                    edge,
                    Offset(stroke / 2, stroke / 2),
                    androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
                )
            },
        )
    }
}

internal fun extractCoverInitial(title: String): String? =
    title.trim().firstOrNull { it.isLetterOrDigit() }?.toString()

@Composable
private fun FallbackCover(title: String, compact: Boolean, modifier: Modifier = Modifier) {
    val base = CoverPalette[(title.hashCode() and Int.MAX_VALUE) % CoverPalette.size]
    val accentBar = lerp(base, Color.White, 0.55f)
    Box(modifier.background(base)) {
        if (compact) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = extractCoverInitial(title)
                        ?: stringResource(R.string.cover_fallback_character),
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Serif,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.Top,
            ) {
                Box(
                    Modifier
                        .width(20.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(accentBar.copy(alpha = 0.85f)),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = title,
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Serif,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Filmic blurred-artwork atmospheric backdrop for full-screen players.
 * Uses real Gaussian-blurred cover photography on Android 12+ (API 31+) and falls back to a
 * smooth cover-accent studio wash on older API levels.
 */
@Composable
fun AmbientBackground(
    coverPath: String?,
    title: String,
    modifier: Modifier = Modifier,
    scrim: Color = Color.Black.copy(alpha = 0.30f),
) {
    val fallback = CoverPalette[(title.hashCode() and Int.MAX_VALUE) % CoverPalette.size]
    val accent by animateColorAsState(
        targetValue = rememberCoverAccent(coverPath, fallback = fallback),
        animationSpec = tween(550),
        label = "playerCoverAccent",
    )
    val base = Color(0xFF0E0F12)
    val model: Any? = when {
        coverPath.isNullOrBlank() -> null
        coverPath.startsWith("content:") || coverPath.startsWith("file:") ||
            coverPath.startsWith("http") -> coverPath
        else -> File(coverPath)
    }
    Box(
        modifier.background(
            Brush.verticalGradient(
                0f to lerp(base, accent, 0.42f),
                0.50f to lerp(base, accent, 0.22f),
                1f to lerp(base, accent, 0.06f),
            ),
        ),
    ) {
        if (model != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.24f
                        scaleY = 1.24f
                        alpha = 0.72f
                    }
                    .blur(56.dp),
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xFF0A0B0E).copy(alpha = 0.34f),
                        0.46f to Color(0xFF0A0B0E).copy(alpha = 0.48f),
                        1f to Color(0xFF0A0B0E).copy(alpha = 0.84f),
                    ),
                ),
        )
        Box(Modifier.fillMaxSize().background(scrim.copy(alpha = (scrim.alpha * 0.45f).coerceIn(0f, 0.4f))))
    }
}

/**
 * The single card container for the app. Replaces the hand-rolled
 * `Surface(border = …)` blocks that had drifted apart across screens.
 */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.medium,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    /** Only things that genuinely float (sheets, the mini player, snack-like overlays) cast one. */
    floating: Boolean = false,
    content: @Composable () -> Unit,
) {
    // Layering by surface step rather than by shadow: a page where every card is lifted has no
    // hierarchy at all, just a pile of floating boxes.
    val shadow = if (floating) 8.dp else 0.dp
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = shadow,
            content = content,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = shadow,
            content = content,
        )
    }
}

/** Clean native underline tab for shelf, catalog, and stats filters. */
@Composable
fun TxChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraSmall,
        color = Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.heightIn(min = 44.dp).semantics { this.selected = selected },
    ) {
        Box(Modifier.padding(horizontal = 6.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .width(20.dp)
                        .height(2.2.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface),
                )
            }
        }
    }
}

/**
 * Skip intro/outro (seconds) editor, shared by the book-detail menu and the
 * full player so both surfaces stay in sync. Values are clamped to 0–300s.
 */
@Composable
fun SkipOffsetsDialog(
    initialIntroMs: Long,
    initialOutroMs: Long,
    onDismiss: () -> Unit,
    onSave: (skipIntroMs: Long, skipOutroMs: Long) -> Unit,
) {
    var introSeconds by remember { mutableStateOf((initialIntroMs / 1_000L).toString()) }
    var outroSeconds by remember { mutableStateOf((initialOutroMs / 1_000L).toString()) }
    val intro = introSeconds.toLongOrNull()
    val outro = outroSeconds.toLongOrNull()
    val introValid = intro != null && intro in 0L..300L
    val outroValid = outro != null && outro in 0L..300L
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.skip_intro_outro)) },
        text = {
            Column {
                OutlinedTextField(
                    value = introSeconds,
                    onValueChange = { value ->
                        if (value.all(Char::isDigit)) introSeconds = value
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.skip_intro_seconds)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = introSeconds.isNotEmpty() && !introValid,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = outroSeconds,
                    onValueChange = { value ->
                        if (value.all(Char::isDigit)) outroSeconds = value
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.skip_outro_seconds)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = outroSeconds.isNotEmpty() && !outroValid,
                )
                if ((!introValid && introSeconds.isNotEmpty()) ||
                    (!outroValid && outroSeconds.isNotEmpty())
                ) {
                    Text(
                        stringResource(R.string.skip_seconds_range),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = introValid && outroValid,
                onClick = {
                    onSave(checkNotNull(intro) * 1_000L, checkNotNull(outro) * 1_000L)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private fun Color.lighten(amount: Float): Color = Color(
    red = red + (1f - red) * amount,
    green = green + (1f - green) * amount,
    blue = blue + (1f - blue) * amount,
    alpha = alpha,
)

private fun Color.darken(amount: Float): Color = Color(
    red = red * (1f - amount),
    green = green * (1f - amount),
    blue = blue * (1f - amount),
    alpha = alpha,
)

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatProgressLabel(positionMs: Long, durationMs: Long): String {
    return "${formatDuration(positionMs)} / ${formatDuration(durationMs)}"
}

/**
 * The one empty-state look for the whole app: a tinted icon disc, a title, a muted
 * body line, and an optional action. Previously every screen hand-rolled its own
 * and the icon blocks had drifted to 96/42/30dp.
 */
@Composable
fun EmptyState(
    @Suppress("UNUSED_PARAMETER") icon: ImageVector,
    title: String,
    body: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            action()
        }
    }
}

/**
 * Shared shelf/catalogue grid tile: portrait cover + two-line title slot + one-line
 * subtitle slot. Reserving both text lines keeps tile heights identical whether or
 * not the title wraps, so rows never jiggle between the shelf and online pages.
 */
@Composable
fun BookGridTile(
    title: String,
    coverPath: String?,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    framed: Boolean = true,
    /** Small coloured tag rendered before [subtitle], e.g. 在线. */
    subtitleTag: String? = null,
    titleStyle: TextStyle = BookType.title,
    coverElevation: Dp = 3.dp,
    /** Optional per-book cover-coloured progress line rendered cleanly below the author line. */
    progressFraction: Float? = null,
    progressColor: Color = MaterialTheme.colorScheme.primary,
    progressLabel: String? = null,
    highlightProgressLabel: Boolean = false,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val coverShape = bookCoverShape(CoverCorner.Grid)
    Column(
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .shadow(
                    elevation = if (LocalAppDarkTheme.current) 0.dp else coverElevation,
                    shape = coverShape,
                    ambientColor = Color.Black.copy(alpha = 0.24f),
                    spotColor = Color.Black.copy(alpha = 0.20f),
                )
                .clip(coverShape),
        ) {
            BookCover(
                title = title,
                coverPath = coverPath,
                modifier = Modifier.fillMaxWidth(),
                ratio = COVER_RATIO_PORTRAIT,
                corner = CoverCorner.Grid,
                framed = framed,
            )
            if (overlay != null) overlay()
        }
        Spacer(Modifier.height(9.dp))
        Text(
            title,
            style = titleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (subtitleTag != null) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        subtitleTag,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (progressFraction != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .weight(1f)
                        .height(2.5.dp)
                        .clip(CircleShape),
                    color = progressColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                if (!progressLabel.isNullOrBlank()) {
                    Text(
                        text = progressLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        fontWeight = if (highlightProgressLabel) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (highlightProgressLabel) progressColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Cards a long list (chapters, bookmarks) instead of letting rows float on the
 * background with hand-drawn dividers: rows keep their own layout, but the outer
 * card, the row padding and the inset dividers come from one place.
 */
@Composable
fun ListSectionCard(
    rowCount: Int,
    modifier: Modifier = Modifier,
    dividerStartIndent: Dp = 50.dp,
    rowContent: @Composable (index: Int) -> Unit,
) {
    SectionCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            for (index in 0 until rowCount) {
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = dividerStartIndent),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                    )
                }
                rowContent(index)
            }
        }
    }
}

/** 887289 -> "88.7"; values under 10k keep the raw count. */
fun formatWordCount(count: Long): String {
    if (count < 10_000L) return count.toString()
    val wan = count / 10_000.0
    return if (wan >= 100) "%d".format(wan.toLong()) else "%.1f".format(wan)
}

/**
 * Circular play affordance laid on top of cover art. Tapping it starts playback directly instead
 * of routing through the book page, which is the one-tap path a shelf is for.
 */
@Composable
fun CoverPlayButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    size: Dp = 28.dp,
    contentDescription: String? = null,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.68f),
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.32f)),
        shadowElevation = 4.dp,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(size * 0.58f),
            )
        }
    }
}

/**
 * Cover-shaped placeholder with a travelling sheen, used while a network list is still loading so
 * the online page shows its layout instead of an empty screen.
 */
@Composable
fun ShimmerTile(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerSweep",
    )
    val base = MaterialTheme.colorScheme.surfaceVariant
    val sheen = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(COVER_RATIO_PORTRAIT)
                .clip(RoundedCornerShape(CoverCorner.Grid))
                .background(
                    Brush.linearGradient(
                        colors = listOf(base, sheen, base),
                        start = Offset(progress * 600f - 300f, 0f),
                        end = Offset(progress * 600f, 300f),
                    ),
                ),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .height(12.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(base),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.5f)
                .height(10.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(base),
        )
    }
}

/**
 * Compact search field, 46dp tall.
 *
 * Material's text field has a 56dp minimum and lays its text out against that; forcing a smaller
 * height on it clips the glyphs (Chinese loses its bottom edge first). Building the row by hand
 * keeps full control of the height without touching the text layout.
 */
@Composable
fun TxSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    searchEnabled: Boolean = true,
    clearContentDescription: String? = null,
    searchContentDescription: String? = null,
    focusRequester: FocusRequester? = null,
    shape: Shape = RoundedCornerShape(12.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier.heightIn(min = 44.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                AppIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = if (onSearch != null) {
                        KeyboardOptions(imeAction = ImeAction.Search)
                    } else {
                        KeyboardOptions.Default
                    },
                    keyboardActions = if (onSearch != null) {
                        KeyboardActions(onSearch = { if (searchEnabled) onSearch() })
                    } else {
                        KeyboardActions.Default
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = placeholder }
                        .let { if (focusRequester != null) it.focusRequester(focusRequester) else it },
                )
            }
            if (value.isNotEmpty() && onClear != null) {
                IconButton(onClick = onClear, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = clearContentDescription,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            if (onSearch != null && value.isNotBlank()) {
                val active = searchEnabled && value.isNotBlank()
                IconButton(
                    onClick = { if (active) onSearch() },
                    enabled = active,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = searchContentDescription,
                        tint = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
