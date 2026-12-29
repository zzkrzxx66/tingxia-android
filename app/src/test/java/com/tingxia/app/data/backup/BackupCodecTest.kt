package com.tingxia.app.data.backup

import com.tingxia.app.data.model.ShelfFilter
import com.tingxia.app.data.model.ShelfSort
import com.tingxia.app.data.repo.PlaybackErrorPolicy
import com.tingxia.app.data.repo.PreferencesSnapshot
import com.tingxia.app.data.repo.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class BackupCodecTest {
    @Test fun overLimitExportStopsBeforeWritingAnything() {
        val books = List(10001) { i -> BackupBook("Book", null, "content://tree/book$i", 0, 0, null, 0, 0,
            1, null, true, 1, null, emptyList(), emptyList()) }
        val settings = PreferencesSnapshot(ThemeMode.SYSTEM, 1f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
        val out = ByteArrayOutputStream()
        val error = runCatching { BackupCodec.encode(BackupDocument(6, 1, settings, books), out) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertEquals(0, out.size())
    }

    @Test fun embeddedChaptersMatchByClipAfterRetagAndSkipAmbiguousLegacyEntries() {
        val current = List(2) { i -> com.tingxia.app.data.db.ChapterEntity(
            id = i + 1L, bookId = 1, title = "Part $i", uri = "content://book/1", index = i,
            fileName = "book.m4b", fileSize = 110000, stableKey = "new$i",
            clipStartMs = i * 10000L, clipEndMs = (i + 1) * 10000L,
        ) }
        val previous = current.map { row ->
            BackupChapter("old" + row.id, row.title, row.uri, row.relativePath, row.fileName, 100000, null, null, 10000,
                row.index, null, 0, null, clipStartMs = row.clipStartMs, clipEndMs = row.clipEndMs)
        }
        val matched = matchBackupChapters(current.reversed(), previous, true)
        assertEquals(1L, matched["old1"]?.id)
        assertEquals(2L, matched["old2"]?.id)
        assertTrue(matchBackupChapters(current, previous.map { it.copy(clipStartMs = null, clipEndMs = null) }, true).isEmpty())
    }

    @Test
    fun olderBackupWithoutNewPreferencesDecodesAsUnspecified() {
        val settings = PreferencesSnapshot(ThemeMode.SYSTEM, 1f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
        for (version in 1..3) {
            val decoded = BackupCodec.decode(BackupCodec.encode(BackupDocument(version, 1L, settings, emptyList())))
            assertNull(decoded.settings.updateCheckIntervalHours)
            assertNull(decoded.settings.downloadWifiOnly)
            assertNull(decoded.settings.downloadSaveText)
            assertNull(decoded.settings.musicLyricFontSize)
            assertNull(decoded.settings.smartRewindEnabled)
            assertNull(decoded.settings.seekForwardSeconds)
            assertNull(decoded.settings.appTextScale)
        }
    }

    @Test
    fun roundTrip_preservesLibraryMetadataAndSettings() {
        val source = BackupDocument(
            formatVersion = BackupCodec.CURRENT_FORMAT_VERSION,
            exportedAt = 123L,
            settings = PreferencesSnapshot(
                themeMode = ThemeMode.DARK,
                defaultSpeed = 1.25f,
                shelfSort = ShelfSort.TITLE,
                shelfFilter = ShelfFilter.COMPLETED,
                playbackErrorPolicy = PlaybackErrorPolicy.SKIP,
                readingFontSize = 22f,
                shelfListView = true,
                updateCheckEnabled = false,
                updateCheckIntervalHours = 12,
                downloadWifiOnly = true,
                downloadSaveText = false,
                musicLyricFontSize = 26,
                smartRewindEnabled = false,
                skipSilenceEnabled = true,
                appTextScale = 1.3f,
                seekForwardSeconds = 30,
                seekBackwardSeconds = 15,
                sleepFadeOutEnabled = false,
                sleepShakeToExtend = false,
                headsetSkipSeekMode = true,
                bookNavigationAutoPause = true,
                bookAudioEnhanceMode = "voice",
            ),
            books = listOf(
                BackupBook(
                    metaSyncSourceId = "linked",
                    metaSyncBackup = "snapshot",
                    remoteFinished = false,
                    listening = listOf(BackupListening(1000, 5000)),
                    title = "测试书",
                    author = "作者",
                    rootUri = "content://tree/book",
                    totalDurationMs = 10_000L,
                    lastPlayedAt = 99L,
                    currentChapterKey = "stable-key",
                    currentPositionMs = 500L,
                    listenedDurationMs = 1_500L,
                    createdAt = 10L,
                    playbackSpeed = 1.5f,
                    autoPlayNext = false,
                    lastScannedAt = 88L,
                    skipIntroMs = 10_000L,
                    skipOutroMs = 20_000L,
                    coverUri = "content://cover",
                    coverData = "cG9ydGFibGUtY292ZXI=",
                    chapters = listOf(
                        BackupChapter(
                            key = "stable-key",
                            title = "第一章",
                            uri = "content://chapter/1",
                            relativePath = "第一章.mp3",
                            fileName = "第一章.mp3",
                            fileSize = 12L,
                            documentId = "doc-1",
                            mimeType = "audio/mpeg",
                            durationMs = 10_000L,
                            index = 0,
                            customTitle = "开场",
                            completionState = 1,
                            completedAt = null,
                        ),
                    ),
                    bookmarks = listOf(
                        BackupBookmark("stable-key", 100L, "重点", 77L),
                    ),
                ),
            ),
        )

        val restored = BackupCodec.decode(BackupCodec.encode(source))

        assertEquals(source.formatVersion, restored.formatVersion)
        assertEquals(source.exportedAt, restored.exportedAt)
        assertEquals(source.settings, restored.settings)
        assertEquals(source.books.single().title, restored.books.single().title)
        assertEquals(10_000L, restored.books.single().skipIntroMs)
        assertEquals(20_000L, restored.books.single().skipOutroMs)
        assertEquals(source.books.single().chapters.single().customTitle, restored.books.single().chapters.single().customTitle)
        assertEquals(source.books.single().bookmarks.single().note, restored.books.single().bookmarks.single().note)
        assertNull(restored.books.single().chapters.single().completedAt)
        assertEquals(source.books, restored.books)
    }

    @Test
    fun encodeAndDecode_acceptsXimalayaRemoteBook() {
        val prefs = PreferencesSnapshot(
            themeMode = ThemeMode.SYSTEM,
            defaultSpeed = 1f,
            shelfSort = ShelfSort.RECENT,
            shelfFilter = ShelfFilter.ALL,
            playbackErrorPolicy = PlaybackErrorPolicy.STOP,
        )
        val source = BackupDocument(
            formatVersion = BackupCodec.CURRENT_FORMAT_VERSION,
            exportedAt = 456L,
            settings = prefs,
            books = listOf(
                BackupBook(
                    title = "明朝那些事儿",
                    author = "王更新",
                    sourceType = "XIMALAYA",
                    rootUri = "ximalaya://123456",
                    totalDurationMs = 945_000L,
                    lastPlayedAt = 222L,
                    currentChapterKey = "1001",
                    currentPositionMs = 12_000L,
                    listenedDurationMs = 12_000L,
                    createdAt = 111L,
                    playbackSpeed = 1.25f,
                    autoPlayNext = true,
                    lastScannedAt = 111L,
                    coverUri = null,
                    chapters = listOf(
                        BackupChapter(
                            key = "1001",
                            title = "第1集 朱元璋登场",
                            uri = "ximalaya://track/1001?albumId=123456",
                            relativePath = "",
                            fileName = "",
                            fileSize = 0L,
                            documentId = null,
                            mimeType = "audio/mp4",
                            durationMs = 945_000L,
                            index = 0,
                            customTitle = null,
                            completionState = 0,
                            completedAt = null,
                            remoteItemId = "1001",
                        ),
                    ),
                    bookmarks = emptyList(),
                ),
            ),
        )

        val restored = BackupCodec.decode(BackupCodec.encode(source))
        assertEquals("XIMALAYA", restored.books.single().sourceType)
        assertEquals("ximalaya://123456", restored.books.single().rootUri)
        assertEquals("ximalaya://track/1001?albumId=123456", restored.books.single().chapters.single().uri)
    }

    @Test
    fun decode_rejectsUnknownFormatVersion() {
        val thrown = runCatching {
            BackupCodec.decode("{\"formatVersion\":99,\"exportedAt\":0,\"settings\":{},\"books\":[]}")
        }.exceptionOrNull()

        assertTrue(thrown is IllegalArgumentException)
    }

    @Test
    fun decode_legacyBackup_defaultsSkipOffsetsToZero() {
        val json = """
            {
              "formatVersion": 1,
              "exportedAt": 0,
              "settings": {
                "themeMode": "SYSTEM",
                "defaultSpeed": 1.0,
                "shelfSort": "RECENT",
                "shelfFilter": "ALL",
                "playbackErrorPolicy": "STOP"
              },
              "books": [{
                "title": "旧备份",
                "author": null,
                "rootUri": "content://tree/legacy",
                "totalDurationMs": 0,
                "lastPlayedAt": 0,
                "currentChapterKey": null,
                "currentPositionMs": 0,
                "listenedDurationMs": 0,
                "createdAt": 0,
                "playbackSpeed": null,
                "autoPlayNext": true,
                "lastScannedAt": 0,
                "coverUri": null,
                "chapters": [],
                "bookmarks": []
              }]
            }
        """.trimIndent()

        val book = BackupCodec.decode(json).books.single()

        assertEquals(0L, book.skipIntroMs)
        assertEquals(0L, book.skipOutroMs)
    }

    @Test fun oldCoordinatesAreConvertedOnceAndNewFormatDoesNotShiftAgain() {
        val settings = PreferencesSnapshot(ThemeMode.SYSTEM, 1f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
        val chapter = BackupChapter("key", "c", "uri", "file", "file", 1, null, null, 10000, 0, null, 1, null)
        val book = BackupBook("b", null, "root", 10000, 1, "key", 1000, 1000, 0, null, true, 0, null,
            listOf(chapter), listOf(BackupBookmark("key", 1200, null, 0)), skipIntroMs = 2000)
        val old = BackupDocument(1, 0, settings, listOf(book))
        val upgraded = BackupCodec.decode(BackupCodec.encode(old))
        assertEquals(3000L, upgraded.books.single().currentPositionMs)
        assertEquals(3200L, upgraded.books.single().bookmarks.single().positionMs)
        val next = upgraded.copy(formatVersion = BackupCodec.CURRENT_FORMAT_VERSION)
        assertEquals(next, BackupCodec.decode(BackupCodec.encode(next)))
    }
    @Test fun deeplyNestedInputIsRejectedBeforeStackOverflow() {
        val json = "[".repeat(200) + "0" + "]".repeat(200)
        assertTrue(runCatching { BackupCodec.decode(json) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun decode_rejectsNonFiniteNumbersFileUrisAndUnknownSourceTypes() {
        val baseSettings = """{"themeMode":"SYSTEM","defaultSpeed":1.0,"shelfSort":"RECENT","shelfFilter":"ALL","playbackErrorPolicy":"STOP"}"""
        val nonFinite = """{"formatVersion":3,"exportedAt":1e309,"settings":$baseSettings,"books":[]}"""
        assertTrue(runCatching { BackupCodec.decode(nonFinite) }.exceptionOrNull() is IllegalArgumentException)

        val badSource = """{"formatVersion":3,"exportedAt":0,"settings":$baseSettings,"books":[{"title":"t","rootUri":"content://a","totalDurationMs":0,"lastPlayedAt":0,"currentPositionMs":0,"listenedDurationMs":0,"createdAt":0,"sourceType":"EVIL","chapters":[],"bookmarks":[]}]}"""
        assertTrue(runCatching { BackupCodec.decode(badSource) }.exceptionOrNull() is IllegalArgumentException)

        val fileChapter = """{"formatVersion":3,"exportedAt":0,"settings":$baseSettings,"books":[{"title":"t","rootUri":"content://a","totalDurationMs":0,"lastPlayedAt":0,"currentPositionMs":0,"listenedDurationMs":0,"createdAt":0,"sourceType":"LOCAL","chapters":[{"key":"k","title":"c","uri":"file:///data/data/com.tingxia.app/secret","relativePath":"a.mp3","fileName":"a.mp3","fileSize":1,"durationMs":10,"index":0}],"bookmarks":[]}]}"""
        assertTrue(runCatching { BackupCodec.decode(fileChapter) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun roundTrip_preservesExactLongPrecisionAbove2Pow53() {
        val settings = PreferencesSnapshot(ThemeMode.SYSTEM, 1f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
        val bigA = 9_007_199_254_740_993L // 2^53 + 1 (loses LSB if routed through Double)
        val bigB = 9_007_199_254_740_995L // 2^53 + 3
        val bigC = 9_007_199_254_740_997L // 2^53 + 5
        val source = BackupDocument(
            formatVersion = BackupCodec.CURRENT_FORMAT_VERSION,
            exportedAt = bigA,
            settings = settings,
            books = listOf(
                BackupBook(
                    title = "精度测试",
                    author = null,
                    rootUri = "content://tree/precision",
                    totalDurationMs = bigB,
                    lastPlayedAt = bigC,
                    currentChapterKey = "k1",
                    currentPositionMs = 0L,
                    listenedDurationMs = 0L,
                    createdAt = bigA,
                    playbackSpeed = null,
                    autoPlayNext = true,
                    lastScannedAt = bigB,
                    coverUri = null,
                    chapters = listOf(
                        BackupChapter("k1", "c1", "content://c/1", "1.mp3", "1.mp3", bigC, null, null, 1000L, 0, null, 0, null),
                    ),
                    bookmarks = emptyList(),
                ),
            ),
        )
        val decoded = BackupCodec.decode(BackupCodec.encode(source))
        assertEquals(bigA, decoded.exportedAt)
        assertEquals(bigB, decoded.books.single().totalDurationMs)
        assertEquals(bigC, decoded.books.single().lastPlayedAt)
        assertEquals(bigC, decoded.books.single().chapters.single().fileSize)
    }

    @Test fun encode_rejectsNonFiniteFloats() {
        val badSettings = PreferencesSnapshot(ThemeMode.SYSTEM, Float.NaN, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
        assertTrue(runCatching { BackupCodec.encode(BackupDocument(6, 0L, badSettings, emptyList())) }.exceptionOrNull() is IllegalArgumentException)
        val infSettings = PreferencesSnapshot(ThemeMode.SYSTEM, Float.POSITIVE_INFINITY, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
        assertTrue(runCatching { BackupCodec.encode(BackupDocument(6, 0L, infSettings, emptyList())) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun decode_rejectsTrimmedFileUrisAndMetaSyncBackupPathInjection() {
        val baseSettings = """{"themeMode":"SYSTEM","defaultSpeed":1.0,"shelfSort":"RECENT","shelfFilter":"ALL","playbackErrorPolicy":"STOP"}"""
        val spacedFileRoot = """{"formatVersion":6,"exportedAt":0,"settings":$baseSettings,"books":[{"title":"t","rootUri":"  file:///etc/passwd","totalDurationMs":0,"lastPlayedAt":0,"currentPositionMs":0,"listenedDurationMs":0,"createdAt":0,"sourceType":"LOCAL","chapters":[],"bookmarks":[]}]}"""
        assertTrue(runCatching { BackupCodec.decode(spacedFileRoot) }.exceptionOrNull() is IllegalArgumentException)

        val spacedSlashChapter = """{"formatVersion":6,"exportedAt":0,"settings":$baseSettings,"books":[{"title":"t","rootUri":"content://a","totalDurationMs":0,"lastPlayedAt":0,"currentPositionMs":0,"listenedDurationMs":0,"createdAt":0,"sourceType":"LOCAL","chapters":[{"key":"k","title":"c","uri":"  /data/data/com.tingxia.app/secret","relativePath":"a.mp3","fileName":"a.mp3","fileSize":1,"durationMs":10,"index":0}],"bookmarks":[]}]}"""
        assertTrue(runCatching { BackupCodec.decode(spacedSlashChapter) }.exceptionOrNull() is IllegalArgumentException)

        val injectedMetaSyncAbs = """{"formatVersion":6,"exportedAt":0,"settings":$baseSettings,"books":[{"title":"t","rootUri":"content://a","totalDurationMs":0,"lastPlayedAt":0,"currentPositionMs":0,"listenedDurationMs":0,"createdAt":0,"sourceType":"LOCAL","metaSyncBackup":"tx-meta-backup/1\ncover\t!/data/data/com.tingxia.app/secret.jpg","chapters":[],"bookmarks":[]}]}"""
        assertTrue(runCatching { BackupCodec.decode(injectedMetaSyncAbs) }.exceptionOrNull() is IllegalArgumentException)

        val injectedMetaSyncFile = """{"formatVersion":6,"exportedAt":0,"settings":$baseSettings,"books":[{"title":"t","rootUri":"content://a","totalDurationMs":0,"lastPlayedAt":0,"currentPositionMs":0,"listenedDurationMs":0,"createdAt":0,"sourceType":"LOCAL","metaSyncBackup":"tx-meta-backup/1\ncover\t!  file:///etc/passwd","chapters":[],"bookmarks":[]}]}"""
        assertTrue(runCatching { BackupCodec.decode(injectedMetaSyncFile) }.exceptionOrNull() is IllegalArgumentException)

        val validMetaSync = """{"formatVersion":6,"exportedAt":0,"settings":$baseSettings,"books":[{"title":"t","rootUri":"content://a","totalDurationMs":0,"lastPlayedAt":0,"currentPositionMs":0,"listenedDurationMs":0,"createdAt":0,"sourceType":"LOCAL","metaSyncBackup":"tx-meta-backup/1\ncover\t!https://example.com/cover.jpg","chapters":[],"bookmarks":[]}]}"""
        assertEquals("tx-meta-backup/1\ncover\t!https://example.com/cover.jpg", BackupCodec.decode(validMetaSync).books.single().metaSyncBackup)
    }

    @Test fun streamingRoundTrip_handlesLargeLibraryAboveLegacy500kNodeLimit() {
        val settings = PreferencesSnapshot(ThemeMode.SYSTEM, 1f, ShelfSort.RECENT, ShelfFilter.ALL, PlaybackErrorPolicy.STOP)
        // 35,000 chapters × ~17 fields = ~600,000 JSON nodes (exceeded legacy MAX_JSON_NODES = 500,000).
        val chapterCount = 35_000
        val chapters = (0 until chapterCount).map { i ->
            BackupChapter(
                key = "k$i",
                title = "第${i + 1}章",
                uri = "content://ch/$i",
                relativePath = "$i.mp3",
                fileName = "$i.mp3",
                fileSize = 1024L,
                documentId = null,
                mimeType = "audio/mpeg",
                durationMs = 60_000L,
                index = i,
                customTitle = null,
                completionState = 0,
                completedAt = null,
            )
        }
        val doc = BackupDocument(
            formatVersion = BackupCodec.CURRENT_FORMAT_VERSION,
            exportedAt = 123456789L,
            settings = settings,
            books = listOf(
                BackupBook(
                    title = "超长有声书",
                    author = "作者",
                    rootUri = "content://tree/huge",
                    totalDurationMs = chapterCount * 60_000L,
                    lastPlayedAt = 100L,
                    currentChapterKey = "k0",
                    currentPositionMs = 0L,
                    listenedDurationMs = 0L,
                    createdAt = 1L,
                    playbackSpeed = null,
                    autoPlayNext = true,
                    lastScannedAt = 1L,
                    coverUri = null,
                    chapters = chapters,
                    bookmarks = emptyList(),
                ),
            ),
        )
        val out = ByteArrayOutputStream()
        BackupCodec.encode(doc, out, maxBytes = 64L * 1024 * 1024)
        val restored = BackupCodec.decode(ByteArrayInputStream(out.toByteArray()), maxBytes = 64L * 1024 * 1024)
        assertEquals(chapterCount, restored.books.single().chapters.size)
        assertEquals("第35000章", restored.books.single().chapters.last().title)
    }
}
