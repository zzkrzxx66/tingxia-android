package com.tingxia.app.music.provider

import android.net.ConnectivityManager
import android.os.SystemClock
import com.tingxia.app.music.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class MusicSearchSource(val id: String, val label: String)

/** Routes source operations while the library and Media3 service remain shared. */
@Singleton
class MusicSourceRepository @Inject constructor(
    val plugins: MusicPluginRepository,
    private val preferences: com.tingxia.app.data.repo.MediaPreferencesRepository,
    val audio: com.tingxia.app.music.playback.MusicAudioStore,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context? = null,
) {
    private data class CachedSource(val audio: ResolvedMusicAudio, val expiresAtMs: Long, val insertedAtMs: Long)
    private data class TierHealth(val failures: Int = 0, val demotedUntilMs: Long = 0L)
    private val recentSources = ConcurrentHashMap<String, CachedSource>()
    private val tierHealth = ConcurrentHashMap<String, TierHealth>()

    internal val appContext: android.content.Context? get() = context

    fun effectivePreferredQuality(): String {
        val isMetered = runCatching {
            context?.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
        }.getOrDefault(false)
        return preferences.effectivePluginQuality(isMetered)
    }

    suspend fun search(query: String, page: Int, source: String): MusicPage =
        plugins.search(source.removePrefix(PLUGIN_PREFIX), query, page)

    suspend fun resolve(item: MusicItem): ResolvedMusicAudio {
        if (item.platform == MusicPlatform.LOCAL) return resolve(item, "standard")
        val requested = effectivePreferredQuality()
        // Source metadata can be stale. Look for local files before any plugin call, even
        // when the song has no advertised qualities or the plugin is currently disabled.
        if (item.platform == MusicPlatform.MUSICFREE) {
            val order = (listOf(requested) + fallbackQualities(requested, item.advertisedQualities()) +
                MusicQuality.entries.sortedByDescending { it.rank }.map { it.key }).distinct()
            for (quality in order) local(item, quality)?.let { return it }
        }
        val enrichedItem = enrichItemForPlayback(item)
        val advertised = enrichedItem.advertisedQualities()
        val baseOrder = fallbackQualities(requested, advertised)
        // Short-lived in-memory URL cache avoids re-querying plugins on quick replays or prefetched tracks.
        for (quality in baseOrder) recentSource(enrichedItem, quality)?.let { return it }
        val order = prioritizeHealthyTiers(enrichedItem.partId, baseOrder)
        val hasFallbacks = order.size > 1
        return resolveWithQualityFallback(
            qualities = order,
            onTierError = { quality, timedOut, error ->
                if (shouldDemotePlatformTier(timedOut, error)) {
                    markTierDemoted(enrichedItem.partId, quality)
                }
            },
        ) { quality ->
            resolveFresh(enrichedItem, quality, retryOnFailure = !hasFallbacks)
        }
    }

    fun invalidate(item: MusicItem) {
        val prefix = "${item.stableId}#"
        recentSources.keys.removeIf { it.startsWith(prefix) }
    }

    fun markPlaybackQualityFailed(item: MusicItem, quality: String) {
        recentSources.remove("${item.stableId}#$quality")
        markTierDemoted(item.partId, quality)
    }

    private suspend fun enrichItemForPlayback(item: MusicItem): MusicItem {
        if (item.advertisedQualities().isNotEmpty() || item.platform != MusicPlatform.MUSICFREE) return item
        return try {
            withTimeoutOrNull(QUALITY_INFO_TIMEOUT_MS) { plugins.playbackQualityInfo(item) } ?: item
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            item
        }
    }

    private suspend fun local(item: MusicItem, quality: String): ResolvedMusicAudio? {
        audio.downloaded(item, quality)?.let { return ResolvedMusicAudio(android.net.Uri.fromFile(it).toString(), null, requestedQuality = quality) }
        return audio.cached(item, quality)
    }

    suspend fun resolve(item: MusicItem, quality: String): ResolvedMusicAudio =
        resolveExact(item, quality, retryOnFailure = true)

    suspend fun resolveExact(item: MusicItem, quality: String, retryOnFailure: Boolean): ResolvedMusicAudio {
        if (item.platform == MusicPlatform.MUSICFREE) {
            local(item, quality)?.let { return it }
            recentSource(item, quality)?.let { return it }
        }
        return resolveFresh(item, quality, retryOnFailure = retryOnFailure)
    }

    private suspend fun resolveFresh(item: MusicItem, quality: String, retryOnFailure: Boolean): ResolvedMusicAudio = when (item.platform) {
        MusicPlatform.LOCAL -> com.tingxia.app.music.files.MusicLocalFiles.resolve(requireNotNull(context), item)
        MusicPlatform.BILIBILI -> throw MusicException(MusicFailure.UNAVAILABLE, "此音乐来源已移除，请重新搜索添加歌曲")
        MusicPlatform.MUSICFREE -> local(item, quality) ?: plugins.resolve(item, quality, retryOnFailure = retryOnFailure).also { resolved ->
            clearTierDemotion(item.partId, quality)
            rememberSource(item, quality, resolved)
        }
        MusicPlatform.YOUTUBE -> throw MusicException(MusicFailure.UNAVAILABLE, "当前版本尚未接入 YouTube 音源")
    }

    private fun recentSource(item: MusicItem, quality: String): ResolvedMusicAudio? {
        if (item.platform == MusicPlatform.MUSICFREE && !isPluginEnabled(item.partId)) {
            invalidate(item)
            return null
        }
        val key = "${item.stableId}#$quality"
        val entry = recentSources[key] ?: return null
        if (SystemClock.elapsedRealtime() >= entry.expiresAtMs) {
            recentSources.remove(key, entry)
            return null
        }
        return entry.audio
    }

    private fun isPluginEnabled(platform: String): Boolean {
        val installed = plugins.plugins.value ?: return true
        return installed.any { it.platform == platform && it.enabled }
    }

    private fun rememberSource(item: MusicItem, quality: String, audio: ResolvedMusicAudio) {
        val now = SystemClock.elapsedRealtime()
        if (recentSources.size >= MAX_RECENT_SOURCES) {
            recentSources.entries.removeIf { it.value.expiresAtMs <= now }
            if (recentSources.size >= MAX_RECENT_SOURCES) {
                val evictCount = (recentSources.size / 2).coerceAtLeast(1)
                recentSources.entries
                    .sortedBy { it.value.insertedAtMs }
                    .take(evictCount)
                    .forEach { recentSources.remove(it.key, it.value) }
            }
        }
        recentSources["${item.stableId}#$quality"] = CachedSource(audio, now + RECENT_SOURCE_TTL_MS, now)
    }

    internal fun shouldDemotePlatformTier(timedOut: Boolean, error: Exception?): Boolean {
        if (timedOut) return true
        if (error == null) return false
        if (error is MusicException) {
            if (error.kind == MusicFailure.NETWORK || error.kind == MusicFailure.RATE_LIMITED) return true
            if (error.diagnosticCode?.startsWith("HTTP 5") == true) return true
            val cause = error.cause
            if (cause is java.net.SocketTimeoutException || cause is java.io.InterruptedIOException) return true
            if (error.kind == MusicFailure.UNAVAILABLE) return false
        }
        return error is java.io.IOException
    }

    private fun prioritizeHealthyTiers(platform: String, order: List<String>): List<String> {
        if (order.size <= 1 || platform.isBlank()) return order
        val now = SystemClock.elapsedRealtime()
        val healthy = mutableListOf<String>()
        val demoted = mutableListOf<String>()
        for (quality in order) {
            val key = "$platform#$quality"
            val health = tierHealth[key]
            if (health != null && health.demotedUntilMs > now) demoted += quality
            else {
                if (health != null && health.demotedUntilMs > 0L) tierHealth.remove(key, health)
                healthy += quality
            }
        }
        return if (healthy.isEmpty()) order else healthy + demoted
    }

    private fun markTierDemoted(platform: String, quality: String) {
        if (platform.isBlank()) return
        val key = "$platform#$quality"
        val now = SystemClock.elapsedRealtime()
        tierHealth.compute(key) { _, prev ->
            val nextFailures = (prev?.failures ?: 0) + 1
            val until = if (nextFailures >= DEMOTE_AFTER_FAILURES) now + TIER_COOLDOWN_MS else 0L
            TierHealth(failures = nextFailures, demotedUntilMs = until)
        }
    }

    private fun clearTierDemotion(platform: String, quality: String) {
        if (platform.isBlank()) return
        tierHealth.remove("$platform#$quality")
    }

    companion object {
        const val PLUGIN_PREFIX = "plugin:"
        private const val QUALITY_INFO_TIMEOUT_MS = 1_500L
        private const val RECENT_SOURCE_TTL_MS = 5 * 60_000L
        private const val TIER_COOLDOWN_MS = 5 * 60_000L
        private const val DEMOTE_AFTER_FAILURES = 2
        private const val MAX_RECENT_SOURCES = 128
    }
}
