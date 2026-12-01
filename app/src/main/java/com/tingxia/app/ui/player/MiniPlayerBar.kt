package com.tingxia.app.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tingxia.app.R
import com.tingxia.app.player.PlayerUiState
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.contrastInk
import com.tingxia.app.ui.theme.rememberCoverAccent

@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onNext: (() -> Unit)? = null,
    onPrevious: (() -> Unit)? = null,
) {
    val dark = LocalAppDarkTheme.current
    val haptics = LocalHapticFeedback.current
    val accent by animateColorAsState(
        targetValue = rememberCoverAccent(state.coverPath),
        animationSpec = tween(400),
        label = "miniCoverAccent",
    )
    val baseSurface = if (dark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surface
    }
    val containerColor = lerp(baseSurface, accent, if (dark) 0.20f else 0.11f)
    val playDiscInk = accent.contrastInk()
    val progressColor = accent
    val trackColor = accent.copy(alpha = if (dark) 0.22f else 0.16f)
    val loading = state.isPreparing || state.isBuffering
    val smoothPosition = rememberSmoothPositionMs(
        targetMs = state.positionMs,
        animate = state.isPlaying,
    )
    var hDrag by remember { mutableFloatStateOf(0f) }
    var vDrag by remember { mutableFloatStateOf(0f) }

    Surface(
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(15.dp),
        tonalElevation = 0.dp,
        shadowElevation = if (dark) 8.dp else 5.dp,
        border = BorderStroke(0.75.dp, accent.copy(alpha = if (dark) 0.30f else 0.22f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .pointerInput(onNext, onPrevious) {
                detectHorizontalDragGestures(
                    onDragStart = { hDrag = 0f },
                    onHorizontalDrag = { _, dragAmount -> hDrag += dragAmount },
                    onDragEnd = {
                        val threshold = 56.dp.toPx()
                        if (hDrag < -threshold && onNext != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNext()
                        } else if (hDrag > threshold && onPrevious != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPrevious()
                        }
                        hDrag = 0f
                    },
                )
            }
            .pointerInput(onOpen) {
                detectVerticalDragGestures(
                    onDragStart = { vDrag = 0f },
                    onVerticalDrag = { _, dragAmount -> vDrag += dragAmount },
                    onDragEnd = {
                        if (vDrag < -32.dp.toPx()) onOpen()
                        vDrag = 0f
                    },
                )
            }
            .clickable(onClick = onOpen),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCover(
                    title = state.bookTitle.orEmpty(),
                    coverPath = state.coverPath,
                    size = 40.dp,
                    corner = 7.dp,
                    framed = true,
                )
                Spacer(modifier = Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.bookTitle.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    AnimatedContent(
                        targetState = when {
                            state.isPreparing -> stringResource(R.string.loading_chapter)
                            state.isBuffering -> stringResource(R.string.buffering)
                            else -> state.chapterTitle.orEmpty()
                        },
                        transitionSpec = {
                            (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 })
                                .togetherWith(fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 3 })
                        },
                        label = "miniSubtitle",
                        modifier = Modifier.fillMaxWidth(),
                    ) { line ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.isPlaying && !loading) {
                                Icon(
                                    Icons.Default.GraphicEq,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier
                                        .padding(end = 4.dp)
                                        .size(13.dp),
                                )
                            }
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accent,
                        contentColor = playDiscInk,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Crossfade(targetState = loading, animationSpec = tween(180), label = "miniBusy") { busy ->
                                if (busy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = playDiscInk,
                                        strokeCap = StrokeCap.Round,
                                    )
                                } else {
                                    PlayPauseGlyph(
                                        isPlaying = state.isPlaying,
                                        tint = playDiscInk,
                                        size = 22.dp,
                                    )
                                }
                            }
                        }
                    }
                }
                if (onNext != null) {
                    IconButton(
                        onClick = onNext,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Default.SkipNext,
                            contentDescription = stringResource(R.string.next_chapter),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(trackColor)
                    .drawWithContent {
                        drawContent()
                        val fraction = if (state.durationMs > 0) {
                            (smoothPosition.value / state.durationMs).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        if (fraction > 0f) {
                            drawRect(
                                color = progressColor,
                                topLeft = Offset.Zero,
                                size = Size(size.width * fraction, size.height),
                            )
                        }
                    },
            )
        }
    }
}
