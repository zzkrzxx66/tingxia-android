package com.tingxia.app.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.tingxia.app.music.audio.MusicVolumeProcessor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

@UnstableApi
class MusicVolumeProcessorMultiEncodingTest {

    @Test
    fun emptyBufferIsSafelyIgnoredAcrossAllEncodings() {
        val encodings = intArrayOf(
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT,
        )
        for (enabled in listOf(false, true)) {
            for (encoding in encodings) {
                val processor = MusicVolumeProcessor { enabled }
                val format = AudioFormat(48_000, 2, encoding)
                assertEquals(format, processor.configure(format))
                processor.flush()
                processor.queueInput(AudioProcessor.EMPTY_BUFFER)
                assertFalse("EMPTY_BUFFER must produce no output for encoding=$encoding", processor.output.hasRemaining())
            }
        }
    }

    @Test
    fun unsupportedEncodingReturnsNotSet() {
        val processor = MusicVolumeProcessor { true }
        assertEquals(AudioFormat.NOT_SET, processor.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_8BIT)))
    }

    @Test
    fun disabledProcessorPassesThroughAllEncodingsBitExact() {
        val encodings = listOf(
            C.ENCODING_PCM_16BIT to 2,
            C.ENCODING_PCM_24BIT to 3,
            C.ENCODING_PCM_32BIT to 4,
            C.ENCODING_PCM_FLOAT to 4,
        )
        for ((encoding, bytesPerSample) in encodings) {
            val processor = MusicVolumeProcessor { false }
            val fmt = AudioFormat(48_000, 1, encoding)
            assertEquals(fmt, processor.configure(fmt))
            processor.flush()

            val payload = ByteArray(bytesPerSample * 16) { idx -> (idx * 17 - 90).toByte() }
            val input = ByteBuffer.wrap(payload).order(ByteOrder.nativeOrder())
            processor.queueInput(input)
            val output = processor.output
            val actual = ByteArray(output.remaining())
            output.get(actual)
            assertArrayEquals("Disabled processor must be bit-exact for encoding=$encoding", payload, actual)
        }
    }

    @Test
    fun loudPcm16IsAttenuatedWhileQuietPcm16IsNotBoosted() {
        val processor = MusicVolumeProcessor { true }
        val fmt = AudioFormat(10_000, 1, C.ENCODING_PCM_16BIT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush()

        val count = 12_000 // 1.2s: 1 window (0.2s) + 10 smoothing time constants
        val loudAmp = (0.80 * 32768.0).roundToInt().toShort()
        val loudIn = ByteBuffer.allocate(count * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until count) {
            loudIn.putShort(if (i % 2 == 0) loudAmp else (-loudAmp).toShort())
        }
        loudIn.flip()
        processor.queueInput(loudIn)
        val loudOut = processor.output
        val tail = DoubleArray(1_000)
        for (i in 0 until count) {
            val sample = loudOut.short.toDouble() / 32768.0
            if (i >= count - tail.size) tail[i - (count - tail.size)] = sample
        }
        val tailRms = rms(tail)
        assertTrue("Expected attenuated 16-bit RMS near 0.126, got $tailRms", tailRms in 0.08..0.22)

        // Quiet signal must never be boosted
        processor.flush()
        val quietAmp = (0.05 * 32768.0).roundToInt().toShort()
        val quietIn = ByteBuffer.allocate(4_000 * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until 4_000) {
            quietIn.putShort(if (i % 2 == 0) quietAmp else (-quietAmp).toShort())
        }
        quietIn.flip()
        processor.queueInput(quietIn)
        val quietOut = processor.output
        for (i in 0 until 4_000) {
            val expected = if (i % 2 == 0) quietAmp.toInt() else -quietAmp.toInt()
            assertTrue("Quiet 16-bit sample must not be boosted", abs(quietOut.short.toInt() - expected) <= 1)
        }
    }

    @Test
    fun loudPcm24IsAttenuatedAndPreservesSignAndRange() {
        val processor = MusicVolumeProcessor { true }
        val fmt = AudioFormat(10_000, 1, C.ENCODING_PCM_24BIT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush()

        val count = 12_000
        val loudAmp = (0.80 * 8_388_608.0).roundToInt()
        val inBuf = ByteBuffer.allocate(count * 3).order(ByteOrder.nativeOrder())
        for (i in 0 until count) {
            putPcm24Le(inBuf, if (i % 2 == 0) loudAmp else -loudAmp)
        }
        inBuf.flip()
        processor.queueInput(inBuf)
        val outBuf = processor.output
        val tail = DoubleArray(1_000)
        for (i in 0 until count) {
            val decoded = getPcm24Le(outBuf)
            assertTrue("24-bit output out of bounds: $decoded", decoded in -8_388_608..8_388_607)
            if (i % 2 == 0) assertTrue("Expected positive sample at $i, got $decoded", decoded > 0)
            else assertTrue("Expected negative sample at $i, got $decoded", decoded < 0)
            if (i >= count - tail.size) tail[i - (count - tail.size)] = decoded.toDouble() / 8_388_608.0
        }
        val tailRms = rms(tail)
        assertTrue("Expected attenuated 24-bit RMS near 0.126, got $tailRms", tailRms in 0.08..0.22)
    }

    @Test
    fun loudPcm32IsAttenuatedAndNeverOverflows() {
        val processor = MusicVolumeProcessor { true }
        val fmt = AudioFormat(10_000, 1, C.ENCODING_PCM_32BIT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush()

        val count = 12_000
        val loudAmp = (0.85 * 2_147_483_648.0).toLong().toInt()
        val inBuf = ByteBuffer.allocate(count * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until count) {
            inBuf.putInt(if (i % 2 == 0) loudAmp else -loudAmp)
        }
        inBuf.flip()
        processor.queueInput(inBuf)
        val outBuf = processor.output
        val tail = DoubleArray(1_000)
        for (i in 0 until count) {
            val decoded = outBuf.int
            if (i % 2 == 0) assertTrue("Expected positive 32-bit sample, got $decoded", decoded > 0)
            else assertTrue("Expected negative 32-bit sample, got $decoded", decoded < 0)
            if (i >= count - tail.size) tail[i - (count - tail.size)] = decoded.toDouble() / 2_147_483_648.0
        }
        val tailRms = rms(tail)
        assertTrue("Expected attenuated 32-bit RMS near 0.126, got $tailRms", tailRms in 0.08..0.22)
    }

    @Test
    fun loudPcmFloatIsAttenuatedSanitizesNonFiniteAndResetsOnFlush() {
        val processor = MusicVolumeProcessor { true }
        val fmt = AudioFormat(10_000, 1, C.ENCODING_PCM_FLOAT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush()

        val count = 12_000
        val inBuf = ByteBuffer.allocate(count * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until count) {
            inBuf.putFloat(if (i % 2 == 0) 0.85f else -0.85f)
        }
        inBuf.flip()
        processor.queueInput(inBuf)
        val outBuf = processor.output
        val tail = DoubleArray(1_000)
        for (i in 0 until count) {
            val s = outBuf.float
            assertTrue("Float output must stay in [-1, 1], got $s", s in -1f..1f)
            if (i >= count - tail.size) tail[i - (count - tail.size)] = s.toDouble()
        }
        val tailRms = rms(tail)
        assertTrue("Expected attenuated float RMS near 0.126, got $tailRms", tailRms in 0.08..0.22)

        // Non-finite values are clamped to 0f and do not poison internal gain
        val badIn = ByteBuffer.allocate(4 * 4).order(ByteOrder.nativeOrder())
        badIn.putFloat(Float.NaN)
        badIn.putFloat(Float.POSITIVE_INFINITY)
        badIn.putFloat(Float.NEGATIVE_INFINITY)
        badIn.putFloat(0.25f)
        badIn.flip()
        processor.queueInput(badIn)
        val badOut = processor.output
        assertEquals(0f, badOut.float, 1e-6f)
        assertEquals(0f, badOut.float, 1e-6f)
        assertEquals(0f, badOut.float, 1e-6f)
        val validAfterBad = badOut.float
        assertTrue("Subsequent valid sample must remain finite and positive, got $validAfterBad", validAfterBad.isFinite() && validAfterBad > 0f)

        // Flush restores unity gain immediately
        processor.flush()
        val afterFlushIn = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder())
        afterFlushIn.putFloat(0.05f)
        afterFlushIn.flip()
        processor.queueInput(afterFlushIn)
        assertEquals(0.05f, processor.output.float, 1e-5f)
    }

    private fun rms(samples: DoubleArray): Double {
        var sumSq = 0.0
        for (s in samples) sumSq += s * s
        return sqrt(sumSq / samples.size)
    }

    private fun putPcm24Le(buffer: ByteBuffer, sample: Int) {
        buffer.put((sample and 0xFF).toByte())
        buffer.put(((sample ushr 8) and 0xFF).toByte())
        buffer.put(((sample ushr 16) and 0xFF).toByte())
    }

    private fun getPcm24Le(buffer: ByteBuffer): Int {
        val b0 = buffer.get().toInt() and 0xFF
        val b1 = buffer.get().toInt() and 0xFF
        val b2 = buffer.get().toInt()
        return (b2 shl 16) or (b1 shl 8) or b0
    }
}
