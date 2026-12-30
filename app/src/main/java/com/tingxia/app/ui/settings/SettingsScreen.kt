package com.tingxia.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.BuildConfig
import com.tingxia.app.R
import com.tingxia.app.data.repo.PlaybackErrorPolicy
import com.tingxia.app.data.repo.ThemeMode
import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.music.audio.MusicAudioSettings
import com.tingxia.app.music.model.MusicQuality
import com.tingxia.app.music.ui.MusicAudioToolsSheet
import com.tingxia.app.player.BookAudioEnhanceMode
import com.tingxia.app.player.PlaybackSpeeds
import com.tingxia.app.player.SeekOffsets
import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.designsystem.ApplyWhenSettled
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxDetailTopBar
import com.tingxia.app.ui.designsystem.TxFloatingSheet
import com.tingxia.app.ui.designsystem.TxFloatingSheetHeader
import com.tingxia.app.ui.designsystem.TxHoldStepPill
import com.tingxia.app.ui.designsystem.TxLayout
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxPillAction
import com.tingxia.app.ui.designsystem.TxSettingsTone
import com.tingxia.app.ui.designsystem.TxSheetDivider
import com.tingxia.app.ui.designsystem.TxSheetGroup
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.TxSplicedSettingsGroup
import com.tingxia.app.ui.designsystem.TxSplicedSettingsRow
import com.tingxia.app.ui.designsystem.TxStudioSlider
import com.tingxia.app.ui.designsystem.TxSwitch
import com.tingxia.app.ui.designsystem.TxTextField
import com.tingxia.app.ui.designsystem.animateTxColor
import com.tingxia.app.ui.designsystem.animateTxDp
import com.tingxia.app.ui.designsystem.pressable
import com.tingxia.app.ui.designsystem.quietSelectable
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import com.tingxia.app.ui.designsystem.rememberTxSettingsSplicedPalette
import com.tingxia.app.ui.designsystem.softScrollEdges
import com.tingxia.app.ui.designsystem.txSettingsPageBackground
import com.tingxia.app.ui.designsystem.txSheetRaisedSurfaceColor
import com.tingxia.app.ui.designsystem.txSplicedItemShape
import com.tingxia.app.ui.theme.TxAccentPreset
import com.tingxia.app.ui.theme.dynamicColorSupported
import com.tingxia.app.update.AppUpdateState
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val MinTextScalePercent = 85
private const val MaxTextScalePercent = 130
private const val DefaultTextScalePercent = 100
private const val TextScaleStep = 5

private enum class QualitySheetTarget {
    WIFI,
    CELLULAR,
}

private enum class SettingsSection(val title: String) {
    ROOT("设置"),
    APPEARANCE("个性化与字体"),
    AUDIOBOOK("听书播控与追更"),
    MUSIC("音乐与音效"),
    BACKUP("备份与恢复"),
    UPDATES("应用更新"),
}

