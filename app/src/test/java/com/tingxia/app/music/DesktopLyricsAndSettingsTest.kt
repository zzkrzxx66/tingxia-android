package com.tingxia.app.music

import android.view.WindowManager
import com.tingxia.app.music.audio.DESKTOP_LYRICS_PAUSE_AUTO_HIDE_MS
import com.tingxia.app.music.audio.DesktopLyricLineParts
import com.tingxia.app.music.audio.DesktopLyricsVisibilityMachine
import com.tingxia.app.music.audio.MusicAudioPreference
import com.tingxia.app.music.audio.MusicAudioProfile
import com.tingxia.app.music.audio.MusicAudioSettings
import com.tingxia.app.music.audio.clampOverlayY
import com.tingxia.app.music.audio.overlayBackgroundColor
import com.tingxia.app.music.audio.overlayFlagsForLock
import com.tingxia.app.music.audio.splitDesktopLyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLyricsAndSettingsTest {

    @Test
    fun audioSettingsRoundTripsDesktopLyricsLockAndBilingualFlags() {
        val custom = MusicAudioPreference(
            profiles = mapOf("wired" to MusicAudioProfile(enabled = true, preset = "vocal")),
            normalize = true,
            desktopLyrics = true,
            lyricSize = 22,
            desktopLyricsLocked = true,
            desktopLyricsBilingual = false,
        )
        val encoded = MusicAudioSettings.encode(custom)
        val decoded = MusicAudioSettings.decode(encoded)
        assertEquals(custom, decoded)
        assertTrue(decoded.desktopLyricsLocked)
        assertFalse(decoded.desktopLyricsBilingual)

        val defaults = MusicAudioPreference()
        val roundTrippedDefaults = MusicAudioSettings.decode(MusicAudioSettings.encode(defaults))
        assertEquals(defaults, roundTrippedDefaults)
        assertFalse(roundTrippedDefaults.desktopLyricsLocked)
        assertTrue(roundTrippedDefaults.desktopLyricsBilingual)
    }

    @Test
    fun audioSettingsLegacyJsonUsesBackwardCompatibleDefaults() {
        val legacyJson = """
            {
                "normalize": true,
                "desktopLyrics": true,
                "lyricSize": 20,
                "profiles": {
                    "speaker": {"enabled": true, "preset": "pop", "custom": [0, 0, 0, 0, 0]}
                }
            }
        """.trimIndent()
        val decoded = MusicAudioSettings.decode(legacyJson)
        assertTrue(decoded.normalize)
        assertTrue(decoded.desktopLyrics)
        assertEquals(20, decoded.lyricSize)
        assertFalse(decoded.desktopLyricsLocked)
        assertTrue(decoded.desktopLyricsBilingual)

        val emptyDecoded = MusicAudioSettings.decode("{}")
        assertFalse(emptyDecoded.desktopLyrics)
        assertEquals(18, emptyDecoded.lyricSize)
        assertFalse(emptyDecoded.desktopLyricsLocked)
        assertTrue(emptyDecoded.desktopLyricsBilingual)
    }

    @Test
    fun splitDesktopLyricLineHandlesBilingualAndSingleLineModes() {
        assertEquals(
            DesktopLyricLineParts(primary = "Second", secondary = "第二句"),
            splitDesktopLyricLine("Second\n第二句", bilingual = true),
        )
        assertEquals(
            DesktopLyricLineParts(primary = "Second", secondary = null),
            splitDesktopLyricLine("Second\n第二句", bilingual = false),
        )
        assertEquals(
            DesktopLyricLineParts(primary = "Original", secondary = "译文一 译文二"),
            splitDesktopLyricLine("\n  Original  \n\n  译文一 \n 译文二 ", bilingual = true),
        )
        assertEquals(
            DesktopLyricLineParts(primary = "Solo line", secondary = null),
            splitDesktopLyricLine("Solo line", bilingual = true),
        )
        assertEquals(
            DesktopLyricLineParts(primary = "", secondary = null),
            splitDesktopLyricLine("   \n  ", bilingual = true),
        )
        assertEquals(
            DesktopLyricLineParts(primary = "", secondary = null),
            splitDesktopLyricLine(null, bilingual = true),
        )
        val clipped = splitDesktopLyricLine("abcdef\n123456", bilingual = true, maxChars = 8)
        assertEquals("abcdef", clipped.primary)
        assertEquals("1", clipped.secondary)
    }

    @Test
    fun visibilityMachineAutoHidesAfterPauseTimeoutAndRestoresOnResume() {
        var machine = DesktopLyricsVisibilityMachine()
            .onState(enabled = true, hasMedia = true, trackId = "track-a", isPlaying = true, nowMs = 1_000L)
        assertNull(machine.pausedSinceMs)
        assertTrue(
            machine.shouldShow(
                enabled = true,
                hasMedia = true,
                appVisible = false,
                screenInteractive = true,
                canDrawOverlays = true,
                nowMs = 1_000L,
            ),
        )

        // Pause at t = 2_000 ms
        machine = machine.onState(enabled = true, hasMedia = true, trackId = "track-a", isPlaying = false, nowMs = 2_000L)
        assertEquals(2_000L, machine.pausedSinceMs)
        assertEquals(DESKTOP_LYRICS_PAUSE_AUTO_HIDE_MS, machine.remainingPauseMs(2_000L))
        assertTrue(
            machine.shouldShow(
                enabled = true,
                hasMedia = true,
                appVisible = false,
                screenInteractive = true,
                canDrawOverlays = true,
                nowMs = 16_999L,
            ),
        )
        assertEquals(1L, machine.remainingPauseMs(16_999L))

        // At 15s elapsed -> auto-hide
        assertTrue(machine.isPauseHidden(17_000L))
        assertNull(machine.remainingPauseMs(17_000L))
        assertFalse(
            machine.shouldShow(
                enabled = true,
                hasMedia = true,
                appVisible = false,
                screenInteractive = true,
                canDrawOverlays = true,
                nowMs = 17_000L,
            ),
        )

        // Repeated paused state evaluations do not reset pausedSinceMs
        machine = machine.onState(enabled = true, hasMedia = true, trackId = "track-a", isPlaying = false, nowMs = 20_000L)
        assertEquals(2_000L, machine.pausedSinceMs)
        assertFalse(
            machine.shouldShow(
                enabled = true,
                hasMedia = true,
                appVisible = false,
                screenInteractive = true,
                canDrawOverlays = true,
                nowMs = 20_000L,
            ),
        )

        // Resuming playback immediately restores overlay
        machine = machine.onState(enabled = true, hasMedia = true, trackId = "track-a", isPlaying = true, nowMs = 25_000L)
        assertNull(machine.pausedSinceMs)
        assertTrue(
            machine.shouldShow(
                enabled = true,
                hasMedia = true,
                appVisible = false,
                screenInteractive = true,
                canDrawOverlays = true,
                nowMs = 25_000L,
            ),
        )
    }

    @Test
    fun visibilityMachineTemporaryDismissRestoresOnTrackChangeResumeOrReEnable() {
        var machine = DesktopLyricsVisibilityMachine()
            .onState(enabled = true, hasMedia = true, trackId = "track-1", isPlaying = true, nowMs = 100L)
            .onTemporaryDismiss()

        // Hidden while staying on the same playing track
        machine = machine.onState(enabled = true, hasMedia = true, trackId = "track-1", isPlaying = true, nowMs = 500L)
        assertTrue(machine.sessionDismissed)
        assertFalse(
            machine.shouldShow(
                enabled = true,
                hasMedia = true,
                appVisible = false,
                screenInteractive = true,
                canDrawOverlays = true,
                nowMs = 500L,
            ),
        )

        // Track change clears temporary dismissal
        machine = machine.onState(enabled = true, hasMedia = true, trackId = "track-2", isPlaying = true, nowMs = 1_000L)
        assertFalse(machine.sessionDismissed)
        assertTrue(
            machine.shouldShow(
                enabled = true,
                hasMedia = true,
                appVisible = false,
                screenInteractive = true,
                canDrawOverlays = true,
                nowMs = 1_000L,
            ),
        )

        // Dismiss -> pause -> resume clears temporary dismissal
        machine = machine.onTemporaryDismiss()
        machine = machine.onState(enabled = true, hasMedia = true, trackId = "track-2", isPlaying = false, nowMs = 2_000L)
        assertTrue(machine.sessionDismissed)
        machine = machine.onState(enabled = true, hasMedia = true, trackId = "track-2", isPlaying = true, nowMs = 3_000L)
        assertFalse(machine.sessionDismissed)
        assertTrue(
            machine.shouldShow(
                enabled = true,
                hasMedia = true,
                appVisible = false,
                screenInteractive = true,
                canDrawOverlays = true,
                nowMs = 3_000L,
            ),
        )

        // Dismiss -> disable switch -> re-enable switch clears temporary dismissal
        machine = machine.onTemporaryDismiss()
        machine = machine.onState(enabled = false, hasMedia = true, trackId = "track-2", isPlaying = true, nowMs = 4_000L)
        assertFalse(machine.sessionDismissed)
        machine = machine.onState(enabled = true, hasMedia = true, trackId = "track-2", isPlaying = true, nowMs = 5_000L)
        assertFalse(machine.sessionDismissed)
        assertTrue(
            machine.shouldShow(
                enabled = true,
                hasMedia = true,
                appVisible = false,
                screenInteractive = true,
                canDrawOverlays = true,
                nowMs = 5_000L,
            ),
        )
    }

    @Test
    fun overlayHelpersClampVerticalBoundsAndComputeLockPresentation() {
        assertEquals(48, clampOverlayY(y = -100, screenHeightPx = 2400, minY = 48, bottomMarginPx = 200))
        assertEquals(2200, clampOverlayY(y = 2600, screenHeightPx = 2400, minY = 48, bottomMarginPx = 200))
        assertEquals(1200, clampOverlayY(y = 1200, screenHeightPx = 2400, minY = 48, bottomMarginPx = 200))
        assertEquals(48, clampOverlayY(y = 10, screenHeightPx = 100, minY = 48, bottomMarginPx = 200))

        val unlockedFlags = overlayFlagsForLock(locked = false)
        assertTrue((unlockedFlags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0)
        assertEquals(0, unlockedFlags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)

        val lockedFlags = overlayFlagsForLock(locked = true)
        assertTrue((lockedFlags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0)
        assertTrue((lockedFlags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0)

        val unlockedAlpha = (overlayBackgroundColor(locked = false) ushr 24) and 0xFF
        val lockedAlpha = (overlayBackgroundColor(locked = true) ushr 24) and 0xFF
        assertTrue(lockedAlpha < unlockedAlpha)
    }
}
