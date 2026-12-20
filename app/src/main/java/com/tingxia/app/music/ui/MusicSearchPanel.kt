package com.tingxia.app.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.ui.components.EmptyState
import com.tingxia.app.ui.components.TxSearchField
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import com.tingxia.app.ui.components.AppIcons

private val hotSearchTerms = listOf(
    "周杰伦",
    "陈奕迅",
    "久石让",
    "林俊杰",
    "坂本龙一",
    "王菲",
    "陶喆",
    "邓紫棋",
    "不插电现场",
    "纯音乐钢琴",
)

@Composable
internal fun MusicSearchPanel(
    viewModel: MusicViewModel,
    onOpenPlugins: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.search.state.collectAsStateWithLifecycle()
    val sources by viewModel.searchSources.collectAsStateWithLifecycle()
    val selectedSource by viewModel.selectedSource.collectAsStateWithLifecycle()
    val builtin by viewModel.builtinSources.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf(state.query) }
    val keyboard = LocalSoftwareKeyboardController.current
    val submit: (String) -> Unit = { target ->
        val raw = target.trim()
        keyboard?.hide()
        query = raw.take(100)
        viewModel.search.submit(query)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 8.dp,
            bottom = rememberBottomBarClearance(24.dp),
        ),
    ) {
        item(key = "builtin_sources") {
            if (builtin.installing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("正在安装内置音乐源 · ${builtin.done}/${builtin.total}", style = MaterialTheme.typography.bodySmall)
            }
            builtin.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                Button(
                    onClick = viewModel::retryBuiltinSources,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                ) { Text("重试安装音乐源") }
            }
            if (sources.isEmpty() && !builtin.installing) Text("暂无启用的音乐源，请在管理插件中启用来源。")
        }
        item(key = "music_sources") {
            Row(
                modifier = Modifier.padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(sources, key = { it.id }) { source ->
                        val selected = source.id == selectedSource
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { viewModel.selectSource(source.id) },
                                )
                                .padding(vertical = 6.dp),
                        ) {
                            Text(
                                text = source.label,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                },
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.background.copy(alpha = 0f),
                                    ),
                            )
                        }
                    }
                }
                androidx.compose.material3.TextButton(onClick = onOpenPlugins) { Text("管理插件") }
            }
        }
        item(key = "online_search_bar") {
            TxSearchField(
                value = query,
                onValueChange = { query = it.take(300) },
                placeholder = "搜索歌名或歌手",
                onClear = { query = "" },
                onSearch = { if (query.isNotBlank() && !state.loading) submit(query) },
                searchEnabled = query.isNotBlank() && !state.loading,
                clearContentDescription = "清除搜索词",
                searchContentDescription = "搜索",
                shape = RoundedCornerShape(12.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
            )
        }

        if (!state.searched) {
            item(key = "hot_searches") {
                Column {
                    Text(
                        text = "推荐搜索",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    val pairs = remember { hotSearchTerms.chunked(2) }
                    pairs.forEachIndexed { rowIdx, pair ->
                        if (rowIdx > 0) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            pair.forEachIndexed { colIdx, term ->
                                val rank = rowIdx * 2 + colIdx + 1
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { submit(term) }
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "$rank",
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (rank <= 3) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.width(24.dp),
                                    )
                                    Text(
                                        text = term,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                }
            }
        } else if (state.items.isNotEmpty()) {
            item(key = "results_caption") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "搜索结果",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${state.items.size} 条",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        itemsIndexed(state.items, key = { _, item -> item.stableId }) { index, item ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 68.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            MusicTrackRow(
                item = item,
                active = false,
                durationBadgeOnArt = true,
                showQualityLabel = true,
                qualityLoading = item.stableId in state.qualityLoading,
                onPlay = { viewModel.previewResult(item) },
            ) {
                IconButton(onClick = { viewModel.previewResult(item) }) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "查看曲目",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        if (state.loading) {
            item(key = "search_loading") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                        Text(
                            text = "正在搜索…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        state.error?.let { error ->
            item(key = "search_error") {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = error,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = viewModel.search::retry,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.12f),
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text("重试", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (state.searched && !state.loading && state.error == null && state.items.isEmpty()) {
            item(key = "search_empty") {
                EmptyState(
                    icon = AppIcons.Search,
                    title = "没有找到相关结果",
                    body = "换个关键词或音乐来源试试。",
                )
            }
        }

        if (state.nextPage != null && !state.loading && state.error == null) {
            item(key = "search_more") {
                Button(
                    onClick = viewModel.search::more,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                ) {
                    Text("加载更多")
                }
            }
        }
    }
}
