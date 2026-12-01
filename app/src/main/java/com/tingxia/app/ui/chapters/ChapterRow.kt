package com.tingxia.app.ui.chapters

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.tingxia.app.ui.theme.LocalAppDarkTheme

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
) {
    var confirmDelete by remember(chapter.id) { mutableStateOf(false) }
    if (confirmDelete) com.tingxia.app.ui.components.DeleteDownloadsDialog(1,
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
                        selected -> accent.copy(alpha = if (dark) 0.22f else 0.12f)
                        isCurrent -> accent.copy(alpha = if (dark) 0.16f else 0.08f)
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
                    Checkbox(checked = selected, onCheckedChange = { onClick() })
                    Spacer(Modifier.width(4.dp))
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
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = accent,
                        )
                    } else {
                        IconButton(
                            onClick = { if (chapter.isCached) confirmDelete = true else onCacheClick?.invoke() },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                if (chapter.isCached) Icons.Default.CloudDone else Icons.Default.CloudDownload,
                                contentDescription = stringResource(
                                    if (chapter.isCached) R.string.delete_chapter_download else R.string.download_chapter,
                                ),
                                tint = if (chapter.isCached) accent
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
                if (!selectionMode && (completed || (inProgress && !isCurrent))) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (completed) Icons.Default.CheckCircle else Icons.Default.DonutLarge,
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
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = accent,
                    trackColor = accent.copy(alpha = 0.18f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }
        if (!isCurrent && !selected) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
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
    val heights = if (animate) {
        val infiniteTransition = rememberInfiniteTransition(label = "equalizer")
        val bar1 by infiniteTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(420, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar1",
        )
        val bar2 by infiniteTransition.animateFloat(
            initialValue = 0.85f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(350, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar2",
        )
        val bar3 by infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar3",
        )
        listOf(bar1, bar2, bar3)
    } else {
        listOf(0.42f, 0.82f, 0.55f)
    }
    Row(
        modifier = modifier.size(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        heights.forEach { h ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(h)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color),
            )
        }
    }
}
