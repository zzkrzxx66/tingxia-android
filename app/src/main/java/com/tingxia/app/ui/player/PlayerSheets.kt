package com.tingxia.app.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.TimerOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingxia.app.R
import com.tingxia.app.data.model.Bookmark
import com.tingxia.app.player.BookAudioEnhanceMode
import com.tingxia.app.player.PlaybackSpeeds
import com.tingxia.app.player.SleepTimerMode
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.designsystem.ApplyWhenSettled
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxHoldStepPill
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxMotion
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxPillAction
import com.tingxia.app.ui.designsystem.TxSheetActionRow
import com.tingxia.app.ui.designsystem.TxSheetCloseButton
import com.tingxia.app.ui.designsystem.TxSheetDivider
import com.tingxia.app.ui.designsystem.TxSheetGroup
import com.tingxia.app.ui.designsystem.TxSheetHeader
import com.tingxia.app.ui.designsystem.TxStudioSegmentedBar
import com.tingxia.app.ui.designsystem.TxStudioSlider
import com.tingxia.app.ui.designsystem.TxSwitch
import com.tingxia.app.ui.designsystem.TxTextField
import com.tingxia.app.ui.designsystem.animateTxColor
import com.tingxia.app.ui.designsystem.pressable
import com.tingxia.app.ui.designsystem.rememberAnimationsEnabled
import com.tingxia.app.ui.designsystem.txSheetRaisedSurfaceColor
import com.tingxia.app.ui.designsystem.txSheetSurfaceColor
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.TxSheetTextScale
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import com.tingxia.app.ui.components.AppIcons

private const val MinSpeedHundredths = 50
private const val MaxSpeedHundredths = 300
private const val NormalSpeedHundredths = 100
private const val SpeedStepHundredths = 5
internal val SliderScaleTicks = listOf("0.5x", "1.0x", "1.5x", "2.0x", "2.5x", "3.0x")

internal fun speedToHundredths(speed: Float): Int =
    (speed * 100f).roundToInt().coerceIn(MinSpeedHundredths, MaxSpeedHundredths)

internal fun formatHundredthsSpeed(hundredths: Int): String {
    val whole = hundredths / 100
    val frac = hundredths % 100
    return when {
        frac == 0 -> "${whole}.0x"
        frac % 10 == 0 -> "$whole.${frac / 10}x"
        else -> "$whole.${frac.toString().padStart(2, '0')}x"
    }
}

internal fun snapSpeedHundredths(
    raw: Float,
    min: Int = MinSpeedHundredths,
    max: Int = MaxSpeedHundredths,
    step: Int = SpeedStepHundredths,
): Int = ((raw / step).roundToInt() * step).coerceIn(min, max)

internal fun stepSpeedHundredths(
    current: Int,
    deltaSign: Int,
    range: IntRange = MinSpeedHundredths..MaxSpeedHundredths,
    step: Int = SpeedStepHundredths,
): Int {
    val next = when {
        deltaSign < 0 -> if (current % step == 0) current - step else (current / step) * step
        else -> (current / step) * step + step
    }
    return next.coerceIn(range)
}

internal data class SpeedSyncResolution(
    val nextShown: Int,
    val nextLastSyncedSource: Int,
    val nextLastCommitted: Int,
)

internal fun resolveExternalSpeedSync(
    shown: Int,
    sourceHundredths: Int,
    lastSyncedSource: Int,
    lastCommitted: Int,
    draggingSlider: Boolean,
): SpeedSyncResolution {
    if (sourceHundredths == lastSyncedSource) {
        return SpeedSyncResolution(shown, lastSyncedSource, lastCommitted)
    }
    if (draggingSlider || sourceHundredths == lastCommitted) {
        return SpeedSyncResolution(shown, sourceHundredths, lastCommitted)
    }
    return SpeedSyncResolution(
        nextShown = sourceHundredths,
        nextLastSyncedSource = sourceHundredths,
        nextLastCommitted = sourceHundredths,
    )
}

