package com.tingxia.app.data.backup

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal data class RestoreStageResult<T>(val data: T, val settingsRestored: Boolean, val warnings: List<String>)

/** Once data commits, later failures must be reported as partial success, never a rollback. */
internal suspend fun <T> runRestoreStages(
    writeData: suspend () -> T,
    writeSettings: suspend () -> Unit,
    refreshPlayer: suspend () -> Unit,
): RestoreStageResult<T> {
    val data = try { writeData() }
    catch (error: Exception) {
        withContext(NonCancellable) { runCatching { refreshPlayer() } }
        throw error
    }
    return withContext(NonCancellable) {
        val warnings = mutableListOf<String>()
        val settingsRestored = try { writeSettings(); true }
        catch (_: Exception) { warnings += "书籍与音乐已恢复，设置未恢复，可单独重试设置。"; false }
        try { refreshPlayer() }
        catch (_: Exception) { warnings += "数据已保存，播放器刷新失败，请重新打开播放页。" }
        RestoreStageResult(data, settingsRestored, warnings)
    }
}
