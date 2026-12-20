package com.tingxia.app.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class CancellableIoTest {
    @Test
    fun cancellationSignalsWriterAndWaitsForItsCleanup() = runBlocking {
        withTimeout(5_000) {
            val started = CompletableDeferred<Unit>()
            val cancellation = CountDownLatch(1)
            val cleanup = CountDownLatch(1)
            val exited = AtomicBoolean(false)
            val worker = launch(start = CoroutineStart.UNDISPATCHED) {
                cancellableIo(cancel = { cancellation.countDown() }) {
                    started.complete(Unit)
                    try {
                        // Simulate an uninterruptible cleanup phase after cancellation signal.
                        var gotCancel = false
                        while (!gotCancel) {
                            try {
                                gotCancel = cancellation.await(3, TimeUnit.SECONDS)
                            } catch (_: InterruptedException) {
                                // Keep checking until cancellation latch is observed.
                            }
                        }
                        var cleanedUp = false
                        while (!cleanedUp) {
                            try {
                                cleanedUp = cleanup.await(3, TimeUnit.SECONDS)
                            } catch (_: InterruptedException) {
                                // Simulate uninterruptible resource flush before exit.
                            }
                        }
                    } finally {
                        exited.set(true)
                    }
                }
            }
            try {
                started.await()
                worker.cancel()
                assertTrue(withContext(Dispatchers.IO) { cancellation.await(1, TimeUnit.SECONDS) })
                assertFalse(worker.isCompleted)
                cleanup.countDown()
                worker.join()
                assertTrue(exited.get())
            } finally {
                cancellation.countDown()
                cleanup.countDown()
                worker.cancelAndJoin()
            }
        }
    }

    @Test
    fun successAndFailureAreReturnedToCaller() = runBlocking {
        var cancelled = false
        assertEquals(42, cancellableIo(cancel = { cancelled = true }) { 42 })
        assertFalse(cancelled)
        val error = IOException("read failed")
        val failure = runCatching {
            cancellableIo(cancel = {}) { throw error }
        }.exceptionOrNull()
        // Coroutine stack-trace recovery may copy the exception instance.
        assertTrue(failure is IOException)
        assertEquals(error.message, failure?.message)
    }

    @Test
    fun cancellationInterruptsBlockedWorkerThread() = runBlocking {
        withTimeout(5_000) {
            val started = CompletableDeferred<Unit>()
            val interrupted = AtomicBoolean(false)
            val monitor = Object()
            val worker = launch(start = CoroutineStart.UNDISPATCHED) {
                cancellableIo(cancel = {}) {
                    started.complete(Unit)
                    try {
                        synchronized(monitor) {
                            monitor.wait(10_000)
                        }
                    } catch (_: InterruptedException) {
                        interrupted.set(true)
                    }
                }
            }
            started.await()
            val startedCancelAt = System.nanoTime()
            worker.cancelAndJoin()
            val elapsedMs = (System.nanoTime() - startedCancelAt) / 1_000_000L
            assertTrue("Blocked worker thread must be interrupted on cancel", interrupted.get())
            assertTrue("Cancel should wake wait() promptly, took ${elapsedMs}ms", elapsedMs < 2_000L)
            // Confirm Dispatchers.IO threads are not left with a sticky interrupt flag.
            val clean = withContext(Dispatchers.IO) { !Thread.currentThread().isInterrupted }
            assertTrue(clean)
        }
    }
}
