package io.github.hh12356.hamenda.util

import io.github.hh12356.hamenda.data.AppSettings
import io.github.hh12356.hamenda.data.CourseBlock
import io.github.hh12356.hamenda.data.SCHOOL_PERIODS
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private val DAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

fun dayName(iso: Int): String = DAY_NAMES[(iso - 1).coerceIn(0, 6)]

fun minuteLabel(min: Int): String = "%d:%02d".format(min / 60, min % 60)

fun snap15(min: Int): Int = ((min + 7) / 15) * 15

fun daysOf(settings: AppSettings): List<Int> =
    if (settings.fiveDayMode) listOf(1, 2, 3, 4, 5)
    else if (settings.weekStartMonday) listOf(1, 2, 3, 4, 5, 6, 7)
    else listOf(7, 1, 2, 3, 4, 5, 6)

fun startOfWeek(date: LocalDate, mondayStart: Boolean): LocalDate {
    val day = date.dayOfWeek.value
    return if (mondayStart) date.minusDays((day - 1).toLong())
    else date.minusDays((day % 7).toLong())
}

private fun firstWeekStart(settings: AppSettings, today: LocalDate = LocalDate.now()): LocalDate {
    val anchor = if (settings.semesterStart.isNotBlank()) {
        runCatching { LocalDate.parse(settings.semesterStart) }.getOrNull()
    } else null
    if (anchor == null) return startOfWeek(today, settings.weekStartMonday)
    // 开学日期常选第一周周日（报到日）或周一（上课日），都归到同一教学周，避免切周起始日时整学期周次错位。
    val sunday = startOfWeek(anchor, mondayStart = false)
    return if (settings.weekStartMonday) sunday.plusDays(1) else sunday
}

fun weekStartDate(settings: AppSettings, week: Int, today: LocalDate = LocalDate.now()): LocalDate =
    firstWeekStart(settings, today).plusDays(7L * (week - 1))

fun dateFor(settings: AppSettings, week: Int, iso: Int, today: LocalDate = LocalDate.now()): LocalDate {
    val startIso = if (settings.weekStartMonday) 1 else 7
    val offset = (iso - startIso + 7) % 7
    return weekStartDate(settings, week, today).plusDays(offset.toLong())
}

fun currentWeek(settings: AppSettings, today: LocalDate = LocalDate.now()): Int {
    if (settings.semesterStart.isBlank()) return 1
    if (runCatching { LocalDate.parse(settings.semesterStart) }.isFailure) return 1
    val start = firstWeekStart(settings, today)
    val days = ChronoUnit.DAYS.between(start, today)
    return maxOf(1L, Math.floorDiv(days, 7L) + 1L).toInt()
}

fun weekRangeLabel(block: CourseBlock): String {
    val active = block.activeWeeks()
    if (active.isEmpty()) return "无周次"
    if (active.size == 1) return "第 ${active.first()} 周"
    val ranges = mutableListOf<IntRange>()
    var segStart = active.first()
    var prev = segStart
    for (i in 1 until active.size) {
        val w = active[i]
        if (w == prev + 1) {
            prev = w
        } else {
            ranges += segStart..prev
            segStart = w
            prev = w
        }
    }
    ranges += segStart..prev
    val body = ranges.joinToString("、") { r ->
        if (r.first == r.last) "${r.first}" else "${r.first}–${r.last}"
    }
    return "$body 周"
}

fun periodsInRange(startMin: Int, endMin: Int): List<Int> =
    SCHOOL_PERIODS.filter { it.startMin >= startMin && it.endMin <= endMin }.map { it.index }

fun parseTime(text: String): Int? {
    val parts = text.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
}
