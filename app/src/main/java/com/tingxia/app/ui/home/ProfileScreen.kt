package com.tingxia.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.tingxia.app.BuildConfig
import com.tingxia.app.data.repo.StatsRepository
import com.tingxia.app.music.download.MusicDownloadState
import com.tingxia.app.music.ui.MusicAudioToolsSheet
import com.tingxia.app.music.ui.MusicCatalogViewModel
import com.tingxia.app.music.ui.MusicViewModel
import com.tingxia.app.ui.designsystem.TxLayout
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSettingsTone
import com.tingxia.app.ui.designsystem.TxSplicedSettingsGroup
import com.tingxia.app.ui.designsystem.TxSplicedSettingsRow
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import com.tingxia.app.ui.designsystem.softScrollEdges
import com.tingxia.app.ui.shelf.ShelfViewModel
import com.tingxia.app.ui.shelf.XimalayaCatalogViewModel
import com.tingxia.app.ui.stats.StatsUiState
import com.tingxia.app.ui.stats.StatsViewModel
import com.tingxia.app.update.AppUpdateState
import com.tingxia.app.update.AppUpdateViewModel
import com.tingxia.app.ximalaya.XimalayaErrorMapper
import io.github.marckuku.listentime.core.account.AccountsState

/**
 * Pure Studio Light ("听匣 · 纯境") Zero-Box Open Architectural Profile Hub ("我的"):
 * pure canvas with 0.5dp hairlines & 8dp pale-mist section bands — zero rounded grey card boxes.
 */
