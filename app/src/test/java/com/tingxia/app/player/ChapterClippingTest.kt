package com.tingxia.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterClippingTest {
    @Test
    fun zeroOffsets_doNotClip() {
        val clip = chapterClip(durationMs = 60_000L, skipIntroMs = 0L, skipOutroMs = 0L)

        assertEquals(0L, clip.startMs)
        assertNull(clip.endMs)
        assertNull(clip.playableDurationMs)
    }

    @Test
    fun normalOffsets_clipBothEnds() {
        val clip = chapterClip(durationMs = 60_000L, skipIntroMs = 5_000L, skipOutroMs = 10_000L)

        assertEquals(5_000L, clip.startMs)
        assertEquals(50_000L, clip.endMs)
        assertEquals(45_000L, clip.playableDurationMs)
    }

    @Test
    fun oversizedOffsets_leaveOneSecondPlayable() {
        val clip = chapterClip(durationMs = 10_000L, skipIntroMs = 300_000L, skipOutroMs = 300_000L)

        assertEquals(9_000L, clip.startMs)
        assertEquals(10_000L, clip.endMs)
        assertEquals(1_000L, clip.playableDurationMs)
    }

    @Test
    fun subSecondChapter_remainsFullyPlayable() {
        val clip = chapterClip(durationMs = 500L, skipIntroMs = 1_000L, skipOutroMs = 1_000L)

        assertEquals(0L, clip.startMs)
        assertEquals(500L, clip.endMs)
    }

    @Test
    fun unknownDuration_appliesOnlyIntroOffset() {
        val clip = chapterClip(durationMs = 0L, skipIntroMs = 5_000L, skipOutroMs = 10_000L)

        assertEquals(5_000L, clip.startMs)
        assertNull(clip.endMs)
    }

    @Test
    fun position_isClampedToPlayableDuration() {
        val clip = chapterClip(durationMs = 10_000L, skipIntroMs = 2_000L, skipOutroMs = 3_000L)

        assertEquals(0L, clampToChapterClip(-1L, clip))
        assertEquals(5_000L, clampToChapterClip(9_000L, clip))
    }

    @Test
    fun coordinateConversion_roundTripsThroughSourceFile() {
        val clip = chapterClip(durationMs = 10_000L, skipIntroMs = 2_000L, skipOutroMs = 3_000L)

        assertEquals(4_500L, clipRelativeToAbsolute(2_500L, clip))
        assertEquals(2_500L, absoluteToClipRelative(4_500L, clip, 10_000L))
    }

    @Test
    fun absolutePositionBeforeClipStart_mapsToClipStart() {
        val clip = chapterClip(durationMs = 10_000L, skipIntroMs = 2_000L, skipOutroMs = 3_000L)

        assertEquals(0L, absoluteToClipRelative(500L, clip, 10_000L))
    }

    @Test
    fun absolutePositionAfterClipEnd_mapsToClipEnd() {
        val clip = chapterClip(durationMs = 10_000L, skipIntroMs = 2_000L, skipOutroMs = 3_000L)

        assertEquals(5_000L, absoluteToClipRelative(9_500L, clip, 10_000L))
    }

    @Test
    fun unknownDuration_conversionStillMapsIntroOffset() {
        val clip = chapterClip(durationMs = 0L, skipIntroMs = 5_000L, skipOutroMs = 10_000L)

        assertEquals(0L, absoluteToClipRelative(3_000L, clip))
        assertEquals(4_000L, absoluteToClipRelative(9_000L, clip))
        assertEquals(7_500L, clipRelativeToAbsolute(2_500L, clip))
    }

    @Test
    fun embeddedChapterWindow_clipsToWindow() {
        val clip = chapterClip(
            durationMs = 600_000L, skipIntroMs = 0L, skipOutroMs = 0L,
            clipStartMs = 120_000L, clipEndMs = 300_000L,
        )

        assertEquals(120_000L, clip.startMs)
        assertEquals(300_000L, clip.endMs)
        assertEquals(180_000L, clip.playableDurationMs)
    }

    @Test
    fun embeddedWindow_combinedWithSkipOffsets() {
        val clip = chapterClip(
            durationMs = 600_000L, skipIntroMs = 10_000L, skipOutroMs = 5_000L,
            clipStartMs = 120_000L, clipEndMs = 300_000L,
        )

        assertEquals(130_000L, clip.startMs)
        assertEquals(295_000L, clip.endMs)
        assertEquals(165_000L, clip.playableDurationMs)
    }

    @Test
    fun embeddedWindow_oversizedSkips_leaveMinimumPlayable() {
        val clip = chapterClip(
            durationMs = 600_000L, skipIntroMs = 300_000L, skipOutroMs = 300_000L,
            clipStartMs = 120_000L, clipEndMs = 180_000L,
        )

        assertEquals(179_000L, clip.startMs)
        assertEquals(180_000L, clip.endMs)
        assertEquals(1_000L, clip.playableDurationMs)
    }

    @Test
    fun embeddedWindow_positionConversion_isAbsoluteToSourceFile() {
        val clip = chapterClip(
            durationMs = 600_000L, skipIntroMs = 0L, skipOutroMs = 0L,
            clipStartMs = 120_000L, clipEndMs = 300_000L,
        )

        assertEquals(150_000L, clipRelativeToAbsolute(30_000L, clip))
        assertEquals(30_000L, absoluteToClipRelative(150_000L, clip, 600_000L))
        assertEquals(180_000L, absoluteToClipRelative(999_000L, clip, 600_000L))
    }

    @Test
    fun growingIntro_keepsAbsolutePositionStable() {
        // Listener sits at 40s into the file with a 10s intro clip; raising the
        // intro to 30s must keep them at absolute 40s, not absolute 70s.
        val oldClip = chapterClip(durationMs = 60_000L, skipIntroMs = 10_000L, skipOutroMs = 0L)
        val newClip = chapterClip(durationMs = 60_000L, skipIntroMs = 30_000L, skipOutroMs = 0L)
        val absolute = clipRelativeToAbsolute(30_000L, oldClip)

        assertEquals(40_000L, absolute)
        assertEquals(10_000L, absoluteToClipRelative(absolute, newClip, 60_000L))
    }

    @Test
    fun introOnlyWithoutOutroOrWindowEnd_keepsEndOpen() {
        val clip = chapterClip(durationMs = 180_000L, skipIntroMs = 12_000L, skipOutroMs = 0L)

        assertEquals(12_000L, clip.startMs)
        assertNull("Intro-only clip must not truncate VBR or underestimated remote chapters", clip.endMs)
        assertNull(clip.playableDurationMs)
    }

    @Test
    fun embeddedOpenEndWindow_usesRelativeDurationFromWindowStart() {
        // Last m4b chapter starting at 120s with 60s relative duration and no explicit clipEndMs.
        val withOutro = chapterClip(
            durationMs = 60_000L,
            skipIntroMs = 5_000L,
            skipOutroMs = 10_000L,
            clipStartMs = 120_000L,
            clipEndMs = null,
        )
        assertEquals(125_000L, withOutro.startMs)
        assertEquals(170_000L, withOutro.endMs)
        assertEquals(45_000L, withOutro.playableDurationMs)

        val introOnly = chapterClip(
            durationMs = 60_000L,
            skipIntroMs = 5_000L,
            skipOutroMs = 0L,
            clipStartMs = 120_000L,
            clipEndMs = null,
        )
        assertEquals(125_000L, introOnly.startMs)
        assertNull(introOnly.endMs)
    }
}
