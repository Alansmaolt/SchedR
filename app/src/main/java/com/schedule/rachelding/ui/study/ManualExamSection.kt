package com.schedule.rachelding.ui.study

import com.schedule.rachelding.ui.theme.AccentOnColor

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.data.model.examMinutes
import com.schedule.rachelding.data.model.examPeriods
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.data.model.ManualExam
import com.schedule.rachelding.ui.common.GlassDialog
import com.schedule.rachelding.ui.common.GlassDialogButton
import com.schedule.rachelding.ui.theme.cds.*
import com.schedule.rachelding.ui.theme.paletteFor
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val dateLabel = DateTimeFormatter.ofPattern("M月d日 E", Locale.CHINA)
private val fullDate = DateTimeFormatter.ofPattern("yyyy年M月d日 E", Locale.CHINA)

@Composable
private fun ExamSummary(exam: ManualExam, onEdit: () -> Unit) {
    val tag = exam.date.format(if (exam.date.year == LocalDate.now().year) dateLabel else fullDate)
    // 课程色（与课表 / 今日页同一套）：深色下是暗彩色底 + 亮彩色字，不再是灰底一片
    val pal = paletteFor(exam.course)
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(CdsRadius.lg)).background(pal.container)) {
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(pal.title),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("$tag  ·  ${exam.time}", color = pal.title, fontSize = CdsType.caption, fontWeight = FontWeight.Medium)
                Text(exam.course, color = CdsText.primary, fontWeight = FontWeight.SemiBold)
                if (exam.location.isNotEmpty()) Text(exam.location, color = CdsText.secondary, fontSize = CdsType.bodySm)
            }
            TextButton(onClick = onEdit) { Text("编辑", color = pal.title, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
internal fun ManualExamSection(exams: List<ManualExam>, periods: List<PeriodTime>,
                               differentSchedule: Boolean, onChange: suspend (ManualExam, Boolean) -> Unit) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var pastVisible by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now().toEpochDay()
    val ordered = exams.sortedWith(compareBy(ManualExam::day, ManualExam::start))
    val (past, upcoming) = ordered.partition { it.day < today }
    StudyCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CardSectionTitle(CdsIcons.School, "我的考试")
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { editing = "" }) { Text("＋ 添加考试", color = CdsBrand.onSoft) }
        }
        if (differentSchedule || upcoming.isEmpty()) Text(
            if (differentSchedule) "考试保存在本校。课表切换到本校后，才会同步到课表和首页日程。"
            else "添加后会显示在当周课表和考试当天的首页日程。",
            fontSize = CdsType.bodySm, color = CdsText.secondary)
        for (exam in upcoming + if (pastVisible) past.asReversed() else emptyList()) {
            Spacer(Modifier.height(8.dp))
            ExamSummary(exam) { editing = exam.id }
        }
        if (past.isNotEmpty()) TextButton(onClick = { pastVisible = !pastVisible }) {
            Text(if (pastVisible) "收起往期考试" else "查看往期考试（${past.size}）")
        }
    }
    editing?.let { id ->
        val current = exams.find { it.id == id }
        if (id.isEmpty() || current != null) key(id) {
            ExamEditor(current, periods, onChange) { editing = null }
        }
    }
}

