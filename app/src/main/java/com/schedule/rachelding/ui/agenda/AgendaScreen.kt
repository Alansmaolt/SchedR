package com.schedule.rachelding.ui.agenda

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.TermSpec
import com.schedule.rachelding.data.WeatherRepository
import com.schedule.rachelding.data.local.PowerStore
import com.schedule.rachelding.data.local.mergedCourses
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.data.model.endClock
import com.schedule.rachelding.data.model.forSchool
import com.schedule.rachelding.data.model.onDate
import com.schedule.rachelding.data.model.startClock
import com.schedule.rachelding.data.xuexitong.NoticeExtract
import com.schedule.rachelding.data.xuexitong.TaskItem
import com.schedule.rachelding.data.xuexitong.TaskStatus
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.CdsRollingText
import com.schedule.rachelding.ui.common.MainDockInset
import com.schedule.rachelding.ui.common.PageTopBarSlot
import com.schedule.rachelding.ui.common.SyncGlassBarScrim
import com.schedule.rachelding.ui.common.cdsPress
import com.schedule.rachelding.ui.common.cdsStaggerReveal
import com.schedule.rachelding.ui.common.cdsTopSpecular
import com.schedule.rachelding.ui.common.rememberAppHaptics
import com.schedule.rachelding.ui.stats.StatsCalculator
import com.schedule.rachelding.ui.theme.AccentAmber
import com.schedule.rachelding.ui.theme.AccentGlow
import com.schedule.rachelding.ui.theme.AccentOnColor
import com.schedule.rachelding.ui.theme.AppFontStyle
import com.schedule.rachelding.ui.theme.CardGlassTint
import com.schedule.rachelding.ui.theme.ColdStartState
import com.schedule.rachelding.ui.theme.FillSubtle
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.HeroDigitFamily
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.MonoTabularStyle
import com.schedule.rachelding.ui.theme.SkyInkPrimary
import com.schedule.rachelding.ui.theme.SkyInkSecondary
import com.schedule.rachelding.ui.theme.ThemePreference
import com.schedule.rachelding.ui.theme.WellBg
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsCard
import com.schedule.rachelding.ui.theme.cds.CdsDotMode
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsStatusDot
import com.schedule.rachelding.ui.theme.cds.CdsType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 今日页：精密 Hero 焦点仪 + 条件式此刻信号条 + 可编辑自适应 Bento 看板。
 *
 * 自上而下：
 *   顶栏（品牌 + 周次 / 消息中心铃铛 + 我的）
 *   Hero（逐位滚轮倒计时 + 可翻转当日进程表盘 + 可展开当前课详情 + 细进度条）
 *   条件式此刻信号条（仅命中急事时浮现，平时零占位）
 *   可编辑 Bento 模块（今/明课程板手风琴展开、落单半宽卡自动扩展为宽版）
 */

private const val TICK_MILLIS = 10_000L

private val WEEKDAY_CHARS = listOf("一", "二", "三", "四", "五", "六", "日")
private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")

/** 进程级开机唤醒标记：只在冷启动首次进入今日页时播一次，切 Tab 回来不重播 */
private var todayWakePlayedThisProcess = false

private data class TodayHeroModel(
    val eyebrow: String,
    val figure: String,
    val unit: String,
    val courseName: String,
    val courseMeta: String,
    val isLive: Boolean,
    val isFullClock: Boolean,
    val periodLabel: String? = null,
    val progress: Float? = null,
    val focusCourse: CourseBlock? = null,
    val timeRange: String = "",
)

private data class SmartSignal(
    val id: String,
    val label: String,
    val accent: Color,
    val onClick: () -> Unit,
)

