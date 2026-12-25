package com.tingxia.app.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.BookSourceType
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.playback.MusicMediaItems
import com.tingxia.app.music.playback.MusicPlaybackStore
import com.tingxia.app.music.playback.musicPlaybackErrorMessage
import com.tingxia.app.data.repo.BookRepository
import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.ximalaya.XimalayaErrorMapper
import com.tingxia.app.ximalaya.XimalayaSessionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.marckuku.listentime.core.model.XmlyException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class PlayerUiState(
    val musicItem: MusicItem? = null,
    val isConnected: Boolean = false,
    val isPlaying: Boolean = false,
    /** A fresh chapter is being opened: show feedback immediately, the user just tapped. */
    val isPreparing: Boolean = false,
    /** Playback stalled mid-stream for longer than [PlaybackFeedback.BUFFERING_GRACE_MS]. */
    val isBuffering: Boolean = false,
    val bookId: Long? = null,
    val bookTitle: String? = null,
    val chapterId: Long? = null,
    val chapterTitle: String? = null,
    val previousChapterTitle: String? = null,
    val nextChapterTitle: String? = null,
    val chapterIndex: Int = 0,
    val chapterCount: Int = 0,
    val positionMs: Long = 0L,
    val playbackOffsetMs: Long = 0L,
    val toneId: String = "0",
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    /** Linear position across the whole book (sum of chapter durations + current). */
    val bookPositionMs: Long = 0L,
    val bookDurationMs: Long = 0L,
    val speed: Float = 1.0f,
    val usesBookSpeedOverride: Boolean = false,
    val sleepMode: SleepTimerMode = SleepTimerMode.Off,
    val sleepScope: SleepTimerScope = SleepTimerScope.BOOKS,
    val sleepRemainingMs: Long? = null,
    val sleepTargetChapterId: Long? = null,
    val coverPath: String? = null,
    val skipIntroMs: Long = 0L,
    val skipOutroMs: Long = 0L,
    val needsReauth: Boolean = false,
    val lastError: String? = null,
    val errorCanSkip: Boolean = false,
) {
    val chapterPositionMs: Long get() = positionMs + playbackOffsetMs
}

data class LibraryMutationSnapshot(
    val bookId: Long? = null,
    val wasActive: Boolean = false,
    val wasPlaying: Boolean = false,
    val chapterId: Long? = null,
    val positionMs: Long = 0L,
)

