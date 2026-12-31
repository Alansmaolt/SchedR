package com.schedule.rachelding.meal

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.IsDark

/** 外卖柜页统一色板（浅色 / 深色各一套，均按深色模式单独设计而不是简单反色） */
internal object LockerColors {
    // ★ 全部改成跟 App 主题同源（CDS 令牌），不再写死一套蓝灰配色
    val pageBg: Color get() = com.schedule.rachelding.ui.theme.CanvasBg
    val card: Color get() = com.schedule.rachelding.ui.theme.cds.CdsSurface.s2
    // ★ 不能用 CdsSurface.s1：它和 s2 都是 CardWhite，取件码格子跟卡片同色就看不见了
    val fieldBg: Color get() = com.schedule.rachelding.ui.theme.FillSubtle
    val fieldBgActive: Color get() = com.schedule.rachelding.ui.theme.AccentAmber.copy(alpha = 0.22f)
    val keyBg: Color get() = com.schedule.rachelding.ui.theme.cds.CdsSurface.s2
    val keyAlt: Color get() = com.schedule.rachelding.ui.theme.FillSubtle
    val softBlue: Color get() = com.schedule.rachelding.ui.theme.cds.CdsBrand.soft
    val brand: Color get() = com.schedule.rachelding.ui.theme.AccentAmber
    val brandAccent: Color get() = com.schedule.rachelding.ui.theme.cds.CdsBrand.ink
    val textPrimary: Color get() = com.schedule.rachelding.ui.theme.cds.CdsText.primary
    val textSecondary: Color get() = com.schedule.rachelding.ui.theme.cds.CdsText.secondary
    val textTertiary: Color get() = com.schedule.rachelding.ui.theme.cds.CdsText.muted
    val success: Color get() = com.schedule.rachelding.ui.theme.cds.CdsRole.success
    val error: Color get() = com.schedule.rachelding.ui.theme.cds.CdsRole.danger
    val accentOrange: Color get() = com.schedule.rachelding.ui.theme.cds.CdsRole.warning
    val deviceGradStart: Color get() = com.schedule.rachelding.ui.theme.cds.CdsSurface.s1
    val deviceGradEnd: Color get() = com.schedule.rachelding.ui.theme.cds.CdsSurface.s0
    val divider: Color get() = com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline
    val disabledBtn: Color get() = com.schedule.rachelding.ui.theme.FillSubtle
    val border: Color get() = com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline
}

/**
 * 原创 2.5D 智能外卖柜插画（Canvas 矢量绘制，不依赖任何位图）。
 *
 * 分层：地面阴影 → 侧面 → 顶盖 → 柜体正面 → 3×4 柜门（中间一格是控制屏）→
 *       可开柜门（透视门板 + 暖光 + 外卖袋）→ 旁边的小牛皮纸袋。
 *
 * @param openProgress 0..1：真实开箱成功后由 Animatable 驱动的开门进度
 * @param loading 开箱请求进行中（控制屏出现加载光点）
 * @param loadingPhase 0..1 循环，控制加载光点位置
 */
