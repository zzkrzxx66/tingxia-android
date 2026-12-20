package com.tingxia.app.ui.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tingxia.app.ui.theme.TxSwitchEmerald
import kotlinx.coroutines.delay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Remove

/** Semantic icon badge tones for M3 Expressive spliced settings rows. */
enum class TxSettingsTone {
    Neutral,
    Listen,
    Music,
    Book,
    Amber,
    Danger,
}

data class TxSettingsSplicedPalette(
    val isDark: Boolean,
    val cardSurface: Color,
    val softSurface: Color,
    val raisedSurface: Color,
    val dangerSoft: Color,
    val listenBg: Color,
    val listenFg: Color,
    val musicBg: Color,
    val musicFg: Color,
    val bookBg: Color,
    val bookFg: Color,
    val neutralBg: Color,
    val neutralFg: Color,
    val amberBg: Color,
    val amberFg: Color,
) {
    fun badgeBg(tone: TxSettingsTone): Color = when (tone) {
        TxSettingsTone.Listen -> listenBg
        TxSettingsTone.Music -> musicBg
        TxSettingsTone.Book -> bookBg
        TxSettingsTone.Neutral -> neutralBg
        TxSettingsTone.Amber -> amberBg
        TxSettingsTone.Danger -> dangerSoft
    }

    @Composable
    fun badgeFg(tone: TxSettingsTone): Color = when (tone) {
        TxSettingsTone.Listen -> listenFg
        TxSettingsTone.Music -> musicFg
        TxSettingsTone.Book -> bookFg
        TxSettingsTone.Neutral -> neutralFg
        TxSettingsTone.Amber -> amberFg
        TxSettingsTone.Danger -> MaterialTheme.colorScheme.error
    }
}

@Composable
fun rememberTxSettingsSplicedPalette(): TxSettingsSplicedPalette {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.4f
    val isOled = isDark && scheme.background == Color.Black
    return remember(isDark, isOled) {
        if (isDark) {
            val iconBg = Color.Transparent
            val iconFg = Color(0xFFB4B9C4)
            TxSettingsSplicedPalette(
                isDark = true,
                cardSurface = if (isOled) Color.Black else Color(0xFF0C0D10),
                softSurface = if (isOled) Color(0xFF1C1E24) else Color(0xFF252832),
                raisedSurface = if (isOled) Color(0xFF14161B) else Color(0xFF181A20),
                dangerSoft = Color(0xFF33191A),
                listenBg = iconBg,
                listenFg = iconFg,
                musicBg = iconBg,
                musicFg = iconFg,
                bookBg = iconBg,
                bookFg = iconFg,
                neutralBg = iconBg,
                neutralFg = Color(0xFF949AA6),
                amberBg = iconBg,
                amberFg = iconFg,
            )
        } else {
            val iconBg = Color.Transparent
            val iconFg = Color(0xFF4A4F5A)
            TxSettingsSplicedPalette(
                isDark = false,
                cardSurface = Color.White,
                softSurface = Color(0xFFE4E7EC),
                raisedSurface = Color.White,
                dangerSoft = Color(0xFFFCECEC),
                listenBg = iconBg,
                listenFg = iconFg,
                musicBg = iconBg,
                musicFg = iconFg,
                bookBg = iconBg,
                bookFg = iconFg,
                neutralBg = iconBg,
                neutralFg = Color(0xFF6B717D),
                amberBg = iconBg,
                amberFg = iconFg,
            )
        }
    }
}

private val SplicedOuterRadius = 18.dp
private val SplicedInnerRadius = 5.dp
private val SplicedItemGap = 2.5.dp
private val RowMinHeight = 56.dp

/** Computes outer 18dp / adjacent inner 5dp rounded corners for spliced card groups. */
fun txSplicedItemShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) SplicedOuterRadius else SplicedInnerRadius
    val bottom = if (index == count - 1) SplicedOuterRadius else SplicedInnerRadius
    return RoundedCornerShape(
        topStart = top,
        topEnd = top,
        bottomStart = bottom,
        bottomEnd = bottom,
    )
}

class TxSplicedGroupScope {
    internal val items = mutableListOf<@Composable (Shape) -> Unit>()

