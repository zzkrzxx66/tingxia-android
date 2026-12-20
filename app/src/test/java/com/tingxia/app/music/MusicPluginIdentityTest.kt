package com.tingxia.app.music

import com.tingxia.app.data.backup.*
import com.tingxia.app.data.model.*
import com.tingxia.app.data.repo.*
import com.tingxia.app.music.data.entity
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.*
import com.tingxia.app.music.provider.MusicPluginRepository
import io.github.marckuku.listentime.core.model.MusicItem as PluginSong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class MusicPluginIdentityTest {
    private fun song(platform: String = "测试:音乐") = MusicPluginRepository.fromPlugin(requireNotNull(PluginSong.from(
        Json.parseToJsonElement("""{"id":42,"title":"同一首歌","artist":"歌手","duration":123.4,"secret":{"route":"opaque","ids":[1,2]},"platform":"untrusted"}""").jsonObject, platform)))

    @Test fun pluginObjectsSurviveLibraryQueueAndBackupWithoutLosingOpaqueFields() {
        val item = song()
        val entity = item.entity()
        assertEquals(item, entity.item())
        assertEquals(Json.parseToJsonElement(item.pluginData!!), MusicPluginRepository.toPlugin(item).raw)
        val entry = MusicQueueEntry(item = item)
        val queue = MusicQueueSnapshot(listOf(entry), entry.id, 30_000)
        assertEquals(queue, MusicQueueCodec.decode(MusicQueueCodec.encode(queue)))
        val settings = PreferencesSnapshot(ThemeMode.DARK, 1f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
        val document = BackupDocument(4, 100, settings, emptyList(), BackupMusic(listOf(entity)))
        assertEquals(document, BackupCodec.decode(BackupCodec.encode(document)))
        assertEquals("测试:音乐", item.sourceLabel)
        assertEquals(123_400L, item.durationMs)
    }

    @Test fun differentPluginNamespacesAndDelimiterCharactersCannotCollide() {
        val first = song("source:a")
        val other = song("source")
        assertNotEquals(first.stableId, other.stableId)
        assertNotEquals(first.stableId, other.copy(videoId = "a:42",
            pluginData = """{"id":"a:42","platform":"source"}""").stableId)
        assertNotEquals(song("source%3Aa").stableId, first.stableId)
        assertEquals("BILIBILI:BV1q4FTeBEMj:28139389900", MusicItem(MusicPlatform.BILIBILI,
            "BV1q4FTeBEMj", "28139389900", title = "旧歌曲").stableId)
    }

    @Test fun corruptOrMismatchedPluginObjectsAreRejectedBeforeRestore() {
        val item = song()
        listOf(item.copy(pluginData = null), item.copy(pluginData = "invalid"),
            item.copy(partId = "other"), item.copy(videoId = "other"),
            item.copy(pluginData = "x".repeat(MusicIdentity.MAX_PLUGIN_DATA_BYTES + 1))).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) { BackupMusic(listOf(invalid.entity())).validate() }
        }
    }

    @Test fun oldBackupFormatsKeepReadingButCannotMislabelPluginSongsAsV3() {
        val item = song()
        val settings = PreferencesSnapshot(ThemeMode.DARK, 1f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
        for (version in 1..3) {
            val old = BackupDocument(version, 100, settings, emptyList())
            assertEquals(old, BackupCodec.decode(BackupCodec.encode(old)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.encode(BackupDocument(3, 100, settings, emptyList(), BackupMusic(listOf(item.entity()))))
        }
    }
}
