package com.tingxia.app.music.ui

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
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.model.MusicQuality
import com.tingxia.app.music.playback.MusicPlaybackState
import com.tingxia.app.player.PlaybackFeedback
import com.tingxia.app.ui.components.playbackProgressSemantics
import com.tingxia.app.ui.designsystem.TxSettlingPager
import com.tingxia.app.ui.designsystem.pressable
import com.tingxia.app.ui.player.BufferingPill
import com.tingxia.app.ui.player.LoadingRing
import com.tingxia.app.ui.player.PlayPauseGlyph
import com.tingxia.app.ui.player.rememberSmoothPositionMs
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.TxHeartRed
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import com.tingxia.app.ui.components.AppIcons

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
    onSleep: () -> Unit,
    onQueue: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    diagnosticsCopied: Boolean,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.padding(horizontal = 26.dp, vertical = 4.dp)) {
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
                            isActive = true,
                            item = item,
                            liked = liked,
                            showIdentityBar = false,
                            onCorrect = onCorrect,
                            onAddToPlaylist = onAddToPlaylist,
                            onCopyDiagnostics = onCopyDiagnostics,
                            diagnosticsCopied = diagnosticsCopied,
                        )
                    } else {
                        MusicHeroCoverStage(
                            item = item,
                            accent = accent,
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
                TxSettlingPager(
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
                            isActive = pagerState.currentPage == 1 || pagerState.targetPage == 1,
                            item = item,
                            liked = liked,
                            showIdentityBar = true,
                            onSwitchToCover = { onLyrics(false) },
                            onToggleLike = { viewModel.like(item) },
                            onCorrect = onCorrect,
                            onAddToPlaylist = onAddToPlaylist,
                            onCopyDiagnostics = onCopyDiagnostics,
                            diagnosticsCopied = diagnosticsCopied,
                        )
                    } else {
                        MusicHeroCoverStage(
                            item = item,
                            accent = accent,
                            isPlaying = state.isPlaying,
                            isPreparing = state.isPreparing,
                            onTapCover = { onLyrics(true) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Spacer(Modifier.height(if (compact) 4.dp else 10.dp))

                val needsConstrainedControls = containerMaxHeight < 420.dp || fontScale > 1.25f
                val controlsModifier = if (needsConstrainedControls) {
                    val controlsMaxHeight = if (lyrics) containerMaxHeight * 0.44f else containerMaxHeight * 0.56f
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = controlsMaxHeight)
                        .verticalScroll(rememberScrollState())
                } else {
                    Modifier.fillMaxWidth()
                }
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
                    onSleep = onSleep,
                    onQueue = onQueue,
                    onCopyDiagnostics = onCopyDiagnostics,
                    diagnosticsCopied = diagnosticsCopied,
                    modifier = controlsModifier,
                )
            }
        }
    }
}

/**
 * Unified 1:1 Hero Cover stage (12dp radius, crisp soft shadow, smooth pause settle).
 */
