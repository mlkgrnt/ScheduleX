package com.schedulex.data.repository

import androidx.room.withTransaction
import com.schedulex.data.db.AppDatabase
import com.schedulex.data.model.Course
import com.schedulex.data.model.TimeSlot
import com.schedulex.data.model.WeekType
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

data class CourseWithTimeSlots(
    val course: Course,
    val timeSlots: List<TimeSlot>
)

class CourseRepository(
    private val database: AppDatabase
) {
    private val courseDao = database.courseDao()
    private val timeSlotDao = database.timeSlotDao()

    fun getAllCourses(): Flow<List<Course>> = courseDao.getAllCourses()
    fun getCoursesBySchedule(scheduleId: String): Flow<List<Course>> = courseDao.getCoursesBySchedule(scheduleId)

    suspend fun getCourseById(id: Long): Course? = courseDao.getCourseById(id)
    suspend fun getCoursesByScheduleSync(scheduleId: String): List<Course> = courseDao.getCoursesByScheduleSync(scheduleId)

    suspend fun insertCourse(course: Course): Long = courseDao.insertCourse(course)
    suspend fun updateCourse(course: Course) = courseDao.updateCourse(course)
    suspend fun deleteCourse(course: Course) = courseDao.deleteCourse(course)
    suspend fun deleteAllCourses() = courseDao.deleteAllCourses()

    fun getTimeSlotsForCourse(courseId: Long): Flow<List<TimeSlot>> =
        timeSlotDao.getTimeSlotsForCourse(courseId)

    fun getAllTimeSlots(): Flow<List<TimeSlot>> = timeSlotDao.getAllTimeSlots()
    fun getTimeSlotsBySchedule(scheduleId: String): Flow<List<TimeSlot>> = timeSlotDao.getTimeSlotsBySchedule(scheduleId)

    suspend fun getTimeSlotsByScheduleSync(scheduleId: String): List<TimeSlot> = timeSlotDao.getTimeSlotsByScheduleSync(scheduleId)

    suspend fun insertTimeSlot(timeSlot: TimeSlot): Long = timeSlotDao.insertTimeSlot(timeSlot)
    suspend fun insertTimeSlots(timeSlots: List<TimeSlot>) = timeSlotDao.insertTimeSlots(timeSlots)
    suspend fun deleteTimeSlotsForCourse(courseId: Long) = timeSlotDao.deleteTimeSlotsForCourse(courseId)
    suspend fun deleteAllTimeSlots() = timeSlotDao.deleteAllTimeSlots()

    /** 删除整个课表；课程和时间段必须在同一事务中完成。 */
    suspend fun deleteSchedule(scheduleId: String) {
        database.withTransaction {
            timeSlotDao.deleteTimeSlotsBySchedule(scheduleId)
            courseDao.deleteCoursesBySchedule(scheduleId)
        }
    }

    /** 清除当前课表数据；供校验通过后的覆盖导入使用。 */
    suspend fun clearScheduleData(scheduleId: String) {
        database.withTransaction {
            timeSlotDao.deleteTimeSlotsBySchedule(scheduleId)
            courseDao.deleteCoursesBySchedule(scheduleId)
        }
    }

    suspend fun clearAllData() {
        database.withTransaction {
            timeSlotDao.deleteAllTimeSlots()
            courseDao.deleteAllCourses()
        }
    }

    /** 获取所有已存在的课表ID */
    suspend fun getAllScheduleIds(): List<String> = courseDao.getAllScheduleIds()

    /** 插入课程及其时间段，任一步失败整体回滚。 */
    suspend fun insertCourseWithTimeSlots(course: Course, timeSlots: List<TimeSlot>): Long =
        database.withTransaction {
            val courseId = courseDao.insertCourse(course)
            timeSlotDao.insertTimeSlots(timeSlots.map { it.copy(courseId = courseId) })
            courseId
        }

    /** 更新课程并整体替换时间段，避免删除后插入失败留下空课程。 */
    suspend fun updateCourseWithTimeSlots(course: Course, timeSlots: List<TimeSlot>) =
        database.withTransaction {
            courseDao.updateCourse(course)
            timeSlotDao.deleteTimeSlotsForCourse(course.id)
            timeSlotDao.insertTimeSlots(timeSlots.map { it.copy(courseId = course.id) })
        }

    /**
     * 一次性替换课表内容。清除旧数据和全部写入处于同一个 Room 事务，
     * 调用方必须先完成数据校验，不能把非法输入留到清除之后再发现。
     */
    suspend fun replaceScheduleContents(
        scheduleId: String,
        entries: List<CourseWithTimeSlots>,
        clearExisting: Boolean
    ) = database.withTransaction {
        if (clearExisting) {
            timeSlotDao.deleteTimeSlotsBySchedule(scheduleId)
            courseDao.deleteCoursesBySchedule(scheduleId)
        }
        for (entry in entries) {
            val courseId = courseDao.insertCourse(entry.course.copy(scheduleId = scheduleId))
            timeSlotDao.insertTimeSlots(
                entry.timeSlots.map { it.copy(courseId = courseId, scheduleId = scheduleId) }
            )
        }
    }

    /**
     * 检查新时间安排是否与已有课程冲突
     */
    suspend fun findConflict(
        newSlot: PendingSlotInfo,
        excludeCourseId: Long? = null,
        scheduleId: String = "default"
    ): String? {
        val allSlots = timeSlotDao.getTimeSlotsWithCourseNameBySchedule(scheduleId)
        val newWeeks = expandWeeks(newSlot.weeks, newSlot.weekType)

        for (existing in allSlots) {
            if (excludeCourseId != null && existing.courseId == excludeCourseId) continue
            if (existing.day != newSlot.day) continue
            if (newSlot.startPeriod > existing.endPeriod || newSlot.endPeriod < existing.startPeriod) continue

            val existingWeeks = expandWeeks(parseWeeks(existing.weeks), WeekType.valueOf(existing.type))
            if (!newWeeks.any { it in existingWeeks }) continue

            val periodText = if (existing.startPeriod == existing.endPeriod)
                "第${existing.startPeriod}节"
            else "第${existing.startPeriod}-${existing.endPeriod}节"
            return "${existing.courseName}（$periodText）"
        }
        return null
    }

    private fun parseWeeks(json: String): List<Int> {
        return try { JSONArray(json).let { a -> (0 until a.length()).map { a.getInt(it) } } }
        catch (_: Exception) { emptyList() }
    }

    private fun expandWeeks(weeks: List<Int>, type: WeekType): List<Int> {
        return when (type) {
            WeekType.ALL -> weeks
            WeekType.ODD -> weeks.filter { it % 2 == 1 }
            WeekType.EVEN -> weeks.filter { it % 2 == 0 }
        }
    }
}

data class PendingSlotInfo(
    val day: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: List<Int>,
    val weekType: WeekType
)
