package com.schedule.rachelding.hellobike

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HbBikeCodeTest {

    @Test
    fun parsesStickerShortLinkWithEParam() {
        // 实车贴纸扫出来的原文（车身印的 10 位车号就是 e 的值）
        assertEquals("7010391949", HbBikeCode.parse("http://c3x.me/?e=7010391949&f"))
        assertEquals("5310347901", HbBikeCode.parse("https://c3x.me/?e=5310347901&f"))
        assertEquals("7010391949", HbBikeCode.parse("  http://c3x.me/?e=7010391949&f  "))
    }

    @Test
    fun parsesLegacyNOrUParams() {
        assertEquals("1234567890", HbBikeCode.parse("https://c3x.me/?n=1234567890"))
        assertEquals("1234567890", HbBikeCode.parse("https://c3x.me/?u=1234567890&n=1234567890"))
        assertNull(HbBikeCode.parse("https://c3x.me/?n=1234567890&u=0987654321"))
    }

    @Test
    fun parsesManualTenDigits() {
        assertEquals("7010391949", HbBikeCode.parse("7010391949"))
        assertNull(HbBikeCode.parse("701039194"))
        assertNull(HbBikeCode.parse("70103919490"))
    }

    @Test
    fun rejectsOtherBusinessCodes() {
        assertNull(HbBikeCode.parse("http://c3x.me/?m=abc&e=7010391949"))
        assertNull(HbBikeCode.parse("http://c3x.me/?e=7010391949&p=1"))
        assertNull(HbBikeCode.parse("http://c3x.me/?e=notdigits"))
        assertNull(HbBikeCode.parse("https://example.com/?e=7010391949"))
        assertNull(HbBikeCode.parse(""))
        assertNull(HbBikeCode.parse("随便一段文字"))
    }
}
