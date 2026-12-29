package com.tingxia.app.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.download.*
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.MusicAudioStore
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxDetailTopBar
import com.tingxia.app.ui.designsystem.TxMediaHairlineDivider
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxSheetDivider
import com.tingxia.app.ui.designsystem.TxSheetGroup
import com.tingxia.app.ui.designsystem.TxSheetHeader
import com.tingxia.app.ui.designsystem.TxProgressBar
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSwitch
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import com.tingxia.app.ui.theme.groupedPageBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicDownloadsScreen(
    viewModel: MusicViewModel,
    onBack: (() -> Unit)?,
    onOpenPlayer: () -> Unit,
    startPlayback: (() -> Unit) -> Unit,
    embedded: Boolean = false,
    onExploreMusic: (() -> Unit)? = null,
    tools: MusicToolsViewModel = androidx.hilt.navigation.compose.hiltViewModel(),
) {
    val tasks by viewModel.downloads.tasks.collectAsStateWithLifecycle()
    val quality by viewModel.downloads.quality.collectAsStateWithLifecycle()
    val wifi by viewModel.downloads.wifiOnly.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var bytes by remember { mutableLongStateOf(0) }
    var limit by remember { mutableLongStateOf(viewModel.downloads.audio.limit) }
    var settings by remember { mutableStateOf(false) }
    var cacheSettings by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<MusicDownloadTask?>(null) }
    var exportKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val export = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("audio/*")) { uri ->
        val row = tasks.firstOrNull { it.key == exportKey }; exportKey = null; if (uri != null && row != null) tools.exportDownload(row, uri)
    }
    var filter by remember { mutableIntStateOf(0) }
    LaunchedEffect(tasks) { bytes = withContext(Dispatchers.IO) { viewModel.downloads.audio.usedBytes() } }
    val pageBg = groupedPageBackground()
    val dock = LocalDockHeight.current
    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            MusicToolsSnackbarHost(
                tools = tools,
                modifier = when {
                    embedded && dock > 0.dp -> Modifier.padding(bottom = dock + 6.dp)
                    dock == 0.dp -> Modifier.navigationBarsPadding()
                    else -> Modifier
                },
            )
        },
        topBar = {
            if (!embedded) {
                TxDetailTopBar(
                    title = if (onBack == null) "下载" else "音乐下载",
                    onBack = onBack,
                    containerColor = pageBg,
                    actions = {
                        IconButton(onClick = { settings = true }) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = "音乐下载偏好",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            MusicToolsProgressBanner(tools)
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (!embedded && dock == 0.dp) Modifier.navigationBarsPadding() else Modifier),
                contentPadding = PaddingValues(
                    bottom = if (embedded) rememberBottomBarClearance(28.dp) else 28.dp,
                ),
            ) {
            item {
                val completedCount = tasks.count { it.state == MusicDownloadState.Completed }
                val completedBytes = tasks.sumOf { if (it.state == MusicDownloadState.Completed) it.bytes else 0 }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { cacheSettings = true }
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "离线曲目",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "$completedCount 首 · ${musicBytes(completedBytes)}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Icon(
                            Icons.Outlined.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    TxMediaHairlineDivider(
                        startIndent = 0.dp,
                        endIndent = 0.dp,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("播放缓存", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${musicBytes(bytes)} / ${musicBytes(limit)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                TxSectionBand()
            }
            item {
                MusicSegmentedSwitch(
                    options = listOf("全部", "下载中", "已完成"),
                    selectedIndex = filter,
                    onSelect = { filter = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val neutralColors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                    TextButton(
                        onClick = { viewModel.downloadAction("pause") },
                        colors = neutralColors,
                    ) { Icon(Icons.Rounded.Pause, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("暂停全部") }
                    TextButton(
                        onClick = { viewModel.downloadAction("resume") },
                        colors = neutralColors,
                    ) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("继续 / 重试") }
                    if (embedded) {
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { settings = true }) {
                            Icon(Icons.Rounded.Tune, "音乐下载偏好", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            val rows = tasks.filter { when (filter) { 1 -> it.state != MusicDownloadState.Completed; 2 -> it.state == MusicDownloadState.Completed; else -> true } }
            if (rows.isEmpty()) item { CatalogEmpty("暂无音乐下载", "在歌曲菜单或歌单详情中选择下载，就能随时离线听。", onExploreMusic ?: { onBack?.invoke(); Unit }, "去发现音乐") }
            itemsIndexed(rows, key = { _, it -> it.key }) { index, row ->
                if (index > 0) {
                    TxMediaHairlineDivider(startIndent = 88.dp, endIndent = 20.dp)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MusicAlbumCover(row.song.title, row.song.cover, Modifier.size(56.dp), corner = 8.dp)
                        Column(Modifier.weight(1f).clickable(enabled = row.state == MusicDownloadState.Completed) {
                            startPlayback { viewModel.playDownload(row.song, row.quality); onOpenPlayer() }
                        }) {
                            Text(row.song.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${row.song.artist} · ${MusicQuality.fromKey(row.quality)?.label ?: row.quality}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(row.error ?: when (row.state) {
                                MusicDownloadState.Queued -> if (wifi) "等待不计费网络" else "等待下载"
                                MusicDownloadState.Running -> "正在下载 · ${musicBytes(row.bytes)}"
                                MusicDownloadState.Paused -> "已暂停 · ${musicBytes(row.bytes)}"
                                MusicDownloadState.Completed -> "可离线播放 · ${musicBytes(row.bytes)}"
                                MusicDownloadState.Failed -> "下载失败，可重试"
                            }, style = MaterialTheme.typography.labelSmall, color = when {
                                row.error != null -> MaterialTheme.colorScheme.error
                                row.state == MusicDownloadState.Running -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            })
                        }
                        if (row.state != MusicDownloadState.Completed) IconButton(onClick = {
                            viewModel.downloadAction(if (row.state in listOf(MusicDownloadState.Queued, MusicDownloadState.Running)) "pause" else "resume", row.key)
                        }) { Icon(if (row.state in listOf(MusicDownloadState.Queued, MusicDownloadState.Running)) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "暂停或继续下载") }
                        if (row.state == MusicDownloadState.Completed) IconButton(onClick = {
                            if (android.os.Build.VERSION.SDK_INT >= 29) tools.exportDownload(row)
                            else { exportKey = row.key; export.launch(tools.files.exportName(row)) }
                        }) { Icon(Icons.Outlined.SaveAlt, "导出${row.song.title}到音乐目录") }
                        IconButton(onClick = { remove = row }) { Icon(Icons.Outlined.DeleteOutline, "删除${row.song.title}的下载") }
                    }
                    if (row.state == MusicDownloadState.Running && row.total != null) {
                        TxProgressBar(
                            progress = (row.bytes.toFloat() / row.total).coerceIn(0f, 1f),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
        }
    }
    if (settings) TxModalSheet(onDismissRequest = { settings = false }) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TxSheetHeader(
                title = "下载偏好",
                subtitle = "播放音质和下载音质独立设置",
                onClose = { settings = false },
            )
            TxSheetGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "仅在不计费网络下载",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.weight(1f),
                    )
                    TxSwitch(checked = wifi, onCheckedChange = viewModel::setMusicDownloadWifiOnly)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "默认下载音质",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MusicQuality.entries) { option ->
                        MusicPillChip(
                            label = option.label,
                            selected = quality == option.key,
                            onClick = { viewModel.setDownloadQuality(option.key) },
                        )
                    }
                }
            }
        }
    }
    if (cacheSettings) TxAlertDialog(
        onDismissRequest = { cacheSettings = false },
        title = { Text("音乐缓存") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${musicBytes(bytes)} 已使用。缓存自动清理较早的音频，主动下载单独保存。",
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                MusicAudioStore.limits.forEach { option ->
                    TxOptionRow(
                        title = musicBytes(option),
                        selected = limit == option,
                        onClick = {
                            scope.launch {
                                viewModel.downloads.audio.setLimit(option)
                                limit = option
                                bytes = withContext(Dispatchers.IO) { viewModel.downloads.audio.usedBytes() }
                            }
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { cacheSettings = false }) { Text("完成") }
        },
        dismissButton = {
            TextButton(onClick = {
                scope.launch { viewModel.downloads.audio.clear(); bytes = 0 }
                cacheSettings = false
            }) {
                Text("清理缓存", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            }
        },
    )
    remove?.let { row ->
        TxAlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("删除下载？") },
            text = { Text("删除「${row.song.title}」的音频文件，歌曲收藏与播放记录会保留。") },
            confirmButton = {
                TextButton(onClick = { viewModel.downloadAction("remove", row.key); remove = null }) {
                    Text("删除", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { remove = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicDownloadQualitySheet(songs: List<MusicItem>, viewModel: MusicViewModel, onDismiss: () -> Unit) {
    val preferred by viewModel.downloads.quality.collectAsStateWithLifecycle()
    val available = if (songs.size == 1) songs.first().advertisedQualities() else emptyList()
    val options = available.ifEmpty { MusicQuality.entries }
    TxModalSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(
            Modifier.fillMaxWidth().navigationBarsPadding().heightIn(max = 560.dp),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                TxSheetHeader(
                    title = if (songs.size == 1) "下载 ${songs.first().title}" else "下载 ${songs.size} 首歌曲",
                    subtitle = "选择下载音质",
                    onClose = onDismiss,
                )
            }
            item {
                TxSheetGroup {
                    options.forEachIndexed { idx, option ->
                        if (idx > 0) TxSheetDivider(startIndent = 14.dp)
                        val isPreferred = option.key == preferred
                        TxOptionRow(
                            title = option.label,
                            selected = isPreferred,
                            trailing = if (isPreferred) {
                                {
                                    Text(
                                        "默认",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = { viewModel.downloadSongs(songs, option.key); onDismiss() },
                        )
                    }
                }
            }
        }
    }
}
internal fun musicBytes(bytes: Long): String = if (bytes >= 1_000_000_000) "%.1f GB".format(bytes / 1_000_000_000.0) else "%.1f MB".format(bytes / 1_000_000.0)
