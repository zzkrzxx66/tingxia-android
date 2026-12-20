package com.tingxia.app.music

import android.app.Application
import com.tingxia.app.music.files.MusicLocalFiles
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.playback.MusicMediaItems
import com.tingxia.app.music.playback.MusicQueueEntry
import com.tingxia.app.music.sync.MusicPlaylistSyncRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MusicLocalAndSyncTest {

    @Test
    fun localFilesMapsOpusAndAacAdtsExplicitly() {
        assertEquals("opus", MusicLocalFiles.extensionForMime("audio/opus", "track.bin"))
        assertEquals("aac", MusicLocalFiles.extensionForMime("audio/aac-adts", "track.bin"))
        assertEquals("aac", MusicLocalFiles.extensionForMime("audio/aac", "track.bin"))
        assertEquals("flac", MusicLocalFiles.extensionForMime("audio/x-flac", "track.bin"))
    }

    @Test
    fun deleteFilesRemovesMatchingAudioAndCoverWithoutTouchingOtherTracks() {
        val context = RuntimeEnvironment.getApplication()
        val dir = File(context.filesDir, "local-music").apply { mkdirs() }
        val targetId = "a".repeat(64)
        val otherId = "b".repeat(64)
        val audio = File(dir, "$targetId.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val cover = File(dir, "$targetId.cover").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val other = File(dir, "$otherId.mp3").apply { writeBytes(byteArrayOf(7, 8, 9)) }
        try {
            MusicLocalFiles.deleteFiles(context, "../escape")
            assertTrue(audio.exists())
            assertTrue(cover.exists())

            MusicLocalFiles.deleteFiles(context, targetId)
            assertFalse(audio.exists())
            assertFalse(cover.exists())
            assertTrue(other.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mediaItemsArtworkAllowsLocalCoversAndSafeHttpWhileRejectingUnsafeUrls() {
        val id = "c".repeat(64)
        val localContent = MusicItem(
            MusicPlatform.LOCAL,
            id,
            "mp3",
            title = "Local",
            cover = "content://com.tingxia.app.music-files/local-music/$id.cover",
        )
        assertEquals(
            "content://com.tingxia.app.music-files/local-music/$id.cover",
            MusicMediaItems.create(MusicQueueEntry(item = localContent)).mediaMetadata.artworkUri?.toString(),
        )

        val localFile = MusicItem(
            MusicPlatform.LOCAL,
            id,
            "mp3",
            title = "Local",
            cover = "file:///data/user/0/com.tingxia.app/files/local-music/$id.cover",
        )
        assertEquals(
            "file:///data/user/0/com.tingxia.app/files/local-music/$id.cover",
            MusicMediaItems.create(MusicQueueEntry(item = localFile)).mediaMetadata.artworkUri?.toString(),
        )

        val traversalLocal = localFile.copy(cover = "file:///data/local-music/../$id.cover")
        assertNull(MusicMediaItems.create(MusicQueueEntry(item = traversalLocal)).mediaMetadata.artworkUri)

        val httpsSong = MusicItem(
            MusicPlatform.YOUTUBE,
            "aqz-KE-bpKQ",
            title = "Online",
            cover = "https://cdn.example.com/cover.jpg",
        )
        assertEquals(
            "https://cdn.example.com/cover.jpg",
            MusicMediaItems.create(MusicQueueEntry(item = httpsSong)).mediaMetadata.artworkUri?.toString(),
        )

        val httpSong = httpsSong.copy(cover = "http://cdn.example.com/cover.jpg")
        assertEquals(
            "http://cdn.example.com/cover.jpg",
            MusicMediaItems.create(MusicQueueEntry(item = httpSong)).mediaMetadata.artworkUri?.toString(),
        )

        val credentialSong = httpsSong.copy(cover = "https://user:pass@cdn.example.com/cover.jpg")
        assertNull(MusicMediaItems.create(MusicQueueEntry(item = credentialSong)).mediaMetadata.artworkUri)

        val remoteFileSong = httpsSong.copy(cover = "file:///etc/passwd")
        assertNull(MusicMediaItems.create(MusicQueueEntry(item = remoteFileSong)).mediaMetadata.artworkUri)
    }

    @Test
    fun syncSeenUsesRollingTailWindowWhenExceedingTenThousandEntries() {
        val ids = (1..10_500).map { "MUSICFREE:demo:$it" }
        val encoded = MusicPlaylistSyncRepository.encodeSeen(ids)
        val parsed = MusicPlaylistSyncRepository.parseSeen(encoded)
        assertEquals(MusicPlaylistSyncRepository.SEEN_WINDOW_SIZE, parsed.size)
        assertFalse("Oldest entries should be evicted", "MUSICFREE:demo:1" in parsed)
        assertTrue("Newest entries must remain in window", "MUSICFREE:demo:10500" in parsed)

        // Re-encountering an earlier ID refreshes it to the tail so it survives eviction.
        val refreshed = MusicPlaylistSyncRepository.encodeSeen(ids + "MUSICFREE:demo:1")
        val parsedRefreshed = MusicPlaylistSyncRepository.parseSeen(refreshed)
        assertEquals(MusicPlaylistSyncRepository.SEEN_WINDOW_SIZE, parsedRefreshed.size)
        assertTrue("Refreshed ID should stay at tail of rolling window", "MUSICFREE:demo:1" in parsedRefreshed)
    }

    @Test
    fun transientSyncErrorsTriggerRetryWhileBusinessErrorsDoNot() {
        assertTrue(MusicPlaylistSyncRepository.isTransientSyncError(IOException("reset")))
        assertTrue(MusicPlaylistSyncRepository.isTransientSyncError(MusicException(MusicFailure.NETWORK, "net")))
        assertTrue(MusicPlaylistSyncRepository.isTransientSyncError(MusicException(MusicFailure.RATE_LIMITED, "429")))
        assertTrue(MusicPlaylistSyncRepository.isTransientSyncError(MusicException(MusicFailure.UNAVAILABLE, "503", "HTTP 503")))
        val timeout = runBlocking {
            runCatching { withTimeout(1) { kotlinx.coroutines.delay(1_000) } }.exceptionOrNull()!!
        }
        assertTrue(MusicPlaylistSyncRepository.isTransientSyncError(timeout))

        assertFalse(MusicPlaylistSyncRepository.isTransientSyncError(MusicException(MusicFailure.UNAVAILABLE, "empty")))
        assertFalse(MusicPlaylistSyncRepository.isTransientSyncError(IllegalArgumentException("bad playlist")))
    }
}
