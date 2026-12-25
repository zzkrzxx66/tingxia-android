package com.tingxia.app.ui.player

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.tingxia.app.R
import com.tingxia.app.data.model.Bookmark
import com.tingxia.app.player.BookAudioEnhanceMode
import com.tingxia.app.player.PlaybackFeedback
import com.tingxia.app.player.PlaybackSpeeds
import com.tingxia.app.player.PlayerUiState
import com.tingxia.app.player.SeekOffsets
import com.tingxia.app.player.SleepTimerMode
import com.tingxia.app.player.SleepTimerScope
import com.tingxia.app.ui.components.AmbientBackground
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.components.SkipOffsetsDialog
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.components.playbackProgressSemantics
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxSettlingPager
import com.tingxia.app.ui.designsystem.TxTextField
import com.tingxia.app.ui.designsystem.pressable
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.TxHeartRed
import com.tingxia.app.ui.theme.rememberCoverAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import com.tingxia.app.ui.components.AppIcons

/** Stand-in for a timestamp that is not known yet (online chapter still opening). */
private const val TIME_PLACEHOLDER = "--:--"

internal fun computeScrubPosition(
    anchorValue: Float,
    anchorX: Float,
    currentX: Float,
    widthPx: Float,
    durationMs: Float,
    fineMode: Boolean,
): Float {
    if (durationMs <= 0f || widthPx <= 0f) return 0f
    val sensitivity = if (fineMode) 0.25f else 1f
    val delta = (currentX - anchorX) / widthPx * durationMs * sensitivity
    return (anchorValue + delta).coerceIn(0f, durationMs)
}

internal fun skipSpecLabel(skipIntroMs: Long, skipOutroMs: Long): String? = when {
    skipIntroMs > 0L && skipOutroMs > 0L -> "跳过片头尾"
    skipIntroMs > 0L -> "跳过片头"
    skipOutroMs > 0L -> "跳过片尾"
    else -> null
}

internal enum class QuickSleepCycleAction {
    SET_10M,
    SET_30M,
    SET_EOC,
    TURN_OFF,
}

internal fun nextQuickSleepCycleAction(mode: SleepTimerMode): QuickSleepCycleAction = when (mode) {
    SleepTimerMode.Off -> QuickSleepCycleAction.SET_10M
    is SleepTimerMode.AfterDuration ->
        if (mode.durationMs <= 11 * 60_000L) QuickSleepCycleAction.SET_30M
        else QuickSleepCycleAction.SET_EOC
    SleepTimerMode.EndOfChapter -> QuickSleepCycleAction.TURN_OFF
}

