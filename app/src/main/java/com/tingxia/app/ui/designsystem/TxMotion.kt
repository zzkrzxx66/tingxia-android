package com.tingxia.app.ui.designsystem

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.PI
import kotlin.math.sin

/**
 * Calibrated Material 3 Expressive-inspired motion tokens compatible with Compose BOM 2024.10.01.
 * Spatial specs drive movement/scale with lively spring physics; effects specs drive color/alpha cleanly.
 */
object TxMotion {
    fun <T> fastSpatial(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.80f,
        stiffness = 700f,
    )

    fun <T> defaultSpatial(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = 380f,
    )

    fun <T> slowSpatial(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.85f,
        stiffness = 200f,
    )

    fun <T> fastEffects(): FiniteAnimationSpec<T> = tween(
        durationMillis = 160,
        easing = EaseOutCubic,
    )

    fun <T> defaultEffects(): FiniteAnimationSpec<T> = tween(
        durationMillis = 240,
        easing = EaseOutCubic,
    )
}

/**
 * Single process-wide observer for Android's "Remove animations" accessibility setting.
 * Avoids registering one ContentObserver per skeleton/equalizer block while reacting immediately.
 */
private object AnimationSetting {
    private val state = mutableStateOf(true)
    private var registered = false

    val enabled: Boolean get() = state.value

    fun watch(context: Context) {
        if (registered) return
        registered = true
        val appContext = context.applicationContext ?: context
        val resolver = appContext.contentResolver
        state.value = resolver.animationsEnabled()
        runCatching {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    state.value = resolver.animationsEnabled()
                }
            }
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
        }
    }
}

private fun ContentResolver.animationsEnabled(): Boolean = runCatching {
    Settings.Global.getFloat(this, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
}.getOrDefault(true)

/** False when the system has animations disabled via Accessibility -> Remove animations. */
@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    SideEffect { AnimationSetting.watch(context) }
    return AnimationSetting.enabled
}

@Composable
fun animateTxColor(target: Color, label: String = "txColor"): Color {
    val animated = rememberAnimationsEnabled()
    return animateColorAsState(
        targetValue = target,
        animationSpec = if (animated) TxMotion.fastEffects() else snap(),
        label = label,
    ).value
}

@Composable
fun animateTxDp(target: Dp, label: String = "txDp"): Dp {
    val animated = rememberAnimationsEnabled()
    return animateDpAsState(
        targetValue = target,
        animationSpec = if (animated) TxMotion.fastSpatial() else snap(),
        label = label,
    ).value
}

@Composable
fun animateTxFloat(target: Float, label: String = "txFloat"): Float {
    val animated = rememberAnimationsEnabled()
    return animateFloatAsState(
        targetValue = target,
        animationSpec = if (animated) TxMotion.fastEffects() else snap(),
        label = label,
    ).value
}

private const val PressedScale = 0.96f

/**
 * Tactile zero-ripple press modifier for cards, glass pills, and tiles:
 * scales down gently to 0.96x while held and springs back on release.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    enabled: Boolean = true,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val animated = rememberAnimationsEnabled()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animated) PressedScale else 1f,
        animationSpec = if (animated) TxMotion.fastSpatial() else snap(),
        label = "pressableScale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

/** Zero-ripple clickable modifier keeping list rows and chrome calm and crisp. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.quietClickable(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    if (onLongClick != null) {
        combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    } else {
        clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = onClick,
        )
    }
}

/** Zero-ripple selectable modifier for tabs, swatches, and choice tiles. */
fun Modifier.quietSelectable(
    selected: Boolean,
    enabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    selectable(
        selected = selected,
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        enabled = enabled,
        role = role,
        onClick = onClick,
    )
}

/** Zero-ripple toggleable modifier for rows whose switch carries the visual feedback. */
fun Modifier.quietToggleable(
    value: Boolean,
    enabled: Boolean = true,
    role: Role? = Role.Switch,
    onValueChange: (Boolean) -> Unit,
): Modifier = composed {
    toggleable(
        value = value,
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        enabled = enabled,
        role = role,
        onValueChange = onValueChange,
    )
}

