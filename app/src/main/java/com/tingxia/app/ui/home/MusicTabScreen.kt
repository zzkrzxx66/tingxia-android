package com.tingxia.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.ui.CatalogImportDialog
import com.tingxia.app.music.ui.MusicCatalogViewModel
import com.tingxia.app.music.ui.MusicGeneralToolsMenu
import com.tingxia.app.music.ui.MusicLibraryTab
import com.tingxia.app.music.ui.MusicSpaceScreen
import com.tingxia.app.music.ui.MusicTabSection
import com.tingxia.app.music.ui.MusicToolsViewModel
import com.tingxia.app.music.ui.MusicViewModel

enum class MusicLibrarySubTab(val label: String) {
    SONGS("曲库"),
    PLAYLISTS("歌单"),
    LIKES("喜欢"),
}

enum class MusicDiscoverSubTab(val label: String) {
    RECOMMEND("推荐"),
    RANKINGS("榜单"),
    SEARCH("搜索"),
}

/**
 * V6 Pure Studio Light Tab 3 — 音乐 (My Music):
 * spacious 3-tab horizontal pager splitting 曲库 (Songs) · 歌单 (Playlists & Saved Collections) · 喜欢 (Likes).
 */
@Composable
fun MusicLibraryTabScreen(
    subTab: MusicLibrarySubTab,
    onSubTabChange: (MusicLibrarySubTab) -> Unit,
    musicViewModel: MusicViewModel,
    musicCatalogViewModel: MusicCatalogViewModel,
    musicToolsViewModel: MusicToolsViewModel,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenStats: () -> Unit,
    onGoToDiscoverSearch: () -> Unit,
    onOpenCatalogDetail: () -> Unit,
    startPlayback: (() -> Unit) -> Unit,
) {
    val selectedPlaylist by musicViewModel.selectedPlaylist.collectAsStateWithLifecycle()
    val plugins by musicCatalogViewModel.plugins.collectAsStateWithLifecycle()
    var importing by rememberSaveable { mutableStateOf(false) }

    val tabs = MusicLibrarySubTab.entries
    val pagerState = rememberPagerState(
        initialPage = tabs.indexOf(subTab).coerceAtLeast(0),
        pageCount = { tabs.size },
    )
    val latestSubTab by rememberUpdatedState(subTab)
    LaunchedEffect(subTab) {
        val target = tabs.indexOf(subTab).coerceAtLeast(0)
        if (pagerState.currentPage != target || pagerState.settledPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }
    LaunchedEffect(pagerState) {
        var wasScrolling = false
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .collect { (scrolling, settled) ->
                if (wasScrolling && !scrolling) {
                    val next = tabs[settled]
                    if (next != latestSubTab) onSubTabChange(next)
                }
                wasScrolling = scrolling
            }
    }

    val showingNestedScreen = selectedPlaylist != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        if (!showingNestedScreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    tabs.forEachIndexed { index, tab ->
                        EditorialHeaderTab(
                            label = tab.label,
                            selected = pagerState.targetPage == index,
                            onClick = {
                                onSubTabChange(tab)
                            },
                        )
                    }
                }
                MusicGeneralToolsMenu(
                    tools = musicToolsViewModel,
                    onImportLink = { importing = true },
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !showingNestedScreen,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            val libTab = when (tabs[page]) {
                MusicLibrarySubTab.SONGS -> MusicLibraryTab.SONGS
                MusicLibrarySubTab.PLAYLISTS -> MusicLibraryTab.PLAYLISTS
                MusicLibrarySubTab.LIKES -> MusicLibraryTab.LIKES
            }
            MusicSpaceScreen(
                section = MusicTabSection.LIBRARY,
                libraryTab = libTab,
                viewModel = musicViewModel,
                onOpenPlayer = onOpenPlayer,
                onOpenSettings = onOpenSettings,
                startPlayback = startPlayback,
                onOpenPlugins = onOpenPlugins,
                onOpenDownloads = onOpenDownloads,
                onOpenStats = onOpenStats,
                embedded = true,
                isActivePage = pagerState.currentPage == page,
                onGoToSearch = onGoToDiscoverSearch,
                onGoToLibrary = {
                    onSubTabChange(MusicLibrarySubTab.PLAYLISTS)
                },
                onOpenCatalogDetail = onOpenCatalogDetail,
                catalog = musicCatalogViewModel,
                tools = musicToolsViewModel,
            )
        }
    }

    if (importing) {
        CatalogImportDialog(
            vm = musicCatalogViewModel,
            plugins = plugins.orEmpty().filter { it.enabled },
            onDismiss = { importing = false },
            onSong = musicViewModel::previewResult,
        )
    }
}

