package com.tingxia.app.music.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.data.MusicTrackEntity
import com.tingxia.app.music.lyrics.CoverCandidate
import com.tingxia.app.music.lyrics.LrcParser
import com.tingxia.app.music.lyrics.LyricCandidate
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.ui.player.PulsingDots
import com.tingxia.app.ui.player.rememberSmoothPositionMs
import com.tingxia.app.ui.theme.TingXiaTheme
import java.util.Locale
import kotlin.math.abs

/**
 * Spacious Apple Music / Salt Player synced lyrics stage:
 * - Borderless top track strip (tap thumbnail to return to cover)
 * - Generous 6–8 line viewport with feathered top/bottom edges
 * - Smooth 60fps interpolated active-line tracking & tap-to-seek
 */
@Composable
internal fun MusicLyricsPanel(
    viewModel: MusicViewModel,
    lyricFontSize: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    item: MusicItem? = null,
    liked: Boolean = false,
    showIdentityBar: Boolean = false,
    onSwitchToCover: (() -> Unit)? = null,
    onToggleLike: (() -> Unit)? = null,
    onCorrect: () -> Unit,
    onAddToPlaylist: (() -> Unit)? = null,
    onOpenSource: (() -> Unit)? = null,
    onCopyDiagnostics: (() -> Unit)? = null,
    diagnosticsCopied: Boolean = false,
) {
    val track by viewModel.metadata.track.collectAsStateWithLifecycle()
    val state by viewModel.metadata.state.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val lyrics = remember(track?.lyrics) {
        track?.lyrics?.let { runCatching { LrcParser.parse(it) }.getOrNull() }
    }
    val list = rememberLazyListState()
    var follow by remember(track?.id, track?.lyrics) { mutableStateOf(true) }
    val dragging by list.interactionSource.collectIsDraggedAsState()
    val haptics = LocalHapticFeedback.current
    var viewportHeight by remember { mutableIntStateOf(0) }
    val systemFontScale = LocalDensity.current.fontScale

    val smoothPosition = rememberSmoothPositionMs(
        targetMs = playback.positionMs,
        animate = playback.isPlaying && lyrics?.synced == true,
    )
    val index = lyrics?.activeIndex(
        smoothPosition.value.toLong(),
        track?.lyricOffsetMs ?: 0,
    ) ?: -1

    LaunchedEffect(dragging) {
        if (dragging) follow = false
    }
    LaunchedEffect(index, follow, track?.lyrics, lyricFontSize, systemFontScale, viewportHeight) {
        if (follow && index >= 0 && viewportHeight > 0) {
            val scrollOffset = if (viewportHeight > 280 && lyricFontSize <= 24 && systemFontScale <= 1.25f) {
                -(viewportHeight * 0.24f).toInt()
            } else {
                0
            }
            runCatching { list.animateScrollToItem(index, scrollOffset) }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (showIdentityBar && item != null) {
            LyricsTrackIdentityStrip(
                item = item,
                liked = liked,
                hasMedia = playback.hasMedia,
                diagnosticsCopied = diagnosticsCopied,
                onTapCover = onSwitchToCover,
                onToggleLike = onToggleLike,
                onOpenMetadata = onCorrect,
                onAddToPlaylist = onAddToPlaylist ?: {},
                onOpenSource = onOpenSource ?: {},
                onRetrySource = viewModel::retry,
                onCopyDiagnostics = onCopyDiagnostics ?: {},
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (compact) 4.dp else 10.dp),
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { viewportHeight = it.height },
            contentAlignment = Alignment.Center,
        ) {
            when {
                lyrics?.synced == true -> {
                    LazyColumn(
                        state = list,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalEdgeFade(topFadeFraction = 0.06f, bottomFadeFraction = 0.12f),
                        contentPadding = PaddingValues(
                            top = if (compact) 12.dp else 22.dp,
                            bottom = if (compact) 36.dp else 68.dp,
                            end = 8.dp,
                        ),
                    ) {
                        itemsIndexed(lyrics.lines) { i, line ->
                            val isActive = index == i
                            val distance = if (index < 0) 2 else abs(i - index)
                            val targetAlpha = when {
                                isActive -> 0.98f
                                distance == 1 -> 0.66f
                                distance == 2 -> 0.56f
                                else -> 0.50f
                            }
                            val lineAlpha by animateFloatAsState(
                                targetValue = targetAlpha,
                                animationSpec = tween(260, easing = FastOutSlowInEasing),
                                label = "lyricAlpha",
                            )
                            val lineScale by animateFloatAsState(
                                targetValue = if (isActive) 1.02f else 0.98f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                                label = "lyricScale",
                            )
                            val parts = remember(line.text) {
                                line.text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val seekTarget = lyrics
                                            .seekPosition(i, track?.lyricOffsetMs ?: 0)
                                            .coerceAtMost(
                                                playback.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE,
                                            )
                                        viewModel.seek(seekTarget)
                                        follow = true
                                    }
                                    .padding(
                                        vertical = if (compact) 7.dp else 10.dp,
                                        horizontal = 2.dp,
                                    )
                                    .graphicsLayer {
                                        scaleX = lineScale
                                        scaleY = lineScale
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                    },
                            ) {
                                if (parts.isEmpty()) {
                                    if (isActive && playback.isPlaying) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(vertical = 4.dp),
                                        ) {
                                            PulsingDots(color = Color.White, dotRadius = 3.5.dp)
                                        }
                                    } else {
                                        Text(
                                            text = "•  •  •",
                                            fontSize = (lyricFontSize * 0.80f).sp,
                                            fontFamily = FontFamily.SansSerif,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White.copy(alpha = lineAlpha),
                                        )
                                    }
                                } else {
                                    Text(
                                        text = parts.first(),
                                        fontSize = lyricFontSize.sp,
                                        lineHeight = (lyricFontSize * 1.36f).sp,
                                        fontFamily = FontFamily.SansSerif,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White.copy(alpha = lineAlpha),
                                    )
                                    if (parts.size > 1) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = parts.drop(1).joinToString(" / "),
                                            fontSize = (lyricFontSize * 0.72f).coerceAtLeast(13f).sp,
                                            lineHeight = (lyricFontSize * 1.05f).coerceAtLeast(18f).sp,
                                            fontFamily = FontFamily.SansSerif,
                                            fontWeight = FontWeight.Medium,
                                            color = Color.White.copy(alpha = (lineAlpha * 0.75f).coerceAtMost(0.78f)),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                lyrics?.plain?.isNotBlank() == true -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalEdgeFade(topFadeFraction = 0.05f, bottomFadeFraction = 0.08f)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 12.dp, horizontal = 2.dp),
                    ) {
                        Text(
                            text = lyrics.plain,
                            fontSize = lyricFontSize.sp,
                            lineHeight = (lyricFontSize * 1.60f).sp,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.90f),
                        )
                    }
                }
                else -> {
                    EmptyLyricsStage(
                        isInstrumental = track?.lyrics == "",
                        autoLoading = state.autoLoading,
                        status = state.status,
                        onCorrect = onCorrect,
                    )
                }
            }

            // Floating "回到当前句" capsule only when user has scrolled away manually
            androidx.compose.animation.AnimatedVisibility(
                visible = !follow && lyrics?.synced == true,
                enter = fadeIn(tween(180)) + scaleIn(tween(200), initialScale = 0.88f),
                exit = fadeOut(tween(140)) + scaleOut(tween(160), targetScale = 0.88f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 8.dp),
            ) {
                Surface(
                    onClick = { follow = true },
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.20f),
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Default.MyLocation,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "回到当前句",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Borderless Apple Music-style top track strip for the Lyrics page.
 */
@Composable
private fun LyricsTrackIdentityStrip(
    item: MusicItem,
    liked: Boolean,
    hasMedia: Boolean,
    diagnosticsCopied: Boolean,
    onTapCover: (() -> Unit)?,
    onToggleLike: (() -> Unit)?,
    onOpenMetadata: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenSource: () -> Unit,
    onRetrySource: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .then(if (onTapCover != null) Modifier.clickable(onClick = onTapCover) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicArt(
                item = item,
                corner = 8.dp,
                modifier = Modifier.size(44.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.artist.ifBlank { "未知艺术家" },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = Color.White.copy(alpha = 0.58f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onToggleLike != null) {
                SubtleCircleLikeButton(
                    liked = liked,
                    onClick = onToggleLike,
                )
            }
            MusicPlayerMoreMenuButton(
                hasMedia = hasMedia,
                diagnosticsCopied = diagnosticsCopied,
                onOpenMetadata = onOpenMetadata,
                onAddToPlaylist = onAddToPlaylist,
                onOpenSource = onOpenSource,
                onRetrySource = onRetrySource,
                onCopyDiagnostics = onCopyDiagnostics,
            )
        }
    }
}

@Composable
private fun EmptyLyricsStage(
    isInstrumental: Boolean,
    autoLoading: Boolean,
    status: String,
    onCorrect: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (autoLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = Color.White.copy(alpha = 0.85f),
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Default.Lyrics,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = when {
                isInstrumental -> "纯音乐，无歌词"
                autoLoading -> "正在匹配歌词…"
                else -> "暂无歌词"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.88f),
            textAlign = TextAlign.Center,
        )
        if (status.isNotBlank()) {
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.52f),
                textAlign = TextAlign.Center,
            )
        }
        Surface(
            onClick = onCorrect,
            shape = RoundedCornerShape(10.dp),
            color = Color.White.copy(alpha = 0.14f),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "搜索或导入歌词",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun LyricOffsetControls(offset: Long, adjust: (Long?) -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { adjust(-500) }) {
                Text("-0.5s")
            }
            TextButton(onClick = { adjust(null) }) {
                Text(
                    text = String.format(Locale.ROOT, "%+.1fs · 归零", offset / 1000.0),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                )
            }
            TextButton(onClick = { adjust(500) }) {
                Text("+0.5s")
            }
        }
    }
}

/**
 * Clean Lyrics & Cover Sheet ("歌词与封面"):
 * 3 tabs: 歌词 · 封面 · 设置 (including lyric font size, timeline offset, and track metadata).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MusicMetadataSheet(
    viewModel: MusicViewModel,
    lyricFontSize: Int = 22,
    onLyricFontSizeChange: (Int) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val controller = viewModel.metadata
    val state by controller.state.collectAsStateWithLifecycle()
    val track by controller.track.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val keyboard = LocalSoftwareKeyboardController.current
    var editing by remember(track?.id) { mutableStateOf(false) }
    var tab by remember(track?.id) { mutableIntStateOf(0) }
    var importTrack by rememberSaveable { mutableStateOf<String?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = importTrack
        if (uri != null && id != null) controller.import(id, context.contentResolver, uri)
        importTrack = null
    }

    val fontSizes = listOf(18, 22, 26)
    val fontSizeIndex = fontSizes.indexOfFirst { lyricFontSize <= it }.let { if (it < 0) 2 else it }

    TingXiaTheme(darkTheme = true, dynamicColor = false) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            DarkSheetSystemBars()
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .heightIn(max = 680.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Column {
                        Text(
                            text = "歌词与封面",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = track?.displayTitle.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(12.dp))
                        MusicSegmentedSwitch(
                            options = listOf("歌词", "封面", "设置"),
                            selectedIndex = tab,
                            onSelect = { tab = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (tab == 0 || tab == 1) {
                    val isCoverTab = tab == 1
                    item {
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = controller::query,
                            label = { Text(if (isCoverTab) "歌名 / 歌手 / 专辑" else "歌名 / 歌手") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            trailingIcon = {
                                TextButton(
                                    onClick = {
                                        keyboard?.hide()
                                        controller.search(isCoverTab)
                                    },
                                    enabled = state.query.isNotBlank() && !state.loading,
                                ) {
                                    Text("搜索")
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (state.query.isNotBlank() && !state.loading) {
                                        keyboard?.hide()
                                        controller.search(isCoverTab)
                                    }
                                },
                            ),
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                keyboard?.hide()
                                controller.search(isCoverTab)
                            },
                            enabled = state.query.isNotBlank() && !state.loading,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(
                                if (isCoverTab) Icons.Default.Album else Icons.Default.Lyrics,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isCoverTab) "在线查找封面" else "在线查找歌词")
                        }
                        if (state.loading) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                            )
                        }
                        state.error?.let {
                            Text(
                                text = it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        if (state.status.isNotBlank()) {
                            Text(
                                text = state.status,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }

                    if (!isCoverTab) {
                        itemsIndexed(state.lyrics, key = { _, row -> row.id }) { _, candidate ->
                            LyricCandidateCard(
                                candidate = candidate,
                                isSelected = track?.lyricSource == candidate.source,
                                onChoose = { controller.choose(candidate) },
                                onOpenSource = {
                                    runCatching { uriHandler.openUri("https://lrclib.net/api/get/${candidate.id}") }
                                },
                            )
                        }
                    } else {
                        val pairs = state.covers.chunked(2)
                        itemsIndexed(pairs, key = { idx, _ -> "cover_pair_$idx" }) { _, rowCovers ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowCovers.forEach { candidate ->
                                    CoverCandidateTile(
                                        candidate = candidate,
                                        isSelected = track?.coverSource == candidate.source && track?.customCover == null,
                                        onChoose = { controller.cover(candidate) },
                                        onOpenSource = {
                                            runCatching { uriHandler.openUri("https://www.deezer.com/track/${candidate.id}") }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (rowCovers.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                if (tab == 0) {
                    item {
                        FilledTonalButton(
                            onClick = {
                                importTrack = track?.id
                                importer.launch(
                                    arrayOf(
                                        "text/*",
                                        "application/lrc",
                                        "application/x-lrc",
                                        "application/octet-stream",
                                        "application/x-subrip",
                                    ),
                                )
                            },
                            enabled = track != null,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("导入本地 LRC 歌词")
                        }
                    }
                }

                if (tab == 2) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("歌词字号", style = MaterialTheme.typography.titleSmall)
                                MusicSegmentedSwitch(
                                    options = listOf("紧凑", "标准", "醒目"),
                                    selectedIndex = fontSizeIndex,
                                    onSelect = { idx -> onLyricFontSizeChange(fontSizes[idx]) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                Text("时间轴偏移", style = MaterialTheme.typography.titleSmall)
                                LyricOffsetControls(track?.lyricOffsetMs ?: 0, controller::offset)
                            }
                        }
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("曲目信息", style = MaterialTheme.typography.titleSmall)
                                OutlinedButton(
                                    onClick = { editing = true },
                                    enabled = track != null,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("编辑歌名、歌手与封面链接")
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("自动匹配歌词", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "播放时按歌手与时长自动查找",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = track?.autoMatchEnabled == true,
                                        onCheckedChange = controller::auto,
                                        enabled = track != null,
                                    )
                                }
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    TextButton(onClick = { controller.reset("lyrics") }) { Text("重置歌词") }
                                    TextButton(onClick = { controller.reset("cover") }) { Text("重置封面") }
                                    TextButton(onClick = { controller.reset("names") }) { Text("重置歌名") }
                                    TextButton(
                                        onClick = controller::retryAutomatic,
                                        enabled = !state.autoLoading && track?.autoMatchEnabled == true,
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("重新匹配")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (editing && track != null) {
            MusicInformationDialog(track!!, { editing = false }) { title, artist, cover ->
                controller.information(title, artist, cover)
                editing = false
            }
        }
    }
}

@Composable
private fun LyricCandidateCard(
    candidate: LyricCandidate,
    isSelected: Boolean,
    onChoose: () -> Unit,
    onOpenSource: () -> Unit,
) {
    val badgeText = when {
        candidate.instrumental -> "纯音乐"
        !candidate.syncedLyrics.isNullOrBlank() -> "同步"
        candidate.content != null -> "纯文本"
        else -> "无内容"
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (isSelected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = candidate.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOf(candidate.artist, candidate.album)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${musicTime(candidate.durationMs)} · LRCLIB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = onOpenSource, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "查看来源",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    FilledTonalButton(
                        onClick = onChoose,
                        enabled = candidate.content != null || candidate.instrumental,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(32.dp),
                    ) {
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(if (isSelected) "已选" else "使用", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverCandidateTile(
    candidate: CoverCandidate,
    isSelected: Boolean,
    onChoose: () -> Unit,
    onOpenSource: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onChoose,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (isSelected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                MusicAlbumCover(
                    title = candidate.title,
                    coverUrl = candidate.url,
                    corner = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(136.dp),
                )
                IconButton(
                    onClick = onOpenSource,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(28.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "查看来源",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = candidate.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = candidate.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isSelected) "已应用" else musicTime(candidate.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MusicInformationDialog(
    track: MusicTrackEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var title by remember(track.id) { mutableStateOf(track.customTitle ?: track.title) }
    var artist by remember(track.id) { mutableStateOf(track.customArtist.orEmpty()) }
    var cover by remember(track.id) { mutableStateOf(track.customCover.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("曲目信息") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "视频作者：${track.artist.ifBlank { "未知" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(300) },
                    label = { Text("歌名") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it.take(300) },
                    label = { Text("歌手") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = cover,
                    onValueChange = { cover = it.take(2048) },
                    label = { Text("封面 HTTPS 链接（可选）") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title, artist, cover) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
