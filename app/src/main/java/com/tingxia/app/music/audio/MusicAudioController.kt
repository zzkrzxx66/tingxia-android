package com.tingxia.app.music.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.Equalizer
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.util.UnstableApi
import com.tingxia.app.music.playback.MusicMediaItems
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.ln

@androidx.annotation.OptIn(UnstableApi::class)
class MusicAudioController(context: Context, private val player: ExoPlayer, private val settings: MusicAudioSettings, scope: CoroutineScope) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private var equalizer: Equalizer? = null
    private var session = -1
    private val listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) { apply() }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { apply() }
    }
    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) { route(); apply() }
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) { route(); apply() }
    }
    private val job: Job
    init {
        player.addListener(listener); manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        route(); job = scope.launch { settings.state.collect { apply() } }
    }
    private fun route() {
        val devices = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        settings.output.value = when {
            devices.any { it in listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER) } -> "bluetooth"
            devices.any { it in listOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE) } -> "wired"
            else -> "speaker"
        }
    }
    private fun apply() {
        val music = MusicMediaItems.item(player.currentMediaItem) != null
        settings.normalizationActive = music && settings.state.value.normalize
        val profile = settings.profile()
        if (!music || !profile.enabled || player.audioSessionId <= 0) {
            releaseEffect(); settings.equalizerStatus.value = "idle"; return
        }
        try {
            if (session != player.audioSessionId || equalizer == null) {
                releaseEffect(); session = player.audioSessionId; equalizer = Equalizer(0, session)
            }
            val effect = equalizer ?: return
            val range = effect.bandLevelRange
            val headroom = profile.levels.maxOrNull()?.coerceAtLeast(0) ?: 0
            for (band in 0 until effect.numberOfBands.toInt()) {
                val hz = effect.getCenterFreq(band.toShort()) / 1000.0
                val closest = MusicAudioSettings.frequencies.indices.minBy { abs(ln(hz / MusicAudioSettings.frequencies[it])) }
                val level = ((profile.levels[closest] - headroom) * 100).coerceIn(range[0].toInt(), range[1].toInt())
                effect.setBandLevel(band.toShort(), level.toShort())
            }
            effect.enabled = true; settings.equalizerStatus.value = "available"
        } catch (_: Exception) { releaseEffect(); settings.equalizerStatus.value = "unavailable" }
    }
    private fun releaseEffect() { runCatching { equalizer?.release() }; equalizer = null; session = -1 }
    fun release() { job.cancel(); player.removeListener(listener); manager.unregisterAudioDeviceCallback(callback); releaseEffect(); settings.normalizationActive = false; settings.equalizerStatus.value = "idle" }
}
