package com.schedulex.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.schedulex.data.db.AppDatabase
import com.schedulex.data.model.calculateActualWeekOrNull
import com.schedulex.data.model.loadScheduleSettings
import com.schedulex.data.model.scheduleDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.time.LocalDate
import java.time.ZoneId

/**
 * 课前提醒调度器。
 *
 * - 滚动安排未来 14 天，并每天午夜续排，应用长期不打开也不会在第三天断掉。
 * - 闹钟 requestCode 基于“时间段ID + 日期”稳定生成，并持久化，进程重启后仍能取消。
 * - 每次调度持有 Mutex，避免设置页、午夜接收器和小组件刷新并发互相取消。
 */
object ReminderScheduler {

    private const val HORIZON_DAYS = 14L
    private const val PREFS_NAME = "reminder_alarms"
    private const val KEY_REQUEST_CODES = "request_codes"

    private val schedulerMutex = Mutex()
    private val schedulerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 为未来 14 天设置提醒。UI 调用立即返回，实际调度在 IO 线程串行执行，
     * 避免在主线程 runBlocking 读取 DataStore 和数据库。
     */
    fun scheduleReminders(context: Context) {
        val appContext = context.applicationContext
        schedulerScope.launch {
            schedulerMutex.withLock { doSchedule(appContext) }
        }
    }

    /** 供 BroadcastReceiver 等待调度完成，避免 goAsync 提前 finish。 */
    suspend fun scheduleRemindersAwait(context: Context) {
        schedulerMutex.withLock { doSchedule(context.applicationContext) }
    }

    /** 取消已持久化的全部提醒（关闭提醒、切换课表前都可安全调用）。 */
    fun cancelAllReminders(context: Context) {
        val appContext = context.applicationContext
        schedulerScope.launch {
            schedulerMutex.withLock { cancelPersistedReminders(appContext) }
        }
    }

    private suspend fun doSchedule(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelPersistedReminders(context)

        val settings = try {
            loadScheduleSettings(context.scheduleDataStore)
        } catch (_: Exception) {
            return
        }
        if (settings.reminderMinutes <= 0) return

        val db = AppDatabase.getDatabase(context)
        val allCourses = try {
            db.courseDao().getCoursesByScheduleSync(settings.activeScheduleId)
        } catch (_: Exception) {
            return
        }
        val allSlots = try {
            db.timeSlotDao().getTimeSlotsByScheduleSync(settings.activeScheduleId)
        } catch (_: Exception) {
            return
        }

        val zone = ZoneId.systemDefault()
        val now = java.time.ZonedDateTime.now(zone)
        val today = now.toLocalDate()
        val scheduledCodes = mutableSetOf<String>()

        for (dayOffset in 0 until HORIZON_DAYS) {
            val date = today.plusDays(dayOffset)
            val targetWeek = calculateActualWeekOrNull(settings, today = date) ?: continue
            val targetDow = date.dayOfWeek.value

            for (course in allCourses) {
                for (slot in allSlots) {
                    if (slot.courseId != course.id || slot.day != targetDow) continue

                    val weeks = try {
                        JSONArray(slot.weeks).let { a -> (0 until a.length()).map { a.getInt(it) } }
                    } catch (_: Exception) {
                        emptyList()
                    }
                    if (targetWeek !in weeks) continue
                    if (slot.type.name == "ODD" && targetWeek % 2 == 0) continue
                    if (slot.type.name == "EVEN" && targetWeek % 2 == 1) continue

                    val startMinutes = settings.periodStarts.getOrNull(slot.startPeriod - 1) ?: continue
                    val reminderMinutes = startMinutes - settings.reminderMinutes
                    val reminderAt = date.atStartOfDay(zone).plusMinutes(reminderMinutes.toLong())
                    if (!reminderAt.isAfter(now)) continue

                    val requestCode = reminderRequestCode(slot.id, date)
                    val intent = Intent(context, ReminderReceiver::class.java).apply {
                        putExtra(ReminderReceiver.EXTRA_COURSE_NAME, course.name)
                        putExtra(ReminderReceiver.EXTRA_LOCATION, slot.location ?: "")
                        putExtra(ReminderReceiver.EXTRA_MINUTES_BEFORE, settings.reminderMinutes)
                    }
                    val pendingIntent = PendingIntent.getBroadcast(
                        context, requestCode, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    try {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            reminderAt.toInstant().toEpochMilli(),
                            pendingIntent
                        )
                    } catch (_: SecurityException) {
                        try {
                            alarmManager.setAndAllowWhileIdle(
                                AlarmManager.RTC_WAKEUP,
                                reminderAt.toInstant().toEpochMilli(),
                                pendingIntent
                            )
                        } catch (e: Exception) {
                            android.util.Log.w("ReminderScheduler", "无法设置提醒: slot=${slot.id}", e)
                            continue
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("ReminderScheduler", "无法设置精确提醒: slot=${slot.id}", e)
                        continue
                    }
                    scheduledCodes.add(requestCode.toString())
                }
            }
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_REQUEST_CODES, scheduledCodes)
            .apply()
    }

    private fun cancelPersistedReminders(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getStringSet(KEY_REQUEST_CODES, emptySet()).orEmpty()

        for (value in stored) {
            val requestCode = value.toIntOrNull() ?: continue
            val intent = Intent(context, ReminderReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        }
        prefs.edit().remove(KEY_REQUEST_CODES).apply()
    }

    private fun reminderRequestCode(slotId: Long, date: LocalDate): Int =
        "reminder:$slotId:${date.toEpochDay()}".hashCode()
}
