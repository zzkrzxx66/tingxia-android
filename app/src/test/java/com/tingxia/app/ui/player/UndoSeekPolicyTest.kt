package com.tingxia.app.ui.player

import com.tingxia.app.player.SeekOffsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoSeekPolicyTest {

    @Test
    fun shouldRecordUndoSeek_returnsFalseWhenNoCurrentChapter() {
        assertFalse(
            shouldRecordUndoSeek(
                currentChapterId = null,
                targetChapterId = 2L,
                currentPosMs = 10_000L,
                targetPosMs = 90_000L,
            ),
        )
    }

    @Test
    fun shouldRecordUndoSeek_recordsCrossChapterJumpsEvenWithZeroDelta() {
        assertTrue(
            shouldRecordUndoSeek(
                currentChapterId = 10L,
                targetChapterId = 11L,
                currentPosMs = 0L,
                targetPosMs = 0L,
            ),
        )
        assertTrue(
            shouldRecordUndoSeek(
                currentChapterId = 10L,
                targetChapterId = -1L,
                currentPosMs = 2_000L,
                targetPosMs = 0L,
            ),
        )
    }

    @Test
    fun shouldRecordUndoSeek_sameChapterRecordsAtOrAboveFiveSeconds() {
        assertTrue(
            shouldRecordUndoSeek(
                currentChapterId = 7L,
                targetChapterId = 7L,
                currentPosMs = 20_000L,
                targetPosMs = 20_000L + UNDO_SEEK_MIN_DELTA_MS,
            ),
        )
        assertTrue(
            shouldRecordUndoSeek(
                currentChapterId = 7L,
                targetChapterId = 7L,
                currentPosMs = 20_000L,
                targetPosMs = 20_000L - UNDO_SEEK_MIN_DELTA_MS,
            ),
        )
        assertTrue(
            shouldRecordUndoSeek(
                currentChapterId = 7L,
                targetChapterId = null,
                currentPosMs = 15_000L,
                targetPosMs = 45_000L,
            ),
        )
    }

    @Test
    fun shouldRecordUndoSeek_sameChapterIgnoresSmallSeeksUnderFiveSeconds() {
        assertFalse(
            shouldRecordUndoSeek(
                currentChapterId = 7L,
                targetChapterId = 7L,
                currentPosMs = 20_000L,
                targetPosMs = 20_000L,
            ),
        )
        assertFalse(
            shouldRecordUndoSeek(
                currentChapterId = 7L,
                targetChapterId = 7L,
                currentPosMs = 20_000L,
                targetPosMs = 20_000L + UNDO_SEEK_MIN_DELTA_MS - 1L,
            ),
        )
        assertFalse(
            shouldRecordUndoSeek(
                currentChapterId = 7L,
                targetChapterId = 7L,
                currentPosMs = 20_000L,
                targetPosMs = 20_000L - UNDO_SEEK_MIN_DELTA_MS + 1L,
            ),
        )
        assertFalse(
            shouldRecordUndoSeek(
                currentChapterId = 7L,
                targetChapterId = null,
                currentPosMs = 10_000L,
                targetPosMs = 13_500L,
            ),
        )
    }

    @Test
    fun seekOffsetsClampSeconds_enforcesBoundsAndPreservesPresets() {
        assertEquals(listOf(10, 15, 30, 45), SeekOffsets.PRESET_SECONDS)
        SeekOffsets.PRESET_SECONDS.forEach { preset ->
            assertEquals(preset, SeekOffsets.clampSeconds(preset))
        }
        assertEquals(5, SeekOffsets.clampSeconds(-30))
        assertEquals(5, SeekOffsets.clampSeconds(0))
        assertEquals(5, SeekOffsets.clampSeconds(4))
        assertEquals(5, SeekOffsets.clampSeconds(5))
        assertEquals(20, SeekOffsets.clampSeconds(20))
        assertEquals(120, SeekOffsets.clampSeconds(120))
        assertEquals(120, SeekOffsets.clampSeconds(121))
        assertEquals(120, SeekOffsets.clampSeconds(600))
    }
}
