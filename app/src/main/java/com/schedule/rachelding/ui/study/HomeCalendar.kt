package com.schedule.rachelding.ui.study

import com.schedule.rachelding.ui.theme.AccentOnColor

import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.cdsTopHighlight
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsCard
import com.schedule.rachelding.ui.theme.cds.CdsChip
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.appBackground
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton

/**
 * 「回家」日历。
 *
 * 交互：
 *   1. 打开默认停在**本月**，左右滑看上下月，右上角「回到本月」
 *   2. **单击**某天 → 底部展开当日详情卡，可在卡里直接改「可接 / 不可接 / 恢复自动」
 *   3. **长按**某天 → 仍弹状态选择框（老路保留）
 *   4. 顶部摘要卡：下次能接 + 本月可接天数；底部统计卡：图例 + 本月统计
 */
@Composable
internal fun HomeCalendarScreen(
    today: LocalDate = LocalDate.now(),
    store: PickOverrideStore? = null,
    haptic: () -> Unit = {},
) {
    val range = 24
    val base = remember(today) { YearMonth.from(today) }
    val pagerState = rememberPagerState(initialPage = range) { range * 2 + 1 }
    val scope = rememberCoroutineScope()

    var overrides by remember { mutableStateOf<PickOverrideMap>(emptyMap()) }
    /** 长按选中的日期，非空时显示弹窗 */
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    /** 单击选中的日期，非空时底部展开详情卡 */
    var selected by remember { mutableStateOf<LocalDate?>(null) }

    LaunchedEffect(store) {
        overrides = store?.load() ?: emptyMap()
    }
    LaunchedEffect(pagerState.currentPage) {
        selected = null
    }

    fun setOverride(date: LocalDate, value: PickOverride?) {
        val next = overrides.toMutableMap()
        if (value == null) next.remove(date) else next[date] = value
        overrides = next
        store?.save(next)
    }

    fun canPickOn(date: LocalDate): Boolean = when (overrides[date]) {
        PickOverride.ForcePick -> true
        PickOverride.ForceNoPick -> false
        null -> ShiftCycle.canPickUp(date)
    }

    val shown = base.plusMonths((pagerState.currentPage - range).toLong())
    val monthDays = shown.lengthOfMonth()
    val monthPick = (1..monthDays).count { canPickOn(shown.atDay(it)) }
    val monthManual = (1..monthDays).count { overrides[shown.atDay(it)] != null }
    val nextPick = generateSequence(today) { it.plusDays(1) }.take(366).firstOrNull { canPickOn(it) }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ── ① 摘要卡：下次能接 + 本月可接
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CdsRadius.lg))
                .background(CdsBrand.soft)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("下次能接", color = CdsBrand.onSoft, fontSize = CdsType.caption)
                if (nextPick != null) {
                    val d = ChronoUnit.DAYS.between(today, nextPick)
                    val tail = when (d) {
                        0L -> " · 今天"
                        1L -> " · 明天"
                        else -> " · $d 天后"
                    }
                    Text(
                        "${nextPick.monthValue} 月 ${nextPick.dayOfMonth} 日 ${weekName(nextPick)}$tail",
                        color = CdsText.primary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = CdsType.body,
                    )
                } else {
                    Text(
                        "近一年没有可接送的日子",
                        color = CdsText.primary,
                        fontSize = CdsType.bodySm,
                    )
                }
            }
            Spacer(Modifier.width(CdsSpace.md))
            Column(horizontalAlignment = Alignment.End) {
                Text("本月可接", color = CdsBrand.onSoft, fontSize = CdsType.caption)
                Text(
                    "$monthPick 天",
                    color = CdsBrand.onSoft,
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(CdsSpace.md))

        // ── 年月 + 回到本月
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${shown.year} 年 ${shown.monthValue} 月",
                fontSize = CdsType.display,
                fontWeight = FontWeight.Bold,
                color = InkDark,
            )
            Spacer(Modifier.weight(1f))

            if (shown != base) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(CdsRadius.panel))
                        .background(BrandGreen)
                        .clickable {
                            haptic()
                            scope.launch { pagerState.animateScrollToPage(range) }
                        }
                        .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                ) {
                    Text(
                        "回到本月",
                        fontSize = CdsType.bodySm,
                        fontWeight = FontWeight.Medium,
                        color = AccentOnColor,
                    )
                }
            }
        }

        Spacer(Modifier.height(CdsSpace.xs))
        Text(
            "点日期看详情 · 长按直接改",
            fontSize = CdsType.caption,
            color = InkGray,
        )

        Spacer(Modifier.height(CdsSpace.md))

        // ── 星期表头
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { w ->
                Text(
                    w,
                    modifier = Modifier.weight(1f),
                    fontSize = CdsType.caption,
                    color = InkGray,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Spacer(Modifier.height(CdsSpace.xs))

        // ── ② 月历卡片（白色卡片容器 + 更宽松的行高）
        CdsCard(
            modifier = Modifier.fillMaxWidth(),
            padding = 8.dp,
            radius = CdsRadius.xxl,
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
                pageSpacing = 12.dp,
            ) { page ->
                val ym = base.plusMonths((page - range).toLong())
                MonthGrid(
                    ym = ym,
                    today = today,
                    overrides = overrides,
                    selected = selected,
                    onSelect = { d ->
                        haptic()
                        selected = if (selected == d) null else d
                    },
                    onLongPress = { d ->
                        haptic()
                        editing = d
                    },
                )
            }
        }

        // ── ③ 选中日详情卡（单击触发）
        selected?.let { date ->
            Spacer(Modifier.height(CdsSpace.md))
            DayDetailCard(
                date = date,
                today = today,
                canPick = canPickOn(date),
                override = overrides[date],
                onPick = { v ->
                    haptic()
                    setOverride(date, v)
                },
            )
        }

        Spacer(Modifier.height(CdsSpace.md))

        // ── ④ 底部统计卡：图例 + 本月统计
        CdsCard(
            modifier = Modifier.fillMaxWidth(),
            padding = 14.dp,
            radius = CdsRadius.lg,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LegendDot(BrandGreen, "可接送")
                Spacer(Modifier.size(12.dp))
                LegendDot(InkGray.copy(alpha = 0.5f), "上班")
                Spacer(Modifier.size(12.dp))
                LegendDot(CdsPalette.sharedFriendMenuDialToneRed, "手动改过")
            }
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                "本月可接 $monthPick 天 · 手动改过 $monthManual 天",
                fontSize = CdsType.caption,
                color = InkGray,
            )
        }

        Spacer(Modifier.height(CdsSpace.sm))
    }

    editing?.let { date ->
        DayOverrideDialog(
            date = date,
            current = overrides[date],
            autoCanPick = ShiftCycle.canPickUp(date),
            onDismiss = { editing = null },
            onPick = { v ->
                setOverride(date, v)
                editing = null
            },
        )
    }
}

