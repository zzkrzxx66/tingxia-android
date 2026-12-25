package com.tingxia.app.ui.shelf

import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.designsystem.TxMediaHairlineDivider
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.R
import com.tingxia.app.data.remote.FqDiscoverSection
import com.tingxia.app.data.remote.FqSearchBook
import com.tingxia.app.data.remote.FqVoiceChoice
import com.tingxia.app.data.remote.FqVoices
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.components.BookGridTile
import com.tingxia.app.ui.components.EmptyState
import com.tingxia.app.ui.components.ShimmerTile
import com.tingxia.app.ui.components.TxSearchField
import com.tingxia.app.ui.components.formatWordCount
import com.tingxia.app.ui.designsystem.TxDetailTopBar
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_AUDIO
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.bookCoverShape
import com.tingxia.app.ui.theme.rememberCoverAccent
import java.util.Locale
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.rounded.GraphicEq

/** Top-level online catalogue destination, sharing the shelf's view model. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FqNovelCatalogScreen(
    onOpenBook: (Long) -> Unit,
    embedded: Boolean = false,
    viewModel: ShelfViewModel = hiltViewModel(),
    externalSearchOpen: Boolean? = null,
    onExternalSearchOpenChange: ((Boolean) -> Unit)? = null,
    active: Boolean = true,
) {
    val catalogError by viewModel.error.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(catalogError) {
        catalogError?.let {
            snackbar.showSnackbar(it)
            viewModel.clearError()
        }
    }
    val fqSearch by viewModel.fqSearch.collectAsStateWithLifecycle()
    val fqQuery by viewModel.fqQuery.collectAsStateWithLifecycle()
    val fqHasSearched by viewModel.fqHasSearched.collectAsStateWithLifecycle()
    val fqLoading by viewModel.fqLoading.collectAsStateWithLifecycle()
    val fqLoadingMore by viewModel.fqLoadingMore.collectAsStateWithLifecycle()
    val fqHasMore by viewModel.fqHasMore.collectAsStateWithLifecycle()
    val fqVoices by viewModel.fqVoices.collectAsStateWithLifecycle()
    val fqSelectedBook by viewModel.fqSelectedBook.collectAsStateWithLifecycle()
    val fqImporting by viewModel.fqImporting.collectAsStateWithLifecycle()
    val fqHotBooks by viewModel.fqHotBooks.collectAsStateWithLifecycle()
    val fqSections by viewModel.fqSections.collectAsStateWithLifecycle()
    val discoverError by viewModel.discoverError.collectAsStateWithLifecycle()
    val fqHistory by viewModel.fqHistory.collectAsStateWithLifecycle()
    val topBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    LaunchedEffect(Unit) {
        viewModel.loadFqDiscover()
    }

    androidx.activity.compose.BackHandler(
        enabled = active && (fqImporting || fqSelectedBook != null || fqHasSearched || externalSearchOpen == true),
    ) {
        if (fqImporting) return@BackHandler
        if (fqSelectedBook != null) {
            viewModel.clearFqSelection()
        } else if (fqHasSearched) {
            viewModel.clearFqSearch()
        } else {
            onExternalSearchOpenChange?.invoke(false)
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(topBarScrollBehavior.nestedScrollConnection),
        snackbarHost = { TxSnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        topBar = {
            if (!embedded || fqSelectedBook != null) {
                TxDetailTopBar(
                    title = stringResource(if (fqSelectedBook != null) R.string.online_pick_edition else R.string.nav_online),
                    onBack = if (fqSelectedBook != null && !fqImporting) viewModel::clearFqSelection else null,
                    applyStatusBarsPadding = !embedded,
                    showDivider = fqSelectedBook != null,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            FqNovelCatalog(
                query = fqQuery,
                searchResults = fqSearch,
                selectedBook = fqSelectedBook,
                voices = fqVoices,
                loading = fqLoading,
                loadingMore = fqLoadingMore,
                hasMore = fqHasMore,
                importing = fqImporting,
                hasSearched = fqHasSearched,
                hotBooks = fqHotBooks,
                sections = fqSections,
                history = fqHistory,
                discoverError = discoverError,
                searchOpen = externalSearchOpen ?: !embedded,
                onRetryDiscover = viewModel::loadFqDiscover,
                onQueryChange = viewModel::setFqQuery,
                onSearch = viewModel::searchFqNovel,
                onClearSearch = {
                    viewModel.clearFqSearch()
                    onExternalSearchOpenChange?.invoke(false)
                },
                onLoadMore = viewModel::loadMoreFqNovel,
                onClearHistory = viewModel::clearFqHistory,
                onSelectBook = viewModel::selectFqBook,
                onRetryVoices = { fqSelectedBook?.let(viewModel::selectFqBook) },
                onImport = { book, choice ->
                    viewModel.importFqNovel(book, choice) { bookId ->
                        onOpenBook(bookId)
                    }
                },
            )
        }
    }
}

@Composable
fun FqNovelCatalog(
    query: String,
    searchResults: List<FqSearchBook>,
    selectedBook: FqSearchBook?,
    voices: FqVoices?,
    loading: Boolean,
    loadingMore: Boolean,
    hasMore: Boolean,
    importing: Boolean,
    hasSearched: Boolean,
    hotBooks: List<FqSearchBook> = emptyList(),
    sections: List<FqDiscoverSection> = emptyList(),
    history: List<String> = emptyList(),
    discoverError: String? = null,
    searchOpen: Boolean = true,
    onRetryDiscover: () -> Unit = {},
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClearSearch: () -> Unit = { onQueryChange("") },
    onLoadMore: () -> Unit,
    onClearHistory: () -> Unit,
    onSelectBook: (FqSearchBook) -> Unit,
    onBack: () -> Unit = {},
    onImport: (FqSearchBook, FqVoiceChoice) -> Unit,
    onRetryVoices: () -> Unit = {},
) {
    AnimatedContent(
        targetState = selectedBook,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 5 } +
                    fadeIn(tween(240))) togetherWith fadeOut(tween(160))
            } else {
                fadeIn(tween(220)) togetherWith
                    (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 5 } +
                        fadeOut(tween(180)))
            }
        },
        label = "onlineCatalogMode",
    ) { activeBook ->
        if (activeBook != null) {
            FqVoicePicker(
                book = activeBook,
                voices = voices,
                loading = loading,
                importing = importing,
                onImport = onImport,
                onRetryVoices = onRetryVoices,
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                val showSearchField = searchOpen || hasSearched || query.isNotBlank()
                if (showSearchField) {
                    TxSearchField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = stringResource(R.string.online_search_hint),
                        onClear = onClearSearch,
                        onSearch = { onSearch(query) },
                        searchEnabled = query.isNotBlank() && !loading,
                        clearContentDescription = stringResource(R.string.online_search_clear),
                        searchContentDescription = stringResource(R.string.online_search_submit),
                        shape = RoundedCornerShape(10.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }

                // Fixed-height slot so appearing progress never nudges the list down.
                Box(modifier = Modifier.fillMaxWidth().height(2.dp)) {
                    if (loading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                    }
                }

                when {
                    !hasSearched && searchResults.isEmpty() -> OnlineWelcome(
                        hotBooks = hotBooks,
                        sections = sections,
                        history = if (showSearchField) history else emptyList(),
                        onSelectBook = onSelectBook,
                        onSearch = onSearch,
                        onClearHistory = onClearHistory,
                        error = discoverError,
                        onRetry = onRetryDiscover,
                    )
                    hasSearched && searchResults.isEmpty() && !loading -> OnlineEmpty(query)
                    else -> {
                        val uniqueResults = remember(searchResults) { searchResults.distinctBy { it.bookId } }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = rememberBottomBarClearance(24.dp)),
                        ) {
                            item(key = "search_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(R.string.online_search_results),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.2).sp,
                                    ),
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    stringResource(R.string.online_result_count, uniqueResults.size),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        itemsIndexed(uniqueResults, key = { index, it -> "search_${it.bookId}_$index" }) { index, book ->
                            if (index > 0) {
                                TxMediaHairlineDivider(startIndent = 78.dp, endIndent = 0.dp)
                            }
                            OnlineBookCard(book = book, onClick = { onSelectBook(book) })
                        }
                        item(key = "search_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    loadingMore -> CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    hasMore -> TextButton(onClick = onLoadMore) {
                                        Text(
                                            stringResource(R.string.online_load_more),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                        )
                                    }
                                    else -> Text(
                                        stringResource(R.string.online_no_more),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun OnlineWelcome(
    hotBooks: List<FqSearchBook>,
    sections: List<FqDiscoverSection>,
    history: List<String>,
    onSelectBook: (FqSearchBook) -> Unit,
    onSearch: (String) -> Unit,
    onClearHistory: () -> Unit,
    error: String? = null,
    onRetry: () -> Unit = {},
) {
    // Sections come from the service; the flat hot list is the fallback when they fail.
    if (sections.isEmpty() && hotBooks.isEmpty()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = rememberBottomBarClearance(24.dp)),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (history.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SearchHistoryRow(history, onSearch, onClearHistory)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.online_hot_books), style = MaterialTheme.typography.titleMedium)
            }
            if (error != null) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = onRetry) {
                        Text(
                            stringResource(R.string.retry),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }
            } else items(6) { ShimmerTile() }
        }
        return
    }

    val spotlightBook = remember(sections, hotBooks) {
        sections.firstOrNull()?.books?.firstOrNull() ?: hotBooks.firstOrNull()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = rememberBottomBarClearance(24.dp)),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (history.isNotEmpty()) {
            item(key = "history") {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    SearchHistoryRow(history, onSearch, onClearHistory)
                }
            }
        }
        spotlightBook?.let { featured ->
            item(key = "spotlight-${featured.bookId}") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FeaturedDiscoverSpotlight(
                        book = featured,
                        onClick = { onSelectBook(featured) },
                    )
                    TxSectionBand()
                }
            }
        }
        if (sections.isEmpty()) {
            val remainingHot = hotBooks.filter { it.bookId != spotlightBook?.bookId }
            if (remainingHot.isNotEmpty()) {
                item(key = "hot-header") {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Text(stringResource(R.string.online_hot_books), style = MaterialTheme.typography.titleMedium)
                    }
                }
                item(key = "hot-row") {
                    DiscoverRow(remainingHot, onSelectBook)
                }
            }
        } else {
            itemsIndexed(sections, key = { idx, it -> "section_${idx}_${it.title}" }) { idx, section ->
                val rowBooks = if (idx == 0 && section.books.size > 1) {
                    section.books.drop(1)
                } else {
                    section.books
                }
                if (rowBooks.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            Spacer(Modifier.weight(1f))
                            Row(
                                modifier = Modifier
                                    .clickable { onSearch(section.query) }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.online_section_more),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Normal,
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
                        DiscoverRow(rowBooks, onSelectBook)
                    }
                }
            }
        }
        item(key = "footer") {
            Text(
                stringResource(R.string.online_shelf_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

/** V4.5 Open Pure Editorial spotlight — zero grey box, whisper-soft cover tint, 1:1 graphic artwork. */
@Composable
private fun FeaturedDiscoverSpotlight(
    book: FqSearchBook,
    onClick: () -> Unit,
) {
    val dark = LocalAppDarkTheme.current
    val coverAccent = rememberCoverAccent(book.displayCoverUrl)
    val coverShape = RoundedCornerShape(CoverCorner.Grid)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to coverAccent.copy(alpha = if (dark) 0.14f else 0.06f),
                    0.7f to coverAccent.copy(alpha = if (dark) 0.04f else 0.015f),
                    1f to Color.Transparent,
                ),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "编辑精选",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.4.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                book.score?.takeIf { it.isNotBlank() }?.let { score ->
                    Text(
                        text = "$score 分",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.shadow(
                        elevation = if (dark) 0.dp else 10.dp,
                        shape = coverShape,
                        ambientColor = coverAccent.copy(alpha = 0.26f),
                        spotColor = coverAccent.copy(alpha = 0.30f),
                    ),
                ) {
                    BookCover(
                        title = book.title,
                        coverPath = book.displayCoverUrl,
                        size = 108.dp,
                        ratio = COVER_RATIO_AUDIO,
                        corner = CoverCorner.Grid,
                        framed = true,
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        book.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    val meta = buildList {
                        add(book.author?.takeIf { it.isNotBlank() } ?: stringResource(R.string.unknown_author))
                        add(
                            stringResource(
                                if (book.hasRealAudio) R.string.online_tag_human else R.string.online_badge_tts_only,
                            ),
                        )
                    }.joinToString(" · ")
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    book.description?.takeIf { it.isNotBlank() }?.let { desc ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            desc.replace('\n', ' ').trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.online_pick_edition),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverRow(books: List<FqSearchBook>, onSelectBook: (FqSearchBook) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        books.take(6).chunked(3).forEach { rowBooks ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                rowBooks.forEach { book ->
                    val authorText = book.author?.takeIf { it.isNotBlank() } ?: stringResource(R.string.unknown_author)
                    BookGridTile(
                        title = book.title,
                        coverPath = book.displayCoverUrl,
                        subtitle = authorText,
                        coverRatio = COVER_RATIO_AUDIO,
                        titleStyle = BookType.title.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                        coverElevation = 2.dp,
                        onClick = { onSelectBook(book) },
                        framed = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - rowBooks.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SearchHistoryRow(
    history: List<String>,
    onSearch: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.online_search_history), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = onClearHistory,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(28.dp),
            ) {
                Text(stringResource(R.string.online_history_clear), style = MaterialTheme.typography.labelMedium)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val uniqueHistory = history.distinct()
            itemsIndexed(uniqueHistory, key = { idx, term -> "hist_${idx}_$term" }) { _, term ->
                Surface(
                    onClick = { onSearch(term) },
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        text = term,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineEmpty(query: String) {
    EmptyState(
        icon = AppIcons.Search,
        title = stringResource(R.string.online_empty_title),
        body = stringResource(R.string.online_empty_hint, query),
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun OnlineBookCard(book: FqSearchBook, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        BookCover(
            title = book.title,
            coverPath = book.displayCoverUrl,
            size = 64.dp,
            ratio = COVER_RATIO_AUDIO,
            corner = 8.dp,
            framed = true,
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    book.title,
                    style = BookType.title.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (book.hasRealAudio) R.string.live_narration else R.string.online_badge_tts_only,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (book.hasRealAudio) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (book.hasRealAudio) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(4.dp))
            val metaParts = buildList {
                add(book.author?.takeIf { it.isNotBlank() } ?: stringResource(R.string.unknown_author))
                book.category?.takeIf { it.isNotBlank() }?.let(::add)
                book.wordCount.takeIf { it > 0 }?.let {
                    add(stringResource(R.string.word_count_wan, formatWordCount(it)))
                }
                book.finished?.let {
                    add(stringResource(if (it) R.string.book_finished else R.string.book_serial))
                }
                book.score?.let { add("${it}分") }
                if (book.listenCount > 0) {
                    add(stringResource(R.string.online_listen_count, formatCount(book.listenCount)))
                }
            }
            Text(
                metaParts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                book.description?.replace('\n', ' ').orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 万 / 亿 formatting for listen counts, which upstream reports raw. */
private fun formatCount(value: Long): String = when {
    value >= 100_000_000L -> String.format(Locale.US, "%.1f亿", value / 100_000_000.0)
    value >= 10_000L -> String.format(Locale.US, "%.1f万", value / 10_000.0)
    else -> value.toString()
}

@Composable
private fun FqVoicePicker(
    book: FqSearchBook,
    voices: FqVoices?,
    loading: Boolean,
    importing: Boolean,
    onImport: (FqSearchBook, FqVoiceChoice) -> Unit,
    onRetryVoices: () -> Unit = {},
) {
    val previewOwner = "catalog:${book.bookId}"
    val preview = com.tingxia.app.ui.components.rememberVoicePreview(previewOwner)
    val previewState by preview.state.collectAsStateWithLifecycle()
    val audioBooks = remember(voices) { voices?.audioBooks.orEmpty().distinctBy { it.audioBookId } }
    val ttsTones = remember(voices) { voices?.ttsTones.orEmpty().distinctBy { it.toneId } }
    val recommended = voices?.recommendToneId
    var importingVoiceKey by remember(book.bookId) { mutableStateOf<String?>(null) }
    LaunchedEffect(importing) {
        if (!importing) importingVoiceKey = null
    }

    val dark = LocalAppDarkTheme.current
    val coverUrl = book.displayCoverUrl ?: voices?.coverUrl
    val coverAccent = rememberCoverAccent(coverUrl)

    Column(modifier = Modifier.fillMaxSize()) {
        if (previewState.owner == previewOwner) previewState.message?.let { Text(it, Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
        Box(modifier = Modifier.fillMaxWidth().height(2.dp)) {
            if (loading || importing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = rememberBottomBarClearance(24.dp)),
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to coverAccent.copy(alpha = if (dark) 0.15f else 0.075f),
                                0.55f to coverAccent.copy(alpha = if (dark) 0.04f else 0.02f),
                                1f to MaterialTheme.colorScheme.background,
                            ),
                        )
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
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
                                title = book.title,
                                coverPath = coverUrl,
                                size = 168.dp,
                                ratio = COVER_RATIO_AUDIO,
                                corner = CoverCorner.Detail,
                                framed = true,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            book.title,
                            style = BookType.titleLarge.copy(
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            book.author ?: stringResource(R.string.unknown_author),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        val metaLine = buildList {
                            book.category?.takeIf { it.isNotBlank() }?.let(::add)
                            if (book.wordCount > 0) {
                                add(stringResource(R.string.word_count_wan, formatWordCount(book.wordCount)))
                            }
                            book.score?.let { add(stringResource(R.string.online_score, it)) }
                        }
                        if (metaLine.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                metaLine.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
                                textAlign = TextAlign.Center,
                            )
                        }
                        book.description?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                it.replace('\n', ' ').trim(),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                TxSectionBand()
            }

            item {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)) {
                    Text(
                        stringResource(R.string.online_tones_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                        ),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(
                            if (audioBooks.isEmpty() && !loading) {
                                R.string.online_tones_empty
                            } else {
                                R.string.online_tones_hint
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(audioBooks, key = { idx, it -> "audio_${it.audioBookId}_$idx" }) { idx, tone ->
                val rowKey = "real:${tone.audioBookId}"
                if (idx > 0) TxMediaHairlineDivider(startIndent = 52.dp)
                VoiceRow(
                    icon = Icons.Outlined.Headphones,
                    title = stringResource(R.string.live_narrator),
                    subtitle = tone.title.removePrefix("主播:").trim().ifEmpty {
                        stringResource(R.string.tone_info_missing)
                    },
                    badge = null,
                    importing = importing && importingVoiceKey == rowKey,
                    enabled = !loading && !importing,
                    onImport = {
                        importingVoiceKey = rowKey
                        preview.stop(previewOwner)
                        onImport(book, FqVoiceChoice.Real(tone))
                    },
                    preview = { com.tingxia.app.ui.components.VoicePreviewButton(previewOwner, FqVoiceChoice.Real(tone), preview, !importing) },
                )
            }

            if (ttsTones.isNotEmpty()) {
                item {
                    TxSectionBand(modifier = Modifier.padding(top = 8.dp))
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)) {
                        Text(
                            stringResource(R.string.online_tts_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp,
                            ),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            stringResource(R.string.online_tts_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                itemsIndexed(ttsTones, key = { idx, it -> "tts_${it.toneId}_$idx" }) { idx, tone ->
                    val rowKey = "tts:${tone.toneId}"
                    if (idx > 0) TxMediaHairlineDivider(startIndent = 52.dp)
                    VoiceRow(
                        icon = if (tone.multiRole) Icons.Outlined.RecordVoiceOver else Icons.Rounded.GraphicEq,
                        title = tone.title,
                        subtitle = tone.description ?: stringResource(R.string.online_tts_generic),
                        badge = if (tone.toneId == recommended) stringResource(R.string.online_tts_recommended) else null,
                        importing = importing && importingVoiceKey == rowKey,
                        enabled = !loading && !importing,
                        onImport = {
                            importingVoiceKey = rowKey
                            preview.stop(previewOwner)
                            onImport(book, FqVoiceChoice.Tts(book.bookId, tone))
                        },
                        preview = { com.tingxia.app.ui.components.VoicePreviewButton(previewOwner, FqVoiceChoice.Tts(book.bookId, tone), preview, !importing) },
                    )
                }
            }

            if (audioBooks.isEmpty() && ttsTones.isEmpty() && !loading) {
                item(key = "voices_empty_or_error") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (voices == null) {
                                "获取收听方式失败，请检查网络后重试"
                            } else {
                                stringResource(R.string.online_voices_none)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(onClick = onRetryVoices) {
                            Text(
                                text = stringResource(R.string.retry),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    badge: String?,
    importing: Boolean,
    enabled: Boolean,
    onImport: () -> Unit,
    preview: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (badge != null) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        preview()
        if (importing) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
            )
        } else {
            Button(
                onClick = onImport,
                enabled = enabled,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background,
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text(
                    stringResource(R.string.add_to_shelf),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
