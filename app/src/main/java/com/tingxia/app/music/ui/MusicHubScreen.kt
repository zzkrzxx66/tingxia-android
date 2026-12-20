package com.tingxia.app.music.ui

import androidx.activity.compose.BackHandler
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.data.MusicCollectionKind
import com.tingxia.app.music.data.coverUrl
import com.tingxia.app.music.data.subtitleText
import com.tingxia.app.music.data.titleText
import com.tingxia.app.music.model.highestQualityLabel
import com.tingxia.app.music.model.musicSourceLabel
import com.tingxia.app.music.provider.MusicPluginRepository
import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxDetailTopBar
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.TxTextField
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.cardBorderColor
import com.tingxia.app.ui.theme.cardSurfaceColor
import com.tingxia.app.ui.theme.rememberCoverAccent
import io.github.marckuku.listentime.core.model.MusicItem
import io.github.marckuku.listentime.core.model.PluginMedia
import io.github.marckuku.listentime.core.plugin.InstalledPlugin
import io.github.marckuku.listentime.core.plugin.SearchType
import io.github.marckuku.listentime.core.plugin.SheetTag
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sync

enum class MusicTabSection {
    DISCOVER,
    RECOMMEND,
    RANKINGS,
    SEARCH,
    LIBRARY,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicSpaceScreen(
    section: MusicTabSection,
    viewModel: MusicViewModel,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
    startPlayback: (() -> Unit) -> Unit,
    onOpenPlugins: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    embedded: Boolean = false,
    isActivePage: Boolean = true,
    libraryTab: MusicLibraryTab = MusicLibraryTab.ALL,
    onGoToSearch: (() -> Unit)? = null,
    onGoToLibrary: (() -> Unit)? = null,
    onOpenCatalogDetail: (() -> Unit)? = null,
    catalog: MusicCatalogViewModel = hiltViewModel(),
    tools: MusicToolsViewModel = hiltViewModel(),
) {
    val plugins by catalog.plugins.collectAsStateWithLifecycle()
    val detail by catalog.detail.collectAsStateWithLifecycle()
    val favorites by catalog.favorites.collectAsStateWithLifecycle()
    val librarySelection by viewModel.selectedPlaylist.collectAsStateWithLifecycle()
    val message by catalog.message.collectAsStateWithLifecycle()
    val toolsMessage by tools.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var importing by rememberSaveable { mutableStateOf(false) }
    var rankings by rememberSaveable { mutableStateOf(false) }
    var menuSong by remember { mutableStateOf<MusicItem?>(null) }
    val installed = plugins.orEmpty().filter { it.enabled }
    val openedPlaylist by tools.openedPlaylist.collectAsStateWithLifecycle()
    val inlineDetail = if (onOpenCatalogDetail == null) detail else null

    val openCollectionEntry: (com.tingxia.app.music.data.MusicCollection) -> Unit = { entry ->
        catalog.open(entry, resetStack = onOpenCatalogDetail != null)
        onOpenCatalogDetail?.invoke()
    }
    val openMediaItem: (PluginMedia, Boolean) -> Unit = { item, isRanking ->
        catalog.open(item, ranking = isRanking, resetStack = onOpenCatalogDetail != null)
        onOpenCatalogDetail?.invoke()
    }

    LaunchedEffect(openedPlaylist, isActivePage) {
        if (isActivePage) {
            openedPlaylist?.let {
                catalog.resetDetails()
                viewModel.selectedPlaylist.value = it
                tools.openedPlaylist.value = null
                if (section != MusicTabSection.LIBRARY) onGoToLibrary?.invoke()
            }
        }
    }
    LaunchedEffect(Unit) { viewModel.ensureBuiltinSources() }
    LaunchedEffect(message, isActivePage) {
        if (isActivePage) message?.let { snackbar.showSnackbar(it); catalog.message.value = null }
    }
    LaunchedEffect(toolsMessage, isActivePage) {
        if (isActivePage) toolsMessage?.let { snackbar.showSnackbar(it); tools.message.value = null }
    }
    BackHandler(isActivePage && inlineDetail != null) { catalog.closeDetail() }

    fun play(songs: List<MusicItem>, index: Int = 0) {
        val local = songs.mapNotNull { runCatching { MusicPluginRepository.fromPlugin(it) }.getOrNull() }
        if (local.isNotEmpty()) startPlayback { viewModel.playItems(local, index); onOpenPlayer() }
    }

    val showTopBar = inlineDetail != null || (!embedded && (section != MusicTabSection.LIBRARY || librarySelection == null))
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            val dock = LocalDockHeight.current
            TxSnackbarHost(
                hostState = snackbar,
                modifier = if (dock > 0.dp) Modifier.padding(bottom = dock + 6.dp) else Modifier.navigationBarsPadding(),
            )
        },
        topBar = {
            if (showTopBar) {
                val barTitle = if (inlineDetail != null) {
                    inlineDetail.entry.item.titleText()
                } else {
                    when (section) {
                        MusicTabSection.DISCOVER -> "乐馆"
                        MusicTabSection.RECOMMEND -> "推荐"
                        MusicTabSection.RANKINGS -> "榜单"
                        MusicTabSection.SEARCH -> "搜索"
                        MusicTabSection.LIBRARY -> "曲库"
                    }
                }
                TxDetailTopBar(
                    title = barTitle,
                    onBack = if (inlineDetail != null) ({ catalog.closeDetail() }) else null,
                    applyStatusBarsPadding = !embedded,
                    showDivider = inlineDetail != null,
                    actions = {
                        if (inlineDetail == null) {
                            MusicGeneralToolsMenu(
                                tools = tools,
                                onImportLink = { importing = true },
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (isActivePage) MusicToolsProgressBanner(tools)
            when {
                inlineDetail != null -> CatalogDetailPage(inlineDetail, catalog, viewModel, ::play, { menuSong = it }, tools)
                section == MusicTabSection.DISCOVER -> CatalogDiscovery(catalog, installed, rankings, { rankings = it }, onOpenPlugins, showModeToggle = true, onOpenMedia = openMediaItem)
                section == MusicTabSection.RECOMMEND -> CatalogDiscovery(catalog, installed, rankings = false, onRankings = {}, onPlugins = onOpenPlugins, showModeToggle = false, onOpenMedia = openMediaItem)
                section == MusicTabSection.RANKINGS -> CatalogDiscovery(catalog, installed, rankings = true, onRankings = {}, onPlugins = onOpenPlugins, showModeToggle = false, onOpenMedia = openMediaItem)
                section == MusicTabSection.SEARCH -> CatalogSearchPage(catalog, installed, ::play, { menuSong = it }, onOpenPlugins, onOpenCollection = { openMediaItem(it, false) })
                else -> Column(Modifier.weight(1f)) {
                    if (libraryTab == MusicLibraryTab.ALL && librarySelection == null && favorites.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(favorites, key = { it.key }) { entry ->
                                CollectionCard(entry.item, Modifier.width(120.dp), "已收藏") {
                                    openCollectionEntry(entry)
                                }
                            }
                        }
                        TxSectionBand()
                    }
                    MusicLibraryScreen(
                        viewModel = viewModel,
                        onOpenPlayer = onOpenPlayer,
                        onOpenSettings = onOpenSettings,
                        startPlayback = startPlayback,
                        onOpenPlugins = onOpenPlugins,
                        embedded = true,
                        isActivePage = isActivePage,
                        libraryTab = libraryTab,
                        remoteFavorites = favorites,
                        onOpenRemoteFavorite = openCollectionEntry,
                        onOnlineSearch = onGoToSearch,
                        tools = tools,
                    )
                }
            }
        }
    }

    val preview by viewModel.importState.collectAsStateWithLifecycle()
    if (isActivePage && preview.open && (section != MusicTabSection.LIBRARY || inlineDetail != null)) {
        MusicImportSheet(viewModel, startPlayback, onOpenPlayer)
    }
    if (isActivePage && importing) CatalogImportDialog(catalog, installed, { importing = false }, viewModel::previewResult)
    if (isActivePage) {
        menuSong?.let { song ->
            CatalogSongMenu(
                song = song,
                player = viewModel,
                catalog = catalog,
                onDownloads = onOpenDownloads,
                resetDetailStack = onOpenCatalogDetail != null,
                onOpenDetail = onOpenCatalogDetail,
            ) { menuSong = null }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicCatalogDetailScreen(
    viewModel: MusicViewModel,
    catalog: MusicCatalogViewModel,
    tools: MusicToolsViewModel,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenDownloads: () -> Unit,
    onGoToLibrary: () -> Unit,
    startPlayback: (() -> Unit) -> Unit,
) {
    val detail by catalog.detail.collectAsStateWithLifecycle()
    val hasBackDetail by catalog.hasBackDetail.collectAsStateWithLifecycle()
    val message by catalog.message.collectAsStateWithLifecycle()
    val toolsMessage by tools.message.collectAsStateWithLifecycle()
    val openedPlaylist by tools.openedPlaylist.collectAsStateWithLifecycle()
    val preview by viewModel.importState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var menuSong by remember { mutableStateOf<MusicItem?>(null) }
    var renderedDetail by remember { mutableStateOf(detail) }
    if (detail != null) renderedDetail = detail

    val currentDetail = detail ?: renderedDetail
    if (currentDetail == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    BackHandler(enabled = hasBackDetail) {
        catalog.closeDetail()
    }
    LaunchedEffect(openedPlaylist) {
        openedPlaylist?.let {
            catalog.resetDetails()
            viewModel.selectedPlaylist.value = it
            tools.openedPlaylist.value = null
            onGoToLibrary()
        }
    }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); catalog.message.value = null }
    }
    LaunchedEffect(toolsMessage) {
        toolsMessage?.let { snackbar.showSnackbar(it); tools.message.value = null }
    }

    fun play(songs: List<MusicItem>, index: Int = 0) {
        val local = songs.mapNotNull { runCatching { MusicPluginRepository.fromPlugin(it) }.getOrNull() }
        if (local.isNotEmpty()) startPlayback { viewModel.playItems(local, index); onOpenPlayer() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            val dock = LocalDockHeight.current
            TxSnackbarHost(
                hostState = snackbar,
                modifier = if (dock == 0.dp) Modifier.navigationBarsPadding() else Modifier,
            )
        },
        topBar = {
            TxDetailTopBar(
                title = currentDetail.entry.item.titleText(),
                onBack = {
                    if (!catalog.closeDetail()) onBack()
                },
                applyStatusBarsPadding = true,
                showDivider = true,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            MusicToolsProgressBanner(tools)
            CatalogDetailPage(
                detail = currentDetail,
                vm = catalog,
                player = viewModel,
                play = ::play,
                onMenu = { menuSong = it },
                tools = tools,
                fullBleedBehindDock = false,
            )
        }
    }

    if (preview.open) {
        MusicImportSheet(viewModel, startPlayback, onOpenPlayer)
    }
    menuSong?.let { song ->
        CatalogSongMenu(
            song = song,
            player = viewModel,
            catalog = catalog,
            onDownloads = onOpenDownloads,
            resetDetailStack = false,
            onOpenDetail = null,
        ) { menuSong = null }
    }
}

/** Compatibility entry point defaulting to the Discovery section. */
@Composable
fun MusicScreen(
    viewModel: MusicViewModel,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
    startPlayback: (() -> Unit) -> Unit,
    onOpenPlugins: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    catalog: MusicCatalogViewModel = hiltViewModel(),
    tools: MusicToolsViewModel = hiltViewModel(),
) = MusicSpaceScreen(
    section = MusicTabSection.DISCOVER,
    viewModel = viewModel,
    onOpenPlayer = onOpenPlayer,
    onOpenSettings = onOpenSettings,
    startPlayback = startPlayback,
    onOpenPlugins = onOpenPlugins,
    onOpenDownloads = onOpenDownloads,
    catalog = catalog,
    tools = tools,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogDiscovery(
    vm: MusicCatalogViewModel,
    plugins: List<InstalledPlugin>,
    rankings: Boolean,
    onRankings: (Boolean) -> Unit,
    onPlugins: () -> Unit,
    showModeToggle: Boolean = true,
    onOpenMedia: (PluginMedia, Boolean) -> Unit = { item, isRanking -> vm.open(item, ranking = isRanking) },
) {
    val sources = plugins.filter { (if (rankings) "getTopLists" else "getRecommendSheetsByTag") in it.info.methods }
    val preferred by vm.source.collectAsStateWithLifecycle()
    val source = sources.firstOrNull { it.platform == preferred } ?: sources.firstOrNull()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    var tag by remember(source?.platform) { mutableStateOf<SheetTag?>(null) }
    var categories by remember { mutableStateOf(false) }
    val key = source?.let { vm.browseKey(it.platform, tag, rankings) }.orEmpty()
    val state = pages[key] ?: MusicCatalogPage()
    val gridRows = remember(state.items) { state.items.chunked(3) }
    LaunchedEffect(key) { source?.let { vm.browse(it.platform, tag, rankings) } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = if (showModeToggle) 14.dp else 8.dp, bottom = rememberBottomBarClearance(24.dp)),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Row 1: Legacy mode toggle (only shown when combined DISCOVER mode is used)
        if (showModeToggle) {
            item(key = "mode_row") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DiscoveryModeToggle(
                        rankings = rankings,
                        onSelectRankings = onRankings,
                    )
                    Spacer(Modifier.weight(1f))
                    if (!rankings && source != null && tags[source.platform]?.isEmpty == false) {
                        Surface(
                            onClick = { categories = true },
                            shape = CircleShape,
                            color = Color.Transparent,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tag?.title ?: "全部分类",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (tag != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = if (tag != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Clean bare typographic source selector (+ inline category trigger when mode toggle is elevated to top tabs).
        if (sources.isNotEmpty()) {
            item(key = "sources_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 20.dp, end = if (!showModeToggle && !rankings) 8.dp else 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(sources, key = { it.platform }) { plugin ->
                            MusicPillChip(
                                label = musicSourceLabel(plugin.platform),
                                selected = plugin == source,
                                onClick = { vm.source.value = plugin.platform },
                            )
                        }
                    }
                    if (!showModeToggle && !rankings && source != null && tags[source.platform]?.isEmpty == false) {
                        Surface(
                            onClick = { categories = true },
                            shape = CircleShape,
                            color = Color.Transparent,
                            modifier = Modifier.padding(end = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tag?.title ?: "分类",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (tag != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = if (tag != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (source == null) {
            item {
                CatalogEmpty(
                    title = "暂无${if (rankings) "榜单" else "推荐歌单"}",
                    description = "切换其他栏目，或在音乐源设置中启用支持该栏目的来源。",
                    onAction = onPlugins,
                    action = "管理音乐源",
                )
            }
        } else {
            if (state.items.isNotEmpty()) {
                if (rankings) {
                    item(key = "rankings_card_${source.platform}") {
                        val dark = LocalAppDarkTheme.current
                        val cardBg = if (dark) MaterialTheme.colorScheme.surfaceContainerLow else Color(0xFFF6F7F9)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = cardBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                                state.items.forEachIndexed { index, item ->
                                    if (index > 0) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 84.dp),
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                        )
                                    }
                                    val rankColor = when (index) {
                                        0 -> Color(0xFFE0872F)
                                        1 -> MaterialTheme.colorScheme.primary
                                        2 -> Color(0xFF8C735B)
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenMedia(item, true) }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = (index + 1).toString(),
                                            modifier = Modifier.width(26.dp),
                                            textAlign = TextAlign.Center,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontSize = 15.sp,
                                                fontWeight = if (index < 3) FontWeight.Bold else FontWeight.SemiBold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = rankColor,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        MusicAlbumCover(
                                            title = item.titleText(),
                                            coverUrl = item.coverUrl(),
                                            modifier = Modifier.size(54.dp),
                                            corner = 10.dp,
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = item.titleText(),
                                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val sub = item.subtitleText().ifBlank { musicSourceLabel(item.platform) }
                                            if (sub.isNotBlank()) {
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = sub,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        gridRows,
                        key = { rowIdx, rowItems -> "row:$rowIdx:${rowItems.firstOrNull()?.platform}:${rowItems.firstOrNull()?.id}" },
                    ) { _, rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(11.dp),
                        ) {
                            rowItems.forEach { item ->
                                CollectionCard(
                                    item = item,
                                    modifier = Modifier.weight(1f),
                                    caption = musicSourceLabel(item.platform),
                                    onClick = { onOpenMedia(item, false) },
                                )
                            }
                            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            item {
                CatalogFooter(state) {
                    vm.browse(source.platform, tag, rankings, more = true, retry = state.error != null)
                }
            }
        }
    }

    if (categories && source != null) {
        TxModalSheet(
            onDismissRequest = { categories = false },
        ) {
            LazyColumn(
                modifier = Modifier.navigationBarsPadding(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("歌单分类", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { tag = null; categories = false }) { Text("全部歌单") }
                    }
                }
                val all = tags[source.platform]
                items((all?.pinned.orEmpty() + all?.groups.orEmpty().flatMap { it.tags }).distinctBy { it.id }) { entry ->
                    val selected = tag?.id == entry.id
                    TxOptionRow(
                        title = entry.title,
                        selected = selected,
                        onClick = { tag = entry; categories = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoveryModeToggle(
    rankings: Boolean,
    onSelectRankings: (Boolean) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("精选歌单" to false, "排行榜" to true).forEach { (label, isRank) ->
            val selected = rankings == isRank
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSelectRankings(isRank) }
                    .padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun CatalogDetailPage(
    detail: MusicCatalogDetail,
    vm: MusicCatalogViewModel,
    player: MusicViewModel,
    play: (List<MusicItem>, Int) -> Unit,
    onMenu: (MusicItem) -> Unit,
    tools: MusicToolsViewModel,
    fullBleedBehindDock: Boolean = true,
) {
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    var download by remember { mutableStateOf(false) }
    var albums by remember(detail.target.key) { mutableStateOf(false) }
    val state = if (albums) detail.albums else detail.songs
    val songs = remember(detail.songs.items) { detail.songs.items.filterIsInstance<MusicItem>() }
    LaunchedEffect(detail.target.key, albums) { vm.loadDetail(albums) }
    val dock = LocalDockHeight.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(if (!fullBleedBehindDock && dock == 0.dp) Modifier.navigationBarsPadding() else Modifier),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 14.dp,
            bottom = if (fullBleedBehindDock) rememberBottomBarClearance(24.dp) else 24.dp,
        ),
    ) {
        item {
            val dark = LocalAppDarkTheme.current
            val coverUrl = detail.entry.item.coverUrl()
            val coverAccent = rememberCoverAccent(coverUrl)
            val artShape = RoundedCornerShape(CoverCorner.Detail)
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .hubFullBleedHorizontal(20.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to coverAccent.copy(alpha = if (dark) 0.15f else 0.08f),
                                0.52f to coverAccent.copy(alpha = if (dark) 0.045f else 0.022f),
                                1f to Color.Transparent,
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MusicAlbumCover(
                        title = detail.entry.item.titleText(),
                        coverUrl = coverUrl,
                        modifier = Modifier
                            .widthIn(max = 208.dp)
                            .fillMaxWidth(0.56f)
                            .aspectRatio(1f)
                            .shadow(
                                elevation = if (dark) 0.dp else 14.dp,
                                shape = artShape,
                                ambientColor = coverAccent.copy(alpha = 0.28f),
                                spotColor = coverAccent.copy(alpha = 0.34f),
                            ),
                        corner = CoverCorner.Detail,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = detail.entry.item.titleText(),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = listOf(
                        detail.entry.item.subtitleText(),
                        musicSourceLabel(detail.entry.item.platform),
                    ).filter { it.isNotBlank() }.joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            modifier = Modifier.padding(top = 5.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    val liked = favorites.any { it.key == detail.entry.key }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { play(songs, 0) },
                            enabled = songs.isNotEmpty(),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onBackground,
                                contentColor = MaterialTheme.colorScheme.background,
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                            modifier = Modifier.weight(1f).height(44.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("播放全部", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Surface(
                            onClick = { vm.toggleFavorite(detail.entry) },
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
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    if (liked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    if (liked) "已收藏" else "收藏",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        DetailBareAction(
                            icon = AppIcons.Download,
                            label = "下载",
                            enabled = songs.isNotEmpty(),
                            onClick = { download = true },
                        )
                        DetailBareAction(
                            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            label = "导入歌单",
                            enabled = songs.isNotEmpty() && detail.songs.end,
                            onClick = { vm.copyToLibrary(detail.entry, songs) },
                        )
                        if (detail.entry.kind in listOf(MusicCollectionKind.Sheet, MusicCollectionKind.Ranking)) {
                            DetailBareAction(
                                icon = Icons.Rounded.Sync,
                                label = "订阅更新",
                                onClick = { tools.follow(detail.entry) },
                            )
                        }
                    }
                    if (!detail.songs.end && songs.isNotEmpty()) {
                        Text(
                            text = "已加载 ${songs.size} 首，继续加载可导入完整歌单",
                            modifier = Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            TxSectionBand(modifier = Modifier.padding(bottom = 8.dp).hubFullBleedHorizontal(20.dp))
        }
        if (detail.entry.kind == MusicCollectionKind.Artist) {
            item {
                MusicSegmentedSwitch(
                    options = listOf("热门歌曲", "专辑"),
                    selectedIndex = if (albums) 1 else 0,
                    onSelect = { albums = it == 1 },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                )
            }
        }
        itemsIndexed(state.items, key = { index, it -> "$index:${it.platform}:${it.id}" }) { index, item ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 60.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            if (item is MusicItem) {
                CatalogSongRow(item, index, { play(songs, index) }, { onMenu(item) })
            } else {
                CollectionListRow(item) { vm.open(item) }
            }
        }
        item {
            CatalogFooter(state) { vm.loadDetail(albums, more = true, retry = state.error != null) }
        }
    }
    if (download) MusicDownloadQualitySheet(songs.map(MusicPluginRepository::fromPlugin), player) { download = false }
}

@Composable
private fun DetailBareAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val tint = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
internal fun CollectionCard(
    item: PluginMedia,
    modifier: Modifier = Modifier,
    caption: String = "",
    onClick: () -> Unit,
) {
    Column(modifier.clickable(onClick = onClick)) {
        MusicAlbumCover(
            title = item.titleText(),
            coverUrl = item.coverUrl(),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            corner = 11.dp,
        )
        Text(
            text = item.titleText(),
            modifier = Modifier.padding(top = 7.dp),
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = caption.ifBlank { item.subtitleText() },
            modifier = Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun CollectionListRow(item: PluginMedia, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MusicAlbumCover(item.titleText(), item.coverUrl(), Modifier.size(54.dp), corner = 9.dp)
        Column(Modifier.weight(1f)) {
            Text(
                item.titleText(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = item.subtitleText()
            if (sub.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun CatalogSongRow(
    song: MusicItem,
    index: Int,
    onPlay: () -> Unit,
    onMenu: () -> Unit,
    qualityLoading: Boolean = false,
    qualityLabelOverride: String? = null,
) {
    val parsedQualityLabel = remember(song, qualityLabelOverride) {
        qualityLabelOverride ?: runCatching { MusicPluginRepository.fromPlugin(song).highestQualityLabel }.getOrDefault("")
    }
    val qualityLabel = if (qualityLoading) {
        "查询中"
    } else {
        parsedQualityLabel
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MusicAlbumCover(song.title, song.artwork.orEmpty(), Modifier.size(48.dp), corner = 8.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            val subLine = buildList {
                add(song.artist.ifBlank { "未知艺术家" })
                if (qualityLabel.isNotBlank() && qualityLabel != "未知") add(qualityLabel)
            }.joinToString(" · ")
            Text(
                text = subLine,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onMenu, modifier = Modifier.size(38.dp)) {
            Icon(
                Icons.Rounded.MoreHoriz,
                contentDescription = "${song.title}的更多操作",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun Modifier.hubFullBleedHorizontal(horizontalPadding: Dp): Modifier = layout { measurable, constraints ->
    val padPx = horizontalPadding.roundToPx()
    val expanded = constraints.copy(
        maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + padPx * 2 else constraints.maxWidth,
        minWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + padPx * 2 else constraints.minWidth,
    )
    val placeable = measurable.measure(expanded)
    layout(placeable.width - padPx * 2, placeable.height) {
        placeable.place(-padPx, 0)
    }
}

@Composable
internal fun CatalogFooter(state: MusicCatalogPage, onMore: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            state.loading -> CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            state.error != null -> {
                Text(
                    state.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onMore) { Text("重试") }
            }
            state.items.isEmpty() -> Text(
                "暂无内容，可切换来源或关键词",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            !state.end -> TextButton(onClick = onMore) { Text("加载更多") }
            else -> Text(
                "已加载全部内容",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
internal fun CatalogEmpty(title: String, description: String, onAction: () -> Unit, action: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onAction,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.primary,
            ),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        ) {
            Text(action, style = MaterialTheme.typography.labelLarge)
        }
    }
}

internal fun SearchType.label() = when (this) {
    SearchType.Music -> "歌曲"
    SearchType.Sheet -> "歌单"
    SearchType.Album -> "专辑"
    SearchType.Artist -> "歌手"
    SearchType.Lyric -> "歌词"
}

@Composable
internal fun CatalogImportDialog(
    vm: MusicCatalogViewModel,
    plugins: List<InstalledPlugin>,
    onDismiss: () -> Unit,
    onSong: (com.tingxia.app.music.model.MusicItem) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var sheet by rememberSaveable { mutableStateOf(true) }
    var chosen by rememberSaveable { mutableStateOf("") }
    val capable = plugins.filter { (if (sheet) "importMusicSheet" else "importMusicItem") in it.info.methods }
    val source = capable.firstOrNull { it.platform == chosen } ?: capable.firstOrNull()
    val busy by vm.importBusy.collectAsStateWithLifecycle()
    val error by vm.importingError.collectAsStateWithLifecycle()

    TxAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("从链接导入") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MusicPillChip("歌单", sheet, { if (!busy) sheet = true }, enabled = !busy)
                    MusicPillChip("单曲", !sheet, { if (!busy) sheet = false }, enabled = !busy)
                }
                TxTextField(
                    value = text,
                    onValueChange = { text = it.take(4096) },
                    label = "粘贴分享链接或分享文字",
                    placeholder = "https://...",
                    enabled = !busy,
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(capable) { plugin ->
                        MusicPillChip(
                            label = musicSourceLabel(plugin.platform),
                            selected = source == plugin,
                            onClick = { chosen = plugin.platform },
                            enabled = !busy,
                        )
                    }
                }
                if (source == null) Text("当前没有支持此导入方式的音乐源", color = MaterialTheme.colorScheme.onSurfaceVariant)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && source != null && text.isNotBlank(),
                onClick = { vm.importLink(text, source!!.platform, sheet, onSong, onDismiss) },
            ) { Text("导入") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogSongMenu(
    song: MusicItem,
    player: MusicViewModel,
    catalog: MusicCatalogViewModel,
    @Suppress("UNUSED_PARAMETER") onDownloads: () -> Unit,
    resetDetailStack: Boolean = false,
    onOpenDetail: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var download by remember { mutableStateOf(false) }
    val liked by player.liked.collectAsStateWithLifecycle()
    val local = remember(song) { runCatching { MusicPluginRepository.fromPlugin(song) }.getOrNull() }
    TxModalSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(max = 560.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MusicAlbumCover(song.title, song.artwork.orEmpty(), Modifier.size(52.dp), corner = 9.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            song.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            if (local != null) {
                val isLiked = local.stableId in liked
                item {
                    TxOptionRow(
                        title = if (isLiked) "取消喜欢" else "加入我喜欢",
                        selected = isLiked,
                        leadingIcon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        onClick = { player.like(local); onDismiss() },
                    )
                }
                item {
                    TxOptionRow(
                        title = "下一首播放",
                        selected = false,
                        leadingIcon = AppIcons.QueueList,
                        onClick = { player.enqueue(local, true); onDismiss() },
                    )
                }
                item {
                    TxOptionRow(
                        title = "加入歌单 / 保存",
                        selected = false,
                        leadingIcon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        onClick = { player.previewResult(local); onDismiss() },
                    )
                }
                item {
                    TxOptionRow(
                        title = "下载歌曲",
                        selected = false,
                        leadingIcon = AppIcons.Download,
                        onClick = { download = true },
                    )
                }
            }
            if (catalog.repository.catalog.canFindArtist(song.platform)) {
                item {
                    TxOptionRow(
                        title = "查看歌手",
                        selected = false,
                        leadingIcon = Icons.Outlined.Person,
                        onClick = { catalog.openSongArtist(song, resetStack = resetDetailStack, onOpened = onOpenDetail); onDismiss() },
                    )
                }
            }
            if (catalog.repository.catalog.canFindAlbum(song.platform)) {
                item {
                    TxOptionRow(
                        title = "查看专辑",
                        selected = false,
                        leadingIcon = Icons.Outlined.Album,
                        onClick = { catalog.openSongAlbum(song, resetStack = resetDetailStack, onOpened = onOpenDetail); onDismiss() },
                    )
                }
            }
        }
    }
    if (download && local != null) MusicDownloadQualitySheet(listOf(local), player) { download = false; onDismiss() }
}
