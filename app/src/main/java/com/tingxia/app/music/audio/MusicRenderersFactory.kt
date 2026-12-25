package com.tingxia.app.music.audio

import android.content.Context
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import com.tingxia.app.player.BookAudioEnhanceMode
import com.tingxia.app.player.BookLoudnessProcessor

/** Shared by the playback service and tests so both use the same PCM processing chain. */
@androidx.annotation.OptIn(UnstableApi::class)
class MusicRenderersFactory(
    context: Context,
    private val bookGain: () -> Float = { 1f },
    private val bookEnhanceMode: () -> BookAudioEnhanceMode = { BookAudioEnhanceMode.OFF },
    private val normalizationEnabled: () -> Boolean,
) :
    DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        .setAudioProcessorChain(
            BookAwareAudioProcessorChain(
                bookLoudness = BookLoudnessProcessor(bookGain, bookEnhanceMode),
                musicVolume = MusicVolumeProcessor(normalizationEnabled),
            ),
        )
        .build()
}

/**
 * Places [SilenceSkippingAudioProcessor] ahead of [BookLoudnessProcessor] so boosted
 * background noise never defeats silence detection, and lets [BookLoudnessProcessor]'s
 * soft-knee limiter catch any peaks introduced by [SonicAudioProcessor].
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class BookAwareAudioProcessorChain(
    private val silenceSkipping: SilenceSkippingAudioProcessor = SilenceSkippingAudioProcessor(),
    private val sonic: SonicAudioProcessor = SonicAudioProcessor(),
    bookLoudness: BookLoudnessProcessor,
    musicVolume: MusicVolumeProcessor,
) : AudioProcessorChain {
    private val processors: Array<AudioProcessor> = arrayOf(
        silenceSkipping,
        sonic,
        bookLoudness,
        musicVolume,
    )

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        sonic.setSpeed(playbackParameters.speed)
        sonic.setPitch(playbackParameters.pitch)
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
        silenceSkipping.setEnabled(skipSilenceEnabled)
        return skipSilenceEnabled
    }

    override fun getMediaDuration(playoutDuration: Long): Long =
        if (sonic.isActive) sonic.getMediaDuration(playoutDuration) else playoutDuration

    override fun getSkippedOutputFrameCount(): Long = silenceSkipping.skippedFrames
}
