package com.tingxia.app.music.playback

import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import com.tingxia.app.music.data.MusicDao
import com.tingxia.app.music.data.MusicListenDaily
import com.tingxia.app.music.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.ZoneId

/** All transport commands operate the service's single player and native Media3 timeline. */
@UnstableApi
class MusicPlaybackCoordinator(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val resume: MusicResumeRepository,
    private val store: MusicPlaybackStore,
    private val dao: MusicDao,
    private val saveQuality: suspend (String) -> Unit = {},
    private val prefetch: suspend (MusicItem) -> Unit = {},
    private val defaultQuality: () -> String = { com.tingxia.app.data.repo.MediaPreferencesRepository.DEFAULT_PLUGIN_QUALITY },
    private val onQualityPlaybackFailed: (MusicItem, String) -> Unit = { _, _ -> },
    private val onTransitionChanged: (Boolean) -> Unit = {},
    private val onFinalPlaybackFailed: (MusicItem, PlaybackException) -> Unit = { _, _ -> },
    private val isMeteredNetwork: () -> Boolean = { false },
    private val cellularDefaultQuality: (() -> String)? = null,
    private val beforeMusic: suspend () -> Boolean,
) {
    internal fun effectiveDefaultQuality(): String =
        if (isMeteredNetwork()) cellularDefaultQuality?.invoke() ?: defaultQuality() else defaultQuality()

    private val queueReader = MusicQueueReader()
    private val enqueueMutex = Mutex()
    private val listeningScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var polling: Job? = null
    private var request: Job? = null
    private var generation = 0L
    val requestGeneration get() = generation
    private var replacing = false
    private var replacingSource = false
    private var libraryMutation = false
    val isLibraryMutationInProgress get() = libraryMutation
    private var lastReportedTransition = false

    /** True while swapping queues, resolving plugin URLs, or switching audio quality. */
    val isTransitioning: Boolean
        get() = replacing || replacingSource || qualitySwitch != null || request?.isActive == true

    private fun notifyTransition() {
        val active = isTransitioning
        if (active != lastReportedTransition) {
            lastReportedTransition = active
            onTransitionChanged(active)
        }
    }
    private var resuming: MusicQueueSnapshot? = null
    private val tracedEvents = mutableSetOf<String>()
    private var tickAt = android.os.SystemClock.elapsedRealtime()
    private var listeningId: String? = null
    private var libraryMetadata = emptyMap<String, MusicItem>()
    private data class QualitySwitch(val previous: MediaItem, val replacement: MediaItem,
        val position: Long, val playWhenReady: Boolean, val previousQuality: String, val quality: String,
        val startedAtMs: Long = android.os.SystemClock.elapsedRealtime(),
        var buffered: Boolean = false)
    private var qualitySwitch: QualitySwitch? = null
    private var qualitySwitchTimeoutJob: Job? = null
    private var prefetchJob: Job? = null
    private var prefetchedId: String? = null
    private val failedEntries = mutableSetOf<String>()
    private val autoFallbackTried = mutableMapOf<String, MutableSet<String>>()
    private val recentlyDeletedTrackIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    init {
        scope.launch {
            dao.observeSummaries().map { rows -> rows.associate { it.id to it.item() } }.distinctUntilChanged().collect { rows ->
                libraryMetadata = rows
                refreshMetadata(rows)
            }
        }
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem?.mediaId != player.currentMediaItem?.mediaId) return
                store.activateSource(mediaItem)
                recordListening()
                tracedEvents.clear()
                if (!replacingSource) {
                    autoFallbackTried.keys.retainAll(setOfNotNull(mediaItem?.mediaId))
                }
                if (!replacingSource && qualitySwitch?.replacement?.mediaId != mediaItem?.mediaId) {
                    qualitySwitchTimeoutJob?.cancel()
                    qualitySwitchTimeoutJob = null
                    qualitySwitch = null
                    store.update { it.copy(requestedQuality = store.resolvedQuality(mediaItem) ?: mediaItem?.localConfiguration?.uri?.getQueryParameter("quality"),
                        actualAudioFormat = null, qualitySwitching = false,
                        qualityError = if (it.currentId == mediaItem?.mediaId) it.qualityError else null) }
                }
                if (MusicMediaItems.item(mediaItem) != null) {
                    store.beginTrace(mediaItem!!.mediaId)
                    store.update { it.copy(error = null) }
                    val id = MusicMediaItems.item(mediaItem)!!.stableId
                    scope.launch(Dispatchers.IO) { runCatching { dao.markPlayed(id, System.currentTimeMillis()) } }
                    scope.launch { refreshMetadata(libraryMetadata) }
                } else if (mediaItem != null) {
                    resume.activateBook()
                    player.repeatMode = Player.REPEAT_MODE_OFF
                    player.shuffleModeEnabled = false
                }
                sync(); persist()
            }
            override fun onEvents(player: Player, events: Player.Events) {
                resuming?.takeIf { player.currentMediaItem?.mediaId == it.currentId }?.let {
                    resuming = null
                    applyModes(it)
                }
                sync()
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED)) persist()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                recordListening()
                if (isPlaying) traceOnce("playing", "播放器开始推进（实际出声请人工确认）")
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                val pending = qualitySwitch ?: return
                if (replacingSource) return
                if (player.currentMediaItem?.localConfiguration?.uri != pending.replacement.localConfiguration?.uri) return
                if (playbackState == Player.STATE_BUFFERING) {
                    pending.buffered = true
                } else if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    completeQualitySwitch(pending)
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                val currentMedia = player.currentMediaItem
                val item = MusicMediaItems.item(currentMedia) ?: return
                if (qualitySwitch != null) {
                    restoreQuality("该音质暂不可用，已恢复原音质")
                    return
                }
                // Automatic playback-time quality downgrade: when the resolved quality (e.g. master/hires/super)
                // fails during ExoPlayer load/decode, step down to the next lower tier on the SAME song instead
                // of immediately skipping to the next track.
                if (item.platform == MusicPlatform.MUSICFREE && currentMedia != null) {
                    val entryId = currentMedia.mediaId
                    val uriQuality = currentMedia.localConfiguration?.uri?.getQueryParameter("quality")
                    val resolvedQuality = store.resolvedQuality(currentMedia)
                    val abortFallback = shouldAbortAutoFallback(error, uriQuality, resolvedQuality)
                    if (!abortFallback) {
                        val tried = autoFallbackTried.getOrPut(entryId) { mutableSetOf() }
                        val preferredQuality = effectiveDefaultQuality()
                        val failedQuality = resolvedQuality ?: uriQuality ?: preferredQuality
                        tried += failedQuality
                        onQualityPlaybackFailed(item, failedQuality)
                        val nextQuality = selectNextFallbackQuality(
                            failedQuality = failedQuality,
                            tried = tried,
                            preferred = preferredQuality,
                            advertised = item.advertisedQualities(),
                        )
                        if (nextQuality != null) {
                            val failedLabel = MusicQuality.fromKey(failedQuality)?.label ?: failedQuality
                            val nextLabel = MusicQuality.fromKey(nextQuality)?.label ?: nextQuality
                            store.record("${failedLabel}播放失败，自动切换${nextLabel}")
                            store.update {
                                it.copy(
                                    error = null,
                                    isPreparing = true,
                                    requestedQuality = nextQuality,
                                    actualAudioFormat = null,
                                    message = "${failedLabel}暂不可用，切换${nextLabel}…",
                                )
                            }
                            val fallbackUri = android.net.Uri.parse("tingxia-music://queue/autofallback/${System.nanoTime()}")
                                .buildUpon()
                                .appendQueryParameter("quality", nextQuality)
                                .build()
                            val replacement = currentMedia.buildUpon().setUri(fallbackUri).build()
                            replaceCurrentSource(replacement, player.currentPosition.coerceAtLeast(0L), player.playWhenReady)
                            return
                        }
                    }
                }
                onFinalPlaybackFailed(item, error)
                val message = musicPlaybackErrorMessage(error)
                store.update { it.copy(error = message, isPreparing = false) }
                store.record("播放失败 · $message")
                persist()
                val queue = snapshot()
                val entry = queue?.currentId
                if (entry != null && failedEntries.add(entry) && failedEntries.size < queue.entries.size && player.repeatMode != Player.REPEAT_MODE_ONE) {
                    scope.launch {
                        delay(700)
                        if (player.currentMediaItem?.mediaId == entry && player.playerError != null) skip(true)
                    }
                }
            }
        })
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
                if (eventEntry(eventTime) != player.currentMediaItem?.mediaId) return
                val eventUri = if (eventTime.windowIndex in 0 until eventTime.timeline.windowCount)
                    eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem.localConfiguration?.uri else null
                if (eventUri != player.currentMediaItem?.localConfiguration?.uri) return
                val encoding = when (format.sampleMimeType) {
                    "audio/flac" -> "FLAC"; "audio/raw" -> "PCM"; "audio/mpeg" -> "MP3"; "audio/mp4a-latm" -> "AAC"
                    else -> format.sampleMimeType?.removePrefix("audio/")?.uppercase()
                }
                val description = listOfNotNull(encoding,
                    format.sampleRate.takeIf { it > 0 }?.let { "${it / 1000.0} kHz" },
                    format.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" }).joinToString(" · ")
                store.update { it.copy(actualAudioFormat = description.takeIf(String::isNotBlank)) }
            }
            override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                if (eventEntry(eventTime) == player.currentMediaItem?.mediaId) traceOnce("decoder", "音频解码器就绪（初始化 $initializationDurationMs ms）")
            }
            override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
                if (eventEntry(eventTime) == player.currentMediaItem?.mediaId) {
                    failedEntries.clear()
                    player.currentMediaItem?.mediaId?.let(autoFallbackTried::remove)
                    traceOnce("audio", "音频输出开始推进（实际出声请人工确认）")
                }
            }
        })
    }

    private fun syncPolling() {
        val needed = com.tingxia.app.player.isMusicMediaId(player.currentMediaItem?.mediaId) && player.playWhenReady &&
            (player.isPlaying || player.playbackState == Player.STATE_BUFFERING)
        if (!needed) { polling?.cancel(); polling = null; return }
        if (polling?.isActive == true) return
        polling = scope.launch {
            var ticks = 0
            while (isActive) {
                delay(250)
                sync()
                if (++ticks % 4 == 0) { recordListening(); prefetchNext() }
                if (ticks % 20 == 0 && player.isPlaying) persist()
            }
        }
    }

    private fun prefetchNext() {
        if (isMeteredNetwork()) return
        val queue = snapshot() ?: return
        val duration = player.duration
        if (!player.isPlaying || duration <= 0 || player.currentPosition < duration * 0.9 ||
            player.repeatMode == Player.REPEAT_MODE_ONE || prefetchedId == queue.currentId) return
        val ordered = queueReader.ordered(queue.shuffleEnabled)
        val index = ordered.indexOfFirst { it.id == queue.currentId }
        val next = ordered.getOrNull(index + 1) ?: if (queue.repeatMode == Player.REPEAT_MODE_ALL) ordered.firstOrNull() else null
        if (next == null || next.id == queue.currentId) return
        prefetchJob?.cancel(); prefetchedId = queue.currentId
        prefetchJob = scope.launch {
            try { withTimeout(60_000) { prefetch(next.item) } }
            catch (cancel: CancellationException) { if (cancel !is TimeoutCancellationException) throw cancel }
            catch (_: Exception) { /* A failed prefetch never interrupts playback. */ }
        }
    }

    fun playTracks(ids: List<String>, start: Int, position: Long, shuffle: Boolean = false) = launchRequest {
        require(ids.size in 1..MusicQueueSnapshot.MAX_ENTRIES) { "一次最多播放 500 首歌曲" }
        recentlyDeletedTrackIds.removeAll(ids.toSet())
        val entries = withContext(Dispatchers.IO) {
            val byId = dao.summariesByIds(ids.distinct()).associateBy { it.id }
            ids.map { id ->
                val entity = byId[id] ?: throw MusicException(MusicFailure.UNAVAILABLE, "歌曲已从资料库移除")
                MusicQueueEntry(item = entity.item())
            }
        }
        require(start in entries.indices)
        val startId = entries[start].id
        val order = if (shuffle) {
            listOf(startId) + entries.map { it.id }.filterNot { it == startId }.shuffled()
        } else {
            entries.map { it.id }
        }
        replace(MusicQueueSnapshot(entries, startId, position, shuffleEnabled = shuffle, shuffleOrder = order))
    }

    /**
     * Plays an ordered list of tracks (such as an online playlist from 乐馆) without writing
     * non-library tracks into music_tracks. Existing library tracks retain their custom overrides.
     */
    fun playItems(items: List<MusicItem>, start: Int, position: Long = 0L, shuffle: Boolean = false, downloadQuality: String? = null) = launchRequest {
        require(items.size in 1..MusicQueueSnapshot.MAX_ENTRIES) { "一次最多播放 500 首歌曲" }
        items.forEach(MusicIdentity::validate)
        val ids = items.map { it.stableId }.distinct()
        recentlyDeletedTrackIds.removeAll(ids.toSet())
        val entries = withContext(Dispatchers.IO) {
            val saved = dao.summariesByIds(ids).associateBy { it.id }
            items.map { item -> MusicQueueEntry(item = saved[item.stableId]?.item() ?: item) }
        }
        require(start in entries.indices)
        val startId = entries[start].id
        val order = if (shuffle) {
            listOf(startId) + entries.map { it.id }.filterNot { it == startId }.shuffled()
        } else {
            entries.map { it.id }
        }
        replace(MusicQueueSnapshot(entries, startId, position, shuffleEnabled = shuffle, shuffleOrder = order), downloadQuality)
    }

    fun continueQueue() = launchRequest {
        val saved = resume.queueSnapshot() ?: throw MusicException(MusicFailure.UNAVAILABLE, "还没有可恢复的音乐队列")
        replace(saved.copy(active = true))
    }

    private suspend fun replace(snapshot: MusicQueueSnapshot, downloadQuality: String? = null) {
        snapshot.validate()
        persist()
        resume.flush()
        currentCoroutineContext().ensureActive()
        if (!beforeMusic()) throw MusicException(MusicFailure.UNAVAILABLE, "未能保存听书进度，请稍后重试")
        currentCoroutineContext().ensureActive()
        replacing = true
        notifyTransition()
        try {
            val media = snapshot.entries.map { entry ->
                val base = MusicMediaItems.create(entry)
                if (entry.id == snapshot.currentId && downloadQuality != null) {
                    val uri = requireNotNull(base.localConfiguration).uri.buildUpon().appendQueryParameter("quality", downloadQuality).build()
                    base.buildUpon().setUri(uri).build()
                } else base
            }
            player.setMediaItems(media, snapshot.index, snapshot.positionMs)
            applyModes(snapshot)
        } finally {
            replacing = false
            notifyTransition()
        }
        store.update { it.copy(error = null) }
        player.prepare(); player.play(); sync(); persist()
    }

    fun enqueue(id: String, next: Boolean): Deferred<Boolean> {
        return enqueueWith(next) {
            recentlyDeletedTrackIds.remove(id)
            withContext(Dispatchers.IO) {
                (dao.track(id) ?: throw MusicException(MusicFailure.UNAVAILABLE, "歌曲已从资料库移除")).item()
            }
        }
    }

    /** Enqueues a track without inserting it into music_tracks; preserves overrides if already saved. */
    fun enqueueItem(item: MusicItem, next: Boolean): Deferred<Boolean> {
        return enqueueWith(next) {
            MusicIdentity.validate(item)
            recentlyDeletedTrackIds.remove(item.stableId)
            withContext(Dispatchers.IO) {
                dao.summariesByIds(listOf(item.stableId)).firstOrNull()?.item() ?: item
            }
        }
    }

    private fun enqueueWith(next: Boolean, resolveItem: suspend () -> MusicItem): Deferred<Boolean> =
        scope.async {
            enqueueMutex.withLock {
                try {
                    check(!libraryMutation) { "正在移除歌曲，请稍后重试" }
                    withTimeout(30_000) {
                        val item = resolveItem()
                        val entry = MusicQueueEntry(item = item)
                        val current = snapshot()
                        if (current == null) {
                            // Adding to a queue never interrupts a book or starts audio by itself.
                            val saved = resume.queueSnapshot()
                            if (saved == null) resume.save(MusicQueueSnapshot(listOf(entry), entry.id, active = false))
                            else {
                                require(saved.entries.size < MusicQueueSnapshot.MAX_ENTRIES) { "队列已达到 500 首" }
                                val entries = saved.entries.toMutableList().apply { add(if (next) saved.index + 1 else size, entry) }
                                val order = saved.shuffleOrder.toMutableList().apply { add(if (next) indexOf(saved.currentId) + 1 else size, entry.id) }
                                resume.save(saved.copy(entries = entries, shuffleOrder = order))
                            }
                        } else {
                            require(player.mediaItemCount < MusicQueueSnapshot.MAX_ENTRIES) { "队列已达到 500 首" }
                            val index = if (next) player.currentMediaItemIndex + 1 else player.mediaItemCount
                            player.addMediaItem(index, MusicMediaItems.create(entry))
                            // Preserve the visible randomized order and insert next directly after the current entry.
                            if (current.shuffleEnabled) {
                                val order = current.shuffleOrder.toMutableList().apply { add(if (next) indexOf(current.currentId) + 1 else size, entry.id) }
                                setShuffleOrder(order)
                            }
                            sync(); persist()
                        }
                        resume.flush()
                    }
                    true
                } catch (error: Exception) {
                    currentCoroutineContext().ensureActive()
                    store.update {
                        it.copy(
                            error = if (error is MusicException || error is IllegalArgumentException || error is IllegalStateException) {
                                error.message
                            } else {
                                "加入队列未完成，请重试"
                            },
                        )
                    }
                    false
                }
            }
        }

    fun select(id: String) = select(id, startPlayback = true)

    private fun select(id: String, startPlayback: Boolean) {
        cancelPending()
        val index = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == id } ?: return
        if (MusicMediaItems.item(player.getMediaItemAt(index)) == null) return
        store.update { it.copy(error = null) }
        player.seekTo(index, 0); player.prepare(); player.playWhenReady = startPlayback
    }
    fun skip(next: Boolean) {
        val ordered = snapshot()?.orderedEntries ?: return
        val index = ordered.indexOfFirst { it.id == player.currentMediaItem?.mediaId }
        val target = index + if (next) 1 else -1
        if (target in ordered.indices) select(ordered[target].id)
        else if (player.repeatMode == Player.REPEAT_MODE_ALL) select(ordered[if (next) 0 else ordered.lastIndex].id)
    }
    fun remove(id: String) {
        cancelPending()
        val current = snapshot() ?: return
        val index = current.entries.indexOfFirst { it.id == id }
        if (index < 0) return
        if (current.entries.size == 1) { stop(); return }
        val wasCurrent = current.currentId == id
        val startPlayback = player.playWhenReady
        val ordered = current.orderedEntries
        val at = ordered.indexOfFirst { it.id == id }
        val replacement = ordered.getOrNull(at + 1) ?: ordered[at - 1]
        replacing = true
        try { player.removeMediaItem(index) } finally { replacing = false }
        if (wasCurrent) select(replacement.id, startPlayback)
        sync(); persist()
    }

    fun removeFromLibrary(trackId: String, delete: suspend () -> Unit): Deferred<Unit> {
        check(!libraryMutation) { "正在移除歌曲，请稍后重试" }
        require(trackId.isNotBlank())
        cancelPending()
        libraryMutation = true
        recentlyDeletedTrackIds.add(trackId)
        return scope.async {
            try {
                val current = snapshot()
                val remaining = current?.withoutTrack(trackId)
                if (current != null && current != remaining) {
                    recordListening()
                    val playWhenReady = player.playWhenReady
                    replacing = true
                    try {
                        for (index in current.entries.indices.reversed()) {
                            if (current.entries[index].item.stableId == trackId) player.removeMediaItem(index)
                        }
                        if (remaining == null) {
                            player.stop()
                            resume.clear()
                        } else {
                            if (current.currentId != remaining.currentId) {
                                player.seekTo(remaining.index, 0)
                                player.prepare()
                                player.playWhenReady = playWhenReady
                            }
                            applyModes(remaining)
                        }
                    } finally { replacing = false }
                    sync(); persist()
                }
                resume.mutateLibrary(delete)
            } catch (error: Throwable) {
                recentlyDeletedTrackIds.remove(trackId)
                throw error
            } finally { libraryMutation = false }
        }
    }
    fun move(id: String, delta: Int) {
        cancelPending()
        val current = snapshot() ?: return
        val ordered = current.orderedEntries.map { it.id }.toMutableList()
        val from = ordered.indexOf(id); val to = from + delta
        if (from < 0 || to !in ordered.indices) return
        ordered.add(to, ordered.removeAt(from))
        if (current.shuffleEnabled) setShuffleOrder(ordered) else player.moveMediaItem(from, to)
        sync(); persist()
    }
    fun setModes(repeat: Int, shuffle: Boolean) {
        val current = snapshot() ?: return
        if (shuffle && !current.shuffleEnabled) {
            // Keep the current song and position, with every other entry available next.
            setShuffleOrder(listOf(current.currentId) + current.entries.map { it.id }
                .filterNot { it == current.currentId }.shuffled())
        }
        player.repeatMode = repeat.coerceIn(0, 2)
        player.shuffleModeEnabled = shuffle
        sync(); persist()
    }
    fun stop() {
        cancelPending(); recordListening()
        if (MusicMediaItems.item(player.currentMediaItem) != null) { player.stop(); player.clearMediaItems() }
        resume.clear()
        store.clearSourceQualities()
        store.update { MusicPlaybackState(message = "队列已清空") }
    }
    fun refresh() {
        if (snapshot() == null) return
        cancelPending()
        val hadError = player.playerError != null || store.state.value.error != null
        store.update { it.copy(error = null) }
        val index = player.currentMediaItemIndex; val position = player.currentPosition
        // Recreate the source without persisting a temporary stream address.
        val media = player.currentMediaItem ?: return
        val uri = android.net.Uri.parse("tingxia-music://queue/refresh/${System.nanoTime()}").buildUpon()
        if (!hadError) {
            store.state.value.requestedQuality?.let { uri.appendQueryParameter("quality", it) }
        }
        player.replaceMediaItem(index, media.buildUpon().setUri(uri.build()).build())
        player.seekTo(index, position); player.prepare(); player.play()
    }

    fun switchQuality(quality: String) {
        if (qualitySwitch != null || libraryMutation) return
        val item = MusicMediaItems.item(player.currentMediaItem) ?: return
        if (item.platform != MusicPlatform.MUSICFREE || MusicQuality.entries.none { it.key == quality }) return
        val previousQuality = store.state.value.requestedQuality ?: effectiveDefaultQuality()
        if (quality == previousQuality && player.playerError == null) return
        val media = player.currentMediaItem ?: return
        val replacement = media.buildUpon().setUri(android.net.Uri.parse("tingxia-music://queue/quality/${System.nanoTime()}")
            .buildUpon().appendQueryParameter("quality", quality).build()).build()
        val pending = QualitySwitch(media, replacement, player.currentPosition, player.playWhenReady, previousQuality, quality)
        qualitySwitch = pending
        qualitySwitchTimeoutJob?.cancel()
        qualitySwitchTimeoutJob = scope.launch {
            delay(QUALITY_SWITCH_TIMEOUT_MS)
            if (qualitySwitch === pending) {
                val matchesCurrent = player.currentMediaItem?.localConfiguration?.uri == pending.replacement.localConfiguration?.uri
                if (matchesCurrent &&
                    player.playerError == null &&
                    (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_ENDED)
                ) {
                    completeQualitySwitch(pending)
                } else {
                    qualitySwitch = null
                    qualitySwitchTimeoutJob = null
                    notifyTransition()
                    store.update { it.copy(qualitySwitching = false) }
                }
            }
        }
        notifyTransition()
        store.update { it.copy(qualitySwitching = true, qualityError = null, error = null, actualAudioFormat = null) }
        replaceCurrentSource(replacement, pending.position, pending.playWhenReady)
    }

    private fun completeQualitySwitch(pending: QualitySwitch) {
        if (qualitySwitch !== pending) return
        qualitySwitchTimeoutJob?.cancel()
        qualitySwitchTimeoutJob = null
        qualitySwitch = null
        notifyTransition()
        store.update { it.copy(requestedQuality = pending.quality, qualitySwitching = false, qualityError = null) }
        scope.launch { saveQuality(pending.quality) }
    }

    private fun replaceCurrentSource(media: MediaItem, position: Long, playWhenReady: Boolean) {
        val queue = snapshot() ?: return
        val index = queue.index
        replacing = true
        replacingSource = true
        notifyTransition()
        try {
            player.replaceMediaItem(index, media)
            applyModes(queue)
            // Replacing the playing item may temporarily select its shuffle successor.
            player.seekTo(index, position)
            player.prepare()
            player.playWhenReady = playWhenReady
            if (player.playbackState == Player.STATE_BUFFERING) qualitySwitch?.buffered = true
        } finally {
            replacingSource = false
            replacing = false
            notifyTransition()
        }
        sync(); persist()
    }

    private fun restoreQuality(message: String? = null) {
        val pending = qualitySwitch ?: return
        qualitySwitchTimeoutJob?.cancel()
        qualitySwitchTimeoutJob = null
        qualitySwitch = null
        notifyTransition()
        store.update { it.copy(qualitySwitching = false, qualityError = message,
            requestedQuality = pending.previousQuality, actualAudioFormat = null, error = null) }
        if (player.currentMediaItem?.mediaId == pending.previous.mediaId) {
            val restored = pending.previous.buildUpon().setUri(android.net.Uri.parse("tingxia-music://queue/quality/${System.nanoTime()}")
                .buildUpon().appendQueryParameter("quality", pending.previousQuality).build()).build()
            replaceCurrentSource(restored, pending.position, pending.playWhenReady)
        }
    }
    /** Metadata-only replacement preserves the source URI and native timeline entry (no new audio load). */
    internal fun refreshMetadata(rows: Map<String, MusicItem>) {
        var changed = false
        for (index in 0 until player.mediaItemCount) {
            val media = player.getMediaItemAt(index)
            val before = MusicMediaItems.item(media) ?: continue
            val after = rows[before.stableId] ?: continue
            if (before == after) continue
            val metadata = MusicMediaItems.create(MusicQueueEntry(media.mediaId, after)).mediaMetadata
            player.replaceMediaItem(index, media.buildUpon().setMediaMetadata(metadata).build())
            changed = true
        }
        if (changed) { sync(); persist() }
    }
    fun toggle() {
        if (MusicMediaItems.item(player.currentMediaItem) == null) return
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null) player.pause()
        else if (player.playerError != null) refresh()
        else { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); player.prepare(); player.play() }
    }
    fun cancelPending(restorePendingQuality: Boolean = true) {
        if (restorePendingQuality) {
            restoreQuality()
        } else {
            qualitySwitchTimeoutJob?.cancel()
            qualitySwitchTimeoutJob = null
            qualitySwitch = null
        }
        resuming = null
        generation++
        request?.cancel()
        request = null
        notifyTransition()
        store.update { it.copy(isPreparing = false) }
    }

    fun prepareResume(snapshot: MusicQueueSnapshot): List<MediaItem> {
        check(!libraryMutation) { "正在移除歌曲，请稍后重试" }
        cancelPending(); snapshot.validate(); resuming = snapshot
        return snapshot.entries.map(MusicMediaItems::create)
    }
    private fun applyModes(snapshot: MusicQueueSnapshot) {
        queueReader.invalidate()
        player.repeatMode = snapshot.repeatMode
        player.setShuffleOrder(DefaultShuffleOrder(snapshot.shuffleOrder.map { id -> snapshot.entries.indexOfFirst { it.id == id } }.toIntArray(), System.nanoTime()))
        player.shuffleModeEnabled = snapshot.shuffleEnabled
    }
    private fun setShuffleOrder(order: List<String>) {
        queueReader.invalidate()
        val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        player.setShuffleOrder(DefaultShuffleOrder(order.map(ids::indexOf).toIntArray(), System.nanoTime()))
    }
    private fun snapshot(): MusicQueueSnapshot? = queueReader.read(player)
    fun persist() { if (!replacing) snapshot()?.let(resume::save) }
    fun release() {
        prefetchJob?.cancel()
        prefetchJob = null
        polling?.cancel()
        polling = null
        qualitySwitchTimeoutJob?.cancel()
        qualitySwitchTimeoutJob = null
        qualitySwitch = null
        recordListening()
        persist()
        cancelPending(restorePendingQuality = false)
        store.clearSourceQualities()
        store.update { it.copy(hasMedia = false, isPlaying = false, isPreparing = false, qualitySwitching = false) }
    }
    private fun sync() {
        notifyTransition()
        if (replacingSource) return
        syncPolling()
        val queue = snapshot()
        val ordered = queueReader.ordered(queue?.shuffleEnabled == true)
        val item = queue?.current?.item
        store.activateSource(player.currentMediaItem)
        val buffering = item != null && player.playbackState == Player.STATE_BUFFERING
        store.update { old -> old.copy(item = item ?: old.item, hasMedia = item != null,
            requestedQuality = store.resolvedQuality(player.currentMediaItem) ?: player.currentMediaItem?.localConfiguration?.uri?.getQueryParameter("quality") ?: old.requestedQuality,
            isPreparing = buffering || request?.isActive == true,
            isPlaying = item != null && player.isPlaying,
            positionMs = queue?.positionMs ?: old.positionMs,
            bufferedMs = if (item != null) player.bufferedPosition.coerceAtLeast(0) else 0L,
            durationMs = if (item != null) player.duration.takeIf { it > 0 } ?: item.durationMs else old.durationMs,
            queue = if (queue != null) ordered else emptyList(), currentId = queue?.currentId,
            repeatMode = queue?.repeatMode ?: 0, shuffleEnabled = queue?.shuffleEnabled ?: false,
            canPrevious = queue != null && (ordered.first().id != queue.currentId || queue.repeatMode == Player.REPEAT_MODE_ALL),
            canNext = queue != null && (ordered.last().id != queue.currentId || queue.repeatMode == Player.REPEAT_MODE_ALL),
            message = when { old.error != null -> old.error; buffering -> "正在解析或缓冲"; player.isPlaying && item != null -> "正在播放"; item != null && player.playbackState == Player.STATE_ENDED -> "播放结束"; item != null -> "已暂停"; else -> old.message }) }
    }
    private fun launchRequest(block: suspend () -> Unit) {
        check(!libraryMutation) { "正在移除歌曲，请稍后重试" }
        cancelPending()
        val epoch = generation
        store.update { it.copy(isPreparing = true, error = null) }
        request = scope.launch {
            try { withTimeout(60_000) { block() } }
            catch (_: TimeoutCancellationException) { if (generation == epoch) store.update { it.copy(error = "请求超时，请稍后重试") } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { if (generation == epoch) store.update { it.copy(error = if (error is MusicException || error is IllegalArgumentException) error.message else "音乐操作未完成，请重试") } }
            finally {
                if (generation == epoch) {
                    request = null
                    notifyTransition()
                    sync()
                }
            }
        }
        notifyTransition()
    }
    private fun recordListening() {
        val now = android.os.SystemClock.elapsedRealtime()
        val previous = listeningId
        val elapsed = (now - tickAt).coerceIn(0, 5_000)
        tickAt = now
        listeningId = MusicMediaItems.item(player.currentMediaItem)?.stableId?.takeIf { player.isPlaying }
        // Uses dedicated IO scope so PlaybackService.onDestroy cancelling serviceScope never drops final listening time.
        if (previous != null && elapsed > 0) {
            val inLibrary = previous in libraryMetadata
            listeningScope.launch {
                val day = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                runCatching {
                    if (inLibrary) {
                        dao.recordListening(MusicListenDaily(previous, day, elapsed))
                    } else if (previous !in recentlyDeletedTrackIds) {
                        dao.recordTransientListening(MusicListenDaily(previous, day, elapsed))
                    }
                }
            }
        }
    }
    private fun traceOnce(key: String, message: String) {
        if (MusicMediaItems.item(player.currentMediaItem) != null && tracedEvents.add(key)) store.trace(player.currentMediaItem!!.mediaId, message)
    }
    private fun eventEntry(event: AnalyticsListener.EventTime): String? = if (event.windowIndex in 0 until event.timeline.windowCount)
        event.timeline.getWindow(event.windowIndex, Timeline.Window()).mediaItem.mediaId else null

    companion object {
        private const val QUALITY_SWITCH_TIMEOUT_MS = 15_000L
    }
}

