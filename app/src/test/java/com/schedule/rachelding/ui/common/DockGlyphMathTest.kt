package com.schedule.rachelding.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 底栏动态图标的关键帧（[DockGlyphMath]）。
 *
 * 图标动画结束时必须正好落回静止姿态，否则最后一帧会「跳」一下：
 *  · 每张姿态表时间轴从 0 递增到 1，且首尾同值；
 *  · 错峰的子动作（太阳光芒、日历日期点、遮阳棚波浪边）最后一个也要在总进度 1 之前播完。
 */
class DockGlyphMathTest {

    private val m = DockGlyphMath

    @Test
    fun poseTablesAreWellFormedAndReturnToRest() {
        m.poseTables.forEachIndexed { i, (times, values) ->
            assertEquals("表 $i 长度不一致", times.size, values.size)
            assertEquals("表 $i 不从 0 开始", 0f, times.first(), 0f)
            assertEquals("表 $i 不在 1 结束", 1f, times.last(), 0f)
            for (k in 1 until times.size) {
                assertTrue("表 $i 时间轴第 $k 项不递增", times[k] > times[k - 1])
            }
            assertEquals("表 $i 首尾不同值，结束帧会跳", values.first(), values.last(), 1e-6f)
            assertEquals("表 $i 起点姿态不对", values.first(), m.kf(0f, times, values), 0f)
            assertEquals("表 $i 终点姿态不对", values.last(), m.kf(1f, times, values), 1e-5f)
        }
    }

    @Test
    fun keyframesHitExactValuesAndClampOutside() {
        val t = floatArrayOf(0f, 0.5f, 1f)
        val v = floatArrayOf(2f, -1f, 3f)
        assertEquals(2f, m.kf(-0.3f, t, v), 0f)
        assertEquals(2f, m.kf(0f, t, v), 0f)
        assertEquals(-1f, m.kf(0.5f, t, v), 1e-6f)
        assertEquals(3f, m.kf(1f, t, v), 1e-6f)
        assertEquals(3f, m.kf(1.4f, t, v), 0f)
        // 段中点：smoothstep(0.5) = 0.5
        assertEquals(0.5f, m.kf(0.25f, t, v), 1e-6f)
    }

    @Test
    fun smoothstepIsClampedAndMonotone() {
        assertEquals(0f, m.smooth(-1f), 0f)
        assertEquals(1f, m.smooth(2f), 0f)
        var prev = -1f
        for (i in 0..100) {
            val y = m.smooth(i / 100f)
            assertTrue("smooth 在 ${i / 100f} 处回落", y >= prev)
            prev = y
        }
    }

    @Test
    fun localProgressIsClamped() {
        assertEquals(0f, m.local(0.1f, 0.3f, 0.4f), 0f)
        assertEquals(1f, m.local(0.9f, 0.3f, 0.4f), 0f)
        assertEquals(0.5f, m.local(0.5f, 0.3f, 0.4f), 1e-6f)
    }

    @Test
    fun staggeredPartsFinishBeforeTheEnd() {
        // 允许 1e-4 的浮点误差：0.03 × 7 + 0.79 在 Float 里可能算成 1.0000001
        val eps = 1e-4f
        assertTrue(m.staggerEnd(0f, m.SUN_RAY_STEP, m.SUN_RAY_DUR, m.SUN_RAYS) <= 1f + eps)
        assertTrue(m.staggerEnd(m.CAL_DOT_BASE, m.CAL_DOT_STEP, m.CAL_DOT_DUR, m.CAL_DOTS) <= 1f + eps)
        assertTrue(
            m.staggerEnd(m.STORE_SCALLOP_BASE, m.STORE_SCALLOP_STEP, m.STORE_SCALLOP_DUR, m.STORE_SCALLOPS) <= 1f + eps
        )
    }

    @Test
    fun sunSpinsExactlyOneRayPeriod() {
        // 八道光芒、间隔 45°：整体转过一个间隔（spin 从 0 到 1，再乘 45°），首尾同形
        assertEquals(8, m.SUN_RAYS)
        assertEquals(0f, m.kf(0f, m.SunSpinT, m.SunSpinV), 0f)
        assertEquals(1f, m.kf(1f, m.SunSpinT, m.SunSpinV), 1e-6f)
    }
}
