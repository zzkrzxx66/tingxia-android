package com.tingxia.app.data.remote.ximalaya

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * URI, cache-key, and URL safety helpers for public Ximalaya audiobook sources.
 * Mirrors Listen Time's strict domain and preview-rejection guards without any
 * proprietary paid-media decryption or credential spoofing.
 */
object XimalayaEndpoints {
    const val SCHEME = "ximalaya"
    const val CACHE_PREFIX = "ximalaya_"
    const val SOURCE_TYPE = "XIMALAYA"

    private val ID_PATTERN = Regex("^[1-9][0-9]{0,18}$")
    private val REDIRECT_PATH = Regex("^/mobile/redirect/free/play/[1-9][0-9]{0,18}(?:/[01])?$")

    fun isValidId(value: String?): Boolean = !value.isNullOrBlank() && ID_PATTERN.matches(value)

    fun requireId(value: String): String {
        if (!isValidId(value)) throw XimalayaException("invalid_id", "无效的喜马拉雅编号：$value")
        return value
    }

    /** Root identity persisted in Room books.rootUri. */
    fun rootUri(albumId: String): String = "$SCHEME://${requireId(albumId)}"

    /** Lazy chapter stream URI resolved to a fresh CDN URL right before ExoPlayer opens it. */
    fun streamUri(albumId: String, trackId: String): String =
        "$SCHEME://track/${requireId(trackId)}?albumId=${requireId(albumId)}"

    /** Stable Media3 SimpleCache key shared by playback and offline downloads. */
    fun cacheKey(albumId: String, trackId: String): String =
        "${CACHE_PREFIX}${requireId(albumId)}_${requireId(trackId)}"

    fun isXimalayaCacheKey(key: String?): Boolean =
        key != null && key.startsWith(CACHE_PREFIX)

    /** Parses `"ximalaya_{albumId}_{trackId}"` into `(albumId, trackId)` or null if invalid. */
    fun parseCacheKey(key: String?): Pair<String, String>? {
        if (key == null || !key.startsWith(CACHE_PREFIX)) return null
        val parts = key.removePrefix(CACHE_PREFIX).split('_')
        if (parts.size != 2) return null
        val (albumId, trackId) = parts
        return if (isValidId(albumId) && isValidId(trackId)) albumId to trackId else null
    }

    /** Extracts trackId from `ximalaya://track/{trackId}?albumId=...`. */
    fun parseTrackIdFromUri(uri: String?): String? {
        if (uri == null || !uri.startsWith("$SCHEME://track/")) return null
        val raw = uri.removePrefix("$SCHEME://track/").substringBefore('?').substringBefore('/')
        return raw.takeIf(::isValidId)
    }

    /** Extracts albumId from `ximalaya://track/{trackId}?albumId={albumId}`. */
    fun parseAlbumIdFromUri(uri: String?): String? {
        if (uri == null || !uri.startsWith("$SCHEME://track/")) return null
        val query = uri.substringAfter('?', "")
        if (query.isEmpty()) return null
        val raw = query.split('&')
            .firstOrNull { it.startsWith("albumId=") }
            ?.removePrefix("albumId=")
        return raw?.takeIf(::isValidId)
    }

    /**
     * Validates a public free audio stream URL returned by Ximalaya:
     * only allows `*.xmcdn.com` or Ximalaya's public free redirect path, rejects credentials,
     * unexpected ports, control chars, and `_preview_` snippets.
     */
    fun validateFreeMediaUrl(raw: String): HttpUrl {
        if (raw.isBlank() || raw.length > 16_384 || raw.any { it.code < 32 }) {
            throw XimalayaException("invalid_media", "音频地址格式无效")
        }
        val normalized = if (raw.startsWith("//")) "https:$raw" else raw
        val url = normalized.toHttpUrlOrNull()
            ?: throw XimalayaException("invalid_media", "无法解析音频地址")
        if (url.encodedUsername.isNotEmpty() || url.encodedPassword.isNotEmpty() ||
            url.fragment != null || (url.port != 80 && url.port != 443)
        ) {
            throw XimalayaException("invalid_media", "音频地址包含不受支持的参数")
        }
        if ("_preview_" in url.encodedPath.lowercase()) {
            throw XimalayaPaidTrackException("该章节为试听片段（需喜马拉雅付费/VIP），暂仅支持公开免费章节")
        }
        if (url.host == "xmcdn.com" || url.host.endsWith(".xmcdn.com")) {
            return if (url.scheme == "http") url.newBuilder().scheme("https").port(443).build() else url
        }
        if (url.host == "mobile.ximalaya.com" && url.encodedQuery == null &&
            REDIRECT_PATH.matches(url.encodedPath)
        ) {
            return url.newBuilder().scheme("https").port(443).build()
        }
        throw XimalayaException("invalid_media", "不支持的音频托管域名：${url.host}")
    }
}
