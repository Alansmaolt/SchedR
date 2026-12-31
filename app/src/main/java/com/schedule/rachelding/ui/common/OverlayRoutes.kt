package com.schedule.rachelding.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion

/**
 * 主框架上整页覆盖层的两套进出场。全 App 的覆盖层只走这两个，不再各写一份 tween。
 *
 * [OverlayRoute] 用于详情/工具全屏覆盖层（轻上浮 + 微缩放 + 淡入淡出）。
 * [SlideOverlay] 用于「我的」、消息中心、账号管理等侧滑二级页（轻侧滑 + 微缩放 + 淡入淡出）。
 *
 * 两者均受 [CdsReduceMotion] 约束：关闭动效时直接显隐。
 */
@Composable
fun OverlayRoute(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val risePx = with(LocalDensity.current) { 12.dp.roundToPx() }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = overlayEnter(risePx),
        exit = overlayExit(risePx),
        label = "overlay-route",
    ) {
        Box(Modifier.fillMaxSize()) { content() }
    }
}

/**
 * 二级页覆盖层：采用优雅的轻侧滑 + 微缩放 + 淡入淡出过渡，
 * 不接管预测性返回拖拽，按返回键走干净顺滑的收起动画。
 */
@Composable
fun SlideOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (onBack != null && visible) {
        BackHandler(enabled = true, onBack = onBack)
    }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideEnter(),
        exit = slideExit(),
        label = "slide-overlay",
    ) {
        Box(Modifier.fillMaxSize()) {
            content()
        }
    }
}

private fun overlayEnter(risePx: Int): EnterTransition {
    if (!CdsReduceMotion.enabled) return EnterTransition.None
    val d = CdsMotion.durBase
    return fadeIn(tween(d, easing = CdsMotion.EaseOut)) +
        scaleIn(initialScale = 0.972f, animationSpec = tween(d + 50, easing = CdsMotion.EaseOut)) +
        slideInVertically(tween(d + 50, easing = CdsMotion.EaseOut)) { risePx }
}

private fun overlayExit(risePx: Int): ExitTransition {
    if (!CdsReduceMotion.enabled) return ExitTransition.None
    val d = CdsMotion.durSnap + 40
    return fadeOut(tween(d, easing = CdsMotion.EaseInOut)) +
        scaleOut(targetScale = 0.978f, animationSpec = tween(d, easing = CdsMotion.EaseInOut)) +
        slideOutVertically(tween(d, easing = CdsMotion.EaseInOut)) { risePx / 2 }
}

private fun slideEnter(): EnterTransition {
    if (!CdsReduceMotion.enabled) return EnterTransition.None
    return slideInHorizontally(tween(270, easing = CdsMotion.EaseOut)) { it / 6 } +
        scaleIn(initialScale = 0.97f, animationSpec = tween(270, easing = CdsMotion.EaseOut)) +
        fadeIn(tween(220, easing = CdsMotion.EaseOut))
}

private fun slideExit(): ExitTransition {
    if (!CdsReduceMotion.enabled) return ExitTransition.None
    return slideOutHorizontally(tween(210, easing = CdsMotion.EaseInOut)) { it / 5 } +
        scaleOut(targetScale = 0.975f, animationSpec = tween(210, easing = CdsMotion.EaseInOut)) +
        fadeOut(tween(180, easing = CdsMotion.EaseInOut))
}