@Composable
fun FullPlayerScreen(
    state: PlayerUiState,
    onBack: () -> Unit,
    onToggle: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSpeed: (Float, Boolean) -> Unit,
    globalDefaultSpeed: Float = 1f,
    readingFontSize: Float = 17f,
    onReadingFontSize: (Float) -> Unit = {},
    remainingBookMs: Long? = null,
    onSeekChapterPosition: (Long) -> Unit = onSeek,
    onUseGlobalSpeed: () -> Unit = {},
    onSleep: (Int) -> Unit,
    onSleepEndOfChapter: () -> Unit = {},
    onExtendSleep: () -> Unit = {},
    onAddBookmark: () -> Unit = {},
    onSaveSkipOffsets: (Long, Long) -> Unit = { _, _ -> },
    onOpenChapters: () -> Unit = {},
    /** Online books with a linked text edition get a second page beside the cover. */
    textAvailable: Boolean = false,
    timeline: com.tingxia.app.data.remote.FqChapterTimeline? = null,
    timelineLoading: Boolean = false,
    timelineError: String? = null,
    onEnsureTimeline: () -> Unit = {},
    onRetryTimeline: () -> Unit = onEnsureTimeline,
    isXimalayaBook: Boolean = false,
    ximalayaFavorited: Boolean = false,
    onToggleXimalayaFavorite: () -> Unit = {},
    onOpenXimalayaComments: () -> Unit = {},
    onApplyRecommendedSkip: (() -> Unit)? = null,
    bookmarks: List<Bookmark> = emptyList(),
    undoSeekPoint: UndoSeekPoint? = null,
    skipSilenceEnabled: Boolean = false,
    seekBackwardSeconds: Int = SeekOffsets.DEFAULT_BACKWARD_SECONDS,
    seekForwardSeconds: Int = SeekOffsets.DEFAULT_FORWARD_SECONDS,
    bookAudioEnhanceMode: BookAudioEnhanceMode = BookAudioEnhanceMode.OFF,
    sleepFadeOutEnabled: Boolean = true,
    sleepShakeToExtend: Boolean = true,
    onAddBookmarkWithNote: (String?) -> Unit = { onAddBookmark() },
    onUpdateBookmarkNote: (Long, String?) -> Unit = { _, _ -> },
    onDeleteBookmark: (Long) -> Unit = {},
    onJumpToBookmark: (Bookmark) -> Unit = {},
    onUndoSeek: () -> Unit = {},
    onDismissUndoSeek: () -> Unit = {},
    onToggleSkipSilence: (Boolean) -> Unit = {},
    onBookAudioEnhanceMode: (BookAudioEnhanceMode) -> Unit = {},
    onRetry: () -> Unit = onToggle,
    onOpenBookDetail: (() -> Unit)? = null,
) {
    val isDark = true
    val primaryInk = Color(0xFFF6F7FA)
    val secondaryInk = Color.White.copy(alpha = 0.76f)
    val tertiaryInk = Color.White.copy(alpha = 0.62f)
    val trackBg = Color.White.copy(alpha = 0.18f)
    val trackFill = primaryInk

    val pagerState = rememberPagerState(initialPage = PAGE_COVER, pageCount = { PAGE_COUNT })
    val scope = rememberCoroutineScope()
    // Load the text the first time the page is reached, not on every player open.
    LaunchedEffect(pagerState.currentPage, textAvailable, state.bookId, state.chapterId, state.toneId) {
        if (!textAvailable && pagerState.currentPage != PAGE_COVER) {
            pagerState.scrollToPage(PAGE_COVER)
        } else if (textAvailable && pagerState.currentPage == PAGE_TEXT) {
            onEnsureTimeline()
        }
    }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var fineScrub by remember { mutableStateOf(false) }
    var showBookRemaining by remember { mutableStateOf(false) }
    var speedSheetOpen by remember { mutableStateOf(false) }
    var sleepSheetOpen by remember { mutableStateOf(false) }
    var bookmarksSheetOpen by remember { mutableStateOf(false) }
    var customSleepDialog by remember { mutableStateOf(false) }
    var customSleepMinutes by remember { mutableStateOf("10") }
    var skipOffsetsDialog by remember { mutableStateOf(false) }

    val effectiveSleepMode = if (
        state.sleepMode is SleepTimerMode.EndOfChapter &&
        state.sleepScope != SleepTimerScope.BOOKS
    ) {
        SleepTimerMode.Off
    } else {
        state.sleepMode
    }
    val effectiveSleepRemainingMs = if (effectiveSleepMode is SleepTimerMode.AfterDuration) {
        state.sleepRemainingMs
    } else {
        null
    }

    val duration = state.durationMs.coerceAtLeast(0L).toFloat()
    val position = if (scrubbing) scrubValue else state.positionMs.toFloat().coerceAtMost(duration)
    val loading = state.isPreparing || state.isBuffering
    val smoothPosition = rememberSmoothPositionMs(
        targetMs = state.positionMs,
        animate = state.isPlaying && !scrubbing,
    )
    val bufferedMs = state.bufferedMs

    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevLightStatus = bars?.isAppearanceLightStatusBars ?: false
        val prevLightNavigation = bars?.isAppearanceLightNavigationBars ?: false
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            bars?.isAppearanceLightStatusBars = prevLightStatus
            bars?.isAppearanceLightNavigationBars = prevLightNavigation
        }
    }

    val density = LocalDensity.current
    var toolBarHeight by remember { mutableFloatStateOf(70f) }
    var hudBanner by remember { mutableStateOf<PlayerHudBanner?>(null) }
    LaunchedEffect(hudBanner?.id) {
        if (hudBanner != null) {
            delay(2_600L)
            hudBanner = null
        }
    }

    val coverAccent by animateColorAsState(
        targetValue = rememberCoverAccent(state.coverPath),
        animationSpec = tween(450),
        label = "fullPlayerCoverAccent",
    )

    Scaffold(
        containerColor = Color(0xFF0E0F12),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        androidx.compose.runtime.CompositionLocalProvider(LocalAppDarkTheme provides true) {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackground(
                coverPath = state.coverPath,
                title = state.bookTitle.orEmpty(),
                scrim = Color.Black.copy(alpha = 0.18f),
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                var headerDismissDrag by remember { mutableFloatStateOf(0f) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = { headerDismissDrag = 0f },
                                onVerticalDrag = { _, dragAmount -> headerDismissDrag += dragAmount },
                                onDragEnd = {
                                    if (headerDismissDrag > 36.dp.toPx()) onBack()
                                    headerDismissDrag = 0f
                                },
                                onDragCancel = { headerDismissDrag = 0f },
                            )
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Quiet drag grabber
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp, bottom = 4.dp)
                            .size(width = 34.dp, height = 3.5.dp)
                            .clip(CircleShape)
                            .background(primaryInk.copy(alpha = 0.16f)),
                    )
                    // Clean bare top bar: collapse chevron · bare typographic tabs · optional Ximalaya actions
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                    ) {
                        IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.collapse_player),
                            tint = primaryInk,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Box(modifier = Modifier.align(Alignment.Center)) {
                        if (textAvailable) {
                            PlayerSegmentedPill(
                                leftLabel = stringResource(R.string.player_page_cover),
                                rightLabel = stringResource(R.string.chapter_text_title),
                                selectedIndex = pagerState.currentPage,
                                onSelect = { target ->
                                    scope.launch { pagerState.animateScrollToPage(target) }
                                },
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.now_playing),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = secondaryInk,
                            )
                        }
                    }
                    if (isXimalayaBook) {
                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onToggleXimalayaFavorite,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = if (ximalayaFavorited) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = if (ximalayaFavorited) "取消收藏声音" else "收藏声音",
                                    tint = if (ximalayaFavorited) TxHeartRed else secondaryInk,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                            IconButton(
                                onClick = onOpenXimalayaComments,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = "单集评论",
                                    tint = secondaryInk,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    }
                }

                AnimatedVisibility(
                    visible = !state.lastError.isNullOrBlank(),
                    enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(160)) + shrinkVertically(tween(200)),
                ) {
                    state.lastError?.let { errorMsg ->
                        val canSkipNext = state.errorCanSkip ||
                            (state.chapterCount > 0 && state.chapterIndex + 1 < state.chapterCount)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0x38D9383A),
                            border = BorderStroke(0.6.dp, Color(0x66FF8A8C)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                    ),
                                    color = primaryInk,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    onClick = onRetry,
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.16f),
                                    contentColor = primaryInk,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = primaryInk,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.retry),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = primaryInk,
                                        )
                                    }
                                }
                                if (canSkipNext) {
                                    Surface(
                                        onClick = onNext,
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.10f),
                                        contentColor = primaryInk,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.next_chapter),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = primaryInk,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                TxSettlingPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f),
                    userScrollEnabled = textAvailable,
                    beyondViewportPageCount = if (textAvailable) 1 else 0,
                ) { page ->
                    if (page == PAGE_TEXT) {
                        PlayerTextPage(
                            timeline = timeline,
                            loading = timelineLoading,
                            error = timelineError,
                            chapterTitle = state.chapterTitle.orEmpty(),
                            positionMs = state.chapterPositionMs,
                            playbackPositionMs = state.positionMs,
                            durationMs = state.durationMs,
                            isPlaying = state.isPlaying,
                            onSeek = onSeekChapterPosition,
                            onSeekBy = onSeekBy,
                            fontSize = readingFontSize,
                            onFontSizeChange = onReadingFontSize,
                            onRetry = onRetryTimeline,
                            onToggle = onToggle,
                            onPrev = onPrev,
                            onNext = onNext,
                            speed = state.speed,
                            seekBackwardSeconds = seekBackwardSeconds,
                            seekForwardSeconds = seekForwardSeconds,
                        )
                    } else {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val compact = maxHeight < 420.dp * density.fontScale.coerceAtLeast(1f)
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                                    .padding(horizontal = 26.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (!compact) {
                                    // Unified 1:1 Hero Cover (12dp radius)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BoxWithConstraints(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            val coverSize = minOf(
                                                maxWidth * 0.90f,
                                                maxHeight * 0.86f,
                                                312.dp,
                                            ).coerceAtLeast(0.dp)
                                            val coverActive = state.isPlaying || loading
                                            val coverScale by animateFloatAsState(
                                                targetValue = if (coverActive) 1f else 0.91f,
                                                animationSpec = spring(dampingRatio = 0.76f, stiffness = 320f),
                                                label = "coverSettle",
                                            )
                                            val coverShadow by animateDpAsState(
                                                targetValue = if (coverActive) 22.dp else 6.dp,
                                                animationSpec = tween(320, easing = FastOutSlowInEasing),
                                                label = "coverShadow",
                                            )
                                            var dismissDrag by remember { mutableFloatStateOf(0f) }
                                            val coverShape = RoundedCornerShape(CoverCorner.Hero)
                                            val ambientShadowColor = if (isDark) {
                                                coverAccent.copy(alpha = 0.28f)
                                            } else {
                                                coverAccent.copy(alpha = 0.20f)
                                            }
                                            val spotShadowColor = if (isDark) {
                                                Color.Black.copy(alpha = 0.72f)
                                            } else {
                                                coverAccent.copy(alpha = 0.32f)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(coverSize)
                                                    .scale(coverScale)
                                                    .shadow(
                                                        elevation = coverShadow,
                                                        shape = coverShape,
                                                        ambientColor = ambientShadowColor,
                                                        spotColor = spotShadowColor,
                                                    )
                                                    .clip(coverShape)
                                                    .pointerInput(Unit) {
                                                        detectVerticalDragGestures(
                                                            onDragStart = { dismissDrag = 0f },
                                                            onVerticalDrag = { _, dragAmount -> dismissDrag += dragAmount },
                                                            onDragEnd = {
                                                                if (dismissDrag > 52.dp.toPx()) onBack()
                                                                dismissDrag = 0f
                                                            },
                                                            onDragCancel = { dismissDrag = 0f },
                                                        )
                                                    },
                                            ) {
                                                BookCover(
                                                    title = state.bookTitle.orEmpty(),
                                                    coverPath = state.coverPath,
                                                    size = coverSize,
                                                    ratio = 1f,
                                                    corner = CoverCorner.Hero,
                                                    framed = true,
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                } else {
                                    Spacer(Modifier.height(8.dp))
                                }

                                // Left-aligned crisp gallery title & chapter meta (matches MusicPlayerContent)
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.Start,
                                ) {
                                    val canOpenBookDetail = onOpenBookDetail != null && state.bookId != null
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (canOpenBookDetail) {
                                                    Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable(
                                                            role = Role.Button,
                                                            onClickLabel = "查看书籍详情",
                                                            onClick = { onOpenBookDetail?.invoke() },
                                                        )
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = state.bookTitle.orEmpty(),
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                fontSize = 22.sp,
                                                lineHeight = 28.sp,
                                                letterSpacing = (-0.45).sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = primaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (canOpenBookDetail) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = secondaryInk,
                                                modifier = Modifier
                                                    .padding(start = 2.dp)
                                                    .size(20.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    AnimatedContent(
                                        targetState = state.chapterTitle.orEmpty()
                                            .ifEmpty { stringResource(R.string.nothing_playing) },
                                        transitionSpec = {
                                            (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 6 })
                                                .togetherWith(fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 6 })
                                        },
                                        label = "chapterTitle",
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { title ->
                                        val chapterSubtitle = if (state.chapterCount > 0) {
                                            val prog = stringResource(
                                                R.string.chapter_progress,
                                                state.chapterIndex + 1,
                                                state.chapterCount,
                                            )
                                            "$title · $prog"
                                        } else {
                                            title
                                        }
                                        Text(
                                            text = chapterSubtitle,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontSize = 14.5.sp,
                                                lineHeight = 20.sp,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = secondaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                AnimatedVisibility(
                                    visible = loading,
                                    enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                                    exit = fadeOut(tween(160)) + shrinkVertically(tween(200)),
                                ) {
                                    BufferingPill(
                                        text = stringResource(
                                            if (state.isPreparing) R.string.loading_chapter else R.string.buffering,
                                        ),
                                        onArtwork = isDark,
                                        modifier = Modifier.padding(top = 8.dp),
                                    )
                                }

                                Spacer(Modifier.height(10.dp))

                                // Thumb-free 4dp precision pill scrubber + fine-scrub gesture
                                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                    var bubbleWidthPx by remember { mutableIntStateOf(0) }
                                    if (scrubbing) {
                                        val fraction = if (duration > 0f) (scrubValue / duration).coerceIn(0f, 1f) else 0f
                                        val maxWidthPx = with(density) { maxWidth.toPx() }
                                        val xPx = ((maxWidthPx - bubbleWidthPx).coerceAtLeast(0f) * fraction).roundToInt()
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = primaryInk,
                                            shadowElevation = 4.dp,
                                            modifier = Modifier
                                                .offset { IntOffset(x = xPx, y = (-32).dp.roundToPx()) }
                                                .wrapContentWidth()
                                                .onSizeChanged { bubbleWidthPx = it.width },
                                        ) {
                                            Text(
                                                text = formatDuration(scrubValue.toLong()),
                                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                color = if (isDark) Color(0xFF111214) else Color.White,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    var dragAnchorX by remember { mutableFloatStateOf(0f) }
                                    var fineAnchorValue by remember { mutableFloatStateOf(0f) }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .playbackProgressSemantics(position.toLong(), duration.toLong(), onSeek)
                                            .pointerInput(duration) {
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(requireUnconsumed = false)
                                                    if (duration <= 0f) return@awaitEachGesture
                                                    scrubbing = true
                                                    fineScrub = false
                                                    dragAnchorX = down.position.x
                                                    val widthPx = size.width.coerceAtLeast(1)
                                                    scrubValue = (down.position.x / widthPx * duration).coerceIn(0f, duration)
                                                    fineAnchorValue = scrubValue
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    val fineThresholdPx = 40.dp.toPx()
                                                    var completed = false
                                                    try {
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            val change = event.changes.firstOrNull { it.id == down.id }
                                                                ?: break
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
                                                            scrubValue = computeScrubPosition(
                                                                anchorValue = fineAnchorValue,
                                                                anchorX = dragAnchorX,
                                                                currentX = pos.x,
                                                                widthPx = widthPx.toFloat(),
                                                                durationMs = duration,
                                                                fineMode = fineScrub,
                                                            )
                                                            change.consume()
                                                        }
                                                    } finally {
                                                        scrubbing = false
                                                        fineScrub = false
                                                    }
                                                    if (completed) {
                                                        onSeek(scrubValue.toLong())
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LuminousPillScrubTrack(
                                            position = { if (scrubbing) scrubValue else smoothPosition.value },
                                            buffered = { bufferedMs.toFloat() },
                                            durationMs = duration,
                                            scrubbing = scrubbing,
                                            indeterminate = loading || duration <= 0f,
                                            trackColor = trackBg,
                                            fillColor = trackFill,
                                        )
                                    }
                                }

                                // 3-part timestamp + quiet centered audio spec row (zero pill box!)
                                val skipActive = state.skipIntroMs > 0L || state.skipOutroMs > 0L
                                val skipLabel = skipSpecLabel(state.skipIntroMs, state.skipOutroMs)
                                val audioEnhanceTag = when {
                                    bookAudioEnhanceMode != BookAudioEnhanceMode.OFF -> bookAudioEnhanceMode.label
                                    skipSilenceEnabled -> "跳过静音"
                                    else -> null
                                }
                                val centerSpec = when {
                                    scrubbing && fineScrub -> stringResource(R.string.fine_scrub_active)
                                    scrubbing -> stringResource(R.string.fine_scrub_hint)
                                    else -> listOfNotNull(
                                        PlaybackSpeeds.label(state.speed),
                                        skipLabel,
                                        audioEnhanceTag,
                                    ).joinToString(" · ")
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val timeUnknown = duration <= 0f
                                    Text(
                                        text = if (timeUnknown) TIME_PLACEHOLDER else formatDuration(position.toLong()),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.5.sp,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = if (scrubbing) primaryInk else tertiaryInk,
                                    )
                                    Text(
                                        text = centerSpec,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = if (scrubbing && fineScrub) primaryInk else secondaryInk,
                                        maxLines = 1,
                                    )
                                    val speed = state.speed.coerceAtLeast(0.25f)
                                    val chapterRemainingMs = ((duration - position) / speed).toLong().coerceAtLeast(0L)
                                    val bookRemainingMs = remainingBookMs?.let { (it / speed).toLong().coerceAtLeast(0L) }
                                    Text(
                                        text = when {
                                            showBookRemaining ->
                                                stringResource(R.string.remaining_book, bookRemainingMs?.let(::formatDuration) ?: TIME_PLACEHOLDER)
                                            timeUnknown ->
                                                TIME_PLACEHOLDER
                                            else ->
                                                "-${formatDuration(chapterRemainingMs)}"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.5.sp,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = if (scrubbing) primaryInk else tertiaryInk,
                                        modifier = Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { showBookRemaining = !showBookRemaining },
                                    )
                                }

                                Spacer(Modifier.height(22.dp))

                                // Bare Apple Music / B&O solid-ink transport glyphs (NO circular button background!)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .pressable(onClick = onPrev),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.SkipPrevious,
                                            contentDescription = stringResource(R.string.previous_chapter),
                                            tint = secondaryInk,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .pressable(onClick = { onSeekBy(-seekBackwardSeconds * 1_000L) }),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SeekStepGlyph(
                                            seconds = seekBackwardSeconds,
                                            forward = false,
                                            tint = primaryInk,
                                            contentDescription = "后退 $seekBackwardSeconds 秒",
                                        )
                                    }
                                    PlayerPrimaryButton(
                                        isPlaying = state.isPlaying,
                                        loading = loading,
                                        tint = primaryInk,
                                        onClick = onToggle,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .pressable(onClick = { onSeekBy(seekForwardSeconds * 1_000L) }),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SeekStepGlyph(
                                            seconds = seekForwardSeconds,
                                            forward = true,
                                            tint = primaryInk,
                                            contentDescription = "前进 $seekForwardSeconds 秒",
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .pressable(onClick = onNext),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.SkipNext,
                                            contentDescription = stringResource(R.string.next_chapter),
                                            tint = secondaryInk,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }

                                Spacer(Modifier.height(22.dp))

                                // Bare monochrome bottom utility dock (zero heavy discs or pill boxes)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onSizeChanged { toolBarHeight = with(density) { it.height.toDp().value } },
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PlayerToolButton(
                                        onClick = onOpenChapters,
                                        icon = AppIcons.Chapters,
                                        label = stringResource(R.string.chapter_picker_title),
                                        modifier = Modifier.weight(1f),
                                        enabled = state.chapterCount > 0,
                                        primaryInk = primaryInk,
                                        secondaryInk = secondaryInk,
                                        tertiaryInk = tertiaryInk,
                                    )
                                    PlayerToolButton(
                                        onClick = {
                                            hudBanner = null
                                            bookmarksSheetOpen = true
                                        },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onAddBookmarkWithNote(null)
                                        },
                                        icon = AppIcons.BookmarkPlus,
                                        label = stringResource(R.string.bookmark),
                                        modifier = Modifier.weight(1f),
                                        primaryInk = primaryInk,
                                        secondaryInk = secondaryInk,
                                        tertiaryInk = tertiaryInk,
                                    )
                                    val speedActive = abs(state.speed - 1.0f) > 0.01f
                                    val audioEnhanceActive = skipSilenceEnabled ||
                                        bookAudioEnhanceMode != BookAudioEnhanceMode.OFF
                                    PlayerToolButton(
                                        onClick = {
                                            hudBanner = null
                                            speedSheetOpen = true
                                        },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val quickCycle = listOf(1.0f, 1.25f, 1.5f, 2.0f)
                                            val idx = quickCycle.indexOfFirst { abs(it - state.speed) < 0.01f }
                                            val nextSpeed = quickCycle[(idx + 1) % quickCycle.size]
                                            onSpeed(nextSpeed, true)
                                            hudBanner = PlayerHudBanner(
                                                id = System.nanoTime(),
                                                message = context.getString(
                                                    R.string.speed_toast_switched,
                                                    PlaybackSpeeds.label(nextSpeed),
                                                ),
                                                onMore = {
                                                    hudBanner = null
                                                    speedSheetOpen = true
                                                },
                                            )
                                        },
                                        icon = AppIcons.SpeedGauge,
                                        label = if (speedActive) {
                                            PlaybackSpeeds.label(state.speed)
                                        } else {
                                            stringResource(R.string.playback_speed)
                                        },
                                        modifier = Modifier.weight(1f),
                                        active = speedActive,
                                        showDot = audioEnhanceActive,
                                        primaryInk = primaryInk,
                                        secondaryInk = secondaryInk,
                                        tertiaryInk = tertiaryInk,
                                    )
                                    val sleepActive = effectiveSleepRemainingMs != null ||
                                        effectiveSleepMode is SleepTimerMode.EndOfChapter
                                    val sleepLabel = when {
                                        effectiveSleepRemainingMs != null -> {
                                            val ms = effectiveSleepRemainingMs
                                            val m = (ms / 60_000).toInt()
                                            val s = ((ms % 60_000) / 1000).toInt()
                                            "%d:%02d".format(java.util.Locale.ROOT, m, s)
                                        }
                                        effectiveSleepMode is SleepTimerMode.EndOfChapter ->
                                            stringResource(R.string.end_of_chapter)
                                        else -> stringResource(R.string.sleep)
                                    }
                                    PlayerToolButton(
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val msgRes = when (nextQuickSleepCycleAction(effectiveSleepMode)) {
                                                QuickSleepCycleAction.SET_10M -> {
                                                    onSleep(10)
                                                    R.string.sleep_toast_10m
                                                }
                                                QuickSleepCycleAction.SET_30M -> {
                                                    onSleep(30)
                                                    R.string.sleep_toast_30m
                                                }
                                                QuickSleepCycleAction.SET_EOC -> {
                                                    onSleepEndOfChapter()
                                                    R.string.sleep_toast_eoc
                                                }
                                                QuickSleepCycleAction.TURN_OFF -> {
                                                    onSleep(0)
                                                    R.string.sleep_toast_off
                                                }
                                            }
                                            hudBanner = PlayerHudBanner(
                                                id = System.nanoTime(),
                                                message = context.getString(msgRes),
                                                onMore = {
                                                    hudBanner = null
                                                    sleepSheetOpen = true
                                                },
                                            )
                                        },
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            hudBanner = null
                                            sleepSheetOpen = true
                                        },
                                        icon = AppIcons.SleepMoon,
                                        label = sleepLabel,
                                        modifier = Modifier.weight(1f),
                                        active = sleepActive,
                                        primaryInk = primaryInk,
                                        secondaryInk = secondaryInk,
                                        tertiaryInk = tertiaryInk,
                                    )
                                    PlayerToolButton(
                                        onClick = { skipOffsetsDialog = true },
                                        icon = AppIcons.SkipTrim,
                                        label = if (skipActive) {
                                            stringResource(
                                                R.string.skip_active_short,
                                                state.skipIntroMs / 1_000L,
                                                state.skipOutroMs / 1_000L,
                                            )
                                        } else {
                                            stringResource(R.string.skip_offsets)
                                        },
                                        modifier = Modifier.weight(1f),
                                        active = skipActive,
                                        primaryInk = primaryInk,
                                        secondaryInk = secondaryInk,
                                        tertiaryInk = tertiaryInk,
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = undoSeekPoint != null && !speedSheetOpen && !sleepSheetOpen && !bookmarksSheetOpen,
                enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 3 },
                exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 3 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 56.dp, start = 20.dp, end = 20.dp),
            ) {
                undoSeekPoint?.let { point ->
                    UndoSeekPill(
                        point = point,
                        onUndo = onUndoSeek,
                        onDismiss = onDismissUndoSeek,
                    )
                }
            }

            AnimatedVisibility(
                visible = hudBanner != null && !speedSheetOpen && !sleepSheetOpen && !bookmarksSheetOpen,
                enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = (toolBarHeight + 18f).dp),
            ) {
                hudBanner?.let { banner ->
                    PlayerHudPill(
                        message = banner.message,
                        onMore = banner.onMore,
                    )
                }
            }

            PlayerSpeedPopup(
                visible = speedSheetOpen,
                currentSpeed = state.speed,
                globalSpeed = globalDefaultSpeed,
                bottomOffsetDp = toolBarHeight + 16f,
                usesBookSpeedOverride = state.usesBookSpeedOverride,
                onSpeedSelected = onSpeed,
                onUseGlobalSpeed = onUseGlobalSpeed,
                onDismiss = { speedSheetOpen = false },
                showAudioEnhancements = true,
                skipSilenceEnabled = skipSilenceEnabled,
                onToggleSkipSilence = onToggleSkipSilence,
                audioEnhanceMode = bookAudioEnhanceMode,
                onAudioEnhanceMode = onBookAudioEnhanceMode,
            )

            PlayerSleepPopup(
                visible = sleepSheetOpen,
                sleepRemainingMs = effectiveSleepRemainingMs,
                sleepMode = effectiveSleepMode,
                bottomOffsetDp = toolBarHeight + 16f,
                onSleepMinutes = onSleep,
                onSleepEndOfChapter = onSleepEndOfChapter,
                onExtendSleep = onExtendSleep,
                onCustomDuration = { customSleepDialog = true },
                onDismiss = { sleepSheetOpen = false },
                fadeOutEnabled = sleepFadeOutEnabled,
                shakeToExtendEnabled = sleepShakeToExtend,
            )

            BookmarksSheet(
                visible = bookmarksSheetOpen,
                bookmarks = bookmarks,
                currentChapterTitle = state.chapterTitle.orEmpty(),
                currentPositionMs = state.chapterPositionMs,
                canAddBookmark = state.bookId != null && state.chapterId != null,
                onAddBookmark = onAddBookmarkWithNote,
                onJumpToBookmark = onJumpToBookmark,
                onUpdateBookmarkNote = onUpdateBookmarkNote,
                onDeleteBookmark = onDeleteBookmark,
                onDismiss = { bookmarksSheetOpen = false },
            )
        }
        }
    }

    if (skipOffsetsDialog) {
        SkipOffsetsDialog(
            initialIntroMs = state.skipIntroMs,
            initialOutroMs = state.skipOutroMs,
            durationMs = state.durationMs,
            onDismiss = { skipOffsetsDialog = false },
            onSave = onSaveSkipOffsets,
            onApplyRecommendedSkip = if (isXimalayaBook) onApplyRecommendedSkip else null,
        )
    }

    if (customSleepDialog) {
        val minutes = customSleepMinutes.toIntOrNull()
        val valid = minutes != null && minutes in 1..1_440
        TxAlertDialog(
            onDismissRequest = { customSleepDialog = false },
            title = { Text(stringResource(R.string.custom_sleep_timer)) },
            text = {
                TxTextField(
                    value = customSleepMinutes,
                    onValueChange = { value ->
                        if (value.length <= 4 && value.all(Char::isDigit)) customSleepMinutes = value
                    },
                    label = stringResource(R.string.minutes),
                    placeholder = "分钟数（1–1440）",
                    supportingText = stringResource(R.string.sleep_minutes_range),
                    isError = customSleepMinutes.isNotEmpty() && !valid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = valid,
                    onClick = {
                        onSleep(minutes!!)
                        customSleepDialog = false
                    },
                ) { Text(stringResource(R.string.start)) }
            },
            dismissButton = {
                TextButton(onClick = { customSleepDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/**
 * Thumb-free 4dp precision pill scrubber track (expands smoothly to 6dp while scrubbing).
 */
@Composable
private fun LuminousPillScrubTrack(
    position: () -> Float,
    buffered: () -> Float,
    durationMs: Float,
    scrubbing: Boolean,
    indeterminate: Boolean,
    trackColor: Color,
    fillColor: Color,
    modifier: Modifier = Modifier,
) {
    val barHeight by animateDpAsState(
        targetValue = if (scrubbing) 6.dp else 4.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 520f),
        label = "bookPillBarHeight",
    )
    val sweep = if (indeterminate) {
        val transition = rememberInfiniteTransition(label = "bookBufferSweep")
        val value by transition.animateFloat(
            initialValue = -0.25f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(
                tween(1_400, easing = LinearEasing),
                RepeatMode.Restart,
            ),
            label = "bookSweepX",
        )
        value
    } else {
        null
    }

    Canvas(modifier = modifier.fillMaxWidth().height(12.dp)) {
        val h = barHeight.toPx()
        val top = (size.height - h) / 2f
        val w = size.width.coerceAtLeast(1f)
        val corner = CornerRadius(h / 2f, h / 2f)
        val cur = position()
        val playedFraction = if (durationMs > 0f) (cur / durationMs).coerceIn(0f, 1f) else 0f
        val bufferedFraction = PlaybackFeedback.bufferedFraction(
            bufferedMs = buffered().toLong(),
            positionMs = cur.toLong(),
            durationMs = durationMs.toLong(),
        )

        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, top),
            size = Size(w, h),
            cornerRadius = corner,
        )
        clipRect(left = 0f, top = top, right = w, bottom = top + h) {
            if (bufferedFraction != null && bufferedFraction > 0f) {
                drawRoundRect(
                    color = fillColor.copy(alpha = 0.22f),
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
                        colors = listOf(Color.Transparent, fillColor.copy(alpha = 0.38f), Color.Transparent),
                        startX = bandStart,
                        endX = bandStart + bandW,
                    ),
                    topLeft = Offset(0f, top),
                    size = Size(w, h),
                )
            }
            if (playedFraction > 0f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(0f, top),
                    size = Size((w * playedFraction).coerceAtLeast(h * 0.5f), h),
                    cornerRadius = corner,
                )
            }
        }
    }
}

