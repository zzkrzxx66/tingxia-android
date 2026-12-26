package com.tingxia.app.ui.home

import android.text.format.Formatter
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
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.tingxia.app.music.ui.MusicCatalogViewModel
import com.tingxia.app.music.ui.MusicViewModel
import com.tingxia.app.ui.designsystem.TxLayout
import com.tingxia.app.ui.designsystem.TxSettingsTone
import com.tingxia.app.ui.designsystem.TxSplicedSettingsGroup
import com.tingxia.app.ui.designsystem.TxSplicedSettingsRow
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import com.tingxia.app.ui.designsystem.rememberTxSettingsSplicedPalette
import com.tingxia.app.ui.designsystem.softScrollEdges
import com.tingxia.app.ui.designsystem.txSettingsPageBackground
import com.tingxia.app.ui.shelf.ShelfViewModel
import com.tingxia.app.ui.shelf.XimalayaCatalogViewModel
import com.tingxia.app.ui.stats.StatsUiState
import com.tingxia.app.ui.stats.StatsViewModel
import com.tingxia.app.ui.theme.TxSwitchEmerald
import com.tingxia.app.update.AppUpdateState
import com.tingxia.app.update.AppUpdateViewModel
import com.tingxia.app.ximalaya.XimalayaErrorMapper
import io.github.marckuku.listentime.core.account.AccountsState

