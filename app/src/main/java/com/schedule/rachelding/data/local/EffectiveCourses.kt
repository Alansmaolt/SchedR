package com.schedule.rachelding.data.local

import android.content.Context
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.applyAdjustments
import com.schedule.rachelding.data.model.onDate
import com.schedule.rachelding.data.model.startClock
import java.time.LocalDate

/**
 * 「本周实际要上的课」统一入口。
 *
 * ── 为什么需要这一层 ────────────────────────────────────────────────
 * 原来只有 UI（AgendaScreen / ScheduleScreen）调 applyAdjustments 处理停课与调课，
 * 三个通知链路全都只用了 mergedCourses：
 *
 *   ClassNoticeService     常驻通知「即将上课」
 *   ClassAlarm             精确闹钟
 *   ClassNoticeBootReceiver 开机重建
 *
 * 于是出现在主人截图里的那个 bug：**课已经停掉了，通知照样提示「3 分钟后上课」**，
 * 点进去课表那一格却是「已停课」占位 —— 两边口径不一致。
 *
 * ── 这一层做什么 ───────────────────────────────────────────────────
 *   ① mergedCourses：教务缓存 + 手动添加的课
 *   ② applyAdjustments：剔除本周被停课的、把调课挪到新位置
 *   ③ 只保留「不是占位」的条目 —— 占位是给 UI 点进去撤销用的，
 *      通知和闹钟不该把它们当成真课
 *
 */
object EffectiveCourses {
    fun termStart(settings: AppSettings): LocalDate {
        val fallback = TermCalculator.autoTerm()
        val term = com.schedule.rachelding.data.TermSpec(
            settings.lastXnm.takeIf { it > 0 } ?: fallback.xnm,
            settings.lastTerm.takeIf { it > 0 } ?: fallback.term,
        )
        return settings.termStartFor(term)
    }

    fun currentWeek(settings: AppSettings, day: LocalDate = LocalDate.now()): Int =
        TermCalculator.rawWeekOf(termStart(settings), day)

    /** Resolve every affected week independently. One-off exams keep their calendar date. */
    /** A single semester view for the agenda, widgets and statistics. Keep disjoint weeks intact. */
    fun semester(
        settings: AppSettings, courses: List<CourseBlock>,
        adjustments: List<com.schedule.rachelding.data.model.CourseAdjustment>,
    ): List<CourseBlock> {
        val visible = courses.filterNot { it.stableKey in settings.hiddenCourses }
        val ordinary = visible.filter { it.exam == null }
        val weeks = linkedMapOf<CourseBlock, MutableSet<Int>>()
        for (week in 1..settings.termWeeks) {
            for (entry in applyAdjustments(ordinary, adjustments, week)) {
                val course = entry.course
                if (!entry.isPlaceholder && course.coversWeek(week) && course.stableKey !in settings.hiddenCourses) {
                    weeks.getOrPut(course.copy(weeks = emptyList())) { linkedSetOf() }.add(week)
                }
            }
        }
        return weeks.map { (course, active) -> course.copy(weeks = active.toList()) } + visible.filter { it.exam != null }
    }

    fun onDay(courses: List<CourseBlock>, day: LocalDate, start: LocalDate, settings: AppSettings): List<CourseBlock> {
        val week = TermCalculator.rawWeekOf(start, day)
        val periods = settings.periodTimes()
        return courses.filter { it.onDate(day, week, week in 1..settings.termWeeks) }.sortedBy { it.startClock(periods) }
    }