@Composable
private fun ExamEditor(initial: ManualExam?, periods: List<PeriodTime>, onChange: suspend (ManualExam, Boolean) -> Unit, close: () -> Unit) {
    val defaults = if (periods.isEmpty()) 480 to 565 else periods.examMinutes(1..minOf(2, periods.size))
    var picker by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var course by rememberSaveable { mutableStateOf(initial?.course.orEmpty()) }
    var day by rememberSaveable { mutableLongStateOf(initial?.day ?: LocalDate.now().toEpochDay()) }
    var start by rememberSaveable { mutableIntStateOf(initial?.start ?: defaults.first) }
    var end by rememberSaveable { mutableIntStateOf(initial?.end ?: defaults.second) }
    var place by rememberSaveable { mutableStateOf(initial?.place.orEmpty()) }
    var seat by rememberSaveable { mutableStateOf(initial?.seat.orEmpty()) }
    var removing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(day)
    val span = examPeriods(start, end, periods)
    if (picker.isNotEmpty()) {
        val dismiss = { picker = "" }
        when (picker) {
            "date" -> ExamDatePicker(date, dismiss) { day = it.toEpochDay() }
            "period" -> ExamPeriodPicker(periods, span, dismiss) {
                val times = periods.examMinutes(it)
                start = times.first
                end = times.second
            }
            "start" -> ExamTimePicker("开始时间", start, dismiss) { start = it }
            "end" -> ExamTimePicker("结束时间", end, dismiss) { end = it }
        }
        return
    }
    fun save() {
        if (busy) return
        val change = if (removing) requireNotNull(initial) else ManualExam(
            initial?.id ?: UUID.randomUUID().toString(), course.trim(), day, start, end, place.trim(), seat.trim())
        busy = true
        scope.launch {
            try {
                onChange(change, removing)
                close()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally { busy = false }
        }
    }
    GlassDialog(
        onDismissRequest = { if (!busy) close() },
        title = if (removing) "删除考试？" else if (initial == null) "添加考试" else "编辑考试",
        description = if (removing) "「${initial?.course}」也会从课表和首页日程移除。"
            else "保存在本机，刷新教务数据不会覆盖这场考试。",
        actions = {
            GlassDialogButton("取消", { if (removing) removing = false else close() }, Modifier.weight(1f), enabled = !busy)
            GlassDialogButton(if (removing) "确认删除" else "保存", ::save, Modifier.weight(1f), primary = true,
                enabled = !busy && (removing || (course.isNotBlank() && end > start)), loading = busy)
        },
    ) {
        if (!removing) {
            CdsField(course, { course = it.take(80) }, "考试名称（必填）", Modifier.fillMaxWidth())
            GlassDialogButton(date.format(fullDate), { picker = "date" }, Modifier.fillMaxWidth())
            if (periods.isNotEmpty()) {
                val label = if (span.first == span.last) "第${span.first}节" else "第${span.first}–${span.last}节"
                GlassDialogButton("选择节次   ·   $label", { picker = "period" }, Modifier.fillMaxWidth())
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("按节次填入作息时间，可单独调整到分钟。", color = CdsText.secondary, fontSize = CdsType.caption)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassDialogButton("开始 ${clockText(start)}", { picker = "start" }, Modifier.weight(1f))
                    GlassDialogButton("结束 ${clockText(end)}", { picker = "end" }, Modifier.weight(1f))
                }
            }
            if (end <= start) Text("结束时间须晚于同一天的开始时间", color = CdsRole.danger)
            CdsField(place, { place = it.take(80) }, "考场（选填）", Modifier.fillMaxWidth())
            CdsField(seat, { seat = it.take(24) }, "座位号（选填）", Modifier.fillMaxWidth())
            if (initial != null) TextButton(onClick = { removing = true }, enabled = !busy) {
                Text("删除考试", color = CdsRole.danger)
            }
        }
        if (failed) Text("写入失败，请检查存储空间后重试", color = CdsRole.danger)
    }
}

private fun clockText(minutes: Int) = LocalTime.ofSecondOfDay(minutes * 60L).toString()

@Composable
private fun PickerPanel(title: String, summary: String, dismiss: () -> Unit, confirm: () -> Unit,
                        content: @Composable ColumnScope.() -> Unit) {
    GlassDialog(onDismissRequest = dismiss, title = title, description = summary, actions = {
        GlassDialogButton("取消", dismiss, Modifier.weight(1f))
        GlassDialogButton("确定", { confirm(); dismiss() }, Modifier.weight(1f), primary = true)
    }, content = content)
}

