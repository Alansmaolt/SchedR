package com.schedule.rachelding.notify

import com.schedule.rachelding.data.model.onDate
import android.app.AlarmManager
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.ScheduleCache
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.data.local.mergedCourses
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.PeriodTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import com.schedule.rachelding.R
import com.schedule.rachelding.data.local.EffectiveCourses
import com.schedule.rachelding.data.local.AlarmListStore
import com.schedule.rachelding.data.local.HolidayRepo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only this package's explicit PendingIntents are managed here. */
object ClassAlarm {
    private const val CHANNEL = "schedr_course_alarm_v1"
    private val scheduler = Mutex()

    /**
     * 从 [from] 起 [days] 天内法定放假的日期（HolidayRepo 缓存，不联网）。
     *
     * 节假日课表本来就没课，但课表是按「星期几 + 周次」算的，不认节假日，
     * 所以必须在这里显式剔除，否则元旦、春节这些天照样会设自动闹钟。
     * 缓存没有就返回空集合 —— 联网拉取由 App 启动时预热，不在这里阻塞。
     */
    internal fun holidayOffDates(ctx: Context, from: LocalDate, days: Int = 8): Set<LocalDate> {
        val years = (0..days).map { from.plusDays(it.toLong()).year }.distinct()
        return years.asSequence()
            .flatMap { y -> HolidayRepo.cached(ctx, y).orEmpty().asSequence() }
            .filter { it.off }
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            .toSet()
    }
    /** 闹钟 PendingIntent 的请求码，固定值保证覆盖更新而不是叠加 */
    internal const val REQ_CODE = 0x1A2B

    internal const val ACTION_FIRE = "com.schedule.rachelding.CLASS_ALARM_FIRE"

    /** 闹钟算出后的结果，用于设置页回显。 */
    data class Plan(
        /** 触发时间；null 表示未来 7 天内不需要设 */
        val triggerAt: LocalDateTime?,
        /** 用的哪一档：1=第一大节 2=第二大节 0=无 */
        val stage: Int,
        /** 给用户看的说明 */
        val note: String,
        /** 到点通知标题（课程名）；null 表示不建 */
        val title: String? = null,
    )

