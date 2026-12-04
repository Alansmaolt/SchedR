package com.schedule.rachelding.data.local

import com.schedule.rachelding.data.model.CachedSchedule
import com.schedule.rachelding.data.model.CourseBlock

/**
 * 「教务课表 + 用户手动添加的课程」的统一合并入口。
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
 * @param schedule 教务课表缓存，可为 null（还没同步过）
 * @param settings 本地设置，里面带着手动课程
 */
fun mergedCourses(schedule: CachedSchedule?, settings: AppSettings): List<CourseBlock> {
    val official = schedule?.courses.orEmpty()
    // 没有手动课程时直接返回原列表，不额外拷一份，保持原来的快路径
    if (settings.customCourses.isEmpty()) return official
    return official + settings.customCourses.map { it.toCourseBlock() }
}
