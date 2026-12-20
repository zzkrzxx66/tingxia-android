package com.tingxia.app.music.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingxia.app.music.lyrics.MusicMetadataRepository
import com.tingxia.app.music.playback.MusicPlaybackStore
import com.tingxia.app.music.provider.MusicPluginRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.marckuku.listentime.core.model.MusicItem
import io.github.marckuku.listentime.core.plugin.MusicComment
import io.github.marckuku.listentime.core.plugin.SearchType
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class MusicCommentsState(val items: List<MusicComment> = emptyList(), val page: Int = 0,
    val loading: Boolean = false, val end: Boolean = false, val error: String? = null)
@HiltViewModel
class MusicExtrasViewModel @Inject constructor(private val plugins: MusicPluginRepository,
    private val metadata: MusicMetadataRepository, private val store: MusicPlaybackStore) : ViewModel() {
    val lyricResults = MutableStateFlow<List<MusicItem>>(emptyList())
    val lyricLoading = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val comments = MutableStateFlow(MusicCommentsState())
    val lyricSources get() = plugins.lyrics.lyricSearchPlatforms()
    private var songId: String? = store.state.value.item?.stableId
    private var lyricGeneration = 0L
    private var commentsJob: Job? = null
    private var lyricJob: Job? = null
    init { viewModelScope.launch { store.state.map { it.item?.stableId }.distinctUntilChanged().collect { id ->
        if (id == songId) return@collect
        lyricGeneration++
        songId = id; commentsJob?.cancel(); lyricJob?.cancel(); comments.value = MusicCommentsState()
        lyricResults.value = emptyList(); lyricLoading.value = false; message.value = null
    } } }
    fun searchLyrics(platform: String, query: String) {
        val ticket = ++lyricGeneration
        lyricJob?.cancel(); lyricLoading.value = true; lyricResults.value = emptyList(); message.value = null
        lyricJob = viewModelScope.launch {
            try {
                lyricResults.value = withContext(Dispatchers.IO) { withTimeout(30_000) { plugins.catalog.search(platform, query.trim().take(100), 1, SearchType.Lyric).items.filterIsInstance<MusicItem>() } }
            } catch (cancel: CancellationException) { if (cancel !is TimeoutCancellationException) throw cancel; message.value = "搜索超时，请重试" }
            catch (_: Exception) { message.value = "此歌词来源暂不可用，请切换来源或重试" }
            finally { if (ticket == lyricGeneration) lyricLoading.value = false }
        }
    }
    fun chooseLyrics(match: MusicItem) {
        val id = songId ?: return
        val ticket = ++lyricGeneration
        lyricJob?.cancel(); lyricLoading.value = true
        lyricJob = viewModelScope.launch {
            try { withTimeout(30_000) { metadata.choosePluginLyrics(id, match) }; message.value = "已使用选定歌词" }
            catch (cancel: CancellationException) { if (cancel !is TimeoutCancellationException) throw cancel; message.value = "读取歌词超时，请重试" }
            catch (_: Exception) { message.value = "此候选暂无可用歌词，请选择其他结果" }
            finally { if (ticket == lyricGeneration) lyricLoading.value = false }
        }
    }
    fun loadComments(more: Boolean = false, retry: Boolean = false) {
        val current = comments.value
        if (commentsJob?.isActive == true || (!retry && (current.end || current.error != null || (current.page > 0 && !more)))) return
        val item = store.state.value.item ?: return
        val id = item.stableId
        comments.value = current.copy(loading = true, error = null)
        commentsJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { withTimeout(30_000) { plugins.lyrics.comments(MusicPluginRepository.toPlugin(item), current.page + 1) } }
                ensureActive()
                if (songId == id) {
                    val rows = (current.items + result.items).distinctBy { it.id ?: "${it.nickName}:${it.createAt}:${it.comment}" }
                    comments.value = MusicCommentsState(rows, current.page + 1, end = result.isEnd || rows.size == current.items.size)
                }
            } catch (cancel: CancellationException) {
                if (cancel !is TimeoutCancellationException) throw cancel
                if (songId == id) comments.value = current.copy(error = "评论加载超时，请重试")
            } catch (_: Exception) { if (songId == id) comments.value = current.copy(error = "评论暂不可用，请重试") }
        }
    }
}
