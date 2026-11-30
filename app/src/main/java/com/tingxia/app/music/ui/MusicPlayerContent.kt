package com.tingxia.app.music.ui

import androidx.compose.ui.text.font.FontFamily

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.tingxia.app.ui.components.playbackProgressSemantics
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.playback.MusicPlaybackState
import com.tingxia.app.player.PlaybackFeedback
import com.tingxia.app.ui.player.BufferingPill
import com.tingxia.app.ui.player.LoadingRing
import com.tingxia.app.ui.player.PlayPauseGlyph
import com.tingxia.app.ui.player.rememberSmoothPositionMs

@Composable
internal fun MusicPlayerContent(
    viewModel: MusicViewModel,
    state: MusicPlaybackState,
    item: MusicItem,
    liked: Boolean,
    lyrics: Boolean,
    onLyrics: (Boolean) -> Unit,
    lyricFontSize: Int,
    accent: Color,
    sleepActive: Boolean,
    sleepShortLabel: String?,
    sleepAccessibilityLabel: String,
    modifier: Modifier = Modifier,
    onCorrect: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onSource: () -> Unit,
    onSleep: () -> Unit,
    onQueue: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    diagnosticsCopied: Boolean,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
        val containerMaxHeight = maxHeight
        val landscape = maxWidth >= 500.dp && maxWidth > maxHeight
        val compact = landscape || maxHeight < 475.dp || fontScale > 1.25f

        if (landscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1.05f).fillMaxHeight()) {
                    if (lyrics) {
                        MusicLyricsPanel(
                            viewModel = viewModel,
                            lyricFontSize = lyricFontSize,
                            modifier = Modifier.fillMaxSize(),
                            compact = compact,
                            item = item,
                            liked = liked,
                            showIdentityBar = false,
                            onCorrect = onCorrect,
                            onAddToPlaylist = onAddToPlaylist,
                            onOpenSource = onSource,
                            onCopyDiagnostics = onCopyDiagnostics,
                            diagnosticsCopied = diagnosticsCopied,
                        )
                    } else {
                        MusicHeroCoverStage(
                            item = item,
                            isPlaying = state.isPlaying,
                            isPreparing = state.isPreparing,
                            onTapCover = { onLyrics(true) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                MusicTransportConsole(
                    viewModel = viewModel,
                    state = state,
                    item = item,
                    liked = liked,
                    lyricsActive = lyrics,
                    onToggleLyrics = { onLyrics(!lyrics) },
                    showTrackHeader = true,
                    compact = compact,
                    accent = accent,
                    sleepActive = sleepActive,
                    sleepShortLabel = sleepShortLabel,
                    sleepAccessibilityLabel = sleepAccessibilityLabel,
                    onCorrect = onCorrect,
                    onAddToPlaylist = onAddToPlaylist,
                    onSource = onSource,
                    onSleep = onSleep,
                    onQueue = onQueue,
                    onCopyDiagnostics = onCopyDiagnostics,
                    diagnosticsCopied = diagnosticsCopied,
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                )
            }
        } else {
            val pagerState = rememberPagerState(
                initialPage = if (lyrics) 1 else 0,
                pageCount = { 2 },
            )
            val targetPage = if (lyrics) 1 else 0
            LaunchedEffect(targetPage) {
                if (pagerState.currentPage != targetPage) {
                    pagerState.animateScrollToPage(targetPage)
                }
            }
            LaunchedEffect(pagerState.settledPage) {
                val nowLyrics = pagerState.settledPage == 1
                if (nowLyrics != lyrics) onLyrics(nowLyrics)
            }

            Column(modifier = Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    beyondViewportPageCount = 1,
                ) { page ->
                    if (page == 1) {
                        MusicLyricsPanel(
                            viewModel = viewModel,
                            lyricFontSize = lyricFontSize,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = 2.dp),
                            compact = compact,
                            item = item,
                            liked = liked,
                            showIdentityBar = true,
                            onSwitchToCover = { onLyrics(false) },
                            onToggleLike = { viewModel.like(item) },
                            onCorrect = onCorrect,
                            onAddToPlaylist = onAddToPlaylist,
                            onOpenSource = onSource,
                            onCopyDiagnostics = onCopyDiagnostics,
                            diagnosticsCopied = diagnosticsCopied,
                        )
                    } else {
                        MusicHeroCoverStage(
                            item = item,
                            isPlaying = state.isPlaying,
                            isPreparing = state.isPreparing,
                            onTapCover = { onLyrics(true) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                // Subtle pager dots indicate swipeable Cover <-> Lyrics pages.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = if (compact) 4.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(2) { idx ->
                        val activeDot = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .size(width = if (activeDot) 14.dp else 5.dp, height = 5.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (activeDot) 0.78f else 0.26f)),
                        )
                    }
                }

                val controlsMaxHeight = if (lyrics) containerMaxHeight * 0.38f else containerMaxHeight * 0.50f
                MusicTransportConsole(
                    viewModel = viewModel,
                    state = state,
                    item = item,
                    liked = liked,
                    lyricsActive = lyrics,
                    onToggleLyrics = { onLyrics(!lyrics) },
                    showTrackHeader = !lyrics,
                    compact = compact || lyrics,
                    accent = accent,
                    sleepActive = sleepActive,
                    sleepShortLabel = sleepShortLabel,
                    sleepAccessibilityLabel = sleepAccessibilityLabel,
                    onCorrect = onCorrect,
                    onAddToPlaylist = onAddToPlaylist,
                    onSource = onSource,
                    onSleep = onSleep,
                    onQueue = onQueue,
                    onCopyDiagnostics = onCopyDiagnostics,
                    diagnosticsCopied = diagnosticsCopied,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = controlsMaxHeight)
                        .verticalScroll(rememberScrollState()),
                )
            }
        }
    }
}

