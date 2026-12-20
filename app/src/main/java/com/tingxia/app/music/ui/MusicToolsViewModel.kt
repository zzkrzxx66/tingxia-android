package com.tingxia.app.music.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingxia.app.music.audio.MusicAudioSettings
import com.tingxia.app.music.data.MusicCollection
import com.tingxia.app.music.data.MusicDao
import com.tingxia.app.music.download.MusicDownloadTask
import com.tingxia.app.music.files.*
import com.tingxia.app.music.health.MusicSourceHealthRepository
import com.tingxia.app.music.sync.MusicPlaylistSyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@HiltViewModel
class MusicToolsViewModel @Inject constructor(val files: MusicLocalFiles, private val transfer: MusicPlaylistTransfer,
    private val sync: MusicPlaylistSyncRepository, val audio: MusicAudioSettings,
    private val health: MusicSourceHealthRepository, private val dao: MusicDao) : ViewModel() {
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    val localResult = MutableStateFlow<MusicLocalImportResult?>(null)
    val openedPlaylist = MutableStateFlow<Long?>(null)
    init { viewModelScope.launch(Dispatchers.IO) { health.schedule(); if (dao.playlists().any { it.remoteCollection != null }) sync.schedule() } }
    fun importLocal(uris: List<Uri>) = work("正在导入本地音乐") {
        localResult.value = files.import(uris) { done, total, name -> busy.value = "正在导入 ${done + 1}/$total · $name" }
    }
    fun exportDownload(row: MusicDownloadTask, uri: Uri? = null) = work("正在导出音乐") {
        files.export(row, uri); message.value = if (uri == null) "已保存到系统 Music/TingXia 音乐目录" else "音乐文件已导出"
    }
    fun importPlaylist(uri: Uri) = work("正在导入歌单") { openedPlaylist.value = transfer.import(uri); message.value = "歌单已导入" }
    fun exportPlaylist(id: Long, uri: Uri) = work("正在导出歌单") { transfer.export(id, uri); message.value = "歌单文件已导出" }
    fun sharePlaylist(id: Long, openShare: (Uri) -> Unit) = work("正在准备分享") {
        val uri = transfer.share(id); withContext(Dispatchers.Main) { openShare(uri) }
    }
    fun follow(collection: MusicCollection) = work("正在订阅并读取完整歌单") { openedPlaylist.value = sync.follow(collection); message.value = "已订阅更新，新增歌曲会自动同步" }
    fun sync(id: Long) = work("正在更新歌单") { val count = sync.sync(id); message.value = "已补充 $count 首新歌，原有整理已保留" }
    fun pauseSync(id: Long, paused: Boolean) = work("正在保存同步偏好") { sync.pause(id, paused); message.value = if (paused) "歌单自动更新已暂停" else "歌单自动更新已开启" }
    fun setProfile(profile: com.tingxia.app.music.audio.MusicAudioProfile, route: String) = work("正在保存音效") { audio.setProfile(profile, route) }
    fun normalize(enabled: Boolean) = work("正在保存音量偏好") { audio.setNormalize(enabled) }
    fun desktop(enabled: Boolean) = work("正在保存桌面歌词偏好") { audio.setDesktopLyrics(enabled) }
    fun desktopLocked(locked: Boolean) {
        viewModelScope.launch {
            try { audio.setDesktopLyricsLocked(locked) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message.value = "无法保存桌面歌词锁定状态，请重试" }
        }
    }
    fun desktopBilingual(enabled: Boolean) {
        viewModelScope.launch {
            try { audio.setDesktopLyricsBilingual(enabled) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message.value = "无法保存桌面歌词双语设置，请重试" }
        }
    }
    fun lyricSize(size: Int) = work("正在保存字号") { audio.setLyricSize(size) }
    private fun work(label: String, block: suspend () -> Unit) {
        if (busy.value != null) return
        busy.value = label
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { block() } }
            catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) { message.value = if (error is IllegalArgumentException || error is IllegalStateException) error.message?.take(180) ?: "操作未完成，请重试" else "操作未完成，请检查文件或音乐源后重试" }
            finally { busy.value = null }
        }
    }
}
