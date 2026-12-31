package com.schedule.rachelding.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 开机 / 应用更新 / 改时间后重排上课提醒。
 *
 * 驱动换成 AlarmManager 精确排程后，系统重启会清空所有闹钟，这里用 goAsync
 * 重新跑一次 [ClassLiveScheduler.syncNow]（重发通知并排下一条边界的闹钟）。
 * 失败静默：下次打开 App 时 TimetableApp 会再排一次。
 */
class ClassNoticeBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> {
                val pending = goAsync()
                val app = context.applicationContext
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        runCatching { ClassLiveScheduler.syncNow(app) }
                    } catch (_: Throwable) {
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
