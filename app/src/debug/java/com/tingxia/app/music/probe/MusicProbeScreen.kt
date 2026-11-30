package com.tingxia.app.music.probe

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.tingxia.app.music.account.BiliAccountStore
import com.tingxia.app.music.model.MusicFolder
import com.tingxia.app.music.model.MusicItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicProbeScreen(
    accounts: BiliAccountStore,
    input: String, busy: Boolean, status: String, item: MusicItem?, qr: Bitmap?,
    folders: List<MusicFolder>, accountResult: String,
    playing: Boolean, hasPlayer: Boolean, report: String,
    onBack: () -> Unit, onInput: (String) -> Unit, onResolve: () -> Unit,
    onCancel: () -> Unit, onToggle: () -> Unit, onSeek: () -> Unit, onRefresh: () -> Unit,
    onQr: () -> Unit, onLogout: () -> Unit, onFolders: () -> Unit,
    onFolder: (MusicFolder) -> Unit, onFollowings: () -> Unit, onRecommendations: () -> Unit,
    onCopyReport: () -> Unit,
) {
    val account by accounts.account.collectAsStateWithLifecycle()
    Scaffold(topBar = {
        TopAppBar(title = { Text("音乐接入验证") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("服务播放 v3 · 熄屏或离开本页后继续播放，可在通知栏暂停。点击停止可结束音乐。", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(value = input, onValueChange = onInput, modifier = Modifier.fillMaxWidth(),
                enabled = !busy, label = { Text("B 站视频链接或 BV 号") }, minLines = 2, maxLines = 4)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onResolve, enabled = input.isNotBlank() && !busy) { Text("解析并试听") }
                OutlinedButton(onClick = onCancel, enabled = busy || hasPlayer) { Text("停止") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(status, color = MaterialTheme.colorScheme.primary)
            item?.let { media ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AsyncImage(model = media.cover, contentDescription = "视频封面", modifier = Modifier.size(120.dp))
                        Text(media.title, style = MaterialTheme.typography.titleMedium)
                        Text(media.artist)
                        Text("${media.platform.label} · P${media.partIndex} · ${media.durationMs / 1000} 秒")
                        Text(media.stableId, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onToggle, enabled = hasPlayer) { Text(if (playing) "暂停" else "播放") }
                            OutlinedButton(onClick = onSeek, enabled = hasPlayer) { Text("前进 30 秒") }
                        }
                        OutlinedButton(onClick = onRefresh, enabled = !busy) { Text("重新解析并续播") }
                    }
                }
            }
            Text("B 站账号", style = MaterialTheme.typography.titleLarge)
            Text(account?.let { "已登录：${it.name}" } ?: "未登录")
            Text("使用 B 站 App 扫描二维码并确认。二维码需在另一块屏幕上扫描；离开本页会取消等待。", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onQr, enabled = !busy) { Text("获取登录二维码") }
                if (account != null) TextButton(onClick = onLogout, enabled = !busy) { Text("退出登录") }
            }
            qr?.let { Image(it.asImageBitmap(), contentDescription = "B 站登录二维码", modifier = Modifier.size(260.dp)) }
            if (account != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onFolders, enabled = !busy) { Text("读取收藏夹") }
                    OutlinedButton(onClick = onFollowings, enabled = !busy) { Text("读取关注") }
                }
                OutlinedButton(onClick = onRecommendations, enabled = !busy) { Text("读取登录态推荐") }
                Text("此页仅检查账号数据读取；收藏增删与关注操作留待专用测试目标确认后验证。", style = MaterialTheme.typography.bodySmall)
                folders.forEach { folder ->
                    OutlinedButton(onClick = { onFolder(folder) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("${folder.name} · ${folder.count} 项 · 检查完整清单")
                    }
                }
                if (accountResult.isNotBlank()) Text(accountResult)
            }
            Text("验证记录", style = MaterialTheme.typography.titleLarge)
            Text("记录只含能力状态、数量和视频编号，不包含 Cookie、二维码或临时音源地址。", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onCopyReport) { Text("复制验证记录") }
            Text(report, style = MaterialTheme.typography.bodySmall)
        }
    }
}
