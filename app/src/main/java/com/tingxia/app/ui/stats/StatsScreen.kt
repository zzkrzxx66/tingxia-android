package com.tingxia.app.ui.stats

import com.tingxia.app.ui.components.AppIcons

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Surface
import com.tingxia.app.ui.components.TxChip
import java.util.Calendar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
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
import com.tingxia.app.ui.components.SectionCard
import com.tingxia.app.ui.components.formatDuration
import com.tingxia.app.ui.theme.BookType
import com.tingxia.app.ui.theme.COVER_RATIO_PORTRAIT
import com.tingxia.app.ui.theme.CoverCorner
import com.tingxia.app.ui.theme.rememberCoverAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    onOpenSettings: () -> Unit = {},
    onOpenBook: (Long) -> Unit = {},
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(horizontal = 8.dp),
                title = { Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(AppIcons.Settings, stringResource(R.string.settings), Modifier.size(22.dp))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    listOf("全部", "听书", "音乐").forEachIndexed { index, label ->
                        TxChip(
                            label = label,
                            selected = filter == index,
                            onClick = { filter = index },
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
            when (val current = state) {
                StatsUiState.Loading -> StatsLoadingSkeleton()
                StatsUiState.Error -> {
                    EmptyState(
                        icon = Icons.Default.EmojiEvents,
                        title = "暂时无法读取收听记录",
                        action = {
                            androidx.compose.material3.TextButton(onClick = viewModel::refresh) { Text("重试") }
                        },
                    )
                }
                is StatsUiState.Ready -> {
                    val report = current.report
                    val totals = when (filter) { 1 -> report.bookTotals; 2 -> report.music; else -> report.all }
                    if (totals.totalListenedMs == 0L) {
                        EmptyState(
                            icon = Icons.Default.EmojiEvents,
                            title = when (filter) {
                                1 -> "还没有听书记录"
                                2 -> "还没有音乐收听记录"
                                else -> stringResource(R.string.stats_empty_title)
                            },
                            body = "开始收听后，这里会显示实际收听时长。",
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                                if (filter == 1) {
                                    OverviewRow(report.books)
                                } else {
                                    StatsMetricsGrid(
                                        totalMs = totals.totalListenedMs,
                                        weekMs = totals.weekListenedMs,
                                        todayMs = totals.todayListenedMs,
                                    )
                                }
                            }
                        }
                        WeekChart(totals.daily, report.todayStartMs)
                        if (filter != 2 && report.books.topBooks.isNotEmpty()) {
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            TopBooksSection(report.books.topBooks, report.books.totalListenedMs, onOpenBook)
                        }
                        Text(
                            "按实际收听时间记录，暂停与缓冲不计入。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StatsLoadingSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        )
    }
}

@Composable
private fun OverviewRow(s: ListeningStats) {
    Column(modifier = Modifier.fillMaxWidth()) {
        StatsMetricsGrid(
            totalMs = s.totalListenedMs,
            weekMs = s.weekListenedMs,
            todayMs = s.todayListenedMs,
        )
        if (s.totalBooks > 0) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.stats_books_completed, s.completedBooks, s.totalBooks),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${(s.completedBooks * 100 / s.totalBooks)}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(7.dp))
            LinearProgressIndicator(
                progress = { (s.completedBooks.toFloat() / s.totalBooks.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun StatsMetricsGrid(
    totalMs: Long,
    weekMs: Long,
    todayMs: Long,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val layout = resolveStatsOverviewLayout(
            availableWidthDp = maxWidth.value,
            fontScale = density.fontScale,
        )
        when (layout) {
            StatsOverviewLayout.SINGLE_COLUMN -> {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatItem(
                        modifier = Modifier.fillMaxWidth(),
                        durationMs = totalMs,
                        label = stringResource(R.string.stats_total),
                        highlight = true,
                        allowWrap = true,
                    )
                    StatItem(
                        modifier = Modifier.fillMaxWidth(),
                        durationMs = weekMs,
                        label = stringResource(R.string.stats_week),
                        allowWrap = true,
                    )
                    StatItem(
                        modifier = Modifier.fillMaxWidth(),
                        durationMs = todayMs,
                        label = stringResource(R.string.stats_today),
                        allowWrap = true,
                    )
                }
            }
            StatsOverviewLayout.HERO_PLUS_TWO -> {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatItem(
                        modifier = Modifier.fillMaxWidth(),
                        durationMs = totalMs,
                        label = stringResource(R.string.stats_total),
                        highlight = true,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StatItem(
                            modifier = Modifier.weight(1f),
                            durationMs = weekMs,
                            label = stringResource(R.string.stats_week),
                        )
                        StatItem(
                            modifier = Modifier.weight(1f),
                            durationMs = todayMs,
                            label = stringResource(R.string.stats_today),
                        )
                    }
                }
            }
            StatsOverviewLayout.THREE_COLUMNS -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StatItem(
                        modifier = Modifier.weight(1f),
                        durationMs = totalMs,
                        label = stringResource(R.string.stats_total),
                        highlight = true,
                    )
                    StatItem(
                        modifier = Modifier.weight(1f),
                        durationMs = weekMs,
                        label = stringResource(R.string.stats_week),
                    )
                    StatItem(
                        modifier = Modifier.weight(1f),
                        durationMs = todayMs,
                        label = stringResource(R.string.stats_today),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatItem(
    durationMs: Long,
    label: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    allowWrap: Boolean = false,
) {
    val parts = remember(durationMs) { formatStatsDurationParts(durationMs) }
    val unitLabel = stringResource(
        when (parts.unit) {
            StatDurationUnit.HOURS -> R.string.stats_hours_unit
            StatDurationUnit.MINUTES -> R.string.minutes
        },
    )
    val valueColor = MaterialTheme.colorScheme.onSurface
    Column(modifier = modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (allowWrap) 2 else 1,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = buildAnnotatedString {
                append(parts.number)
                withStyle(
                    SpanStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    append(" ")
                    append(unitLabel)
                }
            },
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = if (highlight) 28.sp else 23.sp,
                lineHeight = if (highlight) 34.sp else 30.sp,
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = if (allowWrap) 2 else 1,
        )
    }
}

@Composable
private fun WeekChart(daily: List<DailyListening>, today: Long) {
    val byDay = daily.associateBy { it.dayStartMs }
    val days = (6 downTo 0).map { StatsRepository.shiftDay(today, -it) }
    val maxMs = (daily.maxOfOrNull { it.listenedMs } ?: 1L).coerceAtLeast(1L)
    var animationTriggered by remember { mutableStateOf(false) }
    var selectedDay by remember(today) { mutableStateOf(today) }
    LaunchedEffect(Unit) {
        animationTriggered = true
    }
    val selectedMs = byDay[selectedDay]?.listenedMs ?: 0L
    val selectedDayTitle = formatChineseWeekday(selectedDay, today)

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.stats_last_7_days),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (selectedMs > 0L) "$selectedDayTitle · ${formatDuration(selectedMs)}" else "$selectedDayTitle · 无记录",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                days.forEach { day ->
                    val ms = byDay[day]?.listenedMs ?: 0L
                    val fraction = (ms.toFloat() / maxMs).coerceIn(0f, 1f)
                    val isToday = day == today
                    val isSelected = day == selectedDay
                    val animatedFraction by animateFloatAsState(
                        targetValue = if (animationTriggered) fraction else 0f,
                        animationSpec = tween(600, easing = FastOutSlowInEasing),
                        label = "statBarGrowth",
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedDay = day }
                            .padding(vertical = 2.dp),
                    ) {
                        Text(
                            formatCompactChartDuration(ms),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .width(18.dp)
                                .height(92.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            if (animatedFraction > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height((92.dp * animatedFraction).coerceAtLeast(if (ms > 0) 6.dp else 0.dp))
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            when {
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.60f)
                                                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
                                            },
                                        ),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            formatChineseWeekday(day, today),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                        )
                    }
                }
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
    val maxBookMs = (topBooks.maxOfOrNull { it.listenedMs } ?: totalMs).coerceAtLeast(1L)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.stats_top_books),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Column {
            topBooks.forEachIndexed { index, book ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 74.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                val fraction = (book.listenedMs.toFloat() / maxBookMs.toFloat()).coerceIn(0f, 1f)
                val accent = rememberCoverAccent(book.coverPath)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenBook(book.bookId) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = if (index == 0) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (index == 0) {
                            accent
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.width(22.dp),
                    )
                    BookCover(
                        title = book.title,
                        coverPath = book.coverPath,
                        size = 40.dp,
                        ratio = COVER_RATIO_PORTRAIT,
                        corner = CoverCorner.Mini,
                        framed = true,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            book.title,
                            style = BookType.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = accent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = StrokeCap.Round,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        formatDuration(book.listenedMs),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