@Composable
internal fun LockerIllustration(
    openProgress: () -> Float,
    loading: Boolean,
    loadingPhase: () -> Float,
    modifier: Modifier = Modifier,
) {
    val dark = IsDark
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val brand = if (dark) Color(0xFF2F6AC0) else Color(0xFF1D5094)
        val brandDeep = if (dark) Color(0xFF244E92) else Color(0xFF1A4585)
        val bodyFillTop = if (dark) Color(0xFF243A57) else Color(0xFFFDFEFF)
        val bodyFillBottom = if (dark) Color(0xFF1C2C42) else Color(0xFFEFF5FF)
        val border = if (dark) Color(0xFF375579) else Color(0xFFC5D9F2)
        val sideColor = if (dark) Color(0xFF2B4A73) else Color(0xFF7BA4D9)
        val sideDeep = if (dark) Color(0xFF203A5C) else Color(0xFF5D8AC6)
        val doorLight = if (dark) Color(0xFF31507A) else Color(0xFFFFFFFF)
        val doorBase = if (dark) Color(0xFF264364) else Color(0xFFE4EFFF)
        val doorBorder = if (dark) Color(0xFF44709F) else Color(0xFFC2D7F0)
        val handle = if (dark) Color(0xFF9FC3EE) else Color(0xFF8DB2DD)

        // ① 地面柔和椭圆阴影
        drawOval(
            color = Color.Black.copy(alpha = if (dark) 0.28f else 0.08f),
            topLeft = Offset(w * 0.11f, h * 0.905f),
            size = Size(w * 0.78f, h * 0.075f),
        )

        // 几何基准
        val bodyL = w * 0.14f
        val bodyR = w * 0.745f
        val bodyT = h * 0.245f
        val bodyB = h * 0.865f
        val dx = w * 0.125f
        val dy = -h * 0.055f
        val bodyW = bodyR - bodyL
        val bodyH = bodyB - bodyT

        // ② 右侧面（等距透视）
        val sidePath = Path().apply {
            moveTo(bodyR, bodyT)
            lineTo(bodyR + dx, bodyT + dy)
            lineTo(bodyR + dx, bodyB + dy)
            lineTo(bodyR, bodyB)
            close()
        }
        drawPath(
            path = sidePath,
            brush = Brush.verticalGradient(
                listOf(sideColor, sideDeep),
                startY = bodyT + dy,
                endY = bodyB + dy,
            ),
        )

        // ③ 顶盖（圆润蓝色顶帽）
        val capL = bodyL - w * 0.028f
        val capT = bodyT - h * 0.115f
        val capW = bodyW + dx + w * 0.056f
        val capH = h * 0.082f
        drawRoundRect(
            color = brandDeep,
            topLeft = Offset(capL, capT),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(capH * 0.5f, capH * 0.5f),
        )
        drawRoundRect(
            color = Color.White.copy(alpha = if (dark) 0.12f else 0.32f),
            topLeft = Offset(capL + w * 0.035f, capT + capH * 0.16f),
            size = Size(capW * 0.46f, capH * 0.26f),
            cornerRadius = CornerRadius(capH * 0.12f, capH * 0.12f),
        )

        // ④ 柜体正面
        val bodyTopLeft = Offset(bodyL, bodyT)
        val bodySize = Size(bodyW, bodyH)
        val bodyCorner = CornerRadius(w * 0.042f, w * 0.042f)
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(bodyFillTop, bodyFillBottom),
                start = Offset(bodyL, bodyT),
                end = Offset(bodyR, bodyB),
            ),
            topLeft = bodyTopLeft,
            size = bodySize,
            cornerRadius = bodyCorner,
        )
        drawRoundRect(
            color = border,
            topLeft = bodyTopLeft,
            size = bodySize,
            cornerRadius = bodyCorner,
            style = Stroke(width = 1.1.dp.toPx()),
        )

        // ⑤ 3 列 × 4 行柜门网格
        val padX = bodyW * 0.055f
        val padTop = bodyH * 0.065f
        val padBottom = bodyH * 0.07f
        val gapX = w * 0.021f
        val gapY = h * 0.017f
        val gridL = bodyL + padX
        val gridT = bodyT + padTop
        val gridW = bodyW - padX * 2
        val gridH = bodyH - padTop - padBottom
        val cellW = (gridW - gapX * 2) / 3f
        val cellH = (gridH - gapY * 3) / 4f
        val cellCorner = CornerRadius(cellW * 0.13f, cellW * 0.13f)
        val progress = openProgress()
        val openFrac = ((progress - 0.15f) / 0.50f).coerceIn(0f, 1f)

        for (row in 0 until 4) {
            for (col in 0 until 3) {
                val l = gridL + col * (cellW + gapX)
                val t = gridT + row * (cellH + gapY)
                val r = Rect(l, t, l + cellW, t + cellH)
                when {
                    col == 1 && row == 1 -> drawScreenCell(r, cellCorner, dark, loading, loadingPhase())
                    col == 1 && row == 2 -> drawOpenableDoor(
                        r, cellCorner, openFrac, progress, dark,
                        doorLight, doorBase, doorBorder, handle,
                    )
                    else -> drawClosedDoor(r, cellCorner, dark, doorLight, doorBase, doorBorder, handle)
                }
            }
        }

        // ⑥ 柜体旁边的小牛皮纸外卖袋（冷暖对比）
        drawKraftBag(
            left = w * 0.012f,
            top = h * 0.705f,
            width = w * 0.115f,
            height = h * 0.165f,
            alpha = 1f,
        )
    }
}

private fun DrawScope.drawClosedDoor(
    rect: Rect,
    corner: CornerRadius,
    dark: Boolean,
    doorLight: Color,
    doorBase: Color,
    doorBorder: Color,
    handle: Color,
) {
    val stroke = 0.9.dp.toPx()
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(doorLight, doorBase), startY = rect.top, endY = rect.bottom),
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = corner,
    )
    drawRoundRect(
        color = doorBorder,
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = corner,
        style = Stroke(stroke),
    )
    // 顶部高光
    drawLine(
        color = Color.White.copy(alpha = if (dark) 0.16f else 0.85f),
        start = Offset(rect.left + corner.x * 0.8f, rect.top + 1.2.dp.toPx()),
        end = Offset(rect.right - corner.x * 0.8f, rect.top + 1.2.dp.toPx()),
        strokeWidth = 1.dp.toPx(),
    )
    // 门把手（右侧小横条）
    drawRoundRect(
        color = handle,
        topLeft = Offset(rect.right - rect.width * 0.26f, rect.center.y - 1.4.dp.toPx()),
        size = Size(rect.width * 0.12f, 2.8.dp.toPx()),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
    )
}

