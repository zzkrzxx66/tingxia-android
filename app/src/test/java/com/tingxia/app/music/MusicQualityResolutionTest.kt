package com.tingxia.app.music

import com.tingxia.app.music.model.*
import com.tingxia.app.music.provider.resolveWithQualityFallback
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicQualityResolutionTest {
    private fun audio(quality: String) = ResolvedMusicAudio("https://example.org/song", null, requestedQuality = quality)

    @Test fun unavailableMasterIsSkippedAndTheHighestAvailableTierIsResolved() = runTest {
        val attempts = mutableListOf<String>()
        val order = fallbackQualities("master", listOf(MusicQuality.HIGH, MusicQuality.LOSSLESS))
        val result = resolveWithQualityFallback(order) { quality -> attempts += quality; audio(quality) }
        assertEquals("super", result.requestedQuality)
        assertEquals(listOf("super"), attempts)
    }

    @Test fun staleCapabilitiesFallBackAfterFailureAndAnUnresponsiveTier() = runTest {
        val attempts = mutableListOf<String>()
        val order = fallbackQualities("master", listOf(MusicQuality.MASTER, MusicQuality.HIRES, MusicQuality.LOSSLESS))
        val result = resolveWithQualityFallback(order) { quality ->
            attempts += quality
            when (quality) {
                "master" -> throw MusicException(MusicFailure.UNAVAILABLE, "No master")
                "hires" -> awaitCancellation()
                else -> audio(quality)
            }
        }
        assertEquals(listOf("master", "hires", "super"), attempts)
        assertEquals("super", result.requestedQuality)
        assertTrue(currentTime in 1..12_000)
    }

    @Test fun unknownCapabilitiesStillTryThePreferenceAndRecoverFromItsTimeout() = runTest {
        val attempts = mutableListOf<String>()
        val result = resolveWithQualityFallback(fallbackQualities("master", emptyList())) { quality ->
            attempts += quality
            if (quality == "master") awaitCancellation() else audio(quality)
        }
        assertEquals(listOf("master", "super"), attempts)
        assertEquals("super", result.requestedQuality)
    }

    @Test fun everyTierGetsAnAttemptBeforeTheOverallSourceDeadline() = runTest {
        val order = fallbackQualities("master", MusicQuality.entries)
        val attempts = mutableListOf<String>()
        try {
            withTimeout(45_000) {
                resolveWithQualityFallback(order) { quality -> attempts += quality; awaitCancellation() }
            }
            fail("All tiers are unavailable")
        } catch (error: MusicException) {
            assertTrue(error.message.orEmpty().contains("超时"))
        }
        assertEquals(order, attempts)
        assertTrue(currentTime <= 40_000)
    }

    @Test fun outerTimeoutCancelsWithoutStartingAnotherQuality() = runTest {
        val attempts = mutableListOf<String>()
        try {
            withTimeout(100) {
                resolveWithQualityFallback(listOf("master", "super")) { quality -> attempts += quality; awaitCancellation() }
            }
            fail("Outer deadline must cancel resolution")
        } catch (_: TimeoutCancellationException) { }
        assertEquals(listOf("master"), attempts)
        assertEquals(100L, currentTime)
    }

    @Test fun replacingASongCancelsTheCurrentTierAndDoesNotFallBack() = runTest {
        val attempts = mutableListOf<String>()
        var stopped = false
        val job = launch {
            resolveWithQualityFallback(listOf("master", "super")) { quality ->
                attempts += quality
                try { awaitCancellation() } finally { stopped = true }
            }
        }
        runCurrent()
        job.cancelAndJoin()
        advanceUntilIdle()
        assertTrue(stopped)
        assertEquals(listOf("master"), attempts)
    }

    @Test fun ultraHdTiersFailFastWhenFallbacksRemainAndReportFailure() = runTest {
        val attempts = mutableListOf<String>()
        val reported = mutableListOf<Pair<String, Boolean>>()
        val result = resolveWithQualityFallback(
            qualities = listOf("master", "hires", "super"),
            onTierFailure = { quality, timedOut -> reported += quality to timedOut },
        ) { quality ->
            attempts += quality
            when (quality) {
                "master" -> awaitCancellation()
                "hires" -> throw MusicException(MusicFailure.UNAVAILABLE, "聚合取链失败")
                else -> audio(quality)
            }
        }
        assertEquals(listOf("master", "hires", "super"), attempts)
        assertEquals(listOf("master" to true, "hires" to false), reported)
        assertEquals("super", result.requestedQuality)
        assertTrue("Ultra-HD tier should time out quickly when fallbacks remain", currentTime <= 4_500L)
    }
}