private val weekNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private fun weekName(date: LocalDate): String = weekNames[date.dayOfWeek.value - 1]

/** 班次说明：详情卡里的一句话 */
private fun shiftDetail(kind: ShiftKind): String = when (kind) {
    ShiftKind.WHITE -> "08:00–20:00 在岗"
    ShiftKind.NIGHT -> "20:00 上班，白天在家"
    ShiftKind.REST -> "休息日"
}

/** 单击选中某天后的详情卡：状态 + 三个直接切换按钮 */
@Composable
private fun DayDetailCard(
    date: LocalDate,
    today: LocalDate,
    canPick: Boolean,
    override: PickOverride?,
    onPick: (PickOverride?) -> Unit,
) {
    val diff = ChronoUnit.DAYS.between(today, date)
    val tail = when {
        diff == 0L -> " · 今天"
        diff == 1L -> " · 明天"
        diff > 1L -> " · $diff 天后"
        else -> " · 已过"
    }
    val kind = ShiftCycle.kindOf(date)
    CdsCard(
        modifier = Modifier.fillMaxWidth(),
        padding = 14.dp,
        radius = CdsRadius.lg,
    ) {
        Text(
            "${date.monthValue} 月 ${date.dayOfMonth} 日 ${weekName(date)}$tail",
            color = CdsText.primary,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(CdsSpace.hairline))
        Text(
            "${kind.label}（${shiftDetail(kind)}） · " +
                (if (canPick) "可接送" else "不能接送") +
                (if (override != null) " · 手动改过" else " · 自动排班"),
            color = CdsText.secondary,
            fontSize = CdsType.caption,
        )
        Spacer(Modifier.height(CdsSpace.sm))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CdsChip(
                "可接送",
                selected = override == PickOverride.ForcePick,
                onClick = { onPick(PickOverride.ForcePick) },
                modifier = Modifier.weight(1f),
            )
            CdsChip(
                "不能接送",
                selected = override == PickOverride.ForceNoPick,
                onClick = { onPick(PickOverride.ForceNoPick) },
                modifier = Modifier.weight(1f),
            )
            CdsChip(
                "恢复自动",
                selected = override == null,
                onClick = { onPick(null) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.size(5.dp))
        Text(label, fontSize = CdsType.caption, color = InkGray)
    }
}

/** 单月网格。按周一到周日排 7 列，第一天前用空格补齐；固定 6 行，翻月不跳高。 */
@Composable
private fun MonthGrid(
    ym: YearMonth,
    today: LocalDate,
    overrides: PickOverrideMap,
    selected: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    onLongPress: (LocalDate) -> Unit,
) {
    val first = ym.atDay(1)
    val leading = (first.dayOfWeek.value - 1 + 7) % 7
    val days = ym.lengthOfMonth()
    val rows = maxOf((leading + days + 6) / 7, 6)

    Column(Modifier.fillMaxWidth()) {
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val cellIndex = r * 7 + c
                    val dayNum = cellIndex - leading + 1
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(0.78f)
                            .padding(CdsSpace.hairline),
                    ) {
                        if (dayNum in 1..days) {
                            val date = ym.atDay(dayNum)
                            DayCell(
                                date = date,
                                isToday = date == today,
                                override = overrides[date],
                                selected = selected == date,
                                onSelect = { onSelect(date) },
                                onLongPress = { onLongPress(date) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 单个日期格。
 *
 * 底色分层：可接送 = 淡绿，上班 = 浅灰，选中 = 深一档绿，今天 = 绿色描边。
 * 数字是主角，班次短名在下方，绿勾钉右下角；手动改过的日期右上角加小红点。
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DayCell(
    date: LocalDate,
    isToday: Boolean,
    override: PickOverride?,
    selected: Boolean,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
) {
    val kind = ShiftCycle.kindOf(date)
    val canPick = when (override) {
        PickOverride.ForcePick -> true
        PickOverride.ForceNoPick -> false
        null -> ShiftCycle.canPickUp(date)
    }
    val shape = RoundedCornerShape(CdsRadius.panel)
    val bg = when {
        selected -> BrandGreen.copy(alpha = 0.24f)
        canPick -> BrandGreen.copy(alpha = 0.10f)
        else -> InkDark.copy(alpha = 0.05f)
    }

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.78f)
            .clip(shape)
            .background(bg)
            .then(if (isToday) Modifier.border(1.dp, BrandGreen, shape) else Modifier)
            // 单击看详情，长按直接改
            .combinedClickable(
                onClick = onSelect,
                onLongClick = onLongPress,
            ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = CdsSpace.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "${date.dayOfMonth}",
                fontSize = CdsType.title,
                fontWeight = if (isToday || selected) FontWeight.Bold else FontWeight.Normal,
                color = if (isToday) BrandGreen else InkDark,
            )
            Spacer(Modifier.height(CdsSpace.hairline))
            Text(
                kind.short,
                fontSize = CdsType.caption,
                lineHeight = 12.sp,
                color = when (kind) {
                    ShiftKind.NIGHT -> CdsPalette.studyDayCellFgBlue
                    ShiftKind.REST -> BrandGreen.copy(alpha = 0.85f)
                    ShiftKind.WHITE -> InkGray.copy(alpha = 0.8f)
                },
            )
        }

        // 手动改过：右上角小红点
        if (override != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = CdsSpace.xs, top = CdsSpace.xs)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(CdsPalette.studyErrorBannerBgRed)
            )
        }

        // 可接送：右下角小绿勾
        if (canPick) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = CdsSpace.xs, bottom = CdsSpace.hairline)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(BrandGreen),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    CdsIcons.Check,
                    contentDescription = "家长可接送",
                    tint = AccentOnColor,
                    modifier = Modifier.size(7.dp),
                )
            }
        }
    }
}

