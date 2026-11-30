package com.tingxia.app.music

import com.tingxia.app.music.ui.runAcknowledgedBatch
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicBatchTest {
    @Test fun cancellingWaitsForTheAcceptedDeletionAndDoesNotStartTheNext() = runTest {
        val finish = CompletableDeferred<Unit>()
        val started = mutableListOf<Int>()
        var completed = 0
        val batch = launch { runAcknowledgedBatch(listOf(1, 2), { started += it; finish.await() }, { completed++ }) }
        runCurrent(); batch.cancel(); runCurrent()
        assertFalse(batch.isCompleted); assertEquals(0, completed)
        finish.complete(Unit); batch.join()
        assertEquals(listOf(1), started); assertEquals(1, completed)
    }
}
