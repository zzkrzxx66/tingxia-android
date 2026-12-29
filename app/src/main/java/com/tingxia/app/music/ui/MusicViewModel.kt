package com.tingxia.app.music.ui

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingxia.app.music.data.*
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.playback.*
import com.tingxia.app.music.lyrics.MusicMetadataRepository
import com.tingxia.app.player.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

data class MusicImportState(
    val open: Boolean = false,
    val text: String = "",
    val loading: Boolean = false,
    val saving: Boolean = false,
    val preview: MusicLinkPreview? = null,
    val selected: Int = 0,
    val error: String? = null,
    val searchHint: MusicItem? = null,
)

data class PlaylistVisualSummary(
    val count: Int = 0,
    val covers: List<String> = emptyList(),
    val totalDurationMs: Long = 0L,
)

@HiltViewModel
class MusicViewModel @Inject constructor(
    private val repository: MusicLibraryRepository,
    private val controller: PlayerController,
    private val store: MusicPlaybackStore,
    metadataRepository: MusicMetadataRepository,
    private val mediaPreferences: com.tingxia.app.data.repo.MediaPreferencesRepository,
    private val plugins: com.tingxia.app.music.provider.MusicPluginRepository,
    val downloads: com.tingxia.app.music.download.MusicDownloadRepository,
) : ViewModel() {
    val musicExtraPanel = MutableStateFlow<String?>(null)
    fun openExtraPanel(panel: String?) { musicExtraPanel.value = panel }
    fun supportsComments() = playback.value.item?.partId?.let(plugins.lyrics::supportsComments) == true
    val lyricFontSize = mediaPreferences.lyricFontSize
    fun setLyricFontSize(value: Int) = work { mediaPreferences.setLyricFontSize(value) }
    val playback = store.state
    fun playbackDiagnosticReport(): String = buildString {
        appendLine("听匣 ${com.tingxia.app.BuildConfig.VERSION_NAME} (${com.tingxia.app.BuildConfig.VERSION_CODE}) · Android API ${android.os.Build.VERSION.SDK_INT}")
        val state = playback.value
        state.item?.let { appendLine("曲目：${it.stableId}"); appendLine("来源：${it.sourceLabel}") }
        appendLine("播放位置：${state.positionMs} ms")
        state.error?.let { appendLine("错误：$it") }
        appendLine("以下记录不包含账号凭据或临时音源地址：")
        append(store.report.value)
    }
    val tracks = repository.tracks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val playlists = repository.playlists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val liked = repository.liked.map { rows -> rows.map { it.id }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val likedTracks = repository.liked
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val playlistSummaries: StateFlow<Map<Long, PlaylistVisualSummary>> = combine(
        repository.playlistEntries(),
        tracks, playlists,
    ) { entries, allTracks, allPlaylists ->
        val byId = allTracks.associateBy { it.id }
        val byPlaylist = allPlaylists.associateBy { it.id }
        entries.groupBy { it.playlistId }.mapValues { (playlistId, list) ->
            val resolved = list.mapNotNull { byId[it.trackId] }
            PlaylistVisualSummary(
                count = resolved.size,
                covers = byPlaylist[playlistId]?.customCover?.let { listOf(it) } ?: resolved.map { it.displayCover }.filter { it.isNotBlank() }.distinct().take(4),
                totalDurationMs = resolved.sumOf { it.durationMs.coerceAtLeast(0L) },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val savedQueue = repository.savedQueue
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val selectedPlaylist = MutableStateFlow<Long?>(null)
    @OptIn(ExperimentalCoroutinesApi::class)
    val playlistTracks = selectedPlaylist.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.playlistTracks(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val importState = MutableStateFlow(MusicImportState())
    val message = MutableStateFlow<String?>(null)
    val deletingTrack = MutableStateFlow<String?>(null)
    val selectedSource = MutableStateFlow("")
    val searchSources = plugins.plugins.map { installed ->
        installed.orEmpty()
            .filter { it.enabled && "search" in it.info.methods }
            .map { com.tingxia.app.music.provider.MusicSearchSource("plugin:${it.platform}", com.tingxia.app.music.model.musicSourceLabel(it.platform)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000),
        emptyList())
    val search = MusicSearch(viewModelScope, enrich = repository::qualityInfo) { query, page -> repository.search(query, page, selectedSource.value) }
    fun selectSource(source: String) {
        if (source == selectedSource.value) return
        selectedSource.value = source
        search.submit(search.state.value.query)
    }
    init {
        work { plugins.start() }
        work { downloads.start() }
        viewModelScope.launch {
            plugins.plugins.filterNotNull().collect { installed ->
                val selected = selectedSource.value
                if (installed.none { it.enabled && "search" in it.info.methods && "plugin:${it.platform}" == selected }) {
                    selectedSource.value = installed.firstOrNull { it.enabled && "search" in it.info.methods }?.let { "plugin:${it.platform}" }.orEmpty()
                    search.submit("")
                }
            }
        }
    }
    val metadata = MusicMetadataController(viewModelScope, metadataRepository, playback) { message.value = it }
    private var importGeneration = 0L

    fun closeImport() { importGeneration++; importState.value = MusicImportState() }
    fun previewResult(item: MusicItem) {
        importGeneration++
        importState.value = MusicImportState(open = true, preview = MusicLinkPreview(listOf(item), 0, 0))
    }
    val builtinSources = plugins.builtinState
    val defaultQuality = mediaPreferences.pluginQuality
    val cellularQuality = mediaPreferences.cellularPluginQuality
    fun setCellularQuality(value: String) = work { mediaPreferences.setCellularPluginQuality(value) }
    fun ensureBuiltinSources() = work { plugins.ensureBuiltinSubscription() }
    fun retryBuiltinSources() = work { plugins.ensureBuiltinSubscription(retry = true) }
    fun switchQuality(quality: String) = command("quality", bundleOf("quality" to quality))
    fun saveImport(action: String, onPlayed: () -> Unit, playlistId: Long? = null) {
        val state = importState.value
        if (state.saving) return
        val item = state.preview?.items?.getOrNull(state.selected) ?: return
        val epoch = importGeneration
        importState.value = state.copy(saving = true)
        work {
            try {
                repository.save(item, refreshSource = true, partialSource = state.preview.notice != null)
                when (action) {
                    "play" -> { playIds(listOf(item.stableId), 0, state.preview.startMs); onPlayed() }
                    "next" -> check(controller.musicQueueCommand("enqueue", bundleOf("id" to item.stableId, "next" to true))) { store.state.value.error ?: "加入队列失败，请重试" }
                    "playlist" -> repository.addToPlaylist(requireNotNull(playlistId), item)
                }
                if (epoch == importGeneration) closeImport()
                message.value = when (action) { "next" -> "已保存并加入下一首"; "playlist" -> "已加入歌单"; else -> "已保存到音乐资料库" }
            } finally { if (epoch == importGeneration) importState.value = importState.value.copy(saving = false) }
        }
    }
    fun play(rows: List<MusicTrackSummary>, index: Int = 0, shuffle: Boolean = false) = work {
        if (rows.isNotEmpty()) {
            val (slice, playIndex) = selectMusicQueue(rows, index, shuffle)
            playIds(slice.map { it.id }, playIndex, shuffle = shuffle)
            if (rows.size > MusicQueueSnapshot.MAX_ENTRIES) message.value = "本次队列已加入 500 首歌曲"
        }
    }
    fun playShuffled(rows: List<MusicTrackSummary>) = play(rows, index = 0, shuffle = true)
    fun playItems(items: List<MusicItem>, index: Int = 0, shuffle: Boolean = false) = work {
        val targetId = items.getOrNull(index)?.stableId
        val deduped = items.distinctBy { it.stableId }
        if (deduped.isNotEmpty()) {
            val targetIndex = targetId?.let { id -> deduped.indexOfFirst { it.stableId == id } }
                ?.takeIf { it >= 0 } ?: index.coerceIn(deduped.indices)
            val (slice, playIndex) = selectMusicQueue(deduped, targetIndex, shuffle)
            playTransientItems(slice, playIndex, shuffle = shuffle)
            if (deduped.size > MusicQueueSnapshot.MAX_ENTRIES) message.value = "本次队列已加入 500 首歌曲"
        }
    }
    fun playDownload(item: MusicItem, quality: String) = work {
        playTransientItems(listOf(item), 0, downloadQuality = quality)
    }
    fun saveItems(items: List<MusicItem>) = work { repository.saveSongs(items); message.value = "已保存到我的音乐" }
    fun downloadSongs(items: List<MusicItem>, quality: String = downloads.quality.value) = work {
        downloads.enqueue(items, quality); message.value = "已加入音乐下载队列"
    }
    fun downloadAction(action: String, key: String? = null) = work {
        when (action) {
            "pause" -> downloads.pause(key)
            "resume" -> downloads.resume(key)
            "remove" -> downloads.remove(requireNotNull(key))
            "clearCache" -> { downloads.audio.clear(); message.value = "音乐缓存已清理" }
        }
    }
    fun setDownloadQuality(value: String) = work { downloads.setQuality(value) }
    fun setMusicDownloadWifiOnly(value: Boolean) = work { downloads.setWifiOnly(value) }
    private suspend fun playIds(ids: List<String>, index: Int, position: Long = 0, shuffle: Boolean = false) {
        check(controller.musicQueueCommand("play", Bundle().apply {
            putStringArrayList("ids", ArrayList(ids))
            putInt("index", index)
            putLong("position", position)
            putBoolean("shuffle", shuffle)
        })) { "播放服务暂时不可用" }
    }
    private suspend fun playTransientItems(items: List<MusicItem>, index: Int, position: Long = 0, shuffle: Boolean = false, downloadQuality: String? = null) {
        val token = store.stageItems(items)
        val ok = try {
            controller.musicQueueCommand("playItems", Bundle().apply {
                putString("token", token)
                downloadQuality?.let { putString("downloadQuality", it) }
                putInt("index", index)
                putLong("position", position)
                putBoolean("shuffle", shuffle)
            })
        } catch (error: Throwable) {
            store.discardItems(token)
            throw error
        }
        if (!ok) {
            store.discardItems(token)
            error("播放服务暂时不可用")
        }
    }
    fun resume() = command("resume")
    fun toggle() = work { controller.toggleMusic() }
    fun retry() = work { controller.refreshMusic() }
    fun clearQueue() = work { controller.stopMusic() }
    fun next() = command("next")
    fun previous() = command("previous")
    fun seek(position: Long) = command("seek", bundleOf("position" to position))
    fun select(entry: String) = command("select", bundleOf("id" to entry))
    fun remove(entry: String) = command("remove", bundleOf("id" to entry))
    fun move(entry: String, delta: Int) = command("move", bundleOf("id" to entry, "delta" to delta))
    fun enqueue(item: MusicItem, next: Boolean) = work {
        val token = store.stageItems(listOf(item))
        val ok = try {
            controller.musicQueueCommand("enqueueItem", bundleOf("token" to token, "next" to next))
        } catch (error: Throwable) {
            store.discardItems(token)
            throw error
        }
        if (!ok) {
            store.discardItems(token)
            error(store.state.value.error ?: "加入队列失败，请重试")
        }
        message.value = if (next) "已加入下一首" else "已加入队列末尾"
    }
    fun cycleRepeat() = command("modes", bundleOf("repeat" to when (playback.value.repeatMode) { 0 -> 2; 2 -> 1; else -> 0 }, "shuffle" to playback.value.shuffleEnabled))
    fun shuffle() = command("modes", bundleOf("repeat" to playback.value.repeatMode, "shuffle" to !playback.value.shuffleEnabled))
    fun like(item: MusicItem) = work { repository.toggleLike(item) }
    fun createPlaylist(name: String) = work { selectedPlaylist.value = repository.createPlaylist(name) }
    fun setPlaylistCover(id: Long, url: String) = work { repository.setPlaylistCover(id, url) }
    fun movePlaylist(id: Long, delta: Int) = work { repository.movePlaylist(id, delta) }
    fun renamePlaylist(id: Long, name: String) = work { repository.renamePlaylist(id, name) }
    fun deletePlaylist(id: Long) = work {
        if (selectedPlaylist.value == id) selectedPlaylist.value = null
        repository.deletePlaylist(id)
        message.value = "歌单已删除"
    }
    fun addToPlaylist(id: Long, item: MusicItem) = work { repository.addToPlaylist(id, item); message.value = "已加入歌单" }
    fun removeFromPlaylist(id: Long, track: String) = work { repository.removeFromPlaylist(id, track) }
    fun deleteTrack(id: String) {
        if (deletingTrack.value != null || bulkBusy.value) return
        deletingTrack.value = id
        work {
            try {
                check(controller.musicQueueCommand("delete", bundleOf("id" to id))) { "未能移除歌曲" }
                message.value = "已从资料库移除"
            } finally { deletingTrack.value = null }
        }
    }
    val bulkBusy = MutableStateFlow(false)
    private var bulkJob: kotlinx.coroutines.Job? = null
    fun cancelBulk() { bulkJob?.cancel() }
    private fun bulk(block: suspend () -> Unit) {
        if (bulkBusy.value) return
        bulkBusy.value = true
        bulkJob = viewModelScope.launch {
            try { block() }
            catch (cancelled: CancellationException) { message.value = "批量操作已取消"; throw cancelled }
            catch (error: Exception) { message.value = error.message ?: "批量操作未完成" }
            finally { bulkBusy.value = false }
        }
    }
    fun addManyToPlaylist(id: Long, tracks: List<String>) = bulk {
        repository.addManyToPlaylist(id, tracks); message.value = "已加入歌单"
    }
    fun removeManyFromPlaylist(id: Long, tracks: List<String>) = bulk {
        repository.removeManyFromPlaylist(id, tracks); message.value = "已从歌单移除"
    }
    fun moveInPlaylist(id: Long, track: String, delta: Int) = work { repository.moveInPlaylist(id, track, delta) }
    fun deleteTracks(ids: List<String>, onDone: () -> Unit) {
        if (bulkBusy.value || deletingTrack.value != null) return
        bulkBusy.value = true
        bulkJob = viewModelScope.launch {
            var removed = 0
            try {
                runAcknowledgedBatch(ids.distinct(), { id ->
                    check(controller.musicQueueCommand("delete", bundleOf("id" to id))) { "移除失败" }
                }, { removed++ })
                message.value = "已移除 $removed 首歌曲"
                onDone()
            } catch (cancelled: CancellationException) { message.value = "已移除 $removed 首，已取消后续操作"; throw cancelled }
            catch (_: Exception) { message.value = "已移除 $removed 首，其余未完成，请重试" }
            finally { bulkBusy.value = false }
        }
    }
    private fun command(action: String, args: Bundle = Bundle()) = work {
        check(controller.musicQueueCommand(action, args)) { "播放服务暂时不可用" }
    }
    private fun work(block: suspend () -> Unit) { viewModelScope.launch {
        try { block() } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { message.value = if (error is IllegalArgumentException) error.message else "操作未完成，请重试" }
    } }
}
