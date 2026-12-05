package com.schedule.rachelding.ui.study

import android.graphics.BitmapFactory
import com.schedule.rachelding.ui.theme.cds.cdsTopHighlight
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.BrandGreenSoft
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.common.SyncSystemBarIcons

/**
 * 教务验证码弹窗。
 *
 * 视觉规则跟全 App 一致：白卡、24dp 圆角、品牌蓝作唯一强调色、
 * 不用 AlertDialog 默认的 Material 外观（那套圆角和字重跟这里格格不入）。
 *
 * 交互要点：
 *   - 进来自动聚焦输入框并弹键盘，省一次点击
 *   - 验证码图片点一下就换（比单独放个「换一张」按钮更顺手，两个入口都保留）
 *   - 输入满 4 位才可提交，避免空提交白跑一次请求
 *   - busy 时按钮转圈、输入冻结，防止连点导致会话错配
 */
@Composable
internal fun CaptchaDialog(
    image: ByteArray?,
    busy: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onCancel: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    // 自动聚焦：弹窗一出来就能直接打字
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
    }

    val bitmap = remember(image) {
        image?.let { bytes ->
            runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }

    // ★ 键盘不能盖住验证码输入框。
    //
    // 原来的写法是裸 Dialog + 固定 Column：键盘一弹出就压在输入框上，
    // 主人根本看不到自己输的字符。Dialog 是独立 Window，Activity 的
    // windowSoftInputMode 管不到它，必须在自己的 window 上单独设。
    //
    // 与笔记编辑器（StickyNotePage）同一套已验证方案：
    //   1. decorFitsSystemWindows=false —— 内容自己负责系统栏内边距
    //   2. SOFT_INPUT_ADJUST_RESIZE     —— 让 host window 随键盘缩短
    //   3. imePadding() 放在**滚动容器之前** —— 先缩容器再滚，
    //      放到 verticalScroll 之后只会给内容加底部空白，推不上去
    //   4. verticalScroll 兜底 —— 小屏 + 大键盘时仍能滚到输入框
    val view = LocalView.current
    SideEffect {
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        dialogWindow.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
        )
    }

    Dialog(
        onDismissRequest = { if (!busy) onCancel() },
        properties = DialogProperties(decorFitsSystemWindows = false),
    ) {
        SyncSystemBarIcons()
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(CdsRadius.composer))
                .background(CardWhite).cdsTopHighlight()
                .border(0.5.dp, com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(CdsRadius.composer))
                .padding(CdsSpace.xl),
        ) {
            // ── 图标 + 标题
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(BrandGreenSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    CdsIcons.Lock,
                    contentDescription = null,
                    tint = BrandGreen,
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(Modifier.height(CdsSpace.md))

            Text(
                "教务系统需要验证",
                fontSize = CdsType.titleLg,
                fontWeight = FontWeight.Bold,
                color = InkDark,
            )
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                "登录状态已保存，只是这次会话过期了。输入图中 4 位字符即可继续读取。",
                fontSize = CdsType.bodySm,
                lineHeight = 19.sp,
                color = InkMid,
            )

            Spacer(Modifier.height(CdsSpace.lg))

            // ── 验证码图片：整块可点，右上角带换图角标
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(140.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .background(if (bitmap == null) BrandGreenSoft else Color.Transparent)
                        .clickable(enabled = !busy) { onRefresh() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = "验证码，点击换一张",
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        )
                    } else if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = BrandGreen,
                        )
                    } else {
                        Text("点击获取", fontSize = CdsType.bodySm, color = BrandGreen)
                    }
                }

                Spacer(Modifier.width(CdsSpace.sm))

                // 换一张
                Box(
                    Modifier
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .clickable(enabled = !busy) { onRefresh() }
                        .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.sm),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            CdsIcons.Refresh,
                            contentDescription = "换一张",
                            tint = InkMid,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(CdsSpace.xs))
                        Text("换一张", fontSize = CdsType.bodySm, color = InkMid)
                    }
                }
            }

            Spacer(Modifier.height(CdsSpace.lg))

            // ── 输入框：无边框、淡底、品牌蓝光标
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(InkDark.copy(alpha = 0.04f))
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.md),
            ) {
                if (code.isEmpty()) {
                    Text(
                        "输入图中字符",
                        fontSize = CdsType.title,
                        color = InkGray,
                    )
                }
                BasicTextField(
                    value = code,
                    onValueChange = {
                        code = it.filter(Char::isLetterOrDigit).take(6)
                    },
                    enabled = !busy,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = CdsType.titleLg,
                        fontWeight = FontWeight.Medium,
                        color = InkDark,
                        letterSpacing = 6.sp,
                    ),
                    cursorBrush = SolidColor(BrandGreen),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
            }

            // ── 错误提示
            if (error != null) {
                Spacer(Modifier.height(CdsSpace.sm))
                Text(
                    error,
                    fontSize = CdsType.bodySm,
                    lineHeight = 18.sp,
                    color = CdsPalette.studyCatalogCardFgRed,
                )
            }

            Spacer(Modifier.height(20.dp))

            // ── 按钮行
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "取消",
                    fontSize = CdsType.body,
                    color = InkMid,
                    modifier = Modifier
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .clickable(enabled = !busy) { onCancel() }
                        .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
                )
                Spacer(Modifier.width(CdsSpace.sm))

                val canSubmit = !busy && code.trim().length >= 4
                Box(
                    Modifier
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .background(
                            if (canSubmit) BrandGreen else BrandGreen.copy(alpha = 0.35f)
                        )
                        .clickable(enabled = canSubmit) {
                            onSubmit(code.trim())
                        }
                        .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.sm),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Text(
                            "确定",
                            fontSize = CdsType.body,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** 统一的错误提示条：只显示一次，读一眼就知道失败原因 */
@Composable
internal fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(CdsPalette.studyErrorBannerBgRed.copy(alpha = 0.08f))
            .padding(CdsSpace.md),
    ) {
        Text(
            message,
            fontSize = CdsType.bodySm,
            lineHeight = 19.sp,
            color = CdsPalette.studyErrorBannerFgRed,
        )
        Spacer(Modifier.height(CdsSpace.sm))
        Row(
            Modifier
                .clip(RoundedCornerShape(CdsRadius.lg))
                .background(CdsPalette.studyErrorBannerBgRed)
                .clickable { onRetry() }
                .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
        ) {
            Text("重试", fontSize = CdsType.bodySm, color = Color.White, fontWeight = FontWeight.Medium)
        }
    }
}
