package com.tingxia.app.ui.settings


import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.BuildConfig
import com.tingxia.app.R
import com.tingxia.app.data.repo.PlaybackErrorPolicy
import com.tingxia.app.data.repo.ThemeMode
import com.tingxia.app.player.PlaybackSpeeds
import com.tingxia.app.ui.theme.dynamicColorSupported

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenDownloads: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
    val speed by viewModel.defaultSpeed.collectAsStateWithLifecycle()
    val errorPolicy by viewModel.playbackErrorPolicy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val includeCovers by viewModel.includeBackupCovers.collectAsStateWithLifecycle()
    val backupPreview by viewModel.backupPreview.collectAsStateWithLifecycle()
    val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
    val backupResult by viewModel.backupResult.collectAsStateWithLifecycle()
    val retrySettings by viewModel.retrySettings.collectAsStateWithLifecycle()
    val lastBackupAt by viewModel.lastBackupAt.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val updateCheck by viewModel.updateCheckEnabled.collectAsStateWithLifecycle()
    var confirmLogout by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current

    backupPreview?.let { document ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = viewModel::dismissBackupPreview,
            title = { Text(stringResource(R.string.import_backup)) },
            text = {
                Text(
                    stringResource(
                        R.string.restore_backup_body,
                        document.books.size,
                        document.books.sumOf { it.bookmarks.size },
                    ) + "\n音乐：${document.music.tracks.size} 首歌曲、${document.music.playlists.size} 个歌单（含喜欢）。" +
                        "\n备份日期：${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(document.exportedAt))}" +
                        "\n已有歌曲的自定义标题、歌词和封面选择将以备份为准。",
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = viewModel::confirmRestore) {
                    Text(stringResource(R.string.restore_backup_confirm))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = viewModel::dismissBackupPreview) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    backupResult?.let { result ->
        AlertDialog(onDismissRequest = viewModel::dismissBackupResult,
            title = { Text(if (result.failure) "操作失败" else if (result.partial) "部分完成" else "操作完成") },
            text = { Text(result.text, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = viewModel::dismissBackupResult) { Text("知道了") } },
            dismissButton = { if (retrySettings != null) androidx.compose.material3.TextButton(onClick = viewModel::retryRestoreSettings) { Text("仅重试设置") } })
    }
    if (confirmLogout) {
        AlertDialog(onDismissRequest = { confirmLogout = false },
            title = { Text("退出 B 站账号？") },
            text = { Text("本地音乐和歌单会保留。后续请求将以未登录状态访问，可能需要重新播放当前曲目。") },
            confirmButton = { TextButton(onClick = { confirmLogout = false; viewModel.logout() }) { Text("退出登录") } },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(stringResource(R.string.cancel)) } })
    }
    val snackbar = remember { SnackbarHostState() }
    var speedExpanded by remember { mutableStateOf(false) }
    var themeDialog by remember { mutableStateOf(false) }
    var errorPolicyExpanded by remember { mutableStateOf(false) }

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

    val themes = listOf(
        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
        ThemeMode.LIGHT to stringResource(R.string.theme_light),
        ThemeMode.DARK to stringResource(R.string.theme_dark),
    )
    if (themeDialog) {
        AlertDialog(
            onDismissRequest = { themeDialog = false },
            title = { Text("主题") },
            text = {
                Column {
                    themes.forEach { (mode, label) ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .selectable(selected = themeMode == mode, role = Role.RadioButton,
                                onClick = { viewModel.setThemeMode(mode); themeDialog = false }),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = themeMode == mode, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { themeDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SettingsGroup(title = stringResource(R.string.appearance)) {
                Column {
                    SettingsValueRow(title = "主题", value = themes.first { it.first == themeMode }.second,
                        onClick = { themeDialog = true })
                    if (dynamicColorSupported) {
                        SettingsInsetDivider()
                        Row(Modifier.fillMaxWidth()
                            .toggleable(value = dynamicColor, role = Role.Switch,
                                onValueChange = viewModel::setDynamicColor)
                            .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.dynamic_color), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.dynamic_color_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(16.dp))
                            Switch(checked = dynamicColor, onCheckedChange = null)
                        }
                    }
                }
            }
            SettingsGroup(title = "听书") {
                Column {
                    Box {
                        SettingsValueRow(title = stringResource(R.string.default_speed),
                            value = PlaybackSpeeds.label(speed), onClick = { speedExpanded = true })
                        DropdownMenu(expanded = speedExpanded, onDismissRequest = { speedExpanded = false }) {
                            PlaybackSpeeds.ALL.forEach { option ->
                                DropdownMenuItem(text = { Text(PlaybackSpeeds.label(option)) },
                                    onClick = { viewModel.setDefaultSpeed(option); speedExpanded = false })
                            }
                        }
                    }
                    SettingsInsetDivider()
                    Box {
                        SettingsValueRow(title = stringResource(R.string.playback_error_policy),
                            value = stringResource(if (errorPolicy == PlaybackErrorPolicy.STOP)
                                R.string.playback_error_stop else R.string.playback_error_skip),
                            subtitle = stringResource(R.string.playback_error_policy_summary),
                            onClick = { errorPolicyExpanded = true })
                        DropdownMenu(expanded = errorPolicyExpanded, onDismissRequest = { errorPolicyExpanded = false }) {
                            listOf(PlaybackErrorPolicy.STOP to R.string.playback_error_stop,
                                PlaybackErrorPolicy.SKIP to R.string.playback_error_skip).forEach { (policy, label) ->
                                DropdownMenuItem(text = { Text(stringResource(label)) },
                                    onClick = { viewModel.setPlaybackErrorPolicy(policy); errorPolicyExpanded = false })
                            }
                        }
                    }
                    SettingsInsetDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = updateCheck, role = Role.Switch, onValueChange = viewModel::setUpdateCheckEnabled)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.settings_update_check),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                stringResource(R.string.settings_update_check_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = updateCheck,
                            onCheckedChange = null,
                        )
                    }
                }
            }

            SettingsGroup(title = "下载与存储") {
                SettingsActionRow(title = "管理下载与存储",
                    subtitle = "查看下载、清理临时缓存或删除离线内容", onClick = onOpenDownloads)
            }

            // Backup
            SettingsGroup(title = stringResource(R.string.backup_restore)) {
                Column {
                    backupBusy?.let { label ->
                        androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(label, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        if (lastBackupAt > 0) "上次成功导出：${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(lastBackupAt))}" else "尚未导出备份",
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = includeCovers,
                                enabled = backupBusy == null,
                                role = Role.Checkbox,
                                onValueChange = { viewModel.includeBackupCovers.value = it },
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = includeCovers,
                            onCheckedChange = null,
                            enabled = backupBusy == null,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "包含私有书籍封面缩略图（不含音频）",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    SettingsInsetDivider()
                    SettingsActionRow(
                        title = stringResource(R.string.export_backup),
                        subtitle = stringResource(R.string.backup_restore_summary),
                        enabled = backupBusy == null,
                        onClick = { exportBackup.launch("tingxia-backup-${java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(java.util.Date())}.json") },
                    )
                    SettingsInsetDivider()
                    SettingsActionRow(
                        title = stringResource(R.string.import_backup),
                        subtitle = null,
                        enabled = backupBusy == null,
                        onClick = { importBackup.launch(arrayOf("application/json", "text/json", "text/plain")) },
                    )
                }
            }

            SettingsGroup(title = "系统通知") {
                SettingsActionRow(title = "通知设置", subtitle = "管理播放和下载通知", onClick = {
                    val primary = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                    val fallback = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(android.net.Uri.fromParts("package", context.packageName, null))
                    runCatching { context.startActivity(primary) }
                        .onFailure { runCatching { context.startActivity(fallback) } }
                })
            }
            account?.let { current ->
                SettingsGroup(title = "B 站账号") {
                    SettingsActionRow(title = "退出登录",
                        subtitle = "当前账号：${current.name}", onClick = { confirmLogout = true })
                }
            }

            if (BuildConfig.DEBUG && BuildConfig.ENABLE_DEVELOPER_TOOLS) {
                SettingsGroup(title = "开发验证") {
                    SettingsActionRow(
                        title = "音乐接入验证",
                        subtitle = "B 站试听与账号读取",
                        onClick = {
                            context.startActivity(android.content.Intent().setClassName(
                                context,
                                "com.tingxia.app.music.probe.MusicProbeActivity",
                            ))
                        },
                    )
                }
            }

            // About
            SettingsGroup(title = stringResource(R.string.about)) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(stringResource(R.string.app_description), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.version_format, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.about_battery_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SettingsInsetDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 8.dp),
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
                Spacer(Modifier.height(2.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}


@Composable
private fun SettingsValueRow(title: String, value: String, onClick: () -> Unit, subtitle: String? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 112.dp),
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
