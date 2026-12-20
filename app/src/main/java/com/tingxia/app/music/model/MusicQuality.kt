package com.tingxia.app.music.model

import org.json.JSONObject

enum class MusicQuality(val key: String, val label: String, val rank: Int) {
    LOW("low", "低", 0), STANDARD("standard", "标准", 1), HIGH("high", "高品质", 2),
    LOSSLESS("super", "无损", 3), DOLBY("dolby", "杜比", 4), ATMOS("atmos", "空间音频", 4),
    HIRES("hires", "Hi-Res", 5), MASTER("master", "母带", 6);

    companion object {
        fun fromKey(key: String): MusicQuality? = when (key.trim().lowercase()) {
            "64k", "low" -> LOW
            "96k", "128k", "standard" -> STANDARD
            "192k", "256k", "320k", "high" -> HIGH
            "flac", "ape", "wav", "flac24bit", "lossless", "sq", "super" -> LOSSLESS
            "hires", "hi-res", "hr" -> HIRES
            "master", "vinyl" -> MASTER
            "atmos", "atmos_plus" -> ATMOS
            "dolby" -> DOLBY
            else -> null
        }
    }
}

/** Advertised song capabilities; these do not assert what a later playback request returns. */
fun MusicItem.advertisedQualities(): List<MusicQuality> {
    if (platform != MusicPlatform.MUSICFREE) return emptyList()
    val raw = pluginData ?: return emptyList()
    val qualities = runCatching { JSONObject(raw).optJSONObject("qualities") }.getOrNull() ?: return emptyList()
    return qualities.keys().asSequence().mapNotNull { key ->
        val value = qualities.opt(key)
        if (value == null || value == JSONObject.NULL || value == false) return@mapNotNull null
        if (value is JSONObject && value.has("size") && !isPositiveQualitySize(value.opt("size"))) return@mapNotNull null
        if (value is Number && value.toDouble() <= 0.0) return@mapNotNull null
        if (key == "vinyl" && partId == "netease") MusicQuality.HIRES else MusicQuality.fromKey(key)
    }.distinct().sortedBy { it.rank }.toList()
}

private fun isPositiveQualitySize(raw: Any?): Boolean = when (raw) {
    null, JSONObject.NULL -> false
    is Number -> raw.toDouble().let { it.isFinite() && it > 0.0 }
    is String -> {
        val match = Regex("""^\s*([0-9]+(?:\.[0-9]+)?)""").find(raw)
        val number = match?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        number != null && number > 0.0
    }
    else -> true
}

val MusicItem.highestQualityLabel: String get() = if (platform == MusicPlatform.LOCAL) "本地音频" else advertisedQualities().maxByOrNull { it.rank }?.label ?: "未知"

/** Skip a preference the song cannot offer; incomplete capabilities still allow lower common tiers. */
fun fallbackQualities(preferred: String, advertised: List<MusicQuality>): List<String> {
    val first = MusicQuality.fromKey(preferred) ?: MusicQuality.STANDARD
    val common = listOf(MusicQuality.LOSSLESS, MusicQuality.HIGH, MusicQuality.STANDARD, MusicQuality.LOW)
    val candidates = advertised.ifEmpty { common }
    val preferredTier = if (advertised.isEmpty() || first in advertised) listOf(first.key) else emptyList()
    val ceiling = candidates.maxOf { it.rank }
    return (preferredTier + candidates.filter { it.rank > first.rank }.sortedBy { it.rank }.map { it.key } +
        candidates.filter { it.rank <= first.rank }.sortedByDescending { it.rank }.map { it.key } +
        common.filter { it.rank <= ceiling }.map { it.key }).distinct()
}

fun musicSourceLabel(platform: String): String = when (platform) {
    "LOCAL" -> "本地音乐"
    "qq" -> "QQ音乐"; "kuwo" -> "酷我"; "kugou" -> "酷狗"; "migu" -> "咪咕"
    "netease" -> "网易云"; "qishui" -> "汽水"; "bilibili" -> "B站"
    else -> platform
}
