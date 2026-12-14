package com.schedulex.llm

/**
 * 导入去重键必须包含完整教学安排，否则同一天同一节次但不同周次/地点/单双周的
 * 两条记录会被静默丢掉。教师也纳入键，避免合并不同教师的同名课程。
 */
fun parsedCourseDedupKey(course: ParsedCourse): String = listOf(
    course.name.trim(),
    course.day?.toString() ?: "",
    course.startPeriod?.toString() ?: "",
    course.endPeriod?.toString() ?: "",
    course.weeks.distinct().sorted().joinToString(","),
    course.type.trim().lowercase(),
    course.location?.trim().orEmpty(),
    course.teacher?.trim().orEmpty()
).joinToString("|")

fun deduplicateParsedCourses(courses: List<ParsedCourse>): List<ParsedCourse> =
    courses.distinctBy(::parsedCourseDedupKey)
