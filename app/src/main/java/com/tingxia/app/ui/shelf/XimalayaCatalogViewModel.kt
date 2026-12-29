package com.tingxia.app.ui.shelf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.data.repo.BookRepository
import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.ximalaya.XimalayaErrorMapper
import com.tingxia.app.ximalaya.XimalayaSessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.marckuku.listentime.core.account.AccountsState
import io.github.marckuku.listentime.core.model.Album
import io.github.marckuku.listentime.core.model.AlbumDetail
import io.github.marckuku.listentime.core.model.AlbumReply
import io.github.marckuku.listentime.core.model.AlbumReview
import io.github.marckuku.listentime.core.model.AlbumScore
import io.github.marckuku.listentime.core.model.AlbumSection
import io.github.marckuku.listentime.core.model.AlbumStats
import io.github.marckuku.listentime.core.model.AnchorAlbum
import io.github.marckuku.listentime.core.model.AnchorProfile
import io.github.marckuku.listentime.core.model.BrowseCategory
import io.github.marckuku.listentime.core.model.CategoryChannel
import io.github.marckuku.listentime.core.model.CategoryChannelInfo
import io.github.marckuku.listentime.core.model.CategoryGroup
import io.github.marckuku.listentime.core.model.HomeChannel
import io.github.marckuku.listentime.core.model.HomeTab
import io.github.marckuku.listentime.core.model.HotWord
import io.github.marckuku.listentime.core.model.RankBlock
import io.github.marckuku.listentime.core.model.RankCategory
import io.github.marckuku.listentime.core.model.SearchKind
import io.github.marckuku.listentime.core.model.Track
import io.github.marckuku.listentime.core.protocol.AlbumEpisodePageSize
import io.github.marckuku.listentime.core.protocol.CloudListen
import io.github.marckuku.listentime.core.protocol.SubscribedAlbum
import io.github.marckuku.listentime.core.protocol.UpdatedTrack
import io.github.marckuku.listentime.core.protocol.XmlyHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

enum class XmlyDiscoverTab { FEATURED, RANKING, CATEGORIES, CLOUD }
enum class XmlySearchTab { ALBUMS, TRACKS, ANCHORS }
enum class XmlyCloudTab { SUBSCRIPTIONS, UPDATES, FAVORITES, HISTORY }
enum class XmlyAnchorTab { ALBUMS, TRACKS, FOLLOWINGS }

data class XmlyAlbumUiState(
    val albumId: String,
    val previewAlbum: Album? = null,
    val detail: AlbumDetail? = null,
    val richIntroText: String? = null,
    val tracks: List<Track> = emptyList(),
    val totalTracks: Int = 0,
    val loadedPage: Int = 0,
    val hasMoreTracks: Boolean = false,
    val ascending: Boolean = true,
    val freeOnly: Boolean = false,
    val episodeQuery: String = "",
    val searchResults: List<Track>? = null,
    val searchingEpisodes: Boolean = false,
    val similarAlbums: List<Album> = emptyList(),
    val anchorOtherAlbums: List<Album> = emptyList(),
    val reviews: List<AlbumReview> = emptyList(),
    val reviewScore: AlbumScore? = null,
    val reviewsPage: Int = 1,
    val reviewsHasMore: Boolean = false,
    val reviewsNewest: Boolean = false,
    val expandedReplies: Map<String, List<AlbumReply>> = emptyMap(),
    val loadingRepliesIds: Set<String> = emptySet(),
    val subscribed: Boolean? = null,
    val subscribing: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val importing: Boolean = false,
    val existingBookId: Long? = null,
    val error: String? = null,
)

data class XmlyAnchorUiState(
    val uid: String,
    val profile: AnchorProfile? = null,
    val tab: XmlyAnchorTab = XmlyAnchorTab.ALBUMS,
    val following: Boolean? = null,
    val togglingFollow: Boolean = false,
    val albumQuery: String = "",
    val albumSearchResults: List<AnchorAlbum>? = null,
    val searchingAlbums: Boolean = false,
    val albums: List<AnchorAlbum> = emptyList(),
    val albumsPage: Int = 0,
    val albumsHasMore: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val tracksPage: Int = 0,
    val tracksHasMore: Boolean = false,
    val followings: List<AnchorProfile> = emptyList(),
    val followingsPage: Int = 0,
    val followingsHasMore: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
)

data class XmlyCloudUiState(
    val tab: XmlyCloudTab = XmlyCloudTab.SUBSCRIPTIONS,
    val subscriptions: List<SubscribedAlbum> = emptyList(),
    val subscriptionsPage: Int = 0,
    val subscriptionsHasMore: Boolean = false,
    val updates: List<UpdatedTrack> = emptyList(),
    val updatesNextBefore: Long? = null,
    val updatesHasMore: Boolean = false,
    val favorites: List<Track> = emptyList(),
    val favoritesPage: Int = 0,
    val favoritesHasMore: Boolean = false,
    val history: List<CloudListen> = emptyList(),
    val historyNextPage: Int? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
)

data class XimalayaCatalogUiState(
    val discoverTab: XmlyDiscoverTab = XmlyDiscoverTab.FEATURED,
    val hotWords: List<HotWord> = emptyList(),

    // Featured (XmlyHome)
    val channels: List<HomeChannel> = emptyList(),
    val selectedChannelId: Int? = null,
    val homeTabs: List<HomeTab> = emptyList(),
    val selectedHomeTabId: Int? = null,
    val featuredSections: List<AlbumSection> = emptyList(),
    val featuredLoading: Boolean = false,
    val featuredError: String? = null,

    // Rankings (XmlyDiscovery.rankTabs + rankElements, fallback XmlyBrowse.hotRanking)
    val rankCategories: List<RankCategory> = emptyList(),
    val selectedRankCategoryId: Int? = null,
    val selectedRankingId: Int? = null,
    val rankBlocks: List<RankBlock> = emptyList(),
    val fallbackHotSection: AlbumSection? = null,
    val rankingLoading: Boolean = false,
    val rankingError: String? = null,

    // Multi-dimensional Categories (XmlyDiscovery, fallback XmlyBrowse)
    val categoryGroups: List<CategoryGroup> = emptyList(),
    val selectedGroupId: Int? = null,
    val selectedChannel: CategoryChannel? = null,
    val channelInfo: CategoryChannelInfo? = null,
    val metadataSelections: Map<Int, Int> = emptyMap(),
    val legacyCategories: List<BrowseCategory> = emptyList(),
    val selectedLegacyCategoryId: Int = 0,
    val categorySort: Int = 1,
    val categoryAlbums: List<Album> = emptyList(),
    val categoryStats: Map<String, AlbumStats> = emptyMap(),
    val categoryPage: Int = 0,
    val categoryHasMore: Boolean = false,
    val categoryLoading: Boolean = false,
    val categoryLoadingMore: Boolean = false,
    val categoryError: String? = null,

    // Cloud Library (Subscriptions, Updates, Favorites, Cloud History)
    val cloud: XmlyCloudUiState = XmlyCloudUiState(),

    // Search (Albums, Tracks, Anchors)
    val searchQuery: String = "",
    val hasSearched: Boolean = false,
    val searchTab: XmlySearchTab = XmlySearchTab.ALBUMS,
    val searchAlbums: List<Album> = emptyList(),
    val searchTracks: List<Track> = emptyList(),
    val searchAnchors: List<AnchorProfile> = emptyList(),
    val searchAlbumPage: Int = 0,
    val searchTrackPage: Int = 0,
    val searchAnchorPage: Int = 0,
    val searchHasMoreAlbums: Boolean = false,
    val searchHasMoreTracks: Boolean = false,
    val searchHasMoreAnchors: Boolean = false,
    val searchLoading: Boolean = false,
    val searchLoadingMore: Boolean = false,
    val searchError: String? = null,

    // Nested pages
    val album: XmlyAlbumUiState? = null,
    val anchor: XmlyAnchorUiState? = null,
    val message: String? = null,
) {
    val hasNestedPage: Boolean get() = anchor != null || album != null
}

