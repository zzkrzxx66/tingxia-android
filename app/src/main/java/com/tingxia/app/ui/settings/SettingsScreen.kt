package com.tingxia.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.Check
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
import com.tingxia.app.music.model.MusicQuality
import com.tingxia.app.player.BookAudioEnhanceMode
import com.tingxia.app.player.PlaybackSpeeds
import com.tingxia.app.player.SeekOffsets
import com.tingxia.app.update.AppUpdateState
import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.designsystem.ApplyWhenSettled
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxDetailTopBar
import com.tingxia.app.ui.designsystem.TxFloatingSheet
import com.tingxia.app.ui.designsystem.TxFloatingSheetHeader
import com.tingxia.app.ui.designsystem.TxHoldStepPill
import com.tingxia.app.ui.designsystem.TxLayout
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxPillAction
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSheetDivider
import com.tingxia.app.ui.designsystem.TxSheetGroup
import com.tingxia.app.ui.designsystem.TxSheetHeader
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.TxSettingsTone
import com.tingxia.app.ui.designsystem.TxSplicedSettingsGroup
import com.tingxia.app.ui.designsystem.TxSplicedSettingsRow
import com.tingxia.app.ui.designsystem.TxStudioSlider
import com.tingxia.app.ui.designsystem.TxSwitch
import com.tingxia.app.ui.designsystem.animateTxColor
import com.tingxia.app.ui.designsystem.animateTxDp
import com.tingxia.app.ui.designsystem.pressable
import com.tingxia.app.ui.designsystem.quietSelectable
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import com.tingxia.app.ui.designsystem.softScrollEdges
import com.tingxia.app.ui.designsystem.txSheetRaisedSurfaceColor
import com.tingxia.app.ui.designsystem.txSplicedItemShape
import com.tingxia.app.ui.theme.TxAccentPreset
import com.tingxia.app.ui.theme.dynamicColorSupported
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

