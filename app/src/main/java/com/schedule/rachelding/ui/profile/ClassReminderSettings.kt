package com.schedule.rachelding.ui.profile

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.notify.ClassLiveAlarms
import com.schedule.rachelding.notify.ClassLiveScheduler
import com.schedule.rachelding.notify.ClassLiveUpdates
import com.schedule.rachelding.notify.ClassNoticeTest
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsType

/**
 * 上课提醒设置（2026-12 重构，驱动与样式对齐铁大通）。
 *
 *   · 开关：总开关 / 课前提醒 / 上课提醒（「下课提醒」已去掉）；提前 5/10/15/20/25/30 分钟可选；
 *   · 驱动换成 AlarmManager 精确排程 + 实况通知（不再常驻前台服务）；
 *   · 权限与保活：通知权限、精确闹钟、系统实况通知权限（Android 16+）、电池优化豁免；
 *   · 最下面「测试通知」一行，点开二级选择要演示的状态。
 */
@Composable
internal fun ClassReminderSettings(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val s = state.settings
    val context = LocalContext.current

    var notifyGranted by remember { mutableStateOf(ClassLiveUpdates.canPostNotifications(context)) }
    var exactGranted by remember { mutableStateOf(ClassLiveAlarms.canScheduleExact(context)) }
    var batteryExempt by remember { mutableStateOf(ClassLiveAlarms.isBatteryExempt(context)) }
    var promotedGranted by remember { mutableStateOf(ClassLiveUpdates.canPostPromotedLiveUpdates(context)) }
    var showTestPicker by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context, s.classReminderEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifyGranted = ClassLiveUpdates.canPostNotifications(context)
                exactGranted = ClassLiveAlarms.canScheduleExact(context)
                batteryExempt = ClassLiveAlarms.isBatteryExempt(context)
                promotedGranted = ClassLiveUpdates.canPostPromotedLiveUpdates(context)
                if (s.classReminderEnabled) ClassLiveScheduler.requestSync(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notifyGranted = granted || ClassLiveUpdates.canPostNotifications(context)
        promotedGranted = ClassLiveUpdates.canPostPromotedLiveUpdates(context)
        if (notifyGranted && s.classReminderEnabled) ClassLiveScheduler.requestSync(context)
    }

    fun requestNotificationAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ClassLiveUpdates.openNotificationSettings(context)
        }
    }

    val nativeLiveSupported = ClassLiveUpdates.supportsNativeLiveUpdates()

    SettingsSection("上课提醒") {
        SettingsSwitchItem(
            "开启上课提醒",
            CdsIcons.NotificationsActive,
            if (nativeLiveSupported) "课前与上课时在灵动岛/通知里提醒" else "课前与上课时用常驻通知提醒",
            s.classReminderEnabled,
            viewModel::setClassReminderEnabled,
            divider = s.classReminderEnabled,
        )
        if (s.classReminderEnabled) {
            SettingsSwitchItem(
                "课前提醒",
                CdsIcons.AccessTime,
                "提前 ${s.classReminderAdvanceMinutes} 分钟进入倒计时",
                s.classReminderBefore,
                viewModel::setClassReminderBefore,
                divider = true,
            )
            SettingsSwitchItem(
                "上课提醒",
                CdsIcons.NotificationsActive,
                "上课期间保持灵动岛/进度，并在上课时刻提醒",
                s.classReminderOnStart,
                viewModel::setClassReminderOnStart,
                divider = true,
            )
            SettingsValue("提前时间", "${s.classReminderAdvanceMinutes} 分钟", InkMid)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg, vertical = CdsSpace.xs),
                horizontalArrangement = Arrangement.spacedBy(CdsSpace.xs),
            ) {
                listOf(5, 10, 15, 20, 25, 30).forEach { m ->
                    AdvanceChip(
                        text = "$m",
                        selected = s.classReminderAdvanceMinutes == m,
                        onClick = { viewModel.setClassReminderAdvance(m) },
                    )
                }
            }
            SettingsHint("课前窗口与上课中按分钟推进度；同一次课只在进入课前窗口、上课时刻各响一次，其余更新静音。点通知上的「知道了」可关掉这一次。")
        }
    }

    if (s.classReminderEnabled) {
        SettingsSection("权限与保活") {
            if (!notifyGranted) {
                SettingsItem(
                    "系统通知权限",
                    CdsIcons.Notifications,
                    "允许通知后才能收到课前与上课提醒",
                    value = "去开启",
                    valueColor = DangerFg,
                ) { requestNotificationAccess() }
            } else if (!exactGranted) {
                SettingsItem(
                    "闹钟和提醒",
                    CdsIcons.Alarm,
                    "允许精确闹钟后，到点唤醒才准时不延迟",
                    value = "去允许",
                    valueColor = DangerFg,
                    divider = true,
                ) { ClassLiveAlarms.openExactAlarmSettings(context) }
            }
            if (notifyGranted && nativeLiveSupported) {
                SettingsItem(
                    "系统实况通知权限",
                    if (promotedGranted) CdsIcons.CheckCircle else CdsIcons.Tune,
                    if (promotedGranted) "已允许实况通知，胶囊样式与显示位置由系统决定"
                    else "需在系统设置允许实时更新，未授权时降级为常驻进度通知",
                    value = if (promotedGranted) "已开启" else "去授权",
                    valueColor = if (promotedGranted) BrandGreen else DangerFg,
                    divider = true,
                ) { ClassLiveUpdates.openLiveUpdateSettings(context) }
            }
            if (notifyGranted) {
                SettingsItem(
                    "后台提醒",
                    if (batteryExempt) CdsIcons.CheckCircle else CdsIcons.Tune,
                    if (batteryExempt) "已加入电池优化豁免，闹钟不会被省电策略压掉"
                    else "若提醒延迟，可在应用耗电设置里允许后台运行（可能增加耗电）",
                    value = if (batteryExempt) "已允许" else "查看设置",
                ) { ClassLiveAlarms.openBatterySettings(context) }
            }
        }
        SettingsHint(
            if (nativeLiveSupported && !promotedGranted) "未开启实况通知时，仍可在通知栏看到课前与上课中的进度通知。"
            else "提醒由系统闹钟排程驱动，不需要常驻后台服务。",
        )

        // ── 测试通知：只占一行，点开是二级列表 ──
        SettingsSection {
            SettingsItem(
                "测试通知",
                CdsIcons.Science,
                "按当前设置发一条演示通知，看看各种状态的样子",
                value = "测试",
            ) { showTestPicker = true }
        }
    }

    if (showTestPicker) {
        AppAlertDialog(
            onDismissRequest = { showTestPicker = false },
            title = { Text("测试通知") },
            text = {
                Column(Modifier.widthIn(min = 220.dp)) {
                    Text(
                        "点一个状态立刻发一条演示通知（10 分钟后自动消失，不影响真实提醒）。",
                        color = InkGray, fontSize = CdsType.bodySm,
                        modifier = Modifier.padding(bottom = CdsSpace.sm),
                    )
                    ClassNoticeTest.Demo.entries.forEach { demo ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    showTestPicker = false
                                    ClassNoticeTest.post(context, demo, s)
                                }
                                .padding(vertical = CdsSpace.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(demo.label, color = InkDark, fontSize = CdsType.title)
                        }
                    }
                }
            },
            confirmButton = { CdsDialogButton(text = "关闭", onClick = { showTestPicker = false }) },
        )
    }
}

/** 提前时间胶囊（六档：5/10/15/20/25/30）。 */
@Composable
private fun RowScope.AdvanceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(if (selected) BrandGreen else CardWhite)
            .then(
                if (selected) Modifier
                else Modifier.border(
                    0.5.dp,
                    com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline,
                    RoundedCornerShape(CdsRadius.xl),
                )
            )
            .clickable(onClick = onClick)
            .padding(vertical = CdsSpace.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$text 分",
            fontSize = CdsType.bodySm,
            color = if (selected) com.schedule.rachelding.ui.theme.AccentOnColor else InkMid,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
