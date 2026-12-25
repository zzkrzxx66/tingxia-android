package com.tingxia.app.player

import android.content.Context
import android.content.SharedPreferences
import com.tingxia.app.data.remote.FqAudioPlayInfo
import com.tingxia.app.data.remote.FqEndpoints
import com.tingxia.app.data.remote.FqMp4CencDecryptor
import com.tingxia.app.data.remote.FqNovelApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.LinkedHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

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
    private val prefsLock = Any()
    private val playInfoCache = object : LinkedHashMap<String, PlayInfoEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PlayInfoEntry>?): Boolean =
            size > MAX_PLAY_INFO_ENTRIES
    }
    private val keyGenerations = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > MAX_GENERATION_ENTRIES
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

    private class InflightFetch(
        val generation: Long,
        val deferred: CompletableDeferred<FqAudioPlayInfo>,
        var job: Job? = null,
        var waiters: Int = 0,
    )

    // Runs single-flight fetches independently so cancelling one caller (e.g. lookahead warm)
    // never propagates CancellationException to other concurrent callers awaiting the same track.
    private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inflightMutex = Mutex()
    private val inflightPlayInfo = mutableMapOf<String, InflightFetch>()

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

        val entry = inflightMutex.withLock {
            if (allowCache) {
                cachedPlayInfo(key)?.let { return it }
            }
            val currentGen = synchronized(cacheLock) {
                val cur = keyGenerations[key] ?: 0L
                if (!allowCache) {
                    val next = cur + 1L
                    keyGenerations[key] = next
                    next
                } else {
                    cur
                }
            }
            val existing = inflightPlayInfo[key]
            if (existing != null && !existing.deferred.isCompleted && allowCache && existing.generation == currentGen) {
                existing.waiters++
                existing
            } else {
                val created = InflightFetch(
                    generation = currentGen,
                    deferred = CompletableDeferred(),
                    waiters = 1,
                )
                inflightPlayInfo[key] = created
                created.job = fetchScope.launch {
                    try {
                        val fetched = api.audioPlayInfo(audioBookId, itemId, normalizedTone, download = false)
                        val ttlMs = computeTtlMs(fetched.indateSec)
                        var loudnessToPersist: Pair<String, Double>? = null
                        var activeVoiceSnapshot: Set<String> = emptySet()
                        var emittedLoudness = false
                        synchronized(cacheLock) {
                            val latestGen = keyGenerations[key] ?: 0L
                            if (latestGen == created.generation) {
                                playInfoCache[key] = PlayInfoEntry(fetched, System.currentTimeMillis() + ttlMs)
                            }
                            fetched.loudnessLufs?.let { lufs ->
                                chapterLoudnessCache[key] = lufs
                                val vKey = voiceKey(audioBookId, normalizedTone)
                                val previous = voiceLoudnessCache[vKey]
                                voiceLoudnessCache[vKey] = lufs
                                emittedLoudness = true
                                if (previous == null || abs(previous - lufs) >= LOUDNESS_PERSIST_EPSILON) {
                                    loudnessToPersist = vKey to lufs
                                    activeVoiceSnapshot = voiceLoudnessCache.keys.toSet()
                                }
                            }
                        }
                        loudnessToPersist?.let { (vKey, lufs) ->
                            persistVoiceLoudness(vKey, lufs, activeVoiceSnapshot)
                        }
                        if (emittedLoudness) {
                            _loudnessUpdates.tryEmit(key)
                        }
                        created.deferred.complete(fetched)
                    } catch (t: Throwable) {
                        created.deferred.completeExceptionally(t)
                    } finally {
                        withContext(NonCancellable) {
                            inflightMutex.withLock {
                                if (inflightPlayInfo[key] === created) {
                                    inflightPlayInfo.remove(key)
                                }
                            }
                        }
                    }
                }
                created
            }
        }
        return try {
            entry.deferred.await()
        } finally {
            withContext(NonCancellable) {
                inflightMutex.withLock {
                    entry.waiters--
                    if (entry.waiters <= 0 && !entry.deferred.isCompleted) {
                        entry.job?.cancel()
                        if (inflightPlayInfo[key] === entry) {
                            inflightPlayInfo.remove(key)
                        }
                    }
                }
            }
        }
    }

    /** Lookahead pre-warming: pre-fetches short-lived playinfo into memory without blocking playback. */
    suspend fun warm(audioBookId: String, itemId: String, toneId: String): Boolean = try {
        resolve(audioBookId, itemId, toneId, allowCache = true)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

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
        val cached = synchronized(cacheLock) {
            chapterLoudnessCache[key] ?: voiceLoudnessCache[vKey]
        }
        val lufs = cached ?: loudnessPrefs
            ?.takeIf { it.contains(vKey) }
            ?.getFloat(vKey, Float.NaN)
            ?.toDouble()
            ?.takeIf { it.isFinite() && it in -45.0..0.0 }
            ?.also { persisted ->
                synchronized(cacheLock) {
                    voiceLoudnessCache[vKey] = persisted
                }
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
            keyGenerations[key] = (keyGenerations[key] ?: 0L) + 1L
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

    /**
     * Persists voice loudness off [cacheLock] while keeping `fq_audio_loudness` bounded to
     * [MAX_PERSISTED_LOUDNESS_ENTRIES] and skipping redundant writes when loudness barely changed.
     */
    private fun persistVoiceLoudness(vKey: String, lufs: Double, activeVoiceKeys: Set<String>) {
        val prefs = loudnessPrefs ?: return
        val value = lufs.toFloat()
        synchronized(prefsLock) {
            if (prefs.contains(vKey)) {
                val existing = prefs.getFloat(vKey, Float.NaN)
                if (existing.isFinite() && abs(existing - value) < LOUDNESS_PERSIST_EPSILON) {
                    return
                }
            }
            val editor = prefs.edit()
            editor.putFloat(vKey, value)
            val allKeys = prefs.all.keys
            if (allKeys.size >= MAX_PERSISTED_LOUDNESS_ENTRIES && vKey !in allKeys) {
                val overflow = (allKeys.size + 1) - MAX_PERSISTED_LOUDNESS_ENTRIES
                val inactive = allKeys.filter { it != vKey && it !in activeVoiceKeys }
                val toRemove = if (inactive.size >= overflow) {
                    inactive.take(overflow)
                } else {
                    inactive + allKeys.filter { it != vKey && it in activeVoiceKeys }.take(overflow - inactive.size)
                }
                toRemove.forEach { editor.remove(it) }
            }
            editor.apply()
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
        const val MAX_GENERATION_ENTRIES = 512
        const val MAX_VOICE_LOUDNESS_ENTRIES = 64
        const val MAX_PERSISTED_LOUDNESS_ENTRIES = 256
        const val MAX_HEADER_ENTRIES = 8
        const val LOUDNESS_PERSIST_EPSILON = 0.05
        const val MIN_TTL_MS = 60_000L
        const val DEFAULT_TTL_MS = 20L * 60_000L
        const val MAX_TTL_MS = 30L * 60_000L
    }
}
