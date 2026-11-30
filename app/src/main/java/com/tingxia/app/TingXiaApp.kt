package com.tingxia.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class TingXiaApp : Application(), androidx.work.Configuration.Provider {
    @javax.inject.Inject lateinit var downloadWorkerFactory: com.tingxia.app.download.OfflineDownloadWorkerFactory
    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().setWorkerFactory(downloadWorkerFactory).build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        // Initialize on launch so WorkManager can reschedule jobs removed by a force-stop.
        androidx.work.WorkManager.getInstance(this)
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            PLAYBACK_CHANNEL_ID,
            getString(R.string.notification_channel_playback),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_playback_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
        val downloadChannel = NotificationChannel(
            DOWNLOAD_CHANNEL_ID,
            getString(R.string.notification_channel_download),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_download_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(downloadChannel)
        val updateChannel = NotificationChannel(
            UPDATE_CHANNEL_ID,
            getString(R.string.notification_channel_update),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = getString(R.string.notification_channel_update_desc)
            setShowBadge(true)
        }
        manager.createNotificationChannel(updateChannel)
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "playback"
        const val DOWNLOAD_CHANNEL_ID = "download"
        const val UPDATE_CHANNEL_ID = "chapter_update"
    }
}
