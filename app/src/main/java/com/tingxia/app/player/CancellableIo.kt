package com.tingxia.app.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Signal cancellation immediately, but keep ownership until the IO worker has exited. */
internal suspend fun <T> cancellableIo(cancel: () -> Unit, block: () -> T): T = coroutineScope {
    val threadLock = Any()
    var workerThread: Thread? = null
    var cancelled = false
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation {
            runCatching { cancel() }
            synchronized(threadLock) {
                cancelled = true
                workerThread?.interrupt()
            }
        }
        launch(Dispatchers.IO) {
            val shouldRun = synchronized(threadLock) {
                if (cancelled) {
                    false
                } else {
                    workerThread = Thread.currentThread()
                    true
                }
            }
            if (!shouldRun) return@launch
            try {
                val result = block()
                if (continuation.isActive) {
                    continuation.resume(result)
                }
            } catch (error: Exception) {
                if (continuation.isActive) {
                    continuation.resumeWithException(error)
                }
            } finally {
                synchronized(threadLock) {
                    workerThread = null
                    // Clear any interrupt flag before returning this thread to Dispatchers.IO.
                    Thread.interrupted()
                }
            }
        }
    }
}
