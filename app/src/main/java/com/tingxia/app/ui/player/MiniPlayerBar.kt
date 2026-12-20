package com.tingxia.app.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingxia.app.R
import com.tingxia.app.player.PlayerUiState
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.designsystem.TxLayout
import com.tingxia.app.ui.designsystem.TxMotion
import com.tingxia.app.ui.designsystem.TxPlayingBars
import com.tingxia.app.ui.designsystem.quietClickable
import com.tingxia.app.ui.designsystem.rememberAnimationsEnabled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext

/** Frozen snapshot of one MiniPlayer slot so outgoing & neighbor peek items stay crisp mid-slide. */
@Immutable
data class MiniCarouselItem(
    val key: String?,
    val title: String,
    val subtitle: String,
    val coverPath: String? = null,
    val error: String? = null,
)

private class MiniCarouselState {
    var width by mutableIntStateOf(0)
    var drag by mutableFloatStateOf(0f)
    val enter = Animatable(0f)
    val exit = Animatable(0f)
    var direction by mutableIntStateOf(-1)
    var generation by mutableIntStateOf(0)
    var own by mutableStateOf(false)
    var shownKey by mutableStateOf<String?>(null)
    var shown by mutableStateOf<MiniCarouselItem?>(null)
    var outgoing by mutableStateOf<MiniCarouselItem?>(null)
}

private val MiniCoverSize = 38.dp
private val MiniCoverCorner = 6.dp
private val MiniSwipeThreshold = 64.dp
private val MiniOpenThreshold = 24.dp
private const val SwipeSwapTimeoutMs = 600L
private const val FrameMs = 16L

/**
 * Floating Liquid Glass carousel MiniPlayer shared by both Audiobook and Music playback.
 * Supports upward drag to expand, horizontal drag with live neighbor peek & zero-frame-jump
 * handoff, anchored circular progress Play/Pause ring, and trailing quick action.
 */
