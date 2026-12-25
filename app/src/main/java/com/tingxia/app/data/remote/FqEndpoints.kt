package com.tingxia.app.data.remote

import com.tingxia.app.BuildConfig
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder

data class FqStreamTarget(
    val audioBookId: String,
    val itemId: String,
    val toneId: String,
)

/**
 * Single place that knows where the fqnovel API lives, how a chapter stream URI is formed,
 * and how its offline cache key is derived, so playback, prefetch, preview and downloads
 * cannot drift apart.
 */
object FqEndpoints {

    const val SCHEME = "fqnovel"
    const val DEFAULT_TONE = "0"

    private val NUMERIC_ID = Regex("^[0-9]+$")

    val baseUrl: String = BuildConfig.FQ_BASE_URL
    val apiToken: String = BuildConfig.FQ_API_TOKEN

    fun normalizeTone(toneId: String?): String = toneId?.takeIf { it.isNotBlank() } ?: DEFAULT_TONE

    internal fun encodeSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /**
     * Lazy in-app chapter stream URI resolved and decrypted client-side by
     * [com.tingxia.app.player.FqNovelBookDataSource].
     */
    fun streamUrl(audioBookId: String, itemId: String, toneId: String? = DEFAULT_TONE): String {
        val tone = encodeSegment(normalizeTone(toneId))
        return "$SCHEME://stream/${encodeSegment(audioBookId)}/${encodeSegment(itemId)}?toneId=$tone"
    }

    /** Parses `fqnovel://stream/{audioBookId}/{itemId}?toneId={tone}` into a validated target. */
    fun parseStreamUri(uri: String?): FqStreamTarget? {
        if (uri.isNullOrBlank()) return null
        val prefix = "$SCHEME://stream/"
        if (!uri.startsWith(prefix)) return null
        val withoutScheme = uri.removePrefix(prefix)
        val pathPart = withoutScheme.substringBefore('?')
        val segments = pathPart.split('/')
        if (segments.size != 2) return null
        val audioBookId = segments[0]
        val itemId = segments[1]
        if (!NUMERIC_ID.matches(audioBookId) || !NUMERIC_ID.matches(itemId)) return null
        val query = withoutScheme.substringAfter('?', "")
        val rawTone = query.split('&')
            .firstOrNull { it.startsWith("toneId=") }
            ?.removePrefix("toneId=")
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_TONE
        if (!NUMERIC_ID.matches(rawTone)) return null
        return FqStreamTarget(audioBookId, itemId, rawTone)
    }

    /**
     * Rejects non-HTTP(S) schemes and private/loopback hosts before downloading CDN media,
     * mirroring the safety check previously enforced by `fqnovel-stream`.
     */
    fun validateCdnUrl(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.none { it.code < 32 }) { "invalid audio url" }
        val parsed = try {
            URI(trimmed)
        } catch (e: Exception) {
            throw IllegalArgumentException("invalid audio url", e)
        }
        val scheme = parsed.scheme?.lowercase()
        require(scheme == "http" || scheme == "https") { "unsupported download url scheme" }
        require(parsed.userInfo == null) { "disallowed url credentials" }
        val host = parsed.host?.trim()?.lowercase()?.removePrefix("[")?.removeSuffix("]")?.trimEnd('.')
        require(!host.isNullOrBlank()) { "missing download host" }
        require(host != "localhost" && !host.endsWith(".localhost") && !host.endsWith(".local")) {
            "disallowed download host"
        }
        if (looksLikeIpLiteral(host)) {
            if (!host.contains(':')) {
                require(isCanonicalDottedIpv4(host)) { "disallowed non-canonical ip literal" }
            }
            val addr = InetAddress.getByName(host)
            require(
                !addr.isAnyLocalAddress &&
                    !addr.isLoopbackAddress &&
                    !addr.isLinkLocalAddress &&
                    !addr.isSiteLocalAddress &&
                    !addr.isMulticastAddress &&
                    !isDisallowedAddressBytes(addr.address),
            ) { "disallowed download ip" }
        }
        return trimmed
    }

    internal fun looksLikeIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true
        val parts = host.split('.')
        if (parts.isEmpty() || parts.size > 4) return false
        return parts.all { isNumericIpPart(it) }
    }

    private fun isNumericIpPart(part: String): Boolean {
        if (part.isEmpty()) return false
        if (part.all { it in '0'..'9' }) return true
        if (part.startsWith("0x") && part.length > 2) {
            return part.substring(2).all { it in '0'..'9' || it in 'a'..'f' }
        }
        return false
    }

    private fun isCanonicalDottedIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            if (part.isEmpty() || !part.all { it in '0'..'9' }) return false
            if (part.length > 1 && part.startsWith('0')) return false
            val value = part.toIntOrNull() ?: return false
            value in 0..255
        }
    }

    private fun isDisallowedAddressBytes(bytes: ByteArray): Boolean {
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // 0.0.0.0/8 ("this" network), 100.64.0.0/10 (CGNAT), 198.18.0.0/15 (benchmark)
            if (b0 == 0) return true
            if (b0 == 100 && (b1 and 0xC0) == 64) return true
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return true
            return false
        }
        if (bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            // fc00::/7 (IPv6 Unique Local Address)
            if ((b0 and 0xFE) == 0xFC) return true
        }
        return false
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
}
