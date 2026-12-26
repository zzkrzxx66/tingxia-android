package com.tingxia.app.ui.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import com.tingxia.app.ui.theme.LocalAppDarkTheme
import com.tingxia.app.ui.theme.LocalAppOledBlack
import com.tingxia.app.ui.theme.TxSheetTextScale
import com.tingxia.app.ui.theme.TxSheetWindow
import com.tingxia.app.ui.theme.txSectionBandColor
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close

/** Shared rhythm constants inspired by Listen Time's XmLayout. */
object TxLayout {
    val PagePadding = 16.dp
    val FormPadding = 24.dp
    val ItemGap = 12.dp
    val SectionGap = 20.dp
    val ContentWidth = 640.dp
    val DockMargin = 12.dp
    val DockGap = 6.dp
    val DockHeight = 56.dp
}

/** Measured height of the floating bottom dock (MiniPlayer + BottomNavigation + safe inset). */
val LocalDockHeight = compositionLocalOf { 0.dp }

/** Extra clearance appended to scrollable content so final rows scroll cleanly above floating controls. */
@Composable
fun rememberBottomBarClearance(extra: Dp = 16.dp): Dp = extra + LocalDockHeight.current

@Immutable
data class TxGlassStyle(
    val fill: Brush,
    val border: Brush,
    val shadowAmbient: Color,
    val shadowSpot: Color,
    val isDark: Boolean,
)

/**
 * Static Liquid Glass palette: crisp vertical micro-gradients and specular hairline borders with
 * zero runtime backdrop blur or frame capture overhead.
 */
@Composable
fun rememberTxGlassStyle(): TxGlassStyle {
    val isDark = LocalAppDarkTheme.current || MaterialTheme.colorScheme.surface.luminance() < 0.45f
    val scheme = MaterialTheme.colorScheme
    val isOled = isDark && scheme.background == Color.Black
    return remember(isDark, isOled, scheme.outlineVariant) {
        if (isDark) {
            val base = if (isOled) Color(0xFF171A21) else Color(0xFF212630)
            TxGlassStyle(
                fill = Brush.verticalGradient(listOf(base.copy(alpha = 0.92f), base.copy(alpha = 0.80f))),
                border = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f))),
                shadowAmbient = Color.Black.copy(alpha = 0.44f),
                shadowSpot = Color.Black.copy(alpha = 0.50f),
                isDark = true,
            )
        } else {
            TxGlassStyle(
                fill = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.94f), Color(0xFFF5F7FA).copy(alpha = 0.84f))),
                border = Brush.verticalGradient(listOf(Color.White, scheme.outlineVariant.copy(alpha = 0.50f))),
                shadowAmbient = Color.Black.copy(alpha = 0.09f),
                shadowSpot = Color.Black.copy(alpha = 0.13f),
                isDark = false,
            )
        }
    }
}

/**
 * Understated matte-elevated surface with a razor-thin 0.5dp hairline rim for floating
 * mini-players and compact toolbars.
 */
@Composable
fun Modifier.frostedDock(
    radius: Dp,
    tint: Color? = null,
): Modifier {
    val base = rememberTxGlassStyle()
    val scheme = MaterialTheme.colorScheme
    val glass = remember(base, tint, scheme.surfaceContainerLow, scheme.outlineVariant) {
        val dark = base.isDark
        val surface = if (dark) Color(0xF51B1B1E) else Color(0xFAFFFFFF)
        val blended = if (tint != null) androidx.compose.ui.graphics.lerp(surface, tint, if (dark) 0.06f else 0.025f) else surface
        base.copy(
            fill = Brush.verticalGradient(listOf(blended, blended)),
            border = Brush.verticalGradient(
                0f to if (dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.07f),
                1f to if (dark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.09f),
            ),
            shadowAmbient = Color.Black.copy(alpha = if (dark) 0.36f else 0.06f),
            shadowSpot = Color.Black.copy(alpha = if (dark) 0.44f else 0.09f),
        )
    }
    return glassDock(radius, glass)
}

