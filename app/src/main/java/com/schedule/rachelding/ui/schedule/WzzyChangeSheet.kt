package com.schedule.rachelding.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.WzzyRepository
import com.schedule.rachelding.ui.glass.liquidPress
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.SageBg

private val RedAccent = com.schedule.rachelding.ui.theme.cds.CdsRole.danger

/**
 * 课程页右上角的「调课」胶囊。
 *
 * 只在金智（梧州）后端出现。有未过期的调课时，数字用红底白字，
 * 没有就是普通灰字——不让它长期顶着一个红点制造焦虑。
 */
@Composable
fun WzzyChangeChip(count: Int, loading: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(CardWhite)
            .liquidPress(pressedScale = 0.985f) { onClick() }
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            "调课",
            fontSize = 11.sp,
            color = if (count > 0) InkDark else InkGray,
            fontWeight = if (count > 0) FontWeight.Medium else FontWeight.Normal,
        )
        when {
            loading -> CircularProgressIndicator(
                Modifier.size(10.dp), strokeWidth = 1.5.dp, color = InkGray,
            )
            count > 0 -> {
                // ★ 数字要在圆里真的居中。
                //
                //   原来 17dp 圆 + 10sp/默认行高：字盒比圆矮一截，
                //   而字形在行盒里天然偏下（ascent 比 descent 高），
                //   于是视觉上整体沉下去约 1dp，红点看着「数字没坐正」。
                //   修法：行高压到与字号相等（10sp/10sp），行盒不再留空，
                //   再按字位微提 0.5dp 抵掉字形自身的不对称。
                val label = when {
                    count > 99 -> "99+"
                    else -> "$count"
                }
                val box = when {
                    label.length >= 3 -> 21.dp
                    label.length == 2 -> 19.dp
                    else -> 17.dp
                }
                val fs = when {
                    label.length >= 3 -> 8.5.sp
                    label.length == 2 -> 9.5.sp
                    else -> 10.5.sp
                }
                Box(
                    Modifier
                        .size(box)
                        .clip(CircleShape)
                        .background(RedAccent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = fs,
                        lineHeight = fs,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.offset(y = (-0.5).dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WzzyChangeSheet(
    changes: List<WzzyRepository.LessonChange>,
    currentWeek: Int,
    readIds: Set<String>,
    onRead: (String) -> Unit,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sorted = changes.sortedByDescending { it.week }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SageBg,  // ModalBottomSheet 要 Color，appBackground() 是 Brush
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "调课通知",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .liquidPress(pressedScale = 0.985f) { onRefresh() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid, modifier = Modifier.size(17.dp)) }
        }

        if (sorted.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center,
            ) { Text("这学期还没有调课通知", fontSize = 13.sp, color = InkGray) }
            return@ModalBottomSheet
        }

        LazyColumn(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(sorted, key = { it.key }) { c ->
                ChangeRow(
                    c = c,
                    currentWeek = currentWeek,
                    read = c.key in readIds,
                    onMarkRead = { onRead(c.key) },
                )
            }
            item { Spacer(Modifier.height(26.dp)) }
        }
    }
}

@Composable
private fun ChangeRow(
    c: WzzyRepository.LessonChange,
    currentWeek: Int,
    read: Boolean,
    /** 只有点「已读」胶囊才调用；点卡片本身不算读 */
    onMarkRead: () -> Unit,
) {
    val (tag, tagColor) = when (c.kind) {
        "停课" -> "停课" to Color(0xFFD8402F)
        "补课" -> "补课" to com.schedule.rachelding.ui.theme.cds.CdsBrand.ink
        else -> "调课" to Color(0xFFC8811B)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (read) 0.55f else 1f }
            .clip(RoundedCornerShape(16.dp))
            .background(CardWhite)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(tagColor.copy(alpha = 0.12f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(tag, fontSize = 10.sp, color = tagColor, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.size(8.dp))
            Text(
                c.course,
                fontSize = 15.sp,
                color = InkDark,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            val w = c.week
            if (w > 0) {
                Text(
                    when {
                        w == currentWeek -> "本周"
                        w == currentWeek + 1 -> "下周"
                        w > currentWeek -> "${w}周"
                        else -> "${w}周 已过"
                    },
                    fontSize = 11.sp,
                    color = if (w >= currentWeek) InkMid else InkGray,
                )
            }
        }

        Spacer(Modifier.height(9.dp))
        // 变化：调前 → 调后，只写有值的一侧
        val before = listOf(c.weekBefore.takeIf { it.isNotBlank() }?.let { "${it}周" },
            c.periodBefore.takeIf { it.isNotBlank() }).filterNotNull().joinToString(" ")
        val after = listOf(c.weekAfter.takeIf { it.isNotBlank() }?.let { "${it}周" },
            c.periodAfter.takeIf { it.isNotBlank() }).filterNotNull().joinToString(" ")
        val place = listOf(c.roomBefore, c.roomAfter).filter { it.isNotBlank() }.distinct()
            .joinToString(" → ")

        if (before.isNotBlank() || after.isNotBlank()) {
            Text(
                if (after.isBlank()) before else if (before.isBlank()) after else "$before → $after",
                fontSize = 13.sp,
                color = InkDark,
            )
            Spacer(Modifier.height(4.dp))
        }
        val sub = listOfNotNull(
            place.ifBlank { null },
            c.teacher.ifBlank { null },
            c.reason.ifBlank { null },
        ).joinToString(" · ")
        if (sub.isNotBlank()) {
            Text(sub, fontSize = 11.sp, color = InkGray, lineHeight = 16.sp)
        }
        if (c.noticeAt.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "通知时间 ${c.noticeAt}",
                    fontSize = 10.sp,
                    color = InkGray,
                    modifier = Modifier.weight(1f),
                )
                // ★ 已读是「整理」动作，和课程页其它整理按钮一样用描边小胶囊，
                //   与学习通通知中心那颗「已读」保持同一形状、同一字号、同一按压档。
                if (!read) ReadChipButton(onClick = onMarkRead)
            }
        } else if (!read) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ReadChipButton(onClick = onMarkRead)
            }
        }
    }
}

/**
 * 「已读」小胶囊。
 *
 * 样式逐项对齐学习通通知中心的 NoticeChipButton：
 * 50% 圆角、卡片底、1dp 发丝描边、11sp/15sp、不换行、水平 10dp 垂直 4dp、
 * 按压 0.94。两处形状一致，用户不会觉得是两套东西。
 */
@Composable
private fun ReadChipButton(onClick: () -> Unit) {
    Text(
        "已读",
        color = InkMid,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CardWhite)
            .border(1.dp, Hairline, RoundedCornerShape(50))
            .liquidPress(pressedScale = 0.94f, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
