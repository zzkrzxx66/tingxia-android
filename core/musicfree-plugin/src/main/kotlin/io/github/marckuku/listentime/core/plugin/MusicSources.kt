package io.github.marckuku.listentime.core.plugin

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.util.AtomicFile
import io.github.marckuku.listentime.core.model.MusicItem
import java.io.File
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Where a song plays from, by MusicFree's `getMediaSource` rules, in order: a downloaded file; the media cache when the
 * plugin's `cacheControl` allows it (`cache`, or `no-cache` while offline); the alternative plugin set for the song's
 * plugin; the plugin itself. A plugin without `getMediaSource` plays the song's own link. A plugin that throws is asked
 * once more after 150 ms; one that answers without a link is not asked again. Null when there is no source.
 */
class MusicSources(
    context: Context,
    private val manager: PluginManager,
    /** A finished download of the song, which plays without asking a plugin (MP-01). */
    private val localFile: (MusicItem) -> File? = { null },
) {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val cache = MediaSourceCache(File(context.applicationContext.filesDir, "music-media-cache.json"))

    suspend fun mediaSource(
        song: MusicItem,
        quality: String = DefaultQuality,
        refresh: Boolean = false,
        retryOnFailure: Boolean = true,
        onStart: ((platform: String) -> Unit)? = null,
        onAttempt: (suspend (platform: String, success: Boolean, error: String?) -> Unit)? = null,
    ): MediaSource? {
        localFile(song)?.takeIf { withContext(Dispatchers.IO) { it.isFile } }?.let {
            return MediaSource(Uri.fromFile(it).toString(), emptyMap(), quality, it, resolvedPlatform = song.platform)
        }
        val installed = manager.plugins.value.orEmpty()
        val own = installed.firstOrNull { it.platform == song.platform }?.takeIf { it.enabled } ?: return null
        // The song's own plugin decides about the cache, also when another plugin is asked for the link.
        val cacheControl = (own.info.declared["cacheControl"] as? JsonPrimitive)?.contentOrNull ?: NoCache
        val cached = if (refresh) null else cache.get(song.key, quality)
        if (cached != null && (cacheControl == Cache || (cacheControl == NoCache && offline()))) {
            return cached.copy(resolvedPlatform = own.platform)
        }
        val alternative = own.meta.alternative?.let { name ->
            installed.firstOrNull { it.platform == name && it.enabled && GetMediaSource in it.info.methods }
        }?.takeIf { it.platform != own.platform }
        val candidates = if (alternative != null) listOf(alternative, own) else listOf(own)

        for (parser in candidates) {
            onStart?.invoke(parser.platform)
            if (GetMediaSource !in parser.info.methods) {
                val direct = (resolveSongQualityUrl(song, quality) ?: song.raw.string("url"))
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { authorized(it, emptyMap(), quality, parser.platform) }
                if (direct != null) {
                    onAttempt?.invoke(parser.platform, true, null)
                    return direct
                }
                onAttempt?.invoke(parser.platform, false, "插件未提供可播放链接")
                continue
            }
            val resolved = resolveFromParser(parser, song, quality, retryOnFailure)
            if (resolved != null) {
                if (cacheControl != NoStore) cache.put(song.key, quality, resolved)
                onAttempt?.invoke(parser.platform, true, null)
                return resolved
            }
            onAttempt?.invoke(parser.platform, false, "音乐源调用失败")
        }
        return null
    }

    private suspend fun resolveFromParser(
        parser: InstalledPlugin,
        song: MusicItem,
        quality: String,
        retryOnFailure: Boolean,
    ): MediaSource? {
        var attempts = if (retryOnFailure) 2 else 1
        while (true) {
            val startedAt = SystemClock.elapsedRealtime()
            try {
                val host = manager.playbackHost(parser.platform) ?: throw PluginCallException("unavailable")
                val root = host.call(GetMediaSource, listOf(song.raw, JsonPrimitive(quality)))?.takeUnless { it is JsonNull }
                // Nothing returned means the song's own link for that quality; an answer without a link is final.
                val url = (if (root == null) resolveSongQualityUrl(song, quality) else (root as? JsonObject)?.string("url"))
                    ?.takeIf { it.isNotEmpty() } ?: return null
                return authorized(url, ((root as? JsonObject)?.get("headers") as? JsonObject).strings(), quality, parser.platform)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val elapsedMs = SystemClock.elapsedRealtime() - startedAt
                // Aggregation plugins already probe multiple upstream sources internally; retrying after
                // a slow or explicit source-exhaustion error doubles playback wait times unnecessarily.
                if (--attempts == 0 || elapsedMs >= FastRetryThresholdMs || isTerminalPluginError(error)) return null
                delay(RetryDelayMs)
            }
        }
    }

    private fun isTerminalPluginError(error: Exception): Boolean {
        val msg = error.message.orEmpty()
        if (msg.isBlank()) return false
        return msg.contains("取链失败") ||
            msg.contains("未取得") ||
            msg.contains("无版权") ||
            msg.contains("不可用") ||
            msg.equals("timeout", ignoreCase = true)
    }

    /** MusicFree's `formatAuthUrl`: `user:pass@` in a link becomes a Basic `Authorization` header. */
    private fun authorized(url: String, headers: Map<String, String>, quality: String, resolvedPlatform: String): MediaSource {
        // Strip transport-managed headers (e.g. Qishui's "Range: bytes=0-") that break ExoPlayer range/seek/cache requests.
        val cleanHeaders = headers.filterKeys { key ->
            !key.equals("range", ignoreCase = true) &&
                !key.equals("host", ignoreCase = true) &&
                !key.equals("content-length", ignoreCase = true)
        }
        val parsed = url.toHttpUrlOrNull()
        if (parsed == null || parsed.username.isEmpty() || parsed.password.isEmpty()) {
            return MediaSource(url, cleanHeaders, quality, resolvedPlatform = resolvedPlatform)
        }
        val token = Base64.getEncoder().encodeToString("${parsed.username}:${parsed.password}".toByteArray())
        return MediaSource(
            parsed.newBuilder().username("").password("").build().toString(),
            cleanHeaders + ("Authorization" to "Basic $token"),
            quality,
            resolvedPlatform = resolvedPlatform,
        )
    }

    private fun offline(): Boolean {
        val manager = connectivity ?: return false
        return try {
            manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
        } catch (_: SecurityException) {
            false
        }
    }

    private companion object {
        const val DefaultQuality = "standard"
        const val GetMediaSource = "getMediaSource"
        const val Cache = "cache"
        const val NoCache = "no-cache"
        const val NoStore = "no-store"
        const val RetryDelayMs = 150L
        const val FastRetryThresholdMs = 1_500L
    }
}