@Composable
fun Modifier.glassDock(
    radius: Dp,
    glass: TxGlassStyle = rememberTxGlassStyle(),
): Modifier {
    val shape = RoundedCornerShape(radius)
    return shadow(
        elevation = if (glass.isDark) 6.dp else 3.dp,
        shape = shape,
        ambientColor = glass.shadowAmbient,
        spotColor = glass.shadowSpot,
    )
        .clip(shape)
        .background(glass.fill)
        .border(0.5.dp, glass.border, shape)
}

/**
 * Circular static Liquid Glass icon button (44dp accessible hit target, 38dp visual disc, zero ripple).
 */
@Composable
fun TxGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    iconSize: Dp = 19.dp,
    discSize: Dp = 38.dp,
    darkOverride: Boolean? = null,
) {
    val baseGlass = rememberTxGlassStyle()
    val glass = remember(baseGlass, darkOverride) {
        if (darkOverride == true && !baseGlass.isDark) {
            val base = Color(0xFF212630)
            TxGlassStyle(
                fill = Brush.verticalGradient(listOf(base.copy(alpha = 0.72f), base.copy(alpha = 0.54f))),
                border = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f))),
                shadowAmbient = Color.Black.copy(alpha = 0.35f),
                shadowSpot = Color.Black.copy(alpha = 0.42f),
                isDark = true,
            )
        } else {
            baseGlass
        }
    }
    val animatedTint = animateTxColor(tint, "txGlassIconTint")
    val animatedAlpha = animateTxFloat(if (enabled) 1f else 0.38f, "txGlassIconAlpha")
    Box(
        modifier = modifier
            .size(44.dp)
            .alpha(animatedAlpha)
            .pressable(onClick = onClick, enabled = enabled, role = Role.Button, onClickLabel = contentDescription),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(discSize)
                .shadow(
                    elevation = if (glass.isDark) 6.dp else 4.dp,
                    shape = CircleShape,
                    ambientColor = glass.shadowAmbient,
                    spotColor = glass.shadowSpot,
                )
                .clip(CircleShape)
                .background(glass.fill)
                .border(0.6.dp, glass.border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
                tint = animatedTint,
            )
        }
    }
}

/**
 * Fades only the edges that have more content to scroll.
 * On normal pages, bottom fade expands over [LocalDockHeight] so lists dissolve under the floating dock.
 * Over artwork, uses an Offscreen DstIn alpha mask so blurred cover art shines cleanly behind fading text.
 */
@Composable
fun Modifier.softScrollEdges(
    state: ScrollableState,
    overArtwork: Boolean = false,
    edge: Dp = if (overArtwork) 28.dp else 18.dp,
    fadeColor: Color = MaterialTheme.colorScheme.background,
): Modifier {
    val surface = fadeColor
    val dock = if (overArtwork) 0.dp else LocalDockHeight.current
    val layer = if (overArtwork) {
        graphicsLayer {
            compositingStrategy = if (state.canScrollBackward || state.canScrollForward) {
                CompositingStrategy.Offscreen
            } else {
                CompositingStrategy.Auto
            }
        }
    } else {
        this
    }
    return layer.drawWithCache {
        val depth = minOf(edge.toPx(), size.height * 0.12f)
        val bottomDepth = depth + minOf(dock.toPx(), size.height * 0.24f)
        val bottomStart = (size.height - bottomDepth).coerceAtLeast(0f)
        val outer = if (overArtwork) Color.Transparent else surface
        val inner = if (overArtwork) Color.Black else surface.copy(alpha = 0f)
        val blend = if (overArtwork) BlendMode.DstIn else BlendMode.SrcOver
        val top = Brush.verticalGradient(listOf(outer, inner), endY = depth)
        val bottom = Brush.verticalGradient(listOf(inner, outer), startY = bottomStart, endY = size.height)
        onDrawWithContent {
            drawContent()
            if (depth > 0f && state.canScrollBackward) {
                drawRect(top, size = Size(size.width, depth), blendMode = blend)
            }
            if (depth > 0f && state.canScrollForward) {
                drawRect(bottom, topLeft = Offset(0f, bottomStart), size = Size(size.width, bottomDepth), blendMode = blend)
            }
        }
    }
}

