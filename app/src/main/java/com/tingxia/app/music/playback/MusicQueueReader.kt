package com.tingxia.app.music.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi

/** Media3 timelines are immutable; decode metadata once per structural timeline change. */
@UnstableApi
internal class MusicQueueReader {
    private var timeline: Timeline? = null
    private var entries = emptyList<MusicQueueEntry>()
    private var order = emptyList<String>()
    private var shuffledEntries = emptyList<MusicQueueEntry>()
    private var invalid = false

    fun invalidate() { timeline = null }

    fun read(player: Player): MusicQueueSnapshot? {
        if (player.mediaItemCount == 0) { invalidate(); return null }
        if (timeline !== player.currentTimeline) {
            timeline = player.currentTimeline
            invalid = false
            entries = (0 until player.mediaItemCount).map { index ->
                val media = player.getMediaItemAt(index)
                val item = MusicMediaItems.item(media)
                if (item == null) { invalid = true; return null }
                MusicQueueEntry(media.mediaId, item)
            }
            order = buildList {
                var index = player.currentTimeline.getFirstWindowIndex(true)
                while (index != C.INDEX_UNSET && size < entries.size) {
                    add(entries[index].id)
                    index = player.currentTimeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
                }
            }
            val byId = entries.associateBy { it.id }
            shuffledEntries = order.mapNotNull(byId::get)
        }
        if (invalid || entries.size != player.mediaItemCount) return null
        val current = entries.getOrNull(player.currentMediaItemIndex) ?: return null
        return MusicQueueSnapshot(entries, current.id, player.currentPosition.coerceAtLeast(0),
            player.repeatMode, player.shuffleModeEnabled, order)
    }

    fun ordered(shuffle: Boolean): List<MusicQueueEntry> = if (shuffle) shuffledEntries else entries
}
