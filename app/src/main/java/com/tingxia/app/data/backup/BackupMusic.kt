package com.tingxia.app.data.backup

import com.tingxia.app.music.data.MusicTrackEntity
import com.tingxia.app.music.data.MusicListenDaily
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.lyrics.LrcParser

/** Deliberately excludes credentials, media URLs, sync bindings and queued remote operations. */
data class BackupMusic(
    val tracks: List<MusicTrackEntity> = emptyList(),
    val playlists: List<BackupMusicPlaylist> = emptyList(),
    val listening: List<MusicListenDaily> = emptyList(),
) {
    fun validate(): BackupMusic {
        require(tracks.size <= 50_000 && playlists.size <= 5_000) { "音乐备份过大" }
        val ids = tracks.map { it.id }.toSet()
        require(ids.size == tracks.size) { "备份包含重复歌曲" }
        tracks.forEach { track ->
            val item = track.item()
            require(item.stableId == track.id && item.title.isNotBlank()) { "音乐身份无效" }
            require(when (item.platform) {
                MusicPlatform.BILIBILI -> Regex("BV[0-9A-Za-z]{10}").matches(item.videoId) && (item.partId.toLongOrNull() ?: 0) > 0
                MusicPlatform.YOUTUBE -> Regex("[A-Za-z0-9_-]{11}").matches(item.videoId) && item.partId.isEmpty()
            }) { "音乐来源身份无效" }
            require(item.durationMs >= 0 && item.partIndex > 0)
            require(track.lyricOffsetMs in -LrcParser.MAX_OFFSET..LrcParser.MAX_OFFSET) { "歌词偏移超出范围" }
            require(track.metadataRevision in 0 until Long.MAX_VALUE && track.sourceRevision in 0 until Long.MAX_VALUE)
            if (track.lyricSource == "local" && track.manualLyrics) track.lyrics?.let(LrcParser::parse)
        }
        require(tracks.sumOf { if (it.lyricSource == "local" && it.manualLyrics) it.lyrics?.toByteArray()?.size?.toLong() ?: 0L else 0L } <= 8L * 1024 * 1024) { "自定义歌词备份超过 8 MB" }
        require(playlists.count { it.favorite } <= 1)
        require(playlists.map { it.name to it.createdAt }.distinct().size == playlists.size) { "备份包含重复歌单" }
        playlists.forEach {
            require(it.name.isNotBlank() && it.name.length <= 60 && it.createdAt >= 0)
            require(it.trackIds.size == it.trackIds.distinct().size && it.trackIds.all(ids::contains)) { "歌单中存在无效歌曲" }
        }
        require(listening.all { it.trackId in ids && it.dayStartMs >= 0 && it.listenedMs >= 0 })
        return this
    }
}

data class BackupMusicPlaylist(val name: String, val createdAt: Long, val favorite: Boolean, val trackIds: List<String>)
