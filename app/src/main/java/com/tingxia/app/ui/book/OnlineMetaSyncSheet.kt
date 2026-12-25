package com.tingxia.app.ui.book

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tingxia.app.R
import com.tingxia.app.data.policy.ChapterTitleAligner
import com.tingxia.app.data.remote.FqSearchBook
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.components.SectionCard
import com.tingxia.app.ui.components.TxChip
import com.tingxia.app.ui.components.TxSearchField
import com.tingxia.app.ui.components.formatWordCount
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_PORTRAIT
import com.tingxia.app.ui.theme.CoverCorner

/** Chapter-title alignment awaiting review before anything is written. */
data class ChapterAlignmentState(
    val candidate: FqSearchBook,
    val remoteTitles: List<String>,
    val localCount: Int,
    val plan: ChapterTitleAligner.Plan,
    /** Drift implied by the number matches, used to seed manual mode. */
    val suggestedOffset: Int = 0,
)

data class OnlineMetaSyncUiState(
    val visible: Boolean = false,
    val query: String = "",
    val candidates: List<FqSearchBook> = emptyList(),
    val loading: Boolean = false,
    val searched: Boolean = false,
    val applying: Boolean = false,
    val applyingCandidateId: String? = null,
    val error: String? = null,
    val isSearchError: Boolean = false,
    val syncCover: Boolean = true,
    val syncChapterTitles: Boolean = true,
    val alignment: ChapterAlignmentState? = null,
)

/**
 * Search the online catalogue and pick the entry whose blurb, author, cover and chapter titles get
 * copied onto this local book. The pick is always explicit: nothing is written until a candidate's
 * 使用此结果 is tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineMetaSyncSheet(
    state: OnlineMetaSyncUiState,
    localChapterCount: Int,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onToggleCover: (Boolean) -> Unit,
    onToggleChapterTitles: (Boolean) -> Unit,
    onApply: (FqSearchBook) -> Unit,
    onAlignmentModeChange: (ChapterTitleAligner.Mode) -> Unit,
    onAlignmentOffsetChange: (Int) -> Unit,
    onConfirmAlignment: () -> Unit,
    onBookFieldsOnly: () -> Unit,
    onDismissAlignment: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!state.visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    TxModalSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Text(
                stringResource(R.string.meta_sync_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.meta_sync_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            TxSearchField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.online_search_hint),
                onClear = { onQueryChange("") },
                onSearch = { onSearch(state.query) },
                searchEnabled = state.query.isNotBlank() && !state.loading,
                clearContentDescription = stringResource(R.string.online_search_clear),
                searchContentDescription = stringResource(R.string.online_search_submit),
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TxChip(
                    label = stringResource(R.string.meta_sync_cover),
                    selected = state.syncCover,
                    onClick = { onToggleCover(!state.syncCover) },
                )
                TxChip(
                    label = stringResource(R.string.meta_sync_chapter_titles),
                    selected = state.syncChapterTitles,
                    onClick = { onToggleChapterTitles(!state.syncChapterTitles) },
                )
            }
            Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(2.dp)) {
                if (state.loading || state.applying) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        trackColor = Color.Transparent,
                    )
                }
            }
            state.error?.takeIf { it.isNotBlank() }?.let { errMsg ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        if (
                            (state.isSearchError || state.candidates.isEmpty()) &&
                            state.query.isNotBlank() &&
                            !state.loading &&
                            !state.applying
                        ) {
                            TextButton(onClick = { onSearch(state.query) }) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
            }
            if (state.searched && state.candidates.isEmpty() && !state.loading && state.error.isNullOrBlank()) {
                Text(
                    stringResource(R.string.online_empty_hint, state.query),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.candidates, key = { it.bookId }) { candidate ->
                    MetaCandidateCard(
                        candidate = candidate,
                        localChapterCount = localChapterCount,
                        enabled = !state.applying,
                        isApplying = state.applying && state.applyingCandidateId == candidate.bookId,
                        onApply = { onApply(candidate) },
                    )
                }
            }
        }
    }

    state.alignment?.let { alignment ->
        ChapterAlignmentDialog(
            alignment = alignment,
            onModeChange = onAlignmentModeChange,
            onOffsetChange = onAlignmentOffsetChange,
            onConfirm = onConfirmAlignment,
            onBookFieldsOnly = onBookFieldsOnly,
            onDismiss = onDismissAlignment,
        )
    }
}

/**
 * Review step for chapter titles. Number matching is the default because position-only alignment
 * breaks whenever the two sides start differently; the manual drift is the escape hatch, and both
 * show a live preview so a wrong pairing is visible before it is written.
 */
