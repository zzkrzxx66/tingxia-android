package com.tingxia.app.music

import android.app.Application
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.tingxia.app.music.data.MusicDao
import com.tingxia.app.music.data.MusicQueueEntity
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.annotation.LooperMode
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicReference

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MusicNativeQueueTest {
    private lateinit var player: ExoPlayer
    private lateinit var coordinator: MusicPlaybackCoordinator
    private lateinit var resume: MusicResumeRepository
    private lateinit var store: MusicPlaybackStore
    private lateinit var scope: CoroutineScope
    private lateinit var dao: MusicDao
    private var sourceCreations = 0
    private val song = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "28139389900", title = "同一首歌")
    private val entries = listOf("first", "duplicate", "last").map { MusicQueueEntry("music:$it", song) }

    @Before fun setUp() {
        val row = AtomicReference<MusicQueueEntity?>()
        dao = Proxy.newProxyInstance(MusicDao::class.java.classLoader, arrayOf(MusicDao::class.java)) { _, method, args ->
            when (method.name) {
                "observeSummaries" -> kotlinx.coroutines.flow.flowOf(emptyList<com.tingxia.app.music.data.MusicTrackSummary>())
                "queue" -> row.get()
                "putQueue" -> { row.set(args!![0] as MusicQueueEntity); Unit }
                "clearQueue" -> { row.set(null); Unit }
                "markPlayed", "recordListening" -> Unit
                else -> error("Unexpected DAO call: ${method.name}")
            }
        } as MusicDao
        resume = MusicResumeRepository(dao)
        store = MusicPlaybackStore()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        // All source reads are in memory; no platform account or network is involved.
        val sources = DefaultMediaSourceFactory(DataSource.Factory { ByteArrayDataSource(ByteArray(128)) })
        val counted = object : androidx.media3.exoplayer.source.MediaSource.Factory by sources {
            override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): androidx.media3.exoplayer.source.MediaSource {
                sourceCreations++
                return sources.createMediaSource(mediaItem)
            }
        }
        player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).setUsePlatformDiagnostics(false).setMediaSourceFactory(counted).build()
        coordinator = MusicPlaybackCoordinator(player, scope, dagger.Lazy { error("unused provider") },
            resume, store, dao) { true }
        player.setMediaItems(entries.map(MusicMediaItems::create), 1, 12_000)
        shadowOf(Looper.getMainLooper()).idle()
    }
    @After fun tearDown() {
        coordinator.release(); scope.cancel(); player.release()
        shadowOf(Looper.getMainLooper()).idle()
    }
    @Test fun pausingDuringBufferingStopsPeriodicQueueReads() {
        coordinator.release(); scope.cancel()
        var reads = 0
        val observed = object : ExoPlayer by player {
            override fun getPlaybackState() = Player.STATE_BUFFERING
            override fun getCurrentTimeline(): androidx.media3.common.Timeline { reads++; return player.currentTimeline }
        }
        val pausedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val paused = MusicPlaybackCoordinator(observed, pausedScope, dagger.Lazy { error("unused") },
            resume, MusicPlaybackStore(), dao) { true }
        try {
            player.seekTo(2345)
            shadowOf(Looper.getMainLooper()).idle()
            val before = reads
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(20))
            assertEquals("Paused buffering must not poll the queue", before, reads)
        } finally { paused.release(); pausedScope.cancel() }
    }

    @Test fun queueReaderReusesLargeQueueUntilMetadataChanges() {
        val many = (0 until 500).map { MusicQueueEntry("music:large:$it", song.copy(title = "song $it")) }
        player.setMediaItems(many.map(MusicMediaItems::create), 250, 1200)
        shadowOf(Looper.getMainLooper()).idle()
        val reader = MusicQueueReader()
        val initial = reader.read(player)!!
        val started = System.nanoTime()
        repeat(1000) { assertSame(initial.entries, reader.read(player)!!.entries) }
        println("500-entry queue, 1000 cached reads: ${(System.nanoTime() - started) / 1_000_000.0} ms")
        player.seekTo(2345)
        assertEquals(2345L, reader.read(player)!!.positionMs)
        assertSame(initial.entries, reader.read(player)!!.entries)
        coordinator.refreshMetadata(mapOf(song.stableId to song.copy(title = "corrected")))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("corrected", reader.read(player)!!.current.item.title)
        assertNotSame(initial.entries, reader.read(player)!!.entries)
    }

    @Test fun reorderKeepsTheSelectedDuplicateAndPosition() {
        coordinator.move("music:duplicate", -1)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("music:duplicate", player.currentMediaItem?.mediaId)
        assertEquals(12_000L, player.currentPosition)
        assertEquals(listOf("music:duplicate", "music:first", "music:last"), store.state.value.queue.map { it.id })
        val snapshot = runBlocking { resume.queueSnapshot() }!!
        assertEquals("music:duplicate", snapshot.currentId)
        assertEquals(3, snapshot.entries.size)
    }
    @Test fun metadataCorrectionKeepsSourceEntryPositionAndQueueOrder() {
        val uri = player.currentMediaItem!!.localConfiguration!!.uri
        val initialSources = sourceCreations
        coordinator.refreshMetadata(mapOf(song.stableId to song.copy(title = "修正后的歌名", cover = "https://example.com/art.jpg")))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("music:duplicate", player.currentMediaItem!!.mediaId)
        assertEquals(uri, player.currentMediaItem!!.localConfiguration!!.uri)
        assertEquals(12_000, player.currentPosition)
        assertEquals("修正后的歌名", player.currentMediaItem!!.mediaMetadata.title)
        assertEquals(listOf("music:first", "music:duplicate", "music:last"), store.state.value.queue.map { it.id })
        assertTrue(store.state.value.queue.all { it.item.title == "修正后的歌名" })
        assertEquals("Metadata replacement must reuse the existing media sources", initialSources, sourceCreations)
    }
    @Test fun randomizedOrderAndRepeatSurviveNativeTimelineRestore() {
        coordinator.setModes(Player.REPEAT_MODE_ALL, true)
        coordinator.persist()
        val saved = runBlocking { resume.queueSnapshot() }!!
        coordinator.stop()
        player.setMediaItems(coordinator.prepareResume(saved), saved.index, saved.positionMs)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(saved.orderedEntries.map { it.id }, store.state.value.queue.map { it.id })
        assertTrue(player.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
        assertEquals(saved.currentId, player.currentMediaItem?.mediaId)
        assertEquals(saved.positionMs, player.currentPosition)
    }
    @Test fun enablingShuffleStartsWithCurrentEntryWithoutRestartingIt() {
        player.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(intArrayOf(0, 1, 2), 0L))
        coordinator.setModes(Player.REPEAT_MODE_OFF, true)
        shadowOf(Looper.getMainLooper()).idle()
        val shuffled = store.state.value.queue.map { it.id }
        assertEquals("music:duplicate", shuffled.first())
        assertEquals(entries.map { it.id }.toSet(), shuffled.toSet())
        assertEquals("music:duplicate", player.currentMediaItem?.mediaId)
        assertEquals(12_000L, player.currentPosition)
        assertFalse(player.playWhenReady)

        coordinator.setModes(Player.REPEAT_MODE_ALL, true)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Changing repeat must preserve the shuffled queue", shuffled, store.state.value.queue.map { it.id })

        coordinator.setModes(Player.REPEAT_MODE_ALL, false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(entries.map { it.id }, store.state.value.queue.map { it.id })
        assertEquals(12_000L, player.currentPosition)
    }
    @Test fun removingCurrentWhilePausedDoesNotStartPlayback() {
        assertFalse(player.playWhenReady)
        coordinator.remove("music:duplicate")
        assertEquals("music:last", player.currentMediaItem?.mediaId)
        assertEquals(0L, player.currentPosition)
        assertFalse("Editing a paused queue must keep it paused", player.playWhenReady)
        coordinator.remove("music:last")
        assertEquals("music:first", player.currentMediaItem?.mediaId)
        assertFalse(player.playWhenReady)
    }
    @Test fun removingCurrentPreservesPlayIntentBeforeAudioIsReady() {
        player.playWhenReady = true
        assertFalse(player.isPlaying)
        coordinator.remove("music:duplicate")
        assertEquals("music:last", player.currentMediaItem?.mediaId)
        assertTrue("A queued play request must survive removing the current entry", player.playWhenReady)
    }
    @Test fun deletingLibraryTrackRemovesAllDuplicatesWithoutRestartingSurvivor() {
        val keep = MusicQueueEntry("music:survivor", song.copy(partId = "2"))
        player.setMediaItems((entries + keep).map(MusicMediaItems::create), 3, 12_000)
        coordinator.setModes(Player.REPEAT_MODE_ALL, true)
        val sources = sourceCreations
        awaitRemoval(removeTrack(song.stableId))
        assertEquals(keep.id, player.currentMediaItem?.mediaId)
        assertEquals(12_000L, player.currentPosition)
        assertFalse(player.playWhenReady)
        assertEquals(sources, sourceCreations)
        assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
        assertTrue(player.shuffleModeEnabled)
        assertEquals(listOf(keep.id), runBlocking { resume.queueSnapshot() }!!.entries.map { it.id })
    }
    @Test fun deletingCurrentLibraryTrackKeepsPausedIntentAndCanClearLastSong() {
        val keep = MusicQueueEntry("music:survivor", song.copy(partId = "2"))
        player.addMediaItem(MusicMediaItems.create(keep))
        awaitRemoval(removeTrack(song.stableId))
        assertEquals(keep.id, player.currentMediaItem?.mediaId)
        assertEquals(0L, player.currentPosition)
        assertFalse(player.playWhenReady)
        awaitRemoval(removeTrack(keep.item.stableId))
        assertEquals(0, player.mediaItemCount)
        assertNull(runBlocking { resume.queueSnapshot() })
        assertFalse(store.state.value.hasMedia)
    }
    @Test fun deletingCurrentLibraryTrackPreservesPendingPlayIntent() {
        val keep = MusicQueueEntry("music:survivor", song.copy(partId = "2"))
        player.addMediaItem(MusicMediaItems.create(keep))
        player.playWhenReady = true
        val deletion = removeTrack(song.stableId)
        assertEquals(keep.id, player.currentMediaItem?.mediaId)
        assertTrue(player.playWhenReady)
        awaitRemoval(deletion)
    }
    @Test fun deletingFromInactiveMusicQueuePreservesBookAndRejectsConcurrentResume() {
        val keep = MusicQueueEntry("music:survivor", song.copy(partId = "2"))
        player.addMediaItem(MusicMediaItems.create(keep))
        coordinator.persist()
        val saved = runBlocking { resume.queueSnapshot() }!!
        player.setMediaItems(listOf(androidx.media3.common.MediaItem.Builder().setMediaId("1_2").setUri("memory://book").build()), 0, 4567)
        val gate = CompletableDeferred<Unit>()
        val deletion = coordinator.removeFromLibrary(song.stableId) { gate.await(); trimStoredTrack(song.stableId) }
        assertTrue(coordinator.isLibraryMutationInProgress)
        assertTrue(runCatching { coordinator.prepareResume(saved) }.isFailure)
        assertTrue(runCatching { coordinator.continueQueue() }.isFailure)
        gate.complete(Unit)
        awaitRemoval(deletion)
        assertEquals("1_2", player.currentMediaItem?.mediaId)
        assertEquals(4567L, player.currentPosition)
        val remaining = runBlocking { resume.queueSnapshot() }!!
        assertFalse(remaining.active)
        assertEquals(listOf(keep.id), remaining.entries.map { it.id })
    }
    @Test fun failedLibraryDeleteIsReportedAndAllowsRetry() {
        val deletion = coordinator.removeFromLibrary(song.stableId) { throw java.io.IOException("storage unavailable") }
        assertTrue(runCatching { awaitRemoval(deletion) }.isFailure)
        assertFalse(coordinator.isLibraryMutationInProgress)
        awaitRemoval(removeTrack(song.stableId))
    }
    private fun removeTrack(id: String) = coordinator.removeFromLibrary(id) { trimStoredTrack(id) }
    private suspend fun trimStoredTrack(id: String) {
        val saved = dao.queue() ?: return
        val remaining = MusicQueueCodec.decode(saved.payload).withoutTrack(id)
        if (remaining == null) dao.clearQueue()
        else dao.putQueue(saved.copy(payload = MusicQueueCodec.encode(remaining)))
    }
    private fun awaitRemoval(deletion: Deferred<Unit>) {
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
        while (!deletion.isCompleted && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertTrue("Library deletion did not complete", deletion.isCompleted)
        runBlocking { deletion.await() }
        shadowOf(Looper.getMainLooper()).idle()
    }
    @Test fun removingNonCurrentDuplicateDoesNotChangeTheCurrentSong() {
        coordinator.remove("music:first")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("music:duplicate", player.currentMediaItem?.mediaId)
        assertEquals(2, player.mediaItemCount)
        assertEquals(12_000L, player.currentPosition)
        coordinator.stop()
        assertEquals(0, player.mediaItemCount)
        assertNull(runBlocking { resume.queueSnapshot() })
    }
    @Test fun bookTimelineClearsMusicModesAndDeactivatesItsSavedQueue() {
        coordinator.setModes(Player.REPEAT_MODE_ONE, true)
        coordinator.persist()
        player.setMediaItems(listOf(androidx.media3.common.MediaItem.Builder().setMediaId("1_2").setUri("memory://book").build()))
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(player.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_OFF, player.repeatMode)
        val saved = runBlocking { resume.queueSnapshot() }!!
        assertFalse(saved.active)
        assertEquals("music:duplicate", saved.currentId)
        assertFalse(store.state.value.hasMedia)
    }
    @Test fun removingCurrentAdvancesThenFallsBackAndFinallyStops() {
        coordinator.remove("music:duplicate")
        assertEquals("music:last", player.currentMediaItem?.mediaId)
        coordinator.remove("music:last")
        assertEquals("music:first", player.currentMediaItem?.mediaId)
        coordinator.remove("music:first")
        assertEquals(0, player.mediaItemCount)
        assertNull(runBlocking { resume.queueSnapshot() })
    }
    @Test fun failedPersistencePreventsHandoffUntilANewerSaveSucceeds() {
        val fail = java.util.concurrent.atomic.AtomicBoolean(true)
        val dao = Proxy.newProxyInstance(MusicDao::class.java.classLoader, arrayOf(MusicDao::class.java)) { _, method, _ ->
            when (method.name) {
                "putQueue" -> { if (fail.get()) throw java.io.IOException("storage unavailable"); Unit }
                else -> error("Unexpected DAO call")
            }
        } as MusicDao
        val repository = MusicResumeRepository(dao)
        val snapshot = MusicQueueSnapshot(entries, entries[1].id)
        repository.save(snapshot)
        assertTrue(runBlocking { runCatching { repository.flush() }.isFailure })
        fail.set(false)
        repository.save(snapshot)
        assertTrue(runBlocking { runCatching { repository.flush() }.isSuccess })
    }
    @Test fun lazySourceReusesResolvedAudioAcrossSeeks() {
        var calls = 0
        val source = ResolvingMusicDataSource(ByteArrayDataSource(byteArrayOf(10, 20, 30, 40)), song) {
            calls++
            ResolvedMusicAudio("https://media.invalid/runtime-$calls", "audio/mp4")
        }
        val spec = androidx.media3.datasource.DataSpec.Builder().setUri("tingxia-music://queue/first").setPosition(2).build()
        val bytes = ByteArray(2)
        assertEquals(2L, source.open(spec))
        assertEquals(2, source.read(bytes, 0, 2))
        assertArrayEquals(byteArrayOf(30, 40), bytes)
        source.close()
        source.open(spec); source.close()
        assertEquals(1, calls)
        val restored = androidx.media3.common.MediaItem.fromBundle(MusicMediaItems.create(entries.first()).toBundle())
        assertEquals(song, MusicMediaItems.item(restored))
        assertFalse(restored.mediaMetadata.extras.toString().contains("runtime-"))
    }
    @Test fun replacingALoadInterruptsAndCancelsTheProviderRequest() {
        val started = java.util.concurrent.CountDownLatch(1)
        val cancelled = java.util.concurrent.CountDownLatch(1)
        val error = AtomicReference<Throwable?>()
        val source = ResolvingMusicDataSource(ByteArrayDataSource(byteArrayOf(1)), song) {
            try { started.countDown(); awaitCancellation() } finally { cancelled.countDown() }
        }
        val loader = Thread {
            try { source.open(androidx.media3.datasource.DataSpec(android.net.Uri.parse("tingxia-music://queue/old"))) }
            catch (failure: Throwable) { error.set(failure) }
        }
        loader.start()
        try {
            assertTrue(started.await(3, java.util.concurrent.TimeUnit.SECONDS))
            loader.interrupt(); loader.join(3_000)
            assertFalse(loader.isAlive)
            assertEquals(0L, cancelled.count)
            assertTrue(error.get() is java.io.InterruptedIOException)
        } finally { loader.interrupt(); source.close() }
    }

}
