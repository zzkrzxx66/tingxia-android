package com.tingxia.app.music

import com.tingxia.app.music.provider.MusicMetadataProvider
import com.tingxia.app.music.model.MusicException
import org.junit.Assert.*
import org.junit.Test

class MusicMetadataProviderTest {
    @Test fun lyricSearchPreservesVersionPlainLyricsAndInstrumentals() {
        val rows = MusicMetadataProvider.parseLyrics("""[
            {"id":1,"trackName":"Song (Live)","artistName":"Artist","albumName":"Live","duration":100.5,"syncedLyrics":"[00:01]test","plainLyrics":null},
            {"id":2,"trackName":"Plain","plainLyrics":"plain","syncedLyrics":null},
            {"id":3,"trackName":"Instrumental","instrumental":true,"plainLyrics":null},
            {"id":0,"trackName":"invalid"}]""")
        assertEquals(3, rows.size)
        assertEquals(100_500L, rows[0].durationMs); assertEquals("Song (Live)", rows[0].title)
        assertEquals("plain", rows[1].content); assertNull(rows[2].content); assertTrue(rows[2].instrumental)
    }
    @Test fun coverParserRejectsCredentialUrlsAndProviderErrors() {
        val rows = MusicMetadataProvider.parseCovers("""{"data":[
            {"id":1,"title":"Song","artist":{"name":"Singer"},"album":{"title":"Album","cover_big":"https://example.com/a.jpg"},"duration":123},
            {"id":2,"album":{"cover_big":"http://example.com/a.jpg"}},
            {"id":3,"album":{"cover_big":"https://secret:password@example.com/a.jpg"}}]}""")
        assertEquals(1, rows.size); assertEquals("Album", rows[0].album); assertEquals(123_000L, rows[0].durationMs)
        assertThrows(MusicException::class.java) { MusicMetadataProvider.parseCovers("""{"error":{"code":4}}""") }
    }
    @Test fun retryAfterHandlesSecondsDatesAndInvalidHeaders() {
        assertEquals(120_000L, MusicMetadataProvider.retryDelay("120", 0))
        assertEquals(120_000L, MusicMetadataProvider.retryDelay("Thu, 01 Jan 1970 00:02:00 GMT", 0))
        assertEquals(60_000L, MusicMetadataProvider.retryDelay("garbage", 0))
        assertTrue(MusicMetadataProvider.retryDelay("999999999999999999999", 0) >= 1000)
    }
}
