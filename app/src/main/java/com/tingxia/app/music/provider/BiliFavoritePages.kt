package com.tingxia.app.music.provider

import com.tingxia.app.music.model.FavoriteResource
import com.tingxia.app.music.model.FavoriteSnapshot
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.model.MusicFolder
import org.json.JSONArray
import org.json.JSONObject

/** Builds a complete read result; a partial page must never become a deletion baseline. */
internal class BiliFavoritePages(private val folderId: Long, private val accountId: String) {
    private val all = linkedMapOf<String, FavoriteResource>()
    private var expectedCount: Int? = null

    fun accept(data: JSONObject): FavoriteSnapshot? {
        val info = data.optJSONObject("info") ?: incomplete()
        if (info.optLong("id", -1) != folderId) incomplete()
        val owner = info.optJSONObject("upper")?.optString("mid")?.takeIf { it.isNotBlank() } ?: incomplete()
        if (owner != accountId) throw MusicException(MusicFailure.RESTRICTED, "此收藏夹不属于当前账号")
        if (!info.has("media_count") || info.optInt("media_count", -1) < 0) incomplete()
        val count = info.getInt("media_count")
        if (expectedCount != null && count != expectedCount) changed()
        expectedCount = count
        // Do not treat a missing/unknown pagination flag as the last page.
        val hasMore = data.opt("has_more") as? Boolean ?: incomplete()
        val raw = data.opt("medias")
        val list = when {
            raw is JSONArray -> (0 until raw.length()).map { raw.optJSONObject(it) ?: incomplete() }
            count == 0 && !hasMore && (raw == null || raw == JSONObject.NULL) -> emptyList()
            else -> incomplete()
        }
        for (entry in list) {
            val type = entry.optInt("type", -1)
            val aid = entry.optLong("id", entry.optLong("aid"))
            if (type <= 0 || aid <= 0) incomplete()
            val key = "$type:$aid"
            if (all.containsKey(key)) changed()
            all[key] = FavoriteResource(key, aid, entry.optString("bvid"), entry.optString("title"),
                https(entry.optString("cover")), entry.optLong("duration") * 1000,
                type == 2 && entry.optString("bvid").isNotBlank() && !entry.optString("title").contains("已失效"), type)
        }
        if (all.size > count) changed()
        if (hasMore) {
            if (list.isEmpty() || all.size >= count) incomplete()
            return null
        }
        if (all.size != count) incomplete()
        return FavoriteSnapshot(MusicFolder(folderId, info.optString("title"), count, https(info.optString("cover"))), all.values.toList())
    }

    private fun incomplete(): Nothing = throw MusicException(MusicFailure.INCOMPLETE, "收藏夹清单不完整，已保留本地内容")
    private fun changed(): Nothing = throw MusicException(MusicFailure.CHANGED, "收藏夹分页发生变化，请重试同步")
    private fun https(value: String): String = if (value.startsWith("//")) "https:$value" else value.replace("http://", "https://")
}
