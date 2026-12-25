package com.tingxia.app.ui.shelf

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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.R
import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.ShelfFilter
import com.tingxia.app.data.model.ShelfSort
import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.components.BookGridTile
import com.tingxia.app.ui.components.EmptyState
import com.tingxia.app.ui.components.LibraryWelcome
import com.tingxia.app.ui.components.TxSearchField
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxDropdownMenu
import com.tingxia.app.ui.designsystem.TxDropdownMenuItem
import com.tingxia.app.ui.designsystem.TxMediaHairlineDivider
import com.tingxia.app.ui.designsystem.TxProgressBar
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_AUDIO
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.contrastInk
import com.tingxia.app.ui.theme.rememberCoverAccent
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfScreen(
    onOpenBook: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onGoOnline: () -> Unit,
    embedded: Boolean = false,
    externalSearchOpen: Boolean? = null,
    onExternalSearchOpenChange: ((Boolean) -> Unit)? = null,
    onPlayBook: (Long) -> Unit = {},
    playingBookId: Long? = null,
    miniPlayerBookId: Long? = null,
    isPlaying: Boolean = false,
    viewModel: ShelfViewModel = hiltViewModel(),
) {
    val books by viewModel.books.collectAsStateWithLifecycle()
    val booksLoaded by viewModel.booksLoaded.collectAsStateWithLifecycle()
    val remainingByBook by viewModel.remainingByBook.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val hasReauthBooks by viewModel.hasReauthBooks.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var internalSearchOpen by rememberSaveable { mutableStateOf(false) }
    val searchOpen = externalSearchOpen ?: internalSearchOpen
    val setSearchOpen: (Boolean) -> Unit = { open ->
        if (onExternalSearchOpenChange != null) onExternalSearchOpenChange(open)
        else internalSearchOpen = open
    }
    var importMenu by remember { mutableStateOf(false) }
    val isListView by viewModel.isListView.collectAsStateWithLifecycle()
    val topBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(error) {
        error?.let {
            snackbar.showSnackbar(it)
            viewModel.clearError()
        }
    }
    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            if (isListView) listState.scrollToItem(0) else gridState.scrollToItem(0)
        } else {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    val openTree = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.importFolder(uri)
    }
    val openFiles = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        viewModel.importFiles(uris)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(topBarScrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        topBar = {
            if (!embedded) {
                TopAppBar(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    scrollBehavior = topBarScrollBehavior,
                    title = {
                        Text(
                            stringResource(R.string.nav_shelf),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    actions = {
                        IconButton(onClick = {
                            val next = !searchOpen
                            setSearchOpen(next)
                            if (next) {
                                scope.launch {
                                    if (isListView) listState.scrollToItem(0) else gridState.scrollToItem(0)
                                }
                            } else {
                                viewModel.setQuery("")
                                focusManager.clearFocus()
                                keyboard?.hide()
                            }
                        }) {
                            Icon(AppIcons.Search, contentDescription = "搜索书架", modifier = Modifier.size(22.dp))
                        }
                        Box {
                            IconButton(onClick = { importMenu = true }) {
                                Icon(
                                    AppIcons.Add,
                                    contentDescription = stringResource(R.string.import_short),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp),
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
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                AppIcons.Settings,
                                contentDescription = stringResource(R.string.settings),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    },
                )
            }
        },
        snackbarHost = {
            val dock = LocalDockHeight.current
            TxSnackbarHost(
                hostState = snackbar,
                modifier = if (dock > 0.dp) Modifier.padding(bottom = dock + 6.dp) else Modifier.navigationBarsPadding(),
            )
        },
        content = { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // A filter or search that matches nothing must never take the filter row with
                    // it: tapping 已完成 on a shelf with nothing finished used to swap the whole grid
                    // for an empty state, leaving no way back to 全部. The "no match" message is a
                    // row inside the grid instead, underneath the chips.
                    val spotlightBook = remember(books, recent, playingBookId, miniPlayerBookId) {
                        (books.firstOrNull { it.id == playingBookId } ?: recent)
                            ?.takeIf { it.id != miniPlayerBookId }
                    }
                    if (booksLoaded && books.isEmpty() && !importing && recent == null &&
                        query.isBlank() && filter == ShelfFilter.ALL && !searchOpen
                    ) {
                        EmptyShelf(
                            filtered = false,
                            onImport = { openTree.launch(null) },
                            onGoOnline = onGoOnline,
                        )
                    } else if (isListView) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = 20.dp,
                                end = 20.dp,
                                top = 4.dp,
                                bottom = rememberBottomBarClearance(24.dp),
                            ),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (searchOpen || query.isNotBlank()) item(key = "search_bar") {
                                TxSearchField(
                                    value = query,
                                    onValueChange = viewModel::setQuery,
                                    placeholder = stringResource(R.string.search_books_hint),
                                    onClear = { viewModel.setQuery("") },
                                    clearContentDescription = stringResource(R.string.clear_search),
                                    shape = RoundedCornerShape(10.dp),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                                )
                            }
                            spotlightBook
                                ?.takeIf { query.isBlank() && filter == ShelfFilter.ALL }
                                ?.let { book ->
                                    item(key = "continue_bar") {
                                        ContinueListeningSpotlight(
                                            book = book,
                                            remainingMs = remainingByBook[book.id],
                                            isPlaying = isPlaying && book.id == playingBookId,
                                            onOpen = { onOpenBook(book.id) },
                                            onPlay = { onPlayBook(book.id) },
                                        )
                                    }
                                }
                            item(key = "filter_row") {
                                ShelfFilterRow(
                                    embedded = embedded,
                                    bookCount = books.size,
                                    filter = filter,
                                    showReauthFilter = hasReauthBooks,
                                    onFilterChange = viewModel::setFilter,
                                    isListView = isListView,
                                    sort = sort, onSortChange = viewModel::setSort,
                                    onToggleView = { viewModel.setListView(!isListView) },
                                )
                            }
                            itemsIndexed(books, key = { _, it -> it.id }) { index, book ->
                                if (index > 0) {
                                    TxMediaHairlineDivider(startIndent = 70.dp, endIndent = 0.dp)
                                }
                                BookListItem(
                                    book = book,
                                    remainingMs = remainingByBook[book.id],
                                    isCurrent = book.id == playingBookId,
                                    isPlaying = isPlaying && book.id == playingBookId,
                                    onClick = { onOpenBook(book.id) },
                                    onPlay = { onPlayBook(book.id) },
                                )
                            }
                            if (booksLoaded && books.isEmpty() && !importing) {
                                item(key = "empty_filtered") {
                                    EmptyShelf(
                                        filtered = true,
                                        onImport = {},
                                        onGoOnline = onGoOnline,
                                    )
                                }
                            }
                        }
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val columns = when {
                            maxWidth < 600.dp -> 3
                            maxWidth < 840.dp -> 4
                            else -> 5
                        }
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(columns),
                            contentPadding = PaddingValues(
                                start = 20.dp,
                                end = 20.dp,
                                top = 4.dp,
                                bottom = rememberBottomBarClearance(24.dp),
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (searchOpen || query.isNotBlank()) item(key = "search_bar", span = { GridItemSpan(maxLineSpan) }) {
                                TxSearchField(
                                    value = query,
                                    onValueChange = viewModel::setQuery,
                                    placeholder = stringResource(R.string.search_books_hint),
                                    onClear = { viewModel.setQuery("") },
                                    clearContentDescription = stringResource(R.string.clear_search),
                                    shape = RoundedCornerShape(10.dp),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            spotlightBook
                                ?.takeIf { query.isBlank() && filter == ShelfFilter.ALL }
                                ?.let { book ->
                                    item(key = "continue_bar", span = { GridItemSpan(maxLineSpan) }) {
                                        ContinueListeningSpotlight(
                                            book = book,
                                            remainingMs = remainingByBook[book.id],
                                            isPlaying = isPlaying && book.id == playingBookId,
                                            onOpen = { onOpenBook(book.id) },
                                            onPlay = { onPlayBook(book.id) },
                                        )
                                    }
                                }
                            item(key = "filter_row", span = { GridItemSpan(maxLineSpan) }) {
                                ShelfFilterRow(
                                    embedded = embedded,
                                    bookCount = books.size,
                                    filter = filter,
                                    showReauthFilter = hasReauthBooks,
                                    onFilterChange = viewModel::setFilter,
                                    isListView = isListView,
                                    sort = sort, onSortChange = viewModel::setSort,
                                    onToggleView = { viewModel.setListView(!isListView) },
                                )
                            }
                            items(books, key = { it.id }) { book ->
                                BookGridItem(
                                    book = book,
                                    isCurrent = book.id == playingBookId,
                                    isPlaying = isPlaying && book.id == playingBookId,
                                    onClick = { onOpenBook(book.id) },
                                    onPlay = { onPlayBook(book.id) },
                                )
                            }
                            if (booksLoaded && books.isEmpty() && !importing) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    EmptyShelf(
                                        filtered = true,
                                        onImport = {},
                                        onGoOnline = onGoOnline,
                                    )
                                }
                            }
                        }
                        }
                    }
                }

                if (importing) {
                    val dock = LocalDockHeight.current
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(if (dock > 0.dp) Modifier.padding(bottom = dock) else Modifier.navigationBarsPadding())
                            .padding(16.dp)
                            .fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 2.dp,
                        shadowElevation = 6.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.importing), style = MaterialTheme.typography.titleSmall)
                                importProgress?.let {
                                    Text(
                                        buildString {
                                            append(it.scannedFiles)
                                            if (it.totalFiles > 0) append(" / ${it.totalFiles}")
                                            append(" · ${it.currentName}")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = viewModel::cancelImport,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(stringResource(R.string.cancel))
                            }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun EmptyShelf(
    filtered: Boolean,
    onImport: () -> Unit,
    onGoOnline: () -> Unit,
) {
    if (filtered) {
        EmptyState(
            icon = Icons.AutoMirrored.Outlined.LibraryBooks,
            title = stringResource(R.string.no_matching_books),
            body = stringResource(R.string.adjust_search_or_filter),
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        LibraryWelcome(onImport = onImport, onBrowse = onGoOnline)
    }
}

@Composable
private fun BookGridItem(
    book: Book,
    /** Loaded in the player (marks the tile), which is not the same as actually playing. */
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    onClick: () -> Unit,
    onPlay: () -> Unit = {},
) {
    val hasProgress = book.lastPlayedAt > 0 && book.totalDurationMs > 0
    val pct = (book.progressFraction * 100).toInt().coerceIn(0, 100)
    BookGridTile(
        title = book.title,
        coverPath = book.coverPath,
        subtitle = book.author?.takeIf { it.isNotBlank() }
            ?: book.totalDurationMs.takeIf { it > 0 }?.let(::formatDuration).orEmpty(),
        onClick = onClick,
        framed = true,
        coverRatio = COVER_RATIO_AUDIO,
        titleStyle = BookType.title.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
        coverElevation = 2.dp,
        progressFraction = if (hasProgress) book.progressFraction else null,
        progressColor = MaterialTheme.colorScheme.primary,
        progressLabel = if (hasProgress) {
            if (pct >= 100) "完" else "$pct%"
        } else {
            null
        },
        highlightProgressLabel = isCurrent,
        overlay = {
            if (book.needsReauth && !book.isRemote) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.extraSmall,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                ) {
                    Icon(
                        Icons.Outlined.Warning,
                        contentDescription = stringResource(R.string.needs_reauthorization),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(14.dp),
                    )
                }
            } else if (book.remoteNewChapterCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                ) {
                    Text(
                        text = "+${book.remoteNewChapterCount}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (isCurrent && !book.needsReauth) {
                Surface(
                    onClick = onPlay,
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.56f),
                    contentColor = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(7.dp)
                        .size(26.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.shelf_play_book, book.title),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun BookListItem(
    book: Book,
    remainingMs: Long?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            BookCover(
                title = book.title,
                coverPath = book.coverPath,
                size = 56.dp,
                ratio = COVER_RATIO_AUDIO,
                corner = 8.dp,
                framed = true,
            )
            if (isCurrent) {
                val accent = rememberCoverAccent(book.coverPath)
                Surface(
                    shape = CircleShape,
                    color = accent,
                    contentColor = accent.contrastInk(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp),
                ) {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = stringResource(R.string.now_playing_badge),
                        modifier = Modifier
                            .padding(3.dp)
                            .size(11.dp),
                    )
                }
            }
            if (book.needsReauth && !book.isRemote) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.extraSmall,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp),
                ) {
                    Icon(
                        Icons.Outlined.Warning,
                        contentDescription = stringResource(R.string.needs_reauthorization),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .padding(3.dp)
                            .size(12.dp),
                    )
                }
            } else if (book.remoteNewChapterCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp),
                ) {
                    Text(
                        text = "+${book.remoteNewChapterCount}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                style = BookType.title,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            val meta = buildList {
                book.author?.takeIf { it.isNotBlank() }?.let(::add)
                if (book.isXimalaya) add("喜马拉雅")
                else if (book.isRemote) add(stringResource(R.string.online_badge))
                book.category?.takeIf { it.isNotBlank() }?.let(::add)
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
            }
            val progressText = when (classifyBookListProgress(book)) {
                BookListProgressKind.PLAYED_WITH_DURATION -> stringResource(
                    R.string.shelf_continue_inline,
                    (book.progressFraction * 100).toInt(),
                    remainingMs?.let(::formatDuration) ?: "--:--",
                )
                BookListProgressKind.PLAYED_UNKNOWN_DURATION -> stringResource(R.string.shelf_continue_title)
                BookListProgressKind.UNPLAYED_WITH_DURATION -> formatDuration(book.totalDurationMs)
                BookListProgressKind.UNPLAYED_UNKNOWN_DURATION -> stringResource(R.string.filter_not_started)
            }
            Text(
                text = progressText,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            )
            if (book.lastPlayedAt > 0 && book.totalDurationMs > 0) {
                Spacer(Modifier.height(6.dp))
                TxProgressBar(
                    progress = book.progressFraction,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    height = 2.dp,
                )
            }
        }
        if (!book.needsReauth) {
            Spacer(Modifier.width(8.dp))
            ShelfPlayButton(
                onClick = onPlay,
                isPlaying = isPlaying,
                contentDescription = stringResource(R.string.shelf_play_book, book.title),
            )
        }
    }
}

