package com.tingxia.app.update

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tingxia.app.BuildConfig
import com.tingxia.app.data.repo.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdateRepository internal constructor(
    private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val scope: CoroutineScope,
    apiClientFactory: () -> OkHttpClient,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        preferences: UserPreferencesRepository,
    ) : this(
        context,
        preferences,
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
        {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(false)
                .build()
        },
    )

    private val cachePrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val updatesDir: File by lazy {
        File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
    }

    private val apiClient: OkHttpClient by lazy(apiClientFactory)

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _sheetVisible = MutableStateFlow(false)
    val sheetVisible: StateFlow<Boolean> = _sheetVisible.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    /** Collected only while the activity is in the foreground. */
    suspend fun monitorAutomaticChecks() {
        monitorAppUpdateChecks(
            enabled = preferences.appUpdateAutoCheck,
            mirrorPrefix = preferences.appUpdateMirrorPrefix,
        ) { checkForUpdate(manual = false) }
    }

    fun openSheet() {
        val ready = _state.value as? AppUpdateState.ReadyToInstall
        if (ready != null && !hasApkMagic(File(ready.apkPath))) {
            _state.compareAndSet(ready, AppUpdateState.Available(ready.release, manual = true))
        }
        _sheetVisible.value = true
    }

    /** The cache may have been cleared while the system permission screen was visible. */
    suspend fun verifiedInstallFile(path: String): File? = withContext(Dispatchers.IO) {
        val ready = _state.value as? AppUpdateState.ReadyToInstall ?: return@withContext null
        if (path != ready.apkPath) return@withContext null
        val file = File(path)
        if (!matchesUpdateDigest(file, ready.verifiedDigest)) {
            _state.compareAndSet(ready, AppUpdateState.Available(ready.release, manual = true))
            return@withContext null
        }
        file.takeIf { _state.value == ready }
    }

    fun dismissSheet() {
        _sheetVisible.value = false
    }

    fun cleanupOldApks() {
        scope.launch {
            runCatching {
                val dir = File(context.cacheDir, UPDATES_DIR_NAME)
                if (!dir.isDirectory) return@runCatching
                val currentVersion = BuildConfig.VERSION_NAME
                dir.listFiles()?.forEach { file ->
                    if (!file.isFile) return@forEach
                    val name = file.name
                    if (name.endsWith(".part")) {
                        if (downloadJob?.isActive != true) file.delete()
                        return@forEach
                    }
                    if (name.endsWith(".apk")) {
                        val ver = name.removePrefix("tingxia-").removeSuffix(".apk")
                        if (AppVersion.compare(ver, currentVersion) <= 0) {
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    fun checkForUpdate(manual: Boolean) {
        val currentState = _state.value
        if (currentState is AppUpdateState.Downloading || currentState is AppUpdateState.Verifying) {
            if (manual) _sheetVisible.value = true
            return
        }
        if (currentState is AppUpdateState.ReadyToInstall && manual) {
            openSheet()
            return
        }
        if (checkJob?.isActive == true) {
            if (manual) _sheetVisible.value = true
            return
        }
        checkJob = scope.launch {
            try {
                if (!manual) {
                    val autoEnabled = preferences.appUpdateAutoCheck.first()
                    if (!autoEnabled) return@launch
                    val lastChecked = preferences.appUpdateLastCheckedAt.first()
                    if (!isAutomaticAppUpdateCheckDue(lastChecked, System.currentTimeMillis())) return@launch
                }

                _state.value = AppUpdateState.Checking(manual = manual)
                val mirrorPrefix = preferences.appUpdateMirrorPrefix.first()
                val release = fetchLatestRelease(mirrorPrefix)
                val nowMs = System.currentTimeMillis()

                if (!AppVersion.isNewer(release.versionName, BuildConfig.VERSION_NAME)) {
                    preferences.setAppUpdateLastCheckedAt(nowMs)
                    _state.value = AppUpdateState.UpToDate(
                        currentVersion = BuildConfig.VERSION_NAME,
                        checkedAtMs = nowMs,
                        manual = manual,
                    )
                    return@launch
                }

                val ignored = preferences.appUpdateIgnoredVersion.first()
                if (!manual && ignored.isNotBlank() && AppVersion.compare(release.versionName, ignored) <= 0) {
                    preferences.setAppUpdateLastCheckedAt(nowMs)
                    _state.value = AppUpdateState.Idle
                    return@launch
                }

                val cachedApk = apkFileFor(release.versionName)
                val nextState = if (hasApkMagic(cachedApk)) {
                    val expected = expectedDigest(release, mirrorPrefix)
                    if (expected != null && matchesUpdateDigest(cachedApk, expected)) {
                        AppUpdateState.ReadyToInstall(release, cachedApk.absolutePath, expected)
                    } else if (expected == null) {
                        AppUpdateState.Error(UNVERIFIED_MESSAGE, release, manual)
                    } else {
                        cachedApk.delete()
                        AppUpdateState.Available(release, manual)
                    }
                } else AppUpdateState.Available(release, manual)
                // Only a complete check starts the daily interval. Digest fetch failures must remain retryable.
                if (nextState !is AppUpdateState.Error) {
                    preferences.setAppUpdateLastCheckedAt(System.currentTimeMillis())
                }
                _state.value = nextState
                if (manual || nextState !is AppUpdateState.Error) _sheetVisible.value = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                Log.w(TAG, "App update check failed", err)
                _state.value = AppUpdateState.Error(
                    message = friendlyErrorMessage(err),
                    release = null,
                    manual = manual,
                )
                if (manual) _sheetVisible.value = true
            }
        }
    }

    fun startDownload(release: AppReleaseInfo) {
        if (downloadJob?.isActive == true) return
        downloadJob = scope.launch {
            val targetApk = apkFileFor(release.versionName)
            val partFile = File(updatesDir, "${targetApk.name}.part")
            try {
                _sheetVisible.value = true
                _state.value = AppUpdateState.Downloading(
                    release = release,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes,
                    speedBytesPerSec = 0L,
                )

                val mirrorPrefix = preferences.appUpdateMirrorPrefix.first()
                val expected = expectedDigest(release, mirrorPrefix) ?: throw IOException(UNVERIFIED_MESSAGE)
                if (hasApkMagic(targetApk) && matchesUpdateDigest(targetApk, expected)) {
                    _state.value = AppUpdateState.ReadyToInstall(release, targetApk.absolutePath, expected)
                    return@launch
                }
                val candidates = buildDownloadCandidates(release.apkDownloadUrl, mirrorPrefix)
                var lastError: Exception? = null
                var downloaded = false
                for (url in candidates) {
                    currentCoroutineContext().ensureActive()
                    try {
                        streamToFile(url, mirrorPrefix, partFile, release)
                        downloaded = true
                        break
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (err: Exception) {
                        lastError = err
                        partFile.delete()
                    }
                }
                if (!downloaded) {
                    throw lastError ?: IOException("下载安装包失败")
                }

                _state.value = AppUpdateState.Verifying(release)
                if (!hasApkMagic(partFile)) {
                    partFile.delete()
                    throw IOException("下载的文件不是有效的 Android 安装包，请重试或改用浏览器下载")
                }

                if (!matchesUpdateDigest(partFile, expected)) {
                    throw IOException("安装包完整性校验失败（SHA-256 不匹配），请重新下载")
                }
                if (targetApk.exists()) targetApk.delete()
                if (!partFile.renameTo(targetApk)) {
                    partFile.copyTo(targetApk, overwrite = true)
                    partFile.delete()
                }

                _state.value = AppUpdateState.ReadyToInstall(
                    release = release,
                    apkPath = targetApk.absolutePath,
                    verifiedDigest = expected,
                )
            } catch (cancelled: CancellationException) {
                partFile.delete()
                if (_state.value is AppUpdateState.Downloading || _state.value is AppUpdateState.Verifying) {
                    _state.value = AppUpdateState.Available(release = release, manual = true)
                }
                throw cancelled
            } catch (err: Exception) {
                partFile.delete()
                Log.w(TAG, "APK download failed", err)
                _state.value = AppUpdateState.Error(
                    message = friendlyErrorMessage(err),
                    release = release,
                    manual = true,
                )
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun ignoreVersion(versionName: String) {
        scope.launch {
            preferences.setAppUpdateIgnoredVersion(versionName)
        }
        _sheetVisible.value = false
        val current = _state.value
        if (current is AppUpdateState.Available && current.release.versionName == versionName) {
            _state.value = AppUpdateState.Idle
        }
    }

    private fun apkFileFor(versionName: String): File {
        val safeVersion = AppVersion.normalizeVersion(versionName).ifEmpty { "latest" }
        return File(updatesDir, "tingxia-$safeVersion.apk")
    }

    private suspend fun fetchLatestRelease(mirrorPrefix: String): AppReleaseInfo = withContext(Dispatchers.IO) {
        val cachedEtag = cachePrefs.getString(KEY_ETAG, null)
        val cachedBody = cachePrefs.getString(KEY_CACHED_RELEASE_JSON, null)
        val cachedRelease = cachedBody?.let(AppVersion::parseReleaseJson)
        if (cachedRelease == null && (cachedEtag != null || cachedBody != null)) {
            // Drop both values before requesting fresh JSON so an invalid cache cannot keep receiving 304s.
            cachePrefs.edit()
                .remove(KEY_ETAG)
                .remove(KEY_CACHED_RELEASE_JSON)
                .apply()
        }
        val urls = buildApiCandidates(mirrorPrefix)
        var lastError: Exception? = null
        for ((index, url) in urls.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (!AppVersion.isAllowedUpdateUrl(url, mirrorPrefix)) continue
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "TingXia/${BuildConfig.VERSION_NAME} (Android)")
            if (index == 0 && !cachedEtag.isNullOrBlank() && cachedRelease != null) {
                reqBuilder.header("If-None-Match", cachedEtag)
            }
            val call = apiClient.newCall(reqBuilder.build())
            val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
            try {
                call.execute().use { response ->
                    if (response.code == 304) {
                        return@withContext cachedRelease
                            ?: throw IOException("缓存的版本信息无效，请重试检查更新")
                    }
                    if (response.code == 403 || response.code == 429) {
                        throw IOException("GitHub API 请求受限（HTTP ${response.code}），请稍后再试或前往浏览器查看")
                    }
                    if (!response.isSuccessful) {
                        throw IOException("检查更新失败（HTTP ${response.code}）")
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) throw IOException("未获取到版本信息")
                    val parsed = AppVersion.parseReleaseJson(body)
                        ?: throw IOException("未找到可用的安装包发布版本")
                    val etag = response.header("ETag")
                    cachePrefs.edit()
                        .putString(KEY_ETAG, etag)
                        .putString(KEY_CACHED_RELEASE_JSON, body)
                        .apply()
                    return@withContext parsed
                }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                lastError = e
            } finally {
                cancelHandle.dispose()
            }
        }
        throw lastError ?: IOException("无法连接 GitHub 检查更新，请检查网络或配置下载加速镜像")
    }

    private suspend fun streamToFile(
        url: String,
        mirrorPrefix: String,
        partFile: File,
        release: AppReleaseInfo,
    ) = withContext(Dispatchers.IO) {
        if (!AppVersion.isAllowedUpdateUrl(url, mirrorPrefix)) {
            throw IOException("下载链接不受信任")
        }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "TingXia/${BuildConfig.VERSION_NAME} (Android)")
            .build()
        val call = downloadClient.newCall(request)
        val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("安装包下载失败（HTTP ${response.code}）")
                }
                val finalUrl = response.request.url.toString()
                if (!AppVersion.isAllowedUpdateUrl(finalUrl, mirrorPrefix)) {
                    throw IOException("重定向目标不受信任，已中止下载")
                }
                val body = response.body ?: throw IOException("安装包响应为空")
                val reportedLength = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                if (reportedLength > MAX_APK_BYTES) {
                    throw IOException("安装包体积异常，已中止下载")
                }

                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)
                var lastEmitAt = SystemClock.elapsedRealtime()
                var lastEmitBytes = 0L
                var speedBps = 0L

                FileOutputStream(partFile).use { out ->
                    body.byteStream().use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (n == 0) continue
                            downloaded += n
                            if (downloaded > MAX_APK_BYTES) {
                                throw IOException("安装包大小超出安全限制，已中止下载")
                            }
                            out.write(buffer, 0, n)

                            val now = SystemClock.elapsedRealtime()
                            val elapsed = now - lastEmitAt
                            if (elapsed >= PROGRESS_EMIT_INTERVAL_MS) {
                                val deltaBytes = downloaded - lastEmitBytes
                                speedBps = if (elapsed > 0L) (deltaBytes * 1_000L) / elapsed else speedBps
                                lastEmitAt = now
                                lastEmitBytes = downloaded
                                _state.value = AppUpdateState.Downloading(
                                    release = release,
                                    downloadedBytes = downloaded,
                                    totalBytes = reportedLength,
                                    speedBytesPerSec = speedBps,
                                )
                            }
                        }
                    }
                }
                if (downloaded <= 0L) throw IOException("安装包下载不完整")
                if (reportedLength > 0L && downloaded != reportedLength) {
                    throw IOException("安装包下载不完整（已下 $downloaded / $reportedLength 字节），请重试")
                }
                _state.value = AppUpdateState.Downloading(
                    release = release,
                    downloadedBytes = downloaded,
                    totalBytes = downloaded,
                    speedBytesPerSec = speedBps,
                )
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            cancelHandle.dispose()
        }
    }

    private suspend fun expectedDigest(release: AppReleaseInfo, mirrorPrefix: String): String? =
        release.sha256SumsUrl?.let { fetchExpectedSha256(it, mirrorPrefix, release.apkName) }

    private suspend fun fetchExpectedSha256(
        sumsUrl: String,
        mirrorPrefix: String,
        apkName: String,
    ): String? {
        val candidates = buildDownloadCandidates(sumsUrl, mirrorPrefix)
        for (url in candidates) {
            currentCoroutineContext().ensureActive()
            if (!AppVersion.isAllowedUpdateUrl(url, mirrorPrefix)) continue
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TingXia/${BuildConfig.VERSION_NAME} (Android)")
                .build()
            val call = apiClient.newCall(req)
            val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val text = resp.body?.string().orEmpty()
                    val digest = AppVersion.parseSha256ForAsset(text, apkName)
                    if (digest != null) return digest
                }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
            } finally {
                cancelHandle.dispose()
            }
        }
        return null
    }

    private fun buildApiCandidates(mirrorPrefix: String): List<String> {
        val cleanMirror = AppVersion.sanitizeMirrorPrefix(mirrorPrefix)
        return if (cleanMirror.isNotEmpty()) {
            listOf(LATEST_RELEASE_API_URL, AppVersion.applyMirrorPrefix(LATEST_RELEASE_API_URL, cleanMirror))
        } else {
            listOf(LATEST_RELEASE_API_URL)
        }
    }

    private fun buildDownloadCandidates(rawUrl: String, mirrorPrefix: String): List<String> {
        val cleanMirror = AppVersion.sanitizeMirrorPrefix(mirrorPrefix)
        return if (cleanMirror.isNotEmpty()) {
            val mirrored = AppVersion.applyMirrorPrefix(rawUrl, cleanMirror)
            if (mirrored != rawUrl) listOf(mirrored, rawUrl) else listOf(rawUrl)
        } else {
            listOf(rawUrl)
        }
    }

    private fun hasApkMagic(file: File): Boolean = runCatching {
        if (file.length() < 4L) return@runCatching false
        val header = ByteArray(4)
        FileInputStream(file).use { it.read(header) } == 4 &&
            header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }.getOrDefault(false)

    private fun friendlyErrorMessage(err: Exception): String {
        val raw = err.message.orEmpty()
        return when {
            raw.contains("HTTP") || raw.contains("校验") || raw.contains("安装包") || raw.contains("镜像") -> raw
            err is java.net.SocketTimeoutException -> "连接超时，国内网络可尝试在设置中填写加速镜像或用浏览器下载"
            err is java.net.UnknownHostException -> "无法解析服务器地址，请检查网络连接"
            else -> "检查或下载更新失败：${raw.ifBlank { "网络异常" }}"
        }
    }

    companion object {
        private const val TAG = "AppUpdate"
        private const val PREFS_NAME = "app_update_cache"
        private const val KEY_ETAG = "latest_etag"
        private const val KEY_CACHED_RELEASE_JSON = "latest_release_json"
        private const val UNVERIFIED_MESSAGE = "未取得此安装包的 SHA-256 校验值，请重试或打开发布页"
        private const val UPDATES_DIR_NAME = "app-updates"
        const val RELEASES_PAGE_URL = "https://github.com/zzkrzxx66/tingxia-android/releases"
        private const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/zzkrzxx66/tingxia-android/releases/latest"
        private const val PROGRESS_EMIT_INTERVAL_MS = 150L
        private const val MAX_APK_BYTES = 120L * 1024L * 1024L
    }
}

internal fun matchesUpdateDigest(file: File, expected: String?): Boolean {
    if (expected.isNullOrBlank() || !file.isFile || file.length() == 0L) return false
    return try {
        sha256File(file).equals(expected, ignoreCase = true)
    } catch (_: IOException) {
        false
    }
}

private fun sha256File(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(16 * 1024)
    FileInputStream(file).use { input ->
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n > 0) digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
