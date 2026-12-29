package com.tingxia.app.music.data

import androidx.room.withTransaction
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.MusicQueueCodec
import kotlinx.coroutines.flow.*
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
    private val sources: com.tingxia.app.music.provider.MusicSourceRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context? = null,
    private val metadata: com.tingxia.app.music.lyrics.MusicMetadataRepository? = null,
) {
    val tracks = dao.observeSummaries()
    val playlists = dao.observePlaylists()
    val liked = dao.observePlaylistSummaries(LIKES_ID)
    fun playlistTracks(id: Long) = dao.observePlaylistSummaries(id)
    fun playlistEntries() = dao.observeAllPlaylistEntries()
    // Position ticks invalidate the table but need not decode the playlist again.
    val savedQueue = combine(
        dao.observeQueueRevision().distinctUntilChanged().map { revision ->
            if (revision == null) null else dao.queue()?.let { row ->
                runCatching { MusicQueueCodec.decode(row.payload) }.getOrNull()
            }
        },
        dao.observeQueuePosition().distinctUntilChanged(),
    ) { queue, position ->
        position?.toLongOrNull()?.let { queue?.copy(positionMs = it) } ?: queue
    }.flowOn(Dispatchers.IO)
    suspend fun search(query: String, page: Int, source: String) = sources.search(query, page, source)
    suspend fun qualityInfo(item: MusicItem) = sources.plugins.qualityInfo(item)
    fun observeTrack(id: String) = dao.observeTrack(id)

    suspend fun save(item: MusicItem, refreshSource: Boolean = false, partialSource: Boolean = false) = database.withTransaction {
        MusicIdentity.validate(item)
        val old = dao.track(item.stableId)
        if (old == null) dao.insertTrack(metadata?.forLibrary(item) ?: item.entity())
        else if (refreshSource) {
            // Queue/library actions pass display metadata. Only a fresh provider preview may refresh source fields.
            // A part-only response can fill gaps, but cannot erase previously fetched video metadata.
            val source = if (partialSource) item.copy(title = old.title.ifBlank { item.title },
                artist = old.artist.ifBlank { item.artist }, creatorId = old.creatorId.ifBlank { item.creatorId },
                cover = old.cover.ifBlank { item.cover }, aid = old.aid.takeIf { it > 0 } ?: item.aid,
                durationMs = old.durationMs.takeIf { it > 0 } ?: item.durationMs) else item
            val changed = old.title != source.title || old.artist != source.artist || old.durationMs != source.durationMs || old.cover != source.cover || old.pluginData != source.pluginData
            dao.updateTrack(old.copy(title = source.title, artist = source.artist, cover = source.cover,
                creatorId = source.creatorId, durationMs = source.durationMs, aid = source.aid, partIndex = source.partIndex,
                pluginData = source.pluginData,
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
        return dao.insertPlaylist(MusicPlaylistEntity(name = name.trim(), sortOrder = (dao.playlists().maxOfOrNull { it.sortOrder } ?: -1) + 1))
    }

    /** Validate the whole import before committing any song or playlist. */
    suspend fun importPlaylist(name: String, songs: List<MusicItem>): Long = database.withTransaction {
        require(songs.isNotEmpty() && songs.size <= 1000) { "歌单应包含 1–1000 首歌曲" }
        songs.forEach(MusicIdentity::validate)
        val id = createPlaylist(name.trim().ifBlank { "导入的歌单" }.take(60))
        var position = 0L
        songs.distinctBy { it.stableId }.forEach { song ->
            save(song)
            dao.insertEntry(MusicPlaylistEntry(id, song.stableId, position++))
        }
        id
    }

    suspend fun saveSongs(songs: List<MusicItem>) = database.withTransaction {
        require(songs.size <= 1000)
        songs.forEach(MusicIdentity::validate)
        songs.distinctBy { it.stableId }.forEach { save(it) }
    }
    suspend fun renamePlaylist(id: Long, name: String) = database.withTransaction {
        require(id != LIKES_ID && name.trim().isNotEmpty() && name.trim().length <= 60)
        dao.playlist(id)?.let { dao.updatePlaylist(it.copy(name = name.trim(), revision = it.revision + 1)) }
    }
    suspend fun setPlaylistCover(id: Long, url: String) = database.withTransaction {
        require(url.isBlank() || com.tingxia.app.music.provider.MusicMetadataProvider.safeCoverUrl(url)) { "请填写有效的 HTTPS 封面地址" }
        dao.playlist(id)?.let { dao.updatePlaylist(it.copy(customCover = url.trim().takeIf(String::isNotBlank))) }
    }
    suspend fun movePlaylist(id: Long, delta: Int) = database.withTransaction {
        val rows = dao.playlists().filterNot { it.id == LIKES_ID }.toMutableList()
        val from = rows.indexOfFirst { it.id == id }; val to = from + delta
        if (from >= 0 && to in rows.indices) {
            rows.add(to, rows.removeAt(from))
            rows.forEachIndexed { index, row -> dao.updatePlaylist(row.copy(sortOrder = index.toLong())) }
        }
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
    suspend fun deleteTrack(id: String) {
        val removed = database.withTransaction {
            require(id.isNotBlank())
            val track = dao.track(id)
            dao.queue()?.let { row ->
                val queue = MusicQueueCodec.decode(row.payload)
                val remaining = queue.withoutTrack(id)
                if (remaining == null) dao.clearQueue()
                else if (remaining != queue) dao.putQueue(row.copy(payload = MusicQueueCodec.encode(remaining), updatedAt = System.currentTimeMillis()))
            }
            dao.deleteTrackEntries(id)
            dao.deleteTrackListening(id)
            dao.deleteTrack(id)
            track
        }
        if (removed?.platform == MusicPlatform.LOCAL.name) {
            val appContext = context ?: sources.appContext
            if (appContext != null) {
                withContext(Dispatchers.IO) {
                    com.tingxia.app.music.files.MusicLocalFiles.deleteFiles(appContext, removed.videoId)
                }
            }
        }
    }
    companion object { const val LIKES_ID = -1L }
}
