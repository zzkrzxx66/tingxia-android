package com.tingxia.app.music.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.model.MusicQuality
import com.tingxia.app.music.model.musicSourceLabel
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxCheckCircle
import com.tingxia.app.ui.designsystem.TxDetailTopBar
import com.tingxia.app.ui.designsystem.TxDropdownMenu
import com.tingxia.app.ui.designsystem.TxDropdownMenuItem
import com.tingxia.app.ui.designsystem.TxMediaHairlineDivider
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxProgressBar
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.TxSwitch
import com.tingxia.app.ui.designsystem.TxTextField
import com.tingxia.app.ui.theme.cardSurfaceColor
import com.tingxia.app.ui.theme.groupedPageBackground
import io.github.marckuku.listentime.core.plugin.InstalledPlugin
import io.github.marckuku.listentime.core.plugin.InstallFailure
import io.github.marckuku.listentime.core.plugin.linkName
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi

internal val NETWORK_QUALITY_OPTIONS: List<MusicQuality> = listOf(
    MusicQuality.STANDARD,
    MusicQuality.HIGH,
    MusicQuality.LOSSLESS,
    MusicQuality.HIRES,
    MusicQuality.MASTER,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MusicPluginsScreen(onBack: () -> Unit, onOpenLicenses: () -> Unit,
    viewModel: MusicPluginsViewModel = hiltViewModel()) {
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val manualBusy by viewModel.busy.collectAsStateWithLifecycle()
    val builtin by viewModel.builtin.collectAsStateWithLifecycle()
    val busy = manualBusy || builtin.installing
    val health by viewModel.health.collectAsStateWithLifecycle()
    val quality by viewModel.quality.collectAsStateWithLifecycle()
    val cellularQuality by viewModel.cellularQuality.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val progress by viewModel.installProgress.collectAsStateWithLifecycle()
    val failures by viewModel.failures.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var linkDialog by remember { mutableStateOf(false) }
    var subscriptionDialog by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<InstalledPlugin?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var selecting by remember { mutableStateOf(false) }
    var alternativeFor by remember { mutableStateOf<InstalledPlugin?>(null) }
    var removeBatch by remember { mutableStateOf(false) }
    var configuring by remember { mutableStateOf<InstalledPlugin?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importFile)
    }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.message.value = null } }

    val pageBg = groupedPageBackground()
    val dock = LocalDockHeight.current
    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TxDetailTopBar(
                title = "音乐源",
                onBack = onBack,
                containerColor = pageBg,
            )
        },
        snackbarHost = {
            TxSnackbarHost(
                hostState = snackbar,
                modifier = if (dock == 0.dp) Modifier.navigationBarsPadding() else Modifier,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .then(if (dock == 0.dp) Modifier.navigationBarsPadding() else Modifier),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                ) {
                    val enabledCount = plugins.orEmpty().count { it.enabled }
                    Text(
                        "已启用 $enabledCount 个音乐源",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "导入插件文件或订阅地址，统一管理解析与音质偏好。",
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            enabled = !busy,
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onSurface,
                                contentColor = MaterialTheme.colorScheme.surface,
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                        ) { Text("导入文件") }
                        Button(
                            enabled = !busy,
                            onClick = { linkDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                        ) { Text("导入链接") }
                    }
                    if (busy) {
                        val currentProgress = progress
                        if (currentProgress != null && currentProgress.total > 0) {
                            TxProgressBar(
                                progress = currentProgress.done.toFloat() / currentProgress.total.toFloat(),
                                modifier = Modifier.padding(top = 14.dp),
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 14.dp)
                                    .height(3.dp),
                                color = MaterialTheme.colorScheme.onSurface,
                                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                            )
                        }
                        currentProgress?.let {
                            Text(
                                if (it.total == 0) "正在读取订阅…" else "${it.done} / ${it.total} · ${it.current ?: "完成"}",
                                modifier = Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (failures.isNotEmpty()) item {
                TxSectionBand()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("未安装成功的插件", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    failures.forEach { failure ->
                        val reason = when (failure.reason) {
                            InstallFailure.CannotParse -> "插件或订阅格式无效"
                            InstallFailure.LowerVersion -> "版本低于已安装版本"
                            InstallFailure.BadLink -> "链接格式无效"
                            InstallFailure.Network -> "下载失败，请检查网络或更新链接"
                            InstallFailure.Unknown -> "安装失败，请重试"
                        }
                        Text(
                            "${linkName(failure.source)}：$reason",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            item {
                TxSectionBand()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("来源状态与更新", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "记录近期搜索、解析和播放结果。每天自动检查版本，有更新时在对应来源提醒。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        enabled = !busy,
                        onClick = viewModel::checkUpdates,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                    ) { Text("检查可用更新") }
                }
            }
            item {
                TxSectionBand()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Text("默认播放音质", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        NetworkQualitySelectorTile(
                            icon = Icons.Rounded.Wifi,
                            title = "Wi-Fi 默认音质",
                            selectedKey = quality,
                            onSelect = viewModel::setQuality,
                            modifier = Modifier.weight(1f),
                        )
                        NetworkQualitySelectorTile(
                            icon = Icons.Rounded.SignalCellularAlt,
                            title = "移动网络音质",
                            selectedKey = cellularQuality,
                            onSelect = viewModel::setCellularQuality,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "按当前网络自动匹配音质偏好，所选档位不可用时自动快速向下兼容。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                TxSectionBand()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("已安装音乐源", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(enabled = !busy, onClick = viewModel::updateAll) { Text("全部更新") }
                        TextButton(onClick = { selecting = !selecting; selected = emptySet() }) { Text(if (selecting) "完成" else "批量") }
                    }
                    if (selecting) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { selected = if (selected.size == plugins.orEmpty().size) emptySet() else plugins.orEmpty().mapTo(mutableSetOf()) { it.platform } }) { Text("全选") }
                        TextButton(enabled = !busy && selected.isNotEmpty(), onClick = { viewModel.enableMany(selected, true) }) { Text("启用") }
                        TextButton(enabled = !busy && selected.isNotEmpty(), onClick = { viewModel.enableMany(selected, false) }) { Text("停用") }
                        TextButton(enabled = !busy && selected.isNotEmpty(), onClick = { removeBatch = true }) { Text("移除", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (plugins?.isEmpty() == true) item {
                Text(
                    "还没有插件。导入后即可使用新的音乐来源。",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            itemsIndexed(plugins.orEmpty(), key = { _, plugin -> plugin.platform }) { index, plugin ->
                if (index > 0) {
                    TxMediaHairlineDivider(startIndent = 20.dp, endIndent = 20.dp)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selecting) {
                            TxCheckCircle(
                                checked = plugin.platform in selected,
                                onCheckedChange = { checked -> selected = if (checked) selected + plugin.platform else selected - plugin.platform },
                                enabled = !busy,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(musicSourceLabel(plugin.platform), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                listOfNotNull(plugin.info.version, plugin.info.author).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        TxSwitch(
                            checked = plugin.enabled,
                            enabled = !busy && plugin.info.usable,
                            onCheckedChange = { viewModel.enable(plugin.platform, it) },
                        )
                    }
                    plugin.info.description?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    val status = health[plugin.platform]
                    if (status?.updateAvailable == true && status.latestVersion != plugin.info.version) {
                        TextButton(
                            onClick = { viewModel.update(plugin.platform) },
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                        ) {
                            Text(
                                "发现新版本 ${status.latestVersion.orEmpty()} · 点击更新",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Text(
                        if (status == null || status.operations.isEmpty()) "尚无使用记录" else if (status.needsAttention) "近期多次失败，建议检测或更新来源" else "已记录近期调用结果",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status?.needsAttention == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    status?.operations?.forEach { (operation, events) ->
                        val label = when (operation) { "search" -> "搜索"; "resolve" -> "解析"; "play" -> "播放"; else -> operation }
                        Text("$label · 近期 ${events.count { it }}/${events.size} 次成功", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!plugin.info.usable) Text("此插件无法运行，请检查版本要求或更新插件。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (plugin.enabled && "search" in plugin.info.methods) {
                            TextButton(enabled = !busy, onClick = { viewModel.probe(plugin.platform) }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) {
                                Text("检测搜索与解析")
                            }
                        }
                        TextButton(enabled = !busy, onClick = { alternativeFor = plugin }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) {
                            Text("解析来源：${plugin.meta.alternative?.let(::musicSourceLabel) ?: "自身"}")
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!plugin.info.srcUrl.isNullOrBlank()) TextButton(
                            enabled = !busy,
                            onClick = { viewModel.update(plugin.platform) },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                        ) { Text("更新") }
                        if (plugin.info.variables.isNotEmpty()) TextButton(
                            enabled = !busy,
                            onClick = { configuring = plugin },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) { Text("参数") }
                        Spacer(Modifier.weight(1f))
                        IconButton(enabled = !busy && index > 0, onClick = { viewModel.move(plugin.platform, -1) }) {
                            Icon(Icons.Rounded.KeyboardArrowUp, "上移 ${plugin.platform}")
                        }
                        IconButton(
                            enabled = !busy && index < plugins.orEmpty().lastIndex,
                            onClick = { viewModel.move(plugin.platform, 1) },
                        ) { Icon(Icons.Rounded.KeyboardArrowDown, "下移 ${plugin.platform}") }
                        IconButton(enabled = !busy, onClick = { removing = plugin }) { Icon(Icons.Outlined.DeleteOutline, "移除 ${plugin.platform}") }
                    }
                }
            }
            item {
                TxSectionBand()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("插件订阅", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(enabled = !busy, onClick = { subscriptionDialog = true }) { Text("添加") }
                        if (subscriptions.isNotEmpty()) TextButton(enabled = !busy, onClick = viewModel::updateSubscriptions) { Text("更新") }
                    }
                    Text(
                        "已内置常用音乐源订阅，首次使用自动安装，也可添加自己的订阅。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (builtin.installing) Text("正在安装内置音乐源 · ${builtin.done}/${builtin.total}", style = MaterialTheme.typography.bodySmall)
                    builtin.error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        Button(
                            enabled = !busy,
                            onClick = viewModel::retryBuiltinSources,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                        ) { Text("重试安装内置源") }
                    }
                }
            }
            itemsIndexed(subscriptions, key = { _, subscription -> subscription.url }) { subIndex, subscription ->
                if (subIndex > 0) {
                    TxMediaHairlineDivider(startIndent = 20.dp, endIndent = 20.dp)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(subscription.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(subscription.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(enabled = !busy, onClick = { viewModel.unsubscribe(subscription.url) }) {
                        Icon(Icons.Outlined.DeleteOutline, "移除订阅 ${subscription.name}")
                    }
                }
            }
        }
    }
    if (linkDialog) PluginLinkDialog("导入插件链接", false, { linkDialog = false }) { _, url ->
        viewModel.importLink(url); linkDialog = false
    }
    if (subscriptionDialog) PluginLinkDialog("添加插件订阅", true, { subscriptionDialog = false }) { name, url ->
        viewModel.subscribe(name, url); subscriptionDialog = false
    }
    removing?.let { plugin ->
        TxAlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("移除 ${plugin.platform}？") },
            text = { Text("已收藏歌曲会保留。重新安装并启用同名插件后可以继续播放。") },
            confirmButton = {
                TextButton(onClick = { viewModel.remove(plugin.platform); removing = null }) {
                    Text("移除", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } },
        )
    }
    if (removeBatch) {
        TxAlertDialog(
            onDismissRequest = { removeBatch = false },
            title = { Text("移除所选音乐源？") },
            text = { Text("移除 ${selected.size} 个音乐源，已收藏歌曲保留。") },
            confirmButton = {
                TextButton(onClick = { viewModel.removeMany(selected); selected = emptySet(); removeBatch = false }) {
                    Text("移除", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton(onClick = { removeBatch = false }) { Text("取消") } },
        )
    }
    alternativeFor?.let { plugin ->
        TxModalSheet(onDismissRequest = { alternativeFor = null }) {
            Column(
                Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("${musicSourceLabel(plugin.platform)}的解析来源", style = MaterialTheme.typography.titleLarge)
                Text(
                    "用兼容此平台歌曲的插件获取音频。",
                    Modifier.padding(top = 4.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TxOptionRow(
                    title = "使用自身解析",
                    selected = plugin.meta.alternative == null,
                    onClick = { viewModel.alternative(plugin.platform, null); alternativeFor = null },
                )
                plugins.orEmpty().filter { it.enabled && it.platform != plugin.platform && "getMediaSource" in it.info.methods }.forEach { target ->
                    TxOptionRow(
                        title = musicSourceLabel(target.platform),
                        selected = plugin.meta.alternative == target.platform,
                        onClick = { viewModel.alternative(plugin.platform, target.platform); alternativeFor = null },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    configuring?.let { plugin ->
        var values by remember(plugin.platform) { mutableStateOf(plugin.meta.variables) }
        var showValues by remember { mutableStateOf(false) }
        TxAlertDialog(onDismissRequest = { configuring = null }, title = { Text("${plugin.platform} 参数") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { showValues = !showValues }) { Text(if (showValues) "隐藏参数值" else "显示参数值") }
                plugin.info.variables.forEach { variable ->
                    TxTextField(
                        value = values[variable.key].orEmpty(),
                        onValueChange = { values = values + (variable.key to it.take(4096)) },
                        label = variable.name ?: variable.key,
                        supportingText = variable.hint?.takeIf { it.isNotBlank() },
                        visualTransformation = if (showValues) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }, confirmButton = { TextButton(onClick = { viewModel.variables(plugin.platform, values); configuring = null }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { configuring = null }) { Text("取消") } })
    }
}

@Composable
private fun NetworkQualitySelectorTile(
    icon: ImageVector,
    title: String,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = MusicQuality.fromKey(selectedKey)?.label ?: selectedKey
    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(12.dp),
            color = cardSurfaceColor(),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selectedLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "选择$title",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        TxDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            NETWORK_QUALITY_OPTIONS.forEach { option ->
                TxDropdownMenuItem(
                    text = option.label,
                    selected = selectedKey == option.key,
                    onClick = {
                        expanded = false
                        onSelect(option.key)
                    },
                )
            }
        }
    }
}

@Composable
private fun PluginLinkDialog(title: String, subscription: Boolean, onDismiss: () -> Unit,
    initialName: String = "", initialUrl: String = "",
    onConfirm: (String, String) -> Unit) {
    var name by remember { mutableStateOf(initialName) }
    var url by remember { mutableStateOf(initialUrl) }
    TxAlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (subscription) {
                TxTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    label = "订阅名称",
                    placeholder = "输入订阅名称",
                )
            }
            TxTextField(
                value = url,
                onValueChange = { url = it.take(4096) },
                label = "链接",
                placeholder = "https://...",
                supportingText = if (subscription) "填写 .json 订阅地址" else "填写 .js 插件或 .json 插件列表地址",
                singleLine = false,
                minLines = 2,
                maxLines = 4,
            )
        }
    }, confirmButton = { TextButton(enabled = url.isNotBlank(), onClick = { onConfirm(name, url) }) { Text("导入") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
