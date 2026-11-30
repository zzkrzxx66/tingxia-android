package com.tingxia.app.music.provider

import com.tingxia.app.music.account.BiliAccountStore
import com.tingxia.app.music.model.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

object BiliWbi {
    private val order = intArrayOf(46,47,18,2,53,8,23,32,15,50,10,31,58,3,45,35,27,43,5,49,33,9,42,19,29,28,14,39,12,38,41,13,37,48,7,16,24,55,40,61,26,17,0,1,60,51,30,4,22,25,54,21,56,59,6,63,57,62,11,36,20,34,44,52)
    fun sign(values: Map<String, String>, imageKey: String, subKey: String, nowSeconds: Long): Map<String, String> {
        val joined = imageKey + subKey
        require(joined.length >= 64) { "平台签名信息无效" }
        val mixin = order.take(32).map { joined[it] }.joinToString("")
        val params = (values + ("wts" to nowSeconds.toString())).mapValues { (_, v) -> v.filterNot { it in "!'()*" } }.toSortedMap()
        val query = params.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
        val digest = MessageDigest.getInstance("MD5").digest((query + mixin).toByteArray()).joinToString("") { "%02x".format(it) }
        return params + ("w_rid" to digest)
    }
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20").replace("%7E", "~")
}

class BiliQrSession(val key: String, val url: String)
class BiliQrResult(val code: Int, val cookie: String)

@Singleton
class BiliMusicProvider @Inject constructor(private val http: MusicHttp, private val accounts: BiliAccountStore) {
    private val signingMutex = Mutex()
    private var signingKeys: Pair<String, String>? = null
    private var keysAt = 0L

    suspend fun search(query: String, page: Int): MusicPage {
        require(query.isNotBlank() && query.length <= 100 && page in 1..50)
        val data = get("/x/web-interface/wbi/search/type", mapOf("search_type" to "video", "keyword" to query.trim(), "page" to page.toString()), signed = true)
        return BiliSearchResults.parse(data, page)
    }

    suspend fun details(videoId: String): List<MusicItem> = previewDetails(videoId).items

    suspend fun previewDetails(videoId: String, searchHint: MusicItem? = null): BiliVideoPreview {
        val generation = accounts.generation
        val params = if (videoId.startsWith("av", true)) mapOf("aid" to videoId.substring(2)) else mapOf("bvid" to videoId)
        val data = try {
            get("/x/web-interface/wbi/view", params, signed = true)
        } catch (error: MusicException) {
            if (generation != accounts.generation) throw MusicException(MusicFailure.CHANGED, "账号已切换，请重试")
            // This independent public endpoint still serves part identities when view returns 412.
            // Do not retry 429, authentication failures, missing videos or an AV without a canonical BV.
            if (error.diagnosticCode != "HTTP 412" || !Regex("BV[0-9A-Za-z]{10}").matches(videoId)) throw error
            coroutineContext.ensureActive()
            val pages = getEnvelope("/x/player/pagelist", params).optJSONArray("data")
            return BiliVideoDetails.parts(videoId, pages, searchHint)
        }
        return BiliVideoDetails.view(data)
    }

    suspend fun resolve(item: MusicItem): ResolvedMusicAudio {
        val params = mapOf("bvid" to item.videoId, "cid" to item.partId, "fnval" to "4048", "fnver" to "0", "fourk" to "1")
        val data = get("/x/player/wbi/playurl", params, signed = true)
        return BiliAudioStreams.parse(data)
    }

