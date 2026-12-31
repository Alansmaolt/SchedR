package com.schedule.rachelding.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.schedule.rachelding.R

/**
 * 上课提醒的通知外观：Android 16+ 原生实况（灵动岛胶囊 + 进度 + 倒计时）
 * 与低版本常驻进度通知的统一封装。做法对齐铁大通（LiveUpdates）。
 *
 *  - API 36+（Android 16 / Baklava）：平台 [Notification.Builder] + [Notification.ProgressStyle]
 *    + `android.requestPromotedOngoing` + `setShortCriticalText` + 倒计时 Chronometer；
 *    没有拿到系统实况权限时自动降级为常驻进度通知。
 *  - API 26–35：标准 NotificationCompat 常驻进度通知，保留倒计时与「知道了」。
 *
 * 两个通道：
 *  - [CHANNEL_LIVE]：高优先级、带声音震动，给「课前窗口」「上课中」的实况与到点提醒；
 *  - [CHANNEL_STANDBY]：低优先级、完全静音，给 NEXT / IDLE 的纯文字常驻；
 *  - 同一 occurrence 第一次响，后续进度每整分钟更新都走 `silentUpdate`（不重复响）。
 */
object ClassLiveUpdates {

    const val CHANNEL_LIVE = "class_live_island"
    const val CHANNEL_STANDBY = "class_notice_standby"

    /** Android 16 Promoted Ongoing 请求扩展键。 */
    const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    const val MAX_CHIP_TEXT_CHARS = 7

    data class Payload(
        val channelId: String,
        val title: String,
        val body: String,
        val subText: String,
        /** 胶囊短文本（≤7 字），仅 API 36 使用。 */
        val shortChipText: String = "",
        /** 0..100；null 表示不画进度条（NEXT / IDLE 的纯文字常驻）。 */
        val progress: Int? = null,
        /** 进度条 / 图标与胶囊的强调色。 */
        val accentColor: Int,
        /** 未来目标时间戳（毫秒）：> now 时启用系统原生倒计时 Chronometer。 */
        val countdownTargetMs: Long = 0L,
        val expiresAtMs: Long,
        val category: String = Notification.CATEGORY_REMINDER,
        /** true = 静音更新（不再次响铃震动）。 */
        val silentUpdate: Boolean = false,
        /** true = 走实况/灵动岛（API 36 可用时）；false = 只走常驻纯文字通知。 */
        val live: Boolean = false,
        val contentIntent: PendingIntent,
        val dismissIntent: PendingIntent? = null,
        val dismissLabel: String = "知道了",
    )

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        if (manager.getNotificationChannel(CHANNEL_LIVE) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_LIVE,
                    "上课提醒 · 实况/灵动岛",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "课前窗口与上课中的实况通知（灵动岛/锁屏倒计时），以及到点响铃震动"
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    enableVibration(true)
                    setShowBadge(false)
                },
            )
        }

        if (manager.getNotificationChannel(CHANNEL_STANDBY) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_STANDBY,
                    "课程通知",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "常驻显示下一节课与今日无课提示，不打扰"
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                },
            )
        }
    }

    fun supportsNativeLiveUpdates(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Android 16+ 系统是否已允许本应用展示实时更新（灵动岛胶囊）。低版本恒 false。 */
    fun canPostPromotedLiveUpdates(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching { manager.canPostPromotedNotifications() }.getOrDefault(false)
    }

    /** 跳系统「实况通知 / 实时更新」权限页；ROM 没这页就退回应用通知设置。 */
    fun openLiveUpdateSettings(context: Context) = openNotificationSettings(context, promotion = true)

    fun openNotificationSettings(context: Context, promotion: Boolean = false) {
        val candidates = buildList {
            if (promotion && supportsNativeLiveUpdates()) {
                add(
                    Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
            add(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
            add(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.packageName, null)),
            )
        }
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
    }

    fun sanitizeChipText(raw: String): String = raw.trim().take(MAX_CHIP_TEXT_CHARS)

    fun post(
        context: Context,
        notifyId: Int,
        payload: Payload,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!canPostNotifications(context) || payload.expiresAtMs <= nowMs) return false
        ensureChannels(context)
        val manager = NotificationManagerCompat.from(context)
        if (payload.live && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
            canPostPromotedLiveUpdates(context)
        ) {
            try {
                manager.notify(notifyId, buildApi36LiveUpdate(context, payload, nowMs))
                return true
            } catch (_: RuntimeException) {
                // ROM 声明支持实况但拒绝构建/发布 —— 落到常驻通知
            }
        }
        return runCatching {
            manager.notify(notifyId, buildLegacyOngoing(context, payload, nowMs))
        }.isSuccess
    }

    fun cancel(context: Context, notifyId: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(notifyId) }
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.BAKLAVA)
    private fun buildApi36LiveUpdate(context: Context, payload: Payload, nowMs: Long): Notification {
        val builder = Notification.Builder(context, payload.channelId)
            .setSmallIcon(R.drawable.ic_stat_class)
            .setColor(payload.accentColor)
            .setContentTitle(payload.title)
            .setContentText(payload.body)
            .setSubText(payload.subText)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(payload.silentUpdate)
            .setCategory(payload.category)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(payload.contentIntent)
            .setTimeoutAfter((payload.expiresAtMs - nowMs).coerceAtLeast(1L))

        val progress = payload.progress
        if (progress != null) {
            val clamped = progress.coerceIn(0, 100)
            val style = Notification.ProgressStyle()
                .setStyledByProgress(true)
                .setProgress(clamped)
            style.setProgressSegments(
                listOf(Notification.ProgressStyle.Segment(100).setColor(payload.accentColor)),
            )
            style.setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.ic_live_tracker))
            builder.setStyle(style)
        }

        val chip = sanitizeChipText(payload.shortChipText)
        if (chip.isNotEmpty()) builder.setShortCriticalText(chip)

        if (payload.countdownTargetMs > nowMs) {
            builder
                .setWhen(payload.countdownTargetMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else {
            builder.setShowWhen(false)
        }

        if (payload.live) {
            builder.addExtras(Bundle().apply {
                putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            })
        }

        payload.dismissIntent?.let { intent ->
            builder.setDeleteIntent(intent)
            builder.addAction(Notification.Action.Builder(null, payload.dismissLabel, intent).build())
        }
        return builder.build()
    }

    private fun buildLegacyOngoing(context: Context, payload: Payload, nowMs: Long): Notification {
        val builder = NotificationCompat.Builder(context, payload.channelId)
            .setSmallIcon(R.drawable.ic_stat_class)
            .setColor(payload.accentColor)
            .setContentTitle(payload.title)
            .setContentText(payload.body)
            .setSubText(payload.subText.takeIf { it.isNotBlank() })
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(payload.silentUpdate)
            .setCategory(payload.category)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setTimeoutAfter((payload.expiresAtMs - nowMs).coerceAtLeast(1L))
            .setContentIntent(payload.contentIntent)

        val progress = payload.progress
        if (progress != null) {
            builder.setProgress(100, progress.coerceIn(0, 100), false)
        }
        if (payload.countdownTargetMs > nowMs) {
            builder
                .setWhen(payload.countdownTargetMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else {
            builder.setShowWhen(false)
        }
        payload.dismissIntent?.let { intent ->
            builder.setDeleteIntent(intent)
            builder.addAction(0, payload.dismissLabel, intent)
        }
        return builder.build()
    }
}
