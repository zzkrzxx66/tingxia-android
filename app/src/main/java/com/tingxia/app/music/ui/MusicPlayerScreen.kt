package com.tingxia.app.music.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.playback.MusicPlaybackState
import com.tingxia.app.player.SleepTimerMode
import com.tingxia.app.ui.player.PlayPauseGlyph
import com.tingxia.app.ui.player.PlayerSegmentedPill
import com.tingxia.app.ui.player.PlayerSleepPopup
import com.tingxia.app.ui.player.rememberSmoothPositionMs
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.TingXiaTheme
import com.tingxia.app.ui.theme.contrastInk
import com.tingxia.app.ui.theme.rememberCoverAccent
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerScreen(
    viewModel: MusicViewModel,
    onBack: () -> Unit,
    onSleep: (Int) -> Unit,
    sleepLabel: String,
    sleepMode: SleepTimerMode = SleepTimerMode.Off,
    sleepRemainingMs: Long? = null,
    onExtendSleep: () -> Unit = {},
) {
    val state by viewModel.playback.collectAsStateWithLifecycle()
    val liked by viewModel.liked.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var queue by remember { mutableStateOf(false) }
    var playlist by remember { mutableStateOf(false) }
    var sleep by remember { mutableStateOf(false) }
    var customSleepDialog by remember { mutableStateOf(false) }
    var customSleepMinutes by remember { mutableStateOf("20") }
    var lyrics by rememberSaveable { mutableStateOf(false) }
    var correction by remember { mutableStateOf(false) }
    val track by viewModel.metadata.track.collectAsStateWithLifecycle()
    var sourceError by remember { mutableStateOf<String?>(null) }
    var diagnosticsCopied by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val lyricFontSize by viewModel.lyricFontSize.collectAsStateWithLifecycle()
    val onLyricFontSizeChange: (Int) -> Unit = viewModel::setLyricFontSize

    val copyDiagnostics = {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
            ClipData.newPlainText("听匣播放诊断", viewModel.playbackDiagnosticReport()),
        )
        diagnosticsCopied = true
    }
    LaunchedEffect(diagnosticsCopied) {
        if (diagnosticsCopied) {
            delay(2_000)
            diagnosticsCopied = false
        }
    }

    val uriHandler = LocalUriHandler.current
    val item = track?.takeIf { it.id == state.item?.stableId }?.item() ?: state.item
    val accent by animateColorAsState(
        targetValue = rememberCoverAccent(item?.cover),
        animationSpec = tween(550),
        label = "musicPlayerAccent",
    )

    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val systemBars = window?.let { WindowCompat.getInsetsController(it, view) }
        val wasLightStatus = systemBars?.isAppearanceLightStatusBars ?: false
        val wasLightNavigation = systemBars?.isAppearanceLightNavigationBars ?: false
        systemBars?.isAppearanceLightStatusBars = false
        systemBars?.isAppearanceLightNavigationBars = false
        onDispose {
            systemBars?.isAppearanceLightStatusBars = wasLightStatus
            systemBars?.isAppearanceLightNavigationBars = wasLightNavigation
        }
    }

    val sleepActive = sleepRemainingMs != null || sleepMode is SleepTimerMode.EndOfChapter
    val sleepShortLabel = when {
        sleepRemainingMs != null -> {
            val m = (sleepRemainingMs / 60_000).toInt()
            val s = ((sleepRemainingMs % 60_000) / 1000).toInt()
            "%d:%02d".format(m, s)
        }
        sleepMode is SleepTimerMode.EndOfChapter -> "本曲完"
        else -> null
    }

    val openSourceVideo: () -> Unit = {
        item?.let {
            try {
                uriHandler.openUri(it.webUrl)
            } catch (_: Exception) {
                sourceError = "没有可用的浏览器"
            }
        }
    }

    TingXiaTheme(darkTheme = true, dynamicColor = false) {
        val activeAccent = rememberCoverAccent(item?.cover)
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize()) {
                MusicPlayerBackdrop(
                    coverUrl = item?.cover.orEmpty(),
                    title = item?.title ?: "音乐",
                    accent = accent,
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
                    // Clean modal top bar with grabber + contextual source label & collapse affordance
                    var dismissDrag by remember { mutableFloatStateOf(0f) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragStart = { dismissDrag = 0f },
                                    onVerticalDrag = { _, dragAmount -> dismissDrag += dragAmount },
                                    onDragEnd = {
                                        if (dismissDrag > 36.dp.toPx()) onBack()
                                        dismissDrag = 0f
                                    },
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp, bottom = 2.dp)
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.24f)),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = "收起播放器",
                                    tint = Color.White.copy(alpha = 0.85f),
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (item != null && state.hasMedia) {
                                PlayerSegmentedPill(
                                    leftLabel = "封面",
                                    rightLabel = "歌词",
                                    selectedIndex = if (lyrics) 1 else 0,
                                    onSelect = { idx -> lyrics = idx == 1 },
                                )
                            } else {
                                Text(
                                    text = "正在播放",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.70f),
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.size(40.dp))
                        }
                    }

                    if (item == null || !state.hasMedia) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            if (state.isPreparing) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(32.dp),
                                )
                                Spacer(Modifier.height(16.dp))
                            }
                            Text(
                                text = if (state.isPreparing) "正在准备音乐…" else "暂未播放音乐",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White.copy(alpha = 0.90f),
                            )
                            state.error?.let {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = it,
                                    color = Color(0xFFFFB4AB),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            TextButton(onClick = onBack) {
                                Text("返回资料库", color = Color.White)
                            }
                        }
                    } else {
                        MusicPlayerContent(
                            viewModel = viewModel,
                            state = state,
                            item = item,
                            liked = item.stableId in liked,
                            lyrics = lyrics,
                            onLyrics = { lyrics = it },
                            lyricFontSize = lyricFontSize,
                            accent = activeAccent,
                            sleepActive = sleepActive,
                            sleepShortLabel = sleepShortLabel,
                            sleepAccessibilityLabel = sleepLabel,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            onCorrect = { correction = true },
                            onAddToPlaylist = { playlist = true },
                            onSource = openSourceVideo,
                            onSleep = { sleep = true },
                            onQueue = { queue = true },
                            onCopyDiagnostics = copyDiagnostics,
                            diagnosticsCopied = diagnosticsCopied,
                        )
                    }
                }

                PlayerSleepPopup(
                    visible = sleep,
                    sleepRemainingMs = sleepRemainingMs,
                    sleepMode = sleepMode,
                    bottomOffsetDp = 72f,
                    onSleepMinutes = { minutes -> onSleep(minutes) },
                    onSleepEndOfChapter = { onSleep(-1) },
                    onExtendSleep = onExtendSleep,
                    onCustomDuration = { customSleepDialog = true },
                    onDismiss = { sleep = false },
                    endOfItemLabel = "本曲结束",
                    endOfItemStatusLabel = "本曲播完后暂停",
                )
            }
        }

        if (queue) {
            MusicQueueSheet(state = state, viewModel = viewModel) { queue = false }
        }
        if (correction && item != null) {
            MusicMetadataSheet(
                viewModel = viewModel,
                lyricFontSize = lyricFontSize,
                onLyricFontSizeChange = onLyricFontSizeChange,
                onDismiss = { correction = false },
            )
        }
        if (playlist && item != null) {
            PlaylistPicker(playlists, { playlist = false }) {
                viewModel.addToPlaylist(it, item)
                playlist = false
            }
        }
        if (customSleepDialog) {
            val parsed = customSleepMinutes.toIntOrNull()
            val valid = parsed != null && parsed in 1..1440
            AlertDialog(
                onDismissRequest = { customSleepDialog = false },
                title = { Text("自定义睡眠定时") },
                text = {
                    OutlinedTextField(
                        value = customSleepMinutes,
                        onValueChange = { v -> if (v.all(Char::isDigit)) customSleepMinutes = v.take(4) },
                        label = { Text("分钟（1–1440）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = customSleepMinutes.isNotEmpty() && !valid,
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = valid,
                        onClick = {
                            if (parsed != null) onSleep(parsed)
                            customSleepDialog = false
                        },
                    ) { Text("开始") }
                },
                dismissButton = {
                    TextButton(onClick = { customSleepDialog = false }) { Text("取消") }
                },
            )
        }
        sourceError?.let { error ->
            AlertDialog(
                onDismissRequest = { sourceError = null },
                text = { Text(error) },
                confirmButton = {
                    TextButton(onClick = { sourceError = null }) { Text("知道了") }
                },
            )
        }
    }
}

