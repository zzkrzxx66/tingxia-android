package com.tingxia.app.music.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform

@Entity(
    tableName = "music_tracks",
    indices = [
        Index(value = ["platform", "videoId", "partId"], unique = true),
        Index(value = ["lastPlayedAt"]),
    ],
)
data class MusicTrackEntity(
    @PrimaryKey val id: String,
    val platform: String,
    val videoId: String,
    val partId: String,
    val aid: Long = 0,
    val title: String,
    val artist: String = "",
    val creatorId: String = "",
    val cover: String = "",
    val durationMs: Long = 0,
    val partIndex: Int = 1,
    val customTitle: String? = null,
    val customArtist: String? = null,
    val customCover: String? = null,
    val lyrics: String? = null,
    val lyricSource: String? = null,
    val lyricOffsetMs: Long = 0,
    val manualLyrics: Boolean = false,
    val metadataRevision: Long = 0,
    val lastPlayedAt: Long = 0,
    @ColumnInfo(defaultValue = "1") val autoMatchEnabled: Boolean = true,
    @ColumnInfo(defaultValue = "0") val sourceRevision: Long = 0,
    val matchedCover: String? = null,
    val coverSource: String? = null,
    val pluginData: String? = null,
) {
    val displayTitle get() = customTitle?.takeIf { it.isNotBlank() } ?: title
    val displayArtist get() = customArtist?.takeIf { it.isNotBlank() } ?: artist
    val displayCover get() = customCover?.takeIf { it.isNotBlank() } ?: matchedCover?.takeIf { it.isNotBlank() } ?: cover
    fun item() = MusicItem(MusicPlatform.valueOf(platform), videoId, partId, aid, displayTitle, displayArtist, creatorId, displayCover, durationMs, partIndex, pluginData)
}

fun MusicItem.entity() = MusicTrackEntity(stableId, platform.name, videoId, partId, aid, title, artist, creatorId, cover, durationMs, partIndex, pluginData = pluginData)

@Entity(tableName = "music_playlists", indices = [Index(value = ["accountId", "remoteFolderId"], unique = true)])
data class MusicPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val customCover: String? = null,
    @ColumnInfo(defaultValue = "0") val sortOrder: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val revision: Long = 0,
    val accountId: String? = null,
    val remoteFolderId: Long? = null,
    val syncMode: String = "LOCAL", // LOCAL, FOLLOW, TWO_WAY
    val syncStatus: String = "IDLE",
    val lastSyncedAt: Long = 0,
    val syncError: String? = null,
    val baselineReady: Boolean = false,
    val paused: Boolean = false,
    val remoteCollection: String? = null,
    @ColumnInfo(defaultValue = "'[]'") val remoteSeen: String = "[]",
)

@Entity(tableName = "music_playlist_entries", primaryKeys = ["playlistId", "trackId"], indices = [Index("trackId")], foreignKeys = [
    ForeignKey(entity = MusicPlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = MusicTrackEntity::class, parentColumns = ["id"], childColumns = ["trackId"], onDelete = ForeignKey.RESTRICT),
])
data class MusicPlaylistEntry(val playlistId: Long, val trackId: String, val position: Long, val resourceKey: String? = null, val hidden: Boolean = false)

// Dormant v13 schema: retained for upgrades only. No sync/subscribe operations are exposed.
@Entity(tableName = "music_sync_resources", primaryKeys = ["playlistId", "resourceKey"], foreignKeys = [
    ForeignKey(entity = MusicPlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
])
data class MusicSyncResource(
    val playlistId: Long, val resourceKey: String,
    val aid: Long, val bvid: String = "", val title: String = "", val cover: String = "",
    val baselinePresent: Boolean = false, val desiredPresent: Boolean = true,
    val pendingIntent: Boolean = false, val revision: Long = 0,
    val playable: Boolean = true,
)

@Entity(tableName = "music_sync_operations", indices = [Index("playlistId")], foreignKeys = [
    ForeignKey(entity = MusicPlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
])
data class MusicSyncOperation(@PrimaryKey val id: String, val playlistId: Long, val resourceKey: String, val desiredPresent: Boolean, val intentRevision: Long, val state: String = "PENDING", val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "music_subscriptions")
data class MusicSubscription(@PrimaryKey val creatorId: String, val name: String, val avatar: String, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "music_queue")
data class MusicQueueEntity(@PrimaryKey val id: Int = 1, val payload: String, val updatedAt: Long)

@Entity(tableName = "music_listen_daily", primaryKeys = ["trackId", "dayStartMs"], indices = [Index("dayStartMs")])
data class MusicListenDaily(val trackId: String, val dayStartMs: Long, val listenedMs: Long)