/**
 * Smooth scale+fade swap when switching icons, toolbar modes, or headings.
 */
@Composable
fun <S> TxSwap(
    target: S,
    modifier: Modifier = Modifier,
    scale: Float = 0.84f,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable (S) -> Unit,
) {
    val animated = rememberAnimationsEnabled()
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            if (animated) {
                (fadeIn(TxMotion.defaultEffects()) + scaleIn(TxMotion.defaultSpatial(), initialScale = scale)) togetherWith
                    (fadeOut(TxMotion.fastEffects()) + scaleOut(TxMotion.fastSpatial(), targetScale = scale)) using
                    SizeTransform(clip = false) { _, _ -> TxMotion.defaultSpatial() }
            } else {
                fadeIn(snap()) togetherWith fadeOut(snap())
            }
        },
        contentAlignment = contentAlignment,
        label = "txSwap",
    ) { content(it) }
}

/**
 * Lifecycle- and accessibility-aware 3-bar audio wave indicator.
 * Never starts an infinite transition when paused, backgrounded, or animations are disabled.
 */
@Composable
fun TxPlayingBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val running = isPlaying && lifecycle == Lifecycle.State.RESUMED && rememberAnimationsEnabled()
    val phase = if (running) {
        val value by rememberInfiniteTransition(label = "txPlayingBars").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 1_100, easing = LinearEasing)),
            label = "phase",
        )
        value
    } else {
        0.35f
    }
    Canvas(modifier) {
        val bars = 3
        val width = size.width / (bars * 2f - 1f)
        val gap = width
        val low = size.height * 0.22f
        val high = size.height
        for (index in 0 until bars) {
            val wave = sin((phase + index * 0.16f) * 2f * PI.toFloat())
            val height = low + (high - low) * (0.5f + 0.5f * wave)
            drawRoundRect(
                color = color,
                topLeft = Offset(index * (width + gap), size.height - height),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 2f),
            )
        }
    }
}

/** Calm pulsing skeleton modifier that stops creating transitions when animations are off. */
@Composable
fun Modifier.txSkeleton(shape: Shape = MaterialTheme.shapes.small): Modifier {
    val alpha = if (rememberAnimationsEnabled()) {
        val pulse by rememberInfiniteTransition(label = "txSkeleton").animateFloat(
            initialValue = 0.42f,
            targetValue = 0.88f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "alpha",
        )
        pulse
    } else {
        0.6f
    }
    return background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha), shape)
}

private const val PagerSettleMillis = 300

/**
 * Sideways pager with crisp 300ms EaseOutCubic settling (no overshoot bounce) and zero-velocity
 * fling passthrough so vertical dismiss gestures inside full-screen players are never delayed.
 */
@Composable
fun TxSettlingPager(
    state: PagerState,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
    key: ((index: Int) -> Any)? = null,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    beyondViewportPageCount: Int = 0,
    pageContent: @Composable PagerScope.(page: Int) -> Unit,
) {
    val snapFling = PagerDefaults.flingBehavior(
        state = state,
        snapAnimationSpec = tween(PagerSettleMillis, easing = EaseOutCubic),
    )
    HorizontalPager(
        state = state,
        modifier = modifier,
        userScrollEnabled = userScrollEnabled,
        flingBehavior = remember(state, snapFling) { PassthroughPageSnap(state, snapFling) },
        key = key,
        verticalAlignment = verticalAlignment,
        beyondViewportPageCount = beyondViewportPageCount,
        pageContent = pageContent,
    )
}

private class PassthroughPageSnap(
    private val state: PagerState,
    private val delegate: TargetedFlingBehavior,
) : TargetedFlingBehavior {
    override suspend fun ScrollScope.performFling(
        initialVelocity: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ): Float {
        if (initialVelocity == 0f && state.currentPageOffsetFraction == 0f) {
            onRemainingDistanceUpdated(0f)
            return 0f
        }
        return with(delegate) { performFling(initialVelocity, onRemainingDistanceUpdated) }
    }
}
