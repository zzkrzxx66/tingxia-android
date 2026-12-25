package com.tingxia.app.download

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.tingxia.app.player.CacheManager
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.ui.components.EmptyState
import com.tingxia.app.ui.components.TxChip
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxDetailTopBar
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.TxSwitch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore

internal fun downloadSourceType(row: OfflineDownload): String = when {
    XimalayaEndpoints.isXimalayaCacheKey(row.key) -> XimalayaEndpoints.SOURCE_TYPE
    row.key.startsWith("fqnovel_") -> "FQNOVEL"
    else -> "LEGACY"
}

internal fun downloadGroupKey(row: OfflineDownload): String =
    "${downloadSourceType(row)}/${row.audioBookId}/${row.toneId}"

internal fun downloadVoiceLabel(row: OfflineDownload): String = when {
    XimalayaEndpoints.isXimalayaCacheKey(row.key) -> "喜马拉雅"
    row.toneId == "0" -> "番茄 · 真人演播"
    else -> "番茄 · 朗读音色 ${row.toneId}"
}

internal fun resolveGroupExpanded(
    groupKey: String,
    defaultExpanded: Boolean,
    overrides: Map<String, Boolean>,
): Boolean = overrides[groupKey] ?: defaultExpanded

internal fun isDownloadFailedRow(row: OfflineDownload): Boolean =
    row.state == OfflineDownload.FAILED || row.textError != null

