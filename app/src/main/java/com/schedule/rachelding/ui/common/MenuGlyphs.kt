package com.schedule.rachelding.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.sin

/**
 * 页内分段菜单栏的动态图标（与底栏 [DockGlyph] 同一套 24 格网格、描边↔实心双态与关键帧模型）。
 *
 * 18 个独立字形覆盖全部 5 个菜单栏：
 *  · 服务页四栏：[UJing] / [Takeout] / [Truck] / [Bike]
 *  · U净 四小栏：[Water] / [Shower] / [Dryer] / [Washer]
 *  · 学习页四栏：[Trophy] / [Exam] / [Classroom] / [Library]
 *  · 快递三栏：[QrCode] / [Truck] / [Person]
 *  · 身份码平台栏：[Shop]（拼多多）/ [Bag]（淘宝）/ [Package]（京东）/ [Truck]（顺丰）/ [Home]（如意邻里）
 *
 * 不改动 [DockGlyph] 已有 4 个枚举的语义或顺序；线宽单独用 [SW_MENU]（2.1），保证在 15–17dp 小尺寸下依然清晰。
 */
enum class MenuGlyph {
    UJing,
    Takeout,
    Truck,
    Bike,
    Water,
    Shower,
    Dryer,
    Washer,
    Trophy,
    Exam,
    Classroom,
    Library,
    QrCode,
    Person,
    Shop,
    Bag,
    Package,
    Home,
}

/** 单个菜单格子的动画状态；只在 [rememberMenuGlyphAnimator] 里创建。 */
@Stable
class MenuGlyphMotion internal constructor(selected: Boolean) {
    internal val play = Animatable(1f)
    internal val fill = Animatable(if (selected) 1f else 0f)
    internal var job: Job? = null
}

@Stable
class MenuGlyphAnimator internal constructor(
    count: Int,
    selected: Int,
    private val scope: CoroutineScope,
) {
    private val motions = List(count.coerceAtLeast(1)) { MenuGlyphMotion(it == selected) }

    operator fun get(index: Int): MenuGlyphMotion = motions[index.coerceIn(0, motions.size - 1)]

    private var pressedIndex = -1
    private var pressedAt = 0L

    /** 从头播一遍图标动作（选中变化或再点已选中项时调用）。 */
    fun replay(index: Int) {
        val m = motions.getOrNull(index) ?: return
        m.job?.cancel()
        m.job = scope.launch {
            if (!CdsReduceMotion.enabled) {
                m.play.snapTo(1f)
                return@launch
            }
            m.play.snapTo(0f)
            m.play.animateTo(1f, tween(DockGlyphMath.PLAY_MS, easing = LinearEasing))
        }
    }

    /** 手指按住 / 拖到这一格：立刻开播，不等选中状态回写（同 [DockGlyphAnimator.press]） */
    fun press(index: Int) {
        if (index !in motions.indices) return
        pressedIndex = index
        pressedAt = android.os.SystemClock.elapsedRealtime()
        replay(index)
    }

    /** 再点一次已选中项：按住时 [press] 已经播过了就别在松手时又从头来一遍 */
    fun reselect(index: Int) {
        if (pressedIndex == index &&
            android.os.SystemClock.elapsedRealtime() - pressedAt <= 300L) return
        replay(index)
    }

    internal fun consumePressedSkip(selected: Int): Boolean {
        if (pressedIndex != selected) return false
        pressedIndex = -1
        return android.os.SystemClock.elapsedRealtime() - pressedAt <= 600L
    }

    internal suspend fun settleFill(selected: Int) = coroutineScope {
        motions.forEachIndexed { i, m ->
            val target = if (i == selected) 1f else 0f
            if (m.fill.value != target || m.fill.targetValue != target) {
                launch {
                    if (CdsReduceMotion.enabled) {
                        m.fill.animateTo(target, tween(DockGlyphMath.FILL_MS, easing = CdsMotion.EaseOut))
                    } else {
                        m.fill.snapTo(target)
                    }
                }
            }
        }
    }
}

@Composable
fun rememberMenuGlyphAnimator(count: Int, selected: Int): MenuGlyphAnimator {
    val scope = rememberCoroutineScope()
    val animator = remember(count) { MenuGlyphAnimator(count, selected, scope) }
    val last = remember(animator) { intArrayOf(selected) }
    LaunchedEffect(animator, selected) {
        if (last[0] != selected) {
            last[0] = selected
            if (!animator.consumePressedSkip(selected)) animator.replay(selected)
        }
        animator.settleFill(selected)
    }
    return animator
}

