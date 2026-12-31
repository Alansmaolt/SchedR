package com.schedule.rachelding.notify

import android.content.Context
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.data.model.endClock
import com.schedule.rachelding.data.model.onDate
import com.schedule.rachelding.data.model.startClock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 上课提醒的「通知内容」状态机。
 *
 * 数据口径（不变）：教务课 + 手动添加课（由调用方用 mergedCourses / EffectiveCourses 取好，
 * 停课/调课、隐藏课已剔除）；考试优先；跨天时往前看 7 天给出「今天没有课了」。
 *
 * 2026-12 重构：
 *   · 驱动从「前台服务 30 秒轮询」改成「AlarmManager 精确排程 + 实况通知」，
 *     状态机本身仍由本对象负责（[ClassNoticeScheduler] 调 [compute]）。
 *   · 新增 [State.occurrenceKey] / [State.startAtMs] / [State.shortText] / [State.live]，
 *     供灵动岛/实况样式与「知道了」记忆使用。
 *   · 课前窗口与上课中分别受「课前提醒」「上课提醒」两个开关控制（下课提醒已去掉）。
 */
object ClassNotice {

    enum class Kind { BEFORE, ONGOING, NEXT, IDLE }

    /**
     * 一条通知要展示的全部内容，与 Android API 解耦，便于离线单测。
     *
     * @param alert true 表示这一条是「到点那一下」（进入课前窗口 / 上课时刻），要响铃震动；
     *              false 表示静默的进度/常驻更新
     * @param progress 0f..1f：BEFORE 是课前窗口已走过的比例，ONGOING 是本节课已走过的比例
     * @param remainingMinutes BEFORE 距离上课的分钟数；ONGOING 距离下课的分钟数；NEXT 距离上课
     */
    data class State(
        val kind: Kind,
        val title: String,
        val body: String,
        val bigText: String,
        val alert: Boolean,
        val progress: Float? = null,
        val remainingMinutes: Long = 0L,
        /** 这一次课的稳定键（日期|stableKey|开始毫秒），用于「已响过」「知道了」记忆。 */
        val occurrenceKey: String = "",
        val startAtMs: Long = 0L,
        val endAtMs: Long = 0L,
        /** 实况胶囊短文本（≤7 字）：课前「N分后」、上课中「第1/2节 / 上课中 / 课间」。 */
        val shortText: String = "",
        /** 是否用灵动岛/实况样式（课前窗口、上课中、课间）；NEXT/IDLE 走普通静默常驻通知。 */
        val live: Boolean = false,
        /**
         * 倒计时目标（毫秒）：BEFORE = 上课时刻；ONGOING 某一节 = 本节结束；
         * 课间 = 下一节开始；考试 = 考试结束。0 表示不启用倒计时。
         */
        val untilMs: Long = 0L,
    )

    // ------------------------------------------------------------------ 计算

    /**
     * 学期起始日。
     *
     * 这里修掉了 1.5.3 的一个硬伤：`termStartEpochDay` 只在「自动模式 + 手动选过」
     * 时才写入 DataStore，绝大多数装机状态里它是 0。旧代码 `?: return` 直接放弃排程，
     * 导致一条提醒都不生成。现在改成用 lastXnm/lastTerm 或校历规则兜底推算。
     */
    fun resolveTermStart(settings: AppSettings): LocalDate =
        com.schedule.rachelding.data.local.EffectiveCourses.termStart(settings)

    fun weekOf(termStart: LocalDate, day: LocalDate): Int = TermCalculator.rawWeekOf(termStart, day)

    /**
     * 某天该上的课，已按开始节次排序，并过滤隐藏课程与不覆盖当周的课。
     *
     * [holidays]：法定放假的日期。课表按「星期几 + 周次」算，不认节假日，
     * 不传这一项的话元旦、春节照样会出「3 分钟后上课」的通知。
     */
    fun coursesOn(
        courses: List<CourseBlock>,
        settings: AppSettings,
        day: LocalDate,
        holidays: Set<LocalDate> = emptySet(),
    ): List<CourseBlock> {
        if (day in holidays) return emptyList()
        val termStart = resolveTermStart(settings)
        val week = weekOf(termStart, day)
        val pts = settings.periodTimes()
        return courses.filter {
            it.onDate(day, week, week in 1..settings.termWeeks) && it.stableKey !in settings.hiddenCourses
        }.sortedBy { it.startClock(pts) }
    }

