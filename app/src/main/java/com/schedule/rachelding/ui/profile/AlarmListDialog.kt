package com.schedule.rachelding.ui.profile

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.rachelding.data.local.AlarmListStore
import com.schedule.rachelding.notify.ClassAlarm
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.BrandGreenSoft
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import com.schedule.rachelding.ui.common.SyncSystemBarIcons

/**
 * 闹钟列表弹窗。
 *
 * ── 核心设计：本地状态即事实，点完立刻响应 ────────────────────────
 * 前几版一直「操作完 → 去查系统时钟 → 重渲染」，两个致命伤：
 *   · 查一次要 su，实测 0.5–2 秒，点一下等好几秒
 *   · 自动闹钟只建最近一条，其余日期系统里没有，反查必然误判
 *
 * 现在：
 *   · 列表数据 100% 来自 [AlarmListStore]（本地文件），不查系统
 *   · 点删除/添加 → 立刻改本地 → 立刻重渲染（同一帧就变）
 *   · 系统那边异步去建/删，成功与否不影响列表显示
 *
 * ── 动效（motion-vocab）────────────────────────────────────────────
 *   弹窗：scale .96→1 + 上浮 12dp，spring ζ=0.72（过冲 3.84%，≤8%）
 *   条目：错峰 70ms（册10 60–140ms）
 *   缓动 2 档（CubicBezier + spring），未超三档上限
 *   落幕归位：scale=1、translationY=0、alpha=1，残差 0
 */
@Composable
fun AlarmListDialog(
    rows: List<ClassAlarm.Upcoming>,
    state: AlarmListStore.State,
    onSkip: (LocalDate) -> Unit,
    onUnskip: (LocalDate) -> Unit,
    onSkipDow: (java.time.DayOfWeek) -> Unit,
    onUnskipDow: (java.time.DayOfWeek) -> Unit,
    onAddManual: (LocalDateTime) -> Unit,
    onRemoveManual: (LocalDateTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(
            1f,
            spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        )
    }
    val gate = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        gate.animateTo(
            1f,
            tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durBase, delayMillis = 80, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        )
    }

    val view = LocalView.current
    val haptic: (Int) -> Unit = { k ->
        runCatching {
            view.performHapticFeedback(
                k,
                android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
            )
        }
        Unit
    }

    var adding by remember { mutableStateOf(false) }

    val fmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val dayFmt = remember { DateTimeFormatter.ofPattern("M月d日") }
    val weekNames = remember { listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(decorFitsSystemWindows = false),
    ) {
        SyncSystemBarIcons()
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .graphicsLayer {
                    val s = 0.96f + 0.04f * enter.value
                    scaleX = s
                    scaleY = s
                    alpha = enter.value.coerceIn(0f, 1f)
                    translationY = (1f - enter.value) * 12.dp.toPx()
                }
                .clip(RoundedCornerShape(20.dp))
                .background(CardWhite)
                .border(0.5.dp, com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(20.dp))
                .padding(18.dp),
        ) {
            // ── 标题
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BrandGreenSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Alarm, null,
                        tint = BrandGreen, modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "未来 7 天的闹钟",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                    )
                    Text(
                        "删掉不会自己回来，也能整列关闭",
                        fontSize = 10.sp,
                        color = InkGray,
                    )
                }
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                        ) {
                            haptic(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Close, "关闭",
                        tint = InkMid, modifier = Modifier.size(17.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
            Spacer(Modifier.height(4.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                rows.forEachIndexed { index, up ->
                    val stagger = index * 0.07f
                    val local = ((gate.value - stagger) / (1f - stagger).coerceAtLeast(0.01f))
                        .coerceIn(0f, 1f)
                    val removed = up.date in state.skipped
                    val dowOff = up.date.dayOfWeek in state.skippedDows
                    AlarmRow(
                        up = up,
                        removed = removed || dowOff,
                        dowOff = dowOff,
                        weekName = weekNames[up.date.dayOfWeek.value - 1],
                        weekNames = weekNames,
                        dayFmt = dayFmt,
                        fmt = fmt,
                        progress = local,
                        onRemove = {
                            haptic(android.view.HapticFeedbackConstants.CONFIRM)
                            onSkip(up.date)
                        },
                        onRestore = {
                            haptic(android.view.HapticFeedbackConstants.CONFIRM)
                            if (dowOff) onUnskipDow(up.date.dayOfWeek) else onUnskip(up.date)
                        },
                        onSkipDow = {
                            haptic(android.view.HapticFeedbackConstants.CONFIRM)
                            onSkipDow(up.date.dayOfWeek)
                        },
                    )
                }

                // ── 手动添加
                if (state.manual.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "手动添加",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkGray,
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                    )
                    state.manual.forEach { at ->
                        ManualRow(
                            at = at,
                            fmt = fmt,
                            dayFmt = dayFmt,
                            onRemove = {
                                haptic(android.view.HapticFeedbackConstants.CONFIRM)
                                onRemoveManual(at)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (!adding) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(2.dp))
                        .background(BrandGreenSoft)
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                        ) {
                            haptic(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                            adding = true
                        }
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Add, null,
                        tint = BrandGreen, modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "加一条闹钟",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = BrandGreen,
                    )
                }
            } else {
                AddPanel(
                    onCancel = { adding = false },
                    onConfirm = { at ->
                        haptic(android.view.HapticFeedbackConstants.CONFIRM)
                        onAddManual(at)
                        adding = false
                    },
                )
            }
        }
    }
}

/** 一行自动闹钟。删掉之后显示「已删除 + 还原」。 */
@Composable
private fun AlarmRow(
    up: ClassAlarm.Upcoming,
    removed: Boolean,
    dowOff: Boolean,
    weekName: String,
    weekNames: List<String>,
    dayFmt: DateTimeFormatter,
    fmt: DateTimeFormatter,
    progress: Float,
    onRemove: () -> Unit,
    onRestore: () -> Unit,
    onSkipDow: () -> Unit,
) {
    // 「本来该有」= 预测里有；「已删」= 用户删了。两者都算「这天有安排」。
    val scheduled = up.at != null
    val active = scheduled && !removed

    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = (1f - progress) * 10.dp.toPx()
                alpha = progress
            }
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(52.dp)) {
            Text(
                weekNames[up.date.dayOfWeek.value - 1],
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (active) InkDark else InkGray,
            )
            Text(dayFmt.format(up.date), fontSize = 9.sp, color = InkGray)
        }

        Spacer(Modifier.width(6.dp))

        Column(Modifier.weight(1f)) {
            when {
                active -> {
                    Text(
                        fmt.format(up.at),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = BrandGreen,
                    )
                    Text(
                        up.courseName.ifBlank { "有课" } +
                            " · 第" + (if (up.stage == 1) "1" else "2") + "节",
                        fontSize = 9.sp, color = InkGray, maxLines = 1,
                    )
                }
                removed -> {
                    Text(
                        if (dowOff) "每周$weekName 不设" else "已删除",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkMid,
                    )
                    if (dowOff) {
                        Text(
                            "整列关闭 · 点右侧还原",
                            fontSize = 9.sp, color = InkGray, maxLines = 1,
                        )
                    } else {
                        Text(
                            "以后每周$weekName 也不设",
                            fontSize = 9.sp,
                            color = BrandGreen,
                            maxLines = 1,
                            modifier = Modifier.clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                            ) { onSkipDow() },
                        )
                    }
                }
                else -> {
                    Text(
                        "不设",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkMid,
                    )
                    Text(
                        up.note.ifBlank { "没课" },
                        fontSize = 9.sp, color = InkGray, maxLines = 1,
                    )
                }
            }
        }

        when {
            active -> IconBtn(Icons.Outlined.Delete, "删除", onRemove)
            removed -> IconBtn(Icons.Outlined.Refresh, "还原", onRestore, BrandGreen)
            else -> Spacer(Modifier.width(28.dp))
        }
    }
}

