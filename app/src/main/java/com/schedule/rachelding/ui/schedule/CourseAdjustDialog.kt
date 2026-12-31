package com.schedule.rachelding.ui.schedule

import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.SheetColor
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant

/**
 * 调课 / 停课弹窗。
 *
 * 解决的问题：教务系统只下发「常规课表」，临时调课、老师请假停课都不会同步。
 *
 * 交互原则：**能点就不打字**。周次用步进、星期用 chip、节次用区间 chip，
 * 不再让用户在小输入框里手输数字（之前三个输入框被三等分压缩到几乎点不进）。
 */
@Composable
fun CourseAdjustDialog(
    course: CourseBlock,
    /** 当前周次，作为默认值 */
    currentWeek: Int,
    /** 这门课已存在的调整，用于展示并可撤销 */
    existing: List<CourseAdjustment>,
    onDismiss: () -> Unit,
    onSave: (CourseAdjustment) -> Unit,
    onRemove: (CourseAdjustment) -> Unit,
) {
    val curRule = existing.firstOrNull { it.week == currentWeek }
    var week by remember { mutableStateOf(currentWeek.coerceIn(1, 30)) }
    var isMove by remember { mutableStateOf(curRule?.isMove == true) }
    var targetDay by remember {
        mutableStateOf((curRule?.targetDayOfWeek ?: course.dayOfWeek).coerceIn(1, 7))
    }
    var targetStart by remember {
        mutableStateOf((curRule?.targetStartPeriod ?: course.startPeriod).coerceIn(1, PERIOD_MAX))
    }
    var targetEnd by remember {
        val e = curRule?.targetEndPeriod ?: course.endPeriod
        mutableStateOf(e.coerceIn(targetStart, PERIOD_MAX))
    }
    var targetPlace by remember { mutableStateOf(curRule?.targetPlace ?: "") }
    var note by remember { mutableStateOf(curRule?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    // 用户是否真的动过表单（决定「确认」是否新增一条；只撤销时不该凭空新增）
    var dirty by remember { mutableStateOf(false) }

    /**
     * 本次弹窗里被撤销的规则（草稿）。点「确认」一并提交，点「取消」整屏丢弃。
     */
    var removed by remember { mutableStateOf(setOf<CourseAdjustment>()) }
    val pendingExisting = existing.filterNot { it in removed }

    /** 校验表单，通过就返回要写入的那条规则；不通过返回 null 并留下 error */
    fun build(): CourseAdjustment? {
        if (week !in 1..30) {
            error = "周次要在 1–30 之间"
            return null
        }
        if (isMove) {
            if (targetDay !in 1..7) {
                error = "星期要在 1–7 之间"
                return null
            }
            if (targetStart !in 1..PERIOD_MAX || targetEnd !in 1..PERIOD_MAX || targetStart > targetEnd) {
                error = "节次要合理（1–$PERIOD_MAX，起始不大于结束）"
                return null
            }
            // 调到和原位完全一样且没改地点，等于没调
            if (targetDay == course.dayOfWeek && targetStart == course.startPeriod &&
                targetEnd == course.endPeriod && targetPlace.isBlank()
            ) {
                error = "调课后的时间和原时间一样，换个时间或地点"
                return null
            }
            error = null
            return CourseAdjustment(
                courseKey = course.stableKey,
                courseName = course.name,
                week = week,
                kind = CourseAdjustment.KIND_MOVE,
                targetDayOfWeek = targetDay,
                targetStartPeriod = targetStart,
                targetEndPeriod = targetEnd,
                targetPlace = targetPlace.trim(),
                note = note.trim(),
                createdAt = System.currentTimeMillis(),
            )
        }
        error = null
        return CourseAdjustment(
            courseKey = course.stableKey,
            courseName = course.name,
            week = week,
            kind = CourseAdjustment.KIND_SUSPEND,
            note = note.trim(),
            createdAt = System.currentTimeMillis(),
        )
    }

    // 点节次 chip：
    //   · 点区间外 → 扩大（左扩起点 / 右扩终点）
    //   · 点已标蓝的端点 → 把该端往里收（＝取消那一节）
    //   · 点区间内部 → 收成只剩这一节
    // 始终保持 1 <= start <= end <= PERIOD_MAX
    fun pickPeriod(p: Int) {
        val s = targetStart
        val e = targetEnd
        targetStart = when {
            p < s || s == e -> p          // 左扩 / 单节时重选
            p == s -> (p + 1)             // 点蓝的起点 → 起点右移（取消这一节）
            else -> s
        }
        targetEnd = when {
            p > e -> p                    // 右扩
            p == e && s != e -> (p - 1)   // 点蓝的终点 → 终点左移（取消这一节）
            p in s..e && p != s && p != e -> p // 点区间内部 → 收成这一节
            else -> e
        }
        if (targetEnd < targetStart) targetEnd = targetStart
        if (targetStart > targetEnd) targetStart = targetEnd
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("调课 / 停课", fontSize = CdsType.titleLg, fontWeight = FontWeight.Bold, color = InkDark)
                Spacer(Modifier.width(CdsSpace.sm))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .background(CdsBrand.fill.copy(alpha = 0.12f))
                        .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.hairline),
                ) {
                    Text(
                        "第 $week 周",
                        fontSize = CdsType.caption,
                        fontWeight = FontWeight.SemiBold,
                        color = CdsBrand.ink,
                    )
                }
            }
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(CdsSpace.md),
            ) {
                Text(
                    course.name,
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.SemiBold,
                    color = InkDark,
                )
                Text(
                    "原时间：${DAY_NAMES[course.dayOfWeek - 1]} " +
                        "第 ${course.startPeriod}–${course.endPeriod} 节",
                    fontSize = CdsType.caption,
                    color = InkGray,
                )

                // 已有规则：列出来并允许撤销
                if (existing.isNotEmpty()) {
                    Spacer(Modifier.height(CdsSpace.hairline))
                    Text(
                        "已设的调整",
                        fontSize = CdsType.caption,
                        fontWeight = FontWeight.SemiBold,
                        color = InkMid,
                    )
                    existing.sortedBy { it.week }.forEach { a ->
                        val isRemoved = a in removed
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CdsRadius.panel))
                                .background(com.schedule.rachelding.ui.theme.cds.alpha2)
                                .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "第 ${a.week} 周 · " + if (a.isSuspend) "停课" else "调课" +
                                        if (isRemoved) "（待撤销）" else "",
                                    fontSize = CdsType.bodySm,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isRemoved) InkGray else InkDark,
                                    textDecoration = if (isRemoved) TextDecoration.LineThrough else null,
                                )
                                if (a.isMove) {
                                    Text(
                                        "→ ${DAY_NAMES[a.targetDayOfWeek - 1]} " +
                                            "第 ${a.targetStartPeriod}–${a.targetEndPeriod} 节" +
                                            a.targetPlace.takeIf { it.isNotBlank() }
                                                ?.let { " · $it" }.orEmpty(),
                                        fontSize = CdsType.caption,
                                        color = InkGray,
                                    )
                                }
                                if (a.note.isNotBlank()) {
                                    Text(a.note, fontSize = CdsType.caption, color = InkGray)
                                }
                            }
                            Text(
                                if (isRemoved) "恢复" else "撤销",
                                fontSize = CdsType.caption,
                                color = if (isRemoved) CdsBrand.ink else CdsRole.danger,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(CdsRadius.md))
                                    .clickable {
                                        removed = if (isRemoved) removed - a else removed + a
                                    }
                                    .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                    ToggleChip("停课", selected = !isMove) { isMove = false; dirty = true }
                    ToggleChip("调到别的时间", selected = isMove) { isMove = true; dirty = true }
                }

                // ── 周次：步进，不手输 ──────────────────────────────
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("周次", fontSize = CdsType.bodySm, color = InkGray, modifier = Modifier.width(52.dp))
                    StepButton("−", enabled = week > 1) { week -= 1; dirty = true }
                    Text(
                        "第 $week 周",
                        fontSize = CdsType.body,
                        fontWeight = FontWeight.SemiBold,
                        color = InkDark,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    StepButton("＋", enabled = week < 30) { week += 1; dirty = true }
                }

                if (isMove) {
                    // ── 星期：7 个 chip ─────────────────────────────
                    Text("星期", fontSize = CdsType.caption, color = InkGray)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DAY_SHORT.forEachIndexed { i, label ->
                            MiniChip(
                                label = label,
                                selected = targetDay == i + 1,
                                modifier = Modifier.weight(1f),
                            ) { targetDay = i + 1; dirty = true }
                        }
                    }

                    // ── 节次：区间 chip，点起点 / 点终点 ─────────────
                    Text(
                        "节次：第 $targetStart–$targetEnd 节",
                        fontSize = CdsType.caption,
                        color = InkGray,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (1..7).forEach { p ->
                            MiniChip(
                                label = "$p",
                                selected = p in targetStart..targetEnd,
                                modifier = Modifier.weight(1f),
                            ) { pickPeriod(p); dirty = true }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (8..PERIOD_MAX).forEach { p ->
                            MiniChip(
                                label = "$p",
                                selected = p in targetStart..targetEnd,
                                modifier = Modifier.weight(1f),
                            ) { pickPeriod(p); dirty = true }
                        }
                    }

                    Field("新地点", targetPlace) { targetPlace = it; dirty = true }
                    Text(
                        "新地点留空表示仍用原地点（${course.place.ifBlank { "未填" }}）",
                        fontSize = CdsType.caption,
                        color = InkGray,
                    )
                }

                Field("备注", note) { note = it; dirty = true }

                if (error != null) {
                    Text(error.orEmpty(), fontSize = CdsType.caption, color = CdsRole.danger)
                }


                Text(
                    "周次默认是课表当前显示的那一周；只影响这一周，其它周照常。" +
                        "教务重新同步也不会覆盖。上方的撤销与新增，都在点「确认」后才生效。",
                    fontSize = CdsType.caption,
                    lineHeight = 15.sp,
                    color = InkGray,
                )
            }
        },
        confirmButton = {
            CdsDialogButton(
                text = "确认",
                variant = CdsButtonVariant.Primary,
                onClick = {
                    // 只有真的动过表单才当成“新增”；单纯点撤销/删除，不要凭空多出一条停课
                    //
                    // ★ 例外（实测踩到的坑）：弹窗一打开「停课」本来就是选中态，
                    //   用户不点那个 chip、直接按「确认」时 dirty 仍是 false，
                    //   于是 candidate=null → 直接关窗：一条规则都没写，也没有任何提示，
                    //   表现就是「停课设置了但课表没变化、也没报错」。
                    //   本周还没有任何规则、也没有正在撤销的东西、模式又是停课，
                    //   说明用户就是要停这一周 —— 这种情况把表单当成明确意图提交。
                    val implicitSuspend = !dirty && removed.isEmpty() && !isMove &&
                        pendingExisting.none { it.week == week }
                    val submit = dirty || implicitSuspend
                    val candidate = if (submit) build() else null
                    if (submit && candidate == null) return@CdsDialogButton
                    removed.forEach(onRemove)
                    if (candidate == null) {
                        onDismiss()
                    } else {
                        val unchanged = pendingExisting.any { it.sameContent(candidate) }
                        if (unchanged) onDismiss() else onSave(candidate)
                    }
                },
            )
        },
        dismissButton = {
            CdsDialogButton(text = "取消", onClick = onDismiss)
        },
    )
}

