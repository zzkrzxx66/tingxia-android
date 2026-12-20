package com.tingxia.app.music.files

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.data.entity
import com.tingxia.app.music.download.MusicDownloadTask
import com.tingxia.app.music.download.MusicDownloadState
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.MusicAudioStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class MusicLocalImportResult(val imported: Int, val failures: List<String>)

@Singleton
class MusicLocalFiles @Inject constructor(@ApplicationContext private val context: Context,
    private val database: TingXiaDatabase, private val audio: MusicAudioStore) {
    suspend fun import(uris: List<Uri>, progress: (Int, Int, String) -> Unit = { _, _, _ -> }): MusicLocalImportResult = withContext(Dispatchers.IO) {
        require(uris.size in 1..200) { "每次最多导入 200 个音频文件" }
        val directory = File(context.filesDir, "local-music").apply { check(exists() || mkdirs()) }
        val failures = mutableListOf<String>(); var imported = 0
        uris.distinct().forEachIndexed { index, uri ->
            val name = displayName(uri)
            progress(index, uris.size, name)
            val temporary = File.createTempFile("import-", ".part", directory)
            var created: File? = null
            var createdCover: File? = null
            try {
                require(uri.scheme in listOf("content", "file"))
                require(directory.usableSpace >= 64L * 1024 * 1024) { "空间不足" }
                val hash = MessageDigest.getInstance("SHA-256")
                context.contentResolver.openInputStream(uri)?.use { input -> temporary.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024); var bytes = 0L
                    while (true) {
                        ensureActive(); val count = input.read(buffer); if (count < 0) break
                        bytes += count; require(bytes <= 1024L * 1024 * 1024) { "文件超过 1 GB" }
                        hash.update(buffer, 0, count); output.write(buffer, 0, count)
                    }
                    require(bytes > 0); output.fd.sync()
                } } ?: error("无法读取文件")
                val reader = MediaMetadataRetriever()
                val metadata = try {
                    reader.setDataSource(temporary.path)
                    val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                    require(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") { "请选择音频文件" }
                    require(duration > 0) { "不是可播放的音频" }
                    listOf(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE), reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                        reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE), duration.toString()) to reader.embeddedPicture
                } finally { reader.release() }
                val extension = extensionForMime(metadata.first[2], name)
                val id = hash.digest().joinToString("") { "%02x".format(it) }
                val file = File(directory, "$id.$extension")
                if (!file.exists()) { java.nio.file.Files.move(temporary.toPath(), file.toPath()); created = file }
                val cover = metadata.second?.takeIf { it.size <= 8 * 1024 * 1024 }?.let { bytes ->
                    val coverFile = File(directory, "$id.cover")
                    if (!coverFile.exists()) {
                        coverFile.writeBytes(bytes)
                        createdCover = coverFile
                    }
                    Uri.fromFile(coverFile).toString()
                }.orEmpty()
                val song = MusicItem(MusicPlatform.LOCAL, id, extension, title = metadata.first[0]?.takeIf { it.isNotBlank() }?.take(512) ?: name.substringBeforeLast('.').take(512),
                    artist = metadata.first[1].orEmpty().take(512), cover = cover, durationMs = metadata.first[3]!!.toLong())
                MusicIdentity.validate(song)
                val lyric = runCatching { org.jaudiotagger.audio.AudioFileIO.read(file).tag?.getFirst(org.jaudiotagger.tag.FieldKey.LYRICS)
                    ?.takeIf { it.isNotBlank() && it.toByteArray().size <= com.tingxia.app.music.lyrics.LrcParser.MAX_BYTES } }.getOrNull()
                val inserted = database.withTransaction {
                    val dao = database.musicDao()
                    if (dao.track(song.stableId) != null) {
                        false
                    } else {
                        dao.insertTrack(song.entity().copy(lyrics = lyric, lyricSource = if (lyric != null) "local" else null, manualLyrics = lyric != null))
                        true
                    }
                }
                if (inserted) imported++
            } catch (cancel: CancellationException) { created?.delete(); createdCover?.delete(); throw cancel }
            catch (error: Exception) { created?.delete(); createdCover?.delete(); failures += "$name：${error.message?.take(80) ?: "无法导入"}" }
            finally { temporary.delete() }
        }
        progress(uris.size, uris.size, "")
        MusicLocalImportResult(imported, failures)
    }

    suspend fun export(row: MusicDownloadTask, destination: Uri? = null): Uri = withContext(Dispatchers.IO) {
        require(row.state == MusicDownloadState.Completed) { "下载完成后才能导出" }
        val file = row.file?.let(audio::safeDownload)?.takeIf { it.isFile && it.length() > 0 } ?: error("下载文件已丢失")
        val name = exportName(row)
        if (destination != null) {
            context.contentResolver.openOutputStream(destination, "wt")?.use { output -> file.inputStream().use { input -> copy(input, output) } } ?: error("无法写入所选位置")
            return@withContext destination
        }
        check(Build.VERSION.SDK_INT >= 29) { "请选择文件保存位置" }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name); put(MediaStore.Audio.Media.MIME_TYPE, mime(file.extension))
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/TingXia"); put(MediaStore.Audio.Media.IS_PENDING, 1)
            put(MediaStore.Audio.Media.TITLE, row.song.title); put(MediaStore.Audio.Media.ARTIST, row.song.artist)
        }) ?: error("无法创建音乐文件")
        try {
            resolver.openOutputStream(uri, "w")?.use { output -> file.inputStream().use { input -> copy(input, output) } } ?: error("无法写入音乐目录")
            check(resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null) > 0)
            uri
        } catch (error: Throwable) { resolver.delete(uri, null, null); throw error }
    }
    fun exportName(row: MusicDownloadTask) = "${row.song.artist} - ${row.song.title}".trim(' ', '-').replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").take(120) + "." + (row.file?.substringAfterLast('.') ?: "mp3")
    private fun displayName(uri: Uri): String = runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } }.getOrNull()?.take(256) ?: uri.lastPathSegment.orEmpty().substringAfterLast('/').take(256).ifBlank { "音频文件" }
    private suspend fun copy(input: java.io.InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(64 * 1024)
        while (true) { currentCoroutineContext().ensureActive(); val count = input.read(buffer); if (count < 0) break; output.write(buffer, 0, count) }
    }
    companion object {
        private val SHA256_HEX = Regex("[a-f0-9]{64}")

        fun extensionForMime(mimeType: String?, fileName: String): String = when (mimeType?.trim()?.lowercase()) {
            "audio/mpeg" -> "mp3"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/mp4" -> "m4a"
            "audio/ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/raw", "audio/wav", "audio/x-wav" -> "wav"
            "audio/aac", "audio/aac-adts" -> "aac"
            else -> fileName.substringAfterLast('.', "").lowercase().takeIf { it in MusicIdentity.LOCAL_AUDIO_EXTENSIONS }
                ?: error("不支持的音频格式")
        }

        /** Deletes `filesDir/local-music/<videoId>.*` including audio and `<videoId>.cover` for a removed local track. */
        fun deleteFiles(context: Context, videoId: String) {
            if (!SHA256_HEX.matches(videoId)) return
            val directory = File(context.filesDir, "local-music")
            if (!directory.isDirectory) return
            val prefix = "$videoId."
            directory.listFiles().orEmpty()
                .filter { it.isFile && it.name.startsWith(prefix) }
                .forEach { runCatching { it.delete() } }
        }

        fun resolve(context: Context, song: MusicItem): ResolvedMusicAudio {
            MusicIdentity.validate(song); require(song.platform == MusicPlatform.LOCAL)
            val file = File(File(context.filesDir, "local-music"), "${song.videoId}.${song.partId}")
            if (!file.isFile || file.length() == 0L) throw MusicException(MusicFailure.UNAVAILABLE, "本地音频已丢失，请重新导入该文件")
            return ResolvedMusicAudio(Uri.fromFile(file).toString(), mime(song.partId), requestedQuality = "local")
        }
        fun mime(extension: String) = when (extension.lowercase()) { "mp3" -> "audio/mpeg"; "flac" -> "audio/flac"; "m4a" -> "audio/mp4"; "ogg", "opus" -> "audio/ogg"; "wav" -> "audio/wav"; "aac" -> "audio/aac"; else -> "application/octet-stream" }
    }
}
