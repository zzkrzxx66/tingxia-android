package com.tingxia.app.music

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.data.repo.MediaPreferencesRepository
import com.tingxia.app.music.data.*
import com.tingxia.app.music.download.*
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.playback.*
import com.tingxia.app.music.provider.*
import io.github.marckuku.listentime.core.model.MusicAlbum
import io.github.marckuku.listentime.core.model.MusicArtist
import io.github.marckuku.listentime.core.plugin.*
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MusicExpansionIntegrationTest {
    private fun context(): Context {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "music-expansion-${UUID.randomUUID()}").apply { mkdirs() }
        return object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = root
            override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("${root.name}-$name", mode)
        }
    }
    private suspend fun plugin(context: Context, server: MockWebServer): MusicPluginRepository {
        val plugins = MusicPluginRepository.forLoopbackTesting(context)
        plugins.start()
        assertTrue(plugins.manager.installFiles(listOf("Expansion.js" to fixture)).single() is InstallResult.Installed)
        plugins.manager.setVariables("Expansion", mapOf("base" to server.url("/").toString().trimEnd('/')))
        return plugins
    }
    private fun wav(seconds: Int = 3): ByteArray {
        val bytes = seconds * 8000 * 2
        return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + bytes); put("WAVEfmt ".toByteArray()); putInt(16)
            putShort(1); putShort(1); putInt(8000); putInt(16000); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(bytes)
            repeat(bytes / 2) { putShort((kotlin.math.sin(it * 2 * Math.PI * 440 / 8000) * 10000).toInt().toShort()) }
        }.array()
    }
    private fun server(content: ByteArray, throttle: Boolean = false) = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/attempt?")) return MockResponse().setBody("{}")
                if (request.path == "/slow") return MockResponse().setBody("{}").setBodyDelay(700, TimeUnit.MILLISECONDS)
                if (request.path != "/song.wav") return MockResponse().setResponseCode(404)
                if (request.getHeader("X-Music-Test") != "private") return MockResponse().setResponseCode(403)
                val start = request.getHeader("Range")?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0
                val response = MockResponse().setHeader("Content-Type", "audio/wav").setHeader("ETag", "\"audio-v1\"")
                    .setBody(Buffer().write(content, start, content.size - start))
                if (start > 0) response.setResponseCode(206).setHeader("Content-Range", "bytes $start-${content.size - 1}/${content.size}")
                return if (throttle) response.throttleBody(16_000, 50, TimeUnit.MILLISECONDS) else response
            }
        }
        start()
    }
    private suspend fun qualityPlugin(context: Context, server: MockWebServer): MusicPluginRepository {
        val code = """
            const axios = require('axios');
            module.exports = {
              platform:'QualityFallback',version:'1.0.0',appVersion:'>=0.6.0',cacheControl:'no-store',
              userVariables:[{key:'base',name:'Base'}],
              search:function(query){return {isEnd:true,data:[{id:query,title:query,duration:30,
                qualities:query==='stale'?{master:true,super:true,high:true}:{super:true,high:true}}]};},
              getMediaSource:async function(item,quality){
                await axios.get(env.getUserVariables().base+'/attempt?quality='+quality);
                if(item.id==='stale' && quality==='master') await new Promise(function(){});
                if(quality!=='super')return {};
                return {url:env.getUserVariables().base+'/song.wav',headers:{'X-Music-Test':'private'}};
              }
            };
        """.trimIndent()
        val plugins = MusicPluginRepository.forLoopbackTesting(context)
        plugins.start()
        assertTrue(plugins.manager.installFiles(listOf("quality-fallback.js" to code)).single() is InstallResult.Installed)
        plugins.manager.setVariables("QualityFallback", mapOf("base" to server.url("/").toString().trimEnd('/')))
        return plugins
    }

    @Test fun defaultMasterUsesLosslessThroughPlaybackRetryAndQueueResume() = runBlocking {
        val context = context(); val server = server(wav(30)); val plugins = qualityPlugin(context, server)
        val preferences = MediaPreferencesRepository(context).apply { setPluginQuality("master") }
        val audio = MusicAudioStore(context)
        val sources = MusicSourceRepository(plugins, preferences, audio)
        val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val store = MusicPlaybackStore()
        var player: ExoPlayer? = null
        var coordinator: MusicPlaybackCoordinator? = null
        try {
            val song = plugins.search("QualityFallback", "known", 1).items.single()
            val entries = listOf(MusicQueueEntry(item = song), MusicQueueEntry(item = song))
            withContext(Dispatchers.Main) {
                player = ExoPlayer.Builder(context).setMediaSourceFactory(MusicMediaSourceFactory(
                    DefaultMediaSourceFactory(context), store, sources::resolve, sources::resolve,
                    { preferences.pluginQuality.value })).build()
                coordinator = MusicPlaybackCoordinator(player!!, scope, MusicResumeRepository(db.musicDao()), store,
                    db.musicDao(), preferences::setPluginQuality) { true }
                player!!.setMediaItems(entries.map(MusicMediaItems::create), 0, 7_000)
                player!!.prepare()
            }
            suspend fun awaitReady() = withTimeout(15_000) {
                while (!withContext(Dispatchers.Main) { player!!.playbackState == Player.STATE_READY && store.state.value.requestedQuality == "super" }) {
                    withContext(Dispatchers.Main) { player!!.playerError?.let { throw AssertionError("Playback failed", it) } }
                    delay(50)
                }
            }
            awaitReady()
            withContext(Dispatchers.Main) {
                assertEquals(7_000L, player!!.currentPosition)
                assertFalse(player!!.playWhenReady)
                coordinator!!.refresh()
            }
            awaitReady()
            withContext(Dispatchers.Main) {
                assertTrue(player!!.playWhenReady)
                player!!.pause()
                player!!.seekTo(1, 3_000)
            }
            awaitReady()
            withContext(Dispatchers.Main) {
                assertEquals(entries[1].id, store.state.value.currentId)
                assertEquals("super", store.state.value.requestedQuality)
                val restored = MusicQueueCodec.decode(MusicQueueCodec.encode(MusicQueueSnapshot(entries, entries[1].id, positionMs = 3_000)))
                player!!.setMediaItems(coordinator!!.prepareResume(restored), 1, 3_000)
                player!!.prepare()
            }
            awaitReady()
            withContext(Dispatchers.Main) {
                player!!.play()
                withTimeout(5_000) { while (player!!.currentPosition < 3_250) delay(50) }
                player!!.pause()
                assertEquals(entries.map { it.id }, store.state.value.queue.map { it.id })
                assertNull(player!!.playerError)
            }
            assertEquals("master", preferences.pluginQuality.value)
            val requests = (0 until server.requestCount).map { server.takeRequest(2, TimeUnit.SECONDS)!! }
            val attempts = requests.filter { it.path.orEmpty().startsWith("/attempt") }
            assertTrue(attempts.isNotEmpty())
            assertTrue("An unsupported default must never be sent to the plugin", attempts.all { it.requestUrl!!.queryParameter("quality") == "super" })
        } finally {
            withContext(Dispatchers.Main) { coordinator?.release(); scope.cancel(); player?.release() }
            audio.cache.release(); plugins.manager.uninstall("QualityFallback"); db.close(); server.shutdown(); context.filesDir.deleteRecursively()
        }
    }

    @Test fun unresponsiveAdvertisedMasterFallsBackAndStartsRealPlayback() = runBlocking {
        val context = context(); val server = server(wav(30)); val plugins = qualityPlugin(context, server)
        val preferences = MediaPreferencesRepository(context).apply { setPluginQuality("master") }
        val audio = MusicAudioStore(context)
        val sources = MusicSourceRepository(plugins, preferences, audio)
        var player: ExoPlayer? = null
        try {
            val song = plugins.search("QualityFallback", "stale", 1).items.single()
            val entry = MusicQueueEntry(item = song)
            val store = MusicPlaybackStore().apply { update { it.copy(currentId = entry.id) } }
            withContext(Dispatchers.Main) {
                player = ExoPlayer.Builder(context).setMediaSourceFactory(MusicMediaSourceFactory(
                    DefaultMediaSourceFactory(context), store, sources::resolve, sources::resolve,
                    { preferences.pluginQuality.value })).build()
                player!!.setMediaItem(MusicMediaItems.create(entry)); player!!.prepare(); player!!.play()
                withTimeout(20_000) {
                    while (player!!.currentPosition < 250) {
                        player!!.playerError?.let { throw AssertionError("Playback failed", it) }
                        delay(50)
                    }
                }
                assertEquals("super", store.state.value.requestedQuality)
                player!!.pause()
            }
            assertEquals("master", preferences.pluginQuality.value)
            val requests = (0 until server.requestCount).map { server.takeRequest(2, TimeUnit.SECONDS)!! }
            assertEquals(listOf("master", "super"), requests.filter { it.path.orEmpty().startsWith("/attempt") }.map { it.requestUrl!!.queryParameter("quality") })
        } finally {
            withContext(Dispatchers.Main) { player?.release() }
            audio.cache.release(); plugins.manager.uninstall("QualityFallback"); server.shutdown(); context.filesDir.deleteRecursively()
        }
    }
    @Test fun browseSearchImportAndCollectionsUseThePluginObjectsWithoutPartialImports() = runBlocking {
        val context = context(); val server = server(wav()); val plugins = plugin(context, server)
        val audio = MusicAudioStore(context)
        val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        try {
            val catalog = plugins.catalog
            val tags = catalog.sheetTags("Expansion")
            assertEquals("calm", tags.pinned.single().id)
            val sheets = catalog.sheets("Expansion", tags.pinned.single(), 1)
            val detail = catalog.sheetDetail(sheets.items.single(), 1)
            assertEquals("private", detail.songs.items.single().raw["secret"]!!.toString().trim('"'))
            assertEquals(1, catalog.topLists("Expansion").size)
            assertTrue(catalog.search("Expansion", "query", 1, SearchType.Album).items.single() is MusicAlbum)
            assertTrue(catalog.search("Expansion", "query", 1, SearchType.Artist).items.single() is MusicArtist)
            val imported = catalog.importSheet("Expansion", "https://example.test/sheet")
            val library = MusicLibraryRepository(db, db.musicDao(), MusicSourceRepository(plugins, MediaPreferencesRepository(context), audio))
            val local = imported.songs.map(MusicPluginRepository::fromPlugin)
            val id = library.importPlaylist(imported.title!!, local)
            assertEquals(local.single().pluginData, db.musicDao().tracks(id).single().pluginData)
            val before = db.musicDao().playlists().size
            try { library.importPlaylist("invalid", local + local.single().copy(pluginData = "{}")); fail("Invalid song must reject entire import") } catch (_: IllegalArgumentException) { }
            assertEquals(before, db.musicDao().playlists().size)
            val second = library.createPlaylist("Second")
            library.movePlaylist(second, -1)
            library.setPlaylistCover(id, "https://example.test/cover.jpg")
            assertEquals(second, db.musicDao().playlists().first().id)
            assertEquals("https://example.test/cover.jpg", db.musicDao().playlist(id)!!.customCover)
            val store = MusicCatalogStore(context); store.start()
            val entry = MusicCollection(MusicCollectionKind.Sheet, sheets.items.single())
            store.toggle(entry); store.record("saved search")
            val restarted = MusicCatalogStore(context); restarted.start()
            assertEquals(entry, restarted.favorites.value.single())
            assertEquals(listOf("saved search"), restarted.history.value)
            val owner = androidx.lifecycle.ViewModelStore()
            val vm = withContext(Dispatchers.Main) { com.tingxia.app.music.ui.MusicCatalogViewModel(plugins, library, store).also { owner.put("catalog", it) } }
            try {
                withContext(Dispatchers.Main) { vm.submit("slow"); vm.search("Expansion", SearchType.Music) }
                withTimeout(5_000) { while (server.requestCount == 0) delay(20) }
                val oldKey = vm.searchKey("Expansion", SearchType.Music)
                withContext(Dispatchers.Main) { vm.submit("latest"); vm.search("Expansion", SearchType.Music) }
                val newKey = vm.searchKey("Expansion", SearchType.Music)
                withTimeout(5_000) { while (vm.pages.value[newKey]?.items?.isEmpty() != false) delay(20) }
                delay(800)
                assertFalse(vm.pages.value.containsKey(oldKey))
                assertEquals("latest", vm.pages.value[newKey]!!.items.single().titleText())
            } finally { withContext(Dispatchers.Main) { owner.clear() } }
            val lyrics = plugins.lyric(local.single())!!
            assertTrue(lyrics.contains("Hello") && lyrics.contains("你好"))
            assertEquals("A comment", plugins.lyrics.comments(imported.songs.single(), 1).items.single().comment)
        } finally { plugins.manager.uninstall("Expansion"); db.close(); server.shutdown(); context.filesDir.deleteRecursively() }
    }
    @Test fun completeCacheAndDownloadPlayWithoutAnEnabledPluginOrNetwork() = runBlocking {
        val context = context(); val content = wav(); val server = server(content); val plugins = plugin(context, server)
        val audio = MusicAudioStore(context)
        val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        try {
            val item = plugins.search("Expansion", "song", 1).items.single()
            val preferences = MediaPreferencesRepository(context).apply { setPluginQuality("standard") }
            val sources = MusicSourceRepository(plugins, preferences, audio)
            // standard is deliberately unavailable; default playback finds the high tier.
            assertEquals("high", sources.resolve(item).requestedQuality)
            audio.prefetch(item, plugins.resolve(item, "high"))
            assertNotNull(audio.cached(item, "high"))
            plugins.manager.setEnabled("Expansion", false)
            val calls = server.requestCount
            val cached = sources.resolve(item)
            assertEquals("high", cached.requestedQuality)
            withContext(Dispatchers.Main) {
                val store = MusicPlaybackStore()
                val player = ExoPlayer.Builder(context).setMediaSourceFactory(MusicMediaSourceFactory(DefaultMediaSourceFactory(context), store,
                    sources::resolve, sources::resolve, { preferences.pluginQuality.value }, audio)).build()
                try {
                    player.setMediaItem(MusicMediaItems.create(MusicQueueEntry(item = item))); player.prepare(); player.play()
                    withTimeout(15_000) { while (player.currentPosition < 250) delay(100) }
                } finally { player.release() }
            }
            assertEquals(calls, server.requestCount)
            plugins.manager.setEnabled("Expansion", true)
            val downloads = MusicDownloadRepository(context, audio, plugins, db.musicDao())
            downloads.enqueue(listOf(item), "high", scheduleWork = false)
            downloads.runQueue { }
            val row = downloads.tasks.value.single()
            assertEquals(MusicDownloadState.Completed, row.state)
            assertArrayEquals(content, audio.downloaded(item, "high")!!.readBytes())
            plugins.manager.uninstall("Expansion")
            audio.clear()
            assertTrue(sources.resolve(item).url.startsWith("file:"))
            val restarted = MusicDownloadRepository(context, audio, plugins, db.musicDao()); restarted.start()
            assertEquals(MusicDownloadState.Completed, restarted.tasks.value.single().state)
            downloads.remove(row.key)
            assertNull(audio.downloaded(item, "high"))
            assertNotNull(db.musicDao().track(item.stableId))
        } finally { audio.cache.release(); plugins.manager.uninstall("Expansion"); db.close(); server.shutdown(); context.filesDir.deleteRecursively() }
    }
    @Test fun pausedDownloadResumesWithRangeAndNeverCompletesThePartialFile() = runBlocking {
        val context = context(); val content = wav(50); val server = server(content, throttle = true); val plugins = plugin(context, server)
        val audio = MusicAudioStore(context); val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        try {
            val item = plugins.search("Expansion", "song", 1).items.single()
            val downloads = MusicDownloadRepository(context, audio, plugins, db.musicDao())
            downloads.enqueue(listOf(item), "high", scheduleWork = false)
            val job = launch(Dispatchers.IO) { downloads.runQueue { } }
            withTimeout(10_000) { while (downloads.tasks.value.single().bytes == 0L) delay(50) }
            val key = downloads.tasks.value.single().key
            downloads.pause(key); job.join()
            assertEquals(MusicDownloadState.Paused, downloads.tasks.value.single().state)
            assertNull(audio.downloaded(item, "high"))
            downloads.resume(key, scheduleWork = false)
            downloads.runQueue { }
            assertEquals(MusicDownloadState.Completed, downloads.tasks.value.single().state)
            assertArrayEquals(content, audio.downloaded(item, "high")!!.readBytes())
            val requests = (0 until server.requestCount).map { server.takeRequest(2, TimeUnit.SECONDS)!! }
            assertTrue(requests.any { it.getHeader("Range") != null && it.getHeader("If-Range") == "\"audio-v1\"" })
        } finally { plugins.manager.uninstall("Expansion"); db.close(); server.shutdown(); context.filesDir.deleteRecursively() }
    }
    @Test fun sourceEnvironmentRestoresPluginFilesParametersPreferencesAndOnlineFavorites() = runBlocking {
        val first = context(); val second = context(); val server = server(wav())
        val plugins = plugin(first, server); val restoredPlugins = MusicPluginRepository.forLoopbackTesting(second)
        val db = Room.inMemoryDatabaseBuilder(first, TingXiaDatabase::class.java).build()
        val audio = MusicAudioStore(first); val restoredAudio = MusicAudioStore(second)
        try {
            val store = MusicCatalogStore(first); store.start()
            store.toggle(MusicCollection(MusicCollectionKind.Sheet, plugins.catalog.sheets("Expansion", null, 1).items.single()))
            plugins.manager.setSubscriptions(listOf(PluginSubscription("Saved subscription", "https://example.test/plugins.json")))
            plugins.manager.setEnabled("Expansion", false)
            val prefs = MediaPreferencesRepository(first); prefs.setPluginQuality("high")
            val downloads = MusicDownloadRepository(first, audio, plugins, db.musicDao())
            downloads.setQuality("master"); downloads.setWifiOnly(false)
            val effects = com.tingxia.app.music.audio.MusicAudioSettings(first)
            effects.setNormalize(true); effects.setProfile(com.tingxia.app.music.audio.MusicAudioProfile(true, "rock"), "bluetooth")
            val backup = MusicEnvironmentBackup(first, plugins, store, downloads, prefs, effects).export()
            val restoredStore = MusicCatalogStore(second); val restoredPrefs = MediaPreferencesRepository(second)
            val restoredDownloads = MusicDownloadRepository(second, restoredAudio, restoredPlugins, db.musicDao())
            val restoredEffects = com.tingxia.app.music.audio.MusicAudioSettings(second)
            val environment = MusicEnvironmentBackup(second, restoredPlugins, restoredStore, restoredDownloads, restoredPrefs, restoredEffects)
            environment.restore(backup); environment.restore(backup)
            assertEquals("Expansion", restoredPlugins.plugins.value!!.single().platform)
            assertFalse(restoredPlugins.plugins.value!!.single().enabled)
            assertEquals(plugins.plugins.value!!.single().meta.variables, restoredPlugins.plugins.value!!.single().meta.variables)
            assertEquals(plugins.manager.subscriptions.value, restoredPlugins.manager.subscriptions.value)
            assertEquals(store.favorites.value, restoredStore.favorites.value)
            assertEquals(effects.state.value, restoredEffects.state.value)
            assertEquals("high", restoredPrefs.pluginQuality.value)
            assertEquals("master", restoredDownloads.quality.value)
            assertFalse(restoredDownloads.wifiOnly.value)
            val mismatch = backup.replace("\"platform\":\"Expansion\"", "\"platform\":\"Incorrect\"")
            try { environment.restore(mismatch); fail("Declared platform must match restored plugin") } catch (_: IllegalStateException) { }
        } finally {
            audio.cache.release(); restoredAudio.cache.release(); plugins.manager.uninstall("Expansion"); restoredPlugins.manager.uninstall("Expansion")
            db.close(); server.shutdown(); first.filesDir.deleteRecursively(); second.filesDir.deleteRecursively()
        }
    }
    @Test fun audioTagsKeepMp3FlacAndM4aPlayableAndLeaveInvalidFilesUntouched() = runBlocking {
        val context = context()
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val bitmap = android.graphics.Bitmap.createBitmap(24, 16, android.graphics.Bitmap.Config.ARGB_8888)
        val cover = java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        try {
            for (extension in listOf("mp3", "flac", "m4a")) {
                val file = File(context.filesDir, "tagged.$extension")
                assets.open("music-tags/tone.$extension").use { input -> file.outputStream().use { input.copyTo(it) } }
                SongTags.write(file, "Tagged title", "Tagged artist", "Tagged album", cover, "[00:00.10]Tagged lyric")
                val tag = org.jaudiotagger.audio.AudioFileIO.read(file).tag
                assertEquals("Tagged title", tag.getFirst(org.jaudiotagger.tag.FieldKey.TITLE))
                assertEquals("Tagged artist", tag.getFirst(org.jaudiotagger.tag.FieldKey.ARTIST))
                assertEquals("[00:00.10]Tagged lyric", tag.getFirst(org.jaudiotagger.tag.FieldKey.LYRICS))
                assertTrue("Cover missing for $extension", tag.artworkList.isNotEmpty())
                withContext(Dispatchers.Main) {
                    val player = ExoPlayer.Builder(context).build()
                    try {
                        player.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file))); player.prepare(); player.play()
                        withTimeout(15_000) { while (player.currentPosition < 250) delay(50) }
                    } finally { player.release() }
                }
            }
            val invalid = File(context.filesDir, "invalid.mp3").apply { writeText("Not audio") }
            SongTags.write(invalid, "Title", "Artist", "Album", cover, "Lyric")
            assertEquals("Not audio", invalid.readText())
            assertFalse(context.filesDir.listFiles().orEmpty().any { ".tags." in it.name })
        } finally { context.filesDir.deleteRecursively() }
    }
    private val fixture = """
        const song = {id:'42',title:'Expansion song',artist:'An artist',album:'An album',duration:3,secret:'private'};
        const sheet = {id:'sheet',title:'An online sheet',private:{pass:'intact'}};
        module.exports = {
          platform:'Expansion',version:'1.0.0',appVersion:'>=0.6.0',cacheControl:'no-store',
          userVariables:[{key:'base',name:'Base'}],supportedSearchType:['music','sheet','album','artist','lyric'],
          search:async function(q,p,t){if(q==='slow')await require('axios').get(env.getUserVariables().base+'/slow');return {isEnd:true,data:[t==='album'?{id:'album',title:'An album'}:t==='artist'?{id:'artist',name:'An artist'}:t==='sheet'?sheet:{...song,title:q}]};},
          getRecommendSheetTags:function(){return {pinned:[{id:'calm',title:'Calm'}],data:[]};},
          getRecommendSheetsByTag:function(tag,p){if(tag.id!=='calm'&&tag.id!=='')throw Error('tag');return {isEnd:true,data:[sheet]};},
          getTopLists:function(){return [{title:'Top',data:[sheet]}];},
          getTopListDetail:function(item,p){return {isEnd:true,musicList:[song]};},
          getMusicSheetInfo:function(item,p){if(item.private.pass!=='intact')throw Error('private field lost');return {isEnd:true,musicList:[song]};},
          getAlbumInfo:function(item,p){return {isEnd:true,musicList:[song]};},
          getArtistWorks:function(item,p,t){return {isEnd:true,data:[t==='album'?{id:'album',title:'An album'}:song]};},
          importMusicSheet:function(url){return {musicList:[song],targetSheetItem:{title:'Imported'}};},
          importMusicItem:function(url){return song;},
          getMediaSource:function(item,q){if(item.secret!=='private')throw Error('song data');if(q==='standard')return {};return {url:env.getUserVariables().base+'/song.wav',headers:{'X-Music-Test':'private'}};},
          getMusicInfo:function(item){return {qualities:{high:{size:100},super:{size:200}}};},
          getLyric:function(item){return {rawLrc:'[00:01]Hello',translation:'[00:01]你好'};},
          getMusicComments:function(item,p){return {isEnd:true,data:[{id:'c1',nickName:'Listener',comment:'A comment',like:3}]};}
        };
    """.trimIndent()
}