    suspend fun discovery(personal: Boolean, page: Int = 1): MusicPage {
        if (personal) {
            val account = accounts.requireCurrent()
            // The feed does not promise a top-level mid. Verify the authenticated nav
            // identity and generation; relevance/personalization still needs live acceptance.
            val nav = get("/x/web-interface/nav")
            accounts.requireCurrent(account.generation)
            if (!nav.optBoolean("isLogin") || nav.optString("mid") != account.id) {
                throw MusicException(MusicFailure.LOGIN, "无法核验当前账号，请重新登录")
            }
            val data = get("/x/web-interface/wbi/index/top/feed/rcmd", mapOf("fresh_type" to "3", "ps" to "20", "fresh_idx" to page.toString(), "fresh_idx_1h" to page.toString()), signed = true)
            accounts.requireCurrent(account.generation)
            return MusicPage(data.optJSONArray("item").objects().filter { it.optString("bvid").isNotBlank() }.map { video(it) }, page + 1)
        }
        val data = get("/x/web-interface/ranking/v2", mapOf("rid" to "3", "type" to "all"))
        return MusicPage(data.optJSONArray("list").objects().map { video(it) })
    }

    suspend fun regionRecommendations(page: Int): MusicPage {
        val data = get("/x/web-interface/region/feed/rcmd", mapOf("from_region" to "1003", "display_id" to page.toString(), "request_cnt" to "20"))
        val items = data.optJSONArray("archives").objects().map { video(it) }
        return MusicPage(items, (page + 1).takeIf { items.isNotEmpty() })
    }

    suspend fun followings(page: Int): List<MusicCreator> {
        val account = accounts.requireCurrent()
        val data = get("/x/relation/followings", mapOf("vmid" to account.id, "pn" to page.toString(), "ps" to "50"))
        accounts.requireCurrent(account.generation)
        return data.optJSONArray("list").objects().map { MusicCreator(it.optString("mid"), it.optString("uname"), https(it.optString("face")), true) }
    }

    suspend fun folders(): List<MusicFolder> {
        val account = accounts.requireCurrent()
        val data = get("/x/v3/fav/folder/created/list-all", mapOf("up_mid" to account.id))
        accounts.requireCurrent(account.generation)
        return data.optJSONArray("list").objects().map { MusicFolder(it.getLong("id"), it.optString("title"), it.optInt("media_count"), https(it.optString("cover"))) }
    }

    suspend fun favoriteSnapshot(folderId: Long): FavoriteSnapshot {
        val account = accounts.requireCurrent()
        val pages = BiliFavoritePages(folderId, account.id)
        for (page in 1..250) {
            val data = get("/x/v3/fav/resource/list", mapOf("media_id" to folderId.toString(), "pn" to page.toString(), "ps" to "20", "platform" to "web"))
            accounts.requireCurrent(account.generation)
            pages.accept(data)?.let { return it }
        }
        throw MusicException(MusicFailure.INCOMPLETE, "收藏夹超过本次处理上限，请拆分后重试")
    }

    suspend fun qrSession(): BiliQrSession {
        val data = get("/x/passport-login/web/qrcode/generate", passport = true, anonymous = true)
        return BiliQrSession(data.getString("qrcode_key"), data.getString("url"))
    }

    suspend fun pollQr(session: BiliQrSession): BiliQrResult {
        val url = "https://passport.bilibili.com/x/passport-login/web/qrcode/poll".toHttpUrl().newBuilder().addQueryParameter("qrcode_key", session.key).build()
        val result = http.execute(Request.Builder().url(url).header("User-Agent", BiliRequestHeaders.USER_AGENT).build())
        result.requireSuccess()
        val root = JSONObject(result.body); checkCode(root)
        val data = root.getJSONObject("data")
        val cookies = result.headers.values("Set-Cookie").map { it.substringBefore(';') }.joinToString("; ")
        return BiliQrResult(data.optInt("code"), BiliAccountStore.sanitizeCookie(cookies))
    }

    suspend fun loginWithCookie(cookie: String, expectedGeneration: Long = accounts.generation) {
        val data = get("/x/web-interface/nav", cookieOverride = BiliAccountStore.sanitizeCookie(cookie))
        if (!data.optBoolean("isLogin")) throw MusicException(MusicFailure.LOGIN, "尚未完成登录")
        coroutineContext.ensureActive()
        accounts.save(data.getLong("mid").toString(), data.optString("uname"), https(data.optString("face")), cookie, expectedGeneration)
    }

