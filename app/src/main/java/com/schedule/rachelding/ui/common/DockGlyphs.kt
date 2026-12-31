package com.schedule.rachelding.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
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
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 底栏的动态图标：今日 / 课程 / 服务 / 学习，外加右侧「常用功能」圆钮的 ⋮⋮⋮ → ✕ 变形。
 *
 * ── 为什么自己画，不用 Material Icon ─────────────────────────────────
 * Material 的 ImageVector 是一整块静态路径，只能整体缩放 / 换色，做不出「太阳光芒
 * 依次迸开、日历翻页、遮阳棚落下、学士帽抛起流苏甩动」这种分部件的动作。
 * 这里按 24 格网格（与 Material 同一套坐标）手绘，每个部件单独受关键帧驱动。
 *
 * ── 动画模型 ──────────────────────────────────────────────────────
 *  · play：一次性进度 0 → 1（[DockGlyphMath.PLAY_MS]，线性，缓动写在关键帧里）。
 *    所有「姿态」关键帧首尾同值，静止时恒停在 1 —— 动画结束那一帧不会跳。
 *  · fill：选中 1（实心）/ 未选 0（描边），选中态本身也有形状差异，不只靠颜色。
 *  · 两个值都只在 drawBehind 里读：动画全程只重绘、不重组。
 *  · 底栏的「基础行」和「透镜放大行」是两份组合，共用同一个 [DockGlyphMotion]，
 *    按下时透镜里看到的图标与松手后底栏上的图标是同一帧，不会两份各播各的。
 *
 * 播放时机：选中项变化（点击、拖动换项、从别处切 tab 都算）；再点一次已选中的 tab
 * 也会重播（[DockGlyphAnimator.replay]）。系统或应用内关闭动效时直接落终态。
 */
enum class DockGlyph { Today, Course, Service, Study }

/** 单个底栏格子的动画状态；构造只在 [rememberDockGlyphAnimator] 里发生。 */
@Stable
class DockGlyphMotion internal constructor(selected: Boolean) {
    internal val play = Animatable(1f)
    internal val fill = Animatable(if (selected) 1f else 0f)
    /** 当前播放协程：连点时先取消再开新的，避免旧动画尾部回写进度 */
    internal var job: Job? = null
}