@Composable
fun ProfileScreen(
    shelfViewModel: ShelfViewModel,
    ximalayaCatalogViewModel: XimalayaCatalogViewModel,
    musicViewModel: MusicViewModel,
    musicCatalogViewModel: MusicCatalogViewModel,
    onOpenStats: () -> Unit = {},
    onOpenMusicDownloads: () -> Unit,
    onOpenBookDownloads: () -> Unit,
    onOpenXimalayaAccount: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenSettings: () -> Unit,
    statsViewModel: StatsViewModel = hiltViewModel(),
    appUpdateViewModel: AppUpdateViewModel = hiltViewModel(),
) {
    val appUpdateState by appUpdateViewModel.state.collectAsStateWithLifecycle()
    val books by shelfViewModel.books.collectAsStateWithLifecycle()
    val xmlyAccounts by ximalayaCatalogViewModel.accountsState.collectAsStateWithLifecycle()
    val xmlyAvatars by ximalayaCatalogViewModel.accountAvatars.collectAsStateWithLifecycle()
    val tracks by musicViewModel.tracks.collectAsStateWithLifecycle()
    val plugins by musicCatalogViewModel.plugins.collectAsStateWithLifecycle()
    val downloadTasks by musicViewModel.downloads.tasks.collectAsStateWithLifecycle()
    val statsState by statsViewModel.state.collectAsStateWithLifecycle()
    var showAudioTools by remember { mutableStateOf(false) }

    val enabledPluginCount = plugins.orEmpty().count { it.enabled }
    val completedMusicDownloads = downloadTasks.count { it.state == MusicDownloadState.Completed }
    val readyAccounts = (xmlyAccounts as? AccountsState.Ready)?.accounts.orEmpty()
    val xmlyPrimary = readyAccounts.firstOrNull { it.primary }
    val xmlyAvatar = xmlyPrimary?.let { xmlyAvatars[it.identity] }

    val xmlyTitle = when (xmlyAccounts) {
        AccountsState.Loading -> "喜马拉雅账号"
        AccountsState.Unavailable -> "喜马拉雅账号存储异常"
        is AccountsState.Ready -> when {
            xmlyPrimary == null -> "登录喜马拉雅账号"
            xmlyPrimary.expired -> "UID ${xmlyPrimary.uid} · 登录已过期"
            else -> "UID ${xmlyPrimary.uid}"
        }
    }
    val xmlySubtitle = when (xmlyAccounts) {
        AccountsState.Loading -> "正在读取账号状态…"
        AccountsState.Unavailable -> "点此重试加载加密凭据"
        is AccountsState.Ready -> when {
            xmlyPrimary == null -> "同步订阅、听时余额与云端进度"
            xmlyPrimary.expired -> "点此重新登录或更新凭证"
            readyAccounts.size > 1 -> "喜马拉雅已连接 · 共 ${readyAccounts.size} 个账号"
            else -> "喜马拉雅已连接 · 设备 ${xmlyPrimary.deviceHint}"
        }
    }

    val readyReport = (statsState as? StatsUiState.Ready)?.report
    val isStatsLoading = readyReport == null
    val totalMs = readyReport?.all?.totalListenedMs ?: 0L
    val weekMs = readyReport?.all?.weekListenedMs ?: 0L
    val sparklineFractions = remember(readyReport) {
        if (readyReport == null) {
            List(7) { 0.22f }
        } else {
            val byDay = readyReport.all.daily.associateBy { it.dayStartMs }
            val days = (6 downTo 0).map { StatsRepository.shiftDay(readyReport.todayStartMs, -it) }
            val values = days.map { byDay[it]?.listenedMs ?: 0L }
            val peak = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
            if (values.all { it == 0L }) {
                listOf(0.14f, 0.14f, 0.14f, 0.14f, 0.14f, 0.14f, 0.14f)
            } else {
                values.map { ms ->
                    if (ms <= 0L) 0.12f else (ms.toFloat() / peak.toFloat()).coerceIn(0.2f, 1f)
                }
            }
        }
    }
    val sparklineHasData = readyReport != null && readyReport.all.weekListenedMs > 0L

    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val bottomClearance = rememberBottomBarClearance(24.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = TxLayout.ContentWidth)
                .fillMaxSize()
                .softScrollEdges(listState),
            contentPadding = PaddingValues(bottom = bottomClearance),
        ) {
            // ── Open Account & Inline Listening-Time Quota Section (no redundant giant "我的" header) ──
            item(key = "open_account") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenXimalayaAccount)
                        .padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = when {
                                xmlyPrimary?.expired == true -> scheme.errorContainer
                                xmlyPrimary != null -> scheme.onSurface
                                else -> scheme.surfaceContainerLow
                            },
                            border = BorderStroke(0.5.dp, scheme.outlineVariant),
                            modifier = Modifier.size(46.dp),
                        ) {
                            if (xmlyAvatar != null) {
                                AsyncImage(
                                    model = xmlyAvatar,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape),
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    if (xmlyPrimary != null) {
                                        Text(
                                            text = xmlyPrimary.uid.take(1),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (xmlyPrimary.expired) scheme.error else scheme.surface,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.AccountCircle,
                                            contentDescription = null,
                                            tint = scheme.onSurfaceVariant,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = xmlyTitle,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (xmlyPrimary?.expired == true) scheme.error else scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = xmlySubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = if (xmlyPrimary != null) "管理" else "登录",
                                fontSize = 13.sp,
                                color = scheme.onSurfaceVariant,
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        IconButton(onClick = onOpenSettings, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "设置",
                                tint = scheme.onBackground,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }

                    if (xmlyPrimary != null && !xmlyPrimary.expired) {
                        val quotaText = XimalayaErrorMapper.formatQuota(xmlyPrimary.quota)
                        val quotaFraction = remember(xmlyPrimary.quota) {
                            if (xmlyPrimary.quota.newDevice && xmlyPrimary.quota.remainingSeconds <= 0L) {
                                1f
                            } else {
                                (xmlyPrimary.quota.remainingSeconds.toFloat() / (20f * 3600f))
                                    .coerceIn(0.03f, 1f)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "本月剩余免费听时",
                                fontSize = 12.5.sp,
                                color = scheme.onSurfaceVariant,
                            )
                            Text(
                                text = quotaText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                color = scheme.onSurface,
                            )
                        }
                        Spacer(Modifier.height(7.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .clip(CircleShape)
                                .background(scheme.outlineVariant),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(quotaFraction)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(scheme.primary),
                            )
                        }
                    }
                }
            }

            item(key = "band_1") { TxSectionBand() }

            // ── Embedded Listening Pulse Row -> taps into StatsScreen ─────────────
            item(key = "listening_pulse") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenStats)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "收听记录",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = scheme.onSurfaceVariant,
                        )
                        if (isStatsLoading) {
                            Box(
                                modifier = Modifier
                                    .padding(vertical = 5.dp)
                                    .width(88.dp)
                                    .height(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(scheme.surfaceContainerHigh),
                            )
                        } else {
                            Text(
                                text = if (totalMs > 0L) formatProfileDuration(totalMs) else "暂无记录",
                                fontSize = 24.sp,
                                lineHeight = 30.sp,
                                letterSpacing = (-0.4).sp,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                color = scheme.onSurface,
                                maxLines = 1,
                            )
                        }
                        val detailLine = buildString {
                            if (weekMs > 0L) {
                                append("本周 ")
                                append(formatProfileDuration(weekMs))
                                append(" · ")
                            }
                            append("藏书 ")
                            append(books.size)
                            append(" · 曲目 ")
                            append(tracks.size)
                        }
                        Text(
                            text = detailLine,
                            fontSize = 12.5.sp,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    ProfileMiniSparkline(
                        fractions = sparklineFractions,
                        hasData = sparklineHasData,
                        loading = isStatsLoading,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "查看收听报告",
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            item(key = "band_2") { TxSectionBand() }

            // ── Utility Group 1: Offline Storage & Downloads ──────────────────────
            item(key = "downloads_group") {
                TxSplicedSettingsGroup(title = "离线与缓存") {
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "离线存储与缓存",
                            icon = Icons.Outlined.CloudDownload,
                            tone = TxSettingsTone.Book,
                            supporting = "管理有声书章节缓存与本地空间",
                            endValue = if (books.isNotEmpty()) "${books.size} 部" else null,
                            showChevron = true,
                            onClick = onOpenBookDownloads,
                        )
                    }
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "音乐下载",
                            icon = Icons.Outlined.LibraryMusic,
                            tone = TxSettingsTone.Music,
                            supporting = "查看已缓存曲目与下载队列",
                            endValue = if (completedMusicDownloads > 0) "$completedMusicDownloads 首" else null,
                            showChevron = true,
                            onClick = onOpenMusicDownloads,
                        )
                    }
                }
            }

            item(key = "band_3") { TxSectionBand() }

            // ── Utility Group 2: Plugins, Audio Tools & Settings ──────────────────
            item(key = "audio_and_settings_group") {
                TxSplicedSettingsGroup(title = "音源与偏好") {
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "MusicFree 音乐源插件",
                            icon = Icons.Outlined.Extension,
                            tone = TxSettingsTone.Listen,
                            supporting = "订阅、启用或导入在线音乐源",
                            endValue = if (enabledPluginCount > 0) "$enabledPluginCount 个已启用" else null,
                            showChevron = true,
                            onClick = onOpenPlugins,
                        )
                    }
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "音效与桌面歌词",
                            icon = Icons.Outlined.Tune,
                            tone = TxSettingsTone.Amber,
                            supporting = "5 段均衡器 · 悬浮桌面歌词",
                            showChevron = true,
                            onClick = { showAudioTools = true },
                        )
                    }
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "设置",
                            icon = Icons.Outlined.Settings,
                            tone = TxSettingsTone.Neutral,
                            supporting = "外观主题 · 字体缩放 · 播放 · 备份与关于",
                            showChevron = true,
                            onClick = onOpenSettings,
                        )
                    }
                }
            }

            item(key = "version_footer") {
                val footerLabel = when (val st = appUpdateState) {
                    is AppUpdateState.Available -> "听匣 ${BuildConfig.VERSION_NAME} · 发现新版本 v${st.release.versionName}"
                    is AppUpdateState.ReadyToInstall -> "听匣 ${BuildConfig.VERSION_NAME} · 新版本待安装"
                    is AppUpdateState.Downloading -> "听匣 ${BuildConfig.VERSION_NAME} · 正在下载更新"
                    is AppUpdateState.Checking -> "听匣 ${BuildConfig.VERSION_NAME} · 检查更新中…"
                    else -> "听匣 ${BuildConfig.VERSION_NAME} · 点击检查更新"
                }
                val hasUpdate = appUpdateState is AppUpdateState.Available ||
                    appUpdateState is AppUpdateState.ReadyToInstall ||
                    appUpdateState is AppUpdateState.Downloading
                Text(
                    text = footerLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (hasUpdate) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.52f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clickable(onClick = appUpdateViewModel::checkOrOpenUpdate)
                        .padding(vertical = 8.dp),
                )
            }
        }
    }

    if (showAudioTools) {
        MusicAudioToolsSheet(onDismiss = { showAudioTools = false })
    }
}

