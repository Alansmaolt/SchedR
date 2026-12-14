package com.schedule.rachelding.ui.notice

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.notice.RemoteNotice
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant

/**
 * 远程公告弹窗。
 *
 * 刻意做得极简：标题 + 一段正文 + 一个按钮。
 * 公告是打断，不是内容；多一个按钮、多一段字，关闭率就高一截。
 * 视觉全部走 [AppAlertDialog]（CDS 材质），不自己画一套。
 */
@Composable
fun NoticeDialog(notice: RemoteNotice, onClose: () -> Unit) {
    val context = LocalContext.current
    AppAlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(text = notice.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            if (notice.body.isNotBlank()) {
                Text(text = notice.body, fontSize = 14.sp, lineHeight = 21.sp)
            }
        },
        confirmButton = {
            CdsDialogButton(
                text = notice.buttonText,
                variant = CdsButtonVariant.Primary,
                onClick = {
                    if (notice.actionUrl.isNotBlank()) {
                        // actionUrl 已在解析层限定为 https://，这里只是兜一层
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(notice.actionUrl)),
                            )
                        }
                    }
                    onClose()
                },
            )
        },
    )
}
