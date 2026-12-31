package com.schedule.rachelding.meal

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import kotlinx.coroutines.delay

/** 原生触觉反馈：不同操作不同强度，全部走系统 performHapticFeedback（跟随系统触觉设置）。 */
internal object LockerHaptics {
    fun tap(v: View) = fb(v, HapticFeedbackConstants.KEYBOARD_TAP)

    fun switchCabinet(v: View) =
        fb(
            v,
            if (Build.VERSION.SDK_INT >= 23) HapticFeedbackConstants.CONTEXT_CLICK
            else HapticFeedbackConstants.KEYBOARD_TAP,
        )

    fun confirm(v: View) =
        fb(
            v,
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.LONG_PRESS,
        )

    fun success(v: View) =
        fb(
            v,
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.CLOCK_TICK,
        )

    fun error(v: View) =
        fb(
            v,
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT
            else HapticFeedbackConstants.LONG_PRESS,
        )

    private fun fb(v: View, constant: Int) {
        runCatching {
            if (v.isHapticFeedbackEnabled) v.performHapticFeedback(constant)
        }
    }
}

/**
 * 底部常驻自定义数字键盘（标准 3 列 4 行）。
 * 手指按下即触发（像计算器），支持快速连打；删除键支持长按连续删除。
 */
@Composable
internal fun NumericKeypad(
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    /** 嵌在服务页里：键高压到 42dp，给上面的柜名卡和开箱按钮让出高度 */
    compact: Boolean = false,
) {
    val keyGap = if (compact) 6.dp else 8.dp
    val keyHeight = if (compact) 42.dp else 54.dp
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(keyGap)) {
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
        )
        for (row in rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(keyGap)) {
                for (d in row) {
                    KeypadKey(
                        text = d,
                        enabled = enabled,
                        onClick = { onDigit(d[0]) },
                        modifier = Modifier.weight(1f),
                        compact = compact,
                        keyHeight = keyHeight,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(keyGap)) {
            KeypadKey(
                text = "清空",
                enabled = enabled,
                alt = true,
                onClick = onClear,
                modifier = Modifier.weight(1f),
                compact = compact,
                keyHeight = keyHeight,
            )
            KeypadKey(
                text = "0",
                enabled = enabled,
                onClick = { onDigit('0') },
                modifier = Modifier.weight(1f),
                compact = compact,
                keyHeight = keyHeight,
            )
            KeypadKey(
                icon = CdsIcons.Backspace,
                enabled = enabled,
                alt = true,
                onClick = onDelete,
                onLongRepeat = onDelete,
                modifier = Modifier.weight(1f),
                compact = compact,
                keyHeight = keyHeight,
            )
        }
    }
}

private val KeypadShape = RoundedCornerShape(16.dp)

@Composable
private fun KeypadKey(
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    alt: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
    keyHeight: Dp = 54.dp,
    onClick: () -> Unit,
    onLongRepeat: (() -> Unit)? = null,
) {
    val view = LocalView.current
    var pressed by remember { mutableStateOf(false) }
    val onClickNow by rememberUpdatedState(onClick)
    val onRepeatNow by rememberUpdatedState(onLongRepeat)
    val enabledNow by rememberUpdatedState(enabled)

    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "keyScale",
    )
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> LockerColors.keyAlt
            pressed -> LockerColors.softBlue
            alt -> LockerColors.keyAlt
            else -> LockerColors.keyBg
        },
        animationSpec = tween(110),
        label = "keyBg",
    )

    // 长按连发：按下 380ms 后每 85ms 重复一次（仅删除键传了 onLongRepeat）
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        val repeat = onRepeatNow ?: return@LaunchedEffect
        delay(380)
        while (pressed) {
            repeat()
            delay(85)
        }
    }

    Box(
        modifier
            .height(keyHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(KeypadShape)
            .background(bg)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (!enabledNow) return@awaitEachGesture
                    pressed = true
                    LockerHaptics.tap(view)
                    onClickNow()
                    waitForUpOrCancellation()
                    pressed = false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = "删除",
                tint = if (enabled) LockerColors.textSecondary else LockerColors.textTertiary,
                modifier = Modifier.height(if (compact) 20.dp else 24.dp),
            )
        } else {
            Text(
                text = text ?: "",
                fontSize = if (compact) { if (alt) 14.sp else 22.sp } else if (alt) 17.sp else 27.sp,
                fontWeight = FontWeight.Medium,
                color = when {
                    !enabled -> LockerColors.textTertiary
                    alt -> LockerColors.textSecondary
                    else -> LockerColors.textPrimary
                },
                textAlign = TextAlign.Center,
            )
        }
    }
}
