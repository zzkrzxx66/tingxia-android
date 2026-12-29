package com.tingxia.app.music

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.data.*
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.*
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MusicPersistenceRegressionTest {
    private val base = ApplicationProvider.getApplicationContext<Context>()
    private val folder = File(base.cacheDir, "persistence-" + java.util.UUID.randomUUID()).apply { mkdirs() }
    private val context = object : android.content.ContextWrapper(base) {
        override fun getFilesDir() = folder
        override fun getCacheDir() = File(folder, "cache").apply { mkdirs() }
        override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(folder.name + name, mode)
    }
    private val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
    private val audio = MusicAudioStore(context)
    private val plugins = com.tingxia.app.music.provider.MusicPluginRepository(context)
    private val sources = com.tingxia.app.music.provider.MusicSourceRepository(
        plugins, com.tingxia.app.data.repo.MediaPreferencesRepository(context), audio,
    )
    private val store = MusicPlaybackStore()
    private val metadata = com.tingxia.app.music.lyrics.MusicMetadataRepository(
        db, db.musicDao(), com.tingxia.app.music.provider.MusicMetadataProvider(com.tingxia.app.music.provider.MusicHttp()), plugins, store,
    )
    private val library = MusicLibraryRepository(db, db.musicDao(), sources, metadata = metadata)

    @org.junit.After fun cleanup() {
        db.close()
        audio.cache.release()
        folder.deleteRecursively()
    }

    private fun song(id: Int, padding: Int = 0): MusicItem {
        val data = JSONObject().put("id", id.toString()).put("platform", "Audit")
            .put("qualities", JSONObject().put("standard", true)).put("extra", "a".repeat(padding))
        return MusicItem(MusicPlatform.MUSICFREE, id.toString(), "Audit", title = "Test $id", pluginData = data.toString()).also(MusicIdentity::validate)
    }


    @Test fun oversizedLegacyQueueAndChunkedWritesPreserveOrderUnicodeAndProgress() = runBlocking {
        val dao = db.musicDao()
        val rows = List(500) { MusicQueueEntry(item = song(it, 5120).copy(title = "章节🎧".repeat(10))) }
        val queue = MusicQueueSnapshot(rows, rows[37].id, shuffleEnabled = true, shuffleOrder = rows.map { it.id }.reversed())
        val payload = MusicQueueCodec.encode(queue)
        assertTrue(payload.toByteArray().size > 2 * 1024 * 1024)
        dao.insertQueueParts(listOf(MusicQueueEntity(payload = payload, updatedAt = 1)))
        assertEquals(payload, dao.queue()!!.payload)
        val resume = MusicResumeRepository(dao)
        resume.save(queue)
        resume.flush()
        val parts = dao.queueParts()
        assertTrue(parts.size > 1)
        resume.save(queue.copy(positionMs = 7890L))
        resume.flush()
        assertEquals(parts, dao.queueParts())
        assertEquals(queue.copy(positionMs = 7890L), resume.queueSnapshot())
        assertEquals(7890L, library.savedQueue.first()!!.positionMs)
        resume.activateBook()
        assertEquals(queue.copy(positionMs = 7890L, active = false), resume.queueSnapshot())
    }

    @Test fun likeKeepsUserEditsAfterEviction() = runBlocking {
        val s = song(11001)
        val m = metadata
        store.update { it.copy(item = s, hasMedia = true) }
        m.importLyrics(s.stableId, "[00:01.00]test")
        m.offset(s.stableId, 500)
        library.toggleLike(s)
        assertEquals(500L, m.observe(s.stableId).first()!!.lyricOffsetMs)
        m.evictTransient(s.stableId)
        val row = db.musicDao().track(s.stableId)!!
        assertEquals("[00:01.00]test", row.lyrics)
        assertEquals(500L, row.lyricOffsetMs)
    }

    @Test fun unadvertisedDownloadRemainsResolvable() = runBlocking {
        val s = song(11003)
        audio.downloadDirectory.mkdirs()
        val file = File(audio.downloadDirectory, audio.fileName(s, "super") + ".mp3")
        file.writeBytes(ByteArray(100))
        try {
            audio.register(s, "super", file)
            assertTrue(sources.resolve(s, "super").url.startsWith("file:"))
            val actual = runCatching { sources.resolve(s) }
            assertTrue(actual.getOrThrow().url.startsWith("file:"))
        } finally { audio.register(s, "super", null); file.delete() }
    }

    @Test fun fullCacheRemainsResolvableAfter300Sources() = runBlocking {
        val s = song(11900)
        val key = audio.key(s, "standard")
        val cache = audio.cache
        val span = cache.startReadWrite(key, 0, 100L)
        try {
            val file = cache.startFile(key, 0L, 100L)
            file.writeBytes(ByteArray(100))
            cache.commitFile(file, 100L)
        } finally { cache.releaseHoleSpan(span) }
        cache.applyContentMetadataMutations(key, ContentMetadataMutations.setContentLength(ContentMetadataMutations(), 100L))
        val a = ResolvedMusicAudio("https://example.invalid/test.mp3", null, requestedQuality = "standard")
        audio.remember(s, a)
        assertNotNull(audio.cached(s, "standard"))
        repeat(300) { audio.remember(song(12000 + it), a) }
        assertTrue(cache.isCached(key, 0L, 100L))
        assertNotNull("fully cached item lost after 300 sources", audio.cached(s, "standard"))
    }

    @Test fun fullDownloadQueueRejectsWithoutSavingTrack() = runBlocking {
        val downloadFolder = File(context.cacheDir, "fullDownloads").apply { mkdirs() }
        val ctx = object : android.content.ContextWrapper(context) { override fun getFilesDir(): File = downloadFolder }
        try {
            val json = org.json.JSONArray()
            repeat(1000) { i -> json.put(JSONObject().put("song", MusicResumeCodec.encode(MusicResumeSnapshot(song(i), 0)))
                    .put("quality", "high").put("state", "Paused").put("bytes", 0)) }
            File(downloadFolder,"music-downloads.json").writeText(json.toString())
            val downloads = com.tingxia.app.music.download.MusicDownloadRepository(ctx, audio,sources.plugins,db.musicDao())
            downloads.start()
            assertEquals(1000, downloads.tasks.value.size)
            val next = song(18000)
            val result = runCatching { downloads.enqueue(listOf(next), "high", scheduleWork = false) }
            assertTrue(result.isFailure)
            assertNull(db.musicDao().track(next.stableId))
        } finally { downloadFolder.deleteRecursively() }
    }

}
