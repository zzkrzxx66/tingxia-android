package com.tingxia.app.music

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.data.repo.MediaPreferencesRepository
import com.tingxia.app.music.data.*
import com.tingxia.app.music.download.*
import com.tingxia.app.music.files.*
import com.tingxia.app.music.model.ResolvedMusicAudio
import com.tingxia.app.music.playback.*
import com.tingxia.app.music.provider.*
import com.tingxia.app.music.sync.MusicPlaylistSyncRepository
import com.tingxia.app.music.ui.MusicCatalogViewModel
import io.github.marckuku.listentime.core.model.MusicArtist
import io.github.marckuku.listentime.core.model.MusicSheet
import io.github.marckuku.listentime.core.plugin.InstallResult
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.*
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MusicRegressionIntegrationTest {
    private data class Rig(val context: Context, val db: TingXiaDatabase, val plugins: MusicPluginRepository,
        val audio: MusicAudioStore, val server: MockWebServer, val owner: ViewModelStore)

    private suspend fun withRig(response: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }, block: suspend (Rig) -> Unit) {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "music-regression-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = root
            override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("${root.name}-$name", mode)
        }
        val server = MockWebServer().apply { dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = response(request)
        }; start() }
        val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        val plugins = MusicPluginRepository.forLoopbackTesting(context)
        val audio = MusicAudioStore(context)
        val owner = ViewModelStore()
        try {
            plugins.start()
            assertTrue(plugins.manager.installFiles(listOf("Regression.js" to fixture)).single() is InstallResult.Installed)
            plugins.manager.setVariables("Regression", mapOf("base" to server.url("/").toString().trimEnd('/')))
            block(Rig(context, db, plugins, audio, server, owner))
        } finally {
            withContext(Dispatchers.Main) { owner.clear() }
            plugins.manager.uninstall("Regression"); audio.cache.release(); db.close(); server.shutdown(); root.deleteRecursively()
        }
    }
    private suspend fun vm(rig: Rig): MusicCatalogViewModel = withContext(Dispatchers.Main) {
        val library = MusicLibraryRepository(rig.db, rig.db.musicDao(), MusicSourceRepository(rig.plugins, MediaPreferencesRepository(rig.context), rig.audio, rig.context))
        MusicCatalogViewModel(rig.plugins, library, MusicCatalogStore(rig.context)).also { rig.owner.put("catalog", it) }
    }
    private val artist get() = MusicArtist.from(Json.parseToJsonElement("""{"id":"artist","name":"Artist"}""").jsonObject, "Regression")!!
    private val sheet get() = MusicSheet.from(Json.parseToJsonElement("""{"id":"sheet","title":"Sheet"}""").jsonObject, "Regression")!!
    private suspend fun await(condition: () -> Boolean) = withTimeout(5_000) { while (!condition()) delay(20) }

    @Test fun submittingSearchDoesNotStrandAnInFlightDiscoveryPage() = runBlocking {
        withRig({ MockResponse().setBody("""{"isEnd":true,"data":[{"id":"sheet","title":"Sheet"}]}""").setBodyDelay(500, TimeUnit.MILLISECONDS) }) { rig ->
            val vm = vm(rig)
            val key = vm.browseKey("Regression", null, false)
            withContext(Dispatchers.Main) { vm.browse("Regression", null, false) }
            await { rig.server.requestCount > 0 }
            withContext(Dispatchers.Main) { vm.submit("a new query") }
            delay(800)
            assertFalse("Discovery must finish or be available to retry", vm.pages.value.getValue(key).loading)
            assertEquals(1, vm.pages.value.getValue(key).items.size)
        }
    }

    @Test fun changingArtistTabsClearsCancelledLoadingAndKeepsCompletedPages() = runBlocking {
        val slowRequests = AtomicInteger()
        withRig({ request ->
            val page = request.requestUrl!!.queryParameter("page")!!.toInt()
            val type = request.requestUrl!!.queryParameter("type")
            if (type == "music" && page == 2) slowRequests.incrementAndGet()
            MockResponse().setBody("""{"isEnd":${page == 2 || type == "album"},"data":[{"id":"$type-$page","title":"$type $page","artist":"Artist"}]}""")
                .apply { if (type == "music" && page == 2) setBodyDelay(500, TimeUnit.MILLISECONDS) }
        }) { rig ->
            val vm = vm(rig)
            withContext(Dispatchers.Main) { vm.open(artist) }
            await { vm.detail.value?.songs?.page == 1 }
            withContext(Dispatchers.Main) { vm.loadDetail(more = true) }
            await { slowRequests.get() == 1 }
            withContext(Dispatchers.Main) { vm.loadDetail(albums = true) }
            await { vm.detail.value?.albums?.page == 1 }
            assertFalse("Cancelled songs pagination must stop showing loading", vm.detail.value!!.songs.loading)
            assertEquals(1, vm.detail.value!!.songs.items.size)
            withContext(Dispatchers.Main) { vm.loadDetail(more = true) }
            await { vm.detail.value?.songs?.page == 2 }
            assertEquals(2, vm.detail.value!!.songs.items.size)
        }
    }

    @Test fun returningToCachedDetailsDoesNotKeepAnAbandonedLoadingState() = runBlocking {
        val slowRequests = AtomicInteger()
        withRig({ request ->
            if (request.path == "/sheet") MockResponse().setBody("""{"isEnd":true,"musicList":[]}""")
            else {
                val page = request.requestUrl!!.queryParameter("page")!!.toInt()
                if (page == 2) slowRequests.incrementAndGet()
                MockResponse().setBody("""{"isEnd":${page == 2},"data":[{"id":"$page","title":"Song $page"}]}""")
                    .apply { if (page == 2) setBodyDelay(500, TimeUnit.MILLISECONDS) }
            }
        }) { rig ->
            val vm = vm(rig)
            withContext(Dispatchers.Main) { vm.open(artist) }
            await { vm.detail.value?.songs?.page == 1 }
            withContext(Dispatchers.Main) { vm.loadDetail(more = true) }
            await { slowRequests.get() == 1 }
            withContext(Dispatchers.Main) { vm.open(sheet); assertTrue(vm.closeDetail()) }
            assertEquals(artist.id, vm.detail.value!!.entry.item.id)
            assertFalse("Back navigation must restore a usable completed page", vm.detail.value!!.songs.loading)
            withContext(Dispatchers.Main) { vm.closeDetail(); vm.open(artist) }
            assertFalse("Reopening cached details must allow loading more", vm.detail.value!!.songs.loading)
            withContext(Dispatchers.Main) { vm.loadDetail(more = true) }
            await { vm.detail.value?.songs?.page == 2 }
        }
    }

    @Test fun writingHistoryBeforeStartupPreservesPreviousHistory() = runBlocking {
        withRig { rig ->
            MusicCatalogStore(rig.context).apply { start(); record("previous") }
            val fresh = MusicCatalogStore(rig.context)
            fresh.record("new")
            fresh.start()
            assertEquals(listOf("new", "previous"), fresh.history.value)
        }
    }

    @Test fun anEmptyNonFinalSyncPageCannotCommitAnIncompletePlaylist() = runBlocking {
        var incomplete = false
        var page = 0
        withRig({
            if (!incomplete) MockResponse().setBody("""{"isEnd":true,"musicList":[{"id":"old","title":"Old"}]}""")
            else if (++page == 1) MockResponse().setBody("""{"isEnd":false,"musicList":[{"id":"new","title":"New"}]}""")
            else MockResponse().setBody("""{"isEnd":false,"musicList":[]}""")
        }) { rig ->
            val library = MusicLibraryRepository(rig.db, rig.db.musicDao(), MusicSourceRepository(rig.plugins, MediaPreferencesRepository(rig.context), rig.audio))
            val sync = MusicPlaylistSyncRepository(rig.context, rig.db, library, rig.plugins)
            val id = sync.follow(MusicCollection(MusicCollectionKind.Sheet, sheet), scheduleWork = false)
            val before = rig.db.musicDao().playlist(id)!!.remoteSeen
            incomplete = true
            try { sync.sync(id); fail("A source that says more pages exist must not be treated as complete") } catch (_: IllegalStateException) { }
            assertEquals(listOf("MUSICFREE:Regression:old"), rig.db.musicDao().tracks(id).map { it.id })
            assertEquals(before, rig.db.musicDao().playlist(id)!!.remoteSeen)
            assertEquals("FAILED", rig.db.musicDao().playlist(id)!!.syncStatus)
        }
    }

    @Test fun playlistImportPreservesNewSongOffsetsWithoutOverwritingExistingPersonalOffsets() = runBlocking {
        withRig { rig ->
            val song = rig.plugins.search("Regression", "offset", 1).items.single()
            val library = MusicLibraryRepository(rig.db, rig.db.musicDao(), MusicSourceRepository(rig.plugins, MediaPreferencesRepository(rig.context), rig.audio))
            val transfer = MusicPlaylistTransfer(rig.context, rig.db, library)
            val input = File(rig.context.filesDir, "offset.json").apply { writeText(MusicPlaylistTransferCodec.encode(
                SharedMusicPlaylist("Offsets", tracks = listOf(SharedMusicTrack(song, offset = 350))))) }
            transfer.import(Uri.fromFile(input))
            val track = rig.db.musicDao().track(song.stableId)!!
            assertEquals(350L, track.lyricOffsetMs)
            rig.db.musicDao().updateTrack(track.copy(lyricOffsetMs = 700))
            transfer.import(Uri.fromFile(input))
            assertEquals(700L, rig.db.musicDao().track(song.stableId)!!.lyricOffsetMs)
        }
    }

    @Test fun resumingAfterTheMediaEtagChangesRestartsInsteadOfJoiningDifferentAudio() = runBlocking {
        val old = wav(440); val latest = wav(880)
        val mediaRequests = AtomicInteger()
        withRig({ request ->
            mediaRequests.incrementAndGet()
            val start = request.getHeader("Range")?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0
            MockResponse().setHeader("Content-Type", "audio/wav").setHeader("ETag", "\"new\"")
                .setBody(Buffer().write(latest, start, latest.size - start)).apply {
                    if (start > 0) setResponseCode(206).setHeader("Content-Range", "bytes $start-${latest.size - 1}/${latest.size}")
                }
        }) { rig ->
            val song = rig.plugins.search("Regression", "download", 1).items.single()
            rig.audio.downloadDirectory.mkdirs()
            File(rig.audio.downloadDirectory, "${rig.audio.fileName(song, "high")}.part").writeBytes(old.copyOf(512))
            File(rig.context.filesDir, "music-downloads.json").writeText(JSONArray().put(JSONObject()
                .put("song", MusicResumeCodec.encode(MusicResumeSnapshot(song, 0))).put("quality", "high")
                .put("state", "Paused").put("bytes", 512).put("total", latest.size).put("etag", "\"old\"")).toString())
            val downloads = MusicDownloadRepository(rig.context, rig.audio, rig.plugins, rig.db.musicDao())
            downloads.start(); downloads.resume(scheduleWork = false); downloads.runQueue { }
            assertEquals(MusicDownloadState.Completed, downloads.tasks.value.single().state)
            assertArrayEquals("A changed ETag must never create a hybrid file", latest, rig.audio.downloaded(song, "high")!!.readBytes())
            assertEquals(2, mediaRequests.get())
        }
    }

    @Test fun cancellingAnUnresponsiveDownloadReleasesTheWorkerPromptly() = runBlocking {
        withRig({ MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) }) { rig ->
            val song = rig.plugins.search("Regression", "download", 1).items.single()
            val downloads = MusicDownloadRepository(rig.context, rig.audio, rig.plugins, rig.db.musicDao())
            downloads.enqueue(listOf(song), "high", scheduleWork = false)
            val job = launch(Dispatchers.IO) { downloads.runQueue { } }
            try {
                await { rig.server.requestCount > 0 }
                withTimeout(2_000) { job.cancelAndJoin() }
                assertEquals(MusicDownloadState.Queued, downloads.tasks.value.single().state)
                assertNull(rig.audio.downloaded(song, "high"))
            } finally { downloads.pause(); job.cancelAndJoin() }
        }
    }

    @Test fun aPreloadedNextSongReportsItsResolvedQualityWhenSelected() = runBlocking {
        val content = wav(440)
        withRig({ MockResponse().setHeader("Content-Type", "audio/wav").setBody(Buffer().write(content)) }) { rig ->
            val songs = listOf("first", "second").map { rig.plugins.search("Regression", it, 1).items.single() }
            val entries = songs.map { MusicQueueEntry(item = it) }
            val nextResolved = CompletableDeferred<Unit>()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val store = MusicPlaybackStore()
            var player: ExoPlayer? = null; var coordinator: MusicPlaybackCoordinator? = null
            try {
                withContext(Dispatchers.Main) {
                    player = ExoPlayer.Builder(rig.context).setLoadControl(DefaultLoadControl.Builder()
                        .setBufferDurationsMs(1_000, 60_000, 250, 500).build()).setMediaSourceFactory(MusicMediaSourceFactory(
                        DefaultMediaSourceFactory(rig.context), store, { song ->
                            if (song.videoId == "second") nextResolved.complete(Unit)
                            ResolvedMusicAudio(rig.server.url("/song.wav").toString(), "audio/wav", requestedQuality = if (song.videoId == "second") "super" else "high")
                        })).build()
                    coordinator = MusicPlaybackCoordinator(player!!, scope, MusicResumeRepository(rig.db.musicDao()), store, rig.db.musicDao()) { true }
                    player!!.setMediaItems(entries.map(MusicMediaItems::create)); player!!.prepare()
                }
                withTimeout(5_000) { nextResolved.await() }
                delay(200)
                withContext(Dispatchers.Main) {
                    assertEquals(entries[0].id, player!!.currentMediaItem!!.mediaId)
                    assertEquals("high", store.state.value.requestedQuality)
                    player!!.seekTo(1, 0)
                }
                await { store.state.value.currentId == entries[1].id }
                withContext(Dispatchers.Main) {
                    assertEquals("A prepared source must retain its selected tier", "super", store.state.value.requestedQuality)
                    assertFalse(player!!.playWhenReady)
                }
            } finally { withContext(Dispatchers.Main) { coordinator?.release(); scope.cancel(); player?.release() } }
        }
    }

    private fun wav(frequency: Int): ByteArray {
        val bytes = 30 * 8000 * 2
        return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + bytes); put("WAVEfmt ".toByteArray()); putInt(16)
            putShort(1); putShort(1); putInt(8000); putInt(16000); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(bytes)
            repeat(bytes / 2) { putShort((kotlin.math.sin(it * 2 * Math.PI * frequency / 8000) * 10000).toInt().toShort()) }
        }.array()
    }
    private val fixture = """
        const axios=require('axios');
        module.exports={platform:'Regression',version:'1.0.0',appVersion:'>=0.6.0',cacheControl:'no-store',userVariables:[{key:'base'}],
          search:function(q){return {isEnd:true,data:[{id:q,title:q,duration:30,qualities:{high:true,super:true}}]};},
          getRecommendSheetTags:function(){return {pinned:[],data:[]};},
          getRecommendSheetsByTag:async function(tag,page){return (await axios.get(env.getUserVariables().base+'/browse')).data;},
          getArtistWorks:async function(item,page,type){return (await axios.get(env.getUserVariables().base+'/artist?page='+page+'&type='+type)).data;},
          getMusicSheetInfo:async function(){return (await axios.get(env.getUserVariables().base+'/sheet')).data;},
          getMediaSource:function(){return {url:env.getUserVariables().base+'/song.wav'};}
        };
    """.trimIndent()
}
