package com.tingxia.app.ui.stats

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingxia.app.R
import com.tingxia.app.data.db.BookListening
import com.tingxia.app.data.db.DailyListening
import com.tingxia.app.data.repo.ListeningStats
import com.tingxia.app.data.repo.StatsRepository
import com.tingxia.app.ui.components.BookCover
import com.tingxia.app.ui.components.EmptyState
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.designsystem.LocalDockHeight
import com.tingxia.app.ui.designsystem.TxProgressBar
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.rememberBottomBarClearance
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_AUDIO
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.groupedPageBackground
import java.util.Calendar
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.EmojiEvents

/**
 * Pure Studio Light ("听匣 · 纯境") Zero-Box Open Architectural Listening Report ("收听报告"):
 * pure canvas with bold tabular editorial numerals, 8dp pale-mist section bands,
 * monochrome 0-baseline stacked 7-day chart, and crisp 1:1 top works.
 */
@Composable
fun StatsScreen(
    onOpenSettings: () -> Unit = {},
    onOpenBook: (Long) -> Unit = {},
    lockedFilter: Int? = null,
    onBack: (() -> Unit)? = null,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var userFilter by rememberSaveable { mutableIntStateOf(lockedFilter ?: 0) }
    val filter = lockedFilter ?: userFilter
    val titleText = when (lockedFilter) {
        1 -> "听书统计"
        2 -> "听歌统计"
        else -> "收听报告"
    }
    val pageBg = groupedPageBackground()
    val scheme = MaterialTheme.colorScheme

    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(pageBg)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(start = if (onBack != null) 4.dp else 20.dp, end = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                                tint = scheme.onBackground,
                            )
                        }
                    }
                    Text(
                        text = titleText,
                        fontSize = if (onBack != null) 17.sp else 24.sp,
                        fontWeight = if (onBack != null) FontWeight.SemiBold else FontWeight.Bold,
                        color = scheme.onBackground,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (lockedFilter == null) {
                        BareTypographicScopeTabs(
                            labels = listOf("全部", "听书", "音乐"),
                            selectedIndex = filter,
                            onSelect = { userFilter = it },
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant)
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            when (val current = state) {
                StatsUiState.Loading -> StatsLoadingSkeleton()
                StatsUiState.Error -> {
                    Box(modifier = Modifier.padding(20.dp)) {
                        EmptyState(
                            icon = Icons.Outlined.EmojiEvents,
                            title = "暂时无法读取收听记录",
                            action = {
                                TextButton(onClick = viewModel::refresh) { Text("重试") }
                            },
                        )
                    }
                }
                is StatsUiState.Ready -> {
                    val report = current.report
                    val totals = when (filter) {
                        1 -> report.bookTotals
                        2 -> report.music
                        else -> report.all
                    }
                    if (totals.totalListenedMs == 0L) {
                        Box(modifier = Modifier.padding(20.dp)) {
                            EmptyState(
                                icon = Icons.Outlined.EmojiEvents,
                                title = when (filter) {
                                    1 -> "还没有听书记录"
                                    2 -> "还没有音乐收听记录"
                                    else -> stringResource(R.string.stats_empty_title)
                                },
                                body = "开始收听后，这里会显示实际收听时长。",
                            )
                        }
                    } else {
                        val activeDays = totals.daily.count { it.listenedMs > 0L }

                        // ── Section 1: Open Editorial Hero & 3-Column Metrics ────────
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp),
                        ) {
                            EditorialHeroTotal(
                                label = when (filter) {
                                    1 -> "累计听书时长"
                                    2 -> "累计听歌时长"
                                    else -> "累计收听时长"
                                },
                                durationMs = totals.totalListenedMs,
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 16.dp),
                                thickness = 0.5.dp,
                                color = scheme.outlineVariant,
                            )

                            StatsThreeColumnStrip(
                                weekMs = totals.weekListenedMs,
                                todayMs = totals.todayListenedMs,
                                activeDays = activeDays,
                            )

                            if (filter == 0) {
                                ListeningMixStrip(
                                    booksMs = report.bookTotals.totalListenedMs,
                                    musicMs = report.music.totalListenedMs,
                                )
                            } else if (filter == 1 && report.books.totalBooks > 0) {
                                BooksCompletionStrip(report.books)
                            } else if (filter == 2 && activeDays > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 14.dp),
                                    thickness = 0.5.dp,
                                    color = scheme.outlineVariant,
                                )
                                val avgMs = totals.weekListenedMs / activeDays
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "活跃日均收听",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = formatDuration(avgMs),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                    )
                                }
                            }
                        }

                        TxSectionBand()

                        // ── Section 2: Architectural 0-Baseline 7-Day Chart ──────────
                        WeekChart(
                            daily = totals.daily,
                            bookDaily = if (filter == 0) report.books.daily else null,
                            musicDaily = if (filter == 0) report.music.daily else null,
                            today = report.todayStartMs,
                        )

                        if (filter != 2 && report.books.topBooks.isNotEmpty()) {
                            TxSectionBand()
                            // ── Section 3: Top Works with 1:1 Audio Covers ───────────
                            TopBooksSection(
                                topBooks = report.books.topBooks,
                                totalMs = report.books.totalListenedMs,
                                onOpenBook = onOpenBook,
                            )
                        }

                        Text(
                            text = "按实际收听时间记录，暂停与缓冲不计入。",
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                        )
                    }
                }
            }
            val dock = LocalDockHeight.current
            val bottomSpace = if (onBack == null) rememberBottomBarClearance(16.dp) else 16.dp
            Spacer(
                Modifier
                    .then(if (onBack != null && dock == 0.dp) Modifier.navigationBarsPadding() else Modifier)
                    .height(bottomSpace),
            )
        }
    }
}