/**
 * V6 Pure Studio Light Tab 4 — 乐馆 (Online Music Discovery & Multi-Source Search):
 * flat 3-tab horizontal pager splitting 推荐 (Curated Playlists) · 榜单 (Rankings) · 搜索 (Direct Search).
 */
@Composable
fun MusicDiscoverTabScreen(
    subTab: MusicDiscoverSubTab,
    onSubTabChange: (MusicDiscoverSubTab) -> Unit,
    musicViewModel: MusicViewModel,
    musicCatalogViewModel: MusicCatalogViewModel,
    musicToolsViewModel: MusicToolsViewModel,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenStats: () -> Unit,
    onGoToLibrary: () -> Unit,
    onOpenCatalogDetail: () -> Unit,
    startPlayback: (() -> Unit) -> Unit,
) {
    val plugins by musicCatalogViewModel.plugins.collectAsStateWithLifecycle()
    var importing by rememberSaveable { mutableStateOf(false) }

    val tabs = MusicDiscoverSubTab.entries
    val pagerState = rememberPagerState(
        initialPage = tabs.indexOf(subTab).coerceAtLeast(0),
        pageCount = { tabs.size },
    )
    val latestSubTab by rememberUpdatedState(subTab)
    LaunchedEffect(subTab) {
        val target = tabs.indexOf(subTab).coerceAtLeast(0)
        if (pagerState.currentPage != target || pagerState.settledPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }
    LaunchedEffect(pagerState) {
        var wasScrolling = false
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .collect { (scrolling, settled) ->
                if (wasScrolling && !scrolling) {
                    val next = tabs[settled]
                    if (next != latestSubTab) onSubTabChange(next)
                }
                wasScrolling = scrolling
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                tabs.forEachIndexed { index, tab ->
                    EditorialHeaderTab(
                        label = tab.label,
                        selected = pagerState.targetPage == index,
                        onClick = {
                            onSubTabChange(tab)
                        },
                    )
                }
            }
            MusicGeneralToolsMenu(
                tools = musicToolsViewModel,
                onImportLink = { importing = true },
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            val section = when (tabs[page]) {
                MusicDiscoverSubTab.RECOMMEND -> MusicTabSection.RECOMMEND
                MusicDiscoverSubTab.RANKINGS -> MusicTabSection.RANKINGS
                MusicDiscoverSubTab.SEARCH -> MusicTabSection.SEARCH
            }
            MusicSpaceScreen(
                section = section,
                viewModel = musicViewModel,
                onOpenPlayer = onOpenPlayer,
                onOpenSettings = onOpenSettings,
                startPlayback = startPlayback,
                onOpenPlugins = onOpenPlugins,
                onOpenDownloads = onOpenDownloads,
                onOpenStats = onOpenStats,
                embedded = true,
                isActivePage = pagerState.currentPage == page,
                onGoToSearch = {
                    onSubTabChange(MusicDiscoverSubTab.SEARCH)
                },
                onGoToLibrary = onGoToLibrary,
                onOpenCatalogDetail = onOpenCatalogDetail,
                catalog = musicCatalogViewModel,
                tools = musicToolsViewModel,
            )
        }
    }

    if (importing) {
        CatalogImportDialog(
            vm = musicCatalogViewModel,
            plugins = plugins.orEmpty().filter { it.enabled },
            onDismiss = { importing = false },
            onSong = musicViewModel::previewResult,
        )
    }
}
