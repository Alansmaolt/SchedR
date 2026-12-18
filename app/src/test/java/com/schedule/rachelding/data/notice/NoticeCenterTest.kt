package com.schedule.rachelding.data.notice

import org.junit.Assert.*
import org.junit.Test

class NoticeCenterTest {
    private fun parse(fields: String) = NoticeCenter.parse(
        """{"id":"notice-1","title":"公告",$fields}""", "public", 238
    )

    @Test fun onlyShowPublicOrAllAudiences() {
        assertNotNull(parse(""""audience":"public""""))
        assertNotNull(parse(""""audience":"all""""))
        assertNull(parse(""""audience":"staff""""))
    }

    @Test fun honorExpiryAndVersionBounds() {
        assertNull(parse(""""expireAt":"2020-01-01T00:00:00Z""""))
        assertNull(parse(""""minVersionCode":239"""))
        assertNull(parse(""""maxVersionCode":237"""))
        assertNotNull(parse(""""minVersionCode":238,"maxVersionCode":238"""))
    }

    @Test fun onlyAllowHttpsLinks() {
        assertEquals("", parse(""""actionUrl":"http://example.org"""")?.actionUrl)
        assertEquals("https://example.org", parse(""""actionUrl":"https://example.org"""")?.actionUrl)
    }
}