private fun DrawScope.drawScreenCell(
    rect: Rect,
    corner: CornerRadius,
    dark: Boolean,
    loading: Boolean,
    loadingPhase: Float,
) {
    drawRoundRect(
        color = if (dark) Color(0xFF0E2238) else Color(0xFF173A63),
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = corner,
    )
    drawRoundRect(
        color = Color(0xFF7FB8FF).copy(alpha = 0.90f),
        topLeft = Offset(rect.left + rect.width * 0.20f, rect.top + rect.height * 0.34f),
        size = Size(rect.width * 0.60f, rect.height * 0.075f),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
    )
    drawRoundRect(
        color = Color(0xFF7FB8FF).copy(alpha = 0.45f),
        topLeft = Offset(rect.left + rect.width * 0.28f, rect.top + rect.height * 0.50f),
        size = Size(rect.width * 0.44f, rect.height * 0.06f),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
    )
    if (loading) {
        val dotX = rect.left + rect.width * (0.22f + 0.56f * loadingPhase.coerceIn(0f, 1f))
        val dotY = rect.top + rect.height * 0.74f
        drawCircle(
            color = Color(0xFF9CC6FF),
            radius = rect.width * 0.065f,
            center = Offset(dotX, dotY),
        )
    } else {
        drawRoundRect(
            color = Color(0xFF7FB8FF).copy(alpha = 0.35f),
            topLeft = Offset(rect.left + rect.width * 0.36f, rect.top + rect.height * 0.72f),
            size = Size(rect.width * 0.28f, rect.height * 0.06f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )
    }
}

/** 可开柜门：无动画时与普通柜门一致；开箱成功时门板绕左侧门轴打开，露出暖光与外卖袋 */
private fun DrawScope.drawOpenableDoor(
    rect: Rect,
    corner: CornerRadius,
    openFrac: Float,
    openProgress: Float,
    dark: Boolean,
    doorLight: Color,
    doorBase: Color,
    doorBorder: Color,
    handle: Color,
) {
    if (openFrac <= 0.001f) {
        drawClosedDoor(rect, corner, dark, doorLight, doorBase, doorBorder, handle)
        return
    }
    val bagP = ((openProgress - 0.40f) / 0.50f).coerceIn(0f, 1f)

    // 柜内深色腔体
    drawRoundRect(
        color = if (dark) Color(0xFF0D1725) else Color(0xFF16283F),
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = corner,
    )
    // 暖色光
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFF5AC50).copy(alpha = 0.72f * openFrac),
                Color(0x00F5AC50),
            ),
            center = Offset(rect.center.x, rect.center.y + rect.height * 0.08f),
            radius = rect.width * 0.95f,
        ),
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = corner,
    )
    // 柜内牛皮纸外卖袋：由下往上、由虚到实显现
    if (bagP > 0f) {
        val bagW = rect.width * 0.56f
        val bagH = rect.height * 0.60f
        val bagL = rect.center.x - bagW / 2f
        val bagT = rect.bottom - bagH - rect.height * 0.08f + (1f - bagP) * rect.height * 0.15f
        val a = bagP.coerceIn(0f, 1f)
        drawRoundRect(
            color = Color(0xFFF0A24A).copy(alpha = a),
            topLeft = Offset(bagL, bagT),
            size = Size(bagW, bagH),
            cornerRadius = CornerRadius(bagW * 0.14f, bagW * 0.14f),
        )
        drawRoundRect(
            color = Color(0xFFD98A34).copy(alpha = a),
            topLeft = Offset(bagL, bagT),
            size = Size(bagW, bagH * 0.22f),
            cornerRadius = CornerRadius(bagW * 0.14f, bagW * 0.14f),
        )
    }
    // 门板：绕左侧门轴旋转的透视四边形
    val leafW = rect.width * (1f - 0.55f * openFrac)
    val skewY = rect.height * 0.10f * openFrac
    val leaf = Path().apply {
        moveTo(rect.left, rect.top)
        lineTo(rect.left + leafW, rect.top + skewY)
        lineTo(rect.left + leafW, rect.bottom + skewY * 0.6f)
        lineTo(rect.left, rect.bottom)
        close()
    }
    drawPath(
        path = leaf,
        brush = Brush.verticalGradient(listOf(doorLight, doorBase), startY = rect.top, endY = rect.bottom),
    )
    drawPath(path = leaf, color = doorBorder, style = Stroke(0.9.dp.toPx()))
    drawLine(
        color = Color.White.copy(alpha = 0.45f * openFrac),
        start = Offset(rect.left + 2f, rect.top + 1f),
        end = Offset(rect.left + leafW - 2f, rect.top + skewY + 1f),
        strokeWidth = 1.dp.toPx(),
    )
}

private fun DrawScope.drawKraftBag(left: Float, top: Float, width: Float, height: Float, alpha: Float) {
    if (width <= 0f || height <= 0f) return
    drawRoundRect(
        color = Color(0xFFF5AC50).copy(alpha = alpha),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(width * 0.14f, width * 0.14f),
    )
    drawRoundRect(
        color = Color(0xFFDE8C33).copy(alpha = alpha),
        topLeft = Offset(left, top),
        size = Size(width, height * 0.24f),
        cornerRadius = CornerRadius(width * 0.14f, width * 0.14f),
    )
    // 提手（小弧线）
    drawArc(
        color = Color(0xFFC87A26).copy(alpha = alpha),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(left + width * 0.26f, top - height * 0.14f),
        size = Size(width * 0.48f, height * 0.34f),
        style = Stroke(width = 1.6.dp.toPx()),
    )
}
