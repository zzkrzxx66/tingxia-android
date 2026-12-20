package com.tingxia.app.player

import android.content.Context
import android.content.SharedPreferences
import com.tingxia.app.data.remote.FqAudioPlayInfo
import com.tingxia.app.data.remote.FqEndpoints
import com.tingxia.app.data.remote.FqMp4CencDecryptor
import com.tingxia.app.data.remote.FqNovelApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.LinkedHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caches short-lived FqNovel CDN playback info and parsed MP4 `moov` encryption headers so
 * seeking, Media3 re-opens, and chapter lookahead avoid redundant `/audio/play` and `moov`
 * network round-trips.
 *
 * Also records upstream integrated loudness (`video_model.volume.loudness`) per chapter and
 * per `(audioBookId, toneId)` voice so quiet chapters (especially AI TTS) receive consistent
 * loudness compensation both online and when replayed offline from SimpleCache.
 */
@Singleton
class FqPlayInfoResolver private constructor(
    private val api: FqNovelApi,
    private val loudnessPrefs: SharedPreferences?,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        api: FqNovelApi,
    ) : this(api, context.getSharedPreferences(LOUDNESS_PREFS_NAME, Context.MODE_PRIVATE))

    internal constructor(api: FqNovelApi) : this(api, null)

    private data class PlayInfoEntry(
        val info: FqAudioPlayInfo,
        val expiresAtMs: Long,
    )

    private val cacheLock = Any()
    private val playInfoCache = object : LinkedHashMap<String, PlayInfoEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PlayInfoEntry>?): Boolean =
            size > MAX_PLAY_INFO_ENTRIES
    }
    private val headerCache = object : LinkedHashMap<String, FqMp4CencDecryptor.PreparedMp4>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FqMp4CencDecryptor.PreparedMp4>?): Boolean =
            size > MAX_HEADER_ENTRIES
    }
    private val chapterLoudnessCache = object : LinkedHashMap<String, Double>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Double>?): Boolean =
            size > MAX_PLAY_INFO_ENTRIES
    }
    private val voiceLoudnessCache = object : LinkedHashMap<String, Double>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Double>?): Boolean =
            size > MAX_VOICE_LOUDNESS_ENTRIES
    }

    private val _loudnessUpdates = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val loudnessUpdates: SharedFlow<String> = _loudnessUpdates.asSharedFlow()

    private val inflightMutex = Mutex()
    private val inflightPlayInfo = mutableMapOf<String, CompletableDeferred<FqAudioPlayInfo>>()

    suspend fun resolve(
        audioBookId: String,
        itemId: String,
        toneId: String,
        allowCache: Boolean = true,
    ): FqAudioPlayInfo {
        val normalizedTone = FqEndpoints.normalizeTone(toneId)
        val key = cacheKey(audioBookId, itemId, normalizedTone)
        if (allowCache) {
            cachedPlayInfo(key)?.let { return it }
        }

        var owner = false
        val deferred = inflightMutex.withLock {
            if (allowCache) {
                cachedPlayInfo(key)?.let { return it }
            }
            val existing = inflightPlayInfo[key]
            if (existing != null && allowCache) {
                existing
            } else {
                owner = true
                CompletableDeferred<FqAudioPlayInfo>().also { inflightPlayInfo[key] = it }
            }
        }
        if (!owner) {
            return deferred.await()
        }

        return try {
            val fetched = api.audioPlayInfo(audioBookId, itemId, normalizedTone, download = false)
            val ttlMs = computeTtlMs(fetched.indateSec)
            synchronized(cacheLock) {
                playInfoCache[key] = PlayInfoEntry(fetched, System.currentTimeMillis() + ttlMs)
                fetched.loudnessLufs?.let { lufs ->
                    chapterLoudnessCache[key] = lufs
                    val vKey = voiceKey(audioBookId, normalizedTone)
                    voiceLoudnessCache[vKey] = lufs
                    loudnessPrefs?.edit()?.putFloat(vKey, lufs.toFloat())?.apply()
                }
            }
            if (fetched.loudnessLufs != null) {
                _loudnessUpdates.tryEmit(key)
            }
            deferred.complete(fetched)
            fetched
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            inflightMutex.withLock {
                if (inflightPlayInfo[key] === deferred) {
                    inflightPlayInfo.remove(key)
                }
            }
        }
    }

    /** Lookahead pre-warming: pre-fetches short-lived playinfo into memory without blocking playback. */
    suspend fun warm(audioBookId: String, itemId: String, toneId: String): Boolean =
        runCatching { resolve(audioBookId, itemId, toneId, allowCache = true) }.isSuccess

    fun cachedDurationMs(audioBookId: String, itemId: String, toneId: String): Long {
        val key = cacheKey(audioBookId, itemId, FqEndpoints.normalizeTone(toneId))
        return synchronized(cacheLock) { playInfoCache[key]?.info?.durationMs ?: 0L }
    }

    /**
     * Returns the linear playback gain for this chapter based on measured upstream loudness
     * (exact chapter measurement -> persisted voice measurement -> unity `1.0f`).
     */
    fun recommendedGain(audioBookId: String, itemId: String, toneId: String): Float {
        val normalizedTone = FqEndpoints.normalizeTone(toneId)
        val key = cacheKey(audioBookId, itemId, normalizedTone)
        val vKey = voiceKey(audioBookId, normalizedTone)
        val lufs = synchronized(cacheLock) {
            chapterLoudnessCache[key]
                ?: voiceLoudnessCache[vKey]
                ?: loudnessPrefs?.takeIf { it.contains(vKey) }?.getFloat(vKey, Float.NaN)
                    ?.toDouble()
                    ?.takeIf { it.isFinite() && it in -45.0..0.0 }
                    ?.also { voiceLoudnessCache[vKey] = it }
        }
        return BookLoudnessProcessor.computeGain(lufs)
    }

    fun getCachedHeader(audioBookId: String, itemId: String, toneId: String): FqMp4CencDecryptor.PreparedMp4? {
        val key = cacheKey(audioBookId, itemId, FqEndpoints.normalizeTone(toneId))
        return synchronized(cacheLock) { headerCache[key] }
    }

    fun putCachedHeader(
        audioBookId: String,
        itemId: String,
        toneId: String,
        prepared: FqMp4CencDecryptor.PreparedMp4,
    ) {
        val key = cacheKey(audioBookId, itemId, FqEndpoints.normalizeTone(toneId))
        synchronized(cacheLock) {
            headerCache[key] = prepared
        }
    }

    fun invalidate(audioBookId: String, itemId: String, toneId: String) {
        val key = cacheKey(audioBookId, itemId, FqEndpoints.normalizeTone(toneId))
        synchronized(cacheLock) {
            playInfoCache.remove(key)
            headerCache.remove(key)
        }
    }

    private fun cachedPlayInfo(key: String): FqAudioPlayInfo? {
        val now = System.currentTimeMillis()
        synchronized(cacheLock) {
            val entry = playInfoCache[key] ?: return null
            if (entry.expiresAtMs <= now) {
                playInfoCache.remove(key)
                return null
            }
            return entry.info
        }
    }

    private fun computeTtlMs(indateSec: Long): Long {
        if (indateSec <= 0L) return DEFAULT_TTL_MS
        val halfMs = (indateSec * 1_000L) / 2L
        return halfMs.coerceIn(MIN_TTL_MS, MAX_TTL_MS)
    }

    private fun cacheKey(audioBookId: String, itemId: String, toneId: String): String =
        "$audioBookId/$toneId/$itemId"

    private fun voiceKey(audioBookId: String, toneId: String): String =
        "$audioBookId/$toneId"

    private companion object {
        const val LOUDNESS_PREFS_NAME = "fq_audio_loudness"
        const val MAX_PLAY_INFO_ENTRIES = 256
        const val MAX_VOICE_LOUDNESS_ENTRIES = 64
        const val MAX_HEADER_ENTRIES = 8
        const val MIN_TTL_MS = 60_000L
        const val DEFAULT_TTL_MS = 20L * 60_000L
        const val MAX_TTL_MS = 30L * 60_000L
    }
}
