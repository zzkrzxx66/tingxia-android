package io.github.marckuku.listentime.core.plugin

import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * The network behind plugins' axios and fetch. A request arrives as JSON from the JS side and the reply goes back as
 * JSON, so the bridge stays one string each way. Headers are sent exactly as given (no CORS, Referer and Cookie
 * included). Cookies are isolated per plugin platform via [cookieScope] so one plugin cannot read another plugin's
 * session cookies. Private, loopback, link-local, unspecified, multicast and IPv6 ULA targets are blocked on both the
 * initial request and every redirect hop unless [allowLoopback] is explicitly enabled for local tests.
 */
class PluginHttp private constructor(
    private val baseClient: OkHttpClient,
    private val allowLoopback: Boolean,
    private val cookies: CookieJar,
    private val scopedJars: ConcurrentHashMap<String, MemoryCookieJar>,
) {
    constructor(base: OkHttpClient, allowLoopback: Boolean = false) : this(
        baseClient = safeClient(base, allowLoopback),
        allowLoopback = allowLoopback,
        cookies = MemoryCookieJar(),
        scopedJars = ConcurrentHashMap(),
    )

    private val client = baseClient.newBuilder().cookieJar(cookies).build()

    /** Returns a [PluginHttp] sharing the guarded client but with a dedicated cookie jar for [platform]. */
    fun cookieScope(platform: String): PluginHttp {
        val key = platform.trim()
        if (key.isEmpty()) return isolated()
        val jar = scopedJars.computeIfAbsent(key) { MemoryCookieJar() }
        return PluginHttp(baseClient, allowLoopback, jar, scopedJars)
    }

    /** Returns a [PluginHttp] with an ephemeral, non-shared cookie jar (used for plugin probing). */
    fun isolated(): PluginHttp = PluginHttp(baseClient, allowLoopback, MemoryCookieJar(), scopedJars)

    /** Drops any stored cookies for [platform] when that plugin is uninstalled. */
    fun clearCookies(platform: String) {
        scopedJars.remove(platform.trim())
    }

    suspend fun execute(requestJson: String): String {
        val request = try {
            Json.parseToJsonElement(requestJson).jsonObject
        } catch (_: Exception) {
            return error("invalid_request")
        }
        val call = try {
            newCall(request)
        } catch (_: IllegalArgumentException) {
            return error("network")
        }
        return try {
            call.await().use { reply(it, request.flag("binary") == true) }
        } catch (_: InterruptedIOException) {
            error("timeout")
        } catch (_: IOException) {
            error("network")
        }
    }

    private fun newCall(request: JsonObject): Call {
        val method = request.text("method") ?: "GET"
        val urlText = request.text("url").orEmpty()
        val parsedUrl = urlText.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid URL")
        require(parsedUrl.scheme == "http" || parsedUrl.scheme == "https") { "Unsupported URL scheme" }

        val headers = request["headers"] as? JsonObject ?: JsonObject(emptyMap())
        val contentType = headers.entries.firstOrNull { it.key.equals("content-type", true) }?.value
            ?.let { (it as? JsonPrimitive)?.contentOrNull }

        val body = request.text("bodyBase64")?.let { encoded ->
            require(encoded.length <= MaxRequestBase64Chars) { "Request bodyBase64 exceeds limit" }
            val decoded = Base64.getDecoder().decode(encoded)
            require(decoded.size <= MaxRequestBodyBytes) { "Request body exceeds limit" }
            decoded.toRequestBody(null)
        } ?: request.text("body")?.let { text ->
            val bytes = text.encodeToByteArray()
            require(bytes.size <= MaxRequestBodyBytes) { "Request body exceeds limit" }
            bytes.toRequestBody(null)
        }

        val builder = Request.Builder().url(parsedUrl)
        headers.forEach { (name, value) ->
            (value as? JsonPrimitive)?.contentOrNull?.let { builder.addHeader(name, it) }
        }
        if (contentType == null && body != null && method !in BodylessMethods) {
            builder.header("Content-Type", "text/plain;charset=UTF-8")
        }
        builder.method(method, if (method in BodylessMethods) null else body ?: ByteArray(0).toRequestBody(null))

        val timeout = (request.long("timeout")?.takeIf { it > 0 } ?: DefaultTimeoutMs).coerceAtMost(MaxTimeoutMs)
        val ownCookie = headers.keys.any { it.equals("cookie", true) }
        val redirects = (request.int("maxRedirects") ?: 5) > 0
        val tuned = client.newBuilder()
            .callTimeout(timeout, TimeUnit.MILLISECONDS)
            .followRedirects(redirects).followSslRedirects(redirects)
            .apply { if (ownCookie) cookieJar(ReadOnlyCookieJar(cookies)) }
            .build()
        return tuned.newCall(builder.build())
    }

    private fun reply(response: Response, binary: Boolean): String = buildJsonObject {
        put("status", response.code)
        put("statusText", response.message)
        put("url", response.request.url.toString())
        put("headers", buildJsonArray {
            response.headers.forEach { (name, value) ->
                add(buildJsonArray { add(JsonPrimitive(name)); add(JsonPrimitive(value)) })
            }
        })
        val body = response.body ?: throw IOException("empty response")
        val maxBytes = if (binary) MaxBinaryBodyBytes else MaxTextBodyBytes
        val bytes = body.source().readCapped(maxBytes) ?: throw IOException("response is too large")
        if (binary) put("bodyBase64", Base64.getEncoder().encodeToString(bytes))
        else put("body", bytes.toString(body.contentType()?.charset() ?: Charsets.UTF_8))
    }.toString()

    private fun error(code: String) = buildJsonObject { put("error", code) }.toString()

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                continuation.resume(response) { response.close() }
            }

            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }
        })
    }

    private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.long(name: String) = (this[name] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.int(name: String) = (this[name] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.flag(name: String) = (this[name] as? JsonPrimitive)?.booleanOrNull

    companion object {
        private val BodylessMethods = setOf("GET", "HEAD")

        /** Used when a plugin asks for no timeout; a request must not stay open forever. */
        const val DefaultTimeoutMs = 12_000L
        const val MaxTimeoutMs = 25_000L
        const val MaxTextBodyBytes = 4 * 1024 * 1024
        const val MaxBinaryBodyBytes = 8 * 1024 * 1024
        const val MaxRequestBodyBytes = 8 * 1024 * 1024
        private const val MaxRequestBase64Chars = ((MaxRequestBodyBytes + 2) / 3) * 4 + 16

        /**
         * Wraps [base] with DNS-level and network-hop SSRF validation so every request and every redirect hop is
         * checked against private, loopback, link-local, unspecified, multicast, and IPv6 ULA addresses.
         */
        fun safeClient(base: OkHttpClient, allowLoopback: Boolean = false): OkHttpClient {
            val baseDns = (base.dns as? SafeDns)?.delegate ?: base.dns
            val builder = base.newBuilder().dns(SafeDns(baseDns, allowLoopback))
            val hasGuard = base.networkInterceptors.any { it is SsrfNetworkInterceptor && it.allowLoopback == allowLoopback }
            if (!hasGuard) {
                builder.addNetworkInterceptor(SsrfNetworkInterceptor(allowLoopback))
            }
            return builder.build()
        }

        /** Returns true when [address] belongs to a private, local, multicast, unspecified, or IPv6 ULA range. */
        fun isBlockedAddress(address: InetAddress, allowLoopback: Boolean = false): Boolean {
            if (allowLoopback && address.isLoopbackAddress) return false
            if (address.isLoopbackAddress ||
                address.isSiteLocalAddress ||
                address.isLinkLocalAddress ||
                address.isAnyLocalAddress ||
                address.isMulticastAddress
            ) return true
            val bytes = address.address
            if (bytes.size == 4) {
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                if (b0 == 0) return true
                if (b0 == 100 && (b1 and 0xC0) == 64) return true
                if (b0 == 198 && (b1 == 18 || b1 == 19)) return true
                if (b0 >= 240) return true
            } else if (bytes.size == 16) {
                val b0 = bytes[0].toInt() and 0xFF
                // IPv6 ULA fc00::/7
                if ((b0 and 0xFE) == 0xFC) return true
                // IPv4-mapped IPv6 ::ffff:0:0/96
                val ipv4Mapped = (0..9).all { bytes[it] == 0.toByte() } &&
                    bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
                if (ipv4Mapped) {
                    val mapped = InetAddress.getByAddress(bytes.copyOfRange(12, 16))
                    return isBlockedAddress(mapped, allowLoopback)
                }
            }
            return false
        }
    }
}

private class SafeDns(
    val delegate: Dns,
    private val allowLoopback: Boolean,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        if (addresses.isEmpty()) throw UnknownHostException("No addresses for $hostname")
        for (address in addresses) {
            if (PluginHttp.isBlockedAddress(address, allowLoopback)) {
                throw UnknownHostException("Blocked private or local address for $hostname")
            }
        }
        return addresses
    }
}

