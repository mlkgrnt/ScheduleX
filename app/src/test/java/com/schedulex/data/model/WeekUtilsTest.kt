package com.schedulex.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WeekUtilsTest {

    @Test
    fun academicWeek_handlesDstWithoutLosingWeek() {
        // 2024-03-11 是纽约夏令时切换后的周一，按固定 7×24h 计算会得到第 1 周。
        val week = academicWeekForDate(
            anchorMonday = LocalDate.of(2024, 3, 4),
            date = LocalDate.of(2024, 3, 11),
            totalWeeks = 20
        )
        assertEquals(2, week)
    }

    @Test
    fun academicWeek_returnsNullBeforeAndAfterTerm() {
        val anchor = LocalDate.of(2026, 9, 7)
        assertNull(academicWeekForDate(anchor, LocalDate.of(2026, 8, 31), 20))
        assertNull(academicWeekForDate(anchor, LocalDate.of(2027, 2, 1), 20))
    }

    @Test
    fun academicWeek_countsFirstWeekAndTermEnd() {
        val anchor = LocalDate.of(2026, 9, 7)
        assertEquals(1, academicWeekForDate(anchor, LocalDate.of(2026, 9, 7), 20))
        assertEquals(20, academicWeekForDate(anchor, LocalDate.of(2027, 1, 18), 20))
    }

    @Test
    fun editFormat_preservesNonContiguousWeeks() {
        assertEquals("1,3,5,7,9,11", formatWeeksForEditing(listOf(1, 3, 5, 7, 9, 11)))
        assertEquals("1-16", formatWeeksForEditing(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)))
    }

    @Test
    fun displayFormat_doesNotImplyMissingWeeks() {
        assertEquals("1,3,5,7,9,11周", formatWeeksForDisplay(listOf(11, 1, 9, 3, 7, 5)))
        assertEquals("1-16周", formatWeeksForDisplay((1..16).toList()))
    }
}
