package com.schedule.rachelding.cardcode

import com.schedule.rachelding.ui.theme.AccentOnColor

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.cds.CdsIcons

/**
 * 校园卡认证码入口（两版共用，2026-12-11 起从私有版移到公共层）。
 *
 * 座位预约页工具条右侧唯一的按钮（图标 + 文字，主题色填充）。
 * 点开展示全屏认证卡（拉高亮度、点任意处关闭后恢复），逻辑仍在 [CardCodeProbeActivity]。
 */
@Composable
fun CardCodeButton() {
    val ctx = LocalContext.current
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(BrandGreen)
            .clickable {
                runCatching {
                    ctx.startActivity(Intent(ctx, CardCodeProbeActivity::class.java))
                }
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            CdsIcons.QrCodeScanner,
            contentDescription = null,
            tint = AccentOnColor,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            "认证码",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = AccentOnColor,
        )
    }
}
