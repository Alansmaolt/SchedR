package com.schedule.rachelding.hellobike

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.schedule.rachelding.ui.theme.IsDark
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class HbScene { Idle, Ready, Opening, Riding, Paused, Closing, Done, Uncertain }

/** 只描述车辆，不将关锁成功解释为账单已支付。未确认的操作不能画成成功。 */
internal fun HbSession.sceneState(): HbScene = when {
    phase == PHASE_ENDED -> HbScene.Done
    uncertain -> HbScene.Uncertain
    pendingClose || phase == HbStore.PHASE_CLOSING -> HbScene.Closing
    phase == HbStore.PHASE_OPENING -> HbScene.Opening
    phase != HbStore.PHASE_RIDING || !tempAction.isNullOrBlank() -> HbScene.Uncertain
    tempLocked -> HbScene.Paused
    else -> HbScene.Riding
}

internal fun HbScene.sceneTitle(): String = when (this) {
    HbScene.Idle -> "准备出发"
    HbScene.Ready -> "车辆已识别"
    HbScene.Opening -> "正在开锁"
    HbScene.Riding -> "骑行中"
    HbScene.Paused -> "临时锁车中"
    HbScene.Closing -> "正在还车"
    HbScene.Done -> "已还车"
    HbScene.Uncertain -> "车辆状态待确认"
}

/** 纯装饰场景；状态、费用及用时由外部文字提供，不代表实际车速、轨迹或位置。 */
@Composable
internal fun HbBikeScene(scene: HbScene, modifier: Modifier = Modifier) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var visible by remember { mutableStateOf(false) }
    val active = visible && lifecycle == Lifecycle.State.RESUMED && !LocalInspectionMode.current &&
        ValueAnimator.areAnimatorsEnabled()
    val loop = if (active && (scene == HbScene.Riding || scene == HbScene.Opening || scene == HbScene.Closing)) {
        val animation = rememberInfiniteTransition(label = "bike")
        animation.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(animation = tween(if (scene == HbScene.Riding) 5200 else 1800, easing = LinearEasing)),
            label = "wheel / lock",
        )
    } else null
    val zoom = animateFloatAsState(if (scene == HbScene.Ready) 1.055f else 1f, tween(280), label = "recognised")
    val shackle = animateFloatAsState(if (scene == HbScene.Riding) 1f else 0f, tween(320), label = "rear lock")
    val night = IsDark
    Canvas(modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
        // 仅绘制阶段读取动画值，避免整棵主页随帧重组。
        renderScene(scene, night, loop?.value ?: 0f, zoom.value, shackle.value)
    }
}

private val ocean = Color(0xFF1664CA)
private val skyBlue = Color(0xFF36BCFF)
private val ink = Color(0xFF162F50)
private val chalk = Color(0xFFF3FBFF)
private val amber = Color(0xFFE98922)

private fun DrawScope.renderScene(scene: HbScene, night: Boolean, cycle: Float, zoom: Float, shackle: Float) {
    val k = minOf(size.width / 302f, size.height / 152f)
    if (k <= 0f) return
    val half = size.width / (2f * k)
    clipRect {
        withTransform({
            translate(size.width / 2f - 180f * k, size.height / 2f - 76f * k)
            scale(k, k, Offset.Zero)
        }) {
            campus(night, scene == HbScene.Paused, half)
            // 一个循环内移动四组等距的标线，首尾严格对齐。
            val shift = if (scene == HbScene.Riding) 4f * cycle % 1f else 0f
            val count = (half / 56f).toInt().coerceAtMost(40) + 2
            for (i in -count..count) {
                val x = 171f + (i - shift) * 56f
                bar(x, 141f, x + 23f, 141f, if (night) chalk.copy(.22f) else Color.White, 2.4f)
            }
            drawOval(ink.copy(if (night) .55f else .10f), Offset(70f, 123f), Size(220f, 15f))
            drawOval(ink.copy(.15f), Offset(96f, 128f), Size(168f, 5f))
            scale(zoom, Offset(180f, 130f)) {
                val rotation = if (scene == HbScene.Riding) cycle * 360f else 0f
                wheel(123f, rotation, night)
                wheel(237f, rotation, night)
                frame(rotation, shackle)
                if (scene != HbScene.Idle && scene != HbScene.Riding) badge(scene, cycle, night)
            }
        }
    }
}

private fun DrawScope.bar(x: Float, y: Float, u: Float, v: Float, tint: Color, width: Float) =
    drawLine(tint, Offset(x, y), Offset(u, v), width, StrokeCap.Round)

private fun DrawScope.panel(x: Float, y: Float, w: Float, h: Float, tint: Color, r: Float = 0f) =
    drawRoundRect(tint, Offset(x, y), Size(w, h), CornerRadius(r, r))

