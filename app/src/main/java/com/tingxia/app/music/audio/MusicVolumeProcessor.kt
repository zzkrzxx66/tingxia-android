package com.tingxia.app.music.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Attenuate sustained loud PCM without boosting quiet passages or altering speech playback.
 * Supports 16-bit, 24-bit LE, 32-bit integer, and 32-bit float PCM streams.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class MusicVolumeProcessor(private val enabled: () -> Boolean) : BaseAudioProcessor() {
    private var gain = 1.0
    private var target = 1.0
    private var energy = 0.0
    private var samples = 0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT,
            -> inputAudioFormat
            else -> AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Media3 polls the chain with EMPTY_BUFFER before decoded PCM is available.
        // Allocating zero bytes can return that same shared buffer; copying it into itself fails.
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        if (!enabled()) {
            gain = 1.0
            target = 1.0
            samples = 0
            energy = 0.0
            output.put(inputBuffer)
            output.flip()
            return
        }
        val samplesPerSecond = max(1, inputAudioFormat.sampleRate * inputAudioFormat.channelCount)
        val window = max(1, samplesPerSecond / 5)
        val smoothing = 1.0 - exp(-1.0 / max(1, samplesPerSecond / 10))
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> processPcm16(inputBuffer, output, window, smoothing)
            C.ENCODING_PCM_24BIT -> processPcm24(inputBuffer, output, window, smoothing)
            C.ENCODING_PCM_32BIT -> processPcm32(inputBuffer, output, window, smoothing)
            C.ENCODING_PCM_FLOAT -> processPcmFloat(inputBuffer, output, window, smoothing)
            else -> output.put(inputBuffer)
        }
        output.flip()
    }

    private fun updateGain(normalized: Double, window: Int, smoothing: Double): Double {
        energy += normalized * normalized
        samples++
        if (samples >= window) {
            val rms = sqrt(energy / samples)
            target = if (rms > TARGET_RMS) (TARGET_RMS / rms).coerceIn(MIN_GAIN, 1.0) else 1.0
            samples = 0
            energy = 0.0
        }
        gain += (target - gain) * smoothing
        return gain
    }

    private fun processPcm16(input: ByteBuffer, output: ByteBuffer, window: Int, smoothing: Double) {
        while (input.remaining() >= 2) {
            val normalized = input.short.toDouble() / PCM_16_SCALE
            val g = updateGain(normalized, window, smoothing)
            val scaled = (normalized * g * PCM_16_SCALE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            output.putShort(scaled)
        }
    }

    private fun processPcm24(input: ByteBuffer, output: ByteBuffer, window: Int, smoothing: Double) {
        while (input.remaining() >= 3) {
            val b0 = input.get().toInt() and 0xFF
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt() // sign-extended MSB (little-endian 24-bit)
            val raw = (b2 shl 16) or (b1 shl 8) or b0
            val normalized = raw.toDouble() / PCM_24_SCALE
            val g = updateGain(normalized, window, smoothing)
            val scaled = (normalized * g * PCM_24_SCALE).roundToInt()
                .coerceIn(PCM_24_MIN, PCM_24_MAX)
            output.put((scaled and 0xFF).toByte())
            output.put(((scaled ushr 8) and 0xFF).toByte())
            output.put(((scaled ushr 16) and 0xFF).toByte())
        }
    }

    private fun processPcm32(input: ByteBuffer, output: ByteBuffer, window: Int, smoothing: Double) {
        while (input.remaining() >= 4) {
            val normalized = input.int.toDouble() / PCM_32_SCALE
            val g = updateGain(normalized, window, smoothing)
            val scaled = (normalized * g * PCM_32_SCALE).roundToLong()
                .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
                .toInt()
            output.putInt(scaled)
        }
    }

    private fun processPcmFloat(input: ByteBuffer, output: ByteBuffer, window: Int, smoothing: Double) {
        while (input.remaining() >= 4) {
            val raw = input.float.toDouble()
            val normalized = if (raw.isFinite()) raw else 0.0
            val g = updateGain(normalized, window, smoothing)
            output.putFloat((normalized * g).coerceIn(-1.0, 1.0).toFloat())
        }
    }

    override fun onFlush() {
        gain = 1.0
        target = 1.0
        samples = 0
        energy = 0.0
    }

    override fun onReset() {
        gain = 1.0
        target = 1.0
        samples = 0
        energy = 0.0
    }

    companion object {
        private const val TARGET_RMS = 0.126
        private const val MIN_GAIN = 0.15
        private const val PCM_16_SCALE = 32768.0
        private const val PCM_24_SCALE = 8_388_608.0
        private const val PCM_24_MIN = -8_388_608
        private const val PCM_24_MAX = 8_388_607
        private const val PCM_32_SCALE = 2_147_483_648.0
    }
}
