package com.tingxia.app.data.repo

import com.tingxia.app.data.db.DailyListening

data class ListeningTotals(
    val totalListenedMs: Long,
    val weekListenedMs: Long,
    val todayListenedMs: Long,
    val daily: List<DailyListening>,
)

data class ListeningReport(val todayStartMs: Long, val books: ListeningStats, val music: ListeningTotals) {
    val bookTotals get() = ListeningTotals(books.totalListenedMs, books.weekListenedMs, books.todayListenedMs, books.daily)
    val all get() = ListeningTotals(
        books.totalListenedMs + music.totalListenedMs,
        books.weekListenedMs + music.weekListenedMs,
        books.todayListenedMs + music.todayListenedMs,
        (books.daily + music.daily).groupBy { it.dayStartMs }
            .map { (day, rows) -> DailyListening(day, rows.sumOf { it.listenedMs }) }.sortedBy { it.dayStartMs },
    )
}

internal fun listeningTotals(totalMs: Long, daily: List<DailyListening>, today: Long): ListeningTotals {
    val week = daily.filter { it.dayStartMs in StatsRepository.shiftDay(today, -6)..today }
    return ListeningTotals(totalMs, week.sumOf { it.listenedMs },
        week.filter { it.dayStartMs == today }.sumOf { it.listenedMs }, week)
}
