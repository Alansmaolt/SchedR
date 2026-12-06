package com.schedule.rachelding.ui.homework

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.xuexitong.homework.HomeworkError
import com.schedule.rachelding.data.xuexitong.homework.HomeworkItem
import com.schedule.rachelding.data.xuexitong.homework.HomeworkSummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 作业列表页。
 *
 * 视觉完全照口袋微工具箱的 `homework.wxss`：
 *   nav-bar 88rpx / 标题 32rpx 700 / 卡片 16rpx 圆角 + 2rpx #e5e8ee 描边
 *   左侧 6rpx 状态条、天数块、28rpx 标题、chip、20rpx 截止、21rpx 状态
 * 尺寸统一走 [rpx]，换算规则 750rpx = 屏宽，与它一致。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HomeworkScreen(
    state: HomeworkUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenItem: (HomeworkItem) -> Unit,
    onConsumeFocus: () -> Unit,
    onClearCooling: () -> Unit = {},
    onLoadCaptcha: () -> Unit = {},
    onSubmitCaptcha: (String) -> Unit = {},
    onDismissCaptcha: () -> Unit = {},
    onDismissBanner: () -> Unit = {},
    onConsumeToast: () -> Unit = {},
    /** 头像下载（带会话）。 */
    avatarLoader: suspend (String) -> ByteArray = { ByteArray(0) },
    /** 列表滚动状态由调用方持有：从详情返回时不会跳回首页。 */
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
) {
    val toast = state.toast
    var highlightKey by remember { mutableStateOf<String?>(null) }
    var codeInput by remember { mutableStateOf("") }
    // 0=全部 1=今天 2=已完成 3=已截止（与口袋的四个 pill 一致）
    // ★ 用 rememberSaveable：进详情再返回时这两个不能重置，
    //   否则「已交」组会折叠回去，列表内容一变，滚动位置就对不上了。
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    var showDone by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // 切 tab 时的淡出淡入（口袋 tabFading 150ms）
    var tabFading by remember { mutableStateOf(false) }
    val tabAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (tabFading) 0f else 1f,
        animationSpec = androidx.compose.animation.core.tween(150),
        label = "hwTabFade",
    )
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // 口袋：切到「已完成」这一页时这组是默认展开的，不用再手动点一次
    LaunchedEffect(filter) { if (filter == 2) showDone = true }

    LaunchedEffect(state.focusKey, state.items.size) {
        val key = state.focusKey ?: return@LaunchedEffect
        if (state.items.isEmpty()) return@LaunchedEffect
        val index = state.items.indexOfFirst { it.key == key || it.workId == key }
        if (index >= 0) {
            listState.animateScrollToItem(index + 2)
            highlightKey = state.items[index].key
            delay(2000)
            highlightKey = null
        }
        onConsumeFocus()
    }

    // 有验证码挑战会自动拉一次图
    LaunchedEffect(state.captcha?.imgUrl) {
        if (state.captcha != null && state.captchaImage == null) onLoadCaptcha()
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(PocketColor.bg)) {
        PocketNavBar(
            title = "作业",
            onBack = onBack,
            onRefresh = onRefresh,
            refreshing = state.refreshing,
            onClearCooling = onClearCooling,
        )

        // 9010 验证码：不论列表是否加载成功都要能过验证
        // （之前只放在 READY 分支里，首次就失败时根本看不到输入框）
        if (state.captcha != null && !state.captchaDismissed) {
            val challenge = state.captcha
            Column(Modifier.padding(horizontal = rpx(24), vertical = rpx(16))) {
                CaptchaBlock(
                    onDismiss = onDismissCaptcha,
                    image = state.captchaImage,
                    busy = state.captchaBusy,
                    code = codeInput,
                    onCodeChange = { codeInput = it },
                    onReload = onLoadCaptcha,
                    onSubmit = { onSubmitCaptcha(codeInput) },
                )
                if (challenge.imgUrl.isBlank()) {
                    Text(
                        "（这个页面没有给出验证码图片地址）",
                        color = PocketColor.muted,
                        fontSize = rpx(20).value.sp,
                        modifier = Modifier.padding(top = rpx(8)),
                    )
                }
            }
        }

        when (state.phase) {
            HomeworkUiState.Phase.LOADING -> LoadingSkeleton()
            HomeworkUiState.Phase.EMPTY -> EmptyCard("暂无作业", "学习通里的作业、测验会汇总到这里")
            HomeworkUiState.Phase.ERROR -> ErrorCard(
                message = state.snapshot.message.ifBlank { "加载失败" },
                detail = state.snapshot.detail,
                onRetry = onRefresh,
            )
            HomeworkUiState.Phase.OFFLINE -> ErrorCard(
                message = "网络不通",
                detail = "检查连接后重试",
                onRetry = onRefresh,
            )
            HomeworkUiState.Phase.READY -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().alpha(tabAlpha),
                contentPadding = PaddingValues(
                    start = rpx(24), end = rpx(24), top = rpx(16), bottom = rpx(48),
                ),
            ) {
                item(key = "account") {
                    AccountLine(
                        name = state.accountName,
                        phone = state.accountPhone,
                        school = state.accountSchool,
                        avatarUrl = state.accountAvatar,
                        loader = avatarLoader,
                    )
                }
                item(key = "headline") {
                    HeadlineBlock(
                        todo = state.snapshot.summary.todoCount,
                        done = state.snapshot.summary.doneCount,
                        fetchedAt = state.snapshot.fetchedAt,
                        courses = state.snapshot.summary.courseCount,
                    )
                }
                item(key = "stats") { StatRow(state.snapshot.summary) }
                item(key = "tabs") {
                    FilterRow(filter) { target ->
                        if (target != filter) {
                            scope.launch {
                                tabFading = true
                                delay(150)
                                filter = target
                                tabFading = false
                            }
                        }
                    }
                }

                // 最近截止：黑卡显示的就是具体这一条，点「去完成」直接进作答页
                val nearestItem = state.items
                    .filter { !it.isDone && !it.isClosed && it.leftMinutes > 0 }
                    .minByOrNull { it.leftMinutes }
                if (nearestItem != null) {
                    item(key = "near") {
                        NearCard(nearestItem, state.snapshot.summary) { onOpenItem(nearestItem) }
                    }
                }

                if (state.message != null && !state.bannerDismissed &&
                    state.snapshot.error != HomeworkError.NONE
                ) {
                    item(key = "msg") {
                        WarnCard(state.message, onDismiss = onDismissBanner)
                    }
                }

                val visible = state.items.filter { item ->
                    when (filter) {
                        1 -> !item.isDone && !item.isClosed && item.leftMinutes in 1..(24 * 60)
                        2 -> item.isDone
                        3 -> !item.isDone && (item.isClosed || item.leftMinutes == 0)
                        else -> true
                    }
                }

                fun byLeft(rows: List<HomeworkItem>) = rows.sortedWith(
                    compareBy({ it.leftMinutes }, { it.name }),
                )

                // 分组口径照口袋：本周内（今天 + 7 天内）／更晚／已截止／已交
                val weekGroup = byLeft(visible.filter {
                    !it.isDone && !it.isClosed && it.leftMinutes in 1..(7 * 24 * 60)
                })
                val laterGroup = byLeft(visible.filter {
                    !it.isDone && !it.isClosed && it.leftMinutes > 7 * 24 * 60
                })
                val expiredGroup = byLeft(visible.filter {
                    !it.isDone && (it.isClosed || it.leftMinutes == 0)
                })
                val doneGroup = visible.filter { it.isDone }

                if (visible.isEmpty()) {
                    item(key = "empty-filter") {
                        EmptyFilterCard(
                            title = when (filter) {
                                1 -> "今天没有截止的作业"
                                2 -> "还没有已完成的作业"
                                3 -> "没有已截止的作业"
                                else -> "暂无作业"
                            },
                            subtitle = "换个筛选条件看看，或下拉刷新",
                        )
                    }
                }

                fun section(rows: List<HomeworkItem>, title: String) {
                    if (rows.isEmpty()) return
                    item(key = "head-$title") { GroupHead(course = title, count = rows.size) }
                    items(rows, key = { it.key }) { item ->
                        HwCard(
                            item = item,
                            highlighted = highlightKey == item.key,
                            onClick = { onOpenItem(item) },
                        )
                    }
                }

                when (filter) {
                    1 -> section(weekGroup, "今天截止")
                    2 -> section(doneGroup, "已完成")
                    3 -> section(expiredGroup, "已截止")
                    else -> {
                        section(weekGroup, "本周内")
                        section(laterGroup, "更晚")
                        section(expiredGroup, "已截止")
                        if (doneGroup.isNotEmpty()) {
                            item(key = "head-done") {
                                DoneToggleRow(
                                    count = doneGroup.size,
                                    expanded = showDone,
                                    onClick = { showDone = !showDone },
                                )
                            }
                            if (showDone) {
                                items(doneGroup, key = { it.key }) { item ->
                                    HwCard(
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
        }
    }
        if (toast != null) {
            LaunchedEffect(toast) {
                delay(2000)
                onConsumeToast()
            }
            Text(
                toast,
                color = Color.White,
                fontSize = rpx(23).value.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = rpx(150))
                    .clip(RoundedCornerShape(rpx(24)))
                    .background(Color(0xDD1A1D24))
                    .padding(horizontal = rpx(30), vertical = rpx(16)),
            )
        }
    }
}

/** nav-bar：白底 88rpx 高，标题 32rpx 700，底部 2rpx #eef1f5。 */
@Composable
private fun PocketNavBar(
    title: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    onClearCooling: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(PocketColor.white).statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(rpx(88))) {
            Text(
                "‹",
                color = PocketColor.ink,
                fontSize = 26.sp,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(rpx(88))
                    .height(rpx(88))
                    .clickable(onClick = onBack),
                textAlign = TextAlign.Center,
            )
            Text(
                title,
                color = PocketColor.ink,
                fontSize = rpx(32).value.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = rpx(1).value.sp,
                modifier = Modifier.align(Alignment.Center),
            )
            Text(
                if (refreshing) "刷新中" else "刷新",
                color = PocketColor.muted,
                fontSize = rpx(23).value.sp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .height(rpx(88))
                    .padding(horizontal = rpx(24))
                    .clickable(enabled = !refreshing, onClick = onRefresh),
            )
        }
        Box(Modifier.fillMaxWidth().height(rpx(2)).background(PocketColor.lineSoft))
    }
}

/** 统计卡：.stat-card 白底 16rpx 圆角 2rpx 描边。 */
@Composable
private fun StatRow(summary: HomeworkSummary) {
    Row(Modifier.fillMaxWidth().padding(top = rpx(16))) {
        StatCell("未交", summary.todoCount, PocketColor.danger, Modifier.weight(1f))
        Spacer(Modifier.width(rpx(16)))
        StatCell("今天", summary.todayCount, PocketColor.warn, Modifier.weight(1f))
        Spacer(Modifier.width(rpx(16)))
        StatCell("已交", summary.doneCount, PocketColor.success, Modifier.weight(1f))
    }
}

@Composable
private fun StatCell(label: String, value: Int, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(rpx(16)))
            .background(PocketColor.white)
            .border(rpx(2), PocketColor.line, RoundedCornerShape(rpx(16)))
            .padding(start = rpx(20), end = rpx(20), top = rpx(20), bottom = rpx(16)),
    ) {
        Text(
            value.toString(),
            color = if (value == 0) PocketColor.faint else color,
            fontSize = rpx(40).value.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(label, color = PocketColor.muted, fontSize = rpx(21).value.sp)
    }
}

