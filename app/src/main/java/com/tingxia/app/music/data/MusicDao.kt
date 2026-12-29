package com.tingxia.app.music.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

private const val QUEUE_CHUNK_SIZE = 65_536

@Dao
interface MusicDao {
    @Query("SELECT " + MUSIC_SUMMARY_COLUMNS + " FROM music_tracks t ORDER BY t.lastPlayedAt DESC, t.title")
    fun observeSummaries(): Flow<List<MusicTrackSummary>>
    @Query("SELECT " + MUSIC_SUMMARY_COLUMNS + " FROM music_tracks t WHERE t.id IN (:ids)")
    suspend fun summariesByIds(ids: List<String>): List<MusicTrackSummary>
    @Query("SELECT " + MUSIC_SUMMARY_COLUMNS + " FROM music_tracks t INNER JOIN music_playlist_entries e ON e.trackId=t.id WHERE e.playlistId=:id AND e.hidden=0 ORDER BY e.position,t.id")
    fun observePlaylistSummaries(id: Long): Flow<List<MusicTrackSummary>>

    @Query("SELECT * FROM music_tracks ORDER BY lastPlayedAt DESC, title") fun observeRecent(): Flow<List<MusicTrackEntity>>
    @Query("SELECT * FROM music_tracks WHERE id = :id") suspend fun track(id: String): MusicTrackEntity?
    @Query("SELECT * FROM music_tracks WHERE id = :id") fun observeTrack(id: String): Flow<MusicTrackEntity?>
    @Query("SELECT * FROM music_tracks") suspend fun allTracks(): List<MusicTrackEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTrack(track: MusicTrackEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTracks(tracks: List<MusicTrackEntity>)
    @Transaction
    suspend fun saveDownloadTracks(tracks: () -> List<MusicTrackEntity>, persist: () -> Unit) {
        insertTracks(tracks())
        persist()
    }

    @Update suspend fun updateTrack(track: MusicTrackEntity)
    @Update suspend fun updateTracks(tracks: List<MusicTrackEntity>)
    @Query("DELETE FROM music_playlist_entries WHERE trackId=:id") suspend fun deleteTrackEntries(id: String)
    @Query("DELETE FROM music_listen_daily WHERE trackId=:id") suspend fun deleteTrackListening(id: String)
    @Query("DELETE FROM music_tracks WHERE id=:id") suspend fun deleteTrack(id: String)
    @Query("UPDATE music_tracks SET lastPlayedAt = :at WHERE id = :id") suspend fun markPlayed(id: String, at: Long)
    @Query("SELECT * FROM music_playlists ORDER BY sortOrder, createdAt, id") fun observePlaylists(): Flow<List<MusicPlaylistEntity>>
    @Query("SELECT * FROM music_playlists ORDER BY sortOrder, createdAt, id") suspend fun playlists(): List<MusicPlaylistEntity>
    @Query("SELECT * FROM music_playlists WHERE id = :id") suspend fun playlist(id: Long): MusicPlaylistEntity?
    @Query("SELECT * FROM music_playlists WHERE id = :id") fun observePlaylist(id: Long): Flow<MusicPlaylistEntity?>
    @Insert suspend fun insertPlaylist(playlist: MusicPlaylistEntity): Long
    @Update suspend fun updatePlaylist(playlist: MusicPlaylistEntity)
    @Query("DELETE FROM music_playlists WHERE id = :id") suspend fun deletePlaylist(id: Long)
    @Query("SELECT t.* FROM music_tracks t INNER JOIN music_playlist_entries e ON e.trackId=t.id WHERE e.playlistId=:id AND e.hidden=0 ORDER BY e.position, t.id") fun observeTracks(id: Long): Flow<List<MusicTrackEntity>>
    @Query("SELECT t.* FROM music_tracks t INNER JOIN music_playlist_entries e ON e.trackId=t.id WHERE e.playlistId=:id AND e.hidden=0 ORDER BY e.position, t.id") suspend fun tracks(id: Long): List<MusicTrackEntity>
    @Query("SELECT * FROM music_playlist_entries WHERE playlistId=:id ORDER BY position") suspend fun entries(id: Long): List<MusicPlaylistEntry>
    @Query("SELECT * FROM music_playlist_entries ORDER BY playlistId ASC, position ASC") suspend fun allEntries(): List<MusicPlaylistEntry>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertEntry(entry: MusicPlaylistEntry)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertEntries(entries: List<MusicPlaylistEntry>)
    @Update suspend fun updateEntry(entry: MusicPlaylistEntry)
    @Query("DELETE FROM music_playlist_entries WHERE playlistId=:id AND trackId=:trackId") suspend fun deleteEntry(id: Long, trackId: String)
    // Positive keys hold successive JSON fragments. Key zero holds a position override.
    // Bound the SQL projection too, so a legacy oversized row fits in CursorWindow.
    @Query("SELECT id, substr(payload, 1, 65536) AS payload, updatedAt FROM music_queue WHERE id > 0 ORDER BY id")
    suspend fun queueParts(): List<MusicQueueEntity>
    @Query("SELECT substr(payload, :start, 65536) FROM music_queue WHERE id=1")
    suspend fun legacyQueuePart(start: Int): String?
    @Query("SELECT updatedAt FROM music_queue WHERE id=1") suspend fun queueRevision(): Long?
    @Query("SELECT updatedAt FROM music_queue WHERE id=1") fun observeQueueRevision(): Flow<Long?>
    @Query("SELECT payload FROM music_queue WHERE id=0") fun observeQueuePosition(): Flow<String?>
    @Query("SELECT payload FROM music_queue WHERE id=0") suspend fun queuePosition(): String?
    @Insert suspend fun insertQueueParts(parts: List<MusicQueueEntity>)
    @Upsert suspend fun putPositionRow(row: MusicQueueEntity)
    @Query("DELETE FROM music_queue") suspend fun clearQueue()

    @Transaction
    suspend fun queue(): MusicQueueEntity? {
        val parts = queueParts()
        val first = parts.firstOrNull() ?: return null
        val payload = buildString {
            parts.forEach { append(it.payload) }
            if (parts.size == 1 && first.payload.length >= QUEUE_CHUNK_SIZE) {
                var start = QUEUE_CHUNK_SIZE + 1
                while (true) {
                    val more = legacyQueuePart(start).orEmpty()
                    if (more.isEmpty()) break
                    append(more)
                    start += QUEUE_CHUNK_SIZE
                }
            }
        }
        val position = queuePosition()?.toLongOrNull() ?: return first.copy(payload = payload)
        return first.copy(payload = org.json.JSONObject(payload).put("positionMs", position).toString())
    }

    @Transaction
    suspend fun putQueue(queue: MusicQueueEntity) {
        val previous = queueRevision()
        val revision = if (previous != null && previous >= queue.updatedAt) previous + 1 else queue.updatedAt
        val parts = mutableListOf<MusicQueueEntity>()
        var start = 0
        do {
            var end = minOf(start + QUEUE_CHUNK_SIZE, queue.payload.length)
            if (end < queue.payload.length && queue.payload[end].isLowSurrogate()) end--
            parts += MusicQueueEntity(parts.size + 1, queue.payload.substring(start, end), revision)
            start = end
        } while (start < queue.payload.length)
        clearQueue()
        insertQueueParts(parts)
    }

    @Transaction
    suspend fun updateQueuePosition(positionMs: Long) {
        if (queueRevision() != null) putPositionRow(MusicQueueEntity(0, positionMs.coerceAtLeast(0).toString(), System.currentTimeMillis()))
    }

    @Query("SELECT * FROM music_listen_daily") suspend fun listening(): List<MusicListenDaily>
    @Query("SELECT * FROM music_playlist_entries WHERE hidden=0 ORDER BY playlistId, position") fun observeAllPlaylistEntries(): Flow<List<MusicPlaylistEntry>>
    @Query("SELECT COALESCE(SUM(listenedMs),0) FROM music_listen_daily") suspend fun totalListeningMs(): Long
    @Query("SELECT dayStartMs, SUM(listenedMs) AS listenedMs FROM music_listen_daily WHERE dayStartMs >= :since GROUP BY dayStartMs ORDER BY dayStartMs")
    suspend fun dailyListeningSince(since: Long): List<com.tingxia.app.data.db.DailyListening>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertListening(entry: MusicListenDaily)
    @Query("UPDATE music_listen_daily SET listenedMs=listenedMs+:delta WHERE trackId=:id AND dayStartMs=:day") suspend fun addListening(id: String, day: Long, delta: Long)
    @Query("UPDATE music_listen_daily SET listenedMs=MAX(listenedMs,:duration) WHERE trackId=:id AND dayStartMs=:day") suspend fun mergeListening(id: String, day: Long, duration: Long)

    /** A late player tick cannot recreate listening rows after the track has been deleted. */
    @Transaction
    suspend fun recordListening(entry: MusicListenDaily) {
        if (track(entry.trackId) == null) return
        insertListening(entry.copy(listenedMs = 0))
        addListening(entry.trackId, entry.dayStartMs, entry.listenedMs)
    }

    /** Records listening duration for transient online tracks that are not stored in music_tracks. */
    @Transaction
    suspend fun recordTransientListening(entry: MusicListenDaily) {
        insertListening(entry.copy(listenedMs = 0))
        addListening(entry.trackId, entry.dayStartMs, entry.listenedMs)
    }
}
