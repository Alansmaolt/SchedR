package com.schedule.rachelding.ui.common

import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import com.schedule.rachelding.R
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText

/**
 * 让弹层的状态栏 / 导航栏图标跟随深色模式。
 *
 * ★ 为什么需要单独一份
 *
 *   Activity 主窗口的同步在 `Theme.kt` 的 `LaunchedEffect(dark)` 里做，
 *   但 Compose 的 `Dialog`、`AlertDialog`、`ModalBottomSheet` **各自持有一个新 Window**，
 *   它们不继承 Activity 的 insets controller 状态 ——
 *   于是深色模式下弹层顶部仍然是黑色图标，压在深色底上看不清。
 *
 * ★ 取 controller 的方式
 *
 *   `ViewCompat.getWindowInsetsController(view)` 会返回**这个 View 所在窗口**的控制器，
 *   所以在弹层内部调用拿到的就是弹层自己的那个。
 *   不用 `android.view.DialogWindowProvider`：它在当前 compileSdk 的公开 SDK 里不可见，
 *   引用会直接编译失败（实测 Actions 报 Unresolved reference）。
 *   （Compose 自己的 `androidx.compose.ui.window.DialogWindowProvider` 是公开的，见 [DialogWindowMotion]。）
 *
 * 用法：放在 `Dialog { }` / `ModalBottomSheet { }` 的 content 第一行。
 * 关闭弹层时不需要恢复：它改的是弹层自己的 Window，随窗口一起销毁。
 *
 * 顺带给弹层窗口挂上统一的淡入淡出（[DialogWindowMotion]）：全 App 的弹层都会调用本函数。
 */
@Composable
fun SyncSystemBarIcons() {
    val view = LocalView.current
    val dark = IsDark
    SideEffect {
        val controller = ViewCompat.getWindowInsetsController(view) ?: return@SideEffect
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
    DialogWindowMotion()
}

/**
 * 弹层窗口（`Dialog` / `ModalBottomSheet`）的窗口级淡入淡出。
 *
 * ── 为什么在窗口这一级做 ─────────────────────────────────────────────
 * Compose 的 `Dialog` 窗口默认没有窗口动画：调用方把 `showX = false` 一置，窗口当场移除，
 * 弹窗「啪」一下消失（[CdsDialog] 只在返回键 / 点遮罩时才播得到自己的退场）。
 * 按钮触发的关闭、表单提交后的关闭都发生在调用方，弹层内部拦不住。
 * 窗口动画由系统在移除窗口时播放，所以不管谁关的、怎么关的，退场都一样顺。
 *
 * ── 第一帧晚一拍 ─────────────────────────────────────────────────────
 * 弹层内容在窗口第一次 traversal 时才组合，这里改的窗口属性要到下一次 relayout 才送到 WMS；
 * 而进场动画是在第一帧画完时按当时的属性选的。跳过第一帧（约 16ms），进场动画才稳定生效。
 *
 * 关闭动效（系统或应用内）时什么都不做，保持系统默认的即时显隐。
 */
@Composable
fun DialogWindowMotion() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (window == null || !CdsReduceMotion.enabled) {
            return@DisposableEffect onDispose { }
        }
        window.setWindowAnimations(R.style.TimetableDialogWindowAnimation)
        val decor = window.decorView
        val skipFirstFrame = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val vto = decor.viewTreeObserver
                if (vto.isAlive) vto.removeOnPreDrawListener(this)
                return false
            }
        }
        decor.viewTreeObserver.addOnPreDrawListener(skipFirstFrame)
        onDispose {
            val vto = decor.viewTreeObserver
            if (vto.isAlive) vto.removeOnPreDrawListener(skipFirstFrame)
        }
    }
}

/**
 * 与 Material3 `AlertDialog` 参数一致的包装，默认值走 CDS 令牌。
 *
 * ★ 默认值不能写 `AlertDialogDefaults.*`：那会把 Material 的底色与圆角透传给
 *   [CdsDialog]，把它换好的 CDS 材质整个覆盖掉（这是之前弹窗看起来不统一的原因）。
 */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = CdsRadius.shapeComposer,
    containerColor: Color = CdsSurface.s2,
    iconContentColor: Color = CdsText.secondary,
    titleContentColor: Color = CdsText.primary,
    textContentColor: Color = CdsText.secondary,
    tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
    dismissEnabled: Boolean = true,
) {
    CdsDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties,
        dismissEnabled = dismissEnabled,
    )
}
