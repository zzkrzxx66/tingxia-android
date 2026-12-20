package com.tingxia.app.music.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.audio.MusicAudioProfile
import com.tingxia.app.music.audio.MusicAudioSettings
import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxDropdownDivider
import com.tingxia.app.ui.designsystem.TxDropdownMenu
import com.tingxia.app.ui.designsystem.TxDropdownMenuItem
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxSheetGroup
import com.tingxia.app.ui.designsystem.TxSheetHeader
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.TxStudioSlider
import com.tingxia.app.ui.designsystem.TxSwitch
import com.tingxia.app.ui.theme.cardSurfaceColor
import com.tingxia.app.ui.theme.groupedPageBackground
import kotlin.math.roundToInt
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune

@Composable
internal fun MusicGeneralToolsMenu(
    tools: MusicToolsViewModel,
    onImportLink: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val busy by tools.busy.collectAsStateWithLifecycle()
    val music = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) tools.importLocal(uris)
    }
    val playlist = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(tools::importPlaylist)
    }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = AppIcons.Add,
                contentDescription = "导入音乐",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        TxDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TxDropdownMenuItem(
                text = "从链接导入",
                leadingIcon = Icons.Rounded.Link,
                enabled = busy == null,
                onClick = { expanded = false; onImportLink() },
            )
            TxDropdownMenuItem(
                text = "导入本地音乐",
                leadingIcon = Icons.Outlined.AudioFile,
                enabled = busy == null,
                onClick = {
                    expanded = false
                    music.launch(arrayOf("audio/*", "application/ogg", "application/octet-stream"))
                },
            )
            TxDropdownMenuItem(
                text = "导入歌单文件",
                leadingIcon = Icons.Outlined.FolderOpen,
                enabled = busy == null,
                onClick = {
                    expanded = false
                    playlist.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                },
            )
        }
    }
}

@Composable
internal fun MusicToolsProgressBanner(tools: MusicToolsViewModel) {
    val result by tools.localResult.collectAsStateWithLifecycle()
    val busy by tools.busy.collectAsStateWithLifecycle()
    if (busy != null) {
        Column(Modifier.fillMaxWidth()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                busy.orEmpty(),
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
            )
        }
    }
    result?.let { imported ->
        TxAlertDialog(
            onDismissRequest = { tools.localResult.value = null },
            title = { Text("本地音乐导入完成") },
            text = {
                LazyColumn {
                    item { Text("已导入 ${imported.imported} 首，失败 ${imported.failures.size} 个。音频副本保存在应用内，可随时离线播放。") }
                    items(imported.failures.take(20)) {
                        Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { tools.localResult.value = null }) { Text("完成") } },
        )
    }
}

@Composable
internal fun MusicToolsSnackbarHost(
    tools: MusicToolsViewModel,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val message by tools.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message, enabled) {
        if (enabled) {
            message?.let {
                snackbar.showSnackbar(it)
                tools.message.value = null
            }
        }
    }
    TxSnackbarHost(snackbar, modifier = modifier)
}

