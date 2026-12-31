package com.schedule.rachelding.ui.common

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * 全站统一触感反馈入口。
 *
 * ── 为什么统一走 View.performHapticFeedback + FLAG_IGNORE_GLOBAL_SETTING ──
 * 1. Compose 的 LocalHapticFeedback / TextHandleMove 在荣耀、华为等 ROM 上会被静默忽略；
 * 2. 不遵守系统「触感反馈」总开关（FLAG_IGNORE_GLOBAL_SETTING）是项目明确要求，
 *    与底栏手感保持一致：即使系统开关关着，按钮、分段栏、长按拖拽等也能震。
 * 3. 例外：`meal/NumericKeypad.kt` 与 `priv/` 的公告后台（`rememberNoticeHaptics()`）
 *    明确要跟随系统触感设置，不走这里。
 */
@Stable
class AppHaptics internal constructor(private val view: View) {
    fun perform(constant: Int) {
        runCatching {
            view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
        }
    }

    fun tap() = perform(HapticFeedbackConstants.KEYBOARD_TAP)

    fun longPress() = perform(HapticFeedbackConstants.LONG_PRESS)

    fun confirm() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        },
    )

    fun reject() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        },
    )

    fun tick() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        },
    )

    fun gestureEnd() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.GESTURE_END
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        },
    )
}

@Composable
fun rememberAppHaptics(): AppHaptics {
    val view = LocalView.current
    return remember(view) { AppHaptics(view) }
}