@OptIn(UnstableApi::class)
@Singleton
class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookRepository: BookRepository,
    private val preferences: UserPreferencesRepository,
    private val fqPlayInfoResolver: FqPlayInfoResolver,
    private val ximalayaSession: XimalayaSessionManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Inject lateinit var cacheManager: CacheManager
    @Inject lateinit var musicPlaybackStore: MusicPlaybackStore

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var playbackIntentVersion = 0L
    private var playBookRequestVersion = 0L
    private var playBookJob: Job? = null
    private var warmJob: Job? = null
    private var positionJob: Job? = null
    private var sleepJob: Job? = null
    private var bufferingJob: Job? = null
    private var preparingJob: Job? = null
    private var bookSpeedOverrideBookId: Long? = null
    private var bookSpeedOverrideValue: Boolean? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.value = if (isPlaying) {
                _state.value.copy(isPlaying = true, lastError = null, errorCanSkip = false)
            } else {
                _state.value.copy(isPlaying = false)
            }
            syncProgressLoop()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            playbackIntentVersion++
            // A new chapter always starts unbuffered; drop the previous item's buffer
            // reading so the bar cannot briefly show a full track for the new chapter.
            val clearError = controller?.playerError == null
            _state.value = _state.value.copy(
                bufferedMs = 0L,
                lastError = if (clearError) null else _state.value.lastError,
                errorCanSkip = if (clearError) false else _state.value.errorCanSkip,
            )
            updateFromMediaItem(mediaItem)
            warmUpcomingChapters()
            // Manual chapter change keeps EndOfChapter timer targeting the new chapter.
            if (_state.value.sleepMode is SleepTimerMode.EndOfChapter &&
                _state.value.sleepScope == SleepTimerScope.BOOKS &&
                _state.value.musicItem == null
            ) {
                _state.value = _state.value.copy(sleepTargetChapterId = _state.value.chapterId)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val c = controller ?: return
            val clearError = playbackState == Player.STATE_READY && c.playerError == null
            _state.value = _state.value.copy(
                durationMs = c.duration.coerceAtLeast(0L),
                positionMs = c.currentPosition.coerceAtLeast(0L),
                bufferedMs = c.bufferedPosition.coerceAtLeast(0L),
                lastError = if (clearError) null else _state.value.lastError,
                errorCanSkip = if (clearError) false else _state.value.errorCanSkip,
            )
            updateLoadingState(playbackState)
            // Keep polling while stalled: the buffered head is what the UI animates.
            syncProgressLoop()
        }

        override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
            _state.value = _state.value.copy(speed = playbackParameters.speed)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) playbackIntentVersion++
            // Pausing during a stall must drop the spinner; resuming re-arms it.
            val c = controller ?: return
            if (!playWhenReady) clearLoadingState() else updateLoadingState(c.playbackState)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (isMusicMediaId(controller?.currentMediaItem?.mediaId)) {
                clearLoadingState()
                _state.value = _state.value.copy(isPlaying = false,
                    // MediaSession may discard the HTTP cause; the service retains the detailed message.
                    lastError = musicPlaybackStore.state.value.error ?: musicPlaybackErrorMessage(error), errorCanSkip = false)
                return
            }
            val failedItem = controller?.currentMediaItem
            val bookId = _state.value.bookId
            val isPermission = (
                error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION ||
                    error.cause is SecurityException
            )
            clearLoadingState()
            if (isPermission && bookId != null) {
                _state.value = _state.value.copy(
                    needsReauth = true,
                    isPlaying = false,
                    lastError = "目录权限失效，请重新授权",
                    errorCanSkip = false,
                )
                scope.launch(Dispatchers.IO) {
                    runCatching { bookRepository.markNeedsReauth(bookId, true) }
                }
            } else {
                val hasNextChapter = controller?.hasNextMediaItem() == true
                scope.launch {
                    val autoSkip = shouldSkipPlaybackError(
                        policy = preferences.playbackErrorPolicy.first(),
                        isPermissionError = false,
                        hasNextChapter = hasNextChapter,
                    )
                    if (controller?.currentMediaItem != failedItem) return@launch
                    val ximalayaMsg = generateSequence(error as Throwable?) { it.cause }
                        .firstOrNull { it is XmlyException || it is com.tingxia.app.data.remote.ximalaya.XimalayaException }
                        ?.let { err ->
                            if (err is XmlyException) XimalayaErrorMapper.messageFor(err) else err.message
                        }
                        ?: ximalayaSession.consumeLastPlaybackError()
                        ?: when (error.errorCode) {
                            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ->
                                "音频地址明文传输受限，请稍后重试"
                            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                                "音频服务器响应异常，请刷新或重试"
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                            -> "网络连接失败或超时，请检查网络后重试"
                            else -> error.cause?.message?.takeIf { it.isNotBlank() && !it.equals("Source error", ignoreCase = true) }
                        }
                    _state.value = _state.value.copy(
                        isPlaying = if (autoSkip) _state.value.isPlaying else false,
                        lastError = if (autoSkip) {
                            ximalayaMsg?.let { "$it，已自动跳过" } ?: "章节播放失败，已自动跳过"
                        } else {
                            ximalayaMsg ?: error.message ?: "播放失败"
                        },
                        errorCanSkip = !autoSkip && hasNextChapter,
                    )
                }
            }
        }
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
            syncRuntimeState(extras)
        }

        override fun onDisconnected(controller: MediaController) {
            playBookRequestVersion++
            playBookJob?.cancel()
            playBookJob = null
            warmJob?.cancel()
            warmJob = null
            stopProgressLoop()
            sleepJob?.cancel()
            sleepJob = null
            bufferingJob?.cancel()
            bufferingJob = null
            preparingJob?.cancel()
            preparingJob = null
            bookSpeedOverrideBookId = null
            bookSpeedOverrideValue = null
            controller.removeListener(listener)
            if (this@PlayerController.controller === controller) {
                this@PlayerController.controller = null
            }
            controllerFuture?.let { MediaController.releaseFuture(it) }
            controllerFuture = null
            _state.value = _state.value.copy(
                isConnected = false,
                isPlaying = false,
                isPreparing = false,
                isBuffering = false,
            )
        }
    }

    fun connect() {
        val current = controller
        if (current != null) {
            if (current.isConnected) return
            current.removeListener(listener)
            controller = null
        }
        val existingFuture = controllerFuture
        if (existingFuture != null) {
            if (!existingFuture.isDone) return
            val reusable = runCatching { existingFuture.get().isConnected }.getOrDefault(false)
            if (reusable) return
            MediaController.releaseFuture(existingFuture)
            controllerFuture = null
        }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(controllerListener)
            .buildAsync()
        controllerFuture = future
        future.addListener({
            if (controllerFuture !== future) {
                MediaController.releaseFuture(future)
                return@addListener
            }
            try {
                val c = future.get()
                if (!c.isConnected) {
                    MediaController.releaseFuture(future)
                    controllerFuture = null
                    controller = null
                    _state.value = _state.value.copy(isConnected = false)
                    return@addListener
                }
                controller = c
                c.addListener(listener)
                _state.value = _state.value.copy(isConnected = true)
                syncFromController(c)
                syncRuntimeState(c.sessionExtras)
                updateLoadingState(c.playbackState)
                syncProgressLoop()
            } catch (e: Exception) {
                MediaController.releaseFuture(future)
                controllerFuture = null
                controller = null
                _state.value = _state.value.copy(
                    isConnected = false,
                    lastError = e.message ?: "无法连接播放服务",
                )
            }
        }, MoreExecutors.directExecutor())
    }

    fun disconnect() {
        playbackIntentVersion++
        playBookRequestVersion++
        playBookJob?.cancel()
        playBookJob = null
        warmJob?.cancel()
        warmJob = null
        stopProgressLoop()
        sleepJob?.cancel()
        sleepJob = null
        bufferingJob?.cancel()
        bufferingJob = null
        preparingJob?.cancel()
        preparingJob = null
        bookSpeedOverrideBookId = null
        bookSpeedOverrideValue = null
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
        _state.value = _state.value.copy(isConnected = false)
    }

    suspend fun playBook(
        bookId: Long,
        chapterId: Long? = null,
        positionMs: Long? = null,
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        val job = withContext(Dispatchers.Main.immediate) {
            playbackIntentVersion++
            playBookJob?.cancel()
            val requestVersion = ++playBookRequestVersion
            lateinit var launched: Job
            launched = scope.launch(start = CoroutineStart.LAZY) {
                var started = false
                try {
                    // Set before any suspending work: opening an online chapter involves a repository
                    // read and a network handshake, and the tap must not look ignored meanwhile.
                    markPreparing(startWatchdog = false)
                    ensureConnected()
                    if (requestVersion != playBookRequestVersion) {
                        deferred.complete(false)
                        return@launch
                    }
                val accessible = withContext(Dispatchers.IO) { bookRepository.checkBookAccess(bookId) }
                if (requestVersion != playBookRequestVersion) {
                    deferred.complete(false)
                    return@launch
                }
                if (!accessible) {
                    _state.value = _state.value.copy(
                        bookId = bookId,
                        needsReauth = true,
                        lastError = "目录权限失效，请重新授权",
                        errorCanSkip = false,
                    )
                    deferred.complete(false)
                    return@launch
                }

                val loaded = withContext(Dispatchers.IO) {
                    val book = bookRepository.getBook(bookId) ?: return@withContext null
                    val chapters = bookRepository.getChapters(bookId).sortedBy { it.index }
                    val defaultSpeed = preferences.defaultSpeed.first()
                    Triple(book, chapters, defaultSpeed)
                }
                if (requestVersion != playBookRequestVersion || loaded == null) {
                    deferred.complete(false)
                    return@launch
                }
                val (book, chapters, defaultSpeed) = loaded
                if (chapters.isEmpty()) {
                    deferred.complete(false)
                    return@launch
                }

                val startIndex: Int
                var startPos: Long
                val speed: Float
                if (chapterId == null && positionMs == null) {
                    val plan = createPlaybackResumePlan(book, chapters, defaultSpeed) ?: run {
                        deferred.complete(false)
                        return@launch
                    }
                    startIndex = plan.startIndex
                    startPos = plan.startPositionMs
                    speed = plan.speed
                } else {
                    val matchedIndex = if (chapterId != null) {
                        chapters.indexOfFirst { it.id == chapterId }.takeIf { it >= 0 }
                    } else {
                        book.currentChapterId?.let { id ->
                            chapters.indexOfFirst { it.id == id }.takeIf { it >= 0 }
                        }
                    }
                    startIndex = matchedIndex ?: 0
                    val startChapter = chapters[startIndex]
                    val requestedPos = positionMs ?: if (
                        matchedIndex != null && (chapterId == null || chapterId == book.currentChapterId)
                    ) {
                        book.currentPositionMs
                    } else {
                        0L
                    }
                    startPos = startChapter.toPlaybackPosition(book, requestedPos)
                    speed = PlaybackSpeeds.normalize(book.playbackSpeed ?: defaultSpeed)
                }

                val startChapter = chapters[startIndex]
                if (positionMs == null && startPos == 0L && book.isXimalaya) {
                    val albumId = book.remoteAudioBookId
                    val trackId = startChapter.remoteItemId
                    if (!albumId.isNullOrBlank() && !trackId.isNullOrBlank()) {
                        val cloudMs = withContext(Dispatchers.IO) {
                            ximalayaSession.fetchCloudResumeMs(albumId, trackId)
                        }
                        if (requestVersion != playBookRequestVersion) {
                            deferred.complete(false)
                            return@launch
                        }
                        if (cloudMs != null && cloudMs > 3_000L &&
                            (startChapter.durationMs <= 0L || cloudMs < startChapter.durationMs - 5_000L)
                        ) {
                            startPos = startChapter.toPlaybackPosition(book, cloudMs)
                        }
                    }
                }

                val items = buildQueueItems(book, chapters, initialSpeed = speed)
                val c = controller ?: run {
                    deferred.complete(false)
                    return@launch
                }
                if (isMusicMediaId(c.currentMediaItem?.mediaId)) {
                    // Pause and atomically flush the active music queue before replacing items so
                    // subsequent setPlaybackSpeed(speed) and play() never land on the still-active music track.
                    c.pause()
                    val flushResult = c.sendCustomCommand(
                        SessionCommand(CustomCommands.FLUSH_MUSIC_FOR_BOOK, Bundle.EMPTY),
                        Bundle.EMPTY,
                    ).awaitResult()
                    if (requestVersion != playBookRequestVersion) {
                        deferred.complete(false)
                        return@launch
                    }
                    if (flushResult.resultCode != androidx.media3.session.SessionResult.RESULT_SUCCESS) {
                        _state.value = _state.value.copy(lastError = "未能保存音乐队列，请稍后重试", errorCanSkip = false)
                        deferred.complete(false)
                        return@launch
                    }
                }
                if (requestVersion != playBookRequestVersion) {
                    deferred.complete(false)
                    return@launch
                }
                val clampedStartPos = startPos.coerceAtLeast(0L)
                c.setMediaItems(items, startIndex, clampedStartPos)
                c.setPlaybackSpeed(speed)
                // autoPlayNext: Media3 continues by default; service enforces EndOfChapter sleep.
                c.prepare()
                c.play()
                started = true
                armPreparingWatchdog()
                if (book.isRemote) {
                    // Reconcile both newly cached and evicted recordings against disk.
                    scope.launch(Dispatchers.IO) {
                        cacheManager.synchronizeCacheStatus()
                    }
                }

                bookSpeedOverrideBookId = book.id
                bookSpeedOverrideValue = book.playbackSpeed != null
                _state.value = _state.value.copy(
                    bookId = book.id,
                    bookTitle = book.title,
                    coverPath = book.coverPath,
                    chapterCount = chapters.size,
                    speed = speed,
                    usesBookSpeedOverride = book.playbackSpeed != null,
                    needsReauth = false,
                    lastError = null,
                    errorCanSkip = false,
                )
                updateFromMediaItem(
                    item = items[startIndex],
                    explicitIndex = startIndex,
                    explicitPositionMs = clampedStartPos,
                    explicitItems = items,
                )
                deferred.complete(true)
            } catch (c: CancellationException) {
                deferred.complete(false)
                throw c
            } catch (e: Exception) {
                if (requestVersion == playBookRequestVersion) {
                    _state.value = _state.value.copy(
                        lastError = e.message ?: "无法开始播放",
                        errorCanSkip = false,
                    )
                }
                deferred.complete(false)
            } finally {
                if (!started && requestVersion == playBookRequestVersion) {
                    clearLoadingState()
                }
                if (playBookJob === launched) {
                    playBookJob = null
                }
                if (!deferred.isCompleted) {
                    deferred.complete(false)
                }
            }
            }
            launched.invokeOnCompletion {
                if (!deferred.isCompleted) {
                    deferred.complete(false)
                }
            }
            playBookJob = launched
            launched.start()
            launched
        }
        return try {
            deferred.await()
        } catch (c: CancellationException) {
            job.cancel(c)
            throw c
        }
    }

    /** Rebuild playlist after rescan while preserving chapter id + position when possible. */
    suspend fun refreshPlaylistAfterRescan(
        bookId: Long,
        chapterId: Long?,
        positionMs: Long,
        wasPlaying: Boolean,
    ) {
        ensureConnected()
        withContext(Dispatchers.Main.immediate) {
            if (_state.value.musicItem != null) return@withContext
            if (_state.value.bookId != null && _state.value.bookId != bookId) return@withContext
            val capturedIntentVersion = playbackIntentVersion
            val capturedPlayBookVersion = playBookRequestVersion
            val loaded = withContext(Dispatchers.IO) {
                val book = bookRepository.getBook(bookId) ?: return@withContext null
                val chapters = bookRepository.getChapters(bookId).sortedBy { it.index }
                val defaultSpeed = preferences.defaultSpeed.first()
                Triple(book, chapters, defaultSpeed)
            } ?: return@withContext
            if (playbackIntentVersion != capturedIntentVersion ||
                playBookRequestVersion != capturedPlayBookVersion ||
                _state.value.musicItem != null ||
                (_state.value.bookId != null && _state.value.bookId != bookId)
            ) {
                return@withContext
            }
            val (book, chapters, defaultSpeed) = loaded
            if (chapters.isEmpty()) return@withContext
            val c = controller ?: return@withContext
            val matchedIndex = chapterId?.let { target ->
                chapters.indexOfFirst { it.id == target }.takeIf { it >= 0 }
            }
            val startIndex = matchedIndex ?: 0
            val ch = chapters[startIndex]
            val pos = ch.toPlaybackPosition(book, if (matchedIndex != null) positionMs else 0L)
            val speed = PlaybackSpeeds.normalize(book.playbackSpeed ?: defaultSpeed)
            val items = buildQueueItems(book, chapters, initialSpeed = speed)
            c.setMediaItems(items, startIndex, pos)
            c.setPlaybackSpeed(speed)
            c.prepare()
            if (wasPlaying) c.play() else c.pause()
            bookSpeedOverrideBookId = book.id
            bookSpeedOverrideValue = book.playbackSpeed != null
            _state.value = _state.value.copy(
                chapterCount = chapters.size,
                speed = speed,
                usesBookSpeedOverride = book.playbackSpeed != null,
            )
            updateFromMediaItem(
                item = items[startIndex],
                explicitIndex = startIndex,
                explicitPositionMs = pos,
                explicitItems = items,
            )
        }
    }

    /**
     * Switch to another chapter of the book that is already loaded, without rebuilding the queue.
     * Keeps the current play/pause state — tapping a chapter while paused should not start audio.
     * Returns false when the book is not the live one, so the caller can fall back to [playBook].
     */
    fun playChapterInCurrentBook(chapterId: Long): Boolean {
        val bookId = _state.value.bookId ?: return false
        val c = controller ?: return false
        val targetId = "${bookId}_$chapterId"
        val index = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == targetId }
            ?: return false
        playbackIntentVersion++
        _state.value = _state.value.copy(lastError = null, errorCanSkip = false)
        markPreparing()
        val targetItem = c.getMediaItemAt(index)
        c.seekTo(index, 0L)
        if (c.playbackState == Player.STATE_IDLE) {
            c.prepare()
        }
        updateFromMediaItem(
            item = targetItem,
            explicitIndex = index,
            explicitPositionMs = 0L,
        )
        return true
    }

    /** Flushes Service progress before chapters are changed or a book is removed. */
    suspend fun prepareLibraryMutation(
        bookId: Long,
        clearPlaylist: Boolean = false,
    ): LibraryMutationSnapshot {
        withContext(Dispatchers.Main.immediate) {
            if (clearPlaylist || bookId > 0L) {
                playBookRequestVersion++
                playBookJob?.cancel()
            }
        }
        ensureConnected()
        val result = withContext(Dispatchers.Main.immediate) {
            val c = controller ?: return@withContext null
            c.sendCustomCommand(
                SessionCommand(CustomCommands.PREPARE_LIBRARY_MUTATION, Bundle.EMPTY),
                bundleOf(
                    PlaybackStateKeys.MUTATION_BOOK_ID to bookId,
                    PlaybackStateKeys.MUTATION_CLEAR_PLAYLIST to clearPlaylist,
                ),
            ).awaitResult()
        } ?: return LibraryMutationSnapshot()
        if (result.resultCode != androidx.media3.session.SessionResult.RESULT_SUCCESS) {
            error("无法保存当前播放进度，请稍后重试")
        }
        val extras = result.extras
        val snapshot = LibraryMutationSnapshot(
            bookId = extras.getLong(PlaybackStateKeys.MUTATION_BOOK_ID, -1L).takeIf { it > 0L },
            wasActive = extras.getBoolean(PlaybackStateKeys.MUTATION_WAS_ACTIVE, false),
            wasPlaying = extras.getBoolean(PlaybackStateKeys.MUTATION_WAS_PLAYING, false),
            chapterId = extras.getLong(PlaybackStateKeys.MUTATION_CHAPTER_ID, -1L).takeIf { it > 0L },
            positionMs = extras.getLong(PlaybackStateKeys.MUTATION_POSITION_MS, 0L),
        )
        if (clearPlaylist && snapshot.wasActive) {
            withContext(Dispatchers.Main.immediate) {
                playBookRequestVersion++
                bookSpeedOverrideBookId = null
                bookSpeedOverrideValue = null
                _state.value = PlayerUiState(isConnected = true)
            }
        }
        return snapshot
    }

    fun play() {
        playbackIntentVersion++
        val c = controller ?: return
        _state.value = _state.value.copy(lastError = null, errorCanSkip = false)
        when (c.playbackState) {
            Player.STATE_IDLE -> {
                if (c.mediaItemCount > 0) {
                    markPreparing()
                    c.prepare()
                }
            }
            Player.STATE_ENDED -> {
                c.seekTo(0L)
            }
        }
        c.play()
    }

    suspend fun musicQueueCommand(action: String, args: Bundle = Bundle()) =
        sendMusicCommand(CustomCommands.MUSIC_QUEUE, Bundle(args).apply { putString("action", action) })

    suspend fun stopMusic() = sendMusicCommand(CustomCommands.STOP_MUSIC)
    suspend fun refreshMusic() = sendMusicCommand(CustomCommands.REFRESH_MUSIC)
    suspend fun toggleMusic() = sendMusicCommand(CustomCommands.TOGGLE_MUSIC)
    suspend fun seekMusicForward() = sendMusicCommand(CustomCommands.SEEK_MUSIC_FORWARD)

    private suspend fun sendMusicCommand(action: String, args: Bundle = Bundle.EMPTY): Boolean {
        withContext(Dispatchers.Main.immediate) {
            playbackIntentVersion++
            playBookRequestVersion++
            playBookJob?.cancel()
        }
        ensureConnected()
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        val result = controller?.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args)?.awaitResult()
        return result?.resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS
    }
    fun pause() {
        playbackIntentVersion++
        controller?.pause()
    }

    suspend fun pauseForPreview(): PreviewResumeToken {
        ensureConnected()
        val current = controller
        val token = PreviewResumeToken(current?.currentMediaItem?.mediaId, current?.playWhenReady == true, ++playbackIntentVersion)
        current?.pause()
        return token
    }

    fun resumeAfterPreview(token: PreviewResumeToken) {
        val current = controller ?: return
        if (token.intentVersion == playbackIntentVersion && token.wasPlaying && token.mediaId != null && current.currentMediaItem?.mediaId == token.mediaId && current.playerError == null) current.play()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        val activelyPlayingOrLoading = c.playWhenReady &&
            c.playbackState != Player.STATE_ENDED &&
            c.playbackState != Player.STATE_IDLE &&
            c.playerError == null
        if (activelyPlayingOrLoading) {
            pause()
        } else {
            play()
        }
    }

    fun seekTo(positionMs: Long) {
        playbackIntentVersion++
        controller?.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun seekChapterPosition(positionMs: Long) {
        seekTo((positionMs - _state.value.playbackOffsetMs).coerceAtLeast(0L))
    }

    fun seekBy(deltaMs: Long) {
        playbackIntentVersion++
        val c = controller ?: return
        val target = (c.currentPosition + deltaMs).coerceAtLeast(0L)
        val dur = c.duration
        c.seekTo(if (dur > 0) target.coerceAtMost(dur) else target)
    }

    fun nextChapter() {
        playbackIntentVersion++
        val c = controller ?: return
        if (!c.hasNextMediaItem()) return
        _state.value = _state.value.copy(lastError = null, errorCanSkip = false)
        markPreparing()
        c.seekToNextMediaItem()
        if (c.playbackState == Player.STATE_IDLE) {
            c.prepare()
        }
    }

    fun previousChapter() {
        playbackIntentVersion++
        val c = controller ?: return
        _state.value = _state.value.copy(lastError = null, errorCanSkip = false)
        if (c.currentPosition > 3_000L) {
            c.seekTo(0L)
            if (c.playbackState == Player.STATE_IDLE) {
                markPreparing()
                c.prepare()
            }
        } else if (c.hasPreviousMediaItem()) {
            markPreparing()
            c.seekToPreviousMediaItem()
            if (c.playbackState == Player.STATE_IDLE) {
                c.prepare()
            }
        } else {
            c.seekTo(0L)
            if (c.playbackState == Player.STATE_IDLE) {
                markPreparing()
                c.prepare()
            }
        }
    }

    fun setSpeed(speed: Float, asBookDefault: Boolean = true) {
        val targetSpeed = PlaybackSpeeds.normalize(speed)
        val bookId = _state.value.bookId
        scope.launch {
            try {
                if (asBookDefault && bookId != null) {
                    bookRepository.setBookPlaybackSpeed(bookId, targetSpeed)
                    if (_state.value.musicItem == null && _state.value.bookId == bookId) {
                        controller?.setPlaybackSpeed(targetSpeed)
                        bookSpeedOverrideBookId = bookId
                        bookSpeedOverrideValue = true
                        _state.value = _state.value.copy(speed = targetSpeed, usesBookSpeedOverride = true)
                    }
                } else {
                    preferences.setDefaultSpeed(targetSpeed)
                    if (_state.value.musicItem == null && bookId != null && _state.value.bookId == bookId && !_state.value.usesBookSpeedOverride) {
                        controller?.setPlaybackSpeed(targetSpeed)
                        _state.value = _state.value.copy(speed = targetSpeed)
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _state.value = _state.value.copy(lastError = e.message ?: "倍速保存失败")
            }
        }
    }

    fun useGlobalSpeed() {
        val bookId = _state.value.bookId ?: return
        scope.launch {
            try {
                bookRepository.setBookPlaybackSpeed(bookId, null)
                val speed = PlaybackSpeeds.normalize(preferences.defaultSpeed.first())
                if (_state.value.musicItem != null || _state.value.bookId != bookId) return@launch
                controller?.setPlaybackSpeed(speed)
                bookSpeedOverrideBookId = bookId
                bookSpeedOverrideValue = false
                _state.value = _state.value.copy(speed = speed, usesBookSpeedOverride = false)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _state.value = _state.value.copy(lastError = e.message ?: "倍速设置失败")
            }
        }
    }

    suspend fun setAutoPlayNext(bookId: Long, enabled: Boolean) {
        ensureConnected()
        val c = controller
        bookRepository.setAutoPlayNext(bookId, enabled)
        if (c == null || _state.value.bookId != bookId) {
            return
        }
        val result = c.sendCustomCommand(
            SessionCommand(CustomCommands.SET_AUTO_PLAY_NEXT, Bundle.EMPTY),
            bundleOf("bookId" to bookId, "enabled" to enabled),
        ).awaitResult()
        if (result.resultCode != androidx.media3.session.SessionResult.RESULT_SUCCESS) {
            error("更新连播设置失败")
        }
    }

    suspend fun setSkipOffsets(bookId: Long, skipIntroMs: Long, skipOutroMs: Long) {
        bookRepository.setSkipOffsets(bookId, skipIntroMs, skipOutroMs)
        if (_state.value.musicItem != null || _state.value.bookId != bookId) return

        ensureConnected()
        val loaded = withContext(Dispatchers.IO) {
            val b = bookRepository.getBook(bookId) ?: return@withContext null
            val chs = bookRepository.getChapters(bookId).sortedBy { it.index }
            b to chs
        } ?: return
        val (book, chapters) = loaded
        if (chapters.isEmpty()) return

        withContext(Dispatchers.Main.immediate) {
            val c = controller ?: return@withContext
            if (_state.value.musicItem != null || _state.value.bookId != bookId) return@withContext

            val currentChapterId = _state.value.chapterId
            val startIndex = chapters.indexOfFirst { it.id == currentChapterId }
                .takeIf { it >= 0 }
                ?: c.currentMediaItemIndex.coerceIn(0, chapters.lastIndex)
            val chapter = chapters[startIndex]
            // currentPosition is relative to whatever clip the live queue was built with,
            // so map it through source-file coordinates into the new clip window.
            val liveClipStartMs = c.currentMediaItem?.clippingConfiguration?.startPositionMs ?: 0L
            val absolutePositionMs = liveClipStartMs + c.currentPosition.coerceAtLeast(0L)
            val newClip = chapterClip(
                chapter.durationMs, book.skipIntroMs, book.skipOutroMs,
                chapter.clipStartMs, chapter.clipEndMs,
            )
            val mappedPositionMs = absoluteToClipRelative(absolutePositionMs, newClip, chapter.durationMs)
            // A grown outro must not drop the listener onto the clip end and instantly
            // finish the chapter; keep at least the minimum playable tail.
            val startPositionMs = newClip.playableDurationMs
                ?.let { playable -> mappedPositionMs.coerceAtMost((playable - MINIMUM_PLAYABLE_MS).coerceAtLeast(0L)) }
                ?: mappedPositionMs
            val wasPlaying = c.playWhenReady &&
                c.playbackState != Player.STATE_ENDED &&
                c.playbackState != Player.STATE_IDLE &&
                c.playerError == null
            val speed = c.playbackParameters.speed
            val items = buildQueueItems(book, chapters, initialSpeed = speed)

            c.setMediaItems(
                items,
                startIndex,
                startPositionMs,
            )
            c.setPlaybackSpeed(speed)
            c.prepare()
            if (wasPlaying) c.play() else c.pause()
            _state.value = _state.value.copy(chapterCount = chapters.size)
            updateFromMediaItem(
                item = items[startIndex],
                explicitIndex = startIndex,
                explicitPositionMs = startPositionMs,
                explicitItems = items,
            )
        }
    }

    suspend fun refreshQueueMetadata(bookId: Long) {
        if (_state.value.musicItem != null || _state.value.bookId != bookId) return
        val loaded = withContext(Dispatchers.IO) {
            val book = bookRepository.getBook(bookId) ?: return@withContext null
            val chapters = bookRepository.getChapters(bookId).sortedBy { it.index }
            book to chapters
        } ?: return
        val (book, chapters) = loaded
        withContext(Dispatchers.Main.immediate) {
            val c = controller ?: return@withContext
            if (_state.value.musicItem != null ||
                _state.value.bookId != bookId ||
                chapters.isEmpty() ||
                c.mediaItemCount != chapters.size
            ) {
                return@withContext
            }
            val updated = buildQueueItems(book, chapters)
            val changedIndices = updated.indices.filter { idx ->
                val old = c.getMediaItemAt(idx)
                val next = updated[idx]
                old.mediaId != next.mediaId ||
                    old.localConfiguration?.uri != next.localConfiguration?.uri ||
                    old.clippingConfiguration != next.clippingConfiguration ||
                    old.mediaMetadata.title != next.mediaMetadata.title ||
                    old.mediaMetadata.albumTitle != next.mediaMetadata.albumTitle ||
                    old.mediaMetadata.artist != next.mediaMetadata.artist ||
                    old.mediaMetadata.artworkUri != next.mediaMetadata.artworkUri
            }
            if (changedIndices.size in 1..8) {
                for (idx in changedIndices) {
                    c.replaceMediaItem(idx, updated[idx])
                }
            } else if (changedIndices.isNotEmpty()) {
                var start = 0
                while (start < updated.size) {
                    val end = minOf(start + 250, updated.size)
                    c.replaceMediaItems(start, end, updated.subList(start, end))
                    start = end
                }
            }
            bookSpeedOverrideBookId = bookId
            bookSpeedOverrideValue = book.playbackSpeed != null
            _state.value = _state.value.copy(
                bookTitle = book.title,
                coverPath = book.coverPath,
                usesBookSpeedOverride = book.playbackSpeed != null,
            )
            updateFromMediaItem(c.currentMediaItem)
        }
    }

    fun setSleepMinutes(
        minutes: Int,
        scope: SleepTimerScope = if (_state.value.musicItem != null) SleepTimerScope.MUSIC else SleepTimerScope.BOOKS,
    ) {
        if (minutes <= 0) {
            setSleepMode(SleepTimerMode.Off, scope)
        } else {
            setSleepMode(SleepTimerMode.AfterDuration(minutes * 60_000L), scope)
        }
    }

    fun setSleepEndOfChapter(
        scope: SleepTimerScope = if (_state.value.musicItem != null) SleepTimerScope.MUSIC else SleepTimerScope.BOOKS,
    ) {
        setSleepMode(SleepTimerMode.EndOfChapter, scope)
    }

    fun setSleepMode(
        mode: SleepTimerMode,
        scope: SleepTimerScope = if (_state.value.musicItem != null) SleepTimerScope.MUSIC else SleepTimerScope.BOOKS,
    ) {
        val c = controller ?: return
        val args = when (mode) {
            is SleepTimerMode.Off -> bundleOf(
                "mode" to "off",
                "scope" to scope.key,
            )
            is SleepTimerMode.EndOfChapter -> bundleOf(
                "mode" to "end_of_chapter",
                "scope" to scope.key,
                "chapterId" to if (scope == SleepTimerScope.BOOKS) (_state.value.chapterId ?: -1L) else -1L,
            )
            is SleepTimerMode.AfterDuration -> bundleOf(
                "mode" to "duration",
                "scope" to scope.key,
                "durationMs" to mode.durationMs,
            )
        }
        c.sendCustomCommand(SessionCommand(CustomCommands.SET_SLEEP_MODE, Bundle.EMPTY), args)
        _state.value = _state.value.copy(
            sleepMode = mode,
            sleepScope = scope,
            sleepRemainingMs = when (mode) {
                is SleepTimerMode.AfterDuration -> mode.durationMs
                else -> null
            },
            sleepTargetChapterId = when (mode) {
                is SleepTimerMode.EndOfChapter -> if (scope == SleepTimerScope.BOOKS) _state.value.chapterId else null
                else -> null
            },
        )
        sleepJob?.cancel()
        if (mode is SleepTimerMode.AfterDuration) {
            startSleepTicker(SystemClock.elapsedRealtime() + mode.durationMs)
        }
    }

    fun extendSleep(extraMinutes: Int = 10) {
        extendSleep(extraMinutes.coerceAtLeast(1) * 60_000L)
    }

    fun extendSleep(extraMs: Long) {
        val mode = _state.value.sleepMode
        if (mode is SleepTimerMode.AfterDuration) {
            val left = (_state.value.sleepRemainingMs ?: 0L) + extraMs
            setSleepMode(SleepTimerMode.AfterDuration(left), _state.value.sleepScope)
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(lastError = null, errorCanSkip = false)
    }

    private fun startSleepTicker(endElapsedMs: Long) {
        sleepJob?.cancel()
        sleepJob = scope.launch {
            while (isActive) {
                val left = endElapsedMs - SystemClock.elapsedRealtime()
                if (left <= 0) {
                    _state.value = _state.value.copy(
                        sleepRemainingMs = null,
                        sleepMode = SleepTimerMode.Off,
                    )
                    break
                }
                _state.value = _state.value.copy(sleepRemainingMs = left)
                delay(1_000)
            }
        }
    }

    private suspend fun ensureConnected() = withContext(Dispatchers.Main.immediate) {
        if (controller?.isConnected == true) return@withContext
        if (controller != null) {
            controller?.removeListener(listener)
            controller = null
            controllerFuture?.let { MediaController.releaseFuture(it) }
            controllerFuture = null
        }
        connect()
        val future = controllerFuture ?: return@withContext
        var failedWithError = false
        val connected = withTimeoutOrNull(5_000L) {
            try {
                suspendCancellableCoroutine<MediaController> { cont ->
                    future.addListener({
                        if (!cont.isActive) return@addListener
                        try {
                            cont.resume(future.get())
                        } catch (e: Exception) {
                            cont.resumeWithException(e)
                        }
                    }, MoreExecutors.directExecutor())
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                failedWithError = true
                if (controllerFuture === future) {
                    MediaController.releaseFuture(future)
                    controllerFuture = null
                }
                _state.value = _state.value.copy(
                    isConnected = false,
                    lastError = e.message ?: "无法连接播放服务",
                    errorCanSkip = false,
                )
                null
            }
        }
        if (connected == null) {
            if (controller == null && controllerFuture === future && !future.isDone) {
                MediaController.releaseFuture(future)
                controllerFuture = null
            }
            if (!failedWithError && controller?.isConnected != true) {
                _state.value = _state.value.copy(
                    isConnected = false,
                    lastError = "连接播放服务超时，请稍后重试",
                    errorCanSkip = false,
                )
            }
            return@withContext
        }
        if (controller == null && connected.isConnected) {
            controller = connected
            connected.addListener(listener)
            syncFromController(connected)
            syncRuntimeState(connected.sessionExtras)
            updateLoadingState(connected.playbackState)
            syncProgressLoop()
            _state.value = _state.value.copy(isConnected = true)
        }
    }

    private fun syncFromController(c: MediaController) {
        _state.value = _state.value.copy(
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0L),
            durationMs = c.duration.coerceAtLeast(0L),
            bufferedMs = c.bufferedPosition.coerceAtLeast(0L),
            speed = c.playbackParameters.speed,
        )
        updateFromMediaItem(c.currentMediaItem)
    }

    private fun syncRuntimeState(extras: Bundle) {
        val now = SystemClock.elapsedRealtime()
        val endAt = extras.getLong(PlaybackStateKeys.SLEEP_END_ELAPSED_MS, -1L)
        val remaining = (endAt - now).coerceAtLeast(0L)
        val mode = when (extras.getString(PlaybackStateKeys.SLEEP_MODE, "off")) {
            "duration" -> {
                if (endAt > now && remaining > 0L) {
                    SleepTimerMode.AfterDuration(remaining)
                } else {
                    SleepTimerMode.Off
                }
            }
            "end_of_chapter" -> SleepTimerMode.EndOfChapter
            else -> SleepTimerMode.Off
        }
        val target = if (mode is SleepTimerMode.EndOfChapter) {
            extras.getLong(PlaybackStateKeys.SLEEP_TARGET_CHAPTER_ID, -1L).takeIf { it > 0L }
        } else {
            null
        }
        val scope = SleepTimerScope.fromKey(extras.getString(PlaybackStateKeys.SLEEP_SCOPE))
        _state.value = _state.value.copy(
            sleepMode = mode,
            sleepScope = scope,
            sleepRemainingMs = if (mode is SleepTimerMode.AfterDuration) remaining else null,
            sleepTargetChapterId = target,
        )
        sleepJob?.cancel()
        sleepJob = null
        if (mode is SleepTimerMode.AfterDuration) {
            startSleepTicker(endAt)
        }
    }

    private fun updateFromMediaItem(
        item: MediaItem?,
        explicitIndex: Int? = null,
        explicitPositionMs: Long? = null,
        explicitItems: List<MediaItem>? = null,
    ) {
        if (item == null || isMusicMediaId(item.mediaId)) {
            bookSpeedOverrideBookId = null
            bookSpeedOverrideValue = null
            val previous = _state.value
            _state.value = PlayerUiState(
                musicItem = MusicMediaItems.item(item), isConnected = previous.isConnected,
                isPlaying = item != null && previous.isPlaying,
                isPreparing = item != null && previous.isPreparing, isBuffering = item != null && previous.isBuffering,
                positionMs = controller?.currentPosition?.coerceAtLeast(0) ?: 0,
                durationMs = controller?.duration?.coerceAtLeast(0) ?: 0,
                bufferedMs = controller?.bufferedPosition?.coerceAtLeast(0) ?: 0,
                speed = controller?.playbackParameters?.speed ?: 1f,
                sleepMode = previous.sleepMode,
                sleepScope = previous.sleepScope,
                sleepRemainingMs = previous.sleepRemainingMs,
            )
            return
        }
        val extras = item.mediaMetadata.extras
        val bookId = extras?.getLong(KEY_BOOK_ID)?.takeIf { it != 0L }
            ?: item.mediaId.substringBefore('_').toLongOrNull()
        if (bookId != null && bookId != bookSpeedOverrideBookId) {
            bookSpeedOverrideBookId = null
            bookSpeedOverrideValue = null
        }
        val chapterId = extras?.getLong(KEY_CHAPTER_ID)
            ?: item.mediaId.substringAfter('_', missingDelimiterValue = "").toLongOrNull()
        val index = extras?.getInt(KEY_CHAPTER_INDEX) ?: 0
        val count = extras?.getInt(KEY_CHAPTER_COUNT) ?: _state.value.chapterCount
        val usesBookSpeedOverride = if (bookId != null && bookId == bookSpeedOverrideBookId) {
            bookSpeedOverrideValue ?: false
        } else {
            extras?.getBoolean(KEY_BOOK_SPEED_OVERRIDE) ?: _state.value.usesBookSpeedOverride
        }
        val skipIntroMs = extras?.getLong(KEY_SKIP_INTRO_MS) ?: _state.value.skipIntroMs
        val skipOutroMs = extras?.getLong(KEY_SKIP_OUTRO_MS) ?: _state.value.skipOutroMs
        val bookTotalMs = extras?.getLong(KEY_BOOK_TOTAL_MS) ?: _state.value.bookDurationMs
        val chapterStartOffsetMs = extras?.getLong(KEY_CHAPTER_START_OFFSET_MS) ?: 0L
        val currentIdx = explicitIndex ?: controller?.currentMediaItemIndex ?: -1
        val itemCount = explicitItems?.size ?: controller?.mediaItemCount ?: 0
        val prevTitle = if (currentIdx > 0 && currentIdx < itemCount) {
            runCatching { explicitItems?.getOrNull(currentIdx - 1) ?: controller?.getMediaItemAt(currentIdx - 1) }
                .getOrNull()
                ?.takeUnless { isMusicMediaId(it.mediaId) }
                ?.mediaMetadata?.title?.toString()
        } else null
        val nextTitle = if (currentIdx >= 0 && currentIdx + 1 < itemCount) {
            runCatching { explicitItems?.getOrNull(currentIdx + 1) ?: controller?.getMediaItemAt(currentIdx + 1) }
                .getOrNull()
                ?.takeUnless { isMusicMediaId(it.mediaId) }
                ?.mediaMetadata?.title?.toString()
        } else null
        val controllerIndexMatches = explicitIndex == null || explicitIndex == controller?.currentMediaItemIndex
        val resolvedPositionMs = explicitPositionMs
            ?: controller?.currentPosition?.coerceAtLeast(0L)
            ?: 0L
        val resolvedDurationMs = if (controllerIndexMatches) {
            controller?.duration?.coerceAtLeast(0L) ?: _state.value.durationMs
        } else {
            0L
        }
        _state.value = _state.value.copy(
            musicItem = null,
            bookDurationMs = bookTotalMs,
            bookId = bookId ?: _state.value.bookId,
            bookTitle = item.mediaMetadata.albumTitle?.toString() ?: _state.value.bookTitle,
            chapterId = chapterId,
            chapterTitle = item.mediaMetadata.title?.toString(),
            previousChapterTitle = prevTitle,
            nextChapterTitle = nextTitle,
            chapterIndex = index,
            chapterCount = count,
            usesBookSpeedOverride = usesBookSpeedOverride,
            skipIntroMs = skipIntroMs,
            skipOutroMs = skipOutroMs,
            playbackOffsetMs = extras?.getLong(KEY_PLAYBACK_OFFSET_MS) ?: 0L,
            toneId = extras?.getString(KEY_TONE_ID) ?: "0",
            coverPath = item.mediaMetadata.artworkUri?.let { uri ->
                // Restore plain filesystem paths from file: URIs so covers still resolve
                // after process death (SAF file: persist permission is not guaranteed).
                if (uri.scheme == "file") uri.path else uri.toString()
            } ?: _state.value.coverPath,
            durationMs = resolvedDurationMs,
            positionMs = resolvedPositionMs,
        )
        updateBookPosition(chapterStartOffsetMs, explicitPositionMs = resolvedPositionMs)
    }

    /** True when the whole chapter payload is already in the offline cache. */
    fun isChapterFullyCached(book: Book, remoteItemId: String): Boolean {
        return try {
            cacheManager.isFullyCached(cacheManager.cacheKeyForBookChapter(book, remoteItemId))
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Ask the stream service to decrypt and remux the chapters that are about to play.
     * For Ximalaya books, pre-resolves the next free episode URLs into the short-lived memory cache.
     */
    private fun warmUpcomingChapters(lookahead: Int = 2) {
        val bookId = _state.value.bookId ?: return
        val chapterId = _state.value.chapterId ?: return
        warmJob?.cancel()
        warmJob = scope.launch(Dispatchers.IO) {
            try {
                val book = bookRepository.getBook(bookId) ?: return@launch
                if (!book.isRemote) return@launch
                val audioBookId = book.remoteAudioBookId?.takeIf { it.isNotBlank() } ?: return@launch
                val chapters = bookRepository.getChapters(bookId).sortedBy { it.index }
                val index = chapters.indexOfFirst { it.id == chapterId }
                if (index < 0) return@launch
                chapters.drop(index + 1).take(lookahead).forEach { chapter ->
                    ensureActive()
                    val itemId = chapter.remoteItemId?.takeIf { it.isNotBlank() } ?: return@forEach
                    if (isChapterFullyCached(book, itemId)) return@forEach
                    when (book.sourceType) {
                        BookSourceType.FQNOVEL -> {
                            val tone = com.tingxia.app.data.remote.FqEndpoints.normalizeTone(book.remoteToneId)
                            runCatching { fqPlayInfoResolver.warm(audioBookId, itemId, tone) }
                        }
                        BookSourceType.XIMALAYA -> {
                            runCatching { ximalayaSession.resolveTrackUrl(itemId, allowCache = true) }
                        }
                        BookSourceType.LOCAL -> Unit
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                // Best-effort prefetch
            }
        }
    }

    private fun updateBookPosition(
        chapterStartOffsetMs: Long? = null,
        explicitPositionMs: Long? = null,
    ) {
        if (_state.value.musicItem != null) return
        val c = controller ?: return
        val offset = chapterStartOffsetMs
            ?: c.currentMediaItem?.mediaMetadata?.extras?.getLong(KEY_CHAPTER_START_OFFSET_MS)
            ?: return
        val pos = explicitPositionMs ?: c.currentPosition.coerceAtLeast(0L)
        _state.value = _state.value.copy(
            bookPositionMs = offset + pos + _state.value.playbackOffsetMs,
        )
    }

    private fun startProgressLoop() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive) {
                val c = controller
                if (c != null) {
                    _state.value = _state.value.copy(
                        positionMs = c.currentPosition.coerceAtLeast(0L),
                        durationMs = c.duration.coerceAtLeast(0L),
                        bufferedMs = c.bufferedPosition.coerceAtLeast(0L),
                        isPlaying = c.isPlaying,
                    )
                    updateBookPosition()
                }
                delay(PlaybackFeedback.POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopProgressLoop() {
        positionJob?.cancel()
        positionJob = null
    }

    /** Polls while playing *or* stalled: a frozen buffer readout looks like a hung app. */
    private fun syncProgressLoop() {
        val c = controller
        val needed = c != null &&
            (c.isPlaying || c.playbackState == Player.STATE_BUFFERING || _state.value.isPreparing)
        if (needed) startProgressLoop() else stopProgressLoop()
    }

    /**
     * Maps the raw player state onto the two flags the UI reads.
     *
     * `isPreparing` is set by the caller the moment a chapter is requested, so the tap has
     * instant feedback; it is cleared as soon as the player is ready. A mid-stream stall only
     * raises `isBuffering` after [PlaybackFeedback.BUFFERING_GRACE_MS], otherwise every short
     * network hiccup flashes a spinner.
     */
    private fun updateLoadingState(playbackState: Int) {
        when (playbackState) {
            Player.STATE_READY, Player.STATE_ENDED -> {
                bufferingJob?.cancel()
                bufferingJob = null
                preparingJob?.cancel()
                preparingJob = null
                if (_state.value.isPreparing || _state.value.isBuffering) {
                    _state.value = _state.value.copy(isPreparing = false, isBuffering = false)
                }
            }
            Player.STATE_BUFFERING -> {
                // A stall only matters while the player is trying to play: after a manual
                // pause the buffer refilling in the background is not the listener's problem.
                // isPreparing is left alone — a paused chapter switch still loads, and its
                // watchdog clears it once the player leaves BUFFERING.
                if (controller?.playWhenReady != true) {
                    bufferingJob?.cancel()
                    bufferingJob = null
                    if (_state.value.isBuffering) {
                        _state.value = _state.value.copy(isBuffering = false)
                    }
                    return
                }
                if (_state.value.isPreparing || _state.value.isBuffering) return
                if (bufferingJob?.isActive == true) return
                bufferingJob = scope.launch {
                    delay(PlaybackFeedback.BUFFERING_GRACE_MS)
                    val c = controller
                    if (c?.playbackState == Player.STATE_BUFFERING && c.playWhenReady) {
                        _state.value = _state.value.copy(isBuffering = true)
                    }
                }
            }
            else -> clearLoadingState()
        }
    }

    private fun markPreparing(startWatchdog: Boolean = true) {
        bufferingJob?.cancel()
        bufferingJob = null
        preparingJob?.cancel()
        preparingJob = null
        _state.value = _state.value.copy(isPreparing = true, isBuffering = false, bufferedMs = 0L)
        startProgressLoop()
        if (startWatchdog) armPreparingWatchdog()
    }

    private fun armPreparingWatchdog() {
        preparingJob?.cancel()
        preparingJob = scope.launch {
            // Safety net: a cached or local chapter can reach READY without emitting a
            // state change, and a spinner that outlives the load is worse than none.
            while (isActive) {
                delay(120)
                val playbackState = controller?.playbackState ?: break
                if (playbackState != Player.STATE_BUFFERING) break
            }
            if (_state.value.isPreparing) {
                _state.value = _state.value.copy(isPreparing = false)
            }
            syncProgressLoop()
        }
    }

    private fun clearLoadingState() {
        bufferingJob?.cancel()
        bufferingJob = null
        preparingJob?.cancel()
        preparingJob = null
        if (_state.value.isPreparing || _state.value.isBuffering) {
            _state.value = _state.value.copy(isPreparing = false, isBuffering = false)
        }
        syncProgressLoop()
    }

    companion object {
        const val KEY_BOOK_ID = "book_id"
        const val KEY_CHAPTER_ID = "chapter_id"
        const val KEY_CHAPTER_INDEX = "chapter_index"
        const val KEY_CHAPTER_COUNT = "chapter_count"
        const val KEY_AUTO_PLAY_NEXT = "auto_play_next"
        const val KEY_BOOK_SPEED_OVERRIDE = "book_speed_override"
        const val KEY_SKIP_INTRO_MS = "skip_intro_ms"
        const val KEY_SKIP_OUTRO_MS = "skip_outro_ms"
        const val KEY_PLAYBACK_OFFSET_MS = "playback_offset_ms"
        const val KEY_TONE_ID = "tone_id"
        const val KEY_BOOK_TOTAL_MS = "book_total_ms"
        const val KEY_CHAPTER_START_OFFSET_MS = "chapter_start_offset_ms"
        const val KEY_INITIAL_SPEED = "initial_playback_speed"

        /** Builds queue items with each chapter's linear start offset baked in. */
        fun buildQueueItems(book: Book, chapters: List<Chapter>, initialSpeed: Float? = null): List<MediaItem> {
            var acc = 0L
            return chapters.sortedBy { it.index }.map { ch ->
                val item = ch.toMediaItem(book, chapters.size, acc, initialSpeed)
                acc += ch.durationMs.coerceAtLeast(0L)
                item
            }
        }
    }
}

private suspend fun ListenableFuture<androidx.media3.session.SessionResult>.awaitResult(): androidx.media3.session.SessionResult =
    suspendCancellableCoroutine { continuation ->
        addListener(
            {
                try {
                    continuation.resume(get())
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                }
            },
            MoreExecutors.directExecutor(),
        )
        continuation.invokeOnCancellation { cancel(true) }
    }

@androidx.annotation.OptIn(UnstableApi::class)
fun Chapter.toMediaItem(
    book: Book,
    chapterCount: Int = 0,
    chapterStartOffsetMs: Long = 0L,
    initialSpeed: Float? = null,
): MediaItem {
    val clip = chapterClip(
        durationMs = durationMs,
        skipIntroMs = book.skipIntroMs,
        skipOutroMs = book.skipOutroMs,
        clipStartMs = clipStartMs,
        clipEndMs = clipEndMs,
    )
    val extras = bundleOf(
        PlayerController.KEY_BOOK_ID to book.id,
        PlayerController.KEY_CHAPTER_ID to id,
        PlayerController.KEY_CHAPTER_INDEX to index,
        PlayerController.KEY_CHAPTER_COUNT to chapterCount,
        PlayerController.KEY_AUTO_PLAY_NEXT to book.autoPlayNext,
        PlayerController.KEY_BOOK_SPEED_OVERRIDE to (book.playbackSpeed != null),
        PlayerController.KEY_SKIP_INTRO_MS to book.skipIntroMs,
        PlayerController.KEY_SKIP_OUTRO_MS to book.skipOutroMs,
        PlayerController.KEY_PLAYBACK_OFFSET_MS to playbackOffsetMs(book),
        PlayerController.KEY_TONE_ID to (book.remoteToneId ?: "0"),
        PlayerController.KEY_BOOK_TOTAL_MS to book.totalDurationMs,
        PlayerController.KEY_CHAPTER_START_OFFSET_MS to chapterStartOffsetMs,
    ).apply {
        if (initialSpeed != null) {
            putFloat(PlayerController.KEY_INITIAL_SPEED, initialSpeed)
        }
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(displayTitle)
        .setAlbumTitle(book.title)
        .setArtist(book.author ?: book.title)
        .setArtworkUri(book.coverPath?.let { path ->
            if (path.startsWith("content:") || path.startsWith("file:") || path.startsWith("http")) {
                android.net.Uri.parse(path)
            } else {
                android.net.Uri.fromFile(java.io.File(path))
            }
        })
        .setExtras(extras)
        .build()
    val clipping = MediaItem.ClippingConfiguration.Builder()
        .setStartPositionMs(clip.startMs)
        .apply { clip.endMs?.let(::setEndPositionMs) }
        .build()
    val isRemoteStream = book.isRemote &&
        !book.remoteAudioBookId.isNullOrBlank() && !remoteItemId.isNullOrBlank()
    val mediaUri = when {
        isRemoteStream && book.sourceType == BookSourceType.XIMALAYA ->
            XimalayaEndpoints.streamUri(book.remoteAudioBookId!!, remoteItemId!!)
        isRemoteStream ->
            com.tingxia.app.data.remote.FqEndpoints.streamUrl(
                book.remoteAudioBookId!!,
                remoteItemId!!,
                book.remoteToneId,
            )
        else -> uri
    }
    return MediaItem.Builder()
        .setMediaId("${book.id}_$id")
        .setUri(mediaUri)
        .apply {
            // Stable cache key per (audiobook, source/voice, chapter) so playback and prefetch
            // share one cache entry regardless of query strings or expiring CDN tokens.
            if (isRemoteStream) {
                val cacheKey = if (book.sourceType == BookSourceType.XIMALAYA) {
                    XimalayaEndpoints.cacheKey(book.remoteAudioBookId!!, remoteItemId!!)
                } else {
                    com.tingxia.app.data.remote.FqEndpoints.cacheKey(
                        book.remoteAudioBookId!!,
                        remoteItemId!!,
                        book.remoteToneId,
                    )
                }
                setCustomCacheKey(cacheKey)
            }
        }
        .setMediaMetadata(metadata)
        .setClippingConfiguration(clipping)
        .build()
}

/** The live queue carries its actual clip offset even while settings are changing. */
fun MediaItem.chapterPosition(positionMs: Long): Long = positionMs.coerceAtLeast(0L) +
    (mediaMetadata.extras?.getLong(PlayerController.KEY_PLAYBACK_OFFSET_MS) ?: 0L)
