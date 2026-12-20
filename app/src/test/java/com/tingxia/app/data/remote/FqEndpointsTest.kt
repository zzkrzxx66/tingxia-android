package com.tingxia.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FqEndpointsTest {

    @Test
    fun narratedChapterKeepsHistoricalCacheKey() {
        // Caches written by earlier versions used this exact shape; changing it would
        // silently orphan every already-downloaded chapter.
        assertEquals(
            "fqnovel_7088215107158690853_7088605907067915278",
            FqEndpoints.cacheKey("7088215107158690853", "7088605907067915278", "0"),
        )
        assertEquals(
            "fqnovel_7088215107158690853_7088605907067915278",
            FqEndpoints.cacheKey("7088215107158690853", "7088605907067915278", null),
        )
    }

    @Test
    fun ttsVoiceIsPartOfTheCacheKey() {
        // Same novel, same chapter, two voices: two different recordings.
        val first = FqEndpoints.cacheKey("6982529841564224526", "6982735801973113351", "96")
        val second = FqEndpoints.cacheKey("6982529841564224526", "6982735801973113351", "57")
        assertEquals("fqnovel_6982529841564224526_96_6982735801973113351", first)
        assertTrue(first != second)
    }

    @Test
    fun streamUrlUsesInAppSchemeAndParsesBack() {
        val url = FqEndpoints.streamUrl("6982529841564224526", "6982735801973113351", "96")
        assertEquals("fqnovel://stream/6982529841564224526/6982735801973113351?toneId=96", url)
        assertEquals(
            FqStreamTarget("6982529841564224526", "6982735801973113351", "96"),
            FqEndpoints.parseStreamUri(url),
        )
        assertEquals(
            FqStreamTarget("7088215107158690853", "7088605907067915278", "0"),
            FqEndpoints.parseStreamUri("fqnovel://stream/7088215107158690853/7088605907067915278"),
        )
        assertNull(FqEndpoints.parseStreamUri("https://example.com/audio/stream/1/2"))
        assertNull(FqEndpoints.parseStreamUri("fqnovel://stream/abc/123?toneId=0"))
        assertNull(FqEndpoints.parseStreamUri("fqnovel://stream/123/456?toneId=bad"))
    }

    @Test
    fun blankToneFallsBackToNarrated() {
        assertEquals(FqEndpoints.DEFAULT_TONE, FqEndpoints.normalizeTone(""))
        assertEquals(FqEndpoints.DEFAULT_TONE, FqEndpoints.normalizeTone(null))
        assertEquals("96", FqEndpoints.normalizeTone("96"))
    }

    @Test
    fun validateCdnUrlAcceptsPublicHttpAndRejectsPrivateOrLocal() {
        assertEquals(
            "https://v5-novelapp.fqnovelvod.com/path/audio.m4a",
            FqEndpoints.validateCdnUrl("https://v5-novelapp.fqnovelvod.com/path/audio.m4a"),
        )
        for (bad in listOf(
            "file:///etc/passwd",
            "http://localhost:9999/test",
            "http://localhost./test",
            "http://127.0.0.1/audio",
            "http://192.168.1.5/audio",
            "http://10.0.0.1/audio",
            "https://foo.local/audio",
            "http://0x7f000001/audio",
            "http://0x7f.0x0.0x0.0x1/audio",
            "http://0x7f.0.0.1/audio",
            "http://0177.0.0.1/audio",
            "http://017700000001/audio",
            "http://2130706433/audio",
            "http://127.1/audio",
            "http://100.64.0.1/audio",
            "http://[::1]/audio",
            "http://[fc00::1]/audio",
        )) {
            try {
                FqEndpoints.validateCdnUrl(bad)
                fail("Expected rejection for $bad")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
        assertEquals(
            "https://8.8.8.8/audio.m4a",
            FqEndpoints.validateCdnUrl("https://8.8.8.8/audio.m4a"),
        )
    }
}
