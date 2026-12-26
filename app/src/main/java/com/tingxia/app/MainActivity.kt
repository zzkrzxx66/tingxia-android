package com.tingxia.app

import android.os.Bundle
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.tingxia.app.data.repo.OnlineUpdateChecker
import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.data.repo.ThemeMode
import com.tingxia.app.ui.navigation.TingXiaNavHost
import com.tingxia.app.ui.theme.TingXiaTheme
import com.tingxia.app.update.AppUpdateHostSheet
import com.tingxia.app.update.AppUpdateRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val musicDownloadsOpenRequests = kotlinx.coroutines.flow.MutableStateFlow(0L)
    private val downloadsOpenRequests = MutableStateFlow(0L)
    private val musicOpenRequests = MutableStateFlow(0L)
    private val bookPlayerOpenRequests = MutableStateFlow(0L)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_music", false)) musicOpenRequests.value++
        if (intent.getBooleanExtra("open_book_player", false)) bookPlayerOpenRequests.value++
        if (intent.getBooleanExtra("open_downloads", false)) downloadsOpenRequests.value++
        if (intent.getBooleanExtra("open_music_downloads", false)) musicDownloadsOpenRequests.value++
    }

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var downloadRepository: com.tingxia.app.download.DownloadRepository

    @Inject
    lateinit var musicDownloadRepository: com.tingxia.app.music.download.MusicDownloadRepository

    @Inject
    lateinit var appUpdateRepository: AppUpdateRepository

    @Inject
    lateinit var onlineUpdateChecker: OnlineUpdateChecker

    override fun onStart() {
        super.onStart()
        com.tingxia.app.music.audio.MusicAppVisibility.visible.value = true
        downloadRepository.launch { kickPendingIfNeeded() }
        musicDownloadRepository.kickPendingIfNeeded()
        lifecycleScope.launch {
            runCatching { onlineUpdateChecker.sweep() }
        }
    }

    override fun onStop() {
        com.tingxia.app.music.audio.MusicAppVisibility.visible.value = false
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            appUpdateRepository.cleanupOldApks()
            if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
                if (intent.getBooleanExtra("open_music", false)) musicOpenRequests.value++
                if (intent.getBooleanExtra("open_book_player", false)) bookPlayerOpenRequests.value++
                if (intent.getBooleanExtra("open_downloads", false)) downloadsOpenRequests.value++
                if (intent.getBooleanExtra("open_music_downloads", false)) musicDownloadsOpenRequests.value++
            }
        }
        enableEdgeToEdge()
        setContent {
            val themeMode by userPreferencesRepository.themeMode.collectAsStateWithLifecycle(
                initialValue = ThemeMode.SYSTEM,
            )
            val dynamicColor by userPreferencesRepository.dynamicColor.collectAsStateWithLifecycle(
                initialValue = false,
            )
            val oledBlack by userPreferencesRepository.oledBlack.collectAsStateWithLifecycle(
                initialValue = false,
            )
            val accentPreset by userPreferencesRepository.accentPreset.collectAsStateWithLifecycle(
                initialValue = null,
            )
            val appTextScale by userPreferencesRepository.appTextScale.collectAsStateWithLifecycle(
                initialValue = 1.0f,
            )
            val useDark = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            val darkSystemBars = useDark
            DisposableEffect(darkSystemBars) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkSystemBars) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkSystemBars) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
                onDispose {}
            }
            TingXiaTheme(
                darkTheme = useDark,
                oledBlack = oledBlack,
                dynamicColor = dynamicColor,
                accentKey = accentPreset,
                textScale = appTextScale,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background,
                ) {
                    LaunchedEffect(Unit) {
                        delay(3_000L)
                        appUpdateRepository.checkForUpdate(manual = false)
                    }
                    val musicOpenRequest by musicOpenRequests.collectAsStateWithLifecycle()
                    val bookPlayerOpenRequest by bookPlayerOpenRequests.collectAsStateWithLifecycle()
                    val musicDownloadRequest by musicDownloadsOpenRequests.collectAsStateWithLifecycle()
                    val downloadRequest by downloadsOpenRequests.collectAsStateWithLifecycle()
                    TingXiaNavHost(
                        musicOpenRequest = musicOpenRequest,
                        bookPlayerOpenRequest = bookPlayerOpenRequest,
                        downloadsOpenRequest = downloadRequest,
                        musicDownloadsOpenRequest = musicDownloadRequest,
                    )
                    AppUpdateHostSheet(repository = appUpdateRepository)
                }
            }
        }
    }
}
