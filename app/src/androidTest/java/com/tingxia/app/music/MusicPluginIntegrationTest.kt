package com.tingxia.app.music

import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.evaluate
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.data.repo.MediaPreferencesRepository
import com.tingxia.app.music.data.*
import com.tingxia.app.music.lyrics.MusicMetadataRepository
import com.tingxia.app.music.model.highestQualityLabel
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.playback.*
import com.tingxia.app.music.provider.*
import io.github.marckuku.listentime.core.plugin.InstallResult
import io.github.marckuku.listentime.core.plugin.PluginSubscription
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MusicPluginIntegrationTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun isolatedContext(): Context {
        val base = instrumentation.targetContext
        val root = File(base.cacheDir, "plugin-test-${UUID.randomUUID()}").apply { mkdirs() }
        return object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = root
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("${root.name}-$name", mode)
        }
    }

    private fun server(): MockWebServer = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path.orEmpty().startsWith("/search") -> MockResponse().setBody("""{"token":"opaque-value"}""")
                request.path == "/subscription.json" -> MockResponse().setBody("""{"desc":"Common platforms","plugins":[
                    {"name":"First","url":"fixture.js","version":"1.0.0"},
                    {"name":"Missing","url":"missing.js"},
                    {"name":"Second","url":"fixture2.js"},
                    {"name":"Invalid","url":"file:///private.js"}
                ]}""")
                request.path == "/invalid.json" -> MockResponse().setBody("{}")
                request.path == "/fixture.js" -> MockResponse().setBody(fixture)
                request.path == "/fixture2.js" -> MockResponse().setBody(fixture.replace("platform: 'Fixture'", "platform: 'Fixture2'"))
                request.path == "/builtin.json" -> MockResponse().setBody("""{"plugins":[{"url":"fixture.js"}]}""")
                request.path.orEmpty().startsWith("/quality.wav") -> MockResponse().setHeader("Content-Type", "audio/wav").setBody(Buffer().write(wav(30)))
                request.path == "/audio.wav" -> MockResponse().setHeader("Content-Type", "audio/wav").setBody(Buffer().write(wav()))
                request.path.orEmpty().startsWith("/hls/") -> {
                    val name = request.path!!.removePrefix("/hls/")
                    val bytes = instrumentation.context.assets.open("musicfree-hls/$name").use { it.readBytes() }
                    MockResponse().setHeader("Content-Type", if (name.endsWith("m3u8")) "application/vnd.apple.mpegurl" else "video/mp2t")
                        .setBody(Buffer().write(bytes))
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        start()
    }

    private suspend fun install(repository: MusicPluginRepository, server: MockWebServer, media: String = "/audio.wav") {
        repository.start()
        assertTrue(repository.manager.installFiles(listOf("fixture.js" to fixture)).single() is InstallResult.Installed)
        repository.manager.setVariables("Fixture", mapOf("base" to server.url("/").toString().trimEnd('/'), "media" to media))
    }

    @Test fun importedPluginSearchPersistsOpaqueDataAndPlaysWithItsOwnHeaders() = runBlocking {
        val context = isolatedContext()
        val plugins = MusicPluginRepository.forLoopbackTesting(context)
        val server = server()
        val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        try {
            install(plugins, server)
            val sources = MusicSourceRepository(plugins, MediaPreferencesRepository(context), com.tingxia.app.music.playback.MusicAudioStore(context))
            val library = MusicLibraryRepository(db, db.musicDao(), sources)
            val searchItem = library.search("fixture", 1, "plugin:Fixture").items.single()
            val item = library.qualityInfo(searchItem)
            assertEquals("母带", item.highestQualityLabel)
            assertTrue(item.pluginData!!.contains("opaque"))
            library.save(item)
            val playlist = library.createPlaylist("Fixture playlist")
            library.addToPlaylist(playlist, item)
            assertEquals(item, db.musicDao().tracks(playlist).single().item())
            val entry = MusicQueueEntry(item = item)
            val resumed = MusicQueueCodec.decode(MusicQueueCodec.encode(MusicQueueSnapshot(listOf(entry), entry.id)))
            assertEquals(item.pluginData, resumed.current.item.pluginData)
            val metadata = MusicMetadataRepository(db, db.musicDao(), MusicMetadataProvider(MusicHttp()), plugins)
            metadata.automatic(item.stableId)
            assertEquals("[00:00.00]Fixture lyrics", db.musicDao().track(item.stableId)!!.lyrics)

            // A newly created repository reads the persisted plugin index and user variables.
            val restarted = MusicPluginRepository.forLoopbackTesting(context)
            try {
                val restartedSources = MusicSourceRepository(restarted, MediaPreferencesRepository(context), com.tingxia.app.music.playback.MusicAudioStore(context))
                play(entry, restartedSources)
                val requests = (0 until server.requestCount).map { server.takeRequest(2, TimeUnit.SECONDS)!! }
                assertTrue(requests.any { it.path == "/audio.wav" && it.getHeader("X-Fixture-Token") == "opaque-value" })
                restarted.manager.setEnabled("Fixture", false)
                // The service caches complete audio, which remains playable with its source disabled.
                val requestsBeforeOfflinePlayback = server.requestCount
                play(entry, restartedSources)
                assertEquals(requestsBeforeOfflinePlayback, server.requestCount)
                restartedSources.audio.clear()
                try { restartedSources.resolve(item); fail("Disabled plugin must not play") } catch (_: MusicException) { }
                assertNotNull(db.musicDao().track(item.stableId))
            } finally { restarted.manager.uninstall("Fixture") }
        } finally { plugins.manager.uninstall("Fixture"); db.close(); server.shutdown(); context.filesDir.deleteRecursively() }
    }

    @Test fun pluginHlsUsesTheRealManifestAndPassesHeadersToSegments() = runBlocking {
        val context = isolatedContext(); val plugins = MusicPluginRepository.forLoopbackTesting(context); val server = server()
        try {
            install(plugins, server, "/hls/audio.m3u8")
            val item = plugins.search("Fixture", "fixture", 1).items.single()
            val sources = MusicSourceRepository(plugins, MediaPreferencesRepository(context), com.tingxia.app.music.playback.MusicAudioStore(context))
            play(MusicQueueEntry(item = item), sources)
            val requests = (0 until server.requestCount).map { server.takeRequest(2, TimeUnit.SECONDS)!! }
            val hls = requests.filter { it.path.orEmpty().startsWith("/hls/") }
            assertTrue(hls.any { it.path == "/hls/audio.m3u8" })
            assertTrue(hls.any { it.path.orEmpty().endsWith(".ts") })
            assertTrue(hls.all { it.getHeader("X-Fixture-Token") == "opaque-value" })
        } finally { plugins.manager.uninstall("Fixture"); server.shutdown(); context.filesDir.deleteRecursively() }
    }

    @Test fun nativeDeadlineInterruptsBusyJavascriptAndEngineRemainsUsable() = runBlocking {
        withContext(Dispatchers.Default) {
            val engine = QuickJs.create(Dispatchers.Default)
            try {
                engine.evaluationTimeoutMillis = 100
                try { withTimeout(3000) { engine.evaluate<Any?>("while (true) {}") }; fail("Script must be interrupted") }
                catch (_: QuickJsInterruptedException) { }
                engine.evaluationTimeoutMillis = 1000
                assertEquals(2, engine.evaluate<Int>("1 + 1"))
            } finally { engine.close() }
        }
    }

    @Test fun subscriptionsResolveRelativeUrlsAndContinueAfterIndividualFailures() = runBlocking {
        val context = isolatedContext(); val plugins = MusicPluginRepository.forLoopbackTesting(context); val server = server()
        try {
            plugins.start()
            plugins.manager.setSubscriptions(listOf(PluginSubscription("Fixture list", server.url("/subscription.json").toString())))
            val results = plugins.manager.updateSubscriptions()
            assertEquals(2, results.filterIsInstance<InstallResult.Installed>().size)
            assertEquals(2, results.filterIsInstance<InstallResult.Failed>().size)
            assertEquals(setOf("Fixture", "Fixture2"), plugins.plugins.value.orEmpty().map { it.platform }.toSet())
            assertTrue(plugins.manager.installLink(server.url("/invalid.json").toString()).single() is InstallResult.Failed)
        } finally {
            plugins.manager.uninstall(plugins.plugins.value.orEmpty().map { it.platform })
            server.shutdown(); context.filesDir.deleteRecursively()
        }
    }

    @Test fun builtinSubscriptionRetriesFailureAndDoesNotReinstallUserRemovedSources() = runBlocking {
        val context = isolatedContext(); val plugins = MusicPluginRepository.forLoopbackTesting(context); val server = server()
        try {
            plugins.seedBuiltinSubscription(server.url("/missing.json").toString())
            assertNotNull(plugins.builtinState.value.error)
            assertFalse(plugins.builtinState.value.installed)
            val url = server.url("/builtin.json").toString()
            coroutineScope {
                listOf(async { plugins.seedBuiltinSubscription(url, retry = true) },
                    async { plugins.seedBuiltinSubscription(url, retry = true) }).awaitAll()
            }
            assertTrue(plugins.builtinState.value.installed)
            assertNull(plugins.builtinState.value.error)
            assertEquals(1, plugins.plugins.value.orEmpty().size)
            assertEquals(1, plugins.manager.subscriptions.value.count { it.url == url })
            plugins.manager.uninstall("Fixture")
            val requests = server.requestCount
            val restarted = MusicPluginRepository.forLoopbackTesting(context)
            restarted.seedBuiltinSubscription(url, retry = true)
            assertTrue(restarted.plugins.value.orEmpty().isEmpty())
            assertEquals("Successful seeding must not override later removal", requests, server.requestCount)
        } finally {
            plugins.manager.uninstall(plugins.plugins.value.orEmpty().map { it.platform })
            server.shutdown(); context.filesDir.deleteRecursively()
        }
    }

    @Test fun qualitySwitchKeepsPausedPositionAndQueueAndFallsBackOnFailure() = runBlocking {
        val context = isolatedContext(); val plugins = MusicPluginRepository.forLoopbackTesting(context); val server = server()
        val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        val preferences = MediaPreferencesRepository(context)
        val sources = MusicSourceRepository(plugins, preferences, com.tingxia.app.music.playback.MusicAudioStore(context))
        val store = MusicPlaybackStore()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        lateinit var player: ExoPlayer
        lateinit var coordinator: MusicPlaybackCoordinator
        var playerCreated = false
        var coordinatorCreated = false
        try {
            val qualityFixture = fixture.replace("url: vars.base + vars.media,", "url: vars.base + (quality === 'master' ? '/missing.wav' : '/quality.wav?quality=' + quality),")
            plugins.start()
            assertTrue(plugins.manager.installFiles(listOf("quality.js" to qualityFixture)).single() is InstallResult.Installed)
            plugins.manager.setVariables("Fixture", mapOf("base" to server.url("/").toString().trimEnd('/')))
            val song = plugins.search("Fixture", "fixture", 1).items.single().copy(durationMs = 30_000)
            db.musicDao().insertTrack(song.entity())
            val entries = listOf("quality-first", "quality-current", "quality-last").map { MusicQueueEntry("music:$it", song) }
            withContext(Dispatchers.Main) {
                player = ExoPlayer.Builder(context).setMediaSourceFactory(MusicMediaSourceFactory(
                    DefaultMediaSourceFactory(context), store, sources::resolve, sources::resolve)).build()
                playerCreated = true
                coordinator = MusicPlaybackCoordinator(player, scope, MusicResumeRepository(db.musicDao()), store,
                    db.musicDao(), preferences::setPluginQuality) { true }
                coordinatorCreated = true
                player.setMediaItems(entries.map(MusicMediaItems::create), 1, 7_000)
                player.prepare()
                coordinator.setModes(Player.REPEAT_MODE_ALL, true)
            }
            suspend fun awaitReady() = withTimeout(45_000) {
                while (!withContext(Dispatchers.Main) { player.playbackState == Player.STATE_READY && !store.state.value.qualitySwitching }) delay(100)
            }
            awaitReady()
            val originalOrder = store.state.value.queue.map { it.id }
            withContext(Dispatchers.Main) {
                Log.i("MusicQualityValidation", "Before switch: ${store.state.value}, media=${player.currentMediaItem?.localConfiguration?.uri}, decoded=${MusicMediaItems.item(player.currentMediaItem)?.platform}")
                coordinator.switchQuality("high")
                Log.i("MusicQualityValidation", "After switch: ${store.state.value}, media=${player.currentMediaItem?.localConfiguration?.uri}")
            }
            awaitReady()
            withContext(Dispatchers.Main) {
                Log.i("MusicQualityValidation", "After ready: ${store.state.value}, media=${player.currentMediaItem?.localConfiguration?.uri}")
                assertEquals("Switch request must become the selected tier", "high", store.state.value.requestedQuality)
            }
            withTimeout(5_000) { while (preferences.pluginQuality.value != "high") delay(50) }
            withContext(Dispatchers.Main) {
                assertEquals("high", store.state.value.requestedQuality)
                assertEquals(7_000L, player.currentPosition)
                assertFalse(player.playWhenReady)
                assertEquals("music:quality-current", player.currentMediaItem?.mediaId)
                assertEquals(originalOrder, store.state.value.queue.map { it.id })
                assertTrue(player.shuffleModeEnabled)
                assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
                coordinator.switchQuality("master")
            }
            withTimeout(45_000) { while (store.state.value.qualityError == null) delay(100) }
            awaitReady()
            withContext(Dispatchers.Main) {
                assertEquals("high", store.state.value.requestedQuality)
                assertEquals(7_000L, player.currentPosition)
                assertFalse(player.playWhenReady)
                assertEquals(originalOrder, store.state.value.queue.map { it.id })
                assertNull(player.playerError)
                // A successful switch while playing also preserves transport intent and position.
                player.play()
                coordinator.switchQuality("standard")
            }
            awaitReady()
            withContext(Dispatchers.Main) {
                assertTrue(player.playWhenReady)
                assertTrue(player.currentPosition >= 7_000)
                assertEquals(originalOrder, store.state.value.queue.map { it.id })
                player.pause()
            }
            val requests = (0 until server.requestCount).map { server.takeRequest(2, TimeUnit.SECONDS)!! }
            val media = requests.filter { it.path.orEmpty().startsWith("/quality.wav") }
            assertTrue(media.any { it.path == "/quality.wav?quality=high" })
            assertTrue(media.any { it.path == "/quality.wav?quality=standard" })
            assertTrue(media.all { it.getHeader("X-Fixture-Token") == "opaque-value" })
        } finally {
            withContext(Dispatchers.Main) { if (coordinatorCreated) coordinator.release(); scope.cancel(); if (playerCreated) player.release() }
            plugins.manager.uninstall("Fixture"); db.close(); server.shutdown(); context.filesDir.deleteRecursively()
        }
    }

    /** Opt-in smoke check: external services are not dependencies of the normal test suite. */
    @Test fun externalSubscriptionImportsSearchesAndStartsPlaybackWhenRequested() = runBlocking {
        val subscription = InstrumentationRegistry.getArguments().getString("pluginSubscription")
        assumeTrue("Pass -e pluginSubscription <json-url> to check a live subscription", !subscription.isNullOrBlank())
        val context = isolatedContext()
        val plugins = MusicPluginRepository(context)
        val sources = MusicSourceRepository(plugins, MediaPreferencesRepository(context), com.tingxia.app.music.playback.MusicAudioStore(context))
        try {
            plugins.start()
            plugins.manager.setSubscriptions(listOf(PluginSubscription("Live validation", subscription!!)))
            val installed = plugins.manager.updateSubscriptions()
            Log.i("MusicPluginValidation", "Subscription results: $installed")
            val usable = plugins.plugins.value.orEmpty().filter { it.enabled && "search" in it.info.methods }
            assertTrue("Subscription must install usable plugins", usable.isNotEmpty())
            var searches = 0
            var played = false
            for (plugin in usable) {
                Log.i("MusicPluginValidation", "Plugin: ${plugin.platform} ${plugin.info.version}, methods=${plugin.info.methods}, variables=${plugin.info.variables.map { it.key }}")
                try {
                    val items = plugins.search(plugin.platform, "晴天", 1).items
                    Log.i("MusicPluginValidation", "${plugin.platform}: search returned ${items.size} songs")
                    if (items.isNotEmpty()) searches++
                    if (!played) {
                        for (item in items.take(2)) try {
                            play(MusicQueueEntry(item = item), sources, complete = false)
                            played = true
                            Log.i("MusicPluginValidation", "${plugin.platform}: playback started for ${item.title}")
                            break
                        } catch (error: Exception) {
                            Log.i("MusicPluginValidation", "${plugin.platform}: playback ${error.message}")
                        } catch (error: AssertionError) {
                            Log.i("MusicPluginValidation", "${plugin.platform}: playback ${error.message}")
                        }
                    }
                } catch (error: Exception) {
                    Log.i("MusicPluginValidation", "${plugin.platform}: search failed: ${error.cause?.message ?: error.message}")
                }
            }
            Log.i("MusicPluginValidation", "Summary: installed=${plugins.plugins.value.orEmpty().size}, usable=${usable.size}, searches=$searches, played=$played")
            assertTrue("At least one plugin must return songs", searches > 0)
            assertTrue("At least one song must start playback", played)
        } finally {
            plugins.manager.uninstall(plugins.plugins.value.orEmpty().map { it.platform })
            context.filesDir.deleteRecursively()
        }
    }

    private fun play(entry: MusicQueueEntry, sources: MusicSourceRepository, complete: Boolean = true) {
        val ready = CountDownLatch(1); val ended = CountDownLatch(1)
        val error = AtomicReference<PlaybackException?>(); val player = AtomicReference<ExoPlayer>()
        instrumentation.runOnMainSync {
            player.set(ExoPlayer.Builder(instrumentation.targetContext,
                com.tingxia.app.music.audio.MusicRenderersFactory(instrumentation.targetContext) { false })
                .setMediaSourceFactory(MusicMediaSourceFactory(DefaultMediaSourceFactory(instrumentation.targetContext),
                    MusicPlaybackStore(), sources::resolve, sources::resolve, audioStore = sources.audio))
                .build().apply {
                    addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(state: Int) {
                            if (state == Player.STATE_READY) ready.countDown()
                            if (state == Player.STATE_ENDED) ended.countDown()
                        }
                        override fun onPlayerError(failure: PlaybackException) { error.set(failure); ready.countDown(); ended.countDown() }
                    })
                    setMediaItem(MusicMediaItems.create(entry)); prepare()
                })
        }
        try {
            assertTrue("Plugin audio must become ready", ready.await(45, TimeUnit.SECONDS))
            error.get()?.let { throw AssertionError("Plugin audio failed", it) }
            instrumentation.runOnMainSync { player.get().play() }
            if (complete) {
                assertTrue("Plugin audio must play to completion", ended.await(20, TimeUnit.SECONDS))
            } else {
                ended.await(3, TimeUnit.SECONDS)
                instrumentation.runOnMainSync { assertTrue("Playback must advance", player.get().currentPosition > 0) }
            }
            error.get()?.let { throw AssertionError("Plugin audio failed", it) }
        } finally { instrumentation.runOnMainSync { player.get()?.release() } }
    }

    private fun wav(seconds: Int = 3): ByteArray {
        val size = 8000 * 2 * seconds
        return ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + size); put("WAVEfmt ".toByteArray()); putInt(16)
            putShort(1); putShort(1); putInt(8000); putInt(16000); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(size); put(ByteArray(size))
        }.array()
    }

    private val fixture = """
        const axios = require('axios');
        const crypto = require('crypto-js');
        module.exports = {
            platform: 'Fixture', version: '1.0.0', appVersion: '>=0.6.0', cacheControl: 'no-store',
            userVariables: [{key: 'base', name: 'Base URL'}, {key: 'media', name: 'Media path'}],
            search: async function(query, page) {
                const response = await axios.get(env.getUserVariables().base + '/search?q=' + query);
                if (crypto.MD5('fixture').toString().length !== 32) throw Error('crypto unavailable');
                return {isEnd: true, data: [{id: 42, title: 'Fixture song', artist: 'Fixture artist', duration: 3,
                    opaque: {token: response.data.token, untouched: [1, 2, 3]}}]};
            },
            getMediaSource: function(song, quality) {
                if (song.opaque.untouched.join(',') !== '1,2,3') throw Error('opaque data lost');
                const vars = env.getUserVariables();
                return {url: vars.base + vars.media, headers: {'X-Fixture-Token': song.opaque.token}};
            },
            getMusicInfo: function(song) { return {...song, qualities: {'128k': {size: 10}, 'flac': {size: 20}, 'master': {size: 30}}}; },
            getLyric: function(song) { return {rawLrc: '[00:00.00]Fixture lyrics'}; }
        };
    """.trimIndent()
}
