package com.tingxia.app.music.playback

import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import com.tingxia.app.music.data.MusicDao
import com.tingxia.app.music.data.MusicListenDaily
import com.tingxia.app.music.model.*
import com.tingxia.app.music.provider.BiliMusicProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

/** All transport commands operate the service's single player and native Media3 timeline. */
@UnstableApi
class MusicPlaybackCoordinator(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val biliProvider: dagger.Lazy<BiliMusicProvider>,
    private val resume: MusicResumeRepository,
    private val store: MusicPlaybackStore,
    private val dao: MusicDao,
    private val beforeMusic: suspend () -> Boolean,
) {
    private val queueReader = MusicQueueReader()
    private val enqueueMutex = Mutex()
    private val listeningScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var polling: Job? = null
    private var request: Job? = null
    private var generation = 0L
    val requestGeneration get() = generation
    private var replacing = false
    private var libraryMutation = false
    val isLibraryMutationInProgress get() = libraryMutation
    private var resuming: MusicQueueSnapshot? = null
    private val tracedEvents = mutableSetOf<String>()
    private var tickAt = android.os.SystemClock.elapsedRealtime()
    private var listeningId: String? = null
    private var libraryMetadata = emptyMap<String, MusicItem>()

    init {
        scope.launch {
            dao.observeSummaries().map { rows -> rows.associate { it.id to it.item() } }.distinctUntilChanged().collect { rows ->
                libraryMetadata = rows
                refreshMetadata(rows)
            }
        }
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                recordListening()
                tracedEvents.clear()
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
            override fun onPlayerError(error: PlaybackException) {
                if (MusicMediaItems.item(player.currentMediaItem) == null) return
                val message = musicPlaybackErrorMessage(error)
                store.update { it.copy(error = message, isPreparing = false) }
                store.record("播放失败 · $message")
                persist()
            }
        })
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                if (eventEntry(eventTime) == player.currentMediaItem?.mediaId) traceOnce("decoder", "音频解码器就绪（初始化 $initializationDurationMs ms）")
            }
            override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
                if (eventEntry(eventTime) == player.currentMediaItem?.mediaId) traceOnce("audio", "音频输出开始推进（实际出声请人工确认）")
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
                if (++ticks % 4 == 0) recordListening()
                if (ticks % 20 == 0 && player.isPlaying) persist()
            }
        }
    }

    /** Debug probe retains the same entry point, now backed by a one-entry native queue. */
    fun start(linkText: String, requestedPositionMs: Long? = null) = launchRequest {
        val link = MusicLinks.parse(linkText) ?: throw MusicException(MusicFailure.UNAVAILABLE, "请输入有效的视频链接")
        val (item, position) = withContext(Dispatchers.IO) {
            val actual = link.shortUrl?.let { biliProvider.get().resolveShortUrl(it) } ?: link
            val item = when (actual.platform) {
                MusicPlatform.BILIBILI -> biliProvider.get().details(actual.videoId).firstOrNull { it.partIndex == actual.part }
                    ?: throw MusicException(MusicFailure.UNAVAILABLE, "视频没有这个分 P")
                MusicPlatform.YOUTUBE -> throw MusicException(MusicFailure.UNAVAILABLE, "当前版本仅支持 B 站音频")
            }
            item to (requestedPositionMs ?: actual.startMs)
        }
        val entry = MusicQueueEntry(item = item)
        replace(MusicQueueSnapshot(listOf(entry), entry.id, position))
    }

    fun playTracks(ids: List<String>, start: Int, position: Long, shuffle: Boolean = false) = launchRequest {
        require(ids.size in 1..MusicQueueSnapshot.MAX_ENTRIES) { "一次最多播放 500 首歌曲" }
        val entries = withContext(Dispatchers.IO) {
            ids.map { id ->
                val entity = dao.track(id) ?: throw MusicException(MusicFailure.UNAVAILABLE, "歌曲已从资料库移除")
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

    fun continueQueue() = launchRequest {
        val saved = resume.queueSnapshot() ?: throw MusicException(MusicFailure.UNAVAILABLE, "还没有可恢复的音乐队列")
        replace(saved.copy(active = true))
    }

    private suspend fun replace(snapshot: MusicQueueSnapshot) {
        snapshot.validate()
        persist()
        resume.flush()
        currentCoroutineContext().ensureActive()
        if (!beforeMusic()) throw MusicException(MusicFailure.UNAVAILABLE, "未能保存听书进度，请稍后重试")
        currentCoroutineContext().ensureActive()
        replacing = true
        try {
            player.setMediaItems(snapshot.entries.map(MusicMediaItems::create), snapshot.index, snapshot.positionMs)
            applyModes(snapshot)
        } finally { replacing = false }
        store.update { it.copy(error = null) }
        player.prepare(); player.play(); sync(); persist()
    }

    fun enqueue(id: String, next: Boolean) {
        check(!libraryMutation) { "正在移除歌曲，请稍后重试" }
        // Serialize enqueue operations without cancelling prior enqueues or disturbing book playback UI.
        scope.launch {
            enqueueMutex.withLock {
                try {
                    withTimeout(30_000) {
                        val item = withContext(Dispatchers.IO) {
                            (dao.track(id) ?: throw MusicException(MusicFailure.UNAVAILABLE, "歌曲已从资料库移除")).item()
                        }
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
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    store.update {
                        it.copy(
                            error = if (error is MusicException || error is IllegalArgumentException) {
                                error.message
                            } else {
                                "加入队列未完成，请重试"
                            },
                        )
                    }
                }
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
        store.update { MusicPlaybackState(message = "队列已清空") }
    }
    fun refresh() {
        if (snapshot() == null) return
        store.update { it.copy(error = null) }
        val index = player.currentMediaItemIndex; val position = player.currentPosition
        // Recreate the source without persisting a temporary stream address.
        val media = player.currentMediaItem ?: return
        player.replaceMediaItem(index, media.buildUpon().setUri("tingxia-music://queue/refresh/${System.nanoTime()}").build())
        player.seekTo(index, position); player.prepare(); player.play()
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
    fun cancelPending() { resuming = null; generation++; request?.cancel(); request = null; store.update { it.copy(isPreparing = false) } }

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
    fun release() { polling?.cancel(); polling = null; recordListening(); persist(); cancelPending(); store.update { it.copy(hasMedia = false, isPlaying = false) } }
    private fun sync() {
        syncPolling()
        val queue = snapshot()
        val ordered = queueReader.ordered(queue?.shuffleEnabled == true)
        val item = queue?.current?.item
        val buffering = item != null && player.playbackState == Player.STATE_BUFFERING
        store.update { old -> old.copy(item = item ?: old.item, hasMedia = item != null,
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
            finally { if (generation == epoch) { request = null; sync() } }
        }
    }
    private fun recordListening() {
        val now = android.os.SystemClock.elapsedRealtime()
        val previous = listeningId
        val elapsed = (now - tickAt).coerceIn(0, 5_000)
        tickAt = now
        listeningId = MusicMediaItems.item(player.currentMediaItem)?.stableId?.takeIf { player.isPlaying }
        // Uses dedicated IO scope so PlaybackService.onDestroy cancelling serviceScope never drops final listening time.
        if (previous != null && elapsed > 0) listeningScope.launch {
            val day = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            runCatching { dao.recordListening(MusicListenDaily(previous, day, elapsed)) }
        }
    }
    private fun traceOnce(key: String, message: String) {
        if (MusicMediaItems.item(player.currentMediaItem) != null && tracedEvents.add(key)) store.trace(player.currentMediaItem!!.mediaId, message)
    }
    private fun eventEntry(event: AnalyticsListener.EventTime): String? = if (event.windowIndex in 0 until event.timeline.windowCount)
        event.timeline.getWindow(event.windowIndex, Timeline.Window()).mediaItem.mediaId else null
}
