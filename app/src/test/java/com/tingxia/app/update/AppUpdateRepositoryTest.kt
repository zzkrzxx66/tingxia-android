package com.tingxia.app.update

import android.app.Application
import android.content.Context
import com.tingxia.app.BuildConfig
import com.tingxia.app.data.repo.MediaPreferencesRepository
import com.tingxia.app.data.repo.UserPreferencesRepository
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class AppUpdateRepositoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val cache = context.getSharedPreferences("app_update_cache", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val replies = ConcurrentLinkedQueue<Reply>()
    private val requests = CopyOnWriteArrayList<Request>()
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        requests += request
        val reply = replies.poll() ?: throw IOException("Unexpected test request to ${request.url}")
        reply.failure?.let { throw it }
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(reply.code)
            .message("Test response")
            .body(reply.body.toResponseBody("application/json".toMediaType()))
            .apply { reply.etag?.let { header("ETag", it) } }
            .build()
    }.build()
    private lateinit var preferences: UserPreferencesRepository
    private lateinit var repository: AppUpdateRepository

    @Before
    fun setUp() = runBlocking {
        cache.edit().clear().commit()
        File(context.cacheDir, "app-updates").deleteRecursively()
        preferences = UserPreferencesRepository(context, MediaPreferencesRepository(context))
        preferences.setAppUpdateAutoCheck(true)
        preferences.setAppUpdateLastCheckedAt(0L)
        preferences.setAppUpdateIgnoredVersion("")
        preferences.setAppUpdateMirrorPrefix("")
        repository = AppUpdateRepository(context, preferences, scope) { client }
    }

    @After
    fun tearDown() = runBlocking {
        scope.coroutineContext.job.cancelAndJoin()
        client.dispatcher.executorService.shutdownNow()
        client.connectionPool.evictAll()
    }

    @Test
    fun digestFailureKeepsLastSuccessUnchangedAndAutomaticRetryRecovers() = runBlocking {
        val previousSuccess = System.currentTimeMillis() - 2 * DAY_MS
        preferences.setAppUpdateLastCheckedAt(previousSuccess)
        val apk = cachedApk()
        replies += Reply(body = releaseJson(), etag = "release-etag")
        replies += Reply(code = 503)

        val failure = check() as AppUpdateState.Error
        assertFalse(failure.manual)
        assertNotNull(failure.release)
        assertFalse(repository.sheetVisible.value)
        assertEquals(previousSuccess, preferences.appUpdateLastCheckedAt.first())
        assertTrue(apk.isFile)

        replies += Reply(code = 304)
        replies += Reply(body = "${digest(apk)}  $APK_NAME")
        val recovered = check() as AppUpdateState.ReadyToInstall
        assertEquals(apk.absolutePath, recovered.apkPath)
        assertEquals(digest(apk), recovered.verifiedDigest)
        assertTrue(preferences.appUpdateLastCheckedAt.first() > previousSuccess)
        assertEquals("release-etag", requests[2].header("If-None-Match"))
        assertTrue(repository.sheetVisible.value)

        repository.dismissSheet()
        assertEquals(recovered, check())
        assertEquals(4, requests.size)
        assertFalse(repository.sheetVisible.value)
    }

    @Test
    fun manualDigestFailureShowsErrorAndRemainsEligibleForAutomaticRetry() = runBlocking {
        cachedApk()
        replies += Reply(body = releaseJson())
        replies += Reply(failure = IOException("offline"))

        val failure = check(manual = true) as AppUpdateState.Error
        assertTrue(failure.manual)
        assertTrue(repository.sheetVisible.value)
        assertEquals(0L, preferences.appUpdateLastCheckedAt.first())
    }

    @Test
    fun digestMismatchDiscardsTheCachedApkAndRecordsSuccessfulCheck() = runBlocking {
        val apk = cachedApk()
        replies += Reply(body = releaseJson())
        replies += Reply(body = "${"f".repeat(64)}  $APK_NAME")

        assertTrue(check() is AppUpdateState.Available)
        assertFalse(apk.exists())
        assertTrue(preferences.appUpdateLastCheckedAt.first() > 0L)
    }

    @Test
    fun availableUpdateRecordsSuccessAndThrottlesFurtherAutomaticChecks() = runBlocking {
        replies += Reply(body = releaseJson())

        val available = check() as AppUpdateState.Available
        assertTrue(preferences.appUpdateLastCheckedAt.first() > 0L)
        repository.dismissSheet()
        assertEquals(available, check())
        assertEquals(1, requests.size)
        assertFalse(repository.sheetVisible.value)
    }

    @Test
    fun upToDateResponseRecordsSuccessWithoutShowingSheet() = runBlocking {
        replies += Reply(body = releaseJson(BuildConfig.VERSION_NAME))

        assertTrue(check() is AppUpdateState.UpToDate)
        assertTrue(preferences.appUpdateLastCheckedAt.first() > 0L)
        assertFalse(repository.sheetVisible.value)
        check()
        assertEquals(1, requests.size)
    }

    @Test
    fun ignoredVersionRecordsSuccessWithoutShowingSheet() = runBlocking {
        preferences.setAppUpdateIgnoredVersion(VERSION)
        replies += Reply(body = releaseJson())

        assertEquals(AppUpdateState.Idle, check())
        assertTrue(preferences.appUpdateLastCheckedAt.first() > 0L)
        assertFalse(repository.sheetVisible.value)
        check()
        assertEquals(1, requests.size)
    }

    @Test
    fun invalidCacheIsReplacedWithoutSendingItsEtag() = runBlocking {
        val freshBody = releaseJson(BuildConfig.VERSION_NAME)
        for (invalidBody in listOf(null, "{broken", "{}", "")) {
            preferences.setAppUpdateLastCheckedAt(0L)
            seedCache(invalidBody)
            replies += Reply(body = freshBody, etag = "fresh-etag")

            assertTrue(check() is AppUpdateState.UpToDate)
            assertNull(requests.last().header("If-None-Match"))
            assertEquals(freshBody, cache.getString("latest_release_json", null))
            assertEquals("fresh-etag", cache.getString("latest_etag", null))
        }
        assertEquals(4, requests.size)
    }

    @Test
    fun failedRefreshClearsInvalidCacheAndNextAutomaticCheckCanRecover() = runBlocking {
        seedCache("{broken")
        replies += Reply(code = 503)

        assertTrue(check() is AppUpdateState.Error)
        assertFalse(cache.contains("latest_etag"))
        assertFalse(cache.contains("latest_release_json"))
        assertEquals(0L, preferences.appUpdateLastCheckedAt.first())
        assertFalse(repository.sheetVisible.value)

        replies += Reply(body = releaseJson(BuildConfig.VERSION_NAME), etag = "fresh-etag")
        assertTrue(check() is AppUpdateState.UpToDate)
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.header("If-None-Match") == null })
        assertTrue(preferences.appUpdateLastCheckedAt.first() > 0L)
    }

    @Test
    fun validCacheIsReusedForNotModifiedResponse() = runBlocking {
        val body = releaseJson(BuildConfig.VERSION_NAME)
        seedCache(body)
        replies += Reply(code = 304)

        assertTrue(check() is AppUpdateState.UpToDate)
        assertEquals("cached-etag", requests.single().header("If-None-Match"))
        assertEquals(body, cache.getString("latest_release_json", null))
        assertTrue(preferences.appUpdateLastCheckedAt.first() > 0L)
    }

    @Test
    fun invalidFreshResponsePreservesValidCacheAndDoesNotAdvanceLastSuccess() = runBlocking {
        val body = releaseJson(BuildConfig.VERSION_NAME)
        seedCache(body)
        replies += Reply(body = "{broken", etag = "invalid-etag")

        assertTrue(check() is AppUpdateState.Error)
        assertEquals(body, cache.getString("latest_release_json", null))
        assertEquals("cached-etag", cache.getString("latest_etag", null))
        assertEquals(0L, preferences.appUpdateLastCheckedAt.first())
        assertFalse(repository.sheetVisible.value)

        replies += Reply(code = 304)
        assertTrue(check() is AppUpdateState.UpToDate)
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.header("If-None-Match") == "cached-etag" })
    }

    @Test
    fun notModifiedWithoutUsableCacheDoesNotCountAsSuccessfulCheck() = runBlocking {
        seedCache("{broken")
        replies += Reply(code = 304)

        assertTrue(check() is AppUpdateState.Error)
        assertFalse(cache.contains("latest_etag"))
        assertEquals(0L, preferences.appUpdateLastCheckedAt.first())
        assertFalse(repository.sheetVisible.value)

        replies += Reply(body = releaseJson(BuildConfig.VERSION_NAME))
        assertTrue(check() is AppUpdateState.UpToDate)
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.header("If-None-Match") == null })
    }

    @Test
    fun mirrorFallbackCanRefreshInvalidCacheWithoutReusingItsEtag() = runBlocking {
        preferences.setAppUpdateMirrorPrefix("https://mirror.example/")
        seedCache("{broken")
        replies += Reply(code = 503)
        replies += Reply(body = releaseJson(BuildConfig.VERSION_NAME), etag = "fresh-etag")

        assertTrue(check() is AppUpdateState.UpToDate)
        assertEquals(listOf("api.github.com", "mirror.example"), requests.map { it.url.host })
        assertTrue(requests.all { it.header("If-None-Match") == null })
        assertEquals("fresh-etag", cache.getString("latest_etag", null))
    }

    private suspend fun check(manual: Boolean = false): AppUpdateState {
        repository.checkForUpdate(manual)
        withTimeout(10_000L) { scope.coroutineContext.job.children.toList().joinAll() }
        return repository.state.value
    }

    private fun seedCache(body: String?) {
        cache.edit()
            .putString("latest_etag", "cached-etag")
            .putString("latest_release_json", body)
            .commit()
    }

    private fun cachedApk(): File = File(context.cacheDir, "app-updates/$APK_NAME").apply {
        parentFile!!.mkdirs()
        writeBytes(byteArrayOf(0x50, 0x4b, 0x03, 0x04, 1, 2, 3, 4))
    }

    private fun digest(file: File): String = MessageDigest.getInstance("SHA-256")
        .digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    private fun releaseJson(version: String = VERSION): String = """
        {
          "tag_name": "v$version",
          "assets": [
            {
              "name": "$APK_NAME",
              "browser_download_url": "https://github.com/zzkrzxx66/tingxia-android/releases/download/v$version/$APK_NAME"
            },
            {
              "name": "SHA256SUMS.txt",
              "browser_download_url": "https://github.com/zzkrzxx66/tingxia-android/releases/download/v$version/SHA256SUMS.txt"
            }
          ]
        }
    """.trimIndent()

    private data class Reply(
        val code: Int = 200,
        val body: String = "",
        val etag: String? = null,
        val failure: IOException? = null,
    )

    private companion object {
        const val VERSION = "999.0.0"
        const val APK_NAME = "tingxia-$VERSION.apk"
        const val DAY_MS = 24 * 60 * 60 * 1_000L
    }
}