/** 菜单栏动态图标：尺寸由 [modifier] 决定（菜单栏 15–17dp，独立快递底栏 25dp）。 */
@Composable
fun MenuGlyphIcon(
    glyph: MenuGlyph,
    motion: MenuGlyphMotion,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val paths = remember { GlyphPaths() }
    Spacer(
        modifier.drawBehind {
            drawMenuGlyph(glyph, motion.play.value, motion.fill.value, tint, paths)
        }
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// 关键帧（纯数据，可单测：见 MenuGlyphMathTest）
// ─────────────────────────────────────────────────────────────────────────────

internal object MenuGlyphMath {
    const val PLAY_MS = DockGlyphMath.PLAY_MS
    const val FILL_MS = DockGlyphMath.FILL_MS

    // 复用 DockGlyphMath 的纯函数，保证全站插值语义一致
    fun local(t: Float, start: Float, dur: Float): Float = DockGlyphMath.local(t, start, dur)
    fun kf(p: Float, times: FloatArray, values: FloatArray): Float = DockGlyphMath.kf(p, times, values)
    fun staggerEnd(base: Float, step: Float, dur: Float, count: Int): Float =
        DockGlyphMath.staggerEnd(base, step, dur, count)

    // 错峰子动作常量（每个都在总进度 1 之前结束）
    const val SHOWER_DROPS = 3
    const val SHOWER_DROP_BASE = 0.04f
    const val SHOWER_DROP_STEP = 0.14f
    const val SHOWER_DROP_DUR = 0.64f

    const val DRYER_WAVES = 3
    const val DRYER_WAVE_BASE = 0.06f
    const val DRYER_WAVE_STEP = 0.12f
    const val DRYER_WAVE_DUR = 0.66f

    const val STEAM_LINES = 2
    const val STEAM_BASE = 0.08f
    const val STEAM_STEP = 0.16f
    const val STEAM_DUR = 0.68f

    const val QR_FINDERS = 3
    const val QR_FINDER_BASE = 0.06f
    const val QR_FINDER_STEP = 0.12f
    const val QR_FINDER_DUR = 0.62f

    const val TROPHY_STARS = 2
    const val TROPHY_STAR_BASE = 0.16f
    const val TROPHY_STAR_STEP = 0.18f
    const val TROPHY_STAR_DUR = 0.58f

    const val SHOP_SCALLOPS = 3
    const val SHOP_SCALLOP_BASE = 0.08f
    const val SHOP_SCALLOP_STEP = 0.10f
    const val SHOP_SCALLOP_DUR = 0.56f

    // 1. U净：U 形轻晃回弹 + 右上圆点像水珠一样弹起再落回缺口
    val UJingTiltT = floatArrayOf(0f, 0.25f, 0.52f, 0.74f, 1f)
    val UJingTiltV = floatArrayOf(0f, -8f, 4f, -1.5f, 0f)
    val UJingDotHopT = floatArrayOf(0f, 0.22f, 0.48f, 0.66f, 0.84f, 1f)
    val UJingDotHopV = floatArrayOf(0f, -3.0f, 0.4f, -1.0f, 0.15f, 0f)
    val UJingDotScaleT = floatArrayOf(0f, 0.22f, 0.5f, 0.72f, 1f)
    val UJingDotScaleV = floatArrayOf(1f, 1.2f, 0.88f, 1.05f, 1f)

    // 2. 外卖：盒盖掀开再扣回 + 两缕热气错峰升起
    val TakeoutHopT = floatArrayOf(0f, 0.26f, 0.5f, 0.72f, 1f)
    val TakeoutHopV = floatArrayOf(0f, -1.2f, 0.2f, -0.2f, 0f)
    val TakeoutLidT = floatArrayOf(0f, 0.24f, 0.52f, 0.76f, 1f)
    val TakeoutLidV = floatArrayOf(0f, -18f, 3f, -2f, 0f)
    val TakeoutSteamT = floatArrayOf(0f, 0.35f, 0.72f, 1f)
    val TakeoutSteamV = floatArrayOf(0f, 1f, 0.35f, 0f)

    // 3. 快递 / 顺丰（货车）：车身颠簸前倾 + 车轮转过一个对称周期（90°）+ 尾迹速度线
    val TruckHopT = floatArrayOf(0f, 0.22f, 0.42f, 0.62f, 0.8f, 1f)
    val TruckHopV = floatArrayOf(0f, -1.4f, 0.25f, -0.6f, 0.1f, 0f)
    val TruckTiltT = floatArrayOf(0f, 0.25f, 0.52f, 0.78f, 1f)
    val TruckTiltV = floatArrayOf(0f, -5f, 2f, -0.8f, 0f)
    val TruckTrailT = floatArrayOf(0f, 0.25f, 0.6f, 1f)
    val TruckTrailV = floatArrayOf(0f, 1f, 0.3f, 0f)
    // 周期旋转（首 0 → 尾 1，乘 90° 后与静止态重合）
    val TruckWheelSpinT = floatArrayOf(0f, 0.68f, 0.86f, 1f)
    val TruckWheelSpinV = floatArrayOf(0f, 1.08f, 0.98f, 1f)

    // 4. 哈啰（单车）：前后轮转满一个对称周期（90°），车架轻晃弹跳
    val BikeHopT = floatArrayOf(0f, 0.24f, 0.48f, 0.68f, 1f)
    val BikeHopV = floatArrayOf(0f, -1.5f, 0.3f, -0.3f, 0f)
    val BikeTiltT = floatArrayOf(0f, 0.28f, 0.55f, 0.78f, 1f)
    val BikeTiltV = floatArrayOf(0f, -7f, 2.5f, -1f, 0f)
    // 周期旋转（首 0 → 尾 1，乘 90° 后四辐车轮首尾重合）
    val BikeWheelSpinT = floatArrayOf(0f, 0.66f, 0.85f, 1f)
    val BikeWheelSpinV = floatArrayOf(0f, 1.09f, 0.97f, 1f)

    // 5. 饮水（水滴）：落下压扁回弹 + 底部涟漪散开
    val WaterDropT = floatArrayOf(0f, 0.22f, 0.46f, 0.6f, 0.78f, 1f)
    val WaterDropV = floatArrayOf(0f, -2.0f, 0.6f, -0.4f, 0.1f, 0f)
    val WaterSyT = floatArrayOf(0f, 0.22f, 0.46f, 0.6f, 0.78f, 1f)
    val WaterSyV = floatArrayOf(1f, 1.1f, 0.84f, 1.06f, 0.98f, 1f)
    val WaterSxV = floatArrayOf(1f, 0.92f, 1.14f, 0.96f, 1.02f, 1f)
    val WaterRippleT = floatArrayOf(0f, 0.22f, 0.58f, 0.85f, 1f)
    val WaterRippleV = floatArrayOf(0f, 0.1f, 1f, 0.35f, 0f)

    // 6. 洗浴（花洒）：花洒头微仰 + 三串水珠错峰落下
    val ShowerTiltT = floatArrayOf(0f, 0.24f, 0.54f, 0.78f, 1f)
    val ShowerTiltV = floatArrayOf(0f, -10f, 3f, -1f, 0f)
    val ShowerDropT = floatArrayOf(0f, 0.38f, 0.78f, 1f)
    val ShowerDropV = floatArrayOf(0f, 1f, 0.2f, 0f)

    // 7. 吹风（吹风机）：后坐微倾 + 三条热风波浪线飘出
    val DryerTiltT = floatArrayOf(0f, 0.2f, 0.45f, 0.7f, 1f)
    val DryerTiltV = floatArrayOf(0f, -11f, 4f, -1.5f, 0f)
    val DryerShiftT = floatArrayOf(0f, 0.22f, 0.5f, 0.75f, 1f)
    val DryerShiftV = floatArrayOf(0f, -1.2f, 0.35f, -0.15f, 0f)
    val DryerWaveT = floatArrayOf(0f, 0.38f, 0.76f, 1f)
    val DryerWaveV = floatArrayOf(0f, 1f, 0.25f, 0f)

    // 8. 洗衣（洗衣机）：机身轻震 + 滚筒转满整圈（360°）
    val WasherTiltT = floatArrayOf(0f, 0.18f, 0.36f, 0.54f, 0.72f, 1f)
    val WasherTiltV = floatArrayOf(0f, -4f, 4f, -2.5f, 1f, 0f)
    val WasherHopT = floatArrayOf(0f, 0.24f, 0.48f, 0.72f, 1f)
    val WasherHopV = floatArrayOf(0f, -0.9f, 0.2f, -0.25f, 0f)
    // 周期旋转（首 0 → 尾 1，乘 360° 后与静止态完全重合）
    val WasherSpinT = floatArrayOf(0f, 0.72f, 0.88f, 1f)
    val WasherSpinV = floatArrayOf(0f, 1.05f, 0.99f, 1f)

    // 9. 成绩（奖杯）：跳起压扁 + 顶部星光错峰闪烁
    val TrophyHopT = floatArrayOf(0f, 0.26f, 0.48f, 0.62f, 0.78f, 1f)
    val TrophyHopV = floatArrayOf(0f, -2.5f, 0f, 0.4f, 0f, 0f)
    val TrophySqT = floatArrayOf(0f, 0.24f, 0.48f, 0.62f, 0.78f, 1f)
    val TrophySyV = floatArrayOf(1f, 1.06f, 0.9f, 1.04f, 0.99f, 1f)
    val TrophySxV = floatArrayOf(1f, 0.95f, 1.08f, 0.97f, 1.01f, 1f)
    val TrophyStarT = floatArrayOf(0f, 0.35f, 0.7f, 1f)
    val TrophyStarV = floatArrayOf(0f, 1.25f, 0.3f, 0f)

    // 10. 考试（试卷）：纸面轻弹微倾 + 折角扇动 + 对勾弹画
    val ExamHopT = floatArrayOf(0f, 0.24f, 0.5f, 0.72f, 1f)
    val ExamHopV = floatArrayOf(0f, -1.6f, 0.3f, -0.2f, 0f)
    val ExamTiltT = floatArrayOf(0f, 0.26f, 0.52f, 0.76f, 1f)
    val ExamTiltV = floatArrayOf(0f, -6f, 2.5f, -1f, 0f)
    val ExamTickT = floatArrayOf(0f, 0.28f, 0.6f, 0.82f, 1f)
    val ExamTickV = floatArrayOf(1f, 1.32f, 0.92f, 1.04f, 1f)

    // 11. 空教室（门）：门板向内推开再轻轻关回
    val DoorSwingT = floatArrayOf(0f, 0.32f, 0.58f, 0.8f, 1f)
    val DoorSwingV = floatArrayOf(0f, 1f, 0.82f, -0.06f, 0f)
    val DoorHopT = floatArrayOf(0f, 0.24f, 0.5f, 0.76f, 1f)
    val DoorHopV = floatArrayOf(0f, -0.9f, 0.15f, -0.1f, 0f)

    // 12. 图书馆（翻书）：书本轻跳 + 右页向右左翻动一次
    val BookHopT = floatArrayOf(0f, 0.24f, 0.5f, 0.74f, 1f)
    val BookHopV = floatArrayOf(0f, -1.2f, 0.2f, -0.15f, 0f)
    val BookFlipT = floatArrayOf(0f, 0.36f, 0.72f, 1f)
    val BookFlipV = floatArrayOf(0f, 1f, -0.12f, 0f)

    // 13. 身份码（二维码）：三个定位块依次点亮弹跳 + 扫描线上下扫过
    val QrPulseT = floatArrayOf(0f, 0.34f, 0.68f, 1f)
    val QrPulseV = floatArrayOf(1f, 1.26f, 0.92f, 1f)
    val QrScanT = floatArrayOf(0f, 0.45f, 0.82f, 1f)
    val QrScanV = floatArrayOf(0f, 1f, 0.15f, 0f)

    // 14. 我的（人像）：头部轻点一下 + 肩线微弹
    val PersonNodT = floatArrayOf(0f, 0.22f, 0.46f, 0.66f, 0.84f, 1f)
    val PersonNodV = floatArrayOf(0f, -1.6f, 0.9f, -0.5f, 0.15f, 0f)
    val PersonSqT = floatArrayOf(0f, 0.24f, 0.48f, 0.7f, 1f)
    val PersonSyV = floatArrayOf(1f, 1.05f, 0.93f, 1.02f, 1f)
    val PersonSxV = floatArrayOf(1f, 0.96f, 1.06f, 0.98f, 1f)

    // 15. 拼多多（店铺）：遮阳棚轻落 + 三个波浪边错峰抖动
    val ShopHopT = floatArrayOf(0f, 0.22f, 0.46f, 0.64f, 1f)
    val ShopHopV = floatArrayOf(0f, -1.1f, 0f, 0.2f, 0f)
    val ShopDropT = floatArrayOf(0f, 0.26f, 0.52f, 0.74f, 1f)
    val ShopDropV = floatArrayOf(0f, 1f, -0.3f, 0.08f, 0f)
    val ShopScallopT = floatArrayOf(0f, 0.36f, 0.7f, 1f)
    val ShopScallopV = floatArrayOf(1f, 1.48f, 0.85f, 1f)

    // 16. 淘宝（购物袋）：袋身微晃起跳 + 提手提起弹回
    val BagHopT = floatArrayOf(0f, 0.26f, 0.5f, 0.68f, 1f)
    val BagHopV = floatArrayOf(0f, -1.8f, 0.25f, -0.25f, 0f)
    val BagTiltT = floatArrayOf(0f, 0.24f, 0.5f, 0.74f, 1f)
    val BagTiltV = floatArrayOf(0f, -9f, 4f, -1.5f, 0f)
    val BagHandleT = floatArrayOf(0f, 0.28f, 0.58f, 0.8f, 1f)
    val BagHandleV = floatArrayOf(0f, -1.4f, 0.35f, -0.1f, 0f)

    // 17. 京东（包裹盒）：纸箱落地压扁回弹 + 封口胶带微抖
    val PkgHopT = floatArrayOf(0f, 0.24f, 0.48f, 0.62f, 0.78f, 1f)
    val PkgHopV = floatArrayOf(0f, -2.2f, 0f, 0.4f, 0f, 0f)
    val PkgSqT = floatArrayOf(0f, 0.22f, 0.48f, 0.62f, 0.78f, 1f)
    val PkgSyV = floatArrayOf(1f, 1.07f, 0.86f, 1.05f, 0.99f, 1f)
    val PkgSxV = floatArrayOf(1f, 0.94f, 1.12f, 0.96f, 1.01f, 1f)
    val PkgFlapT = floatArrayOf(0f, 0.28f, 0.56f, 0.78f, 1f)
    val PkgFlapV = floatArrayOf(0f, -1.2f, 0.35f, -0.1f, 0f)

    // 18. 如意邻里（房子）：屋顶弹起回落 + 门轻弹
    val HomeRoofT = floatArrayOf(0f, 0.26f, 0.52f, 0.72f, 1f)
    val HomeRoofV = floatArrayOf(0f, -1.8f, 0.25f, -0.3f, 0f)
    val HomeSqT = floatArrayOf(0f, 0.24f, 0.5f, 0.68f, 1f)
    val HomeSyV = floatArrayOf(1f, 1.06f, 0.92f, 1.03f, 1f)
    val HomeSxV = floatArrayOf(1f, 0.95f, 1.07f, 0.98f, 1f)

    /** 所有「姿态」关键帧（首尾必须同值）。周期旋转 spin 表单独校验。 */
    val poseTables: List<Pair<FloatArray, FloatArray>>
        get() = listOf(
            UJingTiltT to UJingTiltV, UJingDotHopT to UJingDotHopV, UJingDotScaleT to UJingDotScaleV,
            TakeoutHopT to TakeoutHopV, TakeoutLidT to TakeoutLidV, TakeoutSteamT to TakeoutSteamV,
            TruckHopT to TruckHopV, TruckTiltT to TruckTiltV, TruckTrailT to TruckTrailV,
            BikeHopT to BikeHopV, BikeTiltT to BikeTiltV,
            WaterDropT to WaterDropV, WaterSyT to WaterSyV, WaterSyT to WaterSxV, WaterRippleT to WaterRippleV,
            ShowerTiltT to ShowerTiltV, ShowerDropT to ShowerDropV,
            DryerTiltT to DryerTiltV, DryerShiftT to DryerShiftV, DryerWaveT to DryerWaveV,
            WasherTiltT to WasherTiltV, WasherHopT to WasherHopV,
            TrophyHopT to TrophyHopV, TrophySqT to TrophySyV, TrophySqT to TrophySxV, TrophyStarT to TrophyStarV,
            ExamHopT to ExamHopV, ExamTiltT to ExamTiltV, ExamTickT to ExamTickV,
            DoorSwingT to DoorSwingV, DoorHopT to DoorHopV,
            BookHopT to BookHopV, BookFlipT to BookFlipV,
            QrPulseT to QrPulseV, QrScanT to QrScanV,
            PersonNodT to PersonNodV, PersonSqT to PersonSyV, PersonSqT to PersonSxV,
            ShopHopT to ShopHopV, ShopDropT to ShopDropV, ShopScallopT to ShopScallopV,
            BagHopT to BagHopV, BagTiltT to BagTiltV, BagHandleT to BagHandleV,
            PkgHopT to PkgHopV, PkgSqT to PkgSyV, PkgSqT to PkgSxV, PkgFlapT to PkgFlapV,
            HomeRoofT to HomeRoofV, HomeSqT to HomeSyV, HomeSqT to HomeSxV,
        )

    /** 周期旋转表：首 0 → 尾 1（对应 90° 或 360° 对称周期，首尾同形）。 */
    val cyclicSpinTables: List<Pair<FloatArray, FloatArray>>
        get() = listOf(
            TruckWheelSpinT to TruckWheelSpinV,
            BikeWheelSpinT to BikeWheelSpinV,
            WasherSpinT to WasherSpinV,
        )
}

// ─────────────────────────────────────────────────────────────────────────────
// 绘制（24 格网格，线宽 SW_MENU = 2.1，在 15–17dp 小尺寸下依然清晰不糊）
// ─────────────────────────────────────────────────────────────────────────────

private const val SW_MENU = 2.1f
private val MenuStroke = Stroke(width = SW_MENU, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val MenuThinStroke = Stroke(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.inMenuGrid(block: DrawScope.() -> Unit) {
    val u = min(size.width, size.height) / 24f
    if (u <= 0f) return
    withTransform({
        translate((size.width - 24f * u) / 2f, (size.height - 24f * u) / 2f)
        scale(u, u, Offset.Zero)
    }) { block() }
}

private fun DrawScope.mseg(c: Color, x1: Float, y1: Float, x2: Float, y2: Float, w: Float = SW_MENU) {
    drawLine(c, Offset(x1, y1), Offset(x2, y2), strokeWidth = w, cap = StrokeCap.Round)
}

private fun Color.mfade(f: Float): Color = copy(alpha = alpha * DockGlyphMath.clamp01(f))

internal fun DrawScope.drawMenuGlyph(glyph: MenuGlyph, t: Float, s: Float, c: Color, p: GlyphPaths) {
    inMenuGrid {
        when (glyph) {
            MenuGlyph.UJing -> drawUJingGlyph(t, s, c, p)
            MenuGlyph.Takeout -> drawTakeoutGlyph(t, s, c, p)
            MenuGlyph.Truck -> drawTruckGlyph(t, s, c, p)
            MenuGlyph.Bike -> drawBikeGlyph(t, s, c)
            MenuGlyph.Water -> drawWaterGlyph(t, s, c, p)
            MenuGlyph.Shower -> drawShowerGlyph(t, s, c, p)
            MenuGlyph.Dryer -> drawDryerGlyph(t, s, c, p)
            MenuGlyph.Washer -> drawWasherGlyph(t, s, c, p)
            MenuGlyph.Trophy -> drawTrophyGlyph(t, s, c, p)
            MenuGlyph.Exam -> drawExamGlyph(t, s, c, p)
            MenuGlyph.Classroom -> drawClassroomGlyph(t, s, c, p)
            MenuGlyph.Library -> drawLibraryGlyph(t, s, c, p)
            MenuGlyph.QrCode -> drawQrCodeGlyph(t, s, c)
            MenuGlyph.Person -> drawPersonGlyph(t, s, c, p)
            MenuGlyph.Shop -> drawShopGlyph(t, s, c, p)
            MenuGlyph.Bag -> drawBagGlyph(t, s, c, p)
            MenuGlyph.Package -> drawPackageGlyph(t, s, c, p)
            MenuGlyph.Home -> drawHomeGlyph(t, s, c, p)
        }
    }
}

// 1. U净（呼应官方 U 形 + 右上缺口圆点）
private fun DrawScope.drawUJingGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val tilt = m.kf(t, m.UJingTiltT, m.UJingTiltV)
    val dotHop = m.kf(t, m.UJingDotHopT, m.UJingDotHopV)
    val dotScale = m.kf(t, m.UJingDotScaleT, m.UJingDotScaleV)
    withTransform({ rotate(tilt, Offset(12f, 16f)) }) {
        val u = p.a
        u.rewind()
        u.moveTo(6.4f, 5.2f)
        u.lineTo(6.4f, 12.6f)
        u.cubicTo(6.4f, 16.4f, 8.8f, 18.8f, 12f, 18.8f)
        u.cubicTo(15.2f, 18.8f, 17.6f, 16.4f, 17.6f, 12.6f)
        u.lineTo(17.6f, 10.0f)
        drawPath(u, c, style = Stroke(width = if (s > 0.001f) 2.5f + 0.9f * s else 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        val dc = Offset(17.6f, 5.6f + dotHop)
        withTransform({ scale(dotScale, dotScale, dc) }) {
            if (s > 0.001f) drawCircle(c.mfade(s), radius = 2.25f, center = dc)
            drawCircle(c, radius = 2.15f, center = dc, style = MenuThinStroke)
        }
    }
}

// 2. 外卖（餐盒掀盖 + 热气）
private fun DrawScope.drawTakeoutGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val hop = m.kf(t, m.TakeoutHopT, m.TakeoutHopV)
    val lid = m.kf(t, m.TakeoutLidT, m.TakeoutLidV)
    withTransform({ translate(0f, hop) }) {
        // 盒身
        val box = p.a
        box.rewind()
        box.moveTo(5.2f, 10.4f)
        box.lineTo(18.8f, 10.4f)
        box.lineTo(17.4f, 19.0f)
        box.arcTo(Rect(14.6f, 17.6f, 17.4f, 20.4f), 0f, 90f, false)
        box.lineTo(8.0f, 20.4f)
        box.arcTo(Rect(6.6f, 17.6f, 9.4f, 20.4f), 90f, 90f, false)
        box.close()
        if (s > 0.001f) drawPath(box, c.mfade(s * 0.30f))
        drawPath(box, c, style = MenuStroke)

        // 盖子与提手（绕左缘微微掀开）
        withTransform({ rotate(lid, Offset(5.2f, 10.4f)) }) {
            val top = p.b
            top.rewind()
            top.moveTo(4.0f, 10.4f)
            top.lineTo(6.6f, 7.6f)
            top.lineTo(17.4f, 7.6f)
            top.lineTo(20.0f, 10.4f)
            top.close()
            if (s > 0.001f) drawPath(top, c.mfade(s))
            drawPath(top, c, style = MenuStroke)
        }
        // 热气两缕（错峰上升）
        for (i in 0 until m.STEAM_LINES) {
            val lv = m.kf(m.local(t, m.STEAM_BASE + m.STEAM_STEP * i, m.STEAM_DUR), m.TakeoutSteamT, m.TakeoutSteamV)
            val sx = if (i == 0) 9.8f else 14.2f
            val dy = -1.8f * lv
            val sa = (0.35f + 0.65f * lv) * if (t < 0.01f || t > 0.99f) 0f else 1f
            if (sa > 0.05f) {
                mseg(c.mfade(sa), sx, 5.8f + dy, sx, 3.6f + dy, 1.6f)
            }
        }
    }
}

// 3. 快递 / 顺丰（货车：货厢 + 驾驶室 + 滚轮 + 速度线）
private fun DrawScope.drawTruckGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val hop = m.kf(t, m.TruckHopT, m.TruckHopV)
    val tilt = m.kf(t, m.TruckTiltT, m.TruckTiltV)
    val spin = 90f * m.kf(t, m.TruckWheelSpinT, m.TruckWheelSpinV)
    val trail = m.kf(t, m.TruckTrailT, m.TruckTrailV)
    withTransform({
        translate(0f, hop)
        rotate(tilt, Offset(12f, 15.2f))
    }) {
        // 货厢
        val cargo = p.a
        cargo.rewind()
        cargo.addRoundRect(
            RoundRect(
                left = 3.2f, top = 6.0f, right = 14.2f, bottom = 15.0f,
                topLeftCornerRadius = CornerRadius(1.8f),
                topRightCornerRadius = CornerRadius(1.8f),
            )
        )
        if (s > 0.001f) drawPath(cargo, c.mfade(s))
        drawPath(cargo, c, style = MenuStroke)

        // 驾驶室
        val cab = p.b
        cab.rewind()
        cab.moveTo(14.2f, 8.8f)
        cab.lineTo(18.0f, 8.8f)
        cab.lineTo(20.8f, 12.2f)
        cab.lineTo(20.8f, 15.0f)
        cab.lineTo(14.2f, 15.0f)
        cab.close()
        drawPath(cab, c, style = MenuStroke)

        // 尾迹速度线（仅动画期间出现）
        if (trail > 0.05f) {
            mseg(c.mfade(trail * 0.75f), 0.8f, 8.8f, 2.2f, 8.8f, 1.5f)
            mseg(c.mfade(trail * 0.6f), 0.4f, 12.0f, 2.0f, 12.0f, 1.5f)
        }
    }
    // 前后轮（留在地面，与车身底边贴合，随 spin 转过 90° 四辐周期）
    for (wx in floatArrayOf(7.4f, 17.3f)) {
        val wc = Offset(wx, 17.4f)
        drawCircle(c, radius = 2.3f, center = wc, style = MenuStroke)
        withTransform({ rotate(spin, wc) }) {
            mseg(c, wx - 1.0f, 17.4f, wx + 1.0f, 17.4f, 1.1f)
            mseg(c, wx, 16.4f, wx, 18.4f, 1.1f)
        }
    }
}

// 4. 哈啰（单车：双轮旋转 + 车架轻晃）
private fun DrawScope.drawBikeGlyph(t: Float, s: Float, c: Color) {
    val m = MenuGlyphMath
    val hop = m.kf(t, m.BikeHopT, m.BikeHopV)
    val tilt = m.kf(t, m.BikeTiltT, m.BikeTiltV)
    val spin = 90f * m.kf(t, m.BikeWheelSpinT, m.BikeWheelSpinV)
    val lw = Offset(5.6f, 16.0f)
    val rw = Offset(18.4f, 16.0f)
    for (wc in arrayOf(lw, rw)) {
        if (s > 0.001f) drawCircle(c.mfade(s * 0.25f), radius = 3.6f, center = wc)
        drawCircle(c, radius = 3.6f, center = wc, style = MenuStroke)
        withTransform({ rotate(spin, wc) }) {
            mseg(c, wc.x - 1.8f, wc.y, wc.x + 1.8f, wc.y, 1.1f)
            mseg(c, wc.x, wc.y - 1.8f, wc.x, wc.y + 1.8f, 1.1f)
        }
    }
    withTransform({
        translate(0f, hop)
        rotate(tilt, Offset(12f, 15.6f))
    }) {
        // 车架三角
        mseg(c, 5.6f, 16.0f, 10.6f, 10.2f, 1.9f)
        mseg(c, 10.6f, 10.2f, 16.4f, 10.2f, 1.9f)
        mseg(c, 5.6f, 16.0f, 11.8f, 16.0f, 1.9f)
        mseg(c, 10.6f, 10.2f, 11.8f, 16.0f, 1.9f)
        // 前叉与车把
        mseg(c, 18.4f, 16.0f, 15.6f, 7.6f, 1.9f)
        mseg(c, 14.0f, 7.6f, 17.6f, 7.6f, 1.9f)
        // 车座
        mseg(c, 8.6f, 8.6f, 11.8f, 8.6f, 2.0f)
    }
}

// 5. 饮水（水滴：落下压扁回弹 + 水面涟漪）
private fun DrawScope.drawWaterGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val dy = m.kf(t, m.WaterDropT, m.WaterDropV)
    val sx = m.kf(t, m.WaterSyT, m.WaterSxV)
    val sy = m.kf(t, m.WaterSyT, m.WaterSyV)
    val ripple = m.kf(t, m.WaterRippleT, m.WaterRippleV)
    withTransform({
        translate(0f, dy)
        scale(sx, sy, Offset(12f, 18.2f))
    }) {
        val drop = p.a
        drop.rewind()
        drop.moveTo(12f, 3.6f)
        drop.cubicTo(12f, 3.6f, 18.4f, 10.6f, 18.4f, 14.4f)
        drop.cubicTo(18.4f, 18.1f, 15.5f, 20.6f, 12f, 20.6f)
        drop.cubicTo(8.5f, 20.6f, 5.6f, 18.1f, 5.6f, 14.4f)
        drop.cubicTo(5.6f, 10.6f, 12f, 3.6f, 12f, 3.6f)
        drop.close()
        if (s > 0.001f) drawPath(drop, c.mfade(s))
        drawPath(drop, c, style = MenuStroke)
    }
    if (ripple > 0.05f) {
        val rx = 6.2f + 4.4f * ripple
        drawArc(
            color = c.mfade(ripple * 0.85f),
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(12f - rx, 17.8f),
            size = Size(rx * 2f, 3.6f),
            style = MenuThinStroke,
        )
    }
}

// 6. 洗浴（花洒：喷头微仰 + 三串水珠错峰落下）
private fun DrawScope.drawShowerGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val tilt = m.kf(t, m.ShowerTiltT, m.ShowerTiltV)
    withTransform({ rotate(tilt, Offset(15.5f, 6.2f)) }) {
        // 水管
        val pipe = p.a
        pipe.rewind()
        pipe.moveTo(19.6f, 13.0f)
        pipe.lineTo(19.6f, 7.6f)
        pipe.cubicTo(19.6f, 4.8f, 17.4f, 3.8f, 14.8f, 4.8f)
        pipe.lineTo(11.6f, 6.6f)
        drawPath(pipe, c, style = MenuStroke)

        // 花洒头
        val head = p.b
        head.rewind()
        head.moveTo(6.0f, 10.6f)
        head.cubicTo(7.4f, 6.4f, 12.2f, 5.4f, 14.6f, 8.8f)
        head.lineTo(15.2f, 10.6f)
        head.close()
        if (s > 0.001f) drawPath(head, c.mfade(s))
        drawPath(head, c, style = MenuStroke)
    }
    // 三列错峰水珠
    val xs = floatArrayOf(7.2f, 10.6f, 14.0f)
    for (i in 0 until m.SHOWER_DROPS) {
        val k = m.kf(m.local(t, m.SHOWER_DROP_BASE + m.SHOWER_DROP_STEP * i, m.SHOWER_DROP_DUR), m.ShowerDropT, m.ShowerDropV)
        val y1 = 13.6f + 1.8f * k
        val y2 = y1 + 1.8f + 1.2f * k
        mseg(c, xs[i], y1, xs[i] - 0.5f, y2, 1.9f)
        drawCircle(c, radius = 0.95f, center = Offset(xs[i] - 0.8f, 19.6f + 0.8f * k))
    }
}

// 7. 吹风（吹风机：机身轻仰后坐 + 三条热风波浪线飘出）
private fun DrawScope.drawDryerGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val tilt = m.kf(t, m.DryerTiltT, m.DryerTiltV)
    val shift = m.kf(t, m.DryerShiftT, m.DryerShiftV)
    withTransform({
        translate(shift, 0f)
        rotate(tilt, Offset(8.5f, 14.5f))
    }) {
        // 机身筒
        val body = p.a
        body.rewind()
        body.moveTo(4.6f, 10.2f)
        body.cubicTo(4.6f, 7.6f, 6.6f, 6.2f, 9.2f, 6.2f)
        body.lineTo(15.2f, 7.6f)
        body.lineTo(15.2f, 12.6f)
        body.lineTo(9.2f, 14.0f)
        body.cubicTo(6.6f, 14.0f, 4.6f, 12.6f, 4.6f, 10.2f)
        body.close()
        if (s > 0.001f) drawPath(body, c.mfade(s))
        drawPath(body, c, style = MenuStroke)

        // 手柄
        val handle = p.b
        handle.rewind()
        handle.moveTo(9.2f, 14.0f)
        handle.lineTo(8.0f, 19.4f)
        handle.lineTo(10.6f, 19.4f)
        handle.lineTo(11.8f, 13.5f)
        drawPath(handle, c, style = MenuStroke)
    }
    // 三条热风线（错峰飘出）
    val ys = floatArrayOf(7.8f, 10.2f, 12.6f)
    for (i in 0 until m.DRYER_WAVES) {
        val k = m.kf(m.local(t, m.DRYER_WAVE_BASE + m.DRYER_WAVE_STEP * i, m.DRYER_WAVE_DUR), m.DryerWaveT, m.DryerWaveV)
        val x1 = 17.6f + 0.9f * k
        val x2 = 20.6f + 1.2f * k
        mseg(c, x1, ys[i], x2, ys[i], 1.8f)
    }
}

