package com.tingxia.app.data.remote

import com.tingxia.app.BuildConfig
import java.net.URLEncoder

/**
 * Single place that knows where the fqnovel service lives and how a chapter is
 * addressed, so playback, prefetch and the cache cannot drift apart.
 */
object FqEndpoints {

    val baseUrl: String = BuildConfig.FQ_BASE_URL
    val apiToken: String = BuildConfig.FQ_API_TOKEN

    fun normalizeTone(toneId: String?): String = toneId?.takeIf { it.isNotBlank() } ?: DEFAULT_TONE

    internal fun encodeSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /**
     * Playable, Range-capable URL for one chapter.
     * Authentication (when configured) travels via the X-Api-Key request header in
     * [com.tingxia.app.player.CacheManager.upstreamHttpDataSourceFactory], never in URL queries.
     */
    fun streamUrl(audioBookId: String, itemId: String, toneId: String? = DEFAULT_TONE): String {
        val tone = encodeSegment(normalizeTone(toneId))
        return "$baseUrl/audio/stream/${encodeSegment(audioBookId)}/${encodeSegment(itemId)}?toneId=$tone"
    }

    /**
     * Cache key for one chapter.
     *
     * Narrated editions (tone 0) keep the historical key so caches built by earlier
     * versions stay valid; synthesized voices add the tone, since the same item id
     * yields a different recording per voice.
     */
    fun cacheKey(audioBookId: String, itemId: String, toneId: String? = DEFAULT_TONE): String {
        val tone = normalizeTone(toneId)
        return if (tone == DEFAULT_TONE) {
            "fqnovel_${audioBookId}_$itemId"
        } else {
            "fqnovel_${audioBookId}_${tone}_$itemId"
        }
    }

    const val DEFAULT_TONE = "0"
}
