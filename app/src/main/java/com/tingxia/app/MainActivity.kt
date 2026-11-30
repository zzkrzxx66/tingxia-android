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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.data.repo.ThemeMode
import com.tingxia.app.ui.navigation.TingXiaNavHost
import com.tingxia.app.ui.theme.TingXiaTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val downloadsOpenRequests = MutableStateFlow(0L)
    private val musicOpenRequests = MutableStateFlow(0L)
    private val sharedMusic = MutableStateFlow<String?>(null)

    private fun receiveShare(intent: Intent) {
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            sharedMusic.value = intent.getStringExtra(Intent.EXTRA_TEXT)?.take(16_384)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pendingMusicShare", sharedMusic.value)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveShare(intent)
        if (intent.getBooleanExtra("open_music", false)) musicOpenRequests.value++
        if (intent.getBooleanExtra("open_downloads", false)) downloadsOpenRequests.value++
    }

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var downloadRepository: com.tingxia.app.download.DownloadRepository

    override fun onStart() {
        super.onStart()
        downloadRepository.launch { kickPendingIfNeeded() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            receiveShare(intent)
            if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
                if (intent.getBooleanExtra("open_music", false)) musicOpenRequests.value++
                if (intent.getBooleanExtra("open_downloads", false)) downloadsOpenRequests.value++
            }
        } else {
            sharedMusic.value = savedInstanceState.getString("pendingMusicShare")
        }
        enableEdgeToEdge()
        setContent {
            val themeMode by userPreferencesRepository.themeMode.collectAsStateWithLifecycle(
                initialValue = ThemeMode.SYSTEM,
            )
            val dynamicColor by userPreferencesRepository.dynamicColor.collectAsStateWithLifecycle(
                initialValue = false,
            )
            val useDark = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (useDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (useDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
            }
            TingXiaTheme(darkTheme = useDark, dynamicColor = dynamicColor) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background,
                ) {
                    val musicOpenRequest by musicOpenRequests.collectAsStateWithLifecycle()
                    val downloadRequest by downloadsOpenRequests.collectAsStateWithLifecycle()
                    val sharedText by sharedMusic.collectAsStateWithLifecycle()
                    TingXiaNavHost(musicOpenRequest = musicOpenRequest, downloadsOpenRequest = downloadRequest, sharedMusicText = sharedText,
                        onMusicShareConsumed = { sharedMusic.value = null })
                }
            }
        }
    }
}
