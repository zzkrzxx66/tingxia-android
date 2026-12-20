package com.tingxia.app.music.ui

import com.tingxia.app.music.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class MusicSearchState(
    val query: String = "", val items: List<MusicItem> = emptyList(), val loading: Boolean = false,
    val searched: Boolean = false, val nextPage: Int? = null, val error: String? = null,
    val qualityLoading: Set<String> = emptySet(),
)

/** Owns query generations so a late response can never append to another query. */
class MusicSearch(private val scope: CoroutineScope, private val enrich: suspend (MusicItem) -> MusicItem = { it },
    private val fetch: suspend (String, Int) -> MusicPage) {
    private val mutable = MutableStateFlow(MusicSearchState())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var qualityJob: Job? = null
    private val qualityLimit = Semaphore(4)
    private var generation = 0L
    private var failedPage = 1
    fun submit(query: String) {
        job?.cancel(); qualityJob?.cancel(); generation++
        val q = query.trim().take(100)
        mutable.value = MusicSearchState(query = q)
        if (q.isNotEmpty()) load(1)
    }
    fun more() { val s = mutable.value; if (!s.loading) s.nextPage?.let(::load) }
    fun retry() { if (!mutable.value.loading && mutable.value.query.isNotBlank()) load(failedPage) }
    private fun load(page: Int) {
        val epoch = generation
        val query = mutable.value.query
        failedPage = page
        mutable.value = mutable.value.copy(loading = true, searched = true, error = null)
        job = scope.launch {
            try {
                val result = withTimeout(45_000) { fetch(query, page) }
                ensureActive()
                if (epoch == generation) {
                    val rows = (if (page == 1) result.items else mutable.value.items + result.items).distinctBy { it.stableId }.take(1000)
                    mutable.value = mutable.value.copy(items = rows, loading = false,
                        nextPage = result.nextPage?.takeIf { it > page && it <= 50 && rows.size < 1000 })
                    enrichQualities(epoch)
                }
            } catch (_: TimeoutCancellationException) {
                if (epoch == generation) mutable.value = mutable.value.copy(loading = false, error = "搜索超时，请重试")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (epoch == generation) mutable.value = mutable.value.copy(loading = false,
                    error = if (error is MusicException) error.message else "搜索暂时不可用，请重试")
            }
        }
    }

    /** Show results immediately; some sources expose quality only through getMusicInfo. */
    private fun enrichQualities(epoch: Long) {
        qualityJob?.cancel()
        val pending = mutable.value.items.filter { it.platform == MusicPlatform.MUSICFREE && it.advertisedQualities().isEmpty() }
        mutable.value = mutable.value.copy(qualityLoading = pending.mapTo(mutableSetOf()) { it.stableId })
        qualityJob = scope.launch {
            coroutineScope {
                pending.forEach { song -> launch {
                    val updated = qualityLimit.withPermit {
                        try { withTimeoutOrNull(6_000) { enrich(song) } ?: song }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { song }
                    }
                    ensureActive()
                    if (epoch == generation) mutable.value = mutable.value.copy(
                        items = mutable.value.items.map { if (it.stableId == song.stableId) updated else it },
                        qualityLoading = mutable.value.qualityLoading - song.stableId)
                } }
            }
        }
    }
}