/** Indented hairline divider aligned to text start rather than crossing thumbnails. */
@Composable
fun TxMediaHairlineDivider(
    startIndent: Dp = 0.dp,
    modifier: Modifier = Modifier,
    endIndent: Dp = TxLayout.PagePadding,
) {
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent, end = endIndent),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** Full-width quiet architectural section band (8dp pale-mist separator replacing grey card boxes). */
@Composable
fun TxSectionBand(
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(txSectionBandColor()),
    )
}

private val FloatingSheetMaxWidth = 480.dp
private val FloatingSheetShape = RoundedCornerShape(24.dp)
private val DialogCardShape = RoundedCornerShape(22.dp)
private val PopoverMenuShape = RoundedCornerShape(16.dp)
private val ModalSheetTopShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

@Composable
fun txPopoverSurfaceColor(): Color {
    val schemeDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when {
        schemeDark && LocalAppOledBlack.current -> Color(0xFF12141A)
        schemeDark -> Color(0xFF1A1D24)
        else -> Color.White
    }
}

@Composable
fun txSheetSurfaceColor(): Color {
    val schemeDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when {
        schemeDark && LocalAppOledBlack.current -> Color(0xFF0E1015)
        schemeDark -> Color(0xFF15171E)
        else -> Color.White
    }
}

val LocalTxFloatingSheetDismiss = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Floating v4.0 Liquid Glass inset bottom sheet:
 * 28dp rounded corners, 8dp side margins, 1px specular top highlight, zero drag handle clutter,
 * wrapped in [TxSheetWindow] + [TxSheetTextScale] so app text scale changes never tear down the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TxFloatingSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor: Color = txSheetSurfaceColor(),
    contentPadding: PaddingValues = PaddingValues(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 20.dp),
    verticalSpacing: Dp = 12.dp,
    scrollable: Boolean = false,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val dismissWithAnimation: () -> Unit = {
        scope.launch {
            runCatching { sheetState.hide() }
            onDismiss()
        }
    }
    TxSheetWindow {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            modifier = modifier,
            sheetState = sheetState,
            sheetMaxWidth = FloatingSheetMaxWidth,
            shape = RectangleShape,
            containerColor = Color.Transparent,
            contentColor = contentColorFor(containerColor),
            tonalElevation = 0.dp,
            scrimColor = Color.Black.copy(alpha = 0.34f),
            dragHandle = null,
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
            properties = ModalBottomSheetProperties(),
        ) {
            TxSheetTextScale {
                val scheme = MaterialTheme.colorScheme
                val isDark = scheme.surface.luminance() < 0.5f
                val topRim = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.94f)
                val borderStroke = BorderStroke(
                    0.5.dp,
                    if (isDark) Color.White.copy(alpha = 0.08f) else scheme.outlineVariant.copy(alpha = 0.55f),
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        )
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 10.dp),
                    shape = FloatingSheetShape,
                    color = containerColor,
                    contentColor = contentColorFor(containerColor),
                    tonalElevation = 0.dp,
                    shadowElevation = 16.dp,
                    border = borderStroke,
                ) {
                    CompositionLocalProvider(LocalTxFloatingSheetDismiss provides dismissWithAnimation) {
                        val scrollModifier = if (scrollable) {
                            val scrollState = rememberScrollState()
                            Modifier.softScrollEdges(scrollState, overArtwork = true, edge = 16.dp).verticalScroll(scrollState)
                        } else {
                            Modifier
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                .then(scrollModifier)
                                .padding(contentPadding),
                            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                        ) {
                            content(dismissWithAnimation)
                        }
                    }
                }
            }
        }
    }
}

