package com.tingxia.app.music.model

import org.json.JSONObject

/** Source identities are shared by library, queue and backup validation. */
object MusicIdentity {
    const val MAX_PLUGIN_DATA_BYTES = 32 * 1024

    fun validate(item: MusicItem) {
        require(when (item.platform) {
            MusicPlatform.LOCAL -> Regex("[a-f0-9]{64}").matches(item.videoId) && item.partId in LOCAL_AUDIO_EXTENSIONS
            MusicPlatform.BILIBILI -> Regex("BV[0-9A-Za-z]{10}").matches(item.videoId) &&
                item.partId.toLongOrNull()?.let { it > 0 } == true
            MusicPlatform.YOUTUBE -> Regex("[A-Za-z0-9_-]{11}").matches(item.videoId) && item.partId.isEmpty()
            MusicPlatform.MUSICFREE -> item.videoId.isNotBlank() && item.videoId.length <= 500 &&
                item.partId.isNotBlank() && item.partId.length <= 200
        }) { "音乐来源身份无效" }
        if (item.platform == MusicPlatform.MUSICFREE) {
            val data = requireNotNull(item.pluginData) { "缺少插件曲目数据，请重新搜索并添加" }
            require(data.toByteArray().size <= MAX_PLUGIN_DATA_BYTES) { "插件曲目数据过大" }
            val raw = try { JSONObject(data) } catch (_: Exception) { throw IllegalArgumentException("插件曲目数据格式无效") }
            require(raw.optString("id") == item.videoId && raw.optString("platform") == item.partId) {
                "插件曲目与来源不一致"
            }
        } else require(item.pluginData == null) { "音乐来源数据不一致" }
    }

    val LOCAL_AUDIO_EXTENSIONS = setOf("mp3", "flac", "m4a", "ogg", "wav", "aac", "opus")
}
