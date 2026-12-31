package com.schedule.rachelding

import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.notify.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.LocalDate

class ReviewRegressionTest {
    @get:Rule val temp = TemporaryFolder()
    private val start = LocalDate.of(2026, 8, 31)
    private val settings = AppSettings(lastXnm = 2026, lastTerm = 1, termWeeks = 16,
        termStartEpochDay = start.toEpochDay(), autoAlarmEnabled = true, alarmFirstTime = "06:45")
    private val course = CourseBlock("示例", "A", "T", "东", 1, 1, 2, listOf(1, 2, 5, 16, 17), "")
    private val sunday = start.plusDays(6)
    private fun suspended(w: Int) = CourseAdjustment(course.stableKey, course.name, w, "suspend")

    @Test fun fallbackIsRegisteredExactlyOnce() {
        var calls = 0
        assertEquals(ClassAlarm.Registration.APPROXIMATE, ClassAlarm.register({ error("denied") }, { calls++ }))
        assertEquals(1, calls)
        assertEquals(ClassAlarm.Registration.FAILED, ClassAlarm.register({ error("x") }, { error("y") }))
        assertEquals(ClassAlarm.Registration.EXACT, ClassAlarm.register({}, { fail() }))
        assertNotEquals(ClassAlarm.manualKey(start.atTime(7, 0)), ClassAlarm.manualKey(start.plusDays(1).atTime(7, 0)))
    }

    @Test fun delayedManualSurvivesReplanningButDeletionStopsTheBroadcast() {
        val due = start.atTime(7, 0)
        val tomorrow = due.plusDays(1)
        val state = AlarmListStore.State(manual = listOf(due.minusDays(1), due, tomorrow)).retained(start)
        assertEquals(listOf(due, tomorrow), state.manual)
        assertEquals(listOf(tomorrow), state.upcoming(due.plusMinutes(1)).manual)
        val key = ClassAlarm.manualKey(due)
        assertTrue(ClassAlarm.acceptsManual(state, due, key))
        assertFalse(ClassAlarm.acceptsManual(state, tomorrow, key))
        assertFalse(ClassAlarm.acceptsManual(state.copy(manual = listOf(tomorrow)), due, key))
    }

    @Test fun nextWeekIsIndependent() {
        fun plan(w: Int): ClassAlarm.Plan {
            val data = EffectiveCourses.range(settings, listOf(course), listOf(suspended(w)), sunday)
            val plan = ClassAlarm.plan(settings, data, 1, settings.periodTimes(), sunday, sunday.atStartOfDay())
            assertEquals(plan.triggerAt, ClassAlarm.upcoming(settings, data, 1, 8, sunday, sunday.atStartOfDay()).firstNotNullOfOrNull { it.at })
            return plan
        }
        assertEquals(sunday.plusDays(1).atTime(6, 45), plan(1).triggerAt)
        assertNull(plan(2).triggerAt)
    }

    @Test fun rawWeekDoesNotClampToFirstOrLast() {
        for (day in listOf(start.minusWeeks(1), start.plusWeeks(16))) {
            assertTrue(ClassNotice.coursesOn(listOf(course), settings, day).isEmpty())
            assertNull(ClassAlarm.plan(settings, listOf(course), 1, settings.periodTimes(), day, day.atStartOfDay(),
                skippedDates = setOf(start)).triggerAt)
        }
        assertEquals(1, ClassNotice.coursesOn(listOf(course), settings, start).size)
    }

    @Test fun staleMoveCannotCreateLesson() {
        val move = suspended(3).copy(kind = "move", targetDayOfWeek = 2, targetStartPeriod = 1, targetEndPeriod = 2)
        assertFalse(applyAdjustments(listOf(course), listOf(move), 3).any { it.course.dayOfWeek == 2 })
    }

    @Test fun noteTimesAreNotRoundedOrDeliveredTwice() {
        val notes = listOf(CourseNote("a", "math", remindAt = 100), CourseNote("b", "art", remindAt = 30100))
        assertEquals("a", NoteReminders.dueAt(notes, 100, emptySet()).single().id)
        assertEquals("b", NoteReminders.dueAt(notes, 30100, setOf("a|100")).single().id)
    }

    @Test fun failedWriteOrBadJsonCannotDeleteImages() {
        val store = CourseNoteStore(temp.root)
        val path = requireNotNull(store.addImageBytes(byteArrayOf(1)))
        val note = CourseNote("a", "math", images = listOf(path))
        store.upsert(note)
        val broken = CourseNoteStore(temp.root) { _, _ -> throw IOException("full") }
        assertTrue(runCatching { broken.delete("a") }.isFailure)
        assertEquals(note, store.readStrict().single())
        val file = File(temp.root, "course_notes.json").apply { writeText("[") }
        assertTrue(runCatching { store.upsert(note) }.isFailure)
        assertEquals("[", file.readText())
        assertTrue(File(path).isFile)
    }

    @Test fun sharedImagesSurviveUntilLastReferenceIsRemoved() {
        val store = CourseNoteStore(temp.root)
        val image = requireNotNull(store.addImageBytes(byteArrayOf(1)))
        val a = CourseNote("a", "math", images = listOf(image))
        store.upsert(a)
        store.upsert(a.copy(id = "b"))
        store.delete("a")
        assertTrue(File(image).isFile)
        store.upsert(a.copy(id = "b", images = emptyList()))
        assertFalse(File(image).exists())
    }
}
