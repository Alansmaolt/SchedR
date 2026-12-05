package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * 插画化空态。
 *
 * 改造前各页面的空态只是一行灰字（「暂无预约」「还没有好友」），
 * 看起来像"没做完"而不是"暂时没有内容"。这里给一个统一的轻量插画：
 * 柔色圆底 + 一张空卡片 + 三个彩色圆点，颜色跟着品牌与语义色走，
 * 所以换主题、换品牌色都不用改图。
 *
 * 图形全部用 Canvas 画，不引入图片资源，也不占包体积。
 */
@Composable
fun CdsEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = CdsBrand.fill,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = CdsSpace.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(112.dp)) {
            val w = size.width
            val h = size.height
            drawCircle(
                color = accent.copy(alpha = 0.10f),
                radius = w * 0.46f,
                center = Offset(w / 2f, h / 2f),
            )
            drawCircle(
                color = accent.copy(alpha = 0.16f),
                radius = w * 0.30f,
                center = Offset(w / 2f, h / 2f),
            )
            // 一张"空卡片"
            drawRoundRect(
                color = CdsSurface.s2,
                topLeft = Offset(w * 0.26f, h * 0.34f),
                size = Size(w * 0.48f, h * 0.32f),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.55f),
                topLeft = Offset(w * 0.32f, h * 0.42f),
                size = Size(w * 0.24f, h * 0.05f),
                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.30f),
                topLeft = Offset(w * 0.32f, h * 0.52f),
                size = Size(w * 0.32f, h * 0.05f),
                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
            )
            // 三个彩色圆点：活泼感的来源
            drawCircle(
                color = CdsRole.warning,
                radius = w * 0.045f,
                center = Offset(w * 0.30f, h * 0.30f),
            )
            drawCircle(
                color = CdsRole.success,
                radius = w * 0.035f,
                center = Offset(w * 0.70f, h * 0.28f),
            )
            drawCircle(
                color = accent,
                radius = w * 0.03f,
                center = Offset(w * 0.76f, h * 0.66f),
            )
        }
        Spacer(Modifier.height(CdsSpace.md))
        Text(
            title,
            fontSize = CdsType.title,
            fontWeight = FontWeight.SemiBold,
            color = CdsText.primary,
            textAlign = TextAlign.Center,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                subtitle,
                fontSize = CdsType.bodySm,
                color = CdsText.secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = CdsSpace.xl),
            )
        }
        if (action != null) {
            Spacer(Modifier.height(CdsSpace.lg))
            action()
        }
    }
}
