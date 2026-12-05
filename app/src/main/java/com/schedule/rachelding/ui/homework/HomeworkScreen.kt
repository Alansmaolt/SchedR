package com.schedule.rachelding.ui.homework

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.data.xuexitong.homework.HomeworkError
import com.schedule.rachelding.data.xuexitong.homework.HomeworkItem
import com.schedule.rachelding.data.xuexitong.homework.HomeworkSummary
import com.schedule.rachelding.ui.glass.liquidPress
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType
import kotlinx.coroutines.delay

/**
 * 作业页。
 *
 * 结构：sticky 汇总条 → 按课程分组的条目 → 底部留白。
 *
 * 它不复制口袋那套蓝色视觉，只借它的信息层级：
 * 课程分组、状态胶囊、倒计时、顶部汇总。颜色全部走 [CdsRole] / [CdsText]。
 */
@Composable
fun HomeworkScreen(
    state: HomeworkUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenItem: (HomeworkItem) -> Unit,
    onConsumeFocus: () -> Unit,
    /** 长按刷新：清掉 9010 / 403 的本地冷却并立即重试。 */
    onClearCooling: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    var highlightKey by remember { mutableStateOf<String?>(null) }

    // 定位：从通知/顶部卡带进来的 key，滚动到它并高亮两秒
    LaunchedEffect(state.focusKey, state.items.size) {
        val key = state.focusKey ?: return@LaunchedEffect
        if (state.items.isEmpty()) return@LaunchedEffect
        val index = state.items.indexOfFirst { it.key == key || it.workId == key }
        if (index >= 0) {
            listState.animateScrollToItem(index)
            highlightKey = state.items[index].key
            delay(2000)
            highlightKey = null
        }
        onConsumeFocus()
    }

    Column(Modifier.fillMaxSize().background(CdsSurface.s0)) {
        HomeworkTopBar(
            title = "作业",
            subtitle = if (state.snapshot.fromCache && state.snapshot.fetchedAt > 0L) {
                "缓存 · 下拉刷新"
            } else {
                ""
            },
            onBack = onBack,
            onRefresh = onRefresh,
            refreshing = state.refreshing,
            onClearCooling = onClearCooling,
        )

        when (state.phase) {
            HomeworkUiState.Phase.LOADING -> LoadingState()
            HomeworkUiState.Phase.EMPTY -> EmptyStateBlock(
                title = "没有作业",
                subtitle = "学习通里的作业、测验会汇总到这里",
            )
            HomeworkUiState.Phase.ERROR -> ErrorStateBlock(
                message = state.snapshot.message.ifBlank { "刷新失败" },
                detail = state.snapshot.detail,
                kind = state.snapshot.error,
                onRetry = onRefresh,
            )
            HomeworkUiState.Phase.OFFLINE -> ErrorStateBlock(
                message = "网络不通",
                detail = "检查连接后下拉刷新",
                kind = HomeworkError.OFFLINE,
                onRetry = onRefresh,
            )
            HomeworkUiState.Phase.READY -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = CdsSpace.xxl),
                ) {
                    item(key = "summary") {
                        HomeworkSummaryBar(state.snapshot.summary)
                    }
                    // 部分成功：列表照常显示，顶部留一条提示
                    if (state.snapshot.error != HomeworkError.NONE &&
                        state.snapshot.message.isNotBlank()
                    ) {
                        item(key = "warn") {
                            InlineBanner(
                                text = state.snapshot.message,
                                detail = state.snapshot.detail,
                            )
                        }
                    }
                    // 点开作业失败的原因（不显示的话，用户只会觉得「点不开」）
                    state.message?.let { msg ->
                        item(key = "msg") {
                            InlineBanner(
                                text = msg,
                                detail = if (state.detailLoading) "正在打开…" else "",
                            )
                        }
                    }
                    val grouped = state.items.groupBy { it.courseName.ifBlank { "未分组" } }
                    grouped.forEach { (course, rows) ->
                        item(key = "head-$course") {
                            CourseHeader(course = course, count = rows.size)
                        }
                        items(rows, key = { it.key }) { item ->
                            HomeworkRow(
                                item = item,
                                highlighted = highlightKey == item.key,
                                onClick = { onOpenItem(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeworkTopBar(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    onClearCooling: () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "‹",
            color = CdsText.primary,
            fontSize = CdsType.display,
            modifier = Modifier
                .size(48.dp)
                .clip(CdsRadius.shapePill)
                .liquidPress(pressedScale = 0.94f, onClick = onBack)
                .padding(start = CdsSpace.sm),
        )
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = CdsText.primary,
                fontSize = CdsType.titleLg,
                fontWeight = FontWeight.SemiBold,
            )
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = CdsText.muted, fontSize = CdsType.caption)
            }
        }
        // 单击刷新；长按清掉风控冷却（9010 停了 1 小时时用这个立即重试）
        Text(
            if (refreshing) "刷新中…" else "刷新",
            color = if (refreshing) CdsText.muted else CdsRole.info,
            fontSize = CdsType.label,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(CdsRadius.shapePill)
                .liquidPress(
                    enabled = !refreshing,
                    pressedScale = 0.94f,
                    onLongClick = onClearCooling,
                    onClick = onRefresh,
                )
                .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
        )
    }
}

/** 顶部汇总条。口径和口袋一致：未交 / 今天 / 已交 / 已截止 / 最近剩余。 */
@Composable
private fun HomeworkSummaryBar(summary: HomeworkSummary) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = CdsSpace.lg)
            .clip(CdsRadius.shapeXxl)
            .background(CdsSurface.s2)
            .padding(CdsSpace.lg),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SummaryCell("未交", summary.todoCount.toString(), CdsRole.danger, Modifier.weight(1f))
            SummaryCell("今天", summary.todayCount.toString(), CdsRole.warning, Modifier.weight(1f))
            SummaryCell("已交", summary.doneCount.toString(), CdsRole.success, Modifier.weight(1f))
            SummaryCell("已截止", summary.expiredCount.toString(), CdsText.muted, Modifier.weight(1f))
        }
        val nearest = summary.nearestText()
        if (nearest.isNotBlank()) {
            Spacer(Modifier.height(CdsSpace.sm))
            Text(
                listOf(nearest, "${summary.courseCount} 门课程").joinToString(" · "),
                color = CdsText.secondary,
                fontSize = CdsType.bodySm,
            )
        }
    }
}

