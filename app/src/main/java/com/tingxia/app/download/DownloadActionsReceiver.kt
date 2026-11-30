package com.tingxia.app.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.atomic.AtomicBoolean

@androidx.annotation.OptIn(UnstableApi::class)
class DownloadActionsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PAUSE) return
        val pending = goAsync()
        val finished = AtomicBoolean(false)
        val finishOnce = Runnable {
            if (finished.compareAndSet(false, true)) runCatching { pending.finish() }
        }
        // Never exceed Android's 10s BroadcastReceiver ANR window even if an upstream socket stalls;
        // repository.launch continues pausing on applicationScope.
        val handler = Handler(Looper.getMainLooper())
        handler.postDelayed(finishOnce, MAX_BROADCAST_MS)
        val repository = EntryPointAccessors.fromApplication(context.applicationContext, DownloadsEntryPoint::class.java).downloads()
        repository.launch {
            try {
                pause()
            } finally {
                handler.removeCallbacks(finishOnce)
                finishOnce.run()
            }
        }
    }
    companion object {
        const val PAUSE = "com.tingxia.app.download.PAUSE"
        private const val MAX_BROADCAST_MS = 4_000L
    }
}
