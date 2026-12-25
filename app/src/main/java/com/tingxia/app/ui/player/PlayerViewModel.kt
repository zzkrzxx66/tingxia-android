package com.tingxia.app.ui.player

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.tingxia.app.R
import com.tingxia.app.data.model.Bookmark
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.data.model.ChapterFilter
import com.tingxia.app.data.repo.BookRepository
import com.tingxia.app.data.repo.BookmarkRepository
import com.tingxia.app.data.repo.ChapterTextRepository
import com.tingxia.app.player.BookAudioEnhanceMode
import com.tingxia.app.player.CacheManager
import com.tingxia.app.player.PlayerController
import com.tingxia.app.player.PlayerUiState
import com.tingxia.app.player.SeekOffsets
import com.tingxia.app.player.SleepTimerScope
import com.tingxia.app.ui.chapters.ChapterListControls
import com.tingxia.app.ximalaya.XimalayaCommentsUiState
import com.tingxia.app.ximalaya.XimalayaErrorMapper
import com.tingxia.app.ximalaya.XimalayaSessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.marckuku.listentime.core.protocol.TrackComment
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import com.tingxia.app.data.policy.LatestRequest
import javax.inject.Inject

const val UNDO_SEEK_MIN_DELTA_MS = 5_000L
const val UNDO_SEEK_AUTO_DISMISS_MS = 6_000L
private const val XIMALAYA_FAVORITE_SYNC_MAX_PAGES = 8

data class UndoSeekPoint(
    val bookId: Long,
    val chapterId: Long,
    val positionMs: Long,
    val chapterTitle: String,
    val label: String,
)

internal enum class PreviousChapterUndoKind {
    NONE,
    RESTART_CHAPTER,
    PREVIOUS_CHAPTER,
}

internal fun resolvePreviousChapterUndo(
    hasChapter: Boolean,
    chapterIndex: Int,
    beforePositionMs: Long,
    didSwitchChapter: Boolean,
    minDeltaMs: Long = UNDO_SEEK_MIN_DELTA_MS,
): PreviousChapterUndoKind {
    if (!hasChapter) return PreviousChapterUndoKind.NONE
    return if (didSwitchChapter) {
        if (chapterIndex > 0) PreviousChapterUndoKind.PREVIOUS_CHAPTER else PreviousChapterUndoKind.NONE
    } else {
        if (beforePositionMs >= minDeltaMs) PreviousChapterUndoKind.RESTART_CHAPTER else PreviousChapterUndoKind.NONE
    }
}

fun shouldRecordUndoSeek(
    currentChapterId: Long?,
    targetChapterId: Long?,
    currentPosMs: Long,
    targetPosMs: Long,
    minDeltaMs: Long = UNDO_SEEK_MIN_DELTA_MS,
): Boolean {
    if (currentChapterId == null) return false
    if (targetChapterId != null && targetChapterId != currentChapterId) return true
    return kotlin.math.abs(targetPosMs - currentPosMs) >= minDeltaMs
}

data class ChapterPickerPlaybackSnapshot(
    val chapterId: Long? = null,
    val progressFraction: Float? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
)

