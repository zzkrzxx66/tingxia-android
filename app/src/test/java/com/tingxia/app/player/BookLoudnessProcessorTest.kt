package com.tingxia.app.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@UnstableApi
class BookLoudnessProcessorTest {

    @Test
    fun computeGainBoostsQuietTracksAndNeverAttenuatesLoudTracks() {
        // Real narrated book (-12.3 LUFS) is already above -14.0 LUFS target -> unity gain.
        assertEquals(1.0f, BookLoudnessProcessor.computeGain(-12.3), 1e-4f)
        assertEquals(1.0f, BookLoudnessProcessor.computeGain(-14.0), 1e-4f)
        assertEquals(1.0f, BookLoudnessProcessor.computeGain(null), 1e-4f)
        assertEquals(1.0f, BookLoudnessProcessor.computeGain(Double.NaN), 1e-4f)
        assertEquals(1.0f, BookLoudnessProcessor.computeGain(-99.0), 1e-4f)

        // AI TTS (-17.4 LUFS) -> +3.4 dB (~1.479x).
        val tts96 = BookLoudnessProcessor.computeGain(-17.4)
        assertEquals(1.479f, tts96, 0.01f)

        // AI TTS BGM (-19.9 LUFS) -> +5.9 dB (~1.972x).
        val tts317 = BookLoudnessProcessor.computeGain(-19.9)
        assertEquals(1.972f, tts317, 0.01f)

        // Very quiet AI TTS (-21.5 LUFS and -26.0 LUFS) -> capped at +7.5 dB (~2.371x).
        val tts314 = BookLoudnessProcessor.computeGain(-21.5)
        assertEquals(2.371f, tts314, 0.01f)
        assertEquals(2.371f, BookLoudnessProcessor.computeGain(-26.0), 0.01f)
    }

    @Test
    fun softLimiterIsLinearBelowKneeAndNeverClipsAboveCeiling() {
        assertEquals(0.0, BookLoudnessProcessor.softLimit(0.0), 1e-9)
        assertEquals(0.5, BookLoudnessProcessor.softLimit(0.5), 1e-9)
        assertEquals(-0.85, BookLoudnessProcessor.softLimit(-0.85), 1e-9)

        val peak1 = BookLoudnessProcessor.softLimit(1.5)
        val peak2 = BookLoudnessProcessor.softLimit(3.0)
        assertTrue(peak1 in 0.90..0.995)
        assertTrue(peak2 > peak1 && peak2 < 0.995)
        assertEquals(-peak1, BookLoudnessProcessor.softLimit(-1.5), 1e-9)
    }

    @Test
    fun bypassesUntouchedAtUnityGainAndBoostsCleanlyWhenActive() {
        var gain = 1.0f
        val processor = BookLoudnessProcessor(gainProvider = { gain })
        val fmt = AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush()

        // 1. Unity gain: bit-exact passthrough
        val samples = ShortArray(256) { ((it - 128) * 100).toShort() }
        val inBuf = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.nativeOrder())
        samples.forEach(inBuf::putShort)
        inBuf.flip()
        processor.queueInput(inBuf)
        val outBuf = processor.output
        for (expected in samples) {
            assertEquals(expected, outBuf.short)
        }

