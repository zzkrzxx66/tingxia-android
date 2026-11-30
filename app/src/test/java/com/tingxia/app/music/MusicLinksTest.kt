package com.tingxia.app.music

import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicLinks
import com.tingxia.app.music.model.MusicPlatform
import org.junit.Assert.*
import org.junit.Test

class MusicLinksTest {
    @Test fun biliShareTextPreservesPartAndPosition() {
        val link = requireNotNull(MusicLinks.parse("分享视频 https://www.bilibili.com/video/BV1xx411c7mD?p=3&t=125。"))
        assertEquals(MusicPlatform.BILIBILI, link.platform)
        assertEquals("BV1xx411c7mD", link.videoId)
        assertEquals(3, link.part)
        assertEquals(125_000L, link.startMs)
        assertEquals("av170001", MusicLinks.parse(" av170001 ")?.videoId)
        assertEquals("https://b23.tv/abc", MusicLinks.parse("https://b23.tv/abc")?.shortUrl)
    }

    @Test fun rejectsUnsupportedYouTubeAndLookalikeHostsCredentialsAndMalformedIds() {
        listOf(
            "https://youtu.be/aqz-KE-bpKQ?t=1m30s",
            "https://www.youtube.com/watch?v=aqz-KE-bpKQ&t=90",
            "https://music.youtube.com/watch?v=aqz-KE-bpKQ&start=90",
            "https://youtube.com.evil.test/watch?v=aqz-KE-bpKQ",
            "https://b23.tv.evil.test/abc",
            "https://bilibili.com@evil.test/video/BV1xx411c7mD",
            "https://alice@www.bilibili.com/video/BV1xx411c7mD",
            "https://www.bilibili.com:8080/video/BV1xx411c7mD",
            "https://www.bilibili.com/video/BV000",
            "file:///bilibili.com/video/BV1xx411c7mD",
        ).forEach { assertNull(it, MusicLinks.parse(it)) }
    }

    @Test fun trimsTrailingSharePunctuationAndBoundsLargePositions() {
        fun position(t: String) = MusicLinks.parse("https://www.bilibili.com/video/BV1xx411c7mD?t=$t")!!.startMs
        assertEquals(0L, position("-1"))
        assertEquals(0L, position("junk1m"))
        assertEquals(0L, position("1m2h"))
        assertEquals("BV1xx411c7mD", MusicLinks.parse("【分享】https://www.bilibili.com/video/BV1xx411c7mD】!")?.videoId)
        assertEquals(3_723_000L, position("1h2m3s"))
        assertEquals(86_400_000L, position("9999999"))
    }

    @Test fun multiPartTracksShareOneFavoriteResourceButDifferentQueueIdentities() {
        val first = MusicItem(MusicPlatform.BILIBILI, "BV1xx411c7mD", "101", 170001, "part 1")
        val second = first.copy(partId = "102", partIndex = 2, title = "part 2")
        assertNotEquals(first.stableId, second.stableId)
        assertEquals(first.resourceKey, second.resourceKey)
        assertEquals("2:170001", first.resourceKey)
        assertEquals(first.stableId, first.copy(title = "Corrected song", artist = "Corrected artist").stableId)
        assertNull(first.copy(platform = MusicPlatform.YOUTUBE).resourceKey)
    }
}
