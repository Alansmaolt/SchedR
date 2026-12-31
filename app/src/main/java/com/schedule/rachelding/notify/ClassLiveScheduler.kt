package com.schedule.rachelding.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.schedule.rachelding.MainActivity
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.EffectiveCourses
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.data.model.endClock
import com.schedule.rachelding.data.model.onDate
import com.schedule.rachelding.data.model.startClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 上课提醒的排程核心（对齐铁大通 CourseLiveIsland 的驱动方式）。
 *
 * 不再常驻前台服务、不再 30 秒轮询：
 *   · 平时只排下一条边界的 AlarmManager 精确闹钟（下一门课进入课前窗口 / 上课时刻 / 次日零点）；
 *   · 课前窗口内每分钟唤醒一次推进度，上课后再按分钟推进到下课；
 *   · 内容仍由 [ClassNotice.compute] 算（数据口径不变），样式走 [ClassLiveUpdates]
 *     （Android 16+ 灵动岛/实况；否则常驻进度通知）。
 *
 * 响铃震动：「课前窗口」第一次进入响一次，「上课中」第一次进入响一次（都受各自开关控制）；
 * 同一阶段的后续每分钟更新静音（silentUpdate）。点「知道了」按 occurrenceKey 记忆（留 24 条），
 * 这一次课不再提醒。
 */
object ClassLiveScheduler {

    const val NOTIFICATION_ID = 8401
    const val NOTIFICATION_ID_TEST = 8402
    const val ACTION_SYNC = "com.schedule.rachelding.CLASS_LIVE_SYNC"
    const val ACTION_DISMISS = "com.schedule.rachelding.CLASS_LIVE_DISMISS"
    const val EXTRA_OCCURRENCE_KEY = "occurrence_key"
    const val EXTRA_NOTIFY_ID = "notify_id"

