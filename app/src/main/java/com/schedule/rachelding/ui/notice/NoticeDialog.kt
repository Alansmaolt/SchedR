package com.schedule.rachelding.ui.notice

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.notice.RemoteNotice
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsRole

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
    NoticeAlertContent(
        title = notice.title,
        body = notice.body,
        buttonText = notice.buttonText,
        onDismissRequest = onClose,
        onConfirm = {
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
}

/**
 * 公告弹窗的**纯展示内容**：没有任何副作用（不记已读、不上报、不跳转）。
 *
 * 真实公告与私有版控制台的「本地预览」共用这一份排版，保证所见即所得；
 * 跳转 / 已读之类的业务行为留在调用方的 onConfirm / onDismissRequest 里。
 *
 * @param caption 可选轻量提示（仅本地预览传，正式公告传 null 时与原来完全一致）
 */
@Composable
fun NoticeAlertContent(
    title: String,
    body: String,
    buttonText: String,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    caption: String? = null,
) {
    AppAlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(text = title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            if (caption != null || body.isNotBlank()) {
                Column {
                    if (caption != null) {
                        Text(
                            text = caption,
                            fontSize = 11.sp,
                            color = CdsRole.info,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    if (body.isNotBlank()) {
                        Text(text = body, fontSize = 14.sp, lineHeight = 21.sp)
                    }
                }
            }
        },
        confirmButton = {
            CdsDialogButton(
                text = buttonText,
                variant = CdsButtonVariant.Primary,
                onClick = onConfirm,
            )
        },
    )
}
