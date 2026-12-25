package com.tingxia.app.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.music.audio.BookAwareAudioProcessorChain
import com.tingxia.app.music.audio.MusicVolumeProcessor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@UnstableApi
class PlaybackFixesTest {

    @Test
    fun playbackSpeedsNormalizeAndLabelSupportFineStepsWithoutFloatGlitches() {
        assertEquals(0.50f, PlaybackSpeeds.normalize(0.10f), 1e-6f)
        assertEquals(3.00f, PlaybackSpeeds.normalize(5.00f), 1e-6f)
        assertEquals(1.00f, PlaybackSpeeds.normalize(Float.NaN), 1e-6f)
        assertEquals(1.15f, PlaybackSpeeds.normalize(1.1500001f), 1e-6f)
        assertEquals(1.05f, PlaybackSpeeds.normalize(1.04f), 1e-6f)
        assertEquals(1.35f, PlaybackSpeeds.normalize(1.37f), 1e-6f)

        assertEquals("0.5x", PlaybackSpeeds.label(0.5f))
        assertEquals("1x", PlaybackSpeeds.label(1.0f))
        assertEquals("1.05x", PlaybackSpeeds.label(1.05f))
        assertEquals("1.15x", PlaybackSpeeds.label(1.1500001f))
        assertEquals("1.5x", PlaybackSpeeds.label(1.5f))
        assertEquals("2.75x", PlaybackSpeeds.label(2.75f))
        assertEquals("3x", PlaybackSpeeds.label(3.0f))
    }

    @Test
    fun resumePlan_sortsChapters_resetsMissingChapterToZero_andAdvancesCompletedNearEnd() {
        val ch2 = sampleChapter(id = 20, index = 1, durationMs = 60_000L)
        val ch1 = sampleChapter(id = 10, index = 0, durationMs = 60_000L)
        val ch3 = sampleChapter(id = 30, index = 2, durationMs = 60_000L)

        // Unsorted input still resolves startIndex in index order (matching buildQueueItems).
        val sortedPlan = createPlaybackResumePlan(
            book = sampleBook(currentChapterId = 20, positionMs = 15_000L, speed = 1.15f),
            chapters = listOf(ch3, ch1, ch2),
            defaultSpeed = 1.0f,
        )
        assertEquals(1, sortedPlan?.startIndex)
        assertEquals(15_000L, sortedPlan?.startPositionMs)
        assertEquals(1.15f, sortedPlan?.speed ?: 0f, 1e-6f)

        // Missing/deleted chapter falls back to index 0 with position reset to 0L (never deleted chapter's progress).
        val missingPlan = createPlaybackResumePlan(
            book = sampleBook(currentChapterId = 999, positionMs = 45_000L, speed = null),
            chapters = listOf(ch2, ch1),
            defaultSpeed = 1.25f,
        )
        assertEquals(0, missingPlan?.startIndex)
        assertEquals(0L, missingPlan?.startPositionMs)
        assertEquals(1.25f, missingPlan?.speed ?: 0f, 1e-6f)

        // Completed chapter near its playable end advances to the next chapter at 0L.
        val completedNearEndPlan = createPlaybackResumePlan(
            book = sampleBook(currentChapterId = 10, positionMs = 59_000L, speed = null),
            chapters = listOf(ch1.copy(completionState = 2), ch2),
            defaultSpeed = 1.0f,
        )
        assertEquals(1, completedNearEndPlan?.startIndex)
        assertEquals(0L, completedNearEndPlan?.startPositionMs)

        // Completed last chapter does not go out of bounds.
        val completedLastPlan = createPlaybackResumePlan(
            book = sampleBook(currentChapterId = 20, positionMs = 59_500L, speed = null),
            chapters = listOf(ch1, ch2.copy(completionState = 2)),
            defaultSpeed = 1.0f,
        )
        assertEquals(1, completedLastPlan?.startIndex)
        assertEquals(59_500L, completedLastPlan?.startPositionMs)

        // Short completed chapter (<= 3s) rewound to 0:00 or early progress must NOT auto-skip.
        val shortCh = sampleChapter(id = 40, index = 0, durationMs = 2_000L).copy(completionState = 2)
        val nextCh = sampleChapter(id = 41, index = 1, durationMs = 60_000L)
        val shortAtZero = createPlaybackResumePlan(
            book = sampleBook(currentChapterId = 40, positionMs = 0L, speed = null),
            chapters = listOf(shortCh, nextCh),
            defaultSpeed = 1.0f,
        )
        assertEquals(0, shortAtZero?.startIndex)
        assertEquals(0L, shortAtZero?.startPositionMs)

        val shortEarly = createPlaybackResumePlan(
            book = sampleBook(currentChapterId = 40, positionMs = 500L, speed = null),
            chapters = listOf(shortCh, nextCh),
            defaultSpeed = 1.0f,
        )
        assertEquals(0, shortEarly?.startIndex)
        assertEquals(500L, shortEarly?.startPositionMs)

        val shortNearEnd = createPlaybackResumePlan(
            book = sampleBook(currentChapterId = 40, positionMs = 1_500L, speed = null),
            chapters = listOf(shortCh, nextCh),
            defaultSpeed = 1.0f,
        )
        assertEquals(1, shortNearEnd?.startIndex)
        assertEquals(0L, shortNearEnd?.startPositionMs)
    }