    suspend fun resolveShortUrl(url: String): MusicLink {
        var current = url.toHttpUrl()
        if (current.username.isNotEmpty() || current.password.isNotEmpty() || current.port != if (current.isHttps) 443 else 80) {
            throw MusicException(MusicFailure.RESTRICTED, "短链接地址不受支持")
        }
        current = current.newBuilder().scheme("https").port(443).build()
        repeat(5) {
            if (!current.isHttps || current.port != 443 || current.username.isNotEmpty() || current.password.isNotEmpty()) {
                throw MusicException(MusicFailure.RESTRICTED, "短链接连接不安全")
            }
            if (current.host !in setOf("b23.tv", "www.bilibili.com", "bilibili.com", "m.bilibili.com")) throw MusicException(MusicFailure.RESTRICTED, "短链接跳转到了不支持的网站")
            if (current.host != "b23.tv") return MusicLinks.parse(current.toString()) ?: throw MusicException(MusicFailure.UNAVAILABLE, "此链接不是支持的视频")
            val response = http.execute(Request.Builder().url(current).header("User-Agent", BiliRequestHeaders.USER_AGENT).build())
            if (response.code !in 300..399) throw MusicException(MusicFailure.UNAVAILABLE, "无法解析短链接")
            current = current.resolve(response.headers["Location"].orEmpty()) ?: throw MusicException(MusicFailure.UNAVAILABLE, "短链接没有有效目标")
            if (current.scheme != "https") throw MusicException(MusicFailure.RESTRICTED, "短链接连接不安全")
        }
        throw MusicException(MusicFailure.UNAVAILABLE, "短链接跳转次数过多")
    }

    suspend fun bgmName(item: MusicItem): String? = get("/x/player/wbi/v2", mapOf("bvid" to item.videoId, "cid" to item.partId), signed = true)
        .optJSONObject("bgm_info")?.optString("music_title")?.takeIf { it.isNotBlank() }

    private suspend fun get(path: String, params: Map<String,String> = emptyMap(), signed: Boolean = false, passport: Boolean = false, anonymous: Boolean = false, cookieOverride: String? = null): JSONObject =
        getEnvelope(path, params, signed, passport, anonymous, cookieOverride).optJSONObject("data") ?: JSONObject()

    private suspend fun getEnvelope(path: String, params: Map<String,String> = emptyMap(), signed: Boolean = false, passport: Boolean = false, anonymous: Boolean = false, cookieOverride: String? = null): JSONObject {
        val generation = accounts.generation
        val actual = if (signed) {
            val keys = signingMutex.withLock {
                if (signingKeys == null || System.currentTimeMillis() - keysAt > 3_600_000) {
                    val nav = get("/x/web-interface/nav", anonymous = true)
                    val wbi = nav.getJSONObject("wbi_img")
                    signingKeys = wbi.getString("img_url").substringAfterLast('/').substringBefore('.') to wbi.getString("sub_url").substringAfterLast('/').substringBefore('.')
                    keysAt = System.currentTimeMillis()
                }
                signingKeys!!
            }
            BiliWbi.sign(params, keys.first, keys.second, System.currentTimeMillis() / 1000)
        } else params
        val base = if (passport) "https://passport.bilibili.com" else "https://api.bilibili.com"
        val url = (base + path).toHttpUrl().newBuilder().apply { actual.forEach { (k,v) -> addQueryParameter(k,v) } }.build()
        val cookie = cookieOverride ?: if (anonymous) "" else accounts.cookie()
        val request = Request.Builder().url(url).header("User-Agent", BiliRequestHeaders.USER_AGENT).header("Referer", "https://www.bilibili.com/")
        if (cookie.isNotEmpty()) request.header("Cookie", cookie)
        val response = http.execute(request.build())
        if (signed && response.code == 412) {
            signingMutex.withLock { signingKeys = null; keysAt = 0L }
        }
        response.requireSuccess()
        if (!anonymous && cookieOverride == null && generation != accounts.generation) throw MusicException(MusicFailure.CHANGED, "账号已切换，请重试")
        val root = JSONObject(response.body)
        if (signed && root.optInt("code", 0) in setOf(-352, -412)) {
            signingMutex.withLock { signingKeys = null; keysAt = 0L }
        }
        if (!(anonymous && path.endsWith("/nav") && root.optJSONObject("data")?.has("wbi_img") == true)) checkCode(root)
        return root
    }

