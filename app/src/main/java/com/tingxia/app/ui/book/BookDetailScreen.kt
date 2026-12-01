package com.tingxia.app.ui.book

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.util.UnstableApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.R
import com.tingxia.app.data.model.Bookmark
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.data.model.ChapterPicker
import com.tingxia.app.ui.chapters.ChapterSelectionBar
import com.tingxia.app.ui.chapters.ChapterToolbar
import com.tingxia.app.ui.chapters.chapterGroupItems
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.components.EmptyState
import com.tingxia.app.ui.components.ListSectionCard
import com.tingxia.app.ui.components.SectionCard
import com.tingxia.app.ui.components.SkipOffsetsDialog
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.components.formatWordCount
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_PORTRAIT
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.bookCoverShape
import com.tingxia.app.ui.theme.contrastInk
import com.tingxia.app.ui.theme.rememberCoverAccent
import kotlinx.coroutines.launch

// Lazy items placed before the chapter rows: the book header and the sticky tab/toolbar block.
private const val CHAPTER_ITEMS_OFFSET = 2

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
)
@Composable
@androidx.annotation.OptIn(UnstableApi::class)
fun BookDetailScreen(
    bookId: Long,
    onBack: () -> Unit,
    onPlayChapter: (Long) -> Unit,
    onContinue: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlayBookmark: (chapterId: Long, positionMs: Long) -> Unit = { _, _ -> },
    isBookPlaying: Boolean = false,
    playingChapterId: Long? = null,
    viewModel: BookDetailViewModel = hiltViewModel(),
) {
    val book by viewModel.book.collectAsStateWithLifecycle()
    val remainingMs by viewModel.remainingMs.collectAsStateWithLifecycle()
    val readingFontSize by viewModel.readingFontSize.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val downloadSummary by viewModel.downloadSummary.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val reauthing by viewModel.reauthing.collectAsStateWithLifecycle()
    val reauthProgress by viewModel.reauthProgress.collectAsStateWithLifecycle()
    val rescanning by viewModel.rescanning.collectAsStateWithLifecycle()
    val rescanProgress by viewModel.rescanProgress.collectAsStateWithLifecycle()
    val rescanPreview by viewModel.rescanPreview.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val metaSync by viewModel.metaSync.collectAsStateWithLifecycle()
    val controls by viewModel.chapterControls.collectAsStateWithLifecycle()
    var confirmRemove by remember { mutableStateOf(false) }
    var removeDownloads by remember { mutableStateOf(false) }
    var pendingTone by remember { mutableStateOf<com.tingxia.app.data.remote.FqTtsTone?>(null) }
    var removeOldVoice by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var editBook by remember { mutableStateOf(false) }
    var editTitle by remember { mutableStateOf("") }
    var editAuthor by remember { mutableStateOf("") }
    var editChapter by remember { mutableStateOf<Chapter?>(null) }
    var editChapterTitle by remember { mutableStateOf("") }
    var editBookmark by remember { mutableStateOf<Bookmark?>(null) }
    var editBookmarkNote by remember { mutableStateOf("") }
    var bookmarkMenuFor by remember { mutableStateOf<Bookmark?>(null) }
    var editSkipOffsets by remember { mutableStateOf(false) }
    var autoPlayDialog by remember { mutableStateOf(false) }
    var downloadDialog by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val checkingUpdate by viewModel.checkingUpdate.collectAsStateWithLifecycle()
    val decisionVersion by viewModel.decisionVersion.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(error) {
        error?.let {
            snackbar.showSnackbar(it)
            viewModel.clearError()
        }
    }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val reauthTree = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.reauthFolder(uri)
    }
    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.updateBookCover(uri)
    }

    // Chapter rows are one lazy item each (真惰性), grouped into sticky 100-chapter blocks.
    // The 选集 strip and the jump-to-current scroll both address the flat lazy index.
    val chapterGroups = remember(chapters, controls.query, controls.filter, controls.order) {
        ChapterPicker.group(
            visible = ChapterPicker.visible(
                chapters = chapters,
                query = controls.query,
                filter = controls.filter,
                order = controls.order,
            ),
            grouped = ChapterPicker.shouldGroup(controls.query, controls.filter),
        )
    }
    val visibleChapters = remember(chapterGroups) { chapterGroups.flatMap { it.chapters } }

    // The "n 章未读" badge is a pointer to the chapter list; once that list is on screen
    // it has served its purpose.
    LaunchedEffect(selectedTab, book?.remoteNewChapterCount) {
        if (selectedTab == 0) viewModel.markNewChaptersSeen()
    }

    // Jump straight to the chapter in progress on first load; long books otherwise
    // open at chapter 1 and force a manual hunt. One item per chapter means the exact
    // lazy index is known, so no row-height estimate is involved any more.
    // Runs once per book, never again, so the user's own scrolling is never yanked back.
    val listState = rememberLazyListState()
    // scrollToItem parks an item at the very top of the viewport, which here sits *under* the
    // pinned tab/toolbar block and the status bar — so the chapter it aimed at ended up hidden
    // and the first readable row was some later chapter. A negative offset leaves room for both.
    val density = LocalDensity.current
    val statusBarPx = WindowInsets.statusBars.getTop(density)
    // Estimate first, measure second: the pinned block may not be composed yet when the jump runs
    // (a tall book header can fill the viewport on its own), and blocking on the measurement would
    // mean no jump at all.
    var controlsHeightPx by remember { mutableIntStateOf(with(density) { 136.dp.roundToPx() }) }
    var controlsMeasured by remember { mutableStateOf(false) }
    val stickyOffsetPx = { -(controlsHeightPx + statusBarPx) }
    var scrolledToCurrent by remember { mutableStateOf(false) }
    var offsetCorrected by remember { mutableStateOf(false) }
    LaunchedEffect(chapterGroups, book?.currentChapterId, book?.lastPlayedAt, controlsMeasured) {
        if (chapters.isEmpty()) return@LaunchedEffect
        // Wait for the book flow before declaring failure: marking the jump as done
        // while book is still null would permanently skip it when the book arrives late.
        val loadedBook = book ?: return@LaunchedEffect
        if (loadedBook.lastPlayedAt <= 0L) {
            scrolledToCurrent = true
            offsetCorrected = true
            return@LaunchedEffect
        }
        val currentChapterId = loadedBook.currentChapterId ?: return@LaunchedEffect
        val target = ChapterPicker.flatIndexOf(chapterGroups, currentChapterId)
            ?: return@LaunchedEffect // chapter may be mid-reshuffle; retry on next emission
        val item = CHAPTER_ITEMS_OFFSET + target
        if (!scrolledToCurrent) {
            listState.scrollToItem(item, stickyOffsetPx())
            scrolledToCurrent = true
            return@LaunchedEffect
        }
        // One correction once the real height is known, and only while the list is still parked
        // where the jump left it, so the user's own scrolling is never yanked back.
        if (controlsMeasured && !offsetCorrected) {
            offsetCorrected = true
            // A negative offset leaves the previous row (or the group header) partly visible, so
            // the parked position is a small window around the target, not the exact index.
            if (!listState.isScrollInProgress && listState.firstVisibleItemIndex in (item - 2)..item) {
                listState.scrollToItem(item, stickyOffsetPx())
            }
        }
    }

    // Which 选集 chip reads as active: the block the list is parked on.
    val activeGroupIndex by remember(chapterGroups) {
        derivedStateOf {
            val position = (listState.firstVisibleItemIndex - CHAPTER_ITEMS_OFFSET).coerceAtLeast(0)
            var offset = 0
            chapterGroups.indexOfFirst { group ->
                val size = (if (group.label != null) 1 else 0) + group.chapters.size
                val contains = position < offset + size
                offset += size
                contains
            }.coerceAtLeast(0)
        }
    }

    val chapterHeaderColor = MaterialTheme.colorScheme.background
    val bookAccent = rememberCoverAccent(book?.coverPath)
    val dark = LocalAppDarkTheme.current

    // Back leaves multi-select first; it should not drop the whole screen mid-selection.
    androidx.activity.compose.BackHandler(enabled = controls.selectionMode) {
        viewModel.clearChapterSelection()
    }

    fun scrollToChapterIndex(target: Int) {
        scope.launch {
            listState.animateScrollToItem(CHAPTER_ITEMS_OFFSET + target, stickyOffsetPx())
        }
    }

    // Long books meant flicking upward for a dozen swipes to reach the header again.
    val showScrollTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 6 }
    }

    val activeChapterId = playingChapterId ?: book?.takeIf { it.lastPlayedAt > 0L }?.currentChapterId
    val openCurrentChapterText: () -> Unit = {
        val current = activeChapterId ?: book?.currentChapterId
        val chapter = chapters.firstOrNull { it.id == current } ?: chapters.firstOrNull()
        chapter?.let(viewModel::openChapterText)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            AnimatedVisibility(
                visible = showScrollTop,
                enter = fadeIn() + scaleIn(initialScale = 0.8f),
                exit = fadeOut() + scaleOut(targetScale = 0.8f),
            ) {
                SmallFloatingActionButton(
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                ) {
                    Icon(
                        Icons.Default.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.back_to_top),
                    )
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .navigationBarsPadding(),
        ) {
            item {
                // Atmospheric cover-tinted gradient wash fading cleanly into the page canvas.
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to bookAccent.copy(alpha = if (dark) 0.24f else 0.13f),
                                    0.62f to bookAccent.copy(alpha = if (dark) 0.08f else 0.04f),
                                    1f to MaterialTheme.colorScheme.background,
                                ),
                            ),
                    )

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HeaderIconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                            }
                            Spacer(Modifier.weight(1f))
                            HeaderIconButton(onClick = { menu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Surface(
                                shape = bookCoverShape(CoverCorner.Detail),
                                shadowElevation = if (dark) 0.dp else 4.dp,
                            ) {
                                BookCover(
                                    title = book?.title.orEmpty(),
                                    coverPath = book?.coverPath,
                                    size = 104.dp,
                                    ratio = COVER_RATIO_PORTRAIT,
                                    corner = CoverCorner.Detail,
                                    framed = true,
                                )
                            }
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    book?.title.orEmpty(),
                                    style = BookType.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                book?.author?.takeIf { it.isNotBlank() }?.let {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (book?.isRemote == true) {
                                    val isTts = book?.isTtsVoice == true
                                    Spacer(Modifier.height(8.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = bookAccent.copy(alpha = if (dark) 0.20f else 0.11f),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                if (isTts) Icons.Default.AutoAwesome else Icons.Default.Headphones,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp),
                                                tint = bookAccent,
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                stringResource(
                                                    if (isTts) R.string.online_badge_tts_only else R.string.online_narrated,
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = bookAccent,
                                            )
                                        }
                                    }
                                }
                                val metaTags = buildList<String> {
                                    add(
                                        stringResource(
                                            R.string.book_chapter_duration,
                                            chapters.size,
                                            formatDuration(book?.totalDurationMs ?: 0),
                                        ),
                                    )
                                    book?.wordCount?.takeIf { it > 0 }?.let { words ->
                                        add(stringResource(R.string.word_count_wan, formatWordCount(words)))
                                    }
                                    book?.remoteScore?.takeIf { it.isNotBlank() }?.let {
                                        add(stringResource(R.string.online_score, it))
                                    }
                                    book?.remoteFinished?.let {
                                        add(
                                            stringResource(
                                                if (it) R.string.book_finished else R.string.book_serial,
                                            ),
                                        )
                                    }
                                    book?.category?.takeIf { it.isNotBlank() }?.let { add(it) }
                                }
                                if (metaTags.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = metaTags.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                book?.let { current ->
                                    if (current.remoteNewChapterCount > 0) {
                                        Spacer(Modifier.height(8.dp))
                                        Surface(
                                            shape = CircleShape,
                                            color = bookAccent,
                                        ) {
                                            Text(
                                                stringResource(
                                                    R.string.book_new_chapters,
                                                    current.remoteNewChapterCount,
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = bookAccent.contrastInk(),
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }

                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    book?.description?.takeIf { it.isNotBlank() }?.let { description ->
                        var expanded by remember { mutableStateOf(false) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { expanded = !expanded }
                                .padding(vertical = 4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(R.string.book_description),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    stringResource(if (expanded) R.string.collapse else R.string.expand),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = bookAccent,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                description.trim(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                                maxLines = if (expanded) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if ((book?.lastPlayedAt ?: 0) > 0) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                stringResource(R.string.listening_progress),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                stringResource(
                                    R.string.remaining_time,
                                    remainingMs?.let(::formatDuration) ?: "--:--",
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(7.dp))
                        LinearProgressIndicator(
                            progress = { book?.progressFraction ?: 0f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape),
                            color = bookAccent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    val continueLabel = book?.let { b ->
                        if (b.lastPlayedAt > 0 && b.currentChapterId != null) {
                            chapters.firstOrNull { it.id == b.currentChapterId }?.let { ch ->
                                stringResource(
                                    R.string.continue_chapter_at,
                                    ch.displayTitle,
                                    formatDuration(b.currentPositionMs),
                                )
                            }
                        } else {
                            null
                        }
                    }
                    Button(
                        onClick = onContinue,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        enabled = book?.needsReauth != true && !reauthing && !rescanning,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = bookAccent,
                            contentColor = bookAccent.contrastInk(),
                        ),
                    ) {
                        Icon(
                            if (isBookPlaying) Icons.Default.Headphones else Icons.Default.PlayArrow,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                stringResource(
                                    when {
                                        isBookPlaying -> R.string.now_playing
                                        (book?.lastPlayedAt ?: 0) > 0 -> R.string.continue_playback
                                        else -> R.string.start_playback
                                    },
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            continueLabel?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val hasActiveDownloads = downloadSummary.activeKeys.isNotEmpty()
                    val hasSkip = (book?.skipIntroMs ?: 0L) > 0L || (book?.skipOutroMs ?: 0L) > 0L
                    val quickActions = buildList {
                        if (book?.isRemote == true) {
                            add(
                                QuickActionSpec(
                                    icon = Icons.Default.CloudDownload,
                                    label = downloadSummary.label,
                                    active = hasActiveDownloads,
                                    onClick = { downloadDialog = true },
                                ),
                            )
                            if (viewModel.canShowChapterText) {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.AutoMirrored.Filled.MenuBook,
                                        label = stringResource(R.string.quick_text),
                                        onClick = openCurrentChapterText,
                                    ),
                                )
                            }
                            if (book?.isTtsVoice == true) {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.Default.RecordVoiceOver,
                                        label = stringResource(R.string.quick_voice),
                                        onClick = viewModel::openVoiceSwitch,
                                    ),
                                )
                            }
                            if (size < 4 && book?.remoteFinished != true) {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.Default.Sync,
                                        label = stringResource(R.string.quick_update),
                                        active = (book?.remoteNewChapterCount ?: 0) > 0,
                                        enabled = !checkingUpdate,
                                        onClick = viewModel::checkForUpdates,
                                    ),
                                )
                            }
                            if (size < 4) {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.Default.FastForward,
                                        label = stringResource(R.string.quick_skip),
                                        active = hasSkip,
                                        onClick = { editSkipOffsets = true },
                                    ),
                                )
                            }
                        } else {
                            add(
                                QuickActionSpec(
                                    icon = Icons.Default.AutoFixHigh,
                                    label = stringResource(R.string.quick_sync_meta),
                                    active = book?.hasSyncedOnlineMeta == true,
                                    onClick = viewModel::openMetaSync,
                                ),
                            )
                            if (viewModel.canShowChapterText) {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.AutoMirrored.Filled.MenuBook,
                                        label = stringResource(R.string.quick_text),
                                        onClick = openCurrentChapterText,
                                    ),
                                )
                            } else {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.Default.Image,
                                        label = stringResource(R.string.change_cover),
                                        onClick = { coverPicker.launch("image/*") },
                                    ),
                                )
                            }
                            add(
                                QuickActionSpec(
                                    icon = Icons.Default.Refresh,
                                    label = stringResource(R.string.quick_rescan),
                                    enabled = !rescanning && book?.needsReauth != true,
                                    onClick = viewModel::startRescan,
                                ),
                            )
                            add(
                                QuickActionSpec(
                                    icon = Icons.Default.FastForward,
                                    label = stringResource(R.string.quick_skip),
                                    active = hasSkip,
                                    onClick = { editSkipOffsets = true },
                                ),
                            )
                        }
                    }
                    BookQuickActionsRow(actions = quickActions, accent = bookAccent)
                    if (book?.needsReauth == true && book?.isRemote != true) {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    stringResource(R.string.folder_permission_lost),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { reauthTree.launch(null) },
                                    enabled = !reauthing,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        stringResource(
                                            if (reauthing) R.string.reauthorizing else R.string.reauthorize_folder,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    if (rescanning) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.scanning_item, rescanProgress?.currentName.orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
            // Tabs + chapter toolbar stay pinned: on a 400-chapter book the old in-header strip
            // scrolled away and switching blocks meant scrolling all the way back up.
            stickyHeader(key = "chapter-controls") {
                // Pinned at the top the block would otherwise slide under the status bar, which is
                // exactly where the immersive header wants to draw while it is still in flow.
                val pinned by remember {
                    derivedStateOf { listState.firstVisibleItemIndex >= 1 }
                }
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .then(if (pinned) Modifier.statusBarsPadding() else Modifier),
                ) {
                    Column(
                        modifier = Modifier.onSizeChanged { size ->
                            if (size.height > 0 && size.height != controlsHeightPx) {
                                controlsHeightPx = size.height
                                controlsMeasured = true
                            }
                        },
                    ) {
                        SecondaryTabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = MaterialTheme.colorScheme.background,
                            indicator = {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(selectedTab, matchContentSize = false),
                                    height = 2.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            divider = {
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            },
                        ) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                selectedContentColor = MaterialTheme.colorScheme.onSurface,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                text = {
                                    Text(
                                        stringResource(R.string.chapters_with_count, chapters.size),
                                        fontWeight = if (selectedTab == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                },
                            )
                            Tab(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                selectedContentColor = MaterialTheme.colorScheme.onSurface,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                text = {
                                    Text(
                                        stringResource(R.string.bookmarks_with_count, bookmarks.size),
                                        fontWeight = if (selectedTab == 1) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                },
                            )
                        }
                        if (selectedTab == 0) {
                            if (controls.selectionMode) {
                                ChapterSelectionBar(
                                    selectedCount = controls.selection.size,
                                    supportsCache = book?.isRemote == true,
                                    onSelectAllVisible = {
                                        viewModel.selectAllVisibleChapters(visibleChapters.map { it.id })
                                    },
                                    onCache = { viewModel.cacheSelectedChapters() },
                                    onClearCache = { viewModel.clearCacheForSelectedChapters() },
                                    onMark = { viewModel.markSelectedChapters(it) },
                                    onCancel = { viewModel.clearChapterSelection() },
                                    onRenameSingle = {
                                        val only = chapters.firstOrNull { it.id == controls.selection.first() }
                                        if (only != null) {
                                            editChapter = only
                                            editChapterTitle = only.displayTitle
                                        }
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            } else {
                                ChapterToolbar(
                                    controls = controls,
                                    visibleCount = visibleChapters.size,
                                    totalCount = chapters.size,
                                    cachedCount = if (book?.isRemote == true) {
                                        chapters.count { it.isCached }
                                    } else {
                                        null
                                    },
                                    groups = chapterGroups,
                                    onQueryChange = { viewModel.setChapterQuery(it) },
                                    onToggleSearch = { viewModel.toggleChapterSearch() },
                                    onToggleOrder = { viewModel.toggleChapterOrder() },
                                    onFilterChange = { viewModel.setChapterFilter(it) },
                                    onLocateCurrent = {
                                        val id = activeChapterId
                                        val target = id?.let { ChapterPicker.flatIndexOf(chapterGroups, it) }
                                        if (target != null) scrollToChapterIndex(target)
                                    },
                                    onJumpToGroup = { index ->
                                        val first = chapterGroups[index].chapters.firstOrNull()?.id
                                        val target = first?.let { ChapterPicker.flatIndexOf(chapterGroups, it) }
                                        if (target != null) {
                                            scrollToChapterIndex((target - 1).coerceAtLeast(0))
                                        }
                                    },
                                    activeGroupIndex = activeGroupIndex,
                                    accent = bookAccent,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                            if (pinned) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }
            if (selectedTab == 0) {
                chapterGroupItems(
                    groups = chapterGroups,
                    currentChapterId = activeChapterId,
                    controls = controls,
                    enabled = book?.needsReauth != true,
                    showCacheAction = book?.isRemote == true,
                    cachingChapterIds = downloadSummary.activeChapterIds,
                    currentProgressFraction = null,
                    currentIsPlaying = isBookPlaying,
                    stickyGroupHeaders = false,
                    headerColor = chapterHeaderColor,
                    accent = bookAccent,
                    onChapterClick = { chapter ->
                        if (controls.selectionMode) {
                            viewModel.toggleChapterSelection(chapter.id)
                        } else {
                            onPlayChapter(chapter.id)
                        }
                    },
                    onChapterLongClick = { viewModel.startChapterSelection(it.id) },
                    onCacheClick = { chapter ->
                        if (chapter.isCached) {
                            viewModel.clearChapterCache(chapter)
                        } else {
                            viewModel.cacheChapter(chapter)
                        }
                    },
                    rowPadding = PaddingValues(horizontal = 20.dp),
                )
                if (visibleChapters.isEmpty()) {
                    item(key = "chapters-empty") {
                        Text(
                            stringResource(R.string.chapter_picker_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp),
                        )
                    }
                }
            } else if (bookmarks.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Default.BookmarkBorder,
                        title = stringResource(R.string.no_bookmarks),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                    )
                }
            } else {
                item(key = "bookmark-card") {
                    ListSectionCard(
                        rowCount = bookmarks.size,
                        modifier = Modifier.padding(horizontal = 20.dp),
                        dividerStartIndent = 34.dp,
                    ) { index ->
                        val bm = bookmarks[index]
                        Box {
                            BookmarkRow(
                                bookmark = bm,
                                onClick = { onPlayBookmark(bm.chapterId, bm.positionMs) },
                                onLongClick = { bookmarkMenuFor = bm },
                            )
                            DropdownMenu(
                                expanded = bookmarkMenuFor?.id == bm.id,
                                onDismissRequest = { bookmarkMenuFor = null },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.edit_bookmark_note)) },
                                    onClick = {
                                        bookmarkMenuFor = null
                                        editBookmark = bm
                                        editBookmarkNote = bm.note.orEmpty()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(R.string.delete_bookmark),
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    onClick = {
                                        bookmarkMenuFor = null
                                        viewModel.deleteBookmark(bm.id)
                                    },
                                )
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    if (menu) {
        val allCompleted = chapters.isNotEmpty() && chapters.all { it.completionState == 2 }
        ModalBottomSheet(
            onDismissRequest = { menu = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    book?.title.orEmpty().ifBlank { stringResource(R.string.more) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                BookActionSheetGroup(title = "播放设置") {
                    BookActionSheetRow(
                        icon = Icons.Default.FastForward,
                        title = stringResource(R.string.skip_intro_outro),
                        subtitle = stringResource(
                            R.string.skip_intro_outro_summary,
                            (book?.skipIntroMs ?: 0L) / 1_000L,
                            (book?.skipOutroMs ?: 0L) / 1_000L,
                        ),
                        onClick = { menu = false; editSkipOffsets = true },
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    BookActionSheetRow(
                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                        title = stringResource(R.string.auto_play_next),
                        subtitle = stringResource(if (book?.autoPlayNext != false) R.string.on else R.string.off),
                        onClick = { menu = false; autoPlayDialog = true },
                    )
                    if (viewModel.canShowChapterText) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        BookActionSheetRow(
                            icon = Icons.AutoMirrored.Filled.MenuBook,
                            title = stringResource(R.string.chapter_text_open),
                            onClick = { menu = false; openCurrentChapterText() },
                        )
                    }
                    if (book?.isRemote == true && book?.isTtsVoice == true) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        BookActionSheetRow(
                            icon = Icons.Default.RecordVoiceOver,
                            title = stringResource(R.string.book_switch_voice),
                            onClick = { menu = false; viewModel.openVoiceSwitch() },
                        )
                    }
                }

                BookActionSheetGroup(title = "书籍管理") {
                    BookActionSheetRow(
                        icon = Icons.Default.Edit,
                        title = stringResource(R.string.edit_book_info),
                        onClick = {
                            menu = false
                            editTitle = book?.title.orEmpty()
                            editAuthor = book?.author.orEmpty()
                            editBook = true
                        },
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    BookActionSheetRow(
                        icon = Icons.Default.Image,
                        title = stringResource(R.string.change_cover),
                        onClick = { menu = false; coverPicker.launch("image/*") },
                    )
                    if (!book?.coverPath.isNullOrBlank()) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        BookActionSheetRow(
                            icon = Icons.Default.HideImage,
                            title = stringResource(R.string.remove_cover),
                            onClick = { menu = false; viewModel.updateBookCover(null) },
                        )
                    }
                    if (book?.isRemote == true) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        BookActionSheetRow(
                            icon = Icons.Default.Sync,
                            title = stringResource(R.string.book_check_update),
                            subtitle = book?.remoteLastChapterTitle?.takeIf { it.isNotBlank() }?.let {
                                stringResource(R.string.book_last_chapter, it)
                            },
                            enabled = !checkingUpdate,
                            onClick = { menu = false; viewModel.checkForUpdates() },
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        BookActionSheetRow(
                            icon = Icons.Default.CloudDownload,
                            title = stringResource(R.string.cache_menu),
                            onClick = { menu = false; downloadDialog = true },
                        )
                    } else {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        BookActionSheetRow(
                            icon = Icons.Default.AutoFixHigh,
                            title = stringResource(R.string.meta_sync_menu),
                            subtitle = if (book?.hasSyncedOnlineMeta == true) stringResource(R.string.meta_sync_menu_synced) else null,
                            onClick = { menu = false; viewModel.openMetaSync() },
                        )
                        if (book?.hasSyncedOnlineMeta == true) {
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            BookActionSheetRow(
                                icon = Icons.Default.Delete,
                                title = stringResource(R.string.meta_sync_clear),
                                onClick = { menu = false; viewModel.clearOnlineMeta() },
                            )
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        BookActionSheetRow(
                            icon = Icons.Default.Refresh,
                            title = stringResource(R.string.rescan_folder),
                            enabled = !rescanning && book?.needsReauth != true,
                            onClick = { menu = false; viewModel.startRescan() },
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        BookActionSheetRow(
                            icon = Icons.Default.FolderOpen,
                            title = stringResource(R.string.reauthorize_folder),
                            enabled = !reauthing,
                            onClick = { menu = false; reauthTree.launch(null) },
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    BookActionSheetRow(
                        icon = Icons.Default.DoneAll,
                        title = stringResource(if (allCompleted) R.string.clear_book_completion else R.string.mark_book_completed),
                        onClick = { menu = false; viewModel.setAllChaptersCompleted(!allCompleted) },
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                BookActionSheetRow(
                    icon = Icons.Default.Delete,
                    title = stringResource(R.string.remove_from_shelf),
                    destructive = true,
                    onClick = { menu = false; removeDownloads = false; confirmRemove = true },
                )
            }
        }
    }

    OnlineMetaSyncSheet(
        state = metaSync,
        localChapterCount = chapters.size,
        onQueryChange = viewModel::setMetaSyncQuery,
        onSearch = viewModel::searchMetaCandidates,
        onToggleCover = viewModel::setMetaSyncCover,
        onToggleChapterTitles = viewModel::setMetaSyncChapterTitles,
        onApply = viewModel::applyMetaCandidate,
        onAlignmentModeChange = viewModel::setAlignmentMode,
        onAlignmentOffsetChange = viewModel::setAlignmentOffset,
        onConfirmAlignment = viewModel::confirmAlignment,
        onBookFieldsOnly = viewModel::confirmBookFieldsOnly,
        onDismissAlignment = viewModel::dismissAlignment,
        onDismiss = viewModel::closeMetaSync,
    )

    val chapterTextState by viewModel.chapterText.collectAsStateWithLifecycle()
    if (chapterTextState.visible) {
        com.tingxia.app.ui.components.ChapterReadAlongSheet(
            chapterTitle = chapterTextState.chapterTitle,
            timeline = chapterTextState.timeline,
            loading = chapterTextState.loading,
            error = chapterTextState.error,
            onSeek = { positionMs -> viewModel.playChapterAt(positionMs) },
            onDismiss = viewModel::closeChapterText,
            onRetry = viewModel::retryChapterText,
            fontSize = readingFontSize,
            onFontSizeChange = viewModel::setReadingFontSize,
        )
    }

    val voiceSwitchState by viewModel.voiceSwitch.collectAsStateWithLifecycle()
    if (voiceSwitchState.visible) {
        VoiceSwitchSheet(
            state = voiceSwitchState,
            onPick = { removeOldVoice = false; pendingTone = it },
            onDismiss = viewModel::closeVoiceSwitch,
        )
    }

    rescanPreview?.let { preview ->
        // Read decisionVersion so weak/ambiguous decision buttons recompose and unlock "应用".
        val currentDecisionVersion = decisionVersion
        val canConfirm = remember(preview, currentDecisionVersion) { viewModel.canConfirmRescan() }
        AlertDialog(
            onDismissRequest = { viewModel.dismissRescanPreview() },
            title = { Text(stringResource(R.string.scan_results)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.scan_added, preview.plan.addedCount))
                    Text(stringResource(R.string.scan_removed, preview.plan.removedCount))
                    Text(stringResource(R.string.scan_changed, preview.plan.renamedCount))
                    preview.plan.weakMatches.forEach { (oldId, scanned) ->
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.weak_match, scanned.fileName), fontWeight = FontWeight.SemiBold)
                        val accepted = currentDecisionVersion >= 0 && viewModel.weakAccepted(oldId)
                        val decided = currentDecisionVersion >= 0 && viewModel.isWeakDecided(oldId)
                        Row {
                            TextButton(onClick = { viewModel.decideWeak(oldId, true) }) {
                                Text(
                                    stringResource(
                                        if (accepted) R.string.keep_original_selected
                                        else R.string.keep_original,
                                    ),
                                )
                            }
                            TextButton(onClick = { viewModel.decideWeak(oldId, false) }) {
                                Text(
                                    stringResource(
                                        if (decided && !accepted) {
                                            R.string.treat_as_new_selected
                                        } else {
                                            R.string.treat_as_new
                                        },
                                    ),
                                )
                            }
                        }
                    }
                    preview.plan.ambiguous.forEach { ambiguous ->
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.unable_to_confirm, ambiguous.scanned.fileName), fontWeight = FontWeight.SemiBold)
                        val choice = if (currentDecisionVersion >= 0) viewModel.ambiguousChoice(ambiguous.scanned.uri) else null
                        val decided = currentDecisionVersion >= 0 && viewModel.isAmbiguousDecided(ambiguous.scanned.uri)
                        ambiguous.candidates.forEach { candidate ->
                            TextButton(onClick = {
                                viewModel.decideAmbiguous(ambiguous.scanned.uri, candidate.oldChapter.id)
                            }) {
                                val chosen = choice == candidate.oldChapter.id
                                Text(
                                    stringResource(
                                        if (chosen) R.string.match_chapter_selected else R.string.match_chapter,
                                        candidate.oldChapter.displayTitle,
                                    ),
                                )
                            }
                        }
                        TextButton(onClick = { viewModel.decideAmbiguous(ambiguous.scanned.uri, null) }) {
                            val rejected = decided && choice == null
                            Text(
                                stringResource(
                                    if (rejected) R.string.treat_as_new_chapter_selected
                                    else R.string.treat_as_new_chapter,
                                ),
                            )
                        }
                    }
                    if (preview.affectedBookmarkCount > 0) {
                        Text(
                            stringResource(R.string.delete_related_bookmarks, preview.affectedBookmarkCount),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.confirmRescan()
                    },
                    enabled = canConfirm,
                ) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissRescanPreview() }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    pendingTone?.let { tone ->
        AlertDialog(onDismissRequest = { pendingTone = null; removeOldVoice = false }, title = { Text("切换为 ${tone.title}？") },
            text = { Column {
                Text("旧音色的未完成任务将暂停，进度和书签会保留。")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(removeOldVoice, onCheckedChange = { removeOldVoice = it })
                    Text("删除本书已有音色下载")
                }
                Text("保留的音频可在下载管理中单独清理。", style = MaterialTheme.typography.bodySmall)
            } },
            confirmButton = { TextButton(onClick = { val deleteOld = removeOldVoice; pendingTone = null; removeOldVoice = false; viewModel.switchVoice(tone, deleteOld) }) { Text("切换") } },
            dismissButton = { TextButton(onClick = { pendingTone = null; removeOldVoice = false }) { Text("取消") } })
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false; removeDownloads = false },
            title = { Text(stringResource(R.string.remove_from_shelf)) },
            text = { Column {
                Text(stringResource(R.string.remove_from_shelf_summary))
                if (book?.isRemote == true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = removeDownloads, onCheckedChange = { removeDownloads = it })
                        Text("同时删除本书所有音色的下载")
                    }
                    Text("保留的下载仍可在设置 → 下载与存储管理中清理。", style = MaterialTheme.typography.bodySmall)
                }
            } },
            confirmButton = {
                TextButton(
                    onClick = {
                        val deleteDownloads = book?.isRemote == true && removeDownloads
                        confirmRemove = false
                        removeDownloads = false
                        viewModel.removeBook(deleteDownloads = deleteDownloads) { onBack() }
                    },
                ) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false; removeDownloads = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (downloadDialog) {
        val summary = downloadSummary
        AlertDialog(
            onDismissRequest = { downloadDialog = false },
            title = { Text("下载当前音色") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(summary.label, style = MaterialTheme.typography.titleMedium)
                    if (summary.rows.isNotEmpty()) {
                        Text("已下载 ${summary.completed} · 排队 ${summary.queued} · 暂停 ${summary.paused} · 失败 ${summary.failed}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (summary.activeKeys.isNotEmpty()) {
                        TextButton(onClick = viewModel::pauseDownloads) { Text("暂停当前音色下载") }
                    }
                    if (summary.retryKeys.isNotEmpty()) {
                        TextButton(onClick = viewModel::resumeDownloads) { Text("继续 / 重试") }
                    }
                    TextButton(onClick = {
                        viewModel.downloadChapters(chapters.firstOrNull { it.completionState != 2 }?.index ?: 0, 20)
                    }) { Text("下载接下来 20 章") }
                    TextButton(onClick = { viewModel.downloadChapters() }) { Text("下载全部章节") }
                    TextButton(onClick = { downloadDialog = false; onOpenDownloads() }) {
                        Text("管理本书下载与旧音色")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { downloadDialog = false }) { Text("关闭") } },
        )
    }

    if (autoPlayDialog) {
        AlertDialog(
            onDismissRequest = { autoPlayDialog = false },
            title = { Text(stringResource(R.string.auto_play_next)) },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.auto_play_next_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = book?.autoPlayNext ?: true,
                        onCheckedChange = viewModel::setAutoPlayNext,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { autoPlayDialog = false }) { Text(stringResource(R.string.apply)) }
            },
        )
    }

    if (editBook) {
        AlertDialog(
            onDismissRequest = { editBook = false },
            title = { Text(stringResource(R.string.edit_book_info)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text(stringResource(R.string.book_title)) },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editAuthor,
                        onValueChange = { editAuthor = it },
                        label = { Text(stringResource(R.string.author_optional)) },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editTitle.isNotBlank(),
                    onClick = {
                        viewModel.updateBookMetadata(editTitle, editAuthor)
                        editBook = false
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editBook = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (editSkipOffsets) {
        SkipOffsetsDialog(
            initialIntroMs = book?.skipIntroMs ?: 0L,
            initialOutroMs = book?.skipOutroMs ?: 0L,
            onDismiss = { editSkipOffsets = false },
            onSave = viewModel::setSkipOffsets,
        )
    }

    editChapter?.let { chapter ->
        AlertDialog(
            onDismissRequest = { editChapter = null },
            title = { Text(stringResource(R.string.edit_chapter_title)) },
            text = {
                OutlinedTextField(
                    value = editChapterTitle,
                    onValueChange = { editChapterTitle = it },
                    label = { Text(stringResource(R.string.chapter_title)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateChapterTitle(chapter.id, editChapterTitle)
                    editChapter = null
                    viewModel.clearChapterSelection()
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.updateChapterTitle(chapter.id, null)
                    editChapter = null
                    viewModel.clearChapterSelection()
                }) { Text(stringResource(R.string.restore_filename)) }
            },
        )
    }

    editBookmark?.let { bookmark ->
        AlertDialog(
            onDismissRequest = { editBookmark = null },
            title = { Text(stringResource(R.string.edit_bookmark_note)) },
            text = {
                OutlinedTextField(
                    value = editBookmarkNote,
                    onValueChange = { editBookmarkNote = it },
                    label = { Text(stringResource(R.string.note_optional)) },
                    minLines = 2,
                    maxLines = 5,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateBookmarkNote(bookmark.id, editBookmarkNote)
                    editBookmark = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { editBookmark = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private data class QuickActionSpec(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String,
    val active: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
private fun BookQuickActionsRow(
    actions: List<QuickActionSpec>,
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    if (actions.isEmpty()) return
    val dark = LocalAppDarkTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        actions.forEach { action ->
            val container = if (action.active) {
                accent.copy(alpha = if (dark) 0.16f else 0.09f)
            } else {
                Color.Transparent
            }
            val content = when {
                !action.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                action.active -> accent
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                onClick = action.onClick,
                enabled = action.enabled,
                shape = RoundedCornerShape(10.dp),
                color = container,
                contentColor = content,
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        action.icon,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                    Text(
                        action.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (action.active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookActionSheetGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
        )
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        content()
    }
}

@Composable
private fun BookActionSheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentTint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = contentTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HeaderIconButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Transparent,
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
            ) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookmarkRow(
    bookmark: Bookmark,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(vertical = 10.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.BookmarkBorder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val chapterLabel = bookmark.chapterIndex?.let {
                    stringResource(R.string.chapter_number, it + 1)
                } ?: stringResource(R.string.chapter)
                Text(
                    stringResource(R.string.bookmark_position, chapterLabel, formatDuration(bookmark.positionMs)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                bookmark.note?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                bookmark.chapterTitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
