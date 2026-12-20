package com.tingxia.app.music.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingxia.app.music.data.*
import com.tingxia.app.music.provider.MusicPluginRepository
import com.tingxia.app.music.model.advertisedQualities
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.marckuku.listentime.core.model.*
import io.github.marckuku.listentime.core.plugin.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.*
import javax.inject.Inject

internal val catalogSearchTypes = listOf(SearchType.Music, SearchType.Sheet, SearchType.Album, SearchType.Artist)
fun InstalledPlugin.catalogTypes(): List<SearchType> {
    val declared = (info.declared["supportedSearchType"] as? JsonArray)?.mapNotNull { SearchType.fromKey((it as? JsonPrimitive)?.contentOrNull) }
    return catalogSearchTypes.filter { declared == null || it in declared }
}
data class MusicCatalogPage(val items: List<PluginMedia> = emptyList(), val page: Int = 0,
    val loading: Boolean = false, val end: Boolean = false, val error: String? = null, val qualityLoading: Set<String> = emptySet())
data class MusicCatalogDetail(val entry: MusicCollection, val target: MusicCollection = entry,
    val songs: MusicCatalogPage = MusicCatalogPage(), val albums: MusicCatalogPage = MusicCatalogPage())

@HiltViewModel
class MusicCatalogViewModel @Inject constructor(val repository: MusicPluginRepository,
    private val library: MusicLibraryRepository, private val catalogStore: MusicCatalogStore) : ViewModel() {
    val plugins = repository.plugins
    val favorites = catalogStore.favorites
    val history = catalogStore.history
    val pages = MutableStateFlow<Map<String, MusicCatalogPage>>(emptyMap())
    val tags = MutableStateFlow<Map<String, SheetTags>>(emptyMap())
    val detail = MutableStateFlow<MusicCatalogDetail?>(null)
    val hasBackDetail = MutableStateFlow(false)
    val query = MutableStateFlow("")
    val source = MutableStateFlow("")
    val message = MutableStateFlow<String?>(null)
    val importBusy = MutableStateFlow(false)
    val importingError = MutableStateFlow<String?>(null)
    private val qualityLimit = kotlinx.coroutines.sync.Semaphore(4)
    private val searchLimit = kotlinx.coroutines.sync.Semaphore(3)
    private val jobs = mutableMapOf<String, Job>()
    private var detailJob: Job? = null
    private var activeSearchType: SearchType? = null
    private var detailLoadingAlbums = false
    private val detailCache = mutableMapOf<String, MusicCatalogDetail>()
    private val back = mutableListOf<MusicCatalogDetail>()
    init { viewModelScope.launch { repository.start(); catalogStore.start() } }
    fun searchKey(platform: String, type: SearchType) = "search:$platform:${type.key}:${query.value}"
    fun browseKey(platform: String, tag: SheetTag?, rankings: Boolean) = "browse:$platform:${if (rankings) "rank" else tag?.id.orEmpty()}"
    fun submit(raw: String) {
        val q = raw.trim().take(100)
        if (q != query.value) {
            jobs.keys.filter { it.startsWith("search:") || it.startsWith("qualities:search:") }.forEach { jobs.remove(it)?.cancel() }
            pages.update { it.filterKeys { key -> !key.startsWith("search:") } }
        }
        query.value = q
        if (q.isNotBlank()) work { catalogStore.record(q) }
    }
    fun clearHistory() = work { catalogStore.clearHistory() }
    fun cancelOtherSearchTypes(activeType: SearchType) {
        if (activeSearchType == activeType) return
        activeSearchType = activeType
        val keepSearchSegment = ":${activeType.key}:"
        val toCancel = jobs.keys.filter { key ->
            (key.startsWith("search:") || key.startsWith("qualities:search:")) && !key.contains(keepSearchSegment)
        }
        toCancel.forEach { key ->
            jobs.remove(key)?.cancel()
            val pageKey = key.removePrefix("qualities:")
            pages.update { all ->
                all[pageKey]?.let { cur ->
                    all + (pageKey to cur.copy(loading = false, qualityLoading = emptySet()))
                } ?: all
            }
        }
    }
    fun search(platform: String, type: SearchType, more: Boolean = false, retry: Boolean = false) {
        val q = query.value
        if (q.isBlank()) return
        cancelOtherSearchTypes(type)
        load(searchKey(platform, type), more, retry, permit = searchLimit) { page -> repository.measure(platform, "search") { repository.catalog.search(platform, q, page, type) } }
    }
    fun searchAll(type: SearchType, more: Boolean = false, retry: Boolean = false) {
        cancelOtherSearchTypes(type)
        plugins.value.orEmpty().filter { it.enabled && "search" in it.info.methods && type in it.catalogTypes() }.forEach {
            search(it.platform, type, more, retry)
        }
    }
    fun browse(platform: String, tag: SheetTag?, rankings: Boolean, more: Boolean = false, retry: Boolean = false) {
        load(browseKey(platform, tag, rankings), more, retry) { page ->
            if (rankings) PluginPage(repository.catalog.topLists(platform).flatMap { it.sheets }, true)
            else repository.catalog.sheets(platform, tag, page)
        }
        if (platform !in tags.value && !rankings) work {
            val found = repository.catalog.sheetTags(platform)
            tags.update { it + (platform to found) }
        }
    }
    private fun load(
        key: String,
        more: Boolean,
        retry: Boolean,
        permit: kotlinx.coroutines.sync.Semaphore? = null,
        fetch: suspend (Int) -> PluginPage<PluginMedia>,
    ) {
        val state = pages.value[key] ?: MusicCatalogPage()
        if (state.loading || jobs[key]?.isActive == true || (!retry && (state.error != null || state.end || (state.page > 0 && !more)))) return
        val page = state.page + 1
        pages.update { it + (key to state.copy(loading = true, error = null)) }
        jobs[key] = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (permit != null) {
                        permit.withPermit {
                            withTimeout(30_000) { repository.start(); fetch(page) }
                        }
                    } else {
                        withTimeout(30_000) { repository.start(); fetch(page) }
                    }
                }
                ensureActive()
                val items = (state.items + result.items).distinctBy { "${it.platform}:${it.id}" }.take(1000)
                pages.update { it + (key to MusicCatalogPage(items, page, end = result.isEnd || items.size == state.items.size || items.size >= 1000)) }
                enrichQualities(key)
            } catch (cancel: CancellationException) {
                if (cancel is TimeoutCancellationException) {
                    pages.update { it + (key to state.copy(loading = false, error = "加载超时，请重试")) }
                } else {
                    pages.update { all -> all[key]?.let { cur -> all + (key to cur.copy(loading = false)) } ?: all }
                    throw cancel
                }
            } catch (_: Exception) { pages.update { it + (key to state.copy(error = "此音乐源暂时不可用，请重试或更新音乐源")) } }
        }
    }
    private fun enrichQualities(key: String) {
        jobs["qualities:$key"]?.cancel()
        val pending = pages.value[key]?.items.orEmpty().filterIsInstance<MusicItem>().filter {
            runCatching { MusicPluginRepository.fromPlugin(it).advertisedQualities().isEmpty() }.getOrDefault(false)
        }
        pages.update { all -> all[key]?.let { all + (key to it.copy(qualityLoading = pending.mapTo(mutableSetOf()) { song -> song.id })) } ?: all }
        jobs["qualities:$key"] = viewModelScope.launch {
            try {
                coroutineScope { pending.forEach { song -> launch {
                    val updated = qualityLimit.withPermit {
                        try { withTimeoutOrNull(6_000) { withContext(Dispatchers.IO) { repository.catalog.musicInfo(song) } } ?: song }
                        catch (cancel: CancellationException) { throw cancel }
                        catch (_: Exception) { song }
                    }
                    ensureActive()
                    pages.update { all -> all[key]?.let { state -> all + (key to state.copy(
                        items = state.items.map { if (it.platform == song.platform && it.id == song.id) updated else it },
                        qualityLoading = state.qualityLoading - song.id)) } ?: all }
                } } }
            } catch (cancel: CancellationException) {
                pages.update { all -> all[key]?.let { state -> all + (key to state.copy(qualityLoading = emptySet())) } ?: all }
                throw cancel
            }
        }
    }
    fun open(item: PluginMedia, ranking: Boolean = false, resetStack: Boolean = false) {
        val kind = when (item) {
            is MusicSheet -> if (ranking) MusicCollectionKind.Ranking else MusicCollectionKind.Sheet
            is MusicAlbum -> MusicCollectionKind.Album
            is MusicArtist -> MusicCollectionKind.Artist
            else -> return
        }
        open(MusicCollection(kind, item), resetStack = resetStack)
    }
    fun open(entry: MusicCollection, resetStack: Boolean = false) {
        cancelDetailLoad()
        if (resetStack) {
            detail.value?.let { detailCache[it.entry.key] = it }
            back.clear()
        } else {
            detail.value?.let { back += it }
        }
        hasBackDetail.value = back.isNotEmpty()
        detail.value = detailCache[entry.key] ?: MusicCatalogDetail(entry)
        loadDetail()
    }
    fun resetDetails() {
        cancelDetailLoad()
        detail.value?.let { detailCache[it.entry.key] = it }
        back.clear()
        hasBackDetail.value = false
        detail.value = null
    }
    fun closeDetail(): Boolean {
        cancelDetailLoad()
        detail.value?.let { detailCache[it.entry.key] = it }
        detail.value = if (back.isEmpty()) null else back.removeAt(back.lastIndex)
        hasBackDetail.value = back.isNotEmpty()
        return detail.value != null
    }
    private fun cancelDetailLoad() {
        detailJob?.cancel(); detailJob = null
        // Cached/back-stack entries retain completed rows, never a request that no longer exists.
        detail.update { it?.copy(songs = it.songs.copy(loading = false), albums = it.albums.copy(loading = false)) }
    }
    fun loadDetail(albums: Boolean = false, more: Boolean = false, retry: Boolean = false) {
        if (detailJob?.isActive == true && detailLoadingAlbums != albums) cancelDetailLoad()
        val current = detail.value ?: return
        val before = if (albums) current.albums else current.songs
        if ((detailJob?.isActive == true && detailLoadingAlbums == albums) || (!retry && (before.error != null || before.end || (before.page > 0 && !more)))) return
        val target = current.target
        val page = before.page + 1
        fun edit(change: (MusicCatalogDetail) -> MusicCatalogDetail) {
            detail.update { value -> if (value?.target?.key == target.key) change(value) else value }
        }
        edit { if (albums) it.copy(albums = before.copy(loading = true, error = null)) else it.copy(songs = before.copy(loading = true, error = null)) }
        detailLoadingAlbums = albums
        detailJob = viewModelScope.launch {
            try {
                val (item, result) = withContext(Dispatchers.IO) { withTimeout(30_000) {
                    when (target.kind) {
                        MusicCollectionKind.Sheet -> repository.catalog.sheetDetail(target.item as MusicSheet, page).let { it.item to it.songs }
                        MusicCollectionKind.Ranking -> repository.catalog.topListDetail(target.item as MusicSheet, page).let { it.item to it.songs }
                        MusicCollectionKind.Album -> repository.catalog.albumDetail(target.item as MusicAlbum, page).let { it.item to it.songs }
                        MusicCollectionKind.Artist -> target.item to if (albums) repository.catalog.artistAlbums(target.item as MusicArtist, page) else repository.catalog.artistSongs(target.item as MusicArtist, page)
                    }
                } }
                ensureActive()
                val rows = (before.items + result.items).distinctBy { "${it.platform}:${it.id}" }.take(1000)
                val next = MusicCatalogPage(rows, page, end = result.isEnd || rows.size == before.items.size || rows.size >= 1000)
                edit { if (albums) it.copy(entry = MusicCollection(target.kind, item), albums = next) else it.copy(entry = MusicCollection(target.kind, item), songs = next) }
            } catch (cancel: CancellationException) {
                if (cancel !is TimeoutCancellationException) throw cancel
                edit { if (albums) it.copy(albums = before.copy(error = "加载超时，请重试")) else it.copy(songs = before.copy(error = "加载超时，请重试")) }
            } catch (_: Exception) {
                edit { if (albums) it.copy(albums = before.copy(error = "加载失败，请重试")) else it.copy(songs = before.copy(error = "加载失败，请重试")) }
            }
        }
    }
    fun toggleFavorite(entry: MusicCollection) = work { catalogStore.toggle(entry) }
    fun copyToLibrary(entry: MusicCollection, songs: List<MusicItem>) = work {
        library.importPlaylist(entry.item.titleText(), songs.map(MusicPluginRepository::fromPlugin))
        message.value = "已导入我的歌单"
    }
    fun importLink(text: String, platform: String, sheet: Boolean, onSong: (com.tingxia.app.music.model.MusicItem) -> Unit, onDone: () -> Unit) {
        if (importBusy.value) return
        importBusy.value = true; importingError.value = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { withTimeout(60_000) {
                    val link = Regex("https?://[^\\s\"」』】》。，]+", RegexOption.IGNORE_CASE).find(text)?.value?.trimEnd('.', ',', ')', ']') ?: text.trim()
                    if (sheet) {
                        val result = repository.catalog.importSheet(platform, link)
                        check(result.songs.isNotEmpty()) { "没有找到歌曲，请检查链接或选择其他来源" }
                        library.importPlaylist(result.title ?: "${platform}导入歌单", result.songs.map(MusicPluginRepository::fromPlugin))
                    } else {
                        val song = repository.catalog.importItem(platform, link) ?: error("没有找到歌曲，请检查链接或选择其他来源")
                        withContext(Dispatchers.Main) { onSong(MusicPluginRepository.fromPlugin(song)) }
                    }
                } }
                message.value = if (sheet) "歌单已导入我的音乐" else "已读取歌曲"
                onDone()
            } catch (cancel: CancellationException) {
                if (cancel !is TimeoutCancellationException) throw cancel
                importingError.value = "导入超时，请重试"
            } catch (error: Exception) { importingError.value = error.message?.takeIf { it.startsWith("没有找到") || it.startsWith("歌单") } ?: "导入失败，请检查来源和链接后重试" }
            finally { importBusy.value = false }
        }
    }
    fun openSongArtist(song: MusicItem, resetStack: Boolean = false, onOpened: (() -> Unit)? = null) = work {
        val artist = withTimeoutOrNull(10_000) { repository.catalog.findArtist(song, song.artist) }
        if (artist != null) {
            withContext(Dispatchers.Main) {
                open(artist, resetStack = resetStack)
                onOpened?.invoke()
            }
        } else {
            message.value = "没有找到歌手，请尝试搜索"
        }
    }
    fun openSongAlbum(song: MusicItem, resetStack: Boolean = false, onOpened: (() -> Unit)? = null) = work {
        val album = withTimeoutOrNull(10_000) { repository.catalog.findAlbum(song) }
        if (album != null) {
            withContext(Dispatchers.Main) {
                open(album, resetStack = resetStack)
                onOpened?.invoke()
            }
        } else {
            message.value = "没有找到专辑，请尝试搜索"
        }
    }
    private fun work(block: suspend () -> Unit) { viewModelScope.launch {
        try { withContext(Dispatchers.IO) { block() } }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { message.value = "操作未完成，请重试" }
    } }
}
