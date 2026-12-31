package com.schedule.rachelding

import com.schedule.rachelding.data.TermSpec
import com.schedule.rachelding.data.diffSchedule
import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.notify.scheduleInputs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CourseScopeTest {
    @get:Rule val tmp = TemporaryFolder()
    private val c = CourseBlock("示例", "甲", "T", "东", 1, 1, 2, listOf(1, 2, 5), "", className = "一班")
    private val data = CachedSchedule(2026, 1, 1, StudentInfo(studentId = "demo"), listOf(c), "demo")

    @Test fun editedWeeksAndLocationSurviveMerge() {
        val edit = c.editedCourse("新名称", "乙", c.teacher, "西", 1, 5)
        val row = mergedCourses(data, AppSettings(customCourses = listOf(edit))).single()
        assertEquals(c.weeks, row.weeks)
        assertEquals("新名称", row.name)
        assertEquals("西", row.campus)
        assertEquals(c.stableKey, row.stableKey)
        assertFalse(canArrange(listOf(edit, edit), emptyList(), 16, 12))
    }

    @Test fun compareExactOccurrences() {
        val other = c.copy(dayOfWeek = 2)
        val old = data.copy(courses = listOf(c, other))
        val changed = old.copy(courses = listOf(c, other.copy(place = "乙", weeks = listOf(1, 5))))
        val detail = diffSchedule(old, changed, 1).single().detail
        assertTrue(detail.contains("乙") && detail.contains("1,5") && !detail.contains("周一"))
        assertTrue(diffSchedule(data, data.copy(courses = listOf(c.copy(weeks = listOf(1, 5)))), 1).isNotEmpty())
        assertTrue(diffSchedule(data, data.copy(courses = listOf(c.copy(weeks = c.weeks.reversed()))), 1).isEmpty())
    }

    @Test fun cacheIsScopedByOwnerAndTerm() {
        val cache = ScheduleCache(tmp.root)
        cache.save(data)
        cache.save(data.copy(term = 2, courses = listOf(c.copy(place = "乙"))))
        val settings = AppSettings(baseUrl = "demo", account = "demo")
        assertEquals("甲", cache.load(settings, TermSpec(2026, 1))!!.courses.single().place)
        assertEquals("乙", cache.load(settings)!!.courses.single().place)
        assertNull(cache.load(settings.copy(account = "other")))
        assertNull(cache.load(settings.copy(baseUrl = "other")))
    }

    @Test fun onlySchedulingChangesTriggerNewPlans() {
        val s = AppSettings()
        assertEquals(s.scheduleInputs(), s.copy(nickname = "demo", alarmTodayNote = "ok").scheduleInputs())
        assertNotEquals(s.scheduleInputs(), s.copy(lastSyncAt = 50L).scheduleInputs())
        assertNotEquals(s.scheduleInputs(), s.copy(hiddenCourses = setOf(c.stableKey)).scheduleInputs())
        assertNotEquals(s.scheduleInputs(), s.copy(termStartEpochDay = 1).scheduleInputs())
    }
}
