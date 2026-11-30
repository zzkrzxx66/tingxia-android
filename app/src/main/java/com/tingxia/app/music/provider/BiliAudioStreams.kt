package com.tingxia.app.music.provider

import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.model.ResolvedMusicAudio
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

internal object BiliAudioStreams {
    fun parse(data: JSONObject): ResolvedMusicAudio {
        val streams = data.optJSONObject("dash")?.optJSONArray("audio").objects()
        val selected = streams.sortedByDescending { it.optLong("bandwidth") }
            .firstOrNull { it.optString("codecs").startsWith("mp4a") }
            ?: streams.maxByOrNull { it.optLong("bandwidth") }
        val source = selected ?: data.optJSONArray("durl").objects().firstOrNull()
            ?: throw MusicException(MusicFailure.UNAVAILABLE, "此视频暂时没有可播放的音源，请在 B 站检查访问权限")
        // Backups must belong to the same stream: a seek offset cannot be reused across encodings.
        val urls = buildList {
            add(source.optString("baseUrl"))
            add(source.optString("base_url"))
            if (selected == null) add(source.optString("url"))
            for (key in listOf("backupUrl", "backup_url")) {
                val backups = source.optJSONArray(key) ?: continue
                for (index in 0 until backups.length()) add(backups.optString(index))
            }
        }.filter(::isSupportedUrl).distinct()
        if (urls.isEmpty()) throw MusicException(MusicFailure.UNAVAILABLE, "平台返回了尚不支持的音源地址")
        val mimeType = selected?.let { it.optString("mimeType").ifBlank { it.optString("mime_type").ifBlank { "audio/mp4" } } }
        return ResolvedMusicAudio(urls.first(), mimeType, BiliRequestHeaders.audio, urls.drop(1))
    }

    private fun isSupportedUrl(value: String): Boolean {
        val url = value.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
            listOf(".bilivideo.com", ".bilivideo.cn", ".akamaized.net", ".szbdyd.com").any(url.host::endsWith)
    }
}
