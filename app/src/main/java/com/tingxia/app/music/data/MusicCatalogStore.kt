package com.tingxia.app.music.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.marckuku.listentime.core.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import javax.inject.Inject
import javax.inject.Singleton

enum class MusicCollectionKind { Sheet, Ranking, Album, Artist }
data class MusicCollection(val kind: MusicCollectionKind, val item: PluginMedia) {
    val key get() = "${kind.name}:${musicKey(item.platform, item.id)}"
}
fun PluginMedia.titleText(): String = when (this) {
    is MusicItem -> title
    is MusicSheet -> title
    is MusicAlbum -> title
    is MusicArtist -> name
}
fun PluginMedia.coverUrl(): String = when (this) {
    is MusicItem -> artwork
    is MusicSheet -> coverUrl
    is MusicAlbum -> artwork
    is MusicArtist -> avatar
}.orEmpty()
fun PluginMedia.subtitleText(): String = when (this) {
    is MusicItem -> artist
    is MusicSheet -> artist
    is MusicAlbum -> artist
    is MusicArtist -> description
}
fun collectionFromJson(raw: JsonObject): MusicCollection? = runCatching {
    val kind = MusicCollectionKind.valueOf(raw.getValue("kind").jsonPrimitive.content)
    val platform = raw.getValue("platform").jsonPrimitive.content
    val data = raw.getValue("item").jsonObject
    val item = when (kind) {
        MusicCollectionKind.Sheet, MusicCollectionKind.Ranking -> MusicSheet.from(data, platform)
        MusicCollectionKind.Album -> MusicAlbum.from(data, platform)
        MusicCollectionKind.Artist -> MusicArtist.from(data, platform)
    } ?: return null
    MusicCollection(kind, item)
}.getOrNull()
fun MusicCollection.toJson() = buildJsonObject {
    put("kind", kind.name); put("platform", item.platform); put("item", item.raw)
}

/** Small durable catalogue bookmarks and history, independent of the local song library. */
@Singleton
class MusicCatalogStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("music_catalog", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val mutableFavorites = MutableStateFlow<List<MusicCollection>>(emptyList())
    private val mutableHistory = MutableStateFlow<List<String>>(emptyList())
    val favorites = mutableFavorites.asStateFlow()
    val history = mutableHistory.asStateFlow()
    private var started = false
    suspend fun start() = withContext(Dispatchers.IO) { lock.withLock {
        if (started) return@withLock
        mutableFavorites.value = runCatching {
            Json.parseToJsonElement(prefs.getString("favorites", "[]")!!).jsonArray
                .mapNotNull { collectionFromJson(it as? JsonObject ?: return@mapNotNull null) }.distinctBy { it.key }.take(100)
        }.getOrDefault(emptyList())
        mutableHistory.value = runCatching {
            Json.parseToJsonElement(prefs.getString("history", "[]")!!).jsonArray.map { it.jsonPrimitive.content }.take(20)
        }.getOrDefault(emptyList())
        started = true
    } }
    suspend fun toggle(entry: MusicCollection) = withContext(Dispatchers.IO) { start(); lock.withLock {
        require(entry.item.raw.toString().toByteArray().size <= 128 * 1024) { "此收藏信息过大，可导入为本地歌单" }
        val next = if (mutableFavorites.value.any { it.key == entry.key }) mutableFavorites.value.filterNot { it.key == entry.key }
            else (listOf(entry) + mutableFavorites.value).take(100)
        check(prefs.edit().putString("favorites", JsonArray(next.map { it.toJson() }).toString()).commit())
        mutableFavorites.value = next
    } }
    suspend fun record(query: String) = withContext(Dispatchers.IO) { start(); lock.withLock {
        val q = query.trim().take(100)
        if (q.isBlank()) return@withLock
        val next = (listOf(q) + mutableHistory.value.filterNot { it == q }).take(20)
        check(prefs.edit().putString("history", JsonArray(next.map(::JsonPrimitive)).toString()).commit())
        mutableHistory.value = next
    } }
    suspend fun clearHistory() = withContext(Dispatchers.IO) { start(); lock.withLock {
        check(prefs.edit().remove("history").commit()); mutableHistory.value = emptyList()
    } }
    suspend fun restore(entries: List<MusicCollection>) = withContext(Dispatchers.IO) { start(); lock.withLock {
        val next = (mutableFavorites.value + entries).distinctBy { it.key }.take(100)
        check(next.sumOf { it.item.raw.toString().toByteArray().size } <= 2 * 1024 * 1024)
        check(prefs.edit().putString("favorites", JsonArray(next.map { it.toJson() }).toString()).commit())
        mutableFavorites.value = next
    } }
}
