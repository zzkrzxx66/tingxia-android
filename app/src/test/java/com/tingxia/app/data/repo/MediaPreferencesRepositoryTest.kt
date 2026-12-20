package com.tingxia.app.data.repo

import android.content.Context
import org.robolectric.RuntimeEnvironment
import com.tingxia.app.data.model.ShelfFilter
import com.tingxia.app.data.model.ShelfSort
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MediaPreferencesRepositoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val oldSnapshot = PreferencesSnapshot(ThemeMode.SYSTEM, 1f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
    @Before fun clear() {
        context.getSharedPreferences("download_settings", 0).edit().clear().commit()
        context.getSharedPreferences("music_ui", 0).edit().clear().commit()
    }

    @Test fun existingInstallPreferencesSurviveAndOldBackupLeavesThemUntouched() = runBlocking {
        context.getSharedPreferences("download_settings", 0).edit().putBoolean("wifiOnly", true).putBoolean("saveText", false).commit()
        context.getSharedPreferences("music_ui", 0).edit().putInt("lyric_font", 26).commit()
        val prefs = MediaPreferencesRepository(context)
        prefs.restore(oldSnapshot)
        assertTrue(prefs.wifiOnly.value)
        assertFalse(prefs.saveText.value)
        assertEquals(26, prefs.lyricFontSize.value)
    }

    @Test fun restoreUpdatesLiveFlowsAndPersistsForTheNextProcess() = runBlocking {
        val prefs = MediaPreferencesRepository(context)
        prefs.restore(oldSnapshot.copy(downloadWifiOnly = true, downloadSaveText = false, musicLyricFontSize = 26))
        assertTrue(prefs.wifiOnly.value)
        assertFalse(prefs.saveText.value)
        assertEquals(26, prefs.lyricFontSize.value)
        val reopened = MediaPreferencesRepository(context)
        assertTrue(reopened.wifiOnly.value)
        assertFalse(reopened.saveText.value)
        assertEquals(26, reopened.lyricFontSize.value)
    }

    @Test fun interruptedNetworkReschedulingRemainsDetectableAfterRestart() = runBlocking {
        val prefs = MediaPreferencesRepository(context)
        prefs.setWifiOnly(true)
        val reopened = MediaPreferencesRepository(context)
        assertTrue(reopened.wifiOnly.value)
        assertFalse(reopened.appliedDownloadWifiOnly)
        reopened.markNetworkPolicyApplied(true)
        assertTrue(MediaPreferencesRepository(context).appliedDownloadWifiOnly)
    }

    @Test fun pluginQualityDefaultsToHighestTierAndPersistsExplicitSelection() = runBlocking {
        val fresh = MediaPreferencesRepository(context)
        assertEquals("master", fresh.pluginQuality.value)
        fresh.setPluginQuality("high")
        assertEquals("high", MediaPreferencesRepository(context).pluginQuality.value)
    }

    @Test fun cellularPluginQualityDefaultsToHighPersistsAndSplitsEffectiveQualityByNetwork(): Unit = runBlocking {
        val fresh = MediaPreferencesRepository(context)
        assertEquals(MediaPreferencesRepository.DEFAULT_PLUGIN_QUALITY, fresh.pluginQuality.value)
        assertEquals(MediaPreferencesRepository.DEFAULT_CELLULAR_PLUGIN_QUALITY, fresh.cellularPluginQuality.value)
        assertEquals("master", fresh.effectivePluginQuality(isMetered = false))
        assertEquals("high", fresh.effectivePluginQuality(isMetered = true))

        fresh.setPluginQuality("super")
        fresh.setCellularPluginQuality("standard")
        assertEquals("super", fresh.effectivePluginQuality(isMetered = false))
        assertEquals("standard", fresh.effectivePluginQuality(isMetered = true))

        val reopened = MediaPreferencesRepository(context)
        assertEquals("super", reopened.pluginQuality.value)
        assertEquals("standard", reopened.cellularPluginQuality.value)
        assertEquals("super", reopened.effectivePluginQuality(isMetered = false))
        assertEquals("standard", reopened.effectivePluginQuality(isMetered = true))

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { reopened.setCellularPluginQuality("invalid_tier") }
        }
        Unit
    }
}
