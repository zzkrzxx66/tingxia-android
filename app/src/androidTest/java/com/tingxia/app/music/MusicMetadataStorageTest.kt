package com.tingxia.app.music

import android.app.Application
import androidx.room.Room
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.data.*
import com.tingxia.app.music.lyrics.*
import com.tingxia.app.music.model.*
import com.tingxia.app.music.provider.*
import com.tingxia.app.music.playback.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider

@RunWith(AndroidJUnit4::class)
class MusicMetadataStorageTest {
    private lateinit var database: TingXiaDatabase
    private lateinit var repository: MusicMetadataRepository
    private lateinit var library: MusicLibraryRepository
    private val item = MusicItem(MusicPlatform.BILIBILI, "BV1xx411c7mD", "123", title = "Video title", artist = "Uploader", cover = "https://example.com/video.jpg")
    @Before fun setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Application>(), TingXiaDatabase::class.java).allowMainThreadQueries().build()
        val context = ApplicationProvider.getApplicationContext<Application>()
        val plugins = com.tingxia.app.music.provider.MusicPluginRepository(context)
        val sources = com.tingxia.app.music.provider.MusicSourceRepository(plugins, com.tingxia.app.data.repo.MediaPreferencesRepository(context), com.tingxia.app.music.playback.MusicAudioStore(context))
        repository = MusicMetadataRepository(database, database.musicDao(), MusicMetadataProvider(MusicHttp()), plugins)
        library = MusicLibraryRepository(database, database.musicDao(), sources)
        runBlocking { database.musicDao().insertTrack(item.entity()) }
    }
    @After fun tearDown() { database.close() }
    @Test fun bulkPlaylistOperationsPreserveMetadataAndManualOrder() = runBlocking {
        val dao = database.musicDao()
        val songs = (0..2).map { item.copy(partId = (100 + it).toString(), title = "song $it") }
        songs.forEach { library.save(it) }
        dao.updateTrack(dao.track(songs[1].stableId)!!.copy(lyrics = "long lyrics".repeat(10000), customTitle = "custom"))
        library.addManyToPlaylist(MusicLibraryRepository.LIKES_ID, songs.map { it.stableId })
        library.addManyToPlaylist(MusicLibraryRepository.LIKES_ID, songs.map { it.stableId })
        assertEquals(3, dao.entries(MusicLibraryRepository.LIKES_ID).size)
        library.moveInPlaylist(MusicLibraryRepository.LIKES_ID, songs[2].stableId, -1)
        assertEquals(listOf(songs[0].stableId, songs[2].stableId, songs[1].stableId), dao.entries(MusicLibraryRepository.LIKES_ID).map { it.trackId })
        val summaries = dao.observePlaylistSummaries(MusicLibraryRepository.LIKES_ID).first()
        assertEquals("custom", summaries.last().displayTitle)
        library.removeManyFromPlaylist(MusicLibraryRepository.LIKES_ID, listOf(songs[0].stableId, songs[1].stableId))
        assertEquals(songs[2].stableId, dao.entries(MusicLibraryRepository.LIKES_ID).single().trackId)
        assertNotNull(dao.track(songs[1].stableId)!!.lyrics)
    }

    @Test fun manualImportBeatsAnAlreadyIssuedAutomaticDatabaseWrite() = runBlocking {
        val ticket = repository.beginRequest(database.musicDao().track(item.stableId)!!)
        repository.importLyrics(item.stableId, "[00:01]my lyrics")
        assertFalse(repository.commitAutomatic(ticket) { it.copy(lyrics = "automatic") })
        val saved = database.musicDao().track(item.stableId)!!
        assertEquals("[00:01]my lyrics", saved.lyrics); assertTrue(saved.manualLyrics)
        assertEquals("local", saved.lyricSource)
    }
    @Test fun sourceRefreshInvalidatesPendingMatchingWithoutErasingUserOverrides() = runBlocking {
        repository.information(item.stableId, "My title", "My artist", "https://example.com/custom.jpg")
        val ticket = repository.beginRequest(database.musicDao().track(item.stableId)!!)
        library.save(item.copy(title = "Fresh source title"), refreshSource = true)
        assertFalse(repository.commitAutomatic(ticket) { it.copy(customTitle = "late result") })
        val track = database.musicDao().track(item.stableId)!!
        assertEquals("Fresh source title", track.title); assertEquals("My title", track.displayTitle)
        library.save(track.item())
        assertEquals("Fresh source title", database.musicDao().track(item.stableId)!!.title)
    }
    @Test fun resetPreservesIdentityPlaylistAndListeningAndDisableInvalidatesRequests() = runBlocking {
        val playlist = library.createPlaylist("Keep")
        library.addToPlaylist(playlist, item)
        database.musicDao().insertListening(MusicListenDaily(item.stableId, 0, 5000))
        repository.importLyrics(item.stableId, "[00:01]manual")
        val ticket = repository.beginRequest(database.musicDao().track(item.stableId)!!)
        repository.enableAutomatic(item.stableId, false)
        assertFalse(repository.commitAutomatic(ticket) { it.copy(lyrics = "late") })
        repository.reset(item.stableId, "lyrics")
        assertNull(database.musicDao().track(item.stableId)!!.lyrics)
        assertFalse(database.musicDao().track(item.stableId)!!.autoMatchEnabled)
        assertEquals(item.stableId, database.musicDao().tracks(playlist).single().id)
        assertEquals(5000L, database.musicDao().listening().single().listenedMs)
    }
    @Test fun partOnlyRefreshPreservesKnownSourceAndUserOverrides() = runBlocking {
        repository.information(item.stableId, "My title", "My artist", "https://example.com/custom.jpg")
        library.save(item.copy(title = "Part title", artist = "", cover = "", durationMs = 180000),
            refreshSource = true, partialSource = true)
        val saved = database.musicDao().track(item.stableId)!!
        assertEquals("Video title", saved.title)
        assertEquals("Uploader", saved.artist)
        assertEquals("https://example.com/video.jpg", saved.cover)
        assertEquals("My title", saved.displayTitle)
        assertEquals("My artist", saved.displayArtist)
        assertEquals(180000L, saved.durationMs)
    }

    @Test fun libraryDeletionClearsReferencesQueueAndLateListeningButPreservesOtherSongs() = runBlocking {
        val dao = database.musicDao()
        val keep = item.copy(partId = "456", title = "Keep")
        val playlist = library.createPlaylist("Keep playlist")
        library.addToPlaylist(playlist, item)
        library.addToPlaylist(playlist, keep)
        library.toggleLike(item)
        library.toggleLike(keep)
        repository.importLyrics(item.stableId, "[00:01]custom")
        val pending = repository.beginRequest(dao.track(item.stableId)!!)
        dao.recordListening(MusicListenDaily(item.stableId, 0, 1000))
        dao.recordListening(MusicListenDaily(keep.stableId, 0, 2000))
        val a = MusicQueueEntry(item = item)
        val b = MusicQueueEntry(item = keep)
        val c = MusicQueueEntry(item = item)
        val queue = MusicQueueSnapshot(listOf(a, b, c), b.id, 1234, active = false)
        dao.putQueue(MusicQueueEntity(payload = MusicQueueCodec.encode(queue), updatedAt = 0))
        library.deleteTrack(item.stableId)
        // These callbacks were issued before deletion but finish after it.
        dao.recordListening(MusicListenDaily(item.stableId, 0, 5000))
        assertFalse(repository.commitAutomatic(pending) { it.copy(lyrics = "late") })
        assertNull(dao.track(item.stableId))
        assertEquals(listOf(keep.stableId), dao.tracks(playlist).map { it.id })
        assertEquals(listOf(keep.stableId), dao.tracks(MusicLibraryRepository.LIKES_ID).map { it.id })
        assertNotNull(dao.playlist(playlist))
        assertEquals(listOf(MusicListenDaily(keep.stableId, 0, 2000)), dao.listening())
        val saved = MusicQueueCodec.decode(dao.queue()!!.payload)
        assertEquals(listOf(b), saved.entries)
        assertEquals(1234L, saved.positionMs)
        assertFalse(saved.active)
        library.deleteTrack(keep.stableId)
        assertNull(dao.queue())
        assertTrue(dao.allTracks().isEmpty())
        assertTrue(dao.listening().isEmpty())
    }

    @Test fun malformedQueueDoesNotPartiallyDeleteLibraryData() = runBlocking {
        val dao = database.musicDao()
        library.toggleLike(item)
        dao.putQueue(MusicQueueEntity(payload = "invalid", updatedAt = 0))
        assertTrue(runCatching { library.deleteTrack(item.stableId) }.isFailure)
        assertNotNull(dao.track(item.stableId))
        assertEquals(item.stableId, dao.tracks(MusicLibraryRepository.LIKES_ID).single().id)
    }

    @Test fun summariesByIdsAndTransientListeningPreserveLibraryIsolation() = runBlocking {
        val dao = database.musicDao()
        val unsaved = item.copy(partId = "999", title = "Unsaved online track")
        val found = dao.summariesByIds(listOf(item.stableId, unsaved.stableId))
        assertEquals(listOf(item.stableId), found.map { it.id })

        dao.recordListening(MusicListenDaily(unsaved.stableId, 1000L, 5000L))
        assertEquals(0L, dao.totalListeningMs())

        dao.recordTransientListening(MusicListenDaily(unsaved.stableId, 1000L, 4000L))
        dao.recordTransientListening(MusicListenDaily(unsaved.stableId, 1000L, 3000L))
        assertEquals(7000L, dao.totalListeningMs())
        assertNull(dao.track(unsaved.stableId))
    }
}