/**
 * 长按后的状态选择。
 *
 * 三选一，第三项是「恢复自动」：
 * 手动改过之后必须能退回自动推算，否则一旦点错就永久错。
 */
@Composable
private fun DayOverrideDialog(
    date: LocalDate,
    current: PickOverride?,
    autoCanPick: Boolean,
    onDismiss: () -> Unit,
    onPick: (PickOverride?) -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${date.monthValue} 月 ${date.dayOfMonth} 日") },
        text = {
            Column {
                Text(
                    "自动排班是「${ShiftCycle.kindOf(date).label}」，" +
                        if (autoCanPick) "可接送" else "不能接送",
                    fontSize = CdsType.caption,
                    color = InkGray,
                )

                Spacer(Modifier.height(CdsSpace.lg))

                OptionRow(
                    label = "可以接送",
                    selected = current == PickOverride.ForcePick,
                    onClick = { onPick(PickOverride.ForcePick) },
                )
                Spacer(Modifier.height(CdsSpace.sm))
                OptionRow(
                    label = "不能接送",
                    selected = current == PickOverride.ForceNoPick,
                    onClick = { onPick(PickOverride.ForceNoPick) },
                )
                Spacer(Modifier.height(CdsSpace.sm))
                OptionRow(
                    label = "恢复自动",
                    selected = current == null,
                    onClick = { onPick(null) },
                )
            }
        },
        confirmButton = { CdsDialogButton("关闭", onClick = onDismiss) },
    )
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(
                if (selected) BrandGreen.copy(alpha = 0.10f) else InkDark.copy(alpha = 0.04f)
            )
            .clickable { onClick() }
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            fontSize = CdsType.body,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) BrandGreen else InkDark,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                CdsIcons.Check,
                contentDescription = null,
                tint = BrandGreen,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}


/**
 * 「回家」日历的全屏页（从首页「常用应用」进入）。
 *
 * 原来直接把 [HomeCalendarScreen] 当覆盖层用，它自己没有背景/状态栏留白/返回栏，
 * 于是今日页整页透出来和日历叠在一起（2.1.107 真机反馈）。
 * 这里补上：不透明画布背景 + 状态栏/导航栏留白 + 返回栏，内容整体居中。
 */
@Composable
internal fun HomeCalendarPage(
    today: LocalDate = LocalDate.now(),
    store: PickOverrideStore? = null,
    haptic: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // 顶部返回栏
        Row(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .clickable {
                        haptic()
                        onClose()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    CdsIcons.AutoMirroredArrowBack,
                    contentDescription = "返回",
                    tint = InkDark,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                "回家日历",
                fontSize = CdsType.titleLg,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
            )
        }

        // 内容整体居中（水平 + 垂直）
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = 56.dp, bottom = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            HomeCalendarScreen(today = today, store = store, haptic = haptic)
        }
    }
}
