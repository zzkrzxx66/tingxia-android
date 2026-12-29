package com.tingxia.app.ui.shelf

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.components.BookGridTile
import com.tingxia.app.ui.components.ShimmerTile
import com.tingxia.app.ui.components.TxSearchField
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.designsystem.TxMediaHairlineDivider
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import com.tingxia.app.ui.designsystem.softScrollEdges
import com.tingxia.app.ui.theme.COVER_RATIO_AUDIO
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.TxHeartRed
import com.tingxia.app.ui.theme.bookCoverShape
import com.tingxia.app.ui.theme.rememberCoverAccent
import com.tingxia.app.ximalaya.VisibleQuotaEffect
import com.tingxia.app.ximalaya.XimalayaErrorMapper
import io.github.marckuku.listentime.core.account.AccountsState
import io.github.marckuku.listentime.core.model.Album
import io.github.marckuku.listentime.core.model.AlbumReply
import io.github.marckuku.listentime.core.model.AlbumReview
import io.github.marckuku.listentime.core.model.AlbumSection
import io.github.marckuku.listentime.core.model.AlbumStats
import io.github.marckuku.listentime.core.model.AnchorProfile
import io.github.marckuku.listentime.core.model.CategoryChannel
import io.github.marckuku.listentime.core.model.Track
import io.github.marckuku.listentime.core.protocol.CloudListen
import io.github.marckuku.listentime.core.protocol.SubscribedAlbum
import io.github.marckuku.listentime.core.protocol.UpdatedTrack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapVert

private enum class XmlyStage { BROWSE, ALBUM, ANCHOR }

/**
 * Full-featured Ximalaya audiobook discovery, multi-dimensional categories, full rankings,
 * cloud library (subscriptions / updates / favorites / history), search (albums / tracks / anchors),
 * album detail, and anchor hub — powered by Listen Time's protocol & account engine.
 */
@Composable
fun XimalayaCatalogScreen(
    viewModel: XimalayaCatalogViewModel,
    onOpenBook: (Long) -> Unit,
    onPlayBookChapter: (bookId: Long, chapterId: Long) -> Unit,
    onOpenAccount: () -> Unit = {},
    onNotify: (String) -> Unit = {},
    active: Boolean = true,
    externalSearchOpen: Boolean? = null,
    onExternalSearchOpenChange: ((Boolean) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.searchHistory.collectAsStateWithLifecycle()
    val accountsState by viewModel.accountsState.collectAsStateWithLifecycle()
    val avatars by viewModel.accountAvatars.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.ensureLoaded()
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            onNotify(it)
            viewModel.clearMessage()
        }
    }

    BackHandler(enabled = active && (state.hasNestedPage || state.hasSearched || externalSearchOpen == true)) {
        if (state.hasNestedPage || state.hasSearched) {
            viewModel.navigateBack()
        } else {
            onExternalSearchOpenChange?.invoke(false)
        }
    }

    val signedInAccount = (accountsState as? AccountsState.Ready)?.accounts?.firstOrNull { it.primary && !it.expired }
    val expiredAccount = (accountsState as? AccountsState.Ready)?.accounts?.firstOrNull { it.primary && it.expired }

    val stage = when {
        state.anchor != null -> XmlyStage.ANCHOR
        state.album != null -> XmlyStage.ALBUM
        else -> XmlyStage.BROWSE
    }

    if (active && stage == XmlyStage.BROWSE) {
        VisibleQuotaEffect(signedInAccount?.identity, viewModel::refreshVisibleQuota)
    }

    val playExternalTrack: (albumId: String, trackId: String) -> Unit = { albumId, trackId ->
        viewModel.playExternalTrack(albumId, trackId) { bookId, chapterId ->
            if (chapterId != null) onPlayBookChapter(bookId, chapterId)
            else onOpenBook(bookId)
        }
    }

    AnimatedContent(
        targetState = stage,
        transitionSpec = {
            if (targetState.ordinal > initialState.ordinal) {
                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 5 } +
                    fadeIn(tween(220))) togetherWith fadeOut(tween(150))
            } else {
                fadeIn(tween(200)) togetherWith
                    (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 5 } +
                        fadeOut(tween(160)))
            }
        },
        label = "ximalayaStage",
        modifier = Modifier.fillMaxSize(),
    ) { currentStage ->
        when (currentStage) {
            XmlyStage.ANCHOR -> state.anchor?.let { anchorState ->
                XimalayaAnchorPage(
                    state = anchorState,
                    signedIn = signedInAccount != null,
                    onBack = { viewModel.navigateBack() },
                    onSelectTab = viewModel::selectAnchorTab,
                    onToggleFollow = viewModel::toggleFollowAnchor,
                    onAlbumQueryChange = viewModel::setAnchorAlbumQuery,
                    onAlbumSearchSubmit = viewModel::submitAnchorAlbumSearch,
                    onOpenAlbum = viewModel::openAlbum,
                    onPlayTrack = { track ->
                        if (track.albumId.isNotBlank()) playExternalTrack(track.albumId, track.id)
                    },
                    onOpenFollowing = { profile -> viewModel.openAnchor(profile.uid, profile) },
                    onLoadMoreAlbums = viewModel::loadMoreAnchorAlbums,
                    onLoadMoreTracks = { viewModel.loadAnchorTracks(reset = false) },
                    onLoadMoreFollowings = { viewModel.loadAnchorFollowings(reset = false) },
                    onRetry = { viewModel.openAnchor(anchorState.uid, anchorState.profile) },
                )
            }
            XmlyStage.ALBUM -> state.album?.let { albumState ->
                XimalayaAlbumPage(
                    state = albumState,
                    signedIn = signedInAccount != null,
                    onBack = { viewModel.navigateBack() },
                    onToggleSubscribe = viewModel::toggleAlbumSubscribed,
                    onToggleSort = viewModel::toggleAlbumSort,
                    onToggleFreeOnly = viewModel::toggleFreeOnly,
                    onEpisodeQueryChange = viewModel::setAlbumEpisodeQuery,
                    onEpisodeSearchSubmit = viewModel::submitAlbumEpisodeSearch,
                    onLoadMore = viewModel::loadMoreAlbumTracks,
                    onLoadReplies = viewModel::loadReviewReplies,
                    onRetry = { viewModel.openAlbumById(albumState.albumId, albumState.previewAlbum) },
                    onRetryEpisodes = viewModel::retryAlbumEpisodes,
                    onOpenAccount = onOpenAccount,
                    onNotify = onNotify,
                    onOpenAnchor = { uid -> viewModel.openAnchor(uid) },
                    onOpenSimilarAlbum = viewModel::openAlbum,
                    onOpenShelfBook = onOpenBook,
                    onAddToShelf = {
                        viewModel.importCurrentAlbum(targetTrack = null) { bookId, _ ->
                            onOpenBook(bookId)
                        }
                    },
                    onPlayTrack = { track ->
                        viewModel.importCurrentAlbum(targetTrack = track) { bookId, chapterId ->
                            if (chapterId != null) onPlayBookChapter(bookId, chapterId)
                            else onOpenBook(bookId)
                        }
                    },
                )
            }
            XmlyStage.BROWSE -> XimalayaBrowsePage(
                state = state,
                history = history,
                signedInUid = signedInAccount?.uid,
                signedInQuota = signedInAccount?.let { XimalayaErrorMapper.formatQuota(it.quota) },
                signedInAvatar = signedInAccount?.let { avatars[it.identity] },
                expiredUid = expiredAccount?.uid,
                searchOpen = externalSearchOpen ?: true,
                onOpenAccount = onOpenAccount,
                onQueryChange = viewModel::setSearchQuery,
                onSearch = viewModel::submitSearch,
                onClearSearch = {
                    viewModel.clearSearch()
                    onExternalSearchOpenChange?.invoke(false)
                },
                onClearHistory = viewModel::clearSearchHistory,
                onSelectDiscoverTab = viewModel::selectDiscoverTab,
                onSelectChannel = viewModel::selectChannel,
                onSelectHomeTab = viewModel::selectHomeTab,
                onRetryFeatured = { viewModel.loadFeatured() },
                onSelectRankCategory = viewModel::selectRankCategory,
                onSelectRankingTab = viewModel::selectRankingTab,
                onRetryRanking = { viewModel.loadRankingsInitial() },
                onSelectCategoryGroup = viewModel::selectCategoryGroup,
                onSelectCategoryChannel = viewModel::selectCategoryChannel,
                onSelectMetadataFilter = viewModel::selectMetadataFilter,
                onSelectLegacyCategory = viewModel::selectLegacyCategory,
                onSelectCategorySort = viewModel::selectCategorySort,
                onLoadMoreCategory = { viewModel.loadCategoryAlbums(reset = false) },
                onRetryCategory = { viewModel.loadCategoriesInitial() },
                onSelectCloudTab = viewModel::selectCloudTab,
                onRefreshCloud = { viewModel.loadCloudTab(state.cloud.tab, reset = true) },
                onLoadMoreCloud = { viewModel.loadCloudTab(state.cloud.tab, reset = false) },
                onUnsubscribeCloud = viewModel::unsubscribeFromCloud,
                onUnfavoriteCloud = viewModel::removeFavoriteFromCloud,
                onPlayExternalTrack = playExternalTrack,
                onSelectSearchTab = viewModel::selectSearchTab,
                onLoadMoreSearch = viewModel::loadMoreSearch,
                onOpenAlbum = viewModel::openAlbum,
                onOpenAlbumById = { id -> viewModel.openAlbumById(id) },
                onOpenAnchor = { anchor -> viewModel.openAnchor(anchor.uid, anchor) },
            )
        }
    }
}

