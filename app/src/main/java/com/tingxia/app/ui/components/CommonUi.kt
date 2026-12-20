package com.tingxia.app.ui.components

import android.os.Build
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tingxia.app.R
import com.tingxia.app.ui.designsystem.TxFloatingSheet
import com.tingxia.app.ui.designsystem.TxFloatingSheetHeader
import com.tingxia.app.ui.designsystem.TxPillAction
import com.tingxia.app.ui.designsystem.TxStepper
import com.tingxia.app.ui.designsystem.animateTxColor
import com.tingxia.app.ui.designsystem.rememberAnimationsEnabled
import com.tingxia.app.ui.designsystem.txSheetRaisedSurfaceColor
import com.tingxia.app.ui.designsystem.txSplicedItemShape
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_PORTRAIT
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.CoverPalette
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.cardBorderColor
import com.tingxia.app.ui.theme.cardSurfaceColor
import com.tingxia.app.ui.theme.rememberCoverAccent
import java.io.File
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow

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
    val shape = RoundedCornerShape(corner)
    val sized = if (size != null) {
        modifier.width(size).height(size / ratio)
    } else {
        modifier.aspectRatio(ratio)
    }
    BoxWithConstraints(sized.clearAndSetSemantics { }.clip(shape)) {
        val compact = maxWidth < 68.dp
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
        if (framed) CoverFinish(corner = corner)
    }
}

/** Subtle 0.5dp optical inset rim for pure-audio square artwork (zero book-spine crease). */
@Composable
private fun CoverFinish(
    corner: Dp,
    modifier: Modifier = Modifier,
) {
    val dark = LocalAppDarkTheme.current
    val edge = if (dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.065f)
    Box(
        modifier.fillMaxSize().drawBehind {
            val stroke = 0.5.dp.toPx()
            val r = corner.toPx()
            drawRoundRect(
                color = edge,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = androidx.compose.ui.geometry.Size(
                    (size.width - stroke).coerceAtLeast(0f),
                    (size.height - stroke).coerceAtLeast(0f),
                ),
                cornerRadius = CornerRadius(r, r),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
            )
        },
    )
}

internal fun extractCoverInitial(title: String): String? =
    title.trim().firstOrNull { it.isLetterOrDigit() }?.toString()

@Composable
private fun FallbackCover(title: String, compact: Boolean, modifier: Modifier = Modifier) {
    val base = CoverPalette[(title.hashCode() and Int.MAX_VALUE) % CoverPalette.size]
    val topTone = lerp(base, Color.White, 0.08f)
    val bottomTone = lerp(base, Color.Black, 0.14f)
    val accentBar = lerp(base, Color.White, 0.62f)
    Box(
        modifier.background(
            Brush.verticalGradient(
                0f to topTone,
                0.55f to base,
                1f to bottomTone,
            ),
        ),
    ) {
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
            // Subtle fine-press inner monograph frame
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(7.dp)
                    .drawBehind {
                        val stroke = 0.6.dp.toPx()
                        drawRect(
                            color = Color.White.copy(alpha = 0.16f),
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = androidx.compose.ui.geometry.Size(
                                (size.width - stroke).coerceAtLeast(0f),
                                (size.height - stroke).coerceAtLeast(0f),
                            ),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
                        )
                    },
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 13.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Box(
                        Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(accentBar.copy(alpha = 0.72f)),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = title,
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Serif,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth(0.32f)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.22f)),
                )
            }
        }
    }
}

/**
 * Filmic blurred-artwork atmospheric backdrop for full-screen players.
 * Extracts the dominant cover palette into a deep velvety gradient and layers real
 * Gaussian-blurred cover photography on Android 12+ (API 31+) with a subtle legibility scrim.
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
    val context = LocalContext.current
    val blurredRequest = remember(model, context) {
        model?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(128)
                .crossfade(true)
                .build()
        }
    }
    val baseBrush = Brush.verticalGradient(
        0f to lerp(base, accent, 0.56f),
        0.46f to lerp(base, accent, 0.30f),
        0.82f to lerp(base, accent, 0.14f),
        1f to lerp(base, accent, 0.08f),
    )
    Box(modifier.background(baseBrush)) {
        if (blurredRequest != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AsyncImage(
                model = blurredRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.26f
                        scaleY = 1.26f
                        alpha = 0.74f
                    }
                    .blur(56.dp),
            )
        }
        val veilBrush = Brush.verticalGradient(
            0f to Color(0xFF0A0B0E).copy(alpha = 0.28f),
            0.46f to Color(0xFF0A0B0E).copy(alpha = 0.46f),
            0.78f to Color(0xFF0A0B0E).copy(alpha = 0.72f),
            1f to Color(0xFF0A0B0E).copy(alpha = 0.84f),
        )
        Box(Modifier.fillMaxSize().background(veilBrush))
        if (scrim.alpha > 0f) {
            Box(Modifier.fillMaxSize().background(scrim.copy(alpha = (scrim.alpha * 0.40f).coerceIn(0f, 0.36f))))
        }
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
    color: Color = cardSurfaceColor(),
    /** Only things that genuinely float (sheets, the mini player, snack-like overlays) cast one. */
    floating: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shadow = if (floating) 8.dp else 0.dp
    val border = BorderStroke(0.5.dp, cardBorderColor())
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = border,
            shadowElevation = shadow,
            content = content,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = border,
            shadowElevation = shadow,
            content = content,
        )
    }
}

