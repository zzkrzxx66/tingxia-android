package io.github.marckuku.listentime.core.plugin

import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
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
         * Wraps [base] with request-, proxy-, DNS-, and network-hop SSRF validation so every request and every
         * redirect hop is checked against private, loopback, link-local, unspecified, multicast, and IPv6 ULA targets,
         * while still allowing requests to route through user-configured system/VPN HTTP or SOCKS proxies (such as
         * Android `VpnService.setHttpProxy(127.0.0.1:port)` or LAN `192.168.x.x:port`).
         */
        fun safeClient(base: OkHttpClient, allowLoopback: Boolean = false): OkHttpClient {
            val baseDns = (base.dns as? SafeDns)?.delegate ?: base.dns
            val baseProxySelector = when {
                base.proxy != null -> FixedProxySelector(base.proxy!!)
                base.proxySelector is SafeProxySelector -> (base.proxySelector as SafeProxySelector).delegate
                else -> base.proxySelector
            }
            val proxyContext = ProxyResolutionContext()
            val builder = base.newBuilder()
                .proxy(null)
                .proxySelector(SafeProxySelector(baseProxySelector, allowLoopback, proxyContext))
                .dns(SafeDns(baseDns, allowLoopback, proxyContext))
            builder.interceptors().removeAll { it is SsrfRequestInterceptor }
            builder.addInterceptor(SsrfRequestInterceptor(allowLoopback, proxyContext))
            builder.networkInterceptors().removeAll { it is SsrfNetworkInterceptor }
            builder.addNetworkInterceptor(SsrfNetworkInterceptor(allowLoopback))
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

        /**
         * Checks the literal URL hostname before DNS resolution (applied to both the initial request and every
         * redirect hop). Blocks local hostnames (`localhost`, `*.local`) and any IP literal targeting a private,
         * loopback, link-local, benchmark/Fake-IP, CGNAT, multicast, unspecified, or IPv6 ULA range.
         */
        fun isBlockedHost(rawHost: String, allowLoopback: Boolean = false): Boolean {
            val host = rawHost.trim().lowercase().removePrefix("[").removeSuffix("]").trimEnd('.')
            if (host.isEmpty()) return true
            if (host == "localhost" || host.endsWith(".localhost")) return !allowLoopback
            if (host.endsWith(".local") || host.endsWith(".home.arpa")) return true
            if (looksLikeIpLiteral(host)) {
                val parsed = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return true
                return isBlockedAddress(parsed, allowLoopback)
            }
            return false
        }

        /**
         * Validates a DNS-resolved IP for [hostname]. When [hostname] is a literal IP or local hostname, full
         * [isBlockedAddress] rules apply. For normal public domain names, Android VPN TUN clients (Clash/Mihomo,
         * sing-box, Shadowrocket, Surge, Tailscale, etc.) routinely return Fake-IP addresses in `198.18.0.0/15`,
         * `10.0.0.0/8`, `172.16.0.0/12`, `100.64.0.0/10`, or `fc00::/7`; those proxy ranges are permitted for public
         * hostnames while loopback (`127.0.0.0/8`, `::1`), unspecified (`0.0.0.0/8`, `::`), link-local / metadata
         * (`169.254.0.0/16`, `fe80::/10`), multicast, reserved (`240.0.0.0/4`), and home LAN (`192.168.0.0/16`)
         * remain blocked.
         */
        fun isBlockedResolvedAddress(
            hostname: String,
            address: InetAddress,
            allowLoopback: Boolean = false,
        ): Boolean {
            val host = hostname.trim().lowercase().removePrefix("[").removeSuffix("]").trimEnd('.')
            if (host.isEmpty() || host == "localhost" || host.endsWith(".localhost") ||
                host.endsWith(".local") || host.endsWith(".home.arpa") || looksLikeIpLiteral(host)
            ) {
                return isBlockedAddress(address, allowLoopback)
            }
            if (allowLoopback && address.isLoopbackAddress) return false
            if (address.isLoopbackAddress ||
                address.isLinkLocalAddress ||
                address.isAnyLocalAddress ||
                address.isMulticastAddress
            ) return true
            val bytes = address.address
            if (bytes.size == 4) {
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                if (b0 == 0 || b0 >= 240) return true
                if (b0 == 192 && b1 == 168) return true
                return false
            } else if (bytes.size == 16) {
                val ipv4Mapped = (0..9).all { bytes[it] == 0.toByte() } &&
                    bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
                if (ipv4Mapped) {
                    val mapped = InetAddress.getByAddress(bytes.copyOfRange(12, 16))
                    return isBlockedResolvedAddress(hostname, mapped, allowLoopback)
                }
            }
            return false
        }

        private fun looksLikeIpLiteral(host: String): Boolean {
            if (host.contains(':')) return true
            val parts = host.split('.')
            if (parts.isEmpty() || parts.size > 4) return false
            return parts.all { part ->
                part.isNotEmpty() && (
                    part.all { it in '0'..'9' } ||
                        (part.startsWith("0x") && part.length > 2 &&
                            part.substring(2).all { it in '0'..'9' || it in 'a'..'f' })
                )
            }
        }
    }
}