// 8. 洗衣（洗衣机：机身微震 + 滚筒旋涡转满整圈 360°）
private fun DrawScope.drawWasherGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val tilt = m.kf(t, m.WasherTiltT, m.WasherTiltV)
    val hop = m.kf(t, m.WasherHopT, m.WasherHopV)
    val spin = 360f * m.kf(t, m.WasherSpinT, m.WasherSpinV)
    withTransform({
        translate(0f, hop)
        rotate(tilt, Offset(12f, 20.4f))
    }) {
        // 顶栏填充
        if (s > 0.001f) {
            p.a.rewind()
            p.a.addRoundRect(
                RoundRect(
                    left = 4.6f, top = 3.6f, right = 19.4f, bottom = 8.0f,
                    topLeftCornerRadius = CornerRadius(2.4f),
                    topRightCornerRadius = CornerRadius(2.4f),
                )
            )
            drawPath(p.a, c.mfade(s))
        }
        // 外壳
        drawRoundRect(
            c,
            topLeft = Offset(4.6f, 3.6f),
            size = Size(14.8f, 16.8f),
            cornerRadius = CornerRadius(2.4f),
            style = MenuStroke,
        )
        mseg(c, 4.6f, 8.0f, 19.4f, 8.0f, 1.8f)
        drawCircle(c, radius = 0.9f, center = Offset(8.0f, 5.8f))
        drawCircle(c, radius = 0.9f, center = Offset(11.0f, 5.8f))

        // 滚筒外圈
        val dc = Offset(12f, 14.2f)
        drawCircle(c, radius = 4.2f, center = dc, style = MenuStroke)
        // 滚筒内水波（旋转 360°）
        withTransform({ rotate(spin, dc) }) {
            drawArc(
                color = c,
                startAngle = 15f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(dc.x - 2.2f, dc.y - 2.2f),
                size = Size(4.4f, 4.4f),
                style = MenuThinStroke,
            )
        }
    }
}

