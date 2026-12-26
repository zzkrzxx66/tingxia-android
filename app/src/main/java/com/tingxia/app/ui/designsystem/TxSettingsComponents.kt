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
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.LocalAppOledBlack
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

/** Soft-mist grouped canvas for Profile & Settings so crisp rounded cards have natural depth. */
@Composable
fun txSettingsPageBackground(): Color = when {
    LocalAppOledBlack.current -> Color.Black
    LocalAppDarkTheme.current -> Color(0xFF0B0C0F)
    else -> Color(0xFFF3F5F8)
}

@Composable
fun rememberTxSettingsSplicedPalette(): TxSettingsSplicedPalette {
    val scheme = MaterialTheme.colorScheme
    val isDark = LocalAppDarkTheme.current || scheme.background.luminance() < 0.4f
    val isOled = isDark && (LocalAppOledBlack.current || scheme.background == Color.Black)
    return remember(isDark, isOled) {
        if (isDark) {
            TxSettingsSplicedPalette(
                isDark = true,
                cardSurface = if (isOled) Color(0xFF101216) else Color(0xFF151820),
                softSurface = if (isOled) Color(0xFF1D2028) else Color(0xFF252935),
                raisedSurface = if (isOled) Color(0xFF171A21) else Color(0xFF1D212B),
                dangerSoft = Color(0xFF361A1D),
                listenBg = Color(0xFF172438),
                listenFg = Color(0xFF7CB4F8),
                musicBg = Color(0xFF132920),
                musicFg = Color(0xFF5BD4A0),
                bookBg = Color(0xFF1E1F38),
                bookFg = Color(0xFFA2A4F8),
                neutralBg = Color(0xFF1F222B),
                neutralFg = Color(0xFFA2A8B6),
                amberBg = Color(0xFF2E2213),
                amberFg = Color(0xFFF2B25C),
            )
        } else {
            TxSettingsSplicedPalette(
                isDark = false,
                cardSurface = Color.White,
                softSurface = Color(0xFFE3E7EE),
                raisedSurface = Color(0xFFF6F7FA),
                dangerSoft = Color(0xFFFDEEEE),
                listenBg = Color(0xFFEDF4FD),
                listenFg = Color(0xFF2860A8),
                musicBg = Color(0xFFEAF7F0),
                musicFg = Color(0xFF1D7C55),
                bookBg = Color(0xFFF0EFFD),
                bookFg = Color(0xFF4F4DB8),
                neutralBg = Color(0xFFF1F3F7),
                neutralFg = Color(0xFF555C69),
                amberBg = Color(0xFFFEF4E6),
                amberFg = Color(0xFFB86B14),
            )
        }
    }
}

private val SplicedOuterRadius = 18.dp
private val SplicedInnerRadius = 5.dp
private val GroupCardRadius = 20.dp
private val RowMinHeight = 54.dp
private val IconRowDividerIndent = 63.dp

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
    internal data class GroupEntry(
        val insetDivider: Boolean,
        val content: @Composable (Shape) -> Unit,
    )

    internal val items = mutableListOf<GroupEntry>()

    fun item(
        insetDivider: Boolean = true,
        content: @Composable (Shape) -> Unit,
    ) {
        items.add(GroupEntry(insetDivider = insetDivider, content = content))
    }
}

/**
 * Crisp flat-bordered grouped card for Profile & Settings: 20dp card surface with 0.5dp optical
 * hairline border (zero muddy Android elevation halo), text-aligned dividers, and airy headers.
 */
@Composable
fun TxSplicedSettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    horizontalPadding: Boolean = true,
    footer: String? = null,
    content: TxSplicedGroupScope.() -> Unit,
) {
    val scope = TxSplicedGroupScope()
    scope.content()
    if (scope.items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val palette = rememberTxSettingsSplicedPalette()
    val cardShape = RoundedCornerShape(GroupCardRadius)
    val cardBorder = if (palette.isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color(0xFFE5E9F0)
    }
    val dividerColor = if (palette.isDark) {
        Color.White.copy(alpha = 0.07f)
    } else {
        Color(0xFFEDF0F5)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (horizontalPadding) 16.dp else 0.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.25.sp,
                color = scheme.onSurfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier
                    .padding(start = 8.dp, end = 8.dp, bottom = 7.dp),
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            color = palette.cardSurface,
            border = BorderStroke(0.5.dp, cardBorder),
            shadowElevation = 0.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val total = scope.items.size
                scope.items.forEachIndexed { index, entry ->
                    entry.content(txSplicedItemShape(index, total))
                    if (index < total - 1) {
                        val nextEntry = scope.items[index + 1]
                        val startIndent = if (entry.insetDivider && nextEntry.insetDivider) {
                            IconRowDividerIndent
                        } else {
                            16.dp
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = startIndent, end = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor,
                        )
                    }
                }
            }
        }
        if (!footer.isNullOrBlank()) {
            Text(
                text = footer,
                fontSize = 11.5.sp,
                lineHeight = 16.5.sp,
                color = scheme.onSurfaceVariant.copy(alpha = 0.78f),
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 7.dp),
            )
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
    val bg = animateTxColor(palette.badgeBg(tone), "txBadgeBg")
    val fg = animateTxColor(palette.badgeFg(tone), "txBadgeFg")
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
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
    endValueBadge: Boolean = false,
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
        color = Color.Transparent,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(clickModifier)
                .heightIn(min = RowMinHeight)
                .alpha(if (enabled) 1f else 0.48f)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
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
                    fontSize = 14.5.sp,
                    lineHeight = 19.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!supporting.isNullOrBlank()) {
                    Text(
                        text = supporting,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.80f),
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
                                if (endValueBadge) {
                                    val pillFg = endValueColor ?: scheme.primary
                                    val pillBg = pillFg.copy(alpha = if (palette.isDark) 0.16f else 0.10f)
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = 136.dp)
                                            .clip(CircleShape)
                                            .background(pillBg)
                                            .padding(horizontal = 9.dp, vertical = 3.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = endValue,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                            color = pillFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                } else {
                                    Text(
                                        text = endValue,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        color = endValueColor ?: scheme.onSurfaceVariant.copy(alpha = 0.82f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 136.dp),
                                    )
                                }
                            }
                            if (showDropdownCaret) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                                )
                            } else if (showChevron) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp),
                                    tint = scheme.onSurfaceVariant.copy(alpha = 0.62f),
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
