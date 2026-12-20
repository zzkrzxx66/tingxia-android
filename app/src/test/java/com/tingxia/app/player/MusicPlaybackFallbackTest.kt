package com.tingxia.app.player

import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.model.MusicQuality
import com.tingxia.app.music.playback.selectNextFallbackQuality
import com.tingxia.app.music.playback.shouldAbortAutoFallback
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class MusicPlaybackFallbackTest {

    @Test
    fun selectNextFallbackQuality_neverUpgradesToHigherTier() {
        val advertised = listOf(
            MusicQuality.STANDARD,
            MusicQuality.HIGH,
            MusicQuality.LOSSLESS,
            MusicQuality.HIRES,
            MusicQuality.MASTER,
        )
        // When preferred is "high" (rank 2) and "high" fails, must step down to "standard",
        // NEVER upward to "super" / "hires" / "master".
        val next = selectNextFallbackQuality(
            failedQuality = "high",
            tried = setOf("high"),
            preferred = "high",
            advertised = advertised,
        )
        assertEquals("standard", next)

        // Even when resolver already degraded to "super" (rank 3) and playback fails,
        // must step down to "high" (rank 2), NEVER back up to "master" or "hires".
        val afterSuper = selectNextFallbackQuality(
            failedQuality = "super",
            tried = setOf("super"),
            preferred = "master",
            advertised = advertised,
        )
        assertEquals("high", afterSuper)
    }

    @Test
    fun selectNextFallbackQuality_stepsMonotonicallyDownAndAllowsSameRankPeer() {
        val advertised = listOf(
            MusicQuality.LOW,
            MusicQuality.STANDARD,
            MusicQuality.HIGH,
            MusicQuality.LOSSLESS,
            MusicQuality.DOLBY,
            MusicQuality.ATMOS,
            MusicQuality.HIRES,
            MusicQuality.MASTER,
        )
        val tried = mutableSetOf("master")
        val progression = mutableListOf<String>()
        var failed = "master"
        while (true) {
            val next = selectNextFallbackQuality(failed, tried, "master", advertised) ?: break
            val failedRank = MusicQuality.fromKey(failed)!!.rank
            val nextRank = MusicQuality.fromKey(next)!!.rank
            assertTrue("Expected $next ($nextRank) <= $failed ($failedRank)", nextRank <= failedRank)
            progression += next
            tried += next
            failed = next
        }
        assertEquals(listOf("hires", "dolby", "atmos", "super", "high", "standard", "low"), progression)
        assertNull(selectNextFallbackQuality("low", tried, "master", advertised))
    }

    @Test
    fun shouldAbortAutoFallback_stopsOnTimeoutOfflineAndExhaustedResolver() {
        assertTrue(
            shouldAbortAutoFallback(
                error = IOException("load failed", SocketTimeoutException("read timed out")),
                uriQuality = "super",
                resolvedQuality = "super",
            ),
        )
        assertTrue(
            shouldAbortAutoFallback(
                error = IOException("load failed", UnknownHostException("no dns")),
                uriQuality = "super",
                resolvedQuality = "super",
            ),
        )
        assertTrue(
            shouldAbortAutoFallback(
                error = IOException("load failed", ConnectException("network unreachable")),
                uriQuality = "super",
                resolvedQuality = "super",
            ),
        )
        assertTrue(
            shouldAbortAutoFallback(
                error = MusicException(MusicFailure.NETWORK, "插件音源解析超时"),
                uriQuality = "super",
                resolvedQuality = "super",
            ),
        )
        val timeoutError = runCatching {
            runBlocking { withTimeout(1) { kotlinx.coroutines.delay(50) } }
        }.exceptionOrNull()!!
        assertTrue(
            shouldAbortAutoFallback(
                error = IOException("wrapped", timeoutError),
                uriQuality = "master",
                resolvedQuality = null,
            ),
        )
        // Resolver already exhausted all tiers when no explicit quality was requested
        assertTrue(
            shouldAbortAutoFallback(
                error = IOException("wrapped", MusicException(MusicFailure.UNAVAILABLE, "all failed")),
                uriQuality = null,
                resolvedQuality = null,
            ),
        )
    }

    @Test
    fun shouldAbortAutoFallback_allowsDowngradeOnSingleTierPlaybackFailure() {
        assertFalse(
            shouldAbortAutoFallback(
                error = IOException("HTTP 403 on master CDN"),
                uriQuality = null,
                resolvedQuality = "master",
            ),
        )
        // Per-tier autofallback timeout uses MusicFailure.UNAVAILABLE with explicit uriQuality,
        // allowing progression to lower tiers.
        assertFalse(
            shouldAbortAutoFallback(
                error = MusicException(MusicFailure.UNAVAILABLE, "此音质解析超时，正在尝试其他音质"),
                uriQuality = "hires",
                resolvedQuality = null,
            ),
        )
    }

    @Test
    fun sameOriginCheck_matchesOnlyExactSchemeHostAndPort() {
        assertTrue(isSameOrigin("https://fq.logix.cc.cd/audio/stream", "https://fq.logix.cc.cd"))
        assertTrue(isSameOrigin("https://fq.logix.cc.cd:443/audio/stream", "https://fq.logix.cc.cd"))
        assertTrue(isSameOrigin("http://example.com:80/a", "http://example.com"))
        assertFalse(isSameOrigin("http://fq.logix.cc.cd/audio/stream", "https://fq.logix.cc.cd"))
        assertFalse(isSameOrigin("https://fq.logix.cc.cd:8443/audio/stream", "https://fq.logix.cc.cd"))
        assertFalse(isSameOrigin("https://cdn.xmcdn.com/audio.m4a", "https://fq.logix.cc.cd"))
        assertFalse(isSameOrigin("https://evil-fq.logix.cc.cd/audio", "https://fq.logix.cc.cd"))
    }
}