@Stable
class DockGlyphAnimator internal constructor(
    count: Int,
    selected: Int,
    private val scope: CoroutineScope,
) {
    private val motions = List(count.coerceAtLeast(1)) { DockGlyphMotion(it == selected) }

    operator fun get(index: Int): DockGlyphMotion = motions[index.coerceIn(0, motions.size - 1)]

    /** 手指按下 / 滑过时记录：选中状态回来时同格不再重复播一遍 */
    private var pressedIndex = -1
    private var pressedAt = 0L

    /** 从头播一遍图标动作（选中变化时自动调用；再点已选中的 tab 时由底栏回调）。 */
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

    /**
     * 手指按住 / 拖到这一格：立刻开播，不等 `selected` 状态从 ViewModel 回来
     * （mem 回写有一两帧延迟，等它就晚了，图标看着像没反应）。
     * 随后真的选中这格时 [consumePressedSkip] 会跳过同格重播，避免连播两次。
     */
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

    /** 选中变化时是否还应播一遍：刚按过/滑过这一格（600ms 内）就不重复了 */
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

/**
 * @param count 底栏格子数
 * @param selected 当前选中的格子下标（位置，不是 tab id）
 */
@Composable
fun rememberDockGlyphAnimator(count: Int, selected: Int): DockGlyphAnimator {
    val scope = rememberCoroutineScope()
    val animator = remember(count) { DockGlyphAnimator(count, selected, scope) }
    // 上一次的选中项：首帧不播（冷启动不该自己动一下），之后每次变化播新选中的那一格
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

/** 底栏 tab 图标：尺寸由 [modifier] 决定（底栏用 25dp），内容按 24 格居中等比缩放。 */
@Composable
fun DockGlyphIcon(
    glyph: DockGlyph,
    motion: DockGlyphMotion,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val paths = remember { GlyphPaths() }
    Spacer(
        modifier.drawBehind {
            drawDockGlyph(glyph, motion.play.value, motion.fill.value, tint, paths)
        }
    )
}

/**
 * 「常用功能」圆钮图标：[open] 为 true 时九宫格收拢成 ✕（带一点过冲的旋转）。
 */
@Composable
fun DockAppsGlyph(
    open: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val morph = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) {
        val target = if (open) 1f else 0f
        if (CdsReduceMotion.enabled) {
            morph.animateTo(target, spring(dampingRatio = 0.56f, stiffness = 420f))
        } else {
            morph.snapTo(target)
        }
    }
    Spacer(modifier.drawBehind { drawAppsMorph(morph.value, tint) })
}

// ─────────────────────────────────────────────────────────────────────────────
// 关键帧（纯数据，可单测：见 DockGlyphMathTest）
// ─────────────────────────────────────────────────────────────────────────────

internal object DockGlyphMath {
    const val PLAY_MS = 720
    const val FILL_MS = 240

    fun clamp01(x: Float): Float = if (x < 0f) 0f else if (x > 1f) 1f else x

    fun smooth(x: Float): Float {
        val c = clamp01(x)
        return c * c * (3f - 2f * c)
    }

    /** 子动作的局部进度：从 [start] 开始、持续 [dur]（都以总进度计） */
    fun local(t: Float, start: Float, dur: Float): Float = clamp01((t - start) / dur)

    // 错峰子动作：第 i 个从 BASE + STEP × i 开始、持续 DUR。最后一个也必须在 t = 1 前播完，
    // 否则动画结束那一帧会跳（单测校验 [staggerEnd]）。
    const val SUN_RAYS = 8
    const val SUN_RAY_STEP = 0.03f
    const val SUN_RAY_DUR = 0.79f
    const val CAL_DOTS = 6
    const val CAL_DOT_BASE = 0.30f
    const val CAL_DOT_STEP = 0.055f
    const val CAL_DOT_DUR = 0.42f
    const val STORE_SCALLOPS = 4
    const val STORE_SCALLOP_BASE = 0.08f
    const val STORE_SCALLOP_STEP = 0.07f
    const val STORE_SCALLOP_DUR = 0.5f

    /** 一组错峰子动作里最后一个的结束进度 */
    fun staggerEnd(base: Float, step: Float, dur: Float, count: Int): Float = base + step * (count - 1) + dur

    /** 分段 smoothstep 关键帧插值：[times] 从 0 递增到 1，[values] 一一对应 */
    fun kf(p: Float, times: FloatArray, values: FloatArray): Float {
        if (p <= times[0]) return values[0]
        for (i in 1 until times.size) {
            if (p <= times[i]) {
                val a = (p - times[i - 1]) / (times[i] - times[i - 1])
                return values[i - 1] + (values[i] - values[i - 1]) * smooth(a)
            }
        }
        return values[values.size - 1]
    }

    // 今日 · 太阳：整体转过一个光芒间隔（45°，八重对称，首尾同形），光芒依次迸开，核心先缩后弹
    val SunSpinT = floatArrayOf(0f, 0.5f, 0.72f, 1f)
    val SunSpinV = floatArrayOf(0f, 1.1f, 0.97f, 1f)
    val SunBurstT = floatArrayOf(0f, 0.28f, 0.58f, 0.8f, 1f)
    val SunBurstV = floatArrayOf(0f, 1f, -0.22f, 0.06f, 0f)
    val SunCoreT = floatArrayOf(0f, 0.14f, 0.42f, 0.66f, 1f)
    val SunCoreV = floatArrayOf(1f, 0.78f, 1.12f, 0.97f, 1f)

    // 课程 · 日历：起跳 → 落地压扁回弹，挂环先提起，日期点逐个点亮
    val CalHopT = floatArrayOf(0f, 0.24f, 0.46f, 0.56f, 0.72f, 1f)
    val CalHopV = floatArrayOf(0f, -2.2f, 0f, 0.4f, 0f, 0f)
    val CalSqT = floatArrayOf(0f, 0.2f, 0.46f, 0.56f, 0.72f, 1f)
    val CalSyV = floatArrayOf(1f, 1.04f, 1f, 0.9f, 1.02f, 1f)
    val CalSxV = floatArrayOf(1f, 0.97f, 1f, 1.07f, 0.99f, 1f)
    val CalTiltT = floatArrayOf(0f, 0.24f, 0.46f, 0.62f, 1f)
    val CalTiltV = floatArrayOf(0f, -8f, 3f, -1f, 0f)
    val CalRingT = floatArrayOf(0f, 0.3f, 0.5f, 0.62f, 1f)
    val CalRingV = floatArrayOf(0f, -1.3f, 0.3f, 0f, 0f)
    val CalDotT = floatArrayOf(0f, 0.3f, 0.65f, 1f)
    val CalDotV = floatArrayOf(1f, 0.35f, 1.25f, 1f)

    // 服务 · 店铺：遮阳棚落下回弹，四个波浪边依次抖开，门开合一下
    val StoreHopT = floatArrayOf(0f, 0.2f, 0.42f, 0.55f, 1f)
    val StoreHopV = floatArrayOf(0f, -1.2f, 0f, 0.25f, 0f)
    val StoreDropT = floatArrayOf(0f, 0.25f, 0.5f, 0.7f, 1f)
    val StoreDropV = floatArrayOf(0f, 1f, -0.35f, 0.1f, 0f)
    val StoreScallopT = floatArrayOf(0f, 0.35f, 0.7f, 1f)
    val StoreScallopV = floatArrayOf(1f, 1.55f, 0.82f, 1f)
    val StoreDoorT = floatArrayOf(0f, 0.28f, 0.55f, 0.8f, 1f)
    val StoreDoorV = floatArrayOf(0f, 1f, 0.85f, -0.08f, 0f)

    // 学习 · 学士帽：抛起带倾斜，落地压扁，流苏阻尼摆动
    val CapLiftT = floatArrayOf(0f, 0.3f, 0.55f, 0.66f, 0.8f, 1f)
    val CapLiftV = floatArrayOf(0f, -3.4f, 0f, 0.5f, 0f, 0f)
    val CapTiltT = floatArrayOf(0f, 0.3f, 0.55f, 0.7f, 1f)
    val CapTiltV = floatArrayOf(0f, -14f, 4f, -1.5f, 0f)
    val CapSqT = floatArrayOf(0f, 0.3f, 0.55f, 0.64f, 0.78f, 1f)
    val CapSyV = floatArrayOf(1f, 1.03f, 1f, 0.88f, 1.02f, 1f)
    val CapSxV = floatArrayOf(1f, 0.98f, 1f, 1.08f, 0.99f, 1f)
    val CapTasselT = floatArrayOf(0f, 0.22f, 0.42f, 0.6f, 0.76f, 0.9f, 1f)
    val CapTasselV = floatArrayOf(0f, 34f, -22f, 14f, -6f, 2f, 0f)

    /** 所有「姿态」关键帧（首尾必须同值）。太阳的 spin 例外：转满一个 45° 周期。 */
    val poseTables: List<Pair<FloatArray, FloatArray>>
        get() = listOf(
            SunBurstT to SunBurstV, SunCoreT to SunCoreV,
            CalHopT to CalHopV, CalSqT to CalSyV, CalSqT to CalSxV, CalTiltT to CalTiltV,
            CalRingT to CalRingV, CalDotT to CalDotV,
            StoreHopT to StoreHopV, StoreDropT to StoreDropV, StoreScallopT to StoreScallopV,
            StoreDoorT to StoreDoorV,
            CapLiftT to CapLiftV, CapTiltT to CapTiltV, CapSqT to CapSyV, CapSqT to CapSxV,
            CapTasselT to CapTasselV,
        )
}

// ─────────────────────────────────────────────────────────────────────────────
// 绘制（全部在 24 格坐标里画，外层统一缩放到实际尺寸）
// ─────────────────────────────────────────────────────────────────────────────

/** 描边宽（24 格单位）：25dp 图标上约 2dp，与 Material Rounded 线宽一致 */
private const val SW = 1.9f
private const val CROSS_W = 2.1f
private val GlyphStroke = Stroke(width = SW, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** 每个图标实例复用的路径，避免逐帧分配 */
internal class GlyphPaths {
    val a = Path()
    val b = Path()
    val c = Path()
}

private fun DrawScope.inGrid(block: DrawScope.() -> Unit) {
    val u = min(size.width, size.height) / 24f
    if (u <= 0f) return
    withTransform({
        translate((size.width - 24f * u) / 2f, (size.height - 24f * u) / 2f)
        scale(u, u, Offset.Zero)
    }) { block() }
}

private fun DrawScope.seg(c: Color, x1: Float, y1: Float, x2: Float, y2: Float, w: Float = SW) {
    drawLine(c, Offset(x1, y1), Offset(x2, y2), strokeWidth = w, cap = StrokeCap.Round)
}

private fun Color.faded(f: Float): Color = copy(alpha = alpha * DockGlyphMath.clamp01(f))

internal fun DrawScope.drawDockGlyph(glyph: DockGlyph, t: Float, s: Float, c: Color, p: GlyphPaths) {
    inGrid {
        when (glyph) {
            DockGlyph.Today -> drawSun(t, s, c)
            DockGlyph.Course -> drawCalendar(t, s, c, p)
            DockGlyph.Service -> drawStore(t, s, c, p)
            DockGlyph.Study -> drawCap(t, s, c, p)
        }
    }
}

private fun DrawScope.drawSun(t: Float, s: Float, c: Color) {
    val m = DockGlyphMath
    val spin = 45f * m.kf(t, m.SunSpinT, m.SunSpinV)
    for (k in 0 until m.SUN_RAYS) {
        val burst = m.kf(m.local(t, m.SUN_RAY_STEP * k, m.SUN_RAY_DUR), m.SunBurstT, m.SunBurstV)
        val r1 = 7.5f + 0.9f * burst
        val r2 = 10f + 1.5f * burst
        val a = Math.toRadians((spin + 45f * k - 90f).toDouble())
        val ca = cos(a).toFloat()
        val sa = sin(a).toFloat()
        seg(c, 12f + r1 * ca, 12f + r1 * sa, 12f + r2 * ca, 12f + r2 * sa)
    }
    val core = m.kf(t, m.SunCoreT, m.SunCoreV)
    val mid = Offset(12f, 12f)
    withTransform({ scale(core, core, mid) }) {
        if (s > 0.001f) drawCircle(c.faded(s), radius = 4.3f, center = mid)
        drawCircle(c, radius = 4.3f, center = mid, style = GlyphStroke)
    }
}

private fun DrawScope.drawCalendar(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = DockGlyphMath
    val hop = m.kf(t, m.CalHopT, m.CalHopV)
    val sx = m.kf(t, m.CalSqT, m.CalSxV)
    val sy = m.kf(t, m.CalSqT, m.CalSyV)
    val tilt = m.kf(t, m.CalTiltT, m.CalTiltV)
    val foot = Offset(12f, 20.5f)
    withTransform({
        translate(0f, hop)
        scale(sx, sy, foot)
        rotate(tilt, foot)
    }) {
        val l = 3.5f
        val top = 5.2f
        val r = 20.5f
        val b = 20.5f
        val rad = 3.2f
        val head = 9.6f
        if (s > 0.001f) {
            p.a.rewind()
            p.a.addRoundRect(
                RoundRect(
                    left = l, top = top, right = r, bottom = head,
                    topLeftCornerRadius = CornerRadius(rad),
                    topRightCornerRadius = CornerRadius(rad),
                )
            )
            drawPath(p.a, c.faded(s))
        }
        drawRoundRect(
            c,
            topLeft = Offset(l, top),
            size = Size(r - l, b - top),
            cornerRadius = CornerRadius(rad),
            style = GlyphStroke,
        )
        seg(c, l, head, r, head)
        val ring = m.kf(t, m.CalRingT, m.CalRingV)
        seg(c, 8.3f, 3.0f + ring, 8.3f, 6.8f + ring)
        seg(c, 15.7f, 3.0f + ring, 15.7f, 6.8f + ring)
        for (k in 0 until m.CAL_DOTS) {
            val x = 8f + 4f * (k % 3)
            val y = if (k < 3) 13.4f else 17.1f
            val sc = m.kf(m.local(t, m.CAL_DOT_BASE + m.CAL_DOT_STEP * k, m.CAL_DOT_DUR), m.CalDotT, m.CalDotV)
            drawCircle(c, radius = 1.05f * sc, center = Offset(x, y))
        }
    }
}

private fun DrawScope.drawStore(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = DockGlyphMath
    val hop = m.kf(t, m.StoreHopT, m.StoreHopV)
    withTransform({ translate(0f, hop) }) {
        val drop = m.kf(t, m.StoreDropT, m.StoreDropV)
        val by = 9.4f + 0.9f * drop
        val left = 3.2f
        val right = 20.8f
        val top = 4.2f
        val w = (right - left) / 4f
        val r = w / 2f

        // 遮阳棚：顶边 → 右斜边 → 四个波浪边（从右往左）→ 闭合
        val awning = p.a
        awning.rewind()
        awning.moveTo(5f, top)
        awning.lineTo(19f, top)
        awning.lineTo(right, by)
        for (i in m.STORE_SCALLOPS - 1 downTo 0) {
            val ky = m.kf(
                m.local(t, m.STORE_SCALLOP_BASE + m.STORE_SCALLOP_STEP * i, m.STORE_SCALLOP_DUR),
                m.StoreScallopT, m.StoreScallopV,
            )
            val cx = left + w * (i + 0.5f)
            awning.arcTo(Rect(cx - r, by - r * ky, cx + r, by + r * ky), 0f, 180f, false)
        }
        awning.close()
        if (s > 0.001f) drawPath(awning, c.faded(s))
        drawPath(awning, c, style = GlyphStroke)
        for (i in 1..3) {
            seg(c, left + w * i, by, 5f + 14f * i / 4f, top)
        }

        // 店身：两侧竖线 + 底边圆角
        val body = p.b
        body.rewind()
        body.moveTo(4.6f, 11.8f)
        body.lineTo(4.6f, 18.8f)
        body.arcTo(Rect(4.6f, 17.0f, 8.2f, 20.6f), 180f, -90f, false)
        body.lineTo(17.6f, 20.6f)
        body.arcTo(Rect(15.8f, 17.0f, 19.4f, 20.6f), 90f, -90f, false)
        body.lineTo(19.4f, 11.8f)
        drawPath(body, c, style = GlyphStroke)

        // 门：右边缘往里收一下再弹回（开合）
        val open = m.kf(t, m.StoreDoorT, m.StoreDoorV)
        val dr = 14.0f - 2.8f * open
        val rd = min(1.2f, (dr - 10f) / 2f).coerceAtLeast(0.1f)
        val door = p.c
        door.rewind()
        door.moveTo(10f, 20.6f)
        door.lineTo(10f, 14.6f + rd)
        door.arcTo(Rect(10f, 14.6f, 10f + 2f * rd, 14.6f + 2f * rd), 180f, 90f, false)
        door.lineTo(dr - rd, 14.6f)
        door.arcTo(Rect(dr - 2f * rd, 14.6f, dr, 14.6f + 2f * rd), 270f, 90f, false)
        door.lineTo(dr, 20.6f)
        if (s > 0.001f) drawPath(door, c.faded(s))
        drawPath(door, c, style = GlyphStroke)
    }
}

private fun DrawScope.drawCap(t: Float, s: Float, c: Color, p: GlyphPaths) {
    val m = DockGlyphMath
    val lift = m.kf(t, m.CapLiftT, m.CapLiftV)
    val tilt = m.kf(t, m.CapTiltT, m.CapTiltV)
    val sx = m.kf(t, m.CapSqT, m.CapSxV)
    val sy = m.kf(t, m.CapSqT, m.CapSyV)
    withTransform({
        translate(0f, lift)
        scale(sx, sy, Offset(12f, 17.5f))
        rotate(tilt, Offset(12f, 9f))
    }) {
        val board = p.a
        board.rewind()
        board.moveTo(12f, 3.6f)
        board.lineTo(22.2f, 8.4f)
        board.lineTo(12f, 13.2f)
        board.lineTo(1.8f, 8.4f)
        board.close()
        if (s > 0.001f) drawPath(board, c.faded(s))
        drawPath(board, c, style = GlyphStroke)

        val base = p.b
        base.rewind()
        base.moveTo(6.4f, 10.9f)
        base.lineTo(6.4f, 15.0f)
        // 二次贝塞尔 (6.4,15)→(12,18.8)→(17.6,15) 换算成三次
        base.cubicTo(10.1333f, 17.5333f, 13.8667f, 17.5333f, 17.6f, 15.0f)
        base.lineTo(17.6f, 10.9f)
        drawPath(base, c, style = GlyphStroke)

        seg(c, 12f, 8.4f, 18.6f, 10.0f)
        val swing = m.kf(t, m.CapTasselT, m.CapTasselV)
        withTransform({ rotate(swing, Offset(18.6f, 10.0f)) }) {
            seg(c, 18.6f, 10.0f, 18.6f, 14.4f)
            drawCircle(c, radius = 1.25f, center = Offset(18.6f, 15.3f))
        }
    }
}

private fun lerpF(a: Float, b: Float, f: Float): Float = a + (b - a) * f

/**
 * 九宫格 → ✕。[mRaw] 来自欠阻尼弹簧，会略微超过 0..1：旋转直接用原值（带过冲），
 * 形变按 0..1 截断。四角块收拢成 ✕ 的端点，四边块缩进中心消失，两条对角线随后浮现。
 */
internal fun DrawScope.drawAppsMorph(mRaw: Float, c: Color) {
    val m = DockGlyphMath
    inGrid {
        val mid = Offset(12f, 12f)
        withTransform({ rotate(90f * mRaw, mid) }) {
            val fc = m.smooth(mRaw)
            val fe = m.smooth(mRaw / 0.55f)
            val fl = m.smooth((mRaw - 0.25f) / 0.45f)
            val lo = lerpF(6f, 6.8f, fc)
            val hi = lerpF(18f, 17.2f, fc)
            if (fl > 0.01f) {
                val lc = c.faded(fl)
                seg(lc, lo, lo, hi, hi, CROSS_W)
                seg(lc, hi, lo, lo, hi, CROSS_W)
            }
            val hc = lerpF(2f, 1.05f, fc)
            val rc = lerpF(1f, hc, fc)
            gridBlock(c, lo, lo, hc, rc)
            gridBlock(c, hi, lo, hc, rc)
            gridBlock(c, lo, hi, hc, rc)
            gridBlock(c, hi, hi, hc, rc)
            val he = 2f * (1f - fe)
            if (he > 0.02f) {
                val re = min(1f, he)
                gridBlock(c, 12f, lerpF(6f, 12f, fe), he, re)
                gridBlock(c, lerpF(6f, 12f, fe), 12f, he, re)
                gridBlock(c, lerpF(18f, 12f, fe), 12f, he, re)
                gridBlock(c, 12f, lerpF(18f, 12f, fe), he, re)
            }
            gridBlock(c, 12f, 12f, hc, rc)
        }
    }
}

/** 九宫格里的一块：中心 ([x],[y])，半边长 [h]，圆角 [r] */
private fun DrawScope.gridBlock(c: Color, x: Float, y: Float, h: Float, r: Float) {
    drawRoundRect(
        c,
        topLeft = Offset(x - h, y - h),
        size = Size(2f * h, 2f * h),
        cornerRadius = CornerRadius(r),
    )
}
