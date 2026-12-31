package com.schedule.rachelding.ui.schedule

import com.schedule.rachelding.ui.theme.AccentOnColor

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import com.schedule.rachelding.ui.common.cdsPress
import com.schedule.rachelding.ui.common.cdsTopSpecular
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.schedule.rachelding.data.local.HolidayRepo
import com.schedule.rachelding.ui.common.rememberEmilEnter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import java.time.LocalTime

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.CoursePalette
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.paletteFor
import java.time.LocalDate

private val DAY_CHARS = listOf("一", "二", "三", "四", "五", "六", "日")
private val MONTH_EN = listOf(
    "JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"
)

private val RowHeight = 68.dp

/** 供排课面板把课表滚到当前草稿时段用（网格行高 + 表头高度） */
internal val ScheduleRowHeight = RowHeight
private val LeftColumnWidth = 58.dp
/** 横轴（表头）行高：配合表头文字的显式 lineHeight 收紧，由原 60dp 降到 46dp */
private val HeaderHeight = 46.dp
internal val ScheduleHeaderHeight = HeaderHeight

/** 今日强调（示例图的暖红） */
private val TodayAccent: Color
    get() = if (IsDark) CdsRole.danger else CdsRole.danger

/** 当前时间线：比今日强调再亮一点，压在课程卡上也看得清 */
private val NowLineColor: Color
    get() = if (IsDark) CdsRole.danger else CdsRole.danger

private fun nowMinuteOfDay(): Int {
    val now = LocalTime.now()
    return now.hour * 60 + now.minute
}

/**
 * 当前时刻在网格里的纵向像素位置。
 *
 * 行高是按「节次」等分的，不是按真实分钟等分，所以只能节内插值：
 *   · 落在某一节内 → 该行内按 (now - start) / (end - start) 取比例
 *   · 落在课间     → 吸附到下一节行顶（课间没有独立高度可分）
 *   · 第一节课前 / 最后一节后 → null，整条线不画
 */
private fun nowLineY(
    periodTimes: List<PeriodTime>,
    rowPx: Float,
    nowMinutes: Int,
): Float? {
    if (periodTimes.isEmpty() || rowPx <= 0f) return null
    val dayStart = periodTimes.first().let { it.startHour * 60 + it.startMinute }
    val dayEnd = periodTimes.last().let { it.endHour * 60 + it.endMinute }
    if (nowMinutes < dayStart || nowMinutes > dayEnd) return null

    periodTimes.forEachIndexed { index, pt ->
        val start = pt.startHour * 60 + pt.startMinute
        val end = pt.endHour * 60 + pt.endMinute
        if (nowMinutes in start..end) {
            val frac = (nowMinutes - start).toFloat() / (end - start).coerceAtLeast(1)
            return index * rowPx + frac * rowPx
        }
        val next = periodTimes.getOrNull(index + 1) ?: return@forEachIndexed
        val nextStart = next.startHour * 60 + next.startMinute
        if (nowMinutes > end && nowMinutes < nextStart) {
            return (index + 1) * rowPx
        }
    }
    return null
}

internal data class CardPosition(val course: CourseBlock, val top: Float, val bottom: Float,
                             val lane: Int = 0, val lanes: Int = 1)