private class SsrfNetworkInterceptor(val allowLoopback: Boolean) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val scheme = request.url.scheme
        if (scheme != "http" && scheme != "https") {
            throw IOException("Unsupported URL scheme: $scheme")
        }
        val remoteAddress = chain.connection()?.socket()?.inetAddress
        if (remoteAddress != null && PluginHttp.isBlockedAddress(remoteAddress, allowLoopback)) {
            throw IOException("Blocked private or local address: ${request.url.host}")
        }
        return chain.proceed(request)
    }
}

private data class CookieKey(val name: String, val domain: String, val path: String)

/** Bounded per-plugin cookie store (LRU/FIFO capped at [maxCookies]). */
private class MemoryCookieJar(private val maxCookies: Int = MaxCookies) : CookieJar {
    private val cookies = LinkedHashMap<CookieKey, Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val now = System.currentTimeMillis()
        cookies.forEach { cookie ->
            val key = CookieKey(cookie.name, cookie.domain, cookie.path)
            this.cookies.remove(key)
            if (cookie.expiresAt < now) return@forEach
            while (this.cookies.size >= maxCookies) {
                val oldest = this.cookies.entries.iterator().next().key
                this.cookies.remove(oldest)
            }
            this.cookies[key] = cookie
        }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val iterator = cookies.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.expiresAt < now) iterator.remove()
        }
        return cookies.values.filter { it.matches(url) }
    }

    private companion object {
        const val MaxCookies = 256
    }
}

/** Stores what the server sets but adds nothing, so a plugin's own Cookie header goes out unchanged. */
private class ReadOnlyCookieJar(private val store: CookieJar) : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = store.saveFromResponse(url, cookies)
    override fun loadForRequest(url: HttpUrl): List<Cookie> = emptyList()
}
