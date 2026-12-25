package com.tingxia.app.ui.player

import com.tingxia.app.player.SleepTimerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FullPlayerHelpersTest {

    @Test
    fun sliderScaleTicks_areLinearlySpacedAcrossRange() {
        assertEquals(
            listOf("0.5x", "1.0x", "1.5x", "2.0x", "2.5x", "3.0x"),
            SliderScaleTicks,
        )
        assertEquals(135, snapSpeedHundredths(134.2f))
        assertEquals(140, stepSpeedHundredths(135, 1))
        assertEquals(130, stepSpeedHundredths(135, -1))
        assertEquals("1.35x", formatHundredthsSpeed(135))
        assertEquals("2.5x", formatHundredthsSpeed(250))
    }

    @Test
    fun computeScrubPosition_exitingFineScrubContinuesSmoothlyWithoutJump() {
        val width = 400f
        val duration = 100_000f
        // Start at 50% (x = 200 -> 50_000 ms), enter fine mode and drag right 80px (+5_000 ms).
        val afterFine = computeScrubPosition(
            anchorValue = 50_000f,
            anchorX = 200f,
            currentX = 280f,
            widthPx = width,
            durationMs = duration,
            fineMode = true,
        )
        assertEquals(55_000f, afterFine, 0.01f)

        // Exit fine mode at x = 280 -> re-anchor at (anchorValue = 55_000, anchorX = 280).
        // Zero horizontal movement on exit must keep 55_000f (not jump to 280/400 * 100_000 = 70_000f).
        val rightAfterExit = computeScrubPosition(
            anchorValue = afterFine,
            anchorX = 280f,
            currentX = 280f,
            widthPx = width,
            durationMs = duration,
            fineMode = false,
        )
        assertEquals(55_000f, rightAfterExit, 0.01f)

        // Continuing 20px right in normal mode advances by 20/400 * 100_000 = 5_000ms -> 60_000f.
        val continuedNormal = computeScrubPosition(
            anchorValue = afterFine,
            anchorX = 280f,
            currentX = 300f,
            widthPx = width,
            durationMs = duration,
            fineMode = false,
        )
        assertEquals(60_000f, continuedNormal, 0.01f)
    }

    @Test
    fun skipSpecLabel_distinguishesIntroOutroAndBoth() {
        assertNull(skipSpecLabel(0L, 0L))
        assertEquals("跳过片头", skipSpecLabel(15_000L, 0L))
        assertEquals("跳过片尾", skipSpecLabel(0L, 20_000L))
        assertEquals("跳过片头尾", skipSpecLabel(15_000L, 20_000L))
    }

    @Test
    fun nextQuickSleepCycleAction_usesConfiguredDurationNotCountdown() {
        assertEquals(QuickSleepCycleAction.SET_10M, nextQuickSleepCycleAction(SleepTimerMode.Off))
        assertEquals(
            QuickSleepCycleAction.SET_30M,
            nextQuickSleepCycleAction(SleepTimerMode.AfterDuration(10 * 60_000L)),
        )
        assertEquals(
            QuickSleepCycleAction.SET_EOC,
            nextQuickSleepCycleAction(SleepTimerMode.AfterDuration(30 * 60_000L)),
        )
        assertEquals(
            QuickSleepCycleAction.SET_EOC,
            nextQuickSleepCycleAction(SleepTimerMode.AfterDuration(60 * 60_000L)),
        )
        assertEquals(
            QuickSleepCycleAction.TURN_OFF,
            nextQuickSleepCycleAction(SleepTimerMode.EndOfChapter),
        )
    }

    @Test
    fun resolveExternalSpeedSync_doesNotReboundOnReleaseBeforeAsyncWriteLands() {
        // Opened at 1.0x, dragged & released at 1.5x (lastCommitted=150), source still 100.
        val onRelease = resolveExternalSpeedSync(
            shown = 150,
            sourceHundredths = 100,
            lastSyncedSource = 100,
            lastCommitted = 150,
            draggingSlider = false,
        )
        assertEquals(SpeedSyncResolution(150, 100, 150), onRelease)

        // User quickly nudges to 1.55x before async write for 1.5x lands; echo of 150 must not overwrite 155.
        val echoArrives = resolveExternalSpeedSync(
            shown = 155,
            sourceHundredths = 150,
            lastSyncedSource = 100,
            lastCommitted = 150,
            draggingSlider = false,
        )
        assertEquals(SpeedSyncResolution(155, 150, 150), echoArrives)

        // Truly external speed change while idle syncs shown & lastCommitted.
        val externalChange = resolveExternalSpeedSync(
            shown = 150,
            sourceHundredths = 125,
            lastSyncedSource = 150,
            lastCommitted = 150,
            draggingSlider = false,
        )
        assertEquals(SpeedSyncResolution(125, 125, 125), externalChange)

        // While dragging slider, incoming external change updates lastSyncedSource without yanking thumb.
        val whileDragging = resolveExternalSpeedSync(
            shown = 180,
            sourceHundredths = 125,
            lastSyncedSource = 100,
            lastCommitted = 100,
            draggingSlider = true,
        )
        assertEquals(SpeedSyncResolution(180, 125, 100), whileDragging)
    }
}