private fun PlayerUiState.toPickerPlaybackSnapshot(): ChapterPickerPlaybackSnapshot {
    val progress = durationMs.takeIf { it > 0L }?.let {
        ((positionMs * 100L) / it).toInt() / 100f
    }
    return ChapterPickerPlaybackSnapshot(
        chapterId = chapterId,
        progressFraction = progress,
        isPlaying = isPlaying,
        isLoading = isPreparing || isBuffering,
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext private val app: Context,
    private val playerController: PlayerController,
    private val bookmarkRepository: BookmarkRepository,
    private val bookRepository: BookRepository,
    private val downloads: com.tingxia.app.download.DownloadRepository,
    private val chapterTextRepository: ChapterTextRepository,
    private val cacheManager: CacheManager,
    private val preferences: com.tingxia.app.data.repo.UserPreferencesRepository,
    private val ximalayaSession: XimalayaSessionManager,
) : ViewModel() {

    val downloadMessage = downloads.message

    val state: StateFlow<PlayerUiState> = playerController.state

    val miniBookMeta: StateFlow<MiniBookMetadata> = state
        .map { it.toMiniBookMetadata() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, state.value.toMiniBookMetadata())

    val pickerPlaybackSnapshot: StateFlow<ChapterPickerPlaybackSnapshot> = state
        .map { it.toPickerPlaybackSnapshot() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, state.value.toPickerPlaybackSnapshot())

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    // ---- read-along chapter text ------------------------------------------------------

    data class ChapterTextUiState(
        val visible: Boolean = false,
        val loading: Boolean = false,
        val chapterTitle: String = "",
        val chapterId: Long = 0L,
        val timeline: com.tingxia.app.data.remote.FqChapterTimeline? = null,
        val error: String? = null,
    )

    private val _chapterText = MutableStateFlow(ChapterTextUiState())
    val chapterText: StateFlow<ChapterTextUiState> = _chapterText.asStateFlow()

    private data class TextKey(val bookId: Long, val chapterId: Long, val toneId: String)
    private val textRequests = LatestRequest<TextKey>()
    private var textJob: Job? = null
    private var loadedTextKey: TextKey? = null
    private fun currentTextKey(): TextKey? = state.value.let {
        TextKey(it.bookId ?: return null, it.chapterId ?: return null, it.toneId)
    }
    private val liveBook = state.map { it.bookId }.distinctUntilChanged().flatMapLatest { id ->
        if (id == null) flowOf(null) else bookRepository.observeBook(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val globalDefaultSpeed = preferences.defaultSpeed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1f)
    val readingFontSize = preferences.readingFontSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 17f)
    fun setReadingFontSize(size: Float) { viewModelScope.launch { preferences.setReadingFontSize(size) } }

    // ---- audiobook preferences & quick toggles ----------------------------------------

    val skipSilenceEnabled: StateFlow<Boolean> = preferences.skipSilenceEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setSkipSilenceEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSkipSilenceEnabled(enabled) }
    }

    val seekBackwardSeconds: StateFlow<Int> = preferences.seekBackwardSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SeekOffsets.DEFAULT_BACKWARD_SECONDS)

    val seekForwardSeconds: StateFlow<Int> = preferences.seekForwardSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SeekOffsets.DEFAULT_FORWARD_SECONDS)

    val bookAudioEnhanceMode: StateFlow<BookAudioEnhanceMode> = preferences.bookAudioEnhanceMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BookAudioEnhanceMode.OFF)

    fun setBookAudioEnhanceMode(mode: BookAudioEnhanceMode) {
        viewModelScope.launch { preferences.setBookAudioEnhanceMode(mode) }
    }

    val sleepFadeOutEnabled: StateFlow<Boolean> = preferences.sleepFadeOutEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val sleepShakeToExtend: StateFlow<Boolean> = preferences.sleepShakeToExtend
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    // ---- bookmarks & undo seek --------------------------------------------------------

    val bookmarks: StateFlow<List<Bookmark>> = state.map { it.bookId }.distinctUntilChanged().flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else bookmarkRepository.observeBookmarks(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _undoSeekPoint = MutableStateFlow<UndoSeekPoint?>(null)
    val undoSeekPoint: StateFlow<UndoSeekPoint?> = _undoSeekPoint.asStateFlow()
    private var undoSeekDismissJob: Job? = null

    val textAvailable: StateFlow<Boolean> = liveBook.map { book ->
        book?.let(chapterTextRepository::canShowText) ?: false
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val isXimalayaBook: StateFlow<Boolean> = liveBook.map { it?.isXimalaya == true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _ximalayaTrackFavorited = MutableStateFlow(false)
    val ximalayaTrackFavorited: StateFlow<Boolean> = _ximalayaTrackFavorited.asStateFlow()

    private val _ximalayaComments = MutableStateFlow(XimalayaCommentsUiState())
    val ximalayaComments: StateFlow<XimalayaCommentsUiState> = _ximalayaComments.asStateFlow()
    private var commentsJob: Job? = null
    private var commentsLoadMoreJob: Job? = null
    private var commentsPostJob: Job? = null
    private val commentActionJobs = mutableMapOf<String, Job>()
    private val knownFavoriteTrackIds = mutableSetOf<String>()
    private var favoriteSyncedUid: String? = null
    private var favoriteSyncingUid: String? = null
    private var favoriteSyncJob: Job? = null
    private var favoriteToggling: Boolean = false

    init {
        viewModelScope.launch {
            ximalayaSession.quotaPauseEvents.collect { msg ->
                _toast.value = msg
            }
        }
        viewModelScope.launch {
            combine(
                liveBook.map { b -> b?.let { it.id to it.isXimalaya } }.distinctUntilChanged(),
                state.map { it.chapterId }.distinctUntilChanged(),
            ) { bookInfo, chId ->
                bookInfo to chId
            }.collect { (bookInfo, chId) ->
                if (bookInfo == null || !bookInfo.second || chId == null) {
                    _ximalayaTrackFavorited.value = false
                } else {
                    val trackId = chapters.value.firstOrNull { it.id == chId }?.remoteItemId
                        ?: bookRepository.getChapter(chId)?.remoteItemId
                    if (trackId.isNullOrBlank()) {
                        _ximalayaTrackFavorited.value = false
                    } else {
                        val creds = ximalayaSession.primaryCredentials()
                        if (creds == null) {
                            favoriteSyncJob?.cancel()
                            favoriteSyncJob = null
                            favoriteSyncingUid = null
                            favoriteSyncedUid = null
                            knownFavoriteTrackIds.clear()
                            _ximalayaTrackFavorited.value = false
                        } else {
                            if (favoriteSyncedUid != creds.uid && favoriteSyncingUid != creds.uid) {
                                syncXimalayaFavorites(creds, trackId)
                            }
                            _ximalayaTrackFavorited.value = trackId in knownFavoriteTrackIds
                        }
                    }
                }
            }
        }
    }

    private fun syncXimalayaFavorites(
        creds: io.github.marckuku.listentime.core.model.Credentials,
        activeTrackId: String,
    ) {
        if (favoriteSyncedUid == creds.uid || favoriteSyncingUid == creds.uid) return
        favoriteSyncJob?.cancel()
        favoriteSyncingUid = creds.uid
        favoriteSyncJob = viewModelScope.launch {
            val fetched = mutableSetOf<String>()
            try {
                var page = 1
                while (page <= XIMALAYA_FAVORITE_SYNC_MAX_PAGES) {
                    val res = ximalayaSession.library.favoriteIdPage(creds, page)
                    fetched.addAll(res.ids)
                    if (!res.hasMore) break
                    page++
                }
                knownFavoriteTrackIds.clear()
                knownFavoriteTrackIds.addAll(fetched)
                favoriteSyncedUid = creds.uid
                val currentChapterId = state.value.chapterId
                val currentTrackId = currentChapterId?.let { id ->
                    chapters.value.firstOrNull { it.id == id }?.remoteItemId
                        ?: bookRepository.getChapter(id)?.remoteItemId
                } ?: activeTrackId
                if (liveBook.value?.isXimalaya == true) {
                    _ximalayaTrackFavorited.value = currentTrackId in knownFavoriteTrackIds
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep existing in-memory set if remote favorite list temporarily fails.
            } finally {
                if (favoriteSyncingUid == creds.uid) {
                    favoriteSyncingUid = null
                }
            }
        }
    }

    fun ensureChapterText() {
        val key = currentTextKey() ?: return
        if (loadedTextKey == key && (_chapterText.value.loading || _chapterText.value.timeline != null)) return
        loadChapterText(key)
    }

    fun openChapterText() { currentTextKey()?.let(::loadChapterText) }

    private fun loadChapterText(key: TextKey) {
        textJob?.cancel()
        val ticket = textRequests.begin(key)
        loadedTextKey = key
        _chapterText.value = ChapterTextUiState(visible = true, loading = true,
            chapterTitle = state.value.chapterTitle.orEmpty(), chapterId = key.chapterId)
        textJob = viewModelScope.launch {
            try {
                val book = liveBook.value?.takeIf { it.id == key.bookId }
                    ?: bookRepository.getBook(key.bookId)
                    ?: error("书籍不存在")
                val list = bookRepository.getChapters(key.bookId)
                val chapter = list.firstOrNull { it.id == key.chapterId } ?: error("章节不存在")
                val timeline = chapterTextRepository.timelineFor(book, chapter, list)
                if (!textRequests.accepts(ticket) || currentTextKey() != key || (book.remoteToneId ?: "0") != key.toneId) return@launch
                _chapterText.value = _chapterText.value.copy(loading = false,
                    chapterTitle = timeline.title.ifBlank { chapter.displayTitle }, timeline = timeline)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (textRequests.accepts(ticket) && currentTextKey() == key) {
                    _chapterText.value = _chapterText.value.copy(loading = false,
                        error = error.message ?: app.getString(R.string.chapter_text_failed))
                }
            }
        }
    }

    fun closeChapterText() {
        textJob?.cancel()
        textRequests.clear()
        loadedTextKey = null
        _chapterText.value = ChapterTextUiState()
    }

    /** Chapters of whatever book is loaded, so the picker never needs a separate load. */
    private val chapters: StateFlow<List<Chapter>> = state
        .map { it.bookId }
        .distinctUntilChanged()
        .flatMapLatest { bookId ->
            if (bookId == null) flowOf(emptyList()) else bookRepository.observeChapters(bookId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val isRemote: StateFlow<Boolean> = liveBook
        .map { it?.isRemote == true }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Sheet-local controls; the chapter data itself is merged in from [chapters]. */
    private val _picker = MutableStateFlow(ChapterPickerUiState())

    val picker: StateFlow<ChapterPickerUiState> =
        combine(_picker, chapters, isRemote) { picker, list, remote ->
            val nextControls = if (picker.controls.selection.isEmpty()) {
                picker.controls
            } else {
                picker.controls.retainExisting(list.mapTo(mutableSetOf()) { it.id })
            }
            picker.copy(
                chapters = list,
                isRemote = remote,
                // A rescan can delete chapters while they sit in a selection.
                controls = nextControls,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChapterPickerUiState())

    /** Chapter ids currently downloading, for row spinners (kept as plain ids to avoid
     *  leaking the media3 opt-in type into the navigation layer). */
    val cachingChapterIds: StateFlow<Set<Long>> = combine(downloads.entries, liveBook) { rows, book ->
        com.tingxia.app.download.summarizeBookDownloads(rows, book?.id, book?.remoteToneId).activeChapterIds
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    init {
        viewModelScope.launch {
            state.map { Triple(it.bookId, it.chapterId, it.toneId) }.distinctUntilChanged().collect {
                if (_chapterText.value.visible) ensureChapterText()
            }
        }
    }

    private val remainingIndex = combine(chapters, liveBook.map { book ->
        book?.copy(currentPositionMs = 0, currentChapterId = null, lastPlayedAt = 0, linearPositionMs = 0)
    }.distinctUntilChanged()) { list, book -> book?.let { com.tingxia.app.player.RemainingPlaybackIndex(it, list) } }
    val remainingBookMs = combine(state, remainingIndex) { player, index ->
        index?.remaining(player.chapterId, player.chapterPositionMs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun connect() = playerController.connect()

    fun playBook(
        bookId: Long,
        chapterId: Long? = null,
        positionMs: Long? = null,
        onResult: (Boolean) -> Unit = {},
    ) {
        viewModelScope.launch {
            val ok = playerController.playBook(bookId, chapterId, positionMs)
            onResult(ok)
        }
    }

    fun togglePlayPause() = playerController.togglePlayPause()

    fun retryPlayback() {
        val s = state.value
        playerController.clearError()
        val bookId = s.bookId
        if (bookId != null) {
            playBook(
                bookId = bookId,
                chapterId = s.chapterId,
                positionMs = s.chapterPositionMs.takeIf { it > 0L },
            )
        } else {
            playerController.togglePlayPause()
        }
    }

    fun seekTo(ms: Long) {
        val s = state.value
        recordUndoSeek(
            targetChapterId = s.chapterId,
            targetPosMs = ms,
            label = "拖动进度",
            currentPosOverrideMs = s.positionMs,
        )
        playerController.seekTo(ms)
    }

    fun seekChapterPosition(ms: Long) {
        val s = state.value
        recordUndoSeek(
            targetChapterId = s.chapterId,
            targetPosMs = ms,
            label = "定位进度",
            currentPosOverrideMs = s.chapterPositionMs,
        )
        playerController.seekChapterPosition(ms)
    }

    fun seekBy(delta: Long) = playerController.seekBy(delta)

    fun nextChapter() {
        val s = state.value
        if (s.chapterCount == 0 || s.chapterIndex + 1 < s.chapterCount) {
            recordUndoSeek(
                targetChapterId = -1L,
                targetPosMs = 0L,
                label = "切换下一章",
            )
        }
        playerController.nextChapter()
    }

    fun previousChapter() {
        val before = state.value
        playerController.previousChapter()
        val after = state.value
        val chapterChanged = after.chapterId != null && after.chapterId != before.chapterId
        val didSwitchChapter = when {
            chapterChanged -> true
            before.positionMs > 3_000L -> false
            !before.isPreparing -> after.isPreparing && before.chapterIndex > 0
            else -> before.chapterIndex > 0
        }
        when (
            resolvePreviousChapterUndo(
                hasChapter = before.chapterId != null && before.isConnected,
                chapterIndex = before.chapterIndex,
                beforePositionMs = before.positionMs,
                didSwitchChapter = didSwitchChapter,
            )
        ) {
            PreviousChapterUndoKind.RESTART_CHAPTER -> recordUndoSeek(
                targetChapterId = before.chapterId,
                targetPosMs = 0L,
                label = "回到章首",
                currentPosOverrideMs = before.positionMs,
                snapshot = before,
            )
            PreviousChapterUndoKind.PREVIOUS_CHAPTER -> recordUndoSeek(
                targetChapterId = -1L,
                targetPosMs = 0L,
                label = "切换上一章",
                snapshot = before,
            )
            PreviousChapterUndoKind.NONE -> Unit
        }
    }

    fun setSpeed(speed: Float, forBook: Boolean = true) = playerController.setSpeed(speed, asBookDefault = forBook)
    fun useGlobalSpeed() = playerController.useGlobalSpeed()
    fun setSleepMinutes(minutes: Int, scope: SleepTimerScope = SleepTimerScope.BOOKS) =
        playerController.setSleepMinutes(minutes, scope)
    fun setSleepEndOfChapter(scope: SleepTimerScope = SleepTimerScope.BOOKS) =
        playerController.setSleepEndOfChapter(scope)
    fun extendSleep(extraMinutes: Int = 10) = playerController.extendSleep(extraMinutes)
    fun clearError() = playerController.clearError()

    // ---- chapter picker --------------------------------------------------------------------

    fun openChapterPicker() {
        _picker.value = _picker.value.copy(visible = true)
    }

    fun closeChapterPicker() {
        // Search text and multi-select are transient; order and filter survive so a listener who
        // prefers 倒序 does not re-pick it on every visit.
        _picker.value = _picker.value.copy(visible = false, controls = _picker.value.controls.collapsed())
    }

    fun setPickerQuery(value: String) = updateControls { it.withQuery(value) }

    fun togglePickerSearch() = updateControls { it.toggleSearch() }

    fun togglePickerOrder() = updateControls { it.toggleOrder() }

    fun setPickerFilter(filter: ChapterFilter) = updateControls { it.withFilter(filter) }

    private fun updateControls(transform: (ChapterListControls) -> ChapterListControls) {
        _picker.value = _picker.value.copy(controls = transform(_picker.value.controls))
    }

    /**
     * Switch chapter without rebuilding the queue when the book is already loaded; the play/pause
     * state is preserved. Falls back to a full [PlayerController.playBook] otherwise.
     */
    fun playChapter(chapterId: Long) {
        val s = state.value
        if (s.chapterId == chapterId) {
            if (s.lastError != null) retryPlayback()
            return
        }
        recordUndoSeek(
            targetChapterId = chapterId,
            targetPosMs = 0L,
            label = "切换章节",
        )
        if (playerController.playChapterInCurrentBook(chapterId)) return
        val bookId = s.bookId ?: return
        playBook(bookId, chapterId)
    }

    fun toggleSelection(chapterId: Long) = updateControls { it.toggleSelection(chapterId) }

    fun startSelection(chapterId: Long) = updateControls { it.startSelection(chapterId) }

    fun clearSelection() = updateControls { it.clearSelection() }

    fun selectAllVisible(chapterIds: List<Long>) = updateControls { it.selectAll(chapterIds) }

    fun cacheSelection() {
        val bookId = state.value.bookId ?: return
        val ids = _picker.value.controls.selection
        if (ids.isEmpty()) return
        downloads.launch { enqueue(bookId, chapterIds = ids) }
        _toast.value = app.getString(R.string.cache_started)
        clearSelection()
    }

    fun clearCacheForSelection() {
        val bookId = state.value.bookId ?: return
        val ids = _picker.value.controls.selection.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val book = liveBook.value?.takeIf { it.id == bookId }
                ?: bookRepository.getBook(bookId)
                ?: return@launch
            try {
                val keys = chapters.value.filter { it.id in ids }.mapNotNull { chapter ->
                    chapter.remoteItemId?.let { itemId ->
                        cacheManager.cacheKeyForBookChapter(book, itemId)
                    }
                }
                downloads.remove(keys)
                _toast.value = app.getString(R.string.cache_cleared)
                clearSelection()
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                _toast.value = error.message ?: "删除下载失败"
            }
        }
    }

    fun markSelection(completed: Boolean) {
        val ids = _picker.value.controls.selection
        if (ids.isEmpty()) return
        viewModelScope.launch {
            try {
                bookRepository.setChaptersCompleted(ids, completed)
                _toast.value = app.getString(
                    if (completed) R.string.chapters_marked_done else R.string.chapters_marked_undone,
                    ids.size,
                )
                clearSelection()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = e.message
            }
        }
    }

    fun cacheChapter(chapter: Chapter) {
        val bookId = state.value.bookId ?: return
        if (chapter.remoteItemId.isNullOrBlank()) return
        downloads.launch { enqueue(bookId, chapterIds = listOf(chapter.id)) }
    }

    fun clearChapterCache(chapter: Chapter) {
        val bookId = state.value.bookId ?: return
        val itemId = chapter.remoteItemId ?: return
        viewModelScope.launch {
            val book = liveBook.value?.takeIf { it.id == bookId }
                ?: bookRepository.getBook(bookId)
                ?: return@launch
            try {
                downloads.remove(listOf(
                    cacheManager.cacheKeyForBookChapter(book, itemId),
                ))
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                _toast.value = error.message ?: "删除下载失败"
            }
        }
    }

    fun addBookmark() = addBookmarkWithNote(null)

    fun addBookmarkWithNote(note: String?) {
        val s = state.value
        val bookId = s.bookId ?: return
        val chapterId = s.chapterId ?: return
        val normalizedNote = note?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            try {
                bookmarkRepository.addBookmark(bookId, chapterId, s.chapterPositionMs, normalizedNote)
                _toast.value = app.getString(R.string.bookmark_added)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = e.message ?: app.getString(R.string.bookmark_add_failed)
            }
        }
    }

    fun updateBookmarkNote(id: Long, note: String?) {
        val normalizedNote = note?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            try {
                bookmarkRepository.updateNote(id, normalizedNote)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = e.message ?: "更新书签备注失败"
            }
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            try {
                bookmarkRepository.delete(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = e.message ?: "删除书签失败"
            }
        }
    }

    fun jumpToBookmark(bookmark: Bookmark) {
        val s = state.value
        recordUndoSeek(
            targetChapterId = bookmark.chapterId,
            targetPosMs = bookmark.positionMs,
            label = "跳至书签",
        )
        if (s.bookId == bookmark.bookId && s.chapterId == bookmark.chapterId) {
            playerController.seekChapterPosition(bookmark.positionMs)
        } else {
            playBook(bookmark.bookId, bookmark.chapterId, bookmark.positionMs)
        }
    }

    fun undoSeek() {
        val point = _undoSeekPoint.value ?: return
        dismissUndoSeek()
        val s = state.value
        if (s.bookId == point.bookId && s.chapterId == point.chapterId) {
            playerController.seekChapterPosition(point.positionMs)
        } else {
            playBook(point.bookId, point.chapterId, point.positionMs)
        }
        _toast.value = "已撤回至原位置"
    }

    fun dismissUndoSeek() {
        undoSeekDismissJob?.cancel()
        undoSeekDismissJob = null
        _undoSeekPoint.value = null
    }

    private fun recordUndoSeek(
        targetChapterId: Long?,
        targetPosMs: Long,
        label: String,
        currentPosOverrideMs: Long? = null,
        snapshot: PlayerUiState = state.value,
    ) {
        val bookId = snapshot.bookId ?: return
        val chapterId = snapshot.chapterId ?: return
        val currentPos = currentPosOverrideMs ?: snapshot.chapterPositionMs
        if (!shouldRecordUndoSeek(chapterId, targetChapterId, currentPos, targetPosMs)) return
        _undoSeekPoint.value = UndoSeekPoint(
            bookId = bookId,
            chapterId = chapterId,
            positionMs = snapshot.chapterPositionMs.coerceAtLeast(0L),
            chapterTitle = snapshot.chapterTitle.orEmpty(),
            label = label,
        )
        undoSeekDismissJob?.cancel()
        undoSeekDismissJob = viewModelScope.launch {
            delay(UNDO_SEEK_AUTO_DISMISS_MS)
            _undoSeekPoint.value = null
        }
    }

    fun setSkipOffsets(skipIntroMs: Long, skipOutroMs: Long) {
        val bookId = state.value.bookId ?: return
        viewModelScope.launch {
            try {
                playerController.setSkipOffsets(bookId, skipIntroMs, skipOutroMs)
                _toast.value = app.getString(R.string.skip_offsets_saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = e.message ?: app.getString(R.string.skip_offsets_failed)
            }
        }
    }

    fun applyXimalayaRecommendedSkip() {
        val bookId = state.value.bookId ?: return
        viewModelScope.launch {
            val book = liveBook.value?.takeIf { it.id == bookId }
                ?: bookRepository.getBook(bookId)
                ?: return@launch
            val albumId = book.remoteAudioBookId?.takeIf { book.isXimalaya && it.isNotBlank() } ?: return@launch
            val creds = ximalayaSession.primaryCredentials()
            if (creds == null) {
                _toast.value = "请先登录喜马拉雅账号以获取官方跳过建议"
                return@launch
            }
            try {
                val rec = ximalayaSession.skip.recommendation(creds, albumId)
                if (rec == null || rec.isOff) {
                    _toast.value = "该专辑暂无官方推荐的跳过片头片尾时长"
                    return@launch
                }
                playerController.setSkipOffsets(bookId, rec.introSeconds * 1_000L, rec.outroSeconds * 1_000L)
                _toast.value = "已应用官方推荐：片头 ${rec.introSeconds} 秒 · 片尾 ${rec.outroSeconds} 秒"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = XimalayaErrorMapper.messageFor(e)
            }
        }
    }

    fun toggleXimalayaTrackFavorite() {
        if (favoriteToggling) return
        val bookId = state.value.bookId ?: return
        val chapterId = state.value.chapterId ?: return
        favoriteToggling = true
        viewModelScope.launch {
            try {
                val book = liveBook.value?.takeIf { it.id == bookId }
                    ?: bookRepository.getBook(bookId)
                    ?: return@launch
                val albumId = book.remoteAudioBookId?.takeIf { book.isXimalaya && it.isNotBlank() } ?: return@launch
                val trackId = chapters.value.firstOrNull { it.id == chapterId }?.remoteItemId
                    ?: bookRepository.getChapter(chapterId)?.remoteItemId
                    ?: return@launch
                val creds = ximalayaSession.primaryCredentials()
                if (creds == null) {
                    _toast.value = "请先登录喜马拉雅账号后再收藏声音"
                    return@launch
                }
                val nextFav = !_ximalayaTrackFavorited.value
                ximalayaSession.library.setFavorite(creds, trackId, albumId, nextFav)
                if (nextFav) knownFavoriteTrackIds.add(trackId) else knownFavoriteTrackIds.remove(trackId)
                if (state.value.chapterId == chapterId) {
                    _ximalayaTrackFavorited.value = nextFav
                }
                _toast.value = if (nextFav) "已收藏到喜马拉雅" else "已取消收藏"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = XimalayaErrorMapper.messageFor(e)
            } finally {
                favoriteToggling = false
            }
        }
    }

    private fun cancelCommentJobs() {
        commentsJob?.cancel()
        commentsJob = null
        commentsLoadMoreJob?.cancel()
        commentsLoadMoreJob = null
        commentsPostJob?.cancel()
        commentsPostJob = null
        commentActionJobs.values.forEach { it.cancel() }
        commentActionJobs.clear()
    }

    fun openXimalayaComments() {
        val bookId = state.value.bookId ?: return
        val chapterId = state.value.chapterId ?: return
        cancelCommentJobs()
        commentsJob = viewModelScope.launch {
            val book = liveBook.value?.takeIf { it.id == bookId }
                ?: bookRepository.getBook(bookId)
                ?: return@launch
            if (!book.isXimalaya) return@launch
            val chapter = chapters.value.firstOrNull { it.id == chapterId }
                ?: bookRepository.getChapter(chapterId)
                ?: return@launch
            val trackId = chapter.remoteItemId?.takeIf { it.isNotBlank() } ?: return@launch
            val creds = ximalayaSession.primaryCredentials()
            _ximalayaComments.value = XimalayaCommentsUiState(
                visible = true,
                trackId = trackId,
                trackTitle = chapter.displayTitle,
                signedInUid = creds?.uid,
                loading = true,
            )
            try {
                val page = ximalayaSession.comments.load(trackId, page = 1, credentials = creds)
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId || !cur.visible) return@update cur
                    cur.copy(
                        items = page.items,
                        total = page.total,
                        page = page.page,
                        hasMore = page.hasMore,
                        loading = false,
                        error = null,
                        actionError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId || !cur.visible) return@update cur
                    cur.copy(loading = false, error = XimalayaErrorMapper.messageFor(e))
                }
            }
        }
    }

    fun closeXimalayaComments() {
        cancelCommentJobs()
        _ximalayaComments.update {
            it.copy(
                visible = false,
                loading = false,
                loadingMore = false,
                posting = false,
                actionError = null,
                likingCommentIds = emptySet(),
                deletingCommentIds = emptySet(),
            )
        }
    }

    fun clearXimalayaCommentActionError() {
        _ximalayaComments.update { it.copy(actionError = null) }
    }

    fun loadMoreXimalayaComments() {
        val st = _ximalayaComments.value
        val trackId = st.trackId ?: return
        if (st.loading || st.loadingMore || !st.hasMore) return
        val nextPage = st.page + 1
        commentsLoadMoreJob?.cancel()
        commentsLoadMoreJob = viewModelScope.launch {
            _ximalayaComments.update { cur ->
                if (cur.trackId != trackId) cur else cur.copy(loadingMore = true, actionError = null)
            }
            try {
                val creds = ximalayaSession.primaryCredentials()
                val page = ximalayaSession.comments.load(trackId, page = nextPage, credentials = creds)
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId || !cur.visible) return@update cur
                    cur.copy(
                        items = (cur.items + page.items).distinctBy { it.id },
                        total = page.total,
                        page = page.page,
                        hasMore = page.hasMore,
                        loadingMore = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId) cur
                    else cur.copy(loadingMore = false, actionError = XimalayaErrorMapper.messageFor(e))
                }
            }
        }
    }

    fun postXimalayaComment(content: String) {
        val st = _ximalayaComments.value
        if (st.posting || commentsPostJob?.isActive == true) return
        val trackId = st.trackId ?: return
        val text = content.trim()
        if (text.isEmpty()) return
        _ximalayaComments.update { cur ->
            if (cur.trackId != trackId) cur else cur.copy(posting = true, actionError = null)
        }
        val job = viewModelScope.launch {
            try {
                val creds = ximalayaSession.primaryCredentials()
                if (creds == null) {
                    _ximalayaComments.update { cur ->
                        if (cur.trackId != trackId) cur
                        else cur.copy(posting = false, actionError = "请先登录喜马拉雅账号")
                    }
                    return@launch
                }
                ximalayaSession.comments.create(creds, trackId, text)
                val refreshed = try {
                    ximalayaSession.comments.load(trackId, page = 1, credentials = creds)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId) return@update cur
                    if (refreshed != null) {
                        cur.copy(
                            items = refreshed.items,
                            total = refreshed.total,
                            page = refreshed.page,
                            hasMore = refreshed.hasMore,
                            posting = false,
                            actionError = null,
                            postSuccessNonce = cur.postSuccessNonce + 1L,
                        )
                    } else {
                        cur.copy(
                            posting = false,
                            actionError = null,
                            postSuccessNonce = cur.postSuccessNonce + 1L,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId) cur
                    else cur.copy(posting = false, actionError = XimalayaErrorMapper.messageFor(e))
                }
            } finally {
                _ximalayaComments.update { cur ->
                    if (cur.trackId == trackId && cur.posting) cur.copy(posting = false) else cur
                }
            }
        }
        if (job.isActive) commentsPostJob = job
    }

    fun toggleXimalayaCommentLike(comment: TrackComment) {
        val st = _ximalayaComments.value
        val trackId = st.trackId ?: return
        val jobKey = "like:${comment.id}"
        if (
            comment.id in st.likingCommentIds ||
            comment.id in st.deletingCommentIds ||
            commentActionJobs[jobKey]?.isActive == true
        ) return
        _ximalayaComments.update { cur ->
            if (cur.trackId != trackId) cur
            else cur.copy(
                likingCommentIds = cur.likingCommentIds + comment.id,
                actionError = null,
            )
        }
        val job = viewModelScope.launch {
            try {
                val creds = ximalayaSession.primaryCredentials()
                if (creds == null) {
                    _ximalayaComments.update { cur ->
                        if (cur.trackId != trackId) cur
                        else cur.copy(
                            likingCommentIds = cur.likingCommentIds - comment.id,
                            actionError = "请先登录喜马拉雅账号",
                        )
                    }
                    return@launch
                }
                val targetLiked = !comment.liked
                ximalayaSession.comments.setLiked(creds, trackId, comment, targetLiked)
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId) return@update cur
                    cur.copy(
                        items = cur.items.map { item ->
                            if (item.id == comment.id) {
                                item.copy(
                                    liked = targetLiked,
                                    likes = (item.likes + if (targetLiked) 1L else -1L).coerceAtLeast(0L),
                                )
                            } else item
                        },
                        likingCommentIds = cur.likingCommentIds - comment.id,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId) cur
                    else cur.copy(
                        likingCommentIds = cur.likingCommentIds - comment.id,
                        actionError = XimalayaErrorMapper.messageFor(e),
                    )
                }
            } finally {
                commentActionJobs.remove(jobKey)
                _ximalayaComments.update { cur ->
                    if (cur.trackId == trackId && comment.id in cur.likingCommentIds) {
                        cur.copy(likingCommentIds = cur.likingCommentIds - comment.id)
                    } else {
                        cur
                    }
                }
            }
        }
        if (job.isActive) commentActionJobs[jobKey] = job
    }

    fun deleteXimalayaComment(comment: TrackComment) {
        val st = _ximalayaComments.value
        val trackId = st.trackId ?: return
        val jobKey = "delete:${comment.id}"
        if (comment.id in st.deletingCommentIds || commentActionJobs[jobKey]?.isActive == true) return
        _ximalayaComments.update { cur ->
            if (cur.trackId != trackId) cur
            else cur.copy(
                deletingCommentIds = cur.deletingCommentIds + comment.id,
                actionError = null,
            )
        }
        val job = viewModelScope.launch {
            try {
                val creds = ximalayaSession.primaryCredentials()
                if (creds == null) {
                    _ximalayaComments.update { cur ->
                        if (cur.trackId != trackId) cur
                        else cur.copy(
                            deletingCommentIds = cur.deletingCommentIds - comment.id,
                            actionError = "请先登录喜马拉雅账号",
                        )
                    }
                    return@launch
                }
                ximalayaSession.comments.delete(creds, trackId, comment)
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId) return@update cur
                    cur.copy(
                        items = cur.items.filterNot { it.id == comment.id },
                        total = (cur.total - 1).coerceAtLeast(0),
                        deletingCommentIds = cur.deletingCommentIds - comment.id,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId) cur
                    else cur.copy(
                        deletingCommentIds = cur.deletingCommentIds - comment.id,
                        actionError = XimalayaErrorMapper.messageFor(e),
                    )
                }
            } finally {
                commentActionJobs.remove(jobKey)
                _ximalayaComments.update { cur ->
                    if (cur.trackId == trackId && comment.id in cur.deletingCommentIds) {
                        cur.copy(deletingCommentIds = cur.deletingCommentIds - comment.id)
                    } else {
                        cur
                    }
                }
            }
        }
        if (job.isActive) commentActionJobs[jobKey] = job
    }

    fun clearToast(expected: String? = null) {
        if (expected == null || _toast.value == expected) {
            _toast.value = null
        }
    }

    fun showMessage(message: String) {
        _toast.value = message
    }
}
