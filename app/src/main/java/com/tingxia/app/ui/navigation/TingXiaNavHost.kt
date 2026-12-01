package com.tingxia.app.ui.navigation

import com.tingxia.app.ui.components.AppIcons

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.ContextCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tingxia.app.ui.book.BookDetailScreen
import com.tingxia.app.R
import com.tingxia.app.ui.player.FullPlayerScreen
import com.tingxia.app.ui.player.ChapterPickerSheet
import com.tingxia.app.ui.player.MiniPlayerBar
import com.tingxia.app.ui.theme.TingXiaTheme
import com.tingxia.app.ui.player.PlayerViewModel
import com.tingxia.app.ui.settings.SettingsScreen
import com.tingxia.app.ui.shelf.FqNovelCatalogScreen
import com.tingxia.app.ui.shelf.ShelfScreen
import com.tingxia.app.ui.stats.StatsScreen
import com.tingxia.app.music.ui.*
import com.tingxia.app.player.SleepTimerMode

object Routes {
    const val SHELF = "shelf"
    const val ONLINE = "online"
    const val BOOK = "book/{bookId}"
    const val PLAYER = "player"
    const val SETTINGS = "settings"
    const val DOWNLOADS = "downloads?bookId={bookId}"
    fun downloads(bookId: Long? = null) = bookId?.let { "downloads?bookId=$it" } ?: "downloads"
    const val STATS = "stats"
    const val MUSIC = "music"
    const val MUSIC_PLAYER = "music/player"

    fun book(bookId: Long) = "book/$bookId"
}

