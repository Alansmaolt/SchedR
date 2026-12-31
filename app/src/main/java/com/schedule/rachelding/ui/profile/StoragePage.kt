package com.schedule.rachelding.ui.profile

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.data.StoragePolicy
import com.schedule.rachelding.data.backup.BackupManager
import com.schedule.rachelding.data.xuexitong.WorkCache
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun StoragePage() {
    val app = LocalContext.current.applicationContext
    var usage by remember { mutableStateOf<StoragePolicy.Usage?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("正在统计…") }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(revision) {
        val previous = usage
        val clean = cleaning
        try {
            val next = withContext(Dispatchers.IO) {
                val policy = StoragePolicy(app.filesDir, app.cacheDir)
                if (clean) {
                    WorkCache(app).clear()
                    policy.cleanTemporary()
                }
                policy.scan()
            }
            usage = next
            message = if (clean && previous != null) {
                val freed = (previous.reclaimable - next.reclaimable).coerceAtLeast(0L)
                "已释放 " + BackupManager.formatSize(freed) + if (next.reclaimable > 0L) "，仍有部分缓存" else ""
            } else ""
        } catch (e: java.io.IOException) {
            message = "操作失败，请重试"
        } finally {
            cleaning = false
        }
    }

    usage?.let { u ->
        SettingsSection("本机文件 · " + BackupManager.formatSize(u.total)) {
            for ((name, size) in listOf(
                "其他应用数据" to u.other, "本地备份" to u.backups, "便签与课程配图" to u.images,
                "作业缓存" to u.work, "可清理临时文件" to u.temporary, "旧版 Python 运行文件" to u.legacy,
            )) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 13.dp)) {
                    Text(name, Modifier.weight(1f), color = InkDark)
                    Text(BackupManager.formatSize(size), color = InkGray)
                }
            }
        }
        SettingsHint("统计应用文件和缓存目录，不含安装包、数据库和系统管理的数据。")
        SettingsSection {
            SettingsItem(if (cleaning) "正在清理…" else "一键清理缓存", CdsIcons.Archive,
                "可清理 " + BackupManager.formatSize(u.reclaimable), enabled = !cleaning && u.reclaimable > 0
            ) { confirm = true }
        }
    }
    if (message.isNotBlank()) SettingsHint(message)
    if (confirm) AppAlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("清理缓存？") },
        text = { Text("清理作业缓存、临时文件和旧版 Python 运行文件。再次查看作业可能需要联网。保留账号、课表、笔记、收藏和备份。") },
        confirmButton = { CdsDialogButton(text = "清理", onClick = {
            confirm = false
            cleaning = true
            revision++
        }) },
        dismissButton = { CdsDialogButton(text = "取消", onClick = { confirm = false }) },
    )
}
