package com.schedule.rachelding.data.local

import com.schedule.rachelding.data.model.CachedSchedule
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.asCourse
import com.schedule.rachelding.data.model.forSchool
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.TermSpec
import java.time.LocalDate

/**
 * 「教务课表 + 用户手动添加的课程 / 用户对教务课的覆盖」统一合并入口。
 *
 * ── 为什么需要这个函数 ─────────────────────────────────────────────
 * [AppSettings.customCourses] 是本地数据，不在 [CachedSchedule] 里，
 * 而 [CachedSchedule.courses] 只有教务同步下来的课。
 *
 * 结果是每个「取课的地方」都要自己记得拼一次 `+ settings.customCourses`。
 * 事实上只有课表页记得（ScheduleScreen:209），其余三个地方全漏了：
 *
 *   · 日程页（AgendaScreen）  —— 今天有手动课但不显示
 *   · 桌面小组件（WidgetData）—— 今天格子里看不到手动课
 *   · 上课提醒（ClassNoticeService）—— 手动课不会提醒
 *
 * 新建这门课的人看到的表现就是「加了课，日程/小组件都没有」。
 *
 * 所以把拼接收敛到一处，所有取课点一律走这里。以后再加取课的地方，
 * 只要调用这个函数就不会再漏。
 *
 * 以原课程键匹配覆盖项，旧记录只在时段唯一时回退到名称匹配。
 * @param schedule 教务课表缓存，可为 null（还没同步过）
 * @param settings 本地设置，里面带着手动课程（含编辑产生的覆盖版）
 */
fun mergedCourses(schedule: CachedSchedule?, settings: AppSettings, termStart: LocalDate? = null): List<CourseBlock> {
    val courses = ordinaryCourses(schedule, settings)
    if (settings.manualExams.isEmpty() && settings.schoolExams.isEmpty()) return courses
    val start = termStart ?: settings.termStartFor(schedule?.takeIf { it.xnm > 0 }?.let { TermSpec(it.xnm, it.term) }
        ?: if (settings.lastXnm > 0 && settings.lastTerm > 0) TermSpec(settings.lastXnm, settings.lastTerm)
        else TermCalculator.autoTerm())
    val periods = settings.periodTimes()
    // 手动补录的考试后来在教务发布时只提醒一次，保留本地座位和考场。
    val exams = (settings.manualExams.forSchool(settings.baseUrl) + settings.schoolExams).distinctBy {
        Triple(it.course.filterNot(Char::isWhitespace), it.day, it.start)
    }
    return courses + exams.map { it.asCourse(start, periods) }
}

/** 期末考试可能排在最后一周教学周之后，只延长可选周，不延长常规课程。 */
fun AppSettings.displayWeeks(start: LocalDate): Int = (manualExams.forSchool(baseUrl) + schoolExams).mapNotNull {
    TermCalculator.weekOf(start, it.date).takeIf { w -> w in 1..26 }
}.maxOrNull()?.coerceAtLeast(termWeeks) ?: termWeeks

private fun ordinaryCourses(schedule: CachedSchedule?, settings: AppSettings): List<CourseBlock> {
    val official = schedule?.courses.orEmpty()
    // 没有手动课程时直接返回原列表，不额外拷一份，保持原来的快路径
    if (settings.customCourses.isEmpty()) return official

    val byKey = settings.customCourses.filter { it.originalKey.isNotBlank() }.associateBy { it.originalKey }
    val legacy = settings.customCourses.filter { it.originalKey.isBlank() }.groupBy { overrideKey(it.toCourseBlock()) }
    val counts = official.groupingBy(::overrideKey).eachCount()
    val used = mutableSetOf<com.schedule.rachelding.data.model.CustomCourse>()
    val merged = official.map { course ->
        val key = overrideKey(course)
        val edit = byKey[course.stableKey] ?: legacy[key]?.singleOrNull()?.takeIf { counts[key] == 1 }
            ?: return@map course
        used += edit
        edit.toCourseBlock().copy(campus = edit.campus ?: course.campus, className = course.className,
            originalKey = course.stableKey, isOneOff = course.isOneOff)
    }
    return merged + settings.customCourses.filterNot { it in used }.map { it.toCourseBlock() }
}

/** 覆盖判定的键：同一门课的同一次排课位 */
private fun overrideKey(c: CourseBlock): String =
    "${c.name}|${c.dayOfWeek}|${c.startPeriod}|${c.endPeriod}"
