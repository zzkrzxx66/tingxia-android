package com.tingxia.app.player

import android.content.Context
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import com.tingxia.app.BuildConfig
import com.tingxia.app.data.db.ChapterDao
import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.BookSourceType
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.ximalaya.XimalayaSessionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared ExoPlayer [SimpleCache] for online (fqnovel) audio.
 *
 * Playback and prefetch both read/write through this single cache so a chapter
 * downloaded once is playable offline. LRU eviction caps total size; local
 * SAF files never touch this cache.
 */
@UnstableApi
@Singleton
class CacheManager @Inject constructor(
    @ApplicationContext private val context: Context,
    chapterDao: ChapterDao,
    private val fqPlayInfoResolver: FqPlayInfoResolver,
    private val ximalayaSession: XimalayaSessionManager,
) {
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)
    private val synchronizer = CacheStatusSynchronizer(
        entries = chapterDao::cacheEntries,
        isFullyCached = ::isFullyCached,
        isProtected = { preserveLegacy || it in pinnedKeys },
        update = { entry, cached ->
            chapterDao.updateCachedRecording(
                entry.chapterId, entry.audioBookId, entry.itemId, entry.toneId, cached,
            )
        },
    )

    private val pinPreferences = context.getSharedPreferences("offline_audio", Context.MODE_PRIVATE)
    private val pinnedKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>().apply {
        addAll(pinPreferences.getStringSet("keys", emptySet()).orEmpty())
    }

    @Volatile private var preserveLegacy =
        pinPreferences.getBoolean(KEY_LEGACY_PENDING, false) || File(context.cacheDir, "audio_cache").exists()
    private val legacyMigrationDone = CompletableDeferred<Unit>().apply {
        if (!preserveLegacy) complete(Unit)
    }

    val cache: Cache by lazy {
        val dir = File(context.filesDir, "audio_cache")
        val legacy = File(context.cacheDir, "audio_cache")
        if (!dir.exists() && legacy.exists()) {
            // Persist pending flag before moving files so a crash before pin migration
            // never drops legacy protection on the next launch.
            pinPreferences.edit().putBoolean(KEY_LEGACY_PENDING, true).commit()
            preserveLegacy = true
            if (!legacy.renameTo(dir)) {
                check(legacy.copyRecursively(dir, overwrite = true)) { "无法迁移音频缓存" }
                legacy.deleteRecursively()
            }
        }
        check(dir.exists() || dir.mkdirs()) { "无法创建音频缓存目录" }
        val lru = PinnedCacheEvictor(MAX_CACHE_BYTES) { preserveLegacy || pinnedKeys.contains(it) }
        val evictor = object : CacheEvictor by lru {
            override fun onCacheInitialized() {
                lru.onCacheInitialized()
                refreshRequests.trySend(Unit)
            }

            override fun onSpanAdded(cache: Cache, span: CacheSpan) {
                lru.onSpanAdded(cache, span)
                refreshRequests.trySend(Unit)
            }

            override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
                lru.onSpanRemoved(cache, span)
                refreshRequests.trySend(Unit)
            }
        }
        SimpleCache(
            dir,
            evictor,
            StandaloneDatabaseProvider(context),
        )
    }

    init {
        // Cache callbacks run under SimpleCache's lock. Only signal here; query Room
        // and read the cache later on IO, coalescing bursts of span changes.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            if (preserveLegacy) {
                try {
                    val oldDownloads = chapterDao.cacheEntries().filter { it.isCached }.map { entry ->
                        if (entry.sourceType == XimalayaEndpoints.SOURCE_TYPE) {
                            XimalayaEndpoints.cacheKey(entry.audioBookId, entry.itemId)
                        } else {
                            cacheKeyForChapter(entry.audioBookId, entry.itemId, entry.toneId)
                        }
                    }
                    synchronized(pinnedKeys) {
                        val updated = pinnedKeys.toSet() + oldDownloads
                        check(
                            pinPreferences.edit()
                                .putStringSet("keys", updated)
                                .putBoolean(KEY_LEGACY_PENDING, false)
                                .commit(),
                        ) { "无法迁移下载保护" }
                        pinnedKeys.addAll(oldDownloads)
                    }
                    preserveLegacy = false
                } catch (error: Exception) {
                    Log.w("TingXiaCache", "Keeping legacy downloads protected", error)
                } finally {
                    legacyMigrationDone.complete(Unit)
                }
            }
            for (request in refreshRequests) {
                delay(250)
                try {
                    synchronizeCacheStatus()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.w("TingXiaCache", "Could not reconcile cached chapters", error)
                }
            }
        }
        refreshRequests.trySend(Unit)
    }

    suspend fun awaitLegacyMigration() {
        legacyMigrationDone.await()
    }

    /** Persist protection before writing bytes; Android cache cleanup cannot remove these files. */
    suspend fun pin(key: String) = withContext(Dispatchers.IO) {
        synchronized(pinnedKeys) {
            if (key in pinnedKeys) return@withContext
            val updated = pinnedKeys.toSet() + key
            check(pinPreferences.edit().putStringSet("keys", updated).commit()) { "无法保存下载保护状态" }
            pinnedKeys.add(key)
        }
    }

    private fun unpinAll(keys: Collection<String>) {
        if (keys.isEmpty()) return
        synchronized(pinnedKeys) {
            val targets = keys.filter { it in pinnedKeys }
            if (targets.isEmpty()) return
            val updated = pinnedKeys.toSet() - targets.toSet()
            check(pinPreferences.edit().putStringSet("keys", updated).commit()) { "无法清除下载保护状态" }
            pinnedKeys.removeAll(targets.toSet())
        }
    }

    fun upstreamHttpDataSourceFactory(
        connectTimeoutMs: Int = DefaultHttpDataSource.DEFAULT_CONNECT_TIMEOUT_MILLIS,
        readTimeoutMs: Int = DefaultHttpDataSource.DEFAULT_READ_TIMEOUT_MILLIS,
    ): DataSource.Factory {
        val baseFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(connectTimeoutMs)
            .setReadTimeoutMs(readTimeoutMs)
        val token = BuildConfig.FQ_API_TOKEN.trim()
        val baseUrl = BuildConfig.FQ_BASE_URL.trim()
        if (token.isEmpty() || baseUrl.isEmpty()) return baseFactory
        return DataSource.Factory {
            SameOriginApiKeyDataSource(
                delegate = baseFactory.createDataSource(),
                baseUrl = baseUrl,
                apiToken = token,
            )
        }
    }

    /** Upstream data-source factory supporting lazy `fqnovel://` (in-app CENC decryption), lazy `ximalaya://`, and plain HTTP streams. */
    fun upstreamBookDataSourceFactory(
        connectTimeoutMs: Int = DefaultHttpDataSource.DEFAULT_CONNECT_TIMEOUT_MILLIS,
        readTimeoutMs: Int = DefaultHttpDataSource.DEFAULT_READ_TIMEOUT_MILLIS,
    ): androidx.media3.datasource.DataSource.Factory {
        val ximalayaFactory = XimalayaBookDataSource.Factory(
            defaultUpstreamFactory = upstreamHttpDataSourceFactory(connectTimeoutMs, readTimeoutMs),
            ximalayaSession = ximalayaSession,
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs,
        )
        return FqNovelBookDataSource.Factory(
            fallbackUpstreamFactory = ximalayaFactory,
            playInfoResolver = fqPlayInfoResolver,
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs,
        )
    }

    /**
     * Lightweight [DataSource.Factory] wrapper that defers [SimpleCache] creation and legacy cache
     * directory migration until the first [DataSource.Factory.createDataSource] call on a
     * background IO/loader thread instead of blocking [PlaybackService.onCreate] on the main thread.
     */
    fun cacheDataSourceFactory(): DataSource.Factory {
        val upstream = upstreamBookDataSourceFactory()
        val delegate by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        }
        return DataSource.Factory { delegate.createDataSource() }
    }

    fun cacheKeyForChapter(
        bookRemoteAudioBookId: String,
        remoteItemId: String,
        toneId: String? = com.tingxia.app.data.remote.FqEndpoints.DEFAULT_TONE,
    ): String = com.tingxia.app.data.remote.FqEndpoints.cacheKey(bookRemoteAudioBookId, remoteItemId, toneId)

    fun cacheKeyForBookChapter(book: Book, remoteItemId: String): String =
        if (book.sourceType == BookSourceType.XIMALAYA) {
            XimalayaEndpoints.cacheKey(book.remoteAudioBookId.orEmpty(), remoteItemId)
        } else {
            cacheKeyForChapter(book.remoteAudioBookId.orEmpty(), remoteItemId, book.remoteToneId)
        }

    /** True when every byte of [key] is already cached. */
    fun isFullyCached(key: String): Boolean {
        return try {
            val meta = cache.getContentMetadata(key)
            val length = meta.get(
                androidx.media3.datasource.cache.ContentMetadata.KEY_CONTENT_LENGTH,
                Long.MIN_VALUE,
            )
            if (length <= 0L) return false
            cache.getCachedBytes(key, 0, length) >= length
        } catch (_: Exception) {
            false
        }
    }

    /** Sum of all cached bytes, in the app's cache directory. */
    suspend fun cachedBytes(): Long = withContext(Dispatchers.IO) {
        cache.cacheSpace
    }

    fun protectedKeys(): Set<String> = pinnedKeys.toSet()

    suspend fun cachedBytes(key: String): Long = withContext(Dispatchers.IO) {
        cache.getCachedSpans(key).sumOf { it.length }
    }

    suspend fun temporaryBytes(): Long = withContext(Dispatchers.IO) {
        cache.keys.filterNot { it in pinnedKeys }.sumOf { key -> cache.getCachedSpans(key).sumOf { it.length } }
    }

    suspend fun clearTemporary() = withContext(Dispatchers.IO) {
        if (preserveLegacy) return@withContext
        val candidates = cache.keys.toList()
        try {
            for (key in candidates) {
                // Re-check pin state under lock so a concurrently started download can never be removed.
                synchronized(pinnedKeys) {
                    if (preserveLegacy || key in pinnedKeys) return@synchronized
                    cache.removeResource(key)
                }
            }
        } finally {
            synchronizeCacheStatus()
        }
    }

    /** Fully cached keys for one book, used to render per-book cache status. */
    fun fullyCachedKeys(
        bookRemoteAudioBookId: String,
        remoteItemIds: List<String>,
        toneId: String? = com.tingxia.app.data.remote.FqEndpoints.DEFAULT_TONE,
    ): Set<String> {
        return remoteItemIds.filterTo(HashSet()) { itemId ->
            isFullyCached(cacheKeyForChapter(bookRemoteAudioBookId, itemId, toneId))
        }
    }

    suspend fun synchronizeCacheStatus() = withContext(Dispatchers.IO) {
        synchronizer.refresh()
    }

    suspend fun remove(keys: Collection<String>) = withContext(Dispatchers.IO) {
        val unique = keys.distinct()
        if (unique.isEmpty()) return@withContext
        val removed = mutableListOf<String>()
        try {
            for (key in unique) {
                cache.removeResource(key)
                removed += key
            }
        } finally {
            if (removed.isNotEmpty()) unpinAll(removed)
            // Partial failures must also leave the indicators consistent with disk.
            synchronizeCacheStatus()
        }
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        remove((cache.keys + pinnedKeys).toList())
    }

    companion object {
        /** LRU cap for the whole audio cache. */
        const val MAX_CACHE_BYTES = 1L * 1024L * 1024L * 1024L // 1 GB
        private const val KEY_LEGACY_PENDING = "legacy_migration_pending"
    }
}

