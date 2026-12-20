package com.tingxia.app.data.backup

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import com.tingxia.app.data.repo.PreferencesSnapshot
import com.tingxia.app.data.repo.UserPreferencesRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

data class BackupOperationResult(val text: String, val failure: Boolean = false, val partial: Boolean = false)

/** Owns operations beyond the settings screen lifetime; one export/read/restore at a time. */
@UnstableApi
@Singleton
class BackupOperations @Inject constructor(private val repository: BackupRepository, private val preferences: UserPreferencesRepository, private val downloads: com.tingxia.app.download.DownloadRepository,
    private val musicEnvironment: com.tingxia.app.music.data.MusicEnvironmentBackup) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    val busy = MutableStateFlow<String?>(null)
    val preview = MutableStateFlow<BackupDocument?>(null)
    val result = MutableStateFlow<BackupOperationResult?>(null)
    val retrySettings = MutableStateFlow<PreferencesSnapshot?>(null)
    private var retryMusicEnvironment: String? = null

    fun export(uri: Uri, includeCovers: Boolean) = run("正在导出备份") {
        repository.exportTo(uri, includeCovers)
        val recorded = runCatching { preferences.setLastBackupAt(System.currentTimeMillis()) }.isSuccess
        BackupOperationResult(if (recorded) "备份已导出" else "备份已导出，但未能记录导出时间", partial = !recorded)
    }
    fun read(uri: Uri) = run("正在读取备份") {
        preview.value = repository.readFrom(uri)
        null
    }
    fun restore() {
        val document = preview.value ?: return
        run("正在恢复数据，可以离开此页，操作会继续") {
            preview.value = null
            val restored = repository.restore(document)
            retrySettings.value = document.settings.takeUnless { restored.settingsRestored }
            retryMusicEnvironment = document.music.environment.takeUnless { restored.settingsRestored }
            BackupOperationResult(buildString {
                append("已恢复 ${restored.restoredBooks + restored.createdReauthBooks} 本书、${restored.restoredBookmarks} 个书签、${restored.restoredMusicTracks} 首歌曲、${restored.restoredMusicPlaylists} 个歌单。")
                if (restored.warnings.isNotEmpty()) append("\n" + restored.warnings.joinToString("\n"))
            }, partial = restored.warnings.isNotEmpty())
        }
    }
    fun retrySettingsOnly() {
        val settings = retrySettings.value ?: return
        run("正在恢复设置") {
            preferences.restore(settings)
            retryMusicEnvironment?.let { musicEnvironment.restore(it) }
            downloads.syncNetworkPolicy()
            retrySettings.value = null
            retryMusicEnvironment = null
            BackupOperationResult("设置已恢复，书籍与音乐数据未重复导入")
        }
    }
    private fun run(label: String, block: suspend () -> BackupOperationResult?) {
        if (!lock.tryLock()) return
        busy.value = label
        result.value = null
        scope.launch {
            try { result.value = block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { result.value = BackupOperationResult(error.message ?: "操作失败，请重试", failure = true) }
            finally { busy.value = null; lock.unlock() }
        }
    }
}
