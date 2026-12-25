package com.tingxia.app.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingxia.app.R
import com.tingxia.app.data.remote.FqChapterTimeline
import com.tingxia.app.player.SeekOffsets
import com.tingxia.app.ui.components.ReadAlongList
import com.tingxia.app.ui.components.activeSentenceIndex
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.components.rememberReadAlongRanges
import com.tingxia.app.ui.designsystem.TxProgressBar
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import com.tingxia.app.ui.components.AppIcons

/**
 * The player's second page: luminous floating synced transcript over the frosted cover atmosphere.
 *
 * Adapts seamlessly to Light (pearl-white veil + deep studio ink) and Dark/OLED themes.
 */
@Composable
fun PlayerTextPage(
    timeline: FqChapterTimeline?,
    loading: Boolean,
    error: String?,
    chapterTitle: String,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    playbackPositionMs: Long = positionMs,
    onSeekBy: (Long) -> Unit = {},
    fontSize: Float = 17f,
    onFontSizeChange: (Float) -> Unit = {},
    onRetry: () -> Unit = {},
    speed: Float = 1f,
    seekBackwardSeconds: Int = SeekOffsets.DEFAULT_BACKWARD_SECONDS,
    seekForwardSeconds: Int = SeekOffsets.DEFAULT_FORWARD_SECONDS,
) {
    val isDark = LocalAppDarkTheme.current
    val primaryInk = if (isDark) Color(0xFFF4F5F7) else Color(0xFF111214)
    val secondaryInk = if (isDark) Color(0xFF9EA4B0) else Color(0xFF6B717D)
    val tertiaryInk = if (isDark) Color(0xFF6E7480) else Color(0xFF9CA2AE)
    val trackBg = if (isDark) Color.White.copy(alpha = 0.16f) else Color(0xFF111214).copy(alpha = 0.10f)
    val highlightInk = primaryInk

    var follow by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val ranges = rememberReadAlongRanges(timeline)
    val synced = timeline?.synced == true

    val smoothPosition = rememberSmoothPositionMs(targetMs = positionMs, animate = isPlaying && synced)
    val activeSentence by remember(timeline, synced) {
        derivedStateOf {
            val sentences = timeline?.sentences ?: return@derivedStateOf -1
            if (!synced) -1 else activeSentenceIndex(sentences, smoothPosition.value.toLong())
        }
    }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) follow = false
        }
    }
    LaunchedEffect(timeline) { follow = true; listState.scrollToItem(0) }
    LaunchedEffect(activeSentence, follow) {
        if (!follow || activeSentence < 0) return@LaunchedEffect
        val paragraph = timeline?.sentences?.getOrNull(activeSentence)?.spans?.firstOrNull()?.paragraph
            ?: return@LaunchedEffect
        val offset = -(listState.layoutInfo.viewportSize.height * 0.35f).toInt()
        runCatching { listState.animateScrollToItem(paragraph.coerceAtLeast(0), offset) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(if (synced) R.string.chapter_text_synced else R.string.chapter_text_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (synced) primaryInk else tertiaryInk,
                )
                Text(
                    text = timeline?.title?.takeIf { it.isNotBlank() } ?: chapterTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (synced) {
                IconButton(onClick = { follow = !follow }) {
                    Icon(
                        AppIcons.LocateCurrent,
                        contentDescription = stringResource(
                            if (follow) R.string.chapter_text_following else R.string.chapter_text_follow,
                        ),
                        tint = if (follow) primaryInk else secondaryInk,
                    )
                }
            }
            IconButton(
                onClick = { onFontSizeChange((fontSize - 1f).coerceAtLeast(12f)) },
                enabled = fontSize > 12f,
            ) {
                Icon(
                    Icons.Rounded.TextDecrease,
                    contentDescription = stringResource(R.string.chapter_text_font_smaller),
                    tint = if (fontSize > 12f) secondaryInk else tertiaryInk.copy(alpha = 0.4f),
                )
            }
            IconButton(
                onClick = { onFontSizeChange((fontSize + 1f).coerceAtMost(26f)) },
                enabled = fontSize < 26f,
            ) {
                Icon(
                    Icons.Rounded.TextIncrease,
                    contentDescription = stringResource(R.string.chapter_text_font_larger),
                    tint = if (fontSize < 26f) secondaryInk else tertiaryInk.copy(alpha = 0.4f),
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = primaryInk,
                    )
                    Spacer(Modifier.size(12.dp))
                    Text(
                        stringResource(R.string.chapter_text_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryInk,
                    )
                }
                error != null -> Column(Modifier.padding(horizontal = 24.dp, vertical = 32.dp)) {
                    Text(error, color = secondaryInk)
                    TextButton(onClick = onRetry) {
                        Text(stringResource(R.string.retry), color = primaryInk)
                    }
                }
                timeline == null || timeline.paragraphs.isEmpty() -> Text(
                    stringResource(R.string.chapter_text_missing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryInk,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 48.dp),
                )
                else -> ReadAlongList(
                    timeline = timeline,
                    ranges = ranges,
                    activeSentence = activeSentence,
                    fontSize = fontSize,
                    modifier = Modifier
                        .fillMaxSize()
                        .transcriptEdgeFade(),
                    listState = listState,
                    dimInactive = synced,
                    onColor = primaryInk,
                    highlightColor = highlightInk,
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp),
                    onTapSentence = if (!synced) {
                        null
                    } else {
                        { index ->
                            timeline.sentences.getOrNull(index)?.let { onSeek(it.startMs) }
                            follow = true
                        }
                    },
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !follow && synced && activeSentence >= 0 && !loading && error == null &&
                    timeline?.paragraphs?.isNotEmpty() == true,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = 14.dp),
            ) {
                val pillBg = if (isDark) Color(0xE622252E) else Color(0xEB111214)
                val pillFg = Color(0xFFF6F7FA)
                Surface(
                    onClick = { follow = true },
                    shape = CircleShape,
                    color = pillBg,
                    contentColor = pillFg,
                    border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f)),
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.LocateCurrent,
                            contentDescription = null,
                            tint = pillFg,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "回到当前句",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = pillFg,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Thumb-free slim progress bar + tabular timestamps
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 26.dp, vertical = 4.dp),
        ) {
            if (durationMs > 0L) {
                val chapterFraction = (playbackPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                TxProgressBar(
                    progress = chapterFraction,
                    color = primaryInk,
                    trackColor = trackBg,
                    height = 3.5.dp,
                )
                Spacer(Modifier.height(6.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    formatDuration(playbackPositionMs),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = tertiaryInk,
                    maxLines = 1,
                )
                val effectiveSpeed = speed.coerceAtLeast(0.25f)
                val remainingMs = ((durationMs - playbackPositionMs).coerceAtLeast(0L) / effectiveSpeed).toLong()
                Text(
                    if (durationMs > 0L) "-${formatDuration(remainingMs)}" else "--:--",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = tertiaryInk,
                    maxLines = 1,
                )
            }
        }

        // Bare solid-ink bottom transport glyphs (zero circular backdrop)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onPrev, modifier = Modifier.size(42.dp)) {
                Icon(
                    Icons.Rounded.SkipPrevious,
                    contentDescription = stringResource(R.string.previous_chapter),
                    tint = secondaryInk,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(
                onClick = { onSeekBy(-seekBackwardSeconds * 1_000L) },
                modifier = Modifier.size(48.dp),
            ) {
                SeekStepGlyph(
                    seconds = seekBackwardSeconds,
                    forward = false,
                    tint = primaryInk,
                    contentDescription = "后退 $seekBackwardSeconds 秒",
                )
            }
            IconButton(onClick = onToggle, modifier = Modifier.size(54.dp)) {
                PlayPauseGlyph(
                    isPlaying = isPlaying,
                    tint = primaryInk,
                    size = 34.dp,
                )
            }
            IconButton(
                onClick = { onSeekBy(seekForwardSeconds * 1_000L) },
                modifier = Modifier.size(48.dp),
            ) {
                SeekStepGlyph(
                    seconds = seekForwardSeconds,
                    forward = true,
                    tint = primaryInk,
                    contentDescription = "前进 $seekForwardSeconds 秒",
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(42.dp)) {
                Icon(
                    Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.next_chapter),
                    tint = secondaryInk,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

private fun Modifier.transcriptEdgeFade(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.08f to Color.Black,
                0.88f to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