@HiltViewModel
class XimalayaCatalogViewModel @Inject constructor(
    private val session: XimalayaSessionManager,
    private val bookRepository: BookRepository,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(XimalayaCatalogUiState())
    val state: StateFlow<XimalayaCatalogUiState> = _state.asStateFlow()

    suspend fun refreshVisibleQuota(identity: String) = session.refreshVisibleQuota(identity)

    val accountsState: StateFlow<AccountsState> = session.accountsState
    val accountAvatars: StateFlow<Map<String, String>> = session.avatars

    val searchHistory: StateFlow<List<String>> = preferences.onlineSearchHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var discoverLoaded = false
    private var rankingLoaded = false
    private var categoriesLoaded = false
    private var featuredJob: Job? = null
    private var featuredEpoch = 0L
    private var rankingJob: Job? = null
    private var rankingEpoch = 0L
    private var categoryJob: Job? = null
    private var categoryLoadMoreJob: Job? = null
    private var categoryEpoch = 0L
    private var searchJob: Job? = null
    private var searchLoadMoreJob: Job? = null
    private var searchEpoch = 0L
    private var albumJob: Job? = null
    private var albumLoadMoreJob: Job? = null
    private var anchorJob: Job? = null
    private var anchorAlbumSearchJob: Job? = null
    private var anchorLoadMoreJob: Job? = null
    private var episodeSearchJob: Job? = null
    private var cloudJob: Job? = null
    private var cloudHistoryListing: XmlyHistory.Listing = session.history.listing()
    private var hasObservedAccounts = false
    private var lastPrimaryIdentity: String? = null
    private var accountEpoch = 0L

    private val subscribedAlbumIds = ConcurrentHashMap.newKeySet<String>()

    init {
        viewModelScope.launch {
            session.accountsState.collect { st ->
                if (st is AccountsState.Ready) {
                    val currentPrimary = st.accounts.firstOrNull { it.primary && !it.expired }?.identity
                    if (!hasObservedAccounts) {
                        hasObservedAccounts = true
                        lastPrimaryIdentity = currentPrimary
                        return@collect
                    }
                    if (currentPrimary != lastPrimaryIdentity) {
                        lastPrimaryIdentity = currentPrimary
                        onAccountChanged(currentPrimary)
                    }
                }
            }
        }
    }

    private fun onAccountChanged(currentPrimary: String?) {
        accountEpoch++
        cloudJob?.cancel()
        subscribedAlbumIds.clear()
        cloudHistoryListing = session.history.listing()
        _state.update { cur ->
            cur.copy(
                cloud = XmlyCloudUiState(tab = cur.cloud.tab),
                album = cur.album?.copy(subscribed = null),
                anchor = cur.anchor?.copy(following = null),
            )
        }
        if (_state.value.discoverTab == XmlyDiscoverTab.CLOUD && currentPrimary != null) {
            loadCloudTab(_state.value.cloud.tab, reset = true)
        }
    }

    fun ensureLoaded() {
        if (!discoverLoaded) {
            discoverLoaded = true
            loadFeatured()
            loadHotWords()
        }
    }

    fun selectDiscoverTab(tab: XmlyDiscoverTab) {
        _state.update { it.copy(discoverTab = tab) }
        when (tab) {
            XmlyDiscoverTab.FEATURED -> if (_state.value.featuredSections.isEmpty() && !_state.value.featuredLoading) {
                loadFeatured()
            }
            XmlyDiscoverTab.RANKING -> if (!rankingLoaded && !_state.value.rankingLoading) {
                loadRankingsInitial()
            }
            XmlyDiscoverTab.CATEGORIES -> if (!categoriesLoaded && !_state.value.categoryLoading) {
                loadCategoriesInitial()
            }
            XmlyDiscoverTab.CLOUD -> loadCloudTab(_state.value.cloud.tab, reset = true)
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun showMessage(text: String) {
        _state.update { it.copy(message = text) }
    }

    private fun loadHotWords() {
        viewModelScope.launch {
            runCatching { session.discovery.hotWords() }.onSuccess { words ->
                if (words.isNotEmpty()) _state.update { it.copy(hotWords = words) }
            }
        }
    }

    // ---- Featured (XmlyHome with pageTab support) -----------------------------------------------

    fun loadFeatured(
        channelId: Int? = _state.value.selectedChannelId,
        tabId: Int? = _state.value.selectedHomeTabId,
    ) {
        featuredJob?.cancel()
        val epoch = ++featuredEpoch
        featuredJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    selectedChannelId = channelId ?: it.selectedChannelId,
                    selectedHomeTabId = tabId,
                    featuredLoading = true,
                    featuredError = null,
                )
            }
            val creds = session.primaryCredentials()
            try {
                val channels = _state.value.channels.ifEmpty {
                    try {
                        session.home.channels(creds)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        session.reportIfLoginExpired(creds, e)
                        emptyList()
                    }
                }
                val chosenChannel = channelId ?: channels.firstOrNull()?.pageId
                val homeContent = if (chosenChannel != null) {
                    try {
                        session.home.home(creds, chosenChannel, tabId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        session.reportIfLoginExpired(creds, e)
                        null
                    }
                } else {
                    null
                }
                if (epoch != featuredEpoch) return@launch
                val effectiveSections = if (homeContent != null && homeContent.sections.isNotEmpty()) {
                    homeContent.sections
                } else {
                    buildList {
                        runCatching { session.browse.hotRanking(0) }.getOrNull()
                            ?.section?.takeIf { it.albums.isNotEmpty() }?.let(::add)
                        runCatching { session.browse.albums(categoryId = 0, sort = 3, page = 1) }.getOrNull()
                            ?.takeIf { it.albums.isNotEmpty() }
                            ?.let { listing ->
                                add(
                                    AlbumSection(
                                        title = "热门有声书",
                                        albums = listing.albums,
                                        stats = listing.stats,
                                        moreCategoryId = 0,
                                    ),
                                )
                            }
                    }
                }
                if (epoch != featuredEpoch) return@launch
                if (effectiveSections.isEmpty()) {
                    _state.update {
                        it.copy(
                            channels = channels,
                            selectedChannelId = chosenChannel,
                            featuredLoading = false,
                            featuredError = "暂时无法加载喜马拉雅推荐，请点击重试",
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            channels = channels,
                            selectedChannelId = chosenChannel,
                            homeTabs = homeContent?.tabs.orEmpty(),
                            selectedHomeTabId = tabId,
                            featuredSections = effectiveSections,
                            featuredLoading = false,
                            featuredError = null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                if (epoch != featuredEpoch) return@launch
                _state.update {
                    it.copy(
                        featuredLoading = false,
                        featuredError = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun selectChannel(pageId: Int) {
        if (_state.value.selectedChannelId == pageId && _state.value.selectedHomeTabId == null && _state.value.featuredSections.isNotEmpty()) {
            return
        }
        loadFeatured(channelId = pageId, tabId = null)
    }

    fun selectHomeTab(tabId: Int?) {
        val ch = _state.value.selectedChannelId ?: return
        if (_state.value.selectedHomeTabId == tabId) return
        loadFeatured(channelId = ch, tabId = tabId)
    }

    // ---- Full Multi-Tab Rankings (XmlyDiscovery.rankTabs + rankElements) ------------------------

    fun loadRankingsInitial() {
        rankingJob?.cancel()
        val epoch = ++rankingEpoch
        rankingJob = viewModelScope.launch {
            _state.update { it.copy(rankingLoading = true, rankingError = null) }
            try {
                val categories = runCatching { session.discovery.rankTabs() }.getOrDefault(emptyList())
                val firstCat = categories.firstOrNull()
                val firstTab = firstCat?.tabs?.firstOrNull()
                if (firstCat != null && firstTab != null) {
                    val blocks = session.discovery.rankElements(firstTab.rankingId)
                    if (epoch != rankingEpoch) return@launch
                    rankingLoaded = true
                    _state.update {
                        it.copy(
                            rankCategories = categories,
                            selectedRankCategoryId = firstCat.id,
                            selectedRankingId = firstTab.rankingId,
                            rankBlocks = blocks,
                            fallbackHotSection = null,
                            rankingLoading = false,
                            rankingError = null,
                        )
                    }
                } else {
                    val hot = session.browse.hotRanking(0)
                    if (epoch != rankingEpoch) return@launch
                    rankingLoaded = true
                    _state.update {
                        it.copy(
                            fallbackHotSection = hot.section,
                            rankingLoading = false,
                            rankingError = null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val fallback = runCatching { session.browse.hotRanking(0).section }.getOrNull()
                if (epoch != rankingEpoch) return@launch
                if (fallback != null) {
                    rankingLoaded = true
                    _state.update {
                        it.copy(
                            fallbackHotSection = fallback,
                            rankingLoading = false,
                            rankingError = null,
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            rankingLoading = false,
                            rankingError = XimalayaErrorMapper.messageFor(e),
                        )
                    }
                }
            }
        }
    }

    fun selectRankCategory(categoryId: Int) {
        val cat = _state.value.rankCategories.firstOrNull { it.id == categoryId } ?: return
        val firstTab = cat.tabs.firstOrNull() ?: return
        _state.update { it.copy(selectedRankCategoryId = categoryId) }
        selectRankingTab(firstTab.rankingId)
    }

    fun selectRankingTab(rankingId: Int) {
        rankingJob?.cancel()
        val epoch = ++rankingEpoch
        rankingJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    selectedRankingId = rankingId,
                    rankingLoading = true,
                    rankingError = null,
                )
            }
            try {
                val blocks = session.discovery.rankElements(rankingId)
                if (epoch != rankingEpoch) return@launch
                _state.update {
                    it.copy(
                        rankBlocks = blocks,
                        fallbackHotSection = null,
                        rankingLoading = false,
                        rankingError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != rankingEpoch) return@launch
                _state.update {
                    it.copy(
                        rankingLoading = false,
                        rankingError = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    // ---- Full Multi-Dimensional Categories (XmlyDiscovery, fallback XmlyBrowse) -----------------

    fun loadCategoriesInitial() {
        categoryJob?.cancel()
        categoryLoadMoreJob?.cancel()
        val epoch = ++categoryEpoch
        categoryJob = viewModelScope.launch {
            _state.update { it.copy(categoryLoading = true, categoryLoadingMore = false, categoryError = null) }
            try {
                val groups = runCatching { session.discovery.categoryGroups() }.getOrDefault(emptyList())
                val firstGroup = groups.firstOrNull { it.channels.isNotEmpty() }
                val firstChannel = firstGroup?.channels?.firstOrNull()
                if (firstGroup != null && firstChannel != null) {
                    categoriesLoaded = true
                    val info = runCatching {
                        session.discovery.categoryInfo(firstChannel.relationMetadataValueId)
                    }.getOrNull()
                    val page = session.discovery.categoryAlbums(
                        groupId = firstGroup.id,
                        metadataValueId = firstChannel.relationMetadataValueId,
                        page = 1,
                        sort = _state.value.categorySort,
                    )
                    if (epoch != categoryEpoch) return@launch
                    _state.update {
                        it.copy(
                            categoryGroups = groups,
                            selectedGroupId = firstGroup.id,
                            selectedChannel = firstChannel,
                            channelInfo = info,
                            metadataSelections = emptyMap(),
                            categoryAlbums = page.items,
                            categoryStats = emptyMap(),
                            categoryPage = page.page,
                            categoryHasMore = page.hasMore,
                            categoryLoading = false,
                            categoryError = null,
                        )
                    }
                } else {
                    val cats = session.browse.categories()
                    val listing = session.browse.albums(categoryId = 0, sort = _state.value.categorySort, page = 1)
                    if (epoch != categoryEpoch) return@launch
                    categoriesLoaded = true
                    _state.update {
                        it.copy(
                            legacyCategories = cats,
                            selectedLegacyCategoryId = 0,
                            categoryAlbums = listing.albums,
                            categoryStats = listing.stats,
                            categoryPage = listing.page,
                            categoryHasMore = listing.hasMore,
                            categoryLoading = false,
                            categoryError = null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != categoryEpoch) return@launch
                _state.update {
                    it.copy(
                        categoryLoading = false,
                        categoryError = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun selectCategoryGroup(groupId: Int) {
        val group = _state.value.categoryGroups.firstOrNull { it.id == groupId } ?: return
        val channel = group.channels.firstOrNull() ?: return
        selectCategoryChannel(group.id, channel)
    }

    fun selectCategoryChannel(groupId: Int, channel: CategoryChannel) {
        categoryJob?.cancel()
        categoryLoadMoreJob?.cancel()
        val epoch = ++categoryEpoch
        val sort = _state.value.categorySort
        categoryJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    selectedGroupId = groupId,
                    selectedChannel = channel,
                    channelInfo = null,
                    metadataSelections = emptyMap(),
                    categoryLoading = true,
                    categoryLoadingMore = false,
                    categoryError = null,
                )
            }
            try {
                val info = runCatching {
                    session.discovery.categoryInfo(channel.relationMetadataValueId)
                }.getOrNull()
                val page = session.discovery.categoryAlbums(
                    groupId = groupId,
                    metadataValueId = channel.relationMetadataValueId,
                    page = 1,
                    sort = sort,
                )
                if (epoch != categoryEpoch) return@launch
                _state.update {
                    it.copy(
                        channelInfo = info,
                        categoryAlbums = page.items,
                        categoryStats = emptyMap(),
                        categoryPage = page.page,
                        categoryHasMore = page.hasMore,
                        categoryLoading = false,
                        categoryError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != categoryEpoch) return@launch
                _state.update {
                    it.copy(
                        categoryLoading = false,
                        categoryError = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun selectMetadataFilter(dimensionId: Int, valueId: Int?) {
        val info = _state.value.channelInfo ?: return
        val next = runCatching {
            info.selectValue(_state.value.metadataSelections, dimensionId, valueId)
        }.getOrNull() ?: return
        _state.update { it.copy(metadataSelections = next) }
        loadCategoryAlbums(reset = true)
    }

    fun selectLegacyCategory(categoryId: Int) {
        _state.update { it.copy(selectedLegacyCategoryId = categoryId) }
        loadCategoryAlbums(reset = true)
    }

    fun selectCategorySort(sort: Int) {
        if (_state.value.categorySort == sort) return
        _state.update { it.copy(categorySort = sort) }
        loadCategoryAlbums(reset = true)
    }

    fun loadCategoryAlbums(reset: Boolean) {
        val current = _state.value
        if (!reset) {
            if (current.categoryLoading || current.categoryLoadingMore || !current.categoryHasMore) return
        }
        val epoch = if (reset) {
            categoryJob?.cancel()
            categoryLoadMoreJob?.cancel()
            ++categoryEpoch
        } else {
            categoryEpoch
        }
        val nextPage = if (reset) 1 else current.categoryPage + 1
        val groupId = current.selectedGroupId
        val channel = current.selectedChannel
        val sort = current.categorySort
        val metadata = current.metadataSelections
        val legacyCategoryId = current.selectedLegacyCategoryId
        val job = viewModelScope.launch {
            _state.update {
                it.copy(
                    categoryLoading = reset,
                    categoryLoadingMore = !reset,
                    categoryError = if (reset) null else it.categoryError,
                )
            }
            try {
                if (groupId != null && channel != null) {
                    val page = session.discovery.categoryAlbums(
                        groupId = groupId,
                        metadataValueId = channel.relationMetadataValueId,
                        page = nextPage,
                        sort = sort,
                        metadata = metadata,
                    )
                    if (epoch != categoryEpoch) return@launch
                    _state.update { st ->
                        val merged = if (reset) page.items else (st.categoryAlbums + page.items).distinctBy { it.id }
                        st.copy(
                            categoryAlbums = merged,
                            categoryPage = page.page,
                            categoryHasMore = page.hasMore,
                            categoryLoading = false,
                            categoryLoadingMore = false,
                            categoryError = null,
                        )
                    }
                } else {
                    val listing = session.browse.albums(
                        categoryId = legacyCategoryId,
                        sort = sort,
                        page = nextPage,
                    )
                    if (epoch != categoryEpoch) return@launch
                    _state.update { st ->
                        val merged = if (reset) listing.albums else (st.categoryAlbums + listing.albums).distinctBy { it.id }
                        st.copy(
                            categoryAlbums = merged,
                            categoryStats = if (reset) listing.stats else st.categoryStats + listing.stats,
                            categoryPage = listing.page,
                            categoryHasMore = listing.hasMore,
                            categoryLoading = false,
                            categoryLoadingMore = false,
                            categoryError = null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != categoryEpoch) return@launch
                val msg = XimalayaErrorMapper.messageFor(e)
                _state.update {
                    it.copy(
                        categoryLoading = false,
                        categoryLoadingMore = false,
                        categoryError = if (reset) msg else it.categoryError,
                        message = if (!reset) msg else it.message,
                    )
                }
            }
        }
        if (reset) categoryJob = job else categoryLoadMoreJob = job
    }

    // ---- Cloud Library (Subscriptions, Updates, Favorites, Cloud History) -----------------------

    fun selectCloudTab(tab: XmlyCloudTab) {
        _state.update { it.copy(cloud = it.cloud.copy(tab = tab)) }
        loadCloudTab(tab, reset = true)
    }

    fun loadCloudTab(tab: XmlyCloudTab = _state.value.cloud.tab, reset: Boolean = true) {
        val before = _state.value.cloud
        if (!reset) {
            if (before.loading || before.loadingMore) return
            if (tab == XmlyCloudTab.HISTORY && before.historyNextPage == null) return
        }
        val acctEpoch = accountEpoch
        cloudJob?.cancel()
        cloudJob = viewModelScope.launch {
            val creds = session.primaryCredentials()
            if (acctEpoch != accountEpoch) return@launch
            if (creds == null) {
                _state.update {
                    it.copy(
                        cloud = XmlyCloudUiState(tab = tab),
                    )
                }
                return@launch
            }
            val cur = _state.value.cloud
            _state.update {
                it.copy(
                    cloud = it.cloud.copy(
                        tab = tab,
                        loading = reset,
                        loadingMore = !reset,
                        error = if (reset) null else it.cloud.error,
                    ),
                )
            }
            try {
                when (tab) {
                    XmlyCloudTab.SUBSCRIPTIONS -> {
                        val pageNum = if (reset) 1 else cur.subscriptionsPage + 1
                        val res = session.library.subscriptions(creds, pageNum)
                        if (acctEpoch != accountEpoch) return@launch
                        if (reset) subscribedAlbumIds.clear()
                        res.items.forEach { subscribedAlbumIds.add(it.album.id) }
                        _state.update { st ->
                            val merged = if (reset) res.items else (st.cloud.subscriptions + res.items).distinctBy { it.album.id }
                            st.copy(
                                cloud = st.cloud.copy(
                                    subscriptions = merged,
                                    subscriptionsPage = pageNum,
                                    subscriptionsHasMore = res.hasMore,
                                    loading = false,
                                    loadingMore = false,
                                    error = null,
                                ),
                            )
                        }
                    }
                    XmlyCloudTab.UPDATES -> {
                        val cursor = if (reset) null else cur.updatesNextBefore
                        val res = session.library.updates(creds, before = cursor)
                        if (acctEpoch != accountEpoch) return@launch
                        _state.update { st ->
                            val merged = if (reset) res.items else (st.cloud.updates + res.items).distinctBy { it.track.id }
                            st.copy(
                                cloud = st.cloud.copy(
                                    updates = merged,
                                    updatesNextBefore = res.nextBefore,
                                    updatesHasMore = res.hasMore,
                                    loading = false,
                                    loadingMore = false,
                                    error = null,
                                ),
                            )
                        }
                    }
                    XmlyCloudTab.FAVORITES -> {
                        val pageNum = if (reset) 1 else cur.favoritesPage + 1
                        val res = session.library.favorites(creds, pageNum)
                        if (acctEpoch != accountEpoch) return@launch
                        _state.update { st ->
                            val merged = if (reset) res.tracks else (st.cloud.favorites + res.tracks).distinctBy { it.id }
                            st.copy(
                                cloud = st.cloud.copy(
                                    favorites = merged,
                                    favoritesPage = pageNum,
                                    favoritesHasMore = res.hasMore,
                                    loading = false,
                                    loadingMore = false,
                                    error = null,
                                ),
                            )
                        }
                    }
                    XmlyCloudTab.HISTORY -> {
                        val pageNum = if (reset) 1 else (cur.historyNextPage ?: return@launch)
                        if (reset) cloudHistoryListing = session.history.listing()
                        val res = cloudHistoryListing.page(creds, pageNum)
                        if (acctEpoch != accountEpoch) return@launch
                        _state.update { st ->
                            val merged = if (reset) res.items else (st.cloud.history + res.items).distinctBy { it.trackId }
                            st.copy(
                                cloud = st.cloud.copy(
                                    history = merged,
                                    historyNextPage = res.nextPage,
                                    loading = false,
                                    loadingMore = false,
                                    error = null,
                                ),
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                if (acctEpoch != accountEpoch) return@launch
                val msg = XimalayaErrorMapper.messageFor(e)
                _state.update { st ->
                    val hasExistingItems = when (tab) {
                        XmlyCloudTab.SUBSCRIPTIONS -> st.cloud.subscriptions.isNotEmpty()
                        XmlyCloudTab.UPDATES -> st.cloud.updates.isNotEmpty()
                        XmlyCloudTab.FAVORITES -> st.cloud.favorites.isNotEmpty()
                        XmlyCloudTab.HISTORY -> st.cloud.history.isNotEmpty()
                    }
                    st.copy(
                        cloud = st.cloud.copy(
                            loading = false,
                            loadingMore = false,
                            error = if (reset && !hasExistingItems) msg else st.cloud.error,
                        ),
                        message = if (!reset || hasExistingItems) msg else st.message,
                    )
                }
            }
        }
    }

    fun unsubscribeFromCloud(albumId: String) {
        val acctEpoch = accountEpoch
        viewModelScope.launch {
            val creds = session.primaryCredentials() ?: return@launch
            try {
                session.library.setSubscribed(creds, albumId, subscribed = false)
                if (acctEpoch != accountEpoch) return@launch
                subscribedAlbumIds.remove(albumId)
                _state.update { st ->
                    st.copy(
                        cloud = st.cloud.copy(
                            subscriptions = st.cloud.subscriptions.filterNot { it.album.id == albumId },
                        ),
                        message = "已取消订阅",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { it.copy(message = XimalayaErrorMapper.messageFor(e)) }
            }
        }
    }

    fun removeFavoriteFromCloud(track: Track) {
        val acctEpoch = accountEpoch
        viewModelScope.launch {
            val creds = session.primaryCredentials() ?: return@launch
            if (track.albumId.isBlank()) return@launch
            try {
                session.library.setFavorite(creds, track.id, track.albumId, favorite = false)
                if (acctEpoch != accountEpoch) return@launch
                _state.update { st ->
                    st.copy(
                        cloud = st.cloud.copy(
                            favorites = st.cloud.favorites.filterNot { it.id == track.id },
                        ),
                        message = "已取消收藏",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { it.copy(message = XimalayaErrorMapper.messageFor(e)) }
            }
        }
    }

    // ---- Search (Albums, Tracks, Anchors) -------------------------------------------------------

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        if (query.isBlank() && _state.value.hasSearched) clearSearch()
    }

    fun selectSearchTab(tab: XmlySearchTab) {
        _state.update { it.copy(searchTab = tab) }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchLoadMoreJob?.cancel()
        searchEpoch++
        _state.update {
            it.copy(
                searchQuery = "",
                hasSearched = false,
                searchAlbums = emptyList(),
                searchTracks = emptyList(),
                searchAnchors = emptyList(),
                searchAlbumPage = 0,
                searchTrackPage = 0,
                searchAnchorPage = 0,
                searchHasMoreAlbums = false,
                searchHasMoreTracks = false,
                searchHasMoreAnchors = false,
                searchLoading = false,
                searchLoadingMore = false,
                searchError = null,
            )
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { preferences.clearOnlineSearchHistory() }
    }

    fun submitSearch(rawQuery: String = _state.value.searchQuery) {
        val keyword = rawQuery.trim()
        if (keyword.isEmpty()) {
            clearSearch()
            return
        }
        searchJob?.cancel()
        searchLoadMoreJob?.cancel()
        val epoch = ++searchEpoch
        _state.update {
            it.copy(
                searchQuery = keyword,
                hasSearched = true,
                searchLoading = true,
                searchLoadingMore = false,
                searchError = null,
            )
        }
        viewModelScope.launch { preferences.rememberOnlineSearch(keyword) }
        searchJob = viewModelScope.launch {
            try {
                val res = session.search.search(keyword = keyword, kind = SearchKind.All, page = 1, pageSize = 20)
                if (epoch != searchEpoch) return@launch
                val albumTotal = res.totals[SearchKind.Album] ?: 0
                val trackTotal = res.totals[SearchKind.Track] ?: 0
                val anchorTotal = res.totals[SearchKind.Anchor] ?: 0
                _state.update {
                    it.copy(
                        searchAlbums = res.albums,
                        searchTracks = res.tracks,
                        searchAnchors = res.anchors,
                        searchAlbumPage = 1,
                        searchTrackPage = 1,
                        searchAnchorPage = 1,
                        searchHasMoreAlbums = 20 < albumTotal && res.albums.isNotEmpty(),
                        searchHasMoreTracks = 20 < trackTotal && res.tracks.isNotEmpty(),
                        searchHasMoreAnchors = 20 < anchorTotal && res.anchors.isNotEmpty(),
                        searchLoading = false,
                        searchError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != searchEpoch) return@launch
                _state.update {
                    it.copy(
                        searchLoading = false,
                        searchError = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun loadMoreSearch() {
        val st = _state.value
        val (hasMore, nextPage, kind) = when (st.searchTab) {
            XmlySearchTab.ALBUMS -> Triple(st.searchHasMoreAlbums, st.searchAlbumPage + 1, SearchKind.Album)
            XmlySearchTab.TRACKS -> Triple(st.searchHasMoreTracks, st.searchTrackPage + 1, SearchKind.Track)
            XmlySearchTab.ANCHORS -> Triple(st.searchHasMoreAnchors, st.searchAnchorPage + 1, SearchKind.Anchor)
        }
        if (st.searchLoading || st.searchLoadingMore || !hasMore || st.searchQuery.isBlank()) return
        val epoch = searchEpoch
        val query = st.searchQuery
        searchLoadMoreJob?.cancel()
        searchLoadMoreJob = viewModelScope.launch {
            _state.update { it.copy(searchLoadingMore = true) }
            try {
                val res = session.search.search(query, kind = kind, page = nextPage, pageSize = 20)
                if (epoch != searchEpoch || _state.value.searchQuery != query) return@launch
                val total = res.totals[kind] ?: 0
                _state.update { cur ->
                    if (cur.searchQuery != query) return@update cur
                    when (kind) {
                        SearchKind.Album -> cur.copy(
                            searchAlbums = (cur.searchAlbums + res.albums).distinctBy { it.id },
                            searchAlbumPage = nextPage,
                            searchHasMoreAlbums = nextPage * 20 < total && res.albums.isNotEmpty(),
                            searchLoadingMore = false,
                        )
                        SearchKind.Track -> cur.copy(
                            searchTracks = (cur.searchTracks + res.tracks).distinctBy { it.id },
                            searchTrackPage = nextPage,
                            searchHasMoreTracks = nextPage * 20 < total && res.tracks.isNotEmpty(),
                            searchLoadingMore = false,
                        )
                        SearchKind.Anchor -> cur.copy(
                            searchAnchors = (cur.searchAnchors + res.anchors).distinctBy { it.uid },
                            searchAnchorPage = nextPage,
                            searchHasMoreAnchors = nextPage * 20 < total && res.anchors.isNotEmpty(),
                            searchLoadingMore = false,
                        )
                        SearchKind.All -> cur.copy(searchLoadingMore = false)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != searchEpoch) return@launch
                _state.update {
                    it.copy(
                        searchLoadingMore = false,
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    // ---- Album Detail (with Rich Intro, Subscribe, Reviews & Replies, Full Import) --------------

    fun openAlbum(album: Album) = openAlbumById(album.id, preview = album)

    fun openAlbumById(albumId: String, preview: Album? = null) {
        if (!XimalayaEndpoints.isValidId(albumId)) return
        albumJob?.cancel()
        albumLoadMoreJob?.cancel()
        episodeSearchJob?.cancel()
        _state.update {
            it.copy(
                anchor = null,
                album = XmlyAlbumUiState(
                    albumId = albumId,
                    previewAlbum = preview,
                    subscribed = if (albumId in subscribedAlbumIds) true else null,
                    loading = true,
                ),
            )
        }
        albumJob = viewModelScope.launch {
            val acctEpoch = accountEpoch
            val creds = session.primaryCredentials()
            try {
                val existingId = runCatching {
                    bookRepository.findBookIdByRootUri(XimalayaEndpoints.rootUri(albumId))
                }.getOrNull()
                val detail = session.album.detail(albumId)
                val firstPage = session.album.episodePage(
                    albumId = albumId,
                    page = 1,
                    ascending = true,
                    recordDescending = detail.recordDescending,
                    credentials = creds,
                )
                _state.update { cur ->
                    if (cur.album?.albumId != albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            detail = detail,
                            tracks = firstPage.items,
                            totalTracks = firstPage.total,
                            loadedPage = 1,
                            hasMoreTracks = firstPage.hasMore,
                            ascending = true,
                            existingBookId = existingId,
                            loading = false,
                            error = null,
                        ),
                    )
                }
                // Secondary non-blocking fetches: rich introduction, similar albums, reviews, subscription check
                launch {
                    val html = try {
                        session.album.introduction(albumId, creds)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        session.reportIfLoginExpired(creds, e)
                        null
                    }
                    if (html != null) {
                        val plain = stripHtmlToText(html)
                        if (plain.isNotBlank()) {
                            _state.update { cur ->
                                if (cur.album?.albumId != albumId) return@update cur
                                cur.copy(album = cur.album.copy(richIntroText = plain))
                            }
                        }
                    }
                }
                launch {
                    runCatching { session.album.similar(albumId) }.onSuccess { sim ->
                        _state.update { cur ->
                            if (cur.album?.albumId != albumId) return@update cur
                            cur.copy(
                                album = cur.album.copy(
                                    similarAlbums = sim.recommendations,
                                    anchorOtherAlbums = sim.anchorAlbums,
                                ),
                            )
                        }
                    }
                }
                launch {
                    runCatching { session.album.reviews(albumId, page = 1, newest = false) }.onSuccess { rev ->
                        _state.update { cur ->
                            if (cur.album?.albumId != albumId) return@update cur
                            cur.copy(
                                album = cur.album.copy(
                                    reviews = rev.items,
                                    reviewScore = rev.score,
                                    reviewsPage = rev.page,
                                    reviewsHasMore = rev.hasMore,
                                ),
                            )
                        }
                    }
                }
                if (creds != null && albumId !in subscribedAlbumIds) {
                    launch {
                        val page = try {
                            session.library.subscriptionIdPage(creds, 1)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            session.reportIfLoginExpired(creds, e)
                            null
                        }
                        if (page != null && acctEpoch == accountEpoch) {
                            page.ids.forEach { subscribedAlbumIds.add(it) }
                            val isSub = albumId in subscribedAlbumIds
                            _state.update { cur ->
                                if (cur.album?.albumId != albumId) return@update cur
                                cur.copy(album = cur.album.copy(subscribed = isSub))
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { cur ->
                    if (cur.album?.albumId != albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            loading = false,
                            error = XimalayaErrorMapper.messageFor(e),
                        ),
                    )
                }
            }
        }
    }

    fun toggleAlbumSubscribed() {
        val current = _state.value.album ?: return
        if (current.subscribing) return
        val acctEpoch = accountEpoch
        viewModelScope.launch {
            val creds = session.primaryCredentials()
            if (creds == null) {
                _state.update { it.copy(message = "请先登录喜马拉雅账号以同步订阅") }
                return@launch
            }
            val nextSub = current.subscribed != true
            _state.update { cur ->
                if (cur.album?.albumId != current.albumId) return@update cur
                cur.copy(album = cur.album.copy(subscribing = true))
            }
            try {
                session.library.setSubscribed(creds, current.albumId, nextSub)
                if (acctEpoch != accountEpoch) return@launch
                if (nextSub) subscribedAlbumIds.add(current.albumId) else subscribedAlbumIds.remove(current.albumId)
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(subscribed = nextSub, subscribing = false),
                        message = if (nextSub) "已订阅该专辑" else "已取消订阅",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { cur ->
                    cur.copy(
                        album = cur.album?.copy(subscribing = false),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun loadReviewReplies(commentId: String) {
        val current = _state.value.album ?: return
        if (commentId in current.loadingRepliesIds) return
        if (commentId in current.expandedReplies) {
            _state.update { cur ->
                if (cur.album?.albumId != current.albumId) return@update cur
                cur.copy(album = cur.album.copy(expandedReplies = cur.album.expandedReplies - commentId))
            }
            return
        }
        viewModelScope.launch {
            _state.update { cur ->
                if (cur.album?.albumId != current.albumId) return@update cur
                cur.copy(album = cur.album.copy(loadingRepliesIds = cur.album.loadingRepliesIds + commentId))
            }
            try {
                val res = session.album.replies(current.albumId, commentId, page = 1)
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            expandedReplies = cur.album.expandedReplies + (commentId to res.items),
                            loadingRepliesIds = cur.album.loadingRepliesIds - commentId,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(loadingRepliesIds = cur.album.loadingRepliesIds - commentId),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun toggleAlbumSort() {
        val current = _state.value.album ?: return
        val detail = current.detail ?: return
        val nextAsc = !current.ascending
        albumJob?.cancel()
        albumLoadMoreJob?.cancel()
        _state.update { cur ->
            cur.copy(
                album = cur.album?.copy(
                    ascending = nextAsc,
                    loading = true,
                    loadingMore = false,
                    tracks = emptyList(),
                    loadedPage = 0,
                    error = null,
                ),
            )
        }
        albumJob = viewModelScope.launch {
            val creds = session.primaryCredentials()
            try {
                val page = session.album.episodePage(
                    albumId = current.albumId,
                    page = 1,
                    ascending = nextAsc,
                    recordDescending = detail.recordDescending,
                    credentials = creds,
                )
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            tracks = page.items,
                            totalTracks = page.total,
                            loadedPage = 1,
                            hasMoreTracks = page.hasMore,
                            loading = false,
                            error = null,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            loading = false,
                            error = XimalayaErrorMapper.messageFor(e),
                        ),
                    )
                }
            }
        }
    }

    /** Retries loading page 1 of episodes for the currently open album keeping its current sort order. */
    fun retryAlbumEpisodes() {
        val current = _state.value.album ?: return
        val detail = current.detail
        if (detail == null) {
            openAlbumById(current.albumId, current.previewAlbum)
            return
        }
        val asc = current.ascending
        albumJob?.cancel()
        albumLoadMoreJob?.cancel()
        _state.update { cur ->
            cur.copy(
                album = cur.album?.copy(
                    loading = true,
                    loadingMore = false,
                    error = null,
                ),
            )
        }
        albumJob = viewModelScope.launch {
            val creds = session.primaryCredentials()
            try {
                val page = session.album.episodePage(
                    albumId = current.albumId,
                    page = 1,
                    ascending = asc,
                    recordDescending = detail.recordDescending,
                    credentials = creds,
                )
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId || cur.album.ascending != asc) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            tracks = page.items,
                            totalTracks = page.total,
                            loadedPage = 1,
                            hasMoreTracks = page.hasMore,
                            loading = false,
                            error = null,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            loading = false,
                            error = XimalayaErrorMapper.messageFor(e),
                        ),
                    )
                }
            }
        }
    }

    fun toggleFreeOnly() {
        _state.update { cur ->
            val album = cur.album ?: return@update cur
            cur.copy(album = album.copy(freeOnly = !album.freeOnly))
        }
    }

    fun loadMoreAlbumTracks() {
        val current = _state.value.album ?: return
        val detail = current.detail ?: return
        if (current.loading || current.loadingMore || !current.hasMoreTracks) return
        val nextPage = current.loadedPage + 1
        val asc = current.ascending
        albumLoadMoreJob?.cancel()
        albumLoadMoreJob = viewModelScope.launch {
            _state.update { cur ->
                if (cur.album?.albumId != current.albumId) return@update cur
                cur.copy(album = cur.album.copy(loadingMore = true))
            }
            val creds = session.primaryCredentials()
            try {
                val page = session.album.episodePage(
                    albumId = current.albumId,
                    page = nextPage,
                    ascending = asc,
                    recordDescending = detail.recordDescending,
                    credentials = creds,
                )
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId || cur.album.ascending != asc) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            tracks = (cur.album.tracks + page.items).distinctBy { it.id },
                            totalTracks = page.total,
                            loadedPage = nextPage,
                            hasMoreTracks = page.hasMore,
                            loadingMore = false,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(loadingMore = false),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun setAlbumEpisodeQuery(query: String) {
        _state.update { cur ->
            cur.copy(
                album = cur.album?.copy(
                    episodeQuery = query,
                    searchResults = if (query.isBlank()) null else cur.album.searchResults,
                ),
            )
        }
        if (query.isBlank()) {
            episodeSearchJob?.cancel()
            _state.update { cur ->
                cur.copy(album = cur.album?.copy(searchingEpisodes = false, searchResults = null))
            }
        }
    }

    fun submitAlbumEpisodeSearch() {
        val current = _state.value.album ?: return
        val q = current.episodeQuery.trim()
        if (q.isEmpty()) return
        episodeSearchJob?.cancel()
        _state.update { cur ->
            cur.copy(album = cur.album?.copy(searchingEpisodes = true))
        }
        episodeSearchJob = viewModelScope.launch {
            try {
                val res = session.album.searchEpisodes(current.albumId, q, page = 1, pageSize = 30)
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            searchResults = res.items,
                            searchingEpisodes = false,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(searchingEpisodes = false),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    /**
     * Imports the open Ximalaya album (including VIP/listening-time episodes when signed in,
     * and applying official recommended skip intro/outro when available) and optionally plays [targetTrack].
     */
    fun importCurrentAlbum(
        targetTrack: Track? = null,
        onImported: (bookId: Long, chapterId: Long?) -> Unit,
    ) {
        val current = _state.value.album ?: return
        val detail = current.detail ?: return
        if (current.importing) return
        viewModelScope.launch {
            val signedIn = session.primaryCredentials() != null
            if (targetTrack?.paid == true && !signedIn) {
                _state.update { it.copy(message = "该章节需要登录喜马拉雅账号后收听，请前往「我的 → 喜马拉雅账号」登录") }
                return@launch
            }
            _state.update { cur ->
                if (cur.album?.albumId != current.albumId) return@update cur
                cur.copy(album = cur.album.copy(importing = true))
            }
            try {
                val collected = collectImportTracks(current, detail, targetTrack)
                val recSkip = session.fetchRecommendedSkip(current.albumId)
                val bookId = bookRepository.importXimalayaCoreAlbum(
                    detail = detail,
                    tracks = collected.tracks,
                    includePaid = true,
                    skipIntroMs = (recSkip?.introSeconds ?: 0) * 1_000L,
                    skipOutroMs = (recSkip?.outroSeconds ?: 0) * 1_000L,
                )
                val chapterId = targetTrack?.let {
                    bookRepository.findChapterIdByRemoteItemId(bookId, it.id)
                }
                val importMessage = when {
                    collected.partialFailureError != null ->
                        "已导入前 ${collected.tracks.size} 集（后续目录加载中断：${collected.partialFailureError}）"
                    collected.cappedAtLimit ->
                        "已导入前 ${collected.tracks.size} 集（全集共 ${maxOf(collected.totalKnown, collected.tracks.size)} 集，超出单次导入上限）"
                    targetTrack == null -> "已加入书架"
                    else -> null
                }
                _state.update { cur ->
                    if (cur.album?.albumId != current.albumId) return@update cur
                    cur.copy(
                        album = cur.album.copy(
                            importing = false,
                            existingBookId = bookId,
                        ),
                        message = importMessage,
                    )
                }
                onImported(bookId, chapterId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { cur ->
                    cur.copy(
                        album = cur.album?.copy(importing = false),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    /** Quick-import & play a single track from Search / Cloud Updates / Cloud Favorites / Cloud History. */
    fun playExternalTrack(
        albumId: String,
        trackId: String,
        onImported: (bookId: Long, chapterId: Long?) -> Unit,
    ) {
        if (!XimalayaEndpoints.isValidId(albumId) || !XimalayaEndpoints.isValidId(trackId)) return
        viewModelScope.launch {
            val creds = session.primaryCredentials()
            try {
                val existingId = bookRepository.findBookIdByRootUri(XimalayaEndpoints.rootUri(albumId))
                if (existingId != null) {
                    val existingCh = bookRepository.findChapterIdByRemoteItemId(existingId, trackId)
                    if (existingCh != null) {
                        onImported(existingId, existingCh)
                        return@launch
                    }
                }
                val detail = session.album.detail(albumId)
                val firstPage = session.album.episodePage(
                    albumId = albumId,
                    page = 1,
                    ascending = true,
                    recordDescending = detail.recordDescending,
                    credentials = creds,
                )
                val merged = linkedMapOf<String, Track>()
                firstPage.items.forEach { merged[it.id] = it }
                if (trackId !in merged) {
                    val extra = try {
                        session.playback.trackMetadata(trackId, creds)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        session.reportIfLoginExpired(creds, e)
                        null
                    }
                    if (extra != null) merged[extra.id] = extra
                }
                val recSkip = session.fetchRecommendedSkip(albumId)
                val bookId = bookRepository.importXimalayaCoreAlbum(
                    detail = detail,
                    tracks = merged.values.toList(),
                    includePaid = true,
                    skipIntroMs = (recSkip?.introSeconds ?: 0) * 1_000L,
                    skipOutroMs = (recSkip?.outroSeconds ?: 0) * 1_000L,
                )
                val chapterId = bookRepository.findChapterIdByRemoteItemId(bookId, trackId)
                onImported(bookId, chapterId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { it.copy(message = XimalayaErrorMapper.messageFor(e)) }
            }
        }
    }

    private data class CollectedImportTracks(
        val tracks: List<Track>,
        val totalKnown: Int,
        val cappedAtLimit: Boolean,
        val partialFailureError: String? = null,
    )

    private suspend fun collectImportTracks(
        current: XmlyAlbumUiState,
        detail: AlbumDetail,
        targetTrack: Track?,
    ): CollectedImportTracks {
        val creds = session.primaryCredentials()
        val collected = linkedMapOf<String, Track>()
        val page1 = if (current.ascending && current.tracks.isNotEmpty()) {
            current.tracks
        } else {
            try {
                session.album.episodePage(
                    albumId = current.albumId,
                    page = 1,
                    ascending = true,
                    recordDescending = detail.recordDescending,
                    credentials = creds,
                ).items
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                throw e
            }
        }
        page1.forEach { collected[it.id] = it }

        val total = maxOf(current.totalTracks, detail.album.trackCount)
        val rawTotalPages = if (total > 0) (total + AlbumEpisodePageSize - 1) / AlbumEpisodePageSize else 1
        val totalPages = rawTotalPages.coerceIn(1, MAX_IMPORT_PAGES)
        val startPage = if (current.ascending && current.loadedPage > 1) {
            current.tracks.forEach { collected[it.id] = it }
            current.loadedPage + 1
        } else {
            2
        }
        var cappedAtLimit = rawTotalPages > MAX_IMPORT_PAGES && collected.size < total
        var partialFailureError: String? = null
        for (p in startPage..totalPages) {
            val next = try {
                session.album.episodePage(
                    albumId = current.albumId,
                    page = p,
                    ascending = true,
                    recordDescending = detail.recordDescending,
                    credentials = creds,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (session.reportIfLoginExpired(creds, e)) {
                    throw e
                }
                partialFailureError = XimalayaErrorMapper.messageFor(e)
                break
            }
            next.items.forEach { collected[it.id] = it }
            if (p == totalPages && next.hasMore) {
                cappedAtLimit = true
            }
            if (!next.hasMore) break
        }
        if (targetTrack != null && targetTrack.id !in collected) {
            collected[targetTrack.id] = targetTrack
        }
        return CollectedImportTracks(
            tracks = collected.values.toList(),
            totalKnown = maxOf(total, collected.size),
            cappedAtLimit = partialFailureError == null && cappedAtLimit && (total <= 0 || collected.size < total),
            partialFailureError = partialFailureError,
        )
    }

    // ---- Anchor Profile (Albums + Search + Tracks + Followings + Follow Toggle) -----------------

    fun openAnchor(uid: String, initialProfile: AnchorProfile? = null) {
        if (!XimalayaEndpoints.isValidId(uid)) return
        anchorJob?.cancel()
        anchorAlbumSearchJob?.cancel()
        anchorLoadMoreJob?.cancel()
        _state.update {
            it.copy(
                anchor = XmlyAnchorUiState(
                    uid = uid,
                    profile = initialProfile,
                    loading = true,
                ),
            )
        }
        anchorJob = viewModelScope.launch {
            val acctEpoch = accountEpoch
            val creds = session.primaryCredentials()
            try {
                val profile = try {
                    session.anchor.profile(uid, creds)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    session.reportIfLoginExpired(creds, e)
                    null
                } ?: initialProfile
                val albumsPage = session.anchor.albums(uid, creds, page = 1, pageSize = 20)
                _state.update { cur ->
                    if (cur.anchor?.uid != uid) return@update cur
                    cur.copy(
                        anchor = cur.anchor.copy(
                            profile = profile,
                            albums = albumsPage.items,
                            albumsPage = 1,
                            albumsHasMore = albumsPage.hasMore,
                            loading = false,
                            error = null,
                        ),
                    )
                }
                if (creds != null && creds.uid != uid) {
                    launch {
                        val followed = try {
                            session.library.isFollowing(creds, uid)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            session.reportIfLoginExpired(creds, e)
                            null
                        }
                        if (followed != null && acctEpoch == accountEpoch) {
                            _state.update { cur ->
                                if (cur.anchor?.uid != uid) return@update cur
                                cur.copy(anchor = cur.anchor.copy(following = followed))
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { cur ->
                    if (cur.anchor?.uid != uid) return@update cur
                    cur.copy(
                        anchor = cur.anchor.copy(
                            loading = false,
                            error = XimalayaErrorMapper.messageFor(e),
                        ),
                    )
                }
            }
        }
    }

    fun selectAnchorTab(tab: XmlyAnchorTab) {
        val anchor = _state.value.anchor ?: return
        _state.update { cur ->
            cur.copy(anchor = cur.anchor?.copy(tab = tab))
        }
        when (tab) {
            XmlyAnchorTab.ALBUMS -> Unit
            XmlyAnchorTab.TRACKS -> if (anchor.tracks.isEmpty()) loadAnchorTracks(reset = true)
            XmlyAnchorTab.FOLLOWINGS -> if (anchor.followings.isEmpty()) loadAnchorFollowings(reset = true)
        }
    }

    fun toggleFollowAnchor() {
        val anchor = _state.value.anchor ?: return
        if (anchor.togglingFollow) return
        val acctEpoch = accountEpoch
        viewModelScope.launch {
            val creds = session.primaryCredentials()
            if (creds == null) {
                _state.update { it.copy(message = "请先登录喜马拉雅账号以关注主播") }
                return@launch
            }
            val nextFollow = anchor.following != true
            _state.update { cur ->
                if (cur.anchor?.uid != anchor.uid) return@update cur
                cur.copy(anchor = cur.anchor.copy(togglingFollow = true))
            }
            try {
                session.library.setFollowing(creds, anchor.uid, nextFollow)
                if (acctEpoch != accountEpoch) return@launch
                _state.update { cur ->
                    if (cur.anchor?.uid != anchor.uid) return@update cur
                    cur.copy(
                        anchor = cur.anchor.copy(following = nextFollow, togglingFollow = false),
                        message = if (nextFollow) "已关注主播" else "已取消关注",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { cur ->
                    cur.copy(
                        anchor = cur.anchor?.copy(togglingFollow = false),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun setAnchorAlbumQuery(query: String) {
        if (query.isBlank()) {
            anchorAlbumSearchJob?.cancel()
        }
        _state.update { cur ->
            cur.copy(
                anchor = cur.anchor?.copy(
                    albumQuery = query,
                    albumSearchResults = if (query.isBlank()) null else cur.anchor.albumSearchResults,
                    searchingAlbums = if (query.isBlank()) false else cur.anchor.searchingAlbums,
                ),
            )
        }
    }

    fun submitAnchorAlbumSearch() {
        val anchor = _state.value.anchor ?: return
        val q = anchor.albumQuery.trim()
        if (q.isEmpty()) return
        val uid = anchor.uid
        anchorAlbumSearchJob?.cancel()
        anchorAlbumSearchJob = viewModelScope.launch {
            _state.update { cur ->
                if (cur.anchor?.uid != uid) return@update cur
                cur.copy(anchor = cur.anchor.copy(searchingAlbums = true))
            }
            try {
                val res = session.anchor.searchAlbums(uid, q, page = 1, pageSize = 20)
                _state.update { cur ->
                    if (cur.anchor?.uid != uid || cur.anchor.albumQuery.trim() != q) return@update cur
                    cur.copy(
                        anchor = cur.anchor.copy(
                            albumSearchResults = res.items,
                            searchingAlbums = false,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { cur ->
                    if (cur.anchor?.uid != uid || cur.anchor.albumQuery.trim() != q) return@update cur
                    cur.copy(
                        anchor = cur.anchor.copy(searchingAlbums = false),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun loadMoreAnchorAlbums() {
        val anchor = _state.value.anchor ?: return
        if (anchor.loading || anchor.loadingMore || !anchor.albumsHasMore) return
        val nextPage = anchor.albumsPage + 1
        anchorLoadMoreJob?.cancel()
        anchorLoadMoreJob = viewModelScope.launch {
            _state.update { cur ->
                if (cur.anchor?.uid != anchor.uid) return@update cur
                cur.copy(anchor = cur.anchor.copy(loadingMore = true))
            }
            val creds = session.primaryCredentials()
            try {
                val res = session.anchor.albums(anchor.uid, creds, page = nextPage, pageSize = 20)
                _state.update { cur ->
                    if (cur.anchor?.uid != anchor.uid) return@update cur
                    cur.copy(
                        anchor = cur.anchor.copy(
                            albums = (cur.anchor.albums + res.items).distinctBy { it.album.id },
                            albumsPage = nextPage,
                            albumsHasMore = res.hasMore,
                            loadingMore = false,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.reportIfLoginExpired(creds, e)
                _state.update { cur ->
                    if (cur.anchor?.uid != anchor.uid) return@update cur
                    cur.copy(
                        anchor = cur.anchor.copy(loadingMore = false),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun loadAnchorTracks(reset: Boolean) {
        val anchor = _state.value.anchor ?: return
        if (!reset && (anchor.loading || anchor.loadingMore || !anchor.tracksHasMore)) return
        val nextPage = if (reset) 1 else anchor.tracksPage + 1
        anchorLoadMoreJob?.cancel()
        anchorLoadMoreJob = viewModelScope.launch {
            _state.update { cur ->
                if (cur.anchor?.uid != anchor.uid) return@update cur
                cur.copy(anchor = cur.anchor.copy(loadingMore = true))
            }
            try {
                val res = session.anchor.tracks(anchor.uid, page = nextPage, pageSize = 20)
                _state.update { cur ->
                    if (cur.anchor?.uid != anchor.uid) return@update cur
                    val merged = if (reset) res.items else (cur.anchor.tracks + res.items).distinctBy { it.id }
                    cur.copy(
                        anchor = cur.anchor.copy(
                            tracks = merged,
                            tracksPage = nextPage,
                            tracksHasMore = res.hasMore,
                            loadingMore = false,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { cur ->
                    if (cur.anchor?.uid != anchor.uid) return@update cur
                    cur.copy(
                        anchor = cur.anchor.copy(loadingMore = false),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun loadAnchorFollowings(reset: Boolean) {
        val anchor = _state.value.anchor ?: return
        if (!reset && (anchor.loading || anchor.loadingMore || !anchor.followingsHasMore)) return
        val nextPage = if (reset) 1 else anchor.followingsPage + 1
        anchorLoadMoreJob?.cancel()
        anchorLoadMoreJob = viewModelScope.launch {
            _state.update { cur ->
                if (cur.anchor?.uid != anchor.uid) return@update cur
                cur.copy(anchor = cur.anchor.copy(loadingMore = true))
            }
            try {
                val res = session.anchor.followings(anchor.uid, page = nextPage)
                _state.update { cur ->
                    if (cur.anchor?.uid != anchor.uid) return@update cur
                    val merged = if (reset) res.items else (cur.anchor.followings + res.items).distinctBy { it.uid }
                    cur.copy(
                        anchor = cur.anchor.copy(
                            followings = merged,
                            followingsPage = nextPage,
                            followingsHasMore = res.hasMore,
                            loadingMore = false,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { cur ->
                    if (cur.anchor?.uid != anchor.uid) return@update cur
                    cur.copy(
                        anchor = cur.anchor.copy(loadingMore = false),
                        message = XimalayaErrorMapper.messageFor(e),
                    )
                }
            }
        }
    }

    fun navigateBack(): Boolean {
        val cur = _state.value
        return when {
            cur.anchor != null -> {
                anchorJob?.cancel()
                anchorAlbumSearchJob?.cancel()
                anchorLoadMoreJob?.cancel()
                _state.update { it.copy(anchor = null) }
                true
            }
            cur.album != null -> {
                albumJob?.cancel()
                albumLoadMoreJob?.cancel()
                episodeSearchJob?.cancel()
                _state.update { it.copy(album = null) }
                true
            }
            cur.hasSearched -> {
                clearSearch()
                true
            }
            else -> false
        }
    }

    fun resetNested() {
        anchorJob?.cancel()
        anchorAlbumSearchJob?.cancel()
        anchorLoadMoreJob?.cancel()
        albumJob?.cancel()
        albumLoadMoreJob?.cancel()
        episodeSearchJob?.cancel()
        _state.update { it.copy(anchor = null, album = null) }
    }

    private fun stripHtmlToText(html: String): String = html
        .replace(Regex("<(?:br|/p|/div|/li)\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")

    companion object {
        private const val MAX_IMPORT_PAGES = 5
    }
}
