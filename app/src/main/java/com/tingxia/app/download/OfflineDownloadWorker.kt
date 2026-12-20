package com.tingxia.app.download

import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.work.*
import com.tingxia.app.MainActivity
import com.tingxia.app.R
import com.tingxia.app.TingXiaApp
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

@androidx.annotation.OptIn(UnstableApi::class)
class OfflineDownloadWorker(context: Context, params: WorkerParameters, private val repository: DownloadRepository) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        repository.runQueue { row -> setForeground(foreground("正在下载 · ${row.bookTitle}", row.chapterTitle)) }
        Result.success()
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { Result.retry() }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foreground("正在下载有声书", "准备下载队列…")

    private fun foreground(title: String, text: String): ForegroundInfo {
        val open = PendingIntent.getActivity(applicationContext, 42,
            Intent(applicationContext, MainActivity::class.java).putExtra("open_downloads", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val pause = PendingIntent.getBroadcast(applicationContext, 43,
            Intent(applicationContext, DownloadActionsReceiver::class.java).setAction(DownloadActionsReceiver.PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(applicationContext, TingXiaApp.DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download).setContentTitle(title)
            .setContentText(text).setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true)
            .addAction(R.drawable.ic_download, "暂停全部", pause)
            .setProgress(0, 0, true).build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(42, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else ForegroundInfo(42, notification)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
class OfflineDownloadWorkerFactory @Inject constructor(private val repository: dagger.Lazy<DownloadRepository>,
    private val music: dagger.Lazy<com.tingxia.app.music.download.MusicDownloadRepository>,
    private val sync: dagger.Lazy<com.tingxia.app.music.sync.MusicPlaylistSyncRepository>,
    private val health: dagger.Lazy<com.tingxia.app.music.health.MusicSourceHealthRepository>) : WorkerFactory() {
    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? =
        when (workerClassName) {
            OfflineDownloadWorker::class.java.name -> OfflineDownloadWorker(appContext, workerParameters, repository.get())
            com.tingxia.app.music.download.MusicDownloadWorker::class.java.name -> com.tingxia.app.music.download.MusicDownloadWorker(appContext, workerParameters, music.get())
            com.tingxia.app.music.sync.MusicPlaylistSyncWorker::class.java.name -> com.tingxia.app.music.sync.MusicPlaylistSyncWorker(appContext, workerParameters, sync.get())
            com.tingxia.app.music.health.MusicSourceUpdateWorker::class.java.name -> com.tingxia.app.music.health.MusicSourceUpdateWorker(appContext, workerParameters, health.get())
            else -> null
        }
}