/**
 * Bare Apple Music / B&O solid-ink Play/Pause glyph (ZERO filled circle backdrop).
 * While loading, a whisper-thin ring orbits around the bare glyph.
 */
@Composable
private fun PlayerPrimaryButton(
    isPlaying: Boolean,
    loading: Boolean,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 800f),
        label = "primaryPress",
    )
    val glyphTint by animateColorAsState(
        targetValue = if (loading) tint.copy(alpha = 0.50f) else tint,
        animationSpec = tween(200),
        label = "primaryGlyphTint",
    )
    Box(
        modifier = modifier
            .size(68.dp)
            .scale(pressScale)
            .semantics {
                role = Role.Button
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = loading,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
        ) {
            LoadingRing(
                modifier = Modifier.size(58.dp),
                color = tint.copy(alpha = 0.45f),
                strokeWidth = 2.dp,
            )
        }
        PlayPauseGlyph(isPlaying = isPlaying, tint = glyphTint, size = 42.dp)
    }
}

/**
 * Bare typographic mode switcher shared by Audiobook (封面 · 文稿) and Music (封面 · 歌词) players.
 * Zero pill borders or background blobs — hierarchy is carried purely by weight and ink contrast.
 */
@Composable
fun PlayerSegmentedPill(
    leftLabel: String,
    rightLabel: String,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    val activeInk = if (isDark) Color.White else Color(0xFF121316)
    val inactiveInk = if (isDark) Color.White.copy(alpha = 0.56f) else Color(0xFF9CA2AE)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(leftLabel, rightLabel).forEachIndexed { idx, label ->
            val selected = selectedIndex == idx
            val fg by animateColorAsState(
                targetValue = if (selected) activeInk else inactiveInk,
                animationSpec = tween(180),
                label = "bareTabFg",
            )
            Column(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(idx) },
                    )
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 14.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = fg,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .size(width = 16.dp, height = 2.5.dp)
                        .clip(CircleShape)
                        .background(if (selected) activeInk.copy(alpha = 0.90f) else Color.Transparent),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayerToolButton(
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    primaryInk: Color,
    secondaryInk: Color,
    tertiaryInk: Color,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    active: Boolean = false,
    showDot: Boolean = false,
    enabled: Boolean = true,
) {
    val tint = when {
        !enabled -> tertiaryInk.copy(alpha = 0.45f)
        active -> primaryInk
        else -> secondaryInk
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (enabled && onLongClick != null) {
                    Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                } else if (enabled) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(vertical = 6.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            if (showDot && enabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-1).dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(primaryInk.copy(alpha = 0.92f)),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                letterSpacing = 0.1.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private data class PlayerHudBanner(
    val id: Long,
    val message: String,
    val onMore: (() -> Unit)? = null,
)

@Composable
private fun PlayerHudPill(
    message: String,
    onMore: (() -> Unit)?,
) {
    val isDark = LocalAppDarkTheme.current
    val bg = if (isDark) Color(0xF0F4F5F7) else Color(0xEB111214)
    val fg = if (isDark) Color(0xFF111214) else Color.White
    Surface(
        shape = CircleShape,
        color = bg,
        contentColor = fg,
        border = BorderStroke(0.5.dp, fg.copy(alpha = 0.12f)),
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(
                start = 16.dp,
                end = if (onMore != null) 8.dp else 16.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.labelLarge,
                color = fg,
            )
            if (onMore != null) {
                Spacer(Modifier.width(10.dp))
                Surface(
                    onClick = onMore,
                    shape = CircleShape,
                    color = fg.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = stringResource(R.string.player_hud_more),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** Player pages: the artwork with the full controls, and the chapter text. */
internal const val PAGE_COVER = 0
internal const val PAGE_TEXT = 1
internal const val PAGE_COUNT = 2

/**
 * Minimalist open-arc seek glyph with centered dynamic step seconds (10 / 15 / 30 / 45),
 * matching the 1.8dp round-cap optical weight of TingXia's transport iconography.
 */
@Composable
internal fun SeekStepGlyph(
    seconds: Int,
    forward: Boolean,
    tint: Color,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(30.dp)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 1.9.dp.toPx()
            val cx = size.width / 2f
            val cy = size.height * 0.54f
            val radius = size.minDimension * 0.37f
            val arcTopLeft = Offset(cx - radius, cy - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            val sweepAngle = if (forward) -275f else 275f
            drawArc(
                color = tint,
                startAngle = -90f,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            val arrowDx = 3.4.dp.toPx()
            val arrowDy = 2.6.dp.toPx()
            val tipX = if (forward) cx + 0.6.dp.toPx() else cx - 0.6.dp.toPx()
            val tipY = cy - radius
            val wingX = if (forward) tipX - arrowDx else tipX + arrowDx
            drawLine(
                color = tint,
                start = Offset(tipX, tipY),
                end = Offset(wingX, tipY - arrowDy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = tint,
                start = Offset(tipX, tipY),
                end = Offset(wingX, tipY + arrowDy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }
        Text(
            text = seconds.toString(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                fontFeatureSettings = "tnum",
            ),
            color = tint,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun UndoSeekPill(
    point: UndoSeekPoint,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val bg = Color(0xE01A1D24)
    val fg = Color(0xFFF6F7FA)
    val actionLabel = point.label.ifBlank { "已跳转" }
    Surface(
        shape = CircleShape,
        color = bg,
        contentColor = fg,
        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onUndo)
                .padding(start = 13.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Undo,
                contentDescription = null,
                tint = fg.copy(alpha = 0.88f),
                modifier = Modifier.size(15.dp),
            )
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = "$actionLabel · ${formatDuration(point.positionMs)}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = fg.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (point.chapterTitle.isNotBlank()) {
                    Text(
                        text = point.chapterTitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = fg.copy(alpha = 0.64f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(width = 1.dp, height = 11.dp)
                    .background(Color.White.copy(alpha = 0.22f)),
            )
            Text(
                text = "撤销",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = fg,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭撤销提示",
                    tint = fg.copy(alpha = 0.58f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