/**
 * Apple Music-inspired hero album stage:
 * Subtle play/pause motion preserves the cover position and size.
 */
@Composable
private fun MusicHeroCoverStage(
    item: MusicItem,
    isPlaying: Boolean,
    isPreparing: Boolean,
    onTapCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = isPlaying || isPreparing
    val coverScale by animateFloatAsState(
        targetValue = if (active) 1f else 0.90f,
        animationSpec = spring(
            dampingRatio = 0.74f,
            stiffness = 320f,
        ),
        label = "heroCoverScale",
    )
    val shadowDp by animateDpAsState(
        targetValue = if (active) 20.dp else 6.dp,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "heroCoverShadow",
    )

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val artSize = minOf(maxWidth * 0.88f, maxHeight * 0.82f, 340.dp).coerceAtLeast(88.dp)
        val coverShape = RoundedCornerShape(10.dp)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(artSize)
                    .scale(coverScale)
                    .shadow(
                        elevation = shadowDp,
                        shape = coverShape,
                        ambientColor = Color.Black.copy(alpha = 0.72f),
                        spotColor = Color.Black.copy(alpha = 0.72f),
                    )
                    .clip(coverShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTapCover,
                    ),
            ) {
                MusicArt(
                    item = item,
                    corner = 10.dp,
                    heroMode = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            AnimatedVisibility(
                visible = isPreparing,
                enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(160)),
            ) {
                BufferingPill(
                    text = "正在解析音源…",
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MusicTransportConsole(
    viewModel: MusicViewModel,
    state: MusicPlaybackState,
    item: MusicItem,
    liked: Boolean,
    lyricsActive: Boolean,
    onToggleLyrics: () -> Unit,
    showTrackHeader: Boolean,
    compact: Boolean,
    accent: Color,
    sleepActive: Boolean,
    sleepShortLabel: String?,
    sleepAccessibilityLabel: String,
    onCorrect: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onSource: () -> Unit,
    onSleep: () -> Unit,
    onQueue: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    diagnosticsCopied: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    Column(modifier = modifier) {
        AnimatedVisibility(
            visible = showTrackHeader,
            enter = fadeIn(tween(200)) + expandVertically(tween(200)),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(160)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (compact) 8.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = item.title,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 5 })
                                .togetherWith(fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 5 })
                        },
                        label = "musicTitleSwap",
                    ) { title ->
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Serif,
                                fontSize = if (compact) 20.sp else 24.sp,
                                lineHeight = if (compact) 27.sp else 32.sp,
                            ),
                            fontWeight = FontWeight.Normal,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.artist.ifBlank { "未知艺术家" },
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                        fontWeight = FontWeight.Normal,
                        color = Color.White.copy(alpha = 0.60f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleCircleLikeButton(
                        liked = liked,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.like(item)
                        },
                    )
                    MusicPlayerMoreMenuButton(
                        hasMedia = state.hasMedia,
                        diagnosticsCopied = diagnosticsCopied,
                        onOpenMetadata = onCorrect,
                        onAddToPlaylist = onAddToPlaylist,
                        onOpenSource = onSource,
                        onRetrySource = viewModel::retry,
                        onCopyDiagnostics = onCopyDiagnostics,
                    )
                }
            }
        }

        // Apple Music knobless touch-expanding scrub bar
        MusicKnoblessScrubSection(
            positionMs = state.positionMs,
            bufferedMs = state.bufferedMs,
            durationMs = state.durationMs,
            isPlaying = state.isPlaying,
            isPreparing = state.isPreparing,
            onSeek = viewModel::seek,
        )

        Spacer(Modifier.height(if (compact) 6.dp else 14.dp))

        // Frameless sculpted white transport glyphs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeToggleIconButton(
                icon = Icons.Default.Shuffle,
                active = state.shuffleEnabled,
                accentColor = accent,
                contentDescription = if (state.shuffleEnabled) "关闭随机播放" else "开启随机播放",
                onClick = viewModel::shuffle,
            )

            FramelessSkipButton(
                icon = Icons.Default.SkipPrevious,
                enabled = state.canPrevious,
                compact = compact,
                contentDescription = "上一首",
                onClick = viewModel::previous,
            )

            FramelessPrimaryPlayButton(
                isPlaying = state.isPlaying,
                loading = state.isPreparing,
                compact = compact,
                onClick = viewModel::toggle,
            )

            FramelessSkipButton(
                icon = Icons.Default.SkipNext,
                enabled = state.canNext,
                compact = compact,
                contentDescription = "下一首",
                onClick = viewModel::next,
            )

            ModeToggleIconButton(
                icon = if (state.repeatMode == 1) Icons.Default.RepeatOne else Icons.Default.Repeat,
                active = state.repeatMode != 0,
                accentColor = accent,
                contentDescription = "${repeatLabel(state.repeatMode)}，点击切换",
                onClick = viewModel::cycleRepeat,
            )
        }

        state.error?.let { error ->
            Spacer(Modifier.height(8.dp))
            Surface(
                color = Color(0xFF4A1818).copy(alpha = 0.88f),
                border = BorderStroke(0.5.dp, Color(0xFFFFB4AB).copy(alpha = 0.28f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFDAD6),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = viewModel::retry) {
                            Text("重试", color = Color.White)
                        }
                        TextButton(onClick = viewModel::next, enabled = state.canNext) {
                            Text("下一首", color = Color.White.copy(alpha = if (state.canNext) 1f else 0.4f))
                        }
                        TextButton(onClick = onCopyDiagnostics) {
                            Text(if (diagnosticsCopied) "已复制" else "复制诊断", color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(if (compact) 6.dp else 14.dp))

        // Clean 3-icon Apple Music bottom dock: Lyrics · Sleep Timer · Queue
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicDockIconButton(
                icon = Icons.Default.Lyrics,
                label = null,
                contentDescription = if (lyricsActive) "切换回封面" else "查看歌词",
                active = lyricsActive,
                onClick = onToggleLyrics,
            )
            MusicDockIconButton(
                icon = Icons.Default.Bedtime,
                label = sleepShortLabel,
                contentDescription = sleepAccessibilityLabel,
                active = sleepActive,
                onClick = onSleep,
            )
            MusicDockIconButton(
                icon = Icons.AutoMirrored.Filled.QueueMusic,
                label = null,
                contentDescription = "待播清单，共 ${state.queue.size} 首",
                active = false,
                onClick = onQueue,
            )
        }
    }
}