private enum class TodayItemState { Past, Active, Next, Future }

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AgendaScreen(
    viewModel: MainViewModel,
    xuexitongModel: com.schedule.rachelding.ui.xuexitong.XuexitongViewModel,
    /** 常用应用点击：id → 由 MainScaffold 决定切到哪个 tab / 哪一栏 */
    onQuickAction: (String) -> Unit = {},
    /** 右上角「我的」：打开个人中心 */
    onOpenProfile: () -> Unit = {},
    /** 右上角「消息中心」：打开学习通通知中心 */
    onOpenNoticeCenter: () -> Unit = {},
    /** 「待办作业」卡片：打开作业页 */
    onOpenHomework: () -> Unit = {},
    /** 「快递」卡片：打开快递页 */
    onOpenExpress: () -> Unit = {},
    /** 「快递」卡片内「亮码」：直达身份码页 */
    onOpenExpressCode: () -> Unit = {},
    /** 「电费」卡片：打开电费页 */
    onOpenPower: () -> Unit = {},
    /** 「成绩」卡片：打开学习页成绩栏 */
    onOpenGrades: () -> Unit = {},
    /** 「考试」卡片：打开学习页考试栏 */
    onOpenExams: () -> Unit = {},
    /** 「校园天气」卡片：打开天气详情页 */
    onOpenWeather: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberAppHaptics()

    var now by remember { mutableStateOf(LocalTime.now()) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                now = LocalTime.now()
                today = LocalDate.now()
                nowMillis = System.currentTimeMillis()
                delay(TICK_MILLIS)
            }
        }
    }

    // 开机唤醒：冷启动遮罩淡出瞬间触发一次错峰编排；之后切 Tab 回来直接处于就绪终态
    var wakeVisible by remember { mutableStateOf(todayWakePlayedThisProcess) }
    LaunchedEffect(ColdStartState.revealed) {
        if (!wakeVisible && (ColdStartState.revealed || !CdsReduceMotion.enabled)) {
            wakeVisible = true
            todayWakePlayedThisProcess = true
        }
    }

    val pts = settings.periodTimes()
    val termSpec = state.term
        ?: state.schedule?.let { TermSpec(it.xnm, it.term) }
        ?: TermSpec(TermCalculator.autoTerm().xnm, TermCalculator.autoTerm().term)
    val termStart: LocalDate = settings.termStartFor(termSpec)
    val visibleCourses = remember(state.schedule, settings, termStart, state.courseAdjustments) {
        com.schedule.rachelding.data.local.EffectiveCourses.semester(
            settings,
            mergedCourses(state.schedule, settings, termStart),
            state.courseAdjustments,
        )
    }
    val week = TermCalculator.rawWeekOf(termStart, today)
    val inTerm = week in 1..settings.termWeeks
    val holidays = remember(context, today) {
        com.schedule.rachelding.notify.ClassAlarm.holidayOffDates(context, today, 8)
    }
    val todayCourses = remember(visibleCourses, today, termStart, settings, holidays) {
        if (today in holidays) emptyList()
        else com.schedule.rachelding.data.local.EffectiveCourses.onDay(visibleCourses, today, termStart, settings)
    }
    val tomorrow = remember(today) { today.plusDays(1) }
    val tomorrowCourses = remember(visibleCourses, tomorrow, termStart, settings, holidays) {
        if (tomorrow in holidays) emptyList()
        else com.schedule.rachelding.data.local.EffectiveCourses.onDay(visibleCourses, tomorrow, termStart, settings)
    }
    val termWeeks = settings.termWeeks.coerceAtLeast(1)
    val clampedWeek = week.coerceIn(1, termWeeks)
    val weeklyLessons = remember(visibleCourses, termWeeks) {
        val counts = IntArray(termWeeks.coerceAtLeast(1))
        for (c in visibleCourses) {
            val l = (c.endPeriod - c.startPeriod + 1).coerceAtLeast(1)
            for (w in c.weeks) {
                if (w in 1..counts.size) counts[w - 1] += l
            }
        }
        counts.toList()
    }
    val termProgress = remember(visibleCourses, clampedWeek, termWeeks) {
        StatsCalculator.semesterProgress(visibleCourses, clampedWeek, termWeeks)
    }

    val hero = remember(
        visibleCourses, todayCourses, today, now, termStart, termWeeks, pts, holidays,
    ) {
        computeTodayHero(visibleCourses, todayCourses, today, now, termStart, termWeeks, pts, holidays)
    }

    // ── 待办：与 youwu 同口径 —— 从学习通通知抽任务（作业 + 考试），排除已手动完成的
    val xuexitong by xuexitongModel.state.collectAsStateWithLifecycle()
    val activeTasks = remember(xuexitong.tasks, xuexitong.doneTaskKeys, nowMillis) {
        xuexitong.tasks.filter {
            it.key !in xuexitong.doneTaskKeys &&
                NoticeExtract.statusOf(it.deadlineMillis, nowMillis) != TaskStatus.CLOSED
        }.sortedBy { it.deadlineMillis ?: Long.MAX_VALUE }
    }
    val pendingTodos = activeTasks.size
    val urgentTodos = remember(activeTasks, nowMillis) {
        activeTasks.count { NoticeExtract.statusOf(it.deadlineMillis, nowMillis) == TaskStatus.URGENT }
    }

    var moduleState by remember { mutableStateOf(TodayModuleState(emptyList(), TodayModule.ALL.toSet())) }
    LaunchedEffect(context) { moduleState = withContext(Dispatchers.IO) { loadTodayModules(context) } }
    val express = rememberExpressCard(TodayModule.EXPRESS !in moduleState.hidden)
    val power = rememberPowerCard(TodayModule.POWER !in moduleState.hidden)
    val studyCards = rememberStudyCards(settings, moduleState.hidden)
    var weather by remember(settings.weatherLat, settings.weatherLon, settings.weatherCity) {
        mutableStateOf<WeatherRepository.WeatherNow?>(null)
    }
    var weatherBusy by remember { mutableStateOf(false) }
    var weatherSheenTick by remember { mutableIntStateOf(0) }
    var homeworkSheenTick by remember { mutableIntStateOf(0) }
    var powerSheenTick by remember { mutableIntStateOf(0) }
    var globalRefreshing by remember { mutableStateOf(false) }
    if (TodayModule.WEATHER !in moduleState.hidden) {
        LaunchedEffect(settings.weatherLat, settings.weatherLon, settings.weatherCity) {
            weather = WeatherRepository.fetch(context = context, settings = settings)
        }
    }

    fun triggerGlobalRefresh() {
        if (globalRefreshing) return
        val refreshWeather = TodayModule.WEATHER !in moduleState.hidden
        val refreshPower = TodayModule.POWER !in moduleState.hidden
        globalRefreshing = true
        if (refreshWeather) weatherBusy = true
        scope.launch {
            try {
                coroutineScope {
                    val weatherJob = if (refreshWeather) {
                        async {
                            val fresh = withTimeoutOrNull(18_000L) {
                                runCatching {
                                    WeatherRepository.fetch(
                                        context = context,
                                        settings = settings,
                                        allowLocation = true,
                                        force = true,
                                    )
                                }.getOrNull()
                            }
                            weatherBusy = false
                            if (fresh != null) {
                                weather = fresh
                                weatherSheenTick++
                            }
                        }
                    } else null

                    val homeworkJob = async {
                        val ok = withTimeoutOrNull(18_000L) {
                            runCatching { xuexitongModel.refreshAndAwait(silent = true) }.getOrDefault(false)
                        } == true
                        if (ok) homeworkSheenTick++
                    }

                    val powerJob = if (refreshPower) {
                        async {
                            val ok = withTimeoutOrNull(18_000L) {
                                runCatching { PowerStore.refreshSilent(context) }.getOrDefault(false)
                            } == true
                            if (ok) powerSheenTick++
                        }
                    } else null

                    weatherJob?.await()
                    homeworkJob.await()
                    powerJob?.await()
                }
            } finally {
                weatherBusy = false
                globalRefreshing = false
                haptics.confirm()
            }
        }
    }

    val allManualExams = remember(settings.manualExams, settings.schoolExams, settings.baseUrl) {
        (settings.manualExams.forSchool(settings.baseUrl) + settings.schoolExams)
            .distinctBy { Triple(it.course.filterNot(Char::isWhitespace), it.day, it.start) }
    }

    // 条件式「此刻信号条」：只聚合真正高时效的 1~2 条提醒，无急事时零占位
    val rainHit = remember(weather?.rain15m) { weather?.rain15m.orEmpty().indexOfFirst { it > 0.05f } }
    val urgentExamDays = remember(studyCards.exams, allManualExams, today) {
        var minDays = Long.MAX_VALUE
        studyCards.exams.forEach { e ->
            if (e.startAt > 0L) {
                val d = java.time.Instant.ofEpochMilli(e.startAt)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                val diff = ChronoUnit.DAYS.between(today, d)
                if (diff in 0..1 && diff < minDays) minDays = diff
            }
        }
        allManualExams.forEach { m ->
            val diff = ChronoUnit.DAYS.between(today, m.date)
            if (diff in 0..1 && diff < minDays) minDays = diff
        }
        minDays.takeIf { it <= 1L }
    }
    val smartSignals = remember(rainHit, weather, urgentTodos, power.light, express.count, urgentExamDays) {
        buildList {
            if (urgentTodos > 0) {
                add(SmartSignal("urgent_hw", "$urgentTodos 项 24H 急件", CdsRole.danger, onOpenHomework))
            }
            if (rainHit >= 0 || (weather != null && weather!!.code in 51..99)) {
                val lbl = when {
                    rainHit == 0 || (rainHit < 0 && weather!!.code in 51..99) -> "正在下雨 · 带伞"
                    else -> "${rainHit * 15}M 后有雨"
                }
                add(SmartSignal("rain", lbl, CdsRole.info) { onOpenWeather() })
            }
            val lightKwh = power.light
            if (lightKwh != null && lightKwh < 10.0) {
                add(SmartSignal("power", "照明 %.1f° 偏低".format(java.util.Locale.US, lightKwh), CdsRole.danger, onOpenPower))
            }
            if (express.count > 0) {
                add(SmartSignal("express", "${express.count} 件快递待取", AccentAmber, onOpenExpress))
            }
            if (urgentExamDays != null) {
                val lbl = if (urgentExamDays == 0L) "今天有考试" else "明天有考试"
                add(SmartSignal("exam", lbl, CdsRole.warning, onOpenExams))
            }
        }.take(2)
    }

    // 右上角铃铛红点：学习通有未读，或 24 小时内有到期的待办（作业 / 考试）
    val hasBadge = xuexitong.unreadCount > 0 || urgentTodos > 0

    // ── 模块编辑状态
    var editing by remember { mutableStateOf(false) }
    var moduleTick by remember { mutableIntStateOf(0) }

    val dayChar = WEEKDAY_CHARS[(today.dayOfWeek.value - 1).coerceIn(0, 6)]
    val remainingTodayCount = remember(todayCourses, pts, now) {
        todayCourses.count { c ->
            val end = c.endClock(pts)
            end == null || !now.isAfter(end)
        }
    }
    val scrollState = rememberScrollState()
    SyncGlassBarScrim(scrollState)
    var dragKey by remember { mutableStateOf<String?>(null) }

    val headerDividerAlpha by animateFloatAsState(
        targetValue = if (scrollState.value > 16) 1f else 0f,
        animationSpec = CdsMotion.snap(),
        label = "agenda-header-divider",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding(),
    ) {
        val headerBackdrop = com.kyant.backdrop.backdrops.rememberCanvasBackdrop {
            drawRect(brush = appBackground())
        }
        // 顶部固定栏：完整保留 SchedR by RachelDing 品牌主标；
        // 向下滑过 Hero 后，副标题平滑衔接为实时课程动态。
        val scrolledPastHero = scrollState.value >= 160
        PageTopBarSlot(
            backdrop = headerBackdrop,
            onOpenProfile = onOpenProfile,
            trailing = {
                com.schedule.rachelding.ui.common.GlassIconButton(
                    icon = CdsIcons.Notifications,
                    contentDescription = "消息中心",
                    onClick = onOpenNoticeCenter,
                    backdrop = headerBackdrop,
                    badgeDot = hasBadge,
                )
            },
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "SchedR",
                        fontSize = 31.sp,
                        lineHeight = 36.sp,
                        letterSpacing = (-0.6).sp,
                        fontWeight = FontWeight.Bold,
                        color = SkyInkPrimary,
                    )
                    Spacer(Modifier.width(CdsSpace.sm))
                    Text(
                        "by RachelDing",
                        fontSize = CdsType.caption,
                        color = SkyInkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                val subMeta = buildString {
                    if (inTerm) append("第 $week 周 ")
                    append("周$dayChar")
                    if (today in holidays) {
                        append(" · 放假")
                    } else if (todayCourses.isNotEmpty()) {
                        if (remainingTodayCount > 0) append(" · 剩 $remainingTodayCount 节")
                        else append(" · 今日已完课")
                    }
                }
                val liveMiniMeta = remember(hero) {
                    if (hero.courseName.isNotBlank() && hero.figure != "--") {
                        val unitStr = if (hero.unit == "MIN") "m" else ""
                        "${hero.eyebrow} ${hero.figure}$unitStr · ${hero.courseName}"
                    } else subMeta
                }
                AnimatedContent(
                    targetState = scrolledPastHero,
                    transitionSpec = {
                        if (!CdsReduceMotion.enabled) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        else fadeIn(CdsMotion.base()) togetherWith fadeOut(CdsMotion.snap())
                    },
                    label = "header-sub-morph",
                ) { compact ->
                    Text(
                        if (compact) liveMiniMeta else subMeta,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (compact && hero.isLive) AccentAmber else SkyInkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (headerDividerAlpha > 0.01f) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = Hairline.copy(alpha = 0.55f * headerDividerAlpha),
            )
        }

        // 编辑态吸顶工作台：支持一键套用 3 套布局预设（效率全览 / 壁纸留白 / 极简专注）+ 拖拽排序
        AnimatedVisibility(
            visible = editing,
            enter = expandVertically(CdsMotion.formSlide()) + fadeIn(CdsMotion.base()),
            exit = shrinkVertically(CdsMotion.base()) + fadeOut(CdsMotion.snap()),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.xs)
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(CardGlassTint)
                    .cdsTopSpecular()
                    .border(0.5.dp, CdsBorder.hairline, RoundedCornerShape(CdsRadius.xl))
                    .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "按住拖动排序 · 点 × 隐藏 · 可选布局预设",
                        fontSize = CdsType.caption,
                        color = InkMid,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = {
                        haptics.confirm()
                        editing = false
                        saveTodayModules(context, moduleState)
                    }) {
                        Text("完成", fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold, color = AccentAmber)
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TodayLayoutPreset.entries.forEach { preset ->
                        val active = moduleState.heroSpacerDp == preset.heroSpacerDp &&
                            (preset != TodayLayoutPreset.Focus || TodayModule.TERM in moduleState.hidden) &&
                            (preset == TodayLayoutPreset.Focus || moduleState.hidden.isEmpty())
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(CdsRadius.lg))
                                .background(
                                    if (active) AccentAmber.copy(alpha = 0.16f)
                                    else WellBg.copy(alpha = 0.65f),
                                )
                                .border(
                                    width = if (active) 1.dp else 0.5.dp,
                                    color = if (active) AccentAmber.copy(alpha = 0.7f) else CdsBorder.hairline,
                                    shape = RoundedCornerShape(CdsRadius.lg),
                                )
                                .cdsPress {
                                    moduleState = applyTodayPreset(preset)
                                    moduleTick++
                                    saveTodayModules(context, moduleState)
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                preset.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) AccentAmber else InkDark,
                                maxLines = 1,
                            )
                            Text(
                                preset.desc,
                                fontSize = 9.5.sp,
                                color = InkGray,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        val heroTopBreath by animateDpAsState(
            targetValue = if (editing) 10.dp else (14 + moduleState.heroSpacerDp).dp,
            animationSpec = CdsMotion.formSlide(),
            label = "hero-top-breath",
        )
        val todayDoneForHero = remember(todayCourses, pts, now) {
            todayCourses.isNotEmpty() && todayCourses.all { c ->
                val e = c.endClock(pts)
                e != null && now.isAfter(e)
            }
        }
        val eveningDigest = remember(todayDoneForHero, todayCourses, tomorrowCourses, weather, urgentTodos, express.count) {
            if (!todayDoneForHero && todayCourses.isNotEmpty()) null
            else buildList {
                val tmrDay = weather?.daily?.getOrNull(1)
                if (tmrDay != null) {
                    val rainPart = if (tmrDay.rainProb >= 40) "·降水${tmrDay.rainProb}%" else ""
                    add("明日 ${tmrDay.desc} ${tmrDay.tempMin}°/${tmrDay.tempMax}°$rainPart")
                }
                if (urgentTodos > 0) add("$urgentTodos 项急件作业")
                if (express.count > 0) add("${express.count} 件快递待取")
            }.take(2).joinToString("  ·  ").ifBlank { null }
        }

        PullToRefreshBox(
            isRefreshing = globalRefreshing && !editing,
            onRefresh = { if (!editing) triggerGlobalRefresh() },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState, enabled = dragKey == null)
                .padding(horizontal = CdsSpace.lg),
        ) {
            Spacer(Modifier.height(heroTopBreath))

            TodayHeroSection(
                hero = hero,
                nowClock = now,
                todayCourses = todayCourses,
                pts = pts,
                scrollOffset = scrollState.value,
                eveningDigest = eveningDigest,
                wakeVisible = wakeVisible,
                onOpenSchedule = { viewModel.setTab(0) },
                modifier = Modifier.cdsStaggerReveal(wakeVisible, index = 0, riseDp = 8.dp),
            )

            // 条件式此刻信号条：有急事柔和浮现，无急事占 0px
            AnimatedVisibility(
                visible = smartSignals.isNotEmpty() && !editing,
                enter = expandVertically(CdsMotion.formSlide()) + fadeIn(CdsMotion.base()),
                exit = shrinkVertically(CdsMotion.snap()) + fadeOut(CdsMotion.fast()),
            ) {
                SmartContextStrip(
                    signals = smartSignals,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            Spacer(Modifier.height(16.dp))

            // ── 模块列表（按用户顺序 + 隐藏集合渲染）
            val hidden = moduleState.hidden
            val visible = moduleState.order.filter { it !in hidden }
            fun deleteModule(id: String) {
                moduleState = moduleState.copy(hidden = moduleState.hidden + id)
                moduleTick++
            }
            fun isHalfWidth(id: String): Boolean = isHalfWidthModule(id)
            data class ModuleRow(val key: String, val ids: List<String>)
            val rows = remember(visible) {
                val out = ArrayList<ModuleRow>()
                var k = 0
                while (k < visible.size) {
                    val id = visible[k]
                    if (isHalfWidth(id) && k + 1 < visible.size && isHalfWidth(visible[k + 1])) {
                        out += ModuleRow("$id+${visible[k + 1]}", listOf(id, visible[k + 1]))
                        k += 2
                    } else {
                        out += ModuleRow(id, listOf(id))
                        k++
                    }
                }
                out
            }

            @Composable
            fun HalfCard(id: String, modifier: Modifier, wide: Boolean = false) {
                val cardH = if (wide) 128.dp else 144.dp
                when (id) {
                    TodayModule.WEATHER -> WeatherCard(
                        modifier = modifier.height(cardH),
                        weather = weather,
                        busy = weatherBusy,
                        sheenTick = weatherSheenTick,
                        wide = wide,
                        onOpenDetail = onOpenWeather,
                    )
                    TodayModule.HOMEWORK -> HomeworkCard(
                        modifier = modifier.height(cardH),
                        pendingCount = pendingTodos,
                        urgentCount = urgentTodos,
                        previewTasks = activeTasks.take(2),
                        sheenTick = homeworkSheenTick,
                        wide = wide,
                        onClick = onOpenHomework,
                    )
                    TodayModule.GRADES -> TodayGradesCard(
                        scores = studyCards.grades,
                        modifier = modifier.height(cardH),
                        sheenTick = 0,
                        wide = wide,
                        onClick = onOpenGrades,
                    )
                    TodayModule.EXAMS -> TodayExamsCard(
                        urpExams = studyCards.exams,
                        manualExams = allManualExams,
                        modifier = modifier.height(cardH),
                        sheenTick = 0,
                        wide = wide,
                        onClick = onOpenExams,
                    )
                }
            }

            /** 整宽模块（课程板 / 学期仪表盘 / 快递 / 电费） */
            @Composable
            fun FullCard(id: String) {
                when (id) {
                    TodayModule.COURSE -> TodayCourseBoard(
                        todayCourses = todayCourses,
                        tomorrowCourses = tomorrowCourses,
                        pts = pts,
                        now = now,
                        inTerm = inTerm,
                        hero = hero,
                        tomorrowIsHoliday = tomorrow in holidays,
                        sheenTick = 0,
                        onOpenSchedule = { viewModel.setTab(0) },
                    )
                    TodayModule.TERM -> TodayTermDashboardCard(
                        progress = termProgress,
                        weeklyLessons = weeklyLessons,
                        currentWeek = clampedWeek,
                        termWeeks = termWeeks,
                        wakeVisible = wakeVisible,
                    )
                    TodayModule.EXPRESS -> TodayExpressCard(
                        count = express.count,
                        at = express.at,
                        partial = express.partial,
                        fromPage = express.fromPage,
                        previews = express.previews,
                        sheenTick = 0,
                        onClick = onOpenExpress,
                        onOpenCode = onOpenExpressCode,
                    )
                    TodayModule.POWER -> TodayPowerCard(
                        kwh = power.light,
                        air = power.air,
                        airBound = power.airBound,
                        points = power.points,
                        airPoints = power.airPoints,
                        sheenTick = powerSheenTick,
                        wakeVisible = wakeVisible,
                        onClick = onOpenPower,
                    )
                    else -> {}
                }
            }

            @Composable
            fun ModuleRowView(row: ModuleRow, rowIdx: Int, modifier: Modifier = Modifier) {
                TodayModuleFrame(
                    editing = editing,
                    index = rowIdx,
                    onLongPress = { editing = true },
                    onDelete = {
                        val ids = row.ids
                        moduleState = moduleState.copy(hidden = moduleState.hidden + ids)
                        moduleTick++
                    },
                    modifier = modifier.cdsStaggerReveal(wakeVisible, index = rowIdx + 1, riseDp = 12.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when {
                            row.ids.size == 2 -> {
                                HalfCard(row.ids[0], Modifier.weight(1f), wide = false)
                                HalfCard(row.ids[1], Modifier.weight(1f), wide = false)
                            }
                            isHalfWidth(row.ids[0]) -> {
                                // 落单半宽卡自动扩展为宽版布局，彻底消灭半屏白洞
                                HalfCard(row.ids[0], Modifier.fillMaxWidth(), wide = true)
                            }
                            else -> FullCard(row.ids[0])
                        }
                    }
                }
            }

            fun commitOrder(newVisible: List<String>) {
                val hiddenPart = moduleState.order.filter { it in moduleState.hidden }
                moduleState = moduleState.copy(order = newVisible + hiddenPart)
                moduleTick++
            }

            if (editing) {
                ReorderBoard(
                    ids = visible,
                    modifier = Modifier.fillMaxWidth(),
                    onOrderChange = { next -> commitOrder(next) },
                    onDragActiveChange = { active -> dragKey = if (active) "modules" else null },
                    onDrop = { saveTodayModules(context, moduleState) },
                ) { id, draggingCard ->
                    TodayModuleFrame(
                        editing = true,
                        index = visible.indexOf(id).coerceAtLeast(0),
                        onLongPress = {},
                        onDelete = { deleteModule(id) },
                        dragging = draggingCard,
                    ) {
                        if (isHalfWidth(id)) HalfCard(id, Modifier.fillMaxWidth(), wide = false)
                        else FullCard(id)
                    }
                }
                Spacer(Modifier.height(14.dp))
            } else {
                for ((rowIdx, row) in rows.withIndex()) {
                    ModuleRowView(row = row, rowIdx = rowIdx, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(14.dp))
                }
            }

            // ── 被删掉的模块：编辑态用 FlowRow 自动换行，彻底修复多模块横向溢出截断
            AnimatedVisibility(
                visible = editing && TodayModule.ALL.any { it in hidden },
                enter = expandVertically(CdsMotion.formSlide()) + fadeIn(CdsMotion.base()),
                exit = shrinkVertically(CdsMotion.snap()) + fadeOut(CdsMotion.fast()),
            ) {
                val missing = TodayModule.ALL.filter { it in hidden }
                Column(Modifier.fillMaxWidth().padding(top = CdsSpace.xs, bottom = CdsSpace.sm)) {
                    Text("添加模块", fontSize = CdsType.bodySm, color = InkMid, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(CdsSpace.sm))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                        verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                    ) {
                        missing.forEach { id ->
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(CdsRadius.pill))
                                    .background(CardGlassTint)
                                    .border(0.5.dp, CdsBorder.hairline, RoundedCornerShape(CdsRadius.pill))
                                    .cdsPress(onClick = {
                                        moduleState = moduleState.copy(hidden = hidden - id)
                                        moduleTick++
                                    })
                                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(CdsIcons.Add, null, tint = AccentAmber, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(TodayModule.label(id), fontSize = CdsType.caption, color = InkDark)
                            }
                        }
                    }
                }
            }

            // 页面最底部低存在感「自定义今日模块」入口（不抢眼，同时保留长按触发）
            if (!editing) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(CdsRadius.pill))
                            .background(WellBg.copy(alpha = 0.55f))
                            .border(0.5.dp, CdsBorder.hairline.copy(alpha = 0.65f), RoundedCornerShape(CdsRadius.pill))
                            .cdsPress(onClick = { editing = true })
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(CdsIcons.Edit, null, tint = InkGray, modifier = Modifier.size(12.dp))
                        Text("编辑今日模块", fontSize = 11.5.sp, color = InkGray)
                    }
                }
            }

            Spacer(Modifier.height(MainDockInset + 16.dp))
        }
        }
    }
}

