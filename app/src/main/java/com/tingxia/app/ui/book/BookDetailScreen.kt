package com.tingxia.app.ui.book

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.components.EmptyState
import com.tingxia.app.ui.components.ListSectionCard
import com.tingxia.app.ui.components.SectionCard
import com.tingxia.app.ui.components.SkipOffsetsDialog
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.components.formatWordCount
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxCheckCircle
import com.tingxia.app.ui.designsystem.TxDropdownDivider
import com.tingxia.app.ui.designsystem.TxDropdownMenu
import com.tingxia.app.ui.designsystem.TxDropdownMenuItem
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxProgressBar
import com.tingxia.app.ui.designsystem.TxSheetActionRow
import com.tingxia.app.ui.designsystem.TxSheetDestructiveButton
import com.tingxia.app.ui.designsystem.TxSheetDivider
import com.tingxia.app.ui.designsystem.TxSheetGroup
import com.tingxia.app.ui.designsystem.TxSheetHeader
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.TxSwitch
import com.tingxia.app.ui.designsystem.TxTextField
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_AUDIO
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.bookCoverShape
import com.tingxia.app.ui.theme.contrastInk
import com.tingxia.app.ui.theme.rememberCoverAccent
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync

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
    val pinnedTopBarHeightDp = 52.dp
    val pinnedTopBarPx = with(density) { pinnedTopBarHeightDp.roundToPx() }
    // Estimate first, measure second: the pinned block may not be composed yet when the jump runs
    // (a tall book header can fill the viewport on its own), and blocking on the measurement would
    // mean no jump at all.
    var controlsHeightPx by remember { mutableIntStateOf(with(density) { 136.dp.roundToPx() }) }
    var controlsMeasured by remember { mutableStateOf(false) }
    val stickyOffsetPx = { -(controlsHeightPx + statusBarPx + pinnedTopBarPx) }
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

    val dock = LocalDockHeight.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            TxSnackbarHost(
                hostState = snackbar,
                modifier = if (dock == 0.dp) Modifier.navigationBarsPadding() else Modifier,
            )
        },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            AnimatedVisibility(
                visible = showScrollTop,
                enter = fadeIn() + scaleIn(initialScale = 0.8f),
                exit = fadeOut() + scaleOut(targetScale = 0.8f),
                modifier = if (dock == 0.dp) Modifier.navigationBarsPadding() else Modifier,
            ) {
                SmallFloatingActionButton(
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                ) {
                    Icon(
                        Icons.Rounded.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.back_to_top),
                    )
                }
            }
        },
    ) { innerPadding ->
        val scrolledTopBar by remember {
            derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 72 }
        }
        val topBarAlpha by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (scrolledTopBar) 0.96f else 0f,
            animationSpec = androidx.compose.animation.core.tween(180),
            label = "bookDetailTopBarAlpha",
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(if (dock == 0.dp) Modifier.navigationBarsPadding() else Modifier),
        ) {
            item {
                // V4.5 Pure Editorial Luxury: smooth multi-stop ambient wash + 208dp cover-tinted diffused shadow.
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to bookAccent.copy(alpha = if (dark) 0.16f else 0.085f),
                                    0.48f to bookAccent.copy(alpha = if (dark) 0.055f else 0.028f),
                                    0.84f to bookAccent.copy(alpha = if (dark) 0.01f else 0.005f),
                                    1f to MaterialTheme.colorScheme.background,
                                ),
                            ),
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.statusBarsPadding().height(pinnedTopBarHeightDp))
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier.shadow(
                                elevation = if (dark) 0.dp else 14.dp,
                                shape = bookCoverShape(CoverCorner.Detail),
                                ambientColor = bookAccent.copy(alpha = 0.30f),
                                spotColor = bookAccent.copy(alpha = 0.36f),
                            ),
                        ) {
                            BookCover(
                                title = book?.title.orEmpty(),
                                coverPath = book?.coverPath,
                                size = 208.dp,
                                ratio = COVER_RATIO_AUDIO,
                                corner = CoverCorner.Detail,
                                framed = true,
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = book?.title.orEmpty(),
                            style = BookType.titleLarge.copy(
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                        book?.author?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 24.dp),
                            )
                        }
                        val metaTags = buildList<String> {
                            if (book?.isRemote == true) {
                                add(
                                    when {
                                        book?.isXimalaya == true -> "喜马拉雅"
                                        book?.isTtsVoice == true -> stringResource(R.string.online_badge_tts_only)
                                        else -> stringResource(R.string.online_narrated)
                                    },
                                )
                            }
                            add(
                                stringResource(
                                    R.string.book_chapter_duration,
                                    chapters.size,
                                    formatDuration(book?.totalDurationMs ?: 0),
                                ),
                            )
                            book?.remoteFinished?.let {
                                add(stringResource(if (it) R.string.book_finished else R.string.book_serial))
                            }
                            book?.category?.takeIf { it.isNotBlank() }?.let { add(it) }
                            book?.remoteScore?.takeIf { it.isNotBlank() }?.let {
                                add(stringResource(R.string.online_score, it))
                            }
                            book?.wordCount?.takeIf { it > 0 }?.let { words ->
                                add(stringResource(R.string.word_count_wan, formatWordCount(words)))
                            }
                        }
                        if (metaTags.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = metaTags.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 24.dp),
                            )
                        }
                        book?.let { current ->
                            if (current.remoteNewChapterCount > 0) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.book_new_chapters, current.remoteNewChapterCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }

                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    val primaryCtaText = stringResource(
                        when {
                            isBookPlaying -> R.string.now_playing
                            (book?.lastPlayedAt ?: 0) > 0 -> R.string.continue_playback
                            else -> R.string.start_playback
                        },
                    )
                    // Single-line twin CTA row (solid studio ink + light mist secondary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onContinue,
                            modifier = Modifier.weight(1f).height(44.dp),
                            enabled = book?.needsReauth != true && !reauthing && !rescanning,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onBackground,
                                contentColor = MaterialTheme.colorScheme.background,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                        ) {
                            Icon(
                                if (isBookPlaying) Icons.Outlined.Headphones else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = primaryCtaText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (book?.isRemote == true) {
                            Surface(
                                onClick = { downloadDialog = true },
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
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        AppIcons.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = downloadSummary.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        } else {
                            Surface(
                                onClick = viewModel::openMetaSync,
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
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        Icons.Outlined.AutoFixHigh,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.quick_sync_meta),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    val hasSkip = (book?.skipIntroMs ?: 0L) > 0L || (book?.skipOutroMs ?: 0L) > 0L
                    val quickActions = buildList {
                        if (book?.isRemote == true) {
                            if (viewModel.canShowChapterText) {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.AutoMirrored.Outlined.MenuBook,
                                        label = stringResource(R.string.quick_text),
                                        onClick = openCurrentChapterText,
                                    ),
                                )
                            }
                            if (book?.isTtsVoice == true) {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.Outlined.RecordVoiceOver,
                                        label = stringResource(R.string.quick_voice),
                                        onClick = viewModel::openVoiceSwitch,
                                    ),
                                )
                            }
                            if (book?.remoteFinished != true) {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.Rounded.Sync,
                                        label = stringResource(R.string.quick_update),
                                        active = (book?.remoteNewChapterCount ?: 0) > 0,
                                        enabled = !checkingUpdate,
                                        onClick = viewModel::checkForUpdates,
                                    ),
                                )
                            }
                            add(
                                QuickActionSpec(
                                    icon = AppIcons.SkipTrim,
                                    label = stringResource(R.string.quick_skip),
                                    active = hasSkip,
                                    onClick = { editSkipOffsets = true },
                                ),
                            )
                        } else {
                            if (viewModel.canShowChapterText) {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.AutoMirrored.Outlined.MenuBook,
                                        label = stringResource(R.string.quick_text),
                                        onClick = openCurrentChapterText,
                                    ),
                                )
                            } else {
                                add(
                                    QuickActionSpec(
                                        icon = Icons.Outlined.Image,
                                        label = stringResource(R.string.change_cover),
                                        onClick = { coverPicker.launch("image/*") },
                                    ),
                                )
                            }
                            add(
                                QuickActionSpec(
                                    icon = Icons.Rounded.Refresh,
                                    label = stringResource(R.string.quick_rescan),
                                    enabled = !rescanning && book?.needsReauth != true,
                                    onClick = viewModel::startRescan,
                                ),
                            )
                            add(
                                QuickActionSpec(
                                    icon = Icons.Rounded.FastForward,
                                    label = stringResource(R.string.quick_skip),
                                    active = hasSkip,
                                    onClick = { editSkipOffsets = true },
                                ),
                            )
                        }
                    }
                    BookQuickActionsRow(actions = quickActions, accent = MaterialTheme.colorScheme.onBackground)

                    if ((book?.lastPlayedAt ?: 0) > 0) {
                        Spacer(Modifier.height(14.dp))
                        val curTitle = book?.currentChapterId?.let { cid ->
                            chapters.firstOrNull { it.id == cid }?.displayTitle
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = curTitle ?: stringResource(R.string.listening_progress),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.remaining_time,
                                    remainingMs?.let(::formatDuration) ?: "--:--",
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        TxProgressBar(
                            progress = book?.progressFraction ?: 0f,
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.14f else 0.08f),
                            height = 2.5.dp,
                        )
                    }

                    book?.description?.takeIf { it.isNotBlank() }?.let { description ->
                        var expanded by remember { mutableStateOf(false) }
                        Spacer(Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { expanded = !expanded }
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                text = description.trim(),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (expanded) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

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
                                Button(
                                    onClick = { reauthTree.launch(null) },
                                    enabled = !reauthing,
                                    modifier = Modifier.fillMaxWidth().height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                ) {
                                    Text(
                                        stringResource(
                                            if (reauthing) R.string.reauthorizing else R.string.reauthorize_folder,
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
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
                    Spacer(Modifier.height(16.dp))
                }
                TxSectionBand()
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
                        .then(if (pinned) Modifier.statusBarsPadding().padding(top = pinnedTopBarHeightDp) else Modifier),
                ) {
                    Column(
                        modifier = Modifier.onSizeChanged { size ->
                            if (size.height > 0 && size.height != controlsHeightPx) {
                                controlsHeightPx = size.height
                                controlsMeasured = true
                            }
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(
                                0 to stringResource(R.string.chapters_with_count, chapters.size),
                                1 to stringResource(R.string.bookmarks_with_count, bookmarks.size),
                            ).forEach { (idx, tabLabel) ->
                                val active = selectedTab == idx
                                Column(
                                    modifier = Modifier
                                        .clickable(
                                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                            indication = null,
                                            onClick = { selectedTab = idx },
                                        )
                                        .padding(top = 6.dp, bottom = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = tabLabel,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontSize = 15.5.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(width = 22.dp, height = 3.dp)
                                            .clip(CircleShape)
                                            .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent),
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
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
                        icon = Icons.Rounded.BookmarkBorder,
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
                            TxDropdownMenu(
                                expanded = bookmarkMenuFor?.id == bm.id,
                                onDismissRequest = { bookmarkMenuFor = null },
                            ) {
                                TxDropdownMenuItem(
                                    text = stringResource(R.string.edit_bookmark_note),
                                    leadingIcon = Icons.Outlined.Edit,
                                    onClick = {
                                        bookmarkMenuFor = null
                                        editBookmark = bm
                                        editBookmarkNote = bm.note.orEmpty()
                                    },
                                )
                                TxDropdownDivider()
                                TxDropdownMenuItem(
                                    text = stringResource(R.string.delete_bookmark),
                                    leadingIcon = Icons.Outlined.Delete,
                                    destructive = true,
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
        // Pinned overlay top bar prevents the cover from colliding with the status bar on scroll
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background.copy(alpha = topBarAlpha)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(pinnedTopBarHeightDp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderIconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = scrolledTopBar,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        Text(
                            text = book?.title.orEmpty(),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HeaderIconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more))
                }
            }
            if (scrolledTopBar) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        }
    }

    if (menu) {
        val allCompleted = chapters.isNotEmpty() && chapters.all { it.completionState == 2 }
        val introSec = (book?.skipIntroMs ?: 0L) / 1_000L
        val outroSec = (book?.skipOutroMs ?: 0L) / 1_000L
        val autoPlayEnabled = book?.autoPlayNext ?: true
        val headerSubtitle = buildList {
            book?.author?.takeIf { it.isNotBlank() }?.let(::add)
            if (chapters.isNotEmpty()) add("共 ${chapters.size} 章")
        }.joinToString(" · ")
        TxModalSheet(
            onDismissRequest = { menu = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TxSheetHeader(
                    title = book?.title.orEmpty().ifBlank { stringResource(R.string.more) },
                    subtitle = headerSubtitle.ifBlank { null },
                    leading = {
                        BookCover(
                            title = book?.title.orEmpty(),
                            coverPath = book?.coverPath,
                            size = 44.dp,
                            ratio = COVER_RATIO_AUDIO,
                            corner = CoverCorner.Card,
                            framed = true,
                        )
                    },
                    onClose = { menu = false },
                )

                TxSheetGroup(title = "播放设置") {
                    TxSheetActionRow(
                        icon = AppIcons.SkipTrim,
                        title = stringResource(R.string.skip_intro_outro),
                        trailingText = if (introSec > 0L || outroSec > 0L) "头 ${introSec}s · 尾 ${outroSec}s" else "未设置",
                        onClick = { menu = false; editSkipOffsets = true },
                    )
                    TxSheetDivider()
                    TxSheetActionRow(
                        icon = AppIcons.Chapters,
                        title = stringResource(R.string.auto_play_next),
                        showChevron = false,
                        trailing = {
                            TxSwitch(
                                checked = autoPlayEnabled,
                                onCheckedChange = viewModel::setAutoPlayNext,
                            )
                        },
                        onClick = { viewModel.setAutoPlayNext(!autoPlayEnabled) },
                    )
                    if (viewModel.canShowChapterText) {
                        TxSheetDivider()
                        TxSheetActionRow(
                            icon = Icons.AutoMirrored.Outlined.MenuBook,
                            title = stringResource(R.string.chapter_text_open),
                            onClick = { menu = false; openCurrentChapterText() },
                        )
                    }
                    if (book?.isRemote == true && book?.isTtsVoice == true) {
                        TxSheetDivider()
                        TxSheetActionRow(
                            icon = Icons.Outlined.RecordVoiceOver,
                            title = stringResource(R.string.book_switch_voice),
                            onClick = { menu = false; viewModel.openVoiceSwitch() },
                        )
                    }
                }

                TxSheetGroup(title = "书籍管理") {
                    TxSheetActionRow(
                        icon = Icons.Outlined.Edit,
                        title = stringResource(R.string.edit_book_info),
                        onClick = {
                            menu = false
                            editTitle = book?.title.orEmpty()
                            editAuthor = book?.author.orEmpty()
                            editBook = true
                        },
                    )
                    TxSheetDivider()
                    TxSheetActionRow(
                        icon = Icons.Outlined.Image,
                        title = stringResource(R.string.change_cover),
                        trailing = if (!book?.coverPath.isNullOrBlank()) {
                            {
                                Surface(
                                    onClick = { menu = false; viewModel.updateBookCover(null) },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ) {
                                    Text(
                                        text = "移除",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        showChevron = book?.coverPath.isNullOrBlank(),
                        onClick = { menu = false; coverPicker.launch("image/*") },
                    )
                    if (book?.isRemote == true) {
                        TxSheetDivider()
                        TxSheetActionRow(
                            icon = Icons.Rounded.Sync,
                            title = stringResource(R.string.book_check_update),
                            subtitle = book?.remoteLastChapterTitle?.takeIf { it.isNotBlank() }?.let {
                                stringResource(R.string.book_last_chapter, it)
                            },
                            enabled = !checkingUpdate,
                            onClick = { menu = false; viewModel.checkForUpdates() },
                        )
                        TxSheetDivider()
                        TxSheetActionRow(
                            icon = AppIcons.Download,
                            title = stringResource(R.string.cache_menu),
                            trailingText = if (downloadSummary.completed > 0) "已下 ${downloadSummary.completed} 章" else null,
                            onClick = { menu = false; downloadDialog = true },
                        )
                    } else {
                        TxSheetDivider()
                        TxSheetActionRow(
                            icon = Icons.Outlined.AutoFixHigh,
                            title = stringResource(R.string.meta_sync_menu),
                            subtitle = if (book?.hasSyncedOnlineMeta == true) stringResource(R.string.meta_sync_menu_synced) else null,
                            onClick = { menu = false; viewModel.openMetaSync() },
                        )
                        if (book?.hasSyncedOnlineMeta == true) {
                            TxSheetDivider()
                            TxSheetActionRow(
                                icon = Icons.Outlined.Delete,
                                title = stringResource(R.string.meta_sync_clear),
                                onClick = { menu = false; viewModel.clearOnlineMeta() },
                            )
                        }
                        TxSheetDivider()
                        TxSheetActionRow(
                            icon = Icons.Rounded.Refresh,
                            title = stringResource(R.string.rescan_folder),
                            enabled = !rescanning && book?.needsReauth != true,
                            onClick = { menu = false; viewModel.startRescan() },
                        )
                        TxSheetDivider()
                        TxSheetActionRow(
                            icon = Icons.Outlined.FolderOpen,
                            title = stringResource(R.string.reauthorize_folder),
                            enabled = !reauthing,
                            onClick = { menu = false; reauthTree.launch(null) },
                        )
                    }
                    TxSheetDivider()
                    TxSheetActionRow(
                        icon = AppIcons.CheckCircleThin,
                        title = stringResource(if (allCompleted) R.string.clear_book_completion else R.string.mark_book_completed),
                        onClick = { menu = false; viewModel.setAllChaptersCompleted(!allCompleted) },
                    )
                }

                TxSheetDestructiveButton(
                    icon = Icons.Outlined.Delete,
                    label = stringResource(R.string.remove_from_shelf),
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
        TxAlertDialog(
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
        TxAlertDialog(onDismissRequest = { pendingTone = null; removeOldVoice = false }, title = { Text("切换为 ${tone.title}？") },
            text = { Column {
                Text("旧音色的未完成任务将暂停，进度和书签会保留。")
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { removeOldVoice = !removeOldVoice }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TxCheckCircle(checked = removeOldVoice)
                    Text("删除本书已有音色下载", style = MaterialTheme.typography.bodyMedium)
                }
                Text("保留的音频可在下载管理中单独清理。", style = MaterialTheme.typography.bodySmall)
            } },
            confirmButton = { TextButton(onClick = { val deleteOld = removeOldVoice; pendingTone = null; removeOldVoice = false; viewModel.switchVoice(tone, deleteOld) }) { Text("切换") } },
            dismissButton = { TextButton(onClick = { pendingTone = null; removeOldVoice = false }) { Text("取消") } })
    }
    if (confirmRemove) {
        TxAlertDialog(
            onDismissRequest = { confirmRemove = false; removeDownloads = false },
            title = { Text(stringResource(R.string.remove_from_shelf)) },
            text = { Column {
                Text(stringResource(R.string.remove_from_shelf_summary))
                if (book?.isRemote == true) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { removeDownloads = !removeDownloads }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TxCheckCircle(checked = removeDownloads)
                        Text("同时删除本书所有音色的下载", style = MaterialTheme.typography.bodyMedium)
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
                ) {
                    Text(
                        stringResource(R.string.remove),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false; removeDownloads = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (downloadDialog) {
        val summary = downloadSummary
        TxModalSheet(
            onDismissRequest = { downloadDialog = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val statusLine = if (summary.rows.isNotEmpty()) {
                    "${summary.label} · 已下 ${summary.completed} · 排队 ${summary.queued} · 暂停 ${summary.paused} · 失败 ${summary.failed}"
                } else {
                    summary.label
                }
                TxSheetHeader(
                    title = "离线下载",
                    subtitle = statusLine,
                    onClose = { downloadDialog = false },
                )
                TxSheetGroup {
                    var needDiv = false
                    if (summary.activeKeys.isNotEmpty()) {
                        TxSheetActionRow(
                            icon = Icons.Rounded.Pause,
                            title = "暂停当前音色下载",
                            showChevron = false,
                            onClick = {
                                viewModel.pauseDownloads()
                                downloadDialog = false
                            },
                        )
                        needDiv = true
                    }
                    if (summary.retryKeys.isNotEmpty()) {
                        if (needDiv) TxSheetDivider()
                        TxSheetActionRow(
                            icon = Icons.Rounded.PlayArrow,
                            title = "继续 / 重试失败章节",
                            showChevron = false,
                            onClick = {
                                viewModel.resumeDownloads()
                                downloadDialog = false
                            },
                        )
                        needDiv = true
                    }
                    if (needDiv) TxSheetDivider()
                    TxSheetActionRow(
                        icon = AppIcons.Download,
                        title = "下载接下来 20 章",
                        subtitle = "从当前未听完章节向后缓存",
                        showChevron = false,
                        onClick = {
                            viewModel.downloadChapters(chapters.firstOrNull { it.completionState != 2 }?.index ?: 0, 20)
                            downloadDialog = false
                        },
                    )
                    TxSheetDivider()
                    TxSheetActionRow(
                        icon = AppIcons.CheckCircleThin,
                        title = "下载全部章节",
                        trailingText = "共 ${chapters.size} 章",
                        showChevron = false,
                        onClick = {
                            viewModel.downloadChapters()
                            downloadDialog = false
                        },
                    )
                }
                TxSheetGroup {
                    TxSheetActionRow(
                        icon = Icons.Outlined.FolderOpen,
                        title = "管理本书下载与旧音色",
                        onClick = {
                            downloadDialog = false
                            onOpenDownloads()
                        },
                    )
                }
            }
        }
    }

    if (autoPlayDialog) {
        TxAlertDialog(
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
                    Spacer(Modifier.width(12.dp))
                    TxSwitch(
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
        TxAlertDialog(
            onDismissRequest = { editBook = false },
            title = { Text(stringResource(R.string.edit_book_info)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TxTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = stringResource(R.string.book_title),
                        singleLine = true,
                    )
                    TxTextField(
                        value = editAuthor,
                        onValueChange = { editAuthor = it },
                        label = stringResource(R.string.author_optional),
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
            onApplyRecommendedSkip = if (book?.isXimalaya == true) viewModel::applyXimalayaRecommendedSkip else null,
        )
    }

    editChapter?.let { chapter ->
        TxAlertDialog(
            onDismissRequest = { editChapter = null },
            title = { Text(stringResource(R.string.edit_chapter_title)) },
            text = {
                TxTextField(
                    value = editChapterTitle,
                    onValueChange = { editChapterTitle = it },
                    label = stringResource(R.string.chapter_title),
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
        TxAlertDialog(
            onDismissRequest = { editBookmark = null },
            title = { Text(stringResource(R.string.edit_bookmark_note)) },
            text = {
                TxTextField(
                    value = editBookmarkNote,
                    onValueChange = { editBookmarkNote = it },
                    label = stringResource(R.string.note_optional),
                    singleLine = false,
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
    accent: Color = MaterialTheme.colorScheme.onBackground,
) {
    if (actions.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEach { action ->
            val content = when {
                !action.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                action.active -> accent
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = action.enabled, onClick = action.onClick)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    action.icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    action.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (action.active) FontWeight.SemiBold else FontWeight.Medium,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
                Icons.Rounded.BookmarkBorder,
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
