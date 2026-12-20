package com.tingxia.app.music.health

import android.content.Context
import androidx.work.*
import dagger.hilt.android.qualifiers.ApplicationContext
import com.tingxia.app.music.provider.MusicPluginRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class MusicSourceHealth(val operations: Map<String, List<Boolean>> = emptyMap(), val lastSuccess: Long = 0,
    val lastFailure: Long = 0, val lastError: String? = null, val latestVersion: String? = null, val checkedAt: Long = 0,
    val updateAvailable: Boolean = false) {
    val needsAttention get() = operations.values.any { it.size >= 3 && it.takeLast(3).none { success -> success } }
}

@Singleton
class MusicSourceHealthStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("music-source-health", Context.MODE_PRIVATE)
    private val lock = Mutex()
    val state = MutableStateFlow<Map<String, MusicSourceHealth>>(read())
    suspend fun record(platform: String, operation: String, success: Boolean, error: String? = null) = withContext(Dispatchers.IO) { lock.withLock {
        val old = state.value[platform] ?: MusicSourceHealth()
        val now = System.currentTimeMillis()
        save(state.value + (platform to old.copy(operations = old.operations + (operation to (old.operations[operation].orEmpty() + success).takeLast(20)),
            lastSuccess = if (success) now else old.lastSuccess, lastFailure = if (success) old.lastFailure else now,
            lastError = if (success) old.lastError else error?.take(100))))
    } }
    suspend fun checked(platform: String, latest: String?, available: Boolean) = withContext(Dispatchers.IO) { lock.withLock {
        val old = state.value[platform] ?: MusicSourceHealth()
        save(state.value + (platform to old.copy(latestVersion = latest, updateAvailable = available, checkedAt = System.currentTimeMillis())))
    } }
    private fun read(): Map<String, MusicSourceHealth> = runCatching {
        val root = JSONObject(prefs.getString("state", "{}")!!)
        root.keys().asSequence().take(200).associateWith { platform -> root.getJSONObject(platform).let { raw ->
            val operations = raw.optJSONObject("operations") ?: JSONObject()
            MusicSourceHealth(operations.keys().asSequence().associateWith { operation -> operations.getJSONArray(operation).let { rows ->
                (0 until rows.length()).toList().takeLast(20).map { rows.getBoolean(it) }
            } }, raw.optLong("success"), raw.optLong("failure"), raw.optString("error").takeIf { it.isNotBlank() && it != "null" },
                raw.optString("latest").takeIf { it.isNotBlank() && it != "null" }, raw.optLong("checked"), raw.optBoolean("available"))
        } }
    }.getOrDefault(emptyMap())
    private fun save(value: Map<String, MusicSourceHealth>) {
        val next = value.entries.toList().takeLast(200).associate { it.toPair() }
        val root = JSONObject()
        next.forEach { (platform, health) -> root.put(platform, JSONObject().put("operations", JSONObject().apply {
            health.operations.forEach { (key, events) -> put(key, JSONArray(events)) }
        }).put("success", health.lastSuccess).put("failure", health.lastFailure).put("error", health.lastError)
            .put("latest", health.latestVersion).put("checked", health.checkedAt).put("available", health.updateAvailable)) }
        check(prefs.edit().putString("state", root.toString()).commit()); state.value = next
    }
}

@Singleton
class MusicSourceHealthRepository @Inject constructor(@ApplicationContext private val context: Context,
    private val plugins: MusicPluginRepository, val store: MusicSourceHealthStore) {
    suspend fun checkUpdates(platform: String? = null) = withContext(Dispatchers.IO) {
        plugins.start()
        plugins.plugins.value.orEmpty().filter { it.enabled && !it.info.srcUrl.isNullOrBlank() && (platform == null || it.platform == platform) }.forEach { plugin ->
            try {
                val check = withTimeout(45_000) { plugins.manager.checkUpdate(plugin.platform) }
                store.checked(plugin.platform, check.latestVersion, check.available)
            } catch (cancel: CancellationException) { if (cancel !is TimeoutCancellationException) throw cancel }
            catch (_: Exception) { }
        }
    }
    suspend fun probe(platform: String): String = withTimeout(60_000) {
        val songs = plugins.search(platform, "晴天", 1).items
        if (songs.isEmpty()) return@withTimeout "搜索已响应，测试关键词没有结果"
        plugins.resolve(songs.first(), "standard")
        "搜索与音源解析正常；实际播放以歌曲结果为准"
    }
    fun schedule() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("music-source-update-check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MusicSourceUpdateWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
}
class MusicSourceUpdateWorker(context: Context, params: WorkerParameters, private val repository: MusicSourceHealthRepository) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result { repository.checkUpdates(); return Result.success() }
}