/**
 * Theme-adaptive Pure Studio floating card shell anchored above the full-player toolbar:
 * - Light Mode: pure porcelain white surface (`txSheetSurfaceColor()`), 0.5dp optical rim, soft 28% scrim
 * - Dark/OLED Mode: velvety obsidian surface, 0.5dp specular rim, 48% scrim
 */
@Composable
private fun PlayerPopupCard(
    icon: ImageVector,
    title: String,
    bottomOffsetDp: Float,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    headerAction: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    TxSheetTextScale {
        val scheme = MaterialTheme.colorScheme
        val isDark = scheme.surface.luminance() < 0.5f
        val surfaceColor = if (isDark) Color(0xFF171922).copy(alpha = 0.96f) else Color.White
        val maxPanelHeight =
            (LocalConfiguration.current.screenHeightDp - bottomOffsetDp - 96f).coerceAtLeast(180f).dp
        val topRim = if (isDark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.94f)
        val borderStroke = BorderStroke(
            0.6.dp,
            if (isDark) Color.White.copy(alpha = 0.13f) else scheme.outlineVariant.copy(alpha = 0.80f),
        )
        val sheetShape = RoundedCornerShape(24.dp)
        val badgeBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF1F2F5)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .background(Color.Black.copy(alpha = if (isDark) 0.48f else 0.28f)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                shape = sheetShape,
                color = surfaceColor,
                contentColor = scheme.onSurface,
                border = borderStroke,
                tonalElevation = 0.dp,
                shadowElevation = if (isDark) 20.dp else 16.dp,
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = bottomOffsetDp.dp)
                    .navigationBarsPadding()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { /* Keep taps inside the card from dismissing it. */ },
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = maxPanelHeight)
                        .drawWithContent {
                            drawContent()
                            val inset = 24.dp.toPx().coerceAtMost(size.width / 4f)
                            val y = 0.75.dp.toPx()
                            drawLine(
                                color = topRim,
                                start = Offset(inset, y),
                                end = Offset(size.width - inset, y),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                        .verticalScroll(rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(badgeBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                icon,
                                contentDescription = null,
                                tint = scheme.onSurface,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                letterSpacing = (-0.25).sp,
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        headerAction()
                        TxSheetCloseButton(
                            onClick = onDismiss,
                            contentDescription = stringResource(R.string.cancel),
                        )
                    }
                    content()
                }
            }
        }
    }
}

/**
 * Pure Studio playback speed tuner:
 * - Apple/Braun recessed [TxStudioSegmentedBar] scope switcher (本书 / 全局)
 * - Precision tuner well with hold-accelerated -0.05/+0.05 pills, 36sp tabular readout, clean slider
 * - Crisp 12dp gallery preset cells keeping the sheet open for immediate live auditioning
 */