@Composable
fun UnifiedCarouselMiniPlayer(
    item: MiniCarouselItem,
    previousItem: MiniCarouselItem? = null,
    nextItem: MiniCarouselItem? = null,
    isPlaying: Boolean,
    isBusy: Boolean = false,
    isRetry: Boolean = false,
    progressProvider: () -> Float? = { null },
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: (() -> Unit)? = null,
    onPrevious: (() -> Unit)? = null,
    trailingIcon: ImageVector? = Icons.Rounded.SkipNext,
    trailingContentDescription: String? = null,
    trailingEnabled: Boolean = true,
    onTrailingClick: (() -> Unit)? = onNext,
    modifier: Modifier = Modifier,
    coverSlot: (@Composable (MiniCarouselItem) -> Unit)? = null,
) {
    val animated = rememberAnimationsEnabled()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val latestItem by rememberUpdatedState(item)
    val latestKey by rememberUpdatedState(item.key)
    val latestOpen by rememberUpdatedState(onOpen)
    val latestNext by rememberUpdatedState(onNext)
    val latestPrevious by rememberUpdatedState(onPrevious)
    val latestSpec by rememberUpdatedState<() -> FiniteAnimationSpec<Float>> {
        if (animated) TxMotion.defaultEffects() else snap()
    }

    val bar = remember { MiniCarouselState() }
    val side by remember {
        derivedStateOf { if (bar.drag < 0f) 1 else if (bar.drag > 0f) -1 else 0 }
    }
    val peek: MiniCarouselItem? = when (side) {
        1 -> nextItem
        -1 -> previousItem
        else -> null
    }

    LaunchedEffect(item.key) {
        if (bar.shownKey == item.key) {
            bar.shown = item
            return@LaunchedEffect
        }
        val previous = bar.shown
        bar.shownKey = item.key
        bar.shown = item
        if (bar.own) return@LaunchedEffect
        if (previous == null || !animated || bar.width <= 0) {
            bar.outgoing = null
            bar.exit.snapTo(0f)
            bar.enter.snapTo(0f)
            return@LaunchedEffect
        }
        val width = bar.width.toFloat()
        bar.direction = -1
        bar.outgoing = previous
        bar.exit.snapTo(0f)
        bar.enter.snapTo(width)
        coroutineScope {
            launch { bar.exit.animateTo(-width, latestSpec()) }
            launch { bar.enter.animateTo(0f, latestSpec()) }
        }
        bar.outgoing = null
        bar.exit.snapTo(0f)
        bar.enter.snapTo(0f)
    }

    val canSwipe = onNext != null || onPrevious != null
    val scheme = MaterialTheme.colorScheme
    val dark = com.tingxia.app.ui.theme.LocalAppDarkTheme.current
    val capsuleShape = RoundedCornerShape(22.dp)
    val progressColor = scheme.primary
    val trackColor = scheme.outlineVariant.copy(alpha = 0.45f)
    val barBg = if (dark) scheme.surfaceContainerHigh.copy(alpha = 0.94f) else scheme.surface.copy(alpha = 0.94f)
    val barBorder = if (dark) Color.White.copy(alpha = 0.12f) else scheme.outlineVariant.copy(alpha = 0.72f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp)
            .shadow(
                elevation = if (dark) 0.dp else 10.dp,
                shape = capsuleShape,
                ambientColor = Color.Black.copy(alpha = 0.08f),
                spotColor = Color.Black.copy(alpha = 0.10f),
            )
            .clip(capsuleShape)
            .background(barBg)
            .border(0.6.dp, barBorder, capsuleShape)
            .pointerInput(density) {
                val openThreshold = with(density) { MiniOpenThreshold.toPx() }
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragCancel = { dragged = 0f },
                    onDragEnd = {
                        if (dragged < -openThreshold) latestOpen()
                        dragged = 0f
                    },
                ) { change, amount ->
                    dragged += amount
                    if (dragged < 0f) change.consume()
                }
            }
            .pointerInput(canSwipe, density) {
                if (!canSwipe) return@pointerInput
                val threshold = with(density) { MiniSwipeThreshold.toPx() }
                detectHorizontalDragGestures(
                    onDragStart = {
                        bar.generation++
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            runCatching { bar.enter.stop() }
                            bar.drag = bar.enter.value
                            runCatching { bar.enter.snapTo(0f) }
                        }
                    },
                    onDragCancel = { settleMiniCarousel(bar, scope, latestSpec) },
                    onDragEnd = {
                        val travelled = bar.drag
                        val forward = when {
                            travelled < -threshold && latestNext != null -> true
                            travelled > threshold && latestPrevious != null -> false
                            else -> null
                        }
                        val width = bar.width.toFloat()
                        if (forward == null || width <= 0f) {
                            settleMiniCarousel(bar, scope, latestSpec)
                            return@detectHorizontalDragGestures
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        bar.drag = 0f
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            val mine = ++bar.generation
                            bar.direction = if (forward) -1 else 1
                            bar.outgoing = latestItem
                            bar.exit.snapTo(travelled)
                            bar.enter.snapTo(-bar.direction * width + travelled)
                            bar.own = true
                            val before = latestKey
                            try {
                                if (forward) latestNext?.invoke() else latestPrevious?.invoke()
                                withTimeoutOrNull(SwipeSwapTimeoutMs) {
                                    while (latestKey == before) delay(FrameMs)
                                }
                                if (mine != bar.generation) return@launch
                                if (latestKey == before) {
                                    bar.exit.animateTo(0f, latestSpec())
                                } else {
                                    bar.shownKey = latestKey
                                    bar.shown = latestItem
                                    coroutineScope {
                                        launch { bar.exit.animateTo(bar.direction * width, latestSpec()) }
                                        launch { bar.enter.animateTo(0f, latestSpec()) }
                                    }
                                }
                            } finally {
                                bar.own = false
                                if (mine == bar.generation) {
                                    bar.outgoing = null
                                    bar.exit.snapTo(0f)
                                    bar.enter.snapTo(0f)
                                }
                            }
                        }
                    },
                ) { change, amount ->
                    change.consume()
                    val proposing = bar.drag + amount
                    val damp = (proposing < 0f && latestNext == null) ||
                        (proposing > 0f && latestPrevious == null)
                    bar.drag += if (damp) amount * 0.22f else amount
                }
            }
            .quietClickable(role = Role.Button, onClick = onOpen),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .padding(start = 12.dp, top = 8.dp, bottom = 7.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp)
                    .clipToBounds()
                    .onSizeChanged { bar.width = it.width },
            ) {
                bar.outgoing?.let { leaving ->
                    MiniCarouselContent(
                        item = leaving,
                        showPlayingBars = false,
                        coverSlot = coverSlot,
                        modifier = Modifier.graphicsLayer { translationX = bar.exit.value },
                    )
                }
                if (bar.outgoing == null) {
                    peek?.let { neighbor ->
                        MiniCarouselContent(
                            item = neighbor,
                            showPlayingBars = false,
                            coverSlot = coverSlot,
                            modifier = Modifier.graphicsLayer {
                                translationX = bar.drag + side * bar.width.toFloat()
                            },
                        )
                    }
                }
                MiniCarouselContent(
                    item = item,
                    showPlayingBars = isPlaying && !isBusy && item.error == null,
                    coverSlot = coverSlot,
                    modifier = Modifier.graphicsLayer { translationX = bar.enter.value + bar.drag },
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                MiniPlayProgressButton(
                    isPlaying = isPlaying,
                    isBusy = isBusy,
                    isRetry = isRetry,
                    onClick = onToggle,
                )
                if (onTrailingClick != null && trailingIcon != null) {
                    IconButton(
                        onClick = onTrailingClick,
                        enabled = trailingEnabled,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = trailingIcon,
                            contentDescription = trailingContentDescription,
                            tint = MaterialTheme.colorScheme.onSurface.copy(
                                alpha = if (trailingEnabled) 0.86f else 0.28f,
                            ),
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            }
        }
        // Delicate inset bottom progress line nestled cleanly inside the floating capsule
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .heightIn(min = 2.dp)
                .drawBehind {
                    val h = 2.dp.toPx()
                    val y = h / 2f
                    drawLine(
                        color = trackColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = h,
                        cap = StrokeCap.Round,
                    )
                    val fraction = (progressProvider() ?: 0f).coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        drawLine(
                            color = progressColor,
                            start = Offset(0f, y),
                            end = Offset((size.width * fraction).coerceAtLeast(h), y),
                            strokeWidth = h,
                            cap = StrokeCap.Round,
                        )
                    }
                },
        )
    }
}

