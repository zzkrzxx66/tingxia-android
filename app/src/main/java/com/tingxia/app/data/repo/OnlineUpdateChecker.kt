package com.tingxia.app.data.repo

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tingxia.app.MainActivity
import com.tingxia.app.R
import com.tingxia.app.TingXiaApp
import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.BookSourceType
import com.tingxia.app.data.remote.FqNovelApi
import com.tingxia.app.ximalaya.XimalayaSessionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.marckuku.listentime.core.model.Page
import io.github.marckuku.listentime.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 追更: looks for chapters that appeared upstream after a book was added.
 *
 * Serial audiobooks keep publishing after import, and the catalogue snapshot taken at
 * import time never changed on its own. A check appends only new item ids, so existing
 * chapter rows — with their progress, bookmarks and custom titles — are left alone.
 */
@Singleton
class OnlineUpdateChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fqNovelApi: FqNovelApi,
    private val ximalayaSession: XimalayaSessionManager,
    private val bookRepository: BookRepository,
    private val preferences: UserPreferencesRepository,
) {

    private val backfills by lazy { context.getSharedPreferences("xmly_backfill", Context.MODE_PRIVATE) }
    private fun cursorKey(book: Book) = book.id.toString() + ":" + book.remoteAudioBookId
    private val sweepMutex = Mutex()
    private var retryAfterMs = 0L

    /** Check one book. Returns null when it is not an online book or the request failed. */
    suspend fun check(book: Book): BookRepository.RemoteUpdateResult? {
        if (!book.isRemote) return null
        val audioBookId = book.remoteAudioBookId?.takeIf { it.isNotBlank() } ?: return null
        return try {
            when (book.sourceType) {
                BookSourceType.XIMALAYA -> {
                    val creds = ximalayaSession.primaryCredentials()
                    val detail = ximalayaSession.album.detail(audioBookId)
                    val knownTrackIds = bookRepository.getRemoteItemIds(book.id)
                    val key = cursorKey(book)
                    var pending = 0
                    val fetched = collectXimalayaUpdateTracks(
                        knownTrackIds = knownTrackIds,
                        maxPages = MAX_XIMALAYA_UPDATE_PAGES,
                        resumePage = backfills.getInt(key, 0),
                        onPending = { pending = it },
                    ) { page ->
                        ximalayaSession.album.episodePage(
                            albumId = audioBookId,
                            page = page,
                            ascending = false,
                            recordDescending = detail.recordDescending,
                            credentials = creds,
                        )
                    }
                    if (fetched.isEmpty()) return null
                    // Advance the cursor only after the chapter transaction commits.
                    bookRepository.applyXimalayaCoreUpdate(book.id, detail, fetched.reversed(), includePaid = true).also {
                        if (it.checked) {
                            val edit = backfills.edit()
                            if (pending > 0) edit.putInt(key, pending) else edit.remove(key)
                            edit.apply()
                        }
                    }
                }
                BookSourceType.FQNOVEL -> {
                    val meta = if (book.isTtsVoice) fqNovelApi.novelMeta(audioBookId) else fqNovelApi.audioMeta(audioBookId)
                    val chapters = if (book.isTtsVoice) {
                        fqNovelApi.novelChapters(audioBookId)
                    } else {
                        fqNovelApi.audioChapters(audioBookId)
                    }
                    if (chapters.isEmpty()) return null
                    bookRepository.applyRemoteUpdate(book.id, chapters, meta, audioBookId, book.remoteToneId ?: "0")
                }
                BookSourceType.LOCAL -> null
            }
        } catch (error: CancellationException) { throw error } catch (_: Exception) { null }
    }

    suspend fun check(bookId: Long): BookRepository.RemoteUpdateResult? =
        bookRepository.getBook(bookId)?.let { check(it) }

    data class SweepSummary(
        val totalCandidates: Int,
        val succeededCount: Int,
        val updatedBooks: Int,
        val addedChapters: Int,
    )

    /**
     * Check every unfinished online book, at most once per configured interval (or [minIntervalMs]).
     * Runs on app start and foreground resume, costing zero requests while within the throttle window.
     */
    suspend fun sweep(
        minIntervalMs: Long? = null,
        force: Boolean = false,
    ): List<BookRepository.RemoteUpdateResult> = sweepMutex.withLock {
        if (!force && !preferences.updateCheckEnabled.first()) return@withLock emptyList()
        val now = System.currentTimeMillis()
        val effectiveIntervalMs = (minIntervalMs ?: (preferences.updateCheckIntervalHours.first() * 60L * 60L * 1000L))
            .coerceAtLeast(60_000L)
        val last = preferences.lastUpdateSweepAt.first()
        if (!force && (now < retryAfterMs || (last > 0L && now >= last && now - last < effectiveIntervalMs))) {
            return@withLock emptyList()
        }
        runSweepLocked(now).second
    }

    /** Manually check every unfinished online book immediately, bypassing the interval throttle. */
    suspend fun sweepNow(): SweepSummary = sweepMutex.withLock {
        runSweepLocked(System.currentTimeMillis()).first
    }

    private suspend fun runSweepLocked(
        now: Long,
    ): Pair<SweepSummary, List<BookRepository.RemoteUpdateResult>> {
        val books = bookRepository.getRemoteBooks().filter {
            it.remoteFinished != true || (it.sourceType == BookSourceType.XIMALAYA && backfills.contains(cursorKey(it)))
        }
        val semaphore = Semaphore(SWEEP_CONCURRENCY)
        val checked = coroutineScope {
            books.map { book ->
                async {
                    semaphore.withPermit {
                        try {
                            check(book)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            }.awaitAll()
        }
        val succeededCount = checked.count { it?.checked == true }
        if (shouldAdvanceSweepTimestamp(totalBooks = books.size, succeededCount = succeededCount)) {
            preferences.setLastUpdateSweepAt(System.currentTimeMillis())
            retryAfterMs = 0L
        } else {
            retryAfterMs = now + 60_000L
        }
        val updated = checked.mapNotNull { it?.takeIf { result -> result.addedCount > 0 } }
        if (updated.isNotEmpty()) notify(updated)
        val summary = SweepSummary(
            totalCandidates = books.size,
            succeededCount = succeededCount,
            updatedBooks = updated.size,
            addedChapters = updated.sumOf { it.addedCount },
        )
        return summary to updated
    }

    private fun notify(results: List<BookRepository.RemoteUpdateResult>) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = if (results.size == 1) {
            context.getString(R.string.update_notification_one, results.first().bookTitle)
        } else {
            context.getString(R.string.update_notification_many, results.size)
        }
        val body = results.joinToString("\n") { result ->
            context.getString(R.string.update_notification_line, result.bookTitle, result.addedCount)
        }
        val notification = NotificationCompat.Builder(context, TingXiaApp.UPDATE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(body.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val NOTIFICATION_ID = 43
        private const val SWEEP_CONCURRENCY = 4
        internal const val MAX_XIMALAYA_UPDATE_PAGES = 10
        const val DEFAULT_SWEEP_INTERVAL_MS = 6 * 60 * 60 * 1000L

        /** Check the newest page first. When the prefix is known but the count is short,
         * fill gaps from the oldest end, keeping a cursor for the next bounded sweep. */
        internal suspend fun collectXimalayaUpdateTracks(
            knownTrackIds: Set<String>,
            maxPages: Int = MAX_XIMALAYA_UPDATE_PAGES,
            resumePage: Int = 0,
            onPending: (Int) -> Unit = {},
            fetchPage: suspend (page: Int) -> Page<Track>,
        ): List<Track> {
            val seen = linkedMapOf<String, Track>()
            var page = 1
            var newCount = 0
            var backfill = resumePage > 1
            var remaining = maxPages.coerceAtLeast(1)
            var pending = 0
            while (remaining-- > 0) {
                val response = fetchPage(page)
                val before = seen.size
                for (track in response.items) {
                    if (seen.putIfAbsent(track.id, track) == null && track.id !in knownTrackIds) newCount++
                }
                if (knownTrackIds.size + newCount >= response.total || response.maxPage <= 1) {
                    pending = 0
                    break
                }
                if (page == 1 && (backfill || response.items.any { it.id in knownTrackIds })) {
                    backfill = true
                    page = resumePage.takeIf { it in 2..response.maxPage } ?: response.maxPage
                } else if (backfill) {
                    page--
                } else {
                    page++
                }
                if (page !in 2..response.maxPage) {
                    pending = 0
                    break
                }
                pending = if (backfill) page else response.maxPage
                if (before == seen.size) break
            }
            onPending(pending)
            return seen.values.toList()
        }

        /**
         * Advance the global sweep timestamp when there are no books to check or at least one book
         * succeeded — a single delisted/404 book must not trap the entire shelf in a 60s retry loop.
         */
        internal fun shouldAdvanceSweepTimestamp(totalBooks: Int, succeededCount: Int): Boolean =
            totalBooks == 0 || succeededCount > 0
    }
}