@Composable
fun PlayerSpeedPopup(
    visible: Boolean,
    currentSpeed: Float,
    globalSpeed: Float = 1f,
    bottomOffsetDp: Float = 88f,
    usesBookSpeedOverride: Boolean,
    onSpeedSelected: (Float, Boolean) -> Unit,
    onUseGlobalSpeed: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    showAudioEnhancements: Boolean = false,
    skipSilenceEnabled: Boolean = false,
    onToggleSkipSilence: (Boolean) -> Unit = {},
    audioEnhanceMode: BookAudioEnhanceMode = BookAudioEnhanceMode.OFF,
    onAudioEnhanceMode: (BookAudioEnhanceMode) -> Unit = {},
) {
    if (!visible) return
    BackHandler(onBack = onDismiss)
    var forBook by remember { mutableStateOf(true) }
    val sourceSpeed = if (forBook) currentSpeed else globalSpeed
    val sourceHundredths = speedToHundredths(sourceSpeed)
    var shown by remember(forBook) { mutableIntStateOf(sourceHundredths) }
    var lastSyncedSource by remember(forBook) { mutableIntStateOf(sourceHundredths) }
    var lastCommitted by remember(forBook) { mutableIntStateOf(sourceHundredths) }
    var draggingSlider by remember { mutableStateOf(false) }
    var skipDisposeCommit by remember { mutableStateOf(false) }
    val animations = rememberAnimationsEnabled()
    val fontScale = LocalDensity.current.fontScale

    LaunchedEffect(forBook, sourceHundredths, draggingSlider) {
        val resolved = resolveExternalSpeedSync(
            shown = shown,
            sourceHundredths = sourceHundredths,
            lastSyncedSource = lastSyncedSource,
            lastCommitted = lastCommitted,
            draggingSlider = draggingSlider,
        )
        shown = resolved.nextShown
        lastSyncedSource = resolved.nextLastSyncedSource
        lastCommitted = resolved.nextLastCommitted
    }

    fun commitFor(targetForBook: Boolean, valueHundredths: Int) {
        val targetSource = speedToHundredths(if (targetForBook) currentSpeed else globalSpeed)
        val alreadyCommitted = targetForBook == forBook && valueHundredths == lastCommitted
        if (targetForBook == forBook) {
            lastCommitted = valueHundredths
        }
        if (!alreadyCommitted && (targetForBook == forBook || valueHundredths != targetSource)) {
            onSpeedSelected(valueHundredths / 100f, targetForBook)
        }
    }
    ApplyWhenSettled(forBook to shown) { (targetForBook, value) ->
        if (!skipDisposeCommit) commitFor(targetForBook, value)
    }

    val speedText = formatHundredthsSpeed(shown)
    val speedName = stringResource(R.string.playback_speed_title)

    PlayerPopupCard(
        icon = AppIcons.SpeedGauge,
        title = speedName,
        bottomOffsetDp = bottomOffsetDp,
        onDismiss = onDismiss,
        modifier = modifier,
        headerAction = {
            AnimatedVisibility(
                visible = shown != NormalSpeedHundredths,
                enter = fadeIn(if (animations) TxMotion.fastEffects() else snap()),
                exit = fadeOut(if (animations) TxMotion.fastEffects() else snap()),
            ) {
                TxPillAction(
                    label = "1.0x",
                    icon = Icons.Rounded.RestartAlt,
                    containerColor = txSheetRaisedSurfaceColor(),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onClick = {
                        shown = NormalSpeedHundredths
                        commitFor(forBook, NormalSpeedHundredths)
                    },
                )
            }
        },
    ) {
        val scheme = MaterialTheme.colorScheme
        val isDark = scheme.surface.luminance() < 0.5f
        val raisedColor = txSheetRaisedSurfaceColor()
        val pillSurface = if (isDark) Color(0xFF2D313D) else Color.White

        TxStudioSegmentedBar(
            options = listOf(
                stringResource(R.string.speed_for_this_book),
                stringResource(R.string.speed_for_global),
            ),
            selectedIndex = if (forBook) 0 else 1,
            onSelect = { idx ->
                val nextForBook = idx == 0
                if (nextForBook != forBook) {
                    commitFor(forBook, shown)
                    forBook = nextForBook
                }
            },
        )

        // Tactile precision tuner well
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = raisedColor,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TxHoldStepPill(
                        enabled = shown > MinSpeedHundredths,
                        onStep = { shown = stepSpeedHundredths(shown, -1) },
                        description = "降低倍速",
                        containerColor = pillSurface,
                        contentColor = scheme.onSurface,
                        modifier = Modifier.defaultMinSize(minWidth = 60.dp, minHeight = 36.dp),
                    ) {
                        Text(
                            text = "-0.05",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = speedText,
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 36.sp,
                            lineHeight = 40.sp,
                            letterSpacing = (-0.8).sp,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        maxLines = 1,
                    )
                    TxHoldStepPill(
                        enabled = shown < MaxSpeedHundredths,
                        onStep = { shown = stepSpeedHundredths(shown, 1) },
                        description = "提高倍速",
                        containerColor = pillSurface,
                        contentColor = scheme.onSurface,
                        modifier = Modifier.defaultMinSize(minWidth = 60.dp, minHeight = 36.dp),
                    ) {
                        Text(
                            text = "+0.05",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                TxStudioSlider(
                    value = shown.toFloat(),
                    onValueChange = { raw ->
                        draggingSlider = true
                        shown = snapSpeedHundredths(raw)
                    },
                    onValueChangeFinished = {
                        draggingSlider = false
                        commitFor(forBook, shown)
                    },
                    valueRange = MinSpeedHundredths.toFloat()..MaxSpeedHundredths.toFloat(),
                    steps = (MaxSpeedHundredths - MinSpeedHundredths) / SpeedStepHundredths - 1,
                    activeColor = scheme.primary,
                    trackColor = scheme.onSurface.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = speedName
                            stateDescription = speedText
                        },
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SliderScaleTicks.forEach { tick ->
                        Text(
                            text = tick,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Crisp 12dp gallery preset cells (keeps sheet open for live auditioning)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = if (maxWidth < 300.dp || fontScale > 1.35f) 2 else 4
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlaybackSpeeds.ALL.chunked(columns).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { speed ->
                            val presetHundredths = speedToHundredths(speed)
                            val active = presetHundredths == shown
                            val tileBg = animateTxColor(
                                if (active) scheme.primary else raisedColor,
                                "speedTileBg",
                            )
                            val tileFg = animateTxColor(
                                if (active) scheme.onPrimary else scheme.onSurface,
                                "speedTileFg",
                            )
                            val shape = RoundedCornerShape(12.dp)
                            val tileRim = if (active) Color.Transparent else if (isDark) Color.White.copy(alpha = 0.07f) else scheme.outlineVariant.copy(alpha = 0.45f)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                                    .clip(shape)
                                    .background(tileBg)
                                    .border(0.6.dp, tileRim, shape)
                                    .pressable(
                                        onClick = {
                                            shown = presetHundredths
                                            commitFor(forBook, presetHundredths)
                                        },
                                        role = Role.Button,
                                    )
                                    .semantics { selected = active }
                                    .padding(horizontal = 6.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = PlaybackSpeeds.label(speed),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum",
                                        letterSpacing = (-0.15).sp,
                                    ),
                                    color = tileFg,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (forBook && usesBookSpeedOverride) {
            TextButton(
                onClick = {
                    skipDisposeCommit = true
                    onUseGlobalSpeed()
                    onDismiss()
                },
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.speed_inherit_global))
            }
        }

        if (showAudioEnhancements) {
            TxSheetGroup(title = "听感调节") {
                TxSheetActionRow(
                    icon = Icons.Outlined.FastForward,
                    title = "跳过静音",
                    subtitle = "自动压缩停顿，提速不失真",
                    showChevron = false,
                    onClick = { onToggleSkipSilence(!skipSilenceEnabled) },
                    trailing = {
                        TxSwitch(
                            checked = skipSilenceEnabled,
                            onCheckedChange = null,
                        )
                    },
                )
                TxSheetDivider(startIndent = 14.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "听感增强",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = (-0.15).sp,
                            ),
                            color = scheme.onSurface,
                        )
                        Text(
                            text = when (audioEnhanceMode) {
                                BookAudioEnhanceMode.OFF -> "保持原始音色"
                                BookAudioEnhanceMode.VOCAL_CLEAR -> "突出对白与人声细节"
                                BookAudioEnhanceMode.NIGHT_SOFT -> "柔和动态，适合睡前"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TxStudioSegmentedBar(
                        options = BookAudioEnhanceMode.entries.map { it.label },
                        selectedIndex = BookAudioEnhanceMode.entries.indexOf(audioEnhanceMode).coerceAtLeast(0),
                        onSelect = { index ->
                            BookAudioEnhanceMode.entries.getOrNull(index)?.let(onAudioEnhanceMode)
                        },
                    )
                }
            }
        }
    }
}

private val SleepMinutePresets = listOf(10, 15, 30, 45, 60, 90)

/**
 * Pure Studio sleep timer popup:
 * - Animated active countdown banner with +15 min extend action
 * - Clean 2×3 gallery grid of preset minute cells (10–90 min)
 * - Crisp [TxOptionRow] actions for End-of-Chapter/Song, Custom Duration, and Turn Off
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerSleepPopup(
    visible: Boolean,
    sleepRemainingMs: Long?,
    sleepMode: SleepTimerMode,
    bottomOffsetDp: Float = 88f,
    onSleepMinutes: (Int) -> Unit,
    onSleepEndOfChapter: () -> Unit,
    onExtendSleep: () -> Unit,
    onCustomDuration: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    endOfItemLabel: String = stringResource(R.string.end_of_chapter),
    endOfItemStatusLabel: String = stringResource(R.string.sleep_timer_status_end_of_chapter),
    fadeOutEnabled: Boolean = true,
    shakeToExtendEnabled: Boolean = true,
    showSleepHints: Boolean = true,
) {
    if (!visible) return
    BackHandler(onBack = onDismiss)

    val animations = rememberAnimationsEnabled()
    val fontScale = LocalDensity.current.fontScale
    val isTimerActive = sleepRemainingMs != null || sleepMode is SleepTimerMode.EndOfChapter
    val activeDurationMs = (sleepMode as? SleepTimerMode.AfterDuration)?.durationMs

    val statusText = when {
        sleepRemainingMs != null ->
            stringResource(R.string.sleep_timer_status_counting, formatDuration(sleepRemainingMs))
        sleepMode is SleepTimerMode.EndOfChapter -> endOfItemStatusLabel
        else -> null
    }

    PlayerPopupCard(
        icon = AppIcons.SleepMoon,
        title = stringResource(R.string.sleep_timer_title),
        bottomOffsetDp = bottomOffsetDp,
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        val scheme = MaterialTheme.colorScheme
        val isDark = scheme.surface.luminance() < 0.5f
        val raisedColor = txSheetRaisedSurfaceColor()
        val extendBg = if (isDark) Color(0xFF2D313D) else Color.White

        // Active countdown banner
        AnimatedVisibility(
            visible = isTimerActive && statusText != null,
            enter = fadeIn(if (animations) TxMotion.fastEffects() else snap()) +
                expandVertically(if (animations) TxMotion.fastSpatial() else snap()),
            exit = fadeOut(if (animations) TxMotion.fastEffects() else snap()) +
                shrinkVertically(if (animations) TxMotion.fastSpatial() else snap()),
        ) {
            if (statusText != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = raisedColor,
                    contentColor = scheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .weight(1f, fill = true)
                                .widthIn(min = 140.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    letterSpacing = (-0.2).sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "倒计时结束后自动暂停",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (sleepRemainingMs != null) {
                            TxPillAction(
                                label = "+10分",
                                onClick = onExtendSleep,
                                containerColor = extendBg,
                                contentColor = scheme.onSurface,
                                contentDescription = "延长 10 分钟",
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                        }
                    }
                }
            }
        }

        // 2×3 crisp gallery preset grid
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = if (maxWidth < 290.dp || fontScale >= 1.55f) 2 else 3
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SleepMinutePresets.chunked(columns).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { minutes ->
                            val active = activeDurationMs == minutes * 60_000L
                            val tileBg = animateTxColor(
                                if (active) scheme.primary else raisedColor,
                                "sleepTileBg",
                            )
                            val tileFg = animateTxColor(
                                if (active) scheme.onPrimary else scheme.onSurface,
                                "sleepTileFg",
                            )
                            val subFg = animateTxColor(
                                if (active) scheme.onPrimary.copy(alpha = 0.80f) else scheme.onSurfaceVariant,
                                "sleepSubFg",
                            )
                            val shape = RoundedCornerShape(12.dp)
                            val tileRim = if (active) Color.Transparent else if (isDark) Color.White.copy(alpha = 0.08f) else scheme.outlineVariant.copy(alpha = 0.45f)
                            val desc = stringResource(R.string.sleep_timer_minutes, minutes)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(shape)
                                    .background(tileBg)
                                    .border(0.6.dp, tileRim, shape)
                                    .pressable(
                                        onClick = {
                                            onSleepMinutes(minutes)
                                            onDismiss()
                                        },
                                        role = Role.Button,
                                        onClickLabel = desc,
                                    )
                                    .semantics {
                                        contentDescription = desc
                                        selected = active
                                    }
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = minutes.toString(),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 16.sp,
                                            letterSpacing = (-0.3).sp,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = tileFg,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "分钟",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        color = subFg,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        // Grouped action rows inside a cohesive soft-mist container
        TxSheetGroup {
            TxSheetActionRow(
                icon = AppIcons.SleepMoon,
                title = endOfItemLabel,
                subtitle = endOfItemStatusLabel,
                selected = sleepMode is SleepTimerMode.EndOfChapter,
                showChevron = false,
                onClick = {
                    onSleepEndOfChapter()
                    onDismiss()
                },
            )
            TxSheetDivider()
            TxSheetActionRow(
                icon = Icons.Outlined.Edit,
                title = stringResource(R.string.custom_duration),
                subtitle = "输入任意时长（1–1440 分钟）",
                onClick = {
                    onDismiss()
                    onCustomDuration()
                },
            )
            if (isTimerActive) {
                TxSheetDivider()
                TxSheetActionRow(
                    icon = Icons.Outlined.TimerOff,
                    title = stringResource(R.string.sleep_timer_turn_off),
                    destructive = true,
                    showChevron = false,
                    onClick = {
                        onSleepMinutes(0)
                        onDismiss()
                    },
                )
            }
        }

        if (showSleepHints && (fadeOutEnabled || shakeToExtendEnabled)) {
            val hints = buildList {
                if (fadeOutEnabled) add("结束前 15 秒渐弱")
                if (shakeToExtendEnabled) add("摇一摇续时 10 分钟")
            }
            Text(
                text = hints.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            )
        }
    }
}

/**
 * In-player bookmarks & notes modal sheet built on [TxModalSheet] + [TxSheetHeader] + [TxSheetGroup].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(
    visible: Boolean,
    bookmarks: List<Bookmark>,
    currentChapterTitle: String,
    currentPositionMs: Long,
    canAddBookmark: Boolean,
    onAddBookmark: (String?) -> Unit,
    onJumpToBookmark: (Bookmark) -> Unit,
    onUpdateBookmarkNote: (Long, String?) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    var noteDraft by remember { mutableStateOf("") }
    var editingBookmark by remember { mutableStateOf<Bookmark?>(null) }
    var editNoteDraft by remember { mutableStateOf("") }

    TxModalSheet(onDismissRequest = onDismiss) {
        val scheme = MaterialTheme.colorScheme
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TxSheetHeader(
                title = "书签与笔记",
                subtitle = if (bookmarks.isEmpty()) {
                    currentChapterTitle.ifBlank { null }
                } else {
                    "共 ${bookmarks.size} 条书签"
                },
                onClose = onDismiss,
            )

            TxSheetGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.BookmarkPlus,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = currentChapterTitle.ifBlank { "当前播放位置" },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = formatDuration(currentPositionMs.coerceAtLeast(0L)),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = scheme.primary,
                        )
                    }
                    TxTextField(
                        value = noteDraft,
                        onValueChange = { if (it.length <= 160) noteDraft = it },
                        placeholder = "写一句此刻的想法（可选）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Surface(
                        onClick = {
                            onAddBookmark(noteDraft.trim().takeIf { it.isNotEmpty() })
                            noteDraft = ""
                        },
                        enabled = canAddBookmark,
                        shape = RoundedCornerShape(12.dp),
                        color = if (canAddBookmark) scheme.primary else scheme.onSurface.copy(alpha = 0.12f),
                        contentColor = if (canAddBookmark) scheme.onPrimary else scheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "收藏当前位置",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                    }
                }
            }

            if (bookmarks.isEmpty()) {
                TxSheetGroup {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            text = stringResource(R.string.no_bookmarks),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = "轻点上方按钮收藏当前进度，或长按底栏书签键快速标记",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                TxSheetGroup(title = "本书书签") {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                    ) {
                        itemsIndexed(bookmarks, key = { _, item -> item.id }) { index, bookmark ->
                            BookmarkSheetRow(
                                bookmark = bookmark,
                                onJump = {
                                    onJumpToBookmark(bookmark)
                                    onDismiss()
                                },
                                onEdit = {
                                    editingBookmark = bookmark
                                    editNoteDraft = bookmark.note.orEmpty()
                                },
                                onDelete = { onDeleteBookmark(bookmark.id) },
                            )
                            if (index < bookmarks.lastIndex) {
                                TxSheetDivider(startIndent = 14.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    editingBookmark?.let { target ->
        TxAlertDialog(
            onDismissRequest = { editingBookmark = null },
            title = { Text(stringResource(R.string.edit_bookmark_note)) },
            text = {
                TxTextField(
                    value = editNoteDraft,
                    onValueChange = { if (it.length <= 160) editNoteDraft = it },
                    placeholder = "输入书签笔记（留空可清除）",
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateBookmarkNote(target.id, editNoteDraft.trim().takeIf { it.isNotEmpty() })
                        editingBookmark = null
                    },
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingBookmark = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun BookmarkSheetRow(
    bookmark: Bookmark,
    onJump: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val chapterPrefix = bookmark.chapterIndex?.let { "第 ${it + 1} 章" }
    val chapterSummary = listOfNotNull(
        chapterPrefix,
        bookmark.chapterTitle?.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifBlank { "章节书签" }
    val createdLabel = remember(bookmark.createdAt) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(bookmark.createdAt))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onJump)
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = formatDuration(bookmark.positionMs.coerceAtLeast(0L)),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                        fontWeight = FontWeight.Bold,
                    ),
                    color = scheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = chapterSummary,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            bookmark.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = createdLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                maxLines = 1,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.edit_bookmark_note),
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.delete_bookmark),
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

/** Backward compatibility aliases */
@Composable
fun PlayerSpeedSheet(
    visible: Boolean,
    currentSpeed: Float,
    usesBookSpeedOverride: Boolean,
    onSpeedSelected: (Float, Boolean) -> Unit,
    onUseGlobalSpeed: () -> Unit,
    onDismiss: () -> Unit,
) = PlayerSpeedPopup(
    visible = visible,
    currentSpeed = currentSpeed,
    usesBookSpeedOverride = usesBookSpeedOverride,
    onSpeedSelected = onSpeedSelected,
    onUseGlobalSpeed = onUseGlobalSpeed,
    onDismiss = onDismiss,
)

@Composable
fun PlayerSleepSheet(
    visible: Boolean,
    sleepRemainingMs: Long?,
    sleepMode: SleepTimerMode,
    onSleepMinutes: (Int) -> Unit,
    onSleepEndOfChapter: () -> Unit,
    onExtendSleep: () -> Unit,
    onCustomDuration: () -> Unit,
    onDismiss: () -> Unit,
) = PlayerSleepPopup(
    visible = visible,
    sleepRemainingMs = sleepRemainingMs,
    sleepMode = sleepMode,
    onSleepMinutes = onSleepMinutes,
    onSleepEndOfChapter = onSleepEndOfChapter,
    onExtendSleep = onExtendSleep,
    onCustomDuration = onCustomDuration,
    onDismiss = onDismiss,
)
