package com.tingxia.app.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingxia.app.R
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.data.model.ChapterFilter
import com.tingxia.app.data.model.ChapterPicker
import com.tingxia.app.ui.chapters.ChapterSelectionBar
import com.tingxia.app.ui.chapters.ChapterToolbar
import com.tingxia.app.ui.chapters.chapterGroupItems
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxSheetCloseButton
import com.tingxia.app.ui.designsystem.txSheetSurfaceColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The player's 选集 drawer: pick another chapter without leaving playback.
 *
 * The toolbar stays put while the list scrolls, and every chapter is its own lazy item so a
 * 1000-chapter book only composes what is on screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterPickerSheet(
    state: ChapterPickerUiState,
    currentChapterId: Long?,
    currentProgressFraction: Float?,
    currentIsPlaying: Boolean = false,
    currentIsLoading: Boolean = false,
    cachingChapterIds: Set<Long>,
    onDismiss: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onToggleOrder: () -> Unit,
    onFilterChange: (ChapterFilter) -> Unit,
    onPlayChapter: (Long) -> Unit,
    onStartSelection: (Long) -> Unit,
    onToggleSelection: (Long) -> Unit,
    onClearSelection: () -> Unit,
    onSelectAllVisible: (List<Long>) -> Unit,
    onCacheSelection: () -> Unit,
    onClearCacheSelection: () -> Unit,
    onMarkSelection: (Boolean) -> Unit,
    onCacheChapter: (Chapter) -> Unit,
    onClearChapterCache: (Chapter) -> Unit,
) {
    if (!state.visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val controls = state.controls
    var pendingDeleteCacheChapter by remember { mutableStateOf<Chapter?>(null) }

    var effectiveQuery by remember { mutableStateOf(controls.query) }
    LaunchedEffect(controls.query, state.chapters.size) {
        if (controls.query.isBlank() || state.chapters.size <= 200) {
            effectiveQuery = controls.query
        } else {
            delay(120L)
            effectiveQuery = controls.query
        }
    }

    // Grouping is derived, not stored: recomputing 1000 rows on every recomposition would be
    // wasteful, so it is keyed on the inputs that actually change it.
    val groups = remember(state.chapters, effectiveQuery, controls.filter, controls.order) {
        ChapterPicker.group(
            visible = ChapterPicker.visible(
                chapters = state.chapters,
                query = effectiveQuery,
                filter = controls.filter,
                order = controls.order,
            ),
            grouped = ChapterPicker.shouldGroup(effectiveQuery, controls.filter),
        )
    }
    val visibleChapters = remember(groups) { groups.flatMap { it.chapters } }
    val cachedCount = remember(state.chapters, state.isRemote) {
        if (state.isRemote) state.chapters.count { it.isCached } else null
    }
    // Which 选集 chip reads as active: the block the list is actually parked on.
    val activeGroupIndex by remember(groups) {
        derivedStateOf {
            var offset = 0
            groups.indexOfFirst { group ->
                val size = (if (group.label != null) 1 else 0) + group.chapters.size
                val contains = listState.firstVisibleItemIndex < offset + size
                offset += size
                contains
            }.coerceAtLeast(0)
        }
    }

    var locateRequested by remember(state.visible) { mutableStateOf(true) }
    LaunchedEffect(groups, currentChapterId, locateRequested, state.chapters.size) {
        if (!locateRequested || state.chapters.isEmpty() || currentChapterId == null) return@LaunchedEffect
        val target = ChapterPicker.flatIndexOf(groups, currentChapterId)
        if (target != null) {
            listState.scrollToItem(target)
        }
        locateRequested = false
    }

    fun locate() {
        val target = currentChapterId?.let { ChapterPicker.flatIndexOf(groups, it) } ?: return
        scope.launch { listState.animateScrollToItem(target) }
    }

    TxModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shouldDismissOnBackPress = !controls.selectionMode,
    ) {
        androidx.activity.compose.BackHandler(enabled = controls.selectionMode) { onClearSelection() }
        val scheme = MaterialTheme.colorScheme
        val headerColor = txSheetSurfaceColor()

        Column(modifier = Modifier.fillMaxHeight(0.90f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.chapter_picker_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            letterSpacing = (-0.3).sp,
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.chapters.isNotEmpty()) {
                        Text(
                            text = "共 ${state.chapters.size} 集",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 1.dp),
                            maxLines = 1,
                        )
                    }
                }
                TxSheetCloseButton(
                    onClick = onDismiss,
                    contentDescription = stringResource(R.string.cancel),
                )
            }

            if (controls.selectionMode) {
                ChapterSelectionBar(
                    selectedCount = controls.selection.size,
                    supportsCache = state.isRemote,
                    onSelectAllVisible = { onSelectAllVisible(visibleChapters.map { it.id }) },
                    onCache = onCacheSelection,
                    onClearCache = onClearCacheSelection,
                    onMark = onMarkSelection,
                    onCancel = onClearSelection,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            } else {
                ChapterToolbar(
                    controls = controls,
                    visibleCount = visibleChapters.size,
                    totalCount = state.chapters.size,
                    cachedCount = cachedCount,
                    groups = groups,
                    onQueryChange = onQueryChange,
                    onToggleSearch = onToggleSearch,
                    onToggleOrder = onToggleOrder,
                    onFilterChange = onFilterChange,
                    onLocateCurrent = ::locate,
                    onJumpToGroup = { index ->
                        val firstId = groups.getOrNull(index)?.chapters?.firstOrNull()?.id ?: return@ChapterToolbar
                        val target = ChapterPicker.flatIndexOf(groups, firstId) ?: return@ChapterToolbar
                        scope.launch { listState.animateScrollToItem((target - 1).coerceAtLeast(0)) }
                    },
                    activeGroupIndex = activeGroupIndex,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = scheme.outlineVariant.copy(alpha = 0.72f),
            )

            if (visibleChapters.isEmpty()) {
                Text(
                    stringResource(R.string.chapter_picker_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp),
                )
                return@Column
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
            ) {
                chapterGroupItems(
                    groups = groups,
                    currentChapterId = currentChapterId,
                    controls = controls,
                    enabled = true,
                    showCacheAction = state.isRemote,
                    cachingChapterIds = cachingChapterIds,
                    currentProgressFraction = currentProgressFraction,
                    currentIsPlaying = currentIsPlaying,
                    currentIsLoading = currentIsLoading,
                    headerColor = headerColor,
                    onChapterClick = { chapter ->
                        if (controls.selectionMode) {
                            onToggleSelection(chapter.id)
                        } else {
                            onPlayChapter(chapter.id)
                        }
                    },
                    onChapterLongClick = { onStartSelection(it.id) },
                    onCacheClick = { chapter ->
                        if (chapter.isCached) pendingDeleteCacheChapter = chapter else onCacheChapter(chapter)
                    },
                    rowPadding = PaddingValues(horizontal = 12.dp),
                    confirmCacheDelete = false,
                )
            }
        }
    }

    pendingDeleteCacheChapter?.let { target ->
        com.tingxia.app.ui.components.DeleteDownloadsDialog(
            chapters = 1,
            onConfirm = {
                pendingDeleteCacheChapter = null
                onClearChapterCache(target)
            },
            onDismiss = { pendingDeleteCacheChapter = null },
        )
    }
}