/**
 * Picks the next lower (or same-rank untried) quality tier after [failedQuality] failed during
 * playback. Strictly excludes tiers with `rank > failedRank` so playback fallback never bounces
 * back upward to a higher tier.
 */
internal fun selectNextFallbackQuality(
    failedQuality: String,
    tried: Set<String>,
    preferred: String,
    advertised: List<MusicQuality>,
): String? {
    val failedRank = MusicQuality.fromKey(failedQuality)?.rank
    val candidates = fallbackQualities(preferred, advertised)
    val eligible = candidates.filter { candidate ->
        if (candidate in tried) return@filter false
        if (failedRank == null) return@filter true
        val candidateRank = MusicQuality.fromKey(candidate)?.rank ?: return@filter true
        candidateRank <= failedRank
    }
    return eligible.maxByOrNull { MusicQuality.fromKey(it)?.rank ?: Int.MIN_VALUE }
}

/**
 * Returns true when playback-time auto-fallback should stop immediately instead of cycling
 * through remaining quality tiers (e.g., resolver already exhausted all tiers, network offline,
 * or timeout).
 */
internal fun shouldAbortAutoFallback(
    error: Throwable,
    uriQuality: String?,
    resolvedQuality: String?,
): Boolean {
    val causes = generateSequence<Throwable>(error) { it.cause }.toList()
    val hasMusicException = causes.any { it is MusicException }
    if (uriQuality == null && resolvedQuality == null && hasMusicException) return true
    return causes.any { cause ->
        cause is SocketTimeoutException ||
            cause is UnknownHostException ||
            cause is ConnectException ||
            cause is TimeoutCancellationException ||
            (cause is MusicException && cause.kind == MusicFailure.NETWORK)
    }
}
