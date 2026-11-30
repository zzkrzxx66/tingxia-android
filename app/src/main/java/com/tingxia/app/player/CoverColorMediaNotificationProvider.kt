package com.tingxia.app.player

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.tingxia.app.ui.theme.CoverAccentPolicy

/**
 * Supplies standard Android media-notification background colours, including after artwork loads.
 * OEM media capsules may use these fields; their final appearance is controlled by the system.
 */
@UnstableApi
internal class CoverColorMediaNotificationProvider(
    context: Context,
    private val delegate: MediaNotification.Provider,
) : MediaNotification.Provider {
    private val appContext = context.applicationContext

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification = colorize(
        delegate.createNotification(mediaSession, customLayout, actionFactory) { updated ->
            // Media3 publishes a second notification when an uncached cover finishes loading.
            onNotificationChangedCallback.onNotificationChanged(colorize(updated))
        },
    )

    override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean =
        delegate.handleCustomCommand(session, action, extras)

    private fun colorize(source: MediaNotification): MediaNotification {
        val color = artworkColor(source.notification) ?: return source
        // Clone rather than rebuild Media3's notification: keep its media session, actions,
        // channel, intents and playback timing exactly as the provider supplied them.
        val notification = source.notification.clone().apply {
            this.color = color
            extras.putBoolean(Notification.EXTRA_COLORIZED, true)
        }
        return MediaNotification(source.notificationId, notification)
    }

    private fun artworkColor(notification: Notification): Int? {
        return try {
            // Reuse the already-loaded large icon; no second network or Coil request is needed.
            val drawable = notification.getLargeIcon()?.loadDrawable(appContext) ?: return null
            val sample = drawable.toBitmap(32, 32, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(32 * 32)
            sample.getPixels(pixels, 0, 32, 0, 0, 32, 32)
            var color = CoverAccentPolicy.pick(pixels, dark = false) ?: return null
            // Some OEM capsules retain white controls even when a background colour is supplied.
            while (ColorUtils.calculateContrast(Color.WHITE, color) < 4.5) {
                color = ColorUtils.blendARGB(color, Color.BLACK, 0.1f)
            }
            color
        } catch (_: Exception) {
            // A missing/unreadable icon must never prevent the playback notification appearing.
            null
        }
    }
}
