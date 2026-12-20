package com.tingxia.app.music.ui

import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxMediaHairlineDivider
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance

import androidx.compose.material.icons.outlined.Info

import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.tingxia.app.ui.components.LibraryStart
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxCheckCircle
import com.tingxia.app.ui.designsystem.TxDetailTopBar
import com.tingxia.app.ui.designsystem.TxDropdownDivider
import com.tingxia.app.ui.designsystem.TxDropdownMenu
import com.tingxia.app.ui.designsystem.TxDropdownMenuItem
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxSheetDivider
import com.tingxia.app.ui.designsystem.TxSheetGroup
import com.tingxia.app.ui.designsystem.TxSheetHeader
import com.tingxia.app.ui.designsystem.TxTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.data.MusicLibraryRepository
import com.tingxia.app.music.data.MusicCollection
import com.tingxia.app.music.data.MusicPlaylistEntity
import com.tingxia.app.music.data.MusicTrackSummary
import com.tingxia.app.music.model.highestQualityLabel
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.ui.components.EmptyState
import com.tingxia.app.ui.components.TxChip
import com.tingxia.app.ui.components.TxSearchField
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.cardBorderColor
import com.tingxia.app.ui.theme.cardSurfaceColor
import com.tingxia.app.ui.theme.contrastInk
import com.tingxia.app.ui.theme.rememberCoverAccent
import androidx.compose.ui.graphics.lerp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle

enum class MusicLibraryTab {
    ALL,
    SONGS,
    PLAYLISTS,
    LIKES,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicLibraryScreen(
    viewModel: MusicViewModel,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
    startPlayback: (() -> Unit) -> Unit,
    onOpenPlugins: () -> Unit = {},
    embedded: Boolean = false,
    isActivePage: Boolean = true,
    libraryTab: MusicLibraryTab = MusicLibraryTab.ALL,
    remoteFavorites: List<MusicCollection> = emptyList(),
    onOpenRemoteFavorite: (MusicCollection) -> Unit = {},
    onOnlineSearch: (() -> Unit)? = null,
    tools: MusicToolsViewModel = androidx.hilt.navigation.compose.hiltViewModel(),
) {
    LaunchedEffect(viewModel) { viewModel.ensureBuiltinSources() }
    val library by viewModel.tracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val likes by viewModel.liked.collectAsStateWithLifecycle()
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    val playlistSummaries by viewModel.playlistSummaries.collectAsStateWithLifecycle()
    val selected by viewModel.selectedPlaylist.collectAsStateWithLifecycle()
    val playlistTracks by viewModel.playlistTracks.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val saved by viewModel.savedQueue.collectAsStateWithLifecycle()
    val importing by viewModel.importState.collectAsStateWithLifecycle()
    val deletingTrack by viewModel.deletingTrack.collectAsStateWithLifecycle()
    val bulkBusy by viewModel.bulkBusy.collectAsStateWithLifecycle()
    var librarySort by rememberSaveable(selected) { mutableIntStateOf(0) }
    var selectingTracks by remember(selected) { mutableStateOf(false) }
    var selectedTracks by remember(selected) { mutableStateOf(emptySet<String>()) }
    var bulkDelete by remember { mutableStateOf(false) }
    var bulkPlaylist by remember { mutableStateOf(false) }

    var query by rememberSaveable(selected) { mutableStateOf("") }
    var online by rememberSaveable { mutableStateOf(false) }
    var librarySearchOpen by rememberSaveable(selected) { mutableStateOf(false) }
    var platform by rememberSaveable(selected) { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf<String?>(null) }
    var rename by remember { mutableStateOf(false) }
    var confirmDeletePlaylist by remember { mutableStateOf(false) }
    var playlistCoverDialog by remember { mutableStateOf(false) }
    var playlistCoverUrl by remember { mutableStateOf("") }
    var playlistSortDialog by remember { mutableStateOf(false) }
    var deleteTrack by remember { mutableStateOf<MusicTrackSummary?>(null) }
    var downloadSongs by remember { mutableStateOf<List<MusicItem>>(emptyList()) }
    var addToPlaylist by remember { mutableStateOf<MusicItem?>(null) }

    val playlistName = if (selected == MusicLibraryRepository.LIKES_ID) {
        "我喜欢"
    } else {
        playlists.firstOrNull { it.id == selected }?.name
    }
    val baseRows = when {
        selected != null -> playlistTracks
        libraryTab == MusicLibraryTab.LIKES -> likedTracks
        else -> library
    }
    LaunchedEffect(baseRows) { selectedTracks = selectedTracks.intersect(baseRows.mapTo(mutableSetOf()) { it.id }) }
    val hasMultiplePlatforms = remember(baseRows) {
        baseRows.map { it.platform }.distinct().size > 1
    }
    val rows = remember(baseRows, platform, query, librarySort) {
        baseRows.filter {
            (platform == null || it.platform == platform) &&
                (query.isBlank() || it.displayTitle.contains(query, true) || it.displayArtist.contains(query, true))
        }.let { filtered -> when (librarySort) {
            1 -> filtered.sortedBy { it.displayTitle.lowercase() }
            2 -> filtered.sortedBy { it.displayArtist.lowercase() }
            else -> filtered
        } }
    }
    val topBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val shortScreen = LocalConfiguration.current.screenHeightDp < 440

    BackHandler(isActivePage && (selected != null || online)) {
        if (selected != null) {
            viewModel.selectedPlaylist.value = null
        } else if (online) {
            online = false
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(topBarScrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            if (!embedded) {
                val dock = LocalDockHeight.current
                MusicToolsSnackbarHost(
                    tools = tools,
                    enabled = isActivePage,
                    modifier = if (dock > 0.dp) Modifier.padding(bottom = dock + 6.dp) else Modifier.navigationBarsPadding(),
                )
            }
        },
        topBar = {
            if (!embedded || selected != null) {
                val barTitle = when {
                    selected != null -> playlistName ?: "歌单"
                    online -> "搜索音乐"
                    else -> "音乐"
                }
                val barBack: (() -> Unit)? = when {
                    selected != null -> { { viewModel.selectedPlaylist.value = null } }
                    online -> { { online = false } }
                    else -> null
                }
                TxDetailTopBar(
                    title = barTitle,
                    onBack = barBack,
                    applyStatusBarsPadding = !embedded,
                    showDivider = selected != null || online,
                    actions = {
                        if (selected == null && !online) {
                            IconButton(onClick = { onOnlineSearch?.invoke() ?: run { online = true } }) {
                                Icon(
                                    AppIcons.Search,
                                    contentDescription = "搜索在线音乐",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                        selected?.let { id ->
                            val entity = playlists.firstOrNull { it.id == id }
                            MusicPlaylistToolsMenu(
                                id,
                                playlistName.orEmpty(),
                                entity?.remoteCollection != null,
                                entity?.paused == true,
                                tools,
                                onCover = if (id == MusicLibraryRepository.LIKES_ID) null else {
                                    { playlistCoverUrl = entity?.customCover.orEmpty(); playlistCoverDialog = true }
                                },
                                onRename = if (id == MusicLibraryRepository.LIKES_ID) null else {
                                    { rename = true; editName = playlistName.orEmpty() }
                                },
                                onDelete = if (id == MusicLibraryRepository.LIKES_ID) null else {
                                    { confirmDeletePlaylist = true }
                                },
                            )
                        }
                        if (!embedded) {
                            IconButton(onClick = onOpenSettings) {
                                Icon(
                                    AppIcons.Settings,
                                    contentDescription = "设置",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!embedded && isActivePage) MusicToolsProgressBanner(tools)
            playlists.firstOrNull { it.id == selected }?.takeIf { it.remoteCollection != null }?.let { synced ->
                Text(if (synced.paused) "自动更新已暂停 · 可在歌单菜单中同步" else "已订阅更新 · 自动补充新歌", Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                synced.syncError?.let { Text(it, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
            if (online && selected == null) {
                MusicSearchPanel(
                    viewModel = viewModel,
                    onOpenPlugins = onOpenPlugins,
                    modifier = Modifier.weight(1f),
                )
            } else if (selected == null && libraryTab == MusicLibraryTab.PLAYLISTS) {
                val userPlaylists = remember(playlists) { playlists.filter { it.id != MusicLibraryRepository.LIKES_ID } }
                val userPlaylistPairs = remember(userPlaylists) { userPlaylists.chunked(2) }
                val remoteFavoritePairs = remember(remoteFavorites) { remoteFavorites.chunked(2) }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 10.dp,
                        bottom = rememberBottomBarClearance(24.dp),
                    ),
                ) {
                    item(key = "my_playlists_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (userPlaylists.isNotEmpty()) "自建 ${userPlaylists.size} 张" else "自建歌单",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.5.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (userPlaylists.size > 1) {
                                Text(
                                    text = "排序",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { playlistSortDialog = true }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                            Text(
                                text = "+ 新建",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        rename = false
                                        editName = ""
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }

                    if (userPlaylists.isEmpty()) {
                        item(key = "empty_user_playlists") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "还没有自建歌单",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "创建歌单整理你的常听曲目，或在乐馆收藏喜欢的歌单。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { rename = false; editName = "" },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onSurface,
                                            contentColor = MaterialTheme.colorScheme.surface,
                                        ),
                                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                    ) { Text("新建歌单") }
                                    if (onOnlineSearch != null) {
                                        Surface(
                                            onClick = onOnlineSearch,
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                             border = androidx.compose.foundation.BorderStroke(
                                                 0.6.dp,
                                                 MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                             ),
                                        ) {
                                            Text(
                                                "去乐馆看看",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        items(
                            items = userPlaylistPairs,
                            key = { pair -> "pl_pair:${pair.joinToString(":") { it.id.toString() }}" },
                        ) { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                pair.forEach { playlist ->
                                    UserPlaylistGalleryTile(
                                        name = playlist.name,
                                        summary = playlistSummaries[playlist.id] ?: PlaylistVisualSummary(),
                                        onClick = { viewModel.selectedPlaylist.value = playlist.id },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (remoteFavorites.isNotEmpty()) {
                        item(key = "remote_favorites_band") {
                            TxSectionBand(
                                modifier = Modifier
                                    .padding(top = 4.dp, bottom = 18.dp)
                                    .musicFullBleedHorizontal(20.dp),
                            )
                            Text(
                                text = "收藏的在线歌单 · ${remoteFavorites.size}",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                modifier = Modifier.padding(bottom = 14.dp),
                            )
                        }
                        items(
                            items = remoteFavoritePairs,
                            key = { pair -> "fav_pair:${pair.joinToString("|") { it.key }}" },
                        ) { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                pair.forEach { entry ->
                                    CollectionCard(
                                        entry.item,
                                        Modifier.weight(1f),
                                        "已收藏",
                                    ) { onOpenRemoteFavorite(entry) }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else if (selected == null && libraryTab == MusicLibraryTab.LIKES && likedTracks.isEmpty() && query.isBlank()) {
                LibraryStart(
                    title = "还没有喜欢的歌曲",
                    books = false,
                    body = "在播放器或曲目菜单中点亮红心，你喜欢的歌曲会汇集在这里。",
                    primaryLabel = "去乐馆找歌",
                    secondaryLabel = "管理音乐源",
                    onPrimary = { onOnlineSearch?.invoke() ?: run { online = true } },
                    onSecondary = onOpenPlugins,
                    modifier = Modifier.weight(1f),
                )
            } else if (selected == null && library.isEmpty() && saved == null &&
                (libraryTab == MusicLibraryTab.SONGS || playlists.none { it.id != MusicLibraryRepository.LIKES_ID }) &&
                query.isBlank() && platform == null
            ) {
                LibraryStart(
                    title = "音乐库还是空的",
                    books = false,
                    body = "去乐馆发现歌单与榜单，或直接搜歌加入你的曲库。",
                    primaryLabel = "去乐馆找歌",
                    secondaryLabel = "管理音乐源",
                    onPrimary = { onOnlineSearch?.invoke() ?: run { online = true } },
                    onSecondary = onOpenPlugins,
                    extraAction = {
                        TextButton(onClick = { rename = false; editName = "" }) {
                            Text("新建歌单", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            } else {
                val userPlaylistsAll = remember(playlists) { playlists.filter { it.id != MusicLibraryRepository.LIKES_ID } }
                key(selected, libraryTab) {
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 6.dp,
                        bottom = rememberBottomBarClearance(24.dp),
                    ),
                ) {
                    if (selected != null) {
                        item(key = "playlist_header") {
                            PlaylistDetailHeader(
                                name = playlistName ?: "歌单",
                                isFavorite = selected == MusicLibraryRepository.LIKES_ID,
                                tracks = baseRows,
                                customCover = playlists.firstOrNull { it.id == selected }?.customCover,
                                compact = shortScreen,
                                onPlayAll = {
                                    startPlayback {
                                        viewModel.play(rows.ifEmpty { baseRows })
                                        onOpenPlayer()
                                    }
                                },
                                onShuffleAll = {
                                    startPlayback {
                                        viewModel.playShuffled(rows.ifEmpty { baseRows })
                                        onOpenPlayer()
                                    }
                                },
                                modifier = Modifier.padding(bottom = 16.dp),
                            )
                        }
                    }

                    if ((baseRows.isNotEmpty() && (selected != null || librarySearchOpen)) || query.isNotBlank()) {
                        item(key = "library_search") {
                            TxSearchField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = if (selected == null) "筛选本地音乐" else "筛选当前歌单",
                                onClear = { query = "" },
                                clearContentDescription = "清除搜索",
                                shape = RoundedCornerShape(12.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                            )
                        }
                    }

                    if (selected == null && query.isBlank()) {
                        if (libraryTab != MusicLibraryTab.LIKES && !playback.hasMedia && saved != null) {
                            item(key = "resume_queue_strip") {
                                ResumeMusicQueueStrip(
                                    currentItem = saved!!.current.item,
                                    queueSize = saved!!.entries.size,
                                    positionMs = saved!!.positionMs,
                                    onResume = {
                                        startPlayback {
                                            viewModel.resume()
                                            onOpenPlayer()
                                        }
                                    },
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                                TxMediaHairlineDivider(startIndent = 0.dp, endIndent = 0.dp)
                            }
                        }

                        if (libraryTab == MusicLibraryTab.ALL) {
                            // Legacy combined layout when not hosted inside dedicated 曲库/歌单/喜欢 tabs
                            item(key = "library_shortcuts") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                MusicLibraryShortcutRow(
                                    icon = Icons.Rounded.FavoriteBorder,
                                    label = "我喜欢",
                                    count = "${likes.size}",
                                    onClick = { viewModel.selectedPlaylist.value = MusicLibraryRepository.LIKES_ID },
                                )
                                TxMediaHairlineDivider(startIndent = 34.dp, endIndent = 0.dp)
                                MusicLibraryShortcutRow(
                                    icon = Icons.Outlined.LibraryMusic,
                                    label = "全部曲目",
                                    count = "${library.size}",
                                    onClick = {
                                        if (library.isNotEmpty()) {
                                            startPlayback {
                                                viewModel.play(library)
                                                onOpenPlayer()
                                            }
                                        } else {
                                            onOnlineSearch?.invoke() ?: run { online = true }
                                        }
                                    },
                                )
                                TxMediaHairlineDivider(startIndent = 34.dp, endIndent = 0.dp)
                                MusicLibraryShortcutRow(
                                    icon = AppIcons.Add,
                                    label = "新建歌单",
                                    count = if (userPlaylistsAll.isNotEmpty()) "${userPlaylistsAll.size} 张" else "",
                                    onClick = {
                                        rename = false
                                        editName = ""
                                    },
                                )
                            }
                            TxSectionBand(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .musicFullBleedHorizontal(20.dp),
                            )
                            }

                            // 2-Column 1:1 Playlist Gallery ("我的歌单")
                            if (userPlaylistsAll.isNotEmpty()) {
                                item(key = "playlists_shelf") {
                                Column(modifier = Modifier.padding(top = 18.dp, bottom = 18.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "我的歌单",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = (-0.2).sp,
                                            ),
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (userPlaylistsAll.size > 1) {
                                            Text(
                                                text = "排序",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { playlistSortDialog = true }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                            )
                                        }
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                        userPlaylistsAll.chunked(2).forEach { pair ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                            ) {
                                                pair.forEach { playlist ->
                                                    UserPlaylistGalleryTile(
                                                        name = playlist.name,
                                                        summary = playlistSummaries[playlist.id] ?: PlaylistVisualSummary(),
                                                        onClick = { viewModel.selectedPlaylist.value = playlist.id },
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                                TxSectionBand(modifier = Modifier.musicFullBleedHorizontal(20.dp))
                                }
                            }
                        }
                    }

                    if (selected != null && baseRows.isNotEmpty()) {
                        item(key = "playlist_tools_row") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "歌曲 · ${rows.size}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    MusicCompactLibraryActions(
                                        sort = librarySort,
                                        onSort = { librarySort = it },
                                        selecting = selectingTracks,
                                        onToggleSelect = {
                                            if (selectingTracks) {
                                                selectingTracks = false
                                                selectedTracks = emptySet()
                                            } else {
                                                selectingTracks = true
                                            }
                                        },
                                        busy = bulkBusy,
                                    )
                                }
                            }
                        }
                    }

                    if (selected == null && (baseRows.isNotEmpty() || query.isNotBlank() || platform != null)) {
                        item(key = "songs_header") {
                            var libraryToolsMenu by remember { mutableStateOf(false) }
                            Column(
                                modifier = Modifier.padding(
                                    top = if (libraryTab == MusicLibraryTab.ALL) 16.dp else 4.dp,
                                    bottom = 4.dp,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = if (libraryTab == MusicLibraryTab.ALL) "曲目 · ${rows.size}" else "共 ${rows.size} 首",
                                        modifier = Modifier.weight(1f),
                                        style = if (libraryTab == MusicLibraryTab.ALL) {
                                            MaterialTheme.typography.titleMedium.copy(
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = (-0.2).sp,
                                                fontFeatureSettings = "tnum",
                                            )
                                        } else {
                                            MaterialTheme.typography.labelMedium.copy(
                                                fontSize = 12.5.sp,
                                                fontFeatureSettings = "tnum",
                                            )
                                        },
                                        color = if (libraryTab == MusicLibraryTab.ALL) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (rows.isNotEmpty()) {
                                        Text(
                                            text = "播放全部",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { startPlayback { viewModel.play(rows); onOpenPlayer() } }
                                                .padding(horizontal = 6.dp, vertical = 6.dp),
                                        )
                                        IconButton(
                                            onClick = { startPlayback { viewModel.playShuffled(rows); onOpenPlayer() } },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Shuffle,
                                                "随机播放",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    if (baseRows.isNotEmpty()) {
                                        Box {
                                            IconButton(
                                                onClick = { libraryToolsMenu = true },
                                                enabled = !bulkBusy,
                                                modifier = Modifier.size(36.dp),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.MoreHoriz,
                                                    contentDescription = "排序与整理",
                                                    tint = if (librarySort != 0 || selectingTracks || librarySearchOpen) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                            TxDropdownMenu(
                                                expanded = libraryToolsMenu,
                                                onDismissRequest = { libraryToolsMenu = false },
                                            ) {
                                                TxDropdownMenuItem(
                                                    text = if (librarySearchOpen) "收起筛选" else "筛选歌曲",
                                                    leadingIcon = AppIcons.Search,
                                                    onClick = {
                                                        libraryToolsMenu = false
                                                        librarySearchOpen = !librarySearchOpen
                                                        if (!librarySearchOpen) query = ""
                                                    },
                                                )
                                                TxDropdownMenuItem(
                                                    text = if (selectingTracks) "结束批量整理" else "批量整理",
                                                    leadingIcon = Icons.Outlined.CheckCircle,
                                                    onClick = {
                                                        libraryToolsMenu = false
                                                        if (selectingTracks) {
                                                            selectingTracks = false
                                                            selectedTracks = emptySet()
                                                        } else {
                                                            selectingTracks = true
                                                        }
                                                    },
                                                )
                                                TxDropdownDivider()
                                                listOf("默认顺序", "按歌名排序", "按歌手排序").forEachIndexed { i, title ->
                                                    TxDropdownMenuItem(
                                                        text = title,
                                                        selected = librarySort == i,
                                                        onClick = {
                                                            librarySort = i
                                                            libraryToolsMenu = false
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (baseRows.isNotEmpty() && (selectingTracks || bulkBusy)) {
                        item(key = "library_batch_banner") {
                            MusicBatchSelectionBanner(
                                selecting = selectingTracks,
                                selectedCount = selectedTracks.size,
                                onAll = { selectedTracks = rows.mapTo(mutableSetOf()) { it.id } },
                                onCancel = { selectingTracks = false; selectedTracks = emptySet() },
                                onAdd = { bulkPlaylist = true },
                                onDelete = { bulkDelete = true },
                                onRemoveFromPlaylist = selected?.let { id ->
                                    {
                                        viewModel.removeManyFromPlaylist(id, selectedTracks.toList())
                                        selectedTracks = emptySet()
                                    }
                                },
                                busy = bulkBusy,
                                onCancelOperation = viewModel::cancelBulk,
                            )
                        }
                    }

                    if (rows.isEmpty()) {
                        item(key = "empty_tracks") {
                            EmptyState(
                                icon = Icons.Outlined.LibraryMusic,
                                title = when {
                                    query.isNotBlank() || platform != null -> "没有找到匹配的歌曲"
                                    selected == null -> "收藏你的第一首歌"
                                    else -> "歌单里还没有歌曲"
                                },
                                body = when {
                                    query.isNotBlank() || platform != null -> "换个关键词试试"
                                    selected == null -> "选择音乐来源，搜索喜欢的音乐。"
                                    else -> "在歌曲右侧菜单中选择「加入歌单」即可添加"
                                },
                                action = if (selected == null && query.isBlank() && platform == null) {
                                    {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Button(
                                                onClick = { onOnlineSearch?.invoke() ?: run { online = true } },
                                                shape = CircleShape,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = MaterialTheme.colorScheme.onSurface,
                                                    contentColor = MaterialTheme.colorScheme.surface,
                                                ),
                                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                            ) {
                                                Icon(AppIcons.Search, null, Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("搜索音乐")
                                            }
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    } else {
                        itemsIndexed(rows, key = { _, track -> track.id }) { index, track ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 60.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                            var menu by remember { mutableStateOf(false) }
                            val isTrackActive = playback.hasMedia && playback.item?.stableId == track.id
                            val isTrackLiked = track.id in likes
                            MusicTrackRow(
                                item = track.item(),
                                active = isTrackActive,
                                isPlaying = isTrackActive && playback.isPlaying,
                                liked = isTrackLiked && selected != MusicLibraryRepository.LIKES_ID && libraryTab != MusicLibraryTab.LIKES,
                                showPlatformLabel = hasMultiplePlatforms,
                                onPlay = {
                                    if (selectingTracks) selectedTracks = if (track.id in selectedTracks) selectedTracks - track.id else selectedTracks + track.id
                                    else startPlayback {
                                        viewModel.play(rows, index)
                                        onOpenPlayer()
                                    }
                                },
                            ) {
                                if (selectingTracks) {
                                    TxCheckCircle(
                                        checked = track.id in selectedTracks,
                                        onCheckedChange = { checked ->
                                            selectedTracks = if (checked) selectedTracks + track.id else selectedTracks - track.id
                                        },
                                        enabled = !bulkBusy,
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .semantics { contentDescription = "选择${track.displayTitle}" },
                                    )
                                }
                                Box {
                                    IconButton(
                                        onClick = { menu = true },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.MoreHoriz,
                                            contentDescription = "${track.displayTitle}的更多操作",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    TxDropdownMenu(
                                        expanded = menu,
                                        onDismissRequest = { menu = false },
                                    ) {
                                        TxDropdownMenuItem(
                                            text = if (isTrackLiked) "取消喜欢" else "我喜欢",
                                            leadingIcon = if (isTrackLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            selected = isTrackLiked,
                                            onClick = {
                                                menu = false
                                                viewModel.like(track.item())
                                            },
                                        )
                                        TxDropdownMenuItem(
                                            text = "下一首播放",
                                            leadingIcon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                            onClick = {
                                                menu = false
                                                viewModel.enqueue(track.item(), true)
                                            },
                                        )
                                        TxDropdownMenuItem(
                                            text = "加入队列末尾",
                                            leadingIcon = AppIcons.QueueList,
                                            onClick = {
                                                menu = false
                                                viewModel.enqueue(track.item(), false)
                                            },
                                        )
                                        TxDropdownMenuItem(
                                            text = "加入歌单",
                                            leadingIcon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                            onClick = {
                                                menu = false
                                                addToPlaylist = track.item()
                                            },
                                        )
                                        if (track.platform != MusicPlatform.LOCAL.name) {
                                            TxDropdownMenuItem(
                                                text = "下载歌曲",
                                                leadingIcon = AppIcons.Download,
                                                onClick = { menu = false; downloadSongs = listOf(track.item()) },
                                            )
                                        }
                                        if (selected != null && librarySort == 0) {
                                            TxDropdownDivider()
                                            TxDropdownMenuItem(
                                                text = "上移",
                                                leadingIcon = Icons.Rounded.KeyboardArrowUp,
                                                onClick = { menu = false; viewModel.moveInPlaylist(selected!!, track.id, -1) },
                                            )
                                            TxDropdownMenuItem(
                                                text = "下移",
                                                leadingIcon = Icons.Rounded.KeyboardArrowDown,
                                                onClick = { menu = false; viewModel.moveInPlaylist(selected!!, track.id, 1) },
                                            )
                                        }
                                        TxDropdownDivider()
                                        if (selected != null) {
                                            TxDropdownMenuItem(
                                                text = "从歌单移除",
                                                leadingIcon = Icons.Outlined.RemoveCircleOutline,
                                                destructive = true,
                                                onClick = {
                                                    menu = false
                                                    viewModel.removeFromPlaylist(selected!!, track.id)
                                                },
                                            )
                                        }
                                        TxDropdownMenuItem(
                                            text = "从资料库移除",
                                            leadingIcon = Icons.Outlined.DeleteOutline,
                                            destructive = true,
                                            enabled = deletingTrack == null,
                                            onClick = { menu = false; deleteTrack = track },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    if (downloadSongs.isNotEmpty()) MusicDownloadQualitySheet(downloadSongs, viewModel) { downloadSongs = emptyList() }
    if (playlistCoverDialog && selected != null) TxAlertDialog(
        onDismissRequest = { playlistCoverDialog = false },
        title = { Text("歌单封面") },
        text = {
            TxTextField(
                value = playlistCoverUrl,
                onValueChange = { playlistCoverUrl = it.take(4096) },
                label = "HTTPS 图片地址",
                placeholder = "https://...",
                supportingText = "留空后使用歌曲封面拼图",
            )
        },
        confirmButton = { TextButton(onClick = { viewModel.setPlaylistCover(selected!!, playlistCoverUrl.trim()); playlistCoverDialog = false }) { Text("保存") } },
        dismissButton = { TextButton(onClick = { playlistCoverDialog = false }) { Text("取消") } },
    )
    if (playlistSortDialog) TxModalSheet(onDismissRequest = { playlistSortDialog = false }) {
        val sortablePlaylists = remember(playlists) { playlists.filterNot { it.id == MusicLibraryRepository.LIKES_ID } }
        LazyColumn(
            modifier = Modifier.navigationBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                TxSheetHeader(
                    title = "歌单排序",
                    subtitle = "调整自建歌单的显示顺序",
                    onClose = { playlistSortDialog = false },
                )
            }
            item {
                TxSheetGroup {
                    sortablePlaylists.forEachIndexed { index, entry ->
                        if (index > 0) TxSheetDivider(startIndent = 46.dp)
                        TxOptionRow(
                            title = entry.name,
                            selected = false,
                            leadingIcon = Icons.Outlined.LibraryMusic,
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        enabled = index > 0,
                                        onClick = { viewModel.movePlaylist(entry.id, -1) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(Icons.Rounded.KeyboardArrowUp, "上移${entry.name}", modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(
                                        enabled = index < sortablePlaylists.size - 1,
                                        onClick = { viewModel.movePlaylist(entry.id, 1) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(Icons.Rounded.KeyboardArrowDown, "下移${entry.name}", modifier = Modifier.size(20.dp))
                                    }
                                }
                            },
                            onClick = {},
                        )
                    }
                }
            }
        }
    }
    if (isActivePage && importing.open) {
        MusicImportSheet(viewModel, startPlayback, onOpenPlayer)
    }

    deleteTrack?.let { track ->
        TxAlertDialog(
            onDismissRequest = { deleteTrack = null },
            title = { Text("从资料库移除") },
            text = { Text("移除「${track.displayTitle}」？同时移除喜欢、所有歌单和播放队列中的这首歌，并删除它的自定义资料、歌词及收听统计。以后可重新添加。") },
            confirmButton = {
                TextButton(enabled = deletingTrack == null, onClick = {
                    deleteTrack = null
                    viewModel.deleteTrack(track.id)
                }) { Text("移除", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { deleteTrack = null }) { Text("取消") } },
        )
    }

    editName?.let { name ->
        TxAlertDialog(
            onDismissRequest = { editName = null },
            title = { Text(if (rename) "重命名歌单" else "新建歌单") },
            text = {
                TxTextField(
                    value = name,
                    onValueChange = { editName = it.take(60) },
                    label = "歌单名称",
                    placeholder = "输入歌单名称",
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        if (rename) {
                            selected?.let { viewModel.renamePlaylist(it, name) }
                        } else {
                            viewModel.createPlaylist(name)
                        }
                        editName = null
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editName = null }) { Text("取消") }
            },
        )
    }

    if (bulkDelete) {
        TxAlertDialog(
            onDismissRequest = { bulkDelete = false },
            title = { Text("移除 ${selectedTracks.size} 首歌曲？") },
            text = { Text("会从喜欢、所有歌单和队列中移除，并删除自定义资料、歌词及收听统计。") },
            confirmButton = {
                TextButton(onClick = {
                    bulkDelete = false
                    viewModel.deleteTracks(selectedTracks.toList()) { selectedTracks = emptySet(); selectingTracks = false }
                }) { Text("移除", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { bulkDelete = false }) { Text("取消") } },
        )
    }
    if (bulkPlaylist) {
        val localPlaylists = remember(playlists) {
            playlists.filter { it.id != MusicLibraryRepository.LIKES_ID && it.syncMode == "LOCAL" }
        }
        TxAlertDialog(
            onDismissRequest = { bulkPlaylist = false },
            title = { Text("加入歌单") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    item(key = "likes") {
                        TxOptionRow(
                            title = "我喜欢",
                            selected = false,
                            leadingIcon = Icons.Rounded.FavoriteBorder,
                            onClick = {
                                viewModel.addManyToPlaylist(MusicLibraryRepository.LIKES_ID, selectedTracks.toList())
                                bulkPlaylist = false; selectedTracks = emptySet(); selectingTracks = false
                            },
                        )
                    }
                    items(localPlaylists, key = { it.id }) { playlist ->
                        TxOptionRow(
                            title = playlist.name,
                            selected = false,
                            leadingIcon = Icons.Outlined.LibraryMusic,
                            onClick = {
                                viewModel.addManyToPlaylist(playlist.id, selectedTracks.toList())
                                bulkPlaylist = false; selectedTracks = emptySet(); selectingTracks = false
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { bulkPlaylist = false }) { Text("取消") } },
        )
    }
    if (confirmDeletePlaylist && selected != null && selected != MusicLibraryRepository.LIKES_ID) {
        TxAlertDialog(
            onDismissRequest = { confirmDeletePlaylist = false },
            title = { Text("删除歌单") },
            text = { Text("确定删除「${playlistName.orEmpty()}」吗？歌单内的歌曲仍会保留在资料库中。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = selected!!
                        confirmDeletePlaylist = false
                        viewModel.deletePlaylist(id)
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeletePlaylist = false }) { Text("取消") }
            },
        )
    }

    addToPlaylist?.let { item ->
        PlaylistPicker(
            playlists = playlists,
            onDismiss = { addToPlaylist = null },
            onCreateNew = {
                addToPlaylist = null
                rename = false
                editName = ""
            },
        ) { id ->
            viewModel.addToPlaylist(id, item)
            addToPlaylist = null
        }
    }
}

/** Playback actions use text and familiar symbols; album artwork carries the visual weight. */
@Composable
internal fun MusicPlayShuffleRow(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onPlay, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp)) {
            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("播放全部")
        }
        TextButton(onClick = onShuffle, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp)) {
            Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("随机播放")
        }
    }
}

@Composable
private fun MusicLibraryShortcutRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    count: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.width(13.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (count.isNotBlank()) {
            Text(
                text = count,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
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
private fun ResumeMusicQueueStrip(
    currentItem: MusicItem,
    queueSize: Int,
    positionMs: Long,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onResume)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MusicArt(
            item = currentItem,
            corner = 8.dp,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "继续上次播放",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = currentItem.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            val progressHint = if (positionMs > 0) " · ${musicTime(positionMs)}" else ""
            Text(
                text = "共 $queueSize 首$progressHint",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            Icons.Rounded.PlayArrow,
            contentDescription = "继续播放上次队列",
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
private fun UserPlaylistGalleryTile(
    name: String,
    summary: PlaylistVisualSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.clickable(onClick = onClick)) {
        MusicPlaylistMosaic(
            name = name,
            covers = summary.covers,
            corner = CoverCorner.Grid,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${summary.count} 首",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

private fun Modifier.musicFullBleedHorizontal(horizontalPadding: Dp): Modifier = layout { measurable, constraints ->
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
private fun PlaylistDetailHeader(
    name: String,
    isFavorite: Boolean,
    tracks: List<MusicTrackSummary>,
    customCover: String? = null,
    compact: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = LocalAppDarkTheme.current
    val covers = remember(tracks, customCover) {
        customCover?.let { listOf(it) } ?: tracks.map { it.displayCover }.filter { it.isNotBlank() }.distinct().take(4)
    }
    val coverAccent = rememberCoverAccent(covers.firstOrNull())
    val totalMs = remember(tracks) { tracks.sumOf { it.durationMs.coerceAtLeast(0L) } }
    val durationPart = if (totalMs >= 60_000L) " · ${totalMs / 60_000L} 分钟" else ""
    val artSize = if (compact) 112.dp else 188.dp
    val artShape = RoundedCornerShape(CoverCorner.Detail)

    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .musicFullBleedHorizontal(20.dp)
                .background(
                    Brush.verticalGradient(
                        0f to coverAccent.copy(alpha = if (dark) 0.15f else 0.075f),
                        0.52f to coverAccent.copy(alpha = if (dark) 0.045f else 0.02f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            if (isFavorite && covers.isEmpty()) {
                Surface(
                    shape = artShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.size(artSize),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = LikedHeartColor,
                            modifier = Modifier.size(44.dp),
                        )
                    }
                }
            } else {
                MusicPlaylistMosaic(
                    name = name,
                    covers = covers,
                    corner = CoverCorner.Detail,
                    modifier = Modifier
                        .size(artSize)
                        .shadow(
                            elevation = if (dark) 0.dp else 14.dp,
                            shape = artShape,
                            ambientColor = coverAccent.copy(alpha = 0.28f),
                            spotColor = coverAccent.copy(alpha = 0.34f),
                        ),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                ),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${tracks.size} 首歌曲$durationPart",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (tracks.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onPlayAll,
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onBackground,
                            contentColor = MaterialTheme.colorScheme.background,
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("播放全部", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Surface(
                        onClick = onShuffleAll,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f).height(42.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("随机播放", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            TxSectionBand(modifier = Modifier.musicFullBleedHorizontal(20.dp))
        }
    }
}

@Composable
internal fun MusicTrackRow(
    item: MusicItem,
    active: Boolean,
    onPlay: () -> Unit,
    isPlaying: Boolean = false,
    liked: Boolean = false,
    showPlatformLabel: Boolean = false,
    durationBadgeOnArt: Boolean = false,
    showQualityLabel: Boolean = false,
    qualityLoading: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
) {
    val activeAccent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onPlay)
                .padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicArt(
                item = item,
                corner = 8.dp,
                activeOverlay = active,
                isPlaying = isPlaying,
                durationBadge = if (durationBadgeOnArt && item.durationMs > 0) musicTime(item.durationMs) else null,
                modifier = Modifier.size(if (durationBadgeOnArt) 56.dp else 48.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    maxLines = if (durationBadgeOnArt) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) activeAccent else MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (liked) {
                        Icon(
                            Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = LikedHeartColor,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                    val subtitle = buildList {
                        add(item.artist.ifBlank { "未知艺术家" })
                        if (showPlatformLabel) add(item.sourceLabel)
                        if (!durationBadgeOnArt && item.durationMs > 0) add(musicTime(item.durationMs))
                    }.joinToString(" · ")
                    Text(
                        text = subtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (showQualityLabel) {
                    Text(if (item.platform == MusicPlatform.LOCAL) "本地音频 · ${item.partId.uppercase()}" else if (qualityLoading) "最高音质：查询中…" else "最高音质：${item.highestQualityLabel}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary, maxLines = 1)
                }
            }
        }
        actions()
    }
}

@Composable
internal fun PlaylistPicker(
    playlists: List<MusicPlaylistEntity>,
    onDismiss: () -> Unit,
    onCreateNew: (() -> Unit)? = null,
    onSelect: (Long) -> Unit,
) {
    val local = remember(playlists) { playlists.filter { it.id != MusicLibraryRepository.LIKES_ID && it.syncMode == "LOCAL" } }
    TxAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("加入歌单") },
        text = {
            if (local.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("还没有自建歌单。")
                    if (onCreateNew != null) {
                        Button(
                            onClick = onCreateNew,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onSurface,
                                contentColor = MaterialTheme.colorScheme.surface,
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                        ) {
                            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("新建歌单")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(local, key = { it.id }) { playlist ->
                        TxOptionRow(
                            title = playlist.name,
                            selected = false,
                            leadingIcon = Icons.Outlined.LibraryMusic,
                            onClick = { onSelect(playlist.id) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicImportSheet(viewModel: MusicViewModel, startPlayback: (() -> Unit) -> Unit, onOpenPlayer: () -> Unit) {
    val state by viewModel.importState.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val item = state.preview?.items?.firstOrNull() ?: return
    var playlist by remember { mutableStateOf(false) }
    TxModalSheet(onDismissRequest = viewModel::closeImport) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(item.title, style = MaterialTheme.typography.headlineSmall)
            Text("${item.artist} · ${item.sourceLabel}")
            Text("最高音质：${item.highestQualityLabel}", style = MaterialTheme.typography.bodySmall)
            Button(
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.surface,
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                onClick = { startPlayback { viewModel.saveImport("play", onOpenPlayer) } },
            ) { Text(if (state.saving) "正在保存…" else "保存并播放") }
            TextButton(enabled = !state.saving, onClick = { viewModel.saveImport("save", onOpenPlayer) }) { Text("仅保存") }
            TextButton(enabled = !state.saving, onClick = { viewModel.saveImport("next", onOpenPlayer) }) { Text("下一首播放") }
            TextButton(enabled = !state.saving, onClick = { playlist = true }) { Text("加入歌单") }
            TextButton(onClick = viewModel::closeImport) { Text("返回搜索") }
        }
    }
    if (playlist) PlaylistPicker(playlists, { playlist = false }) {
        playlist = false; viewModel.saveImport("playlist", onOpenPlayer, it)
    }
}

internal fun musicTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) {
        "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    } else {
        "%d:%02d".format(seconds / 60, seconds % 60)
    }
}