    /**
     * 算出下一次该响的闹钟。
     *
     * ★ 不能只看今天。下午打开 App 时今天的课早结束了，
     *   只看今天就会判定「不设」，导致明早没闹钟 —— 这正是之前的 bug。
     *
     * 正确做法：从今天开始往后找，最多看 7 天，
     * 每天按「第一大节有课 → 第一档 / 只有第二大节有课 → 第二档」判定，
     * 且算出的时间点必须还没到，第一个满足的就是答案。
     *
     * @param courses 全部课程（会用 dayOfWeek + weeks 过滤）
     * @param week 兼容旧调用，目标周按学期起点逐日重算
     * @param periods 作息时间表
     */
    fun plan(
        settings: AppSettings,
        courses: List<CourseBlock>,
        week: Int,
        periods: List<PeriodTime>,
        today: LocalDate = LocalDate.now(),
        now: LocalDateTime = LocalDateTime.now(),
        /** 用户主动删掉闹钟的日期；这些天不再排 */
        skippedDates: Set<LocalDate> = emptySet(),
        /** 用户关掉的星期几（「以后每周一都不设」）；这些星期几永远不排 */
        skippedDows: Set<java.time.DayOfWeek> = emptySet(),
        /** 法定放假的日期（元旦 / 春节……）：课表按星期算不认节假日，这里显式跳过 */
        holidays: Set<LocalDate> = emptySet(),
    ): Plan {
        if (!settings.autoAlarmEnabled) {
            return Plan(null, 0, "自动闹钟已关闭")
        }
        if (courses.isEmpty()) {
            return Plan(null, 0, "课表为空，暂不设闹钟")
        }


        // 往后最多找 7 天
        for (offset in 0..7) {
            val day = today.plusDays(offset.toLong())
            // 法定节假日不设闹钟（放假没课）。放到最前面，免得被当成「有课的那天」
            if (day in holidays) continue
            val dow = day.dayOfWeek.value          // 1=周一 … 7=周日
            // ★ 周次按「周一为界」推进：今天可能是周日，往后第 1 天就跨周了。
            //   用 offset/7 会把跨周的日子仍算在本周，单双周判断全错
            //   （12/9 属于第 15 周单周、金属材料有课，却被当成第 14 周没有课）。
            val w = EffectiveCourses.currentWeek(settings, day)

            val dayCourses = courses.filter {
                it.onDate(day, w, w in 1..settings.termWeeks)
            }
            if (dayCourses.isEmpty()) continue

            // 大节口径：第 1、2 小节算第一大节，第 3、4 小节算第二大节。
            // 以前是拿「第 1 节 / 第 2 节」当两档，等于把两个小节当成两个大节，
            // 一门 3-4 节的课会被误判成「第二大节」，而 1-2 节的课才吃第一档。
            val hasMajor1 = dayCourses.any { it.startPeriod <= 2 && it.endPeriod >= 1 }
            val hasMajor2 = dayCourses.any { it.startPeriod <= 4 && it.endPeriod >= 3 }
            val stage = when {
                hasMajor1 -> 1
                hasMajor2 -> 2
                else -> 0
            }
            if (stage == 0) continue   // 前两大节都没课，这天不设

            val hhmm = if (stage == 1) settings.alarmFirstTime else settings.alarmSecondTime
            val time = parseHhmm(hhmm) ?: return Plan(null, 0, "时间格式不对：$hhmm")
            val at = LocalDateTime.of(day, time)

            // 时间已过就继续找下一天
            if (!at.isAfter(now)) continue

            // ★ 用户在闹钟列表里删掉了这天 → 跳过，继续找下一天。
            //   不跳的话下次 reschedule 会把它重新建出来，用户删了又出现。
            if (skippedDates.contains(day)) {
                continue
            }

            // ★ 用户点了「以后每周X都不设」→ 这个星期几整列跳过。
            //   比按日期记更符合「删了就别回来」的预期：
            //   10 个星期里有 10 个周一，逐个删要删 10 次，关一次就够。
            if (day.dayOfWeek in skippedDows) {
                continue
            }

            val label = if (stage == 1) "第一大节" else "第二大节"
            val dayText = when (offset) {
                0 -> "今天"
                1 -> "明天"
                2 -> "后天"
                else -> "${day.monthValue}月${day.dayOfMonth}日"
            }
            val majorRange = if (stage == 1) 1..2 else 3..4
            val courseName = dayCourses.firstOrNull {
                it.startPeriod <= majorRange.last && it.endPeriod >= majorRange.first
            }?.name.orEmpty()
            return Plan(
                at, stage,
                "${dayText}${label}有课${if (courseName.isBlank()) "" else "（$courseName）"}，闹钟已设为 $hhmm",
                // 到点显示的名字：课程名
                autoMessage(courseName),
            )
        }

        return Plan(null, 0, "最近 7 天前两大节都没课，不设闹钟")
    }
    fun autoMessage(courseName: String): String = courseName.trim().ifBlank { "上课" }

    /**
     * 一条「未来闹钟」的预测条目，供设置页的闹钟列表弹窗使用。
     *
     * 与 [Plan] 的区别：[Plan] 是「下一个要设的」，一次只有一条；
     * 这个是「未来 N 天每天会设什么」，一次给一串，用来给用户看和改。
     */
    data class Upcoming(
        /** 这一条对应的日期 */
        val date: LocalDate,
        /** 触发时刻；null 表示这天不设 */
        val at: LocalDateTime?,
        /** 1=第一大节 2=第二大节 0=不设 */
        val stage: Int,
        /** 那天命中那一大节里的第一门课名（用于展示「因为哪门课才设」） */
        val courseName: String,
        /** 命中课为 null 时说明原因：「周六没课」「本周已停课」等 */
        val note: String,
        /** 是否被停课/调课规则剔除了早课 */
        val suspended: Boolean = false,
        /** 用户在弹窗里手动加的，不是自动算出来的 */
        val manual: Boolean = false,
    )

