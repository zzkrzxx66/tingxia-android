package com.tingxia.app.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.BuildConfig
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxPillAction
import com.tingxia.app.ui.designsystem.TxSheetHeader
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateHostSheet(
    repository: AppUpdateRepository,
) {
    val visible by repository.sheetVisible.collectAsStateWithLifecycle()
    val state by repository.state.collectAsStateWithLifecycle()
    if (!visible) return

    val context = LocalContext.current
    var installError by remember { mutableStateOf<String?>(null) }
    var pendingInstallPath by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    fun installVerified(path: String) {
        scope.launch {
            val file = repository.verifiedInstallFile(path)
            if (file == null) {
                installError = "安装包已失效，请重新下载"
                return@launch
            }
            AppUpdateInstaller.launchApkInstall(context, file).onFailure {
                repository.openSheet()
                installError = it.message ?: "无法调起系统安装器"
            }
        }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val path = pendingInstallPath
        pendingInstallPath = null
        if (path != null && AppUpdateInstaller.canRequestPackageInstalls(context)) {
            installVerified(path)
        } else if (path != null) {
            installError = "未授予“安装未知应用”权限，请开启后再点击安装"
        }
    }

    fun triggerInstall(apkPath: String) {
        installError = null
        if (!AppUpdateInstaller.canRequestPackageInstalls(context)) {
            pendingInstallPath = apkPath
            runCatching {
                unknownSourcesLauncher.launch(AppUpdateInstaller.createUnknownSourcesIntent(context))
            }.onFailure {
                pendingInstallPath = null
                installError = "无法打开系统授权页，请前往系统设置手动开启“安装未知应用”权限"
            }
            return
        }
        installVerified(apkPath)
    }

    val release = when (val s = state) {
        is AppUpdateState.Available -> s.release
        is AppUpdateState.Downloading -> s.release
        is AppUpdateState.Verifying -> s.release
        is AppUpdateState.ReadyToInstall -> s.release
        is AppUpdateState.Error -> s.release
        else -> null
    }

    TxModalSheet(onDismissRequest = repository::dismissSheet) {
        val scheme = MaterialTheme.colorScheme
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val headerTitle = when (state) {
                is AppUpdateState.Checking -> "正在检查更新"
                is AppUpdateState.UpToDate -> "当前已是最新版本"
                is AppUpdateState.ReadyToInstall -> "安装包已就绪"
                is AppUpdateState.Error -> "检查或下载失败"
                else -> if (release != null) "发现新版本 v${release.versionName}" else "应用更新"
            }
            val headerSubtitle = when {
                release != null -> buildString {
                    append("当前 v${BuildConfig.VERSION_NAME} → v${release.versionName}")
                    if (release.apkSizeBytes > 0L) {
                        append(" · ${formatByteSize(release.apkSizeBytes)}")
                    }
                }
                else -> "当前版本 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            }

            TxSheetHeader(
                title = headerTitle,
                subtitle = headerSubtitle,
                onClose = repository::dismissSheet,
            )

            if (BuildConfig.DEBUG && release != null) {
                Text(
                    text = "提示：当前运行的是 Debug 测试包（com.tingxia.app.debug），在线下载的为正式签名包（com.tingxia.app），安装后将与测试包并存。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }

            if (release != null && release.notes.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.surfaceContainerLow)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "更新说明",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurfaceVariant,
                    )
                    Text(
                        text = release.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface,
                    )
                }
            }

            installError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.errorContainer.copy(alpha = 0.5f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }

            when (val current = state) {
                AppUpdateState.Idle -> Unit
                is AppUpdateState.Checking -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "正在从 GitHub Releases 获取最新版本信息…",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                is AppUpdateState.UpToDate -> {
                    Text(
                        text = "听匣 v${current.currentVersion} 已是最新正式版本。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = {
                                AppUpdateInstaller.openReleasePageInBrowser(
                                    context,
                                    AppUpdateRepository.RELEASES_PAGE_URL,
                                )
                            },
                        ) {
                            Text("查看发布页")
                        }
                        Spacer(Modifier.width(8.dp))
                        TxPillAction(
                            label = "知道了",
                            onClick = repository::dismissSheet,
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                }
                is AppUpdateState.Available -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TxPillAction(
                            label = "立即更新",
                            icon = Icons.Outlined.Download,
                            onClick = {
                                installError = null
                                repository.startDownload(current.release)
                            },
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
                            modifier = Modifier.weight(1f),
                        )
                        TxPillAction(
                            label = "浏览器",
                            icon = Icons.Outlined.OpenInBrowser,
                            onClick = {
                                AppUpdateInstaller.openReleasePageInBrowser(context, current.release.htmlUrl)
                            },
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurface,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = { repository.ignoreVersion(current.release.versionName) }) {
                            Text("忽略此版本", color = scheme.onSurfaceVariant)
                        }
                        TextButton(onClick = repository::dismissSheet) {
                            Text("稍后再说")
                        }
                    }
                }
                is AppUpdateState.Downloading -> {
                    val progress = if (current.totalBytes > 0L) {
                        (current.downloadedBytes.toFloat() / current.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val sizeText = if (current.totalBytes > 0L) {
                            val pct = ((current.downloadedBytes * 100L) / current.totalBytes).coerceIn(0L, 100L)
                            "${formatByteSize(current.downloadedBytes)} / ${formatByteSize(current.totalBytes)} · $pct%"
                        } else {
                            formatByteSize(current.downloadedBytes)
                        }
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurface,
                        )
                        if (current.speedBytesPerSec > 0L) {
                            Text(
                                text = "${formatByteSize(current.speedBytesPerSec)}/s",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "收起弹窗后仍会在后台继续下载",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                        TextButton(onClick = repository::cancelDownload) {
                            Text("取消下载", color = scheme.error)
                        }
                    }
                }
                is AppUpdateState.Verifying -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "正在校验安装包 SHA-256 完整性…",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                is AppUpdateState.ReadyToInstall -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "已通过 SHA-256 完整性校验，可直接覆盖安装",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.primary,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    val needsPermission = !AppUpdateInstaller.canRequestPackageInstalls(context)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TxPillAction(
                            label = if (needsPermission) "授权并安装" else "立即安装",
                            icon = Icons.Outlined.InstallMobile,
                            onClick = { triggerInstall(current.apkPath) },
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
                            modifier = Modifier.weight(1f),
                        )
                        TxPillAction(
                            label = "稍后",
                            onClick = repository::dismissSheet,
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurface,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                        )
                    }
                }
                is AppUpdateState.Error -> {
                    Text(
                        text = current.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(scheme.errorContainer.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TxPillAction(
                            label = "重试",
                            icon = Icons.Outlined.Refresh,
                            onClick = {
                                val rel = current.release
                                if (rel?.sha256SumsUrl != null) {
                                    repository.startDownload(rel)
                                } else {
                                    repository.checkForUpdate(manual = true)
                                }
                            },
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f),
                        )
                        TxPillAction(
                            label = "浏览器下载",
                            icon = Icons.Outlined.OpenInBrowser,
                            onClick = {
                                AppUpdateInstaller.openReleasePageInBrowser(
                                    context,
                                    current.release?.htmlUrl ?: AppUpdateRepository.RELEASES_PAGE_URL,
                                )
                            },
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurface,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
