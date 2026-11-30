package com.tingxia.app.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.tingxia.app.MainActivity
import com.tingxia.app.BuildConfig
import com.tingxia.app.R
import com.tingxia.app.TingXiaApp
import com.tingxia.app.data.repo.BookRepository
import com.tingxia.app.data.repo.StatsRepository
import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.widget.PlaybackWidgetUpdater
import com.tingxia.app.music.playback.MusicMediaItems
import com.tingxia.app.music.playback.MusicMediaSourceFactory
import com.tingxia.app.music.playback.MusicPlaybackCoordinator
import com.tingxia.app.music.playback.MusicPlaybackStore
import com.tingxia.app.music.playback.MusicResumeRepository
import com.tingxia.app.music.provider.BiliMusicProvider
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Single serialized progress writer via [ProgressWriter].
 * UI/PlayerController must not call [BookRepository.saveProgress].
 */
@UnstableApi
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var bookRepository: BookRepository
    @Inject lateinit var preferences: UserPreferencesRepository
    @Inject lateinit var statsRepository: StatsRepository
    @Inject lateinit var cacheManager: CacheManager
    @Inject lateinit var biliMusic: dagger.Lazy<BiliMusicProvider>
    @Inject lateinit var musicStore: MusicPlaybackStore
    @Inject lateinit var musicDao: com.tingxia.app.music.data.MusicDao
    @Inject lateinit var musicResume: MusicResumeRepository
    @Inject lateinit var musicLibrary: com.tingxia.app.music.data.MusicLibraryRepository

    private var mediaSession: MediaSession? = null
    private lateinit var music: MusicPlaybackCoordinator
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val progressScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sleepJob: Job? = null
    private var tickerJob: Job? = null
    private var progressWriter: ProgressWriter? = null

    private var sleepMode: SleepTimerMode = SleepTimerMode.Off
    private var sleepTargetChapterId: Long? = null
    private var sleepEndElapsedMs: Long? = null
    private var originalVolume: Float? = null
    private var fadeJob: Job? = null
    private var currentAutoPlayNext: Boolean = true

    private var lastBookId: Long? = null
    private var lastChapterId: Long? = null
    private var lastPositionMs: Long = 0L

    // Real-listening-time tracking: wall-clock deltas between ticker ticks while playing.
    private val listeningTracker = ListeningTracker()
    private val statsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val statsWrites = kotlinx.coroutines.channels.Channel<suspend () -> Unit>(kotlinx.coroutines.channels.Channel.UNLIMITED)

    override fun onCreate() {
        super.onCreate()
        statsScope.launch {
            for (write in statsWrites) {
                try { write() } catch (error: Exception) { Log.w(TAG, "Listening write failed", error) }
            }
            statsScope.cancel()
        }
        setMediaNotificationProvider(
            CoverColorMediaNotificationProvider(
                this,
                DefaultMediaNotificationProvider.Builder(this)
                    .setChannelId(TingXiaApp.PLAYBACK_CHANNEL_ID)
                    .setChannelName(R.string.notification_channel_playback)
                    .build(),
            ),
        )
        progressWriter = ProgressWriter(
            scope = progressScope,
            save = { bookId, chapterId, positionMs ->
                bookRepository.saveProgress(bookId, chapterId, positionMs)
            },
            onWriteFailure = { error -> Log.w(TAG, "Progress write failed", error) },
        )

        // Remote http(s) reads go through the shared audio cache via
        // CacheDataSource; content:// SAF URIs fall through to the local resolver
        // (DefaultDataSource delegates non-http to File/ContentDataSource, which
        // simply never hit the cache upstream).
        // Speech streaming, not video: keeping minutes of audio in memory is cheap and it is
        // the difference between a chapter that stalls on every subway tunnel and one that
        // rides it out. bufferForPlayback stays low so starting a chapter is still quick, and
        // the back buffer means a 30s rewind replays from memory instead of refetching.
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 60_000,
                /* maxBufferMs = */ 180_000,
                /* bufferForPlaybackMs = */ 1_200,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(/* backBufferDurationMs = */ 60_000, /* retainBackBufferFromKeyframe = */ true)
            .build()

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(
                MusicMediaSourceFactory(DefaultMediaSourceFactory(this)
                    .setDataSourceFactory(
                        androidx.media3.datasource.DefaultDataSource.Factory(
                            this,
                            cacheManager.cacheDataSourceFactory(),
                        ),
                    ), musicStore) { item ->
                        when (item.platform) {
                            com.tingxia.app.music.model.MusicPlatform.BILIBILI -> biliMusic.get().resolve(item)
                            com.tingxia.app.music.model.MusicPlatform.YOUTUBE -> throw com.tingxia.app.music.model.MusicException(
                                com.tingxia.app.music.model.MusicFailure.UNAVAILABLE,
                                "当前版本仅支持 B 站音频",
                            )
                        }
                    },
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        music = MusicPlaybackCoordinator(player, serviceScope, biliMusic, musicResume, musicStore, musicDao) {
            val ids = parseIds(player.currentMediaItem)
            val position = player.currentMediaItem?.chapterPosition(player.currentPosition) ?: 0L
            val wasPlaying = player.isPlaying
            player.pause()
            val saved = if (ids != null) progressWriter?.flushWithCurrent(ids.first, ids.second, position) == true
                else progressWriter?.flushPending() != false
            if (!saved && wasPlaying) player.play()
            if (saved) flushStats()
            saved
        }

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val isOwnApp = controller.packageName == packageName
                val isTrustedSystemController = controller.isTrusted ||
                    session.isMediaNotificationController(controller) ||
                    session.isAutomotiveController(controller) ||
                    session.isAutoCompanionController(controller)
                if (!isOwnApp && !isTrustedSystemController) {
                    return MediaSession.ConnectionResult.reject()
                }
                val sessionCommands = SessionCommands.Builder().apply {
                    if (isOwnApp) {
                        add(SessionCommand(CustomCommands.SEEK_BACK_15, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.SEEK_FWD_15, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.SEEK_BACK_30, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.SEEK_FWD_30, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.SET_SLEEP_MODE, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.SET_BOOK_SPEED, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.SET_AUTO_PLAY_NEXT, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.PREPARE_LIBRARY_MUTATION, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.PLAY_MUSIC, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.MUSIC_QUEUE, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.STOP_MUSIC, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.REFRESH_MUSIC, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.TOGGLE_MUSIC, Bundle.EMPTY))
                        add(SessionCommand(CustomCommands.SEEK_MUSIC_FORWARD, Bundle.EMPTY))
                    }
                }.build()
                val playerCommands = if (isOwnApp) {
                    Player.Commands.Builder().addAllCommands().build()
                } else {
                    // External trusted surfaces may control transport, but must not
                    // replace the queue or inject arbitrary media items.
                    Player.Commands.Builder()
                        .add(Player.COMMAND_PLAY_PAUSE)
                        .add(Player.COMMAND_PREPARE)
                        .add(Player.COMMAND_STOP)
                        .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                        .add(Player.COMMAND_SEEK_TO_NEXT)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .add(Player.COMMAND_SEEK_BACK)
                        .add(Player.COMMAND_SEEK_FORWARD)
                        .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                        .add(Player.COMMAND_GET_TIMELINE)
                        .add(Player.COMMAND_GET_METADATA)
                        .build()
                }
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(playerCommands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                if (controller.packageName != packageName) {
                    return Futures.immediateFuture(
                        SessionResult(SessionError.ERROR_PERMISSION_DENIED),
                    )
                }
                val p = session.player
                if (music.isLibraryMutationInProgress && customCommand.customAction in
                    setOf(CustomCommands.MUSIC_QUEUE, CustomCommands.PLAY_MUSIC)) {
                    return Futures.immediateFuture(SessionResult(SessionError.ERROR_INVALID_STATE))
                }
                when (customCommand.customAction) {
                    CustomCommands.PLAY_MUSIC -> music.start(args.getString("link").orEmpty())
                    CustomCommands.STOP_MUSIC -> music.stop()
                    CustomCommands.REFRESH_MUSIC -> music.refresh()
                    CustomCommands.TOGGLE_MUSIC -> music.toggle()
                    CustomCommands.MUSIC_QUEUE -> when (args.getString("action")) {
                        "play" -> music.playTracks(
                            args.getStringArrayList("ids").orEmpty(),
                            args.getInt("index"),
                            args.getLong("position"),
                            args.getBoolean("shuffle", false),
                        )
                        "resume" -> music.continueQueue()
                        "enqueue" -> music.enqueue(args.getString("id").orEmpty(), args.getBoolean("next"))
                        "select" -> music.select(args.getString("id").orEmpty())
                        "remove" -> music.remove(args.getString("id").orEmpty())
                        "delete" -> {
                            val future = SettableFuture.create<SessionResult>()
                            serviceScope.launch {
                                try {
                                    val id = args.getString("id").orEmpty()
                                    music.removeFromLibrary(id) { musicLibrary.deleteTrack(id) }.await()
                                    future.set(SessionResult(SessionResult.RESULT_SUCCESS))
                                } catch (error: Exception) {
                                    Log.w(TAG, "Could not remove music from library", error)
                                    future.set(SessionResult(SessionError.ERROR_UNKNOWN))
                                }
                            }
                            return future
                        }
                        "move" -> music.move(args.getString("id").orEmpty(), args.getInt("delta"))
                        "next" -> music.skip(true)
                        "previous" -> music.skip(false)
                        "modes" -> music.setModes(args.getInt("repeat"), args.getBoolean("shuffle"))
                        "seek" -> if (isMusicMediaId(p.currentMediaItem?.mediaId)) p.seekTo(args.getLong("position").coerceAtLeast(0))
                    }
                    CustomCommands.SEEK_MUSIC_FORWARD -> if (isMusicMediaId(p.currentMediaItem?.mediaId)) seekFwd(p, 30_000)
                    CustomCommands.SEEK_BACK_15 ->
                        p.seekTo((p.currentPosition - SeekOffsets.SHORT_MS).coerceAtLeast(0))
                    CustomCommands.SEEK_FWD_15 -> seekFwd(p, SeekOffsets.SHORT_MS)
                    CustomCommands.SEEK_BACK_30 ->
                        p.seekTo((p.currentPosition - SeekOffsets.LONG_MS).coerceAtLeast(0))
                    CustomCommands.SEEK_FWD_30 -> seekFwd(p, SeekOffsets.LONG_MS)
                    CustomCommands.SET_BOOK_SPEED -> {
                        val speed = args.getFloat("speed", 1f)
                        if (!isMusicMediaId(p.currentMediaItem?.mediaId) && speed in PlaybackSpeeds.ALL) p.setPlaybackSpeed(speed)
                    }
                    CustomCommands.SET_AUTO_PLAY_NEXT -> {
                        val requestedBookId = args.getLong("bookId", -1L)
                        val enabled = args.getBoolean("enabled", true)
                        if (requestedBookId == lastBookId) {
                            currentAutoPlayNext = enabled
                            updatePauseAtEnd(p)
                        }
                    }
                    CustomCommands.SET_SLEEP_MODE -> applySleepMode(p, args)
                    CustomCommands.PREPARE_LIBRARY_MUTATION -> {
                        return prepareLibraryMutation(p, args)
                    }
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            override fun onSetMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                music.cancelPending()
                val wasMusic = isMusicMediaId(session.player.currentMediaItem?.mediaId)
                if (!wasMusic) {
                    return Futures.immediateFuture(
                        MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs),
                    )
                }
                val wasPlaying = session.player.isPlaying
                session.player.pause()
                music.persist()
                val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                serviceScope.launch {
                    try {
                        musicResume.flush()
                        result.set(MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
                    } catch (error: Exception) {
                        if (wasPlaying) session.player.play()
                        result.setException(java.io.IOException("未能保存音乐队列，请稍后重试"))
                    }
                }
                return result
            }

            override fun onAddMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>,
            ): ListenableFuture<List<MediaItem>> {
                music.persist()
                music.cancelPending()
                return Futures.immediateFuture(mediaItems)
            }

            override fun onPlaybackResumption(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                val requestVersion = music.requestGeneration
                val job = serviceScope.launch {
                    try {
                        val musicSnapshot = musicResume.queueSnapshot()?.takeIf { it.active }
                        if (requestVersion != music.requestGeneration) throw kotlinx.coroutines.CancellationException("Playback request replaced")
                        if (musicSnapshot != null) {
                            val items = music.prepareResume(musicSnapshot)
                            future.set(MediaSession.MediaItemsWithStartPosition(items, musicSnapshot.index, musicSnapshot.positionMs))
                            return@launch
                        }
                        val resume = withContext(Dispatchers.IO) {
                            val book = bookRepository.getRecentBook()
                                ?: error("没有可恢复的播放记录")
                            if (!bookRepository.checkBookAccess(book.id)) {
                                error("最近播放书籍的目录权限已失效")
                            }
                            val chapters = bookRepository.getChapters(book.id)
                            val plan = createPlaybackResumePlan(
                                book = book,
                                chapters = chapters,
                                defaultSpeed = preferences.defaultSpeed.first(),
                            ) ?: error("最近播放书籍没有可用章节")
                            Triple(book, chapters, plan)
                        }
                        if (requestVersion != music.requestGeneration) throw kotlinx.coroutines.CancellationException("Playback request replaced")
                        val (book, chapters, plan) = resume
                        lastBookId = book.id
                        lastChapterId = chapters[plan.startIndex].id
                        lastPositionMs = plan.startPositionMs + chapters[plan.startIndex].playbackOffsetMs(book)
                        currentAutoPlayNext = book.autoPlayNext
                        session.player.setPlaybackSpeed(plan.speed)
                        updatePauseAtEnd(session.player)
                        future.set(
                            MediaSession.MediaItemsWithStartPosition(
                                PlayerController.buildQueueItems(book, chapters),
                                plan.startIndex,
                                plan.startPositionMs,
                            ),
                        )
                    } catch (error: Exception) {
                        future.setException(error)
                    }
                }
                future.addListener({ if (future.isCancelled) job.cancel() }, com.google.common.util.concurrent.MoreExecutors.directExecutor())
                return future
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(callback)
            .setSessionActivity(sessionActivity)
            .setBitmapLoader(CoilBitmapLoader(this, progressScope))
            .setId("tingxia_playback")
            .build()

        publishRuntimeState()

        startProgressPersistence(player)
    }

    private fun seekFwd(player: Player, delta: Long) {
        val dur = player.duration
        val target = player.currentPosition + delta
        if (dur > 0) player.seekTo(target.coerceAtMost(dur)) else player.seekTo(target)
    }

    private fun startProgressPersistence(player: Player) {
        player.addListener(ChapterCompletionListener(player, { parseIds(it)?.second }) { chapterId ->
            serviceScope.launch(Dispatchers.IO) {
                try {
                    bookRepository.setChapterCompleted(chapterId, true)
                } catch (error: Exception) {
                    Log.w(TAG, "Failed to mark chapter completed: $chapterId", error)
                }
            }
        })
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                delay(5_000)
                captureAndEnqueueCurrent(player)
                trackListening(player)
            }
        }
        player.addListener(object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                if (player.currentMediaItem != null) PlaybackWidgetUpdater.update(this@PlaybackService, player)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                trackListening(player)
                if (!isPlaying) {
                    serviceScope.launch { captureAndEnqueueCurrent(player) }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                trackListening(player)
                if (mediaItem == null) {
                    PlaybackWidgetUpdater.clear(this@PlaybackService)
                } else {
                    PlaybackWidgetUpdater.update(this@PlaybackService, player)
                }
                val isMusic = isMusicMediaId(mediaItem?.mediaId)
                if (isMusic) {
                    lastBookId = null; lastChapterId = null; lastPositionMs = 0
                    player.setPlaybackSpeed(1f)
                }
                player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(if (isMusic) C.AUDIO_CONTENT_TYPE_MUSIC else C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
                val intent = Intent(this@PlaybackService, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("open_music", isMusic)
                }
                mediaSession?.setSessionActivity(PendingIntent.getActivity(this@PlaybackService, if (isMusic) 1 else 0,
                    intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                currentAutoPlayNext = autoPlayNext(mediaItem)
                updatePauseAtEnd(player)
                if (sleepMode is SleepTimerMode.EndOfChapter) {
                    sleepTargetChapterId = parseIds(mediaItem)?.second
                    publishRuntimeState()
                }
                serviceScope.launch { handleEnter(player, mediaItem) }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                PlaybackWidgetUpdater.update(this@PlaybackService, player)
                serviceScope.launch { captureAndEnqueueCurrent(player) }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                PlaybackWidgetUpdater.update(this@PlaybackService, player)
                if (!playWhenReady &&
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
                ) {
                    if (sleepMode is SleepTimerMode.EndOfChapter) clearSleep(restoreVolume = true)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player.currentMediaItem != null) {
                    PlaybackWidgetUpdater.update(this@PlaybackService, player)
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (sleepMode is SleepTimerMode.EndOfChapter) clearSleep(restoreVolume = true)
                }
                // Media3 Player must only be queried on its application thread.
                // Capture both values before dispatching the database write to IO.
                val item = player.currentMediaItem
                val readyDurationMs = player.duration
                val readyIds = parseIds(item)
                // Only an open-ended clip can reveal the original recording duration.
                // A finite clip's duration must never overwrite source metadata.
                if (playbackState == Player.STATE_READY && readyDurationMs > 0L && readyIds != null && item != null &&
                    item.clippingConfiguration.endPositionMs == C.TIME_END_OF_SOURCE
                ) {
                    val (bookId, chapterId) = readyIds
                    val sourceDuration = readyDurationMs + item.clippingConfiguration.startPositionMs
                    val tone = item.mediaMetadata.extras?.getString(PlayerController.KEY_TONE_ID) ?: "0"
                    serviceScope.launch {
                        try {
                            bookRepository.recordRemoteChapterDuration(bookId, chapterId, sourceDuration, tone)
                            val book = bookRepository.getBook(bookId) ?: return@launch
                            val chapter = bookRepository.getChapter(chapterId) ?: return@launch
                            if (book.isRemote && book.skipOutroMs > 0L && player.currentMediaItem == item && (book.remoteToneId ?: "0") == tone) {
                                player.replaceMediaItem(player.currentMediaItemIndex, chapter.toMediaItem(book, player.mediaItemCount,
                                    item.mediaMetadata.extras?.getLong(PlayerController.KEY_CHAPTER_START_OFFSET_MS) ?: 0L))
                            }
                        } catch (error: kotlinx.coroutines.CancellationException) { throw error
                        } catch (error: Exception) { Log.w(TAG, "Could not update recording duration", error) }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (isMusicMediaId(player.currentMediaItem?.mediaId)) return
                val failedItem = player.currentMediaItem
                val bookId = parseIds(failedItem)?.first
                val isPermission = error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION || error.cause is SecurityException
                if (isPermission && bookId != null && bookId > 0L) {
                    serviceScope.launch(Dispatchers.IO) {
                        try {
                            bookRepository.markNeedsReauth(bookId, true)
                        } catch (_: Exception) {
                        }
                    }
                }
                serviceScope.launch {
                    val policy = withContext(Dispatchers.IO) {
                        preferences.playbackErrorPolicy.first()
                    }
                    if (player.currentMediaItem != failedItem) return@launch
                    if (
                        shouldSkipPlaybackError(
                            policy = policy,
                            isPermissionError = isPermission,
                            hasNextChapter = player.hasNextMediaItem(),
                        )
                    ) {
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.play()
                    }
                }
            }
        })
    }

    private suspend fun handleEnter(player: Player, newItem: MediaItem?) {
        val enter = withContext(Dispatchers.Main.immediate) {
            val newIds = parseIds(newItem)
            val newPos = newItem?.chapterPosition(player.currentPosition) ?: 0L
            if (newIds != null) {
                lastBookId = newIds.first
                lastChapterId = newIds.second
                lastPositionMs = newPos
            }
            if (newIds != null) Triple(newIds.first, newIds.second, newPos) else null
        }
        enter?.let { progressWriter?.enqueue(it.first, it.second, it.third) }
    }

    private fun trackListening(player: Player, stopping: Boolean = false) {
        val segment = listeningTracker.update(
            parseIds(player.currentMediaItem)?.first, player.isPlaying && !stopping,
            SystemClock.elapsedRealtime(), System.currentTimeMillis(),
        ) ?: return
        statsWrites.trySend { statsRepository.recordListening(segment.bookId, segment.elapsedMs, segment.endedAtMs) }
    }

    private suspend fun flushStats() {
        val ack = kotlinx.coroutines.CompletableDeferred<Unit>()
        if (statsWrites.trySend { ack.complete(Unit) }.isSuccess) ack.await()
    }

    private suspend fun captureAndEnqueueCurrent(player: Player) {
        val snap = withContext(Dispatchers.Main.immediate) {
            PlaybackWidgetUpdater.update(this@PlaybackService, player)
            val ids = parseIds(player.currentMediaItem)
            val pos = player.currentMediaItem?.chapterPosition(player.currentPosition) ?: 0L
            if (ids != null) {
                lastBookId = ids.first
                lastChapterId = ids.second
                lastPositionMs = pos
            }
            ids?.let { Triple(it.first, it.second, pos) }
        } ?: return
        progressWriter?.enqueue(snap.first, snap.second, snap.third)
    }


    private fun applySleepMode(player: Player, args: Bundle) {
        when (args.getString("mode")) {
            "off" -> clearSleep(restoreVolume = true)
            "end_of_chapter" -> {
                fadeJob?.cancel()
                sleepJob?.cancel()
                restoreVolumeIfNeeded(player)
                sleepMode = SleepTimerMode.EndOfChapter
                sleepEndElapsedMs = null
                val ch = args.getLong("chapterId", -1L).takeIf { it > 0 } ?: lastChapterId
                sleepTargetChapterId = ch
                updatePauseAtEnd(player)
                publishRuntimeState()
            }
            "duration" -> {
                val durationMs = args.getLong("durationMs", 0L)
                scheduleSleepMs(player, durationMs)
            }
            else -> clearSleep(restoreVolume = true)
        }
    }

    private fun scheduleSleepMs(player: Player, durationMs: Long) {
        sleepJob?.cancel()
        fadeJob?.cancel()
        restoreVolumeIfNeeded(player)
        if (durationMs <= 0L) {
            clearSleep(restoreVolume = true)
            return
        }
        val endAt = SystemClock.elapsedRealtime() + durationMs
        sleepMode = SleepTimerMode.AfterDuration(durationMs)
        sleepTargetChapterId = null
        sleepEndElapsedMs = endAt
        updatePauseAtEnd(player)
        publishRuntimeState()
        val fadeWindowMs = minOf(30_000L, durationMs)
        val fadeStartAt = endAt - fadeWindowMs
        sleepJob = serviceScope.launch {
            while (isActive && sleepMode is SleepTimerMode.AfterDuration) {
                val untilFade = fadeStartAt - SystemClock.elapsedRealtime()
                if (untilFade <= 0L) break
                delay(minOf(untilFade, 5_000L))
            }
            if (!isActive || sleepMode !is SleepTimerMode.AfterDuration) return@launch
            val remainingBeforeFade = (endAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (remainingBeforeFade > 0L) {
                startFadeOut(player, remainingBeforeFade)
                while (isActive && sleepMode is SleepTimerMode.AfterDuration) {
                    val left = endAt - SystemClock.elapsedRealtime()
                    if (left <= 0L) break
                    delay(minOf(left, 1_000L))
                }
            }
            if (isActive && sleepMode is SleepTimerMode.AfterDuration) {
                player.pause()
                clearSleep(restoreVolume = true)
            }
        }
    }

    private fun startFadeOut(player: Player, durationMs: Long = 30_000L) {
        fadeJob?.cancel()
        if (originalVolume == null) {
            originalVolume = player.volume
        }
        val startVol = originalVolume ?: player.volume
        val steps = (durationMs / 1_000L).toInt().coerceIn(1, 30)
        val stepDelay = (durationMs / steps).coerceAtLeast(100L)
        fadeJob = serviceScope.launch {
            repeat(steps) { i ->
                if (!isActive) return@launch
                val fraction = 1f - ((i + 1).toFloat() / steps)
                player.volume = (startVol * fraction).coerceAtLeast(0f)
                delay(stepDelay)
            }
        }
    }

    private fun restoreVolumeIfNeeded(player: Player) {
        originalVolume?.let {
            player.volume = it
            originalVolume = null
        }
        fadeJob?.cancel()
        fadeJob = null
    }

    private fun clearSleep(restoreVolume: Boolean) {
        sleepJob?.cancel()
        fadeJob?.cancel()
        sleepJob = null
        fadeJob = null
        sleepMode = SleepTimerMode.Off
        sleepTargetChapterId = null
        sleepEndElapsedMs = null
        if (restoreVolume) {
            mediaSession?.player?.let { restoreVolumeIfNeeded(it) }
        }
        mediaSession?.player?.let { updatePauseAtEnd(it) }
        publishRuntimeState()
    }

    private fun updatePauseAtEnd(player: Player) {
        (player as? ExoPlayer)?.setPauseAtEndOfMediaItems(
            sleepMode is SleepTimerMode.EndOfChapter || !currentAutoPlayNext,
        )
    }

    private fun publishRuntimeState() {
        val mode = when (sleepMode) {
            SleepTimerMode.Off -> "off"
            SleepTimerMode.EndOfChapter -> "end_of_chapter"
            is SleepTimerMode.AfterDuration -> "duration"
        }
        mediaSession?.setSessionExtras(
            Bundle().apply {
                putString(PlaybackStateKeys.SLEEP_MODE, mode)
                putLong(PlaybackStateKeys.SLEEP_END_ELAPSED_MS, sleepEndElapsedMs ?: -1L)
                putLong(PlaybackStateKeys.SLEEP_TARGET_CHAPTER_ID, sleepTargetChapterId ?: -1L)
            },
        )
    }

    private fun prepareLibraryMutation(
        player: Player,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        val future = SettableFuture.create<SessionResult>()
        val requestedBookId = args.getLong(PlaybackStateKeys.MUTATION_BOOK_ID, -1L)
        val clearPlaylist = args.getBoolean(PlaybackStateKeys.MUTATION_CLEAR_PLAYLIST, false)
        val ids = parseIds(player.currentMediaItem)
        val activeBookId = ids?.first
        val wasActive = activeBookId != null && (requestedBookId <= 0L || activeBookId == requestedBookId)
        val wasPlaying = wasActive && player.isPlaying
        val chapterId = if (wasActive) ids?.second else null
        val positionMs = if (wasActive) player.currentMediaItem?.chapterPosition(player.currentPosition) ?: 0L else 0L
        val musicActive = requestedBookId <= 0L && isMusicMediaId(player.currentMediaItem?.mediaId)
        if (wasActive || musicActive) player.pause()
        if (musicActive) { music.cancelPending(); music.persist() }
        serviceScope.launch {
            val musicSaved = !musicActive || runCatching { musicResume.flush() }.isSuccess
            flushStats()
            val saved = if (wasActive) {
                progressWriter?.flushWithCurrent(activeBookId, chapterId, positionMs) ?: false
            } else {
                progressWriter?.flushPending() ?: true
            } && musicSaved
            if (saved && musicSaved && (wasActive || musicActive) && clearPlaylist) {
                player.clearMediaItems()
                lastBookId = null
                lastChapterId = null
                lastPositionMs = 0L
                clearSleep(restoreVolume = true)
            }
            val resultExtras = Bundle().apply {
                putLong(PlaybackStateKeys.MUTATION_BOOK_ID, activeBookId ?: -1L)
                putBoolean(PlaybackStateKeys.MUTATION_WAS_ACTIVE, wasActive)
                putBoolean(PlaybackStateKeys.MUTATION_WAS_PLAYING, wasPlaying)
                putLong(PlaybackStateKeys.MUTATION_CHAPTER_ID, chapterId ?: -1L)
                putLong(PlaybackStateKeys.MUTATION_POSITION_MS, positionMs)
            }
            if (!saved && wasPlaying) player.play()
            future.set(
                if (saved) {
                    SessionResult(SessionResult.RESULT_SUCCESS, resultExtras)
                } else {
                    SessionResult(
                        SessionError(SessionError.ERROR_IO, "无法保存当前播放进度"),
                        resultExtras,
                    )
                },
            )
        }
        return future
    }

    private fun parseIds(item: MediaItem?): Pair<Long, Long>? {
        if (item == null) return null
        val extras = item.mediaMetadata.extras
        return bookMediaIds(item.mediaId,
            extras?.takeIf { it.containsKey(PlayerController.KEY_BOOK_ID) }?.getLong(PlayerController.KEY_BOOK_ID),
            extras?.takeIf { it.containsKey(PlayerController.KEY_CHAPTER_ID) }?.getLong(PlayerController.KEY_CHAPTER_ID))
    }

    private fun autoPlayNext(item: MediaItem?): Boolean =
        item?.mediaMetadata?.extras?.getBoolean(PlayerController.KEY_AUTO_PLAY_NEXT, true) ?: true

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val inactive = player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED ||
            player.playbackState == Player.STATE_IDLE
        if (inactive) {
            // Flush latest progress without tearing down progressWriter/progressScope here:
            // bound clients (singleton PlayerController / widget) can keep the service alive
            // past stopSelf(). Actual scope teardown belongs strictly in onDestroy().
            if (player != null) {
                trackListening(player, stopping = true)
                val ids = parseIds(player.currentMediaItem)
                val pos = player.currentMediaItem?.chapterPosition(player.currentPosition) ?: lastPositionMs
                if (ids != null) {
                    lastBookId = ids.first
                    lastChapterId = ids.second
                    lastPositionMs = pos
                    progressWriter?.enqueue(ids.first, ids.second, pos)
                }
            }
            stopSelf()
        }
    }

    override fun onDestroy() {
        if (::music.isInitialized) music.release()
        mediaSession?.player?.let { trackListening(it, stopping = true) }
        PlaybackWidgetUpdater.markPaused(this)
        statsWrites.close()
        tickerJob?.cancel()
        sleepJob?.cancel()
        fadeJob?.cancel()
        closeWriterWithFinalAsync(mediaSession?.player)
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun closeWriterWithFinalAsync(player: Player?) {
        // Capture latest ids on current thread (player looper or last snapshot).
        val b: Long?
        val ch: Long?
        val pos: Long
        if (player != null) {
            val ids = parseIds(player.currentMediaItem)
            b = ids?.first ?: lastBookId
            ch = ids?.second ?: lastChapterId
            pos = if (ids != null) player.currentMediaItem?.chapterPosition(player.currentPosition) ?: lastPositionMs else lastPositionMs
        } else {
            b = lastBookId
            ch = lastChapterId
            pos = lastPositionMs
        }
        val writer = progressWriter
        progressWriter = null
        if (writer == null) return
        progressScope.launch {
            try {
                // The writer has its own IO lifecycle, so service teardown never blocks main.
                val saved = writer.closeWithFinal(b, ch, pos, timeoutMs = 1_500)
                if (!saved && b != null && ch != null) {
                    Log.w(TAG, "Final progress save did not complete for book=$b chapter=$ch")
                }
            } catch (_: Exception) {
                writer.cancel()
                Log.w(TAG, "Final progress save failed during service teardown")
            } finally {
                progressScope.cancel()
            }
        }
    }

    private companion object {
        const val TAG = "TingXiaPlayback"
    }
}
