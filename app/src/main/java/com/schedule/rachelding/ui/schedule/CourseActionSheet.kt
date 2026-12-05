package com.schedule.rachelding.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.paletteFor
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.common.AppAlertDialog

/**
 * 长按课程弹出的二级菜单。
 *
 * 为什么单独做一个而不是直接弹 AlertDialog：
 *  ① 长按是"想对这个格子做点什么"的入口，先给一眼课程信息（课程名/时间/地点），
 *     用户才敢按下删除 —— 直接弹"确定删除吗"会让人不知道自己删的是哪一门；
 *  ② 底部弹出贴合这个 App 一贯的 BottomSheet 语言，比 Dialog 更轻；
 *  ③ 删除是不可逆操作，所以删除走二次确认（[DeleteConfirmDialog]）。
 *
 * @param deletable 这门课是否可以删除。教务同步下来的课删不掉（下次同步会回来），
 *                  只有本地手动添加的自定义课程才允许删。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseActionSheet(
    course: CourseBlock,
    deletable: Boolean,
    onDismiss: () -> Unit,
    onViewDetail: () -> Unit,
    onDelete: () -> Unit,
    /** 调课 / 停课：临时调整某一次课，只影响指定那一周 */
    onAdjust: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmDelete by remember { mutableStateOf(false) }
    val pal = paletteFor(course.name)
    val cardBg = if (IsDark) Color(0xFF1E1E22) else Color.White

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (IsDark) Color(0xFF16161A) else Color(0xFFF7F7F9),
    ) {
        SyncSystemBarIcons()
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            // ── 课程概要：删之前先让人看清是谁
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(pal.dot)
                )
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        course.name.ifBlank { "未命名课程" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                        maxLines = 2,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        buildString {
                            append("周${"一二三四五六日".getOrElse(course.dayOfWeek - 1) { '?' }}")
                            append(" · 第${course.startPeriod}")
                            if (course.endPeriod != course.startPeriod) append("-${course.endPeriod}")
                            append(" 节")
                            if (course.weeksText.isNotBlank()) append(" · ${course.weeksText}")
                            else if (course.weeks.isNotEmpty()) {
                                append(" · ${course.weeks.size}周")
                            }
                        },
                        fontSize = 12.sp,
                        color = InkMid,
                    )
                    if (course.place.isNotBlank() || course.teacher.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            listOf(course.place, course.teacher)
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            fontSize = 12.sp,
                            color = InkGray,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ── 操作项
            ActionRow(
                text = "查看课程详情",
                icon = { Icon(Icons.Outlined.EditNote, null, tint = InkDark, modifier = Modifier.size(18.dp)) },
                bg = cardBg,
            ) { onViewDetail() }

            Spacer(Modifier.height(8.dp))

            // 调课 / 停课：长按课表格子就能直接改，不用先进详情页再找入口。
            // 这是「对着某个格子想改它」最自然的路径 —— 长按就是要动这个格子。
            ActionRow(
                text = "调课 / 停课",
                icon = {
                    Icon(
                        Icons.Outlined.EventBusy, null,
                        tint = InkDark, modifier = Modifier.size(18.dp),
                    )
                },
                bg = cardBg,
            ) { onAdjust() }

            Spacer(Modifier.height(8.dp))

            if (deletable) {
                ActionRow(
                    text = "删除这门课程",
                    icon = {
                        Icon(
                            Icons.Outlined.DeleteOutline, null,
                            tint = com.schedule.rachelding.ui.theme.cds.CdsRole.danger, modifier = Modifier.size(18.dp),
                        )
                    },
                    bg = if (IsDark) Color(0xFF2A1A1A) else com.schedule.rachelding.ui.theme.TintDangerSoft,
                    textColor = com.schedule.rachelding.ui.theme.cds.CdsRole.danger,
                    // 删除不可逆，先弹确认
                ) { confirmDelete = true }
            } else {
                // 教务同步的课不能删：说清楚原因，而不是把入口藏起来让人反复找
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cardBg)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    Text(
                        "这门课来自教务同步，删除后下次同步仍会出现；如需隐藏，可在「我的 → 隐藏课程」里处理。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = InkGray,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                Text("取消", color = InkMid, fontSize = 13.sp)
            }
        }
    }

    if (confirmDelete) {
        AppAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这门课程？", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "「${course.name}」将从课表中移除，此操作无法撤销。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) {
                    Text("删除", color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("取消", color = InkMid)
                }
            },
        )
    }
}

@Composable
private fun ActionRow(
    text: String,
    icon: @Composable () -> Unit,
    bg: Color,
    textColor: Color = InkDark,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        icon()
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = textColor)
    }
}
