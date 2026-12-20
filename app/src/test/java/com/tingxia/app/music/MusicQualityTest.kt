package com.tingxia.app.music

import android.app.Application
import com.tingxia.app.music.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MusicQualityTest {
    private fun song(data: String, platform: String = "qq") = MusicItem(MusicPlatform.MUSICFREE,
        "42", platform, title = "Song", pluginData = data)

    @Test fun searchMetadataReportsHighestAdvertisedQualityAndDeduplicatesAliases() {
        val item = song("""{"qualities":{"128k":{"size":4317292},"320k":{"size":10792943},
            "flac":{"size":55397039},"super":{"size":55397039},"master":{"size":186980254}}}""")
        assertEquals(listOf(MusicQuality.STANDARD, MusicQuality.HIGH, MusicQuality.LOSSLESS, MusicQuality.MASTER), item.advertisedQualities())
        assertEquals("母带", item.highestQualityLabel)
    }

    @Test fun unavailableAndUnrecognizedEntriesDoNotAdvertiseHigherQuality() {
        val item = song("""{"qualities":{"128k":true,"320k":0,"flac":{"size":0},
            "hires":false,"master":null,"unsupported":{"size":10}}}""")
        assertEquals(listOf(MusicQuality.STANDARD), item.advertisedQualities())
        assertEquals("标准", item.highestQualityLabel)
    }

    @Test fun missingAndCorruptMetadataHasUnknownHighestQuality() {
        listOf("{}", "not JSON", "{\"qualities\":{}}").forEach { assertEquals("未知", song(it).highestQualityLabel) }
    }

    @Test fun extendedQualityKeysMatchTheProvidedPlugins() {
        assertEquals(MusicQuality.LOSSLESS, MusicQuality.fromKey("flac24bit"))
        assertEquals(MusicQuality.ATMOS, MusicQuality.fromKey("atmos_plus"))
        assertEquals("Hi-Res", song("""{"qualities":{"vinyl":true}}""", "netease").highestQualityLabel)
        assertEquals("母带", song("""{"qualities":{"vinyl":true}}""", "kuwo").highestQualityLabel)
    }

    @Test fun stringSizesWithUnitsAreParsedAsAvailableQualities() {
        val kuwo = song(
            """{"qualities":{"master":{"size":"178.32MB","format":"mflac"},"flac":{"size":"39.7MB","format":"flac"},"320k":{"size":"7.24MB"},"128k":{"size":"0MB"}}}""",
            "kuwo",
        )
        assertEquals(listOf(MusicQuality.HIGH, MusicQuality.LOSSLESS, MusicQuality.MASTER), kuwo.advertisedQualities())
        assertEquals("母带", kuwo.highestQualityLabel)
    }
}
