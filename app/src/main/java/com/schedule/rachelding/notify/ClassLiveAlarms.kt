package com.schedule.rachelding.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log

/**
 * 上课提醒的排程闹钟（对齐铁大通 LiveAlarms）。
 *
 * 驱动方式从「前台服务 30 秒轮询」换成：关键节点用 AlarmManager 精确闹钟唤醒，
 * 窗口内每分钟推进度；闹钟被系统延迟时自动退化为非精确，不会丢。
 */
object ClassLiveAlarms {

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun isBatteryExempt(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)

    /** 跳「闹钟和提醒」授权页；没有这个页面就退回应用详情。 */
    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val uri = Uri.fromParts("package", context.packageName, null)
        for (intent in listOf(
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, uri),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri),
        )) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
    }

    /** 跳电池优化 / 应用耗电设置。 */
    fun openBatterySettings(context: Context) {
        val uri = Uri.fromParts("package", context.packageName, null)
        for (intent in listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, uri),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri),
        )) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
    }

    fun schedule(
        context: Context,
        operation: PendingIntent,
        at: Long?,
        wake: Boolean = true,
    ) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        if (at == null) {
            manager.cancel(operation)
            return
        }
        // 同一 PendingIntent 自动替换旧排程，不在计算前先撤销，避免空窗。
        if (canScheduleExact(context)) {
            try {
                if (wake) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
                else manager.setExact(AlarmManager.RTC, at, operation)
                return
            } catch (e: SecurityException) {
                Log.w("ClassLiveAlarms", "Exact alarm unavailable, scheduling inexact alarm", e)
            }
        }
        if (wake) manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        else manager.set(AlarmManager.RTC, at, operation)
    }
}
