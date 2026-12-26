package com.tingxia.app.music

import android.app.Application
import io.github.marckuku.listentime.core.model.MusicItem as PluginSong
import io.github.marckuku.listentime.core.plugin.InstallFailure
import io.github.marckuku.listentime.core.plugin.InstallResult
import io.github.marckuku.listentime.core.plugin.MusicLyrics
import io.github.marckuku.listentime.core.plugin.PluginHttp
import io.github.marckuku.listentime.core.plugin.PluginInfo
import io.github.marckuku.listentime.core.plugin.PluginManager
import io.github.marckuku.listentime.core.plugin.clampPluginDelayMs
import io.github.marckuku.listentime.core.plugin.decodePluginLyricBytes
import io.github.marckuku.listentime.core.plugin.guardEngineCloseCancellation
import io.github.marckuku.listentime.core.plugin.parseLrc
import io.github.marckuku.listentime.core.plugin.resolveSongQualityUrl
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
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
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MusicPluginSecurityTest {

    @Test
    fun ssrfBlocksPrivateLoopbackLinkLocalMulticastAndIpv6UlaAddresses() {
        val blocked = listOf(
            "127.0.0.1",
            "10.0.0.1",
            "172.16.0.5",
            "192.168.1.10",
            "169.254.169.254",
            "0.0.0.0",
            "100.64.0.1",
            "224.0.0.1",
            "::1",
            "::",
            "fe80::1",
            "fc00::1",
            "fd12:3456:789a::1",
            "ff02::1",
        )
        for (ip in blocked) {
            val addr = InetAddress.getByName(ip)
            assertTrue("Expected $ip to be blocked", PluginHttp.isBlockedAddress(addr, allowLoopback = false))
        }
        assertFalse(PluginHttp.isBlockedAddress(InetAddress.getByName("127.0.0.1"), allowLoopback = true))
        assertFalse(PluginHttp.isBlockedAddress(InetAddress.getByName("::1"), allowLoopback = true))
        assertTrue(PluginHttp.isBlockedAddress(InetAddress.getByName("192.168.1.10"), allowLoopback = true))
        assertTrue(PluginHttp.isBlockedAddress(InetAddress.getByName("169.254.169.254"), allowLoopback = true))
        assertFalse(PluginHttp.isBlockedAddress(InetAddress.getByName("8.8.8.8"), allowLoopback = false))
        assertFalse(PluginHttp.isBlockedAddress(InetAddress.getByName("2606:4700:4700::1111"), allowLoopback = false))
    }

    @Test
    fun ssrfAllowsVpnFakeIpForPublicDomainsWhileStillBlockingIpLiteralsAndDangerousTargets() {
        // Android TUN VPN Fake-IP ranges (Clash/Mihomo/sing-box/Surge/Tailscale) must work for public hostnames.
        val vpnFakeIps = listOf("198.18.0.1", "198.19.255.254", "10.0.0.2", "172.16.0.5", "100.64.0.5", "fc00::1")
        for (ip in vpnFakeIps) {
            val addr = InetAddress.getByName(ip)
            assertFalse(
                "Public domain via VPN Fake-IP $ip should be allowed",
                PluginHttp.isBlockedResolvedAddress("hebijunge.github.io", addr, allowLoopback = false),
            )
            assertTrue(
                "Direct IP literal $ip must still be blocked",
                PluginHttp.isBlockedHost(ip, allowLoopback = false),
            )
            assertTrue(
                "Resolved check for IP literal $ip must still be blocked",
                PluginHttp.isBlockedResolvedAddress(ip, addr, allowLoopback = false),
            )
        }
        // Loopback, metadata link-local, home LAN, unspecified, and multicast remain blocked even for public domains.
        val alwaysBlocked = listOf("127.0.0.1", "169.254.169.254", "192.168.1.1", "0.0.0.0", "224.0.0.1", "::1", "fe80::1")
        for (ip in alwaysBlocked) {
            val addr = InetAddress.getByName(ip)
            assertTrue(
                "Dangerous address $ip must remain blocked even for public domain",
                PluginHttp.isBlockedResolvedAddress("hebijunge.github.io", addr, allowLoopback = false),
            )
        }
        assertTrue(PluginHttp.isBlockedHost("localhost", allowLoopback = false))
        assertTrue(PluginHttp.isBlockedHost("router.local", allowLoopback = false))
        assertTrue(PluginHttp.isBlockedHost("0x7f000001", allowLoopback = false))
        assertFalse(PluginHttp.isBlockedHost("hebijunge.github.io", allowLoopback = false))
    }

    @Test
    fun pluginHttpAllowsPublicDomainsThroughLocalHttpProxyWhileStillBlockingLocalTargetsAndRedirects(): Unit = runBlocking {
        MockWebServer().use { proxyServer ->
            proxyServer.enqueue(MockResponse().setBody("proxied-ok"))
            proxyServer.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .addHeader("Location", "http://127.0.0.1:${proxyServer.port}/secret"),
            )
            proxyServer.enqueue(MockResponse().setBody("should-never-be-fetched"))

            // Simulate Android VpnService.setHttpProxy("127.0.0.1", port) returning an unresolved loopback proxy.
            val selector = object : ProxySelector() {
                override fun select(uri: URI?): List<Proxy> = listOf(
                    Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("127.0.0.1", proxyServer.port)),
                )
                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
            }
            val baseClient = OkHttpClient.Builder().proxySelector(selector).build()
            try {
                val strictHttp = PluginHttp(baseClient, allowLoopback = false)

                // 1. Public domain routed through 127.0.0.1 HTTP proxy must succeed.
                val okReply = strictHttp.execute(
                    buildJsonObject {
                        put("method", "GET")
                        put("url", "http://music.example.com/song")
                    }.toString(),
                )
                val okJson = Json.parseToJsonElement(okReply).jsonObject
                assertEquals(200, okJson["status"]?.jsonPrimitive?.content?.toInt())
                assertEquals("proxied-ok", okJson["body"]?.jsonPrimitive?.content)
                assertEquals(1, proxyServer.requestCount)

                // 2. Direct request to loopback/private host must STILL be blocked without contacting the proxy.
                val blockedLocal = strictHttp.execute(
                    buildJsonObject {
                        put("method", "GET")
                        put("url", "http://127.0.0.1:${proxyServer.port}/secret")
                    }.toString(),
                )
                assertEquals("network", Json.parseToJsonElement(blockedLocal).jsonObject["error"]?.jsonPrimitive?.content)
                assertEquals("Proxy must not receive requests for blocked local targets", 1, proxyServer.requestCount)

                // 3. Redirect from a public domain to loopback/private host must STILL be blocked before reaching proxy.
                val blockedRedirect = strictHttp.execute(
                    buildJsonObject {
                        put("method", "GET")
                        put("url", "http://music.example.com/redirect")
                    }.toString(),
                )
                assertEquals("network", Json.parseToJsonElement(blockedRedirect).jsonObject["error"]?.jsonPrimitive?.content)
                assertEquals("Proxy must not receive redirected request to 127.0.0.1", 2, proxyServer.requestCount)
            } finally {
                baseClient.connectionPool.evictAll()
                baseClient.dispatcher.executorService.shutdownNow()
            }
        }
        // Also verify explicit OkHttpClient.Builder().proxy(...) and double-wrapping idempotency.
        MockWebServer().use { proxyServer ->
            proxyServer.enqueue(MockResponse().setBody("explicit-proxy-ok"))
            val explicitClient = OkHttpClient.Builder()
                .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", proxyServer.port)))
                .build()
            try {
                val doubleWrapped = PluginHttp(PluginHttp.safeClient(explicitClient, allowLoopback = false), allowLoopback = false)
                val reply = doubleWrapped.execute(
                    buildJsonObject {
                        put("method", "GET")
                        put("url", "http://music.example.com/explicit")
                    }.toString(),
                )
                val json = Json.parseToJsonElement(reply).jsonObject
                assertEquals(200, json["status"]?.jsonPrimitive?.content?.toInt())
                assertEquals("explicit-proxy-ok", json["body"]?.jsonPrimitive?.content)
                assertEquals(1, proxyServer.requestCount)
            } finally {
                explicitClient.connectionPool.evictAll()
                explicitClient.dispatcher.executorService.shutdownNow()
            }
        }
        Unit
    }

    @Test
    fun pluginHttpBlocksLoopbackByDefaultAndBlocksRedirectsToPrivateTargets(): Unit = runBlocking {
        val baseClient = OkHttpClient()
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("secret"))
            val strictHttp = PluginHttp(baseClient, allowLoopback = false)
            val blockedReply = strictHttp.execute(
                buildJsonObject {
                    put("method", "GET")
                    put("url", server.url("/local").toString())
                }.toString(),
            )
            assertEquals("network", Json.parseToJsonElement(blockedReply).jsonObject["error"]?.jsonPrimitive?.content)
            assertEquals(0, server.requestCount)
        }
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .addHeader("Location", "http://169.254.169.254/latest/meta-data/"),
            )
            val loopbackHttp = PluginHttp(baseClient, allowLoopback = true)
            val redirectReply = loopbackHttp.execute(
                buildJsonObject {
                    put("method", "GET")
                    put("url", server.url("/redirect").toString())
                }.toString(),
            )
            assertEquals("network", Json.parseToJsonElement(redirectReply).jsonObject["error"]?.jsonPrimitive?.content)
            assertEquals(1, server.requestCount)
        }
        baseClient.connectionPool.evictAll()
        baseClient.dispatcher.executorService.shutdownNow()
        Unit
    }

    @Test
    fun pluginHttpIsolatesCookiesByPlatformScope(): Unit = runBlocking {
        val baseClient = OkHttpClient()
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .addHeader("Set-Cookie", "session=alpha-token; Path=/")
                    .setBody("ok"),
            )
            server.enqueue(MockResponse().setBody("ok-alpha"))
            server.enqueue(MockResponse().setBody("ok-beta"))

            val rootHttp = PluginHttp(baseClient, allowLoopback = true)
            val alpha = rootHttp.cookieScope("alpha")
            val beta = rootHttp.cookieScope("beta")

            val req = buildJsonObject {
                put("method", "GET")
                put("url", server.url("/api").toString())
            }.toString()

            alpha.execute(req)
            alpha.execute(req)
            beta.execute(req)

            server.takeRequest()
            val alphaSecond = server.takeRequest()
            val betaFirst = server.takeRequest()
            assertEquals("session=alpha-token", alphaSecond.getHeader("Cookie"))
            assertNull("Cookies must not leak across plugins", betaFirst.getHeader("Cookie"))
        }
        baseClient.connectionPool.evictAll()
        baseClient.dispatcher.executorService.shutdownNow()
        Unit
    }

    @Test
    fun pluginHttpHandlesMalformedJsonOversizedRequestAndOversizedResponseSafely(): Unit = runBlocking {
        val baseClient = OkHttpClient()
        val http = PluginHttp(baseClient, allowLoopback = true)

        val badJsonReply = http.execute("{not-valid-json")
        assertEquals("invalid_request", Json.parseToJsonElement(badJsonReply).jsonObject["error"]?.jsonPrimitive?.content)

        val hugeBase64 = Base64.getEncoder().encodeToString(ByteArray(PluginHttp.MaxRequestBodyBytes + 64))
        val hugeReqReply = http.execute(
            buildJsonObject {
                put("method", "POST")
                put("url", "https://example.invalid/upload")
                put("bodyBase64", hugeBase64)
            }.toString(),
        )
        assertEquals("network", Json.parseToJsonElement(hugeReqReply).jsonObject["error"]?.jsonPrimitive?.content)

        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("a".repeat(PluginHttp.MaxTextBodyBytes + 1024)))
            val largeReply = http.execute(
                buildJsonObject {
                    put("method", "GET")
                    put("url", server.url("/huge").toString())
                }.toString(),
            )
            assertEquals("network", Json.parseToJsonElement(largeReply).jsonObject["error"]?.jsonPrimitive?.content)
        }
        baseClient.connectionPool.evictAll()
        baseClient.dispatcher.executorService.shutdownNow()
        Unit
    }

    @Test
    fun pluginDelayIsClampedAndEngineCloseCancellationDoesNotCancelActiveCaller(): Unit = runBlocking {
        assertEquals(0L, clampPluginDelayMs(-500L))
        assertEquals(1_200L, clampPluginDelayMs(1_200L))
        assertEquals(15_000L, clampPluginDelayMs(600_000L))

        val error = runCatching {
            guardEngineCloseCancellation<String> {
                throw CancellationException("Already closed.")
            }
        }.exceptionOrNull()
        assertTrue("Active caller should receive IllegalStateException, got $error", error is IllegalStateException)

        var sawCancellation = false
        val job = launch {
            try {
                guardEngineCloseCancellation {
                    delay(10_000)
                }
            } catch (_: CancellationException) {
                sawCancellation = true
            }
        }
        delay(50)
        job.cancelAndJoin()
        assertTrue("Genuine caller cancellation must still propagate", sawCancellation)
    }

    @Test
    fun pluginManagerUpdateRejectsCrossPlatformReplacementAndAcceptsMatchingPlatform(): Unit = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "plugins").deleteRecursively()
        val client = OkHttpClient()
        MockWebServer().use { server ->
            val srcUrl = server.url("/plugin.js").toString()
            val manager = PluginManager.createWithProbeForTesting(context, client, allowLoopback = true) { code ->
                val parts = code.split("|")
                val platform = parts[0]
                val version = parts[1]
                val hash = MessageDigest.getInstance("SHA-256").digest(code.toByteArray()).joinToString("") { "%02x".format(it) }
                PluginInfo(
                    platform = platform,
                    version = version,
                    appVersion = ">=0.6.0",
                    author = "test",
                    description = null,
                    srcUrl = srcUrl,
                    methods = setOf("search", "getMediaSource"),
                    variables = emptyList(),
                    declared = JsonObject(emptyMap()),
                    hash = hash,
                    error = null,
                    message = null,
                )
            }
            manager.start()
            val installed = manager.installFiles(listOf("alpha.js" to "alpha|1.0.0")).single()
            assertTrue(installed is InstallResult.Installed)

            // Hijacked update returns another platform ("beta") — must be rejected without touching alpha or installing beta.
            server.enqueue(MockResponse().setBody("beta|2.0.0"))
            val hijacked = manager.update("alpha")
            assertTrue(hijacked is InstallResult.Failed)
            assertEquals(InstallFailure.CannotParse, (hijacked as InstallResult.Failed).reason)
            assertEquals(listOf("alpha" to "1.0.0"), manager.plugins.value.orEmpty().map { it.platform to it.info.version })

            // Legitimate matching platform update succeeds.
            server.enqueue(MockResponse().setBody("alpha|2.0.0"))
            val upgraded = manager.update("alpha")
            assertTrue(upgraded is InstallResult.Installed)
            assertEquals(listOf("alpha" to "2.0.0"), manager.plugins.value.orEmpty().map { it.platform to it.info.version })
        }
        File(context.filesDir, "plugins").deleteRecursively()
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdownNow()
        Unit
    }

    @Test
    fun qualityUrlFallbackHandlesUnnormalizedAliases() {
        val song = PluginSong.from(
            buildJsonObject {
                put("id", "42")
                put("title", "Track")
                put(
                    "qualities",
                    buildJsonObject {
                        put("flac", buildJsonObject { put("url", "https://cdn.example/lossless.flac") })
                        put("320k", buildJsonObject { put("url", "https://cdn.example/high.mp3") })
                        put("128k", buildJsonObject { put("url", "https://cdn.example/std.mp3") })
                    },
                )
            },
            "demo",
        )!!
        assertEquals("https://cdn.example/lossless.flac", resolveSongQualityUrl(song, "super"))
        assertEquals("https://cdn.example/high.mp3", resolveSongQualityUrl(song, "high"))
        assertEquals("https://cdn.example/std.mp3", resolveSongQualityUrl(song, "standard"))
        assertNull(resolveSongQualityUrl(song, "master"))
    }

    @Test
    fun pluginLyricsSupportsGbkDecodingLongFractionsAndCacheClear() {
        val sample = "[01:02.3456]<01:02.34>中文歌词"
        val gbk = sample.toByteArray(Charset.forName("GB18030"))
        assertEquals(sample, decodePluginLyricBytes(gbk))
        val parsed = parseLrc(sample)
        assertEquals(1, parsed.size)
        assertEquals(62_345L, parsed.single().timeMs)
        assertEquals("中文歌词", parsed.single().text)

        val context = RuntimeEnvironment.getApplication()
        val client = OkHttpClient()
        val manager = PluginManager(context, client)
        val lyrics = MusicLyrics(context, manager, client)
        val song = PluginSong.from(buildJsonObject { put("id", "song-1"); put("title", "T") }, "demo")!!
        val md5Platform = MessageDigest.getInstance("MD5").digest("demo".toByteArray()).joinToString("") { "%02x".format(it) }
        val md5Id = MessageDigest.getInstance("MD5").digest("song-1".toByteArray()).joinToString("") { "%02x".format(it) }
        val chosenFile = File(File(File(context.filesDir, "lyrics"), md5Platform), "$md5Id.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:01.00]chosen")
        }
        val cacheFile = File(File(File(context.cacheDir, "lyrics"), md5Platform), "$md5Id.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:01.00]cached")
        }
        lyrics.clearCache(song)
        assertFalse(chosenFile.exists())
        assertFalse(cacheFile.exists())
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdownNow()
    }
}
