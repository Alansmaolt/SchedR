package com.schedule.rachelding.ui.profile

import android.content.Intent
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsRole
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.backup.BackupManager
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 备份与恢复。
 *
 * 版式口径：一张「现在动手」的卡（新建 / 自动开关 / 是否含账户），
 * 下面是一列备份文件，点一行弹出三个动作（恢复 / 分享 / 删除）。
 * 恢复是破坏性动作，所以走二次确认 + 恢复前自动留一份现场。
 */
@Composable
internal fun BackupPage() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { BackupManager(ctx) }

    var entries by remember { mutableStateOf<List<BackupManager.Entry>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("") }
    var includeAccounts by remember { mutableStateOf(true) }
    var autoEnabled by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<BackupManager.Entry?>(null) }
    var pendingDelete by remember { mutableStateOf<BackupManager.Entry?>(null) }
    var needRestart by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf<BackupManager.Result?>(null) }

    fun showReview(result: BackupManager.Result) {
        if (result.review != null) review = result else hint = result.message
        busy = false
    }

    suspend fun reload() {
        entries = withContext(Dispatchers.IO) { manager.list() }
        autoEnabled = manager.autoBackupEnabled()
        includeAccounts = manager.includeAccounts()
        loaded = true
    }

    LaunchedEffect(Unit) {
        reload()
        withContext(Dispatchers.IO) { manager.pendingRestore() to manager.lastRestore() }.let { (waiting, latest) ->
            needRestart = waiting
            hint = if (waiting) "有待恢复备份。$latest" else latest
        }
    }

    // 从系统文件选择器导入：微信/QQ 收到别人的备份包，选一下就恢复
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        val tmp = java.io.File.createTempFile("import_backup-", ".zip", ctx.cacheDir)
                        try {
                            ctx.contentResolver.openInputStream(uri)?.use { input ->
                                tmp.outputStream().use { out ->
                                    com.schedule.rachelding.data.backup.ArchiveIO.run { copy(input, out, IMPORT_LIMIT) }
                                }
                            } ?: error("读不到这个文件，可能没有访问权限")
                            manager.restore(tmp)
                        } finally {
                            tmp.delete()
                        }
                    }.getOrElse { BackupManager.Result(false, "导入失败：${it.message}") }
                }
                showReview(r)
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        SettingsSection("立即备份") {
            SettingsItem(
                "新建备份",
                CdsIcons.CloudUpload,
                subtitle = entries.firstOrNull()?.let {
                    "最近：${BackupManager.formatTime(it.createdAt)} · ${BackupManager.formatSize(it.sizeBytes)}"
                } ?: "还没有备份，先来一份",
                value = if (busy) "处理中" else null,
                enabled = loaded && !busy,
                divider = true,
            ) {
                busy = true
                scope.launch {
                    val r = manager.create()
                    hint = r.message
                    busy = false
                    reload()
                }
            }
            SettingsItem(
                "从文件导入",
                CdsIcons.FileOpen,
                subtitle = "选一个 zip（聊天收到的、从旧手机拷出来的）校验后于下次冷启动恢复",
                enabled = !busy,
                divider = true,
            ) {
                importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            }
            SettingsSwitchItem(
                "每天自动备份",
                CdsIcons.Archive,
                "每天最多自动备份一次，手动和自动备份合计只保留最近 ${BackupManager.KEEP} 份",
                autoEnabled,
                { on ->
                    busy = true
                    scope.launch {
                        if (manager.setAutoBackupEnabled(on)) autoEnabled = on
                        else hint = "无法保存备份设置"
                        busy = false
                    }
                },
                enabled = loaded && !busy,
                divider = true,
            )
            SettingsSwitchItem(
                "包含账户与设置",
                CdsIcons.Share,
                "手动和自动备份共用。关闭后仅保存课表、调课、笔记、笔记图片及考研计划",
                includeAccounts,
                { value ->
                    busy = true
                    scope.launch {
                        if (manager.setIncludeAccounts(value)) includeAccounts = value else hint = "无法保存备份范围"
                        busy = false
                    }
                },
                enabled = loaded && !busy,
            )
        }

        if (hint.isNotBlank()) SettingsHint(hint)

        SettingsSection("备份文件 · ${entries.size} 份 · ${BackupManager.formatSize(entries.sumOf { it.sizeBytes })}") {
            if (entries.isEmpty()) {
                SettingsItem(
                    "还没有备份",
                    CdsIcons.Archive,
                    subtitle = "点上面「新建备份」，或者等自动备份跑一次",
                    enabled = false,
                ) {}
            } else {
                entries.forEachIndexed { i, e ->
                    SettingsItem(
                        e.title,
                        CdsIcons.Restore,
                        subtitle = buildString {
                            append(BackupManager.formatTime(e.createdAt))
                            append(" · ")
                            append(BackupManager.formatSize(e.sizeBytes))
                            append(" · ")
                            append("${e.fileCount} 个文件")
                            if (!e.includesAccounts) append(" · 不含账户")
                        },
                        value = e.appVersion.ifBlank { null },
                        enabled = !busy,
                        divider = i != entries.lastIndex,
                    ) { pending = e }
                }
            }
        }

        SettingsHint(
            "恢复会覆盖当前数据，恢复前 App 会自动先把现状打一份包；下次冷启动时执行恢复。" +
                "普通备份按上面的开关选择范围。恢复前的安全副本会保留账户与设置。含课表的备份会替换对应账号的学期历史，其他文件按路径合并。" +
                "原始数据上限 512 MiB，超限会取消备份并保留旧包。换设备或教务会话过期后需要重新登录。"
        )
        Spacer(Modifier.height(CdsSpace.sm))
    }

    // 单份备份的动作面板
    //
    // 之前用 AlertDialog 的 confirmButton/dismissButton 塞三个按钮：
    // 两个槽位挤一行，宽度不够，第三个按钮被压到边缘，点起来像「点不动」。
    // 现在把动作竖着排进 text 区域，整行可点，命中面积足够大。
    pending?.let { entry ->
        com.schedule.rachelding.ui.common.AppAlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(entry.title, fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        "${BackupManager.formatTime(entry.createdAt)} · ${BackupManager.formatSize(entry.sizeBytes)}",
                        fontSize = CdsType.body,
                        color = InkDark,
                    )
                    Spacer(Modifier.height(CdsSpace.hairline))
                    Text(
                        "${entry.fileCount} 个文件" +
                            (entry.appVersion.takeIf { it.isNotBlank() }?.let { " · 来自 $it" } ?: "") +
                            (if (entry.includesAccounts) "" else " · 不含账户"),
                        fontSize = CdsType.caption,
                        color = InkGray,
                    )
                    Spacer(Modifier.height(CdsSpace.md))

                    BackupAction(
                        title = "恢复这份备份",
                        subtitle = "先预览变更，确认后替换对应账号的学期历史，其他文件按路径合并",
                        onClick = {
                            val f = entry.file
                            pending = null
                            busy = true
                            scope.launch {
                                val r = manager.restore(f)
                                showReview(r)
                            }
                        },
                    )
                    BackupAction(
                        title = "分享",
                        subtitle = "${entry.fileCount} 个文件 · " + if (entry.includesAccounts) "含账户与设置，请谨慎分享" else "仅业务数据，可能含个人信息",
                        onClick = {
                            pending = null
                            runCatching {
                                ctx.startActivity(
                                    Intent.createChooser(manager.shareIntent(entry.file), "分享备份")
                                )
                            }
                        },
                    )
                    BackupAction(
                        title = "删除",
                        subtitle = "只删这份文件，不影响现在的数据",
                        danger = true,
                        onClick = {
                            pending = null
                            pendingDelete = entry
                        },
                    )
                }
            },
            confirmButton = {
                CdsDialogButton(text = "取消", onClick = { pending = null })
            },
        )
    }

    // 删除确认：单独一层，避免误删
    pendingDelete?.let { entry ->
        com.schedule.rachelding.ui.common.AppAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这份备份？", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "${entry.file.name}\n${BackupManager.formatSize(entry.sizeBytes)} · 只删这份文件，不影响当前数据。",
                    fontSize = CdsType.bodySm,
                    color = InkMid,
                    lineHeight = 18.sp,
                )
            },
            confirmButton = {
                CdsDialogButton(
                    text = "删除",
                    variant = CdsButtonVariant.Danger,
                    onClick = {
                        val f = entry.file
                        pendingDelete = null
                        scope.launch {
                            hint = if (manager.delete(f)) "已删除" else "未能删除这份备份"
                            reload()
                        }
                    },
                )
            },
            dismissButton = {
                CdsDialogButton(text = "取消", onClick = { pendingDelete = null })
            },
        )
    }

    review?.let { plan ->
        fun finish(accept: Boolean) {
            val file = plan.review ?: return
            review = null
            busy = true
            scope.launch {
                val result = manager.finishReview(file, accept)
                hint = result.message
                needRestart = result.needRestart
                busy = false
            }
        }
        com.schedule.rachelding.ui.common.AppAlertDialog(
            onDismissRequest = { finish(false) },
            title = { Text("确认下次启动时恢复？") },
            text = { Text(plan.message + "数量按当前数据估算。恢复前会先备份已有数据。") },
            confirmButton = { CdsDialogButton(text = "安排恢复", onClick = { finish(true) }) },
            dismissButton = { CdsDialogButton(text = "取消", onClick = { finish(false) }) },
        )
    }

    // 恢复后重启
    if (needRestart) {
        com.schedule.rachelding.ui.common.AppAlertDialog(
            onDismissRequest = { needRestart = false },
            title = { Text("已准备恢复", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "当前数据尚未改动。下次冷启动时将先保存安全副本，再恢复备份。需要立即生效时，请在系统应用信息中停止本应用后重新打开。恢复结果可在本页查看。",
                    fontSize = CdsType.bodySm,
                    color = InkMid,
                    lineHeight = 18.sp,
                )
            },
            confirmButton = {
                CdsDialogButton(
                    text = "知道了",
                    variant = CdsButtonVariant.Primary,
                    onClick = { needRestart = false },
                )
            },
            dismissButton = {
                CdsDialogButton(text = "取消恢复", onClick = {
                    scope.launch {
                        hint = if (manager.cancelPending()) "已取消恢复" else "取消失败，请检查待恢复状态"
                        needRestart = false
                    }
                })
            },
        )
    }
}

/** 弹窗里的整行动作：标题 + 说明，整行可点 */
@Composable
private fun BackupAction(
    title: String,
    subtitle: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = CdsSpace.sm),
    ) {
        Text(
            title,
            fontSize = CdsType.body,
            fontWeight = FontWeight.Medium,
            color = if (danger) CdsRole.danger else InkDark,
        )
        Spacer(Modifier.height(CdsSpace.hairline))
        Text(subtitle, fontSize = CdsType.caption, color = InkGray, lineHeight = 15.sp)
    }
}