    private fun checkCode(root: JSONObject) {
        val code = root.optInt("code", -1)
        if (code == 0) return
        throw MusicException(when(code) { -101, -111 -> MusicFailure.LOGIN; -352, -412, -799 -> MusicFailure.RATE_LIMITED; -403, 62002, 62004 -> MusicFailure.RESTRICTED; else -> MusicFailure.UNAVAILABLE },
            when(code) { -101,-111 -> if (accounts.account.value != null) "B 站会话已失效，请到设置退出账号后重试" else "当前内容需要平台授权，请尝试其他公开视频"; -352,-412,-799 -> "B 站暂时限制请求，请稍后重试"; 62002,62004,-404 -> "视频不存在或暂时无法访问"; else -> "B 站暂时无法完成请求（$code）" })
    }

    private fun video(data: JSONObject): MusicItem {
        val owner = data.optJSONObject("owner") ?: data.optJSONObject("author")
        val duration = if (data.opt("duration") is Number) data.optLong("duration") * 1000 else duration(data.optString("duration", data.optString("length")))
        return MusicItem(MusicPlatform.BILIBILI, data.optString("bvid"), data.optString("cid").takeUnless { it == "0" }.orEmpty(),
            data.optLong("aid", data.optLong("id")), cleanTitle(data.optString("title")),
            owner?.optString("name") ?: data.optString("author"), owner?.optString("mid") ?: data.optString("mid"),
            https(data.optString("pic").ifBlank { data.optString("cover") }), duration)
    }

    private fun duration(text: String): Long = text.split(':').mapNotNull(String::toLongOrNull).fold(0L) { a,b -> a * 60 + b } * 1000
    private fun cleanTitle(text: String) = text.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
    private fun https(url: String) = if (url.startsWith("//")) "https:$url" else url.replace("http://", "https://")
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

internal object BiliSearchResults {
    fun parse(data: JSONObject, page: Int): MusicPage {
        if (!data.has("numResults") || (data.optLong("numResults") > 0 && data.optJSONArray("result") == null)) {
            throw MusicException(MusicFailure.INCOMPLETE, "搜索结果不完整，请重试")
        }
        val rows = data.optJSONArray("result").objects().filter {
            it.optString("type", "video") == "video" && Regex("BV[0-9A-Za-z]{10}").matches(it.optString("bvid"))
        }.map { row ->
            val duration = if (row.opt("duration") is Number) row.optLong("duration").coerceIn(0, 86400) * 1000
                else parseDuration(row.optString("duration"))
            MusicItem(MusicPlatform.BILIBILI, row.getString("bvid"), title = clean(row.optString("title")),
                artist = clean(row.optString("author")), creatorId = row.optString("mid"), aid = row.optLong("aid", row.optLong("id")),
                cover = row.optString("pic").let { if (it.startsWith("//")) "https:$it" else it.replace("http://", "https://") }, durationMs = duration)
        }.distinctBy { it.videoId }
        return MusicPage(rows, (page + 1).takeIf { page < data.optInt("numPages", page) && page < 50 })
    }
    private fun parseDuration(value: String): Long {
        val parts = value.trim().split(':').map { it.toLongOrNull() ?: return 0L }
        if (parts.size !in 1..3 || parts.any { it < 0 } || parts.drop(1).any { it >= 60 } || parts.first() > 1440) return 0
        return parts.fold(0L) { total, part -> total * 60 + part }.coerceAtMost(86400) * 1000
    }
    private fun clean(value: String): String = value.replace(Regex("<[^>]*>"), "")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&amp;", "&").take(600)
}
