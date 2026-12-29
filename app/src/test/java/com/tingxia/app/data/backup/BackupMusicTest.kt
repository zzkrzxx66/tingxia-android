package com.tingxia.app.data.backup

import com.tingxia.app.data.model.ShelfFilter
import com.tingxia.app.data.model.ShelfSort
import com.tingxia.app.data.repo.PlaybackErrorPolicy
import com.tingxia.app.data.repo.PreferencesSnapshot
import com.tingxia.app.data.repo.ThemeMode
import com.tingxia.app.music.data.*
import com.tingxia.app.music.model.*
import org.junit.Assert.*
import org.junit.Test

class BackupMusicTest {
    private val track = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "28139389900", title = "歌名", artist = "作者",
        cover = "https://example.com/cover.jpg").entity().copy(customTitle = "我的歌名", customArtist = "我的作者", lastPlayedAt = 70)
    private val settings = PreferencesSnapshot(ThemeMode.DARK, 1.5f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
    private val music = BackupMusic(listOf(track), listOf(
        BackupMusicPlaylist("我喜欢", 0, true, listOf(track.id)), BackupMusicPlaylist("散步", 50, false, listOf(track.id))),
        listOf(MusicListenDaily(track.id, 0, 15_000)))

    @Test fun transientListeningSurvivesWithoutCreatingALibrarySong() {
        val row = MusicListenDaily("MUSICFREE:test:001", 0, 7000)
        val source = BackupDocument(6, 99, settings, emptyList(), music.copy(listening = music.listening + row))
        val encoded = BackupCodec.encode(source)
        assertTrue(encoded.contains("transientListening"))
        assertEquals(source, BackupCodec.decode(encoded))
    }
    @Test fun v3RoundTripPreservesSongsLikesPlaylistsCorrectionsAndListening() {
        val source = BackupDocument(3, 99, settings, emptyList(), music)
        assertEquals(source, BackupCodec.decode(BackupCodec.encode(source)))
    }
    @Test fun oldBackupsDefaultToEmptyMusicWithoutResettingBookSettings() {
        for (version in 1..2) {
            val source = BackupDocument(version, 99, settings, emptyList())
            val restored = BackupCodec.decode(BackupCodec.encode(source))
            assertEquals(BackupMusic(), restored.music)
            assertEquals(1.5f, restored.settings.defaultSpeed)
        }
    }
    @Test fun musicExportUsesAllowlistWithoutUnreviewedLyricsOrPlatformBindings() {
        val source = BackupDocument(3, 99, settings, emptyList(), music.copy(tracks = listOf(track.copy(lyrics = "must not export", lyricSource = "unreviewed"))))
        val json = BackupCodec.encode(source)
        listOf("must not export", "unreviewed", "remoteFolderId", "accountId", "headers", "cookie", "operations").forEach { assertFalse(json.contains(it)) }
    }
    @Test fun customLyricsAndTimingRoundTripButOnlineLyricsExportOnlyTheirSelection() {
        val local = track.copy(lyrics = "[offset:100]\n[00:01.00]自定义文本", lyricSource = "local", manualLyrics = true,
            lyricOffsetMs = -500, autoMatchEnabled = false, matchedCover = "https://example.com/album.jpg", coverSource = "deezer:12")
        val source = BackupDocument(3, 99, settings, emptyList(), music.copy(tracks = listOf(local)))
        assertEquals(local, BackupCodec.decode(BackupCodec.encode(source)).music.tracks.single())
        val online = local.copy(lyricSource = "lrclib:123", lyrics = "online lyrics should not export")
        val json = BackupCodec.encode(source.copy(music = music.copy(tracks = listOf(online))))
        assertFalse(json.contains("online lyrics should not export"))
        assertEquals(online.copy(lyrics = null), BackupCodec.decode(json).music.tracks.single())
    }
    @Test fun p1MusicBackupDefaultsMissingLyricFields() {
        val json = BackupCodec.encode(BackupDocument(3, 99, settings, emptyList(), music))
            .replace(Regex("\"(?:lyrics|lyricSource|manualLyrics|lyricOffsetMs|autoMatchEnabled|sourceRevision|matchedCover|coverSource)\":(?:null|false|true|-?\\d+),"), "")
        assertEquals(track, BackupCodec.decode(json).music.tracks.single())
    }
    @Test fun invalidLyricSizeAndOffsetsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { music.copy(tracks = listOf(track.copy(lyricOffsetMs = Long.MAX_VALUE))).validate() }
        assertThrows(IllegalArgumentException::class.java) {
            music.copy(tracks = listOf(track.copy(lyrics = "x".repeat(com.tingxia.app.music.lyrics.LrcParser.MAX_BYTES + 1), lyricSource = "local", manualLyrics = true))).validate()
        }
    }
    @Test fun invalidMembersAndConflictingSourceIdentitiesAreRejectedBeforeRestore() {
        assertThrows(IllegalArgumentException::class.java) { music.copy(playlists = listOf(BackupMusicPlaylist("失效", 1, false, listOf("unknown")))).validate() }
        assertThrows(IllegalArgumentException::class.java) { music.copy(tracks = listOf(track.copy(id = "forged"))).validate() }
        assertThrows(IllegalArgumentException::class.java) { music.copy(tracks = listOf(track, track)).validate() }
    }
}
