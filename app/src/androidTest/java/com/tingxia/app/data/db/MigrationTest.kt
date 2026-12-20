package com.tingxia.app.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tingxia.app.data.db.migration.MIGRATION_1_2
import com.tingxia.app.data.db.migration.MIGRATION_2_3
import com.tingxia.app.data.db.migration.MIGRATION_3_4
import com.tingxia.app.data.db.migration.MIGRATION_4_5
import com.tingxia.app.data.db.migration.MIGRATION_5_6
import com.tingxia.app.data.db.migration.MIGRATION_6_7
import com.tingxia.app.data.db.migration.MIGRATION_7_8
import com.tingxia.app.data.db.migration.MIGRATION_8_9
import com.tingxia.app.data.db.migration.MIGRATION_9_10
import com.tingxia.app.data.db.migration.MIGRATION_11_12
import com.tingxia.app.data.db.migration.MIGRATION_10_11
import com.tingxia.app.data.db.migration.MIGRATION_18_19
import com.tingxia.app.music.data.MIGRATION_12_13
import com.tingxia.app.music.data.MIGRATION_13_14
import com.tingxia.app.music.data.MIGRATION_15_16
import com.tingxia.app.music.data.MIGRATION_16_17
import com.tingxia.app.music.data.MIGRATION_17_18
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val testDb = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        TingXiaDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test fun migrate17To18_preservesPlaylistEditsAndStartsWithoutSubscriptions() {
        helper.createDatabase(testDb, 17).apply {
            execSQL("""INSERT INTO music_playlists (id,name,createdAt,revision,syncMode,syncStatus,lastSyncedAt,baselineReady,paused,sortOrder,customCover)
                VALUES (8,'Edited playlist',12,4,'LOCAL','IDLE',0,0,0,3,'https://example.test/cover.jpg')""")
            close()
        }
        helper.runMigrationsAndValidate(testDb, 18, true, com.tingxia.app.music.data.MIGRATION_17_18).apply {
            query("SELECT name,customCover,sortOrder,revision,remoteCollection,remoteSeen FROM music_playlists WHERE id=8").use {
                assertTrue(it.moveToFirst()); assertEquals("Edited playlist", it.getString(0)); assertEquals("https://example.test/cover.jpg", it.getString(1))
                assertEquals(3L, it.getLong(2)); assertEquals(4L, it.getLong(3)); assertTrue(it.isNull(4)); assertEquals("[]", it.getString(5))
            }
            close()
        }
    }
    @Test fun migrate16To17_preservesPlaylistsAndAddsCoverAndOrder() {
        helper.createDatabase(testDb, 16).apply {
            execSQL("""INSERT INTO music_playlists (id,name,createdAt,revision,syncMode,syncStatus,lastSyncedAt,baselineReady,paused)
                VALUES (8,'Original playlist',12,0,'LOCAL','IDLE',0,0,0)""")
            close()
        }
        helper.runMigrationsAndValidate(testDb, 17, true, com.tingxia.app.music.data.MIGRATION_16_17).apply {
            query("SELECT name,customCover,sortOrder FROM music_playlists WHERE id=8").use {
                assertTrue(it.moveToFirst()); assertEquals("Original playlist", it.getString(0)); assertTrue(it.isNull(1)); assertEquals(0L, it.getLong(2))
            }
            execSQL("UPDATE music_playlists SET customCover='https://example.test/cover.jpg',sortOrder=4 WHERE id=8")
            query("SELECT customCover,sortOrder FROM music_playlists WHERE id=8").use {
                assertTrue(it.moveToFirst()); assertEquals("https://example.test/cover.jpg", it.getString(0)); assertEquals(4L, it.getLong(1))
            }
            close()
        }
    }

    @Test fun migrate14To15_preservesMusicAndCreatesRecoverableDownloads() {
        helper.createDatabase(testDb, 14).apply {
            execSQL("""INSERT INTO music_tracks (id, platform, videoId, partId, aid, title, artist, creatorId, cover, durationMs, partIndex,
                lyrics, lyricOffsetMs, manualLyrics, metadataRevision, lastPlayedAt)
                VALUES ('test', 'BILIBILI', 'test', '1', 1, 'song', 'artist', '', '', 1000, 1, 'lyrics', 0, 1, 0, 20)""")
            close()
        }
        helper.runMigrationsAndValidate(testDb, 15, true, com.tingxia.app.download.MIGRATION_14_15).apply {
            query("SELECT title, lyrics FROM music_tracks").use { assertTrue(it.moveToFirst()); assertEquals("song", it.getString(0)); assertEquals("lyrics", it.getString(1)) }
            execSQL("""INSERT INTO offline_downloads (`key`,bookId,chapterId,bookTitle,chapterTitle,audioBookId,itemId,toneId,state,bytes,saveText,textSaved,textSynced,createdAt)
                VALUES ('test',1,1,'book','chapter','123','456','1','RUNNING',100,1,0,0,1)""")
            query("SELECT bytes FROM offline_downloads").use { assertTrue(it.moveToFirst()); assertEquals(100L, it.getLong(0)) }
            close()
        }
    }

    @Test fun migrate15To16_preservesExistingSongsAndAllowsPluginMetadata() {
        helper.createDatabase(testDb, 15).apply {
            execSQL("""INSERT INTO music_tracks (id,platform,videoId,partId,aid,title,artist,creatorId,cover,durationMs,partIndex,
                lyricOffsetMs,manualLyrics,metadataRevision,lastPlayedAt)
                VALUES ('BILIBILI:BV1q4FTeBEMj:1','BILIBILI','BV1q4FTeBEMj','1',0,'old song','','','',1000,1,0,0,0,30)""")
            execSQL("""INSERT INTO music_queue (id,payload,updatedAt) VALUES (1,'preserved queue',30)""")
            close()
        }
        helper.runMigrationsAndValidate(testDb, 16, true, com.tingxia.app.music.data.MIGRATION_15_16).apply {
            query("SELECT title,pluginData,lastPlayedAt FROM music_tracks").use {
                assertTrue(it.moveToFirst()); assertEquals("old song", it.getString(0)); assertTrue(it.isNull(1)); assertEquals(30L, it.getLong(2))
            }
            query("SELECT payload FROM music_queue").use { assertTrue(it.moveToFirst()); assertEquals("preserved queue", it.getString(0)) }
            execSQL("""UPDATE music_tracks SET pluginData='{"id":"42","platform":"Fixture","opaque":{"key":"value"}}'""")
            query("SELECT pluginData FROM music_tracks").use { assertTrue(it.moveToFirst()); assertTrue(it.getString(0).contains("opaque")) }
            close()
        }
    }

    @Test fun migrate13To14_preservesCorrectionsAndAddsMetadataDefaults() {
        helper.createDatabase(testDb, 13).apply {
            execSQL("""INSERT INTO music_tracks (id, platform, videoId, partId, aid, title, artist, creatorId, cover, durationMs, partIndex,
                customTitle, lyrics, lyricSource, lyricOffsetMs, manualLyrics, metadataRevision, lastPlayedAt)
                VALUES ('BILIBILI:BV1xx411c7mD:123', 'BILIBILI', 'BV1xx411c7mD', '123', 1, 'original', 'up', '', '', 100000, 1,
                'custom', '[00:01]test', 'local', 500, 1, 7, 20)""")
            close()
        }
        helper.runMigrationsAndValidate(testDb, 14, true, MIGRATION_13_14).apply {
            query("SELECT customTitle, lyricOffsetMs, metadataRevision, autoMatchEnabled, sourceRevision, matchedCover FROM music_tracks").use {
                assertTrue(it.moveToFirst()); assertEquals("custom", it.getString(0)); assertEquals(500L, it.getLong(1))
                assertEquals(7L, it.getLong(2)); assertEquals(1, it.getInt(3)); assertEquals(0L, it.getLong(4)); assertTrue(it.isNull(5))
            }
            close()
        }
    }

    @Test
    fun migrate1To2_addsListenedDurationAndBackfills_withoutUniqueIndex() {
        helper.createDatabase(testDb, 1).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, createdAt, needsReauth
                ) VALUES (
                    1, 't', NULL, NULL, 'content://tree/x', 6000, 1,
                    2, 500, 0, 0
                )
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO chapters (id, bookId, title, uri, `index`, durationMs, fileName)
                VALUES
                    (1, 1, 'c1', 'u1', 0, 1000, '01.mp3'),
                    (2, 1, 'c2', 'u2', 1, 2000, '02.mp3'),
                    (3, 1, 'c3', 'u3', 2, 3000, '03.mp3')
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 2, true, MIGRATION_1_2).apply {
            query("SELECT listenedDurationMs FROM books WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1500L, c.getLong(0))
            }
            query("PRAGMA index_list('books')").use { c ->
                var foundRoot = false
                while (c.moveToNext()) {
                    val name = c.getString(c.getColumnIndex("name"))
                    if (name != null && name.contains("rootUri")) foundRoot = true
                }
                assertFalse("v2 must not require rootUri unique index", foundRoot)
            }
            close()
        }
    }

    @Test
    fun migrate2To3_keepsMostRecentlyPlayedDuplicate() {
        helper.createDatabase(testDb, 2).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, listenedDurationMs, createdAt, needsReauth
                ) VALUES
                    (1, 'old', NULL, NULL, 'content://tree/dup', 0, 10, 10, 1, 10, 0, 0),
                    (2, 'current', NULL, NULL, 'content://tree/dup', 0, 999, 11, 500, 1500, 0, 0)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO chapters (id, bookId, title, uri, `index`, durationMs, fileName)
                VALUES
                    (10, 1, 'c', 'u', 0, 1000, 'a.mp3'),
                    (11, 2, 'c', 'u', 0, 1000, 'b.mp3')
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 3, true, MIGRATION_2_3).apply {
            query("SELECT COUNT(*) FROM books").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            query("SELECT id, title, listenedDurationMs FROM books").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(2L, c.getLong(0))
                assertEquals("current", c.getString(1))
                assertEquals(1500L, c.getLong(2))
            }
            query("SELECT COUNT(*) FROM chapters").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            close()
        }
    }

    @Test
    fun migrate2To3_whenUniqueIndexAlreadyPresent_isIdempotent() {
        helper.createDatabase(testDb, 2).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, listenedDurationMs, createdAt, needsReauth
                ) VALUES (1, 'only', NULL, NULL, 'content://tree/z', 0, 1, NULL, 0, 0, 0, 0)
                """.trimIndent(),
            )
            execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_books_rootUri` ON `books` (`rootUri`)",
            )
            close()
        }
        helper.runMigrationsAndValidate(testDb, 3, true, MIGRATION_2_3).apply {
            query("SELECT COUNT(*) FROM books").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            close()
        }
    }

    @Test
    fun migrate2To3_appliesAllDedupeTieBreakers() {
        helper.createDatabase(testDb, 2).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, listenedDurationMs, createdAt, needsReauth
                ) VALUES
                    (1, 'older-play', NULL, NULL, 'content://tree/tie', 0, 90, NULL, 9999, 9999, 0, 0),
                    (2, 'more-listened', NULL, NULL, 'content://tree/tie', 0, 100, NULL, 10, 2000, 0, 0),
                    (3, 'higher-position', NULL, NULL, 'content://tree/tie', 0, 100, NULL, 20, 2000, 0, 0),
                    (4, 'higher-id', NULL, NULL, 'content://tree/tie', 0, 100, NULL, 20, 2000, 0, 0)
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 3, true, MIGRATION_2_3).apply {
            query("SELECT id, title FROM books").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(4L, c.getLong(0))
                assertEquals("higher-id", c.getString(1))
                assertFalse(c.moveToNext())
            }
            close()
        }
    }

    @Test
    fun migrate1To3_viaFullChain() {
        helper.createDatabase(testDb, 1).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, createdAt, needsReauth
                ) VALUES (
                    1, 't', NULL, NULL, 'content://tree/y', 1000, 1,
                    1, 100, 0, 0
                )
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO chapters (id, bookId, title, uri, `index`, durationMs, fileName)
                VALUES (1, 1, 'c1', 'u1', 0, 1000, '01.mp3')
                """.trimIndent(),
            )
            close()
        }
        helper.runMigrationsAndValidate(testDb, 3, true, MIGRATION_1_2, MIGRATION_2_3).apply {
            query("SELECT listenedDurationMs FROM books WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(100L, c.getLong(0))
            }
            close()
        }
    }

    @Test
    fun migrate3To4_addsBookmarksAndChapterIdentityFields() {
        helper.createDatabase(testDb, 3).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, listenedDurationMs, createdAt, needsReauth
                ) VALUES (1, 't', NULL, NULL, 'content://tree/z', 1000, 1, 1, 10, 10, 0, 0)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO chapters (id, bookId, title, uri, `index`, durationMs, fileName)
                VALUES (1, 1, 'c1', 'u1', 0, 1000, '01.mp3')
                """.trimIndent(),
            )
            close()
        }
        helper.runMigrationsAndValidate(testDb, 4, true, MIGRATION_3_4).apply {
            query("SELECT relativePath, stableKey, playbackSpeed, autoPlayNext FROM books, chapters WHERE books.id=1 AND chapters.id=1").use { c ->
                // just ensure query works; relativePath backfilled
            }
            query("SELECT relativePath FROM chapters WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("01.mp3", c.getString(0))
            }
            query("SELECT name FROM sqlite_master WHERE type='table' AND name='bookmarks'").use { c ->
                assertTrue(c.moveToFirst())
            }
            close()
        }
    }

    @Test
    fun migrate4To5_addsSkipOffsetsWithZeroDefaults() {
        helper.createDatabase(testDb, 4).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, listenedDurationMs, createdAt,
                    needsReauth, playbackSpeed, autoPlayNext, lastScannedAt
                ) VALUES (
                    1, 't', NULL, NULL, 'content://tree/z', 1000, 1,
                    NULL, 10, 10, 0, 0, NULL, 1, 0
                )
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 5, true, MIGRATION_4_5).apply {
            query("SELECT skipIntroMs, skipOutroMs FROM books WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0L, c.getLong(0))
                assertEquals(0L, c.getLong(1))
            }
            close()
        }
    }

    @Test
    fun migrate7To8_addsChapterClipsAndListenSessions() {
        helper.createDatabase(testDb, 7).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, listenedDurationMs, createdAt,
                    needsReauth, playbackSpeed, autoPlayNext, lastScannedAt, skipIntroMs,
                    skipOutroMs, sourceType, description, category, wordCount
                ) VALUES (
                    1, 't', NULL, NULL, 'content://tree/m4b', 1000, 1,
                    NULL, 0, 0, 0, 0, NULL, 1, 0, 0, 0, 'LOCAL', NULL, NULL, 0
                )
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO chapters (
                    id, bookId, title, uri, `index`, durationMs, fileName, relativePath,
                    fileSize, completionState
                ) VALUES (1, 1, 'c1', 'u1', 0, 1000, 'book.m4b', 'book.m4b', 100, 0)
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 8, true, MIGRATION_7_8).apply {
            query("SELECT clipStartMs, clipEndMs FROM chapters WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.isNull(0))
                assertTrue(c.isNull(1))
            }
            // listen_sessions must accept writes after migration.
            execSQL(
                "INSERT INTO listen_sessions (bookId, dayStartMs, listenedMs) VALUES (1, 0, 5000)",
            )
            query("SELECT listenedMs FROM listen_sessions WHERE bookId = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(5000L, c.getLong(0))
            }
            close()
        }
    }

    @Test
    fun migrate8To9_addsCachedFlag() {
        helper.createDatabase(testDb, 8).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, listenedDurationMs, createdAt,
                    needsReauth, playbackSpeed, autoPlayNext, lastScannedAt, skipIntroMs,
                    skipOutroMs, sourceType, description, category, wordCount
                ) VALUES (
                    1, 't', NULL, NULL, 'content://tree/x', 1000, 1,
                    NULL, 0, 0, 0, 0, NULL, 1, 0, 0, 0, 'LOCAL', NULL, NULL, 0
                )
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO chapters (
                    id, bookId, title, uri, `index`, durationMs, fileName, relativePath,
                    fileSize, completionState
                ) VALUES (1, 1, 'c1', 'u1', 0, 1000, 'a.mp3', 'a.mp3', 100, 0)
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 9, true, MIGRATION_8_9).apply {
            query("SELECT isCached FROM chapters WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            execSQL("UPDATE chapters SET isCached = 1 WHERE id = 1")
            query("SELECT isCached FROM chapters WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            close()
        }
    }

    @Test
    fun migrate9To10_addsOnlineMetaSyncColumns() {
        helper.createDatabase(testDb, 9).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, listenedDurationMs, createdAt,
                    needsReauth, playbackSpeed, autoPlayNext, lastScannedAt, skipIntroMs,
                    skipOutroMs, sourceType, description, category, wordCount
                ) VALUES (
                    1, 't', NULL, NULL, 'content://tree/x', 1000, 1,
                    NULL, 0, 0, 0, 0, NULL, 1, 0, 0, 0, 'LOCAL', NULL, NULL, 0
                )
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 10, true, MIGRATION_9_10).apply {
            query("SELECT metaSyncSourceId, metaSyncedAt, metaSyncBackup FROM books WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.isNull(0))
                assertEquals(0L, c.getLong(1))
                assertTrue(c.isNull(2))
            }
            execSQL(
                "UPDATE books SET metaSyncSourceId = '7143', metaSyncedAt = 99, " +
                    "metaSyncBackup = 'tx-meta-backup/1' WHERE id = 1",
            )
            query("SELECT metaSyncSourceId, metaSyncedAt FROM books WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("7143", c.getString(0))
                assertEquals(99L, c.getLong(1))
            }
            close()
        }
    }

    @Test
    fun migrate10To11_addsRemoteCatalogueColumns() {
        helper.createDatabase(testDb, 10).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, listenedDurationMs, createdAt,
                    needsReauth, playbackSpeed, autoPlayNext, lastScannedAt, skipIntroMs,
                    skipOutroMs, sourceType, description, category, wordCount,
                    metaSyncSourceId, metaSyncedAt, metaSyncBackup
                ) VALUES (
                    1, 't', NULL, NULL, 'fqnovel://7088', 1000, 1,
                    NULL, 0, 0, 0, 0, NULL, 1, 0, 0, 0, 'FQNOVEL', NULL, NULL, 0,
                    NULL, 0, NULL
                )
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 11, true, MIGRATION_10_11).apply {
            query(
                "SELECT remoteScore, remoteListenCount, remoteFinished, remoteLastChapterTitle, " +
                    "remoteUpdateCheckedAt, remoteNewChapterCount FROM books WHERE id = 1",
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.isNull(0))
                assertEquals(0L, c.getLong(1))
                assertTrue(c.isNull(2))
                assertTrue(c.isNull(3))
                assertEquals(0L, c.getLong(4))
                assertEquals(0, c.getInt(5))
            }
            execSQL(
                "UPDATE books SET remoteScore = '9.4', remoteListenCount = 552683, " +
                    "remoteFinished = 1, remoteLastChapterTitle = '番外 007', " +
                    "remoteUpdateCheckedAt = 1700, remoteNewChapterCount = 3 WHERE id = 1",
            )
            query(
                "SELECT remoteScore, remoteListenCount, remoteFinished, remoteNewChapterCount " +
                    "FROM books WHERE id = 1",
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("9.4", c.getString(0))
                assertEquals(552683L, c.getLong(1))
                assertEquals(1, c.getInt(2))
                assertEquals(3, c.getInt(3))
            }
            close()
        }
    }


    @Test
    fun migrate11To12_convertsPositionsAndAggregatesListeningWithoutLoss() {
        helper.createDatabase(testDb, 11).apply {
            // Fresh Room schemas have no SQL defaults; fill every non-null field explicitly.
            execSQL("""INSERT INTO books (id, title, rootUri, totalDurationMs, lastPlayedAt, currentChapterId,
                currentPositionMs, listenedDurationMs, createdAt, needsReauth, autoPlayNext, lastScannedAt,
                skipIntroMs, skipOutroMs, sourceType, wordCount, metaSyncedAt, remoteListenCount, remoteUpdateCheckedAt, remoteNewChapterCount)
                VALUES (1, 'book', 'root', 10000, 1, 1, 1000, 1000, 1, 0, 1, 0, 2000, 3000, 'LOCAL', 0, 0, 0, 0, 0)""")
            execSQL("""INSERT INTO chapters (id, bookId, title, uri, `index`, durationMs, fileName, relativePath, fileSize, completionState, isCached)
                VALUES (1, 1, 'chapter', 'uri', 0, 10000, 'file', 'file', 1, 1, 0)""")
            execSQL("INSERT INTO bookmarks (id, bookId, chapterId, positionMs, createdAt) VALUES (1, 1, 1, 1200, 1)")
            execSQL("INSERT INTO listen_sessions (bookId, dayStartMs, listenedMs) VALUES (1, 0, 500), (1, 0, 600), (1, 86400000, 700)")
            close()
        }
        helper.runMigrationsAndValidate(testDb, 12, true, MIGRATION_11_12).apply {
            query("SELECT currentPositionMs, listenedDurationMs FROM books WHERE id = 1").use {
                assertTrue(it.moveToFirst()); assertEquals(3000L, it.getLong(0)); assertEquals(3000L, it.getLong(1))
            }
            query("SELECT positionMs FROM bookmarks WHERE id = 1").use { assertTrue(it.moveToFirst()); assertEquals(3200L, it.getLong(0)) }
            query("SELECT COUNT(*), SUM(listenedMs) FROM listen_sessions").use {
                assertTrue(it.moveToFirst()); assertEquals(2, it.getInt(0)); assertEquals(1800L, it.getLong(1))
            }
            query("SELECT listenedMs FROM listen_sessions WHERE dayStartMs = 0").use {
                assertTrue(it.moveToFirst()); assertEquals(1100L, it.getLong(0))
            }
            close()
        }
    }

    @Test
    fun migrate12To13_preservesBookProgressAndAddsEmptyMusicLibrary() {
        helper.createDatabase(testDb, 12).apply {
            execSQL("""INSERT INTO books (id, title, rootUri, totalDurationMs, lastPlayedAt, currentChapterId,
                currentPositionMs, listenedDurationMs, createdAt, needsReauth, autoPlayNext, lastScannedAt,
                skipIntroMs, skipOutroMs, sourceType, wordCount, metaSyncedAt, remoteListenCount, remoteUpdateCheckedAt, remoteNewChapterCount)
                VALUES (1, 'book', 'root', 10000, 1, 1, 3500, 3500, 1, 0, 1, 0, 2000, 3000, 'LOCAL', 0, 0, 0, 0, 0)""")
            execSQL("""INSERT INTO chapters (id, bookId, title, uri, `index`, durationMs, fileName, relativePath, fileSize, completionState, isCached)
                VALUES (1, 1, 'chapter', 'uri', 0, 10000, 'file', 'file', 1, 1, 0)""")
            execSQL("INSERT INTO bookmarks (id, bookId, chapterId, positionMs, createdAt) VALUES (1, 1, 1, 3600, 1)")
            execSQL("INSERT INTO listen_sessions (bookId, dayStartMs, listenedMs) VALUES (1, 0, 750)")
            close()
        }
        helper.runMigrationsAndValidate(testDb, 13, true, MIGRATION_12_13).apply {
            query("SELECT currentPositionMs, listenedDurationMs, skipIntroMs, skipOutroMs FROM books WHERE id = 1").use {
                assertTrue(it.moveToFirst())
                assertEquals(3500L, it.getLong(0)); assertEquals(3500L, it.getLong(1))
                assertEquals(2000L, it.getLong(2)); assertEquals(3000L, it.getLong(3))
            }
            query("SELECT positionMs FROM bookmarks WHERE id = 1").use {
                assertTrue(it.moveToFirst()); assertEquals(3600L, it.getLong(0))
            }
            query("SELECT SUM(listenedMs) FROM listen_sessions").use {
                assertTrue(it.moveToFirst()); assertEquals(750L, it.getLong(0))
            }
            query("SELECT COUNT(*) FROM music_tracks").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
            query("SELECT COUNT(*) FROM music_playlists").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
            close()
        }
    }

    @Test
    fun migrate1To15_viaFullChain_preservesUserBookAndSchemaIntegrity() {
        helper.createDatabase(testDb, 1).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, createdAt, needsReauth
                ) VALUES (
                    1, '旧版书籍', '作者', NULL, 'content://tree/legacy-full', 10000, 100,
                    1, 1500, 50, 0
                )
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO chapters (id, bookId, title, uri, `index`, durationMs, fileName)
                VALUES (1, 1, '第一章', 'content://doc/ch1', 0, 10000, '01.mp3')
                """.trimIndent(),
            )
            close()
        }
        helper.runMigrationsAndValidate(
            testDb,
            15,
            true,
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            com.tingxia.app.download.MIGRATION_14_15,
        ).apply {
            query("SELECT title, currentPositionMs, sourceType FROM books WHERE id = 1").use {
                assertTrue(it.moveToFirst())
                assertEquals("旧版书籍", it.getString(0))
                assertEquals(1500L, it.getLong(1))
                assertEquals("LOCAL", it.getString(2))
            }
            query("SELECT COUNT(*) FROM offline_downloads").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
            query("SELECT COUNT(*) FROM music_tracks").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
            close()
        }
    }

    @Test
    fun migrate18To19_createsHighFrequencyIndicesAndPreservesData() {
        helper.createDatabase(testDb, 18).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, rootUri, totalDurationMs, lastPlayedAt, currentChapterId,
                    currentPositionMs, listenedDurationMs, createdAt, needsReauth, autoPlayNext,
                    lastScannedAt, skipIntroMs, skipOutroMs, sourceType, wordCount, metaSyncedAt,
                    remoteListenCount, remoteUpdateCheckedAt, remoteNewChapterCount
                ) VALUES (
                    1, '索引测试书', 'content://tree/idx', 60000, 12345, NULL,
                    0, 0, 100, 0, 1, 0, 0, 0, 'LOCAL', 0, 0, 0, 0, 0
                )
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO chapters (
                    id, bookId, title, uri, `index`, durationMs, fileName, relativePath,
                    fileSize, completionState, remoteItemId, isCached
                ) VALUES (1, 1, '第1章', 'content://doc/1', 0, 60000, '01.mp3', '01.mp3', 100, 1, 'r-1', 0)
                """.trimIndent(),
            )
            execSQL("INSERT INTO bookmarks (id, bookId, chapterId, positionMs, createdAt) VALUES (1, 1, 1, 5000, 200)")
            execSQL(
                """
                INSERT INTO music_tracks (
                    id, platform, videoId, partId, aid, title, artist, creatorId, cover,
                    durationMs, partIndex, lyricOffsetMs, manualLyrics, metadataRevision, lastPlayedAt
                ) VALUES ('BILIBILI:BV1:1', 'BILIBILI', 'BV1', '1', 0, 'song', '', '', '', 1000, 1, 0, 0, 0, 999)
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 19, true, MIGRATION_18_19).apply {
            val expectedIndices = setOf(
                "index_books_lastPlayedAt",
                "index_books_sourceType",
                "index_chapters_bookId_completionState",
                "index_chapters_bookId_remoteItemId",
                "index_bookmarks_bookId_chapterId_createdAt",
                "index_music_tracks_lastPlayedAt",
            )
            val actualIndices = mutableSetOf<String>()
            query("SELECT name FROM sqlite_master WHERE type = 'index'").use { c ->
                while (c.moveToNext()) {
                    actualIndices += c.getString(0)
                }
            }
            expectedIndices.forEach { name ->
                assertTrue("missing expected index: $name", name in actualIndices)
            }
            query("SELECT title, lastPlayedAt FROM books WHERE id = 1").use {
                assertTrue(it.moveToFirst())
                assertEquals("索引测试书", it.getString(0))
                assertEquals(12345L, it.getLong(1))
            }
            close()
        }
    }

    @Test
    fun migrate1To19_viaFullChain_preservesUserBookAndSchemaIntegrity() {
        helper.createDatabase(testDb, 1).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, title, author, coverPath, rootUri, totalDurationMs, lastPlayedAt,
                    currentChapterId, currentPositionMs, createdAt, needsReauth
                ) VALUES (
                    1, '全链路迁移书', '作者', NULL, 'content://tree/legacy-v19', 10000, 100,
                    1, 1500, 50, 0
                )
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO chapters (id, bookId, title, uri, `index`, durationMs, fileName)
                VALUES (1, 1, '第一章', 'content://doc/ch1', 0, 10000, '01.mp3')
                """.trimIndent(),
            )
            close()
        }
        helper.runMigrationsAndValidate(
            testDb,
            19,
            true,
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            com.tingxia.app.download.MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18,
            MIGRATION_18_19,
        ).apply {
            query("SELECT title, currentPositionMs, sourceType FROM books WHERE id = 1").use {
                assertTrue(it.moveToFirst())
                assertEquals("全链路迁移书", it.getString(0))
                assertEquals(1500L, it.getLong(1))
                assertEquals("LOCAL", it.getString(2))
            }
            query("SELECT COUNT(*) FROM offline_downloads").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
            query("SELECT COUNT(*) FROM music_tracks").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
            close()
        }
    }
}