/** Unified header for [TxFloatingSheet] with title, optional badge/subtitle, action, and close button. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TxFloatingSheetHeader(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    titleBadge: (@Composable () -> Unit)? = null,
    action: @Composable () -> Unit = {},
    onDismiss: (() -> Unit)? = LocalTxFloatingSheetDismiss.current,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (titleBadge != null) {
                    Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                        titleBadge()
                    }
                }
            }
            if (!supporting.isNullOrBlank()) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        action()
        if (onDismiss != null) {
            IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * Unified v4.0 floating glass dialog card: 28dp rounded neutral surface, hairline border,
 * 1px specular top rim, FlowRow action buttons, and app text scale preservation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TxAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.4f
    val resolvedContainer = if (LocalAppOledBlack.current) Color(0xFF12141A)
        else if (isDark) Color(0xFF1A1D24)
        else Color.White
    val topRim = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.94f)
    val borderStroke = BorderStroke(
        0.5.dp,
        if (isDark) Color.White.copy(alpha = 0.10f) else scheme.outlineVariant.copy(alpha = 0.72f),
    )

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = properties.dismissOnBackPress,
            dismissOnClickOutside = properties.dismissOnClickOutside,
            securePolicy = properties.securePolicy,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = properties.decorFitsSystemWindows,
        ),
    ) {
        TxSheetTextScale {
            Surface(
                modifier = modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(min = 280.dp, max = 380.dp)
                    .fillMaxWidth(),
                shape = DialogCardShape,
                color = resolvedContainer,
                contentColor = contentColorFor(resolvedContainer),
                tonalElevation = 0.dp,
                shadowElevation = 18.dp,
                border = borderStroke,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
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
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (icon != null) {
                        Box(
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            contentAlignment = Alignment.Center,
                        ) {
                            CompositionLocalProvider(LocalContentColor provides AlertDialogDefaults.iconContentColor) {
                                icon()
                            }
                        }
                    }
                    if (title != null) {
                        CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                            ProvideTextStyle(
                                MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.5.sp,
                                    lineHeight = 23.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.3).sp,
                                ),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(if (icon != null) Alignment.CenterHorizontally else Alignment.Start),
                                ) {
                                    title()
                                }
                            }
                        }
                    }
                    if (text != null) {
                        CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) {
                            ProvideTextStyle(
                                MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f, fill = false),
                                ) {
                                    text()
                                }
                            }
                        }
                    }
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        dismissButton?.invoke()
                        confirmButton()
                    }
                }
            }
        }
    }
}

/** Elevated crisp surface inside tonal floating sheets (pure white in light, stepped charcoal in dark). */
@Composable
fun txSheetRaisedSurfaceColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return when {
        LocalAppOledBlack.current -> Color(0xFF171A22)
        scheme.surface.luminance() < 0.5f -> Color(0xFF20232D)
        else -> Color(0xFFF5F6F8)
    }
}

/**
 * Pure Studio floating popover menu replacing raw stock Material DropdownMenu:
 * crisp 16dp porcelain/obsidian surface, 0.5dp optical hairline border, diffused elevation,
 * generous row rhythm, and clean checkmark states — zero boxy grey Android default menus.
 */
@Composable
fun TxDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 6.dp),
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val container = txPopoverSurfaceColor()
    val borderColor = if (isDark) Color.White.copy(alpha = 0.11f) else scheme.outlineVariant.copy(alpha = 0.85f)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = offset,
        properties = properties,
        shape = PopoverMenuShape,
        containerColor = container,
        tonalElevation = 0.dp,
        shadowElevation = if (isDark) 14.dp else 10.dp,
        border = BorderStroke(0.5.dp, borderColor),
        modifier = modifier.widthIn(min = 188.dp, max = 272.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            content = content,
        )
    }
}

/** Refined menu option row for [TxDropdownMenu] with subtle active wash, leading glyph, and crisp checkmark. */
@Composable
fun TxDropdownMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    supporting: String? = null,
    trailingText: String? = null,
    selected: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val fgColor = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.36f)
        destructive -> scheme.error
        selected -> scheme.primary
        else -> scheme.onSurface.copy(alpha = 0.90f)
    }
    val iconTint = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.30f)
        destructive -> scheme.error
        selected -> scheme.primary
        else -> scheme.onSurfaceVariant
    }
    val activeFill = if (selected) scheme.primary.copy(alpha = 0.075f) else Color.Transparent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(activeFill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 42.dp)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    letterSpacing = (-0.15).sp,
                ),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!supporting.isNullOrBlank()) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 12.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** Subtle inset hairline divider inside [TxDropdownMenu]. */
@Composable
fun TxDropdownDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f),
    )
}