@Composable
private fun ChapterAlignmentDialog(
    alignment: ChapterAlignmentState,
    onModeChange: (ChapterTitleAligner.Mode) -> Unit,
    onOffsetChange: (Int) -> Unit,
    onConfirm: () -> Unit,
    onBookFieldsOnly: () -> Unit,
    onDismiss: () -> Unit,
) {
    val plan = alignment.plan
    TxAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.meta_sync_align_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(
                        R.string.meta_sync_align_counts,
                        alignment.localCount,
                        alignment.remoteTitles.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TxChip(
                        label = stringResource(R.string.meta_sync_align_by_number),
                        selected = plan.mode == ChapterTitleAligner.Mode.BY_NUMBER,
                        onClick = { onModeChange(ChapterTitleAligner.Mode.BY_NUMBER) },
                    )
                    TxChip(
                        label = stringResource(R.string.meta_sync_align_by_offset),
                        selected = plan.mode == ChapterTitleAligner.Mode.BY_OFFSET,
                        onClick = { onModeChange(ChapterTitleAligner.Mode.BY_OFFSET) },
                    )
                }
                if (plan.mode == ChapterTitleAligner.Mode.BY_OFFSET) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        listOf(-10, -1).forEach { step ->
                            TextButton(onClick = { onOffsetChange(plan.offset + step) }) {
                                Text("$step")
                            }
                        }
                        Text(
                            stringResource(R.string.meta_sync_align_offset_pair, plan.offset + 1),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        listOf(1, 10).forEach { step ->
                            TextButton(onClick = { onOffsetChange(plan.offset + step) }) {
                                Text("+$step")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(
                        R.string.meta_sync_align_matched,
                        plan.matchedCount,
                        plan.unmatchedCount,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (plan.matchedCount == 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Spacer(Modifier.height(8.dp))
                plan.preview.forEach { row ->
                    Text(
                        row.localLabel,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        row.remoteTitle?.let { "→ $it" }
                            ?: stringResource(R.string.meta_sync_align_keep),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (row.remoteTitle == null) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = onBookFieldsOnly,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) {
                    Text(stringResource(R.string.meta_sync_mismatch_book_only))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = plan.matchedCount > 0) {
                Text(stringResource(R.string.apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun MetaCandidateCard(
    candidate: FqSearchBook,
    localChapterCount: Int,
    enabled: Boolean,
    isApplying: Boolean,
    onApply: () -> Unit,
) {
    SectionCard(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            BookCover(
                title = candidate.title,
                coverPath = candidate.displayCoverUrl ?: candidate.coverUrl,
                size = 66.dp,
                ratio = COVER_RATIO_PORTRAIT,
                corner = CoverCorner.Card,
                framed = true,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    candidate.title,
                    style = BookType.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    add(candidate.author?.takeIf { it.isNotBlank() } ?: stringResource(R.string.unknown_author))
                    candidate.category?.takeIf { it.isNotBlank() }?.let(::add)
                    if (candidate.wordCount > 0) {
                        add(stringResource(R.string.word_count_wan, formatWordCount(candidate.wordCount)))
                    }
                }
                Text(
                    meta.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                candidate.description?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        it.replace('\n', ' '),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.meta_sync_local_chapters, localChapterCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    if (isApplying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp).padding(end = 4.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Button(
                            onClick = onApply,
                            enabled = enabled,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onBackground,
                                contentColor = MaterialTheme.colorScheme.background,
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp),
                        ) {
                            Text(
                                stringResource(R.string.meta_sync_use_result),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}