    /**
     * 列出未来 [days] 天每天的闹钟预测。
     *
     * 与 [plan] 共用同一套判据（第一大节有课用 alarmFirstTime、
     * 只有第二大节有课用 alarmSecondTime），所以这里显示的
     * 和实际会设的完全一致，不会出现「列表说没有、结果设了」。
     */
    fun upcoming(
        settings: AppSettings,
        courses: List<CourseBlock>,
        week: Int,
        days: Int = 7,
        today: LocalDate = LocalDate.now(),
        now: LocalDateTime = LocalDateTime.now(),
        holidays: Set<LocalDate> = emptySet(),
    ): List<Upcoming> {
        val out = ArrayList<Upcoming>(days)
        for (offset in 0 until days) {
            val day = today.plusDays(offset.toLong())
            if (day in holidays) {
                out += Upcoming(day, null, 0, "", "节假日，不设闹钟")
                continue
            }
            val dow = day.dayOfWeek.value
            val w = EffectiveCourses.currentWeek(settings, day)
            val dayCourses = courses.filter {
                it.onDate(day, w, w in 1..settings.termWeeks)
            }
            if (dayCourses.isEmpty()) {
                out += Upcoming(day, null, 0, "", if (dow >= 6) "周末没课" else "这天没课")
                continue
            }
            // 跟 plan() 保持同一套大节口径
            val hasMajor1 = dayCourses.any { it.startPeriod <= 2 && it.endPeriod >= 1 }
            val hasMajor2 = dayCourses.any { it.startPeriod <= 4 && it.endPeriod >= 3 }
            val stage = when {
                hasMajor1 -> 1
                hasMajor2 -> 2
                else -> 0
            }
            val majorRange = if (stage == 1) 1..2 else 3..4
            val name = dayCourses.firstOrNull {
                it.startPeriod <= majorRange.last && it.endPeriod >= majorRange.first
            }?.name.orEmpty()
            if (stage == 0) {
                out += Upcoming(day, null, 0, name, "前两大节都没课")
                continue
            }
            val hhmm = if (stage == 1) settings.alarmFirstTime else settings.alarmSecondTime
            val time = parseHhmm(hhmm)
            if (time == null) {
                out += Upcoming(day, null, 0, name, "时间格式不对：$hhmm")
                continue
            }
            val at = LocalDateTime.of(day, time)
            // 已经过去的时刻：这条今天不会响了
            if (!at.isAfter(now)) {
                out += Upcoming(day, null, 0, name, "该时刻已过")
                continue
            }
            out += Upcoming(day, at, stage, name, "")
        }
        return out
    }

    internal fun manualKey(at: LocalDateTime) = "schedr://alarm/manual/$at"
    internal fun acceptsManual(state: AlarmListStore.State, at: LocalDateTime, data: String?) =
        data == manualKey(at) && at in state.manual

    private fun fireIntent(context: Context, manual: LocalDateTime? = null, title: String = "上课提醒", at: LocalDateTime? = null): PendingIntent {
        val intent = Intent(context, ClassAlarmReceiver::class.java).setAction(ACTION_FIRE)
            .putExtra("title", title).putExtra("scheduled_at", at?.toString())
        if (manual != null) intent.data = Uri.parse(manualKey(manual))
        return PendingIntent.getBroadcast(context, REQ_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(context, REQ_CODE,
        Intent(context, com.schedule.rachelding.MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    internal enum class Registration { EXACT, APPROXIMATE, FAILED }

    internal fun register(exact: () -> Unit, approximate: () -> Unit): Registration = try {
        exact()
        Registration.EXACT
    } catch (_: Exception) {
        try { approximate(); Registration.APPROXIMATE } catch (_: Exception) { Registration.FAILED }
    }

    @SuppressLint("ScheduleExactAlarm")
    private fun schedule(context: Context, at: LocalDateTime, title: String, manual: Boolean): Registration {
        val am = context.getSystemService(AlarmManager::class.java) ?: return Registration.FAILED
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (millis <= System.currentTimeMillis()) return Registration.FAILED
        val pi = fireIntent(context, if (manual) at else null, title, at)
        return register({
            check(canScheduleExact(context))
            am.setAlarmClock(AlarmManager.AlarmClockInfo(millis, openApp(context)), pi)
        }, { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi) })
    }

    internal fun displayState(context: Context): AlarmListStore.State {
        val state = AlarmListStore(context).load().upcoming(LocalDateTime.now())
        val prefs = context.getSharedPreferences("class_alarm_state", Context.MODE_PRIVATE)
        val failed = prefs.getStringSet("manual_failed", emptySet()).orEmpty()
        val approximate = prefs.getStringSet("manual_approximate", emptySet()).orEmpty()
        val exact = prefs.getStringSet("manual_exact", emptySet()).orEmpty()
        return state.copy(manualStatus = state.manual.associateWith { at ->
            when (at.toString()) {
                in failed -> Registration.FAILED.name
                in approximate -> Registration.APPROXIMATE.name
                in exact -> Registration.EXACT.name
                else -> ""
            }
        })
    }

    private fun removeManualAt(context: Context, at: LocalDateTime) {
        context.getSystemService(AlarmManager::class.java)?.cancel(fireIntent(context, at))
    }

    private fun cancelAuto(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(fireIntent(context))
    }

    private fun notificationsReady(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = NotificationChannel(CHANNEL, "上课闹钟", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
            setSound(android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI,
                android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build())
        }
        nm.createNotificationChannel(channel)
        return NoteReminders.canNotify(context) && nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    @SuppressLint("MissingPermission")
    internal fun alert(context: Context, intent: Intent): Boolean {
        if (!notificationsReady(context)) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_notice).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX).setContentTitle(intent.getStringExtra("title") ?: "上课提醒")
            .setContentText("闹钟时间到了").setContentIntent(openApp(context)).setAutoCancel(true).build()
        manager.notify(intent.dataString ?: "auto", REQ_CODE, notification)
        return true
    }

    /** 是否已获得精确闹钟权限（Android 12+ 需要用户在设置里单独开）。 */
    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= 31) am.canScheduleExactAlarms() else true
    }

