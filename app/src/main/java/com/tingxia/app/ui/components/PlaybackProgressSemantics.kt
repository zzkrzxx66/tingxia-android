package com.tingxia.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import com.tingxia.app.R

/** The visual track stays thin; assistive technology gets a real adjustable progress control. */
@Composable
fun Modifier.playbackProgressSemantics(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit): Modifier {
    if (durationMs <= 0L) return this
    val label = stringResource(R.string.progress)
    val current = positionMs.coerceIn(0L, durationMs)
    return semantics {
        contentDescription = label
        stateDescription = "${formatDuration(current)} / ${formatDuration(durationMs)}"
        progressBarRangeInfo = ProgressBarRangeInfo(current.toFloat(), 0f..durationMs.toFloat())
        setProgress { target ->
            onSeek(target.toLong().coerceIn(0L, durationMs))
            true
        }
    }
}
