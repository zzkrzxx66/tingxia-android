package com.tingxia.app.ui.navigation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tingxia.app.R
import com.tingxia.app.music.ui.MusicCatalogDetailScreen
import com.tingxia.app.music.ui.MusicCatalogViewModel
import com.tingxia.app.music.ui.MusicDownloadsScreen
import com.tingxia.app.music.ui.MusicMiniPlayer
import com.tingxia.app.music.ui.MusicPlayerScreen
import com.tingxia.app.music.ui.MusicPluginsScreen
import com.tingxia.app.music.ui.MusicToolsViewModel
import com.tingxia.app.music.ui.MusicViewModel
import com.tingxia.app.player.SleepTimerMode
import com.tingxia.app.player.SleepTimerScope
import com.tingxia.app.ui.book.BookDetailScreen
import com.tingxia.app.ui.components.AppIcons
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxLayout
import com.tingxia.app.ui.designsystem.TxMotion
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.animateTxColor
import com.tingxia.app.ui.designsystem.frostedDock
import com.tingxia.app.ui.designsystem.quietSelectable
import com.tingxia.app.ui.designsystem.rememberAnimationsEnabled
import com.tingxia.app.ui.designsystem.txSettingsPageBackground
import com.tingxia.app.ui.home.BookStoreTabScreen
import com.tingxia.app.ui.home.BooksShelfTabScreen
import com.tingxia.app.ui.home.CatalogSource
import com.tingxia.app.ui.home.MusicDiscoverSubTab
import com.tingxia.app.ui.home.MusicDiscoverTabScreen
import com.tingxia.app.ui.home.MusicLibrarySubTab
import com.tingxia.app.ui.home.MusicLibraryTabScreen
import com.tingxia.app.ui.home.ProfileScreen
import com.tingxia.app.ui.player.ChapterPickerSheet
import com.tingxia.app.ui.player.FullPlayerScreen
import com.tingxia.app.ui.player.MiniPlayerBar
import com.tingxia.app.ui.player.PlayerViewModel
import com.tingxia.app.ui.settings.SettingsScreen
import com.tingxia.app.ui.shelf.ShelfViewModel
import com.tingxia.app.ui.shelf.XimalayaCatalogViewModel
import com.tingxia.app.ui.stats.StatsScreen
import com.tingxia.app.ui.theme.TingXiaTheme
import com.tingxia.app.ui.theme.TxDarkStageTheme
import com.tingxia.app.ximalaya.XimalayaAccountScreen
import com.tingxia.app.ximalaya.XimalayaCommentsSheet
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

object Routes {
    // 5 balanced, non-overlapping top-level tabs (听书 · 书城 · 音乐 · 乐馆 · 我的)
    const val BOOKS = "books"
    const val BOOK_STORE = "bookstore"
    const val MUSIC = "music"
    const val MUSIC_DISCOVER = "music_discover"
    const val STATS = "stats"
    const val PROFILE = "profile"

    // Secondary & detail destinations
    const val BOOK = "book/{bookId}"
    const val PLAYER = "player"
    const val DOWNLOADS = "downloads?bookId={bookId}"
    fun downloads(bookId: Long? = null) = bookId?.let { "downloads?bookId=$it" } ?: "downloads"

    const val MUSIC_DOWNLOADS = "music/downloads"
    const val MUSIC_PLAYER = "music/player"
    const val MUSIC_PLUGINS = "music/plugins"
    const val MUSIC_CATALOG_DETAIL = "music/catalog/detail"
    const val XIMALAYA_ACCOUNT = "ximalaya/account"
    const val SETTINGS = "settings"
    const val OPEN_SOURCE = "settings/licenses"

    fun book(bookId: Long) = "book/$bookId"
}

private enum class ActiveAudioKind {
    BOOKS,
    MUSIC,
}

private val TOP_LEVEL_ROUTES = setOf(
    Routes.BOOKS,
    Routes.BOOK_STORE,
    Routes.MUSIC,
    Routes.MUSIC_DISCOVER,
    Routes.PROFILE,
)

