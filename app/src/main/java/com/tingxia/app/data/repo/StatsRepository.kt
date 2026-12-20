package com.tingxia.app.data.repo

import com.tingxia.app.data.db.BookDao
import com.tingxia.app.data.db.BookListening
import com.tingxia.app.data.db.DailyListening
import com.tingxia.app.data.db.ListenSessionDao
import com.tingxia.app.data.db.ListenSessionEntity
import androidx.room.InvalidationTracker
import com.tingxia.app.data.db.TingXiaDatabase
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

data class ListeningStats(
    val totalListenedMs: Long,
    val weekListenedMs: Long,
    val todayListenedMs: Long,
    val completedBooks: Int,
    val totalBooks: Int,
    val daily: List<DailyListening>,
    val topBooks: List<BookListening>,
)

@Singleton
class StatsRepository @Inject constructor(
    private val listenSessionDao: ListenSessionDao,
    private val bookDao: BookDao,
    private val database: TingXiaDatabase,
) {
    private val mutex = Mutex()

    /**
     * Records real listening time. [wallDeltaMs] is elapsed wall-clock time from the
     * playback ticker (already accounts for the current speed); split across local
     * calendar days when it spans midnight.
     */
    suspend fun recordListening(bookId: Long, wallDeltaMs: Long, nowMs: Long = System.currentTimeMillis()) {
        if (bookId <= 0L || wallDeltaMs <= 0L) return
        mutex.withLock {
            withContext(Dispatchers.IO) {
                var remaining = wallDeltaMs
                var cursor = nowMs - wallDeltaMs
                // Guard against pathological values; a ticker delta should be seconds.
                if (remaining > MAX_SESSION_DELTA_MS) {
                    remaining = MAX_SESSION_DELTA_MS
                    cursor = nowMs - remaining
                }
                while (remaining > 0L) {
                    val dayStart = dayStartMs(cursor)
                    val dayEnd = shiftDay(dayStart, 1)
                    val chunk = minOf(remaining, dayEnd - cursor).coerceAtLeast(1L)
                    listenSessionDao.accumulate(
                        ListenSessionEntity(
                            bookId = bookId,
                            dayStartMs = dayStart,
                            listenedMs = chunk,
                        ),
                    )
                    remaining -= chunk
                    cursor += chunk
                }
            }
        }
    }

    suspend fun stats(today: Long = dayStartMs(System.currentTimeMillis())): ListeningStats = withContext(Dispatchers.IO) {
        val totals = listeningTotals(listenSessionDao.totalListenedMs(),
            listenSessionDao.dailyTotalsSince(shiftDay(today, -6)), today)
        ListeningStats(totals.totalListenedMs, totals.weekListenedMs, totals.todayListenedMs,
            bookDao.countCompleted(), bookDao.countAll(), totals.daily, listenSessionDao.topBooks(5))
    }

    /** Pure-read report stream debounced to avoid redundant recalculations during rapid writes. */
    @OptIn(FlowPreview::class)
    fun observeReport(days: Flow<Long> = currentDays()): Flow<ListeningReport> = combine(
        flow {
            var first = true
            callbackFlow {
                val observer = object : InvalidationTracker.Observer(
                    "books",
                    "chapters",
                    "listen_sessions",
                    "music_listen_daily",
                    "music_tracks",
                ) {
                    override fun onInvalidated(tables: Set<String>) { trySend(Unit) }
                }
                database.invalidationTracker.addObserver(observer)
                trySend(Unit)
                awaitClose { database.invalidationTracker.removeObserver(observer) }
            }
                .conflate()
                .debounce {
                    if (first) {
                        first = false
                        0L
                    } else {
                        250L
                    }
                }
                .collect { emit(it) }
        },
        days.distinctUntilChanged(),
    ) { _, today ->
        val music = database.musicDao()
        ListeningReport(
            today,
            stats(today),
            listeningTotals(
                music.totalListeningMs(),
                music.dailyListeningSince(shiftDay(today, -6)),
                today,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private fun currentDays(): Flow<Long> = flow {
        while (true) {
            val now = System.currentTimeMillis()
            val day = dayStartMs(now)
            emit(day)
            // Wake at midnight; also notice clock/time-zone changes while the screen stays open.
            delay((shiftDay(day, 1) - now).coerceIn(1L, 30_000L))
        }
    }

    companion object {
        private const val MAX_SESSION_DELTA_MS = 24 * 3600_000L

        fun shiftDay(dayStart: Long, days: Int): Long = Calendar.getInstance().run {
            timeInMillis = dayStart
            add(Calendar.DATE, days)
            timeInMillis
        }

        fun dayStartMs(epochMs: Long): Long {
            val cal = Calendar.getInstance()
            cal.timeInMillis = epochMs
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
    }
}
