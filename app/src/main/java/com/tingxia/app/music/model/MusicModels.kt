package com.tingxia.app.music.model

enum class MusicPlatform(val label: String) { BILIBILI("B 站"), YOUTUBE("YouTube"), MUSICFREE("音乐插件"), LOCAL("本地音乐") }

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
    /** Original plugin object, passed back to its source without dropping unknown fields. */
    val pluginData: String? = null,
) {
    val stableId: String get() = if (platform == MusicPlatform.MUSICFREE) {
        "MUSICFREE:${java.net.URLEncoder.encode(partId, "UTF-8")}:${java.net.URLEncoder.encode(videoId, "UTF-8")}"
    } else "${platform.name}:$videoId:$partId"
    val sourceLabel: String get() = if (platform == MusicPlatform.MUSICFREE) musicSourceLabel(partId) else platform.label

}

data class MusicPage(val items: List<MusicItem>, val nextPage: Int? = null)

/** Music plugins may advertise old HTTP artwork endpoints that also serve HTTPS. */
fun String.secureMusicArtworkUrl(): String = if (startsWith("http://", ignoreCase = true)) "https://${substring(7)}" else this

// Intentionally not a data class: signed media URLs and headers must not appear in logs.
class ResolvedMusicAudio(
    val url: String,
    val mimeType: String?,
    val headers: Map<String, String> = emptyMap(),
    val backupUrls: List<String> = emptyList(),
    val requestedQuality: String? = null,
)

enum class MusicFailure { NETWORK, LOGIN, RESTRICTED, RATE_LIMITED, UNAVAILABLE, INCOMPLETE, CHANGED }
class MusicException(val kind: MusicFailure, message: String, val diagnosticCode: String? = null) : java.io.IOException(message)
