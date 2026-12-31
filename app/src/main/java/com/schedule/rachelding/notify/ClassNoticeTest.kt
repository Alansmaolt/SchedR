package com.schedule.rachelding.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.schedule.rachelding.data.local.AppSettings

/**
 * 「上课提醒 → 测试通知」：按当前设置造几种状态各发一条演示通知。
 *
 * 用独立通知 ID（[ClassLiveScheduler.NOTIFICATION_ID_TEST]），10 分钟后自动消失，
 * 不碰真实提醒的「已响过 / 知道了」记忆，也不改闹钟。
 */
object ClassNoticeTest {

    enum class Demo(val label: String) {
        BEFORE("课前提醒"),
        ONGOING("正在上课"),
        NEXT("下一节"),
        IDLE("今天没有课了"),
    }

    fun post(context: Context, demo: Demo, settings: AppSettings) {
        val app = context.applicationContext
        val nowMs = System.currentTimeMillis()
        val advance = settings.classReminderAdvanceMinutes.coerceIn(1, 120)
        val accentNormal = 0xFF174B8E.toInt()
        val accentWarn = 0xFFE67E22.toInt()

        var title: String
        var body: String
        var sub: String
        var chip = ""
        var progress: Int? = null
        var countdownTarget = 0L
        var live = false
        var accent = accentNormal

        when (demo) {
            Demo.BEFORE -> {
                val start = nowMs + advance * 60_000L
                title = "即将上课 · $advance 分钟后"
                body = "08:20 · 教一楼 A101 · 还有 $advance 分钟 · 测试"
                sub = "课前提醒"
                chip = "${advance}分后"
                progress = 35
                countdownTarget = start
                live = true
                accent = if (advance <= 5) accentWarn else accentNormal
            }
            Demo.ONGOING -> {
                val end = nowMs + 25 * 60_000L
                title = "正在上课 · 高等数学（演示）"
                body = "教一楼 A101 · 还剩 25 分钟 · 测试"
                sub = "正在上课"
                chip = "上课中"
                progress = 45
                countdownTarget = end
                live = true
            }
            Demo.NEXT -> {
                title = "下一节 · 高等数学（演示）"
                body = "08:20 · 教一楼 A101 · 还有 120 分钟 · 测试"
                sub = "下一节"
            }
            Demo.IDLE -> {
                title = "今天没有课了"
                body = "明天 08:20 · 高等数学（演示） · 教一楼 A101 · 测试"
                sub = "课程通知"
            }
        }

        val payload = ClassLiveUpdates.Payload(
            channelId = if (live) ClassLiveUpdates.CHANNEL_LIVE else ClassLiveUpdates.CHANNEL_STANDBY,
            title = title,
            body = body,
            subText = sub,
            shortChipText = chip,
            progress = progress,
            accentColor = accent,
            countdownTargetMs = countdownTarget,
            expiresAtMs = nowMs + 10 * 60_000L,
            silentUpdate = false,
            live = live,
            contentIntent = contentIntent(app),
            dismissIntent = ClassLiveScheduler.dismissIntent(app, "", ClassLiveScheduler.NOTIFICATION_ID_TEST),
            dismissLabel = "知道了",
        )
        ClassLiveUpdates.post(app, ClassLiveScheduler.NOTIFICATION_ID_TEST, payload, nowMs)
    }

    private fun contentIntent(context: Context): PendingIntent {
        val open = Intent(context, com.schedule.rachelding.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context, 1, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
