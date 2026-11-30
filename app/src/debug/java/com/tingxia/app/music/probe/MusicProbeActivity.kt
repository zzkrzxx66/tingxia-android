package com.tingxia.app.music.probe

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.tingxia.app.BuildConfig
import com.tingxia.app.music.account.BiliAccountStore
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFolder
import com.tingxia.app.music.playback.MusicPlaybackStore
import com.tingxia.app.music.provider.BiliMusicProvider
import com.tingxia.app.player.PlayerController
import com.tingxia.app.ui.theme.TingXiaTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** The debug page is a controller. Playback survives leaving it, screen-off and rotation. */
@AndroidEntryPoint
class MusicProbeActivity : ComponentActivity() {
    @Inject lateinit var bili: BiliMusicProvider
    @Inject lateinit var accounts: BiliAccountStore
    @Inject lateinit var musicStore: MusicPlaybackStore
    @Inject lateinit var books: PlayerController

    private var input by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var sending by mutableStateOf(false)
    private var statusOverride by mutableStateOf<String?>(null)
    private var qr by mutableStateOf<Bitmap?>(null)
    private var folders by mutableStateOf<List<MusicFolder>>(emptyList())
    private var accountResult by mutableStateOf("")
    private var operation: Job? = null
    private var command: Job? = null
    private var commandGeneration = 0L
    private var operationGeneration = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        books.connect()
        record("听匣 P0 · ${BuildConfig.VERSION_NAME} · Android API ${Build.VERSION.SDK_INT} · 服务播放 v3")
        setContent {
            val playback by musicStore.state.collectAsStateWithLifecycle()
            val report by musicStore.report.collectAsStateWithLifecycle()
            TingXiaTheme {
                MusicProbeScreen(
                    accounts = accounts, input = input, busy = busy || sending || playback.isPreparing,
                    status = statusOverride ?: playback.message, item = playback.item,
                    qr = qr, folders = folders, accountResult = accountResult,
                    playing = playback.isPlaying, hasPlayer = playback.hasMedia, report = report,
                    onBack = { finish() }, onInput = { input = it },
                    onResolve = { cancelAccountWork(); sendCommand { books.playMusicLink(input) } },
                    onCancel = { cancelAccountWork(); sendCommand { books.stopMusic() } },
                    onToggle = { sendCommand { books.toggleMusic() } },
                    onSeek = { sendCommand { books.seekMusicForward() } },
                    onRefresh = { sendCommand { books.refreshMusic() } },
                    onQr = ::login,
                    onLogout = {
                        launchProbe("退出本地登录") {
                            withContext(Dispatchers.IO) { accounts.logout() }
                            folders = emptyList(); accountResult = ""
                            statusOverride = "已清除本机登录状态"
                            record("本地会话已清除")
                        }
                    },
                    onFolders = ::readFolders, onFolder = ::readFolder,
                    onFollowings = ::readFollowings, onRecommendations = ::readRecommendations,
                    onCopyReport = {
                        getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("听匣音乐接入验证", report))
                        statusOverride = "验证记录已复制"
                    },
                )
            }
        }
    }

    private fun sendCommand(action: suspend () -> Boolean) {
        val generation = ++commandGeneration
        command?.cancel()
        statusOverride = null
        command = lifecycleScope.launch {
            sending = true
            try {
                if (!withTimeout(10_000) { action() }) statusOverride = "播放服务暂时不可用，请重试"
            } catch (_: TimeoutCancellationException) {
                statusOverride = "连接播放服务超时，请重试"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ensureActive()
                statusOverride = "播放命令未完成，请重试"
            } finally {
                if (generation == commandGeneration) sending = false
            }
        }
    }

    private fun login() = launchProbe("获取登录二维码", timeoutMs = 190_000) {
        val generation = accounts.generation
        val session = withContext(Dispatchers.IO) { bili.qrSession() }
        qr = withContext(Dispatchers.Default) {
            val matrix = QRCodeWriter().encode(session.url, BarcodeFormat.QR_CODE, 600, 600)
            val pixels = IntArray(600 * 600) { i -> if (matrix[i % 600, i / 600]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
            Bitmap.createBitmap(pixels, 600, 600, Bitmap.Config.ARGB_8888)
        }
        record("二维码已获取；等待用户扫码")
        repeat(90) {
            delay(2_000)
            val result = withContext(Dispatchers.IO) { bili.pollQr(session) }
            when (result.code) {
                86101 -> statusOverride = "请用 B 站 App 扫码"
                86090 -> statusOverride = "已扫码，请在 B 站 App 确认登录"
                86038 -> { statusOverride = "二维码已过期，请重新获取"; record("二维码过期"); return@launchProbe }
                0 -> {
                    withContext(Dispatchers.IO) { bili.loginWithCookie(result.cookie, generation) }
                    folders = emptyList(); accountResult = ""
                    statusOverride = "B 站登录成功"
                    record("登录成功，已校验账号身份")
                    return@launchProbe
                }
                else -> throw MusicException(com.tingxia.app.music.model.MusicFailure.UNAVAILABLE, "二维码状态暂时无法识别（${result.code}）")
            }
        }
        statusOverride = "扫码等待已结束，请重新获取二维码"
        record("扫码等待超时")
    }

    private fun readFolders() = launchProbe("读取收藏夹") {
        folders = withContext(Dispatchers.IO) { bili.folders() }
        accountResult = "读到 ${folders.size} 个收藏夹。点击收藏夹可检查完整成员清单。"
        statusOverride = "收藏夹列表读取完成"
        record("收藏夹列表读取成功 · ${folders.size} 个")
    }

    private fun readFolder(folder: MusicFolder) = launchProbe("检查收藏夹完整清单", timeoutMs = 120_000) {
        val snapshot = withContext(Dispatchers.IO) { bili.favoriteSnapshot(folder.id) }
        val playable = snapshot.resources.count { it.playable }
        accountResult = "「${snapshot.folder.name}」共 ${snapshot.resources.size} 项，其中 $playable 项可继续解析；其余成员保留在清单中。"
        statusOverride = "完整清单检查通过"
        record("收藏夹完整清单读取成功 · ${snapshot.resources.size} 项 · 可解析 $playable 项")
    }

    private fun readFollowings() = launchProbe("读取关注列表") {
        val creators = withContext(Dispatchers.IO) { bili.followings(1) }
        accountResult = "关注列表第 1 页：${creators.size} 位\n" + creators.take(8).joinToString("、") { it.name }
        statusOverride = "关注列表第 1 页读取完成"
        record("关注列表第 1 页读取成功 · ${creators.size} 位（未检查全部分页）")
    }

    private fun readRecommendations() = launchProbe("读取登录态推荐") {
        val page = withContext(Dispatchers.IO) { bili.discovery(personal = true) }
        accountResult = "登录态推荐第 1 页：${page.items.size} 项。请与同账号的 B 站首页人工对照；此处尚未筛选音乐。\n" + page.items.take(5).joinToString("\n") { it.title }
        statusOverride = "登录态推荐请求完成"
        record("登录态推荐第 1 页返回 · ${page.items.size} 项（个性化效果待人工核验）")
    }

    private fun launchProbe(label: String, timeoutMs: Long = 60_000, block: suspend () -> Unit) {
        cancelAccountWork()
        val generation = operationGeneration
        operation = lifecycleScope.launch {
            busy = true
            statusOverride = label
            record(label)
            try {
                withTimeout(timeoutMs) { block() }
            } catch (_: TimeoutCancellationException) {
                statusOverride = "验证超时，请检查网络或稍后重试"
                record("验证超时")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                statusOverride = if (error is MusicException) error.message.orEmpty() else "验证未完成，请检查网络或账号状态后重试"
                record("验证失败 · ${if (error is MusicException) listOfNotNull(error.kind.name, error.diagnosticCode).joinToString(" · ") else "UNEXPECTED"}")
            } finally {
                if (generation == operationGeneration) { qr = null; busy = false }
            }
        }
    }

    private fun cancelAccountWork() {
        operationGeneration++
        operation?.cancel(); operation = null
        busy = false; qr = null
    }

    private fun record(message: String) = musicStore.record(message)

    override fun onStop() {
        cancelAccountWork()
        statusOverride = null
        record("页面进入后台；音乐由播放服务继续管理")
        super.onStop()
    }
}
