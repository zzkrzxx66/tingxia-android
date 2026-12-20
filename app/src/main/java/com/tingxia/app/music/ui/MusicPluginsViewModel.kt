package com.tingxia.app.music.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingxia.app.data.repo.MediaPreferencesRepository
import com.tingxia.app.music.provider.MusicPluginRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.marckuku.listentime.core.plugin.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

data class MusicPluginInstallProgress(val done: Int, val total: Int, val current: String?)

@HiltViewModel
class MusicPluginsViewModel @Inject constructor(
    private val repository: MusicPluginRepository,
    private val preferences: MediaPreferencesRepository,
    private val sourceHealth: com.tingxia.app.music.health.MusicSourceHealthRepository,
) : ViewModel() {
    private val manager get() = repository.manager
    val health = sourceHealth.store.state
    val plugins = repository.plugins
    val subscriptions = manager.subscriptions
    val quality = preferences.pluginQuality
    val cellularQuality = preferences.cellularPluginQuality
    val builtin = repository.builtinState
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val installProgress = MutableStateFlow<MusicPluginInstallProgress?>(null)
    val failures = MutableStateFlow<List<InstallResult.Failed>>(emptyList())
    private val progress = InstallProgress { done, total, current ->
        installProgress.value = MusicPluginInstallProgress(done, total, current)
    }
    init { work { repository.ensureBuiltinSubscription() } }
    fun retryBuiltinSources() = work { repository.ensureBuiltinSubscription(retry = true) }

    fun importFile(uri: Uri) = work { message.value = report(repository.importFile(uri, progress)) }
    fun importLink(url: String) = work { message.value = report(manager.installLink(url.trim(), progress)) }
    fun checkUpdates() = work { sourceHealth.checkUpdates(); message.value = "版本检查完成，发现更新时会显示提醒" }
    fun probe(platform: String) = work { message.value = withTimeout(60_000) { sourceHealth.probe(platform) } }
    fun update(platform: String) = work { message.value = report(listOf(manager.update(platform))); sourceHealth.checkUpdates(platform) }
    fun updateAll() = work { message.value = report(manager.updateAll(progress)) }
    fun enableMany(platforms: Set<String>, enabled: Boolean) = work { manager.setEnabled(platforms, enabled) }
    fun removeMany(platforms: Set<String>) = work { manager.uninstall(platforms); message.value = "所选音乐源已移除，歌曲收藏保留" }
    fun alternative(platform: String, target: String?) = work { manager.setAlternative(platform, target) }
    fun enable(platform: String, value: Boolean) = work { manager.setEnabled(platform, value) }
    fun remove(platform: String) = work {
        manager.uninstall(platform)
        message.value = "插件已移除，已收藏的歌曲保留"
    }
    fun variables(platform: String, values: Map<String, String>) = work { manager.setVariables(platform, values) }
    fun move(platform: String, delta: Int) = work {
        val order = plugins.value.orEmpty().map { it.platform }.toMutableList()
        val from = order.indexOf(platform); val to = from + delta
        if (from >= 0 && to in order.indices) {
            order.add(to, order.removeAt(from)); manager.reorder(order)
        }
    }
    fun setQuality(value: String) {
        viewModelScope.launch {
            try { preferences.setPluginQuality(value) }
            catch (_: Exception) { message.value = "无法保存 Wi-Fi 默认音质，请重试" }
        }
    }
    fun setCellularQuality(value: String) {
        viewModelScope.launch {
            try { preferences.setCellularPluginQuality(value) }
            catch (_: Exception) { message.value = "无法保存移动网络音质，请重试" }
        }
    }
    fun subscribe(name: String, url: String) = work {
        require(url.trim().substringBefore('?').substringBefore('#').endsWith(".json", true)) { "订阅地址应为 .json 链接" }
        require(url.trim().startsWith("https://") || url.trim().startsWith("http://")) { "请输入有效订阅地址" }
        manager.setSubscriptions(subscriptions.value + PluginSubscription(name.trim().ifBlank { "插件订阅" }, url.trim()))
        message.value = report(manager.installLink(url.trim(), progress))
    }
    fun unsubscribe(url: String) = work { manager.setSubscriptions(subscriptions.value.filterNot { it.url == url }) }
    fun updateSubscriptions() = work { message.value = report(manager.updateSubscriptions(progress)) }

    private fun report(results: List<InstallResult>): String {
        failures.value = results.filterIsInstance<InstallResult.Failed>()
        val installed = results.count { it is InstallResult.Installed }
        val existing = results.count { it is InstallResult.AlreadyInstalled }
        val failed = results.count { it is InstallResult.Failed }
        return if (results.isEmpty()) "没有找到可安装的插件" else "已安装 $installed 个，已存在 $existing 个，失败 $failed 个"
    }
    private fun work(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { repository.start(); block() } }
            catch (cancelled: CancellationException) { if (cancelled is TimeoutCancellationException) message.value = "检查超时，请稍后重试" else throw cancelled }
            catch (error: Exception) { message.value = if (error is IllegalArgumentException) error.message else "插件操作未完成，请检查文件或链接后重试" }
            finally { installProgress.value = null; busy.value = false }
        }
    }
}
