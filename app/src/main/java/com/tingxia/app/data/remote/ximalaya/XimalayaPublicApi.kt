package com.tingxia.app.data.remote.ximalaya

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.floor

/**
 * Public, unauthenticated Ximalaya audiobook API client inspired by Listen Time's protocol layer.
 *
 * Covers discovery (home channels/modules, hot words, categories, hot rankings), search (albums &
 * anchors), album detail (metadata, paginated 200-item episodes with gap-tolerant reconciliation,
 * in-album search, similar albums, reviews), anchor profiles, and public free track playback.
 *
 * Strictly excludes paid/VIP media decryption, proprietary ticket signing, CAPTCHA solving,
 * and account reward automation.
 */
class XimalayaPublicApi(
    private val executeHttp: suspend (Request) -> RawHttpReply = defaultExecutor(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    data class RawHttpReply(
        val status: Int,
        val body: String,
        val retryAfter: String? = null,
    )

    private data class CachedUrl(val url: String, val expiresAtMs: Long)

    private val hostCooldowns = ConcurrentHashMap<String, Long>()
    private val freeUrlCache = ConcurrentHashMap<String, CachedUrl>()

    fun invalidateTrackUrlCache(trackId: String) {
        freeUrlCache.remove(trackId)
    }

    /** Public site-wide hot search keywords (up to 20). */
    suspend fun hotWords(): List<XmlyHotWord> {
        val json = get(
            url = "$HOST_SEARCH/hotWordBillboard/list/2.0",
            query = mapOf("categoryId" to "-1", "size" to "20"),
        )
        val rows = json.optJSONArray("hotWordResultList") ?: return emptyList()
        return buildList {
            for (i in 0 until minOf(rows.length(), 20)) {
                val row = rows.optJSONObject(i) ?: continue
                val word = row.optString("word").trim()
                if (word.isEmpty()) continue
                val display = row.optString("display_word").trim().ifEmpty { word }
                add(XmlyHotWord(word = word, displayWord = display))
            }
        }
    }

    /** Public discovery sub-pages/channels. */
    suspend fun homeChannels(): List<XmlyHomeChannel> {
        val ts = clock()
        val json = get(
            url = "$HOST_MOBILE/lite-mobile/index/v1/subPages/$ts",
            query = mapOf("latestTheaterViewTimestamp" to "0", "theaterDefaultMark" to "0"),
        )
        val data = json.optJSONObject("data") ?: return emptyList()
        val subPages = data.optJSONArray("subPages") ?: return emptyList()
        val seen = HashSet<Int>()
        return buildList {
            for (i in 0 until minOf(subPages.length(), 40)) {
                val row = subPages.optJSONObject(i) ?: continue
                val pageId = row.optPositiveInt("pageId") ?: continue
                val title = row.optString("title").trim()
                if (title.isEmpty() || !seen.add(pageId)) continue
                add(XmlyHomeChannel(pageId, title, row.optCountInt("categoryId")))
            }
        }
    }

    /** Public discovery modules (recommended sections & inline rankings) for [pageId]. */
    suspend fun homeModules(pageId: Int): XmlyHomeContent {
        if (pageId <= 0) throw XimalayaException("invalid_page", "无效的频道页码")
        val ts = clock()
        val json = get(
            url = "$HOST_MOBILE/lite-mobile/index/v1/modules/$ts",
            query = mapOf("pageId" to pageId.toString()),
        )
        val data = json.optJSONObject("data") ?: return XmlyHomeContent(emptyList())
        val modules = data.optJSONObject("modules")?.optJSONArray("list") ?: return XmlyHomeContent(emptyList())
        val pageCategoryId = data.optJSONObject("page")?.optCountInt("categoryId") ?: 0
        val sections = mutableListOf<XmlyAlbumSection>()

        for (i in 0 until minOf(modules.length(), 60)) {
            val module = modules.optJSONObject(i) ?: continue
            val title = module.optString("title").trim()
            when (module.optString("moduleCode")) {
                "rankingLists" -> {
                    val lists = module.optJSONArray("list") ?: continue
                    for (j in 0 until lists.length()) {
                        val ranking = lists.optJSONObject(j) ?: continue
                        if (!ranking.optBoolean("isDefault", false)) continue
                        val rows = ranking.optJSONArray("list") ?: continue
                        val albums = parseHomeSectionAlbums(rows)
                        if (albums.isNotEmpty()) {
                            sections += XmlyAlbumSection(
                                title = ranking.optString("rankingListName").trim().ifEmpty { "热播榜单" },
                                albums = albums,
                                ranking = true,
                            )
                        }
                    }
                }
                "feedStream" -> {
                    val items = module.optJSONArray("list") ?: continue
                    val albumRows = JSONArray()
                    for (j in 0 until items.length()) {
                        val item = items.optJSONObject(j) ?: continue
                        if (item.optString("itemType") == "ALBUM") {
                            item.optJSONObject("item")?.let { albumRows.put(it) }
                        }
                    }
                    val albums = parseHomeSectionAlbums(albumRows)
                    if (albums.isNotEmpty()) {
                        sections += XmlyAlbumSection(
                            title = title.ifEmpty { "精选推荐" },
                            albums = albums,
                            moreCategoryId = pageCategoryId,
                        )
                    }
                }
                "contentPool" -> {
                    val rows = module.optJSONArray("list") ?: continue
                    val albums = parseHomeSectionAlbums(rows)
                    if (albums.isNotEmpty()) {
                        sections += XmlyAlbumSection(
                            title = title.ifEmpty { "猜你喜欢" },
                            albums = albums,
                        )
                    }
                }
            }
        }
        return XmlyHomeContent(sections)
    }

    /** Public top-level categories from the website API. */
    suspend fun categories(): List<XmlyCategory> {
        val json = get(
            url = "$HOST_WEB/revision/category/v2/allCategory",
            successCode = "200",
        )
        val rows = json.optJSONObject("data")?.optJSONArray("categories") ?: return emptyList()
        val seen = HashSet<Int>()
        return buildList {
            for (i in 0 until minOf(rows.length(), 200)) {
                val row = rows.optJSONObject(i) ?: continue
                if (!row.optBoolean("isDisplay", true)) continue
                if ((row.optCountLong("parentId") ?: 0L) != 0L) continue
                val id = row.optPositiveInt("id") ?: continue
                val title = row.optString("title").trim()
                if (title.isEmpty() || !seen.add(id)) continue
                add(XmlyCategory(id = id, title = title))
            }
        }
    }

    /**
     * Public paginated category albums.
     * [sort]: `1` = 综合排序, `2` = 最近更新, `3` = 最多播放. [categoryId] = 0 means all.
     */
    suspend fun categoryAlbums(
        categoryId: Int = 0,
        sort: Int = 1,
        page: Int = 1,
        pageSize: Int = 20,
    ): XmlyAlbumListing {
        if (categoryId < 0 || page !in 1..MAX_PAGE || sort !in 1..3) {
            throw XimalayaException("invalid_page", "分类分页参数无效")
        }
        val query = buildMap {
            if (categoryId > 0) put("categoryId", categoryId.toString())
            put("pageNum", page.toString())
            put("pageSize", pageSize.coerceIn(1, 50).toString())
            put("sort", sort.toString())
        }
        val json = get(
            url = "$HOST_WEB/revision/category/v2/albums",
            query = query,
            successCode = "200",
        )
        val data = json.optJSONObject("data") ?: return XmlyAlbumListing(emptyList(), page, 0, false)
        val rows = data.optJSONArray("albums") ?: JSONArray()
        val total = data.optCountInt("total") ?: 0
        val size = data.optCountInt("pageSize") ?: pageSize
        val seen = HashSet<String>()
        val albums = buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                if (row.optBoolean("isDeleted", false)) continue
                val id = row.optAnyText("albumId").takeIf(XimalayaEndpoints::isValidId) ?: continue
                if (!seen.add(id)) continue
                add(
                    XmlyAlbum(
                        id = id,
                        title = row.optString("albumTitle").trim(),
                        artist = row.optString("albumUserNickName").trim(),
                        intro = row.optString("intro").trim(),
                        coverUrl = normalizeImageUrl(row.optString("albumCoverPath")),
                        trackCount = row.optCountInt("albumTrackCount") ?: 0,
                        playCount = row.optCountLong("albumPlayCount"),
                        finished = row.optLongOrNull("isFinished")?.let { it == 2L },
                        paid = row.optNullableBoolean("isPaid"),
                    ),
                )
            }
        }
        val hasMore = total > 0 && page.toLong() * size.coerceAtLeast(1) < total && albums.isNotEmpty()
        return XmlyAlbumListing(albums = albums, page = page, total = total, hasMore = hasMore)
    }

    /** Public hot-ranking chart for [categoryId] (0 = whole site). */
    suspend fun hotRanking(categoryId: Int = 0): XmlyAlbumSection {
        val clustersJson = get(
            url = "$HOST_WEB/revision/rank/v3/cluster",
            successCode = "200",
        )
        val clusterTypes = clustersJson.optJSONObject("data")?.optJSONArray("clusterType")
            ?: throw XimalayaException("invalid_ranking", "未能加载热播榜分类")
        var group: JSONObject? = null
        for (i in 0 until clusterTypes.length()) {
            val row = clusterTypes.optJSONObject(i) ?: continue
            if (row.optString("rankClusterTypeCode") == "hot" && row.optCountLong("rankType") == 2L) {
                group = row
                break
            }
        }
        val foundGroup = group ?: throw XimalayaException("invalid_ranking", "未找到热播榜配置")
        val typeId = foundGroup.optCountLong("rankClusterTypeId")?.takeIf { it > 0L }
            ?: throw XimalayaException("invalid_ranking", "热播榜类型无效")
        val categories = foundGroup.optJSONArray("rankClusterCategories")
            ?: throw XimalayaException("invalid_ranking", "热播榜栏目为空")

        var selected: JSONObject? = null
        var fallback: JSONObject? = null
        for (i in 0 until categories.length()) {
            val row = categories.optJSONObject(i) ?: continue
            val cid = row.optCountLong("categoryId")
            if (cid == categoryId.toLong()) selected = row
            if (cid == 0L) fallback = row
        }
        val target = selected ?: fallback ?: throw XimalayaException("invalid_ranking", "暂无该分类榜单")
        val clusterId = target.optCountLong("rankClusterId")?.takeIf { it > 0L }
            ?: throw XimalayaException("invalid_ranking", "榜单集群 ID 无效")
        val rankId = target.optCountLong("rankId")?.takeIf { it > 0L }
            ?: throw XimalayaException("invalid_ranking", "榜单 ID 无效")

        val elementsJson = get(
            url = "$HOST_WEB/revision/rank/v3/element",
            query = mapOf("typeId" to typeId.toString(), "clusterId" to clusterId.toString()),
            successCode = "200",
        )
        val rankList = elementsJson.optJSONObject("data")?.optJSONArray("rankList")
            ?: throw XimalayaException("invalid_ranking", "榜单数据为空")
        var rank: JSONObject? = null
        for (i in 0 until rankList.length()) {
            val row = rankList.optJSONObject(i) ?: continue
            if (row.optCountLong("rankId") == rankId) {
                rank = row
                break
            }
        }
        val targetRank = rank ?: throw XimalayaException("invalid_ranking", "未匹配到热播榜单")
        val title = targetRank.optString("title").trim().ifEmpty { "喜马拉雅热播榜" }
        val rows = targetRank.optJSONArray("albums") ?: JSONArray()
        val seen = HashSet<String>()
        val albums = buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optAnyText("id").takeIf(XimalayaEndpoints::isValidId) ?: continue
                if (!seen.add(id)) continue
                add(
                    XmlyAlbum(
                        id = id,
                        title = row.optString("albumTitle").trim(),
                        artist = row.optString("anchorName").trim(),
                        intro = row.optString("description").trim(),
                        coverUrl = normalizeImageUrl(row.optString("cover")),
                        trackCount = row.optCountInt("trackCount") ?: 0,
                        playCount = row.optCountLong("playCount"),
                        paid = row.optNullableBoolean("isPaid"),
                    ),
                )
            }
        }
        return XmlyAlbumSection(title = title, albums = albums, ranking = true)
    }

    /** Public site-wide search across albums and anchors (`core = "all"` or `"album"` / `"user"`). */
    suspend fun search(
        keyword: String,
        core: String = "all",
        page: Int = 1,
        pageSize: Int = 20,
    ): XmlySearchPage {
        val queryText = keyword.trim()
        if (queryText.isEmpty() || queryText.length > 200) {
            throw XimalayaException("invalid_search", "搜索关键词不能为空")
        }
        if (page !in 1..MAX_PAGE || pageSize !in 1..50) {
            throw XimalayaException("invalid_page", "搜索分页参数无效")
        }
        val json = get(
            url = "$HOST_WEB/revision/search",
            query = mapOf(
                "kw" to queryText,
                "core" to core,
                "page" to page.toString(),
                "rows" to pageSize.toString(),
                "device" to "iPhone",
                "condition" to "relation",
                "spellchecker" to "true",
            ),
            successCode = "200",
        )
        val result = json.optJSONObject("data")?.optJSONObject("result") ?: JSONObject()
        val albums = mutableListOf<XmlyAlbum>()
        val anchors = mutableListOf<XmlyAnchorProfile>()
        var albumTotal = 0
        var anchorTotal = 0

        fun parseAlbumSection(node: JSONObject?) {
            if (node == null) return
            albumTotal = node.optCountInt("numFound") ?: 0
            val docs = node.optJSONArray("docs") ?: return
            val seen = HashSet<String>()
            for (i in 0 until minOf(docs.length(), pageSize)) {
                val row = docs.optJSONObject(i) ?: continue
                val album = parseAlbumRow(row) ?: continue
                if (seen.add(album.id)) albums += album
            }
        }

        fun parseAnchorSection(node: JSONObject?) {
            if (node == null) return
            anchorTotal = node.optCountInt("numFound") ?: 0
            val docs = node.optJSONArray("docs") ?: return
            val seen = HashSet<String>()
            for (i in 0 until minOf(docs.length(), pageSize)) {
                val row = docs.optJSONObject(i) ?: continue
                val anchor = parseSearchAnchorRow(row) ?: continue
                if (seen.add(anchor.uid)) anchors += anchor
            }
        }

        when (core) {
            "all" -> {
                parseAlbumSection(result.optJSONObject("album"))
                parseAnchorSection(result.optJSONObject("user"))
            }
            "album" -> parseAlbumSection(result.optJSONObject("response"))
            "user" -> parseAnchorSection(result.optJSONObject("response"))
        }

        return XmlySearchPage(
            albums = albums,
            anchors = anchors,
            page = page,
            pageSize = pageSize,
            albumTotal = albumTotal,
            anchorTotal = anchorTotal,
        )
    }

    /** Public album detail header (cover, intro, anchor, tags, play count, finished status, sort direction). */
    suspend fun albumDetail(albumId: String): XmlyAlbumDetail {
        val id = XimalayaEndpoints.requireId(albumId)
        val info = get(
            url = "$HOST_MOBILE/mobile/v1/album/info",
            query = mapOf("albumId" to id, "device" to "android"),
        )
        if (info.optAnyText("albumId") != id) {
            throw XimalayaException("id_mismatch", "专辑编号与返回结果不一致")
        }
        val album = parseAlbumRow(info) ?: throw XimalayaException("invalid_album", "无法解析专辑信息")
        val tags = info.optAnyText("tags")
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return XmlyAlbumDetail(
            album = album.copy(
                playCount = info.optCountLong("playTimes") ?: album.playCount,
                finished = info.optLongOrNull("isFinished")?.let { it == 2L } ?: album.finished,
                paid = info.optNullableBoolean("isPaid") ?: album.paid,
            ),
            tags = tags,
            anchorVerified = info.optBoolean("isVerified", false),
            recordDescending = info.optBoolean("isRecordDesc", false),
        )
    }

    /**
     * One page of up to 200 album episodes with gap-tolerant reconciliation when upstream returns
     * fewer items than expected in a page (ported from Listen Time's `XmlyAlbum.Episodes`).
     */
    suspend fun albumTracks(
        albumId: String,
        page: Int = 1,
        ascending: Boolean = true,
        recordDescending: Boolean = false,
        pageSize: Int = EPISODE_PAGE_SIZE,
    ): XmlyTrackPage {
        val id = XimalayaEndpoints.requireId(albumId)
        val clampedSize = pageSize.coerceIn(1, EPISODE_PAGE_SIZE)
        if (page !in 1..MAX_PAGE) throw XimalayaException("invalid_page", "分集页码无效")
        val data = fetchTrackPageRaw(id, page, clampedSize, ascending, recordDescending)
        val total = data.optCountInt("totalCount") ?: 0
        val rows = resolveTrackRows(id, data, page, clampedSize, ascending, recordDescending)
        val tracks = rows.mapNotNull { (row, position) -> parseTrackRow(row, id, position) }
        return XmlyTrackPage(
            items = tracks,
            page = page,
            pageSize = clampedSize,
            total = total,
        )
    }

    /** In-album episode title search (`POST search.ximalaya.com/front-vertical`). */
    suspend fun searchAlbumTracks(
        albumId: String,
        keyword: String,
        page: Int = 1,
        pageSize: Int = 20,
    ): XmlyTrackPage {
        val id = XimalayaEndpoints.requireId(albumId)
        val query = keyword.trim()
        if (query.isEmpty() || query.length > 200) {
            throw XimalayaException("invalid_search", "专辑内搜索关键词不能为空")
        }
        val payload = JSONObject().apply {
            put("core", "track")
            put("condition", "relation")
            put("paidFilter", "false")
            put("recall", "title")
            put("page", page.toString())
            put("rows", pageSize.coerceIn(1, 50).toString())
            put("fq", "albumId:$id")
            put("kw", encodeUriComponent(query))
            put("device", "android")
        }
        val json = postJson(
            url = "$HOST_SEARCH/front-vertical",
            body = payload,
        )
        val response = json.optJSONObject("response") ?: return XmlyTrackPage(emptyList(), page, pageSize, 0)
        val total = response.optCountInt("numFound") ?: 0
        val docs = response.optJSONArray("docs") ?: JSONArray()
        val seen = HashSet<String>()
        val tracks = buildList {
            for (i in 0 until docs.length()) {
                val row = docs.optJSONObject(i) ?: continue
                val track = parseTrackRow(row, id, null) ?: continue
                if (seen.add(track.id)) add(track)
            }
        }
        return XmlyTrackPage(items = tracks, page = page, pageSize = pageSize, total = total)
    }

    /** Public similar albums & anchor's other albums. */
    suspend fun albumSimilar(albumId: String): XmlyAlbumSimilar {
        val id = XimalayaEndpoints.requireId(albumId)
        val ts = clock()
        val json = get(
            url = "$HOST_MOBILE/album-mobile/album/similar/querySimilarAlbumList/ts-$ts",
            query = mapOf("albumId" to id),
        )
        val data = json.optJSONObject("data") ?: return XmlyAlbumSimilar(emptyList(), emptyList())
        fun extract(node: Any?): List<XmlyAlbum> {
            val array = when (node) {
                is JSONArray -> node
                is JSONObject -> node.optJSONArray("list")
                else -> null
            } ?: return emptyList()
            val seen = hashSetOf(id)
            return buildList {
                for (i in 0 until minOf(array.length(), 40)) {
                    val row = array.optJSONObject(i) ?: continue
                    if (row.has("adInfo") && !row.isNull("adInfo")) continue
                    val album = parseAlbumRow(row) ?: continue
                    if (seen.add(album.id)) add(album)
                }
            }
        }
        return XmlyAlbumSimilar(
            anchorAlbums = extract(data.optJSONObject("anchorOtherAlbums")?.opt("albums")),
            recommendations = extract(data.optJSONObject("recommendAlbumResult")?.opt("albums")),
        )
    }

    /** Public album reviews & rating summary. */
    suspend fun albumReviews(albumId: String, page: Int = 1, newest: Boolean = false): XmlyAlbumReviews {
        val id = XimalayaEndpoints.requireId(albumId)
        val ts = clock()
        val json = get(
            url = "$HOST_MOBILE/album-comment-mobile/album/comment/list/query/$ts",
            query = mapOf(
                "albumId" to id,
                "pageId" to page.toString(),
                "pageSize" to "20",
                "order" to if (newest) "time-desc" else "content-score-desc",
            ),
        )
        val data = json.optJSONObject("data") ?: return XmlyAlbumReviews()
        val comments = data.optJSONObject("comments") ?: JSONObject()
        val list = comments.optJSONArray("list") ?: JSONArray()
        val maxPage = comments.optCountInt("maxPageId") ?: 1
        val seen = HashSet<String>()
        val items = mutableListOf<XmlyAlbumReview>()
        fun addRow(row: JSONObject?) {
            if (row == null) return
            val commentId = row.optAnyText("commentId").takeIf(XimalayaEndpoints::isValidId) ?: return
            val content = row.optString("content").trim()
            if (content.isEmpty() || !seen.add(commentId)) return
            items += XmlyAlbumReview(
                id = commentId,
                author = row.optString("nickname").trim().ifEmpty { "听友" },
                content = content,
                createdAtMillis = row.optCountLong("createdAt") ?: 0L,
                likes = row.optCountLong("likes"),
                avatarUrl = normalizeImageUrl(row.optString("smallHeader")),
                highQuality = row.optBoolean("isHighQuality", false),
            )
        }
        if (page == 1) addRow(data.optJSONObject("ToppedComment"))
        for (i in 0 until list.length()) addRow(list.optJSONObject(i))
        return XmlyAlbumReviews(
            albumScore = data.optFiniteDouble("albumScore")?.takeIf { it in 0.0..10.0 },
            ratingCount = data.optCountInt("albumValidScoreNum"),
            commentCount = data.optCountInt("allCommentsCount"),
            items = items,
            page = page,
            hasMore = page < maxPage,
        )
    }

    /** Public anchor profile. */
    suspend fun anchorProfile(uid: String): XmlyAnchorProfile {
        val id = XimalayaEndpoints.requireId(uid)
        val json = get(
            url = "$HOST_WEB/revision/user/basic",
            query = mapOf("uid" to id),
            successCode = "200",
        )
        val row = json.optJSONObject("data")
            ?: throw XimalayaException("invalid_anchor", "未能加载主播资料")
        val location = listOf(row.optString("province").trim(), row.optString("city").trim())
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")
        return XmlyAnchorProfile(
            uid = id,
            nickname = row.optString("nickName").trim().ifEmpty { "喜马拉雅主播" },
            avatarUrl = normalizeImageUrl(row.optString("cover")),
            intro = firstNonBlank(
                row.optString("description"),
                row.optString("personalSignature"),
                row.optString("intro"),
            ),
            verification = row.optString("personalDescription").trim(),
            verified = (row.optCountLong("logoType") ?: 0L) > 0L,
            location = location,
            fans = row.optCountInt("fansCount"),
            albums = row.optCountInt("albumsCount"),
            tracks = row.optCountInt("tracksCount"),
        )
    }

    /** Public anchor album list. */
    suspend fun anchorAlbums(uid: String, page: Int = 1, pageSize: Int = 20): XmlyAlbumListing {
        val id = XimalayaEndpoints.requireId(uid)
        val size = pageSize.coerceIn(1, 50)
        val json = get(
            url = "$HOST_WEB/revision/user/pub",
            query = mapOf(
                "uid" to id,
                "page" to page.toString(),
                "pageSize" to size.toString(),
                "orderType" to "2",
            ),
            successCode = "200",
        )
        val data = json.optJSONObject("data") ?: return XmlyAlbumListing(emptyList(), page, 0, false)
        val rows = data.optJSONArray("albumList") ?: JSONArray()
        val total = data.optCountInt("filterTotalCount") ?: data.optCountInt("totalCount") ?: 0
        val seen = HashSet<String>()
        val albums = buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val albumId = firstNonBlank(row.optAnyText("id"), row.optAnyText("albumId"))
                    .takeIf(XimalayaEndpoints::isValidId) ?: continue
                if (!seen.add(albumId)) continue
                add(
                    XmlyAlbum(
                        id = albumId,
                        title = firstNonBlank(row.optString("title"), row.optString("albumTitle")),
                        artist = row.optString("anchorNickName").trim(),
                        intro = row.optString("description").trim(),
                        coverUrl = firstCover(
                            row.optString("coverPath"),
                            row.optString("coverLarge"),
                            row.optString("coverMiddle"),
                        ),
                        trackCount = row.optCountInt("trackCount") ?: 0,
                        anchorUid = id,
                        playCount = row.optCountLong("playCount"),
                        paid = row.optNullableBoolean("isPaid"),
                    ),
                )
            }
        }
        val hasMore = if (total > 0) page * size < total else albums.size >= size
        return XmlyAlbumListing(albums = albums, page = page, total = total, hasMore = hasMore)
    }

    /**
     * Resolves a fresh, validated public audio stream URL for a free Ximalaya track.
     * Refuses paid / preview / trial audio honestly with [XimalayaPaidTrackException].
     */
    suspend fun resolveFreeTrack(trackId: String, allowCache: Boolean = true): XmlyFreeTrackResolution {
        val id = XimalayaEndpoints.requireId(trackId)
        val now = clock()
        if (allowCache) {
            freeUrlCache[id]?.takeIf { it.expiresAtMs > now }?.let { cached ->
                return XmlyFreeTrackResolution(
                    track = XmlyTrack(id = id, albumId = "", title = ""),
                    url = cached.url,
                )
            }
        }
        val info = get(
            url = "$HOST_MOBILE/mobile/track/$id",
            query = mapOf("device" to "android"),
        )
        val returnedId = firstNonBlank(info.optAnyText("trackId"), info.optAnyText("id"))
        if (returnedId != id) {
            throw XimalayaException("id_mismatch", "返回章节编号不匹配")
        }
        val isPaid = info.optNullableBoolean("isPaid") ?: info.optNullableBoolean("is_paid") ?: false
        val isPreview = info.optNullableBoolean("isPreview") == true || info.optNullableBoolean("isTrial") == true
        if (isPaid || isPreview) {
            throw XimalayaPaidTrackException()
        }
        val candidates = listOf(
            info.optString("playPathAacv224"),
            info.optString("playUrl64"),
            info.optString("playPathAacv164"),
            info.optString("playUrl32"),
            info.optString("playPath64"),
            info.optString("playPath32"),
        ).map { it.trim() }.filter { it.isNotEmpty() }

        var chosen: String? = null
        var sawPreview = false
        for (raw in candidates) {
            try {
                chosen = XimalayaEndpoints.validateFreeMediaUrl(raw).toString()
                break
            } catch (_: XimalayaPaidTrackException) {
                sawPreview = true
            } catch (_: XimalayaException) {
                // Try next candidate
            }
        }
        if (chosen == null) {
            if (sawPreview) throw XimalayaPaidTrackException()
            throw XimalayaException("unavailable", "该章节暂无可用的公开免费音频地址")
        }
        freeUrlCache[id] = CachedUrl(chosen, now + URL_CACHE_TTL_MS)
        val track = parseTrackRow(info, info.optAnyText("albumId"), null)
            ?: XmlyTrack(id = id, albumId = info.optAnyText("albumId"), title = info.optString("title").trim())
        return XmlyFreeTrackResolution(track = track.copy(publicPlayUrl = chosen), url = chosen)
    }

    /** Convenience wrapper for ExoPlayer/DownloadRepository stream resolution. */
    suspend fun resolveFreeTrackUrl(trackId: String, allowCache: Boolean = true): String =
        resolveFreeTrack(trackId, allowCache = allowCache).url

    // ---- Internal paginated track reconciliation ------------------------------------------------

    private suspend fun fetchTrackPageRaw(
        albumId: String,
        page: Int,
        size: Int,
        ascending: Boolean,
        recordDescending: Boolean,
    ): JSONObject {
        val json = get(
            url = "$HOST_MOBILE/mobile/v1/album/track/v2",
            query = mapOf(
                "albumId" to albumId,
                "pageId" to page.toString(),
                "pageSize" to size.toString(),
                "isAsc" to (ascending != recordDescending).toString(),
                "device" to "android",
            ),
        )
        return json.optJSONObject("data")
            ?: throw XimalayaException("invalid_catalogue", "未能加载专辑章节列表")
    }

    private suspend fun resolveTrackRows(
        albumId: String,
        data: JSONObject,
        page: Int,
        size: Int,
        ascending: Boolean,
        recordDescending: Boolean,
        depth: Int = 0,
    ): List<Pair<JSONObject, Int>> {
        val total = data.optCountInt("totalCount") ?: 0
        val first = (page - 1) * size + 1
        val last = minOf(page * size, total)
        val list = data.optJSONArray("list") ?: JSONArray()
        val rows = buildList {
            for (i in 0 until list.length()) {
                list.optJSONObject(i)?.let(::add)
            }
        }
        val expected = maxOf(0, last - first + 1)
        if (rows.size >= expected || size <= 1 || depth >= 2) {
            return rows.mapIndexed { idx, row ->
                val pos = if (ascending) first + idx else (total - first - idx + 1).coerceAtLeast(1)
                row to pos
            }
        }
        // Gap-tolerant split: retry with half-size subpages when upstream omits unavailable slots.
        var childSize = size / 2
        while (childSize > 1 && size % childSize != 0) childSize--
        val resolved = mutableListOf<Pair<JSONObject, Int>>()
        val seenIds = HashSet<String>()
        var offset = first
        while (offset <= last) {
            val childPage = (offset - 1) / childSize + 1
            val child = runCatching {
                fetchTrackPageRaw(albumId, childPage, childSize, ascending, recordDescending)
            }.getOrNull() ?: return rows.mapIndexed { idx, row ->
                val pos = if (ascending) first + idx else (total - first - idx + 1).coerceAtLeast(1)
                row to pos
            }
            for (pair in resolveTrackRows(albumId, child, childPage, childSize, ascending, recordDescending, depth + 1)) {
                val trackId = firstNonBlank(pair.first.optAnyText("trackId"), pair.first.optAnyText("id"))
                if (trackId.isNotEmpty() && seenIds.add(trackId)) resolved += pair
            }
            offset += childSize
        }
        return if (resolved.isNotEmpty()) resolved else rows.mapIndexed { idx, row ->
            val pos = if (ascending) first + idx else (total - first - idx + 1).coerceAtLeast(1)
            row to pos
        }
    }

    // ---- Internal HTTP layer with backoff & 429 cooldown ----------------------------------------

    private suspend fun get(
        url: String,
        query: Map<String, String> = emptyMap(),
        successCode: String = "0",
    ): JSONObject {
        val httpUrl = url.toHttpUrl().newBuilder()
            .apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        val request = Request.Builder()
            .url(httpUrl)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return sendWithRetry(request, successCode)
    }

    private suspend fun postJson(
        url: String,
        body: JSONObject,
        successCode: String = "0",
    ): JSONObject {
        val request = Request.Builder()
            .url(url.toHttpUrl())
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return sendWithRetry(request, successCode)
    }

    private suspend fun sendWithRetry(request: Request, successCode: String): JSONObject {
        val host = request.url.host
        var attempt = 0
        while (true) {
            val cooling = (hostCooldowns[host] ?: 0L) - clock()
            if (cooling > 0L) wait(cooling.coerceAtMost(MAX_COOLDOWN_MS))
            try {
                val reply = executeHttp(request)
                when {
                    reply.status == 429 -> {
                        val waitMs = parseRetryAfterMs(reply.retryAfter) ?: DEFAULT_COOLDOWN_MS
                        hostCooldowns[host] = clock() + waitMs
                        if (attempt++ >= MAX_RETRIES) {
                            throw XimalayaException("rate_limited", "喜马拉雅请求过于频繁，请稍后重试")
                        }
                        wait(waitMs.coerceAtMost(MAX_COOLDOWN_MS))
                        continue
                    }
                    reply.status in 500..599 -> {
                        if (attempt++ >= MAX_RETRIES) {
                            throw XimalayaException("server_error", "喜马拉雅服务暂时不可用（HTTP ${reply.status}）")
                        }
                    }
                    reply.status != 200 -> {
                        throw XimalayaException("http_${reply.status}", "请求失败（HTTP ${reply.status}）")
                    }
                    else -> {
                        val json = try {
                            JSONObject(reply.body)
                        } catch (e: Exception) {
                            throw XimalayaException("invalid_json", "喜马拉雅返回数据解析失败", e)
                        }
                        val code = when {
                            json.has("ret") && !json.isNull("ret") -> json.optAnyText("ret")
                            json.has("status") && !json.isNull("status") -> json.optAnyText("status")
                            else -> successCode
                        }
                        when (code) {
                            successCode, "0", "200" -> return json
                            "429" -> {
                                hostCooldowns[host] = clock() + DEFAULT_COOLDOWN_MS
                                throw XimalayaException("rate_limited", "请求过于频繁，请稍后再试")
                            }
                            "924" -> throw XimalayaException("content_removed", "该内容已下架或不存在")
                            else -> throw XimalayaException("rejected_$code", "喜马拉雅接口返回异常（状态码 $code）")
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: XimalayaException) {
                throw e
            } catch (e: IOException) {
                if (attempt++ >= MAX_RETRIES) {
                    throw XimalayaException("network", "网络连接失败，请检查网络后重试", e)
                }
            }
            val backoff = (1L shl (attempt - 1).coerceIn(0, 3)) * 800L
            wait(backoff)
        }
    }

    // ---- Row parsers ----------------------------------------------------------------------------

    private fun parseHomeSectionAlbums(rows: JSONArray): List<XmlyAlbum> {
        val seen = HashSet<String>()
        return buildList {
            for (i in 0 until minOf(rows.length(), 100)) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optAnyText("albumId").takeIf(XimalayaEndpoints::isValidId) ?: continue
                if (!seen.add(id)) continue
                add(
                    XmlyAlbum(
                        id = id,
                        title = row.optAnyText("albumTitle"),
                        artist = row.optAnyText("nickname"),
                        intro = row.optAnyText("albumIntro"),
                        coverUrl = firstCover(
                            row.optString("coverLarge"),
                            row.optString("coverMiddle"),
                            row.optString("coverSmall"),
                            row.optString("albumCover"),
                        ),
                        trackCount = row.optCountInt("trackCount") ?: 0,
                        playCount = row.optCountLong("playCount"),
                        score = row.optFiniteDouble("albumScore")?.takeIf { it in 0.0..10.0 },
                        finished = row.optNullableBoolean("isFinished"),
                        paid = row.optNullableBoolean("isPaid"),
                    ),
                )
            }
        }
    }

    private fun parseAlbumRow(row: JSONObject): XmlyAlbum? {
        val id = firstNonBlank(row.optAnyText("albumId"), row.optAnyText("id"))
            .takeIf(XimalayaEndpoints::isValidId) ?: return null
        val artist = firstNonBlank(
            row.optAnyText("nickname"),
            row.optJSONObject("userInfo")?.optAnyText("nickname").orEmpty(),
            row.optAnyText("anchorName"),
        )
        return XmlyAlbum(
            id = id,
            title = firstNonBlank(row.optAnyText("title"), row.optAnyText("albumTitle")),
            artist = artist,
            intro = firstNonBlank(row.optAnyText("intro"), row.optAnyText("albumIntro")),
            coverUrl = firstCover(
                row.optString("coverLarge"),
                row.optString("coverMiddle"),
                row.optString("coverSmall"),
                row.optString("cover_path"),
                row.optString("album_cover_path"),
                row.optString("cover_url"),
                row.optString("albumImage"),
                row.optString("coverPath"),
            ),
            trackCount = row.optCountInt("tracks")
                ?: row.optCountInt("totalCount")
                ?: row.optCountInt("total")
                ?: row.optCountInt("trackCount")
                ?: 0,
            anchorUid = row.optAnyText("uid").takeIf(XimalayaEndpoints::isValidId),
            anchorAvatarUrl = normalizeImageUrl(row.optString("avatarPath")),
            playCount = row.optCountLong("play")
                ?: row.optCountLong("playTimes")
                ?: row.optCountLong("playCount"),
            score = row.optFiniteDouble("albumScore")?.takeIf { it in 0.0..10.0 },
            finished = row.optLongOrNull("isFinished")?.let { it == 2L }
                ?: row.optNullableBoolean("isFinished"),
            paid = row.optNullableBoolean("isPaid") ?: row.optNullableBoolean("is_paid"),
        )
    }

    private fun parseTrackRow(row: JSONObject, fallbackAlbumId: String, position: Int?): XmlyTrack? {
        val id = firstNonBlank(row.optAnyText("trackId"), row.optAnyText("id"))
            .takeIf(XimalayaEndpoints::isValidId) ?: return null
        val albumId = firstNonBlank(row.optAnyText("album_id"), row.optAnyText("albumId"), fallbackAlbumId)
        val duration = row.optFiniteDouble("duration")?.takeIf { it >= 0.0 } ?: 0.0
        val paid = row.optNullableBoolean("isPaid")
            ?: row.optNullableBoolean("is_paid")
            ?: false
        val playCandidate = firstNonBlank(
            row.optString("playPathAacv224"),
            row.optString("playUrl64"),
            row.optString("playUrl32"),
        ).takeIf { !paid && it.isNotEmpty() }
        return XmlyTrack(
            id = id,
            albumId = albumId,
            title = row.optAnyText("title").ifEmpty { "第 ${position ?: 1} 集" },
            artist = firstNonBlank(
                row.optAnyText("nickname"),
                row.optJSONObject("userInfo")?.optAnyText("nickname").orEmpty(),
            ),
            albumTitle = firstNonBlank(row.optAnyText("album_title"), row.optAnyText("albumTitle")),
            durationSeconds = duration,
            orderNo = position ?: row.optPositiveInt("orderNo") ?: row.optPositiveInt("orderNum"),
            paid = paid,
            coverUrl = firstCover(
                row.optString("coverLarge"),
                row.optString("coverMiddle"),
                row.optString("coverSmall"),
                row.optString("cover_path"),
            ),
            playCount = row.optCountLong("play")
                ?: row.optCountLong("playtimes")
                ?: row.optCountLong("count_play"),
            publishedAtMillis = row.optCountLong("createdAt")
                ?: row.optCountLong("created_at")
                ?: row.optCountLong("date"),
            publicPlayUrl = playCandidate,
        )
    }

    private fun parseSearchAnchorRow(row: JSONObject): XmlyAnchorProfile? {
        val uid = row.optAnyText("uid").takeIf(XimalayaEndpoints::isValidId) ?: return null
        return XmlyAnchorProfile(
            uid = uid,
            nickname = row.optAnyText("nickname").ifEmpty { "喜马拉雅主播" },
            avatarUrl = normalizeImageUrl(row.optString("smallPic")),
            intro = firstNonBlank(row.optAnyText("description"), row.optAnyText("personDescribe")),
            verified = row.optBoolean("isVerified", false),
            fans = row.optCountInt("followers_counts"),
            albums = row.optCountInt("album_counts"),
            tracks = row.optCountInt("tracks_counts"),
        )
    }

    private fun firstCover(vararg values: String?): String? =
        values.firstNotNullOfOrNull { normalizeImageUrl(it) }

    internal fun normalizeImageUrl(raw: String?): String? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 16_384 && it.none { c -> c.code <= 0x20 } }
            ?: return null
        val absolute = when {
            text.startsWith("//") -> "https:$text"
            text.startsWith("storages/") || GROUP_PATH.containsMatchIn(text) -> "https://imagev2.xmcdn.com/$text"
            else -> text
        }
        val uri = runCatching { URI(absolute) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.takeIf { it.isNotEmpty() } ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.userInfo != null) return null
        return if (scheme == "http" && (host == "xmcdn.com" || host.endsWith(".xmcdn.com"))) {
            "https" + absolute.substring(4)
        } else {
            absolute
        }
    }

    private fun parseRetryAfterMs(header: String?): Long? {
        val seconds = header?.trim()?.toLongOrNull() ?: return null
        return (seconds.coerceIn(1L, 60L)) * 1_000L
    }

    private fun encodeUriComponent(text: String): String {
        val safe = "-_.!~*'()"
        val out = StringBuilder()
        for (byte in text.toByteArray(Charsets.UTF_8)) {
            val c = (byte.toInt() and 0xff).toChar()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || safe.indexOf(c) >= 0) {
                out.append(c)
            } else {
                out.append("%%%02X".format(byte.toInt() and 0xff))
            }
        }
        return out.toString()
    }

    private fun firstNonBlank(vararg values: String?): String =
        values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

    private fun JSONObject.optAnyText(key: String): String {
        if (!has(key) || isNull(key)) return ""
        val value = opt(key) ?: return ""
        return if (value is JSONObject || value is JSONArray) "" else value.toString().trim()
    }

    private fun JSONObject.optLongOrNull(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        return when (value) {
            is Number -> {
                val d = value.toDouble()
                if (d.isFinite() && d == floor(d)) value.toLong() else null
            }
            is String -> value.trim().toLongOrNull()
            else -> null
        }
    }

    private fun JSONObject.optCountLong(key: String): Long? = optLongOrNull(key)?.takeIf { it >= 0L }

    private fun JSONObject.optCountInt(key: String): Int? =
        optCountLong(key)?.takeIf { it <= Int.MAX_VALUE }?.toInt()

    private fun JSONObject.optPositiveInt(key: String): Int? =
        optLongOrNull(key)?.takeIf { it in 1L..Int.MAX_VALUE }?.toInt()

    private fun JSONObject.optFiniteDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        return when (value) {
            is Number -> value.toDouble().takeIf { it.isFinite() }
            is String -> value.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            else -> null
        }
    }

    private fun JSONObject.optNullableBoolean(key: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        return opt(key) as? Boolean
    }

    companion object {
        const val EPISODE_PAGE_SIZE = 200
        private const val MAX_PAGE = 10_000
        private const val MAX_RETRIES = 3
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        private const val DEFAULT_COOLDOWN_MS = 15_000L
        private const val MAX_COOLDOWN_MS = 20_000L
        private const val URL_CACHE_TTL_MS = 10 * 60 * 1_000L

        private const val HOST_MOBILE = "https://mobile.ximalaya.com"
        private const val HOST_WEB = "https://www.ximalaya.com"
        private const val HOST_SEARCH = "https://search.ximalaya.com"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val GROUP_PATH = Regex("^group[0-9]+/")

        private fun defaultExecutor(): suspend (Request) -> RawHttpReply {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .callTimeout(35, TimeUnit.SECONDS)
                .build()
            return { request ->
                withContext(Dispatchers.IO) {
                    client.newCall(request).execute().use { response ->
                        val bodyBytes = response.body?.byteStream()?.use { stream ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val read = stream.read(buf)
                                if (read < 0) break
                                total += read
                                if (total > MAX_RESPONSE_BYTES) {
                                    throw XimalayaException("response_too_large", "服务器响应体积过大")
                                }
                                out.write(buf, 0, read)
                            }
                            out.toByteArray()
                        } ?: ByteArray(0)
                        RawHttpReply(
                            status = response.code,
                            body = bodyBytes.toString(Charsets.UTF_8),
                            retryAfter = response.header("Retry-After"),
                        )
                    }
                }
            }
        }
    }
}
