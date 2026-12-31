package com.schedule.rachelding.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 菜单栏动态图标关键帧（[MenuGlyphMath]）校验。
 *
 * 与 [DockGlyphMathTest] 同一套约束：
 *  · 每张姿态表时间轴从 0 严格递增到 1，且首尾同值（静止帧停在 1 不跳）；
 *  · 周期旋转表首为 0、尾为 1（乘 90° 或 360° 后与静止形状重合）；
 *  · 所有错峰子动作的最后一个都必须在总进度 1 之前播完。
 */
class MenuGlyphMathTest {

    private val m = MenuGlyphMath

    @Test
    fun allEighteenGlyphsExist() {
        assertEquals(18, MenuGlyph.entries.size)
    }

    @Test
    fun poseTablesAreWellFormedAndReturnToRest() {
        m.poseTables.forEachIndexed { i, (times, values) ->
            assertEquals("姿态表 $i 长度不一致", times.size, values.size)
            assertEquals("姿态表 $i 不从 0 开始", 0f, times.first(), 0f)
            assertEquals("姿态表 $i 不在 1 结束", 1f, times.last(), 0f)
            for (k in 1 until times.size) {
                assertTrue("姿态表 $i 时间轴第 $k 项不递增", times[k] > times[k - 1])
            }
            assertEquals("姿态表 $i 首尾不同值，结束帧会跳", values.first(), values.last(), 1e-6f)
            assertEquals("姿态表 $i 起点姿态不对", values.first(), m.kf(0f, times, values), 0f)
            assertEquals("姿态表 $i 终点姿态不对", values.last(), m.kf(1f, times, values), 1e-5f)
        }
    }

    @Test
    fun cyclicSpinTablesCompleteExactlyOnePeriod() {
        m.cyclicSpinTables.forEachIndexed { i, (times, values) ->
            assertEquals("旋转表 $i 长度不一致", times.size, values.size)
            assertEquals("旋转表 $i 不从 0 开始", 0f, times.first(), 0f)
            assertEquals("旋转表 $i 不在 1 结束", 1f, times.last(), 0f)
            for (k in 1 until times.size) {
                assertTrue("旋转表 $i 时间轴第 $k 项不递增", times[k] > times[k - 1])
            }
            assertEquals("旋转表 $i 起点不为 0", 0f, m.kf(0f, times, values), 0f)
            assertEquals("旋转表 $i 终点不为 1", 1f, m.kf(1f, times, values), 1e-6f)
        }
    }

    @Test
    fun staggeredPartsFinishBeforeTheEnd() {
        val eps = 1e-4f
        assertTrue(m.staggerEnd(m.SHOWER_DROP_BASE, m.SHOWER_DROP_STEP, m.SHOWER_DROP_DUR, m.SHOWER_DROPS) <= 1f + eps)
        assertTrue(m.staggerEnd(m.DRYER_WAVE_BASE, m.DRYER_WAVE_STEP, m.DRYER_WAVE_DUR, m.DRYER_WAVES) <= 1f + eps)
        assertTrue(m.staggerEnd(m.STEAM_BASE, m.STEAM_STEP, m.STEAM_DUR, m.STEAM_LINES) <= 1f + eps)
        assertTrue(m.staggerEnd(m.QR_FINDER_BASE, m.QR_FINDER_STEP, m.QR_FINDER_DUR, m.QR_FINDERS) <= 1f + eps)
        assertTrue(m.staggerEnd(m.TROPHY_STAR_BASE, m.TROPHY_STAR_STEP, m.TROPHY_STAR_DUR, m.TROPHY_STARS) <= 1f + eps)
        assertTrue(m.staggerEnd(m.SHOP_SCALLOP_BASE, m.SHOP_SCALLOP_STEP, m.SHOP_SCALLOP_DUR, m.SHOP_SCALLOPS) <= 1f + eps)
    }

    @Test
    fun keyframesClampAndMatchSharedMath() {
        assertEquals(0f, m.local(0.05f, 0.2f, 0.4f), 0f)
        assertEquals(1f, m.local(0.8f, 0.2f, 0.4f), 0f)
        assertEquals(0.5f, m.local(0.4f, 0.2f, 0.4f), 1e-6f)
        assertEquals(DockGlyphMath.PLAY_MS, m.PLAY_MS)
        assertEquals(DockGlyphMath.FILL_MS, m.FILL_MS)
    }
}
