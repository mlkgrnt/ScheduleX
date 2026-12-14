package com.schedulex.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportRulesTest {

    private fun course(
        weeks: List<Int>,
        location: String,
        type: String = "all",
        teacher: String = "张老师"
    ) = ParsedCourse(
        name = "高等数学",
        teacher = teacher,
        location = location,
        day = 1,
        startPeriod = 1,
        endPeriod = 2,
        weeks = weeks,
        type = type
    )

    @Test
    fun dedup_keepsSamePeriodButDifferentWeeksAndLocation() {
        val first = course(listOf(1, 2, 3, 4, 5, 6, 7, 8), "A301")
        val second = course((9..16).toList(), "B205")

        assertNotEquals(parsedCourseDedupKey(first), parsedCourseDedupKey(second))
        assertEquals(2, deduplicateParsedCourses(listOf(first, second)).size)
    }

    @Test
    fun dedup_dropsExactDuplicatesOnly() {
        val first = course(listOf(1, 2), "A301")
        val exactCopy = course(listOf(2, 1), "A301")
        val differentOddEven = course(listOf(1, 2), "A301", type = "odd")

        val result = deduplicateParsedCourses(listOf(first, exactCopy, differentOddEven))
        assertEquals(2, result.size)
        assertTrue(result.any { it.type == "odd" })
    }

    @Test
    fun dedup_doesNotMergeDifferentTeachers() {
        val first = course(listOf(1, 2), "A301", teacher = "张老师")
        val second = course(listOf(1, 2), "A301", teacher = "李老师")
        assertEquals(2, deduplicateParsedCourses(listOf(first, second)).size)
    }
}
