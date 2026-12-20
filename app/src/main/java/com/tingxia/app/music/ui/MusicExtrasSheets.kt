package com.tingxia.app.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.model.musicSourceLabel
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxTextField
import androidx.compose.material.icons.outlined.AccountCircle
import com.tingxia.app.ui.components.AppIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicExtrasSheet(panel: String, vm: MusicExtrasViewModel, songTitle: String, onDismiss: () -> Unit) {
    val comments by vm.comments.collectAsStateWithLifecycle()
    val results by vm.lyricResults.collectAsStateWithLifecycle()
    val loading by vm.lyricLoading.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var query by rememberSaveable(songTitle) { mutableStateOf(songTitle) }
    var platform by rememberSaveable { mutableStateOf(vm.lyricSources.firstOrNull().orEmpty()) }
    LaunchedEffect(panel, songTitle) { if (panel == "comments") vm.loadComments() }
    TxModalSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(if (panel == "comments") "歌曲评论" else "选择歌词来源", style = MaterialTheme.typography.titleLarge) }
            if (panel == "comments") {
                items(comments.items) { comment ->
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.AccountCircle, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(comment.nickName, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.labelLarge)
                            comment.like?.let { Text("♡ $it", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                        }
                        Text(comment.comment, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
                        comment.replies.take(3).forEach { reply -> Text("${reply.nickName}：${reply.comment}", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        HorizontalDivider(Modifier.padding(top = 14.dp))
                    }
                }
                item {
                    if (comments.loading) CircularProgressIndicator(Modifier.size(28.dp))
                    else if (comments.error != null) { Text(comments.error!!, color = MaterialTheme.colorScheme.error); TextButton(onClick = { vm.loadComments(retry = true) }) { Text("重试") } }
                    else if (comments.items.isEmpty()) Text("暂无评论", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else if (!comments.end) TextButton(onClick = { vm.loadComments(more = true) }) { Text("加载更多评论") }
                }
            } else {
                item {
                    TxTextField(
                        value = query,
                        onValueChange = { query = it.take(100) },
                        label = "歌名与歌手",
                        placeholder = "输入歌名或歌手",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(vm.lyricSources) { source ->
                            val selected = platform == source
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Tab,
                                        onClick = { platform = source },
                                    )
                                    .padding(vertical = 6.dp),
                            ) {
                                Text(
                                    text = musicSourceLabel(source),
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                )
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(width = 4.dp, height = 4.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                        ),
                                )
                            }
                        }
                    }
                    TextButton(enabled = !loading && platform.isNotBlank() && query.isNotBlank(), onClick = { vm.searchLyrics(platform, query) }) { Text("搜索歌词") }
                    if (vm.lyricSources.isEmpty()) Text("暂无支持歌词搜索的插件，可在资料编辑中搜索或导入 LRC。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                }
                items(results) { match ->
                    TxOptionRow(
                        title = match.title,
                        subtitle = match.artist,
                        selected = false,
                        leadingIcon = AppIcons.LyricsLines,
                        enabled = !loading,
                        onClick = { vm.chooseLyrics(match) },
                    )
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}
