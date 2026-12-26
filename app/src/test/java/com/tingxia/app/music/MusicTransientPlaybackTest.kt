package com.tingxia.app.music

import android.app.Application
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.tingxia.app.music.data.MusicDao
import com.tingxia.app.music.data.MusicListenDaily
import com.tingxia.app.music.data.MusicQueueEntity
import com.tingxia.app.music.data.MusicTrackEntity
import com.tingxia.app.music.data.MusicTrackSummary
import com.tingxia.app.music.data.entity
import com.tingxia.app.music.lyrics.MusicMetadataRepository
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.playback.MusicPlaybackCoordinator
import com.tingxia.app.music.playback.MusicPlaybackStore
import com.tingxia.app.music.playback.MusicResumeRepository
import com.tingxia.app.music.provider.MusicHttp
import com.tingxia.app.music.provider.MusicMetadataProvider
import com.tingxia.app.music.provider.MusicPluginRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.annotation.SQLiteMode
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MusicTransientPlaybackTest {

    private lateinit var fakeDao: FakeMusicDaoState
    private lateinit var dao: MusicDao
    private lateinit var player: ExoPlayer
    private lateinit var store: MusicPlaybackStore
    private lateinit var resume: MusicResumeRepository
    private lateinit var scope: CoroutineScope
    private lateinit var coordinator: MusicPlaybackCoordinator

    private fun pluginSong(id: String, title: String, durationMs: Long) = MusicItem(
        platform = MusicPlatform.MUSICFREE,
        videoId = id,
        partId = "qq",
        title = title,
        artist = "周杰伦",
        cover = "https://example.com/$id.jpg",
        durationMs = durationMs,
        pluginData = """{"id":"$id","platform":"qq","title":"$title"}""",
    )

    private val playlist = listOf(
        pluginSong("song-1", "晴天", 269_000),
        pluginSong("song-2", "七里香", 299_000),
        pluginSong("song-3", "夜曲", 226_000),
        pluginSong("song-4", "稻香", 223_000),
    )

    private class FakeMusicDaoState {
        val tracks = MutableStateFlow<Map<String, MusicTrackEntity>>(emptyMap())
        val queue = AtomicReference<MusicQueueEntity?>()
        val libraryListening = CopyOnWriteArrayList<MusicListenDaily>()
        val transientListening = CopyOnWriteArrayList<MusicListenDaily>()
        val insertCalls = CopyOnWriteArrayList<String>()

        fun insertTrack(entity: MusicTrackEntity) {
            insertCalls += entity.id
            tracks.value = tracks.value + (entity.id to entity)
        }

        fun updateTrack(entity: MusicTrackEntity) {
            if (entity.id in tracks.value) {
                tracks.value = tracks.value + (entity.id to entity)
            }
        }

        fun deleteTrack(id: String) {
            tracks.value = tracks.value - id
        }

        fun MusicTrackEntity.toSummary() = MusicTrackSummary(
            id = id,
            platform = platform,
            videoId = videoId,
            partId = partId,
            aid = aid,
            title = title,
            artist = artist,
            creatorId = creatorId,
            cover = cover,
            durationMs = durationMs,
            partIndex = partIndex,
            customTitle = customTitle,
            customArtist = customArtist,
            customCover = customCover,
            matchedCover = matchedCover,
            lastPlayedAt = lastPlayedAt,
            pluginData = pluginData,
        )

        fun asDao(): MusicDao = Proxy.newProxyInstance(
            MusicDao::class.java.classLoader,
            arrayOf(MusicDao::class.java),
        ) { _, method, args ->
            when (method.name) {
                "observeSummaries" -> tracks.map { map -> map.values.map { it.toSummary() } }
                "summariesByIds" -> {
                    @Suppress("UNCHECKED_CAST")
                    val ids = args!![0] as List<String>
                    ids.mapNotNull { tracks.value[it]?.toSummary() }
                }
                "track" -> tracks.value[args!![0] as String]
                "observeTrack" -> {
                    val id = args!![0] as String
                    tracks.map { it[id] }
                }
                "allTracks" -> tracks.value.values.toList()
                "insertTrack" -> { insertTrack(args!![0] as MusicTrackEntity); Unit }
                "insertTracks" -> {
                    @Suppress("UNCHECKED_CAST")
                    (args!![0] as List<MusicTrackEntity>).forEach(::insertTrack)
                    Unit
                }
                "updateTrack" -> { updateTrack(args!![0] as MusicTrackEntity); Unit }
                "deleteTrack" -> { deleteTrack(args!![0] as String); Unit }
                "queue" -> queue.get()
                "putQueue" -> { queue.set(args!![0] as MusicQueueEntity); Unit }
                "clearQueue" -> { queue.set(null); Unit }
                "markPlayed" -> Unit
                "recordListening" -> {
                    val entry = args!![0] as MusicListenDaily
                    if (entry.trackId in tracks.value) libraryListening += entry
                    Unit
                }
                "recordTransientListening" -> {
                    transientListening += args!![0] as MusicListenDaily
                    Unit
                }
                else -> error("Unexpected DAO call: ${method.name}")
            }
        } as MusicDao
    }

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        fakeDao = FakeMusicDaoState()
        dao = fakeDao.asDao()
        store = MusicPlaybackStore()
        resume = MusicResumeRepository(dao)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val sources = DefaultMediaSourceFactory(DataSource.Factory { ByteArrayDataSource(ByteArray(128)) })
        player = ExoPlayer.Builder(app)
            .setUsePlatformDiagnostics(false)
            .setMediaSourceFactory(sources)
            .build()
        coordinator = MusicPlaybackCoordinator(player, scope, resume, store, dao) { true }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        coordinator.release()
        scope.cancel()
        player.release()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(
            "Condition was not satisfied within ${timeoutMs}ms (error=${store.state.value.error})",
            predicate(),
        )
    }

    @Test
    fun playItemsQueuesEntireOnlinePlaylistWithoutInsertingIntoLibrary() = runBlocking {
        coordinator.playItems(playlist, start = 2)
        awaitCondition { store.state.value.queue.size == 4 && store.state.value.hasMedia }

        assertEquals(playlist[2].stableId, store.state.value.item?.stableId)
        assertEquals(playlist.map { it.stableId }, store.state.value.queue.map { it.item.stableId })
        assertTrue("Playing from 乐馆 must not insert songs into music_tracks", fakeDao.insertCalls.isEmpty())
        assertTrue(fakeDao.tracks.value.isEmpty())

        resume.flush()
        val savedQueue = resume.queueSnapshot()
        assertNotNull(savedQueue)
        assertEquals(playlist.map { it.stableId }, savedQueue!!.entries.map { it.item.stableId })
        assertEquals(playlist[2].stableId, savedQueue.current.item.stableId)
    }

    @Test
    fun playItemsPreservesCustomMetadataForExistingLibraryTracksOnly() = runBlocking {
        fakeDao.insertTrack(
            playlist[1].entity().copy(
                customTitle = "自定义七里香",
                customArtist = "自定义歌手",
                customCover = "https://example.com/custom.jpg",
            ),
        )
        fakeDao.insertCalls.clear()

        coordinator.playItems(playlist, start = 0)
        awaitCondition { store.state.value.queue.size == 4 && store.state.value.hasMedia }

        assertTrue("playItems must not insert additional tracks", fakeDao.insertCalls.isEmpty())
        assertEquals(listOf(playlist[1].stableId), fakeDao.tracks.value.keys.toList())
        val queued = store.state.value.queue.map { it.item }
        assertEquals("晴天", queued[0].title)
        assertEquals("自定义七里香", queued[1].title)
        assertEquals("自定义歌手", queued[1].artist)
        assertEquals("https://example.com/custom.jpg", queued[1].cover)
        assertEquals("夜曲", queued[2].title)
    }

    @Test
    fun enqueueItemAddsToQueueWithoutInsertingIntoLibrary() = runBlocking {
        coordinator.playItems(listOf(playlist[0]), start = 0)
        awaitCondition { store.state.value.queue.size == 1 && store.state.value.hasMedia }

        coordinator.enqueueItem(playlist[2], next = true)
        awaitCondition { store.state.value.queue.size == 2 }
        coordinator.enqueueItem(playlist[3], next = false)
        awaitCondition { store.state.value.queue.size == 3 }

        assertEquals(
            listOf(playlist[0].stableId, playlist[2].stableId, playlist[3].stableId),
            store.state.value.queue.map { it.item.stableId },
        )
        assertTrue("Enqueueing an online song must not insert into music_tracks", fakeDao.insertCalls.isEmpty())
        assertTrue(fakeDao.tracks.value.isEmpty())
    }

    @Test
    fun playbackStoreStagesTakesDiscardsAndBoundsPayloads() {
        val tokens = (0 until 20).map { idx ->
            store.stageItems(listOf(playlist[idx % playlist.size]))
        }
        assertNull("Oldest staged payload should be evicted past bound", store.takeItems(tokens.first()))
        val latest = tokens.last()
        assertEquals(1, store.takeItems(latest)?.size)
        assertNull("takeItems must consume the token once", store.takeItems(latest))

        val toDiscard = store.stageItems(playlist)
        store.discardItems(toDiscard)
        assertNull(store.takeItems(toDiscard))
    }

    @Test
    fun metadataRepositorySupportsTransientLyricsEditsAndSeamlessLibraryPromotion() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val metadata = MusicMetadataRepository(
            dao = dao,
            provider = MusicMetadataProvider(MusicHttp()),
            plugins = MusicPluginRepository(app),
            store = store,
        )
        val song = playlist[0]
        store.update { it.copy(item = song, hasMedia = true) }

        val initial = withTimeout(3_000) { metadata.observe(song.stableId).first { it != null } }!!
        assertEquals(song.title, initial.displayTitle)
        assertTrue(fakeDao.tracks.value.isEmpty())

        metadata.importLyrics(song.stableId, "[00:01.00]故事的小黄花")
        metadata.offset(song.stableId, 500L)
        val editedTransient = withTimeout(3_000) {
            metadata.observe(song.stableId).first { it?.lyrics == "[00:01.00]故事的小黄花" && it.lyricOffsetMs == 500L }
        }!!
        assertEquals("local", editedTransient.lyricSource)
        assertTrue("Editing transient lyrics must not insert into music_tracks", fakeDao.tracks.value.isEmpty())

        // User likes/saves the track later: freshly inserted DB row has metadataRevision = 0 and null lyrics.
        fakeDao.insertTrack(song.entity())
        val promoted = withTimeout(3_000) { metadata.observe(song.stableId).first { it != null } }!!
        assertEquals("[00:01.00]故事的小黄花", promoted.lyrics)
        assertEquals(500L, promoted.lyricOffsetMs)

        // Subsequent edit persists the merged lyrics + updated offset into DB cleanly.
        metadata.offset(song.stableId, 200L)
        val persisted = fakeDao.tracks.value[song.stableId]!!
        assertEquals("[00:01.00]故事的小黄花", persisted.lyrics)
        assertEquals(700L, persisted.lyricOffsetMs)
        assertEquals(1L, persisted.metadataRevision)
    }

    @Test
    fun metadataRepositoryRejectsLateAutomaticCommitAfterLibraryDeletion() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val metadata = MusicMetadataRepository(
            dao = dao,
            provider = MusicMetadataProvider(MusicHttp()),
            plugins = MusicPluginRepository(app),
            store = store,
        )
        val song = playlist[0]
        fakeDao.insertTrack(song.entity())
        val pending = metadata.beginRequest(fakeDao.tracks.value[song.stableId]!!)
        fakeDao.deleteTrack(song.stableId)

        assertFalse(metadata.commitAutomatic(pending) { it.copy(lyrics = "[00:01.00]stale") })
        assertNull(fakeDao.tracks.value[song.stableId])
        assertNull(metadata.observe(song.stableId).first())
    }

    @Test
    fun transientAutomaticCommitPromotesIntoLibraryWhenSavedMidFlight() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val metadata = MusicMetadataRepository(
            dao = dao,
            provider = MusicMetadataProvider(MusicHttp()),
            plugins = MusicPluginRepository(app),
            store = store,
        )
        val song = playlist[0]
        store.update { it.copy(item = song, hasMedia = true) }

        val transientTicket = metadata.beginRequest(song.entity(), transient = true)
        // User taps Like while auto-lyrics fetch is in flight.
        fakeDao.insertTrack(song.entity())

        assertTrue(metadata.commitAutomatic(transientTicket) { it.copy(lyrics = "[00:01.00]自动歌词", lyricSource = "musicfree") })
        val saved = fakeDao.tracks.value[song.stableId]!!
        assertEquals("[00:01.00]自动歌词", saved.lyrics)
        assertEquals("musicfree", saved.lyricSource)
        assertEquals(1L, saved.metadataRevision)
    }
}