@Composable
private fun sortLabel(sort: ShelfSort): String = when (sort) {
    ShelfSort.RECENT -> stringResource(R.string.sort_recent_playback)
    ShelfSort.IMPORTED -> stringResource(R.string.sort_recent_import)
    ShelfSort.TITLE -> stringResource(R.string.book_title)
    ShelfSort.PROGRESS -> stringResource(R.string.progress)
}

/**
 * V4.5 Gallery-Curated open `正在听` spotlight:
 * Zero card border or grey box — whisper-soft cover-accent top wash fading into pure canvas,
 * 112dp 1:1 graphic cover with diffused cover-tinted shadow, tight Swiss title, slim 2dp progress hairline,
 * and bare solid-ink Play/Pause glyph.
 */
@Composable
private fun ContinueListeningSpotlight(
    book: Book,
    remainingMs: Long?,
    isPlaying: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val dark = LocalAppDarkTheme.current
    val coverAccent = rememberCoverAccent(book.coverPath)
    val pct = (book.progressFraction * 100).toInt().coerceIn(0, 100)
    val metaLine = buildList {
        if (isPlaying) add("播放中") else add("继续听")
        book.author?.takeIf { it.isNotBlank() }?.let(::add)
        if (book.totalDurationMs > 0L) add("已听 $pct%")
        remainingMs?.let { add("剩 ${formatDuration(it)}") }
    }.joinToString(" · ")
    val coverShape = RoundedCornerShape(CoverCorner.Grid)

    Box(modifier = Modifier.fillMaxWidth()) {
        // Whisper-soft cover-extracted ambient wash across full viewport width (zero edges, zero box)
        Box(
            modifier = Modifier
                .matchParentSize()
                .fullBleedHorizontal(20.dp)
                .background(
                    Brush.verticalGradient(
                        0f to coverAccent.copy(alpha = if (dark) 0.13f else 0.055f),
                        0.75f to coverAccent.copy(alpha = if (dark) 0.03f else 0.012f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpen)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.shadow(
                        elevation = if (dark) 0.dp else 6.dp,
                        shape = coverShape,
                        ambientColor = coverAccent.copy(alpha = 0.22f),
                        spotColor = coverAccent.copy(alpha = 0.26f),
                    ),
                ) {
                    BookCover(
                        title = book.title,
                        coverPath = book.coverPath,
                        size = 56.dp,
                        ratio = COVER_RATIO_AUDIO,
                        corner = 9.dp,
                        framed = true,
                    )
                }
                Spacer(Modifier.width(13.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TxProgressBar(
                        progress = book.progressFraction.coerceIn(0f, 1f),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.14f else 0.08f),
                        height = 2.dp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onPlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) stringResource(R.string.pause) else stringResource(R.string.shelf_play_book, book.title),
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            TxMediaHairlineDivider(startIndent = 0.dp, endIndent = 0.dp)
        }
    }
}

/** V4 Pure Studio Light section header + bare typographic filter line (zero pill chips, zero grey icon circles). */
@Composable
private fun ShelfFilterRow(
    embedded: Boolean,
    bookCount: Int,
    filter: ShelfFilter,
    showReauthFilter: Boolean,
    onFilterChange: (ShelfFilter) -> Unit,
    isListView: Boolean,
    sort: ShelfSort,
    onSortChange: (ShelfSort) -> Unit,
    onToggleView: () -> Unit,
) {
    var optionsOpen by remember { mutableStateOf(false) }
    val filterOptions = buildList {
        add(ShelfFilter.ALL to stringResource(R.string.filter_all))
        add(ShelfFilter.IN_PROGRESS to stringResource(R.string.filter_in_progress))
        add(ShelfFilter.NOT_STARTED to stringResource(R.string.filter_not_started))
        add(ShelfFilter.COMPLETED to stringResource(R.string.filter_completed))
        if (showReauthFilter || filter == ShelfFilter.NEEDS_REAUTH) {
            add(ShelfFilter.NEEDS_REAUTH to stringResource(R.string.needs_reauthorization))
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 0.dp, bottom = 0.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (embedded) "共 $bookCount 本" else "我的在听",
                style = if (embedded) {
                    MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontFeatureSettings = "tnum",
                    )
                } else {
                    MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                    )
                },
                color = if (embedded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onToggleView, modifier = Modifier.size(34.dp)) {
                Icon(
                    if (isListView) AppIcons.GridViewThin else AppIcons.ListViewThin,
                    contentDescription = stringResource(if (isListView) R.string.view_grid else R.string.view_list),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { optionsOpen = true }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        AppIcons.SortArrows,
                        contentDescription = "排序",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TxDropdownMenu(expanded = optionsOpen, onDismissRequest = { optionsOpen = false }) {
                    listOf(ShelfSort.RECENT, ShelfSort.IMPORTED, ShelfSort.TITLE, ShelfSort.PROGRESS).forEach { option ->
                        TxDropdownMenuItem(
                            text = sortLabel(option),
                            selected = sort == option,
                            onClick = { optionsOpen = false; onSortChange(option) },
                        )
                    }
                }
            }
        }
        if (!embedded) LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            items(filterOptions, key = { it.first.name }) { (value, label) ->
                val selected = filter == value
                val interaction = remember { MutableInteractionSource() }
                val textColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    },
                    animationSpec = tween(150),
                    label = "shelfFilterText",
                )
                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = textColor,
                    modifier = Modifier
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                        ) { onFilterChange(value) }
                        .padding(vertical = 4.dp),
                )
            }
        }
    }
}