/**
 * Unified Pure Studio full-width modal bottom sheet replacing raw stock Material ModalBottomSheet:
 * crisp pure porcelain/obsidian surface, 24dp top corners, delicate 36x3.5dp grabber,
 * 0.5dp top optical rim, and refined 36% scrim.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TxModalSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor: Color = txSheetSurfaceColor(),
    showDragHandle: Boolean = true,
    shouldDismissOnBackPress: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val grabberColor = if (isDark) Color.White.copy(alpha = 0.22f) else Color(0xFF121316).copy(alpha = 0.14f)
    TxSheetWindow {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            shape = ModalSheetTopShape,
            containerColor = containerColor,
            contentColor = contentColorFor(containerColor),
            tonalElevation = 0.dp,
            scrimColor = Color.Black.copy(alpha = if (isDark) 0.52f else 0.38f),
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = shouldDismissOnBackPress),
            dragHandle = if (showDragHandle) {
                {
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp, bottom = 8.dp)
                            .size(width = 38.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(grabberColor),
                    )
                }
            } else {
                null
            },
        ) {
            TxSheetTextScale {
                content()
            }
        }
    }
}

/** Subtle circular close button for sheets and floating popups. */
@Composable
fun TxSheetCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "关闭",
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val bg = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF1F2F5)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bg,
        contentColor = scheme.onSurfaceVariant,
        modifier = modifier.size(30.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = contentDescription,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Anchored flagship sheet header with optional leading artwork/badge, crisp title + subtitle,
 * and optional circular close button.
 */
@Composable
fun TxSheetHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.25).sp,
                ),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke(this)
        if (onClose != null) {
            TxSheetCloseButton(onClick = onClose)
        }
    }
}

/**
 * Soft-mist 16dp rounded container grouping related rows inside bottom sheets and popups,
 * giving clear visual hierarchy without heavy borders or flat spreadsheet-like dividers.
 */
@Composable
fun TxSheetGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val groupShape = RoundedCornerShape(16.dp)
    val groupBg = txSheetRaisedSurfaceColor()
    val groupBorder = if (isDark) {
        BorderStroke(0.5.dp, Color.White.copy(alpha = 0.06f))
    } else {
        null
    }
    Column(modifier = modifier.fillMaxWidth()) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.2.sp,
                ),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
            )
        }
        Surface(
            shape = groupShape,
            color = groupBg,
            contentColor = scheme.onSurface,
            border = groupBorder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content,
            )
        }
    }
}

/** Inset hairline divider for rows inside [TxSheetGroup]. */
@Composable
fun TxSheetDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 54.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent, end = 14.dp),
        thickness = 0.5.dp,
        color = if (isDark) Color.White.copy(alpha = 0.07f) else scheme.outlineVariant.copy(alpha = 0.80f),
    )
}

/**
 * Compact, sculptural action row inside [TxSheetGroup]: 30dp squircle icon well, crisp title,
 * optional subtitle, optional right status text / inline control, and subtle chevron.
 */
@Composable
fun TxSheetActionRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingText: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    showChevron: Boolean = trailing == null,
    selected: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val iconWellBg = when {
        destructive -> scheme.error.copy(alpha = if (isDark) 0.16f else 0.10f)
        selected -> scheme.primary.copy(alpha = if (isDark) 0.18f else 0.10f)
        isDark -> Color.White.copy(alpha = 0.07f)
        else -> Color.White
    }
    val iconTint = when {
        !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.36f)
        destructive -> scheme.error
        selected -> scheme.primary
        else -> scheme.onSurface.copy(alpha = 0.84f)
    }
    val titleColor = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.36f)
        destructive -> scheme.error
        selected -> scheme.primary
        else -> scheme.onSurface
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(iconWellBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.5.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    letterSpacing = (-0.15).sp,
                ),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        trailing?.invoke(this)
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(18.dp),
            )
        } else if (showChevron && enabled) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Full-width soft-tinted destructive action bar anchored cleanly at the bottom of a sheet. */
@Composable
fun TxSheetDestructiveButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = scheme.error.copy(alpha = if (isDark) 0.14f else 0.08f),
        contentColor = scheme.error,
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
            )
        }
    }
}

/**
 * Flagship checkmark selection row for sheets and pickers, replacing clunky Material RadioButtons.
 */