/** 考试与时间线共用行内比例。冲突组并排展示，不覆盖原课程。 */
internal fun cardPositions(courses: List<CourseBlock>, periods: List<PeriodTime>): List<CardPosition> {
    if (courses.none { it.exam != null }) return courses.map {
        CardPosition(it, (it.startPeriod - 1).toFloat(), it.endPeriod.toFloat())
    }
    val cards = courses.map { c ->
        val first = (c.startPeriod - 1).toFloat()
        val last = c.endPeriod.toFloat()
        val exam = c.exam
        if (exam == null) CardPosition(c, first, last) else {
            val start = nowLineY(periods, 1f, exam.start)?.coerceIn(first, last) ?: first
            val end = nowLineY(periods, 1f, exam.end)?.coerceIn(first, last) ?: last
            // 很短或完全位于课间的考试也要留出可点击的面积。
            val top = minOf(start, last - 0.65f)
            CardPosition(c, top, maxOf(top + 0.65f, end))
        }
    }.sortedBy { it.top }
    val result = mutableListOf<CardPosition>()
    val group = mutableListOf<CardPosition>()
    val ends = mutableListOf<Float>()
    fun flush() {
        group.forEach { result += it.copy(lanes = ends.size) }
        group.clear()
        ends.clear()
    }
    for (card in cards) {
        if (ends.all { it <= card.top }) flush()
        val free = ends.indexOfFirst { it <= card.top }
        val lane = if (free < 0) ends.size else free
        if (free < 0) ends.add(card.bottom) else ends[lane] = card.bottom
        group.add(card.copy(lane = lane))
    }
    flush()
    return result
}

/**
 * 当前时间线：只画在「今天」那一列里的横线 + 左端圆点。
 *
 * 列宽要跟 Row 里的布局对齐：左边 58dp 时间列，然后每天一条 1dp 竖线
 * + 一个 weight(1f) 的日列。所以第 index 天的起点是
 *   left + index * (colW + 1dp) + 1dp
 *
 * 单独抽成一个 composable，是为了让「每 20 秒更新一次现在几点」
 * 只重组这一条线，不带着整张网格一起重算。
 */
@Composable
private fun NowTimeLine(
    periodTimes: List<PeriodTime>,
    rowPx: Float,
    todayDay: Int,
    firstDay: Int,
    dayCount: Int,
    /** 只有「本周」这一页才画；好友课表翻到别的周时不画 */
    showNowLine: Boolean = true,
) {
    if (!showNowLine) return
    // todayDay 为 0（today == null）或落在隐藏的周末 → 不画
    if (todayDay <= 0) return
    if (todayDay < firstDay || todayDay >= firstDay + dayCount) return

    val nowMinutes by produceState(initialValue = nowMinuteOfDay()) {
        while (true) {
            value = nowMinuteOfDay()
            delay(20_000)
        }
    }
    val lineY = nowLineY(periodTimes, rowPx, nowMinutes) ?: return

    val density = LocalDensity.current
    val leftPx = with(density) { LeftColumnWidth.toPx() }
    val divPx = with(density) { 1.dp.toPx() }
    val dotPulse = if (CdsReduceMotion.enabled) {
        val t = rememberInfiniteTransition(label = "schedule-now-dot")
        val p by t.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "now-dot-p",
        )
        p
    } else 1f

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(12.dp)
            .offset { IntOffset(0, (lineY - 6.dp.toPx()).roundToInt()) },
    ) {
        val days = dayCount.coerceAtLeast(1)
        val colW = ((size.width - leftPx - days * divPx) / days).coerceAtLeast(1f)
        val index = (todayDay - firstDay).coerceIn(0, days - 1)
        val x0 = leftPx + index * (colW + divPx) + divPx
        val x1 = x0 + colW
        val cy = size.height / 2f

        drawLine(
            color = NowLineColor.copy(alpha = 0.25f),
            start = Offset(x0, cy),
            end = Offset(x1, cy),
            strokeWidth = 3.2.dp.toPx(),
        )
        drawLine(
            color = NowLineColor,
            start = Offset(x0, cy),
            end = Offset(x1, cy),
            strokeWidth = 1.4.dp.toPx(),
        )
        drawCircle(
            color = NowLineColor.copy(alpha = 0.26f * dotPulse),
            radius = 5.6.dp.toPx(),
            center = Offset(x0, cy),
        )
        drawCircle(
            color = NowLineColor,
            radius = 3.2.dp.toPx(),
            center = Offset(x0, cy),
        )
    }
}

/** 透明网格底 + 主题化网格线（照抄 youwu：不铺白底板，直接落在主题背景上） */
private val GridBg: Color
    get() = Color.Transparent