@androidx.annotation.OptIn(UnstableApi::class)
@HiltViewModel
class DownloadsViewModel @Inject constructor(private val repository: DownloadRepository, private val cache: CacheManager) : ViewModel() {
    val entries = repository.entries
    val wifiOnly = repository.wifiOnly
    val saveText = repository.saveText
    val message = repository.message
    val temporaryBytes = MutableStateFlow(0L)
    val busy = MutableStateFlow(false)
    init {
        act {
            repository.refresh()
            repository.kickPendingIfNeeded()
            temporaryBytes.value = cache.temporaryBytes()
        }
    }
    fun pause(keys: Set<String>) = act { repository.pause(keys) }
    fun resume(keys: Set<String>) = act { repository.resume(keys) }
    fun remove(keys: Set<String>) = act { repository.remove(keys) }
    fun wifi(enabled: Boolean) = act { repository.setWifiOnly(enabled) }
    fun text(enabled: Boolean) = act { repository.setSaveText(enabled) }
    fun clearTemporary() = act { repository.clearTemporary(); temporaryBytes.value = cache.temporaryBytes(); message.value = "已清理临时缓存，主动下载已保留" }
    private fun act(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { message.value = error.message ?: "操作未完成，请重试" }
            finally { busy.value = false }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    initialBookId: Long? = null,
    embedded: Boolean = false,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val wifiOnly by viewModel.wifiOnly.collectAsStateWithLifecycle()
    val saveText by viewModel.saveText.collectAsStateWithLifecycle()
    val temporary by viewModel.temporaryBytes.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(context, bytes)
    var currentBookOnly by rememberSaveable(initialBookId) { mutableStateOf(initialBookId != null) }
    val scopedEntries = remember(entries, currentBookOnly, initialBookId) {
        entries.filter { !currentBookOnly || it.bookId == initialBookId }
    }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf<Set<String>?>(null) }
    var expandedOverrides by rememberSaveable(
        stateSaver = listSaver<Map<String, Boolean>, String>(
            save = { map -> map.entries.map { (k, v) -> (if (v) "1:" else "0:") + k } },
            restore = { encoded ->
                buildMap {
                    encoded.forEach { entry ->
                        when {
                            entry.startsWith("1:") -> put(entry.substring(2), true)
                            entry.startsWith("0:") -> put(entry.substring(2), false)
                        }
                    }
                }
            },
        ),
    ) { mutableStateOf(emptyMap()) }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.message.value = null } }
    val visible = remember(scopedEntries, filter) { scopedEntries.filter { row -> when (filter) {
        1 -> row.state in setOf(OfflineDownload.QUEUED, OfflineDownload.RUNNING, OfflineDownload.PAUSED)
        2 -> row.state == OfflineDownload.COMPLETED
        3 -> isDownloadFailedRow(row)
        else -> true
    } } }
    val groups = remember(visible) { visible.groupBy(::downloadGroupKey) }
    val downloadedBytes = remember(scopedEntries) { scopedEntries.sumOf { it.bytes } }
    val globalActiveKeys = remember(scopedEntries) {
        scopedEntries
            .filter { it.state in setOf(OfflineDownload.QUEUED, OfflineDownload.RUNNING) }
            .mapTo(mutableSetOf()) { it.key }
    }
    val globalPausedKeys = remember(scopedEntries) {
        scopedEntries
            .filter { it.state == OfflineDownload.PAUSED }
            .mapTo(mutableSetOf()) { it.key }
    }
    val globalFailedKeys = remember(scopedEntries) {
        scopedEntries
            .filter(::isDownloadFailedRow)
            .mapTo(mutableSetOf()) { it.key }
    }

    val pageBg = MaterialTheme.colorScheme.background
    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = if (embedded) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!embedded) {
                TxDetailTopBar(
                    title = "有声书离线缓存",
                    onBack = onBack,
                )
            }
        },
        snackbarHost = { TxSnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            if (initialBookId != null) {
                item(key = "scope_tabs") {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TxChip(label = "本书 · 全部音色", selected = currentBookOnly, onClick = { currentBookOnly = true })
                        TxChip(label = "全部书籍", selected = !currentBookOnly, onClick = { currentBookOnly = false })
                    }
                }
            }

            item(key = "storage_overview") {
                Column(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(
                        "已下载音频",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        size(downloadedBytes),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "按书籍和音色管理。旧音色、已移除书籍及未完成的下载也会保留在这里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !busy, onClick = viewModel::clearTemporary)
                            .padding(top = 14.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("清理临时缓存", style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "上限 1 GB，主动下载单独保留；播放时可能再次生成。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            size(temporary),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TxSectionBand()
                }
            }

            item(key = "download_prefs") {
                Column(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Text(
                        "下载偏好",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = wifiOnly, enabled = !busy, role = Role.Switch, onValueChange = viewModel::wifi)
                            .padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "仅在不计费网络下载",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        TxSwitch(
                            checked = wifiOnly,
                            onCheckedChange = null,
                            enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = "仅在不计费网络下载" },
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = saveText, enabled = !busy, role = Role.Switch, onValueChange = viewModel::text)
                            .padding(top = 13.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("同时保存正文", style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "用于新任务；声文时间轴按音色保存",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        TxSwitch(
                            checked = saveText,
                            onCheckedChange = null,
                            enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = "同时保存正文" },
                        )
                    }
                }
                TxSectionBand()
                }
            }

            item(key = "filter_tabs") {
                Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("全部", "进行中", "已完成", "失败").forEachIndexed { i, label ->
                            TxChip(label = label, selected = filter == i, onClick = { filter = i })
                        }
                    }
                    if (globalActiveKeys.isNotEmpty() || globalPausedKeys.isNotEmpty() || globalFailedKeys.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (globalActiveKeys.isNotEmpty()) {
                                TextButton(
                                    onClick = { viewModel.pause(globalActiveKeys) },
                                    enabled = !busy,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text("全部暂停", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            if (globalPausedKeys.isNotEmpty()) {
                                TextButton(
                                    onClick = { viewModel.resume(globalPausedKeys) },
                                    enabled = !busy,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text("全部继续", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            if (globalFailedKeys.isNotEmpty()) {
                                TextButton(
                                    onClick = { viewModel.resume(globalFailedKeys) },
                                    enabled = !busy,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text("重试失败", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    if (busy) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .height(2.dp),
                            trackColor = Color.Transparent,
                        )
                    }
                }
            }

            if (visible.isEmpty()) {
                item(key = "empty_downloads") {
                    EmptyState(
                        icon = Icons.Outlined.CloudDownload,
                        title = "暂无${listOf("下载记录", "进行中的下载", "已完成的下载", "失败的下载")[filter]}",
                        body = if (filter == 0) "在书籍详情页选择章节下载后，会显示在这里。" else "切换其他筛选查看已有任务。",
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }

            groups.forEach { (groupKey, rows) ->
                val defaultExpanded = groups.size == 1 && rows.size <= 10
                val expanded = resolveGroupExpanded(groupKey, defaultExpanded, expandedOverrides)
                item(key = "group:$groupKey") {
                    val keys = rows.mapTo(mutableSetOf()) { it.key }
                    val first = rows.first()
                    val voiceLabel = downloadVoiceLabel(first)
                    val hasRunning = rows.any { it.state in setOf(OfflineDownload.QUEUED, OfflineDownload.RUNNING) }
                    val hasRetryable = rows.any {
                        it.state in setOf(OfflineDownload.PAUSED, OfflineDownload.FAILED) ||
                            (it.state == OfflineDownload.QUEUED && it.error != null) ||
                            it.textError != null
                    }
                    val completedCount = rows.count { it.state == OfflineDownload.COMPLETED && it.textError == null }
                    val failedCount = rows.count(::isDownloadFailedRow)
                    val toggleExpand = {
                        expandedOverrides = expandedOverrides + (groupKey to !expanded)
                    }

                    Column(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = toggleExpand),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    first.bookTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(3.dp))
                                val statusSummary = buildList {
                                    add(voiceLabel)
                                    add("${rows.size} 章")
                                    if (completedCount > 0 && completedCount < rows.size) {
                                        add("已完成 $completedCount")
                                    }
                                    if (failedCount > 0) {
                                        add("失败 $failedCount")
                                    }
                                    add(size(rows.sumOf { it.bytes }))
                                }.joinToString(" · ")
                                Text(
                                    statusSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (expanded) "收起章节" else "展开章节",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (hasRunning) {
                                TextButton(onClick = { viewModel.pause(keys) }, enabled = !busy, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
                                    Text("暂停")
                                }
                            }
                            if (hasRetryable) {
                                TextButton(
                                    onClick = {
                                        viewModel.resume(
                                            rows.filter {
                                                it.state in setOf(OfflineDownload.PAUSED, OfflineDownload.FAILED) ||
                                                    (it.state == OfflineDownload.QUEUED && it.error != null) ||
                                                    it.textError != null
                                            }.mapTo(mutableSetOf()) { it.key },
                                        )
                                    },
                                    enabled = !busy,
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                ) { Text("继续 / 重试") }
                            }
                            TextButton(
                                onClick = { deleting = keys },
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            ) {
                                Text("删除下载", color = MaterialTheme.colorScheme.error)
                            }
                            TextButton(
                                onClick = toggleExpand,
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    if (expanded) "收起" else "展开明细",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (expanded) {
                    itemsIndexed(rows, key = { _, row -> row.key }) { idx, row ->
                        val isError = row.state == OfflineDownload.FAILED || row.error != null || row.textError != null
                        Column(modifier = Modifier.fillMaxWidth().padding(start = 30.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)) {
                            Text(
                                row.chapterTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                when (row.state) {
                                    OfflineDownload.RUNNING -> "下载中 · ${size(row.bytes)}"
                                    OfflineDownload.QUEUED -> row.error ?: if (wifiOnly) "排队中 · 等待不计费网络" else "排队中 · 等待网络或前序任务"
                                    OfflineDownload.PAUSED -> "已暂停 · ${size(row.bytes)}"
                                    OfflineDownload.FAILED -> row.error ?: "下载失败"
                                    else -> "音频已下载 · " + if (row.textSaved) (if (row.textSynced) "正文与时间轴已保存" else "正文已保存 · 无同步时间轴") else row.textError ?: "正文未保存"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (row.state in setOf(OfflineDownload.PAUSED, OfflineDownload.FAILED) ||
                                    (row.state == OfflineDownload.QUEUED && row.error != null) ||
                                    row.textError != null
                                ) {
                                    TextButton(
                                        onClick = { viewModel.resume(setOf(row.key)) },
                                        enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    ) { Text("继续 / 重试", style = MaterialTheme.typography.labelMedium) }
                                }
                                TextButton(
                                    onClick = { deleting = setOf(row.key) },
                                    enabled = !busy,
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        "删除",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (idx < rows.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                )
                            }
                        }
                    }
                }
                item(key = "group_end:$groupKey") {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
            item(key = "bottom_spacer") { Spacer(Modifier.height(24.dp)) }
        }
    }
    deleting?.let { keys ->
        TxAlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除 ${keys.size} 章下载？") },
            text = { Text("涉及 ${entries.filter { it.key in keys }.map(::downloadGroupKey).distinct().size} 组书籍音色。会先停止对应任务，再删除所选音频和离线正文。书籍、播放进度和书签会保留。") },
            confirmButton = {
                TextButton(onClick = { viewModel.remove(keys); deleting = null }) {
                    Text(
                        "删除",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
}