// 9. 成绩（奖杯：跳起压扁 + 星点错峰闪烁）
private fun DrawScope.drawTrophyGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val hop = m.kf(t, m.TrophyHopT, m.TrophyHopV)
    val sx = m.kf(t, m.TrophySqT, m.TrophySxV)
    val sy = m.kf(t, m.TrophySqT, m.TrophySyV)
    withTransform({
        translate(0f, hop)
        scale(sx, sy, Offset(12f, 20.0f))
    }) {
        // 杯身
        val cup = p.a
        cup.rewind()
        cup.moveTo(7.0f, 4.6f)
        cup.lineTo(17.0f, 4.6f)
        cup.lineTo(16.6f, 10.6f)
        cup.cubicTo(16.4f, 13.8f, 14.5f, 15.6f, 12f, 15.6f)
        cup.cubicTo(9.5f, 15.6f, 7.6f, 13.8f, 7.4f, 10.6f)
        cup.close()
        if (s > 0.001f) drawPath(cup, c.mfade(s))
        drawPath(cup, c, style = MenuStroke)

        // 双耳提手
        drawArc(
            c, startAngle = 90f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(3.4f, 5.8f), size = Size(4.4f, 5.4f), style = MenuThinStroke,
        )
        drawArc(
            c, startAngle = -90f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(16.2f, 5.8f), size = Size(4.4f, 5.4f), style = MenuThinStroke,
        )

        // 底座
        mseg(c, 12f, 15.6f, 12f, 19.6f)
        mseg(c, 8.0f, 19.8f, 16.0f, 19.8f)
    }
    // 顶部星光闪烁（仅动画期间明显）
    for (i in 0 until m.TROPHY_STARS) {
        val k = m.kf(m.local(t, m.TROPHY_STAR_BASE + m.TROPHY_STAR_STEP * i, m.TROPHY_STAR_DUR), m.TrophyStarT, m.TrophyStarV)
        if (k > 0.08f) {
            val sx0 = if (i == 0) 4.8f else 19.4f
            val sy0 = if (i == 0) 3.4f else 3.8f
            val arm = 1.6f * k.coerceAtMost(1.25f)
            mseg(c.mfade(k), sx0 - arm, sy0, sx0 + arm, sy0, 1.3f)
            mseg(c.mfade(k), sx0, sy0 - arm, sx0, sy0 + arm, 1.3f)
        }
    }
}

