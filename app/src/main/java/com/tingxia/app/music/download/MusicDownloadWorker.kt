package com.tingxia.app.music.download

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.tingxia.app.MainActivity
import com.tingxia.app.R
import com.tingxia.app.TingXiaApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class MusicDownloadWorker(context: Context, params: WorkerParameters, private val repository: MusicDownloadRepository) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        repository.runQueue { row ->
            setForeground(buildForegroundInfo(title = "正在下载音乐", text = row.song.title))
        }
        Result.success()
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { Result.retry() }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        buildForegroundInfo(title = "正在下载音乐", text = "准备下载队列…")

    private fun buildForegroundInfo(title: String, text: String): ForegroundInfo {
        val open = PendingIntent.getActivity(
            applicationContext,
            84,
            Intent(applicationContext, MainActivity::class.java)
                .putExtra("open_music_downloads", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pause = PendingIntent.getBroadcast(
            applicationContext,
            85,
            Intent(applicationContext, MusicDownloadActionsReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, TingXiaApp.DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .addAction(R.drawable.ic_download, "暂停全部", pause)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(84, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(84, notification)
        }
    }
}

@dagger.hilt.android.AndroidEntryPoint
class MusicDownloadActionsReceiver : android.content.BroadcastReceiver() {
    @javax.inject.Inject lateinit var repository: MusicDownloadRepository
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val finished = AtomicBoolean(false)
        val finishOnce = Runnable {
            if (finished.compareAndSet(false, true)) runCatching { pending.finish() }
        }
        // Never exceed Android's 10s BroadcastReceiver ANR window even if a transfer lock stalls.
        val handler = Handler(Looper.getMainLooper())
        handler.postDelayed(finishOnce, MAX_BROADCAST_MS)
        receiverScope.launch {
            try {
                repository.start()
                repository.pause()
            } catch (_: Exception) {
                // Best-effort pause from notification action.
            } finally {
                handler.removeCallbacks(finishOnce)
                finishOnce.run()
            }
        }
    }

    companion object {
        private const val MAX_BROADCAST_MS = 4_000L
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