/**
 * Apple Music-style knobless progress bar:
 * 4.5dp sleek rounded bar at rest that springs to 9dp height and full white luminance while scrubbing.
 */
@Composable
private fun MusicKnoblessScrubSection(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    isPreparing: Boolean,
    onSeek: (Long) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val duration = durationMs.coerceAtLeast(0L).toFloat()
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var fineScrub by remember { mutableStateOf(false) }

    val smoothPosition = rememberSmoothPositionMs(
        targetMs = positionMs,
        animate = isPlaying && !scrubbing,
    )
    val displayedMs = if (scrubbing) {
        scrubValue.toLong()
    } else {
        positionMs.coerceAtMost(durationMs.coerceAtLeast(0L))
    }

    val barHeight by animateDpAsState(
        targetValue = if (scrubbing) 9.dp else 4.5.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 520f,
        ),
        label = "knoblessBarHeight",
    )
    val fillAlpha by animateFloatAsState(
        targetValue = if (scrubbing) 1f else 0.84f,
        animationSpec = tween(160),
        label = "knoblessFillAlpha",
    )

    val indeterminate = isPreparing || duration <= 0f
    val sweep = if (indeterminate) {
        val transition = rememberInfiniteTransition(label = "musicBufferSweep")
        val value by transition.animateFloat(
            initialValue = -0.25f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(
                tween(1_400, easing = LinearEasing),
                RepeatMode.Restart,
            ),
            label = "musicSweepX",
        )
        value
    } else {
        null
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        var dragAnchorX by remember { mutableFloatStateOf(0f) }
        var fineAnchorValue by remember { mutableFloatStateOf(0f) }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .playbackProgressSemantics(positionMs, durationMs, onSeek)
                .pointerInput(duration) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (duration <= 0f) return@awaitEachGesture
                        scrubbing = true
                        fineScrub = false
                        dragAnchorX = down.position.x
                        val widthPx = size.width.coerceAtLeast(1)
                        scrubValue = (down.position.x / widthPx * duration).coerceIn(0f, duration)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val fineThresholdPx = 38.dp.toPx()
                        var completed = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    completed = true
                                    break
                                }
                                val pos = change.position
                                val dy = pos.y - down.position.y
                                val nowFine = dy > fineThresholdPx
                                if (nowFine != fineScrub) {
                                    fineScrub = nowFine
                                    dragAnchorX = pos.x
                                    fineAnchorValue = scrubValue
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                val effectiveDx = pos.x - dragAnchorX
                                val sensitivity = if (fineScrub) 0.25f else 1f
                                val delta = effectiveDx / widthPx * duration * sensitivity
                                scrubValue = if (fineScrub) {
                                    (fineAnchorValue + delta).coerceIn(0f, duration)
                                } else {
                                    (down.position.x / widthPx * duration +
                                        (pos.x - down.position.x) / widthPx * duration * sensitivity
                                        ).coerceIn(0f, duration)
                                }
                                change.consume()
                            }
                        } finally {
                            scrubbing = false
                            fineScrub = false
                        }
                        if (completed) {
                            onSeek(scrubValue.toLong())
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(14.dp)) {
                val h = barHeight.toPx()
                val top = (size.height - h) / 2f
                val w = size.width.coerceAtLeast(1f)
                val corner = CornerRadius(h / 2f, h / 2f)
                val currentPos = if (scrubbing) scrubValue else smoothPosition.value
                val playedFraction = if (duration > 0f) (currentPos / duration).coerceIn(0f, 1f) else 0f
                val bufferedFraction = PlaybackFeedback.bufferedFraction(
                    bufferedMs = bufferedMs,
                    positionMs = currentPos.toLong(),
                    durationMs = duration.toLong(),
                )

                // Base translucent track
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.18f),
                    topLeft = Offset(0f, top),
                    size = Size(w, h),
                    cornerRadius = corner,
                )

                // Clipped inside rounded pill track so fills never bleed past ends
                clipRect(left = 0f, top = top, right = w, bottom = top + h) {
                    if (bufferedFraction != null && bufferedFraction > 0f) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.30f),
                            topLeft = Offset(0f, top),
                            size = Size(w * bufferedFraction, h),
                            cornerRadius = corner,
                        )
                    }
                    if (sweep != null) {
                        val bandW = w * 0.30f
                        val bandStart = w * sweep - bandW / 2f
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.50f),
                                    Color.Transparent,
                                ),
                                startX = bandStart,
                                endX = bandStart + bandW,
                            ),
                            topLeft = Offset(0f, top),
                            size = Size(w, h),
                        )
                    }
                    if (playedFraction > 0f) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = fillAlpha),
                            topLeft = Offset(0f, top),
                            size = Size((w * playedFraction).coerceAtLeast(h * 0.5f), h),
                            cornerRadius = corner,
                        )
                    }
                }
            }
        }

        val timeAlpha = if (scrubbing) 0.92f else 0.65f
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (durationMs <= 0L && isPreparing) "--:--" else musicTime(displayedMs),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = timeAlpha),
            )
            if (scrubbing && fineScrub) {
                Text(
                    text = "精确微调",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
            val remainingMs = (durationMs - displayedMs).coerceAtLeast(0L)
            Text(
                text = if (durationMs > 0L) "-${musicTime(remainingMs)}" else "--:--",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = timeAlpha),
            )
        }
    }
}