@Composable
private fun BareTypographicScopeTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) scheme.onBackground else scheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    )
                    .padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun EditorialHeroTotal(
    label: String,
    durationMs: Long,
) {
    val scheme = MaterialTheme.colorScheme
    val parts = remember(durationMs) { formatStatsDurationParts(durationMs) }
    val unitLabel = stringResource(
        when (parts.unit) {
            StatDurationUnit.HOURS -> R.string.stats_hours_unit
            StatDurationUnit.MINUTES -> R.string.minutes
        },
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurfaceVariant,
        )
        Text(
            text = buildAnnotatedString {
                append(parts.number)
                withStyle(
                    SpanStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurfaceVariant,
                    ),
                ) {
                    append(" ")
                    append(unitLabel)
                }
            },
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 36.sp,
                lineHeight = 42.sp,
                letterSpacing = (-0.8).sp,
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
        )
    }
}

@Composable
private fun StatsThreeColumnStrip(
    weekMs: Long,
    todayMs: Long,
    activeDays: Int,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val layout = resolveStatsOverviewLayout(
            availableWidthDp = maxWidth.value,
            fontScale = density.fontScale,
        )
        if (layout == StatsOverviewLayout.SINGLE_COLUMN) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCell(
                    label = stringResource(R.string.stats_week),
                    durationMs = weekMs,
                )
                MetricCell(
                    label = stringResource(R.string.stats_today),
                    durationMs = todayMs,
                )
                MetricCountCell(
                    label = "本周活跃",
                    number = "$activeDays",
                    unit = "天",
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetricCell(
                    label = stringResource(R.string.stats_week),
                    durationMs = weekMs,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(30.dp)
                        .background(scheme.outlineVariant),
                )
                MetricCell(
                    label = stringResource(R.string.stats_today),
                    durationMs = todayMs,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp),
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(30.dp)
                        .background(scheme.outlineVariant),
                )
                MetricCountCell(
                    label = "本周活跃",
                    number = "$activeDays",
                    unit = "天",
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    val parts = remember(durationMs) { formatStatsDurationParts(durationMs) }
    val unitLabel = stringResource(
        when (parts.unit) {
            StatDurationUnit.HOURS -> R.string.stats_hours_unit
            StatDurationUnit.MINUTES -> R.string.minutes
        },
    )
    MetricCountCell(
        label = label,
        number = parts.number,
        unit = unitLabel,
        modifier = modifier,
    )
}

@Composable
private fun MetricCountCell(
    label: String,
    number: String,
    unit: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = buildAnnotatedString {
                append(number)
                withStyle(
                    SpanStyle(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = scheme.onSurfaceVariant,
                    ),
                ) {
                    append(" ")
                    append(unit)
                }
            },
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 18.sp,
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun BooksCompletionStrip(s: ListeningStats) {
    val scheme = MaterialTheme.colorScheme
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 14.dp),
        thickness = 0.5.dp,
        color = scheme.outlineVariant,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.stats_books_completed, s.completedBooks, s.totalBooks),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "${(s.completedBooks * 100 / s.totalBooks)}%",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = scheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
    }
    Spacer(Modifier.height(7.dp))
    TxProgressBar(
        progress = (s.completedBooks.toFloat() / s.totalBooks.toFloat()).coerceIn(0f, 1f),
        color = scheme.primary,
        trackColor = scheme.outlineVariant,
        height = 3.dp,
    )
}