        // 2. Active boost (2.0x) with flush so gain starts immediately at 2.0x
        gain = 2.0f
        processor.flush()
        val testIn = shortArrayOf(4000, -4000, 20_000, -20_000)
        val inBuf2 = ByteBuffer.allocate(testIn.size * 2).order(ByteOrder.nativeOrder())
        testIn.forEach(inBuf2::putShort)
        inBuf2.flip()
        processor.queueInput(inBuf2)
        val outBuf2 = processor.output
        val s0 = outBuf2.short.toInt()
        val s1 = outBuf2.short.toInt()
        val s2 = outBuf2.short.toInt()
        val s3 = outBuf2.short.toInt()
        // 4000/32768 * 2 = 0.244 <= 0.85 -> exact 2x linear gain
        assertTrue("Expected ~8000, got $s0", abs(s0 - 8000) <= 2)
        assertTrue("Expected ~-8000, got $s1", abs(s1 + 8000) <= 2)
        // 20000/32768 * 2 = 1.22 > 0.85 -> soft-limited strictly below Short.MAX_VALUE without hard clipping
        assertTrue("Expected soft-limited positive peak, got $s2", s2 in 28_000..32_600)
        assertTrue("Expected soft-limited negative peak, got $s3", s3 in -32_600..-28_000)
    }

    @Test
    fun supports24Bit32BitAndFloatPcmWithBypassAndSoftLimit() {
        // 24-bit LE PCM: unity OFF bypass + 2.0x boost with soft-limiting
        run {
            var gain = 1.0f
            val processor = BookLoudnessProcessor({ gain }, { BookAudioEnhanceMode.OFF })
            val fmt = AudioFormat(48_000, 1, C.ENCODING_PCM_24BIT)
            assertEquals(fmt, processor.configure(fmt))
            processor.flush()

            val rawSamples = intArrayOf(1_000_000, -1_000_000, 5_500_000, -5_500_000)
            val inBuf = ByteBuffer.allocate(rawSamples.size * 3).order(ByteOrder.nativeOrder())
            rawSamples.forEach { putPcm24Le(inBuf, it) }
            inBuf.flip()
            processor.queueInput(inBuf)
            val passBuf = processor.output
            for (expected in rawSamples) {
                assertEquals("24-bit OFF unity must be bit-exact", expected, getPcm24Le(passBuf))
            }

            gain = 2.0f
            processor.flush()
            val inBuf2 = ByteBuffer.allocate(rawSamples.size * 3).order(ByteOrder.nativeOrder())
            rawSamples.forEach { putPcm24Le(inBuf2, it) }
            inBuf2.flip()
            processor.queueInput(inBuf2)
            val outBuf = processor.output
            val o0 = getPcm24Le(outBuf)
            val o1 = getPcm24Le(outBuf)
            val o2 = getPcm24Le(outBuf)
            val o3 = getPcm24Le(outBuf)
            assertTrue("Expected ~2_000_000, got $o0", abs(o0 - 2_000_000) <= 4)
            assertTrue("Expected ~-2_000_000, got $o1", abs(o1 + 2_000_000) <= 4)
            assertTrue("Expected soft-limited 24-bit peak, got $o2", o2 in 7_400_000..8_350_000)
            assertTrue("Expected soft-limited 24-bit negative peak, got $o3", o3 in -8_350_000..-7_400_000)
        }

        // 32-bit integer PCM: unity OFF bypass + 2.0x boost with soft-limiting
        run {
            var gain = 1.0f
            val processor = BookLoudnessProcessor({ gain }, { BookAudioEnhanceMode.OFF })
            val fmt = AudioFormat(48_000, 1, C.ENCODING_PCM_32BIT)
            assertEquals(fmt, processor.configure(fmt))
            processor.flush()

            val rawSamples = intArrayOf(250_000_000, -250_000_000, 1_400_000_000, -1_400_000_000)
            val inBuf = ByteBuffer.allocate(rawSamples.size * 4).order(ByteOrder.nativeOrder())
            rawSamples.forEach(inBuf::putInt)
            inBuf.flip()
            processor.queueInput(inBuf)
            val passBuf = processor.output
            for (expected in rawSamples) {
                assertEquals("32-bit OFF unity must be bit-exact", expected, passBuf.int)
            }

            gain = 2.0f
            processor.flush()
            val inBuf2 = ByteBuffer.allocate(rawSamples.size * 4).order(ByteOrder.nativeOrder())
            rawSamples.forEach(inBuf2::putInt)
            inBuf2.flip()
            processor.queueInput(inBuf2)
            val outBuf = processor.output
            val o0 = outBuf.int
            val o1 = outBuf.int
            val o2 = outBuf.int
            val o3 = outBuf.int
            assertTrue("Expected ~500_000_000, got $o0", abs(o0 - 500_000_000) <= 1024)
            assertTrue("Expected ~-500_000_000, got $o1", abs(o1 + 500_000_000) <= 1024)
            assertTrue("Expected soft-limited 32-bit peak, got $o2", o2 in 1_900_000_000..2_140_000_000)
            assertTrue("Expected soft-limited 32-bit negative peak, got $o3", o3 in -2_140_000_000..-1_900_000_000)
        }

        // 32-bit Float PCM: unity OFF bypass + 2.0x boost + non-finite sanitization
        run {
            var gain = 1.0f
            val processor = BookLoudnessProcessor({ gain }, { BookAudioEnhanceMode.OFF })
            val fmt = AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT)
            assertEquals(fmt, processor.configure(fmt))
            processor.flush()

            val passSamples = floatArrayOf(0.15f, -0.25f, 0.75f, -0.75f)
            val inBuf = ByteBuffer.allocate(passSamples.size * 4).order(ByteOrder.nativeOrder())
            passSamples.forEach(inBuf::putFloat)
            inBuf.flip()
            processor.queueInput(inBuf)
            val passBuf = processor.output
            for (expected in passSamples) {
                assertEquals(expected, passBuf.float, 0f)
            }

            gain = 2.0f
            processor.flush()
            val boostSamples = floatArrayOf(0.2f, -0.2f, 0.7f, -0.7f, Float.NaN, Float.POSITIVE_INFINITY)
            val inBuf2 = ByteBuffer.allocate(boostSamples.size * 4).order(ByteOrder.nativeOrder())
            boostSamples.forEach(inBuf2::putFloat)
            inBuf2.flip()
            processor.queueInput(inBuf2)
            val outBuf = processor.output
            assertEquals(0.4f, outBuf.float, 1e-3f)
            assertEquals(-0.4f, outBuf.float, 1e-3f)
            val posPeak = outBuf.float
            val negPeak = outBuf.float
            assertTrue("Expected soft-limited float peak, got $posPeak", posPeak in 0.90f..0.995f)
            assertTrue("Expected soft-limited float negative peak, got $negPeak", negPeak in -0.995f..-0.90f)
            assertEquals(0f, outBuf.float, 1e-6f)
            assertEquals(0f, outBuf.float, 1e-6f)
        }
    }

    @Test
    fun rejectsUnsupportedEncodingAndGuardsEmptyBuffer() {
        val processor = BookLoudnessProcessor({ 1.5f }, { BookAudioEnhanceMode.VOCAL_CLEAR })
        assertEquals(AudioFormat.NOT_SET, processor.configure(AudioFormat(48_000, 1, C.ENCODING_PCM_8BIT)))

        val fmt = AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush()
        processor.queueInput(AudioProcessor.EMPTY_BUFFER)
        assertFalse(processor.output.hasRemaining())
    }

    @Test
    fun vocalClearBoostsSpeechBandAttenuatesLowRumbleAndIsolatesChannels() {
        val sampleRate = 48_000
        val frames = 4_800 // 100 ms

        // Low-frequency rumble (30 Hz) vs speech band (1000 Hz)
        val lowOutRms = measureSineOutputRms(
            mode = BookAudioEnhanceMode.VOCAL_CLEAR,
            sampleRate = sampleRate,
            freqHz = 30.0,
            amplitude = 0.25,
            frames = frames,
        )
        val vocalOutRms = measureSineOutputRms(
            mode = BookAudioEnhanceMode.VOCAL_CLEAR,
            sampleRate = sampleRate,
            freqHz = 1_000.0,
            amplitude = 0.25,
            frames = frames,
        )
        val inputRms = 0.25 / sqrt(2.0)

        // 1 kHz should receive nearly full +3.5 dB (~1.496x) vocal lift
        assertTrue("Expected vocal band boost > 1.35x, ratio=${vocalOutRms / inputRms}", vocalOutRms / inputRms > 1.35)
        // 30 Hz rumble should be attenuated well below unity despite the +3.5 dB gain
        assertTrue("Expected 30 Hz rumble attenuation < 0.65x, ratio=${lowOutRms / inputRms}", lowOutRms / inputRms < 0.65)
        assertTrue("Vocal band must strongly dominate low rumble", vocalOutRms > lowOutRms * 2.5)

        // Stereo channel isolation: signal on left channel must not bleed into silent right channel
        val stereoProcessor = BookLoudnessProcessor({ 1.0f }, { BookAudioEnhanceMode.VOCAL_CLEAR })
        val stereoFmt = AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT)
        assertEquals(stereoFmt, stereoProcessor.configure(stereoFmt))
        stereoProcessor.flush()
        val stereoIn = ByteBuffer.allocate(512 * 2 * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until 512) {
            stereoIn.putFloat((0.3 * sin(2.0 * PI * 1_000.0 * i / sampleRate)).toFloat())
            stereoIn.putFloat(0f)
        }
        stereoIn.flip()
        stereoProcessor.queueInput(stereoIn)
        val stereoOut = stereoProcessor.output
        var maxRight = 0f
        for (i in 0 until 512) {
            stereoOut.float // left
            maxRight = maxOf(maxRight, abs(stereoOut.float))
        }
        assertEquals("Right channel must remain silent", 0f, maxRight, 1e-6f)
    }

    @Test
    fun nightSoftLiftsQuietSpeechAndCapsLoudPeaksBelowNightCeiling() {
        val processor = BookLoudnessProcessor({ 1.0f }, { BookAudioEnhanceMode.NIGHT_SOFT })
        val fmt = AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush()

        // Quiet passage (0.10): receives +2.0 dB (~1.259x) lift without compression
        val quietIn = ByteBuffer.allocate(64 * 4).order(ByteOrder.nativeOrder())
        repeat(64) { quietIn.putFloat(0.10f) }
        quietIn.flip()
        processor.queueInput(quietIn)
        val quietOut = processor.output
        val lastQuiet = FloatArray(64) { quietOut.float }.last()
        assertTrue("Expected ~0.126f quiet lift, got $lastQuiet", lastQuiet in 0.12f..0.135f)

        // Loud sudden peaks (0.95): dynamically compressed and strictly below NIGHT_SOFT_CEILING (0.72)
        val loudCount = 2_048
        val loudIn = ByteBuffer.allocate(loudCount * 4).order(ByteOrder.nativeOrder())
        repeat(loudCount) { idx ->
            loudIn.putFloat(if (idx % 2 == 0) 0.95f else -0.95f)
        }
        loudIn.flip()
        processor.queueInput(loudIn)
        val loudOut = processor.output
        val outSamples = FloatArray(loudCount) { loudOut.float }
        val maxAbs = outSamples.maxOf { abs(it) }
        val tailAbs = abs(outSamples.last())
        assertTrue(
            "NIGHT_SOFT must cap peaks below ceiling (${BookLoudnessProcessor.NIGHT_SOFT_CEILING}), got $maxAbs",
            maxAbs < BookLoudnessProcessor.NIGHT_SOFT_CEILING.toFloat(),
        )
        assertTrue("Dynamic compression should further tame sustained loud tail, got $tailAbs", tailAbs < 0.68f)
    }

    private fun measureSineOutputRms(
        mode: BookAudioEnhanceMode,
        sampleRate: Int,
        freqHz: Double,
        amplitude: Double,
        frames: Int,
    ): Double {
        val processor = BookLoudnessProcessor({ 1.0f }, { mode })
        val fmt = AudioFormat(sampleRate, 1, C.ENCODING_PCM_FLOAT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush()
        val inBuf = ByteBuffer.allocate(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            inBuf.putFloat((amplitude * sin(2.0 * PI * freqHz * i / sampleRate)).toFloat())
        }
        inBuf.flip()
        processor.queueInput(inBuf)
        val outBuf = processor.output
        val half = frames / 2
        var sumSq = 0.0
        for (i in 0 until frames) {
            val s = outBuf.float.toDouble()
            if (i >= half) sumSq += s * s
        }
        return sqrt(sumSq / (frames - half))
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
