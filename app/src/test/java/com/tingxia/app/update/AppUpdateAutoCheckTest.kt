package com.tingxia.app.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateAutoCheckTest {
    @Test
    fun offlineLaunchRetriesAndSuccessfulChecksKeepTheDailyInterval() = runTest {
        var online = false
        var attempts = 0
        var lastSuccess = 0L
        val epoch = 1_800_000_000_000L
        backgroundScope.launch {
            monitorAppUpdateChecks(MutableStateFlow(true), MutableStateFlow("")) {
                val now = epoch + testScheduler.currentTime
                if (isAutomaticAppUpdateCheckDue(lastSuccess, now)) {
                    attempts++
                    if (online) lastSuccess = now
                }
            }
        }
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(1, attempts)
        online = true
        advanceTimeBy(APP_UPDATE_RETRY_INTERVAL_MS)
        runCurrent()
        assertEquals(2, attempts)
        advanceTimeBy(60 * 60 * 1_000L)
        runCurrent()
        assertEquals(2, attempts)
        advanceTimeBy(24 * 60 * 60 * 1_000L)
        runCurrent()
        assertEquals(3, attempts)
    }

    @Test
    fun returningToForegroundChecksAgainAndBackgroundCancelsRetries() = runTest {
        val enabled = MutableStateFlow(true)
        val mirror = MutableStateFlow("")
        var attempts = 0
        val first = backgroundScope.launch { monitorAppUpdateChecks(enabled, mirror) { attempts++ } }
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(1, attempts)
        first.cancelAndJoin()
        advanceTimeBy(APP_UPDATE_RETRY_INTERVAL_MS * 2)
        runCurrent()
        assertEquals(1, attempts)
        backgroundScope.launch { monitorAppUpdateChecks(enabled, mirror) { attempts++ } }
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(2, attempts)
    }

    @Test
    fun enablingAutoCheckAndChangingMirrorTakeEffectWithoutRestarting() = runTest {
        val enabled = MutableStateFlow(false)
        val mirror = MutableStateFlow("")
        var attempts = 0
        backgroundScope.launch { monitorAppUpdateChecks(enabled, mirror) { attempts++ } }
        advanceTimeBy(APP_UPDATE_RETRY_INTERVAL_MS)
        runCurrent()
        assertEquals(0, attempts)
        enabled.value = true
        runCurrent()
        assertEquals(1, attempts)
        mirror.value = "https://mirror.example/"
        runCurrent()
        assertEquals(2, attempts)
        enabled.value = false
        runCurrent()
        mirror.value = ""
        advanceTimeBy(APP_UPDATE_RETRY_INTERVAL_MS * 2)
        runCurrent()
        assertEquals(2, attempts)
    }

    @Test
    fun intervalAllowsFirstCheckAndClockRollbackWithoutBypassingRecentSuccess() {
        val now = 1_800_000_000_000L
        val day = 24 * 60 * 60 * 1_000L
        assertTrue(isAutomaticAppUpdateCheckDue(0L, now))
        assertFalse(isAutomaticAppUpdateCheckDue(now, now))
        assertFalse(isAutomaticAppUpdateCheckDue(now - day + 1, now))
        assertTrue(isAutomaticAppUpdateCheckDue(now - day, now))
        assertTrue(isAutomaticAppUpdateCheckDue(now + day, now))
    }
}
