package com.tingxia.app.ui.player

import androidx.compose.ui.text.font.FontFamily

import android.app.Activity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.abs
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.tingxia.app.ui.components.playbackProgressSemantics
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.input.pointer.pointerInput
import com.tingxia.app.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.tingxia.app.player.PlaybackSpeeds
import com.tingxia.app.player.PlayerUiState
import com.tingxia.app.player.SeekOffsets
import com.tingxia.app.ui.components.AmbientBackground
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.components.SkipOffsetsDialog
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_PORTRAIT
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.TingXiaTheme
import com.tingxia.app.ui.theme.bookCoverShape
import com.tingxia.app.ui.theme.playerScrim
import com.tingxia.app.ui.theme.rememberCoverAccent

/** Soft drop shadow for white text sitting on blurred artwork of unknown brightness. */
private val onArtworkTextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.45f),
    offset = Offset(0f, 1f),
    blurRadius = 8f,
)

/** Stand-in for a timestamp that is not known yet (online chapter still opening). */
private const val TIME_PLACEHOLDER = "--:--"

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
) {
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
    var customSleepDialog by remember { mutableStateOf(false) }
    var customSleepMinutes by remember { mutableStateOf("10") }
    var skipOffsetsDialog by remember { mutableStateOf(false) }

    val duration = state.durationMs.coerceAtLeast(0L).toFloat()
    val position = if (scrubbing) scrubValue else state.positionMs.toFloat().coerceAtMost(duration)
    // One flag for "audio is not flowing yet": a first load and a mid-stream stall get the
    // same visual language, they just differ in how fast they are allowed to appear.
    val loading = state.isPreparing || state.isBuffering
    // Smoothed playhead for the bar only; the timestamps keep the polled value so they
    // never read a fraction ahead of the audio.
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
        val lightStatus = bars?.isAppearanceLightStatusBars ?: false
        val lightNavigation = bars?.isAppearanceLightNavigationBars ?: false
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            bars?.isAppearanceLightStatusBars = lightStatus
            bars?.isAppearanceLightNavigationBars = lightNavigation
        }
    }

    val density = androidx.compose.ui.platform.LocalDensity.current
    var toolBarHeight by remember { mutableFloatStateOf(70f) }
    var hudBanner by remember { mutableStateOf<PlayerHudBanner?>(null) }
    LaunchedEffect(hudBanner?.id) {
        if (hudBanner != null) {
            delay(2_600L)
            hudBanner = null
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        CompositionLocalProvider(LocalAppDarkTheme provides true) {
        val coverAccent by animateColorAsState(
            targetValue = rememberCoverAccent(state.coverPath),
            animationSpec = tween(450),
            label = "fullPlayerCoverAccent",
        )
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackground(
                coverPath = state.coverPath,
                title = state.bookTitle.orEmpty(),
                scrim = Color.Black.copy(alpha = 0.24f),
                modifier = Modifier.fillMaxSize(),
            )
            // Extra darkening concentrated behind the controls: bright covers otherwise
            // swallow the white slider and timestamps.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.48f to Color.Black.copy(alpha = 0.08f),
                            1f to Color.Black.copy(alpha = 0.42f),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.collapse_player),
                            tint = Color.White,
                        )
                    }
                    Spacer(Modifier.weight(1f))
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
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    // Balance the leading button so the pill/title stays centred.
                    Spacer(Modifier.size(48.dp))
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f),
                    userScrollEnabled = textAvailable,
                    // The text page owns a vertical list; letting the pager win only on
                    // clearly horizontal drags keeps both gestures usable.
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
                            accent = coverAccent,
                        )
                    } else {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                        val compact = maxHeight < 420.dp * density.fontScale.coerceAtLeast(1f)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (compact) Modifier.height(0.dp) else Modifier.weight(1f))
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BoxWithConstraints(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val coverSize = minOf(
                                        maxWidth * 0.74f,
                                        maxHeight * 0.75f * 0.94f,
                                        240.dp,
                                    ).coerceAtLeast(0.dp)
                                    val coverActive = state.isPlaying || loading
                                    val coverScale by animateFloatAsState(
                                        targetValue = if (coverActive) 1f else 0.92f,
                                        animationSpec = spring(dampingRatio = 0.74f, stiffness = 320f),
                                        label = "coverSettle",
                                    )
                                    val coverShadow by animateDpAsState(
                                        targetValue = if (coverActive) 20.dp else 6.dp,
                                        animationSpec = tween(320, easing = FastOutSlowInEasing),
                                        label = "coverShadow",
                                    )
                                    var dismissDrag by remember { mutableFloatStateOf(0f) }
                                    Surface(
                                        shape = bookCoverShape(CoverCorner.Hero),
                                        shadowElevation = coverShadow,
                                        modifier = Modifier
                                            .scale(coverScale)
                                            .pointerInput(Unit) {
                                                detectVerticalDragGestures(
                                                    onDragStart = { dismissDrag = 0f },
                                                    onVerticalDrag = { _, dragAmount -> dismissDrag += dragAmount },
                                                    onDragEnd = {
                                                        if (dismissDrag > 52.dp.toPx()) onBack()
                                                        dismissDrag = 0f
                                                    },
                                                )
                                            },
                                    ) {
                                        BookCover(
                                            title = state.bookTitle.orEmpty(),
                                            coverPath = state.coverPath,
                                            size = coverSize,
                                            ratio = COVER_RATIO_PORTRAIT,
                                            corner = CoverCorner.Hero,
                                            framed = true,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = state.bookTitle.orEmpty(),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 21.sp,
                                    lineHeight = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    shadow = onArtworkTextShadow,
                                ),
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            // Chapter changes cross-fade: swapping two lines of text instantly is what made
                            // 上一章/下一章 feel like a jump cut.
                            AnimatedContent(
                                targetState = state.chapterTitle.orEmpty()
                                    .ifEmpty { stringResource(R.string.nothing_playing) },
                                transitionSpec = {
                                    (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 6 })
                                        .togetherWith(fadeOut(tween(160)) + slideOutVertically(tween(200)) { -it / 6 })
                                },
                                label = "chapterTitle",
                                modifier = Modifier.fillMaxWidth(),
                            ) { title ->
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.5.sp,
                                        shadow = onArtworkTextShadow,
                                    ),
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontWeight = FontWeight.Normal,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (state.chapterCount > 0) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(
                                        R.string.chapter_progress,
                                        state.chapterIndex + 1,
                                        state.chapterCount,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.7f),
                                )
                            }
                            // Reserved by the animation, not by a fixed spacer: the pill expands the column
                            // instead of overlapping the artwork or the bar.
                            AnimatedVisibility(
                                visible = loading,
                                enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                                exit = fadeOut(tween(160)) + shrinkVertically(tween(200)),
                            ) {
                                BufferingPill(
                                    text = stringResource(
                                        if (state.isPreparing) R.string.loading_chapter else R.string.buffering,
                                    ),
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            Spacer(Modifier.height(10.dp))

                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                if (scrubbing) {
                                    // Floating bubble tracking the thumb so long chapters can be
                                    // scrubbed to a precise spot without guessing.
                                    val fraction = if (duration > 0f) (scrubValue / duration).coerceIn(0f, 1f) else 0f
                                    val bubbleWidth = 64.dp
                                    val x = (maxWidth - bubbleWidth) * fraction
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = Color.White,
                                        shadowElevation = 6.dp,
                                        modifier = Modifier
                                            .offset(x = x, y = (-30).dp)
                                            .width(bubbleWidth),
                                    ) {
                                        Text(
                                            text = formatDuration(scrubValue.toLong()),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            color = Color(0xFF242522),
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 5.dp),
                                        )
                                    }
                                    // Fine-scrub hint: pulling down while scrubbing switches to
                                    // quarter sensitivity for long chapters.
                                    Text(
                                        text = stringResource(
                                            if (fineScrub) R.string.fine_scrub_active else R.string.fine_scrub_hint,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = if (fineScrub) 1f else 0.65f),
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .offset(y = 26.dp),
                                    )
                                }
                                // Custom scrub area: a transparent drag surface over the Slider
                                // visual. Horizontal drag scrubs; dragging downward past a
                                // threshold drops sensitivity to 1/4 (fine mode), anchored at the
                                // point fine mode was entered so the thumb doesn't jump.
                                var dragAnchorX by remember { mutableFloatStateOf(0f) }
                                var fineAnchorValue by remember { mutableFloatStateOf(0f) }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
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
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                val fineThresholdPx = 40.dp.toPx()
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes.firstOrNull { it.id == down.id }
                                                        ?: break
                                                    if (!change.pressed) break
                                                    val pos = change.position
                                                    val dy = pos.y - down.position.y
                                                    val dx = pos.x - dragAnchorX
                                                    val nowFine = dy > fineThresholdPx
                                                    if (nowFine != fineScrub) {
                                                        // Re-anchor when entering fine mode so the
                                                        // value continues smoothly at 1/4 speed.
                                                        fineScrub = nowFine
                                                        dragAnchorX = pos.x
                                                        fineAnchorValue = scrubValue
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    }
                                                    val effectiveDx = pos.x - dragAnchorX
                                                    val sensitivity = if (fineScrub) 0.25f else 1f
                                                    val base = if (fineScrub) fineAnchorValue else 0f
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
                                                onSeek(scrubValue.toLong())
                                                scrubbing = false
                                                fineScrub = false
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    PlayerScrubTrack(
                                        position = { if (scrubbing) scrubValue else smoothPosition.value },
                                        buffered = { bufferedMs.toFloat() },
                                        durationMs = duration,
                                        scrubbing = scrubbing,
                                        // Also indeterminate before the duration lands: an online chapter
                                        // reports 0 until the first bytes arrive, and an empty bar with no
                                        // motion is indistinguishable from a broken one.
                                        indeterminate = loading || duration <= 0f,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                // Before the duration is known there is no honest number to show; a
                                // confident 0:00 / 本章剩余 0:00 reads as a broken chapter.
                                val timeUnknown = duration <= 0f
                                Text(
                                    text = if (timeUnknown) TIME_PLACEHOLDER else formatDuration(position.toLong()),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum",
                                        shadow = onArtworkTextShadow,
                                    ),
                                    color = Color.White.copy(alpha = 0.9f),
                                )
                                val speed = state.speed.coerceAtLeast(0.25f)
                                val chapterRemainingMs = ((duration - position) / speed).toLong().coerceAtLeast(0L)
                                val bookRemainingMs = remainingBookMs?.let { (it / speed).toLong().coerceAtLeast(0L) }
                                Text(
                                    text = when {
                                        showBookRemaining ->
                                            stringResource(R.string.remaining_book, bookRemainingMs?.let(::formatDuration) ?: TIME_PLACEHOLDER)
                                        timeUnknown ->
                                            stringResource(R.string.remaining_chapter, TIME_PLACEHOLDER)
                                        else ->
                                            stringResource(R.string.remaining_chapter, formatDuration(chapterRemainingMs))
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum",
                                        shadow = onArtworkTextShadow,
                                    ),
                                    color = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { showBookRemaining = !showBookRemaining },
                                )
                            }

                            Spacer(Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = onPrev, modifier = Modifier.size(44.dp)) {
                                    Icon(
                                        Icons.Default.SkipPrevious,
                                        contentDescription = stringResource(R.string.previous_chapter),
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                                IconButton(onClick = { onSeekBy(-SeekOffsets.LONG_MS) }, modifier = Modifier.size(48.dp)) {
                                    Icon(
                                        Icons.Default.Replay30,
                                        contentDescription = stringResource(R.string.rewind_30_seconds),
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                                PlayerPrimaryButton(
                                    isPlaying = state.isPlaying,
                                    loading = loading,
                                    onClick = onToggle,
                                )
                                IconButton(onClick = { onSeekBy(SeekOffsets.LONG_MS) }, modifier = Modifier.size(48.dp)) {
                                    Icon(
                                        Icons.Default.Forward30,
                                        contentDescription = stringResource(R.string.forward_30_seconds),
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                                IconButton(onClick = onNext, modifier = Modifier.size(44.dp)) {
                                    Icon(
                                        Icons.Default.SkipNext,
                                        contentDescription = stringResource(R.string.next_chapter),
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().onSizeChanged { toolBarHeight = with(density) { it.height.toDp().value } },
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PlayerToolButton(
                                    onClick = onOpenChapters,
                                    icon = Icons.Default.FormatListNumbered,
                                    label = stringResource(R.string.chapter_picker_title),
                                    modifier = Modifier.weight(1f),
                                    enabled = state.chapterCount > 0,
                                )
                                PlayerToolButton(
                                    onClick = onAddBookmark,
                                    icon = Icons.Default.BookmarkAdd,
                                    label = stringResource(R.string.bookmark),
                                    modifier = Modifier.weight(1f),
                                )
                                val speedActive = abs(state.speed - 1.0f) > 0.01f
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
                                    icon = Icons.Default.Speed,
                                    label = if (speedActive) {
                                        PlaybackSpeeds.label(state.speed)
                                    } else {
                                        stringResource(R.string.playback_speed)
                                    },
                                    modifier = Modifier.weight(1f),
                                    active = speedActive,
                                    accent = coverAccent,
                                )
                                val sleepActive = state.sleepRemainingMs != null ||
                                    state.sleepMode is com.tingxia.app.player.SleepTimerMode.EndOfChapter
                                val sleepLabel = when {
                                    state.sleepRemainingMs != null -> {
                                        val ms = state.sleepRemainingMs
                                        val m = (ms / 60_000).toInt()
                                        val s = ((ms % 60_000) / 1000).toInt()
                                        "%d:%02d".format(java.util.Locale.ROOT, m, s)
                                    }
                                    state.sleepMode is com.tingxia.app.player.SleepTimerMode.EndOfChapter ->
                                        stringResource(R.string.end_of_chapter)
                                    else -> stringResource(R.string.sleep)
                                }
                                PlayerToolButton(
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val msgRes = if (!sleepActive) {
                                            onSleep(10)
                                            R.string.sleep_toast_10m
                                        } else {
                                            when {
                                                state.sleepRemainingMs != null && state.sleepRemainingMs <= 11 * 60_000L -> {
                                                    onSleep(30)
                                                    R.string.sleep_toast_30m
                                                }
                                                state.sleepRemainingMs != null -> {
                                                    onSleepEndOfChapter()
                                                    R.string.sleep_toast_eoc
                                                }
                                                state.sleepMode is com.tingxia.app.player.SleepTimerMode.EndOfChapter -> {
                                                    onSleep(0)
                                                    R.string.sleep_toast_off
                                                }
                                                else -> {
                                                    onSleep(10)
                                                    R.string.sleep_toast_10m
                                                }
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
                                    icon = if (sleepActive) Icons.Default.TimerOff else Icons.Default.Timer,
                                    label = sleepLabel,
                                    modifier = Modifier.weight(1f),
                                    active = sleepActive,
                                    accent = coverAccent,
                                )
                                val skipActive = state.skipIntroMs > 0L || state.skipOutroMs > 0L
                                PlayerToolButton(
                                    onClick = { skipOffsetsDialog = true },
                                    icon = Icons.Default.ContentCut,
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
                                    accent = coverAccent,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = hudBanner != null && !speedSheetOpen && !sleepSheetOpen,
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
            )

            PlayerSleepPopup(
                visible = sleepSheetOpen,
                sleepRemainingMs = state.sleepRemainingMs,
                sleepMode = state.sleepMode,
                bottomOffsetDp = toolBarHeight + 16f,
                onSleepMinutes = onSleep,
                onSleepEndOfChapter = onSleepEndOfChapter,
                onExtendSleep = onExtendSleep,
                onCustomDuration = { customSleepDialog = true },
                onDismiss = { sleepSheetOpen = false },
            )
        }
        }
    }

    if (skipOffsetsDialog) {
        TingXiaTheme(darkTheme = true, dynamicColor = false) {
            SkipOffsetsDialog(
                initialIntroMs = state.skipIntroMs,
                initialOutroMs = state.skipOutroMs,
                onDismiss = { skipOffsetsDialog = false },
                onSave = onSaveSkipOffsets,
            )
        }
    }

    if (customSleepDialog) {
        TingXiaTheme(darkTheme = true, dynamicColor = false) {
            val minutes = customSleepMinutes.toIntOrNull()
            val valid = minutes != null && minutes in 1..1_440
            AlertDialog(
                onDismissRequest = { customSleepDialog = false },
                title = { Text(stringResource(R.string.custom_sleep_timer)) },
                text = {
                    OutlinedTextField(
                        value = customSleepMinutes,
                        onValueChange = { value ->
                            if (value.length <= 4 && value.all(Char::isDigit)) customSleepMinutes = value
                        },
                        label = { Text(stringResource(R.string.minutes)) },
                        supportingText = { Text(stringResource(R.string.sleep_minutes_range)) },
                        isError = customSleepMinutes.isNotEmpty() && !valid,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
}

/**
 * The 76dp transport button. While a chapter loads, an indeterminate ring runs around it and
 * the glyph fades to the loading tint, so the one control the listener is looking at answers
 * "did my tap register?" without a separate overlay.
 */
@Composable
private fun PlayerPrimaryButton(
    isPlaying: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "primaryPress",
    )
    val glyphTint by animateColorAsState(
        targetValue = if (loading) {
            Color(0xFF242522).copy(alpha = 0.55f)
        } else {
            Color(0xFF242522)
        },
        animationSpec = tween(220),
        label = "primaryGlyphTint",
    )
    Box(
        modifier = modifier.size(80.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = loading,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
        ) {
            LoadingRing(modifier = Modifier.size(80.dp), strokeWidth = 3.dp)
        }
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            modifier = Modifier
                .size(68.dp)
                .scale(pressScale),
            shape = CircleShape,
            color = Color.White,
            shadowElevation = 2.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                PlayPauseGlyph(isPlaying = isPlaying, tint = glyphTint, size = 40.dp)
            }
        }
    }
}

/** Translucent segmented pill shared by Audiobook (封面 | 声文同步) and Music (封面 | 歌词) full players. */
@Composable
fun PlayerSegmentedPill(
    leftLabel: String,
    rightLabel: String,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.12f),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(leftLabel, rightLabel).forEachIndexed { idx, label ->
                val selected = selectedIndex == idx
                val bg by animateColorAsState(
                    targetValue = if (selected) Color.White.copy(alpha = 0.94f) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "segPillBg",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) Color(0xFF111315) else Color.White.copy(alpha = 0.74f),
                    animationSpec = tween(180),
                    label = "segPillFg",
                )
                Surface(
                    onClick = { onSelect(idx) },
                    shape = CircleShape,
                    color = bg,
                    contentColor = fg,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.dp),
                        maxLines = 1,
                    )
                }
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
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    accent: Color = Color.White,
) {
    val tint = when {
        !enabled -> Color.White.copy(alpha = 0.35f)
        active -> accent
        else -> Color.White.copy(alpha = 0.72f)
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
                }
            )
            .padding(vertical = 3.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = if (active) accent.copy(alpha = 0.16f) else Color.Transparent,
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = tint,
            maxLines = 2,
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
    Surface(
        shape = CircleShape,
        color = Color(0xEB18181D),
        contentColor = Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 2.dp,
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
                color = Color.White.copy(alpha = 0.95f),
            )
            if (onMore != null) {
                Spacer(Modifier.width(10.dp))
                Surface(
                    onClick = onMore,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = stringResource(R.string.player_hud_more),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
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