    fun range(
        settings: AppSettings, courses: List<CourseBlock>,
        adjustments: List<com.schedule.rachelding.data.model.CourseAdjustment>,
        today: LocalDate = LocalDate.now(), days: Int = 8,
    ): List<CourseBlock> {
        val start = termStart(settings)
        val visible = courses.filterNot { it.stableKey in settings.hiddenCourses }
        val classes = visible.filter { it.exam == null }
        val weeks = (0 until days).map { TermCalculator.rawWeekOf(start, today.plusDays(it.toLong())) }
            .distinct().filter { it in 1..settings.termWeeks }
        return visible.filter { it.exam != null } + weeks.flatMap { week ->
            applyAdjustments(classes, adjustments, week).filterNot { it.isPlaceholder }
                .map { it.course }.filter { it.coversWeek(week) && it.stableKey !in settings.hiddenCourses }
                .map { it.copy(weeks = listOf(week)) }
        }
    }

    fun range(context: Context, settings: AppSettings, today: LocalDate = LocalDate.now()): List<CourseBlock> =
        range(settings, mergedCourses(ScheduleCache(context).load(settings), settings),
            CourseAdjustmentStore(context, settings.courseScope).load(), today)

    /**
     * 取「本周真正要上」的课。
     *
     * 与 UI 的区别：UI 需要占位（让用户能点进去撤销停课），
     * 通知/闹钟只需要真课，所以这里把占位全部滤掉。
     *
     * @param week 指定周次；传 null 表示按系统当前日期自动推算
     */
    fun forWeek(
        context: Context,
        settings: AppSettings,
        week: Int? = null,
    ): List<CourseBlock> {
        val ctx = context.applicationContext

        // ① 教务缓存 + 手动添加
        val merged = mergedCourses(
            runCatching { ScheduleCache(ctx).load(settings) }.getOrNull(),
            settings,
        )
        if (merged.isEmpty()) return emptyList()

        // ② 停课 / 调课规则
        val adjustments = runCatching {
            CourseAdjustmentStore(ctx, settings.courseScope).load()
        }.getOrDefault(emptyList())

        val w = week ?: currentWeek(settings)

        // ③ 套规则，并把占位滤掉。
        //
        //   两个「不做」的条件都要显式处理，且都必须继续往下走去滤 hiddenCourses：
        //     · adjustments 为空   → 没有规则可套，用原列表
        //     · w <= 0（周次未知） → 不能套 applyAdjustments，
        //       因为它内部按 coversWeek(week) 判断，传 0 会把所有课当成「本周不上」，
        //       通知会全部消失。这时保持「全部课程都算本周」的旧行为。
        val afterAdjust = if (adjustments.isEmpty() || w <= 0) {
            merged
        } else {
            applyAdjustments(merged, adjustments, w)
                .filterNot { it.isPlaceholder }
                .map { it.course }
        }

        // ④ 永久隐藏（hiddenCourses）也要滤掉 —— 与停课同属「这门课这周不上」，
        //    原来通知链路只调 mergedCourses，连这一层都漏了：
        //    用户在课表里长按隐藏掉的课，照样会收到「即将上课」。
        //
        //    注意 stableKey 含 dayOfWeek / startPeriod / endPeriod，
        //    所以调课产生的新位置 stableKey 与原位不同 ——
        //    隐藏原位不会连带隐藏调课后的新位置，这是想要的行为。
        return if (settings.hiddenCourses.isEmpty()) {
            afterAdjust
        } else {
            afterAdjust.filterNot { it.stableKey in settings.hiddenCourses }
        }
    }

    /**
     * 某一节具体的课是否已被本周停课 / 调走。
     *
     * 用于「已经排出去的闹钟」在响之前二次校验：
     * 用户可能在上课前一分钟把课停了，那时闹钟已经写好，必须能拦住。
     */
    fun isCancelled(
        context: Context,
        settings: AppSettings,
        course: CourseBlock,
        week: Int? = null,
    ): Boolean {
        val w = week ?: currentWeek(settings)
        if (w <= 0) return false
        val adjustments = runCatching {
            CourseAdjustmentStore(context.applicationContext, settings.courseScope).load()
        }.getOrDefault(emptyList())
        if (adjustments.isEmpty()) return false
        return adjustments.any {
            it.week == w && it.courseKey == course.stableKey &&
                (it.isSuspend || it.isMove)
        }
    }
}