/**
 * Personal Hub ("我的"):
 * Strictly focused on identity/quota, listening footprint, and user media resources
 * (offline audiobook cache, music downloads, MusicFree sources). All global preferences,
 * audio effects, playback tuning, backup, and app updates live cleanly in Settings (⚙).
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
    profileViewModel: ProfileViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val appUpdateState by appUpdateViewModel.state.collectAsStateWithLifecycle()
    val books by shelfViewModel.books.collectAsStateWithLifecycle()
    val xmlyAccounts by ximalayaCatalogViewModel.accountsState.collectAsStateWithLifecycle()
    val xmlyAvatars by ximalayaCatalogViewModel.accountAvatars.collectAsStateWithLifecycle()
    val tracks by musicViewModel.tracks.collectAsStateWithLifecycle()
    val plugins by musicCatalogViewModel.plugins.collectAsStateWithLifecycle()
    val downloadTasks by musicViewModel.downloads.tasks.collectAsStateWithLifecycle()
    val bookDownloadBrief by profileViewModel.bookDownloadBrief.collectAsStateWithLifecycle()
    val statsState by statsViewModel.state.collectAsStateWithLifecycle()

    val enabledPluginCount = plugins.orEmpty().count { it.enabled }
    val completedMusicDownloads = downloadTasks.count { it.state == MusicDownloadState.Completed }
    val activeMusicDownloads = downloadTasks.count {
        it.state == MusicDownloadState.Queued || it.state == MusicDownloadState.Running
    }

    val readyAccounts = (xmlyAccounts as? AccountsState.Ready)?.accounts.orEmpty()
    val xmlyPrimary = readyAccounts.firstOrNull { it.primary }
    val xmlyAvatar = xmlyPrimary?.let { xmlyAvatars[it.identity] }

    val hasPendingAppUpdate = appUpdateState is AppUpdateState.Available ||
        appUpdateState is AppUpdateState.ReadyToInstall ||
        appUpdateState is AppUpdateState.Downloading

    val readyReport = (statsState as? StatsUiState.Ready)?.report
    val isStatsLoading = readyReport == null
    val totalMs = readyReport?.all?.totalListenedMs ?: 0L
    val weekMs = readyReport?.all?.weekListenedMs ?: 0L
    val todayMs = readyReport?.all?.todayListenedMs ?: 0L
    val sparklineFractions = remember(readyReport) {
        if (readyReport == null) {
            List(7) { 0.22f }
        } else {
            val byDay = readyReport.all.daily.associateBy { it.dayStartMs }
            val days = (6 downTo 0).map { StatsRepository.shiftDay(readyReport.todayStartMs, -it) }
            val values = days.map { byDay[it]?.listenedMs ?: 0L }
            val peak = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
            if (values.all { it == 0L }) {
                List(7) { 0.16f }
            } else {
                values.map { ms ->
                    if (ms <= 0L) 0.14f else (ms.toFloat() / peak.toFloat()).coerceIn(0.22f, 1f)
                }
            }
        }
    }
    val sparklineHasData = readyReport != null && readyReport.all.weekListenedMs > 0L

    val bookCacheEndValue = remember(bookDownloadBrief, context) {
        when {
            bookDownloadBrief.activeCount > 0 -> "下载中 ${bookDownloadBrief.activeCount}"
            bookDownloadBrief.completedChapters > 0 && bookDownloadBrief.downloadedBytes > 0L ->
                "${Formatter.formatShortFileSize(context, bookDownloadBrief.downloadedBytes)} · ${bookDownloadBrief.completedChapters} 集"
            bookDownloadBrief.completedChapters > 0 -> "${bookDownloadBrief.completedChapters} 集"
            else -> "暂无缓存"
        }
    }
    val musicDownloadEndValue = when {
        activeMusicDownloads > 0 -> "下载中 $activeMusicDownloads"
        completedMusicDownloads > 0 -> "$completedMusicDownloads 首"
        else -> "暂无下载"
    }

    val scheme = MaterialTheme.colorScheme
    val pageBg = txSettingsPageBackground()
    val palette = rememberTxSettingsSplicedPalette()
    val cardBorder = if (palette.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE4E8F0)
    val listState = rememberLazyListState()
    val bottomClearance = rememberBottomBarClearance(24.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = TxLayout.ContentWidth)
                .fillMaxSize()
                .softScrollEdges(listState, fadeColor = pageBg),
            contentPadding = PaddingValues(bottom = bottomClearance),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ── Top Bar: Clean "我的" Title + Single Settings Action ──────────────
            item(key = "profile_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(start = 20.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "我的",
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        letterSpacing = (-0.45).sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        onClick = onOpenSettings,
                        shape = CircleShape,
                        color = palette.cardSurface,
                        border = BorderStroke(0.5.dp, cardBorder),
                        shadowElevation = if (palette.isDark) 0.dp else 0.5.dp,
                        modifier = Modifier
                            .size(40.dp)
                            .semantics { contentDescription = "设置" },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                tint = scheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                            if (hasPendingAppUpdate) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 7.dp, end = 7.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(scheme.error),
                                )
                            }
                        }
                    }
                }
            }

            // ── Contextual Update Banner (only appears when an update is active) ──
            if (hasPendingAppUpdate) {
                item(key = "app_update_banner") {
                    ProfileAppUpdateBanner(
                        state = appUpdateState,
                        onClick = appUpdateViewModel::checkOrOpenUpdate,
                    )
                }
            }

            // ── Hero Card 1: Ximalaya Account & Listening Quota ───────────────────
            item(key = "account_card") {
                ProfileAccountCard(
                    accountsState = xmlyAccounts,
                    primaryAccount = xmlyPrimary,
                    totalAccounts = readyAccounts.size,
                    avatarUrl = xmlyAvatar,
                    cardSurface = palette.cardSurface,
                    raisedSurface = palette.raisedSurface,
                    cardBorder = cardBorder,
                    isDark = palette.isDark,
                    onClick = onOpenXimalayaAccount,
                )
            }

            // ── Hero Card 2: Listening Footprint & Library Overview ───────────────
            item(key = "stats_card") {
                ProfileListeningOverviewCard(
                    isLoading = isStatsLoading,
                    totalMs = totalMs,
                    weekMs = weekMs,
                    todayMs = todayMs,
                    bookCount = books.size,
                    trackCount = tracks.size,
                    sparklineFractions = sparklineFractions,
                    sparklineHasData = sparklineHasData,
                    cardSurface = palette.cardSurface,
                    cardBorder = cardBorder,
                    isDark = palette.isDark,
                    onClick = onOpenStats,
                )
            }

            // ── Resource Management Group (Offline Caches & Music Sources) ────────
            item(key = "resources_group") {
                TxSplicedSettingsGroup(title = "离线与音源") {
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "有声书离线缓存",
                            icon = Icons.Outlined.CloudDownload,
                            tone = TxSettingsTone.Book,
                            supporting = if (bookDownloadBrief.activeCount > 0) {
                                "正在下载 ${bookDownloadBrief.activeCount} 集 · 点此查看队列"
                            } else {
                                "管理章节音频缓存与离线正文"
                            },
                            endValue = bookCacheEndValue,
                            endValueColor = if (bookDownloadBrief.activeCount > 0) scheme.primary else null,
                            showChevron = true,
                            onClick = onOpenBookDownloads,
                        )
                    }
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "音乐离线下载",
                            icon = Icons.Outlined.LibraryMusic,
                            tone = TxSettingsTone.Music,
                            supporting = if (activeMusicDownloads > 0) {
                                "正在下载 $activeMusicDownloads 首 · 管理缓存与队列"
                            } else {
                                "管理已下载曲目与本地空间"
                            },
                            endValue = musicDownloadEndValue,
                            endValueColor = if (activeMusicDownloads > 0) scheme.primary else null,
                            showChevron = true,
                            onClick = onOpenMusicDownloads,
                        )
                    }
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "MusicFree 音乐源",
                            icon = Icons.Outlined.Extension,
                            tone = TxSettingsTone.Listen,
                            supporting = "订阅、启用或导入在线音乐源插件",
                            endValue = if (enabledPluginCount > 0) "$enabledPluginCount 个已启用" else "去配置",
                            endValueBadge = enabledPluginCount > 0,
                            endValueColor = if (enabledPluginCount > 0) scheme.primary else null,
                            showChevron = true,
                            onClick = onOpenPlugins,
                        )
                    }
                }
            }

            // ── Quiet Version Watermark (Updates are managed cleanly in Settings) ─
            item(key = "brand_watermark") {
                Text(
                    text = "听匣 v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant.copy(alpha = 0.46f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ProfileAppUpdateBanner(
    state: AppUpdateState,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (title, subtitle, actionLabel) = when (state) {
        is AppUpdateState.Available -> Triple(
            "发现新版本 v${state.release.versionName}",
            "点击查看更新日志并一键下载安装",
            "查看",
        )
        is AppUpdateState.ReadyToInstall -> Triple(
            "新版本 v${state.release.versionName} 已就绪",
            "安装包已通过 SHA-256 校验，点击立即安装",
            "安装",
        )
        is AppUpdateState.Downloading -> {
            val pct = if (state.totalBytes > 0L) {
                ((state.downloadedBytes * 100L) / state.totalBytes).coerceIn(0L, 100L)
            } else {
                null
            }
            Triple(
                "正在下载 v${state.release.versionName}",
                if (pct != null) "已完成 $pct%，点击查看详情" else "正在下载安装包…",
                pct?.let { "$it%" } ?: "查看",
            )
        }
        else -> return
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = scheme.primary.copy(alpha = 0.08f),
        border = BorderStroke(0.6.dp, scheme.primary.copy(alpha = 0.22f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.SystemUpdateAlt,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(scheme.primary)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onPrimary,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

@Composable
private fun ProfileAccountCard(
    accountsState: AccountsState,
    primaryAccount: io.github.marckuku.listentime.core.account.AccountSummary?,
    totalAccounts: Int,
    avatarUrl: String?,
    cardSurface: Color,
    raisedSurface: Color,
    cardBorder: Color,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isConnected = primaryAccount != null && !primaryAccount.expired
    val isExpired = primaryAccount?.expired == true

    val titleText = when (accountsState) {
        AccountsState.Loading -> "喜马拉雅账号"
        AccountsState.Unavailable -> "账号存储异常"
        is AccountsState.Ready -> when {
            primaryAccount == null -> "登录喜马拉雅账号"
            else -> "喜马拉雅账号"
        }
    }
    val statusBadge: Pair<String, Color>? = when (accountsState) {
        is AccountsState.Ready -> when {
            isExpired -> "已过期" to scheme.error
            isConnected && totalAccounts > 1 -> "$totalAccounts 个账号" to TxSwitchEmerald
            isConnected -> "已连接" to TxSwitchEmerald
            else -> null
        }
        else -> null
    }
    val subtitleText = when (accountsState) {
        AccountsState.Loading -> "正在读取账号状态…"
        AccountsState.Unavailable -> "点此重试加载加密凭据"
        is AccountsState.Ready -> when {
            primaryAccount == null -> "同步订阅、免费听时余额与云端进度"
            isExpired -> "UID ${primaryAccount.uid} · 点此重新登录或更新凭证"
            else -> "UID ${primaryAccount.uid} · 设备 ${primaryAccount.deviceHint}"
        }
    }

    val cardShape = RoundedCornerShape(22.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = cardShape,
        color = cardSurface,
        border = BorderStroke(0.5.dp, cardBorder),
        shadowElevation = if (isDark) 0.dp else 1.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isConnected) {
                        Modifier.background(
                            Brush.horizontalGradient(
                                0f to scheme.primary.copy(alpha = if (isDark) 0.08f else 0.04f),
                                0.65f to Color.Transparent,
                                1f to Color.Transparent,
                            ),
                        )
                    } else {
                        Modifier
                    },
                )
                .clickable(role = Role.Button, onClick = onClick)
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.size(50.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = when {
                                isExpired -> scheme.errorContainer
                                primaryAccount != null -> scheme.primary
                                else -> raisedSurface
                            },
                            border = BorderStroke(0.6.dp, cardBorder),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (avatarUrl != null) {
                                AsyncImage(
                                    model = avatarUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape),
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    if (primaryAccount != null) {
                                        Text(
                                            text = primaryAccount.uid.take(1),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isExpired) scheme.error else scheme.onPrimary,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.AccountCircle,
                                            contentDescription = null,
                                            tint = scheme.onSurfaceVariant,
                                            modifier = Modifier.size(26.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (isConnected || isExpired) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(13.dp)
                                    .clip(CircleShape)
                                    .background(cardSurface)
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(if (isExpired) scheme.error else TxSwitchEmerald),
                            )
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Text(
                                text = titleText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isExpired) scheme.error else scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (statusBadge != null) {
                                val (badgeLabel, badgeColor) = statusBadge
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(badgeColor.copy(alpha = if (isDark) 0.18f else 0.11f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = badgeColor,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Text(
                            text = subtitleText,
                            fontSize = 12.5.sp,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(raisedSurface)
                            .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = if (primaryAccount != null) "管理" else "登录",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = scheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                if (primaryAccount != null && !primaryAccount.expired) {
                    val quotaText = XimalayaErrorMapper.formatQuota(primaryAccount.quota)
                    val quotaFraction = remember(primaryAccount.quota) {
                        if (primaryAccount.quota.newDevice && primaryAccount.quota.remainingSeconds <= 0L) {
                            1f
                        } else {
                            (primaryAccount.quota.remainingSeconds.toFloat() / (20f * 3600f))
                                .coerceIn(0.03f, 1f)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(raisedSurface)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "本月剩余免费听时",
                                fontSize = 12.sp,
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
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(scheme.outlineVariant.copy(alpha = if (isDark) 0.55f else 0.72f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(quotaFraction)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(scheme.primary),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileListeningOverviewCard(
    isLoading: Boolean,
    totalMs: Long,
    weekMs: Long,
    todayMs: Long,
    bookCount: Int,
    trackCount: Int,
    sparklineFractions: List<Float>,
    sparklineHasData: Boolean,
    cardSurface: Color,
    cardBorder: Color,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.07f) else Color(0xFFECEFF4)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(22.dp),
        color = cardSurface,
        border = BorderStroke(0.5.dp, cardBorder),
        shadowElevation = if (isDark) 0.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "收听足迹",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurfaceVariant,
                    )
                    if (isLoading) {
                        Box(
                            modifier = Modifier
                                .padding(vertical = 5.dp)
                                .width(96.dp)
                                .height(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(scheme.surfaceContainerHigh),
                        )
                    } else {
                        Text(
                            text = if (totalMs > 0L) formatProfileDuration(totalMs) else "暂无记录",
                            fontSize = 26.sp,
                            lineHeight = 32.sp,
                            letterSpacing = (-0.5).sp,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurface,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = if (weekMs > 0L) {
                            "近 7 日 ${formatProfileDuration(weekMs)} · 查看详细报告"
                        } else {
                            "查看听书与音乐收听统计报告"
                        },
                        fontSize = 12.sp,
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
                    loading = isLoading,
                )

                Spacer(Modifier.width(6.dp))

                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "查看收听报告",
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.62f),
                    modifier = Modifier.size(19.dp),
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 18.dp),
                thickness = 0.5.dp,
                color = dividerColor,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileMetricCell(
                    value = "$bookCount",
                    unit = "部",
                    label = "书架藏书",
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(24.dp)
                        .background(dividerColor),
                )
                ProfileMetricCell(
                    value = "$trackCount",
                    unit = "首",
                    label = "音乐曲库",
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(24.dp)
                        .background(dividerColor),
                )
                val (todayVal, todayUnit) = splitProfileDuration(todayMs)
                ProfileMetricCell(
                    value = todayVal,
                    unit = todayUnit,
                    label = "今日收听",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ProfileMetricCell(
    value: String,
    unit: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurface,
                maxLines = 1,
            )
            if (unit.isNotEmpty()) {
                Text(
                    text = unit,
                    fontSize = 11.sp,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 1.dp),
                    maxLines = 1,
                )
            }
        }
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
        )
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
        modifier = modifier.height(36.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        fractions.forEachIndexed { index, raw ->
            val clamped = if (loading) 0.24f else raw.coerceIn(0.16f, 1f)
            val isPeak = !loading && hasData && index == maxIdx
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(36.dp * clamped)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        when {
                            loading -> scheme.surfaceContainerHigh
                            isPeak -> scheme.primary
                            hasData -> scheme.primary.copy(alpha = 0.28f)
                            else -> scheme.outlineVariant.copy(alpha = 0.6f)
                        },
                    ),
            )
        }
    }
}

internal fun formatProfileDuration(ms: Long): String {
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

internal fun splitProfileDuration(ms: Long): Pair<String, String> {
    if (ms <= 0L) return "0" to "分钟"
    if (ms < 60_000L) return "<1" to "分钟"
    if (ms < 3_600_000L) return "${ms / 60_000L}" to "分钟"
    val tenths = (ms * 10L) / 3_600_000L
    val number = if (tenths % 10L == 0L) "${tenths / 10L}" else "${tenths / 10L}.${tenths % 10L}"
    return number to "小时"
}
