package com.schedule.rachelding

import com.schedule.rachelding.data.ScoreCache
import com.schedule.rachelding.data.WzzyPollRules
import com.schedule.rachelding.data.local.AppSettings
import org.junit.Assert.*
import org.junit.Test

class PollRulesTest {
    @Test fun intervalIsHalfOpenAndSupportsMidnight() {
        val s = AppSettings(urpHeartbeatServiceEnabled = true, pollWindowStart = "22:00", pollWindowEnd = "06:00")
        assertTrue(s.shouldPollAt(1320))
        assertTrue(s.shouldPollAt(359))
        assertFalse(s.shouldPollAt(360))
        assertTrue(s.copy(pollWindowStart = "06:00").shouldPollAt(0))
        assertFalse(s.copy(urpHeartbeatServiceEnabled = false).shouldPollAt(0))
    }

    @Test fun sameCourseCanHaveDifferentExams() {
        val headers = listOf("课程名称", "学期", "考试性质", "总评")
        val rows = listOf(listOf("示例", "秋", "正考", "60"), listOf("示例", "秋", "补考", "80"))
        val a = WzzyPollRules.fingerprintOf(headers, rows)
        assertEquals(2, a.size)
        assertEquals(a, WzzyPollRules.fingerprintOf(headers, rows.reversed()))
        assertNotEquals(ScoreCache.scopeOf("demo", "a"), ScoreCache.scopeOf("demo", "b"))
        assertNotEquals(WzzyPollRules.cacheKey("demo", "a"), WzzyPollRules.cacheKey("demo", "b"))
    }
}
