package com.schedule.rachelding.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion

/**
 * 一处集中实现 emil 那套「手感三件套」：
 *
 *   ① 按压 0.985 —— 小到几乎看不出来，但手指知道按到了
 *   ② 入场 0.96 → 1 + 淡入，200ms EaseOut（CdsMotion.base）
 *   ③ 列表错峰 30ms —— 相邻元素间隔 30ms，整组读完像一次呼吸
 *
 * 三个都走 [CdsReduceMotion]：系统关动画或应用内关动画时，
 * 时长归零、直接落终态，不会留下「按下去卡在半缩」的残留。
 *
 * 不复用 Indication 的 ripple：这里每个元素都是整块可点的卡片，
 * ripple 会盖住图标本身的层次；按压缩放已经足够表达「碰到了」。
 */

/**
 * 可点 + 可按压缩放 + 可选长按。
 *
 * 长按会先给一记 LONG_PRESS 震动，再回调 —— 编辑入口不能悄悄发生。
 */
@Composable
fun Modifier.emilTap(
    enabled: Boolean = true,
    onTap: () -> Unit,
    onLongPress: (() -> Unit)? = null,
): Modifier {
    val haptics = rememberAppHaptics()
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.985f else 1f,
        animationSpec = tween(
            durationMillis = CdsReduceMotion.scale(CdsMotion.durFast),
            easing = CdsMotion.EaseOut,
        ),
        label = "emil-press",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(enabled, onTap, onLongPress) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onPress = {
                    pressed = true
                    try {
                        tryAwaitRelease()
                    } finally {
                        pressed = false
                    }
                },
                onTap = {
                    haptics.tap()
                    onTap()
                },
                onLongPress = onLongPress?.let { cb ->
                    { _: androidx.compose.ui.geometry.Offset ->
                        haptics.longPress()
                        cb()
                    }
                },
            )
        }
}

// 整页覆盖层的进出场见 OverlayRoutes.kt 的 OverlayRoute（原 EmilRoute 只有进场、退出硬切，已删除）。

/**
 * 入场进度：0 → 1，按 [index] 错峰 30ms。
 *
 * 返回的是「本元素自己的进度」，直接喂给 [emilEnter]。
 * 只跑一次（key 变才重来），不会因为重组反复闪。
 */
@Composable
fun rememberEmilEnter(index: Int, key: Any? = Unit): Float {
    val progress = remember(key, index) { Animatable(0f) }
    LaunchedEffect(key, index) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = CdsReduceMotion.scale(CdsMotion.durBase),
                delayMillis = CdsReduceMotion.scale(index * 30),
                easing = CdsMotion.EaseOut,
            ),
        )
    }
    return progress.value
}

/**
 * 把入场进度画出来：0.96 → 1 缩放 + 淡入 + 上浮 8dp。
 *
 * 上浮量很小，是给「出现了」一个方向感，不是做位移动画。
 */
@Composable
fun Modifier.emilEnter(progress: Float, riseDp: Float = 8f): Modifier {
    val density = LocalDensity.current
    val risePx = with(density) { riseDp.dp.toPx() }
    return this.graphicsLayer {
        val p = progress.coerceIn(0f, 1f)
        val s = 0.96f + 0.04f * p
        scaleX = s
        scaleY = s
        alpha = p
        translationY = (1f - p) * risePx
    }
}
