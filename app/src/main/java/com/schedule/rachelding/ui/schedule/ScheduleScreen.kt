package com.schedule.rachelding.ui.schedule

import com.schedule.rachelding.R
import androidx.compose.ui.res.stringResource
import com.schedule.rachelding.data.model.startClock
import com.schedule.rachelding.data.model.endClock
import android.widget.Toast
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import com.schedule.rachelding.data.local.displayWeeks
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.schedule.rachelding.ui.homework.HomeworkActivity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.WeatherRepository
import com.schedule.rachelding.data.local.mergedCourses
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.CourseNote
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.LocalArrangeMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import com.schedule.rachelding.ui.glass.GlassElevation
import com.schedule.rachelding.ui.glass.liquidGlassSurface
import com.schedule.rachelding.ui.common.GlassBarState
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.GlassControlColor
import com.schedule.rachelding.ui.theme.GlassEdge
import com.schedule.rachelding.ui.theme.GlassSelectedColor
import com.schedule.rachelding.ui.theme.SheetColor
import com.schedule.rachelding.ui.theme.GlassSurfaceColor
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.brandGradient
import com.schedule.rachelding.ui.theme.CoursePalette
import com.schedule.rachelding.ui.theme.paletteFor
import com.schedule.rachelding.ui.theme.paletteMapForCourses
import com.schedule.rachelding.ui.common.ServiceMessage
import com.schedule.rachelding.ui.xuexitong.XuexitongViewModel
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.roundToInt
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.collectLatest
import com.schedule.rachelding.ui.common.SyncSystemBarIcons

private val DAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

/**
 * 消息中心里点「按此调课」的跨页请求：通知中心现在挂在主框架（MainScaffold），
 * 课程页只负责消费它、进入画布排课。
 */
object ScheduleChangeRequest {
    var pending by mutableStateOf<com.schedule.rachelding.data.xuexitong.ScheduleChange?>(null)
}

// 学期/周次选框 chip 配色（浅/暗自适应，保证深色下可读）
private val ChipBg get() = com.schedule.rachelding.ui.theme.cds.alpha2
private val ChipSelBg get() = com.schedule.rachelding.ui.theme.cds.CdsBrand.soft
private val ChipText get() = com.schedule.rachelding.ui.theme.cds.CdsText.secondary
private val ChipSelText get() = com.schedule.rachelding.ui.theme.cds.CdsBrand.onSoft

private fun periodRangeText(pts: List<PeriodTime>, s: Int, e: Int): String {
    val st = pts.getOrNull(s - 1)?.startText() ?: "--:--"
    val en = pts.getOrNull(e - 1)?.endText() ?: "--:--"
    return "$st – $en"
}

/** 单节写「第3节」，连堂写「3-5节」：手动加的课常常只有一节，写 3-3 节读起来很怪。 */
private fun periodSpanText(start: Int, end: Int): String =
    if (end <= start) "第${start}节" else "${start}-${end}节"

