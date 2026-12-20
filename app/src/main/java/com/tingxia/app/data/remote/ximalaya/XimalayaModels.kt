package com.tingxia.app.data.remote.ximalaya

open class XimalayaException(
    val code: String,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class XimalayaPaidTrackException(
    message: String = "该章节为喜马拉雅付费/VIP 内容，仅支持公开免费章节播放",
) : XimalayaException("paid_track", message)

data class XmlyHotWord(
    val word: String,
    val displayWord: String,
)

data class XmlyCategory(
    val id: Int,
    val title: String,
)

data class XmlyHomeChannel(
    val pageId: Int,
    val title: String,
    val categoryId: Int? = null,
)

data class XmlyAlbum(
    val id: String,
    val title: String,
    val artist: String,
    val intro: String = "",
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val anchorUid: String? = null,
    val anchorAvatarUrl: String? = null,
    val playCount: Long? = null,
    val score: Double? = null,
    val finished: Boolean? = null,
    val paid: Boolean? = null,
)

data class XmlyAlbumSection(
    val title: String,
    val albums: List<XmlyAlbum>,
    val ranking: Boolean = false,
    val moreCategoryId: Int? = null,
)

data class XmlyHomeContent(
    val sections: List<XmlyAlbumSection>,
)

data class XmlyAlbumListing(
    val albums: List<XmlyAlbum>,
    val page: Int,
    val total: Int,
    val hasMore: Boolean,
)

data class XmlyAlbumDetail(
    val album: XmlyAlbum,
    val tags: List<String> = emptyList(),
    val anchorVerified: Boolean = false,
    val recordDescending: Boolean = false,
)

data class XmlyTrack(
    val id: String,
    val albumId: String,
    val title: String,
    val artist: String = "",
    val albumTitle: String = "",
    val durationSeconds: Double = 0.0,
    val orderNo: Int? = null,
    val paid: Boolean = false,
    val coverUrl: String? = null,
    val playCount: Long? = null,
    val publishedAtMillis: Long? = null,
    val publicPlayUrl: String? = null,
) {
    val durationMs: Long get() = (durationSeconds * 1_000.0).toLong().coerceAtLeast(0L)
}

data class XmlyTrackPage(
    val items: List<XmlyTrack>,
    val page: Int,
    val pageSize: Int,
    val total: Int,
) {
    val hasMore: Boolean get() = page * pageSize < total
}

data class XmlyAnchorProfile(
    val uid: String,
    val nickname: String,
    val avatarUrl: String? = null,
    val intro: String = "",
    val verification: String = "",
    val verified: Boolean = false,
    val location: String = "",
    val fans: Int? = null,
    val albums: Int? = null,
    val tracks: Int? = null,
)

data class XmlySearchPage(
    val albums: List<XmlyAlbum>,
    val anchors: List<XmlyAnchorProfile>,
    val page: Int,
    val pageSize: Int,
    val albumTotal: Int,
    val anchorTotal: Int,
) {
    val hasMoreAlbums: Boolean get() = page * pageSize < albumTotal
    val hasMoreAnchors: Boolean get() = page * pageSize < anchorTotal
}

data class XmlyAlbumSimilar(
    val anchorAlbums: List<XmlyAlbum>,
    val recommendations: List<XmlyAlbum>,
)

data class XmlyAlbumReview(
    val id: String,
    val author: String,
    val content: String,
    val createdAtMillis: Long,
    val likes: Long? = null,
    val avatarUrl: String? = null,
    val highQuality: Boolean = false,
)

data class XmlyAlbumReviews(
    val albumScore: Double? = null,
    val ratingCount: Int? = null,
    val commentCount: Int? = null,
    val items: List<XmlyAlbumReview> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
)

data class XmlyFreeTrackResolution(
    val track: XmlyTrack,
    val url: String,
)
