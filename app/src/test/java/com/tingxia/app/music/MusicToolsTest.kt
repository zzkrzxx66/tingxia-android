package com.tingxia.app.music

import com.tingxia.app.music.model.*
import com.tingxia.app.music.files.*
import com.tingxia.app.music.audio.*
import com.tingxia.app.music.health.MusicSourceHealth
import com.tingxia.app.music.data.*
import com.tingxia.app.data.backup.*
import com.tingxia.app.data.model.*
import com.tingxia.app.data.repo.*
import io.github.marckuku.listentime.core.model.MusicItem as Song
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class MusicToolsTest {
    private fun song(platform: String, id: String = "1", title: String = "Same song", artist: String = "A & B", duration: Double = 200.0,
        album: String = "Album", quality: String = "high"): Song = Song.from(buildJsonObject {
            put("id", id); put("title", title); put("artist", artist); put("duration", duration); put("album", album)
            put("qualities", buildJsonObject { put(quality, true) }); put("opaque", buildJsonObject { put("value", "preserved") })
        }, platform)!!
    @Test fun aggregateComparesQualityAndNormalizesArtistOrderWithoutDiscardingVariants() {
        val low = song("first", artist = "B / A"); val high = song("second", title = "Ｓａｍｅ song", quality = "hires")
        val groups = MusicAggregation.group(listOf(low, high, low))
        assertEquals(1, groups.size); assertEquals(2, groups.single().variants.size)
        assertEquals(high, groups.single().preferred); assertEquals("Hi-Res", groups.single().highestQualityLabel)
    }
    @Test fun differentVersionsAndDurationsRemainSeparate() {
        val base = song("first")
        val variants = listOf(song("second", title = "Same song (Live)"), song("third", title = "Same song Remix"), song("fourth", duration = 230.0))
        assertEquals(4, MusicAggregation.group(listOf(base) + variants).size)
    }
    @Test fun missingDurationRequiresAnAlbumAndSameSourceIdsNeverMerge() {
        assertFalse(MusicAggregation.sameRecording(song("first", duration = 0.0, album = ""), song("second")))
        assertTrue(MusicAggregation.sameRecording(song("first", duration = 0.0), song("second")))
        assertEquals(2, MusicAggregation.group(listOf(song("first", "1"), song("first", "2"))).size)
    }
    @Test fun fuzzyDurationGroupsCannotChainUnrelatedRecordings() {
        assertEquals(2, MusicAggregation.group(listOf(song("first", duration = 200.0), song("second", duration = 202.0), song("third", duration = 204.0))).size)
    }
    @Test fun localIdentityRejectsPathTraversalAndHasItsOwnQualityLabel() {
        val local = MusicItem(MusicPlatform.LOCAL, "a".repeat(64), "mp3", title = "Local")
        MusicIdentity.validate(local); assertEquals("本地音频", local.highestQualityLabel)
        assertThrows(IllegalArgumentException::class.java) { MusicIdentity.validate(local.copy(videoId = "../escape")) }
        assertThrows(IllegalArgumentException::class.java) { MusicIdentity.validate(local.copy(partId = "../mp3")) }
    }
    @Test fun playlistFileRoundTripsOpaquePluginFieldsManualLyricsAndOffsets() {
        val item = com.tingxia.app.music.provider.MusicPluginRepository.fromPlugin(song("Example"))
        val document = SharedMusicPlaylist("Shared", "https://example.test/cover.jpg", listOf(SharedMusicTrack(item, "[00:01]Hello\n[00:01]你好", 350)))
        assertEquals(document, MusicPlaylistTransferCodec.decode(MusicPlaylistTransferCodec.encode(document)))
        val local = MusicItem(MusicPlatform.LOCAL, "a".repeat(64), "mp3", title = "Local", cover = "file:///private/cover")
        val raw = MusicPlaylistTransferCodec.encode(SharedMusicPlaylist("Local", tracks = listOf(SharedMusicTrack(local))))
        assertFalse(raw.contains("file:///private")); assertEquals("", MusicPlaylistTransferCodec.decode(raw).tracks.single().item.cover)
    }
    @Test fun playlistRejectsDuplicatesForgedSourcesAndUnsupportedVersions() {
        val item = com.tingxia.app.music.provider.MusicPluginRepository.fromPlugin(song("Example"))
        val doc = SharedMusicPlaylist("Shared", tracks = listOf(SharedMusicTrack(item)))
        val raw = MusicPlaylistTransferCodec.encode(doc)
        assertThrows(IllegalArgumentException::class.java) { MusicPlaylistTransferCodec.encode(doc.copy(tracks = doc.tracks + doc.tracks)) }
        assertThrows(IllegalArgumentException::class.java) { MusicPlaylistTransferCodec.decode(raw.replace("\"version\":1", "\"version\":9")) }
        assertThrows(IllegalArgumentException::class.java) { MusicPlaylistTransferCodec.encode(doc.copy(tracks = listOf(SharedMusicTrack(item.copy(pluginData = "{}"))))) }
    }
    @Test fun audioSettingsValidateProfilesBandsAndSize() {
        val settings = MusicAudioPreference(mapOf("bluetooth" to MusicAudioProfile(true, "custom", listOf(-6, -3, 0, 3, 6))), true, true, 24)
        assertEquals(settings, MusicAudioSettings.decode(MusicAudioSettings.encode(settings)))
        assertThrows(IllegalArgumentException::class.java) { MusicAudioSettings.decode("""{"profiles":{"invalid":{"preset":"flat"}}}""") }
        assertThrows(IllegalArgumentException::class.java) { MusicAudioSettings.decode("""{"profiles":{"speaker":{"preset":"custom","custom":[0,0,0,0,7]}}}""") }
        assertThrows(IllegalArgumentException::class.java) { MusicAudioSettings.decode("""{"lyricSize":60}""") }
    }
    @Test fun healthWarnsForRepeatedFailureInAnOperationWithoutConflatingOtherOperations() {
        assertTrue(MusicSourceHealth(mapOf("search" to listOf(true, false, false, false), "play" to listOf(true))).needsAttention)
        assertFalse(MusicSourceHealth(mapOf("search" to listOf(false, false, true), "play" to listOf(false))).needsAttention)
    }
    @Test fun backupSixPreservesLocalMetadataAndSubscribedPlaylistHistory() {
        val local = MusicItem(MusicPlatform.LOCAL, "a".repeat(64), "mp3", title = "Local")
        val collection = MusicCollection(MusicCollectionKind.Sheet, io.github.marckuku.listentime.core.model.MusicSheet.from(buildJsonObject { put("id", "sheet"); put("title", "Online") }, "Example")!!).toJson().toString()
        val music = BackupMusic(tracks = listOf(local.entity()), playlists = listOf(BackupMusicPlaylist("Shared", 10, false, listOf(local.stableId), remoteCollection = collection,
            remoteSeen = JsonArray(listOf(JsonPrimitive("MUSICFREE:Example:removed"))).toString(), syncPaused = true)))
        val doc = BackupDocument(6, 0, PreferencesSnapshot(ThemeMode.SYSTEM, 1f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP), emptyList(), music)
        val raw = BackupCodec.encode(doc)
        assertEquals(music, BackupCodec.decode(raw).music)
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.encode(doc.copy(formatVersion = 5)) }
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode(raw.replace("\"formatVersion\":6", "\"formatVersion\":5")) }
    }
}
