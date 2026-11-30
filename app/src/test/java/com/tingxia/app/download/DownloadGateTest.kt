package com.tingxia.app.download

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadGateTest {
    @Test fun removalWaitsForFileWriterCleanupAndCannotResurrectTheRow() = runTest {
        val gate = DownloadGate()
        val closing = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val rows = mutableSetOf("a", "b")
        val worker = launch { gate.runNext(this, { "a" }) {
            try { awaitCancellation() } finally {
                withContext(NonCancellable) { closing.await(); events += "file closed"; rows += "a" }
            }
        } }
        runCurrent()
        val removal = launch { gate.mutate({ it == "a" }) { rows -= "a"; events += "deleted" } }
        runCurrent()
        assertFalse(removal.isCompleted)
        closing.complete(Unit)
        worker.join(); removal.join()
        assertEquals(listOf("file closed", "deleted"), events)
        assertEquals(setOf("b"), rows)
        assertFalse(gate.runNext(this, { null }) { error("No remaining work") })
    }
    @Test fun unrelatedRemovalDoesNotCancelTheActiveDownload() = runTest {
        val gate = DownloadGate()
        val finish = CompletableDeferred<Unit>()
        val worker = launch { gate.runNext(this, { "a" }) { finish.await() } }
        runCurrent()
        gate.mutate({ it == "b" }) { }
        assertTrue(worker.isActive)
        finish.complete(Unit); worker.join()
        assertTrue(gate.runNext(this, { "b" }) { })
    }
    @Test fun constraintCancellationPropagatesAfterCleanup() = runTest {
        val gate = DownloadGate()
        var recovered = false
        val worker = launch { gate.runNext(this, { "a" }) {
            try { awaitCancellation() } finally { withContext(NonCancellable) { recovered = true } }
        } }
        runCurrent(); worker.cancelAndJoin()
        assertTrue(recovered); assertTrue(worker.isCancelled)
        gate.mutate { assertTrue(recovered) }
    }
}