    private const val RC_ALARM = 8411
    private const val RC_DISMISS_BASE = 8420
    private const val COLOR_NORMAL = 0xFF174B8E.toInt()
    private const val COLOR_WARN = 0xFFE67E22.toInt()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    fun requestSync(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { syncNow(app) } }
    }

    suspend fun syncNow(context: Context) = mutex.withLock { syncLocked(context.applicationContext) }

    private suspend fun syncLocked(app: Context) {
        val settings = runCatching { SettingsStore(app).first() }.getOrNull()
        if (settings == null || !settings.classReminderEnabled) {
            cancelAll(app)
            return
        }
        val pts = settings.periodTimes()
        val courses = runCatching { EffectiveCourses.range(app, settings) }.getOrDefault(emptyList())
        if (pts.isEmpty()) {
            cancelAll(app)
            return
        }
        if (!ClassLiveUpdates.canPostNotifications(app)) {
            cancelAll(app)
            return
        }

        val store = ClassLiveStateStore(app)
        val dismissed = store.dismissedKeys()
        val nowMs = System.currentTimeMillis()
        // 节假日：放假当天不参与「下一节 / 正在上课」的判定（课表不认节假日）
        val holidays = ClassAlarm.holidayOffDates(app, LocalDate.now(), days = 8)
        val state = ClassNotice.compute(LocalDateTime.now(), courses, pts, settings, dismissed, holidays)
        val quietAfterDismiss = store.consumeJustDismissed()

        if (state == null) {
            // 近 7 天都没课：撤掉通知，留一条次日零点的自理闹钟。
            ClassLiveUpdates.cancel(app, NOTIFICATION_ID)
            ClassLiveAlarms.schedule(app, syncIntent(app), nextDayCheckMs(nowMs), wake = true)
            return
        }

        val live = state.live &&
            (state.kind == ClassNotice.Kind.BEFORE || state.kind == ClassNotice.Kind.ONGOING)

        if (live) {
            val alertKey = "${state.occurrenceKey}|${state.kind.name}"
            val silent = !store.consumeAlert(alertKey)
            val warn = state.remainingMinutes in 0..5
            val deadlineMs = if (state.kind == ClassNotice.Kind.BEFORE) state.startAtMs else state.endAtMs
            // 倒计时目标跟着小节走：课前=上课时刻；某节中=本节结束；课间=下一节开始；考试=考试结束
            val countdownTarget = if (state.kind == ClassNotice.Kind.BEFORE) state.startAtMs
            else state.untilMs.takeIf { it > 0L } ?: state.endAtMs
            val sub = when {
                state.kind == ClassNotice.Kind.BEFORE -> "课前提醒"
                state.shortText == "课间" -> "课间休息"
                state.shortText == "考试中" -> "考试中"
                else -> "正在上课"
            }
            val payload = ClassLiveUpdates.Payload(
                channelId = ClassLiveUpdates.CHANNEL_LIVE,
                title = state.title,
                body = state.body,
                subText = sub,
                shortChipText = state.shortText,
                progress = state.progress?.let { (it * 100f).toInt().coerceIn(0, 100) },
                accentColor = if (warn) COLOR_WARN else COLOR_NORMAL,
                countdownTargetMs = countdownTarget,
                expiresAtMs = deadlineMs + 1_000L,
                silentUpdate = silent,
                live = true,
                contentIntent = contentIntent(app),
                dismissIntent = dismissIntent(app, state.occurrenceKey, NOTIFICATION_ID),
            )
            ClassLiveUpdates.post(app, NOTIFICATION_ID, payload, nowMs)
        } else if (!quietAfterDismiss) {
            // NEXT / IDLE：保留「下一节」「今天没有课了」的静默常驻（低优先级通道，不响不震）。
            val payload = ClassLiveUpdates.Payload(
                channelId = ClassLiveUpdates.CHANNEL_STANDBY,
                title = state.title,
                body = state.body,
                subText = if (state.kind == ClassNotice.Kind.NEXT) "下一节" else "课程通知",
                progress = null,
                accentColor = COLOR_NORMAL,
                expiresAtMs = nowMs + 24L * 3_600_000L,
                silentUpdate = true,
                live = false,
                contentIntent = contentIntent(app),
            )
            ClassLiveUpdates.post(app, NOTIFICATION_ID, payload, nowMs)
        } else {
            // 刚点过「知道了」：安静到下一次边界，不再补一条 NEXT/IDLE。
            ClassLiveUpdates.cancel(app, NOTIFICATION_ID)
        }

        val next = nextEventMs(state, nowMs, courses, pts, settings, dismissed, holidays) ?: nextDayCheckMs(nowMs)
        ClassLiveAlarms.schedule(app, syncIntent(app), next, wake = true)
    }

    /** 取消排程与通知（关闭开关 / 清空课表 / 无通知权限时）。 */
    fun cancelAll(context: Context) {
        val app = context.applicationContext
        ClassLiveAlarms.schedule(app, syncIntent(app), null)
        ClassLiveUpdates.cancel(app, NOTIFICATION_ID)
        ClassLiveUpdates.cancel(app, NOTIFICATION_ID_TEST)
    }

    /** 通知上的「知道了」/自定义测试通知的关闭。 */
    suspend fun dismissAndResync(context: Context, occurrenceKey: String, notifyId: Int) {
        val app = context.applicationContext
        if (notifyId == NOTIFICATION_ID_TEST) {
            ClassLiveUpdates.cancel(app, NOTIFICATION_ID_TEST)
            return
        }
        if (occurrenceKey.isNotBlank()) ClassLiveStateStore(app).markDismissed(occurrenceKey)
        ClassLiveUpdates.cancel(app, NOTIFICATION_ID)
        syncNow(app)
    }

    // ------------------------------------------------------------------ 下一次唤醒

    private fun nextEventMs(
        state: ClassNotice.State?,
        nowMs: Long,
        courses: List<CourseBlock>,
        pts: List<PeriodTime>,
        settings: AppSettings,
        dismissed: Set<String>,
        holidays: Set<LocalDate>,
    ): Long? {
        val zone = ZoneId.systemDefault()
        val minuteTick = ((nowMs / 60_000L) + 1L) * 60_000L + 1_000L
        when (state?.kind) {
            ClassNotice.Kind.BEFORE ->
                return minOf(minuteTick, state.startAtMs + 1_000L).coerceAtLeast(nowMs + 500L)
            ClassNotice.Kind.ONGOING -> {
                // 整分钟推进度 + 整门课结束 + 小节边界（本节结束 / 下一节开始）都要准时醒
                val marks = listOfNotNull(
                    minuteTick,
                    state.endAtMs + 1_000L,
                    state.untilMs.takeIf { it > 0L }?.plus(1_000L),
                )
                return marks.minOrNull()!!.coerceAtLeast(nowMs + 500L)
            }
            else -> Unit
        }

        val today = LocalDate.now()
        val advanceMs = settings.classReminderAdvanceMinutes.coerceIn(0, 120) * 60_000L
        var best: Long? = null
        for (offset in 0L..7L) {
            val date = today.plusDays(offset)
            val list = ClassNotice.coursesOn(courses, settings, date, holidays)
            for (c in list) {
                val st = c.startClock(pts) ?: continue
                val startMs = date.atTime(st).atZone(zone).toInstant().toEpochMilli()
                if (startMs <= nowMs) continue
                if ("$date|${c.stableKey}|$startMs" in dismissed) continue
                val candidates = ArrayList<Long>(2)
                if (settings.classReminderBefore && advanceMs > 0) {
                    val windowStart = startMs - advanceMs
                    if (windowStart > nowMs) candidates += windowStart
                }
                if (settings.classReminderOnStart) candidates += startMs
                for (cd in candidates) {
                    if (best == null || cd < best) best = cd
                }
            }
        }
        return best
    }

    /** 次日零点过一点再自查一次：「今天没有课了」的文案在跨天后要变。 */
    private fun nextDayCheckMs(nowMs: Long): Long {
        val zone = ZoneId.systemDefault()
        return LocalDate.now().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 60_000L
    }

    // ------------------------------------------------------------------ intents

    private fun syncIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_ALARM,
            Intent(context, ClassNoticeReceiver::class.java).setAction(ACTION_SYNC),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun dismissIntent(context: Context, occurrenceKey: String, notifyId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_DISMISS_BASE + notifyId,
            Intent(context, ClassNoticeReceiver::class.java)
                .setAction(ACTION_DISMISS)
                .setData(Uri.fromParts("classnotice", "$occurrenceKey#$notifyId", null))
                .putExtra(EXTRA_OCCURRENCE_KEY, occurrenceKey)
                .putExtra(EXTRA_NOTIFY_ID, notifyId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun contentIntent(context: Context): PendingIntent {
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** 这次课的「已响过 / 已点知道了」记忆（对齐铁大通 CourseLiveStateStore）。 */
internal class ClassLiveStateStore(context: Context) {
    private val prefs = context.getSharedPreferences("class_live_state", Context.MODE_PRIVATE)

    fun dismissedKeys(): Set<String> =
        prefs.getStringSet(KEY_DISMISSED, emptySet()).orEmpty().toSet()

    fun markDismissed(key: String) {
        if (key.isBlank()) return
        val merged = (dismissedKeys() + key).toList().takeLast(24).toSet()
        prefs.edit()
            .putStringSet(KEY_DISMISSED, merged)
            .putBoolean(KEY_JUST_DISMISSED, true)
            .apply()
    }

    fun consumeJustDismissed(): Boolean {
        if (!prefs.getBoolean(KEY_JUST_DISMISSED, false)) return false
        prefs.edit().putBoolean(KEY_JUST_DISMISSED, false).apply()
        return true
    }

    /** 同一次课的同一阶段（课前 / 上课中）只响一次；返回 true 表示这次该响。 */
    fun consumeAlert(alertKey: String): Boolean {
        if (alertKey.isBlank()) return false
        if (prefs.getString(KEY_LAST_ALERTED, "") == alertKey) return false
        prefs.edit().putString(KEY_LAST_ALERTED, alertKey).apply()
        return true
    }

    private companion object {
        const val KEY_LAST_ALERTED = "last_alerted_key"
        const val KEY_DISMISSED = "dismissed_keys"
        const val KEY_JUST_DISMISSED = "just_dismissed"
    }
}

/** 上课提醒闹钟 / 通知动作的统一广播接收器。 */
class ClassNoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        val action = intent.action
        val key = intent.getStringExtra(ClassLiveScheduler.EXTRA_OCCURRENCE_KEY).orEmpty()
        val notifyId = intent.getIntExtra(ClassLiveScheduler.EXTRA_NOTIFY_ID, ClassLiveScheduler.NOTIFICATION_ID)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    ClassLiveScheduler.ACTION_DISMISS ->
                        ClassLiveScheduler.dismissAndResync(app, key, notifyId)
                    else -> ClassLiveScheduler.syncNow(app)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
