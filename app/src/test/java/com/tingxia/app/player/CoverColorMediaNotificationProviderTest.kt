package com.tingxia.app.player

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Parcelable
import androidx.core.app.NotificationCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.IconCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.annotation.SQLiteMode

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class CoverColorMediaNotificationProviderTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private lateinit var defaultProvider: DefaultMediaNotificationProvider
    private lateinit var provider: CoverColorMediaNotificationProvider
    private var artwork: ListenableFuture<Bitmap>? = null
    private val updates = mutableListOf<MediaNotification>()

    @Before
    fun setUp() {
        player = ExoPlayer.Builder(context).setUsePlatformDiagnostics(false).build()
        player.setMediaItems(List(3) { index ->
            MediaItem.Builder().setMediaId("chapter-$index").setUri("file:///chapter-$index.mp3")
                .setMediaMetadata(MediaMetadata.Builder().setTitle("Chapter $index").setArtist("Author").build())
                .build()
        }, 1, 12_000)
        val loader = object : BitmapLoader {
            override fun supportsMimeType(mimeType: String) = true
            override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = error("unused")
            override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = error("unused")
            override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? = artwork
        }
        val openPlayer = PendingIntent.getActivity(context, 0,
            Intent(context, com.tingxia.app.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(context, player).setBitmapLoader(loader)
            .setSessionActivity(openPlayer).build()
        defaultProvider = DefaultMediaNotificationProvider.Builder(context)
            .setChannelId("cover-colors").setChannelName(android.R.string.untitled).build()
        provider = CoverColorMediaNotificationProvider(context, defaultProvider)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        if (::session.isInitialized) session.release()
        if (::player.isInitialized) player.release()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun cachedCoverAddsColorWithoutLosingMediaControlsOrMutatingOriginal() {
        artwork = Futures.immediateFuture(bitmap(Color.RED))
        val original = defaultProvider.createNotification(session, ImmutableList.of(), actions) {}
        val result = create()
        assertRed(result.notification.color)
        assertTrue(result.notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertEquals(Color.TRANSPARENT, original.notification.color)
        assertFalse(original.notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertEquals(original.notificationId, result.notificationId)
        assertEquals(original.notification.channelId, result.notification.channelId)
        assertEquals(original.notification.contentIntent, result.notification.contentIntent)
        assertEquals(original.notification.deleteIntent, result.notification.deleteIntent)
        assertEquals(original.notification.flags, result.notification.flags)
        assertEquals(original.notification.`when`, result.notification.`when`)
        for (key in listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_TEMPLATE)) {
            assertEquals(original.notification.extras.getString(key), result.notification.extras.getString(key))
        }
        @Suppress("DEPRECATION")
        val originalToken = original.notification.extras.getParcelable<Parcelable>(Notification.EXTRA_MEDIA_SESSION)
        assertNotNull(originalToken)
        @Suppress("DEPRECATION")
        val resultToken = result.notification.extras.getParcelable<Parcelable>(Notification.EXTRA_MEDIA_SESSION)
        assertEquals(originalToken, resultToken)
        assertEquals(3, result.notification.actions.size)
        assertEquals(original.notification.actions.map { it.actionIntent }, result.notification.actions.map { it.actionIntent })
        assertArrayEquals(original.notification.extras.getIntArray(Notification.EXTRA_COMPACT_ACTIONS),
            result.notification.extras.getIntArray(Notification.EXTRA_COMPACT_ACTIONS))
        assertNotNull(result.notification.getLargeIcon())
    }

    @Test
    fun asynchronouslyLoadedArtworkUpdatesThePublishedNotificationColor() {
        val pending = SettableFuture.create<Bitmap>()
        artwork = pending
        val initial = create()
        assertFalse(initial.notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        pending.set(bitmap(Color.RED))
        shadowOf(Looper.getMainLooper()).idle()
        val loaded = updates.single()
        assertEquals(initial.notificationId, loaded.notificationId)
        assertRed(loaded.notification.color)
        assertTrue(loaded.notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertEquals(initial.notification.actions.map { it.actionIntent }, loaded.notification.actions.map { it.actionIntent })
    }

    @Test
    fun oldPendingCoverCannotOverwriteNewCoverAndMissingCoverDoesNotReuseOldColor() {
        val old = SettableFuture.create<Bitmap>()
        artwork = old
        create()
        artwork = Futures.immediateFuture(bitmap(Color.BLUE))
        val current = create()
        assertTrue(Color.blue(current.notification.color) > Color.red(current.notification.color))
        old.set(bitmap(Color.RED))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(updates.isEmpty())
        artwork = null
        val missing = create()
        assertEquals(Color.TRANSPARENT, missing.notification.color)
        assertFalse(missing.notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
    }

    @Test
    fun brightCoversStillAllowWhiteCapsuleControlsToBeRead() {
        for (input in listOf(Color.YELLOW, Color.GREEN, Color.CYAN, Color.RED, Color.BLUE)) {
            artwork = Futures.immediateFuture(bitmap(input))
            val notification = create().notification
            assertNotEquals(Color.BLACK, notification.color)
            assertTrue(notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
            assertTrue(ColorUtils.calculateContrast(Color.WHITE, notification.color) >= 4.5)
        }
    }

    @Test
    fun failedAndGrayscaleArtworkKeepAUsableDefaultNotification() {
        for (future in listOf(Futures.immediateFailedFuture<Bitmap>(IllegalStateException("offline")),
            Futures.immediateFuture(bitmap(Color.GRAY)))) {
            artwork = future
            val notification = create().notification
            assertFalse(notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
            assertEquals("Chapter 1", notification.extras.getString(Notification.EXTRA_TITLE))
            assertEquals(3, notification.actions.size)
            assertNotNull(notification.contentIntent)
        }
    }

    private fun create() = provider.createNotification(session, ImmutableList.of(), actions) { updates += it }

    private fun bitmap(color: Int) = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun assertRed(color: Int) {
        assertTrue(Color.red(color) > Color.green(color) * 2)
        assertTrue(Color.red(color) > Color.blue(color) * 2)
    }

    private fun pendingIntent(action: String) = PendingIntent.getBroadcast(context, 0,
        Intent(action).setPackage(context.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private val actions = object : MediaNotification.ActionFactory {
        override fun createMediaAction(mediaSession: MediaSession, icon: IconCompat, title: CharSequence, command: Int) =
            NotificationCompat.Action.Builder(icon, title, createMediaActionPendingIntent(mediaSession, command.toLong())).build()

        override fun createMediaActionPendingIntent(mediaSession: MediaSession, command: Long) = pendingIntent("media-$command")

        override fun createCustomAction(mediaSession: MediaSession, icon: IconCompat, title: CharSequence,
            customAction: String, extras: Bundle): NotificationCompat.Action = error("No custom commands in this session")

        override fun createCustomActionFromCustomCommandButton(mediaSession: MediaSession,
            customCommandButton: CommandButton): NotificationCompat.Action = error("No custom commands in this session")
    }
}