@Composable
internal fun MusicPlaylistToolsMenu(
    id: Long,
    name: String,
    remote: Boolean,
    paused: Boolean,
    tools: MusicToolsViewModel,
    onCover: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val busy by tools.busy.collectAsStateWithLifecycle()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { tools.exportPlaylist(id, it) }
    }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(Icons.Rounded.MoreVert, "歌单同步、导出与分享") }
        TxDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            onCover?.let { action ->
                TxDropdownMenuItem(
                    text = "设置歌单封面",
                    leadingIcon = Icons.Outlined.Image,
                    onClick = { expanded = false; action() },
                )
            }
            onRename?.let { action ->
                TxDropdownMenuItem(
                    text = "重命名歌单",
                    leadingIcon = Icons.Outlined.Edit,
                    onClick = { expanded = false; action() },
                )
            }
            if (remote) {
                TxDropdownMenuItem(
                    text = "同步新增歌曲",
                    leadingIcon = Icons.Rounded.Sync,
                    enabled = busy == null,
                    onClick = { expanded = false; tools.sync(id) },
                )
                TxDropdownMenuItem(
                    text = if (paused) "开启自动更新" else "暂停自动更新",
                    leadingIcon = Icons.Rounded.Tune,
                    enabled = busy == null,
                    onClick = { expanded = false; tools.pauseSync(id, !paused) },
                )
            }
            TxDropdownMenuItem(
                text = "导出歌单文件",
                leadingIcon = Icons.Outlined.UploadFile,
                enabled = busy == null,
                onClick = { expanded = false; export.launch(name.take(60) + ".json") },
            )
            TxDropdownMenuItem(
                text = "分享歌单",
                leadingIcon = Icons.Outlined.Share,
                enabled = busy == null,
                onClick = {
                    expanded = false
                    tools.sharePlaylist(id) { uri ->
                        val intent = Intent(Intent.ACTION_SEND)
                            .setType("application/json")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            .apply { clipData = android.content.ClipData.newRawUri("歌单", uri) }
                        context.startActivity(Intent.createChooser(intent, "分享歌单"))
                    }
                },
            )
            onDelete?.let { action ->
                TxDropdownDivider()
                TxDropdownMenuItem(
                    text = "删除歌单",
                    leadingIcon = Icons.Outlined.DeleteOutline,
                    destructive = true,
                    onClick = { expanded = false; action() },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicAudioToolsSheet(
    tools: MusicToolsViewModel = androidx.hilt.navigation.compose.hiltViewModel(),
    onDismiss: () -> Unit,
) {
    val settings by tools.audio.state.collectAsStateWithLifecycle()
    val actual by tools.audio.output.collectAsStateWithLifecycle()
    val status by tools.audio.equalizerStatus.collectAsStateWithLifecycle()
    var route by rememberSaveable { mutableStateOf(actual) }
    val profile = settings.profiles[route] ?: MusicAudioProfile()
    val context = LocalContext.current
    var granted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var size by remember(settings.lyricSize) { mutableFloatStateOf(settings.lyricSize.toFloat()) }
    var levels by remember(route, profile) { mutableStateOf(profile.levels.map { it.toFloat() }) }
    val overlayPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        granted = Settings.canDrawOverlays(context)
        if (granted) tools.desktop(true)
    }

    TxModalSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(max = 640.dp),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                TxSheetHeader(
                    title = "音效与桌面歌词",
                    subtitle = "当前输出 · ${MusicAudioSettings.routes[actual]}",
                    onClose = onDismiss,
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MusicAudioSettings.routes.entries.toList()) { entry ->
                        MusicPillChip(
                            label = entry.value,
                            selected = route == entry.key,
                            onClick = { route = entry.key },
                        )
                    }
                }
            }
            item {
                TxSheetGroup {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "均衡器 · ${MusicAudioSettings.routes[route]}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            TxSwitch(checked = profile.enabled, onCheckedChange = { tools.setProfile(profile.copy(enabled = it), route) })
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(MusicAudioSettings.labels.entries.toList()) { entry ->
                                MusicPillChip(
                                    label = entry.value,
                                    selected = profile.preset == entry.key,
                                    onClick = { tools.setProfile(profile.copy(preset = entry.key), route) },
                                )
                            }
                        }
                        if (profile.preset == "custom") {
                            MusicAudioSettings.frequencies.indices.forEach { index ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (MusicAudioSettings.frequencies[index] >= 1000) "${MusicAudioSettings.frequencies[index] / 1000f}k" else "${MusicAudioSettings.frequencies[index]} Hz",
                                        modifier = Modifier.width(56.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TxStudioSlider(
                                        value = levels[index],
                                        onValueChange = { value -> levels = levels.toMutableList().also { it[index] = value } },
                                        valueRange = -6f..6f,
                                        steps = 11,
                                        onValueChangeFinished = { tools.setProfile(profile.copy(custom = levels.map { it.roundToInt() }), route) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        "${levels[index].roundToInt()} dB",
                                        modifier = Modifier.width(42.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                        Text(
                            when (status) {
                                "available" -> "均衡器已应用，切换输出会自动使用对应预设"
                                "unavailable" -> "当前设备未提供可用均衡器，音量平衡仍可使用"
                                else -> "开始播放音乐后应用音效；听书保持原有声音设置"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                TxSheetGroup {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("歌曲音量平衡", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "降低持续过响的音频，减少切歌音量差",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            TxSwitch(checked = settings.normalize, onCheckedChange = tools::normalize)
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("桌面歌词", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "后台悬浮显示，可上下拖动或暂时隐藏",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            TxSwitch(
                                checked = settings.desktopLyrics && granted,
                                onCheckedChange = { enabled ->
                                    if (!enabled) tools.desktop(false)
                                    else if (granted) tools.desktop(true)
                                    else overlayPermission.launch(
                                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                                    )
                                },
                            )
                        }
                        if (!granted) {
                            Text(
                                "开启桌面歌词需要系统的悬浮窗授权，打开开关后可前往设置。",
                                modifier = Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (settings.desktopLyricsLocked) {
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                onClick = { tools.desktopLocked(false) },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LockOpen,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "当前已锁定 · 一键解锁",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            "桌面歌词处于点击穿透状态，点此恢复拖动与操作",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        "解锁",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("锁定桌面歌词", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "防误触点击穿透，悬浮窗隐藏按钮并透传触摸",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            TxSwitch(
                                checked = settings.desktopLyricsLocked,
                                onCheckedChange = tools::desktopLocked,
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("显示双语译文", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "存在译文时在第二行以小号柔和字色展示",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            TxSwitch(
                                checked = settings.desktopLyricsBilingual,
                                onCheckedChange = tools::desktopBilingual,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "桌面歌词字号",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${size.roundToInt()} sp",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TxStudioSlider(
                            value = size,
                            onValueChange = { size = it },
                            valueRange = 14f..28f,
                            steps = 13,
                            onValueChangeFinished = { tools.lyricSize(size.roundToInt()) },
                        )
                    }
                }
            }
        }
    }
}
