package com.tingxia.app.ui.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tingxia.app.R
import com.tingxia.app.data.remote.FqTtsTone
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxSheetDivider
import com.tingxia.app.ui.designsystem.TxSheetHeader
import com.tingxia.app.ui.designsystem.txSheetRaisedSurfaceColor

/**
 * Voice picker for a TTS book already on the shelf.
 *
 * The chapters of a TTS book are the novel's own, so only the recording changes:
 * progress, bookmarks and chapter titles all stay where they are. The cached audio
 * belongs to the old voice, which is why the caller drops it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSwitchSheet(
    state: BookDetailViewModel.VoiceSwitchUiState,
    onPick: (FqTtsTone) -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit = {},
) {
    val previewOwner = "voice:${state.novelBookId}"
    val preview = com.tingxia.app.ui.components.rememberVoicePreview(previewOwner)
    val previewState by preview.state.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    TxModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TxSheetHeader(
                title = stringResource(R.string.book_switch_voice),
                subtitle = stringResource(R.string.online_tts_hint),
                onClose = onDismiss,
            )
            if (previewState.owner == previewOwner) previewState.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            when {
                state.loading -> Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
                !state.error.isNullOrBlank() -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = onRetry) {
                        Text(stringResource(R.string.retry))
                    }
                }
                state.voices?.ttsTones.isNullOrEmpty() -> Text(
                    stringResource(R.string.online_voices_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
                else -> {
                    val voices = state.voices!!
                    val tones = voices.ttsTones
                    val groupBg = txSheetRaisedSurfaceColor()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .clip(RoundedCornerShape(16.dp)),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        itemsIndexed(tones, key = { _, tone -> tone.toneId }) { idx, tone ->
                            Surface(color = groupBg, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (idx > 0) TxSheetDivider(startIndent = 14.dp)
                                    val selected = tone.toneId.toString() == state.currentToneId
                                    val isRecommended = tone.toneId == voices.recommendToneId
                                    val titleText = if (isRecommended) {
                                        "${tone.title} · ${stringResource(R.string.online_tts_recommended)}"
                                    } else {
                                        tone.title
                                    }
                                    val novelId = state.novelBookId
                                    TxOptionRow(
                                        title = titleText,
                                        selected = selected,
                                        onClick = { if (!selected) { preview.stop(previewOwner); onPick(tone) } },
                                        subtitle = tone.description?.takeIf { it.isNotBlank() },
                                        trailing = if (novelId != null) {
                                            {
                                                com.tingxia.app.ui.components.VoicePreviewButton(
                                                    previewOwner,
                                                    com.tingxia.app.data.remote.FqVoiceChoice.Tts(novelId, tone),
                                                    preview,
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
