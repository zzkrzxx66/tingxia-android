package com.tingxia.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartRewindAndSleepFadeTest {

    @Test
    fun smartRewindPolicyMatchesPauseDurationTiers() {
        // < 30s -> 0ms
        assertEquals(0L, SmartRewindPolicy.rewindMsForPauseDuration(-5_000L))
        assertEquals(0L, SmartRewindPolicy.rewindMsForPauseDuration(0L))
        assertEquals(0L, SmartRewindPolicy.rewindMsForPauseDuration(15_000L))
        assertEquals(0L, SmartRewindPolicy.rewindMsForPauseDuration(29_999L))

        // 30s ..< 5min -> 3s
        assertEquals(3_000L, SmartRewindPolicy.rewindMsForPauseDuration(30_000L))
        assertEquals(3_000L, SmartRewindPolicy.rewindMsForPauseDuration(120_000L))
        assertEquals(3_000L, SmartRewindPolicy.rewindMsForPauseDuration(299_999L))

        // 5min ..< 30min -> 5s
        assertEquals(5_000L, SmartRewindPolicy.rewindMsForPauseDuration(300_000L))
        assertEquals(5_000L, SmartRewindPolicy.rewindMsForPauseDuration(900_000L))
        assertEquals(5_000L, SmartRewindPolicy.rewindMsForPauseDuration(1_799_999L))

        // >= 30min -> 10s
        assertEquals(10_000L, SmartRewindPolicy.rewindMsForPauseDuration(1_800_000L))
        assertEquals(10_000L, SmartRewindPolicy.rewindMsForPauseDuration(7_200_000L))
    }

    @Test
    fun smartRewindTargetPositionRespectsMinPositionAndZeroClamp() {
        // Too close to chapter start (<= 2s): skip rewind
        assertNull(SmartRewindPolicy.computeRewindTargetPosition(currentPositionMs = 0L, pausedMs = 3_600_000L))
        assertNull(SmartRewindPolicy.computeRewindTargetPosition(currentPositionMs = 1_500L, pausedMs = 3_600_000L))
        assertNull(SmartRewindPolicy.computeRewindTargetPosition(currentPositionMs = 2_000L, pausedMs = 3_600_000L))

        // Short pause (< 30s): skip rewind
        assertNull(SmartRewindPolicy.computeRewindTargetPosition(currentPositionMs = 60_000L, pausedMs = 29_999L))

        // Normal tier rewinds
        assertEquals(17_000L, SmartRewindPolicy.computeRewindTargetPosition(currentPositionMs = 20_000L, pausedMs = 45_000L))
        assertEquals(15_000L, SmartRewindPolicy.computeRewindTargetPosition(currentPositionMs = 20_000L, pausedMs = 600_000L))
        assertEquals(10_000L, SmartRewindPolicy.computeRewindTargetPosition(currentPositionMs = 20_000L, pausedMs = 2_400_000L))

        // Clamp at 0ms when rewind exceeds current position
        assertEquals(0L, SmartRewindPolicy.computeRewindTargetPosition(currentPositionMs = 2_500L, pausedMs = 30_000L))
        assertEquals(0L, SmartRewindPolicy.computeRewindTargetPosition(currentPositionMs = 6_000L, pausedMs = 3_600_000L))
    }

    @Test
    fun sleepFadeVolumeFollowsMonotonicQuadraticEaseOutCurve() {
        val window = SleepFadeAndShakeController.DEFAULT_FADE_WINDOW_MS
        assertEquals(1.0f, SleepFadeAndShakeController.fadeVolume(window + 5_000L, window), 1e-6f)
        assertEquals(1.0f, SleepFadeAndShakeController.fadeVolume(window, window), 1e-6f)
        assertEquals(0.5625f, SleepFadeAndShakeController.fadeVolume(11_250L, window), 1e-5f)
        assertEquals(0.25f, SleepFadeAndShakeController.fadeVolume(7_500L, window), 1e-5f)
        assertEquals(0.0625f, SleepFadeAndShakeController.fadeVolume(3_750L, window), 1e-5f)
        assertEquals(0.0f, SleepFadeAndShakeController.fadeVolume(0L, window), 1e-6f)
        assertEquals(0.0f, SleepFadeAndShakeController.fadeVolume(-500L, window), 1e-6f)

        // Monotonically non-decreasing with remaining time
        var prev = 0f
        for (ms in 0L..window step 250L) {
            val v = SleepFadeAndShakeController.fadeVolume(ms, window)
            assertTrue("Volume must be in [0,1] and non-decreasing at $ms ms: prev=$prev cur=$v", v in prev..1f)
            prev = v
        }

        // Non-positive fadeWindow edge case
        assertEquals(1.0f, SleepFadeAndShakeController.fadeVolume(100L, 0L), 1e-6f)
        assertEquals(0.0f, SleepFadeAndShakeController.fadeVolume(0L, 0L), 1e-6f)
    }

    @Test
    fun shakeAccelerationAndDetectorStateFilterNoiseAndEnforceCooldown() {
        // Stationary gravity (~9.81 m/s^2) and gentle movement must not count as shake
        assertFalse(SleepFadeAndShakeController.isShakeAcceleration(0f, 0f, 9.81f))
        assertFalse(SleepFadeAndShakeController.isShakeAcceleration(1.2f, -1.5f, 9.6f))
        assertFalse(SleepFadeAndShakeController.isShakeAcceleration(Float.NaN, 0f, 0f))
        assertFalse(SleepFadeAndShakeController.isShakeAcceleration(Float.POSITIVE_INFINITY, 0f, 0f))

        // Deliberate shake (> 16.5 m/s^2 magnitude) or sharp drop (net > 7.0 m/s^2)
        assertTrue(SleepFadeAndShakeController.isShakeAcceleration(18.0f, 0f, 0f))
        assertTrue(SleepFadeAndShakeController.isShakeAcceleration(0f, 0f, 1.5f))

        val detector = SleepFadeAndShakeController.ShakeDetectorState()

        // Single shake hit does not trigger
        assertFalse(detector.onAcceleration(18f, 0f, 0f, nowMs = 1_000L))
        // Second hit outside HIT_WINDOW_MS (800ms) starts a fresh count instead of triggering
        assertFalse(detector.onAcceleration(18f, 0f, 0f, nowMs = 2_000L))
        // Second consecutive hit within window triggers
        assertTrue(detector.onAcceleration(18f, 0f, 0f, nowMs = 2_300L))

        // Hits during COOLDOWN_MS (2000ms) are suppressed
        assertFalse(detector.onAcceleration(19f, 0f, 0f, nowMs = 2_600L))
        assertFalse(detector.onAcceleration(19f, 0f, 0f, nowMs = 4_000L))

        // After cooldown expires (>= 4_300ms), requires 2 fresh hits again
        assertFalse(detector.onAcceleration(19f, 0f, 0f, nowMs = 4_500L))
        // reset() clears pending hit so the next single hit does not trigger
        detector.reset()
        assertFalse(detector.onAcceleration(19f, 0f, 0f, nowMs = 4_700L))
        assertTrue(detector.onAcceleration(19f, 0f, 0f, nowMs = 5_000L))
    }

    @Test
    fun sleepTimerScopeEnhanceModeAndSeekOffsetsRoundTripSafely() {
        assertNotEquals(SleepTimerScope.BOOKS, SleepTimerScope.MUSIC)
        assertEquals("books", SleepTimerScope.BOOKS.key)
        assertEquals("music", SleepTimerScope.MUSIC.key)
        assertEquals(SleepTimerScope.BOOKS, SleepTimerScope.fromKey("books"))
        assertEquals(SleepTimerScope.MUSIC, SleepTimerScope.fromKey("music"))
        assertEquals(SleepTimerScope.BOOKS, SleepTimerScope.fromKey(null))
        assertEquals(SleepTimerScope.BOOKS, SleepTimerScope.fromKey("unexpected"))

        assertEquals(BookAudioEnhanceMode.OFF, BookAudioEnhanceMode.fromKey("off"))
        assertEquals(BookAudioEnhanceMode.VOCAL_CLEAR, BookAudioEnhanceMode.fromKey("vocal_clear"))
        assertEquals(BookAudioEnhanceMode.NIGHT_SOFT, BookAudioEnhanceMode.fromKey("night_soft"))
        assertEquals(BookAudioEnhanceMode.OFF, BookAudioEnhanceMode.fromKey(null))
        assertEquals(BookAudioEnhanceMode.OFF, BookAudioEnhanceMode.fromKey("unknown"))

        for (preset in SeekOffsets.PRESET_SECONDS) {
            assertEquals(preset, SeekOffsets.clampSeconds(preset))
        }
        assertEquals(5, SeekOffsets.clampSeconds(1))
        assertEquals(120, SeekOffsets.clampSeconds(300))
    }
}
