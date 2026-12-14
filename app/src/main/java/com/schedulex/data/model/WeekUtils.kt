package com.schedulex.data.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** 本周一（与系统时区无关的日期计算，避免跨夏令时少算一周）。 */
fun mondayOf(date: LocalDate): LocalDate =
    date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/**
 * 根据开学第一周周一计算某天是第几周。
 * 学期范围外返回 null，避免把假期误显示成第一周或最后一周。
 */
fun academicWeekForDate(
    anchorMonday: LocalDate,
    date: LocalDate,
    totalWeeks: Int
): Int? {
    if (totalWeeks < 1) return null
    val week = 1 + ChronoUnit.WEEKS.between(anchorMonday, mondayOf(date)).toInt()
    return week.takeIf { it in 1..totalWeeks }
}

/** 将时间戳锚点转换为本地日期。 */
fun anchorMondayOf(timestampMillis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()

/** 当前周；学期开始前和结束后返回 null。 */
fun calculateActualWeekOrNull(
    settings: ScheduleSettings,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
): Int? {
    if (settings.weekAnchorDate == 0L) {
        return settings.currentWeek.takeIf { it in 1..settings.totalWeeks }
    }
    return academicWeekForDate(
        anchorMonday = anchorMondayOf(settings.weekAnchorDate, zone),
        date = today,
        totalWeeks = settings.totalWeeks
    )
}

/**
 * 周次输入框的展示值：连续周次压缩成区间，非连续周次必须完整保留。
 * 例如 [1,3,5,7,9,11] 不能显示成 "1-11"。
 */
fun formatWeeksForEditing(weeks: List<Int>): String {
    val sorted = weeks.distinct().sorted()
    if (sorted.isEmpty()) return ""
    val isContiguous = sorted.last() - sorted.first() + 1 == sorted.size
    return if (isContiguous) "${sorted.first()}-${sorted.last()}" else sorted.joinToString(",")
}

/** 周次列表的展示文本；非连续周次不使用首末周概括。 */
fun formatWeeksForDisplay(weeks: List<Int>, suffix: String = "周"): String {
    val sorted = weeks.distinct().sorted()
    if (sorted.isEmpty()) return ""
    return if (sorted.last() - sorted.first() + 1 == sorted.size) {
        "${sorted.first()}-${sorted.last()}$suffix"
    } else {
        sorted.joinToString(",") + suffix
    }
}