    @Test
    fun progressWriter_flushWithCurrentNullWaitsForPendingWritesAndCancelCompletesAcks() = runTest {
        val saved = mutableListOf<Long>()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writer = ProgressWriter(
            scope = this,
            save = { _, _, pos ->
                delay(100)
                saved += pos
            },
            writerDispatcher = dispatcher,
        )

        writer.enqueue(1L, 2L, 4_000L)
        val barrier = async { writer.flushWithCurrent(null, null, 0L, timeoutMs = 5_000L) }
        runCurrent()
        assertFalse("flushWithCurrent(null, null) must wait for queued writes", barrier.isCompleted)
        advanceTimeBy(100)
        runCurrent()
        assertTrue(barrier.await())
        assertEquals(listOf(4_000L), saved)

        // Queued ack must complete promptly with false when cancel() is called instead of hanging until timeout.
        writer.enqueue(1L, 2L, 8_000L)
        val pendingFlush = async { writer.flushPending(timeoutMs = 10_000L) }
        val pendingCurrent = async { writer.flushWithCurrent(1L, 2L, 9_000L, timeoutMs = 10_000L) }
        runCurrent()
        writer.cancel()
        runCurrent()
        assertTrue("Pending flush must complete immediately on cancel()", pendingFlush.isCompleted)
        assertTrue("Pending flushWithCurrent must complete immediately on cancel()", pendingCurrent.isCompleted)
        assertFalse(pendingFlush.await())
        assertFalse(pendingCurrent.await())
    }

    @Test
    fun progressWriter_ignoresEnqueuesAfterCloseWithFinal() = runTest {
        val saved = mutableListOf<Long>()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writer = ProgressWriter(
            scope = this,
            save = { _, _, pos ->
                delay(20)
                saved += pos
            },
            writerDispatcher = dispatcher,
        )
        writer.enqueue(1L, 1L, 100L)
        val closing = async { writer.closeWithFinal(1L, 1L, 200L, timeoutMs = 5_000L) }
        runCurrent()
        // Enqueues arriving after closeWithFinal must never be appended after the final write.
        writer.enqueue(1L, 1L, 50L)
        advanceTimeBy(200)
        runCurrent()
        assertTrue(closing.await())
        assertEquals(listOf(100L, 200L), saved)
    }

    @Test
    fun listeningTracker_capsAbnormallyLargeSingleStep() {
        val tracker = ListeningTracker(maxStepMs = 60_000L)
        tracker.update(bookId = 7L, isPlaying = true, elapsedMs = 1_000L, wallMs = 10_000L)
        val seg = tracker.update(bookId = 7L, isPlaying = false, elapsedMs = 1_000L + 3_600_000L, wallMs = 3_610_000L)
        assertEquals(60_000L, seg?.elapsedMs)
    }

