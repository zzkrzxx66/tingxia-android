package com.tingxia.app.music.playback

import com.tingxia.app.music.model.MusicItem
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MusicQueueEntry(val id: String = "music:${UUID.randomUUID()}", val item: MusicItem)

data class MusicQueueSnapshot(
    val entries: List<MusicQueueEntry>,
    val currentId: String,
    val positionMs: Long = 0,
    val repeatMode: Int = 0,
    val shuffleEnabled: Boolean = false,
    val shuffleOrder: List<String> = entries.map { it.id },
    val active: Boolean = true,
) {
    val index get() = entries.indexOfFirst { it.id == currentId }
    val current get() = entries[index]
    val orderedEntries get() = if (shuffleEnabled) entries.associateBy { it.id }.let { byId -> shuffleOrder.map { byId.getValue(it) } } else entries
    /** Remove every occurrence; when current is removed prefer the next survivor in playback order. */
    fun withoutTrack(trackId: String): MusicQueueSnapshot? {
        val remaining = entries.filterNot { it.item.stableId == trackId }
        if (remaining.size == entries.size) return this
        if (remaining.isEmpty()) return null
        val ids = remaining.map { it.id }.toSet()
        val next = if (currentId in ids) currentId else {
            val ordered = orderedEntries
            ordered.drop(ordered.indexOfFirst { it.id == currentId } + 1).firstOrNull { it.id in ids }?.id
                ?: ordered.last { it.id in ids }.id
        }
        return copy(entries = remaining, currentId = next, positionMs = if (next == currentId) positionMs else 0,
            shuffleOrder = shuffleOrder.filter { it in ids })
    }
    fun validate(): MusicQueueSnapshot {
        require(entries.isNotEmpty() && entries.size <= MAX_ENTRIES) { "队列最多支持 $MAX_ENTRIES 首歌曲" }
        require(entries.all { it.id.startsWith("music:") && it.id.length in 7..100 })
        val ids = entries.map { it.id }.toSet()
        require(ids.size == entries.size && currentId in ids) { "队列条目无效" }
        require(shuffleOrder.size == entries.size && shuffleOrder.toSet() == ids) { "随机播放顺序无效" }
        require(repeatMode in 0..2)
        return this
    }
    companion object { const val MAX_ENTRIES = 500 }
}

/** v2 stores an entire queue; v1 single-song records are upgraded when read. */
object MusicQueueCodec {
    fun encode(queue: MusicQueueSnapshot): String = JSONObject().apply {
        queue.validate()
        put("version", 2); put("active", queue.active); put("currentId", queue.currentId)
        put("positionMs", queue.positionMs.coerceAtLeast(0)); put("repeatMode", queue.repeatMode)
        put("shuffleEnabled", queue.shuffleEnabled); put("shuffleOrder", JSONArray(queue.shuffleOrder))
        put("entries", JSONArray().apply { queue.entries.forEach { entry -> put(JSONObject().apply {
            put("id", entry.id); put("item", JSONObject(MusicResumeCodec.encode(MusicResumeSnapshot(entry.item, 0))))
        }) } })
    }.toString()

    fun decode(value: String): MusicQueueSnapshot {
        val json = JSONObject(value)
        if (json.getInt("version") == 1) {
            val old = MusicResumeCodec.decode(value)
            val entry = MusicQueueEntry(item = old.item)
            return MusicQueueSnapshot(listOf(entry), entry.id, old.positionMs, active = old.active)
        }
        require(json.getInt("version") == 2) { "不支持的音乐队列版本" }
        val rows = json.getJSONArray("entries")
        require(rows.length() in 1..MusicQueueSnapshot.MAX_ENTRIES)
        val entries = (0 until rows.length()).map { index -> rows.getJSONObject(index).let {
            MusicQueueEntry(it.getString("id"), MusicResumeCodec.decode(it.getJSONObject("item").toString()).item)
        } }
        val order = json.getJSONArray("shuffleOrder")
        return MusicQueueSnapshot(entries, json.getString("currentId"), json.getLong("positionMs").coerceAtLeast(0),
            json.getInt("repeatMode"), json.getBoolean("shuffleEnabled"),
            (0 until order.length()).map { order.getString(it) }, json.getBoolean("active")).validate()
    }
}