@Composable
private fun ProfileMiniSparkline(
    fractions: List<Float>,
    hasData: Boolean,
    loading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val maxIdx = remember(fractions) {
        fractions.indices.maxByOrNull { fractions[it] } ?: (fractions.lastIndex)
    }
    Row(
        modifier = modifier.height(30.dp),
        horizontalArrangement = Arrangement.spacedBy(4.5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        fractions.forEachIndexed { index, raw ->
            val clamped = if (loading) 0.22f else raw.coerceIn(0.14f, 1f)
            val isPeak = !loading && hasData && index == maxIdx
            Box(
                modifier = Modifier
                    .width(4.5.dp)
                    .height(30.dp * clamped)
                    .clip(RoundedCornerShape(2.5.dp))
                    .background(
                        when {
                            loading -> scheme.surfaceContainerHigh
                            isPeak -> scheme.primary
                            hasData -> scheme.onSurface.copy(alpha = 0.22f)
                            else -> scheme.outlineVariant
                        },
                    ),
            )
        }
    }
}

private fun formatProfileDuration(ms: Long): String {
    if (ms <= 0L) return "0 分钟"
    if (ms < 60_000L) return "<1 分钟"
    if (ms < 3_600_000L) return "${ms / 60_000L} 分钟"
    val tenths = (ms * 10L) / 3_600_000L
    return if (tenths % 10L == 0L) {
        "${tenths / 10L} 小时"
    } else {
        "${tenths / 10L}.${tenths % 10L} 小时"
    }
}
