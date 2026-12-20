package com.tingxia.app.music.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.MusicPlaybackState
import com.tingxia.app.player.SleepTimerMode
import com.tingxia.app.ui.components.AmbientBackground
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxDropdownDivider
import com.tingxia.app.ui.designsystem.TxDropdownMenu
import com.tingxia.app.ui.designsystem.TxDropdownMenuItem
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxSheetActionRow
import com.tingxia.app.ui.designsystem.TxSheetDivider
import com.tingxia.app.ui.designsystem.TxSheetGroup
import com.tingxia.app.ui.designsystem.TxSheetHeader
import com.tingxia.app.ui.designsystem.TxTextField
import com.tingxia.app.ui.player.MiniCarouselItem
import com.tingxia.app.ui.player.PlayerSegmentedPill
import com.tingxia.app.ui.player.PlayerSleepPopup
import com.tingxia.app.ui.player.UnifiedCarouselMiniPlayer
import com.tingxia.app.ui.player.rememberSmoothPositionMs
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.rememberCoverAccent
import kotlinx.coroutines.delay
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SkipNext
import com.tingxia.app.ui.components.AppIcons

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
    extras: MusicExtrasViewModel = androidx.hilt.navigation.compose.hiltViewModel(),
) {
    val primaryInk = Color(0xFFF6F7FA)
    val secondaryInk = Color.White.copy(alpha = 0.76f)
    val tertiaryInk = Color.White.copy(alpha = 0.62f)

    val panel by viewModel.musicExtraPanel.collectAsStateWithLifecycle()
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
    var qualityDialog by remember { mutableStateOf(false) }
    val defaultQuality by viewModel.defaultQuality.collectAsStateWithLifecycle()
    val cellularQuality by viewModel.cellularQuality.collectAsStateWithLifecycle()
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

    Scaffold(
        containerColor = Color(0xFF0E0F12),
        contentColor = primaryInk,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        androidx.compose.runtime.CompositionLocalProvider(LocalAppDarkTheme provides true) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Immersive cover-colored atmospheric stage with blurred artwork & studio depth
            AmbientBackground(
                coverPath = item?.cover?.takeIf { it.isNotBlank() }?.secureMusicArtworkUrl(),
                title = item?.title ?: "音乐",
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
                            .padding(top = 10.dp, bottom = 4.dp)
                            .size(width = 34.dp, height = 3.5.dp)
                            .clip(CircleShape)
                            .background(primaryInk.copy(alpha = 0.16f)),
                    )
                    // Clean bare top bar: collapse chevron · bare typographic 封面/歌词 · bare quality tap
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
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "收起播放器",
                                tint = primaryInk,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Box(modifier = Modifier.align(Alignment.Center)) {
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
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = secondaryInk,
                                    maxLines = 1,
                                )
                            }
                        }
                        val qualityEnabled = item != null &&
                            item.platform != MusicPlatform.LOCAL &&
                            state.hasMedia &&
                            !state.qualitySwitching
                        val qualityText = if (item?.platform == MusicPlatform.LOCAL) {
                            "本地"
                        } else if (state.qualitySwitching) {
                            "切换中"
                        } else {
                            MusicQuality.fromKey(state.requestedQuality ?: defaultQuality)?.label ?: "音质"
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    enabled = qualityEnabled,
                                ) { qualityDialog = true }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = qualityText,
                                color = if (qualityEnabled) secondaryInk else tertiaryInk,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                maxLines = 1,
                            )
                        }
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
                                color = primaryInk,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(32.dp),
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                        Text(
                            text = if (state.isPreparing) "正在准备音乐…" else "暂未播放音乐",
                            style = MaterialTheme.typography.titleMedium,
                            color = primaryInk,
                        )
                        state.error?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        TextButton(onClick = onBack) {
                            Text("返回资料库", color = primaryInk)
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
                        accent = accent,
                        sleepActive = sleepActive,
                        sleepShortLabel = sleepShortLabel,
                        sleepAccessibilityLabel = sleepLabel,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        onCorrect = { correction = true },
                        onAddToPlaylist = { playlist = true },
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
        TxAlertDialog(
            onDismissRequest = { customSleepDialog = false },
            title = { Text("自定义睡眠定时") },
            text = {
                TxTextField(
                    value = customSleepMinutes,
                    onValueChange = { v -> if (v.all(Char::isDigit)) customSleepMinutes = v.take(4) },
                    label = "分钟（1–1440）",
                    placeholder = "例如 20",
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
    if (panel == "audio") MusicAudioToolsSheet(onDismiss = { viewModel.openExtraPanel(null) })
    if (panel == "download" && item != null) MusicDownloadQualitySheet(listOf(item), viewModel) { viewModel.openExtraPanel(null) }
    if (panel in listOf("lyrics", "comments") && item != null) MusicExtrasSheet(panel!!, extras, item.title) { viewModel.openExtraPanel(null) }
    if (qualityDialog && item != null) {
        val advertised = item.advertisedQualities()
        val selected = state.requestedQuality ?: defaultQuality
        val options = (advertised.ifEmpty {
            listOf(
                MusicQuality.LOW,
                MusicQuality.STANDARD,
                MusicQuality.HIGH,
                MusicQuality.LOSSLESS,
            )
        } + listOfNotNull(MusicQuality.fromKey(selected)))
            .distinct().sortedByDescending { it.rank }
        com.tingxia.app.ui.designsystem.TxModalSheet(
            onDismissRequest = { qualityDialog = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val wifiQualityLabel = MusicQuality.fromKey(defaultQuality)?.label ?: defaultQuality
                val cellularQualityLabel = MusicQuality.fromKey(cellularQuality)?.label ?: cellularQuality
                val networkDefaultMeta = "Wi-Fi 默认：$wifiQualityLabel · 移动网络：$cellularQualityLabel"
                val formatMeta = buildList {
                    add("当前歌曲最高 ${item.highestQualityLabel}")
                    state.actualAudioFormat?.takeIf { it.isNotBlank() }?.let { add(it) }
                }.joinToString(" · ")
                TxSheetHeader(
                    title = "播放音质",
                    subtitle = networkDefaultMeta,
                    onClose = { qualityDialog = false },
                )
                Text(
                    text = formatMeta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
                state.qualityError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (state.qualitySwitching) {
                    Text("正在切换音质…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                TxSheetGroup {
                    options.forEachIndexed { idx, option ->
                        if (idx > 0) TxSheetDivider(startIndent = 14.dp)
                        TxOptionRow(
                            title = option.label,
                            subtitle = when {
                                option.key == selected && !state.actualAudioFormat.isNullOrBlank() -> "当前播放 · ${state.actualAudioFormat}"
                                option == options.first() && advertised.isNotEmpty() -> "当前歌曲最高可用档位"
                                else -> null
                            },
                            selected = selected == option.key,
                            enabled = !state.qualitySwitching,
                            onClick = {
                                viewModel.switchQuality(option.key)
                                qualityDialog = false
                            },
                        )
                    }
                }
                var cellularMenuExpanded by remember { mutableStateOf(false) }
                TxSheetGroup {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        TxSheetActionRow(
                            icon = Icons.Rounded.SignalCellularAlt,
                            title = "移动网络默认音质",
                            trailingText = cellularQualityLabel,
                            onClick = { cellularMenuExpanded = true },
                        )
                        TxDropdownMenu(
                            expanded = cellularMenuExpanded,
                            onDismissRequest = { cellularMenuExpanded = false },
                        ) {
                            NETWORK_QUALITY_OPTIONS.forEach { option ->
                                TxDropdownMenuItem(
                                    text = option.label,
                                    selected = cellularQuality == option.key,
                                    onClick = {
                                        cellularMenuExpanded = false
                                        viewModel.setCellularQuality(option.key)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Bare `•••` menu button shared between Cover track header and Lyrics top strip (zero grey disc).
 */
@Composable
internal fun MusicPlayerMoreMenuButton(
    hasMedia: Boolean,
    diagnosticsCopied: Boolean,
    onOpenMetadata: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRetrySource: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onDownload: (() -> Unit)? = null,
    onComments: (() -> Unit)? = null,
    onLyricSearch: (() -> Unit)? = null,
    onAudio: (() -> Unit)? = null,
) {
    val isDark = LocalAppDarkTheme.current
    val iconTint = if (isDark) Color.White.copy(alpha = 0.80f) else Color(0xFF686D76)
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = "更多操作",
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
        TxDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            val hasExtras = onAudio != null || onDownload != null || onComments != null || onLyricSearch != null
            onAudio?.let { action ->
                TxDropdownMenuItem(
                    text = "音效与桌面歌词",
                    leadingIcon = Icons.Rounded.Equalizer,
                    onClick = { expanded = false; action() },
                )
            }
            onDownload?.let { action ->
                TxDropdownMenuItem(
                    text = "下载歌曲",
                    leadingIcon = AppIcons.Download,
                    enabled = hasMedia,
                    onClick = { expanded = false; action() },
                )
            }
            onComments?.let { action ->
                TxDropdownMenuItem(
                    text = "歌曲评论",
                    leadingIcon = Icons.Outlined.Forum,
                    enabled = hasMedia,
                    onClick = { expanded = false; action() },
                )
            }
            onLyricSearch?.let { action ->
                TxDropdownMenuItem(
                    text = "从其他来源选歌词",
                    leadingIcon = AppIcons.Search,
                    enabled = hasMedia,
                    onClick = { expanded = false; action() },
                )
            }
            if (hasExtras) TxDropdownDivider()
            TxDropdownMenuItem(
                text = "歌词与封面",
                leadingIcon = AppIcons.LyricsLines,
                onClick = { expanded = false; onOpenMetadata() },
            )
            TxDropdownMenuItem(
                text = "加入歌单",
                leadingIcon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                onClick = { expanded = false; onAddToPlaylist() },
            )
            TxDropdownDivider()
            TxDropdownMenuItem(
                text = "重新解析音源",
                leadingIcon = Icons.Rounded.Refresh,
                onClick = { expanded = false; onRetrySource() },
                enabled = hasMedia,
            )
            TxDropdownMenuItem(
                text = if (diagnosticsCopied) "诊断已复制" else "复制播放诊断",
                leadingIcon = Icons.Outlined.ContentCopy,
                onClick = { expanded = false; onCopyDiagnostics() },
            )
        }
    }
}

/**
 * Theme-aware Up-Next Queue Sheet with flush borderless rows and inline playback mode controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicQueueSheet(
    state: MusicPlaybackState,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
) {
    val isDark = LocalAppDarkTheme.current
    val listState = rememberLazyListState()
    val currentIdx = remember(state.queue, state.currentId) {
        state.queue.indexOfFirst { it.id == state.currentId }
    }
    LaunchedEffect(currentIdx) {
        if (currentIdx >= 0) {
            runCatching { listState.scrollToItem((currentIdx - 1).coerceAtLeast(0)) }
        }
    }

    TxModalSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        if (isDark) DarkSheetSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            TxSheetHeader(
                title = "待播清单",
                subtitle = "共 ${state.queue.size} 首",
                trailing = {
                    TextButton(
                        onClick = {
                            viewModel.clearQueue()
                            onDismiss()
                        },
                    ) {
                        Icon(
                            Icons.Outlined.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("清空")
                    }
                },
                onClose = onDismiss,
            )

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QueueModeChip(
                    icon = if (state.repeatMode == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    label = repeatLabel(state.repeatMode),
                    active = state.repeatMode != 0,
                    onClick = viewModel::cycleRepeat,
                    modifier = Modifier.weight(1f),
                )
                QueueModeChip(
                    icon = Icons.Rounded.Shuffle,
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
                                    Icons.Rounded.MoreHoriz,
                                    contentDescription = "队列第 ${index + 1} 首的操作",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            TxDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                TxDropdownMenuItem(
                                    text = "上移",
                                    leadingIcon = Icons.Rounded.ArrowUpward,
                                    enabled = index > 0,
                                    onClick = { menu = false; viewModel.move(entry.id, -1) },
                                )
                                TxDropdownMenuItem(
                                    text = "下移",
                                    leadingIcon = Icons.Rounded.ArrowDownward,
                                    enabled = index < state.queue.lastIndex,
                                    onClick = { menu = false; viewModel.move(entry.id, 1) },
                                )
                                TxDropdownDivider()
                                TxDropdownMenuItem(
                                    text = "移出清单",
                                    leadingIcon = Icons.Rounded.Close,
                                    destructive = true,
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
 * Flush Music Mini Player unified with [com.tingxia.app.ui.player.MiniPlayerBar],
 * featuring carousel horizontal track-peek swiping and an anchored hairline progress edge.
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
    val smoothPosition = rememberSmoothPositionMs(
        targetMs = state.positionMs,
        animate = state.isPlaying,
    )
    val queue = state.queue
    val currentIndex = remember(queue, state.currentId, item.stableId) {
        val targetId = state.currentId ?: item.stableId
        queue.indexOfFirst { it.id == targetId }
    }
    val prevItem = remember(queue, currentIndex, state.canPrevious, state.repeatMode) {
        if (!state.canPrevious || queue.size <= 1 || currentIndex < 0) null
        else {
            val idx = if (currentIndex > 0) currentIndex - 1
            else if (state.repeatMode == 2) queue.lastIndex else -1
            queue.getOrNull(idx)?.item
        }
    }
    val nextItem = remember(queue, currentIndex, state.canNext, state.repeatMode) {
        if (!state.canNext || queue.size <= 1 || currentIndex < 0) null
        else {
            val idx = if (currentIndex + 1 < queue.size) currentIndex + 1
            else if (state.repeatMode == 2) 0 else -1
            queue.getOrNull(idx)?.item
        }
    }
    val artByKey = remember(item, prevItem, nextItem) {
        buildMap {
            put("music:${item.stableId}", item)
            prevItem?.let { put("music:${it.stableId}", it) }
            nextItem?.let { put("music:${it.stableId}", it) }
        }
    }
    val subtitle = when {
        state.isPreparing -> "正在解析音源…"
        else -> item.artist.ifBlank { "未知艺术家" }
    }
    val currentCarousel = MiniCarouselItem(
        key = "music:${item.stableId}",
        title = item.title,
        subtitle = subtitle,
        coverPath = item.cover,
        error = state.error,
    )
    val prevCarousel = prevItem?.let {
        MiniCarouselItem(
            key = "music:${it.stableId}",
            title = it.title,
            subtitle = it.artist.ifBlank { "未知艺术家" },
            coverPath = it.cover,
        )
    }
    val nextCarousel = nextItem?.let {
        MiniCarouselItem(
            key = "music:${it.stableId}",
            title = it.title,
            subtitle = it.artist.ifBlank { "未知艺术家" },
            coverPath = it.cover,
        )
    }
    val durationMs = state.durationMs

    UnifiedCarouselMiniPlayer(
        item = currentCarousel,
        previousItem = prevCarousel,
        nextItem = nextCarousel,
        isPlaying = state.isPlaying,
        isBusy = state.isPreparing,
        isRetry = state.error != null,
        progressProvider = {
            if (durationMs > 0L) (smoothPosition.value / durationMs.toFloat()).coerceIn(0f, 1f) else null
        },
        onOpen = onOpen,
        onToggle = onToggle,
        onNext = onNext.takeIf { state.canNext },
        onPrevious = onPrevious?.takeIf { state.canPrevious },
        trailingIcon = Icons.Rounded.SkipNext,
        trailingContentDescription = "下一首",
        trailingEnabled = state.canNext,
        onTrailingClick = onNext,
        coverSlot = { slot ->
            val music = artByKey[slot.key] ?: item
            MusicArt(
                item = music,
                corner = 6.dp,
                modifier = Modifier.size(38.dp),
            )
        },
    )
}

internal fun repeatLabel(mode: Int) = when (mode) {
    1 -> "单曲循环"
    2 -> "列表循环"
    else -> "顺序播放"
}
