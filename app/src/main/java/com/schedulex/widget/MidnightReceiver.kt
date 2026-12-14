package com.schedulex.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.schedulex.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * 午夜定时器：每天0点触发小组件更新并续排未来两周的课前提醒
 */
class MidnightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        // 更新所有小组件
        WidgetSingleReceiver.notifyAllUpdate(context)
        WidgetWideReceiver.notifyAll(context)

        // 重新设置明天的闹钟
        scheduleNext(context)

        // 刷新滚动提醒窗口。BroadcastReceiver 主线程不能阻塞，使用 goAsync + IO。
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderScheduler.scheduleRemindersAwait(context.applicationContext)
            } catch (e: Exception) {
                android.util.Log.w("MidnightReceiver", "续排提醒失败", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun scheduleNext(context: Context) {
            val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

            val intent = Intent(context, MidnightReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // 计算明天0点的时间
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            try {
                alarmMgr.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    cal.timeInMillis,
                    pi
                )
            } catch (_: SecurityException) {
                // 精确闹钟权限被撤销时降级，至少保证每天还会刷新。
                alarmMgr.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    cal.timeInMillis,
                    pi
                )
            }
        }
    }
}
