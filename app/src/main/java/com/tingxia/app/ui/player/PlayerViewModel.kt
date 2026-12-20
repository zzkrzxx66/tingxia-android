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

data class UndoSeekPoint(
    val bookId: Long,
    val chapterId: Long,
    val positionMs: Long,
    val chapterTitle: String,
    val label: String,
)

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
    private val knownFavoriteTrackIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            ximalayaSession.quotaPauseEvents.collect { msg ->
                _toast.value = msg
            }
        }
        viewModelScope.launch {
            combine(liveBook, state.map { it.chapterId }.distinctUntilChanged()) { book, chId ->
                book to chId
            }.collect { (book, chId) ->
                if (book == null || !book.isXimalaya || chId == null) {
                    _ximalayaTrackFavorited.value = false
                } else {
                    val trackId = bookRepository.getChapter(chId)?.remoteItemId
                    _ximalayaTrackFavorited.value = trackId != null && trackId in knownFavoriteTrackIds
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
                val book = bookRepository.getBook(key.bookId) ?: error("书籍不存在")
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

    private val isRemote: StateFlow<Boolean> = state
        .map { it.bookId }
        .distinctUntilChanged()
        .map { bookId -> bookId?.let { bookRepository.getBook(it)?.isRemote } ?: false }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Sheet-local controls; the chapter data itself is merged in from [chapters]. */
    private val _picker = MutableStateFlow(ChapterPickerUiState())

    val picker: StateFlow<ChapterPickerUiState> =
        combine(_picker, chapters, isRemote) { picker, list, remote ->
            picker.copy(
                chapters = list,
                isRemote = remote,
                // A rescan can delete chapters while they sit in a selection.
                controls = picker.controls.retainExisting(list.mapTo(mutableSetOf()) { it.id }),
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
        val s = state.value
        if (s.positionMs > 3_000L) {
            recordUndoSeek(
                targetChapterId = s.chapterId,
                targetPosMs = 0L,
                label = "回到章首",
                currentPosOverrideMs = s.positionMs,
            )
        } else if (s.chapterIndex > 0) {
            recordUndoSeek(
                targetChapterId = -1L,
                targetPosMs = 0L,
                label = "切换上一章",
            )
        }
        playerController.previousChapter()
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
        recordUndoSeek(
            targetChapterId = chapterId,
            targetPosMs = 0L,
            label = "切换章节",
        )
        if (playerController.playChapterInCurrentBook(chapterId)) return
        val bookId = state.value.bookId ?: return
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
            val book = bookRepository.getBook(bookId) ?: return@launch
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
            val book = bookRepository.getBook(bookId) ?: return@launch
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
            } catch (e: Exception) {
                _toast.value = e.message ?: "更新书签备注失败"
            }
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            try {
                bookmarkRepository.delete(id)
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
    ) {
        val s = state.value
        val bookId = s.bookId ?: return
        val chapterId = s.chapterId ?: return
        val currentPos = currentPosOverrideMs ?: s.chapterPositionMs
        if (!shouldRecordUndoSeek(chapterId, targetChapterId, currentPos, targetPosMs)) return
        _undoSeekPoint.value = UndoSeekPoint(
            bookId = bookId,
            chapterId = chapterId,
            positionMs = s.chapterPositionMs.coerceAtLeast(0L),
            chapterTitle = s.chapterTitle.orEmpty(),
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
            } catch (e: Exception) {
                _toast.value = e.message ?: app.getString(R.string.skip_offsets_failed)
            }
        }
    }

    fun applyXimalayaRecommendedSkip() {
        val bookId = state.value.bookId ?: return
        viewModelScope.launch {
            val book = bookRepository.getBook(bookId) ?: return@launch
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
        val bookId = state.value.bookId ?: return
        val chapterId = state.value.chapterId ?: return
        viewModelScope.launch {
            val book = bookRepository.getBook(bookId) ?: return@launch
            val albumId = book.remoteAudioBookId?.takeIf { book.isXimalaya && it.isNotBlank() } ?: return@launch
            val trackId = bookRepository.getChapter(chapterId)?.remoteItemId ?: return@launch
            val creds = ximalayaSession.primaryCredentials()
            if (creds == null) {
                _toast.value = "请先登录喜马拉雅账号后再收藏声音"
                return@launch
            }
            val nextFav = !_ximalayaTrackFavorited.value
            try {
                ximalayaSession.library.setFavorite(creds, trackId, albumId, nextFav)
                if (nextFav) knownFavoriteTrackIds.add(trackId) else knownFavoriteTrackIds.remove(trackId)
                _ximalayaTrackFavorited.value = nextFav
                _toast.value = if (nextFav) "已收藏到喜马拉雅" else "已取消收藏"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = XimalayaErrorMapper.messageFor(e)
            }
        }
    }

    fun openXimalayaComments() {
        val bookId = state.value.bookId ?: return
        val chapterId = state.value.chapterId ?: return
        commentsJob?.cancel()
        commentsJob = viewModelScope.launch {
            val book = bookRepository.getBook(bookId) ?: return@launch
            if (!book.isXimalaya) return@launch
            val chapter = bookRepository.getChapter(chapterId) ?: return@launch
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
                _ximalayaComments.update {
                    it.copy(
                        items = page.items,
                        total = page.total,
                        page = page.page,
                        hasMore = page.hasMore,
                        loading = false,
                        error = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ximalayaComments.update {
                    it.copy(loading = false, error = XimalayaErrorMapper.messageFor(e))
                }
            }
        }
    }

    fun closeXimalayaComments() {
        commentsJob?.cancel()
        _ximalayaComments.update { it.copy(visible = false) }
    }

    fun loadMoreXimalayaComments() {
        val st = _ximalayaComments.value
        val trackId = st.trackId ?: return
        if (st.loading || st.loadingMore || !st.hasMore) return
        val nextPage = st.page + 1
        viewModelScope.launch {
            _ximalayaComments.update { it.copy(loadingMore = true) }
            try {
                val creds = ximalayaSession.primaryCredentials()
                val page = ximalayaSession.comments.load(trackId, page = nextPage, credentials = creds)
                _ximalayaComments.update { cur ->
                    if (cur.trackId != trackId) return@update cur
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
                _ximalayaComments.update { it.copy(loadingMore = false) }
                _toast.value = XimalayaErrorMapper.messageFor(e)
            }
        }
    }

    fun postXimalayaComment(content: String) {
        val trackId = _ximalayaComments.value.trackId ?: return
        val text = content.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            val creds = ximalayaSession.primaryCredentials()
            if (creds == null) {
                _toast.value = "请先登录喜马拉雅账号"
                return@launch
            }
            _ximalayaComments.update { it.copy(posting = true) }
            try {
                ximalayaSession.comments.create(creds, trackId, text)
                val refreshed = ximalayaSession.comments.load(trackId, page = 1, credentials = creds)
                _ximalayaComments.update {
                    it.copy(
                        items = refreshed.items,
                        total = refreshed.total,
                        page = refreshed.page,
                        hasMore = refreshed.hasMore,
                        posting = false,
                    )
                }
                _toast.value = "评论已发布"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ximalayaComments.update { it.copy(posting = false) }
                _toast.value = XimalayaErrorMapper.messageFor(e)
            }
        }
    }

    fun toggleXimalayaCommentLike(comment: TrackComment) {
        val trackId = _ximalayaComments.value.trackId ?: return
        viewModelScope.launch {
            val creds = ximalayaSession.primaryCredentials()
            if (creds == null) {
                _toast.value = "请先登录喜马拉雅账号"
                return@launch
            }
            val targetLiked = !comment.liked
            try {
                ximalayaSession.comments.setLiked(creds, trackId, comment, targetLiked)
                _ximalayaComments.update { cur ->
                    cur.copy(
                        items = cur.items.map { item ->
                            if (item.id == comment.id) {
                                item.copy(
                                    liked = targetLiked,
                                    likes = (item.likes + if (targetLiked) 1L else -1L).coerceAtLeast(0L),
                                )
                            } else item
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = XimalayaErrorMapper.messageFor(e)
            }
        }
    }

    fun deleteXimalayaComment(comment: TrackComment) {
        val trackId = _ximalayaComments.value.trackId ?: return
        viewModelScope.launch {
            val creds = ximalayaSession.primaryCredentials() ?: return@launch
            try {
                ximalayaSession.comments.delete(creds, trackId, comment)
                _ximalayaComments.update { cur ->
                    cur.copy(
                        items = cur.items.filterNot { it.id == comment.id },
                        total = (cur.total - 1).coerceAtLeast(0),
                    )
                }
                _toast.value = "评论已删除"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toast.value = XimalayaErrorMapper.messageFor(e)
            }
        }
    }

    fun clearToast() { _toast.value = null }

    fun showMessage(message: String) {
        _toast.value = message
    }
}
