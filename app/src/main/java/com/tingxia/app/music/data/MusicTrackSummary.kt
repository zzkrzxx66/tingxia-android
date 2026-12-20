package com.tingxia.app.music.data

import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform

/** List/playback projection intentionally excludes lyrics and matching bookkeeping. */
data class MusicTrackSummary(
    val id: String, val platform: String, val videoId: String, val partId: String,
    val aid: Long, val title: String, val artist: String, val creatorId: String,
    val cover: String, val durationMs: Long, val partIndex: Int,
    val customTitle: String?, val customArtist: String?, val customCover: String?,
    val matchedCover: String?, val lastPlayedAt: Long,
    val pluginData: String? = null,
) {
    val displayTitle get() = customTitle?.takeIf { it.isNotBlank() } ?: title
    val displayArtist get() = customArtist?.takeIf { it.isNotBlank() } ?: artist
    val displayCover get() = customCover?.takeIf { it.isNotBlank() } ?: matchedCover?.takeIf { it.isNotBlank() } ?: cover
    fun item() = MusicItem(MusicPlatform.valueOf(platform), videoId, partId, aid, displayTitle, displayArtist, creatorId, displayCover, durationMs, partIndex, pluginData)
}

internal const val MUSIC_SUMMARY_COLUMNS = "t.id,t.platform,t.videoId,t.partId,t.aid,t.title,t.artist,t.creatorId,t.cover,t.durationMs,t.partIndex,t.customTitle,t.customArtist,t.customCover,t.matchedCover,t.lastPlayedAt,t.pluginData"
