package com.schedule.rachelding.meal

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion

internal data class LockerInput(val text: String, val position: Int) {
    fun insert(digit: Char): LockerInput {
        if (text.length >= 4 || digit !in '0'..'9') return this
        val i = position.coerceIn(0, text.length)
        return LockerInput(text.take(i) + digit + text.drop(i), i + 1)
    }

    fun delete(): LockerInput {
        val i = position.coerceIn(0, text.length)
        return if (i == 0) this else LockerInput(text.removeRange(i - 1, i), i - 1)
    }
}

@Composable internal fun rememberLockerPhase(busy: Boolean): State<Float> {
    val life by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!busy || !life.isAtLeast(Lifecycle.State.STARTED) || !CdsReduceMotion.enabled ||
        !android.animation.ValueAnimator.areAnimatorsEnabled()) return remember { mutableStateOf(0f) }
    return rememberInfiniteTransition(label = "柜门请求").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(400, easing = LinearEasing)), label = "等待进度")
}