// ---------------------------------------------------------------- 条件式此刻信号条

@Composable
private fun SmartContextStrip(
    signals: List<SmartSignal>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        signals.forEach { sig ->
            val pillShape = RoundedCornerShape(CdsRadius.pill)
            Row(
                modifier = Modifier
                    .clip(pillShape)
                    .background(CardGlassTint)
                    .cdsTopSpecular()
                    .border(0.6.dp, sig.accent.copy(alpha = 0.32f), pillShape)
                    .cdsPress(onClick = sig.onClick)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CdsStatusDot(
                    color = sig.accent,
                    size = 6.dp,
                    mode = CdsDotMode.Breathing,
                )
                Text(
                    sig.label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkDark,
                    maxLines = 1,
                )
                Icon(
                    CdsIcons.ChevronRight,
                    contentDescription = null,
                    tint = InkGray,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 今日课程板（今/明轻切 + 手风琴展开）

@Composable
private fun TodayCourseBoard(
    todayCourses: List<CourseBlock>,
    tomorrowCourses: List<CourseBlock>,
    pts: List<PeriodTime>,
    now: LocalTime,
    inTerm: Boolean,
    hero: TodayHeroModel,
    tomorrowIsHoliday: Boolean,
    sheenTick: Int = 0,
    onOpenSchedule: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val todayDone = remember(todayCourses, pts, now) {
        todayCourses.isNotEmpty() && todayCourses.all { c ->
            val e = c.endClock(pts)
            e != null && now.isAfter(e)
        }
    }
    // 全天候场景自适应：今日已完课或今日无课且明日有课时，自动默认切到「明日」，不再对着空白发呆
    val preferTomorrow = (todayDone || todayCourses.isEmpty()) && tomorrowCourses.isNotEmpty()
    var showTomorrow by remember(preferTomorrow) { mutableStateOf(preferTomorrow) }
    var expandedKey by remember { mutableStateOf<String?>(null) }
    val hasActiveCourse = remember(todayCourses, pts, now) {
        todayCourses.any { c ->
            val s = c.startClock(pts)
            val e = c.endClock(pts)
            s != null && e != null && !now.isBefore(s) && !now.isAfter(e)
        }
    }

    val activeList = if (showTomorrow) tomorrowCourses else todayCourses
    val summaryText = remember(activeList, showTomorrow, pts, tomorrowIsHoliday) {
        when {
            showTomorrow && tomorrowIsHoliday -> "明日放假"
            activeList.isEmpty() -> if (showTomorrow) "明日无课" else "今日无课"
            showTomorrow -> {
                val first = activeList.first().startClock(pts)?.format(TIME_FMT)
                if (first != null) "${activeList.size} 节 · $first 首节" else "共 ${activeList.size} 节"
            }
            else -> {
                val lastEnd = activeList.mapNotNull { it.endClock(pts) }.maxOrNull()?.format(TIME_FMT)
                if (lastEnd != null) "${activeList.size} 节 · $lastEnd 结束" else "共 ${activeList.size} 节"
            }
        }
    }

    CdsCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(CdsMotion.formSlide()),
        padding = 0.dp,
        radius = CdsRadius.xxl,
        sheenKey = sheenTick.takeIf { it > 0 },
        ambientGlow = !showTomorrow && hasActiveCourse,
        ambientGlowColor = CdsRole.danger,
    ) {
        Column(Modifier.fillMaxWidth()) {
            // 顶部轻切栏：今日 / 明日 + 节奏摘要
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(CdsRadius.pill))
                        .background(WellBg.copy(alpha = 0.72f))
                        .padding(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BoardTabPill(
                        label = "今日",
                        selected = !showTomorrow,
                        dot = false,
                        onClick = {
                            if (showTomorrow) {
                                haptics.tap()
                                showTomorrow = false
                                expandedKey = null
                            }
                        },
                    )
                    BoardTabPill(
                        label = "明日",
                        selected = showTomorrow,
                        dot = !showTomorrow && todayDone && tomorrowCourses.isNotEmpty(),
                        onClick = {
                            if (!showTomorrow) {
                                haptics.tap()
                                showTomorrow = true
                                expandedKey = null
                            }
                        },
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    summaryText,
                    style = MonoTabularStyle.copy(fontSize = 11.sp, color = InkGray),
                    maxLines = 1,
                )
            }

            AnimatedContent(
                targetState = showTomorrow,
                transitionSpec = {
                    if (!CdsReduceMotion.enabled) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        fadeIn(CdsMotion.base()) togetherWith fadeOut(CdsMotion.snap())
                    }
                },
                label = "course-board-day",
            ) { isTomorrow ->
                val list = if (isTomorrow) tomorrowCourses else todayCourses
                if (list.isEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            when {
                                !inTerm -> "当前不在学期内"
                                isTomorrow && tomorrowIsHoliday -> "明天放假，好好休息"
                                isTomorrow -> "明天没有课程安排"
                                else -> "今日无课，放松一下"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = InkDark,
                        )
                        if (!isTomorrow && inTerm && hero.eyebrow.endsWith("首节") && hero.courseName.isNotBlank()) {
                            Text(
                                "${hero.eyebrow} ${hero.figure}",
                                style = MonoFontStyle(11.5.sp, InkGray),
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    val itemStates = remember(list, pts, now, isTomorrow) {
                        if (isTomorrow) List(list.size) { i -> if (i == 0) TodayItemState.Next else TodayItemState.Future }
                        else computeTodayItemStates(list, pts, now)
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                    ) {
                        list.forEachIndexed { idx, course ->
                            val startClock = course.startClock(pts)
                            val endClock = course.endClock(pts)
                            val startText = startClock?.format(TIME_FMT).orEmpty()
                            val endText = endClock?.format(TIME_FMT).orEmpty()
                            val rowKey = "${if (isTomorrow) "tmr" else "td"}#${course.stableKey}#$idx"
                            val progress = if (!isTomorrow && itemStates[idx] == TodayItemState.Active &&
                                startClock != null && endClock != null
                            ) {
                                val total = Duration.between(startClock, endClock).toMinutes().coerceAtLeast(1)
                                val done = Duration.between(startClock, now).toMinutes().coerceIn(0, total)
                                done.toFloat() / total.toFloat()
                            } else null
                            TodayCourseRow(
                                course = course,
                                startText = startText,
                                endText = endText,
                                state = itemStates[idx],
                                progress = progress,
                                isFirst = idx == 0,
                                isLast = idx == list.lastIndex,
                                expanded = expandedKey == rowKey,
                                onToggleExpand = {
                                    haptics.tap()
                                    expandedKey = if (expandedKey == rowKey) null else rowKey
                                },
                                onOpenSchedule = onOpenSchedule,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardTabPill(
    label: String,
    selected: Boolean,
    dot: Boolean,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) AccentAmber else Color.Transparent,
        animationSpec = CdsMotion.snap(),
        label = "board-tab-bg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) AccentOnColor else InkMid,
        animationSpec = CdsMotion.snap(),
        label = "board-tab-fg",
    )
    Row(
        Modifier
            .clip(RoundedCornerShape(CdsRadius.pill))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
        )
        if (dot) {
            Box(
                Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(AccentAmber),
            )
        }
    }
}

/** 等宽数字样式（用当前字体模式） */
@Composable
private fun MonoFontStyle(size: androidx.compose.ui.unit.TextUnit, color: Color) = TextStyle(
    fontFamily = when (ThemePreference.fontStyle) {
        AppFontStyle.DotMatrix -> com.schedule.rachelding.ui.theme.SpaceMonoFamily
        AppFontStyle.Normal -> com.schedule.rachelding.ui.theme.PlexMonoFamily
    },
    fontFeatureSettings = "tnum",
    fontSize = size,
    color = color,
)

// ---------------------------------------------------------------- Hero

@Composable
private fun TodayHeroSection(
    hero: TodayHeroModel,
    nowClock: LocalTime,
    todayCourses: List<CourseBlock>,
    pts: List<PeriodTime>,
    scrollOffset: Int,
    eveningDigest: String?,
    wakeVisible: Boolean,
    onOpenSchedule: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    var heroExpanded by remember { mutableStateOf(false) }
    val canExpand = hero.focusCourse != null
    val chevronRot by animateFloatAsState(
        targetValue = if (heroExpanded) 180f else 0f,
        animationSpec = CdsMotion.base(),
        label = "hero-chevron",
    )
    val animatedProgress by animateFloatAsState(
        targetValue = (hero.progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = CdsMotion.slow(),
        label = "hero-progress",
    )
    val parallax = (scrollOffset / 280f).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                if (CdsReduceMotion.enabled && parallax > 0.001f) {
                    alpha = (1f - 0.38f * parallax).coerceIn(0.6f, 1f)
                    translationY = -8.dp.toPx() * parallax
                }
            }
            .animateContentSize(CdsMotion.formSlide()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (hero.isLive) {
                        Box(
                            modifier = Modifier.size(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .clip(CircleShape)
                                    .background(AccentAmber.copy(alpha = 0.22f)),
                            )
                            CdsStatusDot(
                                color = AccentAmber,
                                size = 7.dp,
                                mode = CdsDotMode.Pulse,
                            )
                        }
                    } else {
                        Box(
                            Modifier
                                .size(7.dp)
                                .border(1.5.dp, AccentAmber.copy(alpha = 0.72f), CircleShape),
                        )
                    }
                    Text(
                        hero.eyebrow,
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkMid,
                    )
                    if (hero.periodLabel != null) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(CdsRadius.pill))
                                .background(AccentAmber.copy(alpha = 0.14f))
                                .padding(horizontal = 7.dp, vertical = 1.5.dp),
                        ) {
                            Text(
                                hero.periodLabel,
                                style = MonoTabularStyle.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AccentAmber,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    if (hero.isFullClock && ":" in hero.figure) {
                        val parts = hero.figure.split(":", limit = 2)
                        val clockSize = 58.sp
                        val clockStyle = TextStyle(
                            fontFamily = HeroDigitFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = clockSize,
                            lineHeight = clockSize,
                            letterSpacing = (-1.5).sp,
                            color = InkDark,
                            fontFeatureSettings = "tnum",
                        )
                        val colonAlpha = if (hero.isLive && CdsReduceMotion.enabled) {
                            val t = rememberInfiniteTransition(label = "hero-colon")
                            val a by t.animateFloat(
                                initialValue = 1f,
                                targetValue = 0.35f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(1000, easing = FastOutSlowInEasing),
                                    repeatMode = RepeatMode.Reverse,
                                ),
                                label = "colon-a",
                            )
                            a
                        } else 1f
                        Row(verticalAlignment = Alignment.Bottom) {
                            CdsRollingText(parts[0], style = clockStyle)
                            Text(
                                text = ":",
                                style = clockStyle.copy(letterSpacing = (-2).sp),
                                modifier = Modifier
                                    .padding(bottom = 2.dp)
                                    .graphicsLayer { alpha = colonAlpha },
                            )
                            CdsRollingText(parts[1], style = clockStyle)
                        }
                    } else {
                        val figSize = when {
                            hero.figure.length <= 2 -> 70.sp
                            hero.figure.length <= 4 -> 58.sp
                            else -> 46.sp
                        }
                        CdsRollingText(
                            text = hero.figure,
                            style = TextStyle(
                                fontFamily = HeroDigitFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = figSize,
                                lineHeight = figSize,
                                letterSpacing = (-2).sp,
                                color = InkDark,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    }
                    if (hero.unit.isNotBlank()) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            hero.unit,
                            style = MonoTabularStyle.copy(
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                color = InkMid.copy(alpha = 0.86f),
                            ),
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
            }
            TodayDayProgressDial(nowClock = nowClock, wakeVisible = wakeVisible)
        }

        if (hero.courseName.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .then(
                        if (canExpand) {
                            Modifier.cdsPress(pressedScale = 0.99f, onClick = { heroExpanded = !heroExpanded })
                        } else Modifier,
                    )
                    .padding(vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        hero.courseName,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkDark,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (hero.courseMeta.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            hero.courseMeta,
                            style = MonoTabularStyle.copy(
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = InkMid,
                            ),
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 132.dp),
                        )
                    }
                    if (canExpand) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            CdsIcons.ExpandMore,
                            contentDescription = if (heroExpanded) "收起详情" else "展开详情",
                            tint = InkGray,
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = chevronRot },
                        )
                    }
                }

                // 正在上课/课间时的 3dp 柔光细进度条
                AnimatedVisibility(
                    visible = hero.progress != null,
                    enter = expandVertically(CdsMotion.base()) + fadeIn(CdsMotion.base()),
                    exit = shrinkVertically(CdsMotion.snap()) + fadeOut(CdsMotion.fast()),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(WellBg.copy(alpha = 0.78f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(animatedProgress)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(listOf(AccentAmber, AccentGlow)),
                                ),
                        )
                    }
                }

                // 点击 Hero 课名展开的课程详情微抽屉
                AnimatedVisibility(
                    visible = heroExpanded && hero.focusCourse != null,
                    enter = expandVertically(CdsMotion.formSlide()) + fadeIn(CdsMotion.base()),
                    exit = shrinkVertically(CdsMotion.snap()) + fadeOut(CdsMotion.fast()),
                ) {
                    val c = hero.focusCourse ?: return@AnimatedVisibility
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(CdsRadius.xl))
                            .background(CardGlassTint)
                            .cdsTopSpecular()
                            .border(0.5.dp, CdsBorder.hairline, RoundedCornerShape(CdsRadius.xl))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(CdsIcons.AccessTime, null, tint = AccentAmber, modifier = Modifier.size(13.dp))
                                val span = if (c.endPeriod <= c.startPeriod) "第${c.startPeriod}节"
                                else "第${c.startPeriod}-${c.endPeriod}节"
                                Text(
                                    "${hero.timeRange} · $span",
                                    style = MonoTabularStyle.copy(fontSize = 11.5.sp, color = InkDark),
                                )
                            }
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(CdsRadius.pill))
                                    .background(AccentAmber.copy(alpha = 0.14f))
                                    .clickable {
                                        haptics.tap()
                                        onOpenSchedule()
                                    }
                                    .padding(horizontal = 9.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(CdsIcons.CalendarMonth, null, tint = AccentAmber, modifier = Modifier.size(11.dp))
                                Text("看课表", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = AccentAmber)
                            }
                        }
                        if (c.teacher.isNotBlank() || c.weeksText.isNotBlank()) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (c.teacher.isNotBlank()) {
                                    Text("教师 · ${c.teacher}", fontSize = 11.5.sp, color = InkMid, maxLines = 1)
                                }
                                if (c.weeksText.isNotBlank()) {
                                    Text(
                                        c.weeksText,
                                        style = MonoTabularStyle.copy(fontSize = 11.sp, color = InkGray),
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

        // 2.2.0 今日时间光谱条（08:00–22:00）：一瞥读懂全天忙闲与此刻指针
        if (todayCourses.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            DaylightTimelineBar(
                todayCourses = todayCourses,
                pts = pts,
                nowClock = nowClock,
                onClick = onOpenSchedule,
            )
        } else if (!eveningDigest.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.lg))
                    .background(CardGlassTint.copy(alpha = 0.72f))
                    .border(0.5.dp, CdsBorder.hairline, RoundedCornerShape(CdsRadius.lg))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                CdsStatusDot(color = AccentAmber, size = 6.dp, mode = CdsDotMode.Breathing)
                Text(
                    eveningDigest,
                    fontSize = 11.5.sp,
                    color = InkMid,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 08:00–22:00 今日课程时间光谱条：
 * - 每节课按起止时间等比映射为彩色圆角胶囊段（已过灰淡 / 进行中红亮 / 下节琥珀高亮 / 待上柔亮）
 * - 实时发光指针标出当前时刻位置
 */
@Composable
private fun DaylightTimelineBar(
    todayCourses: List<CourseBlock>,
    pts: List<PeriodTime>,
    nowClock: LocalTime,
    onClick: () -> Unit,
) {
    val startMin = 8 * 60f
    val endMin = 22 * 60f
    val spanMin = endMin - startMin
    val nowMin = nowClock.hour * 60f + nowClock.minute
    val nowFrac = ((nowMin - startMin) / spanMin).takeIf { nowMin in startMin..endMin }?.coerceIn(0f, 1f)
    val states = remember(todayCourses, pts, nowClock) { computeTodayItemStates(todayCourses, pts, nowClock) }
    val trackBg = WellBg.copy(alpha = 0.65f)
    val pastCol = InkGray.copy(alpha = 0.45f)
    val activeCol = CdsRole.danger
    val nextCol = AccentAmber
    val futureCol = AccentAmber.copy(alpha = 0.56f)
    val shape = RoundedCornerShape(CdsRadius.xl)
    val nowLabel = remember(nowClock) { nowClock.format(TIME_FMT) }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardGlassTint.copy(alpha = 0.78f))
            .cdsTopSpecular()
            .border(0.5.dp, CdsBorder.hairline, shape)
            .cdsPress(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(18.dp),
        ) {
            val railH = 3.dp.toPx()
            val railY = (size.height - railH) / 2f
            drawRoundRect(
                color = trackBg,
                topLeft = Offset(0f, railY),
                size = Size(size.width, railH),
                cornerRadius = CornerRadius(railH / 2f, railH / 2f),
            )
            val segH = 9.5.dp.toPx()
            val segY = (size.height - segH) / 2f
            val segR = CornerRadius(segH / 2f, segH / 2f)
            val borderW = 0.9.dp.toPx()
            todayCourses.forEachIndexed { idx, c ->
                val s = c.startClock(pts) ?: return@forEachIndexed
                val e = c.endClock(pts) ?: return@forEachIndexed
                val sMin = (s.hour * 60f + s.minute).coerceIn(startMin, endMin)
                val eMin = (e.hour * 60f + e.minute).coerceIn(sMin + 18f, endMin)
                val x1 = ((sMin - startMin) / spanMin) * size.width
                val x2 = ((eMin - startMin) / spanMin) * size.width
                val segW = (x2 - x1).coerceAtLeast(segH)
                val st = states.getOrElse(idx) { TodayItemState.Future }
                val col = when (st) {
                    TodayItemState.Past -> pastCol
                    TodayItemState.Active -> activeCol
                    TodayItemState.Next -> nextCol
                    TodayItemState.Future -> futureCol
                }
                val fillAlpha = when (st) {
                    TodayItemState.Past -> 0.28f
                    TodayItemState.Active -> 0.42f
                    TodayItemState.Next -> 0.46f
                    TodayItemState.Future -> 0.26f
                }
                drawRoundRect(
                    color = col.copy(alpha = fillAlpha),
                    topLeft = Offset(x1, segY),
                    size = Size(segW, segH),
                    cornerRadius = segR,
                )
                drawRoundRect(
                    color = col.copy(alpha = if (st == TodayItemState.Past) 0.55f else 0.90f),
                    topLeft = Offset(x1, segY),
                    size = Size(segW, segH),
                    cornerRadius = segR,
                    style = Stroke(width = borderW),
                )
            }
            if (nowFrac != null) {
                val nx = nowFrac * size.width
                val cy = size.height / 2f
                drawCircle(
                    color = activeCol.copy(alpha = 0.26f),
                    radius = 7.5.dp.toPx(),
                    center = Offset(nx, cy),
                )
                drawCircle(
                    color = Color.White,
                    radius = 4.6.dp.toPx(),
                    center = Offset(nx, cy),
                )
                drawCircle(
                    color = activeCol,
                    radius = 2.6.dp.toPx(),
                    center = Offset(nx, cy),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(14.dp),
        ) {
            val totalW = maxWidth
            val labelW = 34.dp
            val ticks = listOf(
                "08:00" to 0f,
                "12:00" to (4f / 14f),
                "18:00" to (10f / 14f),
                "22:00" to 1f,
            )
            ticks.forEach { (txt, frac) ->
                val overlapsNow = nowFrac != null && kotlin.math.abs(nowFrac - frac) < 0.12f
                if (!overlapsNow) {
                    val xOff = when (frac) {
                        0f -> 0.dp
                        1f -> (totalW - labelW).coerceAtLeast(0.dp)
                        else -> (totalW * frac - labelW / 2f).coerceIn(0.dp, (totalW - labelW).coerceAtLeast(0.dp))
                    }
                    Text(
                        txt,
                        style = MonoTabularStyle.copy(fontSize = 9.5.sp, color = InkGray),
                        textAlign = when (frac) {
                            0f -> TextAlign.Start
                            1f -> TextAlign.End
                            else -> TextAlign.Center
                        },
                        maxLines = 1,
                        modifier = Modifier
                            .width(labelW)
                            .padding(start = 0.dp)
                            .graphicsLayer { translationX = xOff.toPx() },
                    )
                }
            }
            if (nowFrac != null) {
                val nowX = (totalW * nowFrac - labelW / 2f).coerceIn(0.dp, (totalW - labelW).coerceAtLeast(0.dp))
                Text(
                    nowLabel,
                    style = MonoTabularStyle.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .width(labelW)
                        .graphicsLayer { translationX = nowX.toPx() },
                )
            }
        }
    }
}

/**
 * 右上正圆「当日进程」微表盘：
 * - 首次冷启动顺时针扫光点亮至当前进度
 * - 红色当前刻度头低频呼吸脉冲
 * - 轻点表盘给一记 tick 触感，在「已过 % TODAY」↔「剩余小时 LEFT」间翻转切换
 */
@Composable
private fun TodayDayProgressDial(
    nowClock: LocalTime,
    wakeVisible: Boolean,
) {
    val haptics = rememberAppHaptics()
    var showRemain by remember { mutableStateOf(false) }

    val elapsedMinutes = (nowClock.hour * 60 + nowClock.minute).coerceIn(0, 1440)
    val fraction = (elapsedMinutes / 1440f).coerceIn(0f, 1f)
    val percent = (fraction * 100f).roundToInt().coerceIn(0, 100)
    val remainHours = ((1440 - elapsedMinutes) / 60f).coerceAtLeast(0f)
    val remainText = if (remainHours >= 10f) "${remainHours.roundToInt()}H"
    else String.format(java.util.Locale.US, "%.1fH", remainHours)

    // 首次启动扫光进度 0 -> 1（只播一次）
    val sweep = remember { Animatable(if (!CdsReduceMotion.enabled || todayWakePlayedThisProcess) 1f else 0f) }
    LaunchedEffect(wakeVisible) {
        if (wakeVisible && sweep.value < 1f) {
            if (CdsReduceMotion.enabled) {
                delay(60L)
                sweep.animateTo(1f, tween(560, easing = CdsMotion.EaseOut))
            } else {
                sweep.snapTo(1f)
            }
        }
    }

    // 红色头刻度极柔和呼吸（关动效时不挂载）
    val headPulse = if (CdsReduceMotion.enabled) {
        val t = rememberInfiniteTransition(label = "dial-head")
        val p by t.animateFloat(
            initialValue = 0.62f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dial-head-p",
        )
        p
    } else 1f

    val isSwiss = ThemePreference.fontStyle != AppFontStyle.DotMatrix
    val litColor = InkDark.copy(alpha = 0.88f)
    val dimColor = if (isSwiss) InkDark.copy(alpha = 0.18f) else InkGray.copy(alpha = 0.28f)
    val displayFraction = fraction * sweep.value

    Box(
        modifier = Modifier
            .size(96.dp)
            .cdsPress(pressedScale = 0.94f, haptic = false, onClick = {
                haptics.tick()
                showRemain = !showRemain
            })
            .clip(CircleShape)
            .background(CardGlassTint)
            .cdsTopSpecular()
            .border(
                width = 0.85.dp,
                color = CdsBorder.hairline,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            if (isSwiss) {
                val ticks = 24
                val rOut = size.minDimension * 0.445f
                val rInMajor = size.minDimension * 0.378f
                val rInMinor = size.minDimension * 0.402f
                val activeIdx = (displayFraction * ticks).toInt().coerceIn(0, ticks - 1)
                val majorStroke = 1.6.dp.toPx()
                val minorStroke = 1.1.dp.toPx()
                val headStroke = 2.3.dp.toPx()
                for (i in 0 until ticks) {
                    val angle = (-90.0 + (360.0 / ticks) * i) * PI / 180.0
                    val cosA = cos(angle).toFloat()
                    val sinA = sin(angle).toFloat()
                    val isMajor = i % 6 == 0
                    val isHead = i == activeIdx
                    val rIn = when {
                        isHead -> rInMajor - 1.5.dp.toPx()
                        isMajor -> rInMajor
                        else -> rInMinor
                    }
                    val col = when {
                        isHead -> CdsRole.danger.copy(alpha = headPulse)
                        i < activeIdx -> litColor
                        else -> dimColor
                    }
                    drawLine(
                        color = col,
                        start = Offset(cx + cosA * rIn, cy + sinA * rIn),
                        end = Offset(cx + cosA * rOut, cy + sinA * rOut),
                        strokeWidth = when {
                            isHead -> headStroke
                            isMajor -> majorStroke
                            else -> minorStroke
                        },
                        cap = StrokeCap.Round,
                    )
                }
            } else {
                val totalDots = 16
                val activeDots = (displayFraction * totalDots).roundToInt().coerceIn(1, totalDots)
                val ringR = size.minDimension * 0.395f
                val baseDotR = 2.1.dp.toPx()
                val headDotR = 3.1.dp.toPx()
                for (i in 0 until totalDots) {
                    val angle = (-90.0 + (360.0 / totalDots) * i) * PI / 180.0
                    val x = cx + (cos(angle) * ringR).toFloat()
                    val y = cy + (sin(angle) * ringR).toFloat()
                    val isHead = i == activeDots - 1
                    when {
                        isHead -> {
                            drawCircle(
                                color = CdsRole.danger.copy(alpha = 0.22f * headPulse),
                                radius = headDotR * 1.75f,
                                center = Offset(x, y),
                            )
                            drawCircle(color = CdsRole.danger, radius = headDotR, center = Offset(x, y))
                        }
                        i < activeDots -> drawCircle(color = litColor, radius = baseDotR, center = Offset(x, y))
                        else -> drawCircle(color = dimColor, radius = baseDotR, center = Offset(x, y))
                    }
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CdsRollingText(
                text = if (showRemain) remainText else "$percent%",
                style = TextStyle(
                    fontFamily = HeroDigitFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.5.sp,
                    lineHeight = 20.sp,
                    letterSpacing = (-0.6).sp,
                    color = InkDark,
                    fontFeatureSettings = "tnum",
                ),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = if (showRemain) "LEFT" else "TODAY",
                style = MonoTabularStyle.copy(
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    letterSpacing = 0.6.sp,
                    color = InkGray,
                ),
                maxLines = 1,
            )
        }
    }
}

// ---------------------------------------------------------------- 今日课程行（手风琴展开）

@Composable
private fun TodayCourseRow(
    course: CourseBlock,
    startText: String,
    endText: String,
    state: TodayItemState,
    progress: Float?,
    isFirst: Boolean,
    isLast: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenSchedule: () -> Unit,
) {
    val isActive = state == TodayItemState.Active
    val isNext = state == TodayItemState.Next
    val isFocus = isActive || isNext
    val isPast = state == TodayItemState.Past
    val rowAlpha by animateFloatAsState(
        targetValue = if (isPast) 0.48f else 1f,
        animationSpec = CdsMotion.base(),
        label = "course-row-alpha",
    )
    val barPulse = if (isActive && CdsReduceMotion.enabled) {
        val t = rememberInfiniteTransition(label = "active-bar")
        val a by t.animateFloat(
            initialValue = 0.48f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1300, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "active-bar-a",
        )
        a
    } else 1f

    val barColor = when (state) {
        TodayItemState.Active -> CdsRole.danger.copy(alpha = barPulse)
        TodayItemState.Next -> InkDark
        TodayItemState.Future -> InkMid.copy(alpha = 0.50f)
        TodayItemState.Past -> InkGray.copy(alpha = 0.42f)
    }
    val rowHighlightBg by animateColorAsState(
        targetValue = when {
            isActive -> CdsRole.danger.copy(alpha = 0.06f)
            expanded -> WellBg.copy(alpha = 0.52f)
            else -> Color.Transparent
        },
        animationSpec = CdsMotion.base(),
        label = "course-row-bg",
    )
    val animProgress by animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = CdsMotion.slow(),
        label = "row-progress",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(rowHighlightBg)
            .clickable(onClick = onToggleExpand)
            .animateContentSize(CdsMotion.formSlide())
            .graphicsLayer { alpha = rowAlpha }
            .padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 30.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 竖向时间轴轨道（零 IntrinsicSize 开销）：上连线 + 状态节点圆点 + 下连线
            val railColor = Hairline.copy(alpha = 0.72f)
            Canvas(
                Modifier
                    .width(14.dp)
                    .height(30.dp),
            ) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val lineW = 1.2.dp.toPx()
                if (!isFirst) {
                    drawLine(railColor, Offset(cx, 0f), Offset(cx, cy - 4.dp.toPx()), strokeWidth = lineW)
                }
                if (!isLast) {
                    drawLine(railColor, Offset(cx, cy + 4.dp.toPx()), Offset(cx, size.height), strokeWidth = lineW)
                }
                when (state) {
                    TodayItemState.Active -> {
                        drawCircle(CdsRole.danger.copy(alpha = 0.24f * barPulse), radius = 6.dp.toPx(), center = Offset(cx, cy))
                        drawCircle(CdsRole.danger, radius = 3.2.dp.toPx(), center = Offset(cx, cy))
                    }
                    TodayItemState.Next -> {
                        drawCircle(AccentAmber.copy(alpha = 0.22f), radius = 5.2.dp.toPx(), center = Offset(cx, cy))
                        drawCircle(AccentAmber, radius = 3.dp.toPx(), center = Offset(cx, cy))
                    }
                    TodayItemState.Past -> {
                        drawCircle(barColor, radius = 2.6.dp.toPx(), center = Offset(cx, cy))
                    }
                    TodayItemState.Future -> {
                        drawCircle(barColor, radius = 2.6.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 1.4.dp.toPx()))
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = startText.ifBlank { "--:--" },
                style = MonoTabularStyle.copy(
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = if (isFocus) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        isPast -> InkGray
                        isActive -> CdsRole.danger
                        isNext -> InkDark
                        else -> InkMid
                    },
                ),
                maxLines = 1,
                modifier = Modifier.width(42.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = course.name,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = if (isFocus) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isPast) InkMid else InkDark,
                maxLines = if (expanded) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (course.place.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = course.place,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Normal,
                    color = if (isFocus) InkMid else InkGray,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 128.dp),
                )
            }
        }

        // 手风琴展开详情：起止时间、节次、教师、周次、进度条与看课表
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(CdsMotion.formSlide()) + fadeIn(CdsMotion.base()),
            exit = shrinkVertically(CdsMotion.snap()) + fadeOut(CdsMotion.fast()),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 7.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val span = if (course.endPeriod <= course.startPeriod) "第${course.startPeriod}节"
                    else "第${course.startPeriod}-${course.endPeriod}节"
                    val range = if (startText.isNotBlank() && endText.isNotBlank()) "$startText–$endText" else startText
                    Text(
                        "$range · $span",
                        style = MonoTabularStyle.copy(fontSize = 11.sp, color = InkMid),
                    )
                    Text(
                        "看课表 ›",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentAmber,
                        modifier = Modifier
                            .clip(RoundedCornerShape(CdsRadius.pill))
                            .clickable(onClick = onOpenSchedule)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (course.teacher.isNotBlank() || course.weeksText.isNotBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (course.teacher.isNotBlank()) {
                            Text("教师 ${course.teacher}", fontSize = 11.sp, color = InkGray, maxLines = 1)
                        }
                        if (course.weeksText.isNotBlank()) {
                            Text(
                                course.weeksText,
                                style = MonoTabularStyle.copy(fontSize = 10.5.sp, color = InkGray),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (progress != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(3.5.dp)
                                .clip(CircleShape)
                                .background(WellBg),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(animProgress)
                                    .height(3.5.dp)
                                    .clip(CircleShape)
                                    .background(CdsRole.danger),
                            )
                        }
                        Text(
                            "${(animProgress * 100).roundToInt()}%",
                            style = MonoTabularStyle.copy(fontSize = 10.sp, color = CdsRole.danger),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 天气 / 作业卡（支持双列 & 落单宽版）

@Composable
private fun WeatherCard(
    modifier: Modifier = Modifier,
    weather: WeatherRepository.WeatherNow?,
    busy: Boolean,
    sheenTick: Int,
    wide: Boolean,
    onOpenDetail: () -> Unit,
) {
    val digitStyle = TextStyle(
        fontFamily = HeroDigitFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 38.sp,
        letterSpacing = (-1.0).sp,
        color = InkDark,
    )
    val w = weather
    val rain = w?.rain15m.orEmpty()
    val rainHit = remember(rain) { rain.indexOfFirst { it > 0.05f } }
    val rainTag = remember(w, rainHit) {
        when {
            w == null -> null
            rainHit == 0 -> "有雨"
            rainHit > 0 -> "${rainHit * 15}M"
            w.code in 51..99 -> "有雨"
            else -> null
        }
    }

    CdsCard(
        modifier = modifier,
        onClick = onOpenDetail,
        padding = 0.dp,
        radius = CdsRadius.xxl,
        sheenKey = sheenTick.takeIf { it > 0 },
        ambientGlow = rainTag != null,
        ambientGlowColor = CdsRole.info,
    ) {
        if (wide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("校园天气", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                        if (w != null && w.placeName.isNotBlank()) {
                            Text(
                                w.placeName,
                                fontSize = 10.5.sp,
                                color = InkGray,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (w != null) {
                            CdsRollingText("${w.temperature.roundToInt()}°", style = digitStyle)
                        } else {
                            Text(
                                "--°",
                                style = MonoTabularStyle.copy(fontSize = 30.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, color = InkGray),
                            )
                        }
                        val lo = w?.tempMin
                        val hi = w?.tempMax
                        if (lo != null && hi != null) {
                            Text(
                                "$lo°/$hi°",
                                style = MonoTabularStyle.copy(fontSize = 11.5.sp, color = InkGray),
                                modifier = Modifier.padding(bottom = 5.dp),
                            )
                        }
                    }
                    if (w != null && w.line.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(w.line, fontSize = 11.sp, color = InkMid, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (rainTag != null) {
                            Text(
                                rainTag,
                                style = MonoTabularStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CdsRole.danger),
                            )
                        }
                        if (ThemePreference.fontStyle != AppFontStyle.DotMatrix) {
                            SwissWeatherIcon(code = w?.code ?: 3, tint = InkMid, spinning = busy)
                        } else {
                            DotWeatherIcon(code = w?.code ?: 3, tint = InkDark, spinning = busy)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    RainStrip(rain = rain)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "校园天气",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InkMid,
                        )
                        if (w != null && w.placeName.isNotBlank()) {
                            Text(
                                w.placeName,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                color = InkGray,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    if (ThemePreference.fontStyle != AppFontStyle.DotMatrix) {
                        SwissWeatherIcon(code = w?.code ?: 3, tint = InkMid, spinning = busy)
                    } else {
                        DotWeatherIcon(code = w?.code ?: 3, tint = InkDark, spinning = busy)
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (w != null) {
                        CdsRollingText(text = "${w.temperature.roundToInt()}°", style = digitStyle)
                    } else {
                        Text(
                            text = "--°",
                            style = MonoTabularStyle.copy(
                                fontSize = 30.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkGray,
                            ),
                            maxLines = 1,
                        )
                    }
                    val lo = w?.tempMin
                    val hi = w?.tempMax
                    when {
                        rainTag != null -> Text(
                            text = rainTag,
                            style = MonoTabularStyle.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CdsRole.danger,
                            ),
                            maxLines = 1,
                        )
                        lo != null && hi != null -> Text(
                            text = "$lo°/$hi°",
                            style = MonoTabularStyle.copy(fontSize = 11.sp, color = InkGray),
                            maxLines = 1,
                        )
                    }
                }

                RainStrip(rain = rain)
            }
        }
    }
}

@Composable
private fun RainStrip(rain: List<Float>) {
    val offColor = InkGray.copy(alpha = 0.28f)
    val lightColor = InkDark.copy(alpha = 0.42f)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(6.dp),
        ) {
            val slots = 8
            val gap = 4.dp.toPx()
            val segW = (size.width - gap * (slots - 1)) / slots
            val r = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            for (i in 0 until slots) {
                val mm = rain.getOrElse(i) { 0f }
                val c = when {
                    mm >= 0.25f -> CdsRole.danger
                    mm > 0.02f -> lightColor
                    else -> offColor
                }
                drawRoundRect(
                    color = c,
                    topLeft = Offset(i * (segW + gap), 0f),
                    size = Size(segW, size.height),
                    cornerRadius = r,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("NOW", style = MonoTabularStyle.copy(fontSize = 9.5.sp, color = InkGray))
            Text("2H", style = MonoTabularStyle.copy(fontSize = 9.5.sp, color = InkGray))
        }
    }
}

@Composable
private fun HomeworkCard(
    modifier: Modifier = Modifier,
    pendingCount: Int,
    urgentCount: Int,
    previewTasks: List<TaskItem>,
    sheenTick: Int = 0,
    wide: Boolean,
    onClick: () -> Unit,
) {
    val digitStyle = TextStyle(
        fontFamily = HeroDigitFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 38.sp,
        letterSpacing = (-1.0).sp,
        color = InkDark,
    )
    val urgentPulse = if (urgentCount > 0 && CdsReduceMotion.enabled) {
        val t = rememberInfiniteTransition(label = "hw-urgent")
        val p by t.animateFloat(
            initialValue = 0.50f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "hw-urgent-p",
        )
        p
    } else 1f

    CdsCard(
        modifier = modifier,
        onClick = onClick,
        padding = 0.dp,
        radius = CdsRadius.xxl,
        sheenKey = sheenTick.takeIf { it > 0 },
        ambientGlow = urgentCount > 0,
        ambientGlowColor = CdsRole.danger,
    ) {
        if (wide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    Modifier.widthIn(min = 92.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("待办作业", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                        if (ThemePreference.fontStyle != AppFontStyle.DotMatrix) {
                            SwissTodoIcon(hasUrgent = urgentCount > 0, tint = InkMid)
                        } else {
                            TodoIcon(hasUrgent = urgentCount > 0, tint = InkDark)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CdsRollingText("$pendingCount", style = digitStyle)
                        if (urgentCount > 0) {
                            Text(
                                "$urgentCount 急",
                                style = MonoTabularStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CdsRole.danger),
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                    }
                }
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (previewTasks.isEmpty()) {
                        Text("近期暂无未交待办", fontSize = 12.5.sp, color = InkMid)
                    } else {
                        previewTasks.forEach { t ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(if (t.status == TaskStatus.URGENT) CdsRole.danger else AccentAmber),
                                )
                                Text(
                                    t.title.ifBlank { t.courseName },
                                    fontSize = 12.sp,
                                    color = InkDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("待办作业", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                    if (ThemePreference.fontStyle != AppFontStyle.DotMatrix) {
                        SwissTodoIcon(hasUrgent = urgentCount > 0, tint = InkMid)
                    } else {
                        TodoIcon(hasUrgent = urgentCount > 0, tint = InkDark)
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    CdsRollingText(text = "$pendingCount", style = digitStyle)
                    if (urgentCount > 0) {
                        Text(
                            text = "$urgentCount 急",
                            style = MonoTabularStyle.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CdsRole.danger,
                            ),
                            maxLines = 1,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val offColor = InkGray.copy(alpha = 0.28f)
                    val normalBarColor = InkDark.copy(alpha = 0.38f)
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    ) {
                        val r = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        val shown = urgentCount.coerceIn(0, 8)
                        if (shown == 0) {
                            val slots = 4
                            val gap = 5.dp.toPx()
                            val segW = (size.width - gap * (slots - 1)) / slots
                            for (i in 0 until slots) {
                                drawRoundRect(
                                    color = offColor,
                                    topLeft = Offset(i * (segW + gap), 0f),
                                    size = Size(segW, size.height),
                                    cornerRadius = r,
                                )
                            }
                        } else {
                            val gap = 5.dp.toPx()
                            val segW = (size.width - gap * (shown - 1)) / shown
                            for (i in 0 until shown) {
                                drawRoundRect(
                                    color = if (i == 0) CdsRole.danger.copy(alpha = urgentPulse) else normalBarColor,
                                    topLeft = Offset(i * (segW + gap), 0f),
                                    size = Size(segW, size.height),
                                    cornerRadius = r,
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("TASKS", style = MonoTabularStyle.copy(fontSize = 9.5.sp, color = InkGray))
                        Text(
                            if (urgentCount > 0) "24H" else "OK",
                            style = MonoTabularStyle.copy(fontSize = 9.5.sp, color = InkGray),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 快递 / 电费

@Composable
private fun TodayExpressCard(
    count: Int,
    at: Long,
    partial: Boolean,
    fromPage: Boolean,
    previews: List<Pair<String, String>>,
    sheenTick: Int,
    onClick: () -> Unit,
    onOpenCode: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    fun copyPickup(code: String) {
        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("pickup_code", code))
        haptics.confirm()
        Toast.makeText(context, "已复制取件码：$code", Toast.LENGTH_SHORT).show()
    }

    // 无待取件时自动折叠成清爽单行小卡，不白占一整块高度
    if (count == 0) {
        CdsCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onClick,
            padding = 0.dp,
            radius = CdsRadius.xxl,
            sheenKey = sheenTick.takeIf { it > 0 },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(CdsIcons.LocalShipping, null, tint = InkMid, modifier = Modifier.size(16.dp))
                Text("快递", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                Text("暂无待取件", fontSize = 12.sp, color = InkGray, modifier = Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(CdsRadius.pill))
                        .background(AccentAmber.copy(alpha = 0.14f))
                        .cdsPress(onClick = onOpenCode)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(CdsIcons.QrCodeScanner, null, tint = AccentAmber, modifier = Modifier.size(12.dp))
                    Text("亮码", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = AccentAmber)
                }
            }
        }
        return
    }

    CdsCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        padding = 0.dp,
        radius = CdsRadius.xxl,
        sheenKey = sheenTick.takeIf { it > 0 },
        ambientGlow = count > 0,
        ambientGlowColor = AccentAmber,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (fromPage) "快递 · 待取清单" else "快递 · 平台快览",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkMid,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        CdsRollingText(
                            text = if (count < 0) "—" else "$count",
                            style = TextStyle(
                                fontFamily = HeroDigitFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 32.sp,
                                lineHeight = 34.sp,
                                letterSpacing = (-0.8).sp,
                                color = InkDark,
                            ),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "件待取",
                            style = MonoTabularStyle.copy(fontSize = 12.sp, color = InkGray),
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(CdsRadius.pill))
                            .background(AccentAmber.copy(alpha = 0.16f))
                            .border(0.6.dp, AccentAmber.copy(alpha = 0.35f), RoundedCornerShape(CdsRadius.pill))
                            .cdsPress(onClick = onOpenCode)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (count > 0) {
                            CdsStatusDot(color = AccentAmber, size = 6.dp, mode = CdsDotMode.Breathing)
                        }
                        Text(
                            "一键亮码",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentAmber,
                        )
                    }
                    if (at > 0) {
                        Text(
                            (if (partial) "部分更新 " else "更新 ") +
                                java.time.Instant.ofEpochMilli(at)
                                    .atZone(java.time.ZoneId.systemDefault())
                                    .toLocalTime().format(TIME_FMT),
                            style = MonoTabularStyle.copy(fontSize = 10.sp, color = InkGray),
                        )
                    }
                }
            }

            // 零跳转内联取件码胶囊：点按直接复制
            if (count > 0 && previews.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    previews.take(2).forEach { (station, code) ->
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(CdsRadius.lg))
                                .background(WellBg.copy(alpha = 0.72f))
                                .border(0.6.dp, AccentAmber.copy(alpha = 0.32f), RoundedCornerShape(CdsRadius.lg))
                                .cdsPress { copyPickup(code) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (station.isNotBlank()) {
                                Text(
                                    station,
                                    fontSize = 11.sp,
                                    color = InkMid,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 72.dp),
                                )
                            }
                            Text(
                                code,
                                style = MonoTabularStyle.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentAmber,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun estimatePowerDaysLeft(
    currentKwh: Double?,
    points: List<com.schedule.rachelding.data.local.PowerPoint>,
): Int? {
    if (currentKwh == null || currentKwh <= 0.0 || points.size < 2) return null
    val sorted = points.sortedBy { it.at }.takeLast(14)
    var totalDrop = 0.0
    var totalMs = 0L
    for (i in 1 until sorted.size) {
        val prev = sorted[i - 1]
        val curr = sorted[i]
        val dt = curr.at - prev.at
        val diff = prev.kwh - curr.kwh
        if (dt >= 3_600_000L && diff > 0.05) {
            totalDrop += diff
            totalMs += dt
        }
    }
    if (totalDrop <= 0.1 || totalMs < 12 * 3_600_000L) return null
    val dailyRate = totalDrop / (totalMs.toDouble() / 86_400_000.0)
    if (dailyRate <= 0.05) return null
    return (currentKwh / dailyRate).roundToInt().coerceIn(1, 99)
}

@Composable
private fun TodayPowerCard(
    kwh: Double?,
    air: Double?,
    airBound: Boolean,
    points: List<com.schedule.rachelding.data.local.PowerPoint>,
    airPoints: List<com.schedule.rachelding.data.local.PowerPoint>,
    sheenTick: Int,
    wakeVisible: Boolean,
    onClick: () -> Unit,
) {
    val estimatedDays = remember(kwh, points) { estimatePowerDaysLeft(kwh, points) }
    val lowKwh = (kwh != null && kwh < 10.0) || (estimatedDays != null && estimatedDays <= 5)
    val lowAir = air != null && air < 20.0
    val curveReveal = remember { Animatable(if (!CdsReduceMotion.enabled || todayWakePlayedThisProcess) 1f else 0f) }
    LaunchedEffect(wakeVisible, points.size) {
        if (wakeVisible && curveReveal.value < 1f) {
            if (CdsReduceMotion.enabled) {
                delay(180L)
                curveReveal.animateTo(1f, tween(650, easing = CdsMotion.EaseOut))
            } else {
                curveReveal.snapTo(1f)
            }
        }
    }
    val dotPulse = if (CdsReduceMotion.enabled) {
        val t = rememberInfiniteTransition(label = "power-end-dot")
        val p by t.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "power-end-p",
        )
        p
    } else 1f

    CdsCard(
        modifier = Modifier.fillMaxWidth().height(if (airBound) 152.dp else 134.dp),
        onClick = onClick,
        padding = 0.dp,
        radius = CdsRadius.xxl,
        sheenKey = sheenTick.takeIf { it > 0 },
        ambientGlow = lowKwh || lowAir,
        ambientGlowColor = CdsRole.danger,
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                // 左：照明电费（度）+ 预计可用天数
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (airBound) "电费" else "宿舍照明电费", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                        if (estimatedDays != null) {
                            val warnDays = estimatedDays <= 5
                            Text(
                                "约可用 ${estimatedDays} 天",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (warnDays) CdsRole.danger else InkMid,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(CdsRadius.pill))
                                    .background(if (warnDays) CdsRole.dangerSoft else WellBg.copy(alpha = 0.72f))
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        } else if (lowKwh) {
                            Text(
                                "偏低",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CdsRole.danger,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(CdsRadius.pill))
                                    .background(CdsRole.dangerSoft)
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        CdsRollingText(
                            text = kwh?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—",
                            style = TextStyle(
                                fontFamily = HeroDigitFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 30.sp,
                                lineHeight = 32.sp,
                                letterSpacing = (-0.8).sp,
                                color = if (lowKwh) CdsRole.danger else InkDark,
                            ),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "度",
                            style = MonoTabularStyle.copy(fontSize = 12.sp, color = InkGray),
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
                // 右：仅绑定空调时展示空调列，未绑定不再用「未绑定」白占半张卡
                if (airBound) {
                    Column(horizontalAlignment = Alignment.End) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (lowAir) {
                                Text(
                                    "偏低",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CdsRole.danger,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(CdsRadius.pill))
                                        .background(CdsRole.dangerSoft)
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("空调", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            CdsRollingText(
                                text = air?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—",
                                style = TextStyle(
                                    fontFamily = HeroDigitFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp,
                                    lineHeight = 24.sp,
                                    letterSpacing = (-0.5).sp,
                                    color = if (lowAir) CdsRole.danger else InkDark,
                                ),
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                "元",
                                style = MonoTabularStyle.copy(fontSize = 11.sp, color = InkGray),
                                modifier = Modifier.padding(bottom = 3.dp),
                            )
                        }
                    }
                } else {
                    Text(
                        "趋势详情 ›",
                        style = MonoTabularStyle.copy(fontSize = 11.sp, color = InkGray),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            val airColor = CdsRole.info
            val reveal = curveReveal.value
            Canvas(Modifier.fillMaxWidth().height(if (airBound) 40.dp else 36.dp)) {
                fun drawSeries(
                    data: List<com.schedule.rachelding.data.local.PowerPoint>,
                    color: Color,
                    dashed: Boolean,
                ) {
                    if (data.size < 2) return
                    val maxV = (data.maxOfOrNull { it.kwh } ?: 0.0).coerceAtLeast(1.0)
                    val minV = (data.minOfOrNull { it.kwh } ?: 0.0).coerceAtMost(maxV)
                    val span = (maxV - minV).coerceAtLeast(1.0)
                    val path = Path()
                    val step = size.width / (data.size - 1).coerceAtLeast(1)
                    val visibleMaxX = size.width * reveal.coerceIn(0.02f, 1f)
                    var endX = 0f
                    var endY = size.height * 0.5f
                    data.forEachIndexed { i, p ->
                        val x = step * i
                        val y = size.height * (1f - ((p.kwh - minV) / span).toFloat() * 0.86f) - 3f
                        if (i == 0) {
                            path.moveTo(x, y)
                            endX = x; endY = y
                        } else if (x <= visibleMaxX) {
                            path.lineTo(x, y)
                            endX = x; endY = y
                        } else {
                            val prev = data[i - 1]
                            val px = step * (i - 1)
                            if (px < visibleMaxX) {
                                val py = size.height * (1f - ((prev.kwh - minV) / span).toFloat() * 0.86f) - 3f
                                val frac = ((visibleMaxX - px) / (x - px).coerceAtLeast(1f)).coerceIn(0f, 1f)
                                val iy = py + (y - py) * frac
                                path.lineTo(visibleMaxX, iy)
                                endX = visibleMaxX; endY = iy
                            }
                        }
                    }
                    val effect = if (dashed) {
                        androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(7f, 6f))
                    } else null
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, pathEffect = effect),
                    )
                    drawCircle(
                        color = color.copy(alpha = 0.25f * dotPulse),
                        radius = 6.dp.toPx(),
                        center = Offset(endX, endY),
                    )
                    drawCircle(color = color, radius = 3.dp.toPx(), center = Offset(endX, endY))
                }
                drawSeries(points, AccentAmber, dashed = false)
                if (airBound) drawSeries(airPoints, airColor, dashed = true)
                if (points.size < 2 && !(airBound && airPoints.size >= 2)) {
                    drawLine(
                        color = AccentAmber.copy(alpha = 0.35f),
                        start = Offset(0f, size.height * 0.6f),
                        end = Offset(size.width * reveal, size.height * 0.6f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            if (airBound) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(12.dp).height(2.dp).background(AccentAmber))
                        Spacer(Modifier.width(4.dp))
                        Text("照明", style = MonoTabularStyle.copy(fontSize = 10.sp, color = InkGray))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(12.dp).height(2.dp).background(airColor.copy(alpha = 0.6f)))
                        Spacer(Modifier.width(4.dp))
                        Text("空调", style = MonoTabularStyle.copy(fontSize = 10.sp, color = InkGray))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 成绩 / 考试（支持双列 & 落单宽版）

@Composable
private fun TodayGradesCard(
    scores: List<com.schedule.rachelding.data.UrpRepository.ScoreItem>,
    modifier: Modifier = Modifier,
    sheenTick: Int = 0,
    wide: Boolean,
    onClick: () -> Unit,
) {
    val gradeStats = remember(scores) {
        com.schedule.rachelding.ui.study.scoreStatsOf(scores)
    }
    val avgGpa = gradeStats.requiredGpa
    val latest = scores.firstOrNull()
    val digitStyle = TextStyle(
        fontFamily = HeroDigitFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 36.sp,
        letterSpacing = (-1.0).sp,
        color = InkDark,
    )
    CdsCard(
        modifier = modifier,
        onClick = onClick,
        padding = 0.dp,
        radius = CdsRadius.xxl,
        sheenKey = sheenTick.takeIf { it > 0 },
    ) {
        if (wide) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.widthIn(min = 108.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Text("成绩 · 必修绩点", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                    Spacer(Modifier.height(6.dp))
                    CdsRollingText(
                        text = avgGpa?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "—",
                        style = digitStyle,
                    )
                    if (gradeStats.requiredCount > 0) {
                        Text("${gradeStats.requiredCount} 门必修", fontSize = 10.5.sp, color = InkGray)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (scores.isEmpty()) {
                        Text("暂无成绩记录", fontSize = 13.sp, color = InkMid)
                    } else {
                        scores.take(2).forEach { s ->
                            val num = s.score.trim().toDoubleOrNull()
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    s.course,
                                    fontSize = 12.sp,
                                    color = InkDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    s.score.ifBlank { "—" },
                                    style = MonoTabularStyle.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (num != null && num < 60) CdsRole.danger else AccentAmber,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("成绩", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                    Spacer(Modifier.weight(1f))
                    if (gradeStats.requiredCount > 0) {
                        Text(
                            "${gradeStats.requiredCount} 门必修",
                            fontSize = 10.sp,
                            color = InkGray,
                        )
                    }
                }
                if (scores.isEmpty()) {
                    Text(
                        "暂无成绩",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkDark,
                    )
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        CdsRollingText(
                            text = avgGpa?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "—",
                            style = digitStyle,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "必修绩点",
                            style = MonoTabularStyle.copy(fontSize = 11.sp, color = InkGray),
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    if (latest != null) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                latest.course,
                                fontSize = 11.sp,
                                color = InkMid,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(6.dp))
                            val num = latest.score.trim().toDoubleOrNull()
                            Text(
                                latest.score.ifBlank { "—" },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (num != null && num < 60) CdsRole.danger else AccentAmber,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayExamsCard(
    urpExams: List<com.schedule.rachelding.data.UrpRepository.ExamItem>,
    manualExams: List<com.schedule.rachelding.data.model.ManualExam>,
    modifier: Modifier = Modifier,
    sheenTick: Int = 0,
    wide: Boolean,
    onClick: () -> Unit,
) {
    data class Upcoming(
        val course: String,
        val dateText: String,
        val place: String,
        val days: Long,
    )

    val today = LocalDate.now()
    val upcoming = remember(urpExams, manualExams, today) {
        val list = ArrayList<Upcoming>()
        urpExams.forEach { e ->
            if (e.startAt > 0L) {
                val d = java.time.Instant.ofEpochMilli(e.startAt)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                val days = ChronoUnit.DAYS.between(today, d)
                if (days >= 0) {
                    list += Upcoming(
                        course = e.course,
                        dateText = e.timeText.ifBlank { "${d.monthValue}月${d.dayOfMonth}日" },
                        place = listOf(e.place, e.seat.takeIf { it.isNotBlank() }?.let { "$it 号" })
                            .filterNotNull().filter { it.isNotBlank() }.joinToString(" "),
                        days = days,
                    )
                }
            }
        }
        manualExams.forEach { m ->
            val days = ChronoUnit.DAYS.between(today, m.date)
            if (days >= 0) {
                list += Upcoming(
                    course = m.course,
                    dateText = "${m.date.monthValue}月${m.date.dayOfMonth}日 ${m.time}",
                    place = m.location,
                    days = days,
                )
            }
        }
        list.sortedBy { it.days }.distinctBy { it.course.filterNot(Char::isWhitespace) + "#" + it.days }
    }
    val hasSoon = upcoming.firstOrNull()?.days?.let { it <= 3L } == true
    CdsCard(
        modifier = modifier,
        onClick = onClick,
        padding = 0.dp,
        radius = CdsRadius.xxl,
        sheenKey = sheenTick.takeIf { it > 0 },
        ambientGlow = hasSoon,
        ambientGlowColor = CdsRole.warning,
    ) {
        if (wide) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val first = upcoming.firstOrNull()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("考试", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                        if (upcoming.isNotEmpty()) {
                            Text("共 ${upcoming.size} 场", fontSize = 10.5.sp, color = InkGray)
                        }
                    }
                    if (first == null) {
                        Text("近期暂无考试", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkDark)
                    } else {
                        Text(first.course, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkDark, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(first.dateText, style = MonoTabularStyle.copy(fontSize = 11.sp, color = AccentAmber), maxLines = 1)
                        if (first.place.isNotBlank()) {
                            Text(first.place, fontSize = 11.sp, color = InkMid, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (first != null) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CdsRollingText(
                            text = if (first.days == 0L) "今天" else "${first.days}天",
                            style = TextStyle(
                                fontFamily = HeroDigitFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 28.sp,
                                lineHeight = 30.sp,
                                color = if (first.days <= 1L) CdsRole.danger else AccentAmber,
                            ),
                        )
                        upcoming.getOrNull(1)?.let { second ->
                            Text(
                                "下场 ${second.course}",
                                fontSize = 10.5.sp,
                                color = InkGray,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp),
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("考试", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                    Spacer(Modifier.weight(1f))
                    if (upcoming.isNotEmpty()) {
                        Text("共 ${upcoming.size} 场", fontSize = 10.sp, color = InkGray)
                    }
                }
                if (upcoming.isEmpty()) {
                    Text(
                        "暂无考试",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkDark,
                    )
                } else {
                    val next = upcoming.first()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                next.course,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = InkDark,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (next.dateText.isNotBlank()) {
                                Text(
                                    next.dateText,
                                    style = MonoTabularStyle.copy(fontSize = 11.sp, color = AccentAmber),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        CdsRollingText(
                            text = if (next.days == 0L) "今天" else "${next.days}天",
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (next.days <= 1L) CdsRole.danger else AccentAmber,
                            ),
                        )
                    }
                    if (next.place.isNotBlank()) {
                        Text(
                            next.place,
                            fontSize = 11.sp,
                            color = InkMid,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 学期仪表盘（波浪生长 + 点击查周课时）

@Composable
private fun TodayTermDashboardCard(
    progress: StatsCalculator.SemesterProgress,
    weeklyLessons: List<Int>,
    currentWeek: Int,
    termWeeks: Int,
    wakeVisible: Boolean,
) {
    val haptics = rememberAppHaptics()
    var inspectedWeek by remember { mutableStateOf<Int?>(null) }

    val chartReveal = remember { Animatable(if (!CdsReduceMotion.enabled || todayWakePlayedThisProcess) 1f else 0f) }
    LaunchedEffect(wakeVisible) {
        if (wakeVisible && chartReveal.value < 1f) {
            if (CdsReduceMotion.enabled) {
                delay(140L)
                chartReveal.animateTo(1f, tween(520, easing = CdsMotion.EaseOut))
            } else {
                chartReveal.snapTo(1f)
            }
        }
    }
    val curWeekPulse = if (CdsReduceMotion.enabled) {
        val t = rememberInfiniteTransition(label = "term-cur-week")
        val p by t.animateFloat(
            initialValue = 0.65f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "term-cur-p",
        )
        p
    } else 1f

    val pct = if (progress.totalLessons > 0) {
        ((progress.doneLessons * 100f) / progress.totalLessons).roundToInt().coerceIn(0, 100)
    } else 0

    val statStyle = TextStyle(
        fontFamily = HeroDigitFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.8).sp,
        color = InkDark,
    )

    CdsCard(
        modifier = Modifier.fillMaxWidth(),
        padding = 0.dp,
        radius = CdsRadius.xxl,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("已上课时", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                        Text(
                            "$pct%",
                            style = MonoTabularStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = AccentAmber),
                            modifier = Modifier
                                .clip(RoundedCornerShape(CdsRadius.pill))
                                .background(AccentAmber.copy(alpha = 0.13f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        CdsRollingText(text = "${progress.doneLessons}", style = statStyle)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "/${progress.totalLessons}",
                            style = MonoTabularStyle.copy(fontSize = 12.sp, color = InkGray),
                            modifier = Modifier.padding(bottom = 3.dp),
                            maxLines = 1,
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("距考试周", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
                    Row(verticalAlignment = Alignment.Bottom) {
                        val isExamNow = progress.weeksToExam == 0
                        CdsRollingText(
                            text = "${progress.weeksToExam}",
                            style = statStyle.copy(
                                color = if (isExamNow) CdsRole.danger else InkDark,
                            ),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isExamNow) "本周" else "周",
                            fontSize = 12.sp,
                            color = if (isExamNow) CdsRole.danger else InkGray,
                            modifier = Modifier.padding(bottom = 3.dp),
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            val pastDot = InkDark.copy(alpha = 0.86f)
            val curDot = InkDark
            val futureDot = InkGray.copy(alpha = 0.52f)
            val examRing = InkMid.copy(alpha = 0.78f)
            val maxDots = 5
            val isSwiss = ThemePreference.fontStyle != AppFontStyle.DotMatrix
            val count = termWeeks.coerceAtLeast(1)
            val rev = chartReveal.value

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .pointerInput(count) {
                        detectTapGestures { pos ->
                            val idx = ((pos.x / size.width.coerceAtLeast(1)) * count).toInt().coerceIn(0, count - 1)
                            val wk = idx + 1
                            haptics.tick()
                            inspectedWeek = if (inspectedWeek == wk) null else wk
                        }
                    },
            ) {
                val barLevels = computeWeeklyLoadRatios(weeklyLessons, count)
                if (isSwiss) {
                    val gap = 4.dp.toPx()
                    val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3.dp.toPx())
                    val r = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
                    val strokeW = 1.2.dp.toPx()
                    for (i in 0 until count) {
                        val weekNum = i + 1
                        val wave = ((rev * 1.35f) - (i.toFloat() / count) * 0.35f).coerceIn(0f, 1f)
                        val level = barLevels.getOrElse(i) { 0.14f }
                        val ratio = (if (level <= 0f) 0.14f else (0.24f + 0.76f * level)) * wave
                        val barH = (size.height * ratio).coerceAtLeast(4.dp.toPx())
                        val bx = i * (barW + gap)
                        val by = size.height - barH
                        val isExamWeek = weekNum == count
                        val isInspected = inspectedWeek == weekNum
                        when {
                            isInspected -> drawRoundRect(
                                color = AccentAmber,
                                topLeft = Offset(bx, by),
                                size = Size(barW, barH),
                                cornerRadius = r,
                            )
                            weekNum == currentWeek -> drawRoundRect(
                                color = CdsRole.danger.copy(alpha = curWeekPulse),
                                topLeft = Offset(bx, by),
                                size = Size(barW, barH),
                                cornerRadius = r,
                            )
                            weekNum < currentWeek -> drawRoundRect(
                                color = InkDark.copy(alpha = 0.44f + 0.44f * level),
                                topLeft = Offset(bx, by),
                                size = Size(barW, barH),
                                cornerRadius = r,
                            )
                            isExamWeek -> drawRoundRect(
                                color = examRing,
                                topLeft = Offset(bx + strokeW * 0.5f, by + strokeW * 0.5f),
                                size = Size((barW - strokeW).coerceAtLeast(1f), (barH - strokeW).coerceAtLeast(1f)),
                                cornerRadius = r,
                                style = Stroke(width = strokeW),
                            )
                            else -> drawRoundRect(
                                color = FillSubtle,
                                topLeft = Offset(bx, by),
                                size = Size(barW, barH),
                                cornerRadius = r,
                            )
                        }
                    }
                    return@Canvas
                }
                val dotRadius = 2.3.dp.toPx()
                val topRedRadius = 2.8.dp.toPx()
                val haloRadius = 6.dp.toPx()
                val padBottom = 2.dp.toPx()
                val padTop = 3.dp.toPx()
                val usableH = (size.height - padTop - padBottom - dotRadius * 2f).coerceAtLeast(1f)
                val rowGap = (usableH / (maxDots - 1).coerceAtLeast(1)).coerceAtLeast(dotRadius * 2.4f)
                val padX = topRedRadius + 3.dp.toPx()
                val spanW = (size.width - padX * 2f).coerceAtLeast(1f)
                val stepX = if (count == 1) 0f else spanW / (count - 1).toFloat()

                for (i in 0 until count) {
                    val weekNum = i + 1
                    val wave = ((rev * 1.35f) - (i.toFloat() / count) * 0.35f).coerceIn(0f, 1f)
                    val level = barLevels.getOrElse(i) { 0f }
                    val targetDots = if (level <= 0f) 1
                    else (1 + (level * (maxDots - 1)).roundToInt()).coerceIn(1, maxDots)
                    val dotCount = (targetDots * wave).roundToInt().coerceAtLeast(if (wave > 0.1f) 1 else 0)
                    val cx = if (count == 1) size.width / 2f else padX + i * stepX
                    val isExamWeek = weekNum == count
                    val isInspected = inspectedWeek == weekNum

                    for (row in 0 until dotCount) {
                        val cy = size.height - padBottom - dotRadius - row * rowGap
                        val isTop = row == dotCount - 1
                        when {
                            isInspected -> drawCircle(color = AccentAmber, radius = if (isTop) topRedRadius else dotRadius, center = Offset(cx, cy))
                            weekNum == currentWeek && isTop -> {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0f to CdsRole.danger.copy(alpha = 0.36f * curWeekPulse),
                                        1f to Color.Transparent,
                                        center = Offset(cx, cy),
                                        radius = haloRadius,
                                    ),
                                    radius = haloRadius,
                                    center = Offset(cx, cy),
                                )
                                drawCircle(color = CdsRole.danger, radius = topRedRadius, center = Offset(cx, cy))
                            }
                            weekNum == currentWeek -> drawCircle(color = curDot, radius = dotRadius, center = Offset(cx, cy))
                            weekNum < currentWeek -> drawCircle(color = pastDot, radius = dotRadius, center = Offset(cx, cy))
                            isExamWeek -> drawCircle(
                                color = examRing,
                                radius = dotRadius,
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.2.dp.toPx()),
                            )
                            else -> drawCircle(color = futureDot, radius = dotRadius, center = Offset(cx, cy))
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("W1", style = MonoTabularStyle.copy(fontSize = 10.sp, color = InkGray))
                val midText = inspectedWeek?.let { wk ->
                    val lessons = weeklyLessons.getOrElse(wk - 1) { 0 }
                    "第 $wk 周 · $lessons 节"
                } ?: "W$currentWeek"
                Text(
                    midText,
                    style = MonoTabularStyle.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (inspectedWeek != null) AccentAmber else InkMid,
                    ),
                )
                Text("W$termWeeks", style = MonoTabularStyle.copy(fontSize = 10.sp, color = InkGray))
            }
        }
    }
}

// ---------------------------------------------------------------- 活态微图标

@Composable
private fun DotWeatherIcon(code: Int, tint: Color, filled: Boolean = true, spinning: Boolean = false) {
    val isRain = code in 51..67 || code in 80..99
    val isClear = code == 0 || code == 1
    val animPhase = if ((spinning || isRain) && CdsReduceMotion.enabled) {
        val t = rememberInfiniteTransition(label = "dot-weather")
        val p by t.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (spinning) 650 else 1500, easing = LinearEasing),
            ),
            label = "dot-weather-p",
        )
        p
    } else 0f

    Canvas(
        Modifier
            .size(18.dp)
            .graphicsLayer {
                if (spinning) rotationZ = animPhase * 360f
            },
    ) {
        val u = size.width / 7f
        val r = u * 0.42f
        fun dot(gx: Float, gy: Float, c: Color = tint) {
            drawCircle(c, radius = r, center = Offset((gx + 0.5f) * u, (gy + 0.5f) * u))
        }
        if (isClear) {
            dot(3f, 3f); dot(3f, 0.7f); dot(3f, 5.3f); dot(0.7f, 3f); dot(5.3f, 3f)
            dot(1.4f, 1.4f); dot(4.6f, 1.4f); dot(1.4f, 4.6f); dot(4.6f, 4.6f)
        } else {
            dot(2f, 1.8f); dot(3f, 1.2f); dot(4f, 1.8f)
            dot(1f, 3f); dot(2f, 3f); dot(3f, 3f); dot(4f, 3f); dot(5f, 3f)
            if (isRain) {
                val baseC = if (filled) CdsRole.danger else tint
                val a1 = 0.45f + 0.45f * sin(animPhase * 2f * PI.toFloat()).coerceAtLeast(0f)
                val a2 = 0.45f + 0.45f * sin((animPhase + 0.33f) * 2f * PI.toFloat()).coerceAtLeast(0f)
                val a3 = 0.45f + 0.45f * sin((animPhase + 0.66f) * 2f * PI.toFloat()).coerceAtLeast(0f)
                dot(1.8f, 5f, baseC.copy(alpha = a1))
                dot(3.4f, 5.7f, baseC.copy(alpha = a2))
                dot(4.8f, 4.8f, baseC.copy(alpha = a3))
            }
        }
    }
}

@Composable
private fun SwissWeatherIcon(code: Int, tint: Color, spinning: Boolean = false) {
    val isRain = code in 51..67 || code in 80..99
    val isClear = code == 0 || code == 1
    val accent = CdsRole.danger
    val phase = if ((spinning || isClear || isRain) && CdsReduceMotion.enabled) {
        val t = rememberInfiniteTransition(label = "swiss-weather")
        val p by t.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when {
                        spinning -> 700
                        isClear -> 18000
                        else -> 1400
                    },
                    easing = LinearEasing,
                ),
            ),
            label = "swiss-weather-p",
        )
        p
    } else 0f

    Canvas(
        Modifier
            .size(17.dp)
            .graphicsLayer {
                if (spinning && !isClear) {
                    val s = 0.90f + 0.14f * sin(phase * 2f * PI.toFloat())
                    scaleX = s; scaleY = s
                }
            },
    ) {
        val s = size.minDimension / 24f
        val strokeW = 1.7.dp.toPx()
        if (isClear) {
            val c = Offset(12f * s, 12f * s)
            val r = 4.6f * s
            drawCircle(color = accent.copy(alpha = 0.16f), radius = r, center = c)
            drawCircle(color = accent, radius = r, center = c, style = Stroke(width = strokeW))
            withTransform({ rotate(degrees = phase * 360f, pivot = c) }) {
                for (k in 0 until 8) {
                    val a = k * PI / 4.0
                    val ca = cos(a).toFloat()
                    val sa = sin(a).toFloat()
                    drawLine(
                        color = tint,
                        start = Offset(c.x + ca * 7.2f * s, c.y + sa * 7.2f * s),
                        end = Offset(c.x + ca * 9.3f * s, c.y + sa * 9.3f * s),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
            }
        } else {
            val cloudFill = if (isRain) accent.copy(alpha = 0.12f) else tint.copy(alpha = 0.10f)
            val cloudStroke = if (isRain) accent else tint
            val p = Path().apply {
                moveTo(7.2f * s, 16.5f * s)
                lineTo(17.4f * s, 16.5f * s)
                cubicTo(19.6f * s, 16.5f * s, 21f * s, 15f * s, 21f * s, 13f * s)
                cubicTo(21f * s, 11f * s, 19.4f * s, 9.5f * s, 17.3f * s, 9.6f * s)
                cubicTo(16.7f * s, 6.7f * s, 14.3f * s, 4.8f * s, 11.4f * s, 5.2f * s)
                cubicTo(9f * s, 5.5f * s, 7.2f * s, 7.4f * s, 6.9f * s, 9.8f * s)
                cubicTo(4.6f * s, 10.1f * s, 3f * s, 11.7f * s, 3f * s, 13.7f * s)
                cubicTo(3f * s, 15.4f * s, 4.7f * s, 16.5f * s, 7.2f * s, 16.5f * s)
                close()
            }
            drawPath(p, color = cloudFill)
            drawPath(p, color = cloudStroke, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (isRain) {
                val offsets = floatArrayOf(0f, 0.33f, 0.66f)
                for ((idx, dx) in floatArrayOf(8f, 12f, 16f).withIndex()) {
                    val alpha = 0.45f + 0.55f * sin((phase + offsets[idx]) * 2f * PI.toFloat()).coerceAtLeast(0f)
                    drawLine(
                        color = accent.copy(alpha = alpha),
                        start = Offset(dx * s, 19.2f * s),
                        end = Offset((dx - 0.8f) * s, 21.6f * s),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

@Composable
private fun SwissTodoIcon(hasUrgent: Boolean, tint: Color) {
    val accent = CdsRole.danger
    Canvas(Modifier.size(17.dp)) {
        val s = size.minDimension / 24f
        val strokeW = 1.7.dp.toPx()
        val accentCol = if (hasUrgent) accent else tint
        if (hasUrgent) {
            drawRoundRect(
                color = accent.copy(alpha = 0.14f),
                topLeft = Offset(4.5f * s, 4.5f * s),
                size = Size(15f * s, 16f * s),
                cornerRadius = CornerRadius(3f * s, 3f * s),
            )
        }
        drawRoundRect(
            color = tint,
            topLeft = Offset(4.5f * s, 4.5f * s),
            size = Size(15f * s, 16f * s),
            cornerRadius = CornerRadius(3f * s, 3f * s),
            style = Stroke(width = strokeW),
        )
        drawLine(
            color = tint,
            start = Offset(9.2f * s, 3.2f * s),
            end = Offset(14.8f * s, 3.2f * s),
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )
        val check = Path().apply {
            moveTo(8.4f * s, 12.2f * s)
            lineTo(10.6f * s, 14.3f * s)
            lineTo(15.6f * s, 9.4f * s)
        }
        drawPath(check, color = accentCol, style = Stroke(width = strokeW * 1.05f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(
            color = tint.copy(alpha = 0.68f),
            start = Offset(8.5f * s, 17f * s),
            end = Offset(15.5f * s, 17f * s),
            strokeWidth = strokeW * 0.9f,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun TodoIcon(hasUrgent: Boolean, tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension / 24f
        val strokeW = 1.8.dp.toPx()
        val box = androidx.compose.ui.geometry.Rect(4.5f * s, 5.5f * s, 19.5f * s, 21f * s)
        drawRoundRect(
            color = tint,
            topLeft = Offset(box.left, box.top),
            size = Size(box.width, box.height),
            cornerRadius = CornerRadius(3f * s, 3f * s),
            style = Stroke(width = strokeW),
        )
        val check = Path().apply {
            moveTo(8.4f * s, 13.2f * s)
            lineTo(10.8f * s, 15.6f * s)
            lineTo(16.0f * s, 9.8f * s)
        }
        drawPath(
            check,
            color = if (hasUrgent) CdsRole.danger else tint,
            style = Stroke(width = strokeW * 1.05f, cap = StrokeCap.Round),
        )
        drawLine(
            color = tint.copy(alpha = 0.6f),
            start = Offset(8.5f * s, 18f * s),
            end = Offset(15.5f * s, 18f * s),
            strokeWidth = strokeW * 0.9f,
            cap = StrokeCap.Round,
        )
    }
}

// ---------------------------------------------------------------- 计算

/** 按当学期真实课量分布做 Min-Max 动态归一化，放大各周之间的纵轴高低对比度。 */
internal fun computeWeeklyLoadRatios(weeklyLessons: List<Int>, count: Int): List<Float> {
    val sliced = List(count) { weeklyLessons.getOrElse(it) { 0 } }
    val sorted = sliced.filter { it > 0 }.sorted()
    if (sorted.isEmpty()) return List(count) { 0f }
    val minPositive = sorted.first().toFloat()
    val maxPositive = sorted.last().toFloat()
    if (maxPositive <= minPositive) return sliced.map { if (it <= 0) 0f else 0.7f }
    val p15Index = ((sorted.size - 1) * 0.15f).toInt().coerceIn(0, sorted.lastIndex)
    val baseMin = sorted[p15Index].toFloat().coerceAtMost(maxPositive - 1f)
    val span = (maxPositive - baseMin).coerceAtLeast(1f)
    return sliced.map { lessons ->
        when {
            lessons <= 0 -> 0f
            lessons < baseMin -> (lessons / baseMin * 0.14f).coerceIn(0.05f, 0.14f)
            else -> (0.14f + 0.86f * ((lessons - baseMin) / span)).coerceIn(0.14f, 1f)
        }
    }
}

private fun computeTodayItemStates(
    todayCourses: List<CourseBlock>,
    pts: List<PeriodTime>,
    now: LocalTime,
): List<TodayItemState> {
    if (todayCourses.isEmpty()) return emptyList()
    var nextKey: String? = null
    for (c in todayCourses) {
        val st = c.startClock(pts) ?: continue
        if (now.isBefore(st)) {
            nextKey = c.stableKey
            break
        }
    }
    return todayCourses.map { course ->
        val start = course.startClock(pts)
        val end = course.endClock(pts)
        when {
            end != null && now.isAfter(end) -> TodayItemState.Past
            start != null && end != null && !now.isBefore(start) && !now.isAfter(end) -> TodayItemState.Active
            course.stableKey == nextKey -> TodayItemState.Next
            else -> TodayItemState.Future
        }
    }
}

private fun computeTodayHero(
    allCourses: List<CourseBlock>,
    todayCourses: List<CourseBlock>,
    today: LocalDate,
    now: LocalTime,
    termStart: LocalDate,
    termWeeks: Int,
    pts: List<PeriodTime>,
    holidays: Set<LocalDate> = emptySet(),
): TodayHeroModel {
    fun startOf(c: CourseBlock) = c.startClock(pts)
    fun endOf(c: CourseBlock) = c.endClock(pts)
    fun periodStart(p: Int) = pts.getOrNull(p - 1)?.let { LocalTime.of(it.startHour, it.startMinute) }
    fun periodEnd(p: Int) = pts.getOrNull(p - 1)?.let { LocalTime.of(it.endHour, it.endMinute) }
    fun rangeOf(c: CourseBlock): String {
        val s = startOf(c)?.format(TIME_FMT).orEmpty()
        val e = endOf(c)?.format(TIME_FMT).orEmpty()
        return if (s.isNotBlank() && e.isNotBlank()) "$s–$e" else s
    }

    // 1. 正在上课（区分小节进行中与课间休息）
    for (c in todayCourses) {
        val st = startOf(c) ?: continue
        val en = endOf(c) ?: continue
        if (!now.isBefore(st) && !now.isAfter(en)) {
            val totalSpan = Duration.between(st, en).toMinutes().coerceAtLeast(1)
            val doneSpan = Duration.between(st, now).toMinutes().coerceIn(0, totalSpan)
            val wholeProgress = doneSpan.toFloat() / totalSpan.toFloat()

            if (c.exam != null || c.endPeriod <= c.startPeriod) {
                val mins = Duration.between(now, en).toMinutes().coerceAtLeast(1)
                val useClock = mins >= 100
                return TodayHeroModel(
                    eyebrow = if (c.exam != null) "距离结束" else "距离下课",
                    figure = if (useClock) en.format(TIME_FMT) else "$mins",
                    unit = if (useClock) "" else "MIN",
                    courseName = c.name,
                    courseMeta = c.place,
                    isLive = true,
                    isFullClock = useClock,
                    periodLabel = if (c.exam != null) "考试中" else null,
                    progress = wholeProgress,
                    focusCourse = c,
                    timeRange = rangeOf(c),
                )
            }

            val totalPeriods = c.endPeriod - c.startPeriod + 1
            var inPeriod = 0
            var nextStart: LocalTime? = null
            var nextPeriod = c.startPeriod
            for (p in c.startPeriod..c.endPeriod) {
                val ps = periodStart(p) ?: continue
                val pe = periodEnd(p) ?: continue
                if (!now.isBefore(ps) && now.isBefore(pe)) {
                    inPeriod = p
                    break
                }
                if (now.isBefore(ps) && nextStart == null) {
                    nextStart = ps
                    nextPeriod = p
                }
            }
            if (inPeriod != 0) {
                val pe = periodEnd(inPeriod) ?: en
                val mins = Duration.between(now, pe).toMinutes().coerceAtLeast(1)
                val useClock = mins >= 100
                val idx = inPeriod - c.startPeriod + 1
                return TodayHeroModel(
                    eyebrow = if (inPeriod == c.endPeriod) "距离下课" else "距离本节下课",
                    figure = if (useClock) pe.format(TIME_FMT) else "$mins",
                    unit = if (useClock) "" else "MIN",
                    courseName = c.name,
                    courseMeta = c.place,
                    isLive = true,
                    isFullClock = useClock,
                    periodLabel = "第${idx}/${totalPeriods}节",
                    progress = wholeProgress,
                    focusCourse = c,
                    timeRange = rangeOf(c),
                )
            }
            if (nextStart != null) {
                val mins = Duration.between(now, nextStart).toMinutes().coerceAtLeast(1)
                val idx = nextPeriod - c.startPeriod + 1
                return TodayHeroModel(
                    eyebrow = "课间 · 距第${idx}节",
                    figure = "$mins",
                    unit = "MIN",
                    courseName = c.name,
                    courseMeta = c.place,
                    isLive = true,
                    isFullClock = false,
                    periodLabel = "课间休息",
                    progress = wholeProgress,
                    focusCourse = c,
                    timeRange = rangeOf(c),
                )
            }
            val mins = Duration.between(now, en).toMinutes().coerceAtLeast(1)
            val useClock = mins >= 100
            return TodayHeroModel(
                eyebrow = "距离下课",
                figure = if (useClock) en.format(TIME_FMT) else "$mins",
                unit = if (useClock) "" else "MIN",
                courseName = c.name,
                courseMeta = c.place,
                isLive = true,
                isFullClock = useClock,
                periodLabel = "第${totalPeriods}/${totalPeriods}节",
                progress = wholeProgress,
                focusCourse = c,
                timeRange = rangeOf(c),
            )
        }
    }
    // 2. 今日下一节课
    for (c in todayCourses) {
        val st = startOf(c) ?: continue
        if (now.isBefore(st)) {
            val mins = Duration.between(now, st).toMinutes().coerceAtLeast(1)
            val useClock = mins >= 100
            val fig = if (useClock) st.format(TIME_FMT) else "$mins"
            val unit = if (useClock) "" else "MIN"
            val totalPeriods = (c.endPeriod - c.startPeriod + 1).coerceAtLeast(1)
            return TodayHeroModel(
                eyebrow = "距离上课",
                figure = fig,
                unit = unit,
                courseName = c.name,
                courseMeta = c.place,
                isLive = mins <= 30L,
                isFullClock = useClock,
                periodLabel = if (c.exam != null) "即将考试" else if (totalPeriods > 1) "共${totalPeriods}节" else null,
                progress = null,
                focusCourse = c,
                timeRange = rangeOf(c),
            )
        }
    }
    // 3. 未来 7 天首节课
    for (d in 1L..7L) {
        val day = today.plusDays(d)
        if (day in holidays) continue
        val w = TermCalculator.rawWeekOf(termStart, day)
        val first = allCourses.filter { it.onDate(day, w, w in 1..termWeeks) && startOf(it) != null }
            .minByOrNull { startOf(it)!! } ?: continue
        val st = startOf(first)
        val eyebrow = if (d == 1L) "明天首节" else "周${WEEKDAY_CHARS[day.dayOfWeek.value - 1]}首节"
        return TodayHeroModel(
            eyebrow = eyebrow,
            figure = st?.format(TIME_FMT) ?: "--:--",
            unit = "",
            courseName = first.name,
            courseMeta = first.place,
            isLive = false,
            isFullClock = true,
            focusCourse = first,
            timeRange = rangeOf(first),
        )
    }
    val inTerm = !today.isBefore(termStart) && TermCalculator.weekOf(termStart, today) <= termWeeks
    return TodayHeroModel(
        eyebrow = if (inTerm) "今日课程" else "假期中",
        figure = "--",
        unit = "",
        courseName = if (inTerm) "今天没有课程安排" else "当前不在学期内",
        courseMeta = "",
        isLive = false,
        isFullClock = false,
    )
}
