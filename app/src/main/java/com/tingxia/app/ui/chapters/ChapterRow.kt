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
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tingxia.app.R
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.ui.components.formatDuration

/**
 * One chapter row, shared by the book-detail list and the player's chapter picker.
 *
 * The leading tile carries three states: unplayed (grey number), in progress (half ring),
 * finished (check). [progressFraction] is only known for the chapter that is actually loaded in
 * the player, so it stays null elsewhere — per-chapter positions are not persisted.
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
    /** True while the player is loading this chapter, so the tile can spin instead of lying still. */
    loading: Boolean = false,
    showCacheAction: Boolean = false,
    cacheInProgress: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onCacheClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    var confirmDelete by remember(chapter.id) { mutableStateOf(false) }
    if (confirmDelete) com.tingxia.app.ui.components.DeleteDownloadsDialog(1,
        onConfirm = { confirmDelete = false; onCacheClick?.invoke() }, onDismiss = { confirmDelete = false })
    val completed = chapter.completionState == 2
    val inProgress = chapter.completionState == 1 || (isCurrent && isPlaying && !completed)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            // The current chapter gets a full-row tint, not just a coloured number tile,
            // so it stays findable while scrolling a long list.
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                    isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    else -> Color.Transparent
                },
            )
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(vertical = 10.dp, horizontal = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onClick() })
                Spacer(Modifier.width(4.dp))
            } else {
                ChapterStateTile(
                    number = chapter.index + 1,
                    isCurrent = isCurrent,
                    isPlaying = isCurrent && isPlaying,
                    loading = isCurrent && loading,
                    inProgress = inProgress,
                    completed = completed,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    chapter.displayTitle,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        isCurrent -> MaterialTheme.colorScheme.primary
                        completed -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (chapter.durationMs > 0) {
                    Text(
                        formatDuration(chapter.durationMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (showCacheAction && !chapter.remoteItemId.isNullOrBlank() && !selectionMode) {
                Spacer(Modifier.width(4.dp))
                if (cacheInProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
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
                            tint = if (chapter.isCached) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            if (!selectionMode && (completed || inProgress)) {
                Icon(
                    if (completed) Icons.Default.CheckCircle else Icons.Default.DonutLarge,
                    contentDescription = stringResource(
                        if (completed) R.string.filter_completed else R.string.filter_in_progress,
                    ),
                    tint = if (completed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        // Only the live chapter can show a real percentage; other in-progress chapters just
        // carry the half-ring tile.
        progressFraction?.takeIf { isCurrent && it > 0f }?.let { fraction ->
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { fraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(MaterialTheme.shapes.extraSmall),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Butt,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun ChapterStateTile(
    number: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    loading: Boolean,
    inProgress: Boolean,
    completed: Boolean,
) {
    Surface(
        color = when {
            isCurrent -> MaterialTheme.colorScheme.primary
            completed -> MaterialTheme.colorScheme.secondaryContainer
            // Started-but-unfinished chapters get their own tile colour; before this they were
            // indistinguishable from never-played ones.
            inProgress -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        shape = MaterialTheme.shapes.extraSmall,
        modifier = Modifier
            .height(34.dp)
            .widthIn(min = 34.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (isCurrent) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.3f),
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                } else {
                    EqualizerWave(
                        animate = isPlaying,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            } else {
                Text(
                    text = "%02d".format(number),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false,
                    color = when {
                        completed -> MaterialTheme.colorScheme.onSecondaryContainer
                        inProgress -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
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