    @Test
    fun shakeDetector_rejectsSingleImpactBurstWithinMinHitInterval() {
        val detector = SleepFadeAndShakeController.ShakeDetectorState()
        // Two rapid samples 40ms apart (single table bump) must NOT trigger shake.
        assertFalse(detector.onAcceleration(18f, 0f, 0f, nowMs = 1_000L))
        assertFalse(detector.onAcceleration(18f, 0f, 0f, nowMs = 1_040L))
        assertFalse(detector.onAcceleration(18f, 0f, 0f, nowMs = 1_080L))
        // A genuine second shake peak >= MIN_HIT_INTERVAL_MS later DOES trigger.
        assertTrue(detector.onAcceleration(18f, 0f, 0f, nowMs = 1_200L))
    }

    @Test
    fun audioProcessorChain_placesSilenceSkippingBeforeBookLoudness() {
        val chain = BookAwareAudioProcessorChain(
            bookLoudness = BookLoudnessProcessor({ 1f }),
            musicVolume = MusicVolumeProcessor { false },
        )
        val processors = chain.getAudioProcessors()
        val silenceIndex = processors.indexOfFirst { it is SilenceSkippingAudioProcessor }
        val loudnessIndex = processors.indexOfFirst { it is BookLoudnessProcessor }
        assertTrue("SilenceSkippingAudioProcessor must be present", silenceIndex >= 0)
        assertTrue("BookLoudnessProcessor must be present", loudnessIndex >= 0)
        assertTrue(
            "SilenceSkippingAudioProcessor ($silenceIndex) must precede BookLoudnessProcessor ($loudnessIndex)",
            silenceIndex < loudnessIndex,
        )
    }

    @Test
    fun bookLoudnessProcessor_nightSoftPreservesStereoBalanceAndModeToggleIsSmooth() {
        var mode = BookAudioEnhanceMode.NIGHT_SOFT
        val processor = BookLoudnessProcessor({ 1.0f }, { mode })
        val fmt = AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush()

        // Feed stereo frames where L = 0.80 (above knee) and R = 0.20 (quiet):
        // Frame-locked compression must apply identical gain to L and R (so R is attenuated
        // along with L rather than recovering on the same frame).
        val frames = 1024
        val inBuf = ByteBuffer.allocate(frames * 2 * 4).order(ByteOrder.nativeOrder())
        repeat(frames) {
            inBuf.putFloat(0.80f)
            inBuf.putFloat(0.20f)
        }
        inBuf.flip()
        processor.queueInput(inBuf)
        val outBuf = processor.output
        var lastLeft = 0f
        var lastRight = 0f
        repeat(frames) {
            lastLeft = outBuf.float
            lastRight = outBuf.float
        }
        // Right channel (0.20 * 1.259 = 0.252) must be compressed down by the frame compressor (< 0.20f)
        // instead of remaining uncompressed at ~0.252f.
        assertTrue("Stereo frame compression must track peak across channels, right=$lastRight", lastRight < 0.20f)
        assertTrue("Left channel must stay capped below NIGHT_SOFT_CEILING, left=$lastLeft", lastLeft < BookLoudnessProcessor.NIGHT_SOFT_CEILING.toFloat())

        // Switching NIGHT_SOFT -> OFF mid-stream must glide smoothly without a sudden 1-sample jump.
        mode = BookAudioEnhanceMode.OFF
        val transitionIn = ByteBuffer.allocate(64 * 2 * 4).order(ByteOrder.nativeOrder())
        repeat(64) {
            transitionIn.putFloat(0.80f)
            transitionIn.putFloat(0.20f)
        }
        transitionIn.flip()
        processor.queueInput(transitionIn)
        val transitionOut = processor.output
        val firstAfterSwitchL = transitionOut.float
        val firstAfterSwitchR = transitionOut.float
        assertTrue(
            "Mode switch must not jump abruptly on the first sample: prevL=$lastLeft nextL=$firstAfterSwitchL",
            abs(firstAfterSwitchL - lastLeft) < 0.05f,
        )
        assertTrue(
            "Mode switch must not jump abruptly on the first sample: prevR=$lastRight nextR=$firstAfterSwitchR",
            abs(firstAfterSwitchR - lastRight) < 0.05f,
        )
    }