/** Bare solid-ink Play/Pause glyph (zero heavy circle fill). */
@Composable
private fun ShelfPlayButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    hitTargetSize: Dp = 40.dp,
) {
    Box(
        modifier = modifier
            .size(hitTargetSize)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) stringResource(R.string.pause) else contentDescription,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Lets an edge-to-edge [TxSectionBand] span full viewport width inside a horizontally padded Lazy list/grid. */
private fun Modifier.fullBleedHorizontal(horizontalPadding: Dp): Modifier = layout { measurable, constraints ->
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

internal enum class BookListProgressKind {
    PLAYED_WITH_DURATION,
    PLAYED_UNKNOWN_DURATION,
    UNPLAYED_WITH_DURATION,
    UNPLAYED_UNKNOWN_DURATION,
}

internal fun classifyBookListProgress(book: Book): BookListProgressKind = when {
    book.lastPlayedAt > 0L && book.totalDurationMs > 0L -> BookListProgressKind.PLAYED_WITH_DURATION
    book.lastPlayedAt > 0L -> BookListProgressKind.PLAYED_UNKNOWN_DURATION
    book.totalDurationMs > 0L -> BookListProgressKind.UNPLAYED_WITH_DURATION
    else -> BookListProgressKind.UNPLAYED_UNKNOWN_DURATION
}
