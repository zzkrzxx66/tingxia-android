package com.tingxia.app.download

import android.content.Context
import android.os.StatFs
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.work.*
import com.tingxia.app.data.model.BookSourceType
import com.tingxia.app.data.remote.*
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.data.remote.ximalaya.XimalayaPaidTrackException
import com.tingxia.app.data.repo.BookRepository
import com.tingxia.app.data.repo.ChapterTextRepository
import com.tingxia.app.player.CacheManager
import com.tingxia.app.player.cancellableIo
import com.tingxia.app.ximalaya.XimalayaErrorMapper
import com.tingxia.app.ximalaya.XimalayaSessionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.marckuku.listentime.core.model.XmlyException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@androidx.annotation.OptIn(UnstableApi::class)
@Singleton
class DownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val books: BookRepository,
    private val cache: CacheManager,
    private val fqPlayInfoResolver: com.tingxia.app.player.FqPlayInfoResolver,
    private val api: FqNovelApi,
    private val ximalayaSession: XimalayaSessionManager,
    private val textStore: OfflineTextStore,
    private val preferences: com.tingxia.app.data.repo.MediaPreferencesRepository,
) {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = DownloadGate()
    private val initialization = Mutex()
    private var initialized = false
    val wifiOnly = preferences.wifiOnly
    val saveText = preferences.saveText
    private val policyMutex = Mutex()
    private var appliedWifiOnly = preferences.appliedDownloadWifiOnly
    val message = MutableStateFlow<String?>(null)
    private val progress = MutableStateFlow<Pair<String, Long>?>(null)
    val entries = combine(dao.observe(), progress) { rows, downloading ->
        rows.map { if (it.key == downloading?.first) it.copy(bytes = downloading.second) else it }
    }.stateIn(applicationScope, SharingStarted.Eagerly, emptyList())

    init {
        applicationScope.launch {
            wifiOnly.collect {
                try { syncNetworkPolicy() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { message.value = "下载网络设置已保存，调度未完成，请重试" }
            }
        }
    }

    fun launch(block: suspend DownloadRepository.() -> Unit) {
        applicationScope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { message.value = error.message ?: "下载操作未完成，请重试" }
        }
    }

    suspend fun initialize() = initialization.withLock {
        if (initialized) return@withLock
        cache.awaitLegacyMigration()
        // No writer exists in this new process; WorkManager may retry interrupted rows.
        dao.recoverInterrupted()
        val remoteBooks = books.getRemoteBooks()
        val existing = dao.all().mapTo(mutableSetOf()) { it.key }
        val chapterMaps = mutableMapOf<Long, Map<String?, com.tingxia.app.data.model.Chapter>>()
        for (key in cache.protectedKeys()) {
            if (key in existing) continue
            val xmly = XimalayaEndpoints.parseCacheKey(key)
            val fqParts = key.removePrefix("fqnovel_").split('_')
            val fqValid = key.startsWith("fqnovel_") && fqParts.size in 2..3 && fqParts.all { it.all(Char::isDigit) && it.isNotEmpty() }
            val audioId = when {
                xmly != null -> xmly.first
                fqValid -> fqParts.first()
                else -> ""
            }
            val tone = when {
                xmly != null -> "0"
                fqValid && fqParts.size == 3 -> fqParts[1]
                else -> "0"
            }
            val itemId = when {
                xmly != null -> xmly.second
                fqValid -> fqParts.last()
                else -> ""
            }
            val book = when {
                xmly != null -> remoteBooks.firstOrNull { it.sourceType == BookSourceType.XIMALAYA && it.remoteAudioBookId == audioId }
                else -> remoteBooks.firstOrNull { it.sourceType == BookSourceType.FQNOVEL && it.remoteAudioBookId == audioId && FqEndpoints.normalizeTone(it.remoteToneId) == tone }
                    ?: remoteBooks.firstOrNull { it.remoteAudioBookId == audioId }
            }
            val chapter = book?.let {
                val chapters = chapterMaps[it.id] ?: books.getChapters(it.id).associateBy { ch -> ch.remoteItemId }.also { map -> chapterMaps[it.id] = map }
                chapters[itemId]
            }
            dao.insert(OfflineDownload(key, book?.id ?: 0, chapter?.id ?: 0,
                book?.title ?: "旧版下载 / 已移除的书籍", chapter?.displayTitle ?: "章节 $itemId", audioId, itemId, tone,
                state = if (cache.isFullyCached(key)) OfflineDownload.COMPLETED else OfflineDownload.PAUSED,
                bytes = cache.cachedBytes(key), saveText = false))
        }
        initialized = true
    }

    suspend fun enqueue(bookId: Long, fromIndex: Int = 0, count: Int = -1, chapterIds: Collection<Long> = emptyList()) {
        initialize()
        gate.mutate(matches = { false }) {
            val book = books.getBook(bookId) ?: error("书籍已移除")
            require(book.isRemote) { "只有在线书籍需要下载" }
            val selected = chapterIds.toSet()
            val chapters = books.getChapters(bookId).filter { !it.remoteItemId.isNullOrBlank() }
                .filter { if (selected.isEmpty()) it.index >= fromIndex else it.id in selected }.sortedBy { it.index }
                .let { if (count > 0) it.take(count) else it }
            require(chapters.isNotEmpty()) { "没有可下载的章节" }
            val existing = dao.all().associateBy { it.key }
            var nextOrder = maxOf(System.currentTimeMillis(), (existing.values.maxOfOrNull { it.createdAt } ?: 0L) + 1)
            withContext(NonCancellable) {
                chapters.forEach { chapter ->
                    val isXmly = book.sourceType == BookSourceType.XIMALAYA
                    val tone = if (isXmly) "0" else FqEndpoints.normalizeTone(book.remoteToneId)
                    val key = cache.cacheKeyForBookChapter(book, chapter.remoteItemId!!)
                    val previous = existing[key]
                    val row = OfflineDownload(key, book.id, chapter.id, book.title, chapter.displayTitle,
                        book.remoteAudioBookId.orEmpty(), chapter.remoteItemId, tone, saveText = saveText.value,
                        createdAt = previous?.createdAt ?: nextOrder++)
                    if (previous == null) dao.insert(row)
                    else if (previous.state != OfflineDownload.RUNNING) {
                        val complete = previous.state == OfflineDownload.COMPLETED && cache.isFullyCached(key) &&
                            (!row.saveText || textStore.read(key) != null)
                        dao.update(row.copy(state = if (complete) OfflineDownload.COMPLETED else OfflineDownload.QUEUED,
                            bytes = previous.bytes, textSaved = previous.textSaved, textSynced = previous.textSynced))
                    }
                }
                if (dao.next() != null) schedule()
            }
        }
    }

    private suspend fun schedule(replaceIfIdle: Boolean = true) = withContext(Dispatchers.IO) {
        val request = OneTimeWorkRequestBuilder<OfflineDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly.value) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .addTag(WORK_NAME).build()
        // When idle, REPLACE clears any backed-off retry work so foreground actions start immediately;
        // when a worker is actively running, APPEND_OR_REPLACE chains a successor safely.
        val policy = if (replaceIfIdle && !gate.hasActive()) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, policy, request).result.get()
    }

    /** Called when the app returns to foreground so FGS-deferred or backed-off queued tasks resume promptly. */
    suspend fun kickPendingIfNeeded() {
        initialize()
        if (gate.hasActive()) return
        gate.mutate(matches = { false }) {
            val queued = dao.all().filter { it.state == OfflineDownload.QUEUED }
            if (queued.isEmpty()) return@mutate
            queued.filter { it.error != null }.forEach { dao.update(it.copy(error = null)) }
            schedule(replaceIfIdle = true)
        }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        preferences.setWifiOnly(enabled)
        syncNetworkPolicy()
    }

    /** Also called after restoring preferences, including while the app stays open. */
    suspend fun syncNetworkPolicy() = policyMutex.withLock {
        val target = wifiOnly.value
        if (appliedWifiOnly == target) return@withLock
        initialize()
        gate.mutate {
            dao.all().filter { it.state == OfflineDownload.RUNNING }
                .forEach { dao.update(it.copy(state = OfflineDownload.QUEUED)) }
            withContext(Dispatchers.IO) {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME).result.get()
            }
            if (dao.next() != null) schedule(replaceIfIdle = true)
        }
        preferences.markNetworkPolicyApplied(target)
        appliedWifiOnly = target
    }

    suspend fun setSaveText(enabled: Boolean) = preferences.setSaveText(enabled)

    suspend fun pause(keys: Set<String>? = null) {
        initialize()
        gate.mutate(matches = { keys == null || it in keys }) {
            dao.all().filter { (keys == null || it.key in keys) && it.state in setOf(OfflineDownload.QUEUED, OfflineDownload.RUNNING) }
                .forEach { dao.update(it.copy(state = OfflineDownload.PAUSED)) }
        }
    }
    suspend fun resume(keys: Set<String>) {
        initialize()
        gate.mutate(matches = { false }) {
            val rows = keys.mapNotNull { dao.get(it) }
            rows.forEach { row ->
                require(row.audioBookId.isNotBlank() && row.itemId.isNotBlank()) { "旧版记录缺少音源信息，请重新添加书籍" }
            }
            rows.forEach { row ->
                if (row.state != OfflineDownload.RUNNING) {
                    dao.update(row.copy(state = OfflineDownload.QUEUED, error = null))
                }
            }
            if (dao.next() != null) schedule(replaceIfIdle = true)
        }
    }

    suspend fun remove(keys: Collection<String>) {
        initialize()
        val selected = keys.toSet()
        withContext(NonCancellable) {
            gate.mutate(matches = selected::contains) { removeLocked(selected) }
        }
    }
    private suspend fun removeLocked(keys: Set<String>) {
        if (keys.isEmpty()) return
        // Mark paused first so interrupted deletes remain visible and manageable.
        keys.forEach { key ->
            dao.get(key)?.let { dao.update(it.copy(state = OfflineDownload.PAUSED)) }
        }
        cache.remove(keys)
        keys.forEach { key ->
            textStore.remove(key)
            dao.delete(key)
        }
    }
    suspend fun clearTemporary() = gate.mutate(matches = { false }) { cache.clearTemporary() }

    suspend fun <T> mutateBook(bookId: Long, deleteDownloads: Boolean, mutation: suspend () -> T): T {
        initialize()
        return gate.mutate {
            val audioId = books.getBook(bookId)?.remoteAudioBookId
            val liveIds = books.getRemoteBooks().mapTo(mutableSetOf()) { it.id }
            val rows = downloadsForBook(dao.all(), bookId, audioId, liveIds)
            rows.filter { it.state in setOf(OfflineDownload.RUNNING, OfflineDownload.QUEUED) }
                .forEach { dao.update(it.copy(state = OfflineDownload.PAUSED)) }
            if (deleteDownloads) removeLocked(rows.mapTo(mutableSetOf()) { it.key })
            mutation()
        }
    }
    suspend fun removeBookDownloads(bookId: Long) = mutateBook(bookId, true) { }
    suspend fun pauseBook(bookId: Long) = mutateBook(bookId, false) { }

    suspend fun <T> withLibraryMutation(block: suspend () -> T): T {
        initialize()
        return gate.mutate { block() }
    }

    suspend fun refresh() {
        initialize()
        gate.mutate(matches = { false }) {
            dao.all().filter { it.state != OfflineDownload.RUNNING }.forEach { row ->
                val bytes = cache.cachedBytes(row.key)
                val savedText = if (row.textSaved) textStore.read(row.key) else null
                val textSaved = savedText != null
                val next = (if (row.state == OfflineDownload.COMPLETED && !cache.isFullyCached(row.key))
                    row.copy(state = OfflineDownload.PAUSED, bytes = bytes, error = "音频不完整，可继续下载") else row.copy(bytes = bytes)).copy(textSaved = textSaved, textSynced = savedText?.synced == true,
                        textError = if (row.textSaved && !textSaved) "离线正文已丢失，可重试下载" else row.textError)
                if (row != next) dao.update(next)
            }
        }
    }

    suspend fun runQueue(onChapter: suspend (OfflineDownload) -> Unit) = coroutineScope {
        initialize()
        gate.mutate { dao.recoverInterrupted() }
        try {
            while (gate.runNext(this, claim = {
                dao.next()?.also { dao.update(it.copy(state = OfflineDownload.RUNNING, error = null)) }?.key
            }) { key ->
                dao.get(key)?.let { row ->
                    try {
                        onChapter(row)
                    } catch (cancelled: CancellationException) {
                        withContext(NonCancellable) { dao.update(row.copy(state = OfflineDownload.QUEUED)) }
                        throw cancelled
                    } catch (error: Exception) {
                        withContext(NonCancellable) {
                            dao.update(row.copy(state = OfflineDownload.QUEUED, error = "等待系统允许后台下载，打开应用后会自动继续"))
                        }
                        throw error
                    }
                    download(row)
                }
            }) { ensureActive() }
        } catch (_: StopQueueForSpace) {
            // Current row was marked FAILED and remaining queued rows were paused; exit cleanly without retry storm.
        }
    }

    private suspend fun download(row: OfflineDownload) {
        try {
            val isXmly = XimalayaEndpoints.isXimalayaCacheKey(row.key)
            if (!cache.isFullyCached(row.key)) {
                checkSpace()
                if (isXmly) {
                    val chapterDurationSec = books.getChapter(row.chapterId)?.durationMs
                        ?.takeIf { it > 0L }?.let { it / 1_000.0 } ?: 60.0
                    ximalayaSession.prepayDownloadIfNeeded(
                        taskId = row.key,
                        trackId = row.itemId,
                        fallbackDurationSeconds = chapterDurationSec,
                    )
                }
                cache.pin(row.key)
                val source = CacheDataSource.Factory().setCache(cache.cache)
                    .setUpstreamDataSourceFactory(cache.upstreamBookDataSourceFactory(connectTimeoutMs = 10_000, readTimeoutMs = 15_000))
                    .createDataSource()
                val uri = if (isXmly) {
                    XimalayaEndpoints.streamUri(row.audioBookId, row.itemId)
                } else {
                    FqEndpoints.streamUrl(row.audioBookId, row.itemId, row.toneId)
                }
                val spec = DataSpec.Builder().setUri(uri).setKey(row.key).build()
                var lastUpdate = 0L
                val writer = CacheWriter(source, spec, null) { _, bytes, _ ->
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastUpdate > 1_000) { checkSpace(); progress.value = row.key to bytes; lastUpdate = now }
                }
                try { cancellableIo(cancel = writer::cancel) { writer.cache() } }
                finally { runCatching { source.close() } }
                check(cache.isFullyCached(row.key)) { "音频未完整下载，请重试" }
            } else cache.pin(row.key)
            val storedText = textStore.read(row.key)
            var textSaved = storedText != null
            var textSynced = storedText?.synced == true
            var textError: String? = null
            if (row.saveText && !textSaved) {
                try {
                    val timeline = if (isXmly) {
                        val raw = ximalayaSession.transcript.manuscript(row.itemId)
                            ?: error("该集暂无官方文稿")
                        ChapterTextRepository.parseXimalayaManuscript(row.chapterTitle, raw)
                            ?: error("该集暂无官方文稿")
                    } else {
                        val timed = try { api.chapterTimeline(row.audioBookId, row.itemId, row.toneId, row.toneId != "0") }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { null }
                        timed ?: api.chapterText(row.audioBookId, row.itemId)?.let { text ->
                            FqChapterTimeline(text.title, false, text.text.lineSequence().filter { it.isNotBlank() }.mapIndexed { i, s ->
                                FqTimelineParagraph(i, i, i == 0, s)
                            }.toList(), emptyList())
                        } ?: error("暂时没有可保存的正文")
                    }
                    textStore.write(row.key, timeline); textSaved = true; textSynced = timeline.synced
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { textError = if (isXmly) null else "正文未保存，可重试；音频可离线播放" }
            }
            // Duration is optional; never turn a completed audio download into a failure.
            if (!isXmly) {
                try {
                    val duration = fqPlayInfoResolver.cachedDurationMs(row.audioBookId, row.itemId, row.toneId)
                        .takeIf { it > 0L } ?: api.chapterDurationMs(row.audioBookId, row.itemId, row.toneId)
                    if (duration > 0 && row.bookId > 0) books.recordRemoteChapterDuration(row.bookId, row.chapterId, duration, row.toneId)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { }
            }
            dao.update(row.copy(state = OfflineDownload.COMPLETED, bytes = cache.cachedBytes(row.key), textSaved = textSaved, textSynced = textSynced, textError = textError, error = null))
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { dao.update(row.copy(state = OfflineDownload.QUEUED, bytes = cache.cachedBytes(row.key))) }
            throw cancelled
        } catch (error: LowDownloadSpace) {
            withContext(NonCancellable) {
                dao.update(row.copy(state = OfflineDownload.FAILED, bytes = cache.cachedBytes(row.key), error = error.message))
                dao.all().filter { it.state == OfflineDownload.QUEUED }.forEach { queued ->
                    dao.update(queued.copy(state = OfflineDownload.PAUSED, error = error.message))
                }
            }
            throw StopQueueForSpace()
        } catch (error: Exception) {
            if (!hasNetwork()) {
                dao.update(row.copy(state = OfflineDownload.QUEUED, bytes = cache.cachedBytes(row.key), error = "等待网络恢复"))
                throw error
            }
            val paidError = generateSequence(error as Throwable?) { it.cause }
                .firstOrNull { it is XimalayaPaidTrackException } as? XimalayaPaidTrackException
            val xmlyError = generateSequence(error as Throwable?) { it.cause }
                .firstOrNull { it is XmlyException } as? XmlyException
            dao.update(row.copy(state = OfflineDownload.FAILED, bytes = cache.cachedBytes(row.key),
                error = xmlyError?.let(XimalayaErrorMapper::messageFor)
                    ?: paidError?.message
                    ?: "下载失败，请检查网络或音源后重试"))
        } finally {
            progress.value = null
            withContext(NonCancellable) { cache.synchronizeCacheStatus() }
        }
    }

    private fun hasNetwork(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun checkSpace() { if (StatFs(context.filesDir.path).availableBytes < 64L * 1024 * 1024) throw LowDownloadSpace() }
    private class LowDownloadSpace : java.io.IOException("剩余空间不足 64 MB，请清理后继续下载")
    private class StopQueueForSpace : Exception()
    companion object { const val WORK_NAME = "offline-downloads" }
}