/**
 * Structured 2-tier Settings hub ("设置"):
 * Root overview provides instant theme switching and concise grouped cards with live status
 * summaries; deep sections open clean dedicated sub-pages so every preference has one clear home.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val oledBlack by viewModel.oledBlack.collectAsStateWithLifecycle()
    val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
    val accentPresetKey by viewModel.accentPreset.collectAsStateWithLifecycle()
    val appTextScale by viewModel.appTextScale.collectAsStateWithLifecycle()
    val speed by viewModel.defaultSpeed.collectAsStateWithLifecycle()
    val errorPolicy by viewModel.playbackErrorPolicy.collectAsStateWithLifecycle()
    val skipSilenceEnabled by viewModel.skipSilenceEnabled.collectAsStateWithLifecycle()
    val smartRewindEnabled by viewModel.smartRewindEnabled.collectAsStateWithLifecycle()
    val seekBackwardSeconds by viewModel.seekBackwardSeconds.collectAsStateWithLifecycle()
    val seekForwardSeconds by viewModel.seekForwardSeconds.collectAsStateWithLifecycle()
    val headsetSkipSeekMode by viewModel.headsetSkipSeekMode.collectAsStateWithLifecycle()
    val bookNavigationAutoPause by viewModel.bookNavigationAutoPause.collectAsStateWithLifecycle()
    val bookAudioEnhanceMode by viewModel.bookAudioEnhanceMode.collectAsStateWithLifecycle()
    val sleepFadeOutEnabled by viewModel.sleepFadeOutEnabled.collectAsStateWithLifecycle()
    val sleepShakeToExtend by viewModel.sleepShakeToExtend.collectAsStateWithLifecycle()
    val wifiMusicQuality by viewModel.wifiMusicQuality.collectAsStateWithLifecycle()
    val cellularMusicQuality by viewModel.cellularMusicQuality.collectAsStateWithLifecycle()
    val musicAudioState by viewModel.musicAudioState.collectAsStateWithLifecycle()
    val musicAudioRoute by viewModel.musicAudioRoute.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val includeCovers by viewModel.includeBackupCovers.collectAsStateWithLifecycle()
    val backupPreview by viewModel.backupPreview.collectAsStateWithLifecycle()
    val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
    val backupResult by viewModel.backupResult.collectAsStateWithLifecycle()
    val retrySettings by viewModel.retrySettings.collectAsStateWithLifecycle()
    val lastBackupAt by viewModel.lastBackupAt.collectAsStateWithLifecycle()
    val updateCheck by viewModel.updateCheckEnabled.collectAsStateWithLifecycle()
    val updateIntervalHours by viewModel.updateCheckIntervalHours.collectAsStateWithLifecycle()
    val lastUpdateSweepAt by viewModel.lastUpdateSweepAt.collectAsStateWithLifecycle()
    val bookUpdateChecking by viewModel.bookUpdateChecking.collectAsStateWithLifecycle()
    val appUpdateAutoCheck by viewModel.appUpdateAutoCheck.collectAsStateWithLifecycle()
    val appUpdateMirrorPrefix by viewModel.appUpdateMirrorPrefix.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val snackbar = remember { SnackbarHostState() }
    var currentSection by rememberSaveable { mutableStateOf(SettingsSection.ROOT) }
    var textSizeSheet by remember { mutableStateOf(false) }
    var speedSheet by remember { mutableStateOf(false) }
    var seekStepSheet by remember { mutableStateOf(false) }
    var enhanceModeSheet by remember { mutableStateOf(false) }
    var updateIntervalSheet by remember { mutableStateOf(false) }
    var qualitySheetTarget by remember { mutableStateOf<QualitySheetTarget?>(null) }
    var errorPolicySheet by remember { mutableStateOf(false) }
    var showAudioTools by remember { mutableStateOf(false) }
    var batteryDialog by remember { mutableStateOf(false) }
    var mirrorDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = currentSection != SettingsSection.ROOT) {
        currentSection = SettingsSection.ROOT
    }

    val exportBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? -> uri?.let(viewModel::exportBackup) }
    val importBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? -> uri?.let(viewModel::importBackup) }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }
    LaunchedEffect(error) {
        error?.let {
            snackbar.showSnackbar(it)
            viewModel.clearError()
        }
    }

    backupPreview?.let { document ->
        TxAlertDialog(
            onDismissRequest = viewModel::dismissBackupPreview,
            title = { Text(stringResource(R.string.import_backup)) },
            text = {
                Text(
                    stringResource(
                        R.string.restore_backup_body,
                        document.books.size,
                        document.books.sumOf { it.bookmarks.size },
                    ) + "\n音乐：${document.music.tracks.size} 首歌曲、${document.music.playlists.size} 个歌单（含喜欢）。" +
                        "\n备份日期：${DateFormat.getDateTimeInstance().format(Date(document.exportedAt))}" +
                        "\n已有歌曲的自定义标题、歌词和封面选择将以备份为准。",
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmRestore) {
                    Text(stringResource(R.string.restore_backup_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissBackupPreview) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    backupResult?.let { result ->
        TxAlertDialog(
            onDismissRequest = viewModel::dismissBackupResult,
            title = { Text(if (result.failure) "操作失败" else if (result.partial) "部分完成" else "操作完成") },
            text = { Text(result.text, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissBackupResult) { Text("知道了") }
            },
            dismissButton = if (retrySettings != null) {
                {
                    TextButton(onClick = viewModel::retryRestoreSettings) { Text("仅重试设置") }
                }
            } else {
                null
            },
        )
    }

    if (batteryDialog) {
        TxAlertDialog(
            onDismissRequest = { batteryDialog = false },
            title = { Text("后台播放防中断") },
            text = {
                Text(
                    text = stringResource(R.string.about_battery_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        batteryDialog = false
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(Uri.fromParts("package", context.packageName, null))
                        runCatching { context.startActivity(intent) }
                    },
                ) { Text("前往系统应用详情") }
            },
            dismissButton = {
                TextButton(onClick = { batteryDialog = false }) { Text("关闭") }
            },
        )
    }

    val scheme = MaterialTheme.colorScheme
    val pageBg = txSettingsPageBackground()
    val palette = rememberTxSettingsSplicedPalette()
    val dock = LocalDockHeight.current
    val bottomClearance = rememberBottomBarClearance(28.dp)
    val selectedPreset = TxAccentPreset.fromKey(accentPresetKey)
    val accentEnabled = !dynamicColor
    val textScalePercent = (appTextScale * 100f).roundToInt()

    val activeMusicProfile = musicAudioState.profiles[musicAudioRoute]
    val musicEqLabel = if (activeMusicProfile?.enabled == true) {
        MusicAudioSettings.labels[activeMusicProfile.preset] ?: "自定义"
    } else {
        "原声"
    }
    val wifiQualityLabel = MusicQuality.fromKey(wifiMusicQuality)?.label ?: wifiMusicQuality
    val cellularQualityLabel = MusicQuality.fromKey(cellularMusicQuality)?.label ?: cellularMusicQuality

    val appearanceSummary = buildList {
        add(if (dynamicColor) "壁纸取色" else selectedPreset.label)
        if (oledBlack) add("OLED 纯黑")
        add("字体 $textScalePercent%")
    }.joinToString(" · ")

    val audiobookSummary = buildList {
        add("倍速 ${PlaybackSpeeds.label(speed)}")
        if (bookAudioEnhanceMode != BookAudioEnhanceMode.OFF) add(bookAudioEnhanceMode.label)
        add(if (updateCheck) "每 $updateIntervalHours 小时追更" else "追更已关")
    }.joinToString(" · ")

    val musicSummary = buildList {
        add("Wi-Fi $wifiQualityLabel")
        add(if (activeMusicProfile?.enabled == true) "均衡器 $musicEqLabel" else "原声")
        if (musicAudioState.desktopLyrics) add("桌面歌词开")
    }.joinToString(" · ")

    val appUpdateBadge = when (val st = appUpdateState) {
        is AppUpdateState.Checking -> "检查中…"
        is AppUpdateState.Available -> "新版本 v${st.release.versionName}"
        is AppUpdateState.Downloading -> {
            if (st.totalBytes > 0L) {
                val pct = ((st.downloadedBytes * 100L) / st.totalBytes).coerceIn(0L, 100L)
                "下载中 $pct%"
            } else {
                "下载中…"
            }
        }
        is AppUpdateState.Verifying -> "校验中…"
        is AppUpdateState.ReadyToInstall -> "待安装 v${st.release.versionName}"
        is AppUpdateState.UpToDate -> "已最新"
        else -> "v${BuildConfig.VERSION_NAME}"
    }
    val hasAppUpdateHighlight = appUpdateState is AppUpdateState.Available ||
        appUpdateState is AppUpdateState.ReadyToInstall ||
        appUpdateState is AppUpdateState.Downloading

    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TxDetailTopBar(
                title = currentSection.title,
                onBack = {
                    if (currentSection == SettingsSection.ROOT) {
                        onBack()
                    } else {
                        currentSection = SettingsSection.ROOT
                    }
                },
                containerColor = pageBg,
                showDivider = false,
            )
        },
        snackbarHost = {
            TxSnackbarHost(
                hostState = snackbar,
                modifier = if (dock > 0.dp) Modifier.padding(bottom = dock + 6.dp) else Modifier.navigationBarsPadding(),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val rootScrollState = rememberScrollState()
            AnimatedContent(
                targetState = currentSection,
                transitionSpec = {
                    val forward = targetState != SettingsSection.ROOT
                    if (forward) {
                        (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 5 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200)) { -it / 10 } + fadeOut(tween(140)))
                    } else {
                        (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 6 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200)) { it / 5 } + fadeOut(tween(150)))
                    }
                },
                label = "settingsSectionTransition",
                modifier = Modifier
                    .widthIn(max = TxLayout.ContentWidth)
                    .fillMaxSize(),
            ) { section ->
                val scrollState = if (section == SettingsSection.ROOT) rootScrollState else rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .softScrollEdges(scrollState, fadeColor = pageBg)
                        .verticalScroll(scrollState)
                        .then(if (dock == 0.dp) Modifier.navigationBarsPadding() else Modifier)
                        .padding(top = 6.dp, bottom = bottomClearance),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    when (section) {
                        SettingsSection.ROOT -> {
                            // ── Group 1: Appearance ──────────────────────────────────
                            TxSplicedSettingsGroup(title = "外观") {
                                item(insetDivider = false) { _ ->
                                    ThemeSampleCard(
                                        mode = themeMode,
                                        onSelect = viewModel::setThemeMode,
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "个性化与字体",
                                        icon = Icons.Outlined.Palette,
                                        tone = TxSettingsTone.Amber,
                                        supporting = appearanceSummary,
                                        showChevron = true,
                                        onClick = { currentSection = SettingsSection.APPEARANCE },
                                    )
                                }
                            }

                            // ── Group 2: Playback & Audio ────────────────────────────
                            TxSplicedSettingsGroup(title = "播放与音频") {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "听书播控与追更",
                                        icon = Icons.Outlined.Headphones,
                                        tone = TxSettingsTone.Listen,
                                        supporting = audiobookSummary,
                                        showChevron = true,
                                        onClick = { currentSection = SettingsSection.AUDIOBOOK },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "音乐与音效",
                                        icon = Icons.Outlined.GraphicEq,
                                        tone = TxSettingsTone.Music,
                                        supporting = musicSummary,
                                        showChevron = true,
                                        onClick = { currentSection = SettingsSection.MUSIC },
                                    )
                                }
                            }

                            // ── Group 3: Data & System ───────────────────────────────
                            TxSplicedSettingsGroup(title = "数据与系统") {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = stringResource(R.string.backup_restore),
                                        icon = Icons.Outlined.CloudUpload,
                                        tone = TxSettingsTone.Book,
                                        supporting = if (lastBackupAt > 0L) {
                                            "上次导出：${formatSettingsTimestamp(lastBackupAt)}"
                                        } else {
                                            "导出或还原书架进度、书签、歌单与设置"
                                        },
                                        showChevron = true,
                                        onClick = { currentSection = SettingsSection.BACKUP },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "系统通知",
                                        icon = Icons.Outlined.Notifications,
                                        tone = TxSettingsTone.Listen,
                                        supporting = "管理播放控制栏、下载进度与章节更新通知",
                                        showChevron = true,
                                        onClick = {
                                            val primary = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                                .setData(Uri.fromParts("package", context.packageName, null))
                                            runCatching { context.startActivity(primary) }
                                                .onFailure { runCatching { context.startActivity(fallback) } }
                                        },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "后台播放防中断",
                                        icon = Icons.Outlined.BatteryChargingFull,
                                        tone = TxSettingsTone.Music,
                                        supporting = "锁屏后中断时的电池优化与自启动建议",
                                        showChevron = true,
                                        onClick = { batteryDialog = true },
                                    )
                                }
                            }

                            // ── Group 4: Updates & About ─────────────────────────────
                            TxSplicedSettingsGroup(title = "更新与关于") {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "应用更新",
                                        icon = Icons.Outlined.SystemUpdateAlt,
                                        tone = TxSettingsTone.Listen,
                                        supporting = buildString {
                                            append(if (appUpdateAutoCheck) "自动检查已开启" else "手动检查")
                                            append(" · ")
                                            append(if (appUpdateMirrorPrefix.isBlank()) "官方直连" else "已设加速镜像")
                                        },
                                        endValue = appUpdateBadge,
                                        endValueBadge = hasAppUpdateHighlight,
                                        endValueColor = if (hasAppUpdateHighlight) scheme.primary else null,
                                        showChevron = true,
                                        onClick = { currentSection = SettingsSection.UPDATES },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "开源许可与署名",
                                        icon = Icons.Outlined.Description,
                                        tone = TxSettingsTone.Neutral,
                                        supporting = "听匣 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · 项目与第三方许可",
                                        showChevron = true,
                                        onClick = onOpenLicenses,
                                    )
                                }
                            }
                        }

                        SettingsSection.APPEARANCE -> {
                            TxSplicedSettingsGroup(title = "深色与取色") {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "OLED 纯黑深色",
                                        icon = Icons.Outlined.DarkMode,
                                        tone = TxSettingsTone.Neutral,
                                        supporting = if (themeMode == ThemeMode.LIGHT) {
                                            "当前为浅色模式；切换至深色或跟随系统深色时生效"
                                        } else {
                                            "深色模式下画布变为纯黑，更省电且对比度更高"
                                        },
                                        checked = oledBlack,
                                        onClick = { viewModel.setOledBlack(!oledBlack) },
                                        trailing = { TxSwitch(checked = oledBlack, onCheckedChange = null) },
                                    )
                                }
                                if (dynamicColorSupported) {
                                    item { shape ->
                                        TxSplicedSettingsRow(
                                            shape = shape,
                                            title = stringResource(R.string.dynamic_color),
                                            icon = Icons.Outlined.AutoAwesome,
                                            tone = TxSettingsTone.Listen,
                                            supporting = stringResource(R.string.dynamic_color_summary),
                                            checked = dynamicColor,
                                            onClick = { viewModel.setDynamicColor(!dynamicColor) },
                                            trailing = { TxSwitch(checked = dynamicColor, onCheckedChange = null) },
                                        )
                                    }
                                }
                            }

                            TxSplicedSettingsGroup(
                                title = "点缀氛围",
                                footer = if (accentEnabled) {
                                    "当前已选用「${selectedPreset.label}」，应用于进度线、按钮与高亮状态。"
                                } else {
                                    "关闭「跟随系统取色」后可手动选择点缀色预设。"
                                },
                            ) {
                                item(insetDivider = false) { _ ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        AccentPresetGrid(
                                            selected = selectedPreset,
                                            enabled = accentEnabled,
                                            onSelect = { preset ->
                                                viewModel.setAccentPreset(
                                                    if (preset == TxAccentPreset.STUDIO) null else preset.key,
                                                )
                                            },
                                        )
                                    }
                                }
                            }

                            TxSplicedSettingsGroup(title = "界面字号") {
                                item(insetDivider = false) { _ ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(role = Role.Button) { textSizeSheet = true }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = "当前字号预览",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = scheme.onSurfaceVariant.copy(alpha = 0.80f),
                                        )
                                        Text(
                                            text = "三体 · 第一部",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onSurface,
                                        )
                                        Text(
                                            text = "第 12 章 · 科学边界 · 剩余 24 分钟",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurfaceVariant.copy(alpha = 0.82f),
                                        )
                                    }
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "应用字体大小",
                                        icon = Icons.Outlined.TextFields,
                                        tone = TxSettingsTone.Amber,
                                        supporting = "独立缩放应用界面文字，不影响系统设置",
                                        endValue = "$textScalePercent%",
                                        endValueBadge = textScalePercent != DefaultTextScalePercent,
                                        showChevron = true,
                                        onClick = { textSizeSheet = true },
                                    )
                                }
                            }
                        }

                        SettingsSection.AUDIOBOOK -> {
                            TxSplicedSettingsGroup(title = "播控与进度") {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = stringResource(R.string.default_speed),
                                        icon = AppIcons.SpeedGauge,
                                        tone = TxSettingsTone.Listen,
                                        supporting = "新打开的有声书默认使用此倍速",
                                        endValue = PlaybackSpeeds.label(speed),
                                        showChevron = true,
                                        onClick = { speedSheet = true },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "快退 / 快进步长",
                                        icon = Icons.Outlined.Tune,
                                        tone = TxSettingsTone.Listen,
                                        supporting = "自定义播放器与通知栏的快退、快进秒数",
                                        endValue = "-${seekBackwardSeconds}s / +${seekForwardSeconds}s",
                                        showChevron = true,
                                        onClick = { seekStepSheet = true },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "跳过静音",
                                        icon = Icons.Outlined.FastForward,
                                        tone = TxSettingsTone.Listen,
                                        supporting = "自动压缩停顿，提速听书更紧凑",
                                        checked = skipSilenceEnabled,
                                        onClick = { viewModel.setSkipSilenceEnabled(!skipSilenceEnabled) },
                                        trailing = { TxSwitch(checked = skipSilenceEnabled, onCheckedChange = null) },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "暂停智能回退",
                                        icon = Icons.Outlined.Replay,
                                        tone = TxSettingsTone.Listen,
                                        supporting = "暂停片刻后继续播放时自动回退 2–5 秒，衔接上下文",
                                        checked = smartRewindEnabled,
                                        onClick = { viewModel.setSmartRewindEnabled(!smartRewindEnabled) },
                                        trailing = { TxSwitch(checked = smartRewindEnabled, onCheckedChange = null) },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = stringResource(R.string.playback_error_policy),
                                        icon = Icons.Outlined.ErrorOutline,
                                        tone = TxSettingsTone.Danger,
                                        supporting = stringResource(R.string.playback_error_policy_summary),
                                        endValue = stringResource(
                                            if (errorPolicy == PlaybackErrorPolicy.STOP) {
                                                R.string.playback_error_stop
                                            } else {
                                                R.string.playback_error_skip
                                            },
                                        ),
                                        showChevron = true,
                                        onClick = { errorPolicySheet = true },
                                    )
                                }
                            }

                            TxSplicedSettingsGroup(title = "听感与外设") {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "听书听感增强",
                                        icon = Icons.Outlined.GraphicEq,
                                        tone = TxSettingsTone.Listen,
                                        supporting = "人声清晰或夜间柔声处理，播放时实时生效",
                                        endValue = bookAudioEnhanceMode.label,
                                        showChevron = true,
                                        onClick = { enhanceModeSheet = true },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "蓝牙 / 线控按键快进快退",
                                        icon = Icons.Outlined.Headphones,
                                        tone = TxSettingsTone.Book,
                                        supporting = "切歌键改为快退/快进指定秒数，而不是切换章节",
                                        checked = headsetSkipSeekMode,
                                        onClick = { viewModel.setHeadsetSkipSeekMode(!headsetSkipSeekMode) },
                                        trailing = { TxSwitch(checked = headsetSkipSeekMode, onCheckedChange = null) },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "导航播报自动暂停",
                                        icon = Icons.Outlined.Navigation,
                                        tone = TxSettingsTone.Amber,
                                        supporting = "开启切语音通道；关闭保留宽频原声避免蓝牙发闷",
                                        checked = bookNavigationAutoPause,
                                        onClick = { viewModel.setBookNavigationAutoPause(!bookNavigationAutoPause) },
                                        trailing = { TxSwitch(checked = bookNavigationAutoPause, onCheckedChange = null) },
                                    )
                                }
                            }

                            TxSplicedSettingsGroup(title = "睡眠定时") {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "结束前 15 秒音量渐弱",
                                        icon = Icons.AutoMirrored.Outlined.VolumeDown,
                                        tone = TxSettingsTone.Listen,
                                        supporting = "定时即将结束时平缓降低音量，避免突然静音惊醒",
                                        checked = sleepFadeOutEnabled,
                                        onClick = { viewModel.setSleepFadeOutEnabled(!sleepFadeOutEnabled) },
                                        trailing = { TxSwitch(checked = sleepFadeOutEnabled, onCheckedChange = null) },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "摇一摇续时 10 分钟",
                                        icon = Icons.Outlined.Vibration,
                                        tone = TxSettingsTone.Amber,
                                        supporting = "定时尾声或刚暂停时轻摇手机自动延长 10 分钟",
                                        checked = sleepShakeToExtend,
                                        onClick = { viewModel.setSleepShakeToExtend(!sleepShakeToExtend) },
                                        trailing = { TxSwitch(checked = sleepShakeToExtend, onCheckedChange = null) },
                                    )
                                }
                            }

                            TxSplicedSettingsGroup(
                                title = "连载书籍追更",
                                footer = "仅检查已加入书架且未完结的番茄 / 喜马拉雅在线书，本地导入书籍不参与在线追更。单本书也可在详情页随时手动点「追更」。",
                            ) {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = stringResource(R.string.settings_update_check),
                                        icon = Icons.Outlined.Sync,
                                        tone = TxSettingsTone.Book,
                                        supporting = stringResource(R.string.settings_update_check_summary),
                                        checked = updateCheck,
                                        onClick = { viewModel.setUpdateCheckEnabled(!updateCheck) },
                                        trailing = { TxSwitch(checked = updateCheck, onCheckedChange = null) },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "自动检查频率",
                                        icon = Icons.Outlined.Schedule,
                                        tone = TxSettingsTone.Listen,
                                        supporting = "打开或切回应用时，距上次检查超过该间隔即自动追更",
                                        endValue = "每 $updateIntervalHours 小时",
                                        enabled = updateCheck,
                                        showChevron = true,
                                        onClick = { updateIntervalSheet = true },
                                    )
                                }
                                item { shape ->
                                    val lastCheckText = if (lastUpdateSweepAt > 0L) {
                                        "上次检查：${formatSettingsTimestamp(lastUpdateSweepAt)}"
                                    } else {
                                        "尚未执行过全书架追更检查"
                                    }
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "立即检查全部连载",
                                        icon = Icons.Outlined.SystemUpdateAlt,
                                        tone = TxSettingsTone.Book,
                                        supporting = lastCheckText,
                                        enabled = !bookUpdateChecking,
                                        showChevron = !bookUpdateChecking,
                                        trailing = if (bookUpdateChecking) {
                                            {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                    color = scheme.primary,
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        onClick = viewModel::sweepBookUpdatesNow,
                                    )
                                }
                            }
                        }

                        SettingsSection.MUSIC -> {
                            TxSplicedSettingsGroup(
                                title = "音效与歌词",
                                footer = "均衡器按输出设备（扬声器 / 有线耳机 / 蓝牙）独立保存预设，仅作用于音乐播放。",
                            ) {
                                item { shape ->
                                    val audioDetail = buildList {
                                        add(if (activeMusicProfile?.enabled == true) "均衡器：$musicEqLabel" else "均衡器：关闭")
                                        if (musicAudioState.normalize) add("音量平衡开")
                                        add(if (musicAudioState.desktopLyrics) "桌面歌词开" else "桌面歌词关")
                                    }.joinToString(" · ")
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "音效与桌面歌词",
                                        icon = Icons.Outlined.Tune,
                                        tone = TxSettingsTone.Amber,
                                        supporting = audioDetail,
                                        showChevron = true,
                                        onClick = { showAudioTools = true },
                                    )
                                }
                            }

                            TxSplicedSettingsGroup(
                                title = "在线播放音质",
                                footer = "优先按所选音质解析，当前音源不支持该档位时会自动平滑降级。",
                            ) {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "Wi-Fi 默认音质",
                                        icon = Icons.Outlined.Wifi,
                                        tone = TxSettingsTone.Music,
                                        supporting = "Wi-Fi 环境下优先使用的在线播放音质",
                                        endValue = wifiQualityLabel,
                                        showChevron = true,
                                        onClick = { qualitySheetTarget = QualitySheetTarget.WIFI },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "移动网络音质",
                                        icon = Icons.Outlined.SignalCellularAlt,
                                        tone = TxSettingsTone.Music,
                                        supporting = "使用蜂窝流量时的音质上限，兼顾听感与流量",
                                        endValue = cellularQualityLabel,
                                        showChevron = true,
                                        onClick = { qualitySheetTarget = QualitySheetTarget.CELLULAR },
                                    )
                                }
                            }
                        }

                        SettingsSection.BACKUP -> {
                            TxSplicedSettingsGroup(
                                title = "本地备份与恢复",
                                footer = stringResource(R.string.backup_restore_summary),
                            ) {
                                backupBusy?.let { label ->
                                    item(insetDivider = false) { _ ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = scheme.primary,
                                            )
                                        }
                                    }
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = stringResource(R.string.export_backup),
                                        icon = Icons.Outlined.CloudUpload,
                                        tone = TxSettingsTone.Listen,
                                        supporting = if (lastBackupAt > 0L) {
                                            "上次导出：${formatSettingsTimestamp(lastBackupAt)}"
                                        } else {
                                            "导出书架进度、书签、歌单与偏好设置"
                                        },
                                        enabled = backupBusy == null,
                                        showChevron = true,
                                        onClick = {
                                            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
                                            exportBackup.launch("tingxia-backup-$stamp.json")
                                        },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = stringResource(R.string.import_backup),
                                        icon = Icons.Outlined.CloudDownload,
                                        tone = TxSettingsTone.Book,
                                        supporting = "选择 JSON 备份文件并预览还原内容",
                                        enabled = backupBusy == null,
                                        showChevron = true,
                                        onClick = {
                                            importBackup.launch(arrayOf("application/json", "text/json", "text/plain"))
                                        },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "导出时包含封面缩略图",
                                        icon = Icons.Outlined.Image,
                                        tone = TxSettingsTone.Amber,
                                        supporting = "仅包含私有书籍封面缩略图，不含音频文件",
                                        enabled = backupBusy == null,
                                        checked = includeCovers,
                                        onClick = { viewModel.includeBackupCovers.value = !includeCovers },
                                        trailing = {
                                            TxSwitch(
                                                checked = includeCovers,
                                                onCheckedChange = null,
                                                enabled = backupBusy == null,
                                            )
                                        },
                                    )
                                }
                            }
                        }

                        SettingsSection.UPDATES -> {
                            AppUpdateHeroCard(
                                state = appUpdateState,
                                cardSurface = palette.cardSurface,
                                isDark = palette.isDark,
                                onAction = viewModel::checkOrOpenAppUpdate,
                            )

                            TxSplicedSettingsGroup(
                                title = "更新策略",
                                footer = "应用内安装前会核对发布页的 SHA-256 校验值，未通过时可重试或打开发布页。",
                            ) {
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "自动检查应用更新",
                                        icon = Icons.Outlined.SystemUpdateAlt,
                                        tone = TxSettingsTone.Listen,
                                        supporting = "启动或回到前台时检查，每 24 小时一次；失败后前台自动重试",
                                        checked = appUpdateAutoCheck,
                                        onClick = { viewModel.setAppUpdateAutoCheck(!appUpdateAutoCheck) },
                                        trailing = { TxSwitch(checked = appUpdateAutoCheck, onCheckedChange = null) },
                                    )
                                }
                                item { shape ->
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "更新下载加速镜像",
                                        icon = Icons.Outlined.CloudDownload,
                                        tone = TxSettingsTone.Neutral,
                                        supporting = if (appUpdateMirrorPrefix.isBlank()) {
                                            "当前使用 GitHub 官方直连（可选填 https:// 镜像前缀）"
                                        } else {
                                            appUpdateMirrorPrefix
                                        },
                                        endValue = if (appUpdateMirrorPrefix.isBlank()) "直连" else "已配置",
                                        showChevron = true,
                                        onClick = { mirrorDialog = true },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAudioTools) {
        MusicAudioToolsSheet(onDismiss = { showAudioTools = false })
    }

    if (mirrorDialog) {
        var draft by remember(appUpdateMirrorPrefix) { mutableStateOf(appUpdateMirrorPrefix) }
        TxAlertDialog(
            onDismissRequest = { mirrorDialog = false },
            title = { Text("更新下载加速镜像") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "可选填支持 GitHub Releases 的 https:// 镜像前缀（例如 https://gh-proxy.com/），留空则使用官方直连。应用内安装前需通过 SHA-256 校验。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    TxTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        placeholder = "留空使用 GitHub 官方直连",
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (viewModel.setAppUpdateMirrorPrefix(draft)) {
                            mirrorDialog = false
                        }
                    },
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { mirrorDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (textSizeSheet) {
        AppTextSizeSheet(
            scale = appTextScale,
            onScale = viewModel::setAppTextScale,
            onDismiss = { textSizeSheet = false },
        )
    }

    if (speedSheet) {
        DefaultSpeedFloatingSheet(
            currentSpeed = speed,
            onSelect = {
                viewModel.setDefaultSpeed(it)
                speedSheet = false
            },
            onDismiss = { speedSheet = false },
        )
    }

    if (seekStepSheet) {
        SeekStepFloatingSheet(
            backwardSeconds = seekBackwardSeconds,
            forwardSeconds = seekForwardSeconds,
            onSelectBackward = viewModel::setSeekBackwardSeconds,
            onSelectForward = viewModel::setSeekForwardSeconds,
            onDismiss = { seekStepSheet = false },
        )
    }

    if (enhanceModeSheet) {
        BookAudioEnhanceFloatingSheet(
            currentMode = bookAudioEnhanceMode,
            onSelect = {
                viewModel.setBookAudioEnhanceMode(it)
                enhanceModeSheet = false
            },
            onDismiss = { enhanceModeSheet = false },
        )
    }

    if (updateIntervalSheet) {
        UpdateIntervalFloatingSheet(
            currentHours = updateIntervalHours,
            onSelect = {
                viewModel.setUpdateCheckIntervalHours(it)
                updateIntervalSheet = false
            },
            onDismiss = { updateIntervalSheet = false },
        )
    }

    qualitySheetTarget?.let { target ->
        val isWifi = target == QualitySheetTarget.WIFI
        MusicQualityFloatingSheet(
            title = if (isWifi) "Wi-Fi 默认音质" else "移动网络音质",
            subtitle = if (isWifi) {
                "Wi-Fi 环境下优先按所选音质解析，不支持时自动降级"
            } else {
                "移动网络下优先按所选音质解析，节省流量并保持流畅"
            },
            currentQualityKey = if (isWifi) wifiMusicQuality else cellularMusicQuality,
            onSelect = { key ->
                if (isWifi) viewModel.setWifiMusicQuality(key) else viewModel.setCellularMusicQuality(key)
                qualitySheetTarget = null
            },
            onDismiss = { qualitySheetTarget = null },
        )
    }

    if (errorPolicySheet) {
        ErrorPolicyFloatingSheet(
            currentPolicy = errorPolicy,
            onSelect = {
                viewModel.setPlaybackErrorPolicy(it)
                errorPolicySheet = false
            },
            onDismiss = { errorPolicySheet = false },
        )
    }
}

@Composable
private fun AppUpdateHeroCard(
    state: AppUpdateState,
    cardSurface: Color,
    isDark: Boolean,
    onAction: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E9F0)
    val statusLine = when (state) {
        is AppUpdateState.Checking -> "正在从 GitHub Releases 检查最新版本…"
        is AppUpdateState.Available -> "发现新版本 v${state.release.versionName}，可随时下载安装"
        is AppUpdateState.Downloading -> {
            if (state.totalBytes > 0L) {
                val pct = ((state.downloadedBytes * 100L) / state.totalBytes).coerceIn(0L, 100L)
                "正在下载 v${state.release.versionName}（$pct%）"
            } else {
                "正在下载 v${state.release.versionName}…"
            }
        }
        is AppUpdateState.Verifying -> "正在校验安装包 SHA-256 完整性…"
        is AppUpdateState.ReadyToInstall -> "新版本 v${state.release.versionName} 已校验就绪"
        is AppUpdateState.UpToDate -> "当前已是最新版本"
        is AppUpdateState.Error -> state.message
        AppUpdateState.Idle -> "点击下方按钮在线检查 GitHub Releases 更新"
    }
    val buttonLabel = when (state) {
        is AppUpdateState.Checking -> "检查中…"
        is AppUpdateState.Available -> "查看并更新"
        is AppUpdateState.Downloading -> "查看下载进度"
        is AppUpdateState.Verifying -> "正在校验…"
        is AppUpdateState.ReadyToInstall -> "立即安装"
        else -> "检查新版本"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp),
        color = cardSurface,
        border = BorderStroke(0.5.dp, cardBorder),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.primary.copy(alpha = if (isDark) 0.16f else 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.SystemUpdateAlt,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = "听匣 v${BuildConfig.VERSION_NAME}",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurface,
            )
            Text(
                text = "Build ${BuildConfig.VERSION_CODE} · $statusLine",
                fontSize = 12.5.sp,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onAction,
                enabled = state !is AppUpdateState.Checking && state !is AppUpdateState.Verifying,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                modifier = Modifier.height(40.dp),
            ) {
                Text(
                    text = buttonLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
        }
    }
}

/** Three miniature UI previews comparing System, Light, and Dark side by side inside the card. */
@Composable
private fun ThemeSampleCard(
    mode: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val options = listOf(
        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
        ThemeMode.LIGHT to stringResource(R.string.theme_light),
        ThemeMode.DARK to stringResource(R.string.theme_dark),
    )
    val currentLabel = options.firstOrNull { it.first == mode }?.second.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "主题外观",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
            )
            Text(
                text = currentLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurfaceVariant.copy(alpha = 0.80f),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            options.forEach { (option, label) ->
                val selected = option == mode
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .quietSelectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelect(option) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val ringColor = animateTxColor(
                        if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.8f),
                        "themeModeRing",
                    )
                    val labelColor = animateTxColor(
                        if (selected) scheme.onBackground else scheme.onSurfaceVariant.copy(alpha = 0.82f),
                        "themeModeLabel",
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(if (selected) 1.8.dp else 0.5.dp, ringColor, RoundedCornerShape(13.dp))
                            .padding(3.dp),
                    ) {
                        ThemeMiniScene(
                            mode = option,
                            accent = scheme.primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp),
                        )
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp)
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(scheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = scheme.onPrimary,
                                    modifier = Modifier.size(10.5.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeMiniScene(
    mode: ThemeMode,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val lightBg = Color(0xFFF2F4F8)
    val darkBg = Color(0xFF0C0D10)
    val lightCard = Color(0xFFFFFFFF)
    val darkCard = Color(0xFF1A1D25)
    val lightBar = Color(0xFFE2E6EE)
    val darkBar = Color(0xFF2A2E3A)
    val innerBorder = when (mode) {
        ThemeMode.DARK -> Color.White.copy(alpha = 0.08f)
        else -> Color(0xFFE2E6EE)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(0.5.dp, innerBorder, RoundedCornerShape(10.dp)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            when (mode) {
                ThemeMode.LIGHT -> drawRect(lightBg)
                ThemeMode.DARK -> drawRect(darkBg)
                ThemeMode.SYSTEM -> {
                    drawRect(lightBg, size = Size(w * 0.5f, h))
                    drawRect(darkBg, topLeft = Offset(w * 0.5f, 0f), size = Size(w * 0.5f, h))
                }
            }
            val cr = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            drawRoundRect(
                color = accent.copy(alpha = 0.90f),
                topLeft = Offset(w * 0.1f, h * 0.16f),
                size = Size(w * 0.30f, h * 0.13f),
                cornerRadius = cr,
            )
            val cardColor = if (mode == ThemeMode.DARK) darkCard else lightCard
            drawRoundRect(
                color = cardColor,
                topLeft = Offset(w * 0.1f, h * 0.38f),
                size = Size(w * 0.8f, h * 0.24f),
                cornerRadius = cr,
            )
            val barColor = if (mode == ThemeMode.DARK) darkBar else lightBar
            drawRoundRect(
                color = barColor,
                topLeft = Offset(w * 0.16f, h * 0.74f),
                size = Size(w * 0.68f, h * 0.14f),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            )
        }
    }
}

/** Balanced 3x3 swatch grid for all 9 curated accent presets (zero orphan trailing row). */
@Composable
private fun AccentPresetGrid(
    selected: TxAccentPreset,
    enabled: Boolean,
    onSelect: (TxAccentPreset) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val palette = rememberTxSettingsSplicedPalette()
    val alpha = if (enabled) 1f else 0.36f
    val presets = TxAccentPreset.entries

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        presets.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { preset ->
                    val isSelected = enabled && preset == selected
                    val tileBg = animateTxColor(
                        if (isSelected) {
                            preset.swatch.copy(alpha = if (palette.isDark) 0.18f else 0.09f)
                        } else {
                            palette.raisedSurface
                        },
                        "accentTileBg",
                    )
                    val tileBorder = animateTxColor(
                        if (isSelected) preset.swatch.copy(alpha = 0.55f) else Color.Transparent,
                        "accentTileBorder",
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(tileBg)
                            .border(1.dp, tileBorder, RoundedCornerShape(14.dp))
                            .quietSelectable(
                                selected = isSelected,
                                enabled = enabled,
                                role = Role.RadioButton,
                                onClick = { onSelect(preset) },
                            )
                            .padding(vertical = 11.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(preset.swatch.copy(alpha = alpha))
                                .border(
                                    0.5.dp,
                                    if (palette.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f),
                                    CircleShape,
                                )
                                .semantics { contentDescription = preset.label },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = if (preset.swatch.luminance() > 0.52f) Color.Black else Color.White,
                                )
                            }
                        }
                        Text(
                            text = preset.label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            color = when {
                                isSelected -> scheme.onSurface
                                enabled -> scheme.onSurfaceVariant
                                else -> scheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Flicker-free in-app text size adjuster inside [TxFloatingSheet].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppTextSizeSheet(
    scale: Float,
    onScale: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var percent by remember(scale) {
        mutableIntStateOf(
            ((scale * 100f / TextScaleStep).roundToInt() * TextScaleStep)
                .coerceIn(MinTextScalePercent, MaxTextScalePercent),
        )
    }
    fun commit(valuePercent: Int) {
        onScale(valuePercent / 100f)
    }
    ApplyWhenSettled(percent, ::commit)

    TxFloatingSheet(
        onDismiss = onDismiss,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        val scheme = MaterialTheme.colorScheme
        val raised = txSheetRaisedSurfaceColor()

        TxFloatingSheetHeader(
            title = "应用字体大小",
            supporting = "拖动滑块可实时预览，叠加在系统字体缩放之上",
            action = {
                if (percent != DefaultTextScalePercent) {
                    TxPillAction(
                        label = "恢复默认",
                        icon = Icons.Outlined.RestartAlt,
                        containerColor = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurface,
                        onClick = {
                            percent = DefaultTextScalePercent
                            commit(DefaultTextScalePercent)
                        },
                    )
                }
            },
            onDismiss = dismiss,
        )

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = raised,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "三体 · 第一部",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                Text(
                    text = "第 12 章 · 科学边界 · 剩余 24 分钟",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TxHoldStepPill(
                        enabled = percent > MinTextScalePercent,
                        onStep = { percent = (percent - TextScaleStep).coerceAtLeast(MinTextScalePercent) },
                        description = "缩小字号",
                        containerColor = raised,
                        contentColor = scheme.onSurface,
                        modifier = Modifier.defaultMinSize(minWidth = 54.dp, minHeight = 36.dp),
                    ) {
                        Text(
                            text = "A-",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary,
                    )
                    TxHoldStepPill(
                        enabled = percent < MaxTextScalePercent,
                        onStep = { percent = (percent + TextScaleStep).coerceAtMost(MaxTextScalePercent) },
                        description = "放大字号",
                        containerColor = raised,
                        contentColor = scheme.onSurface,
                        modifier = Modifier.defaultMinSize(minWidth = 54.dp, minHeight = 36.dp),
                    ) {
                        Text(
                            text = "A+",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                TxStudioSlider(
                    value = percent.toFloat(),
                    onValueChange = { raw ->
                        percent = ((raw / TextScaleStep).roundToInt() * TextScaleStep)
                            .coerceIn(MinTextScalePercent, MaxTextScalePercent)
                    },
                    onValueChangeFinished = { commit(percent) },
                    valueRange = MinTextScalePercent.toFloat()..MaxTextScalePercent.toFloat(),
                    steps = (MaxTextScalePercent - MinTextScalePercent) / TextScaleStep - 1,
                    activeColor = scheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    listOf("85%", "100%", "115%", "130%").forEach { tick ->
                        Text(
                            text = tick,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaultSpeedFloatingSheet(
    currentSpeed: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    TxFloatingSheet(
        onDismiss = onDismiss,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        val scheme = MaterialTheme.colorScheme
        TxFloatingSheetHeader(
            title = stringResource(R.string.default_speed),
            supporting = "适用于新打开的有声书；单本书可在播放器中单独调整",
            onDismiss = dismiss,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PlaybackSpeeds.ALL.chunked(4).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { option ->
                        val active = option == currentSpeed
                        val bg = animateTxColor(
                            if (active) scheme.primary else scheme.surfaceContainerHigh,
                            "defSpeedBg",
                        )
                        val fg = animateTxColor(
                            if (active) scheme.onPrimary else scheme.onSurface,
                            "defSpeedFg",
                        )
                        val elev = animateTxDp(if (active) 2.dp else 0.dp, "defSpeedElev")
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .shadow(elev, shape)
                                .clip(shape)
                                .background(bg)
                                .pressable(
                                    onClick = { onSelect(option) },
                                    role = Role.RadioButton,
                                )
                                .semantics { selected = active }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = PlaybackSpeeds.label(option),
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                color = fg,
                                maxLines = 1,
                            )
                        }
                    }
                    repeat((4 - row.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ErrorPolicyFloatingSheet(
    currentPolicy: PlaybackErrorPolicy,
    onSelect: (PlaybackErrorPolicy) -> Unit,
    onDismiss: () -> Unit,
) {
    TxFloatingSheet(
        onDismiss = onDismiss,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        val scheme = MaterialTheme.colorScheme
        val raised = txSheetRaisedSurfaceColor()
        TxFloatingSheetHeader(
            title = stringResource(R.string.playback_error_policy),
            supporting = stringResource(R.string.playback_error_policy_summary),
            onDismiss = dismiss,
        )
        val choices = listOf(
            Triple(
                PlaybackErrorPolicy.STOP,
                stringResource(R.string.playback_error_stop),
                "立即暂停并提示错误，避免漏听重要章节",
            ),
            Triple(
                PlaybackErrorPolicy.SKIP,
                stringResource(R.string.playback_error_skip),
                "跳过当前无法播放的章节并继续下一章",
            ),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            choices.forEachIndexed { index, (policy, label, desc) ->
                val isSelected = currentPolicy == policy
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(txSplicedItemShape(index, choices.size))
                        .background(if (isSelected) scheme.primaryContainer.copy(alpha = 0.55f) else raised)
                        .quietSelectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(policy) },
                        )
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) scheme.primary else scheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekStepFloatingSheet(
    backwardSeconds: Int,
    forwardSeconds: Int,
    onSelectBackward: (Int) -> Unit,
    onSelectForward: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    TxFloatingSheet(
        onDismiss = onDismiss,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        TxFloatingSheetHeader(
            title = "快退与快进步长",
            supporting = "选择播放器与通知栏的步进秒数，点选即刻生效",
            onDismiss = dismiss,
        )
        TxSheetGroup {
            SeekStepOptionRow(
                label = "快退步长",
                selectedSeconds = backwardSeconds,
                prefix = "-",
                onSelect = onSelectBackward,
            )
            TxSheetDivider(startIndent = 14.dp)
            SeekStepOptionRow(
                label = "快进步长",
                selectedSeconds = forwardSeconds,
                prefix = "+",
                onSelect = onSelectForward,
            )
        }
    }
}

@Composable
private fun SeekStepOptionRow(
    label: String,
    selectedSeconds: Int,
    prefix: String,
    onSelect: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val raised = txSheetRaisedSurfaceColor()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
            )
            Text(
                text = "${prefix}${selectedSeconds}s",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SeekOffsets.PRESET_SECONDS.forEach { seconds ->
                val active = seconds == selectedSeconds
                val bg = animateTxColor(
                    if (active) scheme.primary else raised,
                    "seekStepBg",
                )
                val fg = animateTxColor(
                    if (active) scheme.onPrimary else scheme.onSurface,
                    "seekStepFg",
                )
                val shape = RoundedCornerShape(11.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(shape)
                        .background(bg)
                        .border(
                            width = if (active) 0.dp else 0.5.dp,
                            color = if (active) Color.Transparent else scheme.outlineVariant.copy(alpha = 0.65f),
                            shape = shape,
                        )
                        .pressable(
                            onClick = { onSelect(seconds) },
                            role = Role.RadioButton,
                        )
                        .semantics { selected = active }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${seconds}s",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookAudioEnhanceFloatingSheet(
    currentMode: BookAudioEnhanceMode,
    onSelect: (BookAudioEnhanceMode) -> Unit,
    onDismiss: () -> Unit,
) {
    TxFloatingSheet(
        onDismiss = onDismiss,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        TxFloatingSheetHeader(
            title = "听书听感增强",
            supporting = "针对人声对白与夜间场景优化，无需重启即可生效",
            onDismiss = dismiss,
        )
        TxSheetGroup {
            BookAudioEnhanceMode.entries.forEachIndexed { index, mode ->
                if (index > 0) TxSheetDivider(startIndent = 14.dp)
                val desc = when (mode) {
                    BookAudioEnhanceMode.OFF -> "保持原始音频动态，不做额外处理"
                    BookAudioEnhanceMode.VOCAL_CLEAR -> "突出中频对白与人声细节，收听更清晰"
                    BookAudioEnhanceMode.NIGHT_SOFT -> "柔和响度起伏与高频刺激，适合睡前轻听"
                }
                TxOptionRow(
                    title = mode.label,
                    subtitle = desc,
                    selected = currentMode == mode,
                    onClick = { onSelect(mode) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateIntervalFloatingSheet(
    currentHours: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    TxFloatingSheet(
        onDismiss = onDismiss,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        TxFloatingSheetHeader(
            title = "连载追更检查频率",
            supporting = "打开或切回应用时，若距上次检查已满此间隔则自动追更",
            onDismiss = dismiss,
        )
        TxSheetGroup {
            UserPreferencesRepository.UPDATE_CHECK_INTERVAL_OPTIONS.forEachIndexed { index, hours ->
                if (index > 0) TxSheetDivider(startIndent = 14.dp)
                val desc = when (hours) {
                    1 -> "高频追更，适合日更密集的热门连载"
                    3 -> "较及时地同步当日新章节"
                    6 -> "默认推荐，兼顾及时性与流量电耗"
                    12 -> "早晚各检查一次"
                    else -> "每天最多自动检查一次"
                }
                TxOptionRow(
                    title = "每 $hours 小时",
                    subtitle = desc,
                    selected = currentHours == hours,
                    onClick = { onSelect(hours) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicQualityFloatingSheet(
    title: String,
    subtitle: String,
    currentQualityKey: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = remember { MusicQuality.entries.sortedByDescending { it.rank } }
    TxFloatingSheet(
        onDismiss = onDismiss,
        scrollable = true,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        TxFloatingSheetHeader(
            title = title,
            supporting = subtitle,
            onDismiss = dismiss,
        )
        TxSheetGroup {
            options.forEachIndexed { index, quality ->
                if (index > 0) TxSheetDivider(startIndent = 14.dp)
                TxOptionRow(
                    title = quality.label,
                    subtitle = when (quality) {
                        MusicQuality.MASTER -> "最高优先 · 不可用时按曲目能力自动降级"
                        MusicQuality.HIRES -> "高解析度无损音源"
                        MusicQuality.LOSSLESS -> "CD 级无损音质（FLAC）"
                        MusicQuality.HIGH -> "320kbps 高品质，兼顾音质与流量"
                        MusicQuality.STANDARD -> "128kbps 标准音质，更省流量"
                        MusicQuality.LOW -> "64kbps 省流音质"
                        MusicQuality.ATMOS -> "空间音频声场"
                        MusicQuality.DOLBY -> "杜比全景声"
                    },
                    selected = currentQualityKey == quality.key,
                    onClick = { onSelect(quality.key) },
                )
            }
        }
    }
}

private fun formatSettingsTimestamp(timeMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timeMs))