private fun settleMiniCarousel(
    bar: MiniCarouselState,
    scope: CoroutineScope,
    spec: () -> FiniteAnimationSpec<Float>,
) {
    val travelled = bar.drag
    bar.drag = 0f
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
        val mine = ++bar.generation
        bar.enter.snapTo(travelled)
        bar.enter.animateTo(0f, spec())
        if (mine == bar.generation) runCatching { bar.enter.snapTo(0f) }
    }
}

@Composable
private fun MiniCarouselContent(
    item: MiniCarouselItem,
    showPlayingBars: Boolean,
    coverSlot: (@Composable (MiniCarouselItem) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val coverShape = RoundedCornerShape(MiniCoverCorner)
    val rimColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(MiniCoverSize)
                .shadow(
                    elevation = 3.dp,
                    shape = coverShape,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.18f),
                )
                .clip(coverShape)
                .border(0.5.dp, rimColor, coverShape),
            contentAlignment = Alignment.Center,
        ) {
            if (coverSlot != null) {
                coverSlot(item)
            } else {
                BookCover(
                    title = item.title,
                    coverPath = item.coverPath,
                    size = MiniCoverSize,
                    corner = MiniCoverCorner,
                    framed = false,
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    letterSpacing = (-0.2).sp,
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val supporting = item.error ?: item.subtitle
            if (supporting.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showPlayingBars) {
                        TxPlayingBars(
                            isPlaying = true,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(end = 5.dp)
                                .size(11.dp),
                        )
                    }
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                        ),
                        color = if (item.error != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayProgressButton(
    isPlaying: Boolean,
    isBusy: Boolean,
    isRetry: Boolean,
    onClick: () -> Unit,
) {
    val controlInk = MaterialTheme.colorScheme.onSurface

    IconButton(
        onClick = onClick,
        modifier = Modifier.size(40.dp),
    ) {
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(
                targetState = Triple(isBusy, isRetry, isPlaying),
                animationSpec = tween(160),
                label = "miniPlayGlyph",
            ) { (busy, retry, playing) ->
                when {
                    busy -> CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = controlInk,
                        strokeCap = StrokeCap.Round,
                    )
                    retry -> Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "重试",
                        tint = controlInk,
                        modifier = Modifier.size(18.dp),
                    )
                    else -> PlayPauseGlyph(
                        isPlaying = playing,
                        tint = controlInk,
                        size = 21.dp,
                    )
                }
            }
        }
    }
}