/**
 * Subtle circular `•••` menu button shared between Cover track header and Lyrics top strip.
 */
@Composable
internal fun MusicPlayerMoreMenuButton(
    hasMedia: Boolean,
    diagnosticsCopied: Boolean,
    onOpenMetadata: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenSource: () -> Unit,
    onRetrySource: () -> Unit,
    onCopyDiagnostics: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { expanded = true },
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.10f),
            modifier = Modifier.size(32.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.MoreHoriz,
                    contentDescription = "更多操作",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("歌词与封面") },
                leadingIcon = { Icon(Icons.Default.Lyrics, contentDescription = null) },
                onClick = { expanded = false; onOpenMetadata() },
            )
            DropdownMenuItem(
                text = { Text("加入歌单") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                onClick = { expanded = false; onAddToPlaylist() },
            )
            DropdownMenuItem(
                text = { Text("打开原视频") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                onClick = { expanded = false; onOpenSource() },
            )
            DropdownMenuItem(
                text = { Text("重新解析音源") },
                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                onClick = { expanded = false; onRetrySource() },
                enabled = hasMedia,
            )
            DropdownMenuItem(
                text = { Text(if (diagnosticsCopied) "诊断已复制" else "复制播放诊断") },
                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                onClick = { expanded = false; onCopyDiagnostics() },
            )
        }
    }
}

