package com.tingxia.app.music.files

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.data.MusicLibraryRepository
import com.tingxia.app.music.model.*
import com.tingxia.app.music.lyrics.LrcParser
import com.tingxia.app.music.playback.MusicResumeCodec
import com.tingxia.app.music.playback.MusicResumeSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class SharedMusicTrack(val item: MusicItem, val lyrics: String? = null, val offset: Long = 0)
data class SharedMusicPlaylist(val name: String, val cover: String? = null, val tracks: List<SharedMusicTrack>)

object MusicPlaylistTransferCodec {
    const val MAX_BYTES = 16 * 1024 * 1024
    fun encode(document: SharedMusicPlaylist): String {
        validate(document)
        return JSONObject().put("format", "tingxia-playlist").put("version", 1).put("name", document.name).put("cover", document.cover)
            .put("tracks", JSONArray(document.tracks.map { track -> JSONObject()
                .put("song", JSONObject(MusicResumeCodec.encode(MusicResumeSnapshot(track.item.copy(cover = track.item.cover.takeIf { it.startsWith("https://") }.orEmpty()), 0))))
                .put("lyrics", track.lyrics).put("offset", track.offset) })).toString().also { require(it.toByteArray().size <= MAX_BYTES) { "歌单文件过大" } }
    }
    fun decode(value: String): SharedMusicPlaylist {
        require(value.toByteArray().size <= MAX_BYTES) { "歌单文件过大" }
        val root = JSONObject(value)
        require(root.getString("format") == "tingxia-playlist" && root.getInt("version") == 1) { "请选择听匣导出的歌单文件" }
        val rows = root.getJSONArray("tracks"); require(rows.length() in 1..1000) { "歌单应包含 1–1000 首歌曲" }
        return SharedMusicPlaylist(root.getString("name"), root.optString("cover").takeIf { it.isNotBlank() && it != "null" },
            (0 until rows.length()).map { i -> rows.getJSONObject(i).let { raw ->
                SharedMusicTrack(MusicResumeCodec.decode(raw.getJSONObject("song").toString()).item,
                    raw.optString("lyrics").takeIf { it.isNotBlank() && it != "null" }, raw.optLong("offset"))
            } }).also(::validate)
    }
    private fun validate(document: SharedMusicPlaylist) {
        require(document.name.isNotBlank() && document.name.length <= 60)
        require(document.cover == null || com.tingxia.app.music.provider.MusicMetadataProvider.safeCoverUrl(document.cover))
        require(document.tracks.size in 1..1000 && document.tracks.map { it.item.stableId }.distinct().size == document.tracks.size)
        document.tracks.forEach { track ->
            MusicIdentity.validate(track.item); require(track.item.title.isNotBlank() && track.item.title.length <= 512 && track.item.artist.length <= 512)
            require(track.offset in -LrcParser.MAX_OFFSET..LrcParser.MAX_OFFSET); track.lyrics?.let(LrcParser::parse)
        }
    }
}

@Singleton
class MusicPlaylistTransfer @Inject constructor(@ApplicationContext private val context: Context,
    private val database: TingXiaDatabase, private val library: MusicLibraryRepository) {
    suspend fun document(id: Long): String = withContext(Dispatchers.IO) {
        database.withTransaction {
            val playlist = database.musicDao().playlist(id) ?: error("歌单已移除")
            MusicPlaylistTransferCodec.encode(SharedMusicPlaylist(playlist.name, playlist.customCover,
                database.musicDao().tracks(id).map { SharedMusicTrack(it.item(), it.lyrics.takeIf { _ -> it.manualLyrics }, it.lyricOffsetMs) }))
        }
    }
    suspend fun export(id: Long, uri: Uri) = withContext(Dispatchers.IO) {
        val value = document(id)
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(value.toByteArray()) } ?: error("无法写入歌单文件")
    }
    suspend fun share(id: Long): Uri = withContext(Dispatchers.IO) {
        val value = document(id)
        val directory = File(context.cacheDir, "music-shares").apply { check(exists() || mkdirs()) }
        directory.listFiles().orEmpty().filter { it.lastModified() < System.currentTimeMillis() - 24 * 60 * 60 * 1000 }.forEach { it.delete() }
        val file = File(directory, "playlist-${id}-${System.currentTimeMillis()}.json").apply { writeText(value) }
        FileProvider.getUriForFile(context, "${context.packageName}.music-files", file)
    }
    suspend fun import(uri: Uri): Long = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            val output = java.io.ByteArrayOutputStream(); val buffer = ByteArray(16 * 1024)
            while (true) { ensureActive(); val count = input.read(buffer); if (count < 0) break
                require(output.size() + count <= MusicPlaylistTransferCodec.MAX_BYTES) { "歌单文件过大" }; output.write(buffer, 0, count) }
            output.toString("UTF-8")
        } ?: error("无法读取歌单")
        val document = MusicPlaylistTransferCodec.decode(text)
        database.withTransaction {
            val existing = document.tracks.mapNotNull { database.musicDao().track(it.item.stableId)?.id }.toSet()
            val id = library.importPlaylist(document.name, document.tracks.map { it.item })
            library.setPlaylistCover(id, document.cover.orEmpty())
            document.tracks.forEach { track -> database.musicDao().track(track.item.stableId)?.let { row ->
                if (track.lyrics != null && !row.manualLyrics) {
                    database.musicDao().updateTrack(row.copy(lyrics = track.lyrics, lyricSource = "local", manualLyrics = true, lyricOffsetMs = track.offset, metadataRevision = row.metadataRevision + 1))
                } else if (row.id !in existing && track.offset != 0L) {
                    // Automatic lyrics are fetched later; their exported timing still belongs to a new song.
                    database.musicDao().updateTrack(row.copy(lyricOffsetMs = track.offset, metadataRevision = row.metadataRevision + 1))
                }
            } }
            id
        }
    }
}
