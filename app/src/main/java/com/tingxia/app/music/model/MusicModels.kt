package com.tingxia.app.music.model

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

enum class MusicPlatform(val label: String) { BILIBILI("B 站"), YOUTUBE("YouTube") }

data class MusicItem(
    val platform: MusicPlatform,
    val videoId: String,
    val partId: String = "",
    val aid: Long = 0,
    val title: String,
    val artist: String = "",
    val creatorId: String = "",
    val cover: String = "",
    val durationMs: Long = 0,
    val partIndex: Int = 1,
) {
    val stableId: String get() = "${platform.name}:$videoId:$partId"
    val resourceKey: String? get() = aid.takeIf { platform == MusicPlatform.BILIBILI && it > 0 }?.let { "2:$it" }
    val webUrl: String get() = when (platform) {
        MusicPlatform.BILIBILI -> "https://www.bilibili.com/video/$videoId?p=$partIndex"
        MusicPlatform.YOUTUBE -> "https://www.youtube.com/watch?v=$videoId"
    }
}

data class MusicPage(val items: List<MusicItem>, val nextPage: Int? = null)
data class MusicCreator(val id: String, val name: String, val avatar: String = "", val following: Boolean = false)
data class MusicFolder(val id: Long, val name: String, val count: Int, val cover: String = "")
data class FavoriteResource(val key: String, val aid: Long, val bvid: String, val title: String, val cover: String, val durationMs: Long, val playable: Boolean, val type: Int = 2)
data class FavoriteSnapshot(val folder: MusicFolder, val resources: List<FavoriteResource>) {
    val keys: Set<String> get() = resources.mapTo(linkedSetOf()) { it.key }
}

// Intentionally not a data class: signed media URLs and headers must not appear in logs.
class ResolvedMusicAudio(
    val url: String,
    val mimeType: String?,
    val headers: Map<String, String> = emptyMap(),
    val backupUrls: List<String> = emptyList(),
)

enum class MusicFailure { NETWORK, LOGIN, RESTRICTED, RATE_LIMITED, UNAVAILABLE, INCOMPLETE, CHANGED }
class MusicException(val kind: MusicFailure, message: String, val diagnosticCode: String? = null) : java.io.IOException(message)

data class MusicLink(val platform: MusicPlatform, val videoId: String, val part: Int = 1, val startMs: Long = 0, val shortUrl: String? = null)

object MusicLinks {
    private val bv = Regex("BV[0-9A-Za-z]{10}")
    private val av = Regex("av[0-9]+", RegexOption.IGNORE_CASE)
    fun parse(text: String): MusicLink? {
        val trimmed = text.trim()
        if (bv.matches(trimmed) || av.matches(trimmed)) return MusicLink(MusicPlatform.BILIBILI, trimmed)
        val raw = Regex("https?://[^\\s<>]+", RegexOption.IGNORE_CASE)
            .find(trimmed)?.value?.trimEnd('。', '，', ')', '）', ']', '】', '"', '\'', '!', '！', ',', '.', '；', ';')
            ?: return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (uri.userInfo != null || uri.port !in listOf(-1, 443, 80)) return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val query = uri.rawQuery.orEmpty().split('&').mapNotNull {
            val pair = it.split('=', limit = 2)
            if (pair.size == 2) runCatching { pair[0] to URLDecoder.decode(pair[1], "UTF-8") }.getOrNull() else null
        }.toMap()
        val start = parseTime(query["t"] ?: query["start"] ?: "0")
        if (host == "b23.tv") return MusicLink(MusicPlatform.BILIBILI, "", shortUrl = raw)
        if (host in setOf("bilibili.com", "www.bilibili.com", "m.bilibili.com")) {
            val id = uri.path.orEmpty().split('/').firstOrNull { bv.matches(it) || av.matches(it) } ?: return null
            return MusicLink(MusicPlatform.BILIBILI, id, query["p"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1, start)
        }
        return null
    }

    private fun parseTime(value: String): Long {
        value.toLongOrNull()?.let { return it.coerceIn(0, 86_400) * 1000 }
        val match = Regex("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?").matchEntire(value) ?: return 0
        return match.groupValues.drop(1).zip(listOf(3600L, 60L, 1L)).sumOf { (number, unit) ->
            (number.toLongOrNull() ?: 0).coerceAtMost(86_400) * unit
        }.coerceAtMost(86_400) * 1000
    }
}
