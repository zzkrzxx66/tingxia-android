package com.tingxia.app.ui.chapters

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingxia.app.R
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.data.model.ChapterFilter
import com.tingxia.app.data.model.ChapterGroup
import com.tingxia.app.data.model.ChapterOrder
import com.tingxia.app.ui.components.TxChip
import com.tingxia.app.ui.components.TxSearchField
import com.tingxia.app.ui.designsystem.TxDropdownMenu
import com.tingxia.app.ui.designsystem.TxDropdownMenuItem
import androidx.compose.material.icons.rounded.Close
import com.tingxia.app.ui.components.AppIcons

/**
 * Search / order / filter / locate bar plus the 选集 jump strip, shared by the book-detail list
 * and the player's picker sheet so both offer the same controls.
 */
@Composable
fun ChapterToolbar(
    controls: ChapterListControls,
    visibleCount: Int,
    totalCount: Int,
    cachedCount: Int?,
    groups: List<ChapterGroup>,
    onQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onToggleOrder: () -> Unit,
    onFilterChange: (ChapterFilter) -> Unit,
    onLocateCurrent: () -> Unit,
    onJumpToGroup: (Int) -> Unit,
    modifier: Modifier = Modifier,
    activeGroupIndex: Int = 0,
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    var filterMenu by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val summary = buildList {
                add(
                    if (controls.hasNarrowing) {
                        stringResource(R.string.chapter_count_filtered, visibleCount, totalCount)
                    } else {
                        stringResource(R.string.chapter_count_total, totalCount)
                    },
                )
                cachedCount?.let { add(stringResource(R.string.chapter_cached_count, it)) }
            }
            Text(
                summary.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            IconButton(onClick = onToggleSearch, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (controls.searchOpen) Icons.Rounded.Close else AppIcons.Search,
                    contentDescription = stringResource(R.string.chapter_search),
                    modifier = Modifier.size(18.dp),
                    tint = if (controls.query.isNotBlank()) {
                        accent
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            IconButton(onClick = onToggleOrder, modifier = Modifier.size(40.dp)) {
                Icon(
                    AppIcons.SortArrows,
                    contentDescription = stringResource(R.string.chapter_order_toggle),
                    modifier = Modifier.size(18.dp),
                    tint = if (controls.order == ChapterOrder.DESC) {
                        accent
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Box {
                IconButton(onClick = { filterMenu = true }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        AppIcons.FilterBars,
                        contentDescription = stringResource(R.string.chapter_filter),
                        modifier = Modifier.size(18.dp),
                        tint = if (controls.filter != ChapterFilter.ALL) {
                            accent
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                TxDropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                    val options = buildList {
                        add(ChapterFilter.ALL to R.string.chapter_filter_all)
                        add(ChapterFilter.UNFINISHED to R.string.chapter_filter_unfinished)
                        if (cachedCount != null) add(ChapterFilter.CACHED to R.string.chapter_filter_cached)
                    }
                    options.forEach { (value, label) ->
                        TxDropdownMenuItem(
                            text = stringResource(label),
                            selected = controls.filter == value,
                            onClick = {
                                filterMenu = false
                                onFilterChange(value)
                            },
                        )
                    }
                }
            }
            IconButton(onClick = onLocateCurrent, modifier = Modifier.size(40.dp)) {
                Icon(
                    AppIcons.LocateCurrent,
                    contentDescription = stringResource(R.string.chapter_locate_current),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (controls.searchOpen) {
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                runCatching { focusRequester.requestFocus() }
            }
            TxSearchField(
                value = controls.query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.chapter_search_hint),
                onClear = { onQueryChange("") },
                clearContentDescription = stringResource(R.string.online_search_clear),
                focusRequester = focusRequester,
                shape = RoundedCornerShape(12.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        // 选集 strip: jump between 100-chapter blocks instead of scrolling through hundreds of
        // rows. Hidden while narrowed, where blocks would be partial and misleading.
        if (groups.size > 1 && groups.all { it.label != null }) {
            val groupRowState = rememberLazyListState()
            LaunchedEffect(activeGroupIndex, groups.size) {
                if (activeGroupIndex in groups.indices) {
                    val isVisible = groupRowState.layoutInfo.visibleItemsInfo.any { it.index == activeGroupIndex }
                    if (!isVisible) {
                        runCatching { groupRowState.animateScrollToItem(activeGroupIndex) }
                    }
                }
            }
            LazyRow(
                state = groupRowState,
                contentPadding = PaddingValues(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 2.dp),
            ) {
                items(groups.size) { index ->
                    val label = groups[index].label ?: return@items
                    TxChip(
                        label = stringResource(R.string.chapter_group_range, label.first, label.last),
                        selected = index == activeGroupIndex,
                        onClick = { onJumpToGroup(index) },
                    )
                }
            }
        }
    }
}

/** Multi-select action bar, shown in place of [ChapterToolbar] while chapters are selected. */
@Composable
fun ChapterSelectionBar(
    selectedCount: Int,
    supportsCache: Boolean,
    onSelectAllVisible: () -> Unit,
    onCache: () -> Unit,
    onClearCache: () -> Unit,
    onMark: (Boolean) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    /** Single-chapter rename, offered only when exactly one chapter is selected. */
    onRenameSingle: (() -> Unit)? = null,
) {
    var confirmDelete by remember(selectedCount) { mutableStateOf(false) }
    if (confirmDelete) com.tingxia.app.ui.components.DeleteDownloadsDialog(selectedCount,
        onConfirm = { confirmDelete = false; onClearCache() }, onDismiss = { confirmDelete = false })
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel))
            }
            Text(
                stringResource(R.string.chapters_selected, selectedCount),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSelectAllVisible) {
                Text(stringResource(R.string.select_all_visible))
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (supportsCache) {
                item {
                    TextButton(onClick = onCache) { Text(stringResource(R.string.cache_selected)) }
                }
                item {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(stringResource(R.string.cache_clear_selected))
                    }
                }
            }
            item {
                TextButton(onClick = { onMark(true) }) { Text(stringResource(R.string.mark_completed)) }
            }
            item {
                TextButton(onClick = { onMark(false) }) { Text(stringResource(R.string.mark_incomplete)) }
            }
            if (onRenameSingle != null && selectedCount == 1) {
                item {
                    TextButton(onClick = onRenameSingle) {
                        Text(stringResource(R.string.edit_chapter_title))
                    }
                }
            }
        }
    }
}

/**
 * Emits sticky group headers and one lazy item per chapter. Both call sites share this so the
 * detail page and the player sheet cannot drift apart.
 *
 * Lazy indices line up with [com.tingxia.app.data.model.ChapterPicker.flatIndexOf] plus
 * [indexOffset], which accounts for whatever items the caller placed before the list.
 */
@OptIn(ExperimentalFoundationApi::class)
fun LazyListScope.chapterGroupItems(
    groups: List<ChapterGroup>,
    currentChapterId: Long?,
    controls: ChapterListControls,
    enabled: Boolean,
    showCacheAction: Boolean,
    cachingChapterIds: Set<Long>,
    currentProgressFraction: Float?,
    currentIsPlaying: Boolean = false,
    /** The player is loading the current chapter; its row spins instead of showing a play glyph. */
    currentIsLoading: Boolean = false,
    /**
     * True inside sheets whose toolbar sits above the [LazyListScope]; false inside full-page
     * lists (such as `BookDetailScreen`) that already pin their own `stickyHeader` toolbar,
     * preventing a subsequent group `stickyHeader` from evicting the pinned toolbar.
     */
    stickyGroupHeaders: Boolean = true,
    headerColor: Color,
    accent: Color? = null,
    onChapterClick: (Chapter) -> Unit,
    onChapterLongClick: (Chapter) -> Unit,
    onCacheClick: (Chapter) -> Unit,
    rowPadding: PaddingValues = PaddingValues(horizontal = 8.dp),
    confirmCacheDelete: Boolean = true,
) {
    groups.forEach { group ->
        val label = group.label
        if (label != null) {
            val headerContent: @Composable () -> Unit = {
                Surface(color = headerColor, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text(
                            stringResource(R.string.chapter_group_block, label.first, label.last),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 7.dp),
                        )
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
            if (stickyGroupHeaders) {
                stickyHeader(key = "chapter-header-${label.first}") { headerContent() }
            } else {
                item(key = "chapter-header-${label.first}") { headerContent() }
            }
        }
        items(group.chapters, key = { "chapter-${it.id}" }) { chapter ->
            ChapterRow(
                chapter = chapter,
                isCurrent = chapter.id == currentChapterId,
                modifier = Modifier.padding(rowPadding),
                enabled = enabled,
                isPlaying = currentIsPlaying,
                progressFraction = currentProgressFraction,
                loading = currentIsLoading,
                showCacheAction = showCacheAction,
                cacheInProgress = chapter.id in cachingChapterIds,
                selectionMode = controls.selectionMode,
                selected = chapter.id in controls.selection,
                accent = accent ?: MaterialTheme.colorScheme.primary,
                onCacheClick = { onCacheClick(chapter) },
                onClick = { onChapterClick(chapter) },
                onLongClick = { onChapterLongClick(chapter) },
                confirmCacheDelete = confirmCacheDelete,
            )
        }
    }
}