/** Bare typographic filter tab (pure weight + ink contrast, zero pill box or underline noise). */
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
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
        modifier = modifier.height(38.dp).semantics { this.selected = selected },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/**
 * Floating Liquid Glass intro/outro skip editor, shared by the book-detail menu and the full
 * player so both surfaces stay in sync. Shows a live visual timeline preview when [durationMs] is
 * known and uses hold-accelerated spliced steppers clamped to 0..300s.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkipOffsetsDialog(
    initialIntroMs: Long,
    initialOutroMs: Long,
    onDismiss: () -> Unit,
    onSave: (skipIntroMs: Long, skipOutroMs: Long) -> Unit,
    durationMs: Long = 0L,
    onApplyRecommendedSkip: (() -> Unit)? = null,
) {
    var introSec by remember(initialIntroMs) {
        mutableIntStateOf((initialIntroMs / 1_000L).toInt().coerceIn(0, 300))
    }
    var outroSec by remember(initialOutroMs) {
        mutableIntStateOf((initialOutroMs / 1_000L).toInt().coerceIn(0, 300))
    }
    val tooLong = durationMs > 0L && (introSec + outroSec) * 1_000L >= durationMs

    TxFloatingSheet(
        onDismiss = onDismiss,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        val scheme = MaterialTheme.colorScheme
        TxFloatingSheetHeader(
            title = stringResource(R.string.skip_intro_outro),
            supporting = "对本书所有章节生效（0–300 秒）",
            onDismiss = dismiss,
        )

        if (durationMs > 0L) {
            SkipTimelinePreview(
                durationMs = durationMs,
                introSec = introSec,
                outroSec = outroSec,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            SkipStepperRow(
                label = stringResource(R.string.skip_intro_seconds),
                seconds = introSec,
                index = 0,
                total = 2,
                onValue = { introSec = it },
            )
            SkipStepperRow(
                label = stringResource(R.string.skip_outro_seconds),
                seconds = outroSec,
                index = 1,
                total = 2,
                onValue = { outroSec = it },
            )
        }

        if (tooLong) {
            Text(
                text = "跳过时长已超过当前章节总长度，播放时将自动忽略片尾跳过。",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TxPillAction(
                label = "归零",
                enabled = introSec > 0 || outroSec > 0,
                containerColor = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurface,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                onClick = {
                    introSec = 0
                    outroSec = 0
                },
            )
            if (onApplyRecommendedSkip != null) {
                TxPillAction(
                    label = "官方推荐",
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    onClick = {
                        dismiss()
                        onApplyRecommendedSkip()
                    },
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel))
            }
            TxPillAction(
                label = stringResource(R.string.save),
                containerColor = scheme.primary,
                contentColor = scheme.onPrimary,
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                onClick = {
                    onSave(introSec * 1_000L, outroSec * 1_000L)
                    dismiss()
                },
            )
        }
    }
}

@Composable
private fun SkipTimelinePreview(
    durationMs: Long,
    introSec: Int,
    outroSec: Int,
) {
    val scheme = MaterialTheme.colorScheme
    val totalSec = (durationMs / 1_000f).coerceAtLeast(1f)
    val tooLong = (introSec + outroSec) * 1_000L >= durationMs
    val introFrac = if (tooLong) 0f else (introSec / totalSec).coerceIn(0f, 1f)
    val outroFrac = if (tooLong) 0f else (outroSec / totalSec).coerceIn(0f, 1f - introFrac)
    val introColor = animateTxColor(if (introSec > 0) scheme.primary else scheme.onSurfaceVariant, "skipIntro")
    val outroColor = animateTxColor(if (outroSec > 0) scheme.primary else scheme.onSurfaceVariant, "skipOutro")
    val barColor = animateTxColor(if (tooLong) scheme.errorContainer else scheme.primary, "skipBar")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(txSheetRaisedSurfaceColor())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            val skipColor = scheme.outlineVariant.copy(alpha = 0.72f)
            drawRoundRect(color = barColor, cornerRadius = radius)
            if (introFrac > 0f) {
                val w = (size.width * introFrac).coerceAtLeast(6.dp.toPx())
                drawRoundRect(
                    color = skipColor,
                    topLeft = Offset.Zero,
                    size = Size(w, size.height),
                    cornerRadius = radius,
                )
            }
            if (outroFrac > 0f) {
                val w = (size.width * outroFrac).coerceAtLeast(6.dp.toPx())
                drawRoundRect(
                    color = skipColor,
                    topLeft = Offset(size.width - w, 0f),
                    size = Size(w, size.height),
                    cornerRadius = radius,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "片头 ${formatDuration(introSec * 1_000L)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = introColor,
            )
            Text(
                text = formatDuration(durationMs),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = "片尾 ${formatDuration(outroSec * 1_000L)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = outroColor,
            )
        }
    }
}

@Composable
private fun SkipStepperRow(
    label: String,
    seconds: Int,
    index: Int,
    total: Int,
    onValue: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(txSplicedItemShape(index, total))
            .background(txSheetRaisedSurfaceColor())
            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        TxStepper(
            value = seconds,
            range = 0..300,
            onValue = onValue,
            text = "${seconds}秒",
            name = label,
        )
    }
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
    coverElevation: Dp = 2.dp,
    coverRatio: Float = COVER_RATIO_PORTRAIT,
    /** Optional per-book cover-coloured progress line rendered cleanly below the author line. */
    progressFraction: Float? = null,
    progressColor: Color = MaterialTheme.colorScheme.primary,
    progressLabel: String? = null,
    highlightProgressLabel: Boolean = false,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val coverShape = RoundedCornerShape(CoverCorner.Grid)
    val isDark = LocalAppDarkTheme.current
    val coverAccent = if (isDark) MaterialTheme.colorScheme.primary else rememberCoverAccent(coverPath)
    val resolvedElevation = if (coverElevation <= 0.dp) 0.dp else if (isDark) 8.dp else 6.dp
    Column(
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .shadow(
                    elevation = resolvedElevation,
                    shape = coverShape,
                    ambientColor = if (isDark) Color.Black.copy(alpha = 0.45f) else coverAccent.copy(alpha = 0.16f),
                    spotColor = if (isDark) Color.Black.copy(alpha = 0.55f) else coverAccent.copy(alpha = 0.24f),
                )
                .clip(coverShape),
        ) {
            BookCover(
                title = title,
                coverPath = coverPath,
                modifier = Modifier.fillMaxWidth(),
                ratio = coverRatio,
                corner = CoverCorner.Grid,
                framed = framed,
            )
            if (overlay != null) overlay()
        }
        Spacer(Modifier.height(9.dp))
        Text(
            title,
            style = titleStyle.copy(letterSpacing = (-0.2).sp),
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
                val clamped = progressFraction.coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    if (clamped > 0.005f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(clamped)
                                .clip(CircleShape)
                                .background(progressColor),
                        )
                    }
                }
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
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    rowContent: @Composable (index: Int) -> Unit,
) {
    SectionCard(modifier = modifier.fillMaxWidth(), color = color) {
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
                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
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
    val animated = rememberAnimationsEnabled()
    val base = MaterialTheme.colorScheme.surfaceVariant
    val sheen = MaterialTheme.colorScheme.surfaceContainerHighest
    val coverBg = if (animated) {
        val transition = rememberInfiniteTransition(label = "shimmer")
        val progress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
            label = "shimmerSweep",
        )
        Modifier.background(
            Brush.linearGradient(
                colors = listOf(base, sheen, base),
                start = Offset(progress * 600f - 300f, 0f),
                end = Offset(progress * 600f, 300f),
            ),
        )
    } else {
        Modifier.background(base)
    }
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(COVER_RATIO_PORTRAIT)
                .clip(RoundedCornerShape(CoverCorner.Grid))
                .then(coverBg),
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
    shape: Shape = RoundedCornerShape(11.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    val isDark = LocalAppDarkTheme.current
    val rimColor = if (isDark) {
        Color.White.copy(alpha = 0.07f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }
    Surface(
        shape = shape,
        color = containerColor,
        border = BorderStroke(0.5.dp, rimColor),
        modifier = modifier.heightIn(min = 40.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 13.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                AppIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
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
                        Icons.Rounded.Close,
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
                        Icons.AutoMirrored.Rounded.ArrowForward,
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