@Composable
private fun StatsLoadingSkeleton() {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.surfaceContainerLow),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.surfaceContainerLow),
        )
    }
}

@Composable
private fun ListeningMixStrip(
    booksMs: Long,
    musicMs: Long,
) {
    val scheme = MaterialTheme.colorScheme
    val total = (booksMs + musicMs).coerceAtLeast(1L)
    val booksPct = ((booksMs.toFloat() / total.toFloat()).coerceIn(0f, 1f) * 100f).toInt()
    val musicPct = (100 - booksPct).coerceAtLeast(0)
    val booksColor = scheme.primary
    val musicColor = scheme.onSurface.copy(alpha = 0.28f)

    HorizontalDivider(
        modifier = Modifier.padding(vertical = 14.dp),
        thickness = 0.5.dp,
        color = scheme.outlineVariant,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(booksColor),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "听书 $booksPct%",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(musicColor),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "音乐 $musicPct%",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = "内容结构",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
        )
    }
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.5.dp)
            .clip(CircleShape)
            .background(scheme.outlineVariant),
        horizontalArrangement = Arrangement.spacedBy(if (booksMs > 0L && musicMs > 0L) 2.dp else 0.dp),
    ) {
        if (booksMs > 0L) {
            Box(
                modifier = Modifier
                    .weight(booksMs.toFloat().coerceAtLeast(1f))
                    .fillMaxSize()
                    .background(booksColor),
            )
        }
        if (musicMs > 0L) {
            Box(
                modifier = Modifier
                    .weight(musicMs.toFloat().coerceAtLeast(1f))
                    .fillMaxSize()
                    .background(musicColor),
            )
        }
    }
}

