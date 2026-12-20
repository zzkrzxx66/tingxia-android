package com.tingxia.app.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.tingxia.app.data.remote.FqVoiceChoice
import com.tingxia.app.player.VoicePreview
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop

@androidx.annotation.OptIn(UnstableApi::class)
@HiltViewModel
class VoicePreviewViewModel @Inject constructor(private val preview: VoicePreview) : ViewModel() {
    val state = preview.state
    fun play(owner: String, choice: FqVoiceChoice) = preview.start(owner, choice)
    fun stop(owner: String, resume: Boolean = true) = preview.stop(owner, resume)
}

@Composable
fun rememberVoicePreview(owner: String): VoicePreviewViewModel {
    val viewModel: VoicePreviewViewModel = hiltViewModel()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(owner, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) viewModel.stop(owner, false) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); viewModel.stop(owner) }
    }
    return viewModel
}

@Composable
fun VoicePreviewButton(owner: String, choice: FqVoiceChoice, viewModel: VoicePreviewViewModel, enabled: Boolean = true) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val active = state.owner == owner && state.key == "${choice.audioBookId}/${choice.toneId}"
    TextButton(
        onClick = { viewModel.play(owner, choice) },
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = Modifier.semantics { contentDescription = choice.label + if (active) "，停止试听" else "，试听" },
    ) {
        Icon(
            imageVector = if (active) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            if (active) "停止试听" else "试听",
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}