    @Test
    fun bookLoudnessProcessor_switchesModesAcrossAllEncodingsAndSettlesToBitExactBypass() {
        val encodings = listOf(
            C.ENCODING_PCM_16BIT to 2,
            C.ENCODING_PCM_24BIT to 3,
            C.ENCODING_PCM_32BIT to 4,
            C.ENCODING_PCM_FLOAT to 4,
        )
        for ((encoding, bytesPerSample) in encodings) {
            var mode = BookAudioEnhanceMode.VOCAL_CLEAR
            val processor = BookLoudnessProcessor({ 1.0f }, { mode })
            val fmt = AudioFormat(8_000, 2, encoding)
            assertEquals(fmt, processor.configure(fmt))
            processor.flush()

            // Run through VOCAL_CLEAR then NIGHT_SOFT to exercise non-trivial filter & compressor state.
            processor.queueInput(makeStereoTestBuffer(encoding, bytesPerSample, frames = 256))
            processor.output

            mode = BookAudioEnhanceMode.NIGHT_SOFT
            processor.queueInput(makeStereoTestBuffer(encoding, bytesPerSample, frames = 256))
            processor.output

            // Switch to OFF and let all smoothers settle (2.0s at 8 kHz = 16_000 frames).
            mode = BookAudioEnhanceMode.OFF
            processor.queueInput(makeStereoTestBuffer(encoding, bytesPerSample, frames = 16_000))
            processor.output

            // Once settled at unity gain in OFF, subsequent frames must pass through bit-exact.
            val verifyIn = makeStereoTestBuffer(encoding, bytesPerSample, frames = 32)
            val expectedBytes = ByteArray(verifyIn.remaining())
            verifyIn.slice().get(expectedBytes)
            processor.queueInput(verifyIn)
            val out = processor.output
            val actualBytes = ByteArray(out.remaining())
            out.get(actualBytes)
            assertTrue(
                "Encoding $encoding must return to bit-exact bypass after settling in OFF",
                expectedBytes.contentEquals(actualBytes),
            )
        }
    }

    private fun makeStereoTestBuffer(encoding: Int, bytesPerSample: Int, frames: Int): ByteBuffer {
        val buf = ByteBuffer.allocate(frames * 2 * bytesPerSample).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val left = if (i % 2 == 0) 0.75 else -0.25
            val right = if (i % 2 == 0) 0.25 else -0.50
            for (v in doubleArrayOf(left, right)) {
                when (encoding) {
                    C.ENCODING_PCM_16BIT -> buf.putShort((v * 32767.0).toInt().toShort())
                    C.ENCODING_PCM_24BIT -> {
                        val scaled = (v * 8_388_607.0).toInt()
                        buf.put((scaled and 0xFF).toByte())
                        buf.put(((scaled ushr 8) and 0xFF).toByte())
                        buf.put(((scaled ushr 16) and 0xFF).toByte())
                    }
                    C.ENCODING_PCM_32BIT -> buf.putInt((v * 2_147_483_647.0).toInt())
                    C.ENCODING_PCM_FLOAT -> buf.putFloat(v.toFloat())
                }
            }
        }
        buf.flip()
        return buf
    }

    private fun sampleBook(
        currentChapterId: Long?,
        positionMs: Long,
        speed: Float?,
    ) = Book(
        id = 1,
        title = "Test Book",
        author = null,
        coverPath = null,
        rootUri = "content://book",
        totalDurationMs = 180_000L,
        lastPlayedAt = 1L,
        currentChapterId = currentChapterId,
        currentPositionMs = positionMs,
        linearPositionMs = positionMs,
        createdAt = 1L,
        needsReauth = false,
        playbackSpeed = speed,
    )

    private fun sampleChapter(id: Long, index: Int, durationMs: Long) = Chapter(
        id = id,
        bookId = 1,
        title = "Chapter $id",
        uri = "content://chapter/$id",
        index = index,
        durationMs = durationMs,
        fileName = "$id.mp3",
    )
}
