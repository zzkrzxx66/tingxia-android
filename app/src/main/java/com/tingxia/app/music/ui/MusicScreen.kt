package com.tingxia.app.music.ui

import com.tingxia.app.ui.components.AppIcons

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.tingxia.app.ui.components.LibraryStart
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.music.data.MusicLibraryRepository
import com.tingxia.app.music.data.MusicPlaylistEntity
import com.tingxia.app.music.data.MusicTrackSummary
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.ui.components.EmptyState
import com.tingxia.app.ui.components.TxChip
import com.tingxia.app.ui.components.TxSearchField
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.contrastInk
import com.tingxia.app.ui.theme.rememberCoverAccent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(
    viewModel: MusicViewModel,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
    startPlayback: (() -> Unit) -> Unit,
) {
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
    var deleteTrack by remember { mutableStateOf<MusicTrackSummary?>(null) }
    var addToPlaylist by remember { mutableStateOf<MusicItem?>(null) }

    val playlistName = if (selected == MusicLibraryRepository.LIKES_ID) {
        "我喜欢"
    } else {
        playlists.firstOrNull { it.id == selected }?.name
    }
    val baseRows = if (selected == null) library else playlistTracks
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

    BackHandler(selected != null || online) {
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
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(horizontal = 8.dp),
                scrollBehavior = topBarScrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                ),
                navigationIcon = {
                    if (selected != null) {
                        IconButton(onClick = { viewModel.selectedPlaylist.value = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回音乐资料库")
                        }
                    } else if (online) {
                        IconButton(onClick = { online = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回音乐资料库")
                        }
                    }
                },
                title = {
                    when {
                        selected != null -> Text(
                            text = playlistName ?: "歌单",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        online -> Text(
                            text = "搜索音乐",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                        )
                        else -> Text("音乐", style = MaterialTheme.typography.headlineSmall)
                    }
                },
                actions = {
                    if (selected == null && !online) {
                        IconButton(onClick = { online = true }) {
                            Icon(
                                AppIcons.Search,
                                contentDescription = "搜索在线音乐",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    if (selected != null && selected != MusicLibraryRepository.LIKES_ID) {
                        IconButton(
                            onClick = {
                                rename = true
                                editName = playlistName.orEmpty()
                            },
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "重命名歌单",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { confirmDeletePlaylist = true }) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "删除歌单",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(onClick = viewModel::openImport) {
                        Icon(
                            AppIcons.Add,
                            contentDescription = "添加视频链接",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            AppIcons.Settings,
                            contentDescription = "设置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (online && selected == null) {
                MusicSearchPanel(
                    viewModel = viewModel,
                    onOpenImportLink = viewModel::openImport,
                    modifier = Modifier.weight(1f),
                )
            } else if (selected == null && library.isEmpty() && saved == null &&
                playlists.none { it.id != MusicLibraryRepository.LIKES_ID } &&
                query.isBlank() && platform == null
            ) {
                LibraryStart(
                    title = "收藏第一首音乐",
                    body = "搜索喜欢的歌，或从视频链接添加。",
                    primaryLabel = "搜索音乐",
                    secondaryLabel = "从链接添加",
                    onPrimary = { online = true },
                    onSecondary = viewModel::openImport,
                    extraAction = {
                        TextButton(onClick = { rename = false; editName = "" }) {
                            Text("新建歌单", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            } else {
                val listState = remember(selected) { LazyListState() }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 6.dp,
                        bottom = 28.dp,
                    ),
                ) {
                    if (selected != null) {
                        item(key = "playlist_header") {
                            PlaylistDetailHeader(
                                name = playlistName ?: "歌单",
                                isFavorite = selected == MusicLibraryRepository.LIKES_ID,
                                tracks = baseRows,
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
                        if (!playback.hasMedia && saved != null) {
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
                                    modifier = Modifier.padding(bottom = 12.dp),
                                )
                            }
                        }

                        item(key = "playlists_shelf") {
                            Column(modifier = Modifier.padding(bottom = 12.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "歌单",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                rename = false
                                                editName = ""
                                            }
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            AppIcons.Add,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(2.dp))
                                        Text(
                                            text = "新建",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }

                                val userPlaylists = playlists.filter { it.id != MusicLibraryRepository.LIKES_ID }
                                if (library.isEmpty() && userPlaylists.isEmpty()) {
                                    Surface(
                                        onClick = { viewModel.selectedPlaylist.value = MusicLibraryRepository.LIKES_ID },
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Favorite, null, Modifier.size(24.dp), tint = LikedHeartColor)
                                            Spacer(Modifier.width(14.dp))
                                            Text("我喜欢", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                            Text("${likes.size} 首", style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.width(8.dp))
                                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                } else {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        item(key = "likes_tile") {
                                            FavoritePlaylistShelfTile(likedCount = likes.size,
                                                covers = likedTracks.map { it.displayCover }.filter { it.isNotBlank() }.take(4),
                                                onClick = { viewModel.selectedPlaylist.value = MusicLibraryRepository.LIKES_ID })
                                        }
                                        items(userPlaylists, key = { it.id }) { playlist ->
                                            UserPlaylistShelfTile(name = playlist.name,
                                                summary = playlistSummaries[playlist.id] ?: PlaylistVisualSummary(),
                                                onClick = { viewModel.selectedPlaylist.value = playlist.id })
                                        }
                                    }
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
                            Column(modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "歌曲 · ${rows.size}",
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (rows.isNotEmpty()) {
                                        Surface(
                                            onClick = { startPlayback { viewModel.play(rows); onOpenPlayer() } },
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Icon(Icons.Default.PlayArrow, null, Modifier.size(16.dp))
                                                Text(
                                                    "播放全部",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { startPlayback { viewModel.playShuffled(rows); onOpenPlayer() } },
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.Shuffle,
                                                "随机播放",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(19.dp),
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
                                                    Icons.Default.MoreHoriz,
                                                    contentDescription = "排序与整理",
                                                    tint = if (librarySort != 0 || selectingTracks || librarySearchOpen) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = libraryToolsMenu,
                                                onDismissRequest = { libraryToolsMenu = false },
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text(if (librarySearchOpen) "收起筛选" else "筛选歌曲") },
                                                    leadingIcon = { Icon(AppIcons.Search, null, Modifier.size(18.dp)) },
                                                    onClick = {
                                                        libraryToolsMenu = false
                                                        librarySearchOpen = !librarySearchOpen
                                                        if (!librarySearchOpen) query = ""
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(if (selectingTracks) "结束批量整理" else "批量整理") },
                                                    leadingIcon = { Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp)) },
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
                                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                                                listOf("默认顺序", "按歌名排序", "按歌手排序").forEachIndexed { i, title ->
                                                    DropdownMenuItem(
                                                        text = { Text(title) },
                                                        leadingIcon = {
                                                            if (librarySort == i) {
                                                                Icon(Icons.Default.Check, null, Modifier.size(16.dp))
                                                            }
                                                        },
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

                                if (hasMultiplePlatforms || platform != null) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        TxChip(
                                            label = "全部",
                                            selected = platform == null,
                                            onClick = { platform = null },
                                        )
                                        MusicPlatform.entries.forEach { source ->
                                            TxChip(
                                                label = source.label,
                                                selected = platform == source.name,
                                                onClick = { platform = source.name },
                                            )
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
                                icon = Icons.Default.LibraryMusic,
                                title = when {
                                    query.isNotBlank() || platform != null -> "没有找到匹配的歌曲"
                                    selected == null -> "收藏你的第一首歌"
                                    else -> "歌单里还没有歌曲"
                                },
                                body = when {
                                    query.isNotBlank() || platform != null -> "换个关键词试试"
                                    selected == null -> "搜索喜欢的音乐，或粘贴 B 站链接。"
                                    else -> "在歌曲右侧菜单中选择「加入歌单」即可添加"
                                },
                                action = if (selected == null && query.isBlank() && platform == null) {
                                    {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Button(onClick = { online = true }, shape = MaterialTheme.shapes.small) {
                                                Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("搜索音乐")
                                            }
                                            TextButton(onClick = viewModel::openImport) {
                                                Icon(Icons.Default.Link, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("粘贴视频链接")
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
                                liked = isTrackLiked && selected != MusicLibraryRepository.LIKES_ID,
                                showPlatformLabel = hasMultiplePlatforms,
                                onPlay = {
                                    if (selectingTracks) selectedTracks = if (track.id in selectedTracks) selectedTracks - track.id else selectedTracks + track.id
                                    else startPlayback {
                                        viewModel.play(rows, index)
                                        onOpenPlayer()
                                    }
                                },
                            ) {
                                if (selectingTracks) androidx.compose.material3.Checkbox(checked = track.id in selectedTracks, modifier = Modifier.semantics { contentDescription = "选择${track.displayTitle}" },
                                    onCheckedChange = { checked -> selectedTracks = if (checked) selectedTracks + track.id else selectedTracks - track.id }, enabled = !bulkBusy)
                                Box {
                                    IconButton(
                                        onClick = { menu = true },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.MoreHoriz,
                                            contentDescription = "${track.displayTitle}的更多操作",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menu,
                                        onDismissRequest = { menu = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(if (isTrackLiked) "取消喜欢" else "我喜欢") },
                                            leadingIcon = {
                                                Icon(
                                                    if (isTrackLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                    contentDescription = null,
                                                    tint = if (isTrackLiked) LikedHeartColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            },
                                            onClick = {
                                                menu = false
                                                viewModel.like(track.item())
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("下一首播放") },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null) },
                                            onClick = {
                                                menu = false
                                                viewModel.enqueue(track.item(), true)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("加入队列末尾") },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
                                            onClick = {
                                                menu = false
                                                viewModel.enqueue(track.item(), false)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("加入歌单") },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                                            onClick = {
                                                menu = false
                                                addToPlaylist = track.item()
                                            },
                                        )
                                        if (selected != null && librarySort == 0) {
                                            DropdownMenuItem(text = { Text("上移") }, onClick = { menu = false; viewModel.moveInPlaylist(selected!!, track.id, -1) })
                                            DropdownMenuItem(text = { Text("下移") }, onClick = { menu = false; viewModel.moveInPlaylist(selected!!, track.id, 1) })
                                        }
                                        if (selected != null) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "从歌单移除",
                                                        color = MaterialTheme.colorScheme.error,
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Default.RemoveCircleOutline,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error,
                                                    )
                                                },
                                                onClick = {
                                                    menu = false
                                                    viewModel.removeFromPlaylist(selected!!, track.id)
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("从资料库移除", color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = { Icon(Icons.Default.RemoveCircleOutline, null,
                                                tint = MaterialTheme.colorScheme.error) },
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

    if (importing.open) {
        MusicImportSheet(viewModel, startPlayback, onOpenPlayer)
    }

    deleteTrack?.let { track ->
        AlertDialog(
            onDismissRequest = { deleteTrack = null },
            title = { Text("从资料库移除") },
            text = { Text("移除「${track.displayTitle}」？同时移除喜欢、所有歌单和播放队列中的这首歌，并删除它的自定义资料、歌词及收听统计。以后可重新添加。") },
            confirmButton = {
                TextButton(enabled = deletingTrack == null, onClick = {
                    deleteTrack = null
                    viewModel.deleteTrack(track.id)
                }) { Text("移除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTrack = null }) { Text("取消") } },
        )
    }

    editName?.let { name ->
        AlertDialog(
            onDismissRequest = { editName = null },
            title = { Text(if (rename) "重命名歌单" else "新建歌单") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { editName = it.take(60) },
                    label = { Text("歌单名称") },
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

    if (bulkDelete) AlertDialog(onDismissRequest = { bulkDelete = false }, title = { Text("移除 ${selectedTracks.size} 首歌曲？") },
        text = { Text("会从喜欢、所有歌单和队列中移除，并删除自定义资料、歌词及收听统计。") },
        confirmButton = { TextButton(onClick = { bulkDelete = false; viewModel.deleteTracks(selectedTracks.toList()) { selectedTracks = emptySet(); selectingTracks = false } }) { Text("移除") } },
        dismissButton = { TextButton(onClick = { bulkDelete = false }) { Text("取消") } })
    if (bulkPlaylist) AlertDialog(onDismissRequest = { bulkPlaylist = false }, title = { Text("加入歌单") },
        text = { LazyColumn {
            item(key = "likes") { TextButton(onClick = {
                viewModel.addManyToPlaylist(MusicLibraryRepository.LIKES_ID, selectedTracks.toList())
                bulkPlaylist = false; selectedTracks = emptySet(); selectingTracks = false
            }) { Text("我喜欢") } }
            items(playlists.filter { it.id != MusicLibraryRepository.LIKES_ID && it.syncMode == "LOCAL" }, key = { it.id }) { playlist ->
                TextButton(onClick = { viewModel.addManyToPlaylist(playlist.id, selectedTracks.toList()); bulkPlaylist = false; selectedTracks = emptySet(); selectingTracks = false }) { Text(playlist.name) }
            }
        } }, confirmButton = { TextButton(onClick = { bulkPlaylist = false }) { Text("取消") } })
    if (confirmDeletePlaylist && selected != null && selected != MusicLibraryRepository.LIKES_ID) {
        AlertDialog(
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
                    Text("删除", color = MaterialTheme.colorScheme.error)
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
            Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("播放全部")
        }
        TextButton(onClick = onShuffle, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp)) {
            Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("随机播放")
        }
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
    val dark = LocalAppDarkTheme.current
    val accent = rememberCoverAccent(currentItem.cover)
    Surface(
        onClick = onResume,
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = if (dark) 0.16f else 0.08f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicArt(
                item = currentItem,
                corner = 7.dp,
                modifier = Modifier.size(40.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = currentItem.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val progressHint = if (positionMs > 0) " · ${musicTime(positionMs)}" else ""
                Text(
                    text = "继续上次播放 · 共 $queueSize 首$progressHint",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = accent,
                contentColor = accent.contrastInk(),
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "继续播放上次队列",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoritePlaylistShelfTile(
    likedCount: Int,
    covers: List<String>,
    onClick: () -> Unit,
) {
    val dark = LocalAppDarkTheme.current
    Column(
        modifier = Modifier
            .width(112.dp)
            .clickable(onClick = onClick),
    ) {
        if (covers.isNotEmpty()) {
            Box(modifier = Modifier.size(112.dp)) {
                MusicPlaylistMosaic(
                    name = "我喜欢",
                    covers = covers,
                    corner = 12.dp,
                    modifier = Modifier.fillMaxSize(),
                )
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.56f),
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.24f)),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(7.dp)
                        .size(24.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Favorite,
                            contentDescription = null,
                            tint = LikedHeartColor,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    0.5.dp,
                    if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f),
                ),
                modifier = Modifier.size(112.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = null,
                        tint = LikedHeartColor,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = "我喜欢",
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "$likedCount 首",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun UserPlaylistShelfTile(
    name: String,
    summary: PlaylistVisualSummary,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(112.dp)
            .clickable(onClick = onClick),
    ) {
        MusicPlaylistMosaic(
            name = name,
            covers = summary.covers,
            corner = 12.dp,
            modifier = Modifier.size(112.dp),
        )
        Spacer(Modifier.height(7.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${summary.count} 首",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlaylistDetailHeader(
    name: String,
    isFavorite: Boolean,
    tracks: List<MusicTrackSummary>,
    compact: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = LocalAppDarkTheme.current
    val covers = remember(tracks) {
        tracks.map { it.displayCover }.filter { it.isNotBlank() }.distinct().take(4)
    }
    val totalMs = remember(tracks) { tracks.sumOf { it.durationMs.coerceAtLeast(0L) } }
    val durationPart = if (totalMs >= 60_000L) " · ${totalMs / 60_000L} 分钟" else ""

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isFavorite && covers.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.size(if (compact) 76.dp else 104.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
            } else {
                MusicPlaylistMosaic(
                    name = name,
                    covers = covers,
                    corner = 12.dp,
                    modifier = Modifier
                        .size(if (compact) 76.dp else 104.dp)
                        .shadow(8.dp, RoundedCornerShape(12.dp)),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${tracks.size} 首歌曲$durationPart",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (tracks.isNotEmpty()) {
            MusicPlayShuffleRow(
                onPlay = onPlayAll,
                onShuffle = onShuffleAll,
            )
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
    actions: @Composable RowScope.() -> Unit,
) {
    val activeAccent = if (active) rememberCoverAccent(item.cover) else MaterialTheme.colorScheme.primary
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
                            Icons.Default.Favorite,
                            contentDescription = null,
                            tint = LikedHeartColor,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                    val subtitle = buildList {
                        add(item.artist.ifBlank { "未知艺术家" })
                        if (showPlatformLabel) add(item.platform.label)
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
    val local = playlists.filter { it.id != MusicLibraryRepository.LIKES_ID && it.syncMode == "LOCAL" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("加入歌单") },
        text = {
            if (local.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("还没有自建歌单。")
                    if (onCreateNew != null) {
                        FilledTonalButton(onClick = onCreateNew) {
                            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("新建歌单")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(local, key = { it.id }) { playlist ->
                        Surface(
                            onClick = { onSelect(playlist.id) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.LibraryMusic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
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
private fun MusicImportSheet(
    viewModel: MusicViewModel,
    startPlayback: (() -> Unit) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val state by viewModel.importState.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val preview = state.preview
    var pickPlaylist by remember { mutableStateOf(false) }
    var moreActions by remember { mutableStateOf(false) }
    var showNotice by remember { mutableStateOf(false) }
    var partQuery by remember(preview) { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = viewModel::closeImport,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        // Keep the sheet anchor stable while an asynchronous preview replaces the link form.
        modifier = Modifier.fillMaxHeight(0.94f),
    ) {
        Column(
            Modifier.fillMaxWidth().weight(1f)
                .then(if (preview == null) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .imePadding().padding(horizontal = 24.dp).padding(bottom = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (preview != null) "选择曲目" else "添加音乐",
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (preview != null) {
                    TextButton(enabled = !state.saving, onClick = { viewModel.editLink(state.text) }) {
                        Text("更换链接")
                    }
                } else {
                    TextButton(onClick = {
                        val text = context.getSystemService(ClipboardManager::class.java)
                            ?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (text.isNotBlank()) { viewModel.editLink(text); viewModel.parse() }
                    }) { Text("粘贴") }
                }
            }
            if (preview == null) {
                Spacer(Modifier.height(12.dp))
                Text("粘贴 B 站视频链接，也可以输入 BV 号。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = state.text, onValueChange = viewModel::editLink,
                    label = { Text("视频链接") }, modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small, minLines = 2, maxLines = 3,
                )
                Spacer(Modifier.height(20.dp))
                if (state.loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("正在读取曲目信息…", style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.editLink(state.text) }) { Text("取消") }
                    }
                } else {
                    Button(onClick = viewModel::parse, enabled = state.text.isNotBlank(),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("读取曲目") }
                }
            } else {
                val item = preview.items[state.selected]
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    MusicArt(item = item, modifier = Modifier.size(44.dp), corner = 4.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.artist.ifBlank { item.platform.label }, style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${preview.items.size} 首 · ${item.platform.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (preview.notice != null) {
                        IconButton(onClick = { showNotice = true }) {
                            Icon(Icons.Outlined.Info, contentDescription = "来源说明",
                                modifier = Modifier.size(20.dp))
                        }
                    }
                }
                if (preview.items.size > 8) {
                    TxSearchField(value = partQuery, onValueChange = { partQuery = it },
                        placeholder = "查找曲目", onClear = { partQuery = "" },
                        shape = MaterialTheme.shapes.small, modifier = Modifier.padding(bottom = 8.dp))
                }
                val parts = remember(preview, partQuery) {
                    preview.items.mapIndexed { index, part -> index to part }.filter { (_, part) ->
                        partQuery.isBlank() || part.title.contains(partQuery, ignoreCase = true) ||
                            "p${part.partIndex}".contains(partQuery.trim(), ignoreCase = true) ||
                            part.partIndex.toString() == partQuery.trim()
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                    if (parts.isEmpty()) item {
                        Text("没有匹配的曲目", style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 24.dp))
                    }
                    items(parts, key = { it.first }) { (index, part) ->
                        val chosen = index == state.selected
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = chosen, enabled = !state.saving, role = Role.RadioButton,
                                    onClick = { viewModel.selectPart(index) })
                                .heightIn(min = 60.dp).padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (chosen) Icon(Icons.Default.Check, "已选择", Modifier.width(28.dp).size(18.dp))
                            else Text("${part.partIndex}", modifier = Modifier.width(28.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(part.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal)
                            if (part.durationMs > 0) {
                                Spacer(Modifier.width(12.dp))
                                Text(musicTime(part.durationMs), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(12.dp))
                Button(enabled = !state.saving,
                    onClick = { startPlayback { viewModel.saveImport("play", onOpenPlayer) } },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(if (state.saving) "正在保存…" else "保存并播放")
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = !state.saving,
                        onClick = { viewModel.saveImport("save", onOpenPlayer) }) { Text("仅保存") }
                    Spacer(Modifier.weight(1f))
                    Box {
                        TextButton(enabled = !state.saving, onClick = { moreActions = true }) { Text("更多操作") }
                        DropdownMenu(expanded = moreActions, onDismissRequest = { moreActions = false }) {
                            DropdownMenuItem(text = { Text("下一首播放") }, onClick = {
                                moreActions = false; viewModel.saveImport("next", onOpenPlayer)
                            })
                            DropdownMenuItem(text = { Text("加入歌单") }, onClick = {
                                moreActions = false; pickPlaylist = true
                            })
                        }
                    }
                }
            }
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 12.dp))
            }
        }
    }
    if (showNotice && preview?.notice != null) {
        AlertDialog(onDismissRequest = { showNotice = false }, title = { Text("来源说明") },
            text = { Text(preview.notice) },
            confirmButton = { TextButton(onClick = { showNotice = false }) { Text("知道了") } })
    }
    if (pickPlaylist) {
        PlaylistPicker(playlists, { pickPlaylist = false }) { id ->
            pickPlaylist = false
            viewModel.saveImport("playlist", onOpenPlayer, id)
        }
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
