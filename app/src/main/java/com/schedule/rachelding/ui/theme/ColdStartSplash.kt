package com.schedule.rachelding.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** 本进程内冷启动遮罩是否已经消过一次（Activity 重建时不再重播） */
private var maskDismissedThisProcess = false

/** 冷启动遮罩退场信号：今日页监听它触发一次性开机唤醒编排 */
object ColdStartState {
    var revealed by mutableStateOf(false)
}

/**
 * 冷启动遮罩：主题背景位图是异步渲染的（首帧还拿不到），
 * 这里先铺一层与主题纹理同款的点阵 / 网格，把「纯色 → 叠加纹理」那一下盖住，
 * 等背景位图就绪再淡出 —— 打开就是带纹理的页面，和 youwu 观感一致。
 * 超过 2.5 秒还没就绪也直接淡出，绝不卡住界面。
 */
@Composable
fun ColdStartMask(ready: Boolean, content: @Composable () -> Unit) {
    var dismissed by remember { mutableStateOf(maskDismissedThisProcess) }
    var timeoutHit by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!maskDismissedThisProcess) {
            delay(2500L)
            timeoutHit = true
        }
    }
    LaunchedEffect(ready, timeoutHit) {
        if ((ready || timeoutHit) && !dismissed) {
            delay(60L)
            dismissed = true
            maskDismissedThisProcess = true
            ColdStartState.revealed = true
        }
    }
    LaunchedEffect(Unit) {
        if (maskDismissedThisProcess) ColdStartState.revealed = true
    }

    Box(Modifier.fillMaxSize().background(CanvasBg)) {
        content()
        AnimatedVisibility(
            visible = !dismissed,
            exit = fadeOut(tween(220)),
        ) {
            TextureMask()
        }
    }
}

/** 与主题背景同款的静态纹理：点阵主题画点，瑞士主题画网格线 */
@Composable
private fun TextureMask() {
    val swiss = ThemePreference.isSwissTheme
    val dark = IsDark
    Box(
        Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .drawWithCache {
                if (swiss) {
                    val step = 48.dp.toPx()
                    val lineColor = Color(0x10808896)
                    val strokeW = 0.75.dp.toPx()
                    val cols = (size.width / step).toInt().coerceAtLeast(0)
                    val rows = (size.height / step).toInt().coerceAtLeast(0)
                    onDrawBehind {
                        for (c in 1..cols) {
                            val x = c * step
                            drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = strokeW)
                        }
                        for (r in 1..rows) {
                            val y = r * step
                            drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = strokeW)
                        }
                    }
                } else {
                    val step = 18.dp.toPx()
                    val dotRadius = 0.85.dp.toPx()
                    val dotColor = if (dark) Color(0x14FFFFFF) else Color(0x16000000)
                    val xs = FloatArray((size.width / step).toInt().coerceAtLeast(0)) { (it + 1) * step }
                    val ys = FloatArray((size.height / step).toInt().coerceAtLeast(0)) { (it + 1) * step }
                    onDrawBehind {
                        for (y in ys) {
                            for (x in xs) {
                                drawCircle(color = dotColor, radius = dotRadius, center = Offset(x, y))
                            }
                        }
                    }
                }
            },
    )
}
