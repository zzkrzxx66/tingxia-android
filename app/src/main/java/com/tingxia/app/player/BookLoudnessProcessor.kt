package com.tingxia.app.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.tanh

/**
 * Transparent loudness compensator and optional audiobook voice/night enhancer with a
 * C1-continuous soft-knee peak limiter.
 *
 * - Supports 16-bit, 24-bit LE, 32-bit integer, and 32-bit float PCM streams.
 * - When [enhanceModeProvider] returns [BookAudioEnhanceMode.OFF] and [gainProvider] returns
 *   `<= 1.001f` (music, Ximalaya, local books, and already-loud real-narrated chapters), this
 *   processor copies input frames untouched with zero processing.
 * - [BookAudioEnhanceMode.VOCAL_CLEAR] adds a gentle vocal boost (+3.5 dB, capped at
 *   [MAX_LINEAR_GAIN]) and a 1st-order ~110 Hz high-pass filter to reduce low-end rumble.
 * - [BookAudioEnhanceMode.NIGHT_SOFT] applies a gentle low-level lift (+2.0 dB) combined with
 *   dynamic peak compression and a lower soft-knee ceiling ([NIGHT_SOFT_KNEE], [NIGHT_SOFT_CEILING])
 *   to tame sudden loud sound effects at night.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class BookLoudnessProcessor(
    private val gainProvider: () -> Float,
    private val enhanceModeProvider: () -> BookAudioEnhanceMode = { BookAudioEnhanceMode.OFF },
) : BaseAudioProcessor() {

    private var currentGain: Double = 1.0
    private var smoothingAlpha: Double = 0.002
    private var hpAlpha: Double = 0.985
    private var hpMix: Double = 0.0
    private var nightMix: Double = 0.0
    private var modeMixAlpha: Double = 0.002
    private var channelCount: Int = 1
    private var hpPrevInput: DoubleArray = DoubleArray(2)
    private var hpPrevOutput: DoubleArray = DoubleArray(2)
    private var frameSamples: DoubleArray = DoubleArray(2)
    private var nightCompGain: Double = 1.0
    private var nightAttackAlpha: Double = 0.01
    private var nightReleaseAlpha: Double = 0.0005

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val supported = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT,
            -> true
            else -> false
        }
        if (!supported) return AudioFormat.NOT_SET
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        val framesPerSecond = sampleRate.toDouble()
        // ~50 ms exponential smoothing time constant to avoid clicks on chapter/gain transitions.
        smoothingAlpha = 1.0 - exp(-1.0 / (framesPerSecond * 0.05))
        // ~20 ms crossfade when switching enhance modes live to avoid audible filter clicks.
        modeMixAlpha = 1.0 - exp(-1.0 / (framesPerSecond * 0.02))
        // 1st-order high-pass filter at ~110 Hz per channel.
        hpAlpha = 1.0 / (1.0 + (2.0 * PI * VOCAL_HPF_HZ / sampleRate))
        hpPrevInput = DoubleArray(channelCount)
        hpPrevOutput = DoubleArray(channelCount)
        frameSamples = DoubleArray(channelCount)
        // Fast attack (~10 ms), moderate release (~180 ms) evaluated once per multi-channel frame
        // so left/right channels always receive identical compression gain.
        nightAttackAlpha = 1.0 - exp(-1.0 / (framesPerSecond * 0.01))
        nightReleaseAlpha = 1.0 - exp(-1.0 / (framesPerSecond * 0.18))
        nightCompGain = 1.0
        val mode = enhanceModeProvider()
        hpMix = if (mode == BookAudioEnhanceMode.VOCAL_CLEAR) 1.0 else 0.0
        nightMix = if (mode == BookAudioEnhanceMode.NIGHT_SOFT) 1.0 else 0.0
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val mode = enhanceModeProvider()
        val target = computeTargetGain(mode)
        val output = replaceOutputBuffer(inputBuffer.remaining())
        if (mode == BookAudioEnhanceMode.OFF &&
            target <= BYPASS_THRESHOLD &&
            currentGain <= BYPASS_THRESHOLD &&
            nightCompGain >= 1.0 - STATE_SETTLE_EPSILON &&
            hpMix <= STATE_SETTLE_EPSILON &&
            nightMix <= STATE_SETTLE_EPSILON
        ) {
            currentGain = 1.0
            nightCompGain = 1.0
            hpMix = 0.0
            nightMix = 0.0
            hpPrevInput.fill(0.0)
            hpPrevOutput.fill(0.0)
            output.put(inputBuffer)
            output.flip()
            return
        }
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> processPcm16(inputBuffer, output, mode, target)
            C.ENCODING_PCM_24BIT -> processPcm24(inputBuffer, output, mode, target)
            C.ENCODING_PCM_32BIT -> processPcm32(inputBuffer, output, mode, target)
            C.ENCODING_PCM_FLOAT -> processPcmFloat(inputBuffer, output, mode, target)
            else -> output.put(inputBuffer)
        }
        output.flip()
    }

    private fun computeTargetGain(mode: BookAudioEnhanceMode): Double {
        val base = gainProvider().toDouble().coerceIn(1.0, MAX_LINEAR_GAIN)
        return when (mode) {
            BookAudioEnhanceMode.OFF -> base
            BookAudioEnhanceMode.VOCAL_CLEAR -> (base * VOCAL_CLEAR_BOOST_LINEAR).coerceAtMost(MAX_LINEAR_GAIN)
            BookAudioEnhanceMode.NIGHT_SOFT -> (base * NIGHT_SOFT_BOOST_LINEAR).coerceAtMost(MAX_LINEAR_GAIN)
        }
    }

    /**
     * Processes one multi-channel audio frame in-place inside [frameSamples].
     * Gain smoothing, mode crossfade, and NIGHT_SOFT compression are computed per frame
     * so stereo/multi-channel imaging stays perfectly balanced.
     */
    private fun processFrame(channels: Int, mode: BookAudioEnhanceMode, target: Double) {
        currentGain += (target - currentGain) * smoothingAlpha
        val targetHpMix = if (mode == BookAudioEnhanceMode.VOCAL_CLEAR) 1.0 else 0.0
        hpMix += (targetHpMix - hpMix) * modeMixAlpha
        if (hpMix > STATE_SETTLE_EPSILON) {
            for (ch in 0 until channels) {
                val raw = frameSamples[ch]
                val filtered = hpAlpha * (hpPrevOutput[ch] + raw - hpPrevInput[ch])
                hpPrevInput[ch] = raw
                hpPrevOutput[ch] = filtered
                frameSamples[ch] = raw + (filtered - raw) * hpMix
            }
        } else {
            hpMix = 0.0
            for (ch in 0 until channels) {
                // Track the live input so enabling VOCAL_CLEAR mid-stream starts without a DC step.
                hpPrevInput[ch] = frameSamples[ch]
                hpPrevOutput[ch] = 0.0
            }
        }

        val targetNightMix = if (mode == BookAudioEnhanceMode.NIGHT_SOFT) 1.0 else 0.0
        nightMix += (targetNightMix - nightMix) * modeMixAlpha
        if (nightMix <= STATE_SETTLE_EPSILON) nightMix = 0.0

        if (mode == BookAudioEnhanceMode.NIGHT_SOFT || nightCompGain < 1.0 - STATE_SETTLE_EPSILON) {
            var framePeak = 0.0
            if (mode == BookAudioEnhanceMode.NIGHT_SOFT) {
                for (ch in 0 until channels) {
                    val level = abs(frameSamples[ch] * currentGain)
                    if (level > framePeak) framePeak = level
                }
            }
            val desiredComp = if (mode == BookAudioEnhanceMode.NIGHT_SOFT && framePeak > NIGHT_SOFT_KNEE) {
                (NIGHT_SOFT_KNEE / framePeak).coerceIn(NIGHT_SOFT_MIN_COMP_GAIN, 1.0)
            } else {
                1.0
            }
            val compAlpha = if (desiredComp < nightCompGain) nightAttackAlpha else nightReleaseAlpha
            nightCompGain += (desiredComp - nightCompGain) * compAlpha
        } else {
            nightCompGain = 1.0
        }

        val effectiveGain = currentGain * nightCompGain
        val knee = KNEE + (NIGHT_SOFT_KNEE - KNEE) * nightMix
        val ceiling = CEILING + (NIGHT_SOFT_CEILING - CEILING) * nightMix
        for (ch in 0 until channels) {
            frameSamples[ch] = softLimit(frameSamples[ch] * effectiveGain, knee, ceiling)
        }
    }

    private fun processPcm16(input: ByteBuffer, output: ByteBuffer, mode: BookAudioEnhanceMode, target: Double) {
        val channels = channelCount
        val frameBytes = channels * 2
        while (input.remaining() >= frameBytes) {
            for (ch in 0 until channels) {
                frameSamples[ch] = input.short.toDouble() / PCM_16_SCALE
            }
            processFrame(channels, mode, target)
            for (ch in 0 until channels) {
                val scaled = (frameSamples[ch] * PCM_16_SCALE).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                output.putShort(scaled)
            }
        }
    }

    private fun processPcm24(input: ByteBuffer, output: ByteBuffer, mode: BookAudioEnhanceMode, target: Double) {
        val channels = channelCount
        val frameBytes = channels * 3
        while (input.remaining() >= frameBytes) {
            for (ch in 0 until channels) {
                val b0 = input.get().toInt() and 0xFF
                val b1 = input.get().toInt() and 0xFF
                val b2 = input.get().toInt() // sign-extended MSB (little-endian 24-bit)
                val rawInt = (b2 shl 16) or (b1 shl 8) or b0
                frameSamples[ch] = rawInt.toDouble() / PCM_24_SCALE
            }
            processFrame(channels, mode, target)
            for (ch in 0 until channels) {
                val scaled = (frameSamples[ch] * PCM_24_SCALE).roundToInt()
                    .coerceIn(PCM_24_MIN, PCM_24_MAX)
                output.put((scaled and 0xFF).toByte())
                output.put(((scaled ushr 8) and 0xFF).toByte())
                output.put(((scaled ushr 16) and 0xFF).toByte())
            }
        }
    }

    private fun processPcm32(input: ByteBuffer, output: ByteBuffer, mode: BookAudioEnhanceMode, target: Double) {
        val channels = channelCount
        val frameBytes = channels * 4
        while (input.remaining() >= frameBytes) {
            for (ch in 0 until channels) {
                frameSamples[ch] = input.int.toDouble() / PCM_32_SCALE
            }
            processFrame(channels, mode, target)
            for (ch in 0 until channels) {
                val scaled = (frameSamples[ch] * PCM_32_SCALE).roundToLong()
                    .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
                    .toInt()
                output.putInt(scaled)
            }
        }
    }

    private fun processPcmFloat(input: ByteBuffer, output: ByteBuffer, mode: BookAudioEnhanceMode, target: Double) {
        val channels = channelCount
        val frameBytes = channels * 4
        while (input.remaining() >= frameBytes) {
            for (ch in 0 until channels) {
                val rawFloat = input.float.toDouble()
                frameSamples[ch] = if (rawFloat.isFinite()) rawFloat else 0.0
            }
            processFrame(channels, mode, target)
            for (ch in 0 until channels) {
                output.putFloat(frameSamples[ch].coerceIn(-1.0, 1.0).toFloat())
            }
        }
    }

    override fun onFlush() {
        val mode = enhanceModeProvider()
        currentGain = computeTargetGain(mode)
        hpMix = if (mode == BookAudioEnhanceMode.VOCAL_CLEAR) 1.0 else 0.0
        nightMix = if (mode == BookAudioEnhanceMode.NIGHT_SOFT) 1.0 else 0.0
        nightCompGain = 1.0
        hpPrevInput.fill(0.0)
        hpPrevOutput.fill(0.0)
    }

    override fun onReset() {
        currentGain = 1.0
        hpMix = 0.0
        nightMix = 0.0
        nightCompGain = 1.0
        hpPrevInput.fill(0.0)
        hpPrevOutput.fill(0.0)
    }

    companion object {
        const val TARGET_LUFS = -14.0
        const val MAX_BOOST_DB = 7.5
        val MAX_LINEAR_GAIN = 10.0.pow(MAX_BOOST_DB / 20.0)
        private const val BYPASS_THRESHOLD = 1.001
        private const val STATE_SETTLE_EPSILON = 1e-4
        private const val KNEE = 0.85
        private const val CEILING = 0.995
        private const val VOCAL_HPF_HZ = 110.0
        private val VOCAL_CLEAR_BOOST_LINEAR = 10.0.pow(3.5 / 20.0)
        private val NIGHT_SOFT_BOOST_LINEAR = 10.0.pow(2.0 / 20.0)
        internal const val NIGHT_SOFT_KNEE = 0.45
        internal const val NIGHT_SOFT_CEILING = 0.72
        private const val NIGHT_SOFT_MIN_COMP_GAIN = 0.55
        private const val PCM_16_SCALE = 32768.0
        private const val PCM_24_SCALE = 8_388_608.0
        private const val PCM_24_MIN = -8_388_608
        private const val PCM_24_MAX = 8_388_607
        private const val PCM_32_SCALE = 2_147_483_648.0

        /**
         * Computes linear gain needed to bring [loudnessLufs] up toward [TARGET_LUFS].
         * Never attenuates loud tracks (returns `1.0f` when already at or above target).
         */
        fun computeGain(loudnessLufs: Double?): Float {
            if (loudnessLufs == null || !loudnessLufs.isFinite()) return 1.0f
            if (loudnessLufs < -45.0 || loudnessLufs > 0.0) return 1.0f
            val boostDb = (TARGET_LUFS - loudnessLufs).coerceIn(0.0, MAX_BOOST_DB)
            if (boostDb <= 0.05) return 1.0f
            return 10.0.pow(boostDb / 20.0).toFloat()
        }

        /** C1-continuous soft-knee limiter: identity for |x| <= 0.85, smoothly saturates below 0.995. */
        internal fun softLimit(x: Double): Double = softLimit(x, KNEE, CEILING)

        /** C1-continuous soft-knee limiter with configurable [knee] and [ceiling]. */
        internal fun softLimit(x: Double, knee: Double, ceiling: Double): Double {
            val a = abs(x)
            if (a <= knee) return x
            val headroom = (ceiling - knee).coerceAtLeast(1e-6)
            val shaped = knee + headroom * tanh((a - knee) / headroom)
            return if (x < 0.0) -shaped else shaped
        }
    }
}
