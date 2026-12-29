package com.tingxia.app.music.download

import android.content.Context
import android.util.AtomicFile
import androidx.work.*
import com.tingxia.app.music.data.MusicDao
import com.tingxia.app.music.data.entity
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.*
import com.tingxia.app.music.provider.MusicPluginRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class MusicDownloadState { Queued, Running, Paused, Failed, Completed }
data class MusicDownloadTask(val key: String, val song: MusicItem, val quality: String,
    val state: MusicDownloadState = MusicDownloadState.Queued, val bytes: Long = 0, val total: Long? = null,
    val file: String? = null, val error: String? = null, val etag: String? = null)

@Singleton
class MusicDownloadRepository @Inject constructor(@ApplicationContext private val context: Context,
    val audio: MusicAudioStore, private val plugins: MusicPluginRepository, private val dao: MusicDao,
    private val metadata: com.tingxia.app.music.lyrics.MusicMetadataRepository? = null,
) {
    private val prefs = context.getSharedPreferences("music_download_settings", Context.MODE_PRIVATE)
    private val file = AtomicFile(File(context.filesDir, "music-downloads.json"))
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val runner = Mutex()
    private val keyLocks = ConcurrentHashMap<String, Mutex>()
    private val mutableTasks = MutableStateFlow<List<MusicDownloadTask>>(emptyList())
    val tasks = mutableTasks.asStateFlow()
    val quality = MutableStateFlow(prefs.getString("quality", "super") ?: "super")
    val wifiOnly = MutableStateFlow(prefs.getBoolean("wifiOnly", true))
    private var started = false
    @Volatile private var activeCall: Pair<String, Call>? = null
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()

    private fun keyLock(key: String): Mutex = keyLocks.computeIfAbsent(key) { Mutex() }

    /** Called when the app returns to foreground so FGS-deferred or backed-off queued music downloads resume promptly. */
    fun kickPendingIfNeeded() {
        appScope.launch {
            runCatching {
                start()
                if (tasks.value.any { it.state == MusicDownloadState.Queued }) {
                    schedule(ExistingWorkPolicy.KEEP)
                }
            }
        }
    }
    suspend fun start() = withContext(Dispatchers.IO) { lock.withLock {
        if (started) return@withLock
        val list = runCatching {
            JSONArray(file.readFully().decodeToString()).let { rows -> (0 until rows.length()).mapNotNull { i ->
                runCatching {
                    val raw = rows.getJSONObject(i)
                    val song = MusicResumeCodec.decode(raw.getString("song")).item.also(MusicIdentity::validate)
                    val quality = raw.getString("quality").also { require(MusicQuality.fromKey(it) != null) }
                    val path = raw.optString("file").takeIf { it.isNotBlank() }
                    val stored = MusicDownloadState.valueOf(raw.getString("state"))
                    val existing = path?.let(audio::safeDownload)?.takeIf { it.isFile && it.length() > 0 }
                    val state = when { stored == MusicDownloadState.Running -> MusicDownloadState.Queued
                        stored == MusicDownloadState.Completed && existing == null -> MusicDownloadState.Failed
                        else -> stored }
                    if (state == MusicDownloadState.Completed) audio.register(song, quality, existing)
                    MusicDownloadTask(audio.key(song, quality), song, quality, state, raw.optLong("bytes"),
                        raw.optLong("total").takeIf { it > 0 }, path,
                        if (stored == MusicDownloadState.Completed && existing == null) "下载文件已丢失，可重新下载" else raw.optString("error").takeIf { it.isNotBlank() },
                        raw.optString("etag").takeIf { it.isNotBlank() })
                }.getOrNull()
            } }
        }.getOrDefault(emptyList())
        mutableTasks.value = list.distinctBy { it.key }.take(1000); started = true
    } }
    suspend fun enqueue(songs: List<MusicItem>, requested: String = quality.value, scheduleWork: Boolean = true) {
        start(); require(MusicQuality.fromKey(requested) != null)
        require(songs.size <= 1000); songs.forEach(MusicIdentity::validate)
        val unique = songs.distinctBy { it.stableId }
        withContext(Dispatchers.IO) { lock.withLock {
            val rows = tasks.value.associateBy { it.key }.toMutableMap()
            unique.forEach { song ->
                val key = audio.key(song, requested)
                val existing = rows[key]
                if (existing?.state != MusicDownloadState.Completed || audio.downloaded(song, requested) == null)
                    rows[key] = existing?.copy(state = MusicDownloadState.Queued, error = null) ?: MusicDownloadTask(key, song, requested)
            }
            require(rows.size <= 1000) { "下载记录已达上限，请先清理" }
            val next = rows.values.toList()
            dao.saveDownloadTracks({ unique.map { metadata?.forLibrary(it) ?: it.entity() } }) { persist(next) }
            mutableTasks.value = next
        } }
        if (scheduleWork) schedule()
    }
    suspend fun pause(key: String? = null) {
        start()
        mutate { rows -> rows.map { if ((key == null || it.key == key) && it.state in listOf(MusicDownloadState.Queued, MusicDownloadState.Running)) it.copy(state = MusicDownloadState.Paused) else it } }
        activeCall?.takeIf { key == null || it.first == key }?.second?.cancel()
    }
    suspend fun resume(key: String? = null, scheduleWork: Boolean = true) {
        start()
        mutate { rows -> rows.map { if ((key == null || it.key == key) && it.state in listOf(MusicDownloadState.Paused, MusicDownloadState.Failed)) it.copy(state = MusicDownloadState.Queued, error = null) else it } }
        if (scheduleWork) schedule()
    }
    suspend fun remove(key: String) {
        pause(key)
        val row = tasks.value.firstOrNull { it.key == key } ?: return
        // The worker releases a partial file before deletion; a paused task cannot complete.
        keyLock(key).withLock {
            row.file?.let(audio::safeDownload)?.delete()
            File(audio.downloadDirectory, "${audio.fileName(row.song, row.quality)}.part").delete()
            audio.register(row.song, row.quality, null)
            mutate { rows -> rows.filterNot { it.key == key } }
        }
    }
    suspend fun setQuality(value: String) = withContext(Dispatchers.IO) {
        require(MusicQuality.fromKey(value) != null); check(prefs.edit().putString("quality", value).commit()); quality.value = value
    }
    suspend fun setWifiOnly(value: Boolean) = withContext(Dispatchers.IO) {
        check(prefs.edit().putBoolean("wifiOnly", value).commit()); wifiOnly.value = value
        if (tasks.value.any { it.state in listOf(MusicDownloadState.Queued, MusicDownloadState.Running) }) schedule(ExistingWorkPolicy.REPLACE)
    }
    private fun schedule(policy: ExistingWorkPolicy = ExistingWorkPolicy.APPEND_OR_REPLACE) {
        val constraints = Constraints.Builder().setRequiredNetworkType(if (wifiOnly.value) NetworkType.UNMETERED else NetworkType.CONNECTED).build()
        val request = OneTimeWorkRequestBuilder<MusicDownloadWorker>().setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, policy, request)
    }
    suspend fun runQueue(foreground: suspend (MusicDownloadTask) -> Unit) = runner.withLock {
        start()
        // Cancellation from a changed network constraint can leave an in-memory running row.
        mutate { rows -> rows.map { if (it.state == MusicDownloadState.Running) it.copy(state = MusicDownloadState.Queued) else it } }
        while (true) {
            currentCoroutineContext().ensureActive()
            var claimed: MusicDownloadTask? = null
            // Claim under the same lock as pause, so a paused row cannot be set running by an older snapshot.
            mutate { rows -> rows.map { row ->
                if (claimed == null && row.state == MusicDownloadState.Queued)
                    row.copy(state = MusicDownloadState.Running, error = null).also { claimed = it }
                else row
            } }
            val next = claimed ?: break
            try {
                foreground(next)
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    update(next.key) { if (it.state == MusicDownloadState.Running) it.copy(state = MusicDownloadState.Queued) else it }
                }
                throw cancelled
            } catch (error: Exception) {
                // ForegroundServiceStartNotAllowedException / IllegalStateException on Android 12+
                // must leave the row Queued and propagate to WorkManager for Result.retry() instead
                // of marking the whole remaining queue Failed.
                withContext(NonCancellable) {
                    update(next.key) {
                        if (it.state == MusicDownloadState.Running) {
                            it.copy(state = MusicDownloadState.Queued, error = "等待系统允许后台下载，打开应用后会自动继续")
                        } else {
                            it
                        }
                    }
                }
                throw error
            }
            try {
                var failures = 0
                while (true) {
                    try { transfer(next.key); break }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: IOException) {
                        if (tasks.value.firstOrNull { it.key == next.key }?.state != MusicDownloadState.Running) break
                        if (++failures >= 3 || error is MusicException) throw error
                        delay(1000L * failures)
                    }
                }
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) { update(next.key) { if (it.state == MusicDownloadState.Running) it.copy(state = MusicDownloadState.Queued) else it } }
                throw cancelled
            } catch (error: Exception) {
                update(next.key) { if (it.state == MusicDownloadState.Running) it.copy(state = MusicDownloadState.Failed,
                    error = if (error is MusicException) error.message else "下载失败，请检查网络或音源后重试") else it }
            } finally { activeCall = null }
        }
    }
    private suspend fun transfer(key: String) = withContext(Dispatchers.IO) {
        val row = tasks.value.firstOrNull { it.key == key } ?: return@withContext
        if (row.state != MusicDownloadState.Running) return@withContext
        val source = plugins.resolve(row.song, row.quality)
        if (!audio.cacheable(source)) throw MusicException(MusicFailure.UNAVAILABLE, "此来源返回流媒体，暂不支持保存为音乐文件")
        check(audio.downloadDirectory.exists() || audio.downloadDirectory.mkdirs())
        if (audio.downloadDirectory.usableSpace < 64L * 1024 * 1024) throw MusicException(MusicFailure.UNAVAILABLE, "存储空间不足，请清理后重试")
        val baseName = audio.fileName(row.song, row.quality)
        val part = File(audio.downloadDirectory, "$baseName.part")
        var target: File? = null
        keyLock(key).withLock {
            val currentRow = tasks.value.firstOrNull { it.key == key } ?: return@withLock
            if (currentRow.state != MusicDownloadState.Running) return@withLock
            val existing = part.length()
            val request = Request.Builder().url(source.url).headers(Headers.headersOf())
                .apply { source.headers.forEach { (name, value) -> header(name, value) } }
                .header("Accept-Encoding", "identity").apply {
                    if (existing > 0) { header("Range", "bytes=$existing-"); currentRow.etag?.let { header("If-Range", it) } }
                }.build()
            val call = client.newCall(request); activeCall = key to call
            if (tasks.value.firstOrNull { it.key == key }?.state != MusicDownloadState.Running) { call.cancel(); return@withLock }
            var contentType: String? = null
            call.useCancellable { response ->
                if (response.code == 416) { part.delete(); update(key) { it.copy(bytes = 0, total = null, etag = null) }; throw IOException("range expired") }
                if (!response.isSuccessful) throw IOException("media response ${response.code}")
                val range = response.header("Content-Range")
                val append = response.code == 206
                val etag = response.header("ETag")
                val total = if (append) range?.substringAfter('/')?.toLongOrNull() else response.body?.contentLength()?.takeIf { it > 0 }
                if (append && (range?.substringAfter("bytes ")?.substringBefore('-')?.toLongOrNull() != existing ||
                        (currentRow.total != null && total != null && currentRow.total != total) ||
                        (currentRow.etag != null && etag != null && currentRow.etag != etag))) {
                    part.delete(); update(key) { it.copy(bytes = 0, total = null, etag = null) }; throw IOException("media changed")
                }
                contentType = response.header("Content-Type")?.substringBefore(';')
                if (contentType?.contains("text") == true || contentType?.contains("json") == true || contentType?.contains("mpegurl") == true) throw MusicException(MusicFailure.UNAVAILABLE, "音源未返回可下载的音频文件")
                update(key) { it.copy(total = total, bytes = if (append) existing else 0, etag = etag) }
                var written = if (append) existing else 0L
                var at = 0L
                val body = response.body ?: throw IOException("empty media")
                // FileOutputStream's append mode is required for a valid range response.
                body.byteStream().use { input -> java.io.FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        if (tasks.value.firstOrNull { it.key == key }?.state != MusicDownloadState.Running) throw IOException("download paused")
                        val count = input.read(buffer); if (count < 0) break
                        output.write(buffer, 0, count); written += count
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - at > 500) {
                            at = now
                            mutableTasks.update { rows -> rows.map { if (it.key == key) it.copy(bytes = written) else it } }
                            if (audio.downloadDirectory.usableSpace < 32L * 1024 * 1024) throw MusicException(MusicFailure.UNAVAILABLE, "存储空间不足，请清理后重试")
                        }
                    }
                    output.fd.sync()
                } }
                if (written == 0L || (total != null && written != total)) throw IOException("incomplete media")
            }
            ensureActive()
            val extension = when (contentType) { "audio/flac", "audio/x-flac" -> "flac"; "audio/mp4", "audio/x-m4a" -> "m4a"; "audio/wav", "audio/x-wav" -> "wav"; else ->
                android.net.Uri.parse(source.url).lastPathSegment?.substringAfterLast('.')?.lowercase()?.takeIf { it in AUDIO_EXTENSIONS } ?: "mp3" }
            val resolvedTarget = File(audio.downloadDirectory, "$baseName.$extension")
            // Once stopped, the partial must remain partial even if the network finished concurrently.
            lock.withLock {
                val latest = tasks.value.firstOrNull { it.key == key }
                if (latest?.state != MusicDownloadState.Running) return@withLock
                val previousFile = latest.file
                java.nio.file.Files.move(part.toPath(), resolvedTarget.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                if (previousFile != null && previousFile != resolvedTarget.name) {
                    audio.safeDownload(previousFile)?.delete()
                }
                for (ext in AUDIO_EXTENSIONS) {
                    if (ext != extension) {
                        val stale = File(audio.downloadDirectory, "$baseName.$ext")
                        if (stale.isFile) stale.delete()
                    }
                }
                audio.register(row.song, row.quality, resolvedTarget)
                mutableTasks.update { rows -> rows.map { if (it.key == key) it.copy(state = MusicDownloadState.Completed, bytes = resolvedTarget.length(), total = resolvedTarget.length(), file = resolvedTarget.name, error = null) else it } }
                persist()
                target = resolvedTarget
            }
        }
        val completedFile = target ?: return@withContext
        // Audio is playable before optional tag fetching starts.
        try {
            val lyric = withTimeoutOrNull(10_000) { plugins.lyric(row.song) }
            val cover = withTimeoutOrNull(10_000) { row.song.cover.takeIf { it.startsWith("https://") }?.let { url ->
                client.newCall(Request.Builder().url(url).build()).useCancellable { response ->
                    if (!response.isSuccessful) return@useCancellable null
                    val body = response.body ?: return@useCancellable null
                    if (body.contentLength() > MAX_COVER_BYTES) return@useCancellable null
                    body.byteStream().use { input -> readBoundedBytes(input, MAX_COVER_BYTES) }
                }
            } }
            val album = runCatching { MusicPluginRepository.toPlugin(row.song).album }.getOrDefault("")
            keyLock(key).withLock {
                if (tasks.value.firstOrNull { it.key == key }?.state != MusicDownloadState.Completed || !completedFile.isFile) {
                    return@withLock
                }
                SongTags.write(completedFile, row.song.title, row.song.artist, album, cover, lyric)
                update(key) { if (it.state == MusicDownloadState.Completed) it.copy(bytes = completedFile.length(), total = completedFile.length()) else it }
            }
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { /* Audio remains playable. */ }
    }
    /** Cancellation must close the socket even while execute or a response-body read is blocking. */
    private suspend fun <T> Call.useCancellable(block: suspend (Response) -> T): T = coroutineScope {
        val call = this@useCancellable
        val cancellation = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try { call.execute().use { block(it) } } finally { cancellation.cancel() }
    }
    private suspend fun update(key: String, block: (MusicDownloadTask) -> MusicDownloadTask) = mutate { rows -> rows.map { if (it.key == key) block(it) else it } }
    private suspend fun mutate(block: (List<MusicDownloadTask>) -> List<MusicDownloadTask>) = withContext(Dispatchers.IO) { lock.withLock {
        val next = block(mutableTasks.value)
        persist(next)
        mutableTasks.value = next
    } }
    private fun persist(rows: List<MusicDownloadTask> = tasks.value) {
        val json = JSONArray(rows.map { row -> JSONObject().apply {
            put("song", MusicResumeCodec.encode(MusicResumeSnapshot(row.song, 0))); put("quality", row.quality)
            put("state", row.state.name); put("bytes", row.bytes); put("total", row.total); put("file", row.file); put("error", row.error); put("etag", row.etag)
        } })
        val output = file.startWrite()
        try { output.write(json.toString().toByteArray()); file.finishWrite(output) } catch (error: Exception) { file.failWrite(output); throw error }
    }
    companion object {
        const val WORK = "music-offline-downloads"
        private const val MAX_COVER_BYTES = 8 * 1024 * 1024
        private val AUDIO_EXTENSIONS = listOf("mp3", "flac", "m4a", "ogg", "wav", "aac")
    }
}

internal fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        if (total > maxBytes) return null
        out.write(buffer, 0, count)
    }
    return out.toByteArray().takeIf { it.isNotEmpty() }
}
