package com.tingxia.app.music.provider

import com.tingxia.app.music.model.*
import org.json.JSONArray
import org.json.JSONObject

data class BiliVideoPreview(val items: List<MusicItem>, val notice: String? = null)

/** Part IDs always come from the platform, including when only partial metadata is available. */
internal object BiliVideoDetails {
    fun view(data: JSONObject): BiliVideoPreview {
        val id = data.optString("bvid")
        if (!Regex("BV[0-9A-Za-z]{10}").matches(id)) incomplete()
        val owner = data.optJSONObject("owner")
        val base = MusicItem(MusicPlatform.BILIBILI, id, aid = data.optLong("aid"),
            title = data.optString("title"), artist = owner?.optString("name").orEmpty(),
            creatorId = owner?.optString("mid").orEmpty(), cover = https(data.optString("pic")))
        return BiliVideoPreview(parse(id, data.optJSONArray("pages"), base))
    }

    fun parts(id: String, pages: JSONArray?, hint: MusicItem?): BiliVideoPreview {
        val base = hint?.takeIf { it.platform == MusicPlatform.BILIBILI && it.videoId == id }
        return BiliVideoPreview(parse(id, pages, base),
            "视频完整信息暂不可用，已读取分 P 标题与时长。作者和封面仅显示已取得的信息，可稍后修正。")
    }

    private fun parse(id: String, pages: JSONArray?, base: MusicItem?): List<MusicItem> {
        if (!Regex("BV[0-9A-Za-z]{10}").matches(id) || pages == null) incomplete()
        if (pages.length() == 0) throw MusicException(MusicFailure.UNAVAILABLE, "此视频没有可播放的分 P")
        if (pages.length() > 1000) incomplete()
        val ids = mutableSetOf<Long>()
        val indices = mutableSetOf<Int>()
        return (0 until pages.length()).map { i ->
            val page = pages.optJSONObject(i) ?: incomplete()
            val cid = page.optLong("cid")
            val index = page.optInt("page")
            val duration = page.optLong("duration", -1)
            if (cid <= 0 || index <= 0 || duration !in 0..604800 || !ids.add(cid) || !indices.add(index)) incomplete()
            val title = if (pages.length() == 1 && !base?.title.isNullOrBlank()) base!!.title
                else page.optString("part").ifBlank { base?.title.orEmpty() }
            if (title.isBlank()) incomplete()
            (base ?: MusicItem(MusicPlatform.BILIBILI, id, title = title)).copy(
                partId = cid.toString(), partIndex = index, title = title.take(600), durationMs = duration * 1000,
                cover = base?.cover?.takeIf { it.isNotBlank() } ?: https(page.optString("first_frame")))
        }.sortedBy { it.partIndex }
    }

    private fun https(url: String) = when {
        url.startsWith("//") -> "https:$url"
        url.startsWith("http://") -> "https://${url.removePrefix("http://")}"
        else -> url
    }

    private fun incomplete(): Nothing = throw MusicException(MusicFailure.INCOMPLETE, "视频分 P 信息不完整，请重试")
}
