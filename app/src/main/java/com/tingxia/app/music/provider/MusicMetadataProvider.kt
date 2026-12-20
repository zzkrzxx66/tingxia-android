package com.tingxia.app.music.provider

import com.tingxia.app.BuildConfig
import com.tingxia.app.music.lyrics.*
import com.tingxia.app.music.model.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** Anonymous metadata requests never inherit a platform's account headers. */
@Singleton
class MusicMetadataProvider @Inject constructor(private val http: MusicHttp) {
    private val mutex = Mutex()
    private data class Cooldown(val untilMonoMs: Long, val code: Int)
    private val retryAt = mutableMapOf<String, Cooldown>()
    private fun monoMs(): Long = System.nanoTime() / 1_000_000L
    suspend fun lyrics(query: String): List<LyricCandidate> = parseLyrics(get("https://lrclib.net/api/search", mapOf("q" to query.trim().take(200))))
    suspend fun lyric(id: Long): LyricCandidate {
        require(id > 0)
        return parseLyric(JSONObject(get("https://lrclib.net/api/get/$id")))
    }
    suspend fun covers(query: String): List<CoverCandidate> = parseCovers(get("https://api.deezer.com/search", mapOf("q" to query.trim().take(200), "limit" to "15")))

    private suspend fun get(base: String, params: Map<String, String> = emptyMap()): String {
        val url = base.toHttpUrl().newBuilder().apply { params.forEach { (key, value) -> addQueryParameter(key, value) } }.build()
        fun unavailable(code: Int): MusicException {
            val service = if (url.host == "lrclib.net") "歌词服务" else "封面服务"
            return MusicException(if (code == 429) MusicFailure.RATE_LIMITED else MusicFailure.NETWORK,
                if (code == 429) "$service 请求过于频繁，请稍后再试" else "$service 繁忙，请稍后重试", "HTTP $code")
        }
        var retries = 0
        while (true) {
            mutex.withLock {
                retryAt[url.host]?.takeIf { monoMs() < it.untilMonoMs }?.let { throw unavailable(it.code) }
            }
            val response = http.execute(Request.Builder().url(url).header("User-Agent", "TingXia/${BuildConfig.VERSION_NAME} (Android music player)")
                .header("Accept", "application/json").build(), maxBytes = 4L * 1024 * 1024)
            if (response.code == 429 || response.code == 503) {
                val cooldown = mutex.withLock {
                    val nowMono = monoMs()
                    val delayMs = retryDelay(response.headers["Retry-After"], System.currentTimeMillis())
                    val next = Cooldown(nowMono + delayMs, response.code)
                    // An overlapping response must never shorten an existing host cooldown.
                    val effective = retryAt[url.host]?.takeIf { it.untilMonoMs > next.untilMonoMs } ?: next
                    retryAt[url.host] = effective
                    effective
                }
                val waitMs = (cooldown.untilMonoMs - monoMs()).coerceAtLeast(0)
                // Only short overloads are retried, at most twice. Rate limits and long
                // Retry-After values return immediately; delay remains cancellable on song changes.
                if (response.code != 503 || cooldown.code != 503 || retries >= 2 || waitMs > 5_000) {
                    throw unavailable(cooldown.code)
                }
                retries++
                delay(waitMs)
                continue
            }
            response.requireSuccess()
            return response.body
        }
    }

    companion object {
        private const val MAX_RETRY_DELAY_MS = 600_000L
        internal fun retryDelay(value: String?, now: Long): Long = (value?.toLongOrNull()?.takeIf { it in 0..604800 }?.times(1000)
            ?: runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - now }.getOrNull()
            ?: 60_000L).coerceIn(1_000L, MAX_RETRY_DELAY_MS)
        internal fun parseLyrics(body: String): List<LyricCandidate> = JSONArray(body).objects().take(40)
            .mapNotNull { runCatching { parseLyric(it) }.getOrNull() }.distinctBy { it.id }
        internal fun parseLyric(row: JSONObject): LyricCandidate {
            require(row.getLong("id") > 0 && row.getString("trackName").isNotBlank())
            fun content(key: String): String? = if (row.isNull(key)) null else row.optString(key).takeIf { it.isNotBlank() && it.toByteArray().size <= LrcParser.MAX_BYTES }
            return LyricCandidate(row.getLong("id"), row.getString("trackName").take(300), row.optString("artistName").take(300),
                row.optString("albumName").take(300), (row.optDouble("duration", 0.0).coerceIn(0.0, 86400.0) * 1000).toLong(),
                row.optBoolean("instrumental"), content("syncedLyrics"), content("plainLyrics"))
        }
        internal fun parseCovers(body: String): List<CoverCandidate> {
            val root = JSONObject(body)
            if (root.has("error") || !root.has("data")) throw MusicException(MusicFailure.UNAVAILABLE, "封面服务暂时不可用")
            return root.getJSONArray("data").objects().take(15).mapNotNull { row ->
                val album = row.optJSONObject("album") ?: return@mapNotNull null
                val url = album.optString("cover_big").takeIf(::safeCoverUrl) ?: return@mapNotNull null
                val id = row.optLong("id").takeIf { it > 0 } ?: return@mapNotNull null
                CoverCandidate(id, row.optString("title").take(300), row.optJSONObject("artist")?.optString("name").orEmpty().take(300),
                    album.optString("title").take(300), row.optLong("duration").coerceIn(0, 86400) * 1000, url)
            }.distinctBy { it.id }
        }
        fun safeCoverUrl(value: String): Boolean = runCatching {
            val uri = value.toHttpUrl()
            value.length <= 2048 && uri.isHttps && uri.username.isEmpty() && uri.password.isEmpty()
        }.getOrDefault(false)
    }
}

private fun org.json.JSONArray.objects(): List<org.json.JSONObject> = (0 until length()).mapNotNull(::optJSONObject)