    /**
     * 跳转到「闹钟和提醒」权限设置页。
     *
     * Android 12+ 的 SCHEDULE_EXACT_ALARM 不是运行时权限，
     * 只能引导用户去系统设置里手动开，代码无法直接申请。
     */
    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        val intents = listOf(
            Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(Uri.parse("package:${context.packageName}")),
            Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM),
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:${context.packageName}")),
        )
        for (i in intents) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(i) }.isSuccess) return
        }
    }

    suspend fun reschedule(context: Context, store: SettingsStore, retry: Boolean = true): Boolean =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            scheduler.withLock { scheduleLocked(context.applicationContext, store, retry) }
        }

    suspend fun editList(context: Context, edit: (AlarmListStore) -> AlarmListStore.State): AlarmListStore.State =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val app = context.applicationContext
            scheduler.withLock {
                val list = AlarmListStore(app)
                val before = list.load()
                val after = edit(list)
                val removed = before.manual - after.manual.toSet()
                if (removed.isNotEmpty()) {
                    val clockMode = runCatching { SettingsStore(app).first().alarmMode == "clock" }.getOrDefault(false)
                    removed.forEach {
                        removeManualAt(app, it)
                        if (clockMode) runCatching { ClockAlarmWriter.removeManualAt(app, it) }
                    }
                }
                scheduleLocked(app, SettingsStore(app), true)
                displayState(app)
            }
        }

    private suspend fun scheduleLocked(ctx: Context, store: SettingsStore, retry: Boolean): Boolean {
        val settings = store.first()
        val now = LocalDateTime.now()
        val state = AlarmListStore(ctx).prune(now)
        val ready = notificationsReady(ctx)
        val today = now.toLocalDate()
        val courses = if (settings.autoAlarmEnabled) EffectiveCourses.range(ctx, settings, today) else emptyList()
        val holidays = if (settings.autoAlarmEnabled) holidayOffDates(ctx, today) else emptySet()
        val next = plan(settings, courses, EffectiveCourses.currentWeek(settings, today), settings.periodTimes(),
            today, now, state.skipped, state.skippedDows, holidays)
        val at = next.triggerAt
        val clockMode = settings.alarmMode == "clock"

        val manual: Map<LocalDateTime, Registration>
        val registered: Registration?
        val note: String
        if (clockMode) {
            // 系统时钟模式：闹钟写进系统「时钟」App，由它负责响铃；本 App 的 AlarmManager 让位。
            cancelAuto(ctx)
            manual = state.manual.associateWith { t ->
                if (ClockAlarmWriter.writeManual(ctx, t)) Registration.EXACT else Registration.FAILED
            }
            if (at != null) {
                val res = ClockAlarmWriter.writeAuto(ctx, at, next.title ?: "上课提醒")
                registered = if (res.ok) Registration.EXACT else Registration.FAILED
                note = if (res.ok) listOf(next.note, res.note).filter { it.isNotBlank() }.joinToString("\n")
                else "系统时钟写入失败：${res.note}"
            } else {
                ClockAlarmWriter.purgeAuto(ctx)
                registered = null
                note = if (settings.autoAlarmEnabled) next.note else ""
            }
        } else {
            manual = state.manual.associateWith { schedule(ctx, it, "手动闹钟", true) }
            registered = at?.let { schedule(ctx, it, next.title ?: "上课提醒", false) }
            note = when (registered) {
                null -> { cancelAuto(ctx); if (settings.autoAlarmEnabled) next.note else "" }
                Registration.EXACT -> next.note
                Registration.APPROXIMATE -> next.note + "（非精确，可能延迟）"
                Registration.FAILED -> { cancelAuto(ctx); "闹钟登记失败，请检查系统权限并重试" }
            }
        }
        fun times(status: Registration) = manual.filterValues { it == status }.keys.map { it.toString() }.toSet()
        val failedManual = manual.values.count { it == Registration.FAILED }
        ctx.getSharedPreferences("class_alarm_state", Context.MODE_PRIVATE).edit()
            .remove("pending_at").remove("pending_label")
            .putString("planned_at", at?.toString()).putString("registration", registered?.name)
            .putString("registered_at", at?.takeUnless { registered == Registration.FAILED }?.toString())
            .putStringSet("manual_failed", times(Registration.FAILED))
            .putStringSet("manual_approximate", times(Registration.APPROXIMATE))
            .putStringSet("manual_exact", times(Registration.EXACT))
            .putInt("manual_failures", failedManual).apply()
        val text = listOfNotNull(note.takeIf { it.isNotBlank() },
            if (!clockMode && !ready && (at != null || state.manual.isNotEmpty())) "通知已关闭，到点无法提醒" else null,
            if (failedManual > 0) "$failedManual 条手动闹钟登记失败" else null).joinToString("\n")
        val exact = canScheduleExact(ctx)
        if (text != settings.alarmTodayNote) store.setAlarmTodayNote(text)
        if (exact != settings.alarmExactPermissionOk) store.setAlarmExactOk(exact)
        val ok = registered != Registration.FAILED && failedManual == 0
        if (!ok && retry) AlarmRepairWorker.enqueue(ctx)
        return ok
    }

    /** Check the actual date again so a pending broadcast cannot resurrect a skipped class. */
    internal suspend fun onFire(app: Context, intent: Intent, store: SettingsStore) = scheduler.withLock {
        val at = intent.getStringExtra("scheduled_at")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        val now = LocalDateTime.now()
        val manual = intent.data != null
        val prefs = app.getSharedPreferences("class_alarm_state", Context.MODE_PRIVATE)
        val key = if (manual) "last_manual" else "last_auto"
        if (at != null && !at.isAfter(now) && at.toLocalDate() == now.toLocalDate() &&
            prefs.getString(key, null) != at.toString()) {
            val alarms = AlarmListStore(app)
            val state = alarms.load()
            val allowed = if (manual) acceptsManual(state, at, intent.dataString) else {
                val settings = store.first()
                val day = at.toLocalDate()
                settings.autoAlarmEnabled && plan(settings, EffectiveCourses.range(app, settings, day),
                    EffectiveCourses.currentWeek(settings, day), settings.periodTimes(), day, at.minusNanos(1),
                    state.skipped, state.skippedDows, holidayOffDates(app, day)).triggerAt == at
            }
            if (allowed) {
                val posted = runCatching { alert(app, intent) }.getOrDefault(false)
                prefs.edit().putString(key, at.toString())
                    .putLong("${key}_received", System.currentTimeMillis())
                    .putBoolean("${key}_posted", posted).apply()
                if (manual) alarms.removeManual(at)
            }
        }
        scheduleLocked(app, store, true)
    }

    /** 后台线程调用版，供广播接收器等非协程环境使用。 */
    fun rescheduleBlocking(context: Context, store: SettingsStore) {
        runBlocking { runCatching { reschedule(context, store) } }
    }

    /** 在协程作用域里异步调用，不阻塞调用方。 */
    fun rescheduleAsync(context: Context, store: SettingsStore) {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { reschedule(context, store) }
        }
    }

    fun parseHhmm(text: String): LocalTime? = runCatching {
        val parts = text.trim().split(":")
        if (parts.size != 2) return@runCatching null
        LocalTime.of(parts[0].toInt(), parts[1].toInt())
    }.getOrNull()
}

class ClassAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val fire = action == "com.schedule.rachelding.CLASS_ALARM_FIRE"
        if (!fire && action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED,
                "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")) return
        val app = context.applicationContext as? com.schedule.rachelding.TimetableApp ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                kotlinx.coroutines.withTimeout(20_000L) {
                    if (fire) ClassAlarm.onFire(app, intent, app.container.settings)
                    else ClassAlarm.reschedule(app, app.container.settings)
                }
            } catch (e: Exception) {
                AlarmRepairWorker.enqueue(app)
                android.util.Log.w("ClassAlarm", "无法重排闹钟", e)
            } finally { pending.finish() }
        }
    }
}