@Composable
private fun SummaryCell(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = CdsSpace.xs)) {
        Text(value, color = color, fontSize = CdsType.titleLg, fontWeight = FontWeight.SemiBold)
        Text(label, color = CdsText.muted, fontSize = CdsType.caption)
    }
}

@Composable
private fun CourseHeader(course: String, count: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = CdsSpace.lg, end = CdsSpace.lg, top = CdsSpace.lg, bottom = CdsSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(CdsRole.info))
        Spacer(Modifier.width(CdsSpace.sm))
        Text(
            course,
            color = CdsText.primary,
            fontSize = CdsType.body,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text("$count 项", color = CdsText.muted, fontSize = CdsType.caption)
    }
}

@Composable
private fun HomeworkRow(item: HomeworkItem, highlighted: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        targetValue = when {
            highlighted -> CdsRole.warningSoft
            else -> CdsSurface.s2
        },
        label = "hwRowBg",
    )
    val statusColor = when {
        item.isDone -> CdsText.muted
        item.isClosed -> CdsText.muted
        item.leftMinutes <= 24 * 60 -> CdsRole.danger
        else -> CdsRole.warning
    }
    val statusText = when {
        item.isDone -> "已交"
        item.isClosed -> "已截止"
        item.statusText.isNotBlank() -> item.statusText
        else -> "未交"
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.xs)
            .clip(CdsRadius.shapeXxl)
            .background(bg)
            .liquidPress(pressedScale = 0.985f, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(CdsSpace.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.name,
                color = CdsText.primary,
                fontSize = CdsType.body,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(CdsSpace.sm))
            StatusPill(text = statusText, color = statusColor)
        }
        if (item.leftText.isNotBlank() || item.statusText.isNotBlank()) {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                listOfNotNull(
                    item.leftText.takeIf { it.isNotBlank() },
                    item.statusText.takeIf { it.isNotBlank() && !item.isDone },
                ).joinToString(" · "),
                color = CdsText.secondary,
                fontSize = CdsType.caption,
            )
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = CdsType.caption,
        modifier = Modifier
            .clip(CdsRadius.shapePill)
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = CdsSpace.sm, vertical = 2.dp),
    )
}

@Composable
private fun InlineBanner(text: String, detail: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm)
            .clip(CdsRadius.shapeLg)
            .background(CdsRole.warningSoft)
            .padding(CdsSpace.md),
    ) {
        Text(text, color = CdsRole.warning, fontSize = CdsType.bodySm)
        if (detail.isNotBlank()) {
            Text(detail, color = CdsText.muted, fontSize = CdsType.caption, maxLines = 3)
        }
    }
}

@Composable
private fun LoadingState() {
    Column(
        Modifier.fillMaxSize().padding(CdsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(CdsRadius.shapeXxl)
                .background(CdsSurface.s1),
        )
        repeat(4) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(CdsRadius.shapeXxl)
                    .background(CdsSurface.s1),
            )
        }
    }
}

@Composable
private fun EmptyStateBlock(title: String, subtitle: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = CdsText.primary, fontSize = CdsType.title)
            Spacer(Modifier.height(CdsSpace.xs))
            Text(subtitle, color = CdsText.muted, fontSize = CdsType.caption)
        }
    }
}

@Composable
private fun ErrorStateBlock(
    message: String,
    detail: String,
    kind: HomeworkError,
    onRetry: () -> Unit,
) {
    val title = when (kind) {
        HomeworkError.NEED_LOGIN -> "登录已失效"
        HomeworkError.CAPTCHA -> "需要过一次验证码"
        HomeworkError.FORBIDDEN -> "被超星拒绝了"
        HomeworkError.FREQ -> "访问太频繁"
        HomeworkError.COOLING -> "暂停中"
        HomeworkError.FACE -> "需要先过人脸"
        HomeworkError.READ_ONLY -> "只读作业"
        HomeworkError.OFFLINE -> "网络不通"
        else -> "加载失败"
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(CdsSpace.xl),
        ) {
            Text(title, color = CdsText.primary, fontSize = CdsType.title)
            Spacer(Modifier.height(CdsSpace.sm))
            Text(message, color = CdsText.secondary, fontSize = CdsType.bodySm)
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(CdsSpace.xs))
                Text(detail, color = CdsText.muted, fontSize = CdsType.caption, maxLines = 4)
            }
            Spacer(Modifier.height(CdsSpace.lg))
            Text(
                "重试",
                color = CdsRole.info,
                fontSize = CdsType.label,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CdsRadius.shapePill)
                    .liquidPress(pressedScale = 0.94f, onClick = onRetry)
                    .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.md),
            )
        }
    }
}