@Composable
private fun MusicHeroCoverStage(
    item: MusicItem,
    accent: Color,
    isPlaying: Boolean,
    isPreparing: Boolean,
    onTapCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    val active = isPlaying || isPreparing
    val coverScale by animateFloatAsState(
        targetValue = if (active) 1f else 0.91f,
        animationSpec = spring(
            dampingRatio = 0.76f,
            stiffness = 320f,
        ),
        label = "heroCoverScale",
    )
    val shadowDp by animateDpAsState(
        targetValue = if (active) 22.dp else 6.dp,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "heroCoverShadow",
    )
    val ambientShadowColor = if (isDark) {
        accent.copy(alpha = 0.28f)
    } else {
        accent.copy(alpha = 0.20f)
    }
    val spotShadowColor = if (isDark) {
        Color.Black.copy(alpha = 0.72f)
    } else {
        accent.copy(alpha = 0.32f)
    }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val artSize = minOf(maxWidth * 0.90f, maxHeight * 0.86f, 312.dp).coerceAtLeast(88.dp)
        val coverShape = RoundedCornerShape(CoverCorner.Hero)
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
                        ambientColor = ambientShadowColor,
                        spotColor = spotShadowColor,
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
                    corner = CoverCorner.Hero,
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
                    onArtwork = isDark,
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
    onSleep: () -> Unit,
    onQueue: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    diagnosticsCopied: Boolean,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    val primaryInk = if (isDark) Color(0xFFF4F5F7) else Color(0xFF121316)
    val secondaryInk = if (isDark) Color(0xFF9EA4B0) else Color(0xFF686D76)
    val tertiaryInk = if (isDark) Color(0xFF6E7480) else Color(0xFF9CA2AE)
    val trackBg = if (isDark) Color.White.copy(alpha = 0.16f) else Color(0xFF121316).copy(alpha = 0.10f)

    val haptics = LocalHapticFeedback.current
    val audioSpecLabel = remember(state.actualAudioFormat, state.requestedQuality, item.platform) {
        when {
            !state.actualAudioFormat.isNullOrBlank() -> state.actualAudioFormat
            item.platform == MusicPlatform.LOCAL -> "本地无损"
            else -> state.requestedQuality?.let { MusicQuality.fromKey(it)?.label } ?: "高品音质"
        }
    }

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
                                fontSize = if (compact) 20.sp else 22.sp,
                                lineHeight = if (compact) 26.sp else 28.sp,
                                letterSpacing = (-0.45).sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.artist.ifBlank { "未知艺术家" },
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp,
                        ),
                        color = secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                        onRetrySource = viewModel::retry,
                        onCopyDiagnostics = onCopyDiagnostics,
                        onDownload = if (item.platform == MusicPlatform.LOCAL) null else { { viewModel.openExtraPanel("download") } },
                        onAudio = { viewModel.openExtraPanel("audio") },
                        onComments = if (viewModel.supportsComments()) { { viewModel.openExtraPanel("comments") } } else null,
                        onLyricSearch = { viewModel.openExtraPanel("lyrics") },
                    )
                }
            }
        }

        // Thumb-free 4dp precision pill scrub track + centered quiet audio spec
        MusicKnoblessScrubSection(
            positionMs = state.positionMs,
            bufferedMs = state.bufferedMs,
            durationMs = state.durationMs,
            isPlaying = state.isPlaying,
            isPreparing = state.isPreparing,
            audioSpecLabel = audioSpecLabel,
            primaryInk = primaryInk,
            secondaryInk = secondaryInk,
            tertiaryInk = tertiaryInk,
            trackBg = trackBg,
            onSeek = viewModel::seek,
        )

        Spacer(Modifier.height(if (compact) 10.dp else 20.dp))

        // Bare Apple Music / B&O solid-ink transport glyphs (NO circular button background!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeToggleIconButton(
                icon = Icons.Rounded.Shuffle,
                active = state.shuffleEnabled,
                primaryInk = primaryInk,
                tertiaryInk = tertiaryInk,
                contentDescription = if (state.shuffleEnabled) "关闭随机播放" else "开启随机播放",
                onClick = viewModel::shuffle,
            )

            FramelessSkipButton(
                icon = Icons.Rounded.SkipPrevious,
                enabled = state.canPrevious,
                compact = compact,
                primaryInk = primaryInk,
                tertiaryInk = tertiaryInk,
                contentDescription = "上一首",
                onClick = viewModel::previous,
            )

            FramelessPrimaryPlayButton(
                isPlaying = state.isPlaying,
                loading = state.isPreparing,
                compact = compact,
                tint = primaryInk,
                onClick = viewModel::toggle,
            )

            FramelessSkipButton(
                icon = Icons.Rounded.SkipNext,
                enabled = state.canNext,
                compact = compact,
                primaryInk = primaryInk,
                tertiaryInk = tertiaryInk,
                contentDescription = "下一首",
                onClick = viewModel::next,
            )

            ModeToggleIconButton(
                icon = if (state.repeatMode == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                active = state.repeatMode != 0,
                primaryInk = primaryInk,
                tertiaryInk = tertiaryInk,
                contentDescription = "${repeatLabel(state.repeatMode)}，点击切换",
                onClick = viewModel::cycleRepeat,
            )
        }

        state.error?.let { error ->
            Spacer(Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = viewModel::retry) {
                            Text("重试", color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                        TextButton(onClick = viewModel::next, enabled = state.canNext) {
                            Text(
                                "下一首",
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = if (state.canNext) 1f else 0.4f),
                            )
                        }
                        TextButton(onClick = onCopyDiagnostics) {
                            Text(
                                if (diagnosticsCopied) "已复制" else "复制诊断",
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(if (compact) 10.dp else 22.dp))

        // Clean bare 4-item bottom dock: 歌词 · 音效 · 定时 · 队列 (ZERO pill boxes!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicDockIconButton(
                icon = AppIcons.LyricsLines,
                label = if (lyricsActive) "封面" else "歌词",
                contentDescription = if (lyricsActive) "切换回封面" else "查看歌词",
                active = lyricsActive,
                primaryInk = primaryInk,
                secondaryInk = secondaryInk,
                onClick = onToggleLyrics,
                modifier = Modifier.weight(1f),
            )
            MusicDockIconButton(
                icon = Icons.Rounded.Tune,
                label = "音效",
                contentDescription = "音效与桌面歌词",
                active = false,
                primaryInk = primaryInk,
                secondaryInk = secondaryInk,
                onClick = { viewModel.openExtraPanel("audio") },
                modifier = Modifier.weight(1f),
            )
            MusicDockIconButton(
                icon = AppIcons.SleepMoon,
                label = sleepShortLabel ?: "定时",
                contentDescription = sleepAccessibilityLabel,
                active = sleepActive,
                primaryInk = primaryInk,
                secondaryInk = secondaryInk,
                onClick = onSleep,
                modifier = Modifier.weight(1f),
            )
            MusicDockIconButton(
                icon = AppIcons.QueueList,
                label = if (state.queue.size > 1) "队列 ${state.queue.size}" else "队列",
                contentDescription = "待播清单，共 ${state.queue.size} 首",
                active = false,
                primaryInk = primaryInk,
                secondaryInk = secondaryInk,
                onClick = onQueue,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Thumb-free 4dp precision pill scrubber track (expands smoothly to 6dp while scrubbing)
 * paired with a symmetric 3-part timestamp + quiet centered audio spec row.
 */
@Composable
private fun MusicKnoblessScrubSection(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    isPreparing: Boolean,
    audioSpecLabel: String,
    primaryInk: Color,
    secondaryInk: Color,
    tertiaryInk: Color,
    trackBg: Color,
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
        targetValue = if (scrubbing) 6.dp else 4.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 520f,
        ),
        label = "knoblessBarHeight",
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
                .height(34.dp)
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
            Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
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

                drawRoundRect(
                    color = trackBg,
                    topLeft = Offset(0f, top),
                    size = Size(w, h),
                    cornerRadius = corner,
                )

                clipRect(left = 0f, top = top, right = w, bottom = top + h) {
                    if (bufferedFraction != null && bufferedFraction > 0f) {
                        drawRoundRect(
                            color = primaryInk.copy(alpha = 0.22f),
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
                                    primaryInk.copy(alpha = 0.38f),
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
                            color = primaryInk,
                            topLeft = Offset(0f, top),
                            size = Size((w * playedFraction).coerceAtLeast(h * 0.5f), h),
                            cornerRadius = corner,
                        )
                    }
                }
            }
        }

        val timeColor = if (scrubbing) primaryInk else tertiaryInk
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (durationMs <= 0L && isPreparing) "--:--" else musicTime(displayedMs),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = timeColor,
            )
            Text(
                text = if (scrubbing && fineScrub) "精确微调" else audioSpecLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = if (scrubbing && fineScrub) primaryInk else secondaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val remainingMs = (durationMs - displayedMs).coerceAtLeast(0L)
            Text(
                text = if (durationMs > 0L) "-${musicTime(remainingMs)}" else "--:--",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = timeColor,
            )
        }
    }
}