/**
 * MusicFree's media cache: the links plugins gave, per song and quality, kept across launches. When it holds 800 songs
 * the oldest half is dropped.
 */
private class MediaSourceCache(file: File) {
    private val file = AtomicFile(file)
    private val lock = Mutex()
    private var songs: LinkedHashMap<String, JsonObject>? = null

    suspend fun get(key: String, quality: String): MediaSource? = lock.withLock {
        val entry = load()[key]?.get(quality) as? JsonObject ?: return@withLock null
        val url = entry.string("url")?.takeIf { it.isNotEmpty() } ?: return@withLock null
        val headers = (entry["headers"] as? JsonObject).strings()
        val agent = entry.string("userAgent")?.takeIf { agent -> agent.isNotEmpty() && headers.keys.none { it.equals(UserAgent, true) } }
        MediaSource(url, if (agent == null) headers else headers + (UserAgent to agent), quality)
    }

    suspend fun put(key: String, quality: String, source: MediaSource) = lock.withLock {
        val all = load()
        if (all.size >= MaxSongs) all.keys.take(MaxSongs / 2).forEach { all.remove(it) }
        val previous = all.remove(key) ?: JsonObject(emptyMap())
        all[key] = JsonObject(previous + (quality to buildJsonObject {
            put("url", source.url)
            put("headers", JsonObject(source.headers.mapValues { JsonPrimitive(it.value) }))
            source.headers[UserAgent]?.let { put("userAgent", it) }
        }))
        withContext(Dispatchers.IO) {
            val stream = try { file.startWrite() } catch (_: Exception) { return@withContext }
            try {
                stream.write(JsonObject(all).toString().encodeToByteArray())
                file.finishWrite(stream)
            } catch (_: Exception) {
                // An unsaved link is asked again next time.
                file.failWrite(stream)
            }
        }
    }

