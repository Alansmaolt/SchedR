package com.schedule.rachelding.data

import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.URP_BASE_URL
import com.schedule.rachelding.data.local.WZZY_BASE_URL
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.schedule.rachelding.data.local.displayWeeks
import com.schedule.rachelding.data.local.mergedCourses
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.notify.ClassAlarm
import com.schedule.rachelding.notify.ClassNotice
import com.schedule.rachelding.ui.schedule.cardPositions
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class ExamScheduleTest {
    private val monday = LocalDate.of(2026, 12, 14)
    private val exam = ManualExam("manual", "数学", monday.toEpochDay(), 540, 660, "A1", "23")
    private val settings = AppSettings(manualExams = listOf(exam), autoAlarmEnabled = true,
        alarmFirstTime = "06:55", alarmSecondTime = "08:35", termStartEpochDay = monday.toEpochDay())
    private val pts = defaultPeriodTimes()

    @Test fun oldManualExamsStayInTianjinEvenWhenUpgradingFromWuzhouStudyTab() {
        val old = Json.decodeFromString<List<ManualExam>>(
            """[{"id":"old","course":"数学","day":${monday.toEpochDay()},"start":540,"end":660}]""")
        assertTrue(old.forSchool(WZZY_BASE_URL).isEmpty())
        val original = old.forSchool(URP_BASE_URL + "/").single()
        val wz = original.copy(manualSchool = WZZY_BASE_URL, course = "历史", day = original.day + 112)
        val both = Json.decodeFromString<List<ManualExam>>(Json.encodeToString(old.changed(wz, false)))
        val studyWz = settings.copy(studyBaseUrl = WZZY_BASE_URL, manualExams = both)
        assertEquals(listOf(wz), both.forSchool(studyWz.studyBaseUrl))
        assertEquals(original, mergedCourses(null, studyWz, monday).single().exam)
        assertEquals(studyWz.termWeeks, studyWz.displayWeeks(monday))
        val scheduleWz = studyWz.copy(baseUrl = WZZY_BASE_URL)
        assertEquals(wz, mergedCourses(null, scheduleWz, monday).single().exam)
        assertEquals(17, scheduleWz.copy(termWeeks = 16).displayWeeks(monday))
        assertEquals(old, both.changed(wz.copy(place = "C1"), false).changed(wz, true))
    }

    @Test fun tguEmptyIsExamOnlyAndDoesNotMatchErrors() {
        val html = "<div class='alert alert-success'>× 还没有和你相关的<b>考试信息</b>！</div>"
        assertTrue(SchoolReports.confirmedEmpty(html, true))
        assertFalse(SchoolReports.confirmedEmpty(html, false))
        assertFalse(SchoolReports.confirmedEmpty("<script>还没有和你相关的考试信息！</script>", true))
        assertFalse(SchoolReports.confirmedEmpty("<p>没有权限</p>$html", true))
    }

    @Test fun parseTwoSchoolsAndSplitColumns() {
        val row = SchoolReports.urp("""<table><tr><th>考试课程</th><th>考试日期</th><th>开考时间</th>
            <th>结束时间</th><th>考场</th></tr><tr><td>数学</td><td>2026-12-14</td>
            <td>09:00</td><td>11:00</td><td>A1</td></tr></table>""", true).getJSONObject(0)
        val a = ExamSchedule.parse(row.field("course"), row.field("time_text"), row.field("place"), "23")!!
        val b = ExamSchedule.fromTable(listOf("课程名称", "考试日期", "考试时间", "考场", "座位号"),
            listOf(listOf("数学", "2026年12月14日", "09：00～11：00", "A1", "23"))).single()
        assertEquals(exam.copy(id = a.id), a)
        assertEquals(a, b)
        assertNull(ExamSchedule.parse("数学", "2026-12-14 时间待定", "", ""))
        assertNull(ExamSchedule.parse("数学", "2026-12-14 09:00", "", ""))
        assertEquals(2027, ExamSchedule.parse("数学", "01-03 09:00-10:40", "", "", monday)!!.date.year)
    }

    @Test fun periodsUseCustomScheduleAndMinutesRecomputeSpan() {
        val custom = listOf(PeriodTime(1, 8, 10, 8, 55), PeriodTime(2, 9, 0, 9, 45), PeriodTime(3, 10, 0, 10, 45))
        assertEquals(490 to 585, custom.examMinutes(1..2))
        assertEquals(1..2, examPeriods(490, 600, custom))
        assertEquals(2..3, examPeriods(535, 601, custom))
        assertEquals(1..3, examPeriods(540, 660, pts))
        val block = exam.asCourse(monday, pts)
        assertEquals(LocalTime.of(9, 0), block.startClock(pts))
        assertEquals(LocalTime.of(11, 0), block.endClock(pts))
    }

    @Test fun timetableUsesRealOffsetsAndKeepsConflictsVisible() {
        val ordinary = CourseBlock("语文", "", "", "", 1, 1, 2, listOf(1), "")
        val positions = cardPositions(listOf(ordinary, exam.asCourse(monday, pts)), pts)
        assertEquals(2, positions.size)
        val card = positions.single { it.course.exam != null }
        assertEquals(0.8889f, card.top, 0.001f)
        assertEquals(2.8889f, card.bottom, 0.001f)
        assertEquals(2, card.lanes)
        assertNotEquals(positions.first().lane, card.lane)
    }

    @Test fun mergeIndependentSourcesAndKeepManualWhenSchoolEmpty() {
        val school = exam.copy(id = "school", course = "历史", day = exam.day + 6)
        val duplicate = exam.copy(id = "copy", seat = "")
        val rows = mergedCourses(null, settings.copy(schoolExams = listOf(school, duplicate)), monday)
        assertEquals(2, rows.size)
        assertEquals(exam, rows.single { it.dayOfWeek == 1 }.exam)
        assertTrue(rows.last().onDate(monday.plusDays(6), 1))
        assertFalse(rows.last().onDate(monday.plusDays(13), 0))
        assertEquals(exam, mergedCourses(null, settings, monday).single().exam)
    }

    @Test fun morningAlarmsReuseOnlyExistingStagesAndNeverRepeatOnAnotherWeek() {
        fun plan(e: ManualExam) = ClassAlarm.plan(settings, listOf(e.asCourse(monday, pts)), 0, pts,
            monday, monday.atTime(6, 0))
        assertEquals(monday.atTime(6, 55), plan(exam).triggerAt)
        assertEquals(monday.atTime(8, 35), plan(exam.copy(start = 620, end = 720)).triggerAt)
        assertNull(plan(exam.copy(start = 870, end = 960)).triggerAt)
        assertNull(plan(exam.copy(day = exam.day + 14)).triggerAt)
    }

    @Test fun reminderUsesRealMinutesEvenAfterTeachingWeeks() {
        val date = monday.plusWeeks(16)
        val final = exam.copy(day = date.toEpochDay())
        val s = settings.copy(termWeeks = 16, manualExams = emptyList(), schoolExams = listOf(final))
        assertEquals(17, s.displayWeeks(monday))
        val courses = mergedCourses(null, s, monday)
        fun notice(h: Int, m: Int) = ClassNotice.compute(date.atTime(h, m), courses, pts, s)
        // 默认提前 20 分钟：8:40 就进课前窗口，8:35 还是「下一节」
        assertEquals(ClassNotice.Kind.NEXT, notice(8, 35)?.kind)
        assertEquals(ClassNotice.Kind.BEFORE, notice(8, 45)?.kind)
        assertEquals(ClassNotice.Kind.BEFORE, notice(8, 50)?.kind)
        assertEquals(ClassNotice.Kind.ONGOING, notice(9, 0)?.kind)
        assertEquals(1L, notice(10, 59)?.remainingMinutes)
        assertNull(notice(11, 0))
    }
}