@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onNext: (() -> Unit)? = null,
    onPrevious: (() -> Unit)? = null,
) {
    val loading = state.isPreparing || state.isBuffering
    val smoothPosition = rememberSmoothPositionMs(
        targetMs = state.positionMs,
        animate = state.isPlaying,
    )
    val subtitle = when {
        state.isPreparing -> stringResource(R.string.loading_chapter)
        state.isBuffering -> stringResource(R.string.buffering)
        else -> state.chapterTitle.orEmpty()
    }
    val bookTitle = state.bookTitle.orEmpty()
    val current = MiniCarouselItem(
        key = "book:${state.bookId}:${state.chapterId ?: state.chapterIndex}",
        title = bookTitle,
        subtitle = subtitle,
        coverPath = state.coverPath,
    )
    val previousItem = state.previousChapterTitle?.takeIf { onPrevious != null }?.let { prev ->
        MiniCarouselItem(
            key = "book:${state.bookId}:prev:$prev",
            title = bookTitle,
            subtitle = prev,
            coverPath = state.coverPath,
        )
    }
    val nextItem = state.nextChapterTitle?.takeIf { onNext != null }?.let { next ->
        MiniCarouselItem(
            key = "book:${state.bookId}:next:$next",
            title = bookTitle,
            subtitle = next,
            coverPath = state.coverPath,
        )
    }
    val durationMs = state.durationMs

    val hasPrev = onPrevious != null && (state.previousChapterTitle != null || state.chapterIndex > 0)
    val hasNext = onNext != null && (
        state.nextChapterTitle != null ||
            (state.chapterCount > 0 && state.chapterIndex + 1 < state.chapterCount)
        )

    UnifiedCarouselMiniPlayer(
        item = current,
        previousItem = previousItem,
        nextItem = nextItem,
        isPlaying = state.isPlaying,
        isBusy = loading,
        progressProvider = {
            if (durationMs > 0L) (smoothPosition.value / durationMs.toFloat()).coerceIn(0f, 1f) else null
        },
        onOpen = onOpen,
        onToggle = onToggle,
        onNext = onNext.takeIf { hasNext || state.chapterCount == 0 },
        onPrevious = onPrevious.takeIf { hasPrev },
        trailingIcon = if (onNext != null) Icons.Rounded.SkipNext else null,
        trailingContentDescription = stringResource(R.string.next_chapter),
        trailingEnabled = hasNext || state.chapterCount == 0,
        onTrailingClick = onNext,
    )
}