@Composable
private fun WeekChart(
    daily: List<DailyListening>,
    bookDaily: List<DailyListening>?,
    musicDaily: List<DailyListening>?,
    today: Long,
) {
    val scheme = MaterialTheme.colorScheme
    val byDay = daily.associateBy { it.dayStartMs }
    val bookByDay = bookDaily?.associateBy { it.dayStartMs }
    val musicByDay = musicDaily?.associateBy { it.dayStartMs }
    val days = (6 downTo 0).map { StatsRepository.shiftDay(today, -it) }
    val maxMs = (daily.maxOfOrNull { it.listenedMs } ?: 1L).coerceAtLeast(1L)
    val initialSelected = remember(daily, today) {
        if ((byDay[today]?.listenedMs ?: 0L) > 0L) {
            today
        } else {
            days.lastOrNull { (byDay[it]?.listenedMs ?: 0L) > 0L } ?: today
        }
    }
    var animationTriggered by remember { mutableStateOf(false) }
    var selectedDay by remember(initialSelected) { mutableStateOf(initialSelected) }
    LaunchedEffect(Unit) {
        animationTriggered = true
    }

    val selectedMs = byDay[selectedDay]?.listenedMs ?: 0L
    val selectedBookMs = bookByDay?.get(selectedDay)?.listenedMs ?: 0L
    val selectedMusicMs = musicByDay?.get(selectedDay)?.listenedMs ?: 0L
    val selectedDayTitle = formatChineseWeekday(selectedDay, today)
    val guideColor = scheme.outlineVariant
    val primaryBarColor = scheme.primary
    val secondaryBarColor = scheme.onSurface.copy(alpha = 0.26f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.stats_last_7_days),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Text(
                text = if (selectedMs > 0L) "$selectedDayTitle · ${formatDuration(selectedMs)}" else "$selectedDayTitle · 无记录",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = if (selectedMs > 0L) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selectedMs > 0L) scheme.onSurface else scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val barTopY = 20.dp.toPx()
                    val barBottomY = barTopY + 96.dp.toPx()
                    val midY = (barTopY + barBottomY) / 2f
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    drawLine(
                        color = guideColor.copy(alpha = 0.7f),
                        start = Offset(0f, barTopY),
                        end = Offset(size.width, barTopY),
                        strokeWidth = 0.5.dp.toPx(),
                        pathEffect = dash,
                    )
                    drawLine(
                        color = guideColor.copy(alpha = 0.7f),
                        start = Offset(0f, midY),
                        end = Offset(size.width, midY),
                        strokeWidth = 0.5.dp.toPx(),
                        pathEffect = dash,
                    )
                    drawLine(
                        color = guideColor,
                        start = Offset(0f, barBottomY),
                        end = Offset(size.width, barBottomY),
                        strokeWidth = 0.75.dp.toPx(),
                    )
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                days.forEach { day ->
                    val ms = byDay[day]?.listenedMs ?: 0L
                    val fraction = (ms.toFloat() / maxMs).coerceIn(0f, 1f)
                    val isSelected = day == selectedDay
                    val animatedFraction by animateFloatAsState(
                        targetValue = if (animationTriggered) fraction else 0f,
                        animationSpec = tween(540, easing = FastOutSlowInEasing),
                        label = "statBarGrowth",
                    )
                    val dayBookMs = bookByDay?.get(day)?.listenedMs ?: 0L
                    val dayMusicMs = musicByDay?.get(day)?.listenedMs ?: 0L
                    val hasStack = bookByDay != null && musicByDay != null && dayBookMs > 0L && dayMusicMs > 0L

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { selectedDay = day },
                            ),
                    ) {
                        Box(
                            modifier = Modifier.height(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = formatCompactChartDuration(ms),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.78f),
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height(96.dp),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            if (ms > 0L && animatedFraction > 0.005f) {
                                val totalHeight = (96.dp * animatedFraction).coerceAtLeast(6.dp)
                                val activeAlpha = if (isSelected) 1f else 0.42f
                                if (hasStack) {
                                    val musicRatio = (dayMusicMs.toFloat() / ms.toFloat()).coerceIn(0.12f, 0.88f)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(totalHeight)
                                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
                                        verticalArrangement = Arrangement.Bottom,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(musicRatio)
                                                .background(secondaryBarColor.copy(alpha = if (isSelected) 0.42f else 0.22f)),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f - musicRatio)
                                                .background(primaryBarColor.copy(alpha = activeAlpha)),
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(totalHeight)
                                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                            .background(primaryBarColor.copy(alpha = activeAlpha)),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = formatChineseWeekday(day, today),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) scheme.onSurface else scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        if (bookByDay != null && musicByDay != null && selectedMs > 0L) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "听书 ${formatDuration(selectedBookMs)} · 音乐 ${formatDuration(selectedMusicMs)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatChineseWeekday(dayStartMs: Long, todayStartMs: Long): String {
    if (dayStartMs == todayStartMs) return "今日"
    val cal = Calendar.getInstance().apply { timeInMillis = dayStartMs }
    return when (cal.get(Calendar.DAY_OF_WEEK)) {
        Calendar.SUNDAY -> "周日"
        Calendar.MONDAY -> "周一"
        Calendar.TUESDAY -> "周二"
        Calendar.WEDNESDAY -> "周三"
        Calendar.THURSDAY -> "周四"
        Calendar.FRIDAY -> "周五"
        else -> "周六"
    }
}

internal enum class StatsOverviewLayout {
    THREE_COLUMNS,
    HERO_PLUS_TWO,
    SINGLE_COLUMN,
}

internal fun resolveStatsOverviewLayout(
    availableWidthDp: Float,
    fontScale: Float,
): StatsOverviewLayout {
    val effectiveWidthDp = availableWidthDp / fontScale.coerceAtLeast(1f)
    return when {
        effectiveWidthDp >= 268f -> StatsOverviewLayout.THREE_COLUMNS
        effectiveWidthDp >= 190f -> StatsOverviewLayout.HERO_PLUS_TWO
        else -> StatsOverviewLayout.SINGLE_COLUMN
    }
}

internal enum class StatDurationUnit {
    MINUTES,
    HOURS,
}

internal data class CompactStatDuration(
    val number: String,
    val unit: StatDurationUnit,
)

internal fun formatStatsDurationParts(ms: Long): CompactStatDuration {
    if (ms <= 0L) return CompactStatDuration("0", StatDurationUnit.MINUTES)
    if (ms < 60_000L) return CompactStatDuration("<1", StatDurationUnit.MINUTES)
    if (ms < 3_600_000L) return CompactStatDuration((ms / 60_000L).toString(), StatDurationUnit.MINUTES)
    if (ms >= 360_000_000L) {
        return CompactStatDuration((ms / 3_600_000L).toString(), StatDurationUnit.HOURS)
    }
    val tenths = (ms * 10L) / 3_600_000L
    val number = if (tenths % 10L == 0L) {
        (tenths / 10L).toString()
    } else {
        "${tenths / 10L}.${tenths % 10L}"
    }
    return CompactStatDuration(number, StatDurationUnit.HOURS)
}

internal fun formatCompactChartDuration(ms: Long): String {
    if (ms <= 0L) return ""
    if (ms < 60_000L) return "<1m"
    if (ms < 3_600_000L) return "${ms / 60_000L}m"
    if (ms >= 360_000_000L) return "${ms / 3_600_000L}h"
    val tenths = (ms * 10L) / 3_600_000L
    return if (tenths % 10L == 0L) "${tenths / 10L}h" else "${tenths / 10L}.${tenths % 10L}h"
}

@Composable
private fun TopBooksSection(
    topBooks: List<BookListening>,
    totalMs: Long,
    onOpenBook: (Long) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val maxBookMs = (topBooks.maxOfOrNull { it.listenedMs } ?: totalMs).coerceAtLeast(1L)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Text(
            text = stringResource(R.string.stats_top_books),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        topBooks.forEachIndexed { index, book ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 80.dp),
                    thickness = 0.5.dp,
                    color = scheme.outlineVariant,
                )
            }
            val fraction = (book.listenedMs.toFloat() / maxBookMs.toFloat()).coerceIn(0f, 1f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenBook(book.bookId) }
                    .padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = (index + 1).toString().padStart(2, '0'),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Medium,
                    color = if (index == 0) scheme.onSurface else scheme.onSurfaceVariant,
                    modifier = Modifier.width(24.dp),
                )
                BookCover(
                    title = book.title,
                    coverPath = book.coverPath,
                    size = 44.dp,
                    ratio = COVER_RATIO_AUDIO,
                    corner = CoverCorner.Grid,
                    framed = true,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = BookType.title,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    TxProgressBar(
                        progress = fraction,
                        color = scheme.primary,
                        trackColor = scheme.outlineVariant,
                        height = 2.5.dp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = formatDuration(book.listenedMs),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
