package com.schedule.rachelding.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion

val LocalPageActive = staticCompositionLocalOf { true }

enum class PageMotion { STANDARD, WELCOME }

/**
 * 页面栈：push 时新页从右侧 1/5 处滑入、旧页向左让出 1/10；pop 反向。普通返回横向退场。
 *
 * 曲线走 CDS 的 EaseOut（快起慢收），时长受 [CdsReduceMotion] 约束：关闭动效时直接切页。
 */
@Composable
fun PageStack(stack: List<String>, onBack: () -> Unit, motion: PageMotion = PageMotion.STANDARD,
    content: @Composable (String) -> Unit) {
    val enabled = LocalPageActive.current && stack.size > 1
    val transition = updateTransition(stack, label = "page-stack")
    BackHandler(enabled = enabled, onBack = onBack)
    Box(Modifier.fillMaxSize().background(appBackground())) {
        transition.AnimatedContent(contentKey = { it.last() }, modifier = Modifier.fillMaxSize(), transitionSpec = {
            val welcome = motion == PageMotion.WELCOME
            val duration = CdsReduceMotion.scale(if (welcome) 360 else 280)
            val enterDistance = if (welcome) 4 else 5
            val exitDistance = if (welcome) 8 else 10
            val enterFade = CdsReduceMotion.scale(if (welcome) 220 else 200)
            val exitFade = CdsReduceMotion.scale(if (welcome) 140 else 160)
            val ease = CdsMotion.EaseOut
            if (targetState.size > initialState.size)
                (slideInHorizontally(tween(duration, easing = ease)) { it / enterDistance } + fadeIn(tween(enterFade, easing = ease))) togetherWith
                    (slideOutHorizontally(tween(duration, easing = ease)) { -it / exitDistance } + fadeOut(tween(exitFade)))
            else (slideInHorizontally(tween(duration, easing = ease)) { -it / exitDistance } + fadeIn(tween(enterFade, easing = ease))) togetherWith
                    (slideOutHorizontally(tween(duration, easing = ease)) { it / enterDistance } + fadeOut(tween(exitFade)))
        }) { pages -> content(pages.last()) }
    }
}