/** 最近截止：.near-card 黑卡 16rpx 圆角。 */
@Composable
private fun NearCard(item: HomeworkItem, summary: HomeworkSummary, onClick: () -> Unit) {
    val (num, unit) = when {
        item.leftMinutes >= Int.MAX_VALUE / 2 -> "—" to "未限期"
        item.leftMinutes >= 24 * 60 -> ((item.leftMinutes + 1439) / 1440).toString() to "天后"
        else -> ((item.leftMinutes + 59) / 60).coerceAtLeast(1).toString() to "小时后"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = rpx(16))
            .clip(RoundedCornerShape(rpx(16)))
            .background(PocketColor.ink)
            .clickable(onClick = onClick)
            .padding(horizontal = rpx(24), vertical = rpx(22)),
    ) {
        Text(
            "最近截止",
            color = Color.White.copy(alpha = 0.55f),
            fontSize = rpx(21).value.sp,
            letterSpacing = rpx(1).value.sp,
        )
        Spacer(Modifier.height(rpx(6)))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                num,
                color = Color.White,
                fontSize = rpx(64).value.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = rpx(64).value.sp,
            )
            Spacer(Modifier.width(rpx(8)))
            Text(
                unit,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = rpx(28).value.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.height(rpx(10)))
        Text(
            item.name,
            color = Color.White,
            fontSize = rpx(34).value.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = (rpx(34).value * 1.35f).sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(rpx(14)))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.courseName.ifBlank { "${summary.courseCount} 门课程" },
                color = Color.White.copy(alpha = 0.62f),
                fontSize = rpx(23).value.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "去完成 →",
                color = Color.White,
                fontSize = rpx(23).value.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun AccountLine(
    name: String,
    phone: String,
    school: String,
    avatarUrl: String = "",
    loader: suspend (String) -> ByteArray = { ByteArray(0) },
) {
    if (name.isBlank() && phone.isBlank() && school.isBlank()) return
    val sub = listOfNotNull(
        phone.takeIf { it.isNotBlank() },
        school.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = rpx(16))
            .clip(RoundedCornerShape(rpx(16)))
            .background(PocketColor.white)
            .padding(horizontal = rpx(20), vertical = rpx(16)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 头像：资料页拿到的图直接圆裁显示，拿不到才落到占位圆
        var avatarBytes by remember(avatarUrl) { mutableStateOf<ByteArray?>(null) }
        LaunchedEffect(avatarUrl) {
            if (avatarUrl.isNotBlank()) {
                avatarBytes = runCatching { loader(avatarUrl) }.getOrNull()
            }
        }
        val avatarBmp = remember(avatarBytes) {
            avatarBytes?.takeIf { it.isNotEmpty() }?.let {
                runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    .getOrNull()?.asImageBitmap()
            }
        }
        Box(
            Modifier.size(rpx(84)).clip(CircleShape).background(Color(0xFFE8EAEE)),
            contentAlignment = Alignment.Center,
        ) {
            if (avatarBmp != null) {
                Image(
                    bitmap = avatarBmp,
                    contentDescription = "头像",
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text("👤", fontSize = rpx(36).value.sp)
            }
        }
        Spacer(Modifier.width(rpx(16)))
        Column(Modifier.weight(1f)) {
            if (name.isNotBlank()) {
                Text(
                    name,
                    color = PocketColor.ink,
                    fontSize = rpx(30).value.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (sub.isNotBlank()) {
                Text(
                    sub,
                    color = PocketColor.muted,
                    fontSize = rpx(23).value.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text("⌄", color = PocketColor.faint, fontSize = rpx(26).value.sp)
    }
}

@Composable
private fun HeadlineBlock(todo: Int, done: Int, fetchedAt: Long, courses: Int) {
    val cal = java.util.Calendar.getInstance()
    val week = listOf("星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六")
    val dateText = "${cal.get(java.util.Calendar.MONTH) + 1}月" +
        "${cal.get(java.util.Calendar.DAY_OF_MONTH)}日 " +
        week[(cal.get(java.util.Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]

    Column(Modifier.fillMaxWidth()) {
        // 日期行：口袋把这行做得比正文大一号，是页面入口的视觉锚点
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(rpx(10)).clip(CircleShape).background(PocketColor.faint))
            Spacer(Modifier.width(rpx(10)))
            Text(dateText, color = PocketColor.sub, fontSize = rpx(26).value.sp)
        }
        Spacer(Modifier.height(rpx(12)))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "还有",
                color = PocketColor.ink,
                fontSize = rpx(40).value.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(rpx(10)))
            Text(
                todo.toString(),
                color = Color(0xFFE39A1A),
                fontSize = rpx(56).value.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = rpx(56).value.sp,
            )
            Spacer(Modifier.width(rpx(10)))
            Text(
                "个作业没交",
                color = PocketColor.ink,
                fontSize = rpx(40).value.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        val time = if (fetchedAt > 0L) {
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(fetchedAt))
        } else ""
        Text(
            buildString {
                if (time.isNotBlank()) append("上次同步 ").append(time)
                if (courses > 0) {
                    if (isNotEmpty()) append(" · ")
                    append(courses).append(" 门课程")
                }
            },
            color = PocketColor.muted,
            fontSize = rpx(26).value.sp,
            modifier = Modifier.padding(top = rpx(10)),
        )
    }
}

/** 空状态卡：白底圆角 + 灰信封 + 一行说明，照小程序的「今天没有截止的作业」。 */
@Composable
private fun EmptyFilterCard(title: String, subtitle: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = rpx(24))
            .clip(RoundedCornerShape(rpx(20)))
            .background(PocketColor.white)
            .padding(horizontal = rpx(24), vertical = rpx(44)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("✉", color = PocketColor.faint, fontSize = rpx(64).value.sp)
        Spacer(Modifier.height(rpx(14)))
        Text(
            title,
            color = PocketColor.ink,
            fontSize = rpx(28).value.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(rpx(10)))
        Text(subtitle, color = PocketColor.muted, fontSize = rpx(23).value.sp)
    }
}

@Composable
private fun DoneToggleRow(count: Int, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = rpx(4), end = rpx(4), top = rpx(32), bottom = rpx(12))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (expanded) "已交 / 已完成" else "已交 / 已完成",
            color = PocketColor.groupTitle,
            fontSize = rpx(23).value.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            " $count",
            color = PocketColor.faint,
            fontSize = rpx(22).value.sp,
        )
        Spacer(Modifier.weight(1f))
        Text(
            if (expanded) "收起" else "展开",
            color = PocketColor.sub,
            fontSize = rpx(21).value.sp,
        )
    }
}

/** 筛选 pill 行：全部 / 今天 / 已完成 / 已截止。 */
@Composable
private fun FilterRow(selected: Int, onSelect: (Int) -> Unit) {
    // 四个分类各带图标：全部=宫格、今天=太阳、已完成=勾、已截止=叉
    val labels = listOf("全部", "今天", "已完成", "已截止")
    val icons = listOf("▦", "☀", "✓", "✕")
    val iconColors = listOf(PocketColor.sub, PocketColor.warn, PocketColor.success, PocketColor.danger)
    Row(
        Modifier.fillMaxWidth().padding(top = rpx(16)),
        horizontalArrangement = Arrangement.spacedBy(rpx(12)),
    ) {
        labels.forEachIndexed { i, label ->
            val on = selected == i
            Row(
                Modifier
                    .clip(RoundedCornerShape(rpx(12)))
                    .background(if (on) PocketColor.ink else PocketColor.white)
                    .border(
                        rpx(2),
                        if (on) PocketColor.ink else PocketColor.line,
                        RoundedCornerShape(rpx(12)),
                    )
                    .clickable { onSelect(i) }
                    .padding(horizontal = rpx(20), vertical = rpx(12)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (i >= 2) {
                    // 「已完成 / 已截止」的图标带一圈描边，和小程序一致
                    Box(
                        Modifier
                            .size(rpx(30))
                            .clip(CircleShape)
                            .border(
                                rpx(2),
                                if (on) Color.White else iconColors[i],
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            icons[i],
                            color = if (on) Color.White else iconColors[i],
                            fontSize = rpx(18).value.sp,
                        )
                    }
                } else {
                    Text(
                        icons[i],
                        color = if (on) Color.White else iconColors[i],
                        fontSize = rpx(24).value.sp,
                    )
                }
                Spacer(Modifier.width(rpx(8)))
                Text(
                    label,
                    color = if (on) Color.White else PocketColor.sub,
                    fontSize = rpx(24).value.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun GroupHead(course: String, count: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = rpx(4), end = rpx(4), top = rpx(32), bottom = rpx(12)),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            course,
            color = PocketColor.groupTitle,
            fontSize = rpx(23).value.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = rpx(1).value.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            "$count",
            color = PocketColor.faint,
            fontSize = rpx(23).value.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = rpx(12)),
        )
    }
}

/**
 * 作业卡：.hw-card
 * 白底 / 2rpx #e5e8ee / 圆角 16rpx / padding 24rpx / 左侧 6rpx 状态条
 */
@Composable
private fun HwCard(item: HomeworkItem, highlighted: Boolean, onClick: () -> Unit) {
    val barColor = when {
        item.isDone -> PocketColor.barDone
        item.isClosed -> PocketColor.barExpired
        else -> PocketColor.barPending
    }
    // 逐张淡入上浮（口袋的 stagger-item 是 .32s）
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    AnimatedVisibility(
        visible = entered,
        enter = fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 8 },
    ) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = rpx(16))
            .clip(RoundedCornerShape(rpx(16)))
            .background(if (highlighted) Color(0xFFFFFBEB) else PocketColor.white)
            .border(rpx(2), PocketColor.line, RoundedCornerShape(rpx(16)))
            .clickable(onClick = onClick)
            .heightIn(min = rpx(140)),
    ) {
        Box(Modifier.width(rpx(6)).height(rpx(140)).background(barColor))
        Row(Modifier.padding(rpx(24)).weight(1f), verticalAlignment = Alignment.CenterVertically) {
            // 天数块 hw-days
            Column(
                Modifier.width(rpx(90)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val (num, unit, color) = dayBlock(item)
                Text(
                    num,
                    color = color,
                    fontSize = rpx(if (num.length > 2) 34 else 46).value.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = (rpx(46).value * 1.05f).sp,
                )
                if (unit.isNotBlank()) {
                    Text(
                        unit,
                        color = PocketColor.muted,
                        fontSize = rpx(19).value.sp,
                        modifier = Modifier.padding(top = rpx(4)),
                    )
                }
            }
            Spacer(Modifier.width(rpx(16)))
            Column(Modifier.weight(1f)) {
                Text(
                    item.name,
                    color = PocketColor.ink,
                    fontSize = rpx(28).value.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = (rpx(28).value * 1.4f).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(rpx(12)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val stateText = stateLabel(item)
                    Text(
                        stateText,
                        color = stateColor(item),
                        fontSize = rpx(21).value.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    // 「去完成」只出现在顶部黑卡上，列表卡片保持干净
                    if (item.leftText.isNotBlank()) {
                        Spacer(Modifier.width(rpx(12)))
                        Text(
                            item.leftText,
                            color = PocketColor.faint,
                            fontSize = rpx(20).value.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    }
}

/** 左侧天数块：未交给剩余天数，已交给「已交」，过期给「过期」。 */
private fun dayBlock(item: HomeworkItem): Triple<String, String, Color> = when {
    item.isDone -> Triple("✓", "已交", PocketColor.success)
    item.isClosed -> Triple("—", "已截止", PocketColor.danger)
    item.leftMinutes == Int.MAX_VALUE -> Triple("?", "未知", PocketColor.faint)
    item.leftMinutes <= 0 -> Triple("0", "已到期", PocketColor.danger)
    item.leftMinutes < 60 -> Triple(item.leftMinutes.toString(), "分钟", PocketColor.warn)
    item.leftMinutes < 24 * 60 -> Triple(((item.leftMinutes + 59) / 60).toString(), "小时", PocketColor.warn)
    else -> Triple(((item.leftMinutes + 1439) / 1440).toString(), "天", PocketColor.ink)
}

private fun stateLabel(item: HomeworkItem): String = when {
    item.isDone -> "已完成"
    item.isClosed -> "已截止"
    item.statusText.isNotBlank() -> item.statusText
    else -> "未提交"
}

private fun stateColor(item: HomeworkItem): Color = when {
    item.isDone -> PocketColor.successText
    item.isClosed -> PocketColor.muted
    item.leftMinutes <= 24 * 60 -> PocketColor.danger
    else -> PocketColor.muted
}

/** 9010 验证码区块：虚线框 + 图 + 输入 + 黑色按钮，照 .captcha-* 样式。 */
@Composable
internal fun CaptchaBlock(
    image: ByteArray?,
    busy: Boolean,
    code: String,
    onCodeChange: (String) -> Unit,
    onReload: () -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit = {},
    /** 提交结果：显示在按钮下面，不用 Toast（Toast 会被输入法挡住）。 */
    hint: String = "",
    hintIsError: Boolean = false,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = rpx(16))
            .clip(RoundedCornerShape(rpx(16)))
            .background(PocketColor.white)
            .border(rpx(2), PocketColor.line, RoundedCornerShape(rpx(16)))
            .padding(rpx(24)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "超星要求输入验证码",
                color = PocketColor.ink,
                fontSize = rpx(26).value.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            // 不想看就直接忽略，列表已经能用了
            Text(
                "忽略",
                color = PocketColor.muted,
                fontSize = rpx(22).value.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(rpx(10)))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = rpx(16), vertical = rpx(8)),
            )
        }
        Text(
            "过掉这一次，后面一小时就不会再被打断",
            color = PocketColor.muted,
            fontSize = rpx(21).value.sp,
            modifier = Modifier.padding(top = rpx(4)),
        )
        Spacer(Modifier.height(rpx(16)))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(width = rpx(260), height = rpx(100))
                    .clip(RoundedCornerShape(rpx(12)))
                    .background(Color(0xFFF2F4F7))
                    .border(rpx(2), Color(0xFFC9CFD9), RoundedCornerShape(rpx(12)))
                    .clickable(onClick = onReload),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = remember(image) {
                    image?.takeIf { it.isNotEmpty() }?.let {
                        runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }
                            .getOrNull()?.asImageBitmap()
                    }
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "验证码",
                        modifier = Modifier.fillMaxSize().padding(rpx(6)),
                    )
                } else {
                    Text(
                        if (busy) "加载中…" else "点击加载",
                        color = PocketColor.muted,
                        fontSize = rpx(22).value.sp,
                    )
                }
            }
            Spacer(Modifier.width(rpx(16)))
            Box(
                Modifier
                    .weight(1f)
                    .height(rpx(72))
                    .clip(RoundedCornerShape(rpx(12)))
                    .background(PocketColor.fill)
                    .padding(horizontal = rpx(20)),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (code.isEmpty()) {
                    Text("输入验证码", color = PocketColor.muted, fontSize = rpx(22).value.sp)
                }
                BasicTextField(
                    value = code,
                    onValueChange = onCodeChange,
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = PocketColor.ink,
                        fontSize = rpx(26).value.sp,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(rpx(16)))
        // ★ 之前用 height(72rpx) + padding(22rpx) 撑文字，两者相加超过高度，
        //   结果文字被裁成半截。改成 Box 居中，高度只由外框决定。
        Box(
            Modifier
                .fillMaxWidth()
                .height(rpx(88))
                .clip(RoundedCornerShape(rpx(12)))
                .background(PocketColor.ink)
                .clickable(enabled = !busy && code.isNotBlank(), onClick = onSubmit),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (busy) "提交中…" else "提交验证",
                color = Color.White,
                fontSize = rpx(26).value.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
        }
        if (hint.isNotBlank()) {
            Text(
                hint,
                color = if (hintIsError) PocketColor.danger else PocketColor.successText,
                fontSize = rpx(21).value.sp,
                modifier = Modifier.padding(top = rpx(10)),
            )
        }
    }
}

@Composable
private fun WarnCard(text: String, onDismiss: () -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = rpx(16))
            .clip(RoundedCornerShape(rpx(12)))
            .background(Color(0xFFFDF8F1))
            .border(rpx(2), Color(0xFFF2E6D4), RoundedCornerShape(rpx(12)))
            .padding(rpx(20)),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text,
            color = Color(0xFFA1610C),
            fontSize = rpx(22).value.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            "×",
            color = Color(0xFFA1610C),
            fontSize = rpx(28).value.sp,
            modifier = Modifier
                .clickable(onClick = onDismiss)
                .padding(start = rpx(16), end = rpx(4)),
        )
    }
}

