package com.tingxia.app.widget

import androidx.media3.common.Player

data class PlaybackWidgetSnapshot(
    val hasMedia: Boolean = false,
    val isMusic: Boolean = false,
    val bookTitle: String = "",
    val chapterTitle: String = "",
    val artworkUri: String = "",
    val chapterIndex: Int = 0,
    val chapterCount: Int = 0,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
) {
    val progressPermille: Int
        get() {
            if (durationMs <= 0L) return 0
            val position = positionMs.coerceIn(0L, durationMs)
            return (position.toDouble() / durationMs.toDouble() * 1_000.0).toInt()
        }
}

fun formatWidgetDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

/** Widget should show the pause icon only when actively playing or buffering without errors. */
internal fun widgetIsPlaying(
    playWhenReady: Boolean,
    playbackState: Int,
    hasError: Boolean,
): Boolean =
    playWhenReady &&
        playbackState != Player.STATE_ENDED &&
        playbackState != Player.STATE_IDLE &&
        !hasError

/** Non-negative palette index even when [hashCode] is [Int.MIN_VALUE]. */
internal fun safePaletteIndex(hashCode: Int, paletteSize: Int): Int =
    Math.floorMod(hashCode, paletteSize)