/**
 * Pure Studio Light ("听匣 · 纯境") Zero-Box Open Architectural Settings Screen ("设置"):
 * pure canvas separated by 0.5dp hairlines and 8dp pale-mist section bands — zero grey card containers.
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
    val message by viewModel.message.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val includeCovers by viewModel.includeBackupCovers.collectAsStateWithLifecycle()
    val backupPreview by viewModel.backupPreview.collectAsStateWithLifecycle()
    val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
    val backupResult by viewModel.backupResult.collectAsStateWithLifecycle()
    val retrySettings by viewModel.retrySettings.collectAsStateWithLifecycle()
    val lastBackupAt by viewModel.lastBackupAt.collectAsStateWithLifecycle()
    val updateCheck by viewModel.updateCheckEnabled.collectAsStateWithLifecycle()
    val appUpdateAutoCheck by viewModel.appUpdateAutoCheck.collectAsStateWithLifecycle()
    val appUpdateMirrorPrefix by viewModel.appUpdateMirrorPrefix.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val snackbar = remember { SnackbarHostState() }
    var textSizeSheet by remember { mutableStateOf(false) }
    var speedSheet by remember { mutableStateOf(false) }
    var seekStepSheet by remember { mutableStateOf(false) }
    var enhanceModeSheet by remember { mutableStateOf(false) }
    var qualitySheetTarget by remember { mutableStateOf<QualitySheetTarget?>(null) }
    var errorPolicySheet by remember { mutableStateOf(false) }
    var batteryDialog by remember { mutableStateOf(false) }
    var mirrorDialog by remember { mutableStateOf(false) }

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
    val pageBg = scheme.background
    val scrollState = rememberScrollState()
    val dock = LocalDockHeight.current
    val bottomClearance = rememberBottomBarClearance(24.dp)
    val selectedPreset = TxAccentPreset.fromKey(accentPresetKey)
    val accentEnabled = !dynamicColor

    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TxDetailTopBar(
                title = stringResource(R.string.settings),
                onBack = onBack,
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
            Column(
                modifier = Modifier
                    .widthIn(max = TxLayout.ContentWidth)
                    .fillMaxSize()
                    .softScrollEdges(scrollState)
                    .verticalScroll(scrollState)
                    .then(if (dock == 0.dp) Modifier.navigationBarsPadding() else Modifier)
                    .padding(bottom = bottomClearance),
            ) {
                // 1. Appearance & Typography
                TxSplicedSettingsGroup(title = "外观与排布") {
                    item { _ ->
                        ThemeSampleCard(
                            mode = themeMode,
                            onSelect = viewModel::setThemeMode,
                        )
                    }
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "OLED 纯黑深色",
                            icon = Icons.Outlined.DarkMode,
                            tone = TxSettingsTone.Neutral,
                            supporting = "深色模式下页面变为纯黑，更省电且对比度更高",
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
                    item { _ ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(scheme.surface)
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "点缀氛围",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = scheme.onSurface,
                                )
                                Text(
                                    text = if (accentEnabled) selectedPreset.label else "由壁纸取色控制",
                                    fontSize = 12.5.sp,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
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
                    item { shape ->
                        val percent = (appTextScale * 100f).roundToInt()
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "应用字体大小",
                            icon = Icons.Outlined.TextFields,
                            tone = TxSettingsTone.Amber,
                            supporting = "独立缩放应用界面文字，不影响系统设置",
                            endValue = "$percent%",
                            showChevron = true,
                            onClick = { textSizeSheet = true },
                        )
                    }
                }

                TxSectionBand()

                // 2. Audiobook Playback & Listening Experience
                TxSplicedSettingsGroup(title = "听书播控与听感") {
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = stringResource(R.string.default_speed),
                            icon = AppIcons.SpeedGauge,
                            tone = TxSettingsTone.Listen,
                            endValue = PlaybackSpeeds.label(speed),
                            showChevron = true,
                            onClick = { speedSheet = true },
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

                TxSectionBand()

                // 3. Sleep Timer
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

                TxSectionBand()

                // 4. Music Playback Quality
                TxSplicedSettingsGroup(title = "音乐播放音质") {
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "Wi-Fi 默认音质",
                            icon = Icons.Outlined.Wifi,
                            tone = TxSettingsTone.Music,
                            supporting = "Wi-Fi 下优先尝试的音质，不可用时自动降级",
                            endValue = MusicQuality.fromKey(wifiMusicQuality)?.label ?: wifiMusicQuality,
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
                            supporting = "使用流量播放时的音质上限，兼顾听感与流量",
                            endValue = MusicQuality.fromKey(cellularMusicQuality)?.label ?: cellularMusicQuality,
                            showChevron = true,
                            onClick = { qualitySheetTarget = QualitySheetTarget.CELLULAR },
                        )
                    }
                }

                TxSectionBand()

                // 5. Updates & Notifications
                TxSplicedSettingsGroup(title = "更新与通知") {
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "自动检查应用更新",
                            icon = Icons.Outlined.SystemUpdateAlt,
                            tone = TxSettingsTone.Listen,
                            supporting = "启动时每 24 小时从 GitHub Releases 静默检查一次新版本",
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
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = stringResource(R.string.settings_update_check),
                            icon = Icons.Outlined.SystemUpdateAlt,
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
                            title = "通知设置",
                            icon = Icons.Outlined.Notifications,
                            tone = TxSettingsTone.Music,
                            supporting = "管理播放控制栏与下载通知",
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
                }

                TxSectionBand()

                // 3. Data Backup & Restore
                TxSplicedSettingsGroup(title = stringResource(R.string.backup_restore)) {
                    backupBusy?.let { label ->
                        item { _ ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(scheme.surface)
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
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
                            supporting = if (lastBackupAt > 0) {
                                "上次导出：${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastBackupAt))}"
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

                TxSectionBand()

                // 4. About
                TxSplicedSettingsGroup(title = stringResource(R.string.about)) {
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "后台播放防中断说明",
                            icon = Icons.Outlined.BatteryChargingFull,
                            tone = TxSettingsTone.Music,
                            supporting = "锁屏后中断时的系统电池与自启动建议",
                            showChevron = true,
                            onClick = { batteryDialog = true },
                        )
                    }
                    item { shape ->
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "开源许可",
                            icon = Icons.Outlined.Description,
                            tone = TxSettingsTone.Neutral,
                            supporting = "项目署名与第三方许可全文",
                            showChevron = true,
                            onClick = onOpenLicenses,
                        )
                    }
                    item { shape ->
                        val updateBadge = when (val st = appUpdateState) {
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
                            is AppUpdateState.UpToDate -> "${BuildConfig.VERSION_NAME} · 已最新"
                            else -> "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                        }
                        TxSplicedSettingsRow(
                            shape = shape,
                            title = "检查应用更新",
                            icon = Icons.Outlined.Info,
                            tone = TxSettingsTone.Neutral,
                            supporting = "当前版本 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · 点击在线检查与更新",
                            endValue = updateBadge,
                            showChevron = true,
                            onClick = viewModel::checkOrOpenAppUpdate,
                        )
                    }
                }
            }
        }
    }

    if (mirrorDialog) {
        var draft by remember(appUpdateMirrorPrefix) { mutableStateOf(appUpdateMirrorPrefix) }
        TxAlertDialog(
            onDismissRequest = { mirrorDialog = false },
            title = { Text("更新下载加速镜像") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "可选填支持 GitHub Releases 的 https:// 镜像前缀（例如 https://gh-proxy.com/），留空则使用官方直连。安装包均通过官方 SHA-256 校验。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        placeholder = { Text("留空使用 GitHub 官方直连") },
                        modifier = Modifier.fillMaxWidth(),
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
        SeekStepModalSheet(
            backwardSeconds = seekBackwardSeconds,
            forwardSeconds = seekForwardSeconds,
            onSelectBackward = viewModel::setSeekBackwardSeconds,
            onSelectForward = viewModel::setSeekForwardSeconds,
            onDismiss = { seekStepSheet = false },
        )
    }

    if (enhanceModeSheet) {
        BookAudioEnhanceModalSheet(
            currentMode = bookAudioEnhanceMode,
            onSelect = {
                viewModel.setBookAudioEnhanceMode(it)
                enhanceModeSheet = false
            },
            onDismiss = { enhanceModeSheet = false },
        )
    }

    qualitySheetTarget?.let { target ->
        val isWifi = target == QualitySheetTarget.WIFI
        MusicQualityModalSheet(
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

/** Three miniature UI previews comparing System, Light, and Dark side by side on open canvas. */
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surface)
            .selectableGroup()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                    if (selected) scheme.primary else scheme.outlineVariant,
                    "themeModeRing",
                )
                val labelColor = animateTxColor(
                    if (selected) scheme.onBackground else scheme.onSurfaceVariant,
                    "themeModeLabel",
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(if (selected) 1.8.dp else 0.5.dp, ringColor, RoundedCornerShape(12.dp))
                        .padding(3.dp),
                ) {
                    ThemeMiniScene(
                        mode = option,
                        accent = scheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp),
                    )
                }
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
    val lightBg = Color(0xFFFFFFFF)
    val darkBg = Color(0xFF0C0D10)
    val lightBand = Color(0xFFF4F5F7)
    val darkBand = Color(0xFF16181D)
    val lightBar = Color(0xFFEAECEF)
    val darkBar = Color(0xFF23262E)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp)),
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
                topLeft = Offset(w * 0.1f, h * 0.18f),
                size = Size(w * 0.32f, h * 0.14f),
                cornerRadius = cr,
            )
            val bandColor = if (mode == ThemeMode.DARK) darkBand else lightBand
            drawRoundRect(
                color = bandColor,
                topLeft = Offset(w * 0.1f, h * 0.42f),
                size = Size(w * 0.8f, h * 0.18f),
                cornerRadius = cr,
            )
            val barColor = if (mode == ThemeMode.DARK) darkBar else lightBar
            drawRoundRect(
                color = barColor,
                topLeft = Offset(w * 0.1f, h * 0.68f),
                size = Size(w * 0.54f, h * 0.14f),
                cornerRadius = cr,
            )
        }
    }
}