private fun DrawScope.campus(night: Boolean, warm: Boolean, half: Float) {
    val sun = if (night) Color(0xFFCEE6FF) else Color(0xFFFFCC79)
    val haze = if (night) Color(0xFF37567B) else if (warm) Color(0xFFFFE8CB) else Color(0xFFCCE9FF)
    val stone = if (night) Color(0xFF2B435E) else Color(0xFFBDD9F4)
    val side = if (night) Color(0xFF203652) else Color(0xFFA5C9EA)
    val glass = if (night) Color(0xFFFFD89E).copy(.50f) else chalk.copy(.80f)
    val mist = if (night) Color(0xFF7194BE).copy(.24f) else Color.White.copy(.85f)
    val left = 180f - half
    drawOval(Brush.verticalGradient(listOf(haze.copy(.12f), haze), 2f, 110f), Offset(4f, 3f), Size(352f, 202f))
    drawCircle(sun.copy(.23f), 23f, Offset(278f, 31f))
    drawCircle(sun, 15f, Offset(278f, 31f))
    if (night) drawCircle(haze, 14f, Offset(271f, 24f))
    for ((x, y) in listOf(97f to 27f, 206f to 15f, 316f to 48f)) {
        panel(x - 18f, y, 42f, 6f, mist, 3f)
        drawCircle(mist, 6f, Offset(x - 6f, y))
        drawCircle(mist, 9f, Offset(x + 4f, y - 2f))
    }
    // 校园钟楼、连廊和错落的侧翼。
    for ((x, y) in listOf(12f to 69f, 69f to 59f, 245f to 77f, 289f to 63f)) {
        panel(x, y, 46f, 111f - y, stone)
        panel(x + 42f, y, 6f, 111f - y, side)
        panel(x - 2f, y - 2f, 51f, 3f, glass, 1f)
        repeat(4) { col -> repeat(3) { row ->
            panel(x + 4f + 10f * col, y + 5f + 9f * row, 5f, 5f, glass, .7f)
        } }
    }
    panel(48f, 44f, 23f, 63f, stone)
    panel(67f, 44f, 5f, 63f, side)
    drawPath(Path().apply { moveTo(44f, 45f); lineTo(59f, 30f); lineTo(75f, 45f); close() }, side)
    drawCircle(chalk, 6f, Offset(58f, 55f))
    bar(58f, 55f, 58f, 51.5f, side, 1.1f)
    bar(58f, 55f, 61f, 57f, side, 1.1f)
    repeat(3) { panel(51f + 5f * it, 67f, 3f, 24f, glass, 1.5f) }
    val leaf = if (night) Color(0xFF296569) else Color(0xFF7FD8C5)
    for ((x, h) in listOf(24f to 25f, 41f to 41f, 82f to 24f, 284f to 26f, 310f to 44f, 330f to 22f)) {
        drawOval(leaf, Offset(x - 10f, 105f - h), Size(20f, h - 5f))
        drawOval(leaf.copy(red = leaf.red * .68f, green = leaf.green * .88f), Offset(x - 1f, 110f - h), Size(13f, h - 10f))
        bar(x, 112f, x, 111f - h * .59f, side, 2.3f)
    }
    panel(left, 110f, half * 2f, 3f, leaf.copy(.7f), 1.5f)
    drawRect(Brush.verticalGradient(listOf(stone, stone.copy(0f)), 113f, 151f), Offset(left, 113f), Size(half * 2f, 39f))
}

private fun DrawScope.wheel(x: Float, angle: Float, night: Boolean) {
    val hub = Offset(x, 96f)
    val spoke = if (night) chalk.copy(.40f) else ocean.copy(.30f)
    drawCircle(chalk.copy(if (night) .06f else .46f), 32f, hub)
    drawCircle(ink, 32f, hub + Offset(2.6f, -1f), style = Stroke(5f))
    drawCircle(if (night) Color(0xFF7896BA) else Color(0xFF355273), 32f, hub, style = Stroke(4.8f))
    drawCircle(chalk, 29.5f, hub, style = Stroke(1.7f))
    drawCircle(skyBlue, 28f, hub, style = Stroke(1.5f))
    rotate(angle, hub) {
        for (i in 0..13) {
            val a = i * PI / 7
            drawLine(spoke, hub, hub + Offset(cos(a).toFloat(), sin(a).toFloat()) * 28f, .78f)
        }
        bar(x - 3f, 72f, x + 3f, 72f, amber, 2.7f)
        bar(x - 3f, 120f, x + 3f, 120f, amber, 2.7f)
    }
    drawArc(ocean, if (x < 180f) 187f else 198f, if (x < 180f) 148f else 105f, false,
        Offset(x - 37f, 59f), Size(74f, 74f), style = Stroke(4f, cap = StrokeCap.Round))
    drawCircle(ink, 5f, hub)
    drawCircle(chalk, 2.8f, hub)
}