/**
 * Dark Up-Next Queue Sheet with flush borderless rows and inline playback mode controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicQueueSheet(
    state: MusicPlaybackState,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()
    val currentIdx = remember(state.queue, state.currentId) {
        state.queue.indexOfFirst { it.id == state.currentId }
    }
    LaunchedEffect(currentIdx) {
        if (currentIdx >= 0) {
            runCatching { listState.scrollToItem((currentIdx - 1).coerceAtLeast(0)) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        DarkSheetSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "待播清单",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "共 ${state.queue.size} 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = {
                        viewModel.clearQueue()
                        onDismiss()
                    },
                ) {
                    Icon(
                        Icons.Default.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("清空")
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QueueModeChip(
                    icon = if (state.repeatMode == 1) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    label = repeatLabel(state.repeatMode),
                    active = state.repeatMode != 0,
                    onClick = viewModel::cycleRepeat,
                    modifier = Modifier.weight(1f),
                )
                QueueModeChip(
                    icon = Icons.Default.Shuffle,
                    label = if (state.shuffleEnabled) "随机播放 · 开" else "随机播放",
                    active = state.shuffleEnabled,
                    onClick = viewModel::shuffle,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                state = listState,
                modifier = Modifier.heightIn(max = 440.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                itemsIndexed(state.queue, key = { _, entry -> entry.id }) { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 56.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    val isCurrent = entry.id == state.currentId
                    var menu by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.select(entry.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MusicArt(
                            item = entry.item,
                            corner = 7.dp,
                            activeOverlay = isCurrent,
                            isPlaying = isCurrent && state.isPlaying,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildList {
                                add(entry.item.artist.ifBlank { "未知艺术家" })
                                if (entry.item.durationMs > 0) add(musicTime(entry.item.durationMs))
                            }.joinToString(" · ")
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { menu = true },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    Icons.Default.MoreHoriz,
                                    contentDescription = "队列第 ${index + 1} 首的操作",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("上移") },
                                    leadingIcon = { Icon(Icons.Default.ArrowUpward, contentDescription = null) },
                                    enabled = index > 0,
                                    onClick = { menu = false; viewModel.move(entry.id, -1) },
                                )
                                DropdownMenuItem(
                                    text = { Text("下移") },
                                    leadingIcon = { Icon(Icons.Default.ArrowDownward, contentDescription = null) },
                                    enabled = index < state.queue.lastIndex,
                                    onClick = { menu = false; viewModel.move(entry.id, 1) },
                                )
                                DropdownMenuItem(
                                    text = { Text("移出清单") },
                                    leadingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                                    onClick = { menu = false; viewModel.remove(entry.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueModeChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = modifier.height(38.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Cover-tinted floating Music Mini Player capsule unified with [com.tingxia.app.ui.player.MiniPlayerBar].
 */
