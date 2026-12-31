package com.schedule.rachelding

import com.schedule.rachelding.data.notice.noticeApplies
import com.schedule.rachelding.data.update.updateDue
import org.junit.Assert.*
import org.junit.Test

class UpdateAndNoticeTest {
    @Test fun failureCoolsDownWithoutRecordingSuccess() {
        val now = 60_000_000L
        assertFalse(updateDue(now, 0, now - 1))
        assertTrue(updateDue(now, 0, now - 900_000))
        assertFalse(updateDue(now, now - 900_000, now - 900_000))
        assertTrue(updateDue(now, now + 1, now + 1))
    }

    @Test fun audienceAndVersionAreIndependent() {
        for (flavor in listOf("priv", "public")) {
            for (audience in listOf("priv", "public", "all")) {
                assertEquals(audience == "all" || audience == flavor, noticeApplies(audience, flavor, 304, 304, 304))
                assertFalse(noticeApplies(audience, flavor, 304, 305, 0))
                assertFalse(noticeApplies(audience, flavor, 304, 0, 303))
            }
        }
    }
}