private fun DrawScope.frame(angle: Float, shackle: Float) {
    // 后叉、座管、低跨车架，深色支撑边与高光错位以表现管材厚度。
    bar(123f, 96f, 158f, 61f, ocean, 5f)
    bar(123f, 96f, 172f, 101f, ink, 10f)
    bar(123f, 96f, 172f, 101f, chalk, 7f)
    bar(144f, 35f, 171f, 100f, ink, 5f)
    bar(152f, 53f, 171f, 99f, ocean, 9f)
    bar(151f, 52f, 169f, 99f, skyBlue, 4f)
    val tube = Path().apply { moveTo(168f, 92f); cubicTo(196f, 91f, 210f, 71f, 219f, 47f) }
    drawPath(tube, ocean, style = Stroke(11f, cap = StrokeCap.Round))
    drawPath(tube, Brush.horizontalGradient(listOf(skyBlue, Color(0xFF3298ED)), 165f, 220f), style = Stroke(7f, cap = StrokeCap.Round))
    bar(189f, 83f, 195f, 79f, chalk, 2.2f)
    bar(195f, 77f, 199f, 73f, chalk, 2.2f)
    panel(127f, 31f, 33f, 9f, ink, 4.5f)
    panel(129f, 30f, 24f, 3f, Color(0xFF547397), 1.5f)
    // 转向柱、前叉、车把和篮筐。
    bar(236f, 96f, 211f, 24f, ink, 5f)
    bar(237f, 95f, 217f, 42f, ocean, 9f)
    bar(235f, 95f, 215f, 42f, chalk, 5f)
    bar(212f, 25f, 198f, 21f, ink, 4f)
    bar(200f, 21f, 189f, 21f, ink, 6f)
    bar(211f, 26f, 220f, 19f, ink, 3.5f)
    bar(220f, 19f, 228f, 19f, ink, 5f)
    bar(222f, 57f, 248f, 52f, ink, 3f)
    drawPath(Path().apply {
        moveTo(223f, 33f); lineTo(263f, 33f); lineTo(258f, 53f); lineTo(228f, 53f); close()
    }, ocean)
    panel(222f, 31f, 42f, 4f, skyBlue, 2f)
    repeat(6) { panel(229f + 5f * it, 37f, 2f, 12f, skyBlue, 1f) }
    drawCircle(amber, 3f, Offset(261f, 45f))
    drawCircle(ink, 12f, Offset(172f, 100f))
    drawCircle(chalk, 9f, Offset(172f, 100f))
    val a = (angle * .5f + 53f) * PI / 180.0
    val delta = Offset(cos(a).toFloat(), sin(a).toFloat()) * 14f
    val crank = Offset(172f, 100f)
    drawLine(ink, crank - delta, crank + delta, 3.8f)
    for (p in listOf(crank + delta, crank - delta)) bar(p.x - 5f, p.y, p.x + 5f, p.y, ink, 4f)
    drawCircle(skyBlue, 3f, crank)
    drawArc(ink, 180f, 180f, false, Offset(118f, 51f - shackle * 4f), Size(10f, 14f), style = Stroke(2.7f))
    panel(115f, 56f, 16f, 12f, ink, 3f)
    panel(118f, 59f, 10f, 3f, skyBlue, 1.5f)
}

private fun DrawScope.badge(scene: HbScene, cycle: Float, night: Boolean) {
    val center = Offset(122f, 32f)
    val progress = scene == HbScene.Opening || scene == HbScene.Closing
    val color = when (scene) {
        HbScene.Paused, HbScene.Uncertain -> amber
        HbScene.Done -> Color(0xFF07896A)
        else -> ocean
    }
    val pulse = if (progress) (1f - cos(2.0 * PI * cycle).toFloat()) * .5f else 0f
    drawCircle(color.copy(.14f), 19f + pulse * 4f, center)
    drawCircle(if (night) ink else chalk, 15.5f, center)
    drawCircle(color, 13.5f, center)
    when {
        progress -> drawArc(chalk, cycle * 360f - 90f, 240f, false, Offset(115f, 25f), Size(14f, 14f), style = Stroke(2.5f, cap = StrokeCap.Round))
        scene == HbScene.Paused -> {
            drawArc(chalk, 180f, 180f, false, Offset(118f, 25f), Size(8f, 11f), style = Stroke(2.3f))
            panel(116f, 30f, 12f, 9f, chalk, 2f)
            drawCircle(color, 1.5f, Offset(122f, 34f))
        }
        scene == HbScene.Uncertain -> {
            bar(122f, 25f, 122f, 33f, chalk, 3f)
            drawCircle(chalk, 1.6f, Offset(122f, 38f))
        }
        else -> {
            bar(115f, 32f, 120f, 37f, chalk, 2.8f)
            bar(120f, 37f, 129f, 27f, chalk, 2.8f)
        }
    }
}

@Preview(name = "校园单车 · 骑行与临时锁车", widthDp = 340)
@Composable
private fun BikeScenesPreview() {
    Column {
        for (scene in HbScene.values()) {
            val dark = scene == HbScene.Paused || scene == HbScene.Uncertain
            Canvas(Modifier.fillMaxWidth().height(125.dp).background(if (dark) ink else chalk)) {
                renderScene(scene, dark, .3f, 1f, if (scene == HbScene.Riding) 1f else 0f)
            }
        }
    }
}