// 10. 考试（试卷：与底栏学士帽形成互补，轻弹微倾 + 折角 + 对勾）
private fun DrawScope.drawExamGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val hop = m.kf(t, m.ExamHopT, m.ExamHopV)
    val tilt = m.kf(t, m.ExamTiltT, m.ExamTiltV)
    val tick = m.kf(t, m.ExamTickT, m.ExamTickV)
    withTransform({
        translate(0f, hop)
        rotate(tilt, Offset(12f, 12f))
    }) {
        // 纸张主体（右上角折角）
        val sheet = p.a
        sheet.rewind()
        sheet.moveTo(6.2f, 3.8f)
        sheet.lineTo(14.4f, 3.8f)
        sheet.lineTo(18.6f, 8.0f)
        sheet.lineTo(18.6f, 18.8f)
        sheet.arcTo(Rect(15.8f, 17.6f, 18.6f, 20.4f), 0f, 90f, false)
        sheet.lineTo(7.6f, 20.4f)
        sheet.arcTo(Rect(5.4f, 17.6f, 8.2f, 20.4f), 90f, 90f, false)
        sheet.lineTo(5.4f, 5.2f)
        sheet.arcTo(Rect(5.4f, 3.8f, 8.2f, 6.6f), 180f, 90f, false)
        sheet.close()
        if (s > 0.001f) drawPath(sheet, c.mfade(s * 0.25f))
        drawPath(sheet, c, style = MenuStroke)

        // 右上折角填充
        val fold = p.b
        fold.rewind()
        fold.moveTo(14.4f, 3.8f)
        fold.lineTo(14.4f, 8.0f)
        fold.lineTo(18.6f, 8.0f)
        fold.close()
        if (s > 0.001f) drawPath(fold, c.mfade(s))
        drawPath(fold, c, style = MenuThinStroke)

        // 题行
        mseg(c, 8.6f, 10.6f, 15.2f, 10.6f, 1.7f)
        mseg(c, 8.6f, 13.8f, 12.2f, 13.8f, 1.7f)

        // 右下角对勾（弹跳）
        withTransform({ scale(tick, tick, Offset(13.6f, 16.4f)) }) {
            val check = p.c
            check.rewind()
            check.moveTo(10.8f, 16.8f)
            check.lineTo(12.6f, 18.2f)
            check.lineTo(16.0f, 14.8f)
            drawPath(check, c, style = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

// 11. 空教室（门框 + 向内推开的门板）
private fun DrawScope.drawClassroomGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val swing = m.kf(t, m.DoorSwingT, m.DoorSwingV)
    val hop = m.kf(t, m.DoorHopT, m.DoorHopV)
    withTransform({ translate(0f, hop) }) {
        // 门槛与门框
        mseg(c, 3.6f, 20.2f, 20.4f, 20.2f)
        val frame = p.a
        frame.rewind()
        frame.moveTo(6.0f, 20.2f)
        frame.lineTo(6.0f, 5.4f)
        frame.arcTo(Rect(6.0f, 4.0f, 8.8f, 6.8f), 180f, 90f, false)
        frame.lineTo(16.6f, 4.0f)
        frame.arcTo(Rect(15.2f, 4.0f, 18.0f, 6.8f), 270f, 90f, false)
        frame.lineTo(18.0f, 20.2f)
        drawPath(frame, c, style = MenuStroke)

        // 门板（绕左框内侧旋转收窄，表现推开透视）
        val doorW = (11.6f * (1f - 0.56f * swing)).coerceAtLeast(3.2f)
        val tiltY = 1.6f * swing
        val leaf = p.b
        leaf.rewind()
        leaf.moveTo(6.2f, 4.4f)
        leaf.lineTo(6.2f + doorW, 4.4f + tiltY)
        leaf.lineTo(6.2f + doorW, 20.0f - tiltY)
        leaf.lineTo(6.2f, 20.0f)
        leaf.close()
        if (s > 0.001f) drawPath(leaf, c.mfade(s))
        drawPath(leaf, c, style = MenuThinStroke)

        // 门把手
        val kx = (6.2f + doorW - 2.1f).coerceAtLeast(7.8f)
        drawCircle(if (s > 0.5f) Color.White.copy(alpha = 0.85f) else c, radius = 0.95f, center = Offset(kx, 12.6f))
    }
}

// 12. 图书馆（打开的书本 + 右页向左翻）
private fun DrawScope.drawLibraryGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val hop = m.kf(t, m.BookHopT, m.BookHopV)
    val flip = m.kf(t, m.BookFlipT, m.BookFlipV)
    withTransform({ translate(0f, hop) }) {
        // 左页
        val leftPage = p.a
        leftPage.rewind()
        leftPage.moveTo(12f, 6.8f)
        leftPage.cubicTo(9.8f, 5.2f, 6.2f, 5.0f, 3.6f, 6.0f)
        leftPage.lineTo(3.6f, 18.2f)
        leftPage.cubicTo(6.2f, 17.2f, 9.8f, 17.4f, 12f, 19.2f)
        leftPage.close()
        if (s > 0.001f) drawPath(leftPage, c.mfade(s))
        drawPath(leftPage, c, style = MenuStroke)

        // 右页
        val rightPage = p.b
        rightPage.rewind()
        rightPage.moveTo(12f, 6.8f)
        rightPage.cubicTo(14.2f, 5.2f, 17.8f, 5.0f, 20.4f, 6.0f)
        rightPage.lineTo(20.4f, 18.2f)
        rightPage.cubicTo(17.8f, 17.2f, 14.2f, 17.4f, 12f, 19.2f)
        rightPage.close()
        if (s > 0.001f) drawPath(rightPage, c.mfade(s * 0.25f))
        drawPath(rightPage, c, style = MenuStroke)

        // 翻页动画（绕书脊从右往左翻动弧线）
        if (flip > 0.03f) {
            val edgeX = 12f + (1f - 2f * flip) * 7.6f
            val liftY = sin(flip * Math.PI).toFloat() * 3.0f
            val sheet = p.c
            sheet.rewind()
            sheet.moveTo(12f, 6.8f)
            sheet.cubicTo(12f + (edgeX - 12f) * 0.5f, 4.6f - liftY, edgeX, 4.4f - liftY * 0.5f, edgeX, 6.0f - liftY * 0.4f)
            sheet.lineTo(edgeX, 17.8f - liftY * 0.4f)
            sheet.cubicTo(edgeX, 17.0f - liftY * 0.3f, 12f + (edgeX - 12f) * 0.5f, 17.0f - liftY * 0.5f, 12f, 19.2f)
            drawPath(sheet, c, style = MenuThinStroke)
        }
    }
}

// 13. 身份码（二维码：三个定位块错峰弹跳 + 扫描线上下扫过）
private fun DrawScope.drawQrCodeGlyph(t: Float, s: Float, c: Color) {
    val m = MenuGlyphMath
    val finders = arrayOf(
        Offset(4.0f, 4.0f),   // 左上
        Offset(13.6f, 4.0f),  // 右上
        Offset(4.0f, 13.6f),  // 左下
    )
    finders.forEachIndexed { i, tl ->
        val k = m.kf(m.local(t, m.QR_FINDER_BASE + m.QR_FINDER_STEP * i, m.QR_FINDER_DUR), m.QrPulseT, m.QrPulseV)
        val center = Offset(tl.x + 3.2f, tl.y + 3.2f)
        withTransform({ scale(k, k, center) }) {
            drawRoundRect(
                c,
                topLeft = tl,
                size = Size(6.4f, 6.4f),
                cornerRadius = CornerRadius(1.2f),
                style = MenuThinStroke,
            )
            val core = if (s > 0.001f) 2.6f else 1.6f
            drawRoundRect(
                if (s > 0.001f) c.mfade(0.35f + 0.65f * s) else c,
                topLeft = Offset(center.x - core / 2f, center.y - core / 2f),
                size = Size(core, core),
                cornerRadius = CornerRadius(0.45f),
            )
        }
    }
    // 右下数据点阵
    drawRoundRect(c, topLeft = Offset(13.8f, 13.8f), size = Size(2.4f, 2.4f), cornerRadius = CornerRadius(0.4f))
    drawRoundRect(c, topLeft = Offset(17.6f, 13.8f), size = Size(2.4f, 2.4f), cornerRadius = CornerRadius(0.4f))
    drawRoundRect(c, topLeft = Offset(13.8f, 17.6f), size = Size(2.4f, 2.4f), cornerRadius = CornerRadius(0.4f))
    drawRoundRect(c, topLeft = Offset(17.6f, 17.6f), size = Size(2.4f, 2.4f), cornerRadius = CornerRadius(0.4f))

    // 扫描线（仅动画期间扫过）
    val scan = m.kf(t, m.QrScanT, m.QrScanV)
    if (scan > 0.04f) {
        val sy = 3.6f + 16.8f * scan
        mseg(c, 2.8f, sy, 21.2f, sy, 1.9f)
    }
}

// 14. 我的（人像：头轻点 + 肩线微弹）
private fun DrawScope.drawPersonGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val nod = m.kf(t, m.PersonNodT, m.PersonNodV)
    val sx = m.kf(t, m.PersonSqT, m.PersonSxV)
    val sy = m.kf(t, m.PersonSqT, m.PersonSyV)
    val headCenter = Offset(12f, 8.2f + nod)
    if (s > 0.001f) drawCircle(c.mfade(s), radius = 3.6f, center = headCenter)
    drawCircle(c, radius = 3.6f, center = headCenter, style = MenuStroke)

    withTransform({ scale(sx, sy, Offset(12f, 20.0f)) }) {
        val body = p.a
        body.rewind()
        body.moveTo(5.0f, 19.6f)
        body.cubicTo(5.0f, 15.2f, 8.0f, 13.8f, 12f, 13.8f)
        body.cubicTo(16.0f, 13.8f, 19.0f, 15.2f, 19.0f, 19.6f)
        if (s > 0.001f) {
            body.close()
            drawPath(body, c.mfade(s * 0.30f))
            // 仅描边上弧与底边
            drawPath(body, c, style = MenuStroke)
        } else {
            drawPath(body, c, style = MenuStroke)
        }
    }
}

