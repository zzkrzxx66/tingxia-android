package com.tingxia.app.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.R
import com.tingxia.app.data.model.ShelfFilter
import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.designsystem.TxDropdownMenu
import com.tingxia.app.ui.designsystem.TxDropdownMenuItem
import com.tingxia.app.ui.shelf.FqNovelCatalogScreen
import com.tingxia.app.ui.shelf.ShelfScreen
import com.tingxia.app.ui.shelf.ShelfViewModel
import com.tingxia.app.ui.shelf.XimalayaCatalogScreen
import com.tingxia.app.ui.shelf.XimalayaCatalogViewModel
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CreateNewFolder

enum class CatalogSource(val label: String) {
    XIMALAYA("喜马拉雅"),
    FQNOVEL("番茄"),
}

/**
 * V6 Pure Studio Light Tab 1 — 听书 (My Audiobook Shelf):
 * dedicated calm shelf without nested book-store tabs, leaving full breathing room for
 * Continue Listening spotlight, 1:1 cover gallery, local search, and folder/file import.
 */
@Composable
fun BooksShelfTabScreen(
    shelfViewModel: ShelfViewModel,
    playingBookId: Long?,
    isPlaying: Boolean,
    miniPlayerBookId: Long?,
    onOpenBook: (Long) -> Unit,
    onPlayBook: (Long) -> Unit,
    onGoToBookStore: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val books by shelfViewModel.books.collectAsStateWithLifecycle()
    val shelfQuery by shelfViewModel.query.collectAsStateWithLifecycle()
    val shelfFilter by shelfViewModel.filter.collectAsStateWithLifecycle()
    val hasReauthBooks by shelfViewModel.hasReauthBooks.collectAsStateWithLifecycle()
    var shelfSearchOpen by rememberSaveable { mutableStateOf(false) }
    var importMenu by remember { mutableStateOf(false) }

    val openTree = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) shelfViewModel.importFolder(uri)
    }
    val openFiles = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        shelfViewModel.importFiles(uris)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        val filterOptions = buildList {
            add(ShelfFilter.ALL to stringResource(R.string.filter_all))
            add(ShelfFilter.IN_PROGRESS to stringResource(R.string.filter_in_progress))
            add(ShelfFilter.NOT_STARTED to stringResource(R.string.filter_not_started))
            add(ShelfFilter.COMPLETED to stringResource(R.string.filter_completed))
            if (hasReauthBooks || shelfFilter == ShelfFilter.NEEDS_REAUTH) {
                add(ShelfFilter.NEEDS_REAUTH to stringResource(R.string.needs_reauthorization))
            }
        }
        val showFilters = books.isNotEmpty() || shelfFilter != ShelfFilter.ALL || shelfSearchOpen || shelfQuery.isNotBlank()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showFilters) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(filterOptions, key = { it.first.name }) { (value, label) ->
                        EditorialHeaderTab(
                            label = label,
                            selected = shelfFilter == value,
                            onClick = { shelfViewModel.setFilter(value) },
                        )
                    }
                }
            } else {
                Text(
                    text = "听书",
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    letterSpacing = (-0.45).sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
            }
            if (showFilters) {
                IconButton(onClick = {
                    shelfSearchOpen = !shelfSearchOpen
                    if (!shelfSearchOpen) shelfViewModel.setQuery("")
                }) {
                    Icon(
                        imageVector = AppIcons.Search,
                        contentDescription = "搜索书架",
                        tint = if (shelfSearchOpen || shelfQuery.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Box {
                IconButton(onClick = { importMenu = true }) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = stringResource(R.string.import_short),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(21.dp),
                    )
                }
                TxDropdownMenu(
                    expanded = importMenu,
                    onDismissRequest = { importMenu = false },
                ) {
                    TxDropdownMenuItem(
                        text = stringResource(R.string.import_folder),
                        leadingIcon = Icons.Outlined.CreateNewFolder,
                        onClick = {
                            importMenu = false
                            openTree.launch(null)
                        },
                    )
                    TxDropdownMenuItem(
                        text = stringResource(R.string.import_multiple_audio),
                        leadingIcon = Icons.Outlined.AudioFile,
                        onClick = {
                            importMenu = false
                            openFiles.launch(arrayOf("audio/*", "application/octet-stream"))
                        },
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            ShelfScreen(
                onOpenBook = onOpenBook,
                onOpenSettings = onOpenSettings,
                onGoOnline = onGoToBookStore,
                embedded = true,
                externalSearchOpen = shelfSearchOpen,
                onExternalSearchOpenChange = { shelfSearchOpen = it },
                onPlayBook = onPlayBook,
                playingBookId = playingBookId,
                miniPlayerBookId = miniPlayerBookId,
                isPlaying = isPlaying,
                viewModel = shelfViewModel,
            )
        }
    }
}

/**
 * V6 Pure Studio Light Tab 2 — 书城 (Audiobook Discovery):
 * flat top-level editorial pager directly switching 喜马拉雅 ↔ 番茄 with a floating circular search
 * trigger in the top-right corner so the discovery feed opens immediately without a bulky search box.
 */
@Composable
fun BookStoreTabScreen(
    source: CatalogSource,
    onSourceChange: (CatalogSource) -> Unit,
    shelfViewModel: ShelfViewModel,
    ximalayaViewModel: XimalayaCatalogViewModel,
    onOpenBook: (Long) -> Unit,
    onPlayBookChapter: (bookId: Long, chapterId: Long) -> Unit,
    onNotify: (String) -> Unit,
    onOpenXimalayaAccount: () -> Unit = {},
) {
    val fqSelectedBook by shelfViewModel.fqSelectedBook.collectAsStateWithLifecycle()
    val ximalayaState by ximalayaViewModel.state.collectAsStateWithLifecycle()
    val fqHasSearched by shelfViewModel.fqHasSearched.collectAsStateWithLifecycle()
    var ximalayaSearchOpen by rememberSaveable { mutableStateOf(false) }
    var fqSearchOpen by rememberSaveable { mutableStateOf(false) }

    val pagerState = rememberPagerState(
        initialPage = if (source == CatalogSource.FQNOVEL) 1 else 0,
        pageCount = { 2 },
    )
    val latestSource by rememberUpdatedState(source)
    LaunchedEffect(source) {
        val target = if (source == CatalogSource.FQNOVEL) 1 else 0
        if (pagerState.currentPage != target || pagerState.settledPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }
    LaunchedEffect(pagerState) {
        var wasScrolling = false
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .collect { (scrolling, settled) ->
                if (wasScrolling && !scrolling) {
                    val next = if (settled == 1) CatalogSource.FQNOVEL else CatalogSource.XIMALAYA
                    if (next != latestSource) onSourceChange(next)
                }
                wasScrolling = scrolling
            }
    }

    val showingNestedDetail = (pagerState.currentPage == 0 && ximalayaState.hasNestedPage) ||
        (pagerState.currentPage == 1 && fqSelectedBook != null)
    val activeSearchOpen = if (pagerState.currentPage == 0) {
        ximalayaSearchOpen || ximalayaState.hasSearched
    } else {
        fqSearchOpen || fqHasSearched
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        if (!showingNestedDetail) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(start = 20.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    EditorialHeaderTab(
                        label = CatalogSource.XIMALAYA.label,
                        selected = pagerState.targetPage == 0,
                        onClick = {
                            onSourceChange(CatalogSource.XIMALAYA)
                        },
                    )
                    EditorialHeaderTab(
                        label = CatalogSource.FQNOVEL.label,
                        selected = pagerState.targetPage == 1,
                        onClick = {
                            onSourceChange(CatalogSource.FQNOVEL)
                        },
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (activeSearchOpen) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        )
                        .clickable(role = Role.Button) {
                            if (pagerState.currentPage == 0) {
                                if (ximalayaSearchOpen || ximalayaState.hasSearched) {
                                    ximalayaSearchOpen = false
                                    ximalayaViewModel.clearSearch()
                                } else {
                                    ximalayaSearchOpen = true
                                }
                            } else {
                                if (fqSearchOpen || fqHasSearched) {
                                    fqSearchOpen = false
                                    shelfViewModel.clearFqSearch()
                                } else {
                                    fqSearchOpen = true
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Search,
                        contentDescription = "搜索",
                        tint = if (activeSearchOpen) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !showingNestedDetail,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            when (page) {
                0 -> XimalayaCatalogScreen(
                    viewModel = ximalayaViewModel,
                    onOpenBook = onOpenBook,
                    onPlayBookChapter = onPlayBookChapter,
                    onOpenAccount = onOpenXimalayaAccount,
                    onNotify = onNotify,
                    active = pagerState.currentPage == 0,
                    externalSearchOpen = ximalayaSearchOpen,
                    onExternalSearchOpenChange = { ximalayaSearchOpen = it },
                )
                else -> FqNovelCatalogScreen(
                    onOpenBook = onOpenBook,
                    embedded = true,
                    viewModel = shelfViewModel,
                    active = pagerState.currentPage == 1,
                    externalSearchOpen = fqSearchOpen,
                    onExternalSearchOpenChange = { fqSearchOpen = it },
                )
            }
        }
    }
}

/**
 * V6 Pure Studio Light bare editorial header tab used across 书城 (番茄 · 喜马拉雅),
 * 音乐 (曲库 · 歌单 · 喜欢), and 乐馆 (推荐 · 榜单 · 搜索).
 * Pure scale & weight contrast (24sp Bold vs 17.5sp Medium) — zero underline bar, zero pill clutter.
 */
@Composable
internal fun EditorialHeaderTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val textColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
        },
        animationSpec = tween(160),
        label = "headerTabText",
    )
    Box(
        modifier = Modifier
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(
            text = label,
            fontSize = if (selected) 20.sp else 15.5.sp,
            lineHeight = 25.sp,
            letterSpacing = if (selected) (-0.4).sp else (-0.1).sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
        )
    }
}