@Composable
fun TxOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (selected) scheme.primary.copy(alpha = 0.075f) else Color.Transparent
    val titleColor = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.36f)
        destructive -> scheme.error
        selected -> scheme.primary
        else -> scheme.onSurface
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (destructive) scheme.error else if (selected) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    letterSpacing = (-0.2).sp,
                ),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke(this)
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/**
 * Sleek Apple/Braun-inspired recessed studio segmented bar replacing Material SingleChoiceSegmentedButtonRow.
 */
@Composable
fun TxStudioSegmentedBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val trackColor = if (isDark) Color(0xFF20232C) else Color(0xFFF0F1F4)
    val activeSurface = if (isDark) Color(0xFF303440) else Color.White
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(trackColor)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .then(
                        if (selected) {
                            Modifier
                                .shadow(
                                    elevation = if (isDark) 2.dp else 1.5.dp,
                                    shape = RoundedCornerShape(8.5.dp),
                                    ambientColor = Color.Black.copy(alpha = 0.12f),
                                    spotColor = Color.Black.copy(alpha = 0.14f),
                                )
                                .clip(RoundedCornerShape(8.5.dp))
                                .background(activeSurface)
                        } else {
                            Modifier.clip(RoundedCornerShape(8.5.dp))
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        letterSpacing = (-0.1).sp,
                    ),
                    color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Refined, compact floating toast capsule replacing chunky stock Material3 Snackbar boxes.
 */
@Composable
fun TxSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier,
    ) { data: SnackbarData ->
        val isDark = LocalAppDarkTheme.current
        val bg = if (isDark) Color(0xFF242832) else Color(0xFF191B20)
        val border = Color.White.copy(alpha = if (isDark) 0.12f else 0.08f)
        Surface(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = bg,
            contentColor = Color(0xFFF4F5F7),
            border = BorderStroke(0.5.dp, border),
            shadowElevation = 10.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                    ),
                    color = Color(0xFFF4F5F7),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                data.visuals.actionLabel?.let { actionLabel ->
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(role = Role.Button) { data.performAction() }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

/**
 * Unified Swiss editorial secondary top bar (54dp height, statusBarsPadding, crisp 17.5sp title,
 * bare back arrow, optional trailing actions, and whisper-fine 0.5dp bottom hairline).
 */
@Composable
fun TxDetailTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.background,
    showDivider: Boolean = true,
    applyStatusBarsPadding: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(containerColor)
            .then(if (applyStatusBarsPadding) Modifier.statusBarsPadding() else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(start = if (onBack != null) 6.dp else 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                    ),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = scheme.outlineVariant.copy(alpha = 0.72f),
            )
        }
    }
}

/**
 * Continuous razor-clean pill progress bar replacing Material 3 LinearProgressIndicator
 * (zero disconnected M3 gap and zero trailing stop-dot).
 */
@Composable
fun TxProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    trackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
    height: Dp = 3.dp,
) {
    val fraction = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                val r = size.height / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(r, r),
                )
                if (fraction > 0f) {
                    val fillW = (size.width * fraction).coerceAtLeast(size.height)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset.Zero,
                        size = Size(fillW.coerceAtMost(size.width), size.height),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            },
    )
}

/**
 * Braun / Apple hardware-precision slider replacing clunky stock Material 3 vertical-bar Sliders:
 * sleek 4.5dp rounded track + crisp 20dp floating pure-white tactile thumb with soft diffused shadow.
 */
