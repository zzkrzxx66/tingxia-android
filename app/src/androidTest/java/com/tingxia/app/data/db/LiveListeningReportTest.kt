package com.tingxia.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingxia.app.data.repo.ListeningReport
import com.tingxia.app.data.repo.StatsRepository
import com.tingxia.app.music.data.MusicListenDaily
import com.tingxia.app.music.data.MusicTrackEntity
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveListeningReportTest {
    private lateinit var db: TingXiaDatabase
    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), TingXiaDatabase::class.java).build()
    }
    @After fun close() = db.close()

    @Test fun listeningWritesDeletionAndMidnightRefreshAnAlreadyOpenReport() = runBlocking {
        val today = StatsRepository.dayStartMs(System.currentTimeMillis())
        val days = MutableStateFlow(today)
        val reports = Channel<ListeningReport>(Channel.UNLIMITED)
        val repo = StatsRepository(db.listenSessionDao(), db.bookDao(), db)
        val job = launch { repo.observeReport(days).collect { reports.send(it) } }
        suspend fun awaitReport(matches: (ListeningReport) -> Boolean): ListeningReport = withTimeout(10_000) {
            var report = reports.receive()
            while (!matches(report)) report = reports.receive()
            report
        }
        try {
            awaitReport { it.all.totalListenedMs == 0L }
            val bookId = db.bookDao().insertBook(BookEntity(title = "book", rootUri = "test:stats"))
            repo.recordListening(bookId, 1000L, today + 60_000L)
            awaitReport { it.books.todayListenedMs == 1000L }
            db.musicDao().insertTrack(MusicTrackEntity(id = "test-music", platform = "BILIBILI", videoId = "BV1234567890", partId = "1", title = "song"))
            db.musicDao().recordListening(MusicListenDaily("test-music", today, 2000L))
            val both = awaitReport { it.all.totalListenedMs == 3000L }
            assertEquals(3000L, both.all.daily.single().listenedMs)
            days.value = StatsRepository.shiftDay(today, 1)
            val tomorrow = awaitReport { it.todayStartMs == days.value }
            assertEquals(0L, tomorrow.all.todayListenedMs)
            assertEquals(3000L, tomorrow.all.weekListenedMs)
            db.bookDao().deleteBook(bookId)
            val removed = awaitReport { it.books.totalListenedMs == 0L && it.all.totalListenedMs == 2000L }
            assertTrue(removed.books.topBooks.isEmpty())
        } finally { job.cancelAndJoin(); reports.close() }
    }
}