@Composable
private fun ToggleChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(CdsRadius.panel))
            .background(if (selected) CdsBrand.fill.copy(alpha = 0.12f) else com.schedule.rachelding.ui.theme.cds.alpha2)
            .clickable(onClick = onClick)
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
    ) {
        Text(
            text,
            fontSize = CdsType.bodySm,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) CdsBrand.ink else InkMid,
        )
    }
}

/** 小圆角选择 chip：星期 / 节次用 */
@Composable
private fun MiniChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(CdsRadius.md))
            .background(if (selected) CdsBrand.fill.copy(alpha = 0.18f) else com.schedule.rachelding.ui.theme.cds.alpha2)
            .clickable(onClick = onClick)
            .padding(vertical = CdsSpace.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = CdsType.bodySm,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) CdsBrand.ink else InkMid,
        )
    }
}

/** 步进按钮：周次 − ＋ */
@Composable
private fun StepButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .width(48.dp)
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(CdsRadius.md))
            .background(
                if (enabled) CdsBrand.fill.copy(alpha = 0.12f)
                else com.schedule.rachelding.ui.theme.cds.alpha1
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = CdsType.body,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) CdsBrand.ink else InkGray.copy(alpha = 0.4f),
        )
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    keyboard: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = CdsType.bodySm, color = InkGray, modifier = Modifier.width(56.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = CdsType.body),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = InkDark,
                unfocusedTextColor = InkDark,
            ),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
        )
    }
}

private const val PERIOD_MAX = 14
private val DAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val DAY_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")