@Composable
fun TingXiaNavHost(
    playerViewModel: PlayerViewModel = hiltViewModel(),
    musicViewModel: MusicViewModel = hiltViewModel(),
    musicOpenRequest: Long = 0,
    downloadsOpenRequest: Long = 0,
    sharedMusicText: String? = null,
    onMusicShareConsumed: () -> Unit = {},
) {
    val navController = rememberNavController()
    val playerState by playerViewModel.state.collectAsStateWithLifecycle()
    val downloadMessage by playerViewModel.downloadMessage.collectAsStateWithLifecycle()
    val toast by playerViewModel.toast.collectAsStateWithLifecycle()
    val musicState by musicViewModel.playback.collectAsStateWithLifecycle()
    val musicLiked by musicViewModel.liked.collectAsStateWithLifecycle()
    val musicMessage by musicViewModel.message.collectAsStateWithLifecycle()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showMini = (playerState.bookId != null || musicState.hasMedia) && currentRoute != Routes.PLAYER && currentRoute != Routes.MUSIC_PLAYER
    val atTopLevel = currentRoute == Routes.SHELF ||
        currentRoute == Routes.ONLINE || currentRoute == Routes.MUSIC ||
        currentRoute == Routes.STATS
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(downloadMessage, currentRoute) {
        if (currentRoute != Routes.DOWNLOADS) downloadMessage?.let { snackbar.showSnackbar(it); playerViewModel.downloadMessage.value = null }
    }
    val notificationDeniedMessage = stringResource(R.string.notification_permission_denied)
    val skipChapterLabel = stringResource(R.string.skip_chapter)
    val context = LocalContext.current
    val permissionPrompts = remember(context) { context.getSharedPreferences("permission_prompts", android.content.Context.MODE_PRIVATE) }
    var pendingPlayback by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingPlayback
        pendingPlayback = null
        action?.invoke()
        if (!granted) {
            // Playback is still allowed, but Android may hide the media notification.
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

    LaunchedEffect(downloadsOpenRequest) {
        if (downloadsOpenRequest > 0) navController.navigate(Routes.downloads()) { launchSingleTop = true }
    }
    LaunchedEffect(musicOpenRequest) {
        if (musicOpenRequest > 0) navController.navigate(if (musicState.hasMedia) Routes.MUSIC_PLAYER else Routes.MUSIC) { launchSingleTop = true }
    }
    LaunchedEffect(sharedMusicText) {
        sharedMusicText?.let { text ->
            musicViewModel.selectedPlaylist.value = null
            navController.navigate(Routes.MUSIC) { launchSingleTop = true }
            musicViewModel.editLink(text)
            musicViewModel.parse()
            onMusicShareConsumed()
        }
    }
    LaunchedEffect(musicState.error) {
        if (currentRoute != Routes.MUSIC_PLAYER) musicState.error?.let { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(musicMessage) {
        musicMessage?.let { snackbar.showSnackbar(it); musicViewModel.message.value = null }
    }

    DisposableEffect(Unit) {
        playerViewModel.connect()
        onDispose { /* keep session alive for background play */ }
    }

    LaunchedEffect(playerState.lastError) {
        playerState.lastError?.let {
            val result = snackbar.showSnackbar(
                message = it,
                actionLabel = if (playerState.errorCanSkip) skipChapterLabel else null,
            )
            playerViewModel.clearError()
            if (result == SnackbarResult.ActionPerformed) playerViewModel.nextChapter()
        }
    }
    LaunchedEffect(toast) {
        toast?.let {
            snackbar.showSnackbar(it)
            playerViewModel.clearToast()
        }
    }

    // Outer Scaffold only hosts the mini player / snackbar.
    // contentWindowInsets = 0 so status-bar padding is applied once by each
    // destination's own TopAppBar (avoids a large blank strip under the status bar).
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showMini || atTopLevel) {
                Column(modifier = if (atTopLevel) Modifier else Modifier.navigationBarsPadding()) {
                    AnimatedVisibility(
                        visible = showMini,
                        enter = slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it } +
                            fadeIn(tween(280)),
                        exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(180)),
                    ) {
                        if (musicState.hasMedia) MusicMiniPlayer(
                            state = musicState,
                            onOpen = { navController.navigate(Routes.MUSIC_PLAYER) { launchSingleTop = true } },
                            onToggle = musicViewModel::toggle,
                            onNext = musicViewModel::next,
                            liked = musicState.item?.stableId in musicLiked,
                            onToggleLike = { musicState.item?.let(musicViewModel::like) },
                            onPrevious = musicViewModel::previous,
                        )
                        else MiniPlayerBar(
                            state = playerState,
                            onToggle = { playerViewModel.togglePlayPause() },
                            onOpen = { navController.navigate(Routes.PLAYER) { launchSingleTop = true } },
                            onNext = { playerViewModel.nextChapter() },
                            onPrevious = { playerViewModel.previousChapter() },
                        )
                    }
                    if (atTopLevel) {
                        val navigationColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onSurface,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.background,
                            modifier = Modifier.navigationBarsPadding().height(62.dp),
                            windowInsets = WindowInsets(0, 0, 0, 0),
                            tonalElevation = 0.dp,
                        ) {
                            val shelfSelected = currentRoute == Routes.SHELF
                            NavigationBarItem(
                                colors = navigationColors,
                                selected = shelfSelected,
                                onClick = {
                                    if (!shelfSelected) {
                                        navController.navigate(Routes.SHELF) {
                                            popUpTo(Routes.SHELF) { inclusive = false }
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        if (shelfSelected) AppIcons.ShelfFilled else AppIcons.Shelf,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        stringResource(R.string.nav_shelf),
                                        fontWeight = if (shelfSelected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                                    )
                                },
                            )
                            val onlineSelected = currentRoute == Routes.ONLINE
                            NavigationBarItem(
                                colors = navigationColors,
                                selected = onlineSelected,
                                onClick = {
                                    if (!onlineSelected) {
                                        navController.navigate(Routes.ONLINE) {
                                            popUpTo(Routes.SHELF)
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        if (onlineSelected) AppIcons.DiscoverFilled else AppIcons.Discover,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        stringResource(R.string.nav_online),
                                        fontWeight = if (onlineSelected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                                    )
                                },
                            )
                            val musicSelected = currentRoute == Routes.MUSIC
                            NavigationBarItem(
                                colors = navigationColors,
                                selected = musicSelected,
                                onClick = {
                                    if (!musicSelected) {
                                        navController.navigate(Routes.MUSIC) {
                                            popUpTo(Routes.SHELF)
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        if (musicSelected) AppIcons.MusicFilled else AppIcons.Music,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        stringResource(R.string.nav_music),
                                        fontWeight = if (musicSelected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                                    )
                                },
                            )
                            val statsSelected = currentRoute == Routes.STATS
                            NavigationBarItem(
                                colors = navigationColors,
                                selected = statsSelected,
                                onClick = {
                                    if (!statsSelected) {
                                        navController.navigate(Routes.STATS) {
                                            popUpTo(Routes.SHELF)
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        if (statsSelected) AppIcons.StatsFilled else AppIcons.Stats,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        stringResource(R.string.nav_stats),
                                        fontWeight = if (statsSelected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        },
        content = { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Only lift content above the bottom bar; never re-apply status bars.
                    .padding(bottom = innerPadding.calculateBottomPadding())
                    .consumeWindowInsets(PaddingValues(bottom = innerPadding.calculateBottomPadding())),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = Routes.SHELF,
                    enterTransition = { fadeIn(tween(250)) },
                    exitTransition = { fadeOut(tween(200)) },
                    popEnterTransition = { fadeIn(tween(250)) },
                    popExitTransition = { fadeOut(tween(200)) },
                ) {
                    composable(Routes.SHELF) {
                        ShelfScreen(
                            onOpenBook = { id -> navController.navigate(Routes.book(id)) { launchSingleTop = true } },
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                            onGoOnline = {
                                navController.navigate(Routes.ONLINE) {
                                    popUpTo(Routes.SHELF)
                                    launchSingleTop = true
                                }
                            },
                            playingBookId = playerState.bookId,
                            miniPlayerBookId = if (musicState.hasMedia) null else playerState.bookId,
                            isPlaying = playerState.isPlaying,
                            onPlayBook = { id ->
                                // Same book already loaded: the shelf button is a play/pause
                                // toggle, so tapping it twice does not restart the chapter.
                                if (playerState.bookId == id && playerState.isPlaying) {
                                    playerViewModel.togglePlayPause()
                                } else {
                                    startPlayback {
                                        playerViewModel.playBook(id) { ok ->
                                            if (ok) navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                                        }
                                    }
                                }
                            },
                        )
                    }
                    composable(Routes.MUSIC) {
                        MusicScreen(musicViewModel,
                            onOpenPlayer = { navController.navigate(Routes.MUSIC_PLAYER) { launchSingleTop = true } },
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } }, startPlayback = startPlayback)
                    }
                    composable(
                        route = Routes.MUSIC_PLAYER,
                        enterTransition = {
                            slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it } +
                                fadeIn(tween(320))
                        },
                        exitTransition = {
                            slideOutVertically(tween(260)) { it } + fadeOut(tween(200))
                        },
                        popEnterTransition = {
                            slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it } +
                                fadeIn(tween(320))
                        },
                        popExitTransition = {
                            slideOutVertically(tween(260)) { it } + fadeOut(tween(200))
                        },
                    ) {
                        MusicPlayerScreen(
                            viewModel = musicViewModel,
                            onBack = { navController.popBackStack() },
                            onSleep = { minutes ->
                                if (minutes == -1) playerViewModel.setSleepEndOfChapter()
                                else playerViewModel.setSleepMinutes(minutes)
                            },
                            sleepLabel = when (playerState.sleepMode) {
                                SleepTimerMode.Off -> "睡眠定时"
                                SleepTimerMode.EndOfChapter -> "本曲结束后停止"
                                is SleepTimerMode.AfterDuration -> {
                                    val mins = (((playerState.sleepRemainingMs ?: 0L) - 1L).coerceAtLeast(0L) / 60_000L) + 1L
                                    "定时剩余 $mins 分钟"
                                }
                            },
                            sleepMode = playerState.sleepMode,
                            sleepRemainingMs = playerState.sleepRemainingMs,
                            onExtendSleep = { playerViewModel.extendSleep() },
                        )
                    }
                    composable(Routes.ONLINE) {
                        FqNovelCatalogScreen(
                            onOpenBook = { id -> navController.navigate(Routes.book(id)) { launchSingleTop = true } },
                        )
                    }
                    // Drilling into a book slides laterally (push/pop) instead of the
                    // generic cross-fade, matching the navigation hierarchy.
                    composable(
                        route = Routes.BOOK,
                        arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
                        enterTransition = {
                            slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 4 } +
                                fadeIn(tween(300))
                        },
                        exitTransition = { fadeOut(tween(200)) },
                        popEnterTransition = { fadeIn(tween(250)) },
                        popExitTransition = {
                            slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 4 } +
                                fadeOut(tween(220))
                        },
                    ) { entry ->
                        val bookId = entry.arguments?.getLong("bookId") ?: return@composable
                        BookDetailScreen(
                            bookId = bookId,
                            onOpenDownloads = { navController.navigate(Routes.downloads(bookId)) { launchSingleTop = true } },
                            onBack = { navController.popBackStack() },
                            isBookPlaying = playerState.bookId == bookId && playerState.isPlaying,
                            playingChapterId = if (playerState.bookId == bookId) playerState.chapterId else null,
                            onPlayChapter = { chapterId ->
                                startPlayback {
                                    playerViewModel.playBook(bookId, chapterId) { ok ->
                                        if (ok) navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                                    }
                                }
                            },
                            onContinue = {
                                if (playerState.bookId == bookId && playerState.isPlaying) {
                                    navController.navigate(Routes.PLAYER) { launchSingleTop = true }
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
                    // The player is a modal surface: it rises from the mini bar and
                    // sinks back, unlike the lateral fades used between destinations.
                    composable(
                        route = Routes.PLAYER,
                        enterTransition = {
                            slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it } +
                                fadeIn(tween(320))
                        },
                        exitTransition = {
                            slideOutVertically(tween(260)) { it } + fadeOut(tween(200))
                        },
                        popEnterTransition = {
                            slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it } +
                                fadeIn(tween(320))
                        },
                        popExitTransition = {
                            slideOutVertically(tween(260)) { it } + fadeOut(tween(200))
                        },
                    ) {
                        val chapterPicker by playerViewModel.picker.collectAsStateWithLifecycle()
                        val cachingIds by playerViewModel.cachingChapterIds.collectAsStateWithLifecycle()
                        val textAvailable by playerViewModel.textAvailable.collectAsStateWithLifecycle()
                        val playerChapterText by playerViewModel.chapterText.collectAsStateWithLifecycle()
                        FullPlayerScreen(
                            state = playerState,
                            onBack = { navController.popBackStack() },
                            onToggle = { playerViewModel.togglePlayPause() },
                            onSeek = { playerViewModel.seekTo(it) },
                            onSeekBy = { playerViewModel.seekBy(it) },
                            onPrev = { playerViewModel.previousChapter() },
                            onNext = { playerViewModel.nextChapter() },
                            onSpeed = { speed, forBook -> playerViewModel.setSpeed(speed, forBook) },
                            globalDefaultSpeed = playerViewModel.globalDefaultSpeed.collectAsStateWithLifecycle().value,
                            readingFontSize = playerViewModel.readingFontSize.collectAsStateWithLifecycle().value,
                            onReadingFontSize = playerViewModel::setReadingFontSize,
                            remainingBookMs = playerViewModel.remainingBookMs.collectAsStateWithLifecycle().value,
                            onSeekChapterPosition = playerViewModel::seekChapterPosition,
                            onUseGlobalSpeed = { playerViewModel.useGlobalSpeed() },
                            onSleep = { playerViewModel.setSleepMinutes(it) },
                            onSleepEndOfChapter = { playerViewModel.setSleepEndOfChapter() },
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
                        )
                        TingXiaTheme(darkTheme = true, dynamicColor = false) {
                            ChapterPickerSheet(
                                state = chapterPicker,
                                currentChapterId = playerState.chapterId,
                                currentProgressFraction = playerState.durationMs
                                    .takeIf { it > 0L }
                                    ?.let { playerState.positionMs.toFloat() / it.toFloat() },
                                currentIsPlaying = playerState.isPlaying,
                                currentIsLoading = playerState.isPreparing || playerState.isBuffering,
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
                    }
                    composable(Routes.DOWNLOADS, arguments = listOf(navArgument("bookId") {
                        type = NavType.LongType; defaultValue = -1L
                    })) { entry ->
                        com.tingxia.app.download.DownloadsScreen(
                            onBack = { navController.popBackStack() },
                            initialBookId = entry.arguments?.getLong("bookId")?.takeIf { it > 0 },
                        )
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenDownloads = { navController.navigate(Routes.downloads()) { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.STATS) {
                        StatsScreen(
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                            onOpenBook = { id -> navController.navigate(Routes.book(id)) { launchSingleTop = true } },
                        )
                    }
                }
            }
        },
    )
}