@Composable
fun TingXiaNavHost(
    playerViewModel: PlayerViewModel = hiltViewModel(),
    shelfViewModel: ShelfViewModel = hiltViewModel(),
    ximalayaCatalogViewModel: XimalayaCatalogViewModel = hiltViewModel(),
    musicViewModel: MusicViewModel = hiltViewModel(),
    musicCatalogViewModel: MusicCatalogViewModel = hiltViewModel(),
    musicToolsViewModel: MusicToolsViewModel = hiltViewModel(),
    musicOpenRequest: Long = 0,
    bookPlayerOpenRequest: Long = 0,
    downloadsOpenRequest: Long = 0,
    musicDownloadsOpenRequest: Long = 0,
) {
    val context = LocalContext.current
    val navPrefs = remember(context) {
        context.getSharedPreferences("tingxia_nav_prefs", Context.MODE_PRIVATE)
    }
    val initialTab = remember(navPrefs) {
        when (navPrefs.getString("last_tab", Routes.BOOKS)) {
            Routes.BOOK_STORE -> Routes.BOOK_STORE
            Routes.MUSIC -> Routes.MUSIC
            Routes.MUSIC_DISCOVER -> Routes.MUSIC_DISCOVER
            else -> Routes.BOOKS
        }
    }

    val navController = rememberNavController()
    val bookSummary by remember(playerViewModel) {
        playerViewModel.state.map { it.bookId to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = null to false,
    )
    val activeBookId = bookSummary.first
    val isBookPlaying = bookSummary.second
    val downloadMessage by playerViewModel.downloadMessage.collectAsStateWithLifecycle()
    val toast by playerViewModel.toast.collectAsStateWithLifecycle()
    val musicSummary by remember(musicViewModel) {
        musicViewModel.playback.map { it.hasMedia to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = false to false,
    )
    val hasMusicMedia = musicSummary.first
    val isMusicPlaying = musicSummary.second
    val musicMessage by musicViewModel.message.collectAsStateWithLifecycle()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    var bookStoreSource by rememberSaveable { mutableStateOf(CatalogSource.XIMALAYA) }
    var musicLibrarySubTab by rememberSaveable { mutableStateOf(MusicLibrarySubTab.SONGS) }
    var musicDiscoverSubTab by rememberSaveable { mutableStateOf(MusicDiscoverSubTab.RECOMMEND) }
    var lastActiveMedia by rememberSaveable { mutableStateOf<ActiveAudioKind?>(null) }

    LaunchedEffect(currentRoute) {
        if (currentRoute in setOf(Routes.BOOKS, Routes.BOOK_STORE, Routes.MUSIC, Routes.MUSIC_DISCOVER)) {
            navPrefs.edit().putString("last_tab", currentRoute).apply()
        }
        if (currentRoute in TOP_LEVEL_ROUTES) {
            musicCatalogViewModel.resetDetails()
        }
    }
    LaunchedEffect(isMusicPlaying) {
        if (isMusicPlaying) lastActiveMedia = ActiveAudioKind.MUSIC
    }
    LaunchedEffect(isBookPlaying) {
        if (isBookPlaying) lastActiveMedia = ActiveAudioKind.BOOKS
    }

    val inBooksContext = currentRoute == Routes.BOOKS ||
        currentRoute == Routes.BOOK_STORE ||
        currentRoute == Routes.BOOK ||
        currentRoute == Routes.DOWNLOADS
    val inMusicContext = currentRoute == Routes.MUSIC ||
        currentRoute == Routes.MUSIC_DISCOVER ||
        currentRoute == Routes.MUSIC_CATALOG_DETAIL ||
        currentRoute == Routes.MUSIC_DOWNLOADS ||
        currentRoute == Routes.MUSIC_PLUGINS

    val miniMode: ActiveAudioKind? = when {
        currentRoute == Routes.PLAYER || currentRoute == Routes.MUSIC_PLAYER -> null
        // Actively playing audio always stays one tap away across all screens.
        isMusicPlaying -> ActiveAudioKind.MUSIC
        isBookPlaying -> ActiveAudioKind.BOOKS
        // Smart deduplication when paused on 听书 shelf (top spotlight already represents the paused book).
        currentRoute == Routes.BOOKS && activeBookId != null -> null
        // When paused, keep Books and Music clean and non-intrusive.
        inBooksContext -> if (activeBookId != null) ActiveAudioKind.BOOKS else null
        inMusicContext -> if (hasMusicMedia) ActiveAudioKind.MUSIC else null
        lastActiveMedia == ActiveAudioKind.MUSIC && hasMusicMedia -> ActiveAudioKind.MUSIC
        lastActiveMedia == ActiveAudioKind.BOOKS && activeBookId != null -> ActiveAudioKind.BOOKS
        hasMusicMedia -> ActiveAudioKind.MUSIC
        activeBookId != null -> ActiveAudioKind.BOOKS
        else -> null
    }
    val showMini = miniMode != null
    val atTopLevel = currentRoute in TOP_LEVEL_ROUTES

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(downloadMessage, currentRoute) {
        if (currentRoute != Routes.DOWNLOADS) {
            downloadMessage?.let {
                snackbar.showSnackbar(it)
                playerViewModel.downloadMessage.compareAndSet(it, null)
            }
        }
    }
    val notificationDeniedMessage = stringResource(R.string.notification_permission_denied)
    val skipChapterLabel = stringResource(R.string.skip_chapter)
    val permissionPrompts = remember(context) {
        context.getSharedPreferences("permission_prompts", Context.MODE_PRIVATE)
    }
    var pendingPlayback by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingPlayback
        pendingPlayback = null
        action?.invoke()
        if (!granted) {
            playerViewModel.showMessage(notificationDeniedMessage)
        }
    }
    val startPlayback: ((() -> Unit) -> Unit) = { action ->
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission && !permissionPrompts.getBoolean("notificationsAsked", false)) {
            permissionPrompts.edit().putBoolean("notificationsAsked", true).apply()
            pendingPlayback = action
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    val navigateTab: (String) -> Unit = { target ->
        if (currentRoute == target) {
            when (target) {
                Routes.BOOK_STORE -> {
                    shelfViewModel.clearFqSelection()
                    ximalayaCatalogViewModel.resetNested()
                }
                Routes.MUSIC -> {
                    musicCatalogViewModel.resetDetails()
                    musicViewModel.selectedPlaylist.value = null
                }
                Routes.MUSIC_DISCOVER -> {
                    musicCatalogViewModel.resetDetails()
                }
            }
        } else {
            navController.navigate(target) {
                popUpTo(navController.graph.startDestinationId) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val playBookAction: (Long) -> Unit = { id ->
        val current = playerViewModel.state.value
        val loadedAndHealthy = current.bookId == id &&
            current.chapterId != null &&
            current.lastError == null &&
            !current.needsReauth &&
            current.isConnected
        if (loadedAndHealthy) {
            if (current.isPlaying) {
                playerViewModel.togglePlayPause()
            } else {
                startPlayback {
                    playerViewModel.togglePlayPause()
                    navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                }
            }
        } else {
            startPlayback {
                playerViewModel.playBook(id) { ok ->
                    if (ok) navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                }
            }
        }
    }

    val openMusicCatalogDetail: () -> Unit = {
        navController.navigate(Routes.MUSIC_CATALOG_DETAIL) { launchSingleTop = true }
    }

    LaunchedEffect(downloadsOpenRequest) {
        if (downloadsOpenRequest > 0) navController.navigate(Routes.downloads()) { launchSingleTop = true }
    }
    LaunchedEffect(musicDownloadsOpenRequest) {
        if (musicDownloadsOpenRequest > 0) navController.navigate(Routes.MUSIC_DOWNLOADS) { launchSingleTop = true }
    }
    LaunchedEffect(bookPlayerOpenRequest) {
        if (bookPlayerOpenRequest > 0) {
            var hasBook = playerViewModel.state.value.bookId != null
            if (!hasBook) {
                hasBook = withTimeoutOrNull(600L) {
                    playerViewModel.state.first { it.bookId != null }
                    true
                } ?: false
            }
            if (hasBook) {
                navController.navigate(Routes.PLAYER) { launchSingleTop = true }
            } else {
                navigateTab(Routes.BOOKS)
            }
        }
    }
    LaunchedEffect(musicOpenRequest) {
        if (musicOpenRequest > 0) {
            var ready = musicViewModel.playback.value.hasMedia
            if (!ready) {
                ready = withTimeoutOrNull(600L) {
                    musicViewModel.playback.first { it.hasMedia }
                    true
                } ?: false
            }
            if (ready) {
                navController.navigate(Routes.MUSIC_PLAYER) { launchSingleTop = true }
            } else {
                navigateTab(Routes.MUSIC)
            }
        }
    }

    var musicErrorSeq by remember { mutableLongStateOf(0L) }
    var handledMusicErrorSeq by remember { mutableLongStateOf(0L) }
    var latestMusicError by remember { mutableStateOf<Pair<Long, String>?>(null) }
    LaunchedEffect(musicViewModel) {
        var prevError: String? = null
        var prevId: String? = null
        musicViewModel.playback.collect { st ->
            val err = st.error
            if (err != null && (err != prevError || st.currentId != prevId)) {
                musicErrorSeq++
                latestMusicError = musicErrorSeq to err
            } else if (err == null) {
                latestMusicError = null
            }
            prevError = err
            prevId = st.currentId
        }
    }
    LaunchedEffect(latestMusicError?.first, currentRoute) {
        val event = latestMusicError ?: return@LaunchedEffect
        if (currentRoute == Routes.MUSIC_PLAYER) {
            handledMusicErrorSeq = event.first
            return@LaunchedEffect
        }
        if (event.first <= handledMusicErrorSeq) return@LaunchedEffect
        handledMusicErrorSeq = event.first
        snackbar.showSnackbar(event.second)
    }
    LaunchedEffect(musicMessage) {
        musicMessage?.let {
            snackbar.showSnackbar(it)
            musicViewModel.message.compareAndSet(it, null)
        }
    }

    DisposableEffect(Unit) {
        playerViewModel.connect()
        onDispose { /* keep session alive for background play */ }
    }

    var playerErrorSeq by remember { mutableLongStateOf(0L) }
    var handledPlayerErrorSeq by remember { mutableLongStateOf(0L) }
    var latestPlayerError by remember { mutableStateOf<Triple<Long, String, Boolean>?>(null) }
    LaunchedEffect(playerViewModel) {
        var prevError: String? = null
        var prevChapterId: Long? = null
        playerViewModel.state.collect { st ->
            val err = st.lastError
            if (err != null && (err != prevError || st.chapterId != prevChapterId)) {
                playerErrorSeq++
                latestPlayerError = Triple(playerErrorSeq, err, st.errorCanSkip)
            } else if (err == null) {
                latestPlayerError = null
            }
            prevError = err
            prevChapterId = st.chapterId
        }
    }
    LaunchedEffect(latestPlayerError?.first, currentRoute) {
        val event = latestPlayerError ?: return@LaunchedEffect
        if (currentRoute == Routes.PLAYER) {
            handledPlayerErrorSeq = event.first
            return@LaunchedEffect
        }
        if (event.first <= handledPlayerErrorSeq) return@LaunchedEffect
        handledPlayerErrorSeq = event.first
        val result = snackbar.showSnackbar(
            message = event.second,
            actionLabel = if (event.third) skipChapterLabel else null,
        )
        if (result == SnackbarResult.ActionPerformed) playerViewModel.nextChapter()
    }
    LaunchedEffect(toast) {
        toast?.let {
            snackbar.showSnackbar(it)
            playerViewModel.clearToast(it)
        }
    }

    val density = LocalDensity.current
    val animationsEnabled = rememberAnimationsEnabled()
    var measuredMiniHeight by remember { mutableStateOf(0.dp) }
    var measuredBottomBarHeight by remember { mutableStateOf(0.dp) }
    val showDock = showMini || atTopLevel
    val dockHeight = (if (showMini) measuredMiniHeight else 0.dp) +
        (if (atTopLevel) measuredBottomBarHeight else 0.dp)
    // Top-level tabs and Settings read LocalDockHeight directly so content scrolls cleanly
    // behind the floating Liquid Glass dock; other secondary routes keep safe inset clearance.
    val fullBleedBehindDock = atTopLevel ||
        currentRoute == Routes.SETTINGS ||
        currentRoute == Routes.PLAYER ||
        currentRoute == Routes.MUSIC_PLAYER

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        CompositionLocalProvider(LocalDockHeight provides dockHeight) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (fullBleedBehindDock) 0.dp else dockHeight),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = initialTab,
                    enterTransition = { fadeIn(tween(160)) },
                    exitTransition = { fadeOut(tween(120)) },
                    popEnterTransition = { fadeIn(tween(160)) },
                    popExitTransition = { fadeOut(tween(120)) },
                ) {
                    // ── Tab 1: 听书 (我的书架) ───────────────────────────────────────────────
                    composable(Routes.BOOKS) {
                        BooksShelfTabScreen(
                            shelfViewModel = shelfViewModel,
                            playingBookId = activeBookId,
                            isPlaying = isBookPlaying,
                            miniPlayerBookId = if (miniMode == ActiveAudioKind.BOOKS) activeBookId else null,
                            onOpenBook = { id -> navController.navigate(Routes.book(id)) { launchSingleTop = true } },
                            onPlayBook = playBookAction,
                            onGoToBookStore = { navigateTab(Routes.BOOK_STORE) },
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                        )
                    }

                    // ── Tab 2: 书城 (番茄 · 喜马拉雅) ────────────────────────────────────────
                    composable(Routes.BOOK_STORE) {
                        BookStoreTabScreen(
                            source = bookStoreSource,
                            onSourceChange = { bookStoreSource = it },
                            shelfViewModel = shelfViewModel,
                            ximalayaViewModel = ximalayaCatalogViewModel,
                            onOpenBook = { id -> navController.navigate(Routes.book(id)) { launchSingleTop = true } },
                            onPlayBookChapter = { bookId, chapterId ->
                                startPlayback {
                                    playerViewModel.playBook(bookId, chapterId) { ok ->
                                        if (ok) navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                                    }
                                }
                            },
                            onNotify = { msg -> playerViewModel.showMessage(msg) },
                            onOpenXimalayaAccount = {
                                navController.navigate(Routes.XIMALAYA_ACCOUNT) { launchSingleTop = true }
                            },
                        )
                    }

                    // ── Tab 3: 音乐 (曲库 · 歌单 · 喜欢) ──────────────────────────────────────
                    composable(Routes.MUSIC) {
                        MusicLibraryTabScreen(
                            subTab = musicLibrarySubTab,
                            onSubTabChange = { musicLibrarySubTab = it },
                            musicViewModel = musicViewModel,
                            musicCatalogViewModel = musicCatalogViewModel,
                            musicToolsViewModel = musicToolsViewModel,
                            onOpenPlayer = { navController.navigate(Routes.MUSIC_PLAYER) { launchSingleTop = true } },
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                            onOpenPlugins = { navController.navigate(Routes.MUSIC_PLUGINS) { launchSingleTop = true } },
                            onOpenDownloads = { navController.navigate(Routes.MUSIC_DOWNLOADS) { launchSingleTop = true } },
                            onOpenStats = { navController.navigate(Routes.STATS) { launchSingleTop = true } },
                            onGoToDiscoverSearch = {
                                musicDiscoverSubTab = MusicDiscoverSubTab.SEARCH
                                navigateTab(Routes.MUSIC_DISCOVER)
                            },
                            onOpenCatalogDetail = openMusicCatalogDetail,
                            startPlayback = startPlayback,
                        )
                    }

                    // ── Tab 4: 乐馆 (推荐 · 榜单 · 搜索) ──────────────────────────────────────
                    composable(Routes.MUSIC_DISCOVER) {
                        MusicDiscoverTabScreen(
                            subTab = musicDiscoverSubTab,
                            onSubTabChange = { musicDiscoverSubTab = it },
                            musicViewModel = musicViewModel,
                            musicCatalogViewModel = musicCatalogViewModel,
                            musicToolsViewModel = musicToolsViewModel,
                            onOpenPlayer = { navController.navigate(Routes.MUSIC_PLAYER) { launchSingleTop = true } },
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                            onOpenPlugins = { navController.navigate(Routes.MUSIC_PLUGINS) { launchSingleTop = true } },
                            onOpenDownloads = { navController.navigate(Routes.MUSIC_DOWNLOADS) { launchSingleTop = true } },
                            onOpenStats = { navController.navigate(Routes.STATS) { launchSingleTop = true } },
                            onGoToLibrary = { navigateTab(Routes.MUSIC) },
                            onOpenCatalogDetail = openMusicCatalogDetail,
                            startPlayback = startPlayback,
                        )
                    }

                    // ── Secondary: 在线音乐详情 (歌单 / 榜单 / 专辑 / 歌手) ──────────────────
                    composable(
                        route = Routes.MUSIC_CATALOG_DETAIL,
                        enterTransition = {
                            slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 4 } +
                                fadeIn(tween(280))
                        },
                        exitTransition = { fadeOut(tween(180)) },
                        popEnterTransition = { fadeIn(tween(220)) },
                        popExitTransition = {
                            slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 4 } +
                                fadeOut(tween(200))
                        },
                    ) {
                        MusicCatalogDetailScreen(
                            viewModel = musicViewModel,
                            catalog = musicCatalogViewModel,
                            tools = musicToolsViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenPlayer = { navController.navigate(Routes.MUSIC_PLAYER) { launchSingleTop = true } },
                            onOpenDownloads = { navController.navigate(Routes.MUSIC_DOWNLOADS) { launchSingleTop = true } },
                            onGoToLibrary = {
                                navController.popBackStack()
                                navigateTab(Routes.MUSIC)
                            },
                            startPlayback = startPlayback,
                        )
                    }

                    // ── Secondary: 收听报告 (opened from 我的) ─────────────────────────────────
                    composable(Routes.STATS) {
                        StatsScreen(
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                            onOpenBook = { id -> navController.navigate(Routes.book(id)) { launchSingleTop = true } },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    // ── Tab 3: 我的 ──────────────────────────────────────────────────────────
                    composable(Routes.PROFILE) {
                        ProfileScreen(
                            shelfViewModel = shelfViewModel,
                            ximalayaCatalogViewModel = ximalayaCatalogViewModel,
                            musicViewModel = musicViewModel,
                            musicCatalogViewModel = musicCatalogViewModel,
                            onOpenStats = { navController.navigate(Routes.STATS) { launchSingleTop = true } },
                            onOpenMusicDownloads = { navController.navigate(Routes.MUSIC_DOWNLOADS) { launchSingleTop = true } },
                            onOpenBookDownloads = { navController.navigate(Routes.downloads()) { launchSingleTop = true } },
                            onOpenXimalayaAccount = {
                                navController.navigate(Routes.XIMALAYA_ACCOUNT) { launchSingleTop = true }
                            },
                            onOpenPlugins = { navController.navigate(Routes.MUSIC_PLUGINS) { launchSingleTop = true } },
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                        )
                    }

                    // ── Secondary & Full-Screen Destinations ─────────────────────────────────
                    composable(Routes.MUSIC_DOWNLOADS) {
                        MusicDownloadsScreen(
                            viewModel = musicViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenPlayer = { navController.navigate(Routes.MUSIC_PLAYER) { launchSingleTop = true } },
                            startPlayback = startPlayback,
                            onExploreMusic = {
                                navController.popBackStack()
                                musicDiscoverSubTab = MusicDiscoverSubTab.RECOMMEND
                                navigateTab(Routes.MUSIC_DISCOVER)
                            },
                            tools = musicToolsViewModel,
                        )
                    }
                    composable(
                        route = Routes.MUSIC_PLAYER,
                        enterTransition = {
                            slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it } +
                                fadeIn(tween(300))
                        },
                        exitTransition = {
                            slideOutVertically(tween(240)) { it } + fadeOut(tween(180))
                        },
                        popEnterTransition = {
                            slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it } +
                                fadeIn(tween(300))
                        },
                        popExitTransition = {
                            slideOutVertically(tween(240)) { it } + fadeOut(tween(180))
                        },
                    ) {
                        val sleepInfo by remember(playerViewModel) {
                            playerViewModel.state
                                .map { Triple(it.sleepMode, it.sleepScope, it.sleepRemainingMs) }
                                .distinctUntilChanged()
                        }.collectAsStateWithLifecycle(
                            initialValue = Triple<SleepTimerMode, SleepTimerScope, Long?>(
                                SleepTimerMode.Off,
                                SleepTimerScope.BOOKS,
                                null,
                            ),
                        )
                        val currentSleepMode = if (
                            sleepInfo.first == SleepTimerMode.EndOfChapter &&
                            sleepInfo.second != SleepTimerScope.MUSIC
                        ) {
                            SleepTimerMode.Off
                        } else {
                            sleepInfo.first
                        }
                        val currentSleepRemainingMs = if (currentSleepMode is SleepTimerMode.AfterDuration) {
                            sleepInfo.third
                        } else {
                            null
                        }
                        TxDarkStageTheme {
                            MusicPlayerScreen(
                                viewModel = musicViewModel,
                                onBack = { navController.popBackStack() },
                                onSleep = { minutes ->
                                    if (minutes == -1) playerViewModel.setSleepEndOfChapter(SleepTimerScope.MUSIC)
                                    else playerViewModel.setSleepMinutes(minutes, SleepTimerScope.MUSIC)
                                },
                                sleepLabel = when (currentSleepMode) {
                                    SleepTimerMode.Off -> "睡眠定时"
                                    SleepTimerMode.EndOfChapter -> "本曲结束后停止"
                                    is SleepTimerMode.AfterDuration -> {
                                        val mins = (((currentSleepRemainingMs ?: 0L) - 1L).coerceAtLeast(0L) / 60_000L) + 1L
                                        "定时剩余 $mins 分钟"
                                    }
                                },
                                sleepMode = currentSleepMode,
                                sleepRemainingMs = currentSleepRemainingMs,
                                onExtendSleep = { playerViewModel.extendSleep() },
                            )
                        }
                    }
                    composable(
                        route = Routes.BOOK,
                        arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
                        enterTransition = {
                            slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 4 } +
                                fadeIn(tween(280))
                        },
                        exitTransition = { fadeOut(tween(180)) },
                        popEnterTransition = { fadeIn(tween(220)) },
                        popExitTransition = {
                            slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 4 } +
                                fadeOut(tween(200))
                        },
                    ) { entry ->
                        val bookId = entry.arguments?.getLong("bookId") ?: return@composable
                        val bookPlayback by remember(playerViewModel) {
                            playerViewModel.state
                                .map { Triple(it.bookId, it.isPlaying, it.chapterId) }
                                .distinctUntilChanged()
                        }.collectAsStateWithLifecycle(
                            initialValue = Triple(null, false, null),
                        )
                        BookDetailScreen(
                            bookId = bookId,
                            onOpenDownloads = { navController.navigate(Routes.downloads(bookId)) { launchSingleTop = true } },
                            onBack = { navController.popBackStack() },
                            isBookPlaying = bookPlayback.first == bookId && bookPlayback.second,
                            playingChapterId = if (bookPlayback.first == bookId) bookPlayback.third else null,
                            onPlayChapter = { chapterId ->
                                startPlayback {
                                    playerViewModel.playBook(bookId, chapterId) { ok ->
                                        if (ok) navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                                    }
                                }
                            },
                            onContinue = {
                                val current = playerViewModel.state.value
                                val loadedAndHealthy = current.bookId == bookId &&
                                    current.chapterId != null &&
                                    current.lastError == null &&
                                    !current.needsReauth &&
                                    current.isConnected
                                if (loadedAndHealthy && current.isPlaying) {
                                    navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                                } else if (loadedAndHealthy) {
                                    startPlayback {
                                        playerViewModel.togglePlayPause()
                                        navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                                    }
                                } else {
                                    startPlayback {
                                        playerViewModel.playBook(bookId) { ok ->
                                            if (ok) navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                                        }
                                    }
                                }
                            },
                            onPlayBookmark = { chapterId, positionMs ->
                                startPlayback {
                                    playerViewModel.playBook(bookId, chapterId, positionMs) { ok ->
                                        if (ok) navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                                    }
                                }
                            },
                        )
                    }
                    composable(
                        route = Routes.PLAYER,
                        enterTransition = {
                            slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it } +
                                fadeIn(tween(300))
                        },
                        exitTransition = {
                            slideOutVertically(tween(240)) { it } + fadeOut(tween(180))
                        },
                        popEnterTransition = {
                            slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it } +
                                fadeIn(tween(300))
                        },
                        popExitTransition = {
                            slideOutVertically(tween(240)) { it } + fadeOut(tween(180))
                        },
                    ) {
                        TxDarkStageTheme {
                            FullPlayerRoute(
                                playerViewModel = playerViewModel,
                                onBack = { navController.popBackStack() },
                                onOpenBookDetail = { bookId ->
                                    val prev = navController.previousBackStackEntry
                                    if (prev?.destination?.route == Routes.BOOK &&
                                        prev.arguments?.getLong("bookId") == bookId
                                    ) {
                                        navController.popBackStack()
                                    } else {
                                        navController.navigate(Routes.book(bookId)) { launchSingleTop = true }
                                    }
                                },
                            )
                            PlayerCommentsOverlay(playerViewModel = playerViewModel)
                            PlayerChapterPickerOverlay(playerViewModel = playerViewModel)
                        }
                    }
                    composable(
                        Routes.DOWNLOADS,
                        arguments = listOf(navArgument("bookId") {
                            type = NavType.LongType; defaultValue = -1L
                        }),
                    ) { entry ->
                        com.tingxia.app.download.DownloadsScreen(
                            onBack = { navController.popBackStack() },
                            initialBookId = entry.arguments?.getLong("bookId")?.takeIf { it > 0 },
                        )
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenLicenses = { navController.navigate(Routes.OPEN_SOURCE) { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.MUSIC_PLUGINS) {
                        MusicPluginsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenLicenses = { navController.navigate(Routes.OPEN_SOURCE) { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.XIMALAYA_ACCOUNT) {
                        XimalayaAccountScreen(
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable(Routes.OPEN_SOURCE) {
                        com.tingxia.app.ui.settings.OpenSourceScreen(onBack = { navController.popBackStack() })
                    }
                }
            }
        }

        // Snackbar hovers gracefully above the floating dock.
        TxSnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .then(
                    if (dockHeight > 0.dp) {
                        Modifier.padding(bottom = dockHeight + 6.dp)
                    } else {
                        Modifier
                            .navigationBarsPadding()
                            .padding(bottom = 6.dp)
                    },
                ),
        )

        // Grounded native bottom chrome with a whisper-smooth backdrop scrim so scrolling rows
        // never poke awkwardly through the gap between the floating MiniPlayer and Tab Bar.
        if (showDock) {
            val dockScrimBase = if (currentRoute == Routes.PROFILE || currentRoute == Routes.SETTINGS) {
                txSettingsPageBackground()
            } else {
                MaterialTheme.colorScheme.background
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.28f to dockScrimBase.copy(alpha = 0.88f),
                            0.68f to dockScrimBase.copy(alpha = 0.97f),
                            1f to dockScrimBase,
                        ),
                    ),
            ) {
                AnimatedVisibility(
                    visible = showMini,
                    enter = if (animationsEnabled) {
                        slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(220))
                    } else EnterTransition.None,
                    exit = if (animationsEnabled) {
                        slideOutVertically(tween(180)) { it } + fadeOut(tween(150))
                    } else ExitTransition.None,
                ) {
                    Box(
                        modifier = Modifier
                            .onSizeChanged { size ->
                                val h = with(density) { size.height.toDp() }
                                if (h > 0.dp && h != measuredMiniHeight) {
                                    measuredMiniHeight = h
                                }
                            }
                            .then(if (!atTopLevel) Modifier.navigationBarsPadding() else Modifier),
                    ) {
                        MiniPlayerDock(
                            miniMode = miniMode,
                            playerViewModel = playerViewModel,
                            musicViewModel = musicViewModel,
                            onOpenBookPlayer = { navController.navigate(Routes.PLAYER) { launchSingleTop = true } },
                            onOpenMusicPlayer = { navController.navigate(Routes.MUSIC_PLAYER) { launchSingleTop = true } },
                        )
                    }
                }
                MainBottomBar(
                    currentRoute = currentRoute ?: initialTab,
                    onSelect = navigateTab,
                    visible = atTopLevel,
                    onMeasuredHeight = { h ->
                        if (h > 0.dp && h != measuredBottomBarHeight) {
                            measuredBottomBarHeight = h
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun FullPlayerRoute(
    playerViewModel: PlayerViewModel,
    onBack: () -> Unit,
    onOpenBookDetail: (Long) -> Unit,
) {
    val playerState by playerViewModel.state.collectAsStateWithLifecycle()
    val globalDefaultSpeed by playerViewModel.globalDefaultSpeed.collectAsStateWithLifecycle()
    val readingFontSize by playerViewModel.readingFontSize.collectAsStateWithLifecycle()
    val remainingBookMs by playerViewModel.remainingBookMs.collectAsStateWithLifecycle()
    val textAvailable by playerViewModel.textAvailable.collectAsStateWithLifecycle()
    val playerChapterText by playerViewModel.chapterText.collectAsStateWithLifecycle()
    val isXimalayaBook by playerViewModel.isXimalayaBook.collectAsStateWithLifecycle()
    val ximalayaFavorited by playerViewModel.ximalayaTrackFavorited.collectAsStateWithLifecycle()
    val bookmarks by playerViewModel.bookmarks.collectAsStateWithLifecycle()
    val undoSeekPoint by playerViewModel.undoSeekPoint.collectAsStateWithLifecycle()
    val skipSilenceEnabled by playerViewModel.skipSilenceEnabled.collectAsStateWithLifecycle()
    val seekBackwardSeconds by playerViewModel.seekBackwardSeconds.collectAsStateWithLifecycle()
    val seekForwardSeconds by playerViewModel.seekForwardSeconds.collectAsStateWithLifecycle()
    val bookAudioEnhanceMode by playerViewModel.bookAudioEnhanceMode.collectAsStateWithLifecycle()
    val sleepFadeOutEnabled by playerViewModel.sleepFadeOutEnabled.collectAsStateWithLifecycle()
    val sleepShakeToExtend by playerViewModel.sleepShakeToExtend.collectAsStateWithLifecycle()
    val bookPlayerState = if (
        playerState.sleepMode == SleepTimerMode.EndOfChapter &&
        playerState.sleepScope != SleepTimerScope.BOOKS
    ) {
        playerState.copy(sleepMode = SleepTimerMode.Off, sleepRemainingMs = null)
    } else {
        playerState
    }
    val activeBookId = bookPlayerState.bookId
    FullPlayerScreen(
        state = bookPlayerState,
        onBack = onBack,
        onToggle = { playerViewModel.togglePlayPause() },
        onSeek = { playerViewModel.seekTo(it) },
        onSeekBy = { playerViewModel.seekBy(it) },
        onPrev = { playerViewModel.previousChapter() },
        onNext = { playerViewModel.nextChapter() },
        onSpeed = { speed, forBook -> playerViewModel.setSpeed(speed, forBook) },
        globalDefaultSpeed = globalDefaultSpeed,
        readingFontSize = readingFontSize,
        onReadingFontSize = playerViewModel::setReadingFontSize,
        remainingBookMs = remainingBookMs,
        onSeekChapterPosition = playerViewModel::seekChapterPosition,
        onUseGlobalSpeed = { playerViewModel.useGlobalSpeed() },
        onSleep = { playerViewModel.setSleepMinutes(it, SleepTimerScope.BOOKS) },
        onSleepEndOfChapter = { playerViewModel.setSleepEndOfChapter(SleepTimerScope.BOOKS) },
        onExtendSleep = { playerViewModel.extendSleep() },
        onAddBookmark = { playerViewModel.addBookmark() },
        onSaveSkipOffsets = { intro, outro ->
            playerViewModel.setSkipOffsets(intro, outro)
        },
        onOpenChapters = { playerViewModel.openChapterPicker() },
        textAvailable = textAvailable,
        timeline = playerChapterText.timeline,
        timelineLoading = playerChapterText.loading,
        timelineError = playerChapterText.error,
        onEnsureTimeline = { playerViewModel.ensureChapterText() },
        onRetryTimeline = { playerViewModel.openChapterText() },
        isXimalayaBook = isXimalayaBook,
        ximalayaFavorited = ximalayaFavorited,
        onToggleXimalayaFavorite = { playerViewModel.toggleXimalayaTrackFavorite() },
        onOpenXimalayaComments = { playerViewModel.openXimalayaComments() },
        onApplyRecommendedSkip = { playerViewModel.applyXimalayaRecommendedSkip() },
        bookmarks = bookmarks,
        undoSeekPoint = undoSeekPoint,
        skipSilenceEnabled = skipSilenceEnabled,
        seekBackwardSeconds = seekBackwardSeconds,
        seekForwardSeconds = seekForwardSeconds,
        bookAudioEnhanceMode = bookAudioEnhanceMode,
        sleepFadeOutEnabled = sleepFadeOutEnabled,
        sleepShakeToExtend = sleepShakeToExtend,
        onAddBookmarkWithNote = playerViewModel::addBookmarkWithNote,
        onUpdateBookmarkNote = playerViewModel::updateBookmarkNote,
        onDeleteBookmark = playerViewModel::deleteBookmark,
        onJumpToBookmark = playerViewModel::jumpToBookmark,
        onUndoSeek = playerViewModel::undoSeek,
        onDismissUndoSeek = playerViewModel::dismissUndoSeek,
        onToggleSkipSilence = playerViewModel::setSkipSilenceEnabled,
        onBookAudioEnhanceMode = playerViewModel::setBookAudioEnhanceMode,
        onRetry = { playerViewModel.retryPlayback() },
        onOpenBookDetail = activeBookId?.let { id -> { onOpenBookDetail(id) } },
    )
}

@Composable
private fun PlayerCommentsOverlay(playerViewModel: PlayerViewModel) {
    val ximalayaComments by playerViewModel.ximalayaComments.collectAsStateWithLifecycle()
    XimalayaCommentsSheet(
        state = ximalayaComments,
        onDismiss = { playerViewModel.closeXimalayaComments() },
        onRetry = { playerViewModel.openXimalayaComments() },
        onLoadMore = { playerViewModel.loadMoreXimalayaComments() },
        onPostComment = { playerViewModel.postXimalayaComment(it) },
        onToggleLike = { playerViewModel.toggleXimalayaCommentLike(it) },
        onDeleteComment = { playerViewModel.deleteXimalayaComment(it) },
        onClearActionError = { playerViewModel.clearXimalayaCommentActionError() },
    )
}

@Composable
private fun PlayerChapterPickerOverlay(playerViewModel: PlayerViewModel) {
    val chapterPicker by playerViewModel.picker.collectAsStateWithLifecycle()
    if (!chapterPicker.visible) return
    val cachingIds by playerViewModel.cachingChapterIds.collectAsStateWithLifecycle()
    val playback by playerViewModel.pickerPlaybackSnapshot.collectAsStateWithLifecycle()
    ChapterPickerSheet(
        state = chapterPicker,
        currentChapterId = playback.chapterId,
        currentProgressFraction = playback.progressFraction,
        currentIsPlaying = playback.isPlaying,
        currentIsLoading = playback.isLoading,
        cachingChapterIds = cachingIds,
        onDismiss = { playerViewModel.closeChapterPicker() },
        onQueryChange = { playerViewModel.setPickerQuery(it) },
        onToggleSearch = { playerViewModel.togglePickerSearch() },
        onToggleOrder = { playerViewModel.togglePickerOrder() },
        onFilterChange = { playerViewModel.setPickerFilter(it) },
        onPlayChapter = { playerViewModel.playChapter(it) },
        onStartSelection = { playerViewModel.startSelection(it) },
        onToggleSelection = { playerViewModel.toggleSelection(it) },
        onClearSelection = { playerViewModel.clearSelection() },
        onSelectAllVisible = { playerViewModel.selectAllVisible(it) },
        onCacheSelection = { playerViewModel.cacheSelection() },
        onClearCacheSelection = { playerViewModel.clearCacheForSelection() },
        onMarkSelection = { playerViewModel.markSelection(it) },
        onCacheChapter = { playerViewModel.cacheChapter(it) },
        onClearChapterCache = { playerViewModel.clearChapterCache(it) },
    )
}

/**
 * Isolates high-frequency playback state collection (500ms position ticks) from the root
 * [TingXiaNavHost] so the NavHost and tab bar never recompose while audio is playing.
 */
@Composable
private fun MiniPlayerDock(
    miniMode: ActiveAudioKind?,
    playerViewModel: PlayerViewModel,
    musicViewModel: MusicViewModel,
    onOpenBookPlayer: () -> Unit,
    onOpenMusicPlayer: () -> Unit,
) {
    when (miniMode) {
        ActiveAudioKind.MUSIC -> {
            val musicState by musicViewModel.playback.collectAsStateWithLifecycle()
            val musicLiked by musicViewModel.liked.collectAsStateWithLifecycle()
            MusicMiniPlayer(
                state = musicState,
                onOpen = onOpenMusicPlayer,
                onToggle = musicViewModel::toggle,
                onNext = musicViewModel::next,
                liked = musicState.item?.stableId in musicLiked,
                onToggleLike = { musicState.item?.let(musicViewModel::like) },
                onPrevious = musicViewModel::previous,
            )
        }
        ActiveAudioKind.BOOKS -> {
            MiniPlayerBar(
                metaFlow = playerViewModel.miniBookMeta,
                stateFlow = playerViewModel.state,
                onToggle = { playerViewModel.togglePlayPause() },
                onOpen = onOpenBookPlayer,
                onNext = { playerViewModel.nextChapter() },
                onPrevious = { playerViewModel.previousChapter() },
                onRetry = { playerViewModel.retryPlayback() },
            )
        }
        null -> Unit
    }
}

private data class MainNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

/**
 * Floating frosted-glass capsule 5-tab bar (听书 · 书城 · 音乐 · 乐馆 · 我的) preserving the user's
 * active theme & accent color with a crisp optical rim and gentle elevation.
 */
@Composable
private fun MainBottomBar(
    currentRoute: String,
    onSelect: (String) -> Unit,
    visible: Boolean,
    onMeasuredHeight: (androidx.compose.ui.unit.Dp) -> Unit = {},
) {
    val density = LocalDensity.current
    val tabs = remember {
        listOf(
            MainNavTab(Routes.BOOKS, "听书", AppIcons.Headphones, AppIcons.HeadphonesFilled),
            MainNavTab(Routes.BOOK_STORE, "书城", AppIcons.BookOpen, AppIcons.BookOpenFilled),
            MainNavTab(Routes.MUSIC, "音乐", AppIcons.Music, AppIcons.MusicFilled),
            MainNavTab(Routes.MUSIC_DISCOVER, "乐馆", AppIcons.Discover, AppIcons.DiscoverFilled),
            MainNavTab(Routes.PROFILE, "我的", AppIcons.Profile, AppIcons.ProfileFilled),
        )
    }
    val animate = rememberAnimationsEnabled()

    AnimatedVisibility(
        visible = visible,
        enter = if (animate) {
            expandVertically(TxMotion.fastSpatial(), expandFrom = Alignment.Top)
        } else EnterTransition.None,
        exit = if (animate) {
            shrinkVertically(TxMotion.fastSpatial(), shrinkTowards = Alignment.Top)
        } else ExitTransition.None,
    ) {
        val colors = MaterialTheme.colorScheme
        val dark = com.tingxia.app.ui.theme.LocalAppDarkTheme.current
        val capsuleShape = RoundedCornerShape(32.dp)
        val capsuleBg = if (dark) {
            colors.surfaceContainerHigh.copy(alpha = 0.96f)
        } else {
            colors.surface.copy(alpha = 0.97f)
        }
        val capsuleBorder = if (dark) {
            Color.White.copy(alpha = 0.11f)
        } else {
            Color(0xFFE3E7EE)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { size ->
                    onMeasuredHeight(with(density) { size.height.toDp() })
                }
                .navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .height(IntrinsicSize.Min)
                    .shadow(
                        elevation = if (dark) 0.dp else 6.dp,
                        shape = capsuleShape,
                        ambientColor = Color.Black.copy(alpha = 0.05f),
                        spotColor = Color.Black.copy(alpha = 0.07f),
                    )
                    .clip(capsuleShape)
                    .background(capsuleBg)
                    .border(0.5.dp, capsuleBorder, capsuleShape)
                    .padding(4.dp)
                    .selectableGroup(),
            ) {
                tabs.forEach { tab ->
                    key(tab.route) {
                        val isSelected = currentRoute == tab.route
                        val tint = animateTxColor(
                            target = if (isSelected) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.62f),
                            label = "tabTint",
                        )
                        val activePillBg = animateTxColor(
                            target = if (isSelected) {
                                colors.primary.copy(alpha = if (dark) 0.14f else 0.06f)
                            } else {
                                Color.Transparent
                            },
                            label = "tabPillBg",
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.02f else 0.94f,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
                            label = "tabIconScale",
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(28.dp))
                                .background(activePillBg)
                                .quietSelectable(
                                    selected = isSelected,
                                    role = Role.Tab,
                                    onClick = { onSelect(tab.route) },
                                )
                                .padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier
                                    .size(21.dp)
                                    .scale(iconScale),
                            )
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    letterSpacing = 0.15.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = tint,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