// 15. 拼多多（店铺：三个波浪遮阳棚依次抖开）
private fun DrawScope.drawShopGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val hop = m.kf(t, m.ShopHopT, m.ShopHopV)
    val drop = m.kf(t, m.ShopDropT, m.ShopDropV)
    withTransform({ translate(0f, hop) }) {
        val by = 9.8f + 0.9f * drop
        val left = 3.6f
        val right = 20.4f
        val top = 4.6f
        val w = (right - left) / m.SHOP_SCALLOPS
        val r = w / 2f
        val awning = p.a
        awning.rewind()
        awning.moveTo(5.6f, top)
        awning.lineTo(18.4f, top)
        awning.lineTo(right, by)
        for (i in m.SHOP_SCALLOPS - 1 downTo 0) {
            val ky = m.kf(
                m.local(t, m.SHOP_SCALLOP_BASE + m.SHOP_SCALLOP_STEP * i, m.SHOP_SCALLOP_DUR),
                m.ShopScallopT, m.ShopScallopV,
            )
            val cx = left + w * (i + 0.5f)
            awning.arcTo(Rect(cx - r, by - r * ky, cx + r, by + r * ky), 0f, 180f, false)
        }
        awning.close()
        if (s > 0.001f) drawPath(awning, c.mfade(s))
        drawPath(awning, c, style = MenuStroke)

        // 店身
        val body = p.b
        body.rewind()
        body.moveTo(5.0f, 12.2f)
        body.lineTo(5.0f, 18.8f)
        body.arcTo(Rect(5.0f, 17.2f, 8.2f, 20.4f), 180f, -90f, false)
        body.lineTo(17.4f, 20.4f)
        body.arcTo(Rect(15.8f, 17.2f, 19.0f, 20.4f), 90f, -90f, false)
        body.lineTo(19.0f, 12.2f)
        drawPath(body, c, style = MenuStroke)

        // 小门
        if (s > 0.001f) {
            drawRoundRect(c.mfade(s), topLeft = Offset(9.8f, 14.8f), size = Size(4.4f, 5.6f), cornerRadius = CornerRadius(1.2f))
        }
        drawRoundRect(c, topLeft = Offset(9.8f, 14.8f), size = Size(4.4f, 5.6f), cornerRadius = CornerRadius(1.2f), style = MenuThinStroke)
    }
}