@Composable
internal fun SubtleCircleLikeButton(
    liked: Boolean,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (liked) 1.12f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "heartBounce",
    )
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.10f),
        modifier = Modifier.size(32.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (liked) "取消喜欢" else "喜欢这首歌",
                tint = if (liked) LikedHeartColor else Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .size(18.dp)
                    .scale(scale),
            )
        }
    }
}

@Composable
private fun ModeToggleIconButton(
    icon: ImageVector,
    active: Boolean,
    accentColor: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) Color.White else Color.White.copy(alpha = 0.38f),
            modifier = Modifier.size(20.dp),
        )
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
        }
    }
}

@Composable
private fun FramelessSkipButton(
    icon: ImageVector,
    enabled: Boolean,
    compact: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.85f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "skipPress",
    )
    Box(
        modifier = Modifier
            .size(50.dp)
            .scale(scale)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = if (enabled) 0.96f else 0.28f),
            modifier = Modifier.size(if (compact) 32.dp else 38.dp),
        )
    }
}

@Composable
private fun FramelessPrimaryPlayButton(
    isPlaying: Boolean,
    loading: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "musicPlayPress",
    )
    val hitSize = if (compact) 60.dp else 68.dp
    Box(
        modifier = Modifier
            .size(hitSize)
            .scale(scale)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            LoadingRing(
                modifier = Modifier.size(hitSize - 6.dp),
                color = Color(0xFF242522).copy(alpha = 0.65f),
                strokeWidth = 2.dp,
            )
        }
        PlayPauseGlyph(
            isPlaying = isPlaying,
            tint = Color(0xFF242522),
            size = 36.dp,
        )
    }
}

@Composable
private fun MusicDockIconButton(
    icon: ImageVector,
    label: String?,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (active) Color.White.copy(alpha = 0.20f) else Color.Transparent,
        modifier = Modifier.height(38.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) Color.White else Color.White.copy(alpha = 0.62f),
                modifier = Modifier.size(21.dp),
            )
            if (!label.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}