@Composable
private fun XimalayaBrowsePage(
    state: XimalayaCatalogUiState,
    history: List<String>,
    signedInUid: String?,
    signedInQuota: String?,
    signedInAvatar: String?,
    expiredUid: String?,
    searchOpen: Boolean = true,
    onOpenAccount: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onClearHistory: () -> Unit,
    onSelectDiscoverTab: (XmlyDiscoverTab) -> Unit,
    onSelectChannel: (Int) -> Unit,
    onSelectHomeTab: (Int?) -> Unit,
    onRetryFeatured: () -> Unit,
    onSelectRankCategory: (Int) -> Unit,
    onSelectRankingTab: (Int) -> Unit,
    onRetryRanking: () -> Unit,
    onSelectCategoryGroup: (Int) -> Unit,
    onSelectCategoryChannel: (Int, CategoryChannel) -> Unit,
    onSelectMetadataFilter: (Int, Int?) -> Unit,
    onSelectLegacyCategory: (Int) -> Unit,
    onSelectCategorySort: (Int) -> Unit,
    onLoadMoreCategory: () -> Unit,
    onRetryCategory: () -> Unit,
    onSelectCloudTab: (XmlyCloudTab) -> Unit,
    onRefreshCloud: () -> Unit,
    onLoadMoreCloud: () -> Unit,
    onUnsubscribeCloud: (String) -> Unit,
    onUnfavoriteCloud: (Track) -> Unit,
    onPlayExternalTrack: (albumId: String, trackId: String) -> Unit,
    onSelectSearchTab: (XmlySearchTab) -> Unit,
    onLoadMoreSearch: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenAlbumById: (String) -> Unit,
    onOpenAnchor: (AnchorProfile) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val bottomClearance = rememberBottomBarClearance(24.dp)
    val showSearchField = searchOpen || state.hasSearched || state.searchQuery.isNotBlank()

    Column(modifier = Modifier.fillMaxSize()) {
        if (showSearchField) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TxSearchField(
                    value = state.searchQuery,
                    onValueChange = onQueryChange,
                    placeholder = "搜索喜马拉雅专辑、声音、主播",
                    onClear = {
                        keyboard?.hide()
                        onClearSearch()
                    },
                    onSearch = {
                        keyboard?.hide()
                        onSearch(state.searchQuery)
                    },
                    searchEnabled = state.searchQuery.isNotBlank() && !state.searchLoading,
                    clearContentDescription = "清空搜索",
                    searchContentDescription = "搜索",
                    shape = RoundedCornerShape(10.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(2.dp)) {
            if (state.searchLoading || state.featuredLoading || state.rankingLoading || state.categoryLoading || state.cloud.loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }
        }

        if (state.hasSearched) {
            XimalayaSearchResultsView(
                state = state,
                bottomClearance = bottomClearance,
                onSelectTab = onSelectSearchTab,
                onRetry = { onSearch(state.searchQuery) },
                onLoadMore = onLoadMoreSearch,
                onOpenAlbum = onOpenAlbum,
                onPlayTrack = { track ->
                    if (track.albumId.isNotBlank()) onPlayExternalTrack(track.albumId, track.id)
                },
                onOpenAnchor = onOpenAnchor,
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item {
                        XmlyBareTab(
                            label = "精选",
                            selected = state.discoverTab == XmlyDiscoverTab.FEATURED,
                            onClick = { onSelectDiscoverTab(XmlyDiscoverTab.FEATURED) },
                        )
                    }
                    item {
                        XmlyBareTab(
                            label = "榜单",
                            selected = state.discoverTab == XmlyDiscoverTab.RANKING,
                            onClick = { onSelectDiscoverTab(XmlyDiscoverTab.RANKING) },
                        )
                    }
                    item {
                        XmlyBareTab(
                            label = "分类",
                            selected = state.discoverTab == XmlyDiscoverTab.CATEGORIES,
                            onClick = { onSelectDiscoverTab(XmlyDiscoverTab.CATEGORIES) },
                        )
                    }
                    item {
                        XmlyBareTab(
                            label = "云端",
                            selected = state.discoverTab == XmlyDiscoverTab.CLOUD,
                            onClick = { onSelectDiscoverTab(XmlyDiscoverTab.CLOUD) },
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onOpenAccount),
                    contentAlignment = Alignment.Center,
                ) {
                    if (signedInAvatar != null) {
                        AsyncImage(
                            model = signedInAvatar,
                            contentDescription = "喜马拉雅账号",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(26.dp).clip(CircleShape),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.AccountCircle,
                            contentDescription = "喜马拉雅账号",
                            tint = when {
                                expiredUid != null -> MaterialTheme.colorScheme.error
                                signedInUid != null -> MaterialTheme.colorScheme.onBackground
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            when (state.discoverTab) {
                XmlyDiscoverTab.FEATURED -> XimalayaFeaturedView(
                    state = state,
                    history = history,
                    expiredUid = expiredUid,
                    showSearchSuggestions = showSearchField,
                    bottomClearance = bottomClearance,
                    onOpenAccount = onOpenAccount,
                    onSearch = {
                        keyboard?.hide()
                        onSearch(it)
                    },
                    onClearHistory = onClearHistory,
                    onSelectChannel = onSelectChannel,
                    onSelectHomeTab = onSelectHomeTab,
                    onRetry = onRetryFeatured,
                    onOpenAlbum = onOpenAlbum,
                    onOpenMoreCategory = { onSelectDiscoverTab(XmlyDiscoverTab.CATEGORIES) },
                )
                XmlyDiscoverTab.RANKING -> XimalayaRankingView(
                    state = state,
                    bottomClearance = bottomClearance,
                    onSelectCategory = onSelectRankCategory,
                    onSelectTab = onSelectRankingTab,
                    onRetry = onRetryRanking,
                    onOpenAlbum = onOpenAlbum,
                    onOpenAnchor = onOpenAnchor,
                )
                XmlyDiscoverTab.CATEGORIES -> XimalayaCategoriesView(
                    state = state,
                    bottomClearance = bottomClearance,
                    onSelectGroup = onSelectCategoryGroup,
                    onSelectChannel = onSelectCategoryChannel,
                    onSelectMetadata = onSelectMetadataFilter,
                    onSelectLegacyCategory = onSelectLegacyCategory,
                    onSelectSort = onSelectCategorySort,
                    onLoadMore = onLoadMoreCategory,
                    onRetry = onRetryCategory,
                    onOpenAlbum = onOpenAlbum,
                )
                XmlyDiscoverTab.CLOUD -> XimalayaCloudLibraryView(
                    cloud = state.cloud,
                    signedInUid = signedInUid,
                    signedInQuota = signedInQuota,
                    bottomClearance = bottomClearance,
                    onOpenAccount = onOpenAccount,
                    onSelectTab = onSelectCloudTab,
                    onRefresh = onRefreshCloud,
                    onLoadMore = onLoadMoreCloud,
                    onOpenAlbum = onOpenAlbum,
                    onOpenAlbumById = onOpenAlbumById,
                    onUnsubscribe = onUnsubscribeCloud,
                    onUnfavorite = onUnfavoriteCloud,
                    onPlayTrack = onPlayExternalTrack,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun XimalayaFeaturedView(
    state: XimalayaCatalogUiState,
    history: List<String>,
    expiredUid: String?,
    showSearchSuggestions: Boolean = false,
    bottomClearance: Dp,
    onOpenAccount: () -> Unit,
    onSearch: (String) -> Unit,
    onClearHistory: () -> Unit,
    onSelectChannel: (Int) -> Unit,
    onSelectHomeTab: (Int?) -> Unit,
    onRetry: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenMoreCategory: () -> Unit,
) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .softScrollEdges(listState),
        contentPadding = PaddingValues(top = 10.dp, bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Only surface an inline alert strip when an existing session actually needs recovery.
        // Regular account access lives quietly in the top-right avatar chip and 我的听库.
        if (expiredUid != null) {
            item(key = "account_expired_strip") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenAccount)
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "喜马拉雅账号（$expiredUid）登录已过期",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "点此重新登录以恢复听时与云端同步",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    TxMediaHairlineDivider(startIndent = 0.dp, endIndent = 0.dp)
                }
            }
        }

        // Bare typographic channel selector
        if (state.channels.size > 1) {
            item(key = "channels") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(state.channels.take(15), key = { it.pageId }) { ch ->
                        XmlyFilterPill(
                            label = ch.title,
                            selected = ch.pageId == state.selectedChannelId,
                            onClick = { onSelectChannel(ch.pageId) },
                        )
                    }
                }
            }
        }

        // Channel sub-tabs (pageTab)
        if (state.homeTabs.isNotEmpty()) {
            item(key = "home_tabs") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "tab_all") {
                        XmlyFilterPill(
                            label = "推荐",
                            selected = state.selectedHomeTabId == null,
                            onClick = { onSelectHomeTab(null) },
                        )
                    }
                    items(state.homeTabs, key = { it.tabId }) { tab ->
                        XmlyFilterPill(
                            label = tab.title,
                            selected = tab.tabId == state.selectedHomeTabId,
                            onClick = { onSelectHomeTab(tab.tabId) },
                        )
                    }
                }
            }
        }

        // Hot search keywords — surfaced only while Search is actively open to keep the discovery feed clean
        if (showSearchSuggestions && state.hotWords.isNotEmpty()) {
            item(key = "hot_words") {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "热搜词",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.hotWords.take(12).forEach { hw ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onSearch(hw.word) },
                            ) {
                                Text(
                                    text = hw.display,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent search history — surfaced only while Search is actively open
        if (showSearchSuggestions && history.isNotEmpty()) {
            item(key = "search_history") {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "最近搜索",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onClearHistory,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("清空", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        history.take(8).forEach { term ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onSearch(term) },
                            ) {
                                Text(
                                    text = term,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        when {
            state.featuredLoading && state.featuredSections.isEmpty() -> {
                item(key = "featured_shimmer") {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        repeat(3) { ShimmerTile(modifier = Modifier.weight(1f)) }
                    }
                }
            }
            state.featuredError != null && state.featuredSections.isEmpty() -> {
                item(key = "featured_error") {
                    XmlyErrorCard(message = state.featuredError, onRetry = onRetry)
                }
            }
            else -> {
                itemsIndexed(state.featuredSections, key = { idx, s -> "sec_${idx}_${s.title}" }) { idx, section ->
                    XmlyAlbumSectionBlock(
                        section = section,
                        onOpenAlbum = onOpenAlbum,
                        onMore = if (section.moreCategoryId != null) onOpenMoreCategory else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun XmlyAlbumSectionBlock(
    section: AlbumSection,
    onOpenAlbum: (Album) -> Unit,
    onMore: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = section.title.ifBlank { "精选推荐" },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.25).sp,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (onMore != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onMore)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "更多",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        if (section.ranking) {
            val dark = LocalAppDarkTheme.current
            val containerColor = if (dark) MaterialTheme.colorScheme.surfaceContainerLow else Color(0xFFF6F7F9)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = containerColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    section.albums.take(6).forEachIndexed { rankIdx, album ->
                        if (rankIdx > 0) {
                            TxMediaHairlineDivider(startIndent = 84.dp, endIndent = 0.dp)
                        }
                        XmlyRankedAlbumRow(
                            rank = rankIdx + 1,
                            album = album,
                            stats = section.stats[album.id],
                            onClick = { onOpenAlbum(album) },
                        )
                    }
                }
            }
        } else {
            // Crisp 3-column 1:1 gallery (2 rows × 3 works = 6 featured albums per section)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                section.albums.take(6).chunked(3).forEach { rowAlbums ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                    ) {
                        rowAlbums.forEach { album ->
                            XmlyEditorialCoverTile(
                                album = album,
                                playCountLabel = formatPlayCount(section.stats[album.id]?.playCount),
                                onClick = { onOpenAlbum(album) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(3 - rowAlbums.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun XmlyEditorialCoverTile(
    album: Album,
    playCountLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(COVER_RATIO_AUDIO),
        ) {
            BookCover(
                title = album.title,
                coverPath = album.coverUrl,
                ratio = COVER_RATIO_AUDIO,
                corner = 11.dp,
                framed = true,
                modifier = Modifier.fillMaxSize(),
            )
            if (!playCountLabel.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                ) {
                    Icon(
                        imageVector = com.tingxia.app.ui.components.AppIcons.Headphones,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(10.dp),
                    )
                    Text(
                        text = playCountLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.15).sp,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (album.artist.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = album.artist,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun XimalayaRankingView(
    state: XimalayaCatalogUiState,
    bottomClearance: Dp,
    onSelectCategory: (Int) -> Unit,
    onSelectTab: (Int) -> Unit,
    onRetry: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenAnchor: (AnchorProfile) -> Unit,
) {
    val listState = rememberLazyListState()
    val currentCategory = state.rankCategories.firstOrNull { it.id == state.selectedRankCategoryId }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .softScrollEdges(listState),
        contentPadding = PaddingValues(top = 10.dp, bottom = bottomClearance),
    ) {
        if (state.rankCategories.isNotEmpty()) {
            item(key = "rank_cats") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(state.rankCategories, key = { it.id }) { cat ->
                        XmlyFilterPill(
                            label = cat.title,
                            selected = cat.id == state.selectedRankCategoryId,
                            onClick = { onSelectCategory(cat.id) },
                        )
                    }
                }
            }
            if (currentCategory != null && currentCategory.tabs.size > 1) {
                item(key = "rank_tabs") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(currentCategory.tabs, key = { it.id }) { tab ->
                            XmlyFilterPill(
                                label = tab.title,
                                selected = tab.rankingId == state.selectedRankingId,
                                onClick = { onSelectTab(tab.rankingId) },
                            )
                        }
                    }
                }
            }
        }

        when {
            state.rankingLoading && state.rankBlocks.isEmpty() && state.fallbackHotSection == null -> {
                item(key = "rank_loading") {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            state.rankingError != null && state.rankBlocks.isEmpty() && state.fallbackHotSection == null -> {
                item(key = "rank_error") {
                    XmlyErrorCard(message = state.rankingError, onRetry = onRetry)
                }
            }
            state.rankBlocks.isNotEmpty() -> {
                state.rankBlocks.forEachIndexed { blockIdx, block ->
                    item(key = "block_title_${block.rankingId}") {
                        Column {
                            Text(
                                text = block.title.ifBlank { "排行榜" },
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.25).sp,
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = if (blockIdx > 0) 18.dp else 10.dp, bottom = 10.dp),
                            )
                        }
                    }
                    if (block.contentType == 3 && block.anchors.isNotEmpty()) {
                        item(key = "ra_card_${block.rankingId}") {
                            val dark = LocalAppDarkTheme.current
                            val cardBg = if (dark) MaterialTheme.colorScheme.surfaceContainerLow else Color(0xFFF6F7F9)
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cardBg,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                                    block.anchors.forEachIndexed { idx, anchor ->
                                        if (idx > 0) TxMediaHairlineDivider(startIndent = 84.dp, endIndent = 0.dp)
                                        XmlyAnchorListRow(
                                            anchor = anchor,
                                            rank = block.positions[anchor.uid] ?: (idx + 1),
                                            onClick = { onOpenAnchor(anchor) },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        item(key = "rb_card_${block.rankingId}") {
                            val dark = LocalAppDarkTheme.current
                            val cardBg = if (dark) MaterialTheme.colorScheme.surfaceContainerLow else Color(0xFFF6F7F9)
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cardBg,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                                    block.albums.forEachIndexed { idx, album ->
                                        if (idx > 0) TxMediaHairlineDivider(startIndent = 84.dp, endIndent = 0.dp)
                                        XmlyRankedAlbumRow(
                                            rank = block.positions[album.id] ?: (idx + 1),
                                            album = album,
                                            stats = block.stats[album.id],
                                            onClick = { onOpenAlbum(album) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            state.fallbackHotSection != null -> {
                val sec = state.fallbackHotSection
                item(key = "fallback_title") {
                    Text(
                        text = sec.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.25).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
                    )
                }
                item(key = "fallback_card") {
                    val dark = LocalAppDarkTheme.current
                    val cardBg = if (dark) MaterialTheme.colorScheme.surfaceContainerLow else Color(0xFFF6F7F9)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = cardBg,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            sec.albums.forEachIndexed { idx, album ->
                                if (idx > 0) TxMediaHairlineDivider(startIndent = 84.dp, endIndent = 0.dp)
                                XmlyRankedAlbumRow(
                                    rank = idx + 1,
                                    album = album,
                                    stats = sec.stats[album.id],
                                    onClick = { onOpenAlbum(album) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun XimalayaCategoriesView(
    state: XimalayaCatalogUiState,
    bottomClearance: Dp,
    onSelectGroup: (Int) -> Unit,
    onSelectChannel: (Int, CategoryChannel) -> Unit,
    onSelectMetadata: (Int, Int?) -> Unit,
    onSelectLegacyCategory: (Int) -> Unit,
    onSelectSort: (Int) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
) {
    val listState = rememberLazyListState()
    val currentGroup = state.categoryGroups.firstOrNull { it.id == state.selectedGroupId }
    val dimensions = state.channelInfo?.reachableDimensions(state.metadataSelections).orEmpty()

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .softScrollEdges(listState),
        contentPadding = PaddingValues(top = 10.dp, bottom = bottomClearance),
    ) {
        if (state.categoryGroups.isNotEmpty()) {
            item(key = "cat_groups") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(state.categoryGroups, key = { it.id }) { grp ->
                        XmlyFilterPill(
                            label = grp.title,
                            selected = grp.id == state.selectedGroupId,
                            onClick = { onSelectGroup(grp.id) },
                        )
                    }
                }
            }
            if (currentGroup != null && currentGroup.channels.isNotEmpty()) {
                item(key = "cat_channels") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(currentGroup.channels, key = { it.channelId }) { ch ->
                            XmlyFilterPill(
                                label = ch.title,
                                selected = state.selectedChannel?.channelId == ch.channelId,
                                onClick = { onSelectChannel(currentGroup.id, ch) },
                            )
                        }
                    }
                }
            }
            // Dynamic multi-dimensional metadata filters from XmlyDiscovery.categoryInfo
            dimensions.take(4).forEach { dim ->
                item(key = "dim_${dim.id}") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (dim.title.isNotBlank()) {
                            item(key = "dim_lbl_${dim.id}") {
                                Text(
                                    text = dim.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                )
                            }
                        }
                        item(key = "dim_all_${dim.id}") {
                            XmlyFilterPill(
                                label = "全部",
                                selected = state.metadataSelections[dim.id] == null,
                                onClick = { onSelectMetadata(dim.id, null) },
                            )
                        }
                        items(dim.values, key = { "${dim.id}_${it.id}" }) { value ->
                            XmlyFilterPill(
                                label = value.title,
                                selected = state.metadataSelections[dim.id] == value.id,
                                onClick = { onSelectMetadata(dim.id, value.id) },
                            )
                        }
                    }
                }
            }
        } else if (state.legacyCategories.isNotEmpty()) {
            item(key = "legacy_cats") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "legacy_all") {
                        XmlyFilterPill(
                            label = "全部",
                            selected = state.selectedLegacyCategoryId == 0,
                            onClick = { onSelectLegacyCategory(0) },
                        )
                    }
                    items(state.legacyCategories, key = { it.id }) { cat ->
                        XmlyFilterPill(
                            label = cat.title,
                            selected = state.selectedLegacyCategoryId == cat.id,
                            onClick = { onSelectLegacyCategory(cat.id) },
                        )
                    }
                }
            }
        }

        // Bare typographic sort row + subtle hairline separator
        item(key = "cat_sort") {
            Column {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    listOf(1 to "综合排序", 2 to "最近更新", 3 to "最多播放").forEach { (sortId, label) ->
                        XmlyFilterPill(
                            label = label,
                            selected = state.categorySort == sortId,
                            onClick = { onSelectSort(sortId) },
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        when {
            state.categoryLoading && state.categoryAlbums.isEmpty() -> {
                item(key = "cat_loading") {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            state.categoryError != null && state.categoryAlbums.isEmpty() -> {
                item(key = "cat_error") {
                    XmlyErrorCard(message = state.categoryError, onRetry = onRetry)
                }
            }
            else -> {
                itemsIndexed(state.categoryAlbums, key = { _, it -> it.id }) { idx, album ->
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        if (idx > 0) TxMediaHairlineDivider(startIndent = 78.dp, endIndent = 0.dp)
                        XmlyAlbumListRow(
                            album = album,
                            stats = state.categoryStats[album.id],
                            onClick = { onOpenAlbum(album) },
                        )
                    }
                }
                if (state.categoryHasMore) {
                    item(key = "cat_more") {
                        XmlyLoadMoreFooter(
                            loading = state.categoryLoadingMore,
                            onLoadMore = onLoadMore,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun XimalayaCloudLibraryView(
    cloud: XmlyCloudUiState,
    signedInUid: String?,
    signedInQuota: String?,
    bottomClearance: Dp,
    onOpenAccount: () -> Unit,
    onSelectTab: (XmlyCloudTab) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenAlbumById: (String) -> Unit,
    onUnsubscribe: (String) -> Unit,
    onUnfavorite: (Track) -> Unit,
    onPlayTrack: (albumId: String, trackId: String) -> Unit,
) {
    if (signedInUid == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.AccountCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            Text(
                text = "登录喜马拉雅同步云端听库",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "登录后即可查看和管理你的订阅专辑、追更动态、收藏声音与云端收听历史。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onOpenAccount,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background,
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
            ) {
                Text("前往登录喜马拉雅", fontWeight = FontWeight.SemiBold)
            }
        }
        return
    }

    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .softScrollEdges(listState),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomClearance),
    ) {
        item(key = "cloud_tabs") {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        item {
                            XmlyFilterPill(
                                label = "订阅",
                                selected = cloud.tab == XmlyCloudTab.SUBSCRIPTIONS,
                                onClick = { onSelectTab(XmlyCloudTab.SUBSCRIPTIONS) },
                            )
                        }
                        item {
                            XmlyFilterPill(
                                label = "追更",
                                selected = cloud.tab == XmlyCloudTab.UPDATES,
                                onClick = { onSelectTab(XmlyCloudTab.UPDATES) },
                            )
                        }
                        item {
                            XmlyFilterPill(
                                label = "收藏",
                                selected = cloud.tab == XmlyCloudTab.FAVORITES,
                                onClick = { onSelectTab(XmlyCloudTab.FAVORITES) },
                            )
                        }
                        item {
                            XmlyFilterPill(
                                label = "云历史",
                                selected = cloud.tab == XmlyCloudTab.HISTORY,
                                onClick = { onSelectTab(XmlyCloudTab.HISTORY) },
                            )
                        }
                    }
                    TextButton(
                        onClick = onRefresh,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) {
                        Text(
                            "刷新",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (signedInQuota != null) {
                    Text(
                        text = "UID $signedInUid · 剩余听时 $signedInQuota",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        val currentListEmpty = when (cloud.tab) {
            XmlyCloudTab.SUBSCRIPTIONS -> cloud.subscriptions.isEmpty()
            XmlyCloudTab.UPDATES -> cloud.updates.isEmpty()
            XmlyCloudTab.FAVORITES -> cloud.favorites.isEmpty()
            XmlyCloudTab.HISTORY -> cloud.history.isEmpty()
        }
        when {
            cloud.loading && currentListEmpty -> {
                item(key = "cloud_loading") {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            cloud.error != null && currentListEmpty -> {
                item(key = "cloud_error") {
                    XmlyErrorCard(message = cloud.error, onRetry = onRefresh)
                }
            }
            else -> when (cloud.tab) {
                XmlyCloudTab.SUBSCRIPTIONS -> {
                    if (cloud.subscriptions.isEmpty()) {
                        item { XmlyEmptyBox("还没有订阅的喜马拉雅专辑") }
                    } else {
                        itemsIndexed(cloud.subscriptions, key = { _, it -> it.album.id }) { idx, item ->
                            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                                if (idx > 0) TxMediaHairlineDivider(startIndent = 72.dp, endIndent = 0.dp)
                                XmlySubscribedAlbumRow(
                                    item = item,
                                    onClick = { onOpenAlbum(item.album) },
                                    onUnsubscribe = { onUnsubscribe(item.album.id) },
                                )
                            }
                        }
                        if (cloud.subscriptionsHasMore) {
                            item { XmlyLoadMoreFooter(cloud.loadingMore, onLoadMore) }
                        }
                    }
                }
                XmlyCloudTab.UPDATES -> {
                    if (cloud.updates.isEmpty()) {
                        item { XmlyEmptyBox("暂无新的订阅追更动态") }
                    } else {
                        itemsIndexed(cloud.updates, key = { _, it -> it.track.id }) { idx, item ->
                            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                                if (idx > 0) TxMediaHairlineDivider(startIndent = 64.dp, endIndent = 0.dp)
                                XmlyUpdatedTrackRow(
                                    item = item,
                                    onPlay = {
                                        if (item.track.albumId.isNotBlank()) onPlayTrack(item.track.albumId, item.track.id)
                                    },
                                    onOpenAlbum = {
                                        if (item.track.albumId.isNotBlank()) onOpenAlbumById(item.track.albumId)
                                    },
                                )
                            }
                        }
                        if (cloud.updatesHasMore) {
                            item { XmlyLoadMoreFooter(cloud.loadingMore, onLoadMore) }
                        }
                    }
                }
                XmlyCloudTab.FAVORITES -> {
                    if (cloud.favorites.isEmpty()) {
                        item { XmlyEmptyBox("还没有收藏的声音单集") }
                    } else {
                        itemsIndexed(cloud.favorites, key = { _, it -> it.id }) { idx, track ->
                            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                                if (idx > 0) TxMediaHairlineDivider(startIndent = 62.dp, endIndent = 0.dp)
                                XmlyTrackCardRow(
                                    track = track,
                                    onPlay = {
                                        if (track.albumId.isNotBlank()) onPlayTrack(track.albumId, track.id)
                                    },
                                    trailingAction = {
                                        IconButton(onClick = { onUnfavorite(track) }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Favorite,
                                                contentDescription = "取消收藏",
                                                tint = TxHeartRed,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    },
                                )
                            }
                        }
                        if (cloud.favoritesHasMore) {
                            item { XmlyLoadMoreFooter(cloud.loadingMore, onLoadMore) }
                        }
                    }
                }
                XmlyCloudTab.HISTORY -> {
                    if (cloud.history.isEmpty()) {
                        item { XmlyEmptyBox("暂无云端收听历史") }
                    } else {
                        itemsIndexed(cloud.history, key = { _, it -> it.trackId }) { idx, item ->
                            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                                if (idx > 0) TxMediaHairlineDivider(startIndent = 66.dp, endIndent = 0.dp)
                                XmlyCloudHistoryRow(
                                    item = item,
                                    onPlay = { onPlayTrack(item.albumId, item.trackId) },
                                    onOpenAlbum = { onOpenAlbumById(item.albumId) },
                                )
                            }
                        }
                        if (cloud.historyNextPage != null) {
                            item { XmlyLoadMoreFooter(cloud.loadingMore, onLoadMore) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun XimalayaSearchResultsView(
    state: XimalayaCatalogUiState,
    bottomClearance: Dp,
    onSelectTab: (XmlySearchTab) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onOpenAnchor: (AnchorProfile) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            XmlyBareTab(
                label = "专辑",
                selected = state.searchTab == XmlySearchTab.ALBUMS,
                onClick = { onSelectTab(XmlySearchTab.ALBUMS) },
            )
            XmlyBareTab(
                label = "声音",
                selected = state.searchTab == XmlySearchTab.TRACKS,
                onClick = { onSelectTab(XmlySearchTab.TRACKS) },
            )
            XmlyBareTab(
                label = "主播",
                selected = state.searchTab == XmlySearchTab.ANCHORS,
                onClick = { onSelectTab(XmlySearchTab.ANCHORS) },
            )
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        val listState = rememberLazyListState()
        when {
            state.searchError != null -> XmlyErrorCard(message = state.searchError, onRetry = onRetry)
            !state.searchLoading && state.searchTab == XmlySearchTab.ALBUMS && state.searchAlbums.isEmpty() ->
                XmlyEmptyBox("未找到与「${state.searchQuery}」相关的专辑")
            !state.searchLoading && state.searchTab == XmlySearchTab.TRACKS && state.searchTracks.isEmpty() ->
                XmlyEmptyBox("未找到与「${state.searchQuery}」相关的声音")
            !state.searchLoading && state.searchTab == XmlySearchTab.ANCHORS && state.searchAnchors.isEmpty() ->
                XmlyEmptyBox("未找到与「${state.searchQuery}」相关的主播")
            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .softScrollEdges(listState),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = bottomClearance),
            ) {
                when (state.searchTab) {
                    XmlySearchTab.ALBUMS -> {
                        itemsIndexed(state.searchAlbums, key = { _, it -> it.id }) { idx, album ->
                            if (idx > 0) TxMediaHairlineDivider(startIndent = 78.dp, endIndent = 0.dp)
                            XmlyAlbumListRow(album = album, stats = null, onClick = { onOpenAlbum(album) })
                        }
                        if (state.searchHasMoreAlbums) {
                            item { XmlyLoadMoreFooter(state.searchLoadingMore, onLoadMore) }
                        }
                    }
                    XmlySearchTab.TRACKS -> {
                        itemsIndexed(state.searchTracks, key = { _, it -> it.id }) { idx, track ->
                            if (idx > 0) TxMediaHairlineDivider(startIndent = 62.dp, endIndent = 0.dp)
                            XmlyTrackCardRow(track = track, onPlay = { onPlayTrack(track) })
                        }
                        if (state.searchHasMoreTracks) {
                            item { XmlyLoadMoreFooter(state.searchLoadingMore, onLoadMore) }
                        }
                    }
                    XmlySearchTab.ANCHORS -> {
                        itemsIndexed(state.searchAnchors, key = { _, it -> it.uid }) { idx, anchor ->
                            if (idx > 0) TxMediaHairlineDivider(startIndent = 60.dp, endIndent = 0.dp)
                            XmlyAnchorListRow(anchor = anchor, onClick = { onOpenAnchor(anchor) })
                        }
                        if (state.searchHasMoreAnchors) {
                            item { XmlyLoadMoreFooter(state.searchLoadingMore, onLoadMore) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun XimalayaAlbumPage(
    state: XmlyAlbumUiState,
    signedIn: Boolean,
    onBack: () -> Unit,
    onToggleSubscribe: () -> Unit,
    onToggleSort: () -> Unit,
    onToggleFreeOnly: () -> Unit,
    onEpisodeQueryChange: (String) -> Unit,
    onEpisodeSearchSubmit: () -> Unit,
    onLoadMore: () -> Unit,
    onLoadReplies: (String) -> Unit,
    onRetry: () -> Unit,
    onRetryEpisodes: () -> Unit,
    onOpenAccount: () -> Unit,
    onNotify: (String) -> Unit,
    onOpenAnchor: (String) -> Unit,
    onOpenSimilarAlbum: (Album) -> Unit,
    onOpenShelfBook: (Long) -> Unit,
    onAddToShelf: () -> Unit,
    onPlayTrack: (Track) -> Unit,
) {
    val detail = state.detail
    val album = detail?.album ?: state.previewAlbum
    val bottomClearance = rememberBottomBarClearance(24.dp)
    val dark = LocalAppDarkTheme.current
    val listState = rememberLazyListState()
    var introExpanded by remember(state.albumId) { mutableStateOf(false) }

    val displayedTracks = remember(state.tracks, state.searchResults, state.freeOnly) {
        val base = state.searchResults ?: state.tracks
        if (state.freeOnly) base.filter { it.paid != true } else base
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
            }
            Text(
                text = album?.title?.ifBlank { "专辑详情" } ?: "专辑详情",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (signedIn) {
                val isSub = state.subscribed == true
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !state.subscribing, onClick = onToggleSubscribe)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (isSub) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsNone,
                        contentDescription = null,
                        tint = if (isSub) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (isSub) "已订阅" else "订阅",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSub) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSub) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.loading && detail == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        if (state.error != null && detail == null) {
            XmlyErrorCard(message = state.error, onRetry = onRetry)
            return
        }
        if (album == null) return

        val coverAccent = rememberCoverAccent(album.coverUrl)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .softScrollEdges(listState),
            contentPadding = PaddingValues(bottom = bottomClearance),
        ) {
            // V4.5 Editorial Centered 188dp 1:1 Hero with Whisper-Soft Cover Wash
            item(key = "album_header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to coverAccent.copy(alpha = if (dark) 0.15f else 0.08f),
                                0.52f to coverAccent.copy(alpha = if (dark) 0.045f else 0.022f),
                                1f to Color.Transparent,
                            ),
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier.shadow(
                                elevation = if (dark) 0.dp else 14.dp,
                                shape = bookCoverShape(CoverCorner.Detail),
                                ambientColor = coverAccent.copy(alpha = 0.28f),
                                spotColor = coverAccent.copy(alpha = 0.34f),
                            ),
                        ) {
                            BookCover(
                                coverPath = album.coverUrl,
                                title = album.title,
                                size = 188.dp,
                                ratio = COVER_RATIO_AUDIO,
                                corner = CoverCorner.Detail,
                                framed = true,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = album.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 20.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                        if (album.artist.isNotBlank()) {
                            Spacer(Modifier.height(5.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = !album.anchorUid.isNullOrBlank()) {
                                        album.anchorUid?.let(onOpenAnchor)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = album.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (detail?.anchorVerified == true) {
                                    Icon(
                                        imageVector = Icons.Outlined.Verified,
                                        contentDescription = "认证主播",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }

                        val metaLine = buildList {
                            formatPlayCount(detail?.stats?.playCount)?.let(::add)
                            val totalText = if (state.totalTracks > 0) "共 ${state.totalTracks} 集" else "共 ${album.trackCount} 集"
                            add(totalText)
                            if (detail != null) add(if (detail.stats.finished) "已完结" else "连载中")
                            state.reviewScore?.albumScore?.let { score ->
                                add(String.format(Locale.ROOT, "%.1f 分", score))
                            }
                            if (detail?.paid == true) add(if (signedIn) "听时/VIP" else "含付费集")
                        }.joinToString(" · ")
                        if (metaLine.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.height(18.dp))
                        // Twin single-line studio ink + mist CTA row (aligned with BookDetailScreen)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val firstPlayable = state.tracks.firstOrNull { signedIn || it.paid != true }
                            val needsLoginToListen = !signedIn && firstPlayable == null && state.tracks.isNotEmpty()
                            Button(
                                onClick = {
                                    when {
                                        firstPlayable != null -> onPlayTrack(firstPlayable)
                                        needsLoginToListen -> {
                                            onNotify("该专辑为付费/听时内容，请先登录喜马拉雅账号")
                                            onOpenAccount()
                                        }
                                        else -> onAddToShelf()
                                    }
                                },
                                enabled = !state.importing && state.tracks.isNotEmpty(),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.onBackground,
                                    contentColor = MaterialTheme.colorScheme.background,
                                ),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                modifier = Modifier.weight(1f).height(44.dp),
                            ) {
                                if (state.importing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.background,
                                    )
                                } else {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = when {
                                        state.importing -> "导入中…"
                                        needsLoginToListen -> "登录后收听"
                                        else -> "立即收听"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                            if (state.existingBookId != null) {
                                Surface(
                                    onClick = { onOpenShelfBook(state.existingBookId) },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    contentColor = MaterialTheme.colorScheme.onBackground,
                                    border = androidx.compose.foundation.BorderStroke(
                                        0.6.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                    ),
                                    modifier = Modifier.weight(1f).height(44.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(Icons.Outlined.BookmarkAdded, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "在听中打开",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    onClick = onAddToShelf,
                                    enabled = !state.importing,
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    contentColor = MaterialTheme.colorScheme.onBackground,
                                    border = androidx.compose.foundation.BorderStroke(
                                        0.6.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                    ),
                                    modifier = Modifier.weight(1f).height(44.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(Icons.Outlined.LibraryAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "加入在听",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        // Rich intro or plain intro (open borderless editorial typography)
                        val introBody = state.richIntroText?.takeIf { it.isNotBlank() } ?: album.intro
                        if (introBody.isNotBlank()) {
                            Spacer(Modifier.height(14.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { introExpanded = !introExpanded }
                                    .padding(vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = introBody,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = if (introExpanded) 40 else 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (introBody.length > 90) {
                                    Text(
                                        text = if (introExpanded) "收起简介" else "展开简介",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                            }
                        }

                        val tags = detail?.tags.orEmpty()
                        if (tags.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = tags.take(6).joinToString("  ·  ") { "#$it" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                TxSectionBand()
            }

            // Episodes Toolbar
            item(key = "episodes_toolbar") {
                Column(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "章节列表",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.25).sp,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f),
                        )
                        XmlyFilterPill(
                            label = if (state.ascending) "正序" else "倒序",
                            selected = false,
                            onClick = onToggleSort,
                            leadingIcon = Icons.Rounded.SwapVert,
                        )
                        XmlyFilterPill(
                            label = "仅看免费",
                            selected = state.freeOnly,
                            onClick = onToggleFreeOnly,
                        )
                    }
                    TxSearchField(
                        value = state.episodeQuery,
                        onValueChange = onEpisodeQueryChange,
                        placeholder = "在专辑内搜索集数或标题",
                        onClear = { onEpisodeQueryChange("") },
                        onSearch = onEpisodeSearchSubmit,
                        searchEnabled = state.episodeQuery.isNotBlank() && !state.searchingEpisodes,
                        clearContentDescription = "清空",
                        searchContentDescription = "搜集数",
                        shape = RoundedCornerShape(10.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.searchingEpisodes || state.loading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }

            if (state.error != null && displayedTracks.isEmpty() && !state.loading && !state.searchingEpisodes) {
                item(key = "episodes_error") {
                    XmlyErrorCard(message = state.error, onRetry = onRetryEpisodes)
                }
            } else if (displayedTracks.isEmpty() && !state.loading && !state.searchingEpisodes) {
                item(key = "episodes_empty") {
                    XmlyEmptyBox(
                        if (state.searchResults != null) "未在专辑内找到匹配章节"
                        else if (state.freeOnly) "当前页暂无公开免费章节"
                        else "暂无章节数据",
                    )
                }
            } else {
                itemsIndexed(displayedTracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        if (idx > 0) TxMediaHairlineDivider(startIndent = 40.dp, endIndent = 0.dp)
                        XmlyEpisodeRow(
                            track = track,
                            signedIn = signedIn,
                            index = idx,
                            total = displayedTracks.size,
                            onClick = { onPlayTrack(track) },
                        )
                    }
                }
                if (state.searchResults == null && state.hasMoreTracks) {
                    item(key = "episodes_more") {
                        XmlyLoadMoreFooter(loading = state.loadingMore, onLoadMore = onLoadMore)
                    }
                }
            }

            // Anchor other albums
            if (state.anchorOtherAlbums.isNotEmpty()) {
                item(key = "anchor_other_albums") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        TxSectionBand(modifier = Modifier.padding(top = 8.dp))
                        XmlyAlbumSectionBlock(
                            section = AlbumSection(title = "主播的其他作品", albums = state.anchorOtherAlbums),
                            onOpenAlbum = onOpenSimilarAlbum,
                        )
                    }
                }
            }

            // Similar albums
            if (state.similarAlbums.isNotEmpty()) {
                item(key = "similar_albums") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        TxSectionBand(modifier = Modifier.padding(top = 12.dp))
                        XmlyAlbumSectionBlock(
                            section = AlbumSection(title = "听友还喜欢", albums = state.similarAlbums),
                            onOpenAlbum = onOpenSimilarAlbum,
                        )
                    }
                }
            }

            // Reviews & expandable replies
            if (state.reviews.isNotEmpty()) {
                item(key = "reviews_header") {
                    Column {
                        TxSectionBand(modifier = Modifier.padding(top = 12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "听友评价",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.25).sp,
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f),
                            )
                            state.reviewScore?.let { sc ->
                                val summary = buildList {
                                    sc.albumScore?.let { add(String.format(Locale.ROOT, "%.1f 分", it)) }
                                    sc.recommendation.takeIf { it.isNotBlank() }?.let(::add)
                                    sc.commentCount?.takeIf { it > 0 }?.let { add("$it 条") }
                                }.joinToString(" · ")
                                if (summary.isNotBlank()) {
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                itemsIndexed(state.reviews.take(10), key = { _, it -> it.id }) { idx, review ->
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        if (idx > 0) TxMediaHairlineDivider(startIndent = 0.dp, endIndent = 0.dp)
                        XmlyReviewCard(
                            review = review,
                            replies = state.expandedReplies[review.id],
                            loadingReplies = review.id in state.loadingRepliesIds,
                            onToggleReplies = { onLoadReplies(review.id) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun XimalayaAnchorPage(
    state: XmlyAnchorUiState,
    signedIn: Boolean,
    onBack: () -> Unit,
    onSelectTab: (XmlyAnchorTab) -> Unit,
    onToggleFollow: () -> Unit,
    onAlbumQueryChange: (String) -> Unit,
    onAlbumSearchSubmit: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onOpenFollowing: (AnchorProfile) -> Unit,
    onLoadMoreAlbums: () -> Unit,
    onLoadMoreTracks: () -> Unit,
    onLoadMoreFollowings: () -> Unit,
    onRetry: () -> Unit,
) {
    val profile = state.profile
    val bottomClearance = rememberBottomBarClearance(24.dp)
    val listState = rememberLazyListState()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
            }
            Text(
                text = profile?.nickname ?: "主播主页",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (signedIn) {
                val followed = state.following == true
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !state.togglingFollow, onClick = onToggleFollow)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Outlined.PersonAdd,
                        contentDescription = null,
                        tint = if (followed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (followed) "已关注" else "关注",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (followed) FontWeight.Medium else FontWeight.SemiBold,
                        color = if (followed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }

        if (state.loading && profile == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        if (state.error != null && profile == null) {
            XmlyErrorCard(message = state.error, onRetry = onRetry)
            return
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .softScrollEdges(listState),
            contentPadding = PaddingValues(top = 6.dp, bottom = bottomClearance),
        ) {
            if (profile != null) {
                item(key = "anchor_hero") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.size(56.dp),
                            ) {
                                if (profile.avatarUrl != null) {
                                    AsyncImage(
                                        model = profile.avatarUrl,
                                        contentDescription = profile.nickname,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.clip(CircleShape),
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.Person, contentDescription = null)
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = profile.nickname,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.25).sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                    if (profile.verified) {
                                        Icon(
                                            imageVector = Icons.Outlined.Verified,
                                            contentDescription = "认证主播",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                                if (profile.verification.isNotBlank()) {
                                    Text(
                                        text = profile.verification,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val stats = buildList {
                                    profile.fans?.let { add("${formatCompactNumber(it.toLong())} 粉丝") }
                                    profile.albums?.let { add("$it 专辑") }
                                    profile.tracks?.let { add("$it 声音") }
                                }.joinToString(" · ")
                                if (stats.isNotBlank()) {
                                    Text(
                                        text = stats,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        if (profile.intro.isNotBlank()) {
                            Text(
                                text = profile.intro,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    TxSectionBand()
                }
            }

            item(key = "anchor_tabs") {
                Column {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        XmlyBareTab(label = "专辑", selected = state.tab == XmlyAnchorTab.ALBUMS, onClick = { onSelectTab(XmlyAnchorTab.ALBUMS) })
                        XmlyBareTab(label = "声音", selected = state.tab == XmlyAnchorTab.TRACKS, onClick = { onSelectTab(XmlyAnchorTab.TRACKS) })
                        XmlyBareTab(label = "关注", selected = state.tab == XmlyAnchorTab.FOLLOWINGS, onClick = { onSelectTab(XmlyAnchorTab.FOLLOWINGS) })
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            when (state.tab) {
                XmlyAnchorTab.ALBUMS -> {
                    item(key = "anchor_album_search") {
                        TxSearchField(
                            value = state.albumQuery,
                            onValueChange = onAlbumQueryChange,
                            placeholder = "搜索该主播的专辑",
                            onClear = { onAlbumQueryChange("") },
                            onSearch = onAlbumSearchSubmit,
                            searchEnabled = state.albumQuery.isNotBlank() && !state.searchingAlbums,
                            clearContentDescription = "清空",
                            searchContentDescription = "搜索",
                            shape = RoundedCornerShape(10.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                    val list = state.albumSearchResults ?: state.albums
                    if (list.isEmpty() && !state.loading && !state.searchingAlbums) {
                        item { XmlyEmptyBox("暂无专辑作品") }
                    } else {
                        itemsIndexed(list, key = { _, it -> it.album.id }) { idx, item ->
                            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                                if (idx > 0) TxMediaHairlineDivider(startIndent = 78.dp, endIndent = 0.dp)
                                XmlyAlbumListRow(
                                    album = item.album,
                                    stats = item.playCount?.let { AlbumStats(playCount = it) },
                                    onClick = { onOpenAlbum(item.album) },
                                )
                            }
                        }
                        if (state.albumSearchResults == null && state.albumsHasMore) {
                            item { XmlyLoadMoreFooter(state.loadingMore, onLoadMoreAlbums) }
                        }
                    }
                }
                XmlyAnchorTab.TRACKS -> {
                    if (state.tracks.isEmpty() && !state.loadingMore) {
                        item { XmlyEmptyBox("暂无声音单集") }
                    } else {
                        itemsIndexed(state.tracks, key = { _, it -> it.id }) { idx, track ->
                            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                                if (idx > 0) TxMediaHairlineDivider(startIndent = 62.dp, endIndent = 0.dp)
                                XmlyTrackCardRow(track = track, onPlay = { onPlayTrack(track) })
                            }
                        }
                        if (state.tracksHasMore) {
                            item { XmlyLoadMoreFooter(state.loadingMore, onLoadMoreTracks) }
                        }
                    }
                }
                XmlyAnchorTab.FOLLOWINGS -> {
                    if (state.followings.isEmpty() && !state.loadingMore) {
                        item { XmlyEmptyBox("暂无公开关注列表") }
                    } else {
                        itemsIndexed(state.followings, key = { _, it -> it.uid }) { idx, other ->
                            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                                if (idx > 0) TxMediaHairlineDivider(startIndent = 60.dp, endIndent = 0.dp)
                                XmlyAnchorListRow(anchor = other, onClick = { onOpenFollowing(other) })
                            }
                        }
                        if (state.followingsHasMore) {
                            item { XmlyLoadMoreFooter(state.loadingMore, onLoadMoreFollowings) }
                        }
                    }
                }
            }
        }
    }
}

// ---- V4.5 Open Editorial Rows & Bare Typographic Tabs ------------------------------------------

@Composable
private fun XmlyRankedAlbumRow(
    rank: Int,
    album: Album,
    stats: AlbumStats?,
    onClick: () -> Unit,
) {
    val rankColor = when (rank) {
        1 -> Color(0xFFE0872F)
        2 -> MaterialTheme.colorScheme.primary
        3 -> Color(0xFF8C735B)
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
    }
    val playText = formatPlayCount(stats?.playCount)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 15.sp,
                fontFeatureSettings = "tnum",
                fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = rankColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp),
        )
        BookCover(
            coverPath = album.coverUrl,
            title = album.title,
            size = 54.dp,
            ratio = COVER_RATIO_AUDIO,
            corner = 10.dp,
            framed = true,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (album.artist.isNotBlank()) add(album.artist)
                if (album.artist.isBlank() && album.trackCount > 0) add("${album.trackCount} 集")
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!playText.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = com.tingxia.app.ui.components.AppIcons.Headphones,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = playText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun XmlyAlbumListRow(
    album: Album,
    stats: AlbumStats?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            coverPath = album.coverUrl,
            title = album.title,
            size = 64.dp,
            ratio = COVER_RATIO_AUDIO,
            corner = CoverCorner.Grid,
            framed = true,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (album.intro.isNotBlank()) {
                Text(
                    text = album.intro,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val meta = buildList {
                if (album.artist.isNotBlank()) add(album.artist)
                if (album.trackCount > 0) add("${album.trackCount} 集")
                formatPlayCount(stats?.playCount)?.let(::add)
                if (stats?.finished == true) add("已完结")
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun XmlyTrackCardRow(
    track: Track,
    onPlay: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BookCover(
            coverPath = track.coverUrl,
            title = track.title,
            size = 50.dp,
            ratio = COVER_RATIO_AUDIO,
            corner = 8.dp,
            framed = true,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (track.albumTitle.isNotBlank()) add(track.albumTitle)
                if (track.artist.isNotBlank()) add(track.artist)
                val ms = (track.durationSeconds * 1_000.0).toLong()
                if (ms > 0L) add(formatDuration(ms))
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingAction != null) {
            trailingAction()
        } else {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "播放",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun XmlySubscribedAlbumRow(
    item: SubscribedAlbum,
    onClick: () -> Unit,
    onUnsubscribe: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BookCover(
            coverPath = item.album.coverUrl,
            title = item.album.title,
            size = 60.dp,
            ratio = COVER_RATIO_AUDIO,
            corner = CoverCorner.Grid,
            framed = true,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.album.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.unreadCount > 0L) {
                    Text(
                        text = "+${item.unreadCount}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            if (item.latestTitle.isNotBlank()) {
                Text(
                    text = "最新：${item.latestTitle}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.album.artist.isNotBlank()) {
                Text(
                    text = item.album.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
                    maxLines = 1,
                )
            }
        }
        TextButton(
            onClick = onUnsubscribe,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        ) {
            Text(
                "退订",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun XmlyUpdatedTrackRow(
    item: UpdatedTrack,
    onPlay: () -> Unit,
    onOpenAlbum: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BookCover(
            coverPath = item.track.coverUrl,
            title = item.track.title,
            size = 52.dp,
            ratio = COVER_RATIO_AUDIO,
            corner = 8.dp,
            framed = true,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (item.track.albumTitle.isNotBlank()) add(item.track.albumTitle)
                if (item.publishedAtMillis > 0L) add(formatShortDate(item.publishedAtMillis))
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TextButton(
            onClick = onOpenAlbum,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        ) {
            Text(
                "专辑",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun XmlyCloudHistoryRow(
    item: CloudListen,
    onPlay: () -> Unit,
    onOpenAlbum: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BookCover(
            coverPath = item.coverUrl,
            title = item.albumTitle,
            size = 54.dp,
            ratio = COVER_RATIO_AUDIO,
            corner = 8.dp,
            framed = true,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.trackTitle.ifBlank { item.albumTitle },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.albumTitle.isNotBlank()) {
                Text(
                    text = item.albumTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val posLabel = buildString {
                append("已听 ")
                append(formatDuration(item.progress.positionMs))
                if (item.durationSeconds > 0L) {
                    append(" / ")
                    append(formatDuration(item.durationSeconds * 1_000L))
                }
            }
            Text(
                text = posLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onOpenAlbum,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        ) {
            Text(
                "专辑",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun XmlyAnchorListRow(
    anchor: AnchorProfile,
    rank: Int? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (rank != null) {
            Text(
                text = rank.toString().padStart(2, '0'),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (rank <= 3) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp),
            )
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.size(48.dp),
        ) {
            if (anchor.avatarUrl != null) {
                AsyncImage(
                    model = anchor.avatarUrl,
                    contentDescription = anchor.nickname,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.clip(CircleShape),
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Person, contentDescription = null)
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = anchor.nickname,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (anchor.verified) {
                    Icon(
                        imageVector = Icons.Outlined.Verified,
                        contentDescription = "认证主播",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            val stats = buildList {
                anchor.fans?.let { add("${formatCompactNumber(it.toLong())} 粉丝") }
                anchor.albums?.let { add("$it 专辑") }
            }.joinToString(" · ")
            if (stats.isNotBlank()) {
                Text(
                    text = stats,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun XmlyEpisodeRow(
    track: Track,
    signedIn: Boolean,
    index: Int,
    @Suppress("UNUSED_PARAMETER") total: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPaid = track.paid == true
    val isAuthorized = track.authorized == true
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = (track.officialPosition ?: track.orderNo ?: (index + 1)).toString().padStart(2, '0'),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
            modifier = Modifier.width(28.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                val durMs = (track.durationSeconds * 1_000.0).toLong()
                if (durMs > 0L) add(formatDuration(durMs))
                formatPlayCount(track.playCount)?.let(::add)
                if (isPaid && isAuthorized) add("已购/VIP")
                else if (isPaid && signedIn) add("听时")
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (isPaid && !isAuthorized && !signedIn) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = "需登录",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "播放",
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun XmlyReviewCard(
    review: AlbumReview,
    replies: List<AlbumReply>?,
    loadingReplies: Boolean,
    onToggleReplies: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = review.author.ifBlank { "听友" },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (review.highQuality) {
                Text(
                    text = "精选",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            review.likes?.takeIf { it > 0 }?.let {
                Text(
                    text = "赞 $it",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = review.content,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (review.replyCount > 0) {
            Text(
                text = when {
                    loadingReplies -> "加载回复中…"
                    replies != null -> "收起回复"
                    else -> "查看 ${review.replyCount} 条回复"
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onToggleReplies)
                    .padding(vertical = 2.dp),
            )
            if (replies != null && replies.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    replies.take(8).forEach { reply ->
                        val prefix = if (reply.parentNickname.isNotBlank()) {
                            "${reply.author} 回复 ${reply.parentNickname}："
                        } else {
                            "${reply.author}："
                        }
                        Text(
                            text = prefix + reply.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** V4.5 Bare editorial section tab (bold ink active vs muted secondary, zero pill or underline clutter). */
@Composable
private fun XmlyBareTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
        },
        animationSpec = tween(150),
        label = "xmlyTabFg",
    )
    Column(
        modifier = Modifier
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(top = 4.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .size(width = 20.dp, height = 3.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
        )
    }
}

/** V4.5 Bare typographic filter selector (zero grey capsule box, zero border stroke). */
@Composable
private fun XmlyFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
        },
        animationSpec = tween(150),
        label = "xmlyFilterFg",
    )
    Row(
        modifier = Modifier
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun XmlyErrorCard(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry) {
            Text(
                "重试",
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Composable
private fun XmlyEmptyBox(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun XmlyLoadMoreFooter(loading: Boolean, onLoadMore: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        } else {
            TextButton(onClick = onLoadMore) { Text("加载更多") }
        }
    }
}

private fun formatPlayCount(count: Long?): String? {
    if (count == null || count <= 0L) return null
    return "${formatCompactNumber(count)} 播放"
}

private fun formatCompactNumber(value: Long): String = when {
    value >= 100_000_000L -> String.format(Locale.ROOT, "%.1f 亿", value / 100_000_000.0)
    value >= 10_000L -> String.format(Locale.ROOT, "%.1f 万", value / 10_000.0)
    else -> value.toString()
}

private fun formatShortDate(millis: Long): String = runCatching {
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}.getOrDefault("")