@Composable
private fun IconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit,
    tint: Color = InkGray,
) {
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun ManualRow(
    at: LocalDateTime,
    fmt: DateTimeFormatter,
    dayFmt: DateTimeFormatter,
    onRemove: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(52.dp + 6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                fmt.format(at),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = InkDark,
            )
            Text(dayFmt.format(at), fontSize = 9.sp, color = InkGray)
        }
        IconBtn(Icons.Outlined.Delete, "删除", onRemove)
    }
}

/** 加一条闹钟：选日期偏移 + 时 + 分。确认后立刻上屏。 */
@Composable
private fun AddPanel(
    onCancel: () -> Unit,
    onConfirm: (LocalDateTime) -> Unit,
) {
    var dayOffset by remember { mutableStateOf(0) }
    var hour by remember { mutableStateOf(7) }
    var minute by remember { mutableStateOf(0) }

    val dayLabels = remember { listOf("今天", "明天", "后天", "+3", "+4", "+5", "+6") }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(InkDark.copy(alpha = 0.04f))
            .padding(10.dp),
    ) {
        Text("选哪天", fontSize = 9.sp, color = InkGray)
        Spacer(Modifier.height(5.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            dayLabels.forEachIndexed { i, label ->
                val sel = i == dayOffset
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (sel) BrandGreen else Color.Transparent)
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                        ) { dayOffset = i }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 9.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        color = if (sel) Color.White else InkMid,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("时间  $hour:${"%02d".format(minute)}", fontSize = 9.sp, color = InkGray)
        Spacer(Modifier.height(5.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(5, 6, 7, 8, 9, 10).forEach { h ->
                TimeChip("%02d".format(h), h == hour) { hour = h }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(0, 15, 30, 45).forEach { m ->
                TimeChip("%02d".format(m), m == minute) { minute = m }
            }
        }

        Spacer(Modifier.height(9.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "取消",
                fontSize = 11.sp,
                color = InkMid,
                modifier = Modifier
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) { onCancel() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(BrandGreen)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) {
                        val base = LocalDate.now().plusDays(dayOffset.toLong())
                        onConfirm(LocalDateTime.of(base, LocalTime.of(hour, minute)))
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    "加上",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun TimeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(2.dp))
            .background(if (selected) BrandGreen.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { onClick() }
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) BrandGreen else InkMid,
        )
    }
}
