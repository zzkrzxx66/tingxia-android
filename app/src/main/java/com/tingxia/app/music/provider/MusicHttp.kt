package com.tingxia.app.music.provider

import com.tingxia.app.music.model.*
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class MusicHttp internal constructor(val client: OkHttpClient) {
    @Inject constructor() : this(OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build())

    suspend fun execute(request: Request, maxBytes: Long = 8L * 1024 * 1024): HttpPayload = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(MusicException(MusicFailure.NETWORK, "网络请求失败，请检查连接后重试"))
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        val source = response.body?.source()
                        if (source?.request(maxBytes + 1) == true) throw MusicException(MusicFailure.INCOMPLETE, "平台返回内容过大")
                        val payload = HttpPayload(response.code, source?.readUtf8().orEmpty(), response.headers)
                        if (continuation.isActive) continuation.resume(payload)
                    } catch (e: Throwable) { if (continuation.isActive) continuation.resumeWithException(e) }
                }
            }
        })
    }

    companion object { const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36" }
}

// No generated toString: bodies may contain account or signed media data.
class HttpPayload(val code: Int, val body: String, val headers: Headers) {
    fun requireSuccess() {
        if (code in 200..299) return
        throw MusicException(when(code) { 401 -> MusicFailure.LOGIN; 412, 429 -> MusicFailure.RATE_LIMITED; 403 -> MusicFailure.RESTRICTED; else -> MusicFailure.NETWORK },
            when(code) { 412,429 -> "平台暂时限制请求，请稍后重试"; 401 -> "登录已失效，请重新登录"; 403 -> "平台拒绝访问，请检查账号权限或稍后重试"; else -> "平台请求失败（$code）" }, "HTTP $code")
    }
}
