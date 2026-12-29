package com.tingxia.app.music.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.*
import androidx.media3.datasource.cache.*
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.ResolvedMusicAudio
import com.tingxia.app.player.cancellableIo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@androidx.annotation.OptIn(UnstableApi::class)
class MusicAudioStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs = context.getSharedPreferences("music_audio", Context.MODE_PRIVATE)
    private val evictor = MusicCacheEvictor(prefs.getLong("limit", 512_000_000))
    val downloadDirectory = File(context.filesDir, "music-downloads")
    val cache by lazy { SimpleCache(File(context.cacheDir, "music-audio"), evictor, StandaloneDatabaseProvider(context)) }
    val limit get() = evictor.limit
    fun key(item: MusicItem, quality: String) = "${item.stableId}#$quality"
    fun fileName(item: MusicItem, quality: String) = MessageDigest.getInstance("SHA-256")
        .digest(key(item, quality).toByteArray()).joinToString("") { "%02x".format(it) }
    suspend fun setLimit(bytes: Long) = withContext(Dispatchers.IO) {
        require(bytes in limits)
        check(prefs.edit().putLong("limit", bytes).commit()); evictor.limit = bytes
        synchronized(cache) { evictor.trim(cache) }
    }
    suspend fun usedBytes() = withContext(Dispatchers.IO) { cache.cacheSpace }
    suspend fun clear() = withContext(Dispatchers.IO) {
        cache.keys.toList().forEach(cache::removeResource)
        synchronized(prefs) { check(prefs.edit().remove("sources").commit()) }
    }
    fun downloaded(item: MusicItem, quality: String): File? {
        val path = prefs.getString("file:${key(item, quality)}", null) ?: return null
        return safeDownload(path)?.takeIf { it.isFile && it.length() > 0 }
    }
    fun safeDownload(name: String): File? = runCatching {
        File(downloadDirectory, name).takeIf { it.canonicalFile.parentFile == downloadDirectory.canonicalFile }
    }.getOrNull()
    fun register(item: MusicItem, quality: String, file: File?) {
        val editor = prefs.edit()
        if (file == null) editor.remove("file:${key(item, quality)}")
        else { require(safeDownload(file.name) == file); editor.putString("file:${key(item, quality)}", file.name) }
        check(editor.commit())
    }
    suspend fun cached(item: MusicItem, quality: String): ResolvedMusicAudio? = withContext(Dispatchers.IO) {
        val key = key(item, quality)
        val metadata = cache.getContentMetadata(key)
        val length = ContentMetadata.getContentLength(metadata)
        if (length <= 0 || !cache.isCached(key, 0, length)) return@withContext null
        val raw = metadata.get(SOURCE_METADATA, "")?.takeIf { it.isNotEmpty() }?.let {
            runCatching { JSONObject(it) }.getOrNull()
        } ?: synchronized(prefs) {
            // Pre-upgrade entries move into Media3 metadata when replayed.
            runCatching { JSONObject(prefs.getString("sources", "{}")!!).optJSONObject(key) }.getOrNull()
        } ?: return@withContext null
        val url = raw.optString("url").takeIf { it.isNotBlank() } ?: return@withContext null
        val headers = raw.optJSONObject("headers")?.let { json -> json.keys().asSequence().associateWith { json.getString(it) } }.orEmpty()
        ResolvedMusicAudio(url, null, headers, requestedQuality = quality)
    }
    fun remember(item: MusicItem, audio: ResolvedMusicAudio) {
        if (!cacheable(audio)) return
        val key = key(item, audio.requestedQuality ?: "standard")
        val source = JSONObject().put("url", audio.url).put("headers", JSONObject(audio.headers)).toString()
        // Evict the lookup data with its audio, independently of how many other songs were played.
        try {
            if (cache.getContentMetadata(key).get(SOURCE_METADATA, "") != source) {
                cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(SOURCE_METADATA, source))
            }
        } catch (_: Cache.CacheException) {
            // A failed cache write must not stop streaming.
        }
    }
    fun evict(item: MusicItem, quality: String? = null) {
        if (quality != null) {
            val targetKey = key(item, quality)
            runCatching { cache.removeResource(targetKey) }
            synchronized(prefs) {
                val all = runCatching { JSONObject(prefs.getString("sources", "{}")!!) }.getOrDefault(JSONObject())
                if (all.remove(targetKey) != null) {
                    prefs.edit().putString("sources", all.toString()).apply()
                }
            }
        } else {
            val prefix = "${item.stableId}#"
            runCatching {
                cache.keys.filter { it.startsWith(prefix) }.forEach { runCatching { cache.removeResource(it) } }
            }
            synchronized(prefs) {
                val all = runCatching { JSONObject(prefs.getString("sources", "{}")!!) }.getOrDefault(JSONObject())
                val toRemove = all.keys().asSequence().filter { it.startsWith(prefix) }.toList()
                if (toRemove.isNotEmpty()) {
                    toRemove.forEach(all::remove)
                    prefs.edit().putString("sources", all.toString()).apply()
                }
            }
        }
    }
    fun cacheable(audio: ResolvedMusicAudio) = Uri.parse(audio.url).scheme in listOf("http", "https") && Util.inferContentType(Uri.parse(audio.url)) == C.CONTENT_TYPE_OTHER
    fun factory(audio: ResolvedMusicAudio, transferListener: TransferListener? = null): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(com.tingxia.app.music.provider.MusicHttp.USER_AGENT)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(audio.headers)
            .apply { if (transferListener != null) setTransferListener(transferListener) }
        val upstream = DefaultDataSource.Factory(context, http)
        return if (cacheable(audio)) CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR) else upstream
    }
    suspend fun prefetch(item: MusicItem, audio: ResolvedMusicAudio) = withContext(Dispatchers.IO) {
        if (!cacheable(audio)) return@withContext
        remember(item, audio)
        val source = (factory(audio) as CacheDataSource.Factory).createDataSource()
        val spec = DataSpec.Builder().setUri(audio.url).setKey(key(item, audio.requestedQuality ?: "standard")).build()
        val writer = CacheWriter(source, spec, null, null)
        try {
            cancellableIo(cancel = writer::cancel) { writer.cache() }
        } finally {
            runCatching { source.close() }
        }
    }
    companion object {
        private const val SOURCE_METADATA = "custom_tingxia_source"
        val limits = listOf(256_000_000L, 512_000_000L, 1_000_000_000L, 2_000_000_000L, 4_000_000_000L)
    }
}