// 16. 淘宝（购物袋：袋身晃动起跳 + 提手提起弹回）
private fun DrawScope.drawBagGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val hop = m.kf(t, m.BagHopT, m.BagHopV)
    val tilt = m.kf(t, m.BagTiltT, m.BagTiltV)
    val handleLift = m.kf(t, m.BagHandleT, m.BagHandleV)
    withTransform({
        translate(0f, hop)
        rotate(tilt, Offset(12f, 7.6f))
    }) {
        // 提手
        val handle = p.a
        handle.rewind()
        handle.moveTo(8.6f, 8.4f)
        handle.cubicTo(8.6f, 3.8f + handleLift, 15.4f, 3.8f + handleLift, 15.4f, 8.4f)
        drawPath(handle, c, style = MenuStroke)

        // 袋身
        val bag = p.b
        bag.rewind()
        bag.moveTo(5.6f, 8.2f)
        bag.lineTo(18.4f, 8.2f)
        bag.lineTo(19.4f, 18.2f)
        bag.arcTo(Rect(16.2f, 17.2f, 19.4f, 20.4f), 0f, 90f, false)
        bag.lineTo(7.8f, 20.4f)
        bag.arcTo(Rect(4.6f, 17.2f, 7.8f, 20.4f), 90f, 90f, false)
        bag.close()
        if (s > 0.001f) drawPath(bag, c.mfade(s * 0.30f))
        drawPath(bag, c, style = MenuStroke)

        // 袋口翻边强调
        if (s > 0.001f) {
            drawRoundRect(c.mfade(s), topLeft = Offset(5.6f, 8.2f), size = Size(12.8f, 3.2f), cornerRadius = CornerRadius(0.6f))
        }
        mseg(c, 5.6f, 11.4f, 18.4f, 11.4f, 1.6f)
    }
}

