package com.schedule.rachelding.ui.study

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant

/** 手动验证说明。 */
@Composable
fun OcrAuthDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val zan = remember {
        runCatching { ctx.assets.open("zan.png").use { BitmapFactory.decodeStream(it) } }.getOrNull()
            ?: runCatching { ctx.assets.open("zan.jpg").use { BitmapFactory.decodeStream(it) } }.getOrNull()
    }
    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text("教务登录说明", fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(
                    "会话过期后，请在教务页面手动输入验证码重新登录。\n对此 App 满意的话，欢迎赞助。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                )
                Spacer(Modifier.height(12.dp))
                if (zan != null) {
                    Image(
                        bitmap = zan.asImageBitmap(),
                        contentDescription = "赞赏码",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp),
                    )
                } else {
                    Text(
                        "赞赏码加载失败",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            CdsDialogButton("知道了", onClick = onClose, variant = CdsButtonVariant.Primary)
        },
    )
}
