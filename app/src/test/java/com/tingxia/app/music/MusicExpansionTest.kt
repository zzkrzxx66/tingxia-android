package com.tingxia.app.music

import com.tingxia.app.data.backup.*
import com.tingxia.app.music.data.*
import com.tingxia.app.music.lyrics.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class MusicExpansionTest {
    @Test fun qualityFallbackUsesAvailableTiersAndLowerSafetyFallbacks() {
        assertEquals(listOf("standard", "high", "super", "low"), com.tingxia.app.music.model.fallbackQualities("standard", emptyList()))
        assertEquals(listOf("super", "high", "standard", "low"), com.tingxia.app.music.model.fallbackQualities("master", listOf(com.tingxia.app.music.model.MusicQuality.HIGH, com.tingxia.app.music.model.MusicQuality.LOSSLESS)))
        assertEquals(listOf("high", "standard", "low"), com.tingxia.app.music.model.fallbackQualities("master", listOf(com.tingxia.app.music.model.MusicQuality.HIGH)))
        assertEquals(listOf("low"), com.tingxia.app.music.model.fallbackQualities("master", listOf(com.tingxia.app.music.model.MusicQuality.LOW)))
        assertEquals(listOf("super", "high", "standard", "low"), com.tingxia.app.music.model.fallbackQualities("flac", listOf(com.tingxia.app.music.model.MusicQuality.LOSSLESS)))
    }
    @Test fun translationOffsetsAreAppliedBeforePairingLines() {
        val content = mergePluginLyrics("[offset: 200]\n[00:01.000]Hello", "[offset: -300]\n[00:00.500]你好")!!
        val parsed = LrcParser.parse(content)
        assertEquals(listOf(800L), parsed.lines.map { it.timeMs })
        assertEquals("Hello\n你好", parsed.lines.single().text)
        assertEquals(0, parsed.activeIndex(parsed.seekPosition(0, 500), 500))

        val drifted = mergePluginLyrics("[00:05.000]Hello", "[00:05.180]你好")!!
        val parsedDrift = LrcParser.parse(drifted)
        assertEquals(listOf(5_000L), parsedDrift.lines.map { it.timeMs })
        assertEquals("Hello\n你好", parsedDrift.lines.single().text)
    }
    @Test fun translationOnlyAndPlainLyricsRemainReadable() {
        assertEquals("[00:01]译文", mergePluginLyrics(null, "[00:01]译文"))
        assertEquals("Hello\n你好", mergePluginLyrics("Hello", "你好"))
        assertNull(mergePluginLyrics(null, null))
    }
    @Test fun remoteCollectionRetainsItsOriginalPluginObjectAndKind() {
        val raw = Json.parseToJsonElement("""{"kind":"Ranking","platform":"Example","item":{"id":"a:b","title":"Top","private":{"token":"opaque"}}}""").jsonObject
        val item = collectionFromJson(raw)!!
        assertEquals(MusicCollectionKind.Ranking, item.kind)
        assertEquals(raw["item"]!!.jsonObject["private"], item.toJson()["item"]!!.jsonObject["private"])
        assertEquals(item, collectionFromJson(item.toJson()))
        assertNull(collectionFromJson(Json.parseToJsonElement("""{"kind":"Sheet","platform":"Example","item":{"title":"missing id"}}""").jsonObject))
    }
    @Test fun musicEnvironmentRejectsUntrustedFileNamesAndOversizedSettings() {
        val base = """{"version":1,"plugins":[],"subscriptions":[],"favorites":[],"playQuality":"high","downloadQuality":"super","cacheLimit":512000000}"""
        MusicEnvironmentBackup.validate(base)
        val unsafe = base.replace("\"plugins\":[]", """"plugins":[{"platform":"bad","file":"../outside.js","code":"module.exports={}","variables":{},"enabled":true}]""")
        assertThrows(IllegalArgumentException::class.java) { MusicEnvironmentBackup.validate(unsafe) }
        assertThrows(IllegalArgumentException::class.java) { MusicEnvironmentBackup.validate(base.replace("\"high\"", "\"invalid\"")) }
        assertThrows(IllegalArgumentException::class.java) { MusicEnvironmentBackup.validate(base.replace("512000000", "1")) }
    }
    @Test fun versionFiveRoundTripsSourceSettingsAndManualPluginLyrics() {
        val environment = """{"version":1,"plugins":[],"subscriptions":[],"favorites":[],"playQuality":"high","downloadQuality":"super","cacheLimit":512000000}"""
        val track = MusicTrackEntity("MUSICFREE:Example:42", "MUSICFREE", "42", "Example", title = "Song",
            pluginData = """{"platform":"Example","id":"42","title":"Song"}""",
            lyrics = "[00:01]chosen\n[00:01]译文", lyricSource = "musicfree:Lyrics:1", manualLyrics = true)
        val document = BackupDocument(BackupCodec.CURRENT_FORMAT_VERSION, 0, com.tingxia.app.data.repo.PreferencesSnapshot(com.tingxia.app.data.repo.ThemeMode.SYSTEM, 1f, com.tingxia.app.data.model.ShelfSort.RECENT, com.tingxia.app.data.model.ShelfFilter.ALL, com.tingxia.app.data.repo.PlaybackErrorPolicy.STOP), emptyList(), music = BackupMusic(listOf(track), environment = environment))
        val decoded = BackupCodec.decode(BackupCodec.encode(document))
        assertEquals(environment, decoded.music.environment)
        assertEquals(track.lyrics, decoded.music.tracks.single().lyrics)
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.encode(document.copy(formatVersion = 4)) }
    }
}
