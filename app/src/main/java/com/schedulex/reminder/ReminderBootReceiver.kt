package com.schedulex.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 系统重启、时间/时区变化或应用更新后，AlarmManager 中保存的闹钟可能失效。
 * 此时按当前数据库重新建立滚动提醒窗口。
 */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val relevant = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        if (!relevant) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderScheduler.scheduleRemindersAwait(context.applicationContext)
            } catch (e: Exception) {
                android.util.Log.w("ReminderBootReceiver", "重建提醒失败", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