    fun item(content: @Composable (Shape) -> Unit) {
        items.add(content)
    }
}

/**
 * Zero-box open architectural settings group ("纯境"): pure canvas rows separated cleanly
 * by 0.5dp inset hairlines — zero grey rounded-rect card boxes.
 */
@Composable
fun TxSplicedSettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    horizontalPadding: Boolean = true,
    content: TxSplicedGroupScope.() -> Unit,
) {
    val scope = TxSplicedGroupScope()
    scope.content()
    if (scope.items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.surface),
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = if (horizontalPadding) 20.dp else 4.dp)
                    .padding(top = 14.dp, bottom = 4.dp),
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            val total = scope.items.size
            scope.items.forEachIndexed { index, itemBlock ->
                itemBlock(androidx.compose.ui.graphics.RectangleShape)
                if (index < total - 1) {
                    HorizontalDivider(
                        modifier = Modifier.padding(
                            start = if (horizontalPadding) 20.dp else 0.dp,
                            end = if (horizontalPadding) 20.dp else 0.dp,
                        ),
                        thickness = 0.5.dp,
                        color = scheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun TxSettingsToneBadge(
    icon: ImageVector,
    tone: TxSettingsTone = TxSettingsTone.Neutral,
    modifier: Modifier = Modifier,
) {
    val palette = rememberTxSettingsSplicedPalette()
    val fg = animateTxColor(palette.badgeFg(tone), "txBadgeFg")
    Box(
        modifier = modifier.size(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = fg,
        )
    }
}

/**
 * Compact 46x26 tactile M3 Expressive switch with zero ripple and spring thumb growth (14dp -> 19dp).
 * Pass `onCheckedChange = null` when embedded in a whole-row toggle container for single-node TalkBack.
 */
@Composable
fun TxSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val palette = rememberTxSettingsSplicedPalette()
    val animated = rememberAnimationsEnabled()
    val thumbSize by animateDpAsState(
        targetValue = 22.dp,
        animationSpec = if (animated) TxMotion.fastSpatial() else snap(),
        label = "txSwitchSize",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = if (animated) TxMotion.fastSpatial() else snap(),
        label = "txSwitchOffset",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) TxSwitchEmerald else palette.softSurface,
        animationSpec = if (animated) TxMotion.fastEffects() else snap(),
        label = "txSwitchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = Color.White,
        animationSpec = if (animated) TxMotion.fastEffects() else snap(),
        label = "txSwitchThumb",
    )
    Box(
        modifier = modifier
            .size(width = 46.dp, height = 26.dp)
            .alpha(if (enabled) 1f else 0.48f)
            .clip(CircleShape)
            .background(trackColor)
            .then(
                if (onCheckedChange != null) {
                    Modifier.quietToggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                .size(thumbSize)
                .shadow(1.5.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.14f), spotColor = Color.Black.copy(alpha = 0.16f))
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

@Composable
fun TxSplicedSettingsRow(
    shape: Shape,
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tone: TxSettingsTone = TxSettingsTone.Neutral,
    leading: (@Composable () -> Unit)? = null,
    supporting: String? = null,
    endValue: String? = null,
    endValueColor: Color? = null,
    showChevron: Boolean = false,
    showDropdownCaret: Boolean = false,
    enabled: Boolean = true,
    checked: Boolean? = null,
    role: Role? = if (checked != null) Role.Switch else Role.Button,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val palette = rememberTxSettingsSplicedPalette()
    val clickModifier = when {
        onClick == null -> Modifier
        checked != null -> Modifier.quietToggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = { onClick() },
        )
        else -> Modifier.quietClickable(
            enabled = enabled,
            role = role,
            onClick = onClick,
        )
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = palette.cardSurface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(clickModifier)
                .heightIn(min = RowMinHeight)
                .alpha(if (enabled) 1f else 0.48f)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when {
                leading != null -> leading()
                icon != null -> TxSettingsToneBadge(icon = icon, tone = tone)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!supporting.isNullOrBlank()) {
                    Text(
                        text = supporting,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when {
                trailing != null -> trailing()
                checked != null -> TxSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
                else -> {
                    if (endValue != null || showChevron || showDropdownCaret) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (endValue != null) {
                                Text(
                                    text = endValue,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    color = endValueColor ?: scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (showDropdownCaret) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = scheme.onSurfaceVariant,
                                )
                            } else if (showChevron) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TxPillAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    enabled: Boolean = true,
    contentDescription: String? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
) {
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.48f)
            .heightIn(min = 32.dp)
            .clip(CircleShape)
            .background(containerColor)
            .pressable(
                onClick = onClick,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription ?: label,
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), tint = contentColor)
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val HoldDelayMillis = 400L
private const val FirstRepeatMillis = 150L
private const val FastestRepeatMillis = 30L
private const val RepeatSpeedUp = 0.85f
private const val SettleMillis = 350L

/**
 * Applies [value] after it settles for 350ms, and flushes the latest value on dispose so holding a
 * stepper button commits smoothly without spamming the audio player on every tick.
 */
@Composable
fun <T> ApplyWhenSettled(value: T, apply: (T) -> Unit) {
    val currentApply by rememberUpdatedState(apply)
    val latest by rememberUpdatedState(value)
    LaunchedEffect(value) {
        delay(SettleMillis)
        currentApply(value)
    }
    DisposableEffect(Unit) { onDispose { currentApply(latest) } }
}

/**
 * Tracks press-and-hold on [interaction] and accelerates [onStep] with haptic ticks.
 */
@Composable
fun rememberHoldStepHandler(
    interaction: MutableInteractionSource,
    enabled: Boolean,
    onStep: () -> Unit,
): () -> Unit {
    val pressed by interaction.collectIsPressedAsState()
    val step by rememberUpdatedState(onStep)
    val haptics = LocalHapticFeedback.current
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(pressed, enabled) {
        if (!pressed || !enabled) {
            held = false
            return@LaunchedEffect
        }
        delay(HoldDelayMillis)
        var interval = FirstRepeatMillis
        while (true) {
            held = true
            step()
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            delay(interval)
            interval = (interval * RepeatSpeedUp).toLong().coerceAtLeast(FastestRepeatMillis)
        }
    }
    return {
        if (held) held = false else step()
    }
}

/** Raised tactile stepper pill that repeats while held. */
@Composable
fun TxHoldStepPill(
    enabled: Boolean,
    onStep: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    containerColor: Color = txSheetRaisedSurfaceColor(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val handleClick = rememberHoldStepHandler(interaction, enabled, onStep)
    val scheme = MaterialTheme.colorScheme
    val pillBg = animateTxColor(if (enabled) containerColor else containerColor.copy(alpha = 0.55f), "txStepPillBg")
    val pillFg = animateTxColor(if (enabled) contentColor else contentColor.copy(alpha = 0.38f), "txStepPillFg")
    val pillBorder = animateTxColor(scheme.outlineVariant.copy(alpha = if (enabled) 0.55f else 0.25f), "txStepPillBorder")
    Surface(
        onClick = handleClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = shape,
        color = pillBg,
        contentColor = pillFg,
        border = BorderStroke(0.5.dp, pillBorder),
        shadowElevation = animateTxDp(if (enabled) 1.dp else 0.dp, "txStepPillElev"),
        modifier = modifier.semantics {
            role = Role.Button
            contentDescription = description
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

/** Compact − value + stepper with accelerated press-and-hold and tabular numerals. */
@Composable
fun TxStepper(
    value: Int,
    range: IntRange,
    onValue: (Int) -> Unit,
    text: String,
    name: String,
    modifier: Modifier = Modifier,
    step: Int = 1,
) {
    val down = if (value % step == 0) value - step else value / step * step
    val up = value / step * step + step
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TxHoldStepPill(
            enabled = value > range.first,
            onStep = { onValue(down.coerceIn(range)) },
            description = "减少$name",
            modifier = Modifier.size(34.dp),
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        Text(
            text = text,
            modifier = Modifier
                .widthIn(min = 60.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        TxHoldStepPill(
            enabled = value < range.last,
            onStep = { onValue(up.coerceIn(range)) },
            description = "增加$name",
            modifier = Modifier.size(34.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}
