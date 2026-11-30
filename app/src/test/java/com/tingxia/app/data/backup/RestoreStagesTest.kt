package com.tingxia.app.data.backup

import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class RestoreStagesTest {
    @Test fun databaseFailureIsNotReportedAsPartialAndPlayerIsRefreshed() = runTest {
        val failure = IllegalStateException("disk failure")
        var refreshed = false
        try {
            runRestoreStages({ throw failure }, { error("settings must not run") }, { refreshed = true })
            fail("Expected failure")
        } catch (error: IllegalStateException) { assertSame(failure, error) }
        assertTrue(refreshed)
    }
    @Test fun settingsFailureReportsCommittedDataAndStillRefreshesPlayer() = runTest {
        var refreshed = false
        val result = runRestoreStages({ 42 }, { error("settings disk failure") }, { refreshed = true })
        assertEquals(42, result.data); assertFalse(result.settingsRestored)
        assertEquals(1, result.warnings.size); assertTrue(refreshed)
    }
    @Test fun refreshFailureDoesNotMakeSuccessfulSettingsLookFailed() = runTest {
        val result = runRestoreStages({ "committed" }, {}, { error("player failure") })
        assertTrue(result.settingsRestored); assertEquals("committed", result.data); assertEquals(1, result.warnings.size)
    }
    @Test fun settingsCancellationAfterCommitIsAnExplicitPartialResult() = runTest {
        val result = runRestoreStages({ true }, { throw CancellationException("store cancelled") }, {})
        assertTrue(result.data); assertFalse(result.settingsRestored)
    }
    @Test fun successfulRestoreHasNoWarnings() = runTest {
        val result = runRestoreStages({ 2 }, {}, {})
        assertTrue(result.settingsRestored); assertTrue(result.warnings.isEmpty())
    }
}
