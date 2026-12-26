package com.tingxia.app.music

import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.audio.*
import com.tingxia.app.music.data.entity
import com.tingxia.app.music.lyrics.MusicMetadataRepository
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.*
import com.tingxia.app.music.provider.MusicHttp
import com.tingxia.app.music.provider.MusicMetadataProvider
import com.tingxia.app.music.provider.MusicPluginRepository
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DesktopLyricsIntegrationTest {
    @Test fun actualOverlayTracksLyricsHidesInForegroundAndOnScreenOffAndClosesFromItsOwnButton() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val base = instrumentation.targetContext
        assumeTrue("Grant SYSTEM_ALERT_WINDOW only on the test device to exercise actual overlay", Settings.canDrawOverlays(base))
        val root = File(base.cacheDir, "lyrics-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = root
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("${root.name}-$name", mode)
        }
        val db = Room.inMemoryDatabaseBuilder(context, TingXiaDatabase::class.java).build()
        val settings = MusicAudioSettings(context); val store = MusicPlaybackStore()
        val metadata = MusicMetadataRepository(db, db.musicDao(), MusicMetadataProvider(MusicHttp()), MusicPluginRepository(context), store)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        var controller: DesktopLyricsController? = null
        fun view(): LinearLayout? = controller?.let { owner -> owner.javaClass.getDeclaredField("view").apply { isAccessible = true }.get(owner) as? LinearLayout }
        suspend fun awaitShown(shown: Boolean) = withContext(Dispatchers.Main) { withTimeout(5000) { while ((view()?.isAttachedToWindow == true) != shown) delay(50) } }
        fun shell(command: String) { instrumentation.uiAutomation.executeShellCommand(command).use { descriptor -> java.io.FileInputStream(descriptor.fileDescriptor).use { it.readBytes() } } }
        val visible = MusicAppVisibility.visible.value
        try {
            val item = MusicItem(MusicPlatform.LOCAL, "a".repeat(64), "mp3", title = "Overlay song")
            db.musicDao().insertTrack(item.entity().copy(lyrics = "[00:00.10]First\n[00:01.00]Second\n[00:01.00]第二句", manualLyrics = true, lyricSource = "local"))
            settings.setDesktopLyrics(true)
            withContext(Dispatchers.Main) {
                MusicAppVisibility.visible.value = false
                store.update { it.copy(item = item, hasMedia = true, isPlaying = true, positionMs = 1500) }
                controller = DesktopLyricsController(context, settings, store, metadata, scope)
            }
            awaitShown(true)
            withContext(Dispatchers.Main) { val text = (view()!!.getChildAt(0) as TextView).text.toString(); assertTrue(text.contains("Second")); assertTrue(text.contains("第二句")) }
            withContext(Dispatchers.Main) { MusicAppVisibility.visible.value = true }; awaitShown(false)
            withContext(Dispatchers.Main) { MusicAppVisibility.visible.value = false }; awaitShown(true)
            shell("input keyevent 223"); awaitShown(false)
            shell("input keyevent 224"); awaitShown(true)
            withContext(Dispatchers.Main) { store.update { it.copy(positionMs = 300, isPlaying = false) } }
            delay(100)
            withContext(Dispatchers.Main) {
                val container = view()!!
                val text = (container.getChildAt(0) as TextView).text.toString()
                assertTrue(text.contains("First"))
                assertTrue(text.contains("已暂停"))
                container.getChildAt(container.childCount - 1).performClick()
            }
            awaitShown(false); assertTrue(settings.state.value.desktopLyrics)
        } finally {
            shell("input keyevent 224")
            withContext(Dispatchers.Main) { controller?.release(); MusicAppVisibility.visible.value = visible }
            scope.cancel(); db.close(); root.deleteRecursively()
        }
    }
}