/** 卡片仅顶部两角圆角，左右与底边铺满屏幕 */
private val CardTopShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduleScreen(
    viewModel: MainViewModel,
    xuexitongModel: XuexitongViewModel,
    /** 梧州（青果）仓库；只有金智后端才会用到，调课通知从这里取 */
    wzzy: com.schedule.rachelding.data.WzzyRepository? = null,
    /** 右上角「我的」：打开个人中心（原底栏 Tab） */
    onOpenProfile: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showWeekSheet by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showPlusSheet by remember { mutableStateOf(false) }
    // 画布排课模式：复用主课表本身做编辑器（不是再弹一个填表抽屉）
    var arrange by remember { mutableStateOf<ArrangeState?>(null) }
    // 排课模式下让底栏让位，否则液态玻璃底栏会压住底部表单
    val setArrangeMode = LocalArrangeMode.current
    LaunchedEffect(arrange != null) { setArrangeMode(arrange != null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { setArrangeMode(false) }
    }
    // ── 梧州调课通知
    var lessonChanges by remember {
        mutableStateOf<List<com.schedule.rachelding.data.WzzyRepository.LessonChange>>(emptyList())
    }
    var showLessonChanges by remember { mutableStateOf(false) }
    var changesLoaded by remember { mutableStateOf(false) }
    var changeReadIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    // ★ 判据跟着课表走，不跟着设置走。
    //
    //   原来读 settings.baseUrl：只要地址被切到梧州（比如去学习页查成绩），
    //   天津的课表也会长出一条「调课通知」——数据是上一次梧州留下的缓存，
    //   与眼前这张课表毫无关系。现在优先用课表自己记的来源，
    //   老缓存没有来源才回退到设置。
    // ★ 只认「课表自己记的来源」，不再回落到设置。
    //
    //   老缓存没有来源字段（升级前写的），这时如果把 settings.baseUrl 当来源，
    //   而那个地址早被旧版本切到梧州，天津课表就又会冒出调课通知。
    //   来源为空时先不显示，等下一次同步把来源写进去，梧州用户的入口自然回来。
    val scheduleOrigin = state.schedule?.baseUrl.orEmpty()
    val isWzzy = scheduleOrigin.contains("222.217.195.24") ||
        scheduleOrigin.contains("wzzy")
    androidx.compose.runtime.LaunchedEffect(isWzzy) {
        val repo = wzzy ?: return@LaunchedEffect
        if (!isWzzy) return@LaunchedEffect
        val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            repo.cachedLessonChanges() to repo.readChangeIds()
        }
        lessonChanges = cached.first
        changeReadIds = cached.second
        changesLoaded = true
        // 缓存是上一次的，进页面在后台再拉一次；失败就继续用缓存
        repo.fetchLessonChanges().onSuccess {
            lessonChanges = it
            changesLoaded = true
        }
    }
    var detailCourse by remember { mutableStateOf<CourseBlock?>(null) }
    // 长按课程弹出的二级菜单目标
    var actionCourse by remember { mutableStateOf<CourseBlock?>(null) }
    // 调课/停课弹窗操作的对象（长按弹窗里点进来）
    var adjustingCourse by remember { mutableStateOf<CourseBlock?>(null) }
    /** 课程编辑弹窗：保存后写一条 CustomCourse 覆盖层 */
    var editingCourse by remember(state.settings.courseScope) { mutableStateOf<CourseBlock?>(null) }
    // 拖动调课：网格正在被拖动的那门课（非空时进入拖动模式）
    var dragCourse by remember { mutableStateOf<CourseBlock?>(null) }
    val settings = state.settings
    val term = state.term ?: TermCalculator.autoTerm()
    val termStart = viewModel.termStartOf(settings, term)
    // 教务课表 + 用户手动添加课程（本地）合并展示
    // 统一走 CourseMerge.kt，日程页 / 小组件 / 上课提醒共用同一套拼接规则
    val displayWeeks = settings.displayWeeks(termStart)
    val courses = remember(state.schedule, settings, termStart) {
        mergedCourses(state.schedule, settings, termStart).filter { it.exam == null || it.weeks.first() in 1..displayWeeks }
    }

    // 消息中心点「按此调课」→ 直接进画布排课，新时间作为幽灵块涂在课表上
    val applyChange = ScheduleChangeRequest.pending
    LaunchedEffect(applyChange) {
        val change = applyChange ?: return@LaunchedEffect
        ScheduleChangeRequest.pending = null
        arrange = buildArrangeState(
            change,
            courses,
            settings.termWeeks,
            termStart,
            state.week,
        )
    }

    /**
     * 只留下「能在当前课表里找到同名课」的调课通知。
     *
     * 缓存是按学校共用一个文件的，切换过学校就会留上一所的通知。
     * 课表换了、通知没换的情况下，胶囊还在、点开全是陌生课程 —— 这一层把它挡住。
     * 名称比较放宽：去空格后双向包含，避免「高等数学(上)」与「高等数学」互相漏掉。
     */
    val visibleChanges = remember(lessonChanges, courses) {
        fun norm(s: String) = s.replace(" ", "").replace("　", "")
        lessonChanges.filter { ch ->
            val n = norm(ch.course)
            n.isNotBlank() && courses.any { c ->
                val cn = norm(c.name)
                cn.isNotBlank() && (cn == n || cn.contains(n) || n.contains(cn))
            }
        }
    }
    val paletteMap = remember(courses) { paletteMapForCourses(courses) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val today by produceState(TermCalculator.today(), lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                val now = java.time.ZonedDateTime.now()
                value = now.toLocalDate()
                val nextDay = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                val untilMidnight = java.time.Duration.between(now, nextDay).toMillis()
                kotlinx.coroutines.delay(untilMidnight.coerceIn(1L, 60_000L))
            }
        }
    }

    // 桌面 Widget 深链：点击 Widget 课程 → 打开对应课程详情
    LaunchedEffect(state.widgetCourseKey, courses) {
        val key = state.widgetCourseKey ?: return@LaunchedEffect
        if (courses.isEmpty() && state.schedule == null) return@LaunchedEffect
        val target = courses.firstOrNull { it.stableKey == key }
        if (target != null) detailCourse = target
        else Toast.makeText(context, "当前课表中找不到这门课", Toast.LENGTH_SHORT).show()
        viewModel.consumeWidgetCourseKey()
    }

    // 笔记提醒通知深链：点通知 → 打开对应课程详情，看笔记
    LaunchedEffect(state.noteCourseRequested) {
        val name = state.noteCourseRequested ?: return@LaunchedEffect
        viewModel.consumeNoteCourseRequest()
        courses.firstOrNull { it.name == name }?.let { detailCourse = it }
    }

    // 课程笔记一次载入常驻：几十条的小文件，进详情页再读会有可见的空白闪一下
    LaunchedEffect(Unit) {
        if (!state.courseNotesLoaded) viewModel.loadCourseNotes()
    }

    // 卡片内容的折射源（与底栏完全同机制）
    val scheduleBackdrop = rememberLayerBackdrop()

    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding()
    ) {
        if (arrange == null) {
        // ---- 头部：与今日 / 服务 / 学习共用 64dp 顶栏槽位（课表 / 第 N 周 ⌄ + 加号 + 我的）
        com.schedule.rachelding.ui.common.PageTopBarSlot(
            backdrop = scheduleBackdrop,
            onOpenProfile = { onOpenProfile() },
            trailing = {
                com.schedule.rachelding.ui.common.GlassIconButton(
                    icon = CdsIcons.Add,
                    contentDescription = "添加课程",
                    onClick = { showPlusSheet = true },
                    backdrop = scheduleBackdrop,
                )
            },
        ) {
            Column {
                Text(
                    "课表",
                    fontSize = 31.sp,
                    lineHeight = 36.sp,
                    letterSpacing = (-0.6).sp,
                    fontWeight = FontWeight.Bold,
                    color = com.schedule.rachelding.ui.theme.SkyInkPrimary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(CdsRadius.lg))
                            .clickable { showWeekSheet = true }
                            .padding(vertical = CdsSpace.hairline),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "第 ",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = com.schedule.rachelding.ui.theme.SkyInkSecondary,
                        )
                        com.schedule.rachelding.ui.common.CdsRollingText(
                            text = "${state.week}",
                            style = androidx.compose.ui.text.TextStyle(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = com.schedule.rachelding.ui.theme.SkyInkSecondary,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                        Text(
                            " 周",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = com.schedule.rachelding.ui.theme.SkyInkSecondary,
                        )
                        Spacer(Modifier.width(2.dp))
                        androidx.compose.material3.Icon(
                            CdsIcons.ExpandMore,
                            contentDescription = "切换周次",
                            tint = InkMid,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (isWzzy && visibleChanges.isNotEmpty()) {
                        Spacer(Modifier.width(CdsSpace.sm))
                        WzzyChangeChip(
                            count = visibleChanges.count {
                                it.week >= state.week && it.key !in changeReadIds
                            },
                            loading = !changesLoaded,
                            onClick = { showLessonChanges = true },
                        )
                    }
                }
            }
        }

        } else {
            // 排课模式下顶替问候与智能卡的窄条：把可视高度全部让给课表
            ArrangeTopBar(onExit = { arrange = null })
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "第 ${state.week} 周",
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.SemiBold,
                    color = InkDark,
                )
                Spacer(Modifier.width(CdsSpace.sm))
                Text(
                    "点课表空白格开始排课",
                    fontSize = CdsType.caption,
                    color = InkGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // ---- 课表卡片：铺满左右与底部，仅顶部大圆角；左右拖拽切换周次 ----
        Box(Modifier.weight(1f)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .layerBackdrop(scheduleBackdrop)
                    // 排课时不能再左右拖周次：横向手势要让给"拖着色块换天"
                    .then(
                        if (arrange == null && dragCourse == null) Modifier.pointerDragWeekSwitch { delta -> viewModel.changeWeek(delta) }
                        else Modifier
                    )
            ) {
                WeekAnimatedGrid(
                    state = state,
                    courses = courses,
                    paletteMap = paletteMap,
                    termStart = termStart,
                    today = today,
                    draft = arrange?.let { a ->
                        GridDraft(
                            slots = a.slots,
                            activeIndex = a.activeIndex,
                            conflictIndexes = a.conflictIndexes,
                            label = a.name,
                            place = a.place,
                            onGesture = a::onGesture,
                        )
                    },
                    onCourseClick = { c ->
                        if (arrange == null) {
                            // “调过去的卡”改过周几/节次，stableKey 已经变了，不能按 stableKey 认。
                            // 用「目标格位置（周几+起止节）匹配某条调课」+「原课名字一致」来认，
                            // 命中就进调课弹窗改这条调整，而不是当新课程编辑（那会生成幽灵课）。
                            val movedOrigin = state.courseAdjustments.firstOrNull {
                                it.isMove && it.week == state.week &&
                                    it.targetDayOfWeek == c.dayOfWeek &&
                                    it.targetStartPeriod == c.startPeriod &&
                                    it.targetEndPeriod == c.endPeriod
                            }?.let { m ->
                                courses.firstOrNull { it.stableKey == m.courseKey && it.name == c.name }
                            }
                            if (movedOrigin != null) {
                                adjustingCourse = movedOrigin
                            } else {
                                detailCourse = c
                            }
                        }
                    },
                    // 长按：弹二级菜单（查看详情 / 删除）。排课模式下不接管，
                    // 那时长按要留给拖拽改时段。
                    onCourseLongClick = {
                        if (arrange == null) {
                            if (it.exam != null) detailCourse = it else actionCourse = it
                        }
                    },
                    dragCourse = dragCourse,
                    onDragDrop = { day, start ->
                        val c = dragCourse
                        if (c != null) {
                            val dur = (c.endPeriod - c.startPeriod).coerceAtLeast(0)
                            val s = start.coerceIn(1, 14)
                            val e = (s + dur).coerceAtMost(14)
                            if (!(day == c.dayOfWeek && s == c.startPeriod)) {
                                viewModel.saveCourseAdjustment(
                                    com.schedule.rachelding.data.model.CourseAdjustment(
                                        courseKey = c.stableKey,
                                        courseName = c.name,
                                        week = state.week,
                                        kind = com.schedule.rachelding.data.model.CourseAdjustment.KIND_MOVE,
                                        targetDayOfWeek = day,
                                        targetStartPeriod = s,
                                        targetEndPeriod = e,
                                        targetPlace = "",
                                        note = "",
                                        createdAt = System.currentTimeMillis(),
                                    )
                                )
                                Toast.makeText(context, "已调课（第${state.week}周）", Toast.LENGTH_SHORT).show()
                            }
                            dragCourse = null
                        }
                    },
                    onCancelDrag = { dragCourse = null },
                )
            }
        }

        // 底部精简表单：只填"课程信息"，时间已经在上面拖好了
        var savingSchedule by remember { mutableStateOf(false) }
    arrange?.let { a ->
            ArrangePanel(
                state = a,
                periodTimes = settings.periodTimes(),
                onCancel = { arrange = null },
                onSave = {
                    if (!savingSchedule) {
                    savingSchedule = true
                    viewModel.addCustomCourses(a.build().toList()) { ok ->
                        savingSchedule = false
                        if (ok && arrange === a) arrange = null
                        val msg = if (ok) "已排入课表：${a.name.trim()}" else "排课保存失败，请重试"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            )
        }
    }

    // ---- "+" 面板 ----
    if (showPlusSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPlusSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SheetColor,
        ) {
            SyncSystemBarIcons()
            Column(Modifier.padding(horizontal = CdsSpace.lg).padding(bottom = 28.dp)) {
                Text("更多操作", fontSize = CdsType.title, fontWeight = FontWeight.SemiBold, color = InkDark)
                Spacer(Modifier.height(CdsSpace.sm))
                PlusAction(CdsIcons.Checkroom, "添加课程") {
                    showPlusSheet = false
                    arrange = buildArrangeState(null, courses, settings.termWeeks, termStart, state.week)
                }
                PlusAction(CdsIcons.Search, "搜索课程") { showPlusSheet = false; showSearch = true }
                PlusAction(CdsIcons.CalendarMonth, stringResource(R.string.choose_semester)) { showPlusSheet = false; showWeekSheet = true }
                PlusAction(CdsIcons.Refresh, "立即刷新") { showPlusSheet = false; viewModel.refresh() }
                PlusAction(CdsIcons.Today, "回到本周") { showPlusSheet = false; viewModel.jumpToday() }
                HorizontalDivider(color = com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline)
                PlusAction(CdsIcons.AutoMirroredLogout, "退出登录", tint = com.schedule.rachelding.ui.theme.cds.CdsRole.danger) {
                    showPlusSheet = false
                    viewModel.logout()
                }
            }
        }
    }

    // ---- 学期 / 周次选择 ----
    if (showWeekSheet) {
        ModalBottomSheet(
            onDismissRequest = { showWeekSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SheetColor,
        ) {
            SyncSystemBarIcons()
            Column(Modifier.padding(horizontal = CdsLayout.gutter).padding(bottom = CdsSpace.xl)) {
                Text("学期", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
                Spacer(Modifier.height(CdsSpace.sm))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                    verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                ) {
                    TermCalculator.selectableTerms(term).forEach { t ->
                        FilterChip(
                            selected = t == term,
                            onClick = {
                                viewModel.selectTerm(t)
                                showWeekSheet = false
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ChipBg,
                                selectedContainerColor = ChipSelBg,
                                labelColor = ChipText,
                                selectedLabelColor = ChipSelText,
                            ),
                            label = { Text(stringResource(R.string.semester_name, t.xnm, (t.xnm + 1) % 100, t.term)) },
                        )
                    }
                }

                Spacer(Modifier.height(CdsSpace.lg))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("周次", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        viewModel.jumpToday()
                        showWeekSheet = false
                    }) { Text("回到本周", color = BrandGreen) }
                }
                val realWeek = TermCalculator.weekOf(termStart, today)
                if (today.isBefore(termStart) || realWeek > displayWeeks) {
                    Text(
                        if (today.isBefore(termStart)) "本学期尚未开始" else "本学期已结束（共 ${settings.termWeeks} 周）",
                        fontSize = CdsType.bodySm,
                        color = InkGray,
                    )
                    Spacer(Modifier.height(CdsSpace.sm))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                    verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                ) {
                    for (w in 1..displayWeeks) {
                        FilterChip(
                            selected = w == state.week,
                            onClick = {
                                viewModel.selectWeek(w)
                                showWeekSheet = false
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ChipBg,
                                selectedContainerColor = ChipSelBg,
                                labelColor = ChipText,
                                selectedLabelColor = ChipSelText,
                            ),
                            label = {
                                Text(if (w == realWeek && !today.isBefore(termStart)) "本周($w)" else "$w")
                            },
                        )
                    }
                }
            }
        }
    }

    // ---- 搜索 ----
    if (showSearch) {
        SearchSheet(
            courses = courses,
            paletteMap = paletteMap,
            periodTimes = settings.periodTimes(),
            onDismiss = { showSearch = false },
            onPick = {
                showSearch = false
                detailCourse = it
            },
        )
    }

    // ---- 添加课程（可带「课表异动」预填） ----

    // ---- 长按二级菜单 ----
    actionCourse?.let { course ->
        // 只有本地手动添加的课才允许删：教务同步的课删了下次同步还会回来。
        val custom = state.settings.customCourses.singleOrNull { it.toCourseBlock().stableKey == course.stableKey }
        CourseActionSheet(
            course = course,
            deletable = custom != null,
            onDismiss = { actionCourse = null },
            onViewDetail = {
                actionCourse = null
                detailCourse = course
            },
            onDelete = {
                actionCourse = null
                if (custom != null) viewModel.removeCustomCourse(custom)
            },
            onAdjust = {
                actionCourse = null
                adjustingCourse = course
            },
            onDragAdjust = {
                actionCourse = null
                dragCourse = course
            },
            onEdit = {
                actionCourse = null
                editingCourse = course
            },
        )
    }

    // ---- 课程详情 ----
    detailCourse?.let { course ->
        course.exam?.let { exam ->
            com.schedule.rachelding.ui.common.GlassDialog(
                onDismissRequest = { detailCourse = null }, title = course.name,
                description = "${exam.date}  ·  ${exam.time}",
                actions = {
                    com.schedule.rachelding.ui.common.GlassDialogButton("关闭", { detailCourse = null }, Modifier.weight(1f))
                    com.schedule.rachelding.ui.common.GlassDialogButton("查看考试", {
                        detailCourse = null
                        viewModel.openStudy(1)
                    }, Modifier.weight(1f), primary = true)
                },
            ) {
                Text(exam.location.ifBlank { "考场待定" }, color = InkDark)
            }
        }
    }
    detailCourse?.takeIf { it.exam == null }?.let { course ->
        var noteEditor by remember(course.stableKey) { mutableStateOf<CourseNote?>(null) }
        var noteEditorOpen by remember(course.stableKey) { mutableStateOf(false) }
        // 查看与编辑分两层：点笔记先看（大图/全文），要改再点笔进编辑器
        var noteView by remember(course.stableKey) { mutableStateOf<CourseNote?>(null) }
        val courseNotes = state.courseNotes.filter { it.course == course.name }
        // 详情页在「查看/编辑」开着时收起：两层 BottomSheet 叠在一起，下层卡片会透上来，
        // 看起来像渲染错位；关掉上层（保存/返回）详情页会原样回来
        if (!noteEditorOpen && noteView == null) {
            CourseDetailSheet(
                course = course,
                periodTimes = settings.periodTimes(),
                notes = courseNotes,
                onDismiss = { detailCourse = null },
                onAddNote = {
                    noteEditor = null
                    noteEditorOpen = true
                },
                onOpenNote = { noteView = it },
                onToggleNoteDone = { viewModel.setCourseNoteDone(it.id, !it.done) },
                onEdit = { editingCourse = course },
            )
        }
        noteView?.let { viewed ->
            // 笔记可能刚被删除或改了勾选状态，永远按 id 取最新一份
            val live = state.courseNotes.firstOrNull { it.id == viewed.id } ?: viewed
            NoteViewSheet(
                courseName = course.name,
                note = live,
                onDismiss = { noteView = null },
                onEdit = {
                    noteEditor = live
                    noteView = null
                    noteEditorOpen = true
                },
                onDelete = {
                    viewModel.deleteCourseNote(live.id) { if (it) noteView = null }
                },
            )
        }
        if (noteEditorOpen) {
            NoteEditorSheet(
                courseName = course.name,
                existing = noteEditor,
                onDismiss = { noteEditorOpen = false },
                onDiscard = { viewModel.discardNoteImages(it) },
                onSave = { note, completed ->
                    viewModel.saveCourseNote(note) { saved ->
                        completed(saved)
                        if (saved) {
                            noteEditorOpen = false
                            Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onDelete = { id -> viewModel.deleteCourseNote(id) { if (it) noteEditorOpen = false } },
                onImportImage = { bytes -> viewModel.importNoteImage(bytes) },
            )
        }
    }

    // 调课 / 停课弹窗
    adjustingCourse?.let { target ->
        // ★ 默认周次取「课表当前显示的那一周」，不是今天所在的周。
        //
        //   课表可以左右翻周。用户翻到第 15 周、长按某门课点停课时，
        //   他要改的是眼前这一周；如果默认填「今天所在周」（比如第 13 周），
        //   不察觉就会停错周，而且改完回到第 15 周看不出任何变化，
        //   只会以为功能没生效。
        //
        //   state.week 就是顶部标题「第 N 周」显示的那个值，即当前视图周次。
        val targetWeek = state.week.coerceIn(1, settings.termWeeks.coerceAtLeast(1))
        CourseAdjustDialog(
            course = target,
            currentWeek = targetWeek,
            existing = state.courseAdjustments.filter { it.courseKey == target.stableKey },
            // 取消 = 整屏丢弃；只撤销没新增时也会走这里，所以顺手把详情 sheet 一起关掉，
            // 免得它继续显示「已停课」的旧格子
            onDismiss = {
                adjustingCourse = null
                detailCourse = null
            },
            onSave = { a ->
                viewModel.saveCourseAdjustment(a)
                Toast.makeText(
                    context,
                    if (a.isSuspend) "已停课（第${a.week}周）" else "已调课（第${a.week}周）",
                    Toast.LENGTH_SHORT,
                ).show()
                adjustingCourse = null
                detailCourse = null
            },
            onRemove = { a -> viewModel.removeCourseAdjustment(a) },
        )
    }

    // 课程信息编辑弹层。
    // 它是 ModalBottomSheet（独立窗口，但铺满屏幕），放在 detailCourse 块之外：
    // 放在里面会随详情 sheet 一起被销毁。
    editingCourse?.let { editing ->
        CourseEditDialog(
            course = editing,
            onDismiss = { editingCourse = null },
            onSave = { custom ->
                viewModel.saveCustomCourse(custom) { ok ->
                    if (ok && editingCourse == editing) {
                        editingCourse = null
                        detailCourse = null
                        Toast.makeText(context, "已更新课程信息", Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )
    }
}

// ---------------------------------------------------------------- 周视图网格

@Composable
private fun WeekAnimatedGrid(
    state: com.schedule.rachelding.ui.MainUiState,
    courses: List<CourseBlock>,
    paletteMap: Map<String, CoursePalette>,
    termStart: LocalDate,
    today: LocalDate,
    draft: GridDraft? = null,
    onCourseClick: (CourseBlock) -> Unit,
    onCourseLongClick: (CourseBlock) -> Unit = {},
    dragCourse: CourseBlock? = null,
    onDragDrop: (day: Int, start: Int) -> Unit = { _, _ -> },
    onCancelDrag: () -> Unit = {},
) {
    val settings = state.settings
    AnimatedContent(
        targetState = state.week,
        transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            val move = tween<IntOffset>(300, easing = FastOutSlowInEasing)
            (slideInHorizontally(move) { it * dir } + fadeIn(tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durBase))) togetherWith
                (slideOutHorizontally(move) { -it * dir } + fadeOut(tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durBase)))
        },
        label = "weekSlide",
    ) { week ->
        val ws = TermCalculator.weekStart(termStart, week)
        // 这一周要画的全部格子：正常课 + 被停课/被调走的占位。
        //
        // ★ 占位必须留在列表里。停课之后如果直接把这门课从 wc 里去掉，
        //   那一格就是空白 —— 用户分不清是自己停的、还是数据丢了，
        //   而且课上没有卡片就点不开弹窗，想撤销也没入口。
        val wcBase = courses.filter { (week <= settings.termWeeks || it.exam != null) && it.coversWeek(week) && it.stableKey !in settings.hiddenCourses }
        val weekAdjustments = state.courseAdjustments.filter { it.week == week }
        val suspendedKeys = weekAdjustments.filter { it.isSuspend }.map { it.courseKey }.toSet()
        val movedMap = weekAdjustments.filter { it.isMove && it.courseKey !in suspendedKeys }
            .associateBy { it.courseKey }

        // 调课的目标位置也要画进网格：它是"这一周额外多出来的那一格"。
        // weeks 收窄成只有这一周，所以不会跑到别的周去。
        val movedIn = weekAdjustments.filter { it.isMove && it.targetDayOfWeek in 1..7 && it.courseKey !in suspendedKeys }
            .mapNotNull { m ->
                val origin = wcBase.firstOrNull { it.stableKey == m.courseKey }
                    ?: return@mapNotNull null
                origin.copy(
                    dayOfWeek = m.targetDayOfWeek,
                    startPeriod = m.targetStartPeriod,
                    endPeriod = m.targetEndPeriod,
                    place = m.targetPlace.ifBlank { origin.place },
                    weeks = listOf(week),
                    weeksText = "第${week}周",
                )
            }
        val wc = wcBase + movedIn

        // stableKey → 占位文案（只标原位置，不标调过去的新格子）
        val placeholderNotes = buildMap {
            wcBase.forEach { c ->
                if (c.stableKey in suspendedKeys) {
                    put(c.stableKey, "已停课")
                } else {
                    movedMap[c.stableKey]?.let { m ->
                        val day = listOf("周一","周二","周三","周四","周五","周六","周日")
                            .getOrElse(m.targetDayOfWeek - 1) { "?" }
                        put(c.stableKey, "已调至$day 第${m.targetStartPeriod}-${m.targetEndPeriod}节")
                    }
                }
            }
        }
        val we = ws.plusDays(6)
        val dow = today.takeIf { !it.isBefore(ws) && !it.isAfter(we) }
        val listScroll = rememberScrollState()
        SyncBarScrim(listScroll)
        // 排课时把草稿时段滚进视野：点「加时段」会挑一段最近的空闲时间（常在 9-11 节），
        // 它可能落在屏幕外，不滚过去用户会以为按钮点了没反应
        val draftTop = draft?.slots?.getOrNull(draft.activeIndex)?.start
        val density = androidx.compose.ui.platform.LocalDensity.current
        LaunchedEffect(draftTop) {
            if (draftTop == null) return@LaunchedEffect
            val rowPx = with(density) { ScheduleRowHeight.toPx() }
            // 往上留一行做上下文，别把草稿卡顶到表头下面
            val target = ((draftTop - 2) * rowPx).toInt().coerceAtLeast(0)
            listScroll.animateScrollTo(target)
        }
        val showWeekendNow = settings.showWeekend || wc.any { it.exam != null && it.dayOfWeek >= 6 }
        Column(Modifier.fillMaxSize()) {
            // ── 日期表头固定在滚动区外：上下滚课表时「星期 + 日期」这一行不动
            com.schedule.rachelding.ui.schedule.ScheduleGridHeader(
                weekStart = ws,
                today = dow,
                showWeekend = showWeekendNow,
                holidayMark = settings.holidayMark,
                holidayRestMark = settings.holidayRestMark,
                hiddenHolidays = settings.holidayHidden.toSet(),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(listScroll)
            ) {
                ScheduleGrid(
                    weekCourses = wc,
                    placeholderNotes = placeholderNotes,
                    weekStart = ws,
                    today = dow,
                    periodTimes = settings.periodTimes(),
                    paletteMap = paletteMap,
                    showWeekend = showWeekendNow,
                    holidayMark = settings.holidayMark,
                    holidayRestMark = settings.holidayRestMark,
                    hiddenHolidays = settings.holidayHidden.toSet(),
                    draft = draft,
                    onCourseClick = onCourseClick,
                    onCourseLongClick = onCourseLongClick,
                    dragCourse = dragCourse,
                    onDragDrop = onDragDrop,
                    onCancelDrag = onCancelDrag,
                    showHeader = false,
                )
                Spacer(Modifier.height(116.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- 通用组件

@Composable
private fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    backdrop: Backdrop,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    // 右上角圆钮（加号 / 我的）点下去先震一下，和底栏、服务页菜单栏同一套触感
    val haptic = com.schedule.rachelding.ui.common.rememberGlassHaptic()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "glassBtnScale",
    )
    Box(
        Modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .liquidGlassSurface(backdrop = backdrop, elevation = GlassElevation.Control)
            .clickable(interactionSource = interaction, indication = null) {
                haptic()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, Modifier.size(20.dp), tint = InkDark)
    }
}

@Composable
private fun PlusAction(
    icon: ImageVector,
    title: String,
    tint: Color = InkDark,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .clickable(onClick = onClick)
            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (tint == InkDark) BrandGreen else tint)
        Spacer(Modifier.width(CdsSpace.md))
        Text(title, fontSize = CdsType.body, color = tint)
    }
}

/** 课表滚动 → 底栏遮罩联动（滚动时加深，静止回透） */
@Composable
private fun SyncBarScrim(scrollState: androidx.compose.foundation.ScrollState) {
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.isScrollInProgress }
            .collectLatest { scrolling ->
                animate(
                    initialValue = GlassBarState.scrimBoost,
                    targetValue = if (scrolling) 1f else 0f,
                    animationSpec = tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durSlow),
                ) { v, _ -> GlassBarState.scrimBoost = v }
            }
    }
}

/** 左右拖拽切换上一周/下一周 */
private fun Modifier.pointerDragWeekSwitch(onSwitch: (Int) -> Unit): Modifier =
    pointerInput(Unit) {
        var acc = 0f
        detectHorizontalDragGestures(
            onDragStart = { acc = 0f },
            onDragEnd = {
                if (acc < -90f) onSwitch(1) else if (acc > 90f) onSwitch(-1)
            },
        ) { change, dragAmount ->
            acc += dragAmount
            change.consume()
        }
    }

// ---------------------------------------------------------------- 课程详情

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CourseDetailSheet(
    course: CourseBlock,
    periodTimes: List<PeriodTime>,
    notes: List<CourseNote>,
    onDismiss: () -> Unit,
    onAddNote: () -> Unit,
    onOpenNote: (CourseNote) -> Unit,
    onToggleNoteDone: (CourseNote) -> Unit,
    /** 点右上角编辑按钮：打开课程信息编辑弹窗 */
    onEdit: () -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        SyncSystemBarIcons()
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // ── youwu 版式：没有课程图标，只有 22sp 粗体课程名 + 14sp「教师  教室」副标题
            Text(
                course.name,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                color = InkDark,
            )
            val sub = listOf(course.teacher, course.place)
                .filter { it.isNotBlank() }
                .joinToString("  ")
            if (sub.isNotBlank()) {
                Text(
                    sub,
                    fontSize = 14.sp,
                    color = InkMid,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            Spacer(Modifier.height(16.dp))

            // ── 信息卡：圆角 24、白底、0.85dp 纵向渐变描边（youwu 同款）
            val cardShape = RoundedCornerShape(24.dp)
            // 与 youwu 的 NativeGlassPanel 同款材质：0.94 实度卡底 + 0.85dp 纵向渐变描边（顶部高光 → 底部细边）+ 7dp 漫射阴影
            val borderBrush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (IsDark) 0.16f else 0.94f),
                    Color(0xFF111317).copy(alpha = 0.10f),
                )
            )
            // 行序与取值照 youwu：时间 / 节次 / 周次 / 地点 / 教师 / 校区 / 教学班；值为「—」的行不渲染
            val rows = listOf(
                "时间" to "${DAY_NAMES[course.dayOfWeek - 1]} ${periodRangeText(periodTimes, course.startPeriod, course.endPeriod)}",
                "节次" to periodSpanText(course.startPeriod, course.endPeriod),
                "周次" to course.weeksText.ifBlank { course.weeks.joinToString("、") },
                "地点" to course.place.ifBlank { "待定" },
                "教师" to course.teacher.ifBlank { "待定" },
                "校区" to course.campus.ifBlank { "—" },
                "教学班" to course.className.ifBlank { "—" },
            ).filter { it.second != "—" }
            Column(
                Modifier
                    .fillMaxWidth()
                    .shadow(
                        if (IsDark) 0.dp else 7.dp,
                        cardShape,
                        ambientColor = Color(0x16111317),
                        spotColor = Color(0x1E111317),
                    )
                    .clip(cardShape)
                    .background(CardWhite.copy(alpha = 0.94f))
                    .border(0.85.dp, borderBrush, cardShape),
            ) {
                rows.forEachIndexed { index, (label, value) ->
                    DetailInfoRow(label, value)
                    if (index != rows.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = Hairline.copy(alpha = 0.42f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            CourseNotesSection(
                notes = notes,
                onAdd = onAddNote,
                onOpen = onOpenNote,
                onToggleDone = onToggleNoteDone,
            )
        }
    }
}

/** youwu 同款信息行：标签在左、值右对齐（SpaceBetween + End + tnum），行内不带图标。 */
@Composable
private fun DetailInfoRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.sp, color = InkMid)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            fontSize = 14.sp,
            color = InkDark,
            fontWeight = FontWeight.Medium,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

// ---------------------------------------------------------------- 搜索

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchSheet(
    courses: List<CourseBlock>,
    paletteMap: Map<String, CoursePalette>,
    periodTimes: List<PeriodTime>,
    onDismiss: () -> Unit,
    onPick: (CourseBlock) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetColor,
    ) {
        SyncSystemBarIcons()
        Column(Modifier.padding(horizontal = CdsLayout.gutter).padding(bottom = CdsSpace.xl)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索课程 / 教师 / 教室") },
                leadingIcon = { Icon(CdsIcons.Search, null, tint = InkGray) },
                singleLine = true,
                shape = RoundedCornerShape(CdsRadius.xl),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(CdsSpace.sm))
            val trimmed = query.trim()
            val results = if (trimmed.isEmpty()) emptyList() else courses.filter {
                it.name.contains(trimmed, true) ||
                    it.teacher.contains(trimmed, true) ||
                    it.place.contains(trimmed, true)
            }
            if (results.isEmpty()) {
                Text(
                    if (trimmed.isEmpty()) "输入关键词查找本学期课程" else "没有匹配的课程",
                    fontSize = CdsType.body,
                    color = InkGray,
                    modifier = Modifier.padding(vertical = CdsSpace.lg).fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    results.forEach { c ->
                        SearchResultRow(c, periodTimes, paletteMap, onClick = { onPick(c) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    course: CourseBlock,
    periodTimes: List<PeriodTime>,
    paletteMap: Map<String, CoursePalette>,
    onClick: () -> Unit,
) {
    val pal = paletteMap[course.name] ?: paletteFor(course.name)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .clickable(onClick = onClick)
            .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(pal.container))
        Spacer(Modifier.width(CdsSpace.md))
        Column(Modifier.weight(1f)) {
            Text(course.name, fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
            Text(
                "${course.exam?.time ?: periodRangeText(periodTimes, course.startPeriod, course.endPeriod)} · ${course.place}",
                fontSize = CdsType.bodySm,
                color = InkMid,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(DAY_NAMES[course.dayOfWeek - 1], fontSize = CdsType.bodySm, color = InkGray)
        Spacer(Modifier.width(CdsSpace.sm))
        Text("第${course.startPeriod}-${course.endPeriod}节", fontSize = CdsType.bodySm, color = InkGray)
    }
}



// ---------------------------------------------------------------- 动态课程状态

private data class CourseStatus(
    val title: String,
    val name: String,
    val timeText: String,
    val place: String,
    /** 任课老师：首页卡把它和教室并排做成两个小胶囊。 */
    val teacher: String = "",
    /** 「周一 第2-3节」：直接给课表格子里的坐标，比纯时间更容易对上课程表。 */
    val dayPeriod: String = "",
    /** 正在上课或距上课 ≤ 30 分钟：首页卡片自动切到课程模式。 */
    val autoFocus: Boolean = false,
)

private fun durationText(minutes: Long): String =
    if (minutes < 60) "${minutes}分钟"
    else "${minutes / 60}小时" + (if (minutes % 60 > 0) "${minutes % 60}分钟" else "")

private fun computeCourseStatus(
    courses: List<CourseBlock>,
    hidden: Set<String>,
    today: LocalDate,
    now: LocalTime,
    termStart: LocalDate,
    termWeeks: Int,
    pts: List<PeriodTime>,
    /** 调课 / 停课规则：不传的话「下一节课」卡片会和网格对不上 */
    adjustments: List<com.schedule.rachelding.data.model.CourseAdjustment> = emptyList(),
): CourseStatus? {
    if (courses.isEmpty() || pts.isEmpty()) return null
    val realWeek = TermCalculator.weekOf(termStart, today)
    val inTerm = !today.isBefore(termStart) && realWeek <= termWeeks

    /**
     * 某一天实际要上的课。
     *
     * ★ 这里是「调课 / 停课」唯一生效点。
     *   课表网格、下一节课卡片、今日时间轴全部走这个函数，
     *   所以只要在这一层套上调整规则，所有展示就自动一致 ——
     *   不用在每个 UI 里各写一遍，也不会出现网格改了、卡片没改。
     *
     * applyAdjustments 会：剔除被停课/被移走的原条目，
     * 并把调课后的目标位置作为新条目追加（只在该周出现）。
     */
    /**
     * 某天所有格子，含「已停课/已调走」的占位。
     *
     * 课表网格用它 —— 占位必须画出来，否则课"消失"后点不到、也撤销不了。
     */
    fun daySlots(day: LocalDate, week: Int): List<com.schedule.rachelding.data.model.ScheduleSlot> {
        // ⚠ 这里不能先按 dayOfWeek 过滤再调 applyAdjustments。
        //
        //   调课会把一门课从 A 日挪到 B 日。applyAdjustments 内部靠
        //       courses.firstOrNull { it.stableKey == m.courseKey }
        //   去找「被调走的那门课」并生成新位置条目。
        //   如果传进去的 courses 已经按当天过滤过，那么查 B 日格子时
        //   那门课根本不在列表里 → 找不到 → 新位置不追加
        //   → 调课目标日永远看不到这节课（原实现的实际 bug）。
        //
        //   正确顺序：先用**全周**课程套规则，再按 dayOfWeek 筛结果。
        //   hiddenCourses 是全周层面的「永久隐藏」，可以先滤，不影响调课查找 ——
        //   但要注意：被隐藏的课被调走后，新位置 stableKey 与原位不同，
        //   若用户只隐藏了原位，调课后仍会出现。这是可接受的语义（隐藏的是那个格子）。
        val base = courses.filter { week in it.weeks && it.stableKey !in hidden }
        return com.schedule.rachelding.data.model.applyAdjustments(
            courses = base,
            adjustments = adjustments,
            week = week,
        )
            .filter { it.course.dayOfWeek == day.dayOfWeek.value && week in it.course.weeks }
            .sortedBy { it.course.startClock(pts) }
    }

    /**
     * 某天**实际上要上**的课（不含占位）。
     *
     * 「下一节课」卡片、今日时间轴用它 —— 这些是业务判断，
     * 已停课的不能算成"要上课"。
     */
    fun dayCourses(day: LocalDate, week: Int): List<CourseBlock> =
        daySlots(day, week).filter { !it.isPlaceholder }.map { it.course }

    // 卡片上「周一 第2-3节」这两个信息来自课表格子本身，用户对着课表能立刻定位
    fun dayPeriodOf(day: LocalDate, c: CourseBlock): String {
        val wd = "一二三四五六日"[day.dayOfWeek.value - 1]
        val start = c.startPeriod
        val end = c.endPeriod
        val period = if (end > start) "第${start}-${end}节" else "第${start}节"
        return "周$wd $period"
    }

    if (inTerm) {
        val list = dayCourses(today, realWeek)
        for (c in list) {
            val st = c.startClock(pts)
            val en = c.endClock(pts)
            if (st != null && en != null && !now.isBefore(st) && now.isBefore(en)) {
                val mins = java.time.Duration.between(now, en).toMinutes().coerceAtLeast(0)
                return CourseStatus(
                    if (c.exam != null) "考试中 · 还有${durationText(mins)}结束" else "正在上课 · 还有${durationText(mins)}下课", c.name, "$st–$en", c.place,
                    teacher = c.teacher,
                    dayPeriod = dayPeriodOf(today, c),
                    autoFocus = true,
                )
            }
        }
        for (c in list) {
            val st = c.startClock(pts) ?: continue
            if (now.isBefore(st)) {
                val mins = java.time.Duration.between(now, st).toMinutes()
                return CourseStatus(
                    "下一节课 · ${durationText(mins)}后", c.name, "$st–${c.endClock(pts)}", c.place,
                    teacher = c.teacher,
                    dayPeriod = dayPeriodOf(today, c),
                    autoFocus = mins <= 30,
                )
            }
        }
    }
    for (d in 1..7L) {
        val day = today.plusDays(d)
        val week = TermCalculator.weekOf(termStart, day)
        if (week < 1 || week > termWeeks) continue
        val first = dayCourses(day, week).firstOrNull() ?: continue
        val st = first.startClock(pts) ?: continue
        val dayLabel = if (d == 1L) "明天" else "周${"一二三四五六日"[day.dayOfWeek.value - 1]}"
        return CourseStatus(
            "下一节课 · $dayLabel $st", first.name, "$st–${first.endClock(pts)}", first.place,
            teacher = first.teacher,
            dayPeriod = dayPeriodOf(day, first),
        )
    }
    return if (inTerm) CourseStatus("今日课程已结束", "近期无更多课程", "", "")
    else CourseStatus("假期中", "暂无课程安排", "", "")
}

/**
 * 进入画布排课模式：
 * - 从「课表异动」进来时，通知里写明的新时间直接作为幽灵块涂在课表上，用户确认即可；
 *   互调 / 停课 / 待确认的原文没写新时间，就留一个空格让他自己点。
 * - 从「+ 添加课程」进来时，自动找当天最近的一个空位作为起点。
 */
private fun buildArrangeState(
    change: com.schedule.rachelding.data.xuexitong.ScheduleChange?,
    courses: List<CourseBlock>,
    termWeeks: Int,
    termStart: LocalDate,
    /** 进入排课那一刻课表正在显示第几周，供「本周」快捷使用 */
    visibleWeek: Int,
): ArrangeState {
    val known = change != null && change.applicable
    val day = if (known) change?.toDate?.dayOfWeek?.value else null
    val start = if (known) change?.toStartPeriod else null
    val end = if (known) change?.toEndPeriod else null
    val slot = if (day != null && start != null) {
        ArrangeSlot(day, start, (end ?: start).coerceAtLeast(start))
    } else {
        // 没有指定时间：从今天这一列往下找一段两节的空位
        val todayDay = TermCalculator.today().dayOfWeek.value
        firstFreeSlot(courses, todayDay)
    }
    // 预填周次：任何时候都要给出「当前周」，不能因为不是调课通知就传 null。
    // 旧写法只在 known（来自调课通知）时才算周次，从「+ 添加课程」进来时
    // prefillWeek=null → ArrangeState 里回落到 startWeek=1 / endWeek=termWeeks，
    // 于是面板永远默认勾中「1-19周」，想只加「本周」得自己翻出隐藏的逐周网格。
    // 现在无通知时按今天推算，用户点进来默认就是本周。
    val week = TermCalculator.weekOf(
        termStart,
        if (known) change?.toDate ?: TermCalculator.today() else TermCalculator.today(),
    ).coerceIn(1, termWeeks)
    return ArrangeState(
        courses = courses,
        termWeeks = termWeeks,
        prefillName = change?.courseName.orEmpty(),
        prefillPlace = if (known) change?.place.orEmpty() else "",
        prefillSlots = listOf(slot),
        prefillWeek = week,
        // 「本周」= 屏幕上正在显示的那一周，不是今天所在的周
        visibleWeek = visibleWeek.coerceIn(1, termWeeks),
    )
}

/** 从指定那天开始，找第一段没被占用的两节课 */
private fun firstFreeSlot(courses: List<CourseBlock>, preferredDay: Int): ArrangeSlot {
    val days = listOf(preferredDay, 1, 3, 5, 2, 4, 6, 7).map { ((it - 1) % 7) + 1 }.distinct()
    for (d in days) {
        for (s in 1..11 step 2) {
            val e = s + 1
            val clash = courses.any { c ->
                c.dayOfWeek == d && !(e < c.startPeriod || s > c.endPeriod)
            }
            if (!clash) return ArrangeSlot(d, s, e)
        }
    }
    return ArrangeSlot(preferredDay, 1, 2)
}
