package com.tingxia.app.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.model.AggregatedMusicSong
import com.tingxia.app.music.model.MusicAggregation
import com.tingxia.app.music.model.advertisedQualities
import com.tingxia.app.music.model.highestQualityLabel
import com.tingxia.app.music.model.musicSourceLabel
import com.tingxia.app.music.provider.MusicPluginRepository
import com.tingxia.app.ui.components.TxSearchField
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import io.github.marckuku.listentime.core.model.PluginMedia
import io.github.marckuku.listentime.core.plugin.InstalledPlugin
import io.github.marckuku.listentime.core.plugin.SearchType
import io.github.marckuku.listentime.core.model.MusicItem as Song
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow

private data class CachedAggregatedSong(
    val group: AggregatedMusicSong,
    val preferred: Song,
    val qualityLabel: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogSearchPage(
    vm: MusicCatalogViewModel,
    plugins: List<InstalledPlugin>,
    play: (List<Song>, Int) -> Unit,
    onMenu: (Song) -> Unit,
    onPlugins: () -> Unit,
    onOpenCollection: (PluginMedia) -> Unit = { vm.open(it) },
) {
    val query by vm.query.collectAsStateWithLifecycle()
    val preferred by vm.source.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val sources = remember(plugins) {
        plugins.filter { "search" in it.info.methods && it.catalogTypes().isNotEmpty() }
    }
    val plugin = sources.firstOrNull { it.platform == preferred } ?: sources.firstOrNull()
    var aggregate by rememberSaveable { mutableStateOf(true) }
    var text by rememberSaveable { mutableStateOf(query) }
    var type by rememberSaveable { mutableStateOf(SearchType.Music) }
    var comparing by remember { mutableStateOf<AggregatedMusicSong?>(null) }
    val types = remember(aggregate, sources, plugin) {
        if (aggregate) {
            catalogSearchTypes.filter { t -> sources.any { t in it.catalogTypes() } }
        } else {
            plugin?.catalogTypes().orEmpty()
        }
    }
    val chosen = type.takeIf { it in types } ?: types.firstOrNull() ?: SearchType.Music
    val active = remember(aggregate, sources, chosen, plugin) {
        if (aggregate) sources.filter { chosen in it.catalogTypes() } else listOfNotNull(plugin)
    }
    val sourcePages = remember(active, pages, chosen, query) {
        active.associate { it.platform to (pages[vm.searchKey(it.platform, chosen)] ?: MusicCatalogPage()) }
    }
    val rows = remember(active, sourcePages) {
        active.flatMap { sourcePages[it.platform]?.items.orEmpty() }
    }
    val cachedGroups = remember(rows) {
        MusicAggregation.group(rows.filterIsInstance<Song>()).map { group ->
            val best = group.preferred
            val quality = runCatching { MusicPluginRepository.fromPlugin(best).highestQualityLabel }.getOrDefault("")
            CachedAggregatedSong(group = group, preferred = best, qualityLabel = quality)
        }
    }
    val preferredSongs = remember(cachedGroups) { cachedGroups.map { it.preferred } }
    val rowSongs = remember(rows) { rows.filterIsInstance<Song>() }
    LaunchedEffect(chosen) { vm.cancelOtherSearchTypes(chosen) }
    val key = "$aggregate:${active.map { it.platform }}:${chosen.key}:$query"
    LaunchedEffect(key) { if (aggregate) vm.searchAll(chosen) else plugin?.let { vm.search(it.platform, chosen) } }
    val keyboard = LocalSoftwareKeyboardController.current

    Column(Modifier.fillMaxSize()) {
        TxSearchField(
            value = text,
            onValueChange = { text = it },
            placeholder = "搜索歌曲、歌单、专辑或歌手",
            onClear = { text = ""; vm.submit("") },
            onSearch = { vm.submit(text); keyboard?.hide() },
            searchEnabled = text.isNotBlank(),
            searchContentDescription = "搜索",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                MusicPillChip(
                    label = "全部来源",
                    selected = aggregate,
                    onClick = { aggregate = true },
                )
            }
            items(sources, key = { it.platform }) { source ->
                MusicPillChip(
                    label = musicSourceLabel(source.platform),
                    selected = !aggregate && source == plugin,
                    onClick = { aggregate = false; vm.source.value = source.platform },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        MusicSegmentedSwitch(
            options = types.map { it.label() },
            selectedIndex = types.indexOf(chosen).coerceAtLeast(0),
            onSelect = { idx -> types.getOrNull(idx)?.let { type = it } },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 14.dp,
                bottom = rememberBottomBarClearance(24.dp),
            ),
        ) {
            if (active.isEmpty()) {
                item { CatalogEmpty("暂无可搜索的音乐源", "添加并启用音乐源后开始搜索。", onPlugins, "管理音乐源") }
            } else if (query.isBlank()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "最近搜索",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (history.isNotEmpty()) {
                            TextButton(onClick = vm::clearHistory) {
                                Text("清空", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                items(history) { term ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { text = term; vm.submit(term) }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(term, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
                if (history.isEmpty()) {
                    item {
                        Text(
                            "输入关键词即可聚合搜索多来源音质",
                            modifier = Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                if (aggregate) {
                    item {
                        Text(
                            "${cachedGroups.size.takeIf { chosen == SearchType.Music } ?: rows.size} 个结果 · ${sourcePages.values.count { !it.loading && it.page > 0 }}/${active.size} 个来源已返回",
                            modifier = Modifier.padding(bottom = 10.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (aggregate && chosen == SearchType.Music) {
                    itemsIndexed(cachedGroups, key = { idx, cached -> "$idx:${cached.group.key}" }) { index, cached ->
                        val group = cached.group
                        val best = cached.preferred
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 60.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                        Column {
                            CatalogSongRow(
                                song = best,
                                index = index,
                                onPlay = { play(preferredSongs, index) },
                                onMenu = { onMenu(best) },
                                qualityLoading = group.variants.any { it.id in sourcePages[it.platform]?.qualityLoading.orEmpty() },
                                qualityLabelOverride = cached.qualityLabel,
                            )
                            Row(
                                modifier = Modifier
                                    .padding(start = 60.dp, bottom = 8.dp)
                                    .clickable { comparing = group },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.CompareArrows,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (group.variants.size > 1) "${group.variants.size} 个来源 · 对比音质" else "${musicSourceLabel(best.platform)} · 查看来源",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(rows, key = { index, row -> "$index:${row.platform}:${row.id}" }) { index, row ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 60.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                        if (row is Song) {
                            CatalogSongRow(
                                song = row,
                                index = index,
                                onPlay = { play(rowSongs, rowSongs.indexOf(row).coerceAtLeast(0)) },
                                onMenu = { onMenu(row) },
                                qualityLoading = row.id in sourcePages[row.platform]?.qualityLoading.orEmpty(),
                            )
                        } else {
                            CollectionListRow(row) { onOpenCollection(row) }
                        }
                    }
                }
                if (aggregate) {
                    item {
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 14.dp, bottom = 12.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        Text(
                            "来源状态",
                            modifier = Modifier.padding(bottom = 6.dp),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    items(active, key = { "status:${it.platform}" }) { source ->
                        val state = sourcePages.getValue(source.platform)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(musicSourceLabel(source.platform), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    state.error ?: if (state.loading) "正在搜索…" else "${state.items.size} 个结果${if (state.end) " · 已全部加载" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.loading) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else if (!state.end || state.error != null) {
                                TextButton(onClick = { vm.search(source.platform, chosen, more = true, retry = state.error != null) }) {
                                    Text(if (state.error != null) "重试" else "更多")
                                }
                            }
                        }
                    }
                    if (active.size > 1 && sourcePages.values.any { !it.end && !it.loading && it.error == null }) {
                        item {
                            TextButton(
                                onClick = { vm.searchAll(chosen, more = true) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("加载各来源更多结果") }
                        }
                    }
                } else {
                    plugin?.let { source ->
                        item {
                            CatalogFooter(sourcePages.getValue(source.platform)) {
                                vm.search(source.platform, chosen, more = true, retry = sourcePages.getValue(source.platform).error != null)
                            }
                        }
                    }
                }
            }
        }
    }

    comparing?.let { group ->
        val resolvedVariants = remember(group) {
            group.variants
                .map { song ->
                    val parsed = runCatching { MusicPluginRepository.fromPlugin(song) }.getOrNull()
                    val rank = parsed?.advertisedQualities()?.maxOfOrNull { it.rank } ?: -1
                    val label = parsed?.highestQualityLabel ?: "未知"
                    Triple(song, rank, label)
                }
                .sortedByDescending { it.second }
        }
        val sheetTitle = remember(resolvedVariants, group) {
            resolvedVariants.firstOrNull()?.first?.title ?: group.variants.firstOrNull()?.title.orEmpty()
        }
        TxModalSheet(
            onDismissRequest = { comparing = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            LazyColumn(
                modifier = Modifier.navigationBarsPadding(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    Text(sheetTitle, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "选择来源播放，播放页可继续切换音质",
                        modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                itemsIndexed(resolvedVariants, key = { idx, (song, _, _) -> "$idx:${song.platform}:${song.id}" }) { _, (song, _, qualityLabel) ->
                    TxOptionRow(
                        title = musicSourceLabel(song.platform),
                        subtitle = "$qualityLabel · ${song.album.ifBlank { "专辑未提供" }}",
                        selected = false,
                        trailing = {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = "播放此来源",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp),
                            )
                        },
                        onClick = { comparing = null; play(listOf(song), 0) },
                    )
                }
            }
        }
    }
}