    /**
     * 按「现在」算出通知内容。返回 null 表示没有任何可展示的内容，
     * 此时应把通知撤下（而不是留一条空壳）。
     *
     * @param now 本地墙上时间；测试时传入固定值
     * @param dismissedKeys 用户点过「知道了」的 occurrenceKey（最多保留 24 个）
     */
    fun compute(
        now: LocalDateTime,
        courses: List<CourseBlock>,
        pts: List<PeriodTime>,
        settings: AppSettings,
        dismissedKeys: Set<String> = emptySet(),
        /** 法定放假的日期（博主从 HolidayRepo 取，见 ClassAlarm.holidayOffDates） */
        holidays: Set<LocalDate> = emptySet(),
    ): State? {
        if (courses.isEmpty() || pts.isEmpty()) return null

        val advance = settings.classReminderAdvanceMinutes.coerceIn(0, 120).toLong()
        val today = now.toLocalDate()
        val zone = ZoneId.systemDefault()
        val todayCourses = coursesOn(courses, settings, today, holidays)

        fun startOf(c: CourseBlock) = c.startClock(pts)?.let(today::atTime)
        fun endOf(c: CourseBlock) = c.endClock(pts)?.let(today::atTime)
        fun toMs(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
        fun keyOf(c: CourseBlock, start: LocalDateTime) = "$today|${c.stableKey}|${toMs(start)}"

        // 撞课时优先显示正在考试或进入提醒窗口的考试。
        val imminentExam = todayCourses.firstOrNull { c ->
            if (c.exam == null) return@firstOrNull false
            val start = startOf(c) ?: return@firstOrNull false
            start.isAfter(now) && settings.classReminderBefore &&
                advance > 0 && !start.isAfter(now.plusMinutes(advance)) &&
                keyOf(c, start) !in dismissedKeys
        }
        // ★「上课提醒」开关现在真的管用了：关掉它，上课中不再出状态（自然退到 NEXT/IDLE）。
        val ongoing = if (!settings.classReminderOnStart) null else todayCourses
            .sortedBy { it.exam == null }
            .firstOrNull { c ->
                if (imminentExam != null && c.exam == null) return@firstOrNull false
                val s = startOf(c) ?: return@firstOrNull false
                val e = endOf(c) ?: return@firstOrNull false
                keyOf(c, s) !in dismissedKeys && !now.isBefore(s) && now.isBefore(e)
            }
        if (ongoing != null) {
            val s = startOf(ongoing)
            val e = endOf(ongoing)
            if (s != null && e != null) {
                val total = ChronoUnit.MINUTES.between(s, e).coerceAtLeast(1)
                val passed = ChronoUnit.MINUTES.between(s, now).coerceIn(0, total)
                val leftAll = total - passed
                val progress = (passed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                val place = ongoing.place.ifBlank { "地点待定" }
                val occurrence = keyOf(ongoing, s)

                // 考试：整段考试时间一条，不分小节（与之前一致）。
                val exam = ongoing.exam
                if (exam != null) {
                    return State(
                        kind = Kind.ONGOING,
                        title = "考试中 · ${exam.course}",
                        body = "$place · 还剩 $leftAll 分钟",
                        bigText = buildDetail(ongoing, s, e) + "\n已过 $passed 分钟，共 $total 分钟",
                        alert = passed <= 1L,
                        progress = progress,
                        remainingMinutes = leftAll,
                        occurrenceKey = occurrence,
                        startAtMs = toMs(s),
                        endAtMs = toMs(e),
                        untilMs = toMs(e),
                        shortText = "考试中",
                        live = true,
                    )
                }

                // 普通课程：和首页日程卡同一套小节粒度 ——
                //   某节进行中 → 「第x/y节 · 还有 N 分钟本节下课 / 下课」（倒计时到本节结束）
                //   两节之间   → 「课间休息 · 还有 N 分钟上第 y 节」（倒计时到下一节开始）
                //   进度条始终画整门课（课间停在半途是合理的）。
                val startP = ongoing.startPeriod
                val endP = ongoing.endPeriod
                val multi = endP > startP
                val totalP = (endP - startP + 1).coerceAtLeast(1)
                fun periodStart(p: Int): LocalDateTime? = pts.getOrNull(p - 1)
                    ?.let { today.atTime(it.startHour, it.startMinute) }
                fun periodEnd(p: Int): LocalDateTime? = pts.getOrNull(p - 1)
                    ?.let { today.atTime(it.endHour, it.endMinute) }
                // 剩余分钟：秒级向上取整（和首页日程卡 minutesUntil 一致）
                fun minutesTo(target: LocalDateTime): Long =
                    (java.time.Duration.between(now, target).toMillis() + 59_999L)
                        .div(60_000L).coerceAtLeast(0L)

                var inPeriod = 0
                var nextPeriodStart: LocalDateTime? = null
                for (p in startP..endP) {
                    val ps = periodStart(p) ?: continue
                    val pe = periodEnd(p) ?: continue
                    if (!now.isBefore(ps) && now.isBefore(pe)) { inPeriod = p; break }
                    if (now.isBefore(ps) && nextPeriodStart == null) nextPeriodStart = ps
                }

                if (inPeriod != 0) {
                    val pe = periodEnd(inPeriod) ?: e
                    val mins = minutesTo(pe)
                    val idx = (inPeriod - startP + 1).coerceIn(1, totalP)
                    val suffix = if (inPeriod == endP) "下课" else "本节下课"
                    val periodLabel = if (multi) "第${idx}/${totalP}节" else ""
                    return State(
                        kind = Kind.ONGOING,
                        title = "正在上课 · ${ongoing.name}",
                        body = listOfNotNull(
                            periodLabel.takeIf { it.isNotBlank() },
                            place,
                            "还有 $mins 分钟$suffix",
                        ).joinToString(" · "),
                        bigText = buildDetail(ongoing, s, e) + "\n已过 $passed 分钟，共 $total 分钟" +
                            (if (multi) " · $periodLabel" else ""),
                        alert = passed <= 1L,
                        progress = progress,
                        remainingMinutes = mins,
                        occurrenceKey = occurrence,
                        startAtMs = toMs(s),
                        endAtMs = toMs(e),
                        untilMs = toMs(pe),
                        shortText = if (multi) periodLabel else "上课中",
                        live = true,
                    )
                }

                val ns = nextPeriodStart
                if (ns != null) {
                    val mins = minutesTo(ns)
                    var np = startP
                    for (p in startP..endP) {
                        val ps = periodStart(p) ?: continue
                        if (!ps.isBefore(ns) && ps.isBefore(ns.plusSeconds(1))) { np = p; break }
                    }
                    val idx = (np - startP + 1).coerceIn(1, totalP)
                    return State(
                        kind = Kind.ONGOING,
                        title = "课间休息 · ${ongoing.name}",
                        body = listOfNotNull(
                            if (multi) "下一节 第${idx}/${totalP}节" else null,
                            place,
                            "还有 $mins 分钟上第${idx}节",
                        ).joinToString(" · "),
                        bigText = buildDetail(ongoing, s, e) + "\n课间休息 · 第${idx}/${totalP}节还有 $mins 分钟开始",
                        alert = false,
                        progress = progress,
                        remainingMinutes = mins,
                        occurrenceKey = occurrence,
                        startAtMs = toMs(s),
                        endAtMs = toMs(e),
                        untilMs = toMs(ns),
                        shortText = "课间",
                        live = true,
                    )
                }

                // 兜底（理论上不会到）：按整门课结束算
                return State(
                    kind = Kind.ONGOING,
                    title = "正在上课 · ${ongoing.name}",
                    body = "$place · 还剩 $leftAll 分钟",
                    bigText = buildDetail(ongoing, s, e) + "\n已过 $passed 分钟，共 $total 分钟",
                    alert = passed <= 1L,
                    progress = progress,
                    remainingMinutes = leftAll,
                    occurrenceKey = occurrence,
                    startAtMs = toMs(s),
                    endAtMs = toMs(e),
                    untilMs = toMs(e),
                    shortText = "上课中",
                    live = true,
                )
            }
        }

        // 2) 今天还没开始的课里最近的一节（跳过已「知道了」的课）
        val upcoming = imminentExam?.let { it to requireNotNull(startOf(it)) } ?: todayCourses
            .mapNotNull { c -> startOf(c)?.let { c to it } }
            .filter { it.second.isAfter(now) && keyOf(it.first, it.second) !in dismissedKeys }
            .minByOrNull { it.second }

        if (upcoming != null) {
            val (course, startAt) = upcoming
            val endAt = endOf(course) ?: startAt
            val untilStart = ChronoUnit.MINUTES.between(now, startAt)
            val isBeforeWindow = settings.classReminderBefore && advance > 0 && untilStart <= advance
            val progressInWindow = if (isBeforeWindow) {
                ((advance - untilStart).coerceAtLeast(0).toFloat() / advance.toFloat()).coerceIn(0f, 1f)
            } else null
            return State(
                kind = if (isBeforeWindow) Kind.BEFORE else Kind.NEXT,
                title = if (isBeforeWindow) {
                    if (course.exam != null) "即将考试 · ${course.exam.course} · $untilStart 分钟后" else "即将上课 · $untilStart 分钟后"
                } else {
                    "下一节 · ${course.name}"
                },
                body = listOfNotNull(
                    startAt.toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) },
                    course.place.takeIf { it.isNotBlank() },
                    "还有 $untilStart 分钟",
                ).joinToString(" · "),
                bigText = buildDetail(course, startAt, endAt),
                alert = isBeforeWindow,
                progress = progressInWindow,
                remainingMinutes = untilStart,
                occurrenceKey = keyOf(course, startAt),
                startAtMs = toMs(startAt),
                endAtMs = toMs(endAt),
                shortText = if (isBeforeWindow) "${untilStart}分后" else "",
                live = isBeforeWindow,
                untilMs = if (isBeforeWindow) toMs(startAt) else 0L,
            )
        }

        // 3) 今天没课了：往后找 7 天内的下一节
        val next = (1..7).firstNotNullOfOrNull { offset ->
            val day = today.plusDays(offset.toLong())
            val list = coursesOn(courses, settings, day, holidays)
            list.firstOrNull()?.let { day to it }
        }
        if (next == null) return null

        val (day, course) = next
        val dayLabel = weekdayLabel(day.dayOfWeek.value)
        val timeText = course.startClock(pts)?.toString().orEmpty()
        return State(
            kind = Kind.IDLE,
            title = "今天没有课了",
            body = listOfNotNull(
                "$dayLabel $timeText",
                course.name,
                course.place.takeIf { it.isNotBlank() },
            ).joinToString(" · "),
            bigText = "$dayLabel $timeText · ${course.name}" +
                course.place.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty(),
            alert = false,
        )
    }

    private fun buildDetail(course: CourseBlock, start: LocalDateTime, end: LocalDateTime): String {
        val time = "%02d:%02d–%02d:%02d".format(
            start.hour, start.minute, end.hour, end.minute,
        )
        return listOfNotNull(
            course.name,
            time,
            course.place.takeIf { it.isNotBlank() },
            course.teacher.takeIf { it.isNotBlank() },
        ).joinToString("\n")
    }

    private fun weekdayLabel(value: Int): String = when (value) {
        1 -> "周一"
        2 -> "周二"
        3 -> "周三"
        4 -> "周四"
        5 -> "周五"
        6 -> "周六"
        7 -> "周日"
        else -> ""
    }
}

/**
 * 读取设置的极薄封装。
 *
 * 给 Service / BroadcastReceiver / 小组件这类拿不到 ViewModel 的地方用：
 * 应用进程被重建时也能独立读到设置（DataStore first() 是挂起函数，调用方按需 runBlocking）。
 */
internal object SettingsStoreHolder {
    suspend fun load(context: Context): AppSettings? = runCatching {
        SettingsStore(context.applicationContext).first()
    }.getOrNull()
}