@Composable
private fun PickerTile(label: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(CdsRadius.lg))
        .background(if (chosen) CdsBrand.fill else Color.Transparent)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = if (chosen) AccentOnColor else CdsText.primary, fontSize = CdsType.body,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun ExamDatePicker(initial: LocalDate, dismiss: () -> Unit, select: (LocalDate) -> Unit) {
    var chosen by rememberSaveable { mutableLongStateOf(initial.toEpochDay()) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val month = initial.withDayOfMonth(1).plusMonths(offset.toLong())
    val leading = month.dayOfWeek.value - 1
    PickerPanel("考试日期", LocalDate.ofEpochDay(chosen).format(fullDate), dismiss, { select(LocalDate.ofEpochDay(chosen)) }) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ offset-- }) { Text("上月", color = CdsBrand.onSoft) }
                Text("${month.year}年${month.monthValue}月", color = CdsText.primary, fontWeight = FontWeight.SemiBold)
                TextButton({ offset++ }) { Text("下月", color = CdsBrand.onSoft) }
            }
            Row { for (ch in "一二三四五六日") Box(Modifier.weight(1f).height(32.dp), Alignment.Center) {
                Text(ch.toString(), color = CdsText.secondary, fontSize = CdsType.caption)
            } }
            repeat((leading + month.lengthOfMonth() + 6) / 7) { week ->
                Row {
                    repeat(7) { col ->
                        val d = week * 7 + col - leading + 1
                        val tile = Modifier.weight(1f).height(40.dp)
                        if (d !in 1..month.lengthOfMonth()) Spacer(tile) else {
                            val epoch = month.withDayOfMonth(d).toEpochDay()
                            PickerTile(d.toString(), epoch == chosen, tile) { chosen = epoch }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamPeriodPicker(periods: List<PeriodTime>, initial: IntRange, dismiss: () -> Unit, select: (IntRange) -> Unit) {
    var first by rememberSaveable { mutableIntStateOf(initial.first) }
    var last by rememberSaveable { mutableIntStateOf(initial.last) }
    val (start, end) = periods.examMinutes(first..last)
    PickerPanel("选择节次", "${clockText(start)} – ${clockText(end)}  ·  使用当前作息表", dismiss, { select(first..last) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PickerList("开始节次", periods.size, first - 1, Modifier.weight(1f), { "第${it + 1}节" }) {
                first = it + 1
                last = maxOf(first, last)
            }
            PickerList("结束节次", periods.size, last - 1, Modifier.weight(1f), { "第${it + 1}节" }) {
                last = it + 1
                first = minOf(first, last)
            }
        }
    }
}

@Composable
private fun ExamTimePicker(title: String, initial: Int, dismiss: () -> Unit, select: (Int) -> Unit) {
    var hour by rememberSaveable { mutableIntStateOf(initial / 60) }
    var minute by rememberSaveable { mutableIntStateOf(initial % 60) }
    val format = { i: Int -> i.toString().padStart(2, '0') }
    PickerPanel(title, clockText(hour * 60 + minute), dismiss, { select(hour * 60 + minute) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PickerList("时", 24, hour, Modifier.weight(1f), format) { hour = it }
            PickerList("分", 60, minute, Modifier.weight(1f), format) { minute = it }
        }
    }
}

@Composable
private fun PickerList(title: String, count: Int, value: Int, modifier: Modifier, label: (Int) -> String, select: (Int) -> Unit) {
    val scroll = rememberLazyListState((value - 2).coerceAtLeast(0))
    LaunchedEffect(value) {
        if (scroll.layoutInfo.visibleItemsInfo.none { it.index == value }) scroll.scrollToItem((value - 2).coerceAtLeast(0))
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = CdsText.secondary, fontSize = CdsType.caption)
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.height(220.dp).clip(RoundedCornerShape(CdsRadius.lg)).background(CdsBrand.soft), state = scroll) {
            items(count) { i -> PickerTile(label(i), i == value, Modifier.fillMaxWidth().height(44.dp)) { select(i) } }
        }
    }
}
