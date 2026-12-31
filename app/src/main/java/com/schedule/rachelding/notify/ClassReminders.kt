package com.schedule.rachelding.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CourseBlock

/**
 * 上课提醒的统一入口（保持旧调用点的函数签名不变）。
 *
 * 驱动已经从「常驻前台服务 30 秒轮询」换成 [ClassLiveScheduler] 的
 * AlarmManager 精确排程 + 实况通知（对齐铁大通的 CourseLiveIsland / LiveAlarms）。
 * 这里只负责决定「开还是关」，剩下的交给调度器。
 */
object ClassReminders {

    fun reschedule(context: Context, courses: List<CourseBlock>, settings: AppSettings) {
        val app = context.applicationContext
        if (!settings.classReminderEnabled || courses.isEmpty() || settings.periodTimes().isEmpty()) {
            ClassLiveScheduler.cancelAll(app)
            return
        }
        ClassLiveScheduler.requestSync(app)
    }

    /** 关闭开关或清空课表时调用 */
    fun cancelAll(context: Context) {
        ClassLiveScheduler.cancelAll(context.applicationContext)
    }

    /** 通道交给 [ClassLiveUpdates] 统一创建，这里保留同名入口兼容旧调用 */
    fun ensureChannel(context: Context) {
        ClassLiveUpdates.ensureChannels(context.applicationContext)
    }
}

/**
 * 1.5.3 旧闹钟回执的兼容壳。
 *
 * 升级安装时系统里可能还残留更早版本排下的 PendingIntent，它们触发的
 * ACTION_CLASS_REMIND 仍会打到这里 —— 什么都不做，只记一行日志。
 */
class ClassReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        android.util.Log.d("ClassReminderReceiver", "收到旧版本提醒回执，已停用：${intent.action}")
    }
}
