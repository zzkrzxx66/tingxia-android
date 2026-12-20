package com.tingxia.app.music.audio

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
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
        .setAudioProcessors(
            arrayOf(
                BookLoudnessProcessor(bookGain, bookEnhanceMode),
                MusicVolumeProcessor(normalizationEnabled),
            ),
        )
        .build()
}