    private suspend fun load(): LinkedHashMap<String, JsonObject> = songs ?: withContext(Dispatchers.IO) {
        val read = LinkedHashMap<String, JsonObject>()
        try {
            if (file.baseFile.exists()) Json.parseToJsonElement(file.readFully().decodeToString()).jsonObject.forEach { (key, value) ->
                if (value is JsonObject) read[key] = value
            }
        } catch (_: Exception) {
            // A damaged cache only means the links are asked again.
        }
        read
    }.also { songs = it }

    private companion object {
        const val MaxSongs = 800
        const val UserAgent = "user-agent"
    }
}

/**
 * Looks up a song's embedded quality URL by exact key first, then by normalized alias equivalents
 * (e.g. `"flac"`/`"sq"` for `"super"`, `"320k"` for `"high"`, `"128k"` for `"standard"`).
 */
fun resolveSongQualityUrl(song: MusicItem, quality: String): String? {
    val qualities = song.raw["qualities"] as? JsonObject ?: return null
    fun extract(element: JsonElement?): String? = when (element) {
        is JsonObject -> element.string("url")?.takeIf { it.isNotEmpty() }
        is JsonPrimitive -> element.takeIf { it.isString }?.contentOrNull
            ?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        else -> null
    }
    extract(qualities[quality])?.let { return it }
    val normalizedTarget = normalizeQualityKey(quality)
    val aliases = QualityAliasGroups[normalizedTarget] ?: listOf(quality.lowercase())
    for (alias in aliases) {
        qualities.entries.firstOrNull { it.key.equals(alias, ignoreCase = true) }
            ?.let { extract(it.value) }
            ?.let { return it }
    }
    return null
}

private fun normalizeQualityKey(key: String): String = when (key.trim().lowercase()) {
    "64k", "low" -> "low"
    "96k", "128k", "standard" -> "standard"
    "192k", "256k", "320k", "high" -> "high"
    "flac", "ape", "wav", "flac24bit", "lossless", "sq", "super" -> "super"
    "hires", "hi-res", "hr" -> "hires"
    "master", "vinyl" -> "master"
    "atmos", "atmos_plus" -> "atmos"
    "dolby" -> "dolby"
    else -> key.trim().lowercase()
}

private val QualityAliasGroups = mapOf(
    "low" to listOf("low", "64k"),
    "standard" to listOf("standard", "128k", "96k"),
    "high" to listOf("high", "320k", "256k", "192k"),
    "super" to listOf("super", "flac", "sq", "lossless", "flac24bit", "wav", "ape"),
    "hires" to listOf("hires", "hi-res", "hr", "vinyl"),
    "master" to listOf("master", "vinyl"),
    "atmos" to listOf("atmos", "atmos_plus"),
    "dolby" to listOf("dolby"),
)

private fun JsonObject?.strings(): Map<String, String> =
    this?.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.let { key to it } }?.toMap().orEmpty()

private fun JsonObject.string(name: String): String? {
    val value: JsonElement = this[name] ?: return null
    return (value as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull
}
