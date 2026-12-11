package com.schedule.rachelding.cardcode

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 *
 * 座位预约页右上角，「我的预约」和「刷新」之间的小按钮，点开是卡面页。
 */
@Composable
fun CardCodeButton() {
    val ctx = LocalContext.current
    Text(
        "认证码",
        fontSize = 12.sp,
        color = Color(0xFF2E7D53),
        modifier = Modifier
            .clickable {
                runCatching {
                    ctx.startActivity(Intent(ctx, CardCodeProbeActivity::class.java))
                }
            }
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