// 17. 京东（包裹纸箱：落地压扁回弹 + 封口胶带微抖）
private fun DrawScope.drawPackageGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val hop = m.kf(t, m.PkgHopT, m.PkgHopV)
    val sx = m.kf(t, m.PkgSqT, m.PkgSxV)
    val sy = m.kf(t, m.PkgSqT, m.PkgSyV)
    val flap = m.kf(t, m.PkgFlapT, m.PkgFlapV)
    withTransform({
        translate(0f, hop)
        scale(sx, sy, Offset(12f, 20.0f))
    }) {
        // 箱盖顶部填充
        if (s > 0.001f) {
            p.a.rewind()
            p.a.addRoundRect(
                RoundRect(
                    left = 4.2f, top = 4.6f + flap * 0.4f, right = 19.8f, bottom = 9.0f + flap * 0.4f,
                    topLeftCornerRadius = CornerRadius(1.8f),
                    topRightCornerRadius = CornerRadius(1.8f),
                )
            )
            drawPath(p.a, c.mfade(s))
        }
        // 外箱盖
        drawRoundRect(
            c,
            topLeft = Offset(4.2f, 4.6f + flap * 0.4f),
            size = Size(15.6f, 4.4f),
            cornerRadius = CornerRadius(1.8f),
            style = MenuStroke,
        )
        // 箱体
        val body = p.b
        body.rewind()
        body.moveTo(5.6f, 9.0f)
        body.lineTo(5.6f, 18.2f)
        body.arcTo(Rect(5.6f, 16.8f, 8.8f, 20.0f), 180f, -90f, false)
        body.lineTo(16.8f, 20.0f)
        body.arcTo(Rect(15.2f, 16.8f, 18.4f, 20.0f), 90f, -90f, false)
        body.lineTo(18.4f, 9.0f)
        drawPath(body, c, style = MenuStroke)

        // 中央条码/拉手槽
        mseg(c, 9.6f, 13.4f, 14.4f, 13.4f, 2.0f)
    }
}

// 18. 如意邻里（房子：屋顶弹起回落 + 门轻弹）
private fun DrawScope.drawHomeGlyph(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = MenuGlyphMath
    val roofLift = m.kf(t, m.HomeRoofT, m.HomeRoofV)
    val sx = m.kf(t, m.HomeSqT, m.HomeSxV)
    val sy = m.kf(t, m.HomeSqT, m.HomeSyV)
    withTransform({ scale(sx, sy, Offset(12f, 20.0f)) }) {
        // 墙体
        val walls = p.a
        walls.rewind()
        walls.moveTo(6.0f, 10.6f)
        walls.lineTo(6.0f, 18.6f)
        walls.arcTo(Rect(6.0f, 17.2f, 8.8f, 20.0f), 180f, -90f, false)
        walls.lineTo(16.6f, 20.0f)
        walls.arcTo(Rect(15.2f, 17.2f, 18.0f, 20.0f), 90f, -90f, false)
        walls.lineTo(18.0f, 10.6f)
        drawPath(walls, c, style = MenuStroke)

        // 门
        if (s > 0.001f) {
            drawRoundRect(c.mfade(s), topLeft = Offset(9.8f, 14.2f), size = Size(4.4f, 5.8f), cornerRadius = CornerRadius(1.1f))
        }
        drawRoundRect(c, topLeft = Offset(9.8f, 14.2f), size = Size(4.4f, 5.8f), cornerRadius = CornerRadius(1.1f), style = MenuThinStroke)

        // 屋顶（独立弹起）
        withTransform({ translate(0f, roofLift) }) {
            val roof = p.b
            roof.rewind()
            roof.moveTo(3.4f, 11.4f)
            roof.lineTo(12f, 4.2f)
            roof.lineTo(20.6f, 11.4f)
            roof.close()
            if (s > 0.001f) drawPath(roof, c.mfade(s))
            drawPath(roof, c, style = MenuStroke)
        }
    }
}
