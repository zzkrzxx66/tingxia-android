package com.tingxia.app.download

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingxia.app.data.db.*
import com.tingxia.app.data.remote.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DownloadStorageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "offline-download-storage-test"
    private lateinit var db: TingXiaDatabase
    private fun open() = Room.databaseBuilder(context, TingXiaDatabase::class.java, dbName).build()
    @Before fun setup() { context.deleteDatabase(dbName); db = open() }
    @After fun teardown() { db.close(); context.deleteDatabase(dbName) }
    private fun row(key: String, state: String, order: Long) = OfflineDownload(key, 1, 1, "book", "chapter", "123", "456", "1", state, createdAt = order)

    @Test fun reopeningRecoversInterruptedRowsButPreservesPauseFailureAndNaturalOrder() = runBlocking {
        val dao = db.downloadDao()
        dao.insert(row("z", OfflineDownload.RUNNING, 1))
        dao.insert(row("a", OfflineDownload.QUEUED, 2))
        dao.insert(row("paused", OfflineDownload.PAUSED, 3))
        dao.insert(row("failed", OfflineDownload.FAILED, 4))
        db.close(); db = open()
        db.downloadDao().recoverInterrupted()
        assertEquals("z", db.downloadDao().next()!!.key)
        db.downloadDao().delete("z")
        assertEquals("a", db.downloadDao().next()!!.key)
        assertEquals(OfflineDownload.PAUSED, db.downloadDao().get("paused")!!.state)
        assertEquals(OfflineDownload.FAILED, db.downloadDao().get("failed")!!.state)
    }
    @Test fun removingBookKeepsItsDownloadManageableAndLateUpdateCannotRecreateDeletedTask() = runBlocking {
        val id = db.bookDao().insertBook(BookEntity(id = 1, title = "book", rootUri = "test:download-book"))
        val download = row("orphan", OfflineDownload.RUNNING, 1)
        db.downloadDao().insert(download)
        db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id=?", arrayOf(id))
        assertNotNull(db.downloadDao().get(download.key))
        db.downloadDao().delete(download.key)
        db.downloadDao().update(download.copy(state = OfflineDownload.QUEUED))
        assertNull(db.downloadDao().get(download.key))
    }
    @Test fun timelineSurvivesStoreRecreationAndIsIsolatedByVoice() = runBlocking {
        val key = "test-offline-timeline-voice-1"
        val other = "test-offline-timeline-voice-2"
        val timeline = FqChapterTimeline("第一章", true, listOf(FqTimelineParagraph(0, 0, false, "测试正文")),
            listOf(FqTimelineSentence(0, 1000, "测试正文", listOf(FqTimelineSpan(0, 0, 4)))))
        val store = OfflineTextStore(context)
        try {
            store.write(key, timeline)
            assertEquals(timeline, OfflineTextStore(context).read(key))
            assertNull(store.read(other))
            store.remove(key); assertNull(store.read(key))
        } finally { store.remove(key); store.remove(other) }
    }
    @Test fun damagedTextCanBeRemovedAndDownloadedAgain() = runBlocking {
        val key = "test-corrupt-offline"
        val store = OfflineTextStore(context)
        val timeline = FqChapterTimeline("chapter", false, emptyList(), emptyList())
        try {
            store.write(key, timeline)
            val name = java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } + ".json"
            File(context.filesDir, "offline_text/$name").writeText("truncated")
            assertNull(OfflineTextStore(context).read(key))
            store.write(key, timeline); assertEquals(timeline, store.read(key))
        } finally { store.remove(key) }
    }
}
