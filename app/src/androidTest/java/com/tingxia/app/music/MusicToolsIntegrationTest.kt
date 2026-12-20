package com.tingxia.app.music

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.data.repo.MediaPreferencesRepository
import com.tingxia.app.music.audio.*
import com.tingxia.app.music.data.*
import com.tingxia.app.music.download.*
import com.tingxia.app.music.files.*
import com.tingxia.app.music.health.*
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.*
import com.tingxia.app.music.provider.*
import com.tingxia.app.music.sync.*
import io.github.marckuku.listentime.core.plugin.*
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MusicToolsIntegrationTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun context(): Context {
        val base = instrumentation.targetContext
        val root = File(base.cacheDir, "music-tools-${UUID.randomUUID()}").apply { mkdirs() }
        return object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = root
            override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("${root.name}-$name", mode)
        }
    }
    private fun library(context: Context, db: TingXiaDatabase, plugins: MusicPluginRepository, audio: MusicAudioStore) =
        MusicLibraryRepository(db, db.musicDao(), MusicSourceRepository(plugins, MediaPreferencesRepository(context), audio, context))
    private fun tone(context: Context, name: String = "tone.mp3"): File = File(context.filesDir, name).apply {
        instrumentation.context.assets.open("music-tags/tone.mp3").use { input -> outputStream().use { input.copyTo(it) } }
    }
    @Test fun localImportsKeepMetadataDeduplicateRejectInvalidFilesAndPlayAfterOriginalIsDeleted() = runBlocking<Unit> {
        val context = context(); val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        val audio = MusicAudioStore(context); val plugins = MusicPluginRepository(context)
        try {
            val first = tone(context)
            SongTags.write(first, "Local title", "Local artist", "Album", null, "[00:00.10]Embedded lyric")
            val alias = File(context.filesDir, "renamed.mp3").apply { writeBytes(first.readBytes()) }
            val invalid = File(context.filesDir, "invalid.mp3").apply { writeText("Not playable") }
            val files = MusicLocalFiles(context, db, audio)
            val result = files.import(listOf(Uri.fromFile(first), Uri.fromFile(alias), Uri.fromFile(invalid)))
            assertEquals(1, result.imported); assertEquals(1, result.failures.size)
            val song = db.musicDao().allTracks().single()
            assertEquals("LOCAL", song.platform); assertEquals("Local title", song.title); assertEquals("Local artist", song.artist)
            assertTrue(song.lyrics!!.contains("Embedded lyric")); assertTrue(song.manualLyrics)
            first.delete(); alias.delete()
            val source = MusicSourceRepository(plugins, MediaPreferencesRepository(context), audio, context)
            withContext(Dispatchers.Main) {
                val player = ExoPlayer.Builder(context).setMediaSourceFactory(MusicMediaSourceFactory(DefaultMediaSourceFactory(context), MusicPlaybackStore(),
                    source::resolve, source::resolve, { "standard" }, audio)).build()
                try {
                    player.setMediaItem(MusicMediaItems.create(MusicQueueEntry(item = song.item()))); player.prepare(); player.play()
                    withTimeout(15_000) { while (player.currentPosition < 250) delay(50) }
                } finally { player.release() }
            }
            assertFalse(File(context.filesDir, "local-music").listFiles().orEmpty().any { it.extension == "part" })
            File(Uri.parse(MusicLocalFiles.resolve(context, song.item()).url).path!!).delete()
            try { MusicLocalFiles.resolve(context, song.item()); fail("Missing local file must fail explicitly") } catch (_: MusicException) { }
        } finally { db.close(); context.filesDir.deleteRecursively() }
    }
    @Test fun mediaStoreExportCopiesCompletedAudioAndPublishesNoPendingEntry() = runBlocking<Unit> {
        val context = context(); val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        val audio = MusicAudioStore(context); var exported: Uri? = null
        try {
            val bytes = tone(context).readBytes(); audio.downloadDirectory.mkdirs()
            val file = File(audio.downloadDirectory, "test.mp3").apply { writeBytes(bytes) }
            val song = MusicItem(MusicPlatform.LOCAL, "a".repeat(64), "mp3", title = "Export ${UUID.randomUUID()}", artist = "Test")
            val row = MusicDownloadTask("test", song, "high", MusicDownloadState.Completed, bytes.size.toLong(), file = file.name)
            val files = MusicLocalFiles(context, db, audio)
            val custom = File(context.filesDir, "saved.mp3")
            files.export(row, Uri.fromFile(custom)); assertArrayEquals(bytes, custom.readBytes())
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                exported = files.export(row)
                assertArrayEquals(bytes, context.contentResolver.openInputStream(exported)!!.use { it.readBytes() })
                context.contentResolver.query(exported, arrayOf(MediaStore.Audio.Media.IS_PENDING, MediaStore.Audio.Media.RELATIVE_PATH), null, null, null)!!.use {
                    assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)); assertEquals("Music/TingXia/", it.getString(1))
                }
                val before = context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), "title=?", arrayOf(song.title), null)!!.use { it.count }
                try { files.export(row.copy(state = MusicDownloadState.Running)); fail("Partial download exported") } catch (_: IllegalArgumentException) { }
                assertEquals(before, context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), "title=?", arrayOf(song.title), null)!!.use { it.count })
            } else {
                try { files.export(row); fail("API < 29 requires explicit target URI") } catch (_: IllegalStateException) { }
                try { files.export(row.copy(state = MusicDownloadState.Running), Uri.fromFile(custom)); fail("Partial download exported") } catch (_: IllegalArgumentException) { }
            }
        } finally { exported?.let { context.contentResolver.delete(it, null, null) }; db.close(); context.filesDir.deleteRecursively() }
    }
    @Test fun individualPlaylistImportIsAtomicAndSharesOnlyItsOwnMetadata() = runBlocking<Unit> {
        val context = context(); val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        val audio = MusicAudioStore(context); val plugins = MusicPluginRepository(context)
        try {
            val library = library(context, db, plugins, audio); val files = MusicLocalFiles(context, db, audio)
            files.import(listOf(Uri.fromFile(tone(context))))
            val song = db.musicDao().allTracks().single().item()
            val id = library.importPlaylist("Shared playlist", listOf(song))
            val transfer = MusicPlaylistTransfer(context, db, library)
            val output = File(context.filesDir, "playlist.json"); transfer.export(id, Uri.fromFile(output))
            val imported = transfer.import(Uri.fromFile(output))
            assertEquals(listOf(song.stableId), db.musicDao().tracks(imported).map { it.id })
            assertFalse(output.readText().contains("file://")); assertFalse(output.readText().contains("variables"))
            val before = db.musicDao().playlists().size
            output.writeText(output.readText().replace("\"partId\":\"mp3\"", "\"partId\":\"../mp3\""))
            try { transfer.import(Uri.fromFile(output)); fail("Invalid file imported") } catch (_: IllegalArgumentException) { }
            assertEquals(before, db.musicDao().playlists().size)
            // FileProvider uses the real registered cache path, not the isolated wrapper cache.
            val share = MusicPlaylistTransfer(instrumentation.targetContext, db, library).share(id)
            assertEquals("content", share.scheme)
            assertEquals("Shared playlist", JSONObject(context.contentResolver.openInputStream(share)!!.use { it.readBytes().decodeToString() }).getString("name"))
            context.contentResolver.delete(share, null, null)
        } finally { db.close(); context.filesDir.deleteRecursively() }
    }
    @Test fun subscribedPlaylistPreservesOrderAndManualRemovalsAndDoesNotCommitFailedPages() = runBlocking<Unit> {
        val context = context(); val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        val plugins = MusicPluginRepository.forLoopbackTesting(context); val audio = MusicAudioStore(context)
        var phase = 0
        val server = MockWebServer().apply { dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val page = request.path!!.substringAfter("page=").toInt()
                if (phase == 2 && page == 2) return MockResponse().setResponseCode(503)
                val ids = if (page == 1) if (phase == 2) listOf(5) else listOf(1, 2) else if (phase >= 1) listOf(3, 4) else listOf(3)
                return MockResponse().setBody("{\"isEnd\":${page == 2},\"musicList\":[${ids.joinToString { "{\"id\":\"$it\",\"title\":\"Song $it\",\"artist\":\"A\"}" }}]}")
            }
        }; start() }
        try {
            plugins.start()
            val code = """module.exports={platform:'SyncTest',version:'1.0.0',appVersion:'>=0.6.0',cacheControl:'no-store',userVariables:[{key:'base'}],
              getMusicSheetInfo:async function(item,page){if(item.private!=='kept')throw Error('lost object');return (await require('axios').get(env.getUserVariables().base+'/sheet?page='+page)).data;}};"""
            assertTrue(plugins.manager.installFiles(listOf("Sync.js" to code)).single() is InstallResult.Installed)
            plugins.manager.setVariables("SyncTest", mapOf("base" to server.url("/").toString().trimEnd('/')))
            val collection = MusicCollection(MusicCollectionKind.Sheet, io.github.marckuku.listentime.core.model.MusicSheet.from(kotlinx.serialization.json.Json.parseToJsonElement("""{"id":"s","title":"Remote","private":"kept"}""") as kotlinx.serialization.json.JsonObject, "SyncTest")!!)
            val library = library(context, db, plugins, audio)
            val sync = MusicPlaylistSyncRepository(context, db, library, plugins)
            val id = sync.follow(collection, scheduleWork = false)
            library.moveInPlaylist(id, "MUSICFREE:SyncTest:3", -1); library.removeFromPlaylist(id, "MUSICFREE:SyncTest:1")
            val manual = MusicItem(MusicPlatform.LOCAL, "9".repeat(64), "mp3", title = "Manual")
            library.addToPlaylist(id, manual)
            phase = 1; assertEquals(1, sync.sync(id))
            val expected = listOf("MUSICFREE:SyncTest:3", "MUSICFREE:SyncTest:2", manual.stableId, "MUSICFREE:SyncTest:4")
            assertEquals(expected, db.musicDao().tracks(id).map { it.id }); assertEquals(0, sync.sync(id))
            sync.pause(id, true); val requests = server.requestCount
            assertEquals(0, sync.sync(id, manual = false)); assertEquals(requests, server.requestCount)
            phase = 2; val seen = db.musicDao().playlist(id)!!.remoteSeen
            try { sync.sync(id); fail("Failed pagination should fail") } catch (_: Exception) { }
            assertEquals(expected, db.musicDao().tracks(id).map { it.id }); assertEquals(seen, db.musicDao().playlist(id)!!.remoteSeen)
            assertEquals("FAILED", db.musicDao().playlist(id)!!.syncStatus)
            phase = 1
            val restarted = MusicPlaylistSyncRepository(context, db, library, plugins)
            assertEquals(0, restarted.sync(id)); assertEquals(id, restarted.follow(collection, scheduleWork = false))
            assertFalse(db.musicDao().playlist(id)!!.paused); assertEquals(expected, db.musicDao().tracks(id).map { it.id })
        } finally { plugins.manager.uninstall("SyncTest"); db.close(); server.shutdown(); context.filesDir.deleteRecursively() }
    }
    @Test fun sourceHealthSurvivesRestartAndVersionCheckDoesNotInstallRemoteCode() = runBlocking<Unit> {
        val context = context(); val health = MusicSourceHealthStore(context); val plugins = MusicPluginRepository.forLoopbackTesting(context, health = health)
        val server = MockWebServer().apply { start() }
        try {
            plugins.start()
            val old = "module.exports={platform:'HealthTest',version:'1.0.0',appVersion:'>=0.6.0',srcUrl:'${server.url("/plugin.js")}',search:function(){return {isEnd:true,data:[{id:'1',title:'Song'}]}}};"
            assertTrue(plugins.manager.installFiles(listOf("Health.js" to old)).single() is InstallResult.Installed)
            plugins.search("HealthTest", "query", 1)
            repeat(3) { try { plugins.measure("HealthTest", "resolve") { throw java.io.IOException("private details must not persist") } } catch (_: java.io.IOException) { } }
            assertTrue(health.state.value.getValue("HealthTest").needsAttention)
            assertFalse(MusicSourceHealthStore(context).state.value.getValue("HealthTest").lastError!!.contains("private"))
            try { withTimeout(25) { plugins.measure("HealthTest", "search") { delay(1000) } } } catch (_: TimeoutCancellationException) { }
            assertFalse(health.state.value.getValue("HealthTest").operations.getValue("search").last())
            server.enqueue(MockResponse().setBody(old.replace("1.0.0", "2.0.0")))
            val checked = plugins.manager.checkUpdate("HealthTest")
            assertTrue(checked.available); assertEquals("2.0.0", checked.latestVersion)
            assertEquals("1.0.0", plugins.plugins.value!!.single().info.version)
            assertEquals(old, File(File(context.filesDir, "plugins"), plugins.plugins.value!!.single().file).readText())
            health.checked("HealthTest", checked.latestVersion, checked.available)
            assertTrue(MusicSourceHealthStore(context).state.value.getValue("HealthTest").updateAvailable)
        } finally { plugins.manager.uninstall("HealthTest"); server.shutdown(); context.filesDir.deleteRecursively() }
    }
    @Test fun aggregateSearchRetainsSuccessfulSourcesWhenAnotherSourceFails() = runBlocking<Unit> {
        val context = context(); val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        val plugins = MusicPluginRepository(context); val audio = MusicAudioStore(context); val owner = androidx.lifecycle.ViewModelStore()
        try {
            plugins.start()
            val code = "module.exports={platform:'Good',version:'1.0.0',appVersion:'>=0.6.0',supportedSearchType:['music'],search:function(){return {isEnd:true,data:[{id:'1',title:'Song',artist:'A',duration:20,qualities:{high:true}}]}}};"
            plugins.manager.installFiles(listOf("Good.js" to code, "Bad.js" to code.replace("platform:'Good'", "platform:'Bad'").replace("return {isEnd:true,data:", "throw Error('unavailable');return {isEnd:true,data:")))
            val catalog = MusicCatalogStore(context); catalog.start()
            val vm = withContext(Dispatchers.Main) { com.tingxia.app.music.ui.MusicCatalogViewModel(plugins, library(context, db, plugins, audio), catalog).also { owner.put("catalog", it) } }
            withContext(Dispatchers.Main) { vm.submit("query"); vm.searchAll(SearchType.Music) }
            withTimeout(10_000) { while (vm.pages.value.values.any { it.loading } || vm.pages.value.size < 2) delay(50) }
            assertEquals(1, vm.pages.value.getValue(vm.searchKey("Good", SearchType.Music)).items.size)
            assertNotNull(vm.pages.value.getValue(vm.searchKey("Bad", SearchType.Music)).error)
        } finally { withContext(Dispatchers.Main) { owner.clear() }; plugins.manager.uninstall(setOf("Good", "Bad")); db.close(); context.filesDir.deleteRecursively() }
    }
    @Test fun volumeBalancingAttenuatesLoudPcmLeavesQuietAudioAndDisabledPlaybackUntouched() {
        var enabled = true; val processor = MusicVolumeProcessor { enabled }
        fun process(amplitude: Short): List<Int> {
            processor.configure(AudioFormat(8000, 1, C.ENCODING_PCM_16BIT)); processor.flush()
            val input = ByteBuffer.allocateDirect(16000).order(ByteOrder.nativeOrder()).apply { repeat(8000) { putShort(amplitude) }; flip() }
            processor.queueInput(input); val output = processor.output
            return buildList { while (output.hasRemaining()) add(output.short.toInt()) }
        }
        assertTrue(process(24000).takeLast(1000).average() in 3900.0..4300.0)
        assertTrue(process(1000).all { it == 1000 })
        enabled = false; assertTrue(process(24000).all { it == 24000 })
        assertEquals(AudioFormat(8000, 1, C.ENCODING_PCM_FLOAT), processor.configure(AudioFormat(8000, 1, C.ENCODING_PCM_FLOAT)))
        assertEquals(AudioFormat.NOT_SET, processor.configure(AudioFormat(8000, 1, C.ENCODING_PCM_8BIT)))
        processor.reset()
    }
    @Test fun audioControllerBindsSessionAndReleasesMusicEffectsWhenPlayingSpeech() = runBlocking<Unit> {
        val context = context(); val settings = MusicAudioSettings(context); val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        try {
            settings.setNormalize(true); settings.setProfile(MusicAudioProfile(true, "vocal"), "speaker")
            withContext(Dispatchers.Main) {
                val player = ExoPlayer.Builder(context).build(); val controller = MusicAudioController(context, player, settings, scope)
                try {
                    val file = tone(context); val item = MusicItem(MusicPlatform.LOCAL, "a".repeat(64), "mp3", title = "Audio test")
                    player.setMediaItem(MusicMediaItems.create(item, ResolvedMusicAudio(Uri.fromFile(file).toString(), "audio/mpeg"), "music:test")); player.prepare(); player.play()
                    withTimeout(15_000) { while (player.audioSessionId <= 0 || player.currentPosition < 250) delay(50) }
                    assertTrue(settings.normalizationActive); assertTrue(settings.equalizerStatus.value in listOf("available", "unavailable"))
                    player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); player.prepare()
                    assertFalse(settings.normalizationActive); assertEquals("idle", settings.equalizerStatus.value)
                } finally { controller.release(); player.release() }
            }
            assertFalse(settings.normalizationActive)
        } finally { scope.cancel(); context.filesDir.deleteRecursively() }
    }
}
