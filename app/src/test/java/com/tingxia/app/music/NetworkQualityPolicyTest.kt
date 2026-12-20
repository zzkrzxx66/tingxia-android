package com.tingxia.app.music

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkInfo
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.tingxia.app.data.repo.MediaPreferencesRepository
import com.tingxia.app.music.data.MusicDao
import com.tingxia.app.music.model.MusicQuality
import com.tingxia.app.music.playback.MusicAudioStore
import com.tingxia.app.music.playback.MusicPlaybackCoordinator
import com.tingxia.app.music.playback.MusicPlaybackStore
import com.tingxia.app.music.playback.MusicResumeRepository
import com.tingxia.app.music.playback.selectNextFallbackQuality
import com.tingxia.app.music.provider.MusicPluginRepository
import com.tingxia.app.music.provider.MusicSourceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowNetworkInfo
import java.lang.reflect.Proxy

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class NetworkQualityPolicyTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Before
    fun resetPrefs() {
        app.getSharedPreferences("download_settings", 0).edit().clear().commit()
        app.getSharedPreferences("music_ui", 0).edit().clear().commit()
    }

    @Suppress("DEPRECATION")
    @Test
    fun musicSourceRepositorySelectsWifiOrCellularPreferredQualityByNetworkState() = runBlocking {
        val prefs = MediaPreferencesRepository(app)
        prefs.setPluginQuality("master")
        prefs.setCellularPluginQuality("standard")

        val sources = MusicSourceRepository(
            plugins = MusicPluginRepository(app),
            preferences = prefs,
            audio = MusicAudioStore(app),
            context = app,
        )

        val cm = app.getSystemService(ConnectivityManager::class.java)!!
        val shadowCm = shadowOf(cm)
        shadowCm.setDefaultNetworkActive(true)

        // Wi-Fi (unmetered) -> Wi-Fi preferred quality
        shadowCm.setActiveNetworkInfo(
            ShadowNetworkInfo.newInstance(
                NetworkInfo.DetailedState.CONNECTED,
                ConnectivityManager.TYPE_WIFI,
                0,
                true,
                NetworkInfo.State.CONNECTED,
            ),
        )
        assertFalse(cm.isActiveNetworkMetered)
        assertEquals("master", sources.effectivePreferredQuality())

        // Cellular (metered) -> cellular preferred quality
        shadowCm.setActiveNetworkInfo(
            ShadowNetworkInfo.newInstance(
                NetworkInfo.DetailedState.CONNECTED,
                ConnectivityManager.TYPE_MOBILE,
                0,
                true,
                NetworkInfo.State.CONNECTED,
            ),
        )
        assertTrue(cm.isActiveNetworkMetered)
        assertEquals("standard", sources.effectivePreferredQuality())
    }

    @Test
    fun musicSourceRepositoryFallsBackToUnmeteredQualityWhenContextMissingOrServiceThrows() = runBlocking {
        val prefs = MediaPreferencesRepository(app)
        prefs.setPluginQuality("hires")
        prefs.setCellularPluginQuality("low")

        val plugins = MusicPluginRepository(app)
        val audio = MusicAudioStore(app)

        // Null context safely falls back to isMetered = false (Wi-Fi tier)
        val nullContextSources = MusicSourceRepository(plugins, prefs, audio, context = null)
        assertEquals("hires", nullContextSources.effectivePreferredQuality())

        // Throwing ConnectivityManager lookup safely falls back to isMetered = false
        val throwingContext = object : ContextWrapper(app) {
            override fun getSystemService(name: String): Any? {
                if (name == Context.CONNECTIVITY_SERVICE) throw SecurityException("simulated denial")
                return super.getSystemService(name)
            }
        }
        val throwingSources = MusicSourceRepository(plugins, prefs, audio, context = throwingContext)
        assertEquals("hires", throwingSources.effectivePreferredQuality())
    }

    @Test
    fun coordinatorAutoFallbackRespectsWifiVsCellularEffectiveQuality() = runBlocking {
        val prefs = MediaPreferencesRepository(app)
        prefs.setPluginQuality("master")
        prefs.setCellularPluginQuality("high")

        var metered = false
        val dao = Proxy.newProxyInstance(MusicDao::class.java.classLoader, arrayOf(MusicDao::class.java)) { _, method, _ ->
            when (method.name) {
                "observeSummaries" -> flowOf(emptyList<com.tingxia.app.music.data.MusicTrackSummary>())
                "queue" -> null
                "putQueue", "clearQueue", "markPlayed", "recordListening" -> Unit
                else -> error("Unexpected DAO call: ${method.name}")
            }
        } as MusicDao
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val player = ExoPlayer.Builder(app)
            .setUsePlatformDiagnostics(false)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DataSource.Factory { ByteArrayDataSource(ByteArray(64)) }))
            .build()
        val coordinator = MusicPlaybackCoordinator(
            player = player,
            scope = scope,
            resume = MusicResumeRepository(dao),
            store = MusicPlaybackStore(),
            dao = dao,
            defaultQuality = { prefs.effectivePluginQuality(metered) },
            isMeteredNetwork = { metered },
        ) { true }
        try {
            val advertised = listOf(
                MusicQuality.STANDARD,
                MusicQuality.HIGH,
                MusicQuality.LOSSLESS,
                MusicQuality.HIRES,
                MusicQuality.MASTER,
            )

            // On Wi-Fi: preferred is "master", fallback steps down to "hires"
            metered = false
            assertEquals("master", coordinator.effectiveDefaultQuality())
            assertEquals(
                "hires",
                selectNextFallbackQuality(
                    failedQuality = coordinator.effectiveDefaultQuality(),
                    tried = setOf("master"),
                    preferred = coordinator.effectiveDefaultQuality(),
                    advertised = advertised,
                ),
            )

            // On cellular: preferred is "high", fallback steps down to "standard" (never up to "super"/"master")
            metered = true
            assertEquals("high", coordinator.effectiveDefaultQuality())
            assertEquals(
                "standard",
                selectNextFallbackQuality(
                    failedQuality = coordinator.effectiveDefaultQuality(),
                    tried = setOf("high"),
                    preferred = coordinator.effectiveDefaultQuality(),
                    advertised = advertised,
                ),
            )
        } finally {
            coordinator.release()
            scope.cancel()
            player.release()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
