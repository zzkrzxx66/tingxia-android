package com.tingxia.app.music.ui

import android.content.ContentResolver
import android.net.Uri
import com.tingxia.app.music.data.MusicTrackEntity
import com.tingxia.app.music.lyrics.*
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.playback.MusicPlaybackState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class MetadataUiState(val id: String? = null, val query: String = "", val loading: Boolean = false,
    val autoLoading: Boolean = false, val status: String = "", val error: String? = null,
    val lyrics: List<LyricCandidate> = emptyList(), val covers: List<CoverCandidate> = emptyList())

@OptIn(ExperimentalCoroutinesApi::class)
class MusicMetadataController(private val scope: CoroutineScope, private val repository: MusicMetadataRepository,
    playback: StateFlow<MusicPlaybackState>, private val notify: (String) -> Unit) {
    private val ids = playback.map { it.item?.stableId?.takeIf { _ -> it.hasMedia } }.distinctUntilChanged()
    val track = ids.flatMapLatest { id -> if (id == null) flowOf(null) else repository.observe(id) }
        .stateIn(scope, SharingStarted.Eagerly, null)
    val state = MutableStateFlow(MetadataUiState())
    private var searching: Job? = null
    private var automatic: Job? = null
    private var searchGeneration = 0L
    private val attempted = mutableSetOf<String>()
    init {
        scope.launch { ids.collect { id ->
            searchGeneration++; searching?.cancel(); automatic?.cancel()
            state.value = MetadataUiState(id = id)
            if (id != null) startAutomatic(id)
        } }
        scope.launch { track.filterNotNull().collect { row ->
            if (state.value.id == row.id && state.value.query.isBlank()) state.value = state.value.copy(query = row.displayTitle.take(200))
        } }
    }
    private fun startAutomatic(id: String, force: Boolean = false) {
        if (!force && !attempted.add(id)) return
        automatic?.cancel()
        state.value = state.value.copy(autoLoading = true, error = null)
        val epoch = searchGeneration
        automatic = scope.launch {
            try {
                val result = withTimeout(40_000) { repository.automatic(id) }
                ensureActive()
                if (state.value.id == id) state.value = state.value.copy(autoLoading = false, status = result.message,
                    lyrics = if (epoch == searchGeneration && state.value.lyrics.isEmpty()) result.candidates else state.value.lyrics)
            } catch (_: TimeoutCancellationException) {
                attempted.remove(id)
                if (state.value.id == id) state.value = state.value.copy(autoLoading = false, status = "自动查找超时，可手动重试")
            }
            catch (cancelled: CancellationException) {
                attempted.remove(id)
                throw cancelled
            }
            catch (_: Exception) {
                attempted.remove(id)
                if (state.value.id == id) state.value = state.value.copy(autoLoading = false, status = "自动查找暂时不可用，可手动搜索或导入 LRC")
            }
        }
    }
    fun query(value: String) {
        searchGeneration++; searching?.cancel()
        state.value = state.value.copy(query = value.take(200), loading = false, lyrics = emptyList(), covers = emptyList(), error = null)
    }
    fun search(covers: Boolean = false) {
        val before = state.value
        if (before.query.isBlank()) return
        searching?.cancel(); val epoch = ++searchGeneration
        state.value = before.copy(loading = true, error = null)
        searching = scope.launch {
            try {
                withTimeout(45_000) {
                    if (covers) {
                        val rows = repository.searchCovers(before.query)
                        ensureActive()
                        if (epoch == searchGeneration) state.value = state.value.copy(covers = rows, loading = false, status = if (rows.isEmpty()) "没有找到封面，可修改关键词" else "请核对歌曲、歌手与专辑后选择封面")
                    } else {
                        val rows = repository.searchLyrics(before.query)
                        ensureActive()
                        if (epoch == searchGeneration) state.value = state.value.copy(lyrics = rows, loading = false, status = if (rows.isEmpty()) "没有找到歌词，可修改关键词或导入 LRC" else "请核对歌手、版本与时长")
                    }
                }
            } catch (_: TimeoutCancellationException) { if (epoch == searchGeneration) state.value = state.value.copy(loading = false, error = "查找超时，请重试") }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { if (epoch == searchGeneration) state.value = state.value.copy(loading = false, error = if (error is MusicException) error.message else "查找失败，请重试") }
        }
    }
    fun choose(candidate: LyricCandidate) = edit { id ->
        repository.chooseLyrics(id, candidate)
        if (state.value.id == id) {
            automatic?.cancel()
            automatic = scope.launch { runCatching { repository.matchCover(id, candidate) } }
        }
    }
    fun cover(candidate: CoverCandidate) = edit { repository.chooseCover(it, candidate) }
    fun information(title: String, artist: String, cover: String) = edit { repository.information(it, title, artist, cover) }
    fun offset(delta: Long?) = edit { repository.offset(it, delta) }
    fun auto(enabled: Boolean) = edit { id -> repository.enableAutomatic(id, enabled); if (enabled) startAutomatic(id, true) }
    fun reset(field: String) = edit { repository.reset(it, field) }
    fun retryAutomatic() { state.value.id?.let { startAutomatic(it, true) } }
    fun import(id: String, resolver: ContentResolver, uri: Uri) = operation {
        val text = withContext(Dispatchers.IO) {
            resolver.openInputStream(uri)?.use { stream ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (buffer.size() <= LrcParser.MAX_BYTES) {
                    val count = stream.read(chunk, 0, minOf(chunk.size, LrcParser.MAX_BYTES + 1 - buffer.size()))
                    if (count < 0) break
                    buffer.write(chunk, 0, count)
                }
                val bytes = buffer.toByteArray()
                require(bytes.size <= LrcParser.MAX_BYTES) { "歌词文件不能超过 256 KB" }
                // Support UTF-8 and BOM-marked UTF-16 LRC exports.
                val charset = if (bytes.size >= 2 && ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                    (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))) Charsets.UTF_16 else Charsets.UTF_8
                bytes.toString(charset)
            } ?: error("无法读取文件")
        }
        repository.importLyrics(id, text); notify("歌词已导入")
    }
    private fun edit(block: suspend (String) -> Unit) { val id = state.value.id ?: return
        automatic?.cancel(); state.value = state.value.copy(autoLoading = false)
        operation { block(id) }
    }
    private fun operation(block: suspend () -> Unit) { scope.launch {
        try { block() } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { notify(if (error is IllegalArgumentException) error.message ?: "内容格式无效" else "修正未完成，请重试") }
    } }
}