/**
 * Bare Heart favorite button (zero grey circle disc; active state uses [TxHeartRed]).
 */
@Composable
internal fun SubtleCircleLikeButton(
    liked: Boolean,
    onClick: () -> Unit,
) {
    val isDark = LocalAppDarkTheme.current
    val idleInk = if (isDark) Color(0xFF9EA4B0) else Color(0xFF686D76)
    val scale by animateFloatAsState(
        targetValue = if (liked) 1.12f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "heartBounce",
    )
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(36.dp),
    ) {
        Icon(
            imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = if (liked) "取消喜欢" else "喜欢这首歌",
            tint = if (liked) TxHeartRed else idleInk,
            modifier = Modifier
                .size(21.dp)
                .scale(scale),
        )
    }
}

@Composable
private fun ModeToggleIconButton(
    icon: ImageVector,
    active: Boolean,
    primaryInk: Color,
    tertiaryInk: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) primaryInk else tertiaryInk,
            modifier = Modifier.size(20.dp),
        )
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(3.5.dp)
                    .clip(CircleShape)
                    .background(primaryInk),
            )
        }
    }
}

@Composable
private fun FramelessSkipButton(
    icon: ImageVector,
    enabled: Boolean,
    compact: Boolean,
    primaryInk: Color,
    tertiaryInk: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "skipPress",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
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
            tint = if (enabled) primaryInk else tertiaryInk.copy(alpha = 0.4f),
            modifier = Modifier.size(if (compact) 28.dp else 32.dp),
        )
    }
}

/**
 * Bare Apple Music / B&O solid-ink Play/Pause glyph (ZERO filled circular backdrop or shadow).
 */
@Composable
private fun FramelessPrimaryPlayButton(
    isPlaying: Boolean,
    loading: Boolean,
    compact: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 800f),
        label = "musicPlayPress",
    )
    val hitSize = if (compact) 58.dp else 68.dp
    Box(
        modifier = Modifier
            .size(hitSize)
            .scale(scale)
            .semantics { role = Role.Button }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            LoadingRing(
                modifier = Modifier.size(hitSize - 8.dp),
                color = tint.copy(alpha = 0.45f),
                strokeWidth = 2.dp,
            )
        }
        PlayPauseGlyph(
            isPlaying = isPlaying,
            tint = if (loading) tint.copy(alpha = 0.50f) else tint,
            size = if (compact) 36.dp else 42.dp,
        )
    }
}

@Composable
private fun MusicDockIconButton(
    icon: ImageVector,
    label: String?,
    contentDescription: String,
    active: Boolean,
    primaryInk: Color,
    secondaryInk: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeTint = if (active) primaryInk else secondaryInk
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = activeTint,
            modifier = Modifier.size(20.dp),
        )
        if (!label.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    letterSpacing = 0.1.sp,
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = activeTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