@Composable
private fun AccentPresetGrid(
    selected: TxAccentPreset,
    enabled: Boolean,
    onSelect: (TxAccentPreset) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.36f
    val presets = TxAccentPreset.entries

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        presets.chunked(4).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { preset ->
                    val isSelected = enabled && preset == selected
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .quietSelectable(
                                selected = isSelected,
                                enabled = enabled,
                                role = Role.RadioButton,
                                onClick = { onSelect(preset) },
                            )
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val ring = if (isSelected) {
                            Modifier
                                .border(1.8.dp, scheme.onBackground, CircleShape)
                                .padding(3.dp)
                        } else {
                            Modifier.padding(3.dp)
                        }
                        Box(modifier = ring.size(32.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(preset.swatch.copy(alpha = alpha))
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
                        }
                        Text(
                            text = preset.label,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            color = when {
                                isSelected -> scheme.onBackground
                                enabled -> scheme.onSurfaceVariant
                                else -> scheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Flicker-free in-app text size adjuster inside [TxFloatingSheet] (which wraps its window in
 * [com.tingxia.app.ui.theme.TxSheetWindow] + [com.tingxia.app.ui.theme.TxSheetTextScale]).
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

        // Live preview card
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

        // Tactile scale tuner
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
private fun SeekStepModalSheet(
    backwardSeconds: Int,
    forwardSeconds: Int,
    onSelectBackward: (Int) -> Unit,
    onSelectForward: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    TxModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TxSheetHeader(
                title = "快退与快进步长",
                subtitle = "选择播放器与通知栏的步进秒数，点选即刻生效",
                onClose = onDismiss,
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
private fun BookAudioEnhanceModalSheet(
    currentMode: BookAudioEnhanceMode,
    onSelect: (BookAudioEnhanceMode) -> Unit,
    onDismiss: () -> Unit,
) {
    TxModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TxSheetHeader(
                title = "听书听感增强",
                subtitle = "针对人声对白与夜间场景优化，无需重启即可生效",
                onClose = onDismiss,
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicQualityModalSheet(
    title: String,
    subtitle: String,
    currentQualityKey: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = remember { MusicQuality.entries.sortedByDescending { it.rank } }
    TxModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TxSheetHeader(
                title = title,
                subtitle = subtitle,
                onClose = onDismiss,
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
}