@Composable
private fun EmptyCard(title: String, subtitle: String) {
    Column(
        Modifier.fillMaxSize().padding(rpx(48)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = PocketColor.ink, fontSize = rpx(28).value.sp, fontWeight = FontWeight.SemiBold)
        Text(
            subtitle,
            color = PocketColor.muted,
            fontSize = rpx(24).value.sp,
            modifier = Modifier.padding(top = rpx(12)),
        )
    }
}

@Composable
private fun ErrorCard(message: String, detail: String, onRetry: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = rpx(24), vertical = rpx(40))
            .clip(RoundedCornerShape(rpx(24)))
            .background(PocketColor.white)
            .border(rpx(2), PocketColor.line, RoundedCornerShape(rpx(24)))
            .padding(rpx(48)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("加载失败", color = PocketColor.ink, fontSize = rpx(28).value.sp, fontWeight = FontWeight.SemiBold)
        Text(
            message,
            color = PocketColor.sub,
            fontSize = rpx(24).value.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = rpx(12)),
        )
        if (detail.isNotBlank()) {
            Text(
                detail,
                color = PocketColor.muted,
                fontSize = rpx(20).value.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = rpx(8)),
            )
        }
        Text(
            "重试",
            color = Color.White,
            fontSize = rpx(26).value.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .padding(top = rpx(28))
                .clip(RoundedCornerShape(rpx(40)))
                .background(PocketColor.ink)
                .clickable(onClick = onRetry)
                .padding(horizontal = rpx(48), vertical = rpx(16)),
        )
    }
}

/** 骨架屏：口袋的 skeleton-shimmer 是一条横向扫光。 */
@Composable
private fun LoadingSkeleton() {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(1100),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
        ),
        label = "shimmerShift",
    )
    Column(
        Modifier.fillMaxSize().padding(horizontal = rpx(24), vertical = rpx(16)),
        verticalArrangement = Arrangement.spacedBy(rpx(16)),
    ) {
        repeat(5) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(rpx(140))
                    .clip(RoundedCornerShape(rpx(16)))
                    .background(PocketColor.white)
                    .border(rpx(2), PocketColor.line, RoundedCornerShape(rpx(16)))
                    .drawWithContent {
                        drawContent()
                        val w = size.width
                        drawRect(
                            brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                0f to Color.Transparent,
                                0.5f to Color(0x14000000),
                                1f to Color.Transparent,
                                startX = w * (shift - 0.3f),
                                endX = w * (shift + 0.3f),
                            ),
                        )
                    },
            )
        }
    }
}
