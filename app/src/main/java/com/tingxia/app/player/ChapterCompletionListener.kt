package com.tingxia.app.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/** Completion belongs to the departed item, regardless of progress-listener callback ordering. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class ChapterCompletionListener(
    private val player: Player,
    private val chapterId: (MediaItem?) -> Long?,
    private val onCompleted: (Long) -> Unit,
) : Player.Listener {
    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) complete(oldPosition.mediaItem)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            complete(player.currentMediaItem)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) complete(player.currentMediaItem)
    }

    private fun complete(item: MediaItem?) { chapterId(item)?.let(onCompleted) }
}
