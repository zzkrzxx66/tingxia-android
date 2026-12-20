package com.tingxia.app.music.sync

import android.content.Context
import androidx.room.withTransaction
import androidx.work.*
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.data.*
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.model.MusicIdentity
import com.tingxia.app.music.provider.MusicPluginRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.marckuku.listentime.core.model.MusicSheet
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicPlaylistSyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: TingXiaDatabase,
    private val library: MusicLibraryRepository,
    private val plugins: MusicPluginRepository,
) {
    private val lock = Mutex()
    private var recoveredOnStartup = false

    /** Resets playlists left in `RUNNING` after a process crash/kill back to `IDLE`. */
    suspend fun recoverStaleRunningStatus() = withContext(Dispatchers.IO) {
        lock.withLock { recoverStaleRunningStatusLocked() }
    }

    private suspend fun recoverStaleRunningStatusLocked() {
        if (recoveredOnStartup) return
        database.withTransaction {
            database.musicDao().playlists()
                .filter { it.syncStatus == "RUNNING" }
                .forEach { database.musicDao().updatePlaylist(it.copy(syncStatus = "IDLE")) }
        }
        recoveredOnStartup = true
    }

    suspend fun follow(collection: MusicCollection, scheduleWork: Boolean = true): Long = withContext(Dispatchers.IO) {
        lock.withLock {
            recoverStaleRunningStatusLocked()
            require(collection.kind in listOf(MusicCollectionKind.Sheet, MusicCollectionKind.Ranking))
            val raw = collection.toJson().toString(); validateCollection(raw)
            val songs = fetch(collection)
            val id = database.withTransaction {
                val same = database.musicDao().playlists().firstOrNull { it.remoteCollection?.let { value -> parse(value).key } == collection.key }
                if (same != null) {
                    apply(same.id, songs)
                    database.musicDao().playlist(same.id)?.let { database.musicDao().updatePlaylist(it.copy(paused = false)) }
                    same.id
                } else {
                    val created = library.importPlaylist(collection.item.titleText().take(60), songs)
                    database.musicDao().playlist(created)!!.let {
                        database.musicDao().updatePlaylist(
                            it.copy(
                                remoteCollection = raw,
                                remoteSeen = encodeSeen(songs.map { song -> song.stableId }),
                                lastSyncedAt = System.currentTimeMillis(),
                            ),
                        )
                    }
                    created
                }
            }
            if (scheduleWork) schedule()
            id
        }
    }

    suspend fun sync(id: Long, manual: Boolean = true): Int = withContext(Dispatchers.IO) {
        lock.withLock {
            recoverStaleRunningStatusLocked()
            val playlist = database.musicDao().playlist(id) ?: error("歌单已移除")
            val raw = playlist.remoteCollection ?: error("此歌单未订阅在线更新")
            if (!manual && playlist.paused) return@withLock 0
            database.withTransaction {
                database.musicDao().playlist(id)?.let {
                    database.musicDao().updatePlaylist(it.copy(syncStatus = "RUNNING", syncError = null))
                }
            }
            try {
                val songs = fetch(parse(raw))
                database.withTransaction {
                    val latest = database.musicDao().playlist(id) ?: return@withTransaction 0
                    if (latest.remoteCollection != raw || (!manual && latest.paused)) {
                        database.musicDao().updatePlaylist(latest.copy(syncStatus = "IDLE"))
                        return@withTransaction 0
                    }
                    apply(id, songs)
                }
            } catch (cancel: CancellationException) {
                withContext(NonCancellable) {
                    database.musicDao().playlist(id)?.let { database.musicDao().updatePlaylist(it.copy(syncStatus = "IDLE")) }
                }
                throw cancel
            } catch (error: Exception) {
                database.musicDao().playlist(id)?.let {
                    database.musicDao().updatePlaylist(it.copy(syncStatus = "FAILED", syncError = "更新失败，请检查音乐源后重试"))
                }
                throw error
            }
        }
    }

    private suspend fun apply(id: Long, songs: List<com.tingxia.app.music.model.MusicItem>): Int {
        val dao = database.musicDao()
        val row = dao.playlist(id) ?: return 0
        require(row.syncMode == "LOCAL") { "歌单不可编辑" }
        val before = parseSeen(row.remoteSeen)
        val existingEntries = dao.entries(id)
        val present = existingEntries.mapTo(mutableSetOf()) { it.trackId }
        var nextPos = (existingEntries.maxOfOrNull { it.position } ?: -1L) + 1L
        val additions = songs.filter { it.stableId !in before && it.stableId !in present }
        val next = encodeSeen(before + songs.map { it.stableId })
        additions.forEach { song ->
            library.save(song)
            dao.insertEntry(MusicPlaylistEntry(id, song.stableId, nextPos++))
        }
        dao.playlist(id)?.let {
            dao.updatePlaylist(
                it.copy(
                    remoteSeen = next,
                    lastSyncedAt = System.currentTimeMillis(),
                    syncStatus = "IDLE",
                    syncError = null,
                ),
            )
        }
        return additions.size
    }

    private suspend fun fetch(collection: MusicCollection): List<com.tingxia.app.music.model.MusicItem> = withTimeout(120_000) {
        plugins.start()
        val songs = linkedMapOf<String, com.tingxia.app.music.model.MusicItem>()
        for (page in 1..100) {
            ensureActive()
            val result = plugins.measure(collection.item.platform, "sync") {
                if (collection.kind == MusicCollectionKind.Ranking) plugins.catalog.topListDetail(collection.item as MusicSheet, page).songs
                else plugins.catalog.sheetDetail(collection.item as MusicSheet, page).songs
            }
            val previous = songs.size
            result.items.map(MusicPluginRepository::fromPlugin).forEach { MusicIdentity.validate(it); songs[it.stableId] = it }
            require(songs.size <= 1000) { "同步歌单暂支持最多 1000 首歌曲" }
            if (result.isEnd) {
                require(songs.isNotEmpty()) { "在线歌单为空" }
                return@withTimeout songs.values.toList()
            }
            check(songs.size > previous) { "音乐源分页没有继续返回歌曲" }
        }
        error("在线歌单未完整加载，请更新音乐源后重试")
    }

    suspend fun pause(id: Long, paused: Boolean) = database.withTransaction {
        database.musicDao().playlist(id)?.let { database.musicDao().updatePlaylist(it.copy(paused = paused)) }
    }

    suspend fun syncAll() {
        syncAllShouldRetry()
    }

    /** Runs periodic sync for every active subscription; returns true if any failed with a transient I/O/network error. */
    internal suspend fun syncAllShouldRetry(): Boolean {
        recoverStaleRunningStatus()
        var transientFailure = false
        val targets = withContext(Dispatchers.IO) {
            database.musicDao().playlists().filter { it.remoteCollection != null && !it.paused }
        }
        targets.forEach { playlist ->
            try {
                sync(playlist.id, manual = false)
            } catch (cancel: CancellationException) {
                if (cancel is TimeoutCancellationException) transientFailure = true
                else throw cancel
            } catch (error: Exception) {
                if (isTransientSyncError(error)) transientFailure = true
            }
        }
        return transientFailure
    }

    fun schedule() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MusicPlaylistSyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    companion object {
        const val WORK = "music-playlist-sync"
        const val MAX_SEEN_IDS = 10_000
        const val SEEN_WINDOW_SIZE = 8_000
        private const val MAX_SEEN_BYTES = 2 * 1024 * 1024

        fun parse(value: String): MusicCollection = requireNotNull(collectionFromJson(Json.parseToJsonElement(value).jsonObject))
        fun validateCollection(value: String) {
            require(value.toByteArray().size <= 128 * 1024)
            require(parse(value).kind in listOf(MusicCollectionKind.Sheet, MusicCollectionKind.Ranking))
        }
        fun parseSeen(value: String): Set<String> {
            require(value.toByteArray().size <= MAX_SEEN_BYTES)
            val rows = Json.parseToJsonElement(value).jsonArray
            require(rows.size <= MAX_SEEN_IDS)
            return rows.mapTo(linkedSetOf()) { it.jsonPrimitive.content }
        }

        /**
         * Keeps the most recent seen IDs within [MAX_SEEN_IDS] using a rolling tail window of [SEEN_WINDOW_SIZE]
         * when capacity is exceeded, preventing long-lived synced playlists from locking up permanently.
         */
        internal fun encodeSeen(ids: Collection<String>): String {
            // Re-insert duplicates at the tail so recently seen IDs stay inside the rolling window.
            val ordered = linkedSetOf<String>()
            for (id in ids) {
                ordered.remove(id)
                ordered.add(id)
            }
            var window = if (ordered.size > MAX_SEEN_IDS) {
                ordered.toList().takeLast(SEEN_WINDOW_SIZE)
            } else {
                ordered.toList()
            }
            var encoded = JsonArray(window.map(::JsonPrimitive)).toString()
            while (encoded.toByteArray(Charsets.UTF_8).size > MAX_SEEN_BYTES && window.size > 1) {
                window = window.takeLast((window.size * 3) / 4)
                encoded = JsonArray(window.map(::JsonPrimitive)).toString()
            }
            return encoded.also(::parseSeen)
        }

        internal fun isTransientSyncError(error: Throwable): Boolean {
            if (error is TimeoutCancellationException) return true
            if (error is MusicException) {
                if (error.kind == MusicFailure.NETWORK || error.kind == MusicFailure.RATE_LIMITED) return true
                if (error.diagnosticCode?.startsWith("HTTP 5") == true) return true
                val cause = error.cause
                if (cause != null && cause !== error && isTransientSyncError(cause)) return true
                return false
            }
            if (error is IOException) return true
            val cause = error.cause
            return cause != null && cause !== error && isTransientSyncError(cause)
        }
    }
}

class MusicPlaylistSyncWorker(
    context: Context,
    params: WorkerParameters,
    private val repository: MusicPlaylistSyncRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val shouldRetry = repository.syncAllShouldRetry()
        return if (shouldRetry && runAttemptCount < 5) Result.retry() else Result.success()
    }
}
