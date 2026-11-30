package com.tingxia.app.music.data

import androidx.room.withTransaction
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.MusicQueueCodec
import com.tingxia.app.music.provider.BiliMusicProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

data class MusicLinkPreview(val items: List<MusicItem>, val selectedPart: Int, val startMs: Long, val notice: String? = null)

@Singleton
class MusicLibraryRepository @Inject constructor(
    private val database: TingXiaDatabase,
    private val dao: MusicDao,
    private val bili: dagger.Lazy<BiliMusicProvider>,
) {
    val tracks = dao.observeSummaries()
    val playlists = dao.observePlaylists()
    val liked = dao.observePlaylistSummaries(LIKES_ID)
    fun playlistTracks(id: Long) = dao.observePlaylistSummaries(id)
    fun playlistEntries() = dao.observeAllPlaylistEntries()
    val savedQueue = dao.observeQueue()
    suspend fun search(query: String, page: Int) = bili.get().search(query, page)
    fun observeTrack(id: String) = dao.observeTrack(id)

    suspend fun preview(text: String, searchHint: MusicItem? = null): MusicLinkPreview = withContext(Dispatchers.IO) {
        withTimeout(60_000) {
            val parsed = text.takeIf { it.length <= 16_384 }?.let(MusicLinks::parse)
                ?: throw MusicException(MusicFailure.UNAVAILABLE, "请输入 B 站视频链接或 BV 号")
            val link = parsed.shortUrl?.let { bili.get().resolveShortUrl(it) } ?: parsed
            var notice: String? = null
            val items = when (link.platform) {
                MusicPlatform.BILIBILI -> bili.get().previewDetails(link.videoId, searchHint).let { notice = it.notice; it.items }
                MusicPlatform.YOUTUBE -> throw MusicException(MusicFailure.UNAVAILABLE, "当前版本仅支持 B 站音频链接")
            }
            val selected = items.indexOfFirst { it.partIndex == link.part }
            if (selected < 0) throw MusicException(MusicFailure.UNAVAILABLE, "视频没有这个分 P")
            MusicLinkPreview(items, selected, link.startMs, notice)
        }
    }

    suspend fun save(item: MusicItem, refreshSource: Boolean = false, partialSource: Boolean = false) = database.withTransaction {
        val old = dao.track(item.stableId)
        if (old == null) dao.insertTrack(item.entity())
        else if (refreshSource) {
            // Queue/library actions pass display metadata. Only a fresh provider preview may refresh source fields.
            // A part-only response can fill gaps, but cannot erase previously fetched video metadata.
            val source = if (partialSource) item.copy(title = old.title.ifBlank { item.title },
                artist = old.artist.ifBlank { item.artist }, creatorId = old.creatorId.ifBlank { item.creatorId },
                cover = old.cover.ifBlank { item.cover }, aid = old.aid.takeIf { it > 0 } ?: item.aid,
                durationMs = old.durationMs.takeIf { it > 0 } ?: item.durationMs) else item
            val changed = old.title != source.title || old.artist != source.artist || old.durationMs != source.durationMs || old.cover != source.cover
            dao.updateTrack(old.copy(title = source.title, artist = source.artist, cover = source.cover,
                creatorId = source.creatorId, durationMs = source.durationMs, aid = source.aid, partIndex = source.partIndex,
                sourceRevision = old.sourceRevision + if (changed) 1 else 0))
        }
    }

    suspend fun toggleLike(item: MusicItem) = database.withTransaction {
        save(item)
        if (dao.playlist(LIKES_ID) == null) dao.insertPlaylist(MusicPlaylistEntity(id = LIKES_ID, name = "我喜欢", createdAt = 0))
        if (dao.entries(LIKES_ID).any { it.trackId == item.stableId }) dao.deleteEntry(LIKES_ID, item.stableId)
        else addToPlaylist(LIKES_ID, item)
    }

    suspend fun createPlaylist(name: String): Long {
        require(name.trim().isNotEmpty() && name.trim().length <= 60) { "歌单名称请填写 1–60 个字" }
        return dao.insertPlaylist(MusicPlaylistEntity(name = name.trim()))
    }
    suspend fun renamePlaylist(id: Long, name: String) = database.withTransaction {
        require(id != LIKES_ID && name.trim().isNotEmpty() && name.trim().length <= 60)
        dao.playlist(id)?.let { dao.updatePlaylist(it.copy(name = name.trim(), revision = it.revision + 1)) }
    }
    suspend fun deletePlaylist(id: Long) = database.withTransaction {
        require(id != LIKES_ID) { "默认喜欢歌单不可删除" }
        dao.deletePlaylist(id)
    }
    suspend fun addToPlaylist(id: Long, item: MusicItem) = database.withTransaction {
        save(item)
        require(dao.playlist(id)?.syncMode == "LOCAL") { "歌单不可编辑" }
        val position = (dao.entries(id).maxOfOrNull { it.position } ?: -1) + 1
        dao.insertEntry(MusicPlaylistEntry(id, item.stableId, position))
    }
    suspend fun removeFromPlaylist(id: Long, track: String) = dao.deleteEntry(id, track)

    suspend fun addManyToPlaylist(id: Long, tracks: List<String>) = database.withTransaction {
        if (id == LIKES_ID && dao.playlist(id) == null) dao.insertPlaylist(MusicPlaylistEntity(id = id, name = "我喜欢", createdAt = 0))
        require(dao.playlist(id)?.syncMode == "LOCAL") { "歌单不可编辑" }
        val existing = dao.entries(id)
        val present = existing.mapTo(mutableSetOf()) { it.trackId }
        var position = (existing.maxOfOrNull { it.position } ?: -1) + 1
        tracks.distinct().filterNot(present::contains).forEach { track ->
            if (dao.track(track) != null) dao.insertEntry(MusicPlaylistEntry(id, track, position++))
        }
    }
    suspend fun removeManyFromPlaylist(id: Long, tracks: List<String>) = database.withTransaction {
        require(dao.playlist(id)?.syncMode == "LOCAL") { "歌单不可编辑" }
        tracks.distinct().forEach { dao.deleteEntry(id, it) }
    }
    suspend fun moveInPlaylist(id: Long, track: String, delta: Int) = database.withTransaction {
        require(dao.playlist(id)?.syncMode == "LOCAL") { "歌单不可编辑" }
        val rows = dao.entries(id).filterNot { it.hidden }.toMutableList()
        val from = rows.indexOfFirst { it.trackId == track }
        val target = from + delta
        if (from >= 0 && target in rows.indices) {
            rows.add(target, rows.removeAt(from))
            rows.forEachIndexed { index, entry -> dao.updateEntry(entry.copy(position = index.toLong())) }
        }
    }

    /** Called through MusicResumeRepository's FIFO writer after removing live queue entries. */
    suspend fun deleteTrack(id: String) = database.withTransaction {
        require(id.isNotBlank())
        dao.queue()?.let { row ->
            val queue = MusicQueueCodec.decode(row.payload)
            val remaining = queue.withoutTrack(id)
            if (remaining == null) dao.clearQueue()
            else if (remaining != queue) dao.putQueue(row.copy(payload = MusicQueueCodec.encode(remaining), updatedAt = System.currentTimeMillis()))
        }
        dao.deleteTrackEntries(id)
        dao.deleteTrackListening(id)
        dao.deleteTrack(id)
    }
    companion object { const val LIKES_ID = -1L }
}