@Composable
fun MusicMiniPlayer(
    state: MusicPlaybackState,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    @Suppress("UNUSED_PARAMETER") liked: Boolean = false,
    @Suppress("UNUSED_PARAMETER") onToggleLike: (() -> Unit)? = null,
    onPrevious: (() -> Unit)? = null,
) {
    val item = state.item ?: return
    val haptics = LocalHapticFeedback.current
    val dark = LocalAppDarkTheme.current
    val accent by animateColorAsState(
        targetValue = rememberCoverAccent(item.cover),
        animationSpec = tween(400),
        label = "musicMiniAccent",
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
    val smoothPosition = rememberSmoothPositionMs(
        targetMs = state.positionMs,
        animate = state.isPlaying,
    )

    var swipeDrag by remember { mutableFloatStateOf(0f) }
    var verticalDrag by remember { mutableFloatStateOf(0f) }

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
            .pointerInput(state.canNext, state.canPrevious) {
                detectHorizontalDragGestures(
                    onDragStart = { swipeDrag = 0f },
                    onHorizontalDrag = { _, dragAmount -> swipeDrag += dragAmount },
                    onDragEnd = {
                        val threshold = 56.dp.toPx()
                        if (swipeDrag < -threshold && state.canNext) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNext()
                        } else if (swipeDrag > threshold && state.canPrevious && onPrevious != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPrevious()
                        }
                        swipeDrag = 0f
                    },
                )
            }
            .pointerInput(onOpen) {
                detectVerticalDragGestures(
                    onDragStart = { verticalDrag = 0f },
                    onVerticalDrag = { _, dragAmount -> verticalDrag += dragAmount },
                    onDragEnd = {
                        if (verticalDrag < -32.dp.toPx()) onOpen()
                        verticalDrag = 0f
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
                MusicArt(
                    item = item,
                    corner = 7.dp,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    AnimatedContent(
                        targetState = when {
                            state.error != null -> state.error
                            state.isPreparing -> "正在解析音源…"
                            else -> item.artist.ifBlank { "未知艺术家" }
                        },
                        transitionSpec = {
                            (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 })
                                .togetherWith(fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 3 })
                        },
                        label = "musicMiniSubtitle",
                        modifier = Modifier.fillMaxWidth(),
                    ) { line ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.isPlaying && !state.isPreparing && state.error == null) {
                                AnimatedEqualizerBars(
                                    isPlaying = true,
                                    color = accent,
                                    modifier = Modifier
                                        .padding(end = 5.dp)
                                        .size(11.dp),
                                )
                            }
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.error != null) {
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
                            Crossfade(targetState = state.isPreparing, animationSpec = tween(180), label = "musicMiniBusy") { busy ->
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

                IconButton(
                    onClick = onNext,
                    enabled = state.canNext,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.Default.SkipNext,
                        contentDescription = "下一首",
                        tint = MaterialTheme.colorScheme.onSurface.copy(
                            alpha = if (state.canNext) 1f else 0.35f,
                        ),
                        modifier = Modifier.size(22.dp),
                    )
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

internal fun repeatLabel(mode: Int) = when (mode) {
    1 -> "单曲循环"
    2 -> "列表循环"
    else -> "顺序播放"
}
