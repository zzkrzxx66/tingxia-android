package com.tingxia.app.ui.chapters

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingxia.app.R
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.designsystem.TxCheckCircle
import com.tingxia.app.ui.designsystem.TxMediaHairlineDivider
import com.tingxia.app.ui.designsystem.TxProgressBar
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.components.AppIcons

/**
 * One chapter row, shared by the book-detail list and the player's chapter picker.
 *
 * Leading indices are rendered as clean 3-digit tabular numerals on canvas (or a cover-accent
 * equalizer wave / spinner for the live chapter), replacing boxy grey number tiles.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChapterRow(
    chapter: Chapter,
    isCurrent: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPlaying: Boolean = false,
    progressFraction: Float? = null,
    /** True while the player is loading this chapter, so the row spins instead of lying still. */
    loading: Boolean = false,
    showCacheAction: Boolean = false,
    cacheInProgress: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    accent: Color = MaterialTheme.colorScheme.primary,
    onCacheClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    confirmCacheDelete: Boolean = true,
) {
    var confirmDelete by remember(chapter.id) { mutableStateOf(false) }
    if (confirmCacheDelete && confirmDelete) com.tingxia.app.ui.components.DeleteDownloadsDialog(1,
        onConfirm = { confirmDelete = false; onCacheClick?.invoke() }, onDismiss = { confirmDelete = false })
    val dark = LocalAppDarkTheme.current
    val completed = chapter.completionState == 2
    val inProgress = chapter.completionState == 1 || (isCurrent && isPlaying && !completed)
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(
                    when {
                        selected -> MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.10f else 0.055f)
                        isCurrent -> accent.copy(alpha = if (dark) 0.12f else 0.065f)
                        else -> Color.Transparent
                    },
                )
                .combinedClickable(
                    enabled = enabled,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
                .padding(vertical = 11.dp, horizontal = if (isCurrent || selected) 10.dp else 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectionMode) {
                    TxCheckCircle(checked = selected, onCheckedChange = { onClick() })
                    Spacer(Modifier.width(10.dp))
                } else {
                    ChapterIndexSlot(
                        number = chapter.index + 1,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && isPlaying,
                        loading = isCurrent && loading,
                        inProgress = inProgress,
                        completed = completed,
                        accent = accent,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        chapter.displayTitle,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp),
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            isCurrent -> accent
                            completed -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f)
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (chapter.durationMs > 0) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            formatDuration(chapter.durationMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showCacheAction && !chapter.remoteItemId.isNullOrBlank() && !selectionMode) {
                    Spacer(Modifier.width(4.dp))
                    if (cacheInProgress) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = accent,
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (chapter.isCached && confirmCacheDelete) {
                                    confirmDelete = true
                                } else {
                                    onCacheClick?.invoke()
                                }
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                if (chapter.isCached) AppIcons.DownloadDone else AppIcons.Download,
                                contentDescription = stringResource(
                                    if (chapter.isCached) R.string.delete_chapter_download else R.string.download_chapter,
                                ),
                                tint = if (chapter.isCached) accent
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                if (!selectionMode && (completed || (inProgress && !isCurrent))) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (completed) AppIcons.CheckCircleThin else AppIcons.ProgressArc,
                        contentDescription = stringResource(
                            if (completed) R.string.filter_completed else R.string.filter_in_progress,
                        ),
                        tint = if (completed) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            // Only the live chapter can show a real percentage.
            progressFraction?.takeIf { isCurrent && it > 0f }?.let { fraction ->
                Spacer(Modifier.height(7.dp))
                TxProgressBar(
                    progress = fraction.coerceIn(0f, 1f),
                    color = accent,
                    trackColor = accent.copy(alpha = 0.16f),
                    height = 2.5.dp,
                )
            }
        }
        if (!isCurrent && !selected) {
            TxMediaHairlineDivider(
                startIndent = if (selectionMode) 36.dp else 46.dp,
                endIndent = 4.dp,
            )
        }
    }
}

@Composable
private fun ChapterIndexSlot(
    number: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    loading: Boolean,
    inProgress: Boolean,
    completed: Boolean,
    accent: Color,
) {
    Box(
        modifier = Modifier
            .widthIn(min = 32.dp)
            .height(22.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (isCurrent) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = accent,
                    trackColor = accent.copy(alpha = 0.25f),
                    strokeCap = StrokeCap.Round,
                )
            } else {
                EqualizerWave(
                    animate = isPlaying,
                    color = accent,
                )
            }
        } else {
            Text(
                text = "%03d".format(number),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    fontWeight = if (inProgress) FontWeight.SemiBold else FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                softWrap = false,
                color = when {
                    inProgress -> accent
                    completed -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun EqualizerWave(
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    color: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val bar1: State<Float>?
    val bar2: State<Float>?
    val bar3: State<Float>?
    if (animate) {
        val infiniteTransition = rememberInfiniteTransition(label = "equalizer")
        bar1 = infiniteTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(420, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar1",
        )
        bar2 = infiniteTransition.animateFloat(
            initialValue = 0.85f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(350, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar2",
        )
        bar3 = infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar3",
        )
    } else {
        bar1 = null
        bar2 = null
        bar3 = null
    }
    Canvas(modifier = modifier.size(16.dp)) {
        val gap = 2.dp.toPx()
        val barWidth = ((size.width - gap * 2f) / 3f).coerceAtLeast(1f)
        val radius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        val values = floatArrayOf(
            bar1?.value ?: 0.42f,
            bar2?.value ?: 0.82f,
            bar3?.value ?: 0.55f,
        )
        for (i in 0..2) {
            val barHeight = (size.height * values[i]).coerceAtLeast(barWidth)
            val left = i * (barWidth + gap)
            val top = size.height - barHeight
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = radius,
            )
        }
    }
}