private val GridLine: Color
    get() = if (IsDark || com.schedule.rachelding.ui.theme.EffectiveSkyTopIsDark) Color(0x28FFFFFF) else Color(0x1E141416)

/**
 * 二维网格（对照参考图）：
 * - 交叉角：月份（数字 + 英文缩写），强调色
 * - 横轴：单字星期 + 日期 + 圆点；周六/周日使用强调色；今日为“今” + 暖红点
 * - 纵轴：无底色，大节次号 + 紧凑起止时间
 * - 白色网格底 + 浅灰网格线；课程为马卡龙色块，教师/教室沉底浅色遮罩内居中
 */
@Composable
fun ScheduleGrid(
    weekCourses: List<CourseBlock>,
    weekStart: LocalDate,
    today: LocalDate?,
    periodTimes: List<PeriodTime>,
    paletteMap: Map<String, CoursePalette> = emptyMap(),
    showWeekend: Boolean = true,
    draft: GridDraft? = null,
    onCourseClick: (CourseBlock) -> Unit,
    /** 长按课程：弹出「查看详情 / 删除」二级菜单。默认空实现保持向下兼容。 */
    onCourseLongClick: (CourseBlock) -> Unit = {},
    /**
     * 被停课 / 被调走的课程：stableKey 映射到占位说明。
     *
     * 这些格子**仍然画出来**，只是换成灰色占位样式：
     *   · 停课 → 「已停课」
     *   · 调走 → 「已调至周四 第3-4节」
     * 这样用户能看见、能点进去撤销，而不是课凭空消失、以为数据丢了。
     */
    placeholderNotes: Map<String, String> = emptyMap(),
    /** 是否画「现在」这条红线：只有正在看本周时才该出现 */
    showNowLine: Boolean = true,
    /** 是否在表头标注法定节假日 */
    holidayMark: Boolean = true,
    /** 是否标注调休补班日（可单独关掉） */
    holidayRestMark: Boolean = true,
    /** 被单独取消标注的日期（yyyy-MM-dd） */
    hiddenHolidays: Set<String> = emptySet(),
    /** 是否画横轴（日期表头）；课表页把表头钉在滚动区外，这里就不重复画 */
    showHeader: Boolean = true,
    /** 拖动调课：非空时网格进入「拖到目标格」模式 */
    dragCourse: CourseBlock? = null,
    /** 拖动松手：目标周几 + 起始节 */
    onDragDrop: (day: Int, start: Int) -> Unit = { _, _ -> },
    /** 取消拖动 */
    onCancelDrag: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // 只由设置决定：勾选“显示周六 / 周日”就恒显示 7 列（即使当周末没课），
    // 避免列数随周次忽宽忽窄、也避免开关看起来“失灵”。
    val shownDays = if (showWeekend) 1..7 else 1..5
    // 至少 12 行：就算后面没课，格子也一路铺到屏幕底，不会悬空
    val maxPeriod = maxOf(12, weekCourses.maxOfOrNull { it.endPeriod } ?: 12)
    val narrow = shownDays.last > 5
    val headerBg = Color.Transparent
    val weekendColor = BrandGreen

    Column(modifier) {
        if (showHeader) {
            ScheduleGridHeader(
                weekStart = weekStart,
                today = today,
                showWeekend = showWeekend,
                holidayMark = holidayMark,
                holidayRestMark = holidayRestMark,
                hiddenHolidays = hiddenHolidays,
            )
        }

        // ---- 主体：时间轴（无底色）+ 白色网格 ----
        Box(
            Modifier
                .fillMaxWidth()
                .height(RowHeight * maxPeriod)
        ) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .width(LeftColumnWidth)
                        .fillMaxHeight()
                ) {
                    for (p in 1..maxPeriod) {
                        val pt = periodTimes.getOrNull(p - 1)
                        Box(
                            Modifier.fillMaxWidth().height(RowHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                // 节次号：主信息
                                Text(
                                    "$p",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = InkDark,
                                )
                                Spacer(Modifier.height(CdsSpace.hairline))
                                // 上课 / 下课时间紧凑排列
                                Text(
                                    pt?.startText() ?: " ",
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    color = InkMid,
                                )
                                Text(
                                    pt?.endText() ?: " ",
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    color = InkGray,
                                )
                            }
                        }
                    }
                }

                // 只画横向分隔线（0.5dp，youwu 同款），不画竖向线、不铺白底
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .drawBehind {
                            val strokeW = 0.5.dp.toPx()
                            val rowH = RowHeight.toPx()
                            for (i in 1..maxPeriod) {
                                val y = i * rowH - strokeW * 0.5f
                                drawLine(
                                    color = GridLine,
                                    start = Offset(0f, y),
                                    end = Offset(size.width, y),
                                    strokeWidth = strokeW,
                                )
                            }
                        }
                ) {
                shownDays.forEach { day ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        // 课程卡：位置与高度严格由节次决定
                        val dayCards = weekCourses.filter { it.dayOfWeek == day }
                        val positions = remember(dayCards, periodTimes) { cardPositions(dayCards, periodTimes) }
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            positions.forEach { pos ->
                                val cellWidth = maxWidth / pos.lanes
                                CourseCard(
                                    course = pos.course,
                                    narrow = narrow || pos.lanes > 1,
                                    paletteMap = paletteMap,
                                    modifier = Modifier
                                        .offset(x = cellWidth * pos.lane, y = RowHeight * pos.top + 2.5.dp)
                                        .width(cellWidth)
                                        .height(RowHeight * (pos.bottom - pos.top) - 5.dp)
                                        .padding(horizontal = 2.5.dp),
                                    onClick = { onCourseClick(pos.course) },
                                    onLongClick = { onCourseLongClick(pos.course) },
                                    placeholderNote = placeholderNotes[pos.course.stableKey],
                                )
                            }
                        }

                        draft?.slots?.forEachIndexed { index, slot ->
                            if (slot.day != day) return@forEachIndexed
                            val top = ((slot.start - 1) * RowHeight.value).dp + 3.dp
                            val cardHeight =
                                ((slot.end - slot.start + 1) * RowHeight.value).dp - 6.dp
                            GhostCard(
                                title = draft.label.ifBlank { "新建课程" },
                                place = draft.place,
                                day = slot.day,
                                start = slot.start,
                                end = slot.end,
                                conflict = index in draft.conflictIndexes,
                                active = index == draft.activeIndex,
                                narrow = narrow,
                                modifier = Modifier
                                    .offset(y = top)
                                    .height(cardHeight)
                                    .padding(horizontal = CdsSpace.hairline),
                            )
                        }
                    }
                }
                }
            }

            // ── 当前时间线 ──────────────────────────────────────────
            // 只画在「今天」那一列里，不是整行——整行横穿会把别的日子也划一道。
            NowTimeLine(
                periodTimes = periodTimes,
                rowPx = with(LocalDensity.current) { RowHeight.toPx() },
                todayDay = today?.dayOfWeek?.value ?: 0,
                firstDay = shownDays.first,
                dayCount = shownDays.count(),
                showNowLine = showNowLine,
            )

            // 手势层：整个网格一块画布，按坐标换算成「周几 + 第几节」
            if (draft != null) {
                val density = LocalDensity.current
                val leftPx = with(density) { LeftColumnWidth.toPx() }
                val rowPx = with(density) { RowHeight.toPx() }
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(draft, rowPx, leftPx) {
                            fun hit(pos: Offset): Pair<Int, Int>? {
                                val x = pos.x - leftPx
                                if (x < 0f) return null
                                val colW = size.width - leftPx
                                if (colW <= 0f) return null
                                val day = (x / (colW / shownDays.count())).toInt() + 1
                                val period = (pos.y / rowPx).toInt() + 1
                                return day.coerceIn(shownDays.first, shownDays.last) to
                                    period.coerceIn(1, maxPeriod)
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val at = hit(down.position) ?: return@awaitEachGesture
                                // 命中的是不是已有草稿块？靠几何判断，不额外铺热区
                                val y = down.position.y
                                val draftHit = draft.slots.indexOfFirst { s ->
                                    s.day == at.first &&
                                        y >= ((s.start - 1) * rowPx) && y < (s.end * rowPx)
                                }
                                val mode = when {
                                    draftHit < 0 -> ArrangeDragMode.NEW
                                    y - (draft.slots[draftHit].start - 1) * rowPx < rowPx * 0.45f ->
                                        ArrangeDragMode.TOP
                                    (draft.slots[draftHit].end * rowPx) - y < rowPx * 0.45f ->
                                        ArrangeDragMode.BOTTOM
                                    else -> ArrangeDragMode.MOVE
                                }
                                draft.onGesture(
                                    GridGesture.Down(
                                        at.first,
                                        at.second,
                                        draftHit.takeIf { it >= 0 },
                                        mode,
                                    )
                                )
                                var moved = false
                                drag(down.id) { change ->
                                    change.consume()
                                    hit(change.position)?.let {
                                        moved = true
                                        draft.onGesture(GridGesture.Drag(it.first, it.second))
                                    }
                                }
                                if (!moved) {
                                    // 只是点了一下空白格：按一下的范围当两节连堂
                                    draft.onGesture(
                                        GridGesture.Drag(at.first, (at.second + 1).coerceAtMost(maxPeriod))
                                    )
                                }
                                draft.onGesture(GridGesture.Up)
                            }
                        }
                )
            }
            // 拖动调课：被拖课程按“目标格”吸附预览（尺寸=格子、严格对齐），松手落下
            if (draft == null && dragCourse != null) {
                val density = LocalDensity.current
                val leftPx = with(density) { LeftColumnWidth.toPx() }
                val rowPx = with(density) { RowHeight.toPx() }
                val dayCount = shownDays.count()
                val duration = (dragCourse.endPeriod - dragCourse.startPeriod).coerceAtLeast(0)
                val divDp = 1.dp
                var finger by remember(dragCourse) { mutableStateOf<Offset?>(null) }
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(dragCourse, leftPx, rowPx, dayCount) {
                            fun hit(pos: Offset): Pair<Int, Int>? {
                                val x = pos.x - leftPx
                                if (x < 0f) return null
                                val daysArea = size.width - leftPx
                                if (daysArea <= 0f) return null
                                // 每列之间有一条 1dp 竖线，列宽要扣掉这些线
                                val divPx = 1.dp.toPx()
                                val colPx = ((daysArea - divPx * dayCount) / dayCount).coerceAtLeast(1f)
                                val idx = ((x - divPx) / (divPx + colPx)).toInt().coerceIn(0, dayCount - 1)
                                val day = shownDays.first + idx
                                val period = (pos.y / rowPx).toInt() + 1
                                return day.coerceIn(shownDays.first, shownDays.last) to
                                    period.coerceIn(1, maxPeriod)
                            }
                            var last: Pair<Int, Int>? = null
                            var moved = false
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                finger = down.position
                                last = hit(down.position)
                                moved = false
                                drag(down.id) { change ->
                                    change.consume()
                                    moved = true
                                    finger = change.position
                                    hit(change.position)?.let { last = it }
                                }
                                if (moved) last?.let { onDragDrop(it.first, it.second) }
                                last = null
                                finger = null
                            }
                        },
                    contentAlignment = Alignment.TopStart,
                ) {
                    val f = finger
                    val hover = f?.let { pos ->
                        val x = pos.x - leftPx
                        if (x < 0f) null else {
                            val daysArea = with(density) { maxWidth.toPx() } - leftPx
                            if (daysArea <= 0f) null else {
                                val divPx = with(density) { 1.dp.toPx() }
                                val colPx = ((daysArea - divPx * dayCount) / dayCount).coerceAtLeast(1f)
                                val idx = ((x - divPx) / (divPx + colPx)).toInt().coerceIn(0, dayCount - 1)
                                shownDays.first + idx to
                                    ((pos.y / rowPx).toInt() + 1).coerceIn(1, maxPeriod)
                            }
                        }
                    }
                    if (hover != null) {
                        val hd = hover.first
                        val hp = hover.second
                        // 预览用真实课程卡：宽度=一列（扣掉竖线），高度=课程节数，偏移和正常卡片一致 → 与课表对齐
                        val colDp = (maxWidth - LeftColumnWidth - divDp * dayCount) / dayCount
                        val xDp = LeftColumnWidth + divDp + (divDp + colDp) * (hd - shownDays.first) + 1.dp
                        val yDp = RowHeight * (hp - 1) + 2.5.dp
                        CourseCard(
                            course = dragCourse,
                            narrow = narrow,
                            paletteMap = paletteMap,
                            modifier = Modifier
                                .offset(x = xDp, y = yDp)
                                .width(colDp - 2.dp)
                                .height(RowHeight * (duration + 1) - 5.dp)
                                .graphicsLayer { alpha = 0.9f },
                            onClick = {},
                            onLongClick = {},
                            placeholderNote = null,
                        )
                    }
                    Row(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(BrandGreen.copy(alpha = 0.92f))
                            .clickable { onCancelDrag() }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("拖到目标格松手调课 · 点此取消", fontSize = 12.sp, color = AccentOnColor)
                    }
                }
            }
        }
    }
}