@Composable
fun TxStudioSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true,
    activeColor: Color = MaterialTheme.colorScheme.onSurface,
    trackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
) {
    val isDark = LocalAppDarkTheme.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)
    var widthPx by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val thumbSize = if (dragging) 22.dp else 19.dp
    val thumbPx = with(density) { thumbSize.toPx() }

    fun mapXToValue(x: Float): Float {
        if (widthPx <= 0f) return clamped
        val usable = (widthPx - thumbPx).coerceAtLeast(1f)
        val rawFrac = ((x - thumbPx / 2f) / usable).coerceIn(0f, 1f)
        val stepped = if (steps > 0) {
            val intervals = steps + 1
            (rawFrac * intervals).roundToInt().toFloat() / intervals.toFloat()
        } else {
            rawFrac
        }
        return (valueRange.start + stepped * span).coerceIn(valueRange.start, valueRange.endInclusive)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(valueRange, steps, widthPx) {
                            detectTapGestures { offset ->
                                onValueChange(mapXToValue(offset.x))
                                onValueChangeFinished?.invoke()
                            }
                        }
                        .pointerInput(valueRange, steps, widthPx) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    dragging = true
                                    onValueChange(mapXToValue(offset.x))
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    onValueChange(mapXToValue(change.position.x))
                                },
                                onDragEnd = {
                                    dragging = false
                                    onValueChangeFinished?.invoke()
                                },
                                onDragCancel = {
                                    dragging = false
                                    onValueChangeFinished?.invoke()
                                },
                            )
                        }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .height(4.5.dp)
                .drawBehind {
                    val y = size.height / 2f
                    val h = size.height
                    drawLine(
                        color = trackColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = h,
                        cap = StrokeCap.Round,
                    )
                    if (fraction > 0f) {
                        drawLine(
                            color = activeColor,
                            start = Offset(0f, y),
                            end = Offset(size.width * fraction, y),
                            strokeWidth = h,
                            cap = StrokeCap.Round,
                        )
                    }
                },
        )
        val travelPx = (widthPx - thumbPx).coerceAtLeast(0f)
        val offsetX = (travelPx * fraction).roundToInt()
        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX, 0) }
                .size(thumbSize)
                .shadow(
                    elevation = if (dragging) 5.dp else 3.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.18f),
                    spotColor = Color.Black.copy(alpha = 0.24f),
                )
                .clip(CircleShape)
                .background(if (isDark) Color(0xFFF4F5F7) else Color.White)
                .border(
                    width = 0.5.dp,
                    color = if (isDark) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.12f),
                    shape = CircleShape,
                ),
        )
    }
}

/**
 * Minimalist studio check circle replacing chunky stock Material square Checkbox.
 */
@Composable
fun TxCheckCircle(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val clickMod = if (onCheckedChange != null) {
        Modifier.clickable(enabled = enabled, role = Role.Checkbox) { onCheckedChange(!checked) }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(22.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(if (checked) scheme.onSurface else Color.Transparent)
            .then(
                if (!checked) {
                    Modifier.border(1.4.dp, scheme.onSurfaceVariant.copy(alpha = 0.45f), CircleShape)
                } else {
                    Modifier
                },
            )
            .then(clickMod),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = scheme.surface,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/**
 * Refined recessed porcelain/obsidian text input replacing jarring stock Material OutlinedTextField.
 */
@Composable
fun TxTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    label: String? = null,
    supportingText: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    enabled: Boolean = true,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val isDark = LocalAppDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val fillColor = when {
        LocalAppOledBlack.current -> Color(0xFF151820)
        isDark -> Color(0xFF1E212B)
        else -> Color(0xFFF3F4F6)
    }
    val borderColor = when {
        isError -> scheme.error
        focused -> scheme.onSurface.copy(alpha = 0.65f)
        else -> if (isDark) Color.White.copy(alpha = 0.08f) else scheme.outlineVariant.copy(alpha = 0.55f)
    }
    val borderWidth = if (focused || isError) 1.dp else 0.5.dp
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (isError) scheme.error else scheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (singleLine) 44.dp else 56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(fillColor)
                .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = if (singleLine) 10.dp else 12.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (value.isEmpty() && !placeholder.isNullOrBlank()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp),
                        color = scheme.onSurfaceVariant.copy(alpha = 0.68f),
                        maxLines = if (singleLine) 1 else maxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = singleLine,
                    minLines = minLines,
                    maxLines = maxLines,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.5.sp,
                        color = scheme.onSurface,
                    ),
                    cursorBrush = SolidColor(scheme.onSurface),
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    visualTransformation = visualTransformation,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused },
                )
            }
            trailing?.invoke(this)
        }
        if (!supportingText.isNullOrBlank()) {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                color = if (isError) scheme.error else scheme.onSurfaceVariant,
            )
        }
    }
}
