package com.tingxia.app.player

import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.IntentCompat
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
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.widget.PlaybackWidgetUpdater
import com.tingxia.app.music.playback.MusicMediaItems
import com.tingxia.app.music.playback.MusicMediaSourceFactory
import com.tingxia.app.music.playback.MusicPlaybackCoordinator
import com.tingxia.app.music.playback.MusicPlaybackStore
import com.tingxia.app.music.playback.MusicResumeRepository
import com.tingxia.app.ximalaya.XimalayaSessionManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.math.abs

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
    @Inject lateinit var fqPlayInfoResolver: FqPlayInfoResolver
    @Inject lateinit var ximalayaSession: XimalayaSessionManager
    @Inject lateinit var mediaPreferences: com.tingxia.app.data.repo.MediaPreferencesRepository
    @Inject lateinit var musicSources: com.tingxia.app.music.provider.MusicSourceRepository
    @Inject lateinit var musicStore: MusicPlaybackStore
    @Inject lateinit var musicDao: com.tingxia.app.music.data.MusicDao
    @Inject lateinit var musicResume: MusicResumeRepository
    @Inject lateinit var musicLibrary: com.tingxia.app.music.data.MusicLibraryRepository
    @Inject lateinit var musicMetadata: com.tingxia.app.music.lyrics.MusicMetadataRepository
    @Inject lateinit var musicAudioSettings: com.tingxia.app.music.audio.MusicAudioSettings
    private var musicAudioController: com.tingxia.app.music.audio.MusicAudioController? = null
    private var desktopLyrics: com.tingxia.app.music.audio.DesktopLyricsController? = null

    private var mediaSession: MediaSession? = null
    private lateinit var music: MusicPlaybackCoordinator
    private var transitionWakeLock: PowerManager.WakeLock? = null
    private var shakeGraceWakeLock: PowerManager.WakeLock? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val progressScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sleepJob: Job? = null
    private var tickerJob: Job? = null
    private var progressWriter: ProgressWriter? = null

    private var sleepMode: SleepTimerMode = SleepTimerMode.Off
    private var sleepScope: SleepTimerScope = SleepTimerScope.BOOKS
    private var sleepTargetChapterId: Long? = null
    private var sleepEndElapsedMs: Long? = null
    private var originalVolume: Float? = null
    private var fadeJob: Job? = null
    private var shakeGraceJob: Job? = null
    private var sleepShakeController: SleepFadeAndShakeController? = null
    private var pausedBySleepTimerAtMs: Long? = null
    private var pausedBySleepScope: SleepTimerScope? = null
    private var currentAutoPlayNext: Boolean = true
    private var autoPlayNextOverrideBookId: Long? = null
    private var autoPlayNextOverride: Boolean? = null

    private var lastBookId: Long? = null
    private var lastChapterId: Long? = null
    private var lastPositionMs: Long = 0L
    private var lastPersistedBookId: Long? = null
    private var lastPersistedChapterId: Long? = null
    private var lastPersistedPositionMs: Long = -1L
    private var currentAudioContentType: Int = C.AUDIO_CONTENT_TYPE_MUSIC
    private var musicFlushedForBookSwitch: Boolean = false
    @Volatile private var currentBookLoudnessGain: Float = 1f
    @Volatile private var currentBookEnhanceMode: BookAudioEnhanceMode = BookAudioEnhanceMode.OFF
    @Volatile private var isMusicPlayingItem: Boolean = false

    // Live audiobook enhancement & control preferences
    private var skipSilenceEnabled: Boolean = false
    private var smartRewindEnabled: Boolean = true
    private var seekBackwardSeconds: Int = SeekOffsets.DEFAULT_BACKWARD_SECONDS
    private var seekForwardSeconds: Int = SeekOffsets.DEFAULT_FORWARD_SECONDS
    private var headsetSkipSeekMode: Boolean = false
    private var bookNavigationAutoPause: Boolean = false
    private var sleepFadeOutEnabled: Boolean = true
    private var sleepShakeToExtend: Boolean = true

    // Smart Rewind pause bookmark (books only)
    private var lastBookPausedElapsedMs: Long? = null
    private var lastBookPausedWallMs: Long? = null
    private var lastBookPausedBookId: Long? = null
    private var lastBookPausedChapterId: Long? = null
    private var lastBookPausedPositionMs: Long = 0L
    private var isApplyingSmartRewind: Boolean = false
    private val smartRewindPrefs by lazy {
        getSharedPreferences(PREFS_SMART_REWIND, MODE_PRIVATE)
    }

    // Active Ximalaya metering & cloud-history session state
    private var activeXmlyAlbumId: String? = null
    private var activeXmlyTrackId: String? = null
    private var activeXmlyStartedAtMs: Long = 0L
    private var activeXmlyLastUploadedPosMs: Long = -1L
    private var activeXmlyLastPositionMs: Long = 0L
    private var activeXmlyFlushedOnTransitionTrackId: String? = null
    private val xmlyWatchOps = kotlinx.coroutines.channels.Channel<suspend () -> Unit>(
        kotlinx.coroutines.channels.Channel.UNLIMITED,
    )
    private var xmlyWatchJob: Job? = null

    // Real-listening-time tracking: wall-clock deltas between ticker ticks while playing.
    private val listeningTracker = ListeningTracker()
    private val statsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val statsWrites = kotlinx.coroutines.channels.Channel<suspend () -> Unit>(kotlinx.coroutines.channels.Channel.UNLIMITED)

    override fun onCreate() {
        super.onCreate()
        restoreSmartRewindBookmark()
        statsScope.launch {
            for (write in statsWrites) {
                try { write() } catch (error: Exception) { Log.w(TAG, "Listening write failed", error) }
            }
            statsScope.cancel()
        }
        xmlyWatchJob = serviceScope.launch(Dispatchers.IO) {
            for (op in xmlyWatchOps) {
                try {
                    op()
                } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                } catch (error: Exception) {
                    Log.w(TAG, "Ximalaya watch operation failed", error)
                }
            }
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

        val renderers = com.tingxia.app.music.audio.MusicRenderersFactory(
            context = this,
            bookGain = { currentBookLoudnessGain },
            bookEnhanceMode = {
                if (isMusicPlayingItem) BookAudioEnhanceMode.OFF else currentBookEnhanceMode
            },
            normalizationEnabled = { musicAudioSettings.normalizationActive },
        )
        val player = ExoPlayer.Builder(this, renderers)
            .setLoadControl(loadControl)
            .setSeekBackIncrementMs(SeekOffsets.DEFAULT_BACKWARD_SECONDS * 1_000L)
            .setSeekForwardIncrementMs(SeekOffsets.DEFAULT_FORWARD_SECONDS * 1_000L)
            .setMediaSourceFactory(
                MusicMediaSourceFactory(
                    books = DefaultMediaSourceFactory(this)
                        .setDataSourceFactory(
                            androidx.media3.datasource.DefaultDataSource.Factory(
                                this,
                                cacheManager.cacheDataSourceFactory(),
                            ),
                        ),
                    store = musicStore,
                    resolve = musicSources::resolve,
                    resolveQuality = musicSources::resolve,
                    defaultQuality = { musicSources.effectivePreferredQuality() },
                    audioStore = musicSources.audio,
                    onRefresh = musicSources::invalidate,
                    resolveAutoFallback = { item, quality ->
                        musicSources.resolveExact(item, quality, retryOnFailure = false)
                    },
                ),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(currentAudioContentType)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        sleepShakeController = SleepFadeAndShakeController(this) {
            serviceScope.launch {
                onSleepShakeDetected(player)
            }
        }
        observePlaybackPreferences(player)
        musicAudioController = com.tingxia.app.music.audio.MusicAudioController(this, player, musicAudioSettings, serviceScope)
        desktopLyrics = com.tingxia.app.music.audio.DesktopLyricsController(this, musicAudioSettings, musicStore, musicMetadata, serviceScope)
        serviceScope.launch {
            fqPlayInfoResolver.loudnessUpdates.collect { updatedKey ->
                val active = player.currentMediaItem ?: return@collect
                if (isMusicMediaId(active.mediaId)) return@collect
                val target = com.tingxia.app.data.remote.FqEndpoints.parseStreamUri(
                    active.localConfiguration?.uri?.toString(),
                ) ?: return@collect
                if ("${target.audioBookId}/${target.toneId}/${target.itemId}" == updatedKey) {
                    currentBookLoudnessGain = fqPlayInfoResolver.recommendedGain(
                        target.audioBookId, target.itemId, target.toneId,
                    )
                }
            }
        }
        var measuredPlayback: String? = null
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val item = MusicMediaItems.item(player.currentMediaItem) ?: return
                if (isPlaying && item.platform == com.tingxia.app.music.model.MusicPlatform.MUSICFREE && measuredPlayback != player.currentMediaItem?.mediaId) {
                    measuredPlayback = player.currentMediaItem?.mediaId
                    serviceScope.launch { runCatching { musicSources.plugins.health?.record(item.partId, "play", true) } }
                }
            }
        })

        music = MusicPlaybackCoordinator(
            player = player,
            scope = serviceScope,
            resume = musicResume,
            store = musicStore,
            dao = musicDao,
            saveQuality = { quality ->
                if (isActiveNetworkMetered()) {
                    mediaPreferences.setCellularPluginQuality(quality)
                } else {
                    mediaPreferences.setPluginQuality(quality)
                }
            },
            prefetch = { item -> musicSources.audio.prefetch(item, musicSources.resolve(item)) },
            defaultQuality = { musicSources.effectivePreferredQuality() },
            onQualityPlaybackFailed = musicSources::markPlaybackQualityFailed,
            onTransitionChanged = ::updateTransitionKeepAlive,
            onFinalPlaybackFailed = { item, _ ->
                if (item.platform == com.tingxia.app.music.model.MusicPlatform.MUSICFREE) {
                    serviceScope.launch {
                        musicSources.invalidate(item)
                        runCatching { musicSources.plugins.health?.record(item.partId, "play", false, "播放响应异常") }
                    }
                }
            },
            isMeteredNetwork = ::isActiveNetworkMetered,
        ) {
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
                        add(SessionCommand(CustomCommands.FLUSH_MUSIC_FOR_BOOK, Bundle.EMPTY))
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

            override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent,
            ): Boolean {
                if (intent.action == Intent.ACTION_MEDIA_BUTTON) {
                    val keyEvent = IntentCompat.getParcelableExtra(
                        intent,
                        Intent.EXTRA_KEY_EVENT,
                        KeyEvent::class.java,
                    )
                    val p = session.player
                    val item = p.currentMediaItem
                    if (keyEvent != null &&
                        headsetSkipSeekMode &&
                        item != null &&
                        !isMusicMediaId(item.mediaId)
                    ) {
                        when (keyEvent.keyCode) {
                            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                                if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                                    seekFwd(p, seekForwardSeconds * 1_000L)
                                }
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                                if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                                    seekBack(p, seekBackwardSeconds * 1_000L)
                                }
                                return true
                            }
                        }
                    }
                }
                return super.onMediaButtonEvent(session, controllerInfo, intent)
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
                    setOf(CustomCommands.MUSIC_QUEUE)) {
                    return Futures.immediateFuture(SessionResult(SessionError.ERROR_INVALID_STATE))
                }
                when (customCommand.customAction) {
                    CustomCommands.STOP_MUSIC -> music.stop()
                    CustomCommands.REFRESH_MUSIC -> music.refresh()
                    CustomCommands.TOGGLE_MUSIC -> music.toggle()
                    CustomCommands.FLUSH_MUSIC_FOR_BOOK -> {
                        val future = SettableFuture.create<SessionResult>()
                        music.cancelPending()
                        val wasMusic = isMusicMediaId(p.currentMediaItem?.mediaId)
                        if (!wasMusic) {
                            musicFlushedForBookSwitch = false
                            future.set(SessionResult(SessionResult.RESULT_SUCCESS))
                            return future
                        }
                        val wasPlaying = p.isPlaying
                        p.pause()
                        music.persist()
                        serviceScope.launch {
                            try {
                                musicResume.flush()
                                musicFlushedForBookSwitch = true
                                future.set(SessionResult(SessionResult.RESULT_SUCCESS))
                            } catch (error: Exception) {
                                if (wasPlaying) p.play()
                                future.set(SessionResult(SessionError(SessionError.ERROR_IO, "未能保存音乐队列，请稍后重试")))
                            }
                        }
                        return future
                    }
                    CustomCommands.MUSIC_QUEUE -> {
                        musicFlushedForBookSwitch = false
                        when (args.getString("action")) {
                        "play" -> music.playTracks(
                            args.getStringArrayList("ids").orEmpty(),
                            args.getInt("index"),
                            args.getLong("position"),
                            args.getBoolean("shuffle", false),
                        )
                        "playItems" -> {
                            val items = musicStore.takeItems(args.getString("token").orEmpty())
                            if (!items.isNullOrEmpty()) {
                                music.playItems(
                                    items = items,
                                    start = args.getInt("index"),
                                    position = args.getLong("position"),
                                    shuffle = args.getBoolean("shuffle", false),
                                    downloadQuality = args.getString("downloadQuality"),
                                )
                            } else {
                                musicStore.update { it.copy(error = "播放列表已失效，请重新点击播放") }
                            }
                        }
                        "resume" -> music.continueQueue()
                        "enqueue", "enqueueItem" -> {
                            val future = SettableFuture.create<SessionResult>()
                            val next = args.getBoolean("next")
                            serviceScope.launch {
                                val accepted = try {
                                    if (args.getString("action") == "enqueue") {
                                        music.enqueue(args.getString("id").orEmpty(), next).await()
                                    } else {
                                        val item = musicStore.takeItems(args.getString("token").orEmpty())?.firstOrNull()
                                        if (item == null) {
                                            musicStore.update { it.copy(error = "加入队列已失效，请重试") }
                                            false
                                        } else music.enqueueItem(item, next).await()
                                    }
                                } catch (_: Exception) { false }
                                future.set(SessionResult(if (accepted) SessionResult.RESULT_SUCCESS else SessionError.ERROR_UNKNOWN))
                            }
                            return future
                        }
                        "select" -> music.select(args.getString("id").orEmpty())
                        "remove" -> music.remove(args.getString("id").orEmpty())
                        "delete" -> {
                            val future = SettableFuture.create<SessionResult>()
                            serviceScope.launch {
                                try {
                                    val id = args.getString("id").orEmpty()
                                    musicMetadata.evictTransient(id)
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
                        "quality" -> music.switchQuality(args.getString("quality").orEmpty())
                        "modes" -> music.setModes(args.getInt("repeat"), args.getBoolean("shuffle"))
                        "seek" -> if (isMusicMediaId(p.currentMediaItem?.mediaId)) p.seekTo(args.getLong("position").coerceAtLeast(0))
                    }
                    }
                    CustomCommands.SEEK_MUSIC_FORWARD -> if (isMusicMediaId(p.currentMediaItem?.mediaId)) seekFwd(p, 30_000)
                    CustomCommands.SEEK_BACK_15 -> {
                        val delta = args.getLong("deltaMs", -1L).takeIf { it > 0L } ?: SeekOffsets.SHORT_MS
                        seekBack(p, delta)
                    }
                    CustomCommands.SEEK_FWD_15 -> {
                        val delta = args.getLong("deltaMs", -1L).takeIf { it > 0L } ?: SeekOffsets.SHORT_MS
                        seekFwd(p, delta)
                    }
                    CustomCommands.SEEK_BACK_30 -> {
                        val delta = args.getLong("deltaMs", -1L).takeIf { it > 0L } ?: SeekOffsets.LONG_MS
                        seekBack(p, delta)
                    }
                    CustomCommands.SEEK_FWD_30 -> {
                        val delta = args.getLong("deltaMs", -1L).takeIf { it > 0L } ?: SeekOffsets.LONG_MS
                        seekFwd(p, delta)
                    }
                    CustomCommands.SET_BOOK_SPEED -> {
                        val speed = args.getFloat("speed", 1f)
                        if (!isMusicMediaId(p.currentMediaItem?.mediaId) && speed.isFinite() && speed > 0f) {
                            p.setPlaybackSpeed(PlaybackSpeeds.normalize(speed))
                        }
                    }
                    CustomCommands.SET_AUTO_PLAY_NEXT -> {
                        val requestedBookId = args.getLong("bookId", -1L)
                        val enabled = args.getBoolean("enabled", true)
                        val currentBookId = parseIds(p.currentMediaItem)?.first ?: lastBookId
                        if (requestedBookId > 0L && requestedBookId == currentBookId) {
                            autoPlayNextOverrideBookId = requestedBookId
                            autoPlayNextOverride = enabled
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
                autoPlayNextOverrideBookId = null
                autoPlayNextOverride = null
                val wasMusic = isMusicMediaId(session.player.currentMediaItem?.mediaId)
                val initialBookSpeed = mediaItems.getOrNull(startIndex)
                    ?.takeUnless { isMusicMediaId(it.mediaId) }
                    ?.mediaMetadata?.extras
                    ?.getFloat(PlayerController.KEY_INITIAL_SPEED, -1f)
                    ?.takeIf { it.isFinite() && it > 0f }
                    ?.let(PlaybackSpeeds::normalize)
                if (!wasMusic || musicFlushedForBookSwitch) {
                    musicFlushedForBookSwitch = false
                    if (initialBookSpeed != null) {
                        session.player.setPlaybackSpeed(initialBookSpeed)
                    }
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
                        if (initialBookSpeed != null) {
                            session.player.setPlaybackSpeed(initialBookSpeed)
                        }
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
                            val chapters = bookRepository.getChapters(book.id).sortedBy { it.index }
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
                        autoPlayNextOverrideBookId = null
                        autoPlayNextOverride = null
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
        serviceScope.launch {
            ximalayaSession.quotaPauseEvents.collect {
                if (activeXmlyTrackId != null && player.isPlaying) {
                    player.pause()
                }
            }
        }
    }

    private fun seekFwd(player: Player, delta: Long) {
        clearSmartRewindBookmark()
        val dur = player.duration
        val target = (player.currentPosition + delta.coerceAtLeast(0L)).coerceAtLeast(0L)
        if (dur > 0) player.seekTo(target.coerceAtMost(dur)) else player.seekTo(target)
    }

    private fun seekBack(player: Player, delta: Long) {
        clearSmartRewindBookmark()
        player.seekTo((player.currentPosition - delta.coerceAtLeast(0L)).coerceAtLeast(0L))
    }

    private fun isActiveNetworkMetered(): Boolean =
        runCatching { getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true }
            .getOrDefault(false)

    private fun observePlaybackPreferences(player: Player) {
        serviceScope.launch {
            preferences.skipSilenceEnabled.collect { enabled ->
                skipSilenceEnabled = enabled
                val item = player.currentMediaItem
                applySkipSilence(player, item == null || isMusicMediaId(item.mediaId))
            }
        }
        serviceScope.launch {
            preferences.smartRewindEnabled.collect { enabled ->
                smartRewindEnabled = enabled
                if (!enabled) clearSmartRewindBookmark()
            }
        }
        serviceScope.launch {
            preferences.seekBackwardSeconds.collect { seekBackwardSeconds = it }
        }
        serviceScope.launch {
            preferences.seekForwardSeconds.collect { seekForwardSeconds = it }
        }
        serviceScope.launch {
            preferences.headsetSkipSeekMode.collect { headsetSkipSeekMode = it }
        }
        serviceScope.launch {
            preferences.bookNavigationAutoPause.collect { enabled ->
                bookNavigationAutoPause = enabled
                val item = player.currentMediaItem
                if (item != null) {
                    applyAudioContentType(player, isMusicMediaId(item.mediaId))
                }
            }
        }
        serviceScope.launch {
            preferences.bookAudioEnhanceMode.collect { mode ->
                currentBookEnhanceMode = mode
            }
        }
        serviceScope.launch {
            preferences.sleepFadeOutEnabled.collect { enabled ->
                sleepFadeOutEnabled = enabled
                if (!enabled && originalVolume != null) {
                    restorePlayerVolume(player)
                }
            }
        }
        serviceScope.launch {
            preferences.sleepShakeToExtend.collect { enabled ->
                sleepShakeToExtend = enabled
                if (!enabled) {
                    clearPostSleepShakeGrace()
                    sleepShakeController?.stopListening()
                }
            }
        }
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
                if (player.isPlaying) {
                    captureAndEnqueueCurrent(player, fromTicker = true)
                    trackListening(player)
                }
                if (activeXmlyTrackId != null && (player.isPlaying || player.playbackState == Player.STATE_BUFFERING)) {
                    val playing = player.isPlaying
                    val buffering = player.playbackState == Player.STATE_BUFFERING
                    val speed = player.playbackParameters.speed.toDouble()
                    xmlyWatchOps.trySend {
                        ximalayaSession.observePlayback(playing, buffering, speed)
                    }
                }
            }
        }
        player.addListener(object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                if (player.currentMediaItem != null) PlaybackWidgetUpdater.update(this@PlaybackService, player)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    maybeApplySmartRewind(player)
                } else if (lastBookPausedElapsedMs == null &&
                    lastBookPausedWallMs == null &&
                    player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
                ) {
                    val currentItem = player.currentMediaItem
                    if (currentItem != null && !isMusicMediaId(currentItem.mediaId)) {
                        val ids = parseIds(currentItem)
                        if (ids != null) {
                            saveSmartRewindBookmark(
                                bookId = ids.first,
                                chapterId = ids.second,
                                positionMs = player.currentPosition.coerceAtLeast(0L),
                            )
                        }
                    }
                }
                trackListening(player)
                if (activeXmlyTrackId != null) {
                    val activeItem = player.currentMediaItem
                    if (activeItem != null &&
                        XimalayaEndpoints.parseTrackIdFromUri(activeItem.localConfiguration?.uri?.toString()) == activeXmlyTrackId
                    ) {
                        activeXmlyLastPositionMs = activeItem.chapterPosition(player.currentPosition)
                    }
                    val buffering = player.playbackState == Player.STATE_BUFFERING
                    val speed = player.playbackParameters.speed.toDouble()
                    ximalayaSession.recordPlaybackState(isPlaying, buffering, speed)
                    xmlyWatchOps.trySend {
                        ximalayaSession.observePlayback(isPlaying, buffering, speed)
                    }
                    if (!isPlaying) {
                        flushActiveXimalayaCloudHistory(player)
                    }
                }
                if (!isPlaying) {
                    serviceScope.launch { captureAndEnqueueCurrent(player) }
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                if (activeXmlyTrackId != null) {
                    ximalayaSession.recordPlaybackState(
                        playing = player.isPlaying,
                        buffering = player.playbackState == Player.STATE_BUFFERING,
                        speed = playbackParameters.speed.toDouble(),
                    )
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                trackListening(player)
                switchActiveXimalayaTrack(player, mediaItem)
                if (mediaItem == null) {
                    PlaybackWidgetUpdater.clear(this@PlaybackService)
                } else {
                    PlaybackWidgetUpdater.update(this@PlaybackService, player)
                }
                val isMusic = isMusicMediaId(mediaItem?.mediaId)
                isMusicPlayingItem = isMusic
                val newIds = parseIds(mediaItem)
                if (isMusic ||
                    newIds == null ||
                    newIds.first != lastBookPausedBookId ||
                    newIds.second != lastBookPausedChapterId
                ) {
                    clearSmartRewindBookmark()
                }
                if (isMusic) {
                    musicFlushedForBookSwitch = false
                    lastBookId = null; lastChapterId = null; lastPositionMs = 0
                    lastPersistedBookId = null; lastPersistedChapterId = null; lastPersistedPositionMs = -1L
                    autoPlayNextOverrideBookId = null; autoPlayNextOverride = null
                    player.setPlaybackSpeed(1f)
                } else if (mediaItem == null) {
                    lastPersistedBookId = null; lastPersistedChapterId = null; lastPersistedPositionMs = -1L
                    autoPlayNextOverrideBookId = null; autoPlayNextOverride = null
                }
                currentBookLoudnessGain = resolveBookLoudnessGain(mediaItem, isMusic)
                applySkipSilence(player, isMusic || mediaItem == null)
                if (mediaItem != null) {
                    applyAudioContentType(player, isMusic)
                }
                val intent = Intent(this@PlaybackService, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("open_music", isMusic)
                    putExtra("open_book_player", !isMusic)
                }
                mediaSession?.setSessionActivity(PendingIntent.getActivity(this@PlaybackService, if (isMusic) 1 else 0,
                    intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                val newBookId = newIds?.first
                if (newBookId == null || newBookId != autoPlayNextOverrideBookId) {
                    autoPlayNextOverrideBookId = null
                    autoPlayNextOverride = null
                }
                currentAutoPlayNext = if (newBookId != null && newBookId == autoPlayNextOverrideBookId) {
                    autoPlayNextOverride ?: autoPlayNext(mediaItem)
                } else {
                    autoPlayNext(mediaItem)
                }
                val activeScope = currentMediaScope(mediaItem)
                if (sleepMode is SleepTimerMode.EndOfChapter) {
                    if (activeScope != null && activeScope != sleepScope) {
                        clearSleep(restoreVolume = true, stopShakeGrace = true)
                    } else {
                        sleepTargetChapterId = if (sleepScope == SleepTimerScope.BOOKS) newIds?.second else null
                        publishRuntimeState()
                    }
                } else if (sleepMode is SleepTimerMode.AfterDuration &&
                    activeScope != null &&
                    activeScope != sleepScope
                ) {
                    restorePlayerVolume(player)
                    sleepShakeController?.stopListening()
                } else if (pausedBySleepScope != null && activeScope != null && activeScope != pausedBySleepScope) {
                    clearPostSleepShakeGrace()
                    restorePlayerVolume(player)
                }
                updatePauseAtEnd(player)
                serviceScope.launch { handleEnter(player, mediaItem) }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (!isApplyingSmartRewind && reason == Player.DISCONTINUITY_REASON_SEEK) {
                    clearSmartRewindBookmark()
                }
                val oldItem = oldPosition.mediaItem
                if (oldItem != null && oldItem.mediaId != newPosition.mediaItem?.mediaId) {
                    clearSmartRewindBookmark()
                    val oldChapterPos = oldItem.chapterPosition(oldPosition.positionMs)
                    lastPositionMs = oldChapterPos
                    if (activeXmlyTrackId != null &&
                        XimalayaEndpoints.parseTrackIdFromUri(oldItem.localConfiguration?.uri?.toString()) == activeXmlyTrackId
                    ) {
                        activeXmlyLastPositionMs = oldChapterPos
                        flushActiveXimalayaCloudHistory(player = null, overridePositionMs = oldChapterPos)
                        activeXmlyFlushedOnTransitionTrackId = activeXmlyTrackId
                    }
                    // Do not call captureAndEnqueueCurrent(player) here: onPositionDiscontinuity
                    // runs before onMediaItemTransition, and reading the new item's 0ms position
                    // would clobber lastPositionMs before switchActiveXimalayaTrack runs.
                    // onMediaItemTransition -> handleEnter() persists the new chapter's initial position.
                    PlaybackWidgetUpdater.update(this@PlaybackService, player)
                    return
                }
                PlaybackWidgetUpdater.update(this@PlaybackService, player)
                serviceScope.launch { captureAndEnqueueCurrent(player) }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                PlaybackWidgetUpdater.update(this@PlaybackService, player)
                val currentItem = player.currentMediaItem
                val isMusic = isMusicMediaId(currentItem?.mediaId)
                if (!playWhenReady) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                        clearSmartRewindBookmark()
                        if (sleepMode is SleepTimerMode.EndOfChapter &&
                            currentMediaScope(currentItem) == sleepScope
                        ) {
                            clearSleep(restoreVolume = true, stopShakeGrace = true)
                        }
                    } else if (!isMusic && currentItem != null && player.playbackState != Player.STATE_ENDED) {
                        val ids = parseIds(currentItem)
                        if (ids != null) {
                            saveSmartRewindBookmark(
                                bookId = ids.first,
                                chapterId = ids.second,
                                positionMs = player.currentPosition.coerceAtLeast(0L),
                            )
                        }
                    } else {
                        clearSmartRewindBookmark()
                    }
                } else {
                    if (pausedBySleepTimerAtMs != null) {
                        clearPostSleepShakeGrace()
                    }
                    if (sleepMode !is SleepTimerMode.AfterDuration && originalVolume != null) {
                        restorePlayerVolume(player)
                    }
                    // Wait until STATE_READY (or onIsPlayingChanged(true)) so buffering does not
                    // consume and discard the pause bookmark before the player has a valid position.
                    if (player.playbackState == Player.STATE_READY) {
                        maybeApplySmartRewind(player)
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (activeXmlyTrackId != null) {
                    ximalayaSession.recordPlaybackState(
                        playing = player.isPlaying,
                        buffering = playbackState == Player.STATE_BUFFERING,
                        speed = player.playbackParameters.speed.toDouble(),
                    )
                }
                if (player.currentMediaItem != null) {
                    PlaybackWidgetUpdater.update(this@PlaybackService, player)
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (sleepMode is SleepTimerMode.EndOfChapter &&
                        currentMediaScope(player.currentMediaItem) == sleepScope
                    ) {
                        clearSleep(restoreVolume = true, stopShakeGrace = true)
                    }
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
                            if (book.isRemote &&
                                book.skipOutroMs > 0L &&
                                chapter.durationMs > 0L &&
                                player.currentMediaItem == item &&
                                (!book.isFqNovel || (book.remoteToneId ?: "0") == tone)
                            ) {
                                val replacement = chapter.toMediaItem(
                                    book,
                                    player.mediaItemCount,
                                    item.mediaMetadata.extras?.getLong(PlayerController.KEY_CHAPTER_START_OFFSET_MS) ?: 0L,
                                )
                                if (replacement.clippingConfiguration.endPositionMs != C.TIME_END_OF_SOURCE &&
                                    replacement.clippingConfiguration != item.clippingConfiguration
                                ) {
                                    player.replaceMediaItem(player.currentMediaItemIndex, replacement)
                                }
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
                lastPersistedBookId = newIds.first
                lastPersistedChapterId = newIds.second
                lastPersistedPositionMs = newPos
                if (activeXmlyTrackId != null &&
                    XimalayaEndpoints.parseTrackIdFromUri(newItem?.localConfiguration?.uri?.toString()) == activeXmlyTrackId
                ) {
                    activeXmlyLastPositionMs = newPos
                }
            }
            if (newIds != null) Triple(newIds.first, newIds.second, newPos) else null
        }
        enter?.let { progressWriter?.enqueue(it.first, it.second, it.third) }
    }

    private fun applyAudioContentType(player: Player, isMusic: Boolean) {
        val desired = if (isMusic || !bookNavigationAutoPause) {
            C.AUDIO_CONTENT_TYPE_MUSIC
        } else {
            C.AUDIO_CONTENT_TYPE_SPEECH
        }
        val actual = (player as? ExoPlayer)?.audioAttributes?.contentType
        if (desired == currentAudioContentType && (actual == null || actual == desired)) return
        currentAudioContentType = desired
        if (actual == desired) return
        (player as? ExoPlayer)?.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(desired)
                .build(),
            /* handleAudioFocus = */ true,
        )
    }

    private fun applySkipSilence(player: Player, isMusicOrEmpty: Boolean) {
        (player as? ExoPlayer)?.skipSilenceEnabled = !isMusicOrEmpty && skipSilenceEnabled
    }

    private fun saveSmartRewindBookmark(bookId: Long, chapterId: Long, positionMs: Long) {
        if (!smartRewindEnabled) return
        val elapsed = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        lastBookPausedElapsedMs = elapsed
        lastBookPausedWallMs = wall
        lastBookPausedBookId = bookId
        lastBookPausedChapterId = chapterId
        lastBookPausedPositionMs = positionMs
        runCatching {
            smartRewindPrefs.edit()
                .putLong(KEY_SR_PAUSED_WALL_MS, wall)
                .putLong(KEY_SR_BOOK_ID, bookId)
                .putLong(KEY_SR_CHAPTER_ID, chapterId)
                .putLong(KEY_SR_POSITION_MS, positionMs)
                .apply()
        }
    }

    private fun restoreSmartRewindBookmark() {
        runCatching {
            val wall = smartRewindPrefs.getLong(KEY_SR_PAUSED_WALL_MS, -1L)
            val bookId = smartRewindPrefs.getLong(KEY_SR_BOOK_ID, -1L)
            val chapterId = smartRewindPrefs.getLong(KEY_SR_CHAPTER_ID, -1L)
            val pos = smartRewindPrefs.getLong(KEY_SR_POSITION_MS, -1L)
            if (wall > 0L && bookId > 0L && chapterId > 0L && pos >= 0L) {
                lastBookPausedElapsedMs = null
                lastBookPausedWallMs = wall
                lastBookPausedBookId = bookId
                lastBookPausedChapterId = chapterId
                lastBookPausedPositionMs = pos
            }
        }
    }

    private fun clearSmartRewindBookmark() {
        val hadBookmark = lastBookPausedElapsedMs != null ||
            lastBookPausedWallMs != null ||
            lastBookPausedBookId != null
        lastBookPausedElapsedMs = null
        lastBookPausedWallMs = null
        lastBookPausedBookId = null
        lastBookPausedChapterId = null
        lastBookPausedPositionMs = 0L
        if (hadBookmark) {
            runCatching { smartRewindPrefs.edit().clear().apply() }
        }
    }

    private fun maybeApplySmartRewind(player: Player) {
        if (lastBookPausedElapsedMs == null && lastBookPausedWallMs == null) return
        // Do not consume the bookmark while still buffering or idle; wait until ready/playing.
        if (player.playbackState != Player.STATE_READY) return
        val pausedElapsed = lastBookPausedElapsedMs
        val pausedWall = lastBookPausedWallMs
        val pausedBookId = lastBookPausedBookId
        val pausedChapterId = lastBookPausedChapterId
        val pausedPositionMs = lastBookPausedPositionMs
        clearSmartRewindBookmark()
        if (!smartRewindEnabled) return
        val item = player.currentMediaItem ?: return
        if (isMusicMediaId(item.mediaId)) return
        val ids = parseIds(item) ?: return
        if (ids.first != pausedBookId || ids.second != pausedChapterId) return
        val currentPos = player.currentPosition.coerceAtLeast(0L)
        // Avoid mistakenly rewinding when the listener jumped explicitly to another timestamp.
        if (abs(currentPos - pausedPositionMs) > SMART_REWIND_POSITION_TOLERANCE_MS) return
        val pausedMs = when {
            pausedElapsed != null -> (SystemClock.elapsedRealtime() - pausedElapsed).coerceAtLeast(0L)
            pausedWall != null -> {
                val wallDelta = System.currentTimeMillis() - pausedWall
                if (wallDelta !in 0L..MAX_CROSS_PROCESS_SMART_REWIND_AGE_MS) return
                wallDelta
            }
            else -> return
        }
        val targetPos = SmartRewindPolicy.computeRewindTargetPosition(currentPos, pausedMs) ?: return
        isApplyingSmartRewind = true
        try {
            player.seekTo(targetPos)
        } finally {
            isApplyingSmartRewind = false
        }
    }

    private fun isScreenInteractive(): Boolean =
        getSystemService(PowerManager::class.java)?.isInteractive != false

    private fun trackListening(player: Player, stopping: Boolean = false) {
        val segment = listeningTracker.update(
            parseIds(player.currentMediaItem)?.first, player.isPlaying && !stopping,
            SystemClock.elapsedRealtime(), System.currentTimeMillis(),
        ) ?: return
        statsWrites.trySend { statsRepository.recordListening(segment.bookId, segment.elapsedMs, segment.endedAtMs) }
    }

    private fun switchActiveXimalayaTrack(player: Player, newItem: MediaItem?) {
        // Never read player.currentPosition here: onMediaItemTransition fires after the player
        // has already switched to the new item (position 0ms). Use the previous track's position.
        if (activeXmlyTrackId != null && activeXmlyTrackId != activeXmlyFlushedOnTransitionTrackId) {
            flushActiveXimalayaCloudHistory(player = null, overridePositionMs = activeXmlyLastPositionMs)
        }
        activeXmlyFlushedOnTransitionTrackId = null
        val uriStr = newItem?.localConfiguration?.uri?.toString()
        val trackId = XimalayaEndpoints.parseTrackIdFromUri(uriStr)
        val albumId = XimalayaEndpoints.parseAlbumIdFromUri(uriStr)
        if (trackId == null || albumId == null) {
            if (activeXmlyTrackId != null) {
                activeXmlyTrackId = null
                activeXmlyAlbumId = null
                activeXmlyStartedAtMs = 0L
                activeXmlyLastUploadedPosMs = -1L
                activeXmlyLastPositionMs = 0L
                xmlyWatchOps.trySend { ximalayaSession.stopPlaybackWatch() }
            }
            return
        }
        activeXmlyTrackId = trackId
        activeXmlyAlbumId = albumId
        activeXmlyStartedAtMs = System.currentTimeMillis()
        activeXmlyLastUploadedPosMs = -1L
        activeXmlyLastPositionMs = newItem?.chapterPosition(player.currentPosition) ?: 0L
        val cacheKey = XimalayaEndpoints.cacheKey(albumId, trackId)
        val speed = player.playbackParameters.speed.toDouble()
        val playing = player.isPlaying
        val buffering = player.playbackState == Player.STATE_BUFFERING
        xmlyWatchOps.trySend {
            val cachedOffline = cacheManager.isFullyCached(cacheKey)
            ximalayaSession.startPlaybackWatch(trackId, cachedOffline, speed)
            ximalayaSession.recordPlaybackState(playing, buffering, speed)
        }
    }

    private fun flushActiveXimalayaCloudHistory(player: Player?, overridePositionMs: Long? = null) {
        val albumId = activeXmlyAlbumId ?: return
        val trackId = activeXmlyTrackId ?: return
        val startedAt = activeXmlyStartedAtMs.takeIf { it > 0L } ?: return
        val now = System.currentTimeMillis()
        if (now <= startedAt) return
        val posMs = overridePositionMs
            ?: player?.currentMediaItem?.takeIf {
                XimalayaEndpoints.parseTrackIdFromUri(it.localConfiguration?.uri?.toString()) == trackId
            }?.chapterPosition(player.currentPosition)
            ?: activeXmlyLastPositionMs
        if (posMs == activeXmlyLastUploadedPosMs) return
        activeXmlyLastUploadedPosMs = posMs
        activeXmlyStartedAtMs = now
        ximalayaSession.uploadCloudProgressAsync(
            albumId = albumId,
            trackId = trackId,
            positionMs = posMs.coerceAtLeast(0L),
            startedAtMs = startedAt,
            endedAtMs = now,
        )
    }

    private suspend fun flushStats(timeoutMs: Long = 1_500L) {
        val ack = kotlinx.coroutines.CompletableDeferred<Unit>()
        if (statsWrites.trySend { ack.complete(Unit) }.isSuccess) {
            withTimeoutOrNull(timeoutMs) { ack.await() }
        }
    }

    private suspend fun captureAndEnqueueCurrent(player: Player, fromTicker: Boolean = false) {
        val snap = withContext(Dispatchers.Main.immediate) {
            if (fromTicker && !player.isPlaying) return@withContext null
            if (!fromTicker || isScreenInteractive()) {
                PlaybackWidgetUpdater.update(this@PlaybackService, player)
            }
            val ids = parseIds(player.currentMediaItem)
            val pos = player.currentMediaItem?.chapterPosition(player.currentPosition) ?: 0L
            if (ids != null) {
                lastBookId = ids.first
                lastChapterId = ids.second
                lastPositionMs = pos
                if (activeXmlyTrackId != null &&
                    XimalayaEndpoints.parseTrackIdFromUri(player.currentMediaItem?.localConfiguration?.uri?.toString()) == activeXmlyTrackId
                ) {
                    activeXmlyLastPositionMs = pos
                }
                if (fromTicker &&
                    ids.first == lastPersistedBookId &&
                    ids.second == lastPersistedChapterId &&
                    pos == lastPersistedPositionMs
                ) {
                    return@withContext null
                }
                lastPersistedBookId = ids.first
                lastPersistedChapterId = ids.second
                lastPersistedPositionMs = pos
            }
            ids?.let { Triple(it.first, it.second, pos) }
        } ?: return
        progressWriter?.enqueue(snap.first, snap.second, snap.third)
    }


    private fun currentMediaScope(item: MediaItem?): SleepTimerScope? = when {
        item == null -> null
        isMusicMediaId(item.mediaId) -> SleepTimerScope.MUSIC
        else -> SleepTimerScope.BOOKS
    }

    private fun applySleepMode(player: Player, args: Bundle) {
        val fallbackScope = currentMediaScope(player.currentMediaItem) ?: SleepTimerScope.BOOKS
        val requestedScope = SleepTimerScope.fromKey(
            args.getString("scope")
                ?: args.getString(PlaybackStateKeys.SLEEP_SCOPE)
                ?: fallbackScope.key,
        )
        when (args.getString("mode")) {
            "off" -> clearSleep(restoreVolume = true, stopShakeGrace = true)
            "end_of_chapter" -> {
                fadeJob?.cancel()
                sleepJob?.cancel()
                clearPostSleepShakeGrace()
                sleepShakeController?.stopListening()
                restorePlayerVolume(player)
                sleepMode = SleepTimerMode.EndOfChapter
                sleepScope = requestedScope
                sleepEndElapsedMs = null
                val ch = if (requestedScope == SleepTimerScope.BOOKS) {
                    args.getLong("chapterId", -1L).takeIf { it > 0 } ?: lastChapterId
                } else {
                    null
                }
                sleepTargetChapterId = ch
                updatePauseAtEnd(player)
                publishRuntimeState()
            }
            "duration" -> {
                val durationMs = args.getLong("durationMs", 0L)
                scheduleSleepMs(player, durationMs, requestedScope)
            }
            else -> clearSleep(restoreVolume = true, stopShakeGrace = true)
        }
    }

    private fun scheduleSleepMs(player: Player, durationMs: Long, scope: SleepTimerScope) {
        sleepJob?.cancel()
        fadeJob?.cancel()
        clearPostSleepShakeGrace()
        sleepShakeController?.stopListening()
        restorePlayerVolume(player)
        if (durationMs <= 0L) {
            clearSleep(restoreVolume = true, stopShakeGrace = true)
            return
        }
        val endAt = SystemClock.elapsedRealtime() + durationMs
        sleepMode = SleepTimerMode.AfterDuration(durationMs)
        sleepScope = scope
        sleepTargetChapterId = null
        sleepEndElapsedMs = endAt
        updatePauseAtEnd(player)
        publishRuntimeState()
        val fadeWindowMs = minOf(SleepFadeAndShakeController.DEFAULT_FADE_WINDOW_MS, durationMs)
        sleepJob = serviceScope.launch {
            while (isActive && sleepMode is SleepTimerMode.AfterDuration) {
                val remaining = endAt - SystemClock.elapsedRealtime()
                if (remaining <= 0L) break
                val scopeMatches = currentMediaScope(player.currentMediaItem) == sleepScope
                if (sleepShakeToExtend &&
                    scopeMatches &&
                    remaining <= SleepFadeAndShakeController.SHAKE_PRE_END_WINDOW_MS
                ) {
                    sleepShakeController?.startListening()
                } else {
                    sleepShakeController?.stopListening()
                }
                if (sleepFadeOutEnabled && scopeMatches && remaining <= fadeWindowMs) {
                    if (originalVolume == null) {
                        originalVolume = player.volume.coerceIn(0f, 1f)
                    }
                    val baseVolume = originalVolume ?: 1f
                    player.volume = baseVolume * SleepFadeAndShakeController.fadeVolume(remaining, fadeWindowMs)
                    delay(minOf(remaining, SleepFadeAndShakeController.FADE_TICK_MS))
                } else {
                    if (originalVolume != null) restorePlayerVolume(player)
                    val untilShake = remaining - SleepFadeAndShakeController.SHAKE_PRE_END_WINDOW_MS
                    val untilFade = remaining - fadeWindowMs
                    val nextEvent = listOf(untilShake, untilFade, remaining)
                        .filter { it > 0L }
                        .minOrNull() ?: remaining
                    delay(minOf(nextEvent, 1_000L))
                }
            }
            if (isActive && sleepMode is SleepTimerMode.AfterDuration) {
                val scopeMatches = currentMediaScope(player.currentMediaItem) == sleepScope
                val expiredScope = sleepScope
                val wasPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED
                val fadedOut = scopeMatches && wasPlaying && sleepFadeOutEnabled
                if (scopeMatches && wasPlaying) {
                    if (sleepFadeOutEnabled) {
                        if (originalVolume == null) {
                            originalVolume = player.volume.coerceIn(0f, 1f)
                        }
                        player.volume = 0f
                    }
                    player.pause()
                }
                // Do NOT restore player volume immediately after pause(): AudioTrack still drains
                // buffered PCM for ~150ms, so snapping volume back to originalVolume causes a loud pop.
                // Volume is restored cleanly on next resume, shake-extend, or new sleep schedule.
                clearSleep(restoreVolume = !fadedOut, stopShakeGrace = false)
                if (scopeMatches && wasPlaying && sleepShakeToExtend) {
                    startPostSleepShakeGrace(expiredScope)
                } else {
                    sleepShakeController?.stopListening()
                }
            }
        }
    }

    private fun startPostSleepShakeGrace(scope: SleepTimerScope) {
        shakeGraceJob?.cancel()
        pausedBySleepTimerAtMs = SystemClock.elapsedRealtime()
        pausedBySleepScope = scope
        runCatching {
            val lock = shakeGraceWakeLock ?: getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tingxia:sleep_shake_grace")
                ?.apply { setReferenceCounted(false) }
                ?.also { shakeGraceWakeLock = it }
            lock?.acquire(SleepFadeAndShakeController.SHAKE_POST_PAUSE_GRACE_MS + 2_000L)
        }
        sleepShakeController?.startListening()
        shakeGraceJob = serviceScope.launch {
            delay(SleepFadeAndShakeController.SHAKE_POST_PAUSE_GRACE_MS)
            clearPostSleepShakeGrace()
        }
    }

    private fun clearPostSleepShakeGrace() {
        shakeGraceJob?.cancel()
        shakeGraceJob = null
        pausedBySleepTimerAtMs = null
        pausedBySleepScope = null
        runCatching { shakeGraceWakeLock?.let { if (it.isHeld) it.release() } }
        if (sleepMode !is SleepTimerMode.AfterDuration) {
            sleepShakeController?.stopListening()
        }
    }

    private fun onSleepShakeDetected(player: Player) {
        if (!sleepShakeToExtend) return
        val now = SystemClock.elapsedRealtime()
        val activeScope = currentMediaScope(player.currentMediaItem)
        if (sleepMode is SleepTimerMode.AfterDuration) {
            if (activeScope != null && activeScope != sleepScope) return
            val remaining = ((sleepEndElapsedMs ?: now) - now).coerceAtLeast(0L)
            sleepShakeController?.triggerShakeFeedback()
            scheduleSleepMs(
                player = player,
                durationMs = remaining + SleepFadeAndShakeController.SHAKE_EXTEND_MS,
                scope = sleepScope,
            )
            return
        }
        val pausedAt = pausedBySleepTimerAtMs ?: return
        val pausedScope = pausedBySleepScope ?: return
        if (now - pausedAt <= SleepFadeAndShakeController.SHAKE_POST_PAUSE_GRACE_MS &&
            (activeScope == null || activeScope == pausedScope)
        ) {
            sleepShakeController?.triggerShakeFeedback()
            clearPostSleepShakeGrace()
            clearSmartRewindBookmark()
            restorePlayerVolume(player)
            scheduleSleepMs(
                player = player,
                durationMs = SleepFadeAndShakeController.SHAKE_EXTEND_MS,
                scope = pausedScope,
            )
            player.play()
        }
    }

    private fun restorePlayerVolume(player: Player) {
        fadeJob?.cancel()
        fadeJob = null
        val target = originalVolume ?: return
        if (player.volume != target) {
            player.volume = target
        }
        originalVolume = null
    }

    private fun clearSleep(restoreVolume: Boolean, stopShakeGrace: Boolean = true) {
        sleepJob?.cancel()
        fadeJob?.cancel()
        sleepJob = null
        fadeJob = null
        sleepMode = SleepTimerMode.Off
        sleepTargetChapterId = null
        sleepEndElapsedMs = null
        if (stopShakeGrace) {
            clearPostSleepShakeGrace()
            sleepShakeController?.stopListening()
        }
        if (restoreVolume) {
            mediaSession?.player?.let { restorePlayerVolume(it) }
        }
        mediaSession?.player?.let { updatePauseAtEnd(it) }
        publishRuntimeState()
    }

    private fun updatePauseAtEnd(player: Player) {
        val item = player.currentMediaItem
        val isMusic = isMusicMediaId(item?.mediaId)
        val activeScope = currentMediaScope(item)
        val endOfCurrentMatchesScope = sleepMode is SleepTimerMode.EndOfChapter &&
            activeScope != null &&
            activeScope == sleepScope
        val bookSingleChapterStop = item != null && !isMusic && !currentAutoPlayNext
        (player as? ExoPlayer)?.setPauseAtEndOfMediaItems(
            endOfCurrentMatchesScope || bookSingleChapterStop,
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
                putString(PlaybackStateKeys.SLEEP_SCOPE, sleepScope.key)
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
                lastPersistedBookId = null
                lastPersistedChapterId = null
                lastPersistedPositionMs = -1L
                autoPlayNextOverrideBookId = null
                autoPlayNextOverride = null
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

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        val keepForeground = startInForegroundRequired || (::music.isInitialized && music.isTransitioning)
        super.onUpdateNotification(session, keepForeground)
    }

    private fun updateTransitionKeepAlive(transitioning: Boolean) {
        if (transitioning) {
            runCatching {
                val lock = transitionWakeLock ?: getSystemService(PowerManager::class.java)
                    ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tingxia:playback_transition")
                    ?.apply { setReferenceCounted(false) }
                    ?.also { transitionWakeLock = it }
                if (lock != null && !lock.isHeld) {
                    lock.acquire(TRANSITION_WAKE_LOCK_TIMEOUT_MS)
                }
            }
            mediaSession?.let { session ->
                runCatching { onUpdateNotification(session, true) }
            }
        } else {
            runCatching {
                transitionWakeLock?.let { if (it.isHeld) it.release() }
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val transitioning = ::music.isInitialized && music.isTransitioning
        val inactive = !transitioning && (
            player == null ||
                !player.playWhenReady ||
                player.mediaItemCount == 0 ||
                player.playbackState == Player.STATE_ENDED ||
                player.playbackState == Player.STATE_IDLE
            )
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
        runCatching { transitionWakeLock?.let { if (it.isHeld) it.release() } }
        transitionWakeLock = null
        runCatching { shakeGraceWakeLock?.let { if (it.isHeld) it.release() } }
        shakeGraceWakeLock = null
        desktopLyrics?.release(); musicAudioController?.release()
        if (::music.isInitialized) music.release()
        mediaSession?.player?.let { trackListening(it, stopping = true) }
        flushActiveXimalayaCloudHistory(mediaSession?.player)
        activeXmlyTrackId = null
        activeXmlyAlbumId = null
        activeXmlyStartedAtMs = 0L
        activeXmlyLastUploadedPosMs = -1L
        activeXmlyLastPositionMs = 0L
        activeXmlyFlushedOnTransitionTrackId = null
        xmlyWatchOps.close()
        val pendingXmlyWatchJob = xmlyWatchJob
        xmlyWatchJob = null
        pendingXmlyWatchJob?.cancel()
        PlaybackWidgetUpdater.markPaused(this)
        statsWrites.close()
        tickerJob?.cancel()
        sleepJob?.cancel()
        fadeJob?.cancel()
        shakeGraceJob?.cancel()
        shakeGraceJob = null
        sleepShakeController?.release()
        sleepShakeController = null
        closeWriterWithFinalAsync(mediaSession?.player, pendingXmlyWatchJob)
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun resolveBookLoudnessGain(mediaItem: MediaItem?, isMusic: Boolean): Float {
        if (isMusic || mediaItem == null) return 1f
        val target = com.tingxia.app.data.remote.FqEndpoints.parseStreamUri(
            mediaItem.localConfiguration?.uri?.toString(),
        ) ?: return 1f
        return fqPlayInfoResolver.recommendedGain(target.audioBookId, target.itemId, target.toneId)
    }

    private fun closeWriterWithFinalAsync(player: Player?, pendingXmlyWatchJob: Job?) {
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
        progressScope.launch {
            try {
                coroutineScope {
                    if (writer != null) {
                        launch {
                            try {
                                // The writer has its own IO lifecycle, so service teardown never blocks main.
                                val saved = writer.closeWithFinal(b, ch, pos, timeoutMs = 1_500)
                                if (!saved && b != null && ch != null) {
                                    Log.w(TAG, "Final progress save did not complete for book=$b chapter=$ch")
                                }
                            } catch (_: Exception) {
                                writer.cancel()
                                Log.w(TAG, "Final progress save failed during service teardown")
                            }
                        }
                    }
                    launch {
                        withTimeoutOrNull(XIMALAYA_SETTLE_TIMEOUT_MS) {
                            withTimeoutOrNull(500L) { pendingXmlyWatchJob?.join() }
                            runCatching { ximalayaSession.stopPlaybackWatch() }
                            runCatching { ximalayaSession.settleForExit() }
                                .onFailure { Log.w(TAG, "Ximalaya settleForExit failed", it) }
                        }
                    }
                }
            } finally {
                progressScope.cancel()
            }
        }
    }

    private companion object {
        const val TAG = "TingXiaPlayback"
        const val TRANSITION_WAKE_LOCK_TIMEOUT_MS = 30_000L
        const val XIMALAYA_SETTLE_TIMEOUT_MS = 3_000L
        const val PREFS_SMART_REWIND = "smart_rewind_bookmark"
        const val KEY_SR_PAUSED_WALL_MS = "paused_wall_ms"
        const val KEY_SR_BOOK_ID = "book_id"
        const val KEY_SR_CHAPTER_ID = "chapter_id"
        const val KEY_SR_POSITION_MS = "position_ms"
        const val SMART_REWIND_POSITION_TOLERANCE_MS = 2_000L
        const val MAX_CROSS_PROCESS_SMART_REWIND_AGE_MS = 7L * 24L * 60L * 60L * 1_000L
    }
}