internal fun normalizeHost(rawHost: String): String =
    rawHost.trim().lowercase().removePrefix("[").removeSuffix("]").trimEnd('.')

private class ProxyResolutionContext {
    private val allowedProxyHosts = ThreadLocal<Set<String>>()

    fun set(hosts: Set<String>) {
        if (hosts.isEmpty()) allowedProxyHosts.remove()
        else allowedProxyHosts.set(hosts)
    }

    fun contains(hostname: String): Boolean =
        allowedProxyHosts.get()?.contains(normalizeHost(hostname)) == true

    fun clear() {
        allowedProxyHosts.remove()
    }
}

private class FixedProxySelector(private val proxy: Proxy) : ProxySelector() {
    override fun select(uri: URI?): List<Proxy> = listOf(proxy)
    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
}

/**
 * Validates target URL hostnames before proxy selection on both initial requests and redirect hops.
 * For allowed public hosts, records the system/VPN proxy's own host so [SafeDns] can resolve the
 * local/LAN proxy address (e.g. `127.0.0.1:7890` or `192.168.x.x:7890`) without permitting direct
 * requests to local/private targets.
 */
private class SafeProxySelector(
    val delegate: ProxySelector,
    private val allowLoopback: Boolean,
    private val proxyContext: ProxyResolutionContext,
) : ProxySelector() {
    override fun select(uri: URI?): List<Proxy> {
        val targetHost = uri?.host.orEmpty()
        if (PluginHttp.isBlockedHost(targetHost, allowLoopback)) {
            proxyContext.clear()
            return listOf(Proxy.NO_PROXY)
        }
        val selected = runCatching { delegate.select(uri) }.getOrNull().orEmpty().ifEmpty { listOf(Proxy.NO_PROXY) }
        val proxyHosts = buildSet {
            for (proxy in selected) {
                if (proxy.type() == Proxy.Type.DIRECT) continue
                val socketAddress = proxy.address() as? InetSocketAddress ?: continue
                socketAddress.hostString?.takeIf { it.isNotBlank() }?.let { add(normalizeHost(it)) }
                socketAddress.address?.hostAddress?.takeIf { it.isNotBlank() }?.let { add(normalizeHost(it)) }
            }
        }
        proxyContext.set(proxyHosts)
        return selected
    }

    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
        delegate.connectFailed(uri, sa, ioe)
    }
}

private class SafeDns(
    val delegate: Dns,
    private val allowLoopback: Boolean,
    private val proxyContext: ProxyResolutionContext,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        if (proxyContext.contains(hostname)) {
            val proxyAddresses = delegate.lookup(hostname)
            if (proxyAddresses.isEmpty()) throw UnknownHostException("No addresses for proxy $hostname")
            return proxyAddresses
        }
        if (PluginHttp.isBlockedHost(hostname, allowLoopback)) {
            throw UnknownHostException("Blocked private or local host: $hostname")
        }
        val addresses = delegate.lookup(hostname)
        if (addresses.isEmpty()) throw UnknownHostException("No addresses for $hostname")
        for (address in addresses) {
            if (PluginHttp.isBlockedResolvedAddress(hostname, address, allowLoopback)) {
                throw UnknownHostException("Blocked private or local address for $hostname")
            }
        }
        return addresses
    }
}

private class SsrfRequestInterceptor(
    val allowLoopback: Boolean,
    private val proxyContext: ProxyResolutionContext,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val scheme = request.url.scheme
        if (scheme != "http" && scheme != "https") {
            throw IOException("Unsupported URL scheme: $scheme")
        }
        if (PluginHttp.isBlockedHost(request.url.host, allowLoopback)) {
            throw IOException("Blocked private or local host: ${request.url.host}")
        }
        return try {
            chain.proceed(request)
        } finally {
            proxyContext.clear()
        }
    }
}

private class SsrfNetworkInterceptor(val allowLoopback: Boolean) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val scheme = request.url.scheme
        if (scheme != "http" && scheme != "https") {
            throw IOException("Unsupported URL scheme: $scheme")
        }
        if (PluginHttp.isBlockedHost(request.url.host, allowLoopback)) {
            throw IOException("Blocked private or local host: ${request.url.host}")
        }
        val route = chain.connection()?.route()
        val isProxied = route != null && route.proxy.type() != Proxy.Type.DIRECT
        val remoteAddress = chain.connection()?.socket()?.inetAddress
        if (!isProxied && remoteAddress != null && PluginHttp.isBlockedResolvedAddress(request.url.host, remoteAddress, allowLoopback)) {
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