@UnstableApi
private class SameOriginApiKeyDataSource(
    private val delegate: DataSource,
    private val baseUrl: String,
    private val apiToken: String,
) : DataSource {
    override fun addTransferListener(transferListener: TransferListener) =
        delegate.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val targetSpec = if (isSameOrigin(dataSpec.uri.toString(), baseUrl)) {
            dataSpec.buildUpon()
                .setHttpRequestHeaders(dataSpec.httpRequestHeaders + ("X-Api-Key" to apiToken))
                .build()
        } else {
            dataSpec
        }
        return delegate.open(targetSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        delegate.read(buffer, offset, length)

    override fun getUri(): android.net.Uri? = delegate.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders

    override fun close() = delegate.close()
}

internal fun isSameOrigin(requestUrl: String?, baseUrl: String): Boolean {
    if (requestUrl.isNullOrBlank() || baseUrl.isBlank()) return false
    val req = runCatching { java.net.URI(requestUrl.trim()) }.getOrNull() ?: return false
    val base = runCatching { java.net.URI(baseUrl.trim()) }.getOrNull() ?: return false
    val reqScheme = req.scheme?.lowercase() ?: return false
    val baseScheme = base.scheme?.lowercase() ?: return false
    if (reqScheme != baseScheme) return false
    val reqHost = req.host?.lowercase() ?: return false
    val baseHost = base.host?.lowercase() ?: return false
    if (reqHost != baseHost) return false
    return effectivePort(reqScheme, req.port) == effectivePort(baseScheme, base.port)
}

private fun effectivePort(scheme: String, port: Int): Int = when {
    port > 0 -> port
    scheme == "https" -> 443
    scheme == "http" -> 80
    else -> -1
}
