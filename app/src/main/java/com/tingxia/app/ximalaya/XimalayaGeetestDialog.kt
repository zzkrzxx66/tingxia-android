package com.tingxia.app.ximalaya

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.tingxia.app.R
import com.tingxia.app.ui.designsystem.TxAlertDialog
import io.github.marckuku.listentime.core.protocol.GeetestProof
import io.github.marckuku.listentime.core.protocol.XmlyLogin
import kotlinx.coroutines.delay
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.security.SecureRandom
import java.util.Base64

private const val ASSET_HOST = "appassets.androidplatform.net"
private const val ASSET_ORIGIN = "https://$ASSET_HOST"
private const val BRIDGE_NAME = "listenTimeCaptcha"
private const val LOAD_TIMEOUT_MS = 45_000L
private val ALLOWED_DOMAINS = listOf("geetest.com", "geevisit.com", "gsensebot.com")

/**
 * Official Geetest v4 challenge inside a locked-down WebView (adapted from Listen Time's
 * GeetestDialog). Only Geetest domains are permitted, and proofs are validated with a per-challenge
 * cryptographic nonce before returning.
 */
@Composable
fun XimalayaGeetestDialog(
    onProof: (GeetestProof) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val language = if (LocalConfiguration.current.locales[0].language == "zh") "zho" else "eng"
    val webMessageSupported = remember {
        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    }
    var attempt by remember { mutableIntStateOf(0) }
    var ready by remember(attempt) { mutableStateOf(false) }
    var failed by remember(attempt) { mutableStateOf(!webMessageSupported) }
    val latestProof by rememberUpdatedState(onProof)
    val latestDismiss by rememberUpdatedState(onDismiss)

    val session = remember(attempt) {
        CaptchaSession(
            template = loadCaptchaTemplate(context),
            language = language,
            onReady = { ready = true },
            onFailure = { failed = true },
            onProof = { latestProof(it) },
            onClosed = { latestDismiss() },
        )
    }

    LaunchedEffect(session) {
        if (!webMessageSupported) return@LaunchedEffect
        delay(LOAD_TIMEOUT_MS)
        if (!ready) {
            session.stop()
            failed = true
        }
    }
    DisposableEffect(session) {
        onDispose { session.stop() }
    }

    val dialogHeight = minOf(440.dp, LocalConfiguration.current.screenHeightDp.dp * 0.6f)
    TxAlertDialog(
        onDismissRequest = {
            session.stop()
            onDismiss()
        },
        title = { Text("安全验证") },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dialogHeight),
                contentAlignment = Alignment.Center,
            ) {
                if (failed) {
                    Text(
                        if (!webMessageSupported) {
                            "当前系统 WebView 版本过低，不支持安全验证组件，请改用 Cookie / JSON 凭证导入。"
                        } else {
                            "安全验证组件加载失败，请检查网络后点击重试。"
                        },
                    )
                } else {
                    key(session) {
                        CaptchaWebView(session)
                    }
                    if (!ready) CircularProgressIndicator()
                }
            }
        },
        confirmButton = {
            if (failed && webMessageSupported) {
                TextButton(onClick = {
                    session.stop()
                    attempt++
                }) { Text("重试") }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                session.stop()
                onDismiss()
            }) { Text("关闭") }
        },
        properties = DialogProperties(dismissOnClickOutside = false),
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CaptchaWebView(session: CaptchaSession) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(Color.TRANSPARENT)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    setSupportMultipleWindows(false)
                    javaScriptCanOpenWindowsAutomatically = false
                    mediaPlaybackRequiresUserGesture = true
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    setGeolocationEnabled(false)
                }
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                setDownloadListener { _, _, _, _, _ -> session.fail() }
                webViewClient = session.client
                WebViewCompat.addWebMessageListener(
                    this,
                    BRIDGE_NAME,
                    setOf(ASSET_ORIGIN),
                ) { view, message, origin, isMainFrame, _ ->
                    session.receive(view, message, origin, isMainFrame)
                }
                loadUrl(session.documentUrl)
            }
        },
        onRelease = { view ->
            view.stopLoading()
            view.clearCache(true)
            view.clearHistory()
            view.destroy()
        },
    )
}

private fun loadCaptchaTemplate(context: Context): String =
    context.resources.openRawResource(R.raw.geetest_document).use { it.readBytes() }.decodeToString()

private fun newNonce(): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))

private class CaptchaSession(
    template: String,
    language: String,
    private val onReady: () -> Unit,
    private val onFailure: () -> Unit,
    private val onProof: (GeetestProof) -> Unit,
    private val onClosed: () -> Unit,
) {
    private val nonce = newNonce()
    private val document = template
        .replace("%NONCE%", Json.encodeToString(String.serializer(), nonce))
        .replace("%CAPTCHA_ID%", Json.encodeToString(String.serializer(), XmlyLogin.CaptchaId))
        .replace("%LANGUAGE%", Json.encodeToString(String.serializer(), language))
        .toByteArray()

    @Volatile
    private var accepting = true

    val documentUrl = "$ASSET_ORIGIN/xmplus-captcha/$nonce/index.html"

    val client = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.isForMainFrame && !(request.url.toString() == "about:blank" || (accepting && request.url.toString() == documentUrl))

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? = when {
            request.isForMainFrame -> if (accepting && request.url.toString() == documentUrl) servedDocument() else forbidden()
            allowedResource(request.url) -> null
            else -> forbidden()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) fail()
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            if (request.isForMainFrame) fail()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            fail()
            return true
        }
    }

    fun stop() {
        accepting = false
    }

    fun fail() {
        if (accepting) {
            accepting = false
            onFailure()
        }
    }

    fun receive(view: WebView, message: WebMessageCompat, origin: Uri, isMainFrame: Boolean) {
        if (!accepting || !isMainFrame || origin.toString() != ASSET_ORIGIN || view.url != documentUrl) return
        val body = runCatching { Json.parseToJsonElement(message.data.orEmpty()).jsonObject }.getOrNull() ?: return
        if (body["nonce"]?.jsonPrimitive?.contentOrNull != nonce) return
        when (body["kind"]?.jsonPrimitive?.contentOrNull) {
            "ready" -> onReady()
            "success" -> parseProof(body["value"])?.let { stop(); onProof(it) } ?: fail()
            "error" -> fail()
            "close" -> {
                stop()
                onClosed()
            }
        }
    }

    private fun parseProof(value: JsonElement?): GeetestProof? =
        (value as? JsonObject)?.let { runCatching { GeetestProof.fromBridge(it) }.getOrNull() }

    private fun servedDocument() = WebResourceResponse(
        "text/html",
        "utf-8",
        200,
        "OK",
        mapOf("Cache-Control" to "no-store"),
        ByteArrayInputStream(document),
    )

    private fun forbidden() = WebResourceResponse(
        "text/plain",
        "utf-8",
        403,
        "Forbidden",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0)),
    )

    private fun allowedResource(uri: Uri): Boolean =
        uri.scheme == "https" &&
            uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443) &&
            ALLOWED_DOMAINS.any { domain -> uri.host == domain || uri.host?.endsWith(".$domain") == true }
}