/** 排课草稿卡：半透明底 + 虚线感描边，与真课程明显区分；撞课转红 */
@Composable
private fun GhostCard(
    title: String,
    place: String,
    day: Int,
    start: Int,
    end: Int,
    conflict: Boolean,
    active: Boolean,
    narrow: Boolean,
    modifier: Modifier = Modifier,
) {
    val base = if (conflict) com.schedule.rachelding.ui.theme.TintDanger else BrandGreen
    val ink = if (conflict) com.schedule.rachelding.ui.theme.cds.CdsRole.danger else com.schedule.rachelding.ui.theme.cds.CdsBrand.ink
    Column(
        modifier
            .fillMaxWidth()
            .alpha(if (active) 0.96f else 0.80f)
            // 与课程卡同圆角：10dp（CDS panel）。原来 6dp，比正常课程卡小一圈，
            // 在画布模式下新建的课会显得"不是一个系统的"。
            .clip(RoundedCornerShape(CdsRadius.courseCell))
            .background(base.copy(alpha = if (conflict) 0.92f else 0.14f))
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = ink.copy(alpha = if (active) 0.95f else 0.45f),
                shape = RoundedCornerShape(CdsRadius.courseCell),
            )
            .padding(horizontal = CdsSpace.hairline, vertical = CdsSpace.hairline),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (conflict) "⚠ 撞课" else title,
            fontSize = if (narrow) 9.sp else 10.5.sp,
            lineHeight = if (narrow) 11.sp else 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            "周${DAY_CHARS[(day - 1).coerceIn(0, 6)]} $start-${end}节",
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = ink.copy(alpha = 0.85f),
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        if (place.isNotBlank()) {
            Text(
                place,
                fontSize = 9.sp,
                lineHeight = 10.sp,
                color = ink.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.sm))
                    .background(Color.White.copy(alpha = 0.55f))
                    .padding(horizontal = CdsSpace.hairline, vertical = CdsSpace.hairline),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 课表小卡（照抄 youwu 的 CourseCard）：
 *   圆角 11dp · 外框 0.7dp（浅色白 65% / 深色用课程色 28%）· 内边距 横 4dp 竖 5dp
 *   课名 12sp SemiBold 居中（最多 2 行），底部教室 10.5sp Medium、教师 10sp
 *   卡高 = 节数 × RowHeight − 5dp，左右各留 2.5dp 缝（由调用处决定）
 */
@Composable
private fun CourseCard(
    course: CourseBlock,
    narrow: Boolean,
    paletteMap: Map<String, CoursePalette>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    /** 非空表示这是「已停课 / 已调走」的占位格：换成灰底、写说明 */
    placeholderNote: String? = null,
) {
    val pal = paletteMap[course.name] ?: paletteFor(course.name)
    val isPh = placeholderNote != null
    val shape = RoundedCornerShape(11.dp)
    val rimColor = when {
        isPh -> com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline
        IsDark -> pal.bar.copy(alpha = 0.28f)
        else -> Color.White.copy(alpha = 0.65f)
    }
    val rimWidth = 0.7.dp

    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxSize()
                .cdsPress(
                    pressedScale = 0.965f,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
                .clip(shape)
                .background(if (isPh) CdsPalette.scheduleCourseCardBgGray else pal.container)
                .then(if (!isPh) Modifier.cdsTopSpecular(alphaOverride = if (IsDark) 0.14f else 0.45f) else Modifier)
                .border(rimWidth, rimColor, shape),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 课程名（顶部居中）；一次性调课右上角标「调」
                Box(Modifier.fillMaxWidth()) {
                    Text(
                        course.name,
                        fontSize = if (narrow) 10.5.sp else 12.sp,
                        lineHeight = if (narrow) 12.5.sp else 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isPh) InkGray else pal.title,
                        maxLines = if (narrow) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (course.isOneOff && !isPh) {
                        Text(
                            "调",
                            fontSize = if (narrow) 7.sp else 8.sp,
                            lineHeight = if (narrow) 8.sp else 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = pal.title,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(RoundedCornerShape(CdsRadius.xs))
                                .background(pal.title.copy(alpha = 0.18f))
                                .padding(horizontal = CdsSpace.hairline),
                        )
                    }
                }
                Spacer(Modifier.weight(1f).heightIn(min = 2.dp))
                // 占位格：写「已停课 / 已调至…」
                if (isPh) {
                    Text(
                        placeholderNote.orEmpty(),
                        fontSize = if (narrow) 8.sp else 9.sp,
                        lineHeight = if (narrow) 10.sp else 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkMid,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    // 考试：写考试时间；普通课：教室（上面）、教师（下面）
                    if (course.exam != null) {
                        Text(
                            course.exam.time.replace("–", "–\n"),
                            fontSize = if (narrow) 9.sp else 10.sp,
                            lineHeight = if (narrow) 10.sp else 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = pal.body,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (course.place.isNotBlank()) {
                        Text(
                            course.place,
                            fontSize = if (narrow) 9.5.sp else 10.5.sp,
                            lineHeight = if (narrow) 11.sp else 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = pal.body,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (course.exam == null && course.teacher.isNotBlank()) {
                        Text(
                            course.teacher,
                            fontSize = if (narrow) 9.sp else 10.sp,
                            lineHeight = if (narrow) 10.5.sp else 11.5.sp,
                            color = pal.body.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 课表横轴：月份 + 单字星期 + 日期 + 今日/节假日标记。
 *
 * 从 [ScheduleGrid] 里拆出来，课表页可以把它钉在滚动区上方，纵向滚动时表头不动。
 */
@Composable
internal fun ScheduleGridHeader(
    weekStart: LocalDate,
    today: LocalDate?,
    showWeekend: Boolean,
    holidayMark: Boolean = true,
    holidayRestMark: Boolean = true,
    hiddenHolidays: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
) {
    val shownDays = if (showWeekend) 1..7 else 1..5
    val headerBg = Color.Transparent
    val weekendColor = BrandGreen
    // ── 节假日：先同步读本地缓存（毫秒级，不闪），再后台补一次网络
    // ★ 一周可能跨年：12/28 那一周的周五已经是次年 1/1，
    //   只按 weekStart.year 取会漏掉元旦，所以两年都取。
    val hctx = LocalContext.current
    val holidayYears = remember(weekStart) {
        val a = weekStart.year
        val b = weekStart.plusDays(6).year
        if (a == b) listOf(a) else listOf(a, b)
    }
    var holidays by remember(weekStart) {
        mutableStateOf(holidayYears.flatMap { HolidayRepo.cached(hctx, it).orEmpty() })
    }
    LaunchedEffect(weekStart) {
        val fresh = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            holidayYears.flatMap { HolidayRepo.load(hctx, it) }
        }
        if (fresh.isNotEmpty()) holidays = fresh
    }
    val holidayMap = remember(holidays) { holidays.associateBy { it.date } }
    // ---- 横轴：交叉角月份（强调色）+ 单字星期 + 日期 + 圆点 ----
    Row(
        Modifier
            .fillMaxWidth()
            .height(HeaderHeight)
            .background(headerBg)
    ) {
        Box(
            Modifier
                .width(LeftColumnWidth)
                .fillMaxHeight(),
            // 月份始终居中于两轴交点
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${weekStart.monthValue}",
                    fontSize = 20.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = BrandGreen,
                )
                Text(
                    MONTH_EN[weekStart.monthValue - 1],
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    letterSpacing = 1.sp,
                    color = BrandGreen.copy(alpha = 0.65f),
                )
            }
        }
        shownDays.forEach { day ->
            val date = weekStart.plusDays((day - 1).toLong())
            val isToday = today != null && today == date
            val isWeekend = day >= 6
            val dateKey = date.toString()
            // 总开关关掉 / 这一天被单独取消，都不画标记
            val hol = if (dateKey in hiddenHolidays) null else {
                holidayMap[dateKey]?.takeIf { it.off && holidayMark || !it.off && holidayRestMark }
            }
            val holidayInk = when {
                hol == null -> null
                hol.off -> com.schedule.rachelding.ui.theme.cds.CdsRole.danger   // 法定放假：正红
                else -> com.schedule.rachelding.ui.theme.cds.CdsRole.warning      // 调休上班：琥珀
            }
            val dayColor = when {
                isToday -> TodayAccent
                isWeekend -> weekendColor
                else -> InkMid
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (isToday) "今" else DAY_CHARS[day - 1],
                        // 横轴字号：14.3sp 调小 20% → 11.44sp
                        fontSize = 11.44.sp,
                        lineHeight = 13.sp,
                        fontWeight = if (isToday || isWeekend) FontWeight.SemiBold else FontWeight.Medium,
                        color = dayColor,
                    )
                    Text(
                        "${date.dayOfMonth}",
                        // 横轴字号：10.4sp 调小 20% → 8.32sp
                        fontSize = 8.32.sp,
                        lineHeight = 10.sp,
                        color = when {
                            isToday -> TodayAccent
                            holidayInk != null -> holidayInk
                            isWeekend -> weekendColor.copy(alpha = 0.75f)
                            else -> InkGray
                        },
                        fontWeight = if (holidayInk != null) FontWeight.Bold else FontWeight.Normal,
                    )
                    Spacer(Modifier.height(CdsSpace.hairline))
                    if (hol != null && holidayInk != null) {
                        // 节假日小胶囊：法定写节日名前两个字，调休写「班」
                        val enter = rememberEmilEnter(day, key = hol.date)
                        Box(
                            Modifier
                                .graphicsLayer {
                                    alpha = enter
                                    val sc = 0.86f + 0.14f * enter
                                    scaleX = sc
                                    scaleY = sc
                                }
                                .clip(RoundedCornerShape(CdsRadius.xs))
                                .background(holidayInk)
                                .padding(horizontal = CdsSpace.hairline),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (hol.off) hol.name.take(2) else "班",
                                fontSize = 6.5.sp,
                                lineHeight = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    } else {
                        Box(
                            Modifier
                                .size(3.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isToday -> TodayAccent
                                        else -> InkGray.copy(alpha = 0.35f)
                                    }
                                )
                        )
                    }
                }
            }
        }
    }


}
