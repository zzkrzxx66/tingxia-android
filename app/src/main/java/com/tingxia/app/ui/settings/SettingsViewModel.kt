package com.tingxia.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import com.tingxia.app.data.repo.MediaPreferencesRepository
import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.data.repo.ThemeMode
import com.tingxia.app.data.repo.PlaybackErrorPolicy
import com.tingxia.app.player.BookAudioEnhanceMode
import com.tingxia.app.player.SeekOffsets
import com.tingxia.app.update.AppUpdateRepository
import com.tingxia.app.update.AppUpdateState
import com.tingxia.app.update.AppVersion
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@androidx.annotation.OptIn(UnstableApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val mediaPreferences: MediaPreferencesRepository,
    private val backupOperations: com.tingxia.app.data.backup.BackupOperations,
    private val appUpdateRepository: AppUpdateRepository,
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = preferences.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)

    val defaultSpeed: StateFlow<Float> = preferences.defaultSpeed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1.0f)

    val dynamicColor: StateFlow<Boolean> = preferences.dynamicColor
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val oledBlack: StateFlow<Boolean> = preferences.oledBlack
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val accentPreset: StateFlow<String?> = preferences.accentPreset
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val appTextScale: StateFlow<Float> = preferences.appTextScale
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1.0f)

    val updateCheckEnabled: StateFlow<Boolean> = preferences.updateCheckEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val appUpdateAutoCheck: StateFlow<Boolean> = preferences.appUpdateAutoCheck
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val appUpdateMirrorPrefix: StateFlow<String> = preferences.appUpdateMirrorPrefix
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val appUpdateState: StateFlow<AppUpdateState> = appUpdateRepository.state

    val playbackErrorPolicy: StateFlow<PlaybackErrorPolicy> = preferences.playbackErrorPolicy
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            PlaybackErrorPolicy.STOP,
        )

    val skipSilenceEnabled: StateFlow<Boolean> = preferences.skipSilenceEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val smartRewindEnabled: StateFlow<Boolean> = preferences.smartRewindEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val seekBackwardSeconds: StateFlow<Int> = preferences.seekBackwardSeconds
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            SeekOffsets.DEFAULT_BACKWARD_SECONDS,
        )

    val seekForwardSeconds: StateFlow<Int> = preferences.seekForwardSeconds
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            SeekOffsets.DEFAULT_FORWARD_SECONDS,
        )

    val headsetSkipSeekMode: StateFlow<Boolean> = preferences.headsetSkipSeekMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val bookNavigationAutoPause: StateFlow<Boolean> = preferences.bookNavigationAutoPause
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val bookAudioEnhanceMode: StateFlow<BookAudioEnhanceMode> = preferences.bookAudioEnhanceMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BookAudioEnhanceMode.OFF)

    val sleepFadeOutEnabled: StateFlow<Boolean> = preferences.sleepFadeOutEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val sleepShakeToExtend: StateFlow<Boolean> = preferences.sleepShakeToExtend
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val wifiMusicQuality: StateFlow<String> = mediaPreferences.pluginQuality
    val cellularMusicQuality: StateFlow<String> = mediaPreferences.cellularPluginQuality

    private val _message = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _error = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setDefaultSpeed(speed: Float) {
        viewModelScope.launch { preferences.setDefaultSpeed(speed) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferences.setDynamicColor(enabled) }
    }

    fun setOledBlack(enabled: Boolean) {
        viewModelScope.launch { preferences.setOledBlack(enabled) }
    }

    fun setAccentPreset(key: String?) {
        viewModelScope.launch { preferences.setAccentPreset(key) }
    }

    fun setAppTextScale(scale: Float) {
        viewModelScope.launch { preferences.setAppTextScale(scale) }
    }

    fun setPlaybackErrorPolicy(policy: PlaybackErrorPolicy) {
        viewModelScope.launch { preferences.setPlaybackErrorPolicy(policy) }
    }

    fun setUpdateCheckEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setUpdateCheckEnabled(enabled) }
    }

    fun setAppUpdateAutoCheck(enabled: Boolean) {
        viewModelScope.launch { preferences.setAppUpdateAutoCheck(enabled) }
    }

    fun setAppUpdateMirrorPrefix(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isNotEmpty() && AppVersion.sanitizeMirrorPrefix(trimmed).isEmpty()) {
            _error.value = "加速镜像须为有效的 https:// 地址"
            return false
        }
        val clean = AppVersion.sanitizeMirrorPrefix(trimmed)
        viewModelScope.launch {
            preferences.setAppUpdateMirrorPrefix(clean)
            _message.value = if (clean.isEmpty()) "已恢复 GitHub 官方直连" else "已保存下载加速镜像"
        }
        return true
    }

    fun checkOrOpenAppUpdate() {
        when (appUpdateState.value) {
            is AppUpdateState.Available,
            is AppUpdateState.Downloading,
            is AppUpdateState.Verifying,
            is AppUpdateState.ReadyToInstall,
            -> appUpdateRepository.openSheet()
            else -> {
                appUpdateRepository.openSheet()
                appUpdateRepository.checkForUpdate(manual = true)
            }
        }
    }

    fun setSkipSilenceEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSkipSilenceEnabled(enabled) }
    }

    fun setSmartRewindEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSmartRewindEnabled(enabled) }
    }

    fun setSeekBackwardSeconds(seconds: Int) {
        viewModelScope.launch { preferences.setSeekBackwardSeconds(seconds) }
    }

    fun setSeekForwardSeconds(seconds: Int) {
        viewModelScope.launch { preferences.setSeekForwardSeconds(seconds) }
    }

    fun setHeadsetSkipSeekMode(enabled: Boolean) {
        viewModelScope.launch { preferences.setHeadsetSkipSeekMode(enabled) }
    }

    fun setBookNavigationAutoPause(enabled: Boolean) {
        viewModelScope.launch { preferences.setBookNavigationAutoPause(enabled) }
    }

    fun setBookAudioEnhanceMode(mode: BookAudioEnhanceMode) {
        viewModelScope.launch { preferences.setBookAudioEnhanceMode(mode) }
    }

    fun setSleepFadeOutEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSleepFadeOutEnabled(enabled) }
    }

    fun setSleepShakeToExtend(enabled: Boolean) {
        viewModelScope.launch { preferences.setSleepShakeToExtend(enabled) }
    }

    fun setWifiMusicQuality(qualityKey: String) {
        viewModelScope.launch {
            runCatching { mediaPreferences.setPluginQuality(qualityKey) }
                .onFailure { _error.value = it.message ?: "无法保存音质设置" }
        }
    }

    fun setCellularMusicQuality(qualityKey: String) {
        viewModelScope.launch {
            runCatching { mediaPreferences.setCellularPluginQuality(qualityKey) }
                .onFailure { _error.value = it.message ?: "无法保存移动网络音质" }
        }
    }

    val backupPreview = backupOperations.preview
    val backupBusy = backupOperations.busy
    val backupResult = backupOperations.result
    val retrySettings = backupOperations.retrySettings
    val lastBackupAt = preferences.lastBackupAt.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)
    val includeBackupCovers = kotlinx.coroutines.flow.MutableStateFlow(false)
    fun exportBackup(uri: Uri) = backupOperations.export(uri, includeBackupCovers.value)
    fun importBackup(uri: Uri) = backupOperations.read(uri)
    fun dismissBackupPreview() { if (backupBusy.value == null) backupPreview.value = null }
    fun confirmRestore() = backupOperations.restore()
    fun retryRestoreSettings() = backupOperations.retrySettingsOnly()
    fun dismissBackupResult() { backupResult.value = null }

    fun clearMessage() { _message.value = null }
    fun clearError() { _error.value = null }
}
