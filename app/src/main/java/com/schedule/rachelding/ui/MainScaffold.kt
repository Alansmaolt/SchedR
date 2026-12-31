package com.schedule.rachelding.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WbSunny
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import com.schedule.rachelding.ui.common.GlassBarState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.ui.glass.GlassElevation
import com.schedule.rachelding.ui.glass.flClashLiquidGlass
import com.schedule.rachelding.ui.glass.FlClashGlassStyle
import com.schedule.rachelding.ui.glass.liquidGlassSurface
import com.schedule.rachelding.ui.glass.InteractiveHighlight
import com.schedule.rachelding.ui.profile.ProfileScreen
import com.schedule.rachelding.ui.navigation.LocalPageActive
import com.schedule.rachelding.ui.schedule.ScheduleScreen
import com.schedule.rachelding.data.pickup.IdentityCode
import com.schedule.rachelding.data.pickup.PickupLauncher
import com.schedule.rachelding.ui.theme.BarCenterVeil
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.BarScrim
import com.schedule.rachelding.ui.theme.BarTopGlint
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.SageBg
import com.schedule.rachelding.ui.theme.appBackground
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** 「首页」那个 tab（议程页）：1。返回键统一回到这里，不直接退到桌面。 */
private const val HOME_TAB = 1

/** 画布排课模式开关：开启时底栏让位，把底部空间还给排课表单 */
val LocalArrangeMode = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/**
 * 二级沉浸页开关：把 true 传给回调后，App 自己的悬浮玻璃底栏（含中央上滑把手、状态岛）
 * 整体隐藏，把底部空间与点击区域完整让给当前页面。
 *
 * ★ 与 [LocalArrangeMode] 同一套做法：由页面自己在进入时置 true、离开（DisposableEffect
 *   onDispose）时置 false，跟随页面组合生命周期，不靠一个没人回收的全局 Boolean。
 *   公开版（无公告控制台）永远不会调它，底栏行为与原来逐帧一致。
 */
val LocalAppChromeHidden = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** 主框架：内容 + 悬浮液态玻璃底栏（backdrop 实时折射课程内容） */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 提前取好 context：面板里的身份码入口要用，而它比原来那处 context 声明更早。
    val context = androidx.compose.ui.platform.LocalContext.current
    val xuexitongModel: com.schedule.rachelding.ui.xuexitong.XuexitongViewModel = viewModel()
    com.schedule.rachelding.ui.xuexitong.XuexitongNotificationPermissionEffect(xuexitongModel)
    val xuexitongState by xuexitongModel.state.collectAsStateWithLifecycle()
    // 学习页的数据源：教务考试/成绩 + 学习笔记。直接从 Application 容器取，
    // 这两者是进程级单例，没必要再包一层 ViewModel。
    val appContainer = (androidx.compose.ui.platform.LocalContext.current.applicationContext
        as com.schedule.rachelding.TimetableApp).container
    val tabStateHolder = rememberSaveableStateHolder()
    val backdrop = rememberLayerBackdrop()
    // 底栏 \ 圆钮的轻震：与分段栏同一个实现（KEYBOARD_TAP + 忽略系统触感总开关）
    val dockHaptic = com.schedule.rachelding.ui.common.rememberGlassHaptic()
    // 画布排课模式：底栏让位，否则会压住底部的排课表单（demo 也是这么处理的）
    var arrangeActive by remember { mutableStateOf(false) }
    // 沉浸式二级页（公告控制台）：页面进入时置 true、离开时还原，底栏与底部悬浮件一并让位
    var appChromeHidden by remember { mutableStateOf(false) }
    // 「我的」个人中心：从首页/课表右上角头像进（底栏已不再放「我的」Tab），全屏覆盖层 + 返回键退出
    var showProfile by remember { mutableStateOf(false) }
    // 底栏右侧独立圆钮：点开「常用功能」弹层（用户自己挑的常用应用，可编辑排序）
    var quickOpen by remember { mutableStateOf(false) }
    /** 常用功能面板的水滴起点：底栏右侧圆钮中心的屏幕坐标（px） */
    var quickAnchor by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var quickIds by remember { mutableStateOf(emptyList<String>()) }
    /** 「回家」日历覆盖层：高级设置里打开后，入口改到首页常用应用 */
    var showHomeCalendar by remember { mutableStateOf(false) }
    /** 校园服务账号管理覆盖层（服务页右上角「我的」） */
    var showServiceAccounts by remember { mutableStateOf(false) }
    /** 「我的」从哪一页起：学习页右上角直接落在教务登录 */
    var profileStart by remember { mutableStateOf(com.schedule.rachelding.ui.profile.ProfileStartPage.HOME) }


    // 面板里的功能模块，按主人指定的布局：
    //
    //   第一行：拼多多身份码 | 拼多多待取快递
    //   第二行：淘宝身份码   | 淘宝待取快递
    //
    // 菜鸟/京东/小红书不要。
    var showFriends by remember { mutableStateOf(false) }
    var showPower by remember { mutableStateOf(false) }
    /** 校园天气详情覆盖层（彩云天气 / 24h / 7日 / 指标网格） */
    var showWeatherDetail by remember { mutableStateOf(false) }
    /** 快递（码上取）覆盖层：和电费/座位同一套 OverlayRoute 进出场 */
    var showExpress by remember { mutableStateOf(false) }
    var expressInitialTab by remember { mutableStateOf(1) }
    /** 作业覆盖层：和电费/座位同一套 OverlayRoute 进出场 */
    var showHomework by remember { mutableStateOf(false) }
    var homeworkFocus by remember { mutableStateOf<String?>(null) }
    var homeworkAutoOpen by remember { mutableStateOf(false) }
    var homeworkFromNotice by remember { mutableStateOf(false) }
    /** 消息中心（学习通通知中心）：全 App 一份，首页铃铛与通知卡片都开它 */
    var showNoticeCenter by remember { mutableStateOf(false) }
    /** 学习通登录（从消息中心里点「连接学习通」触发） */
    var showXuexitongLogin by remember { mutableStateOf(false) }

    val closeHomework: () -> Unit = {
        if (homeworkFromNotice) {
            // 从消息中心长按作业进去的：退出作业页把消息中心重新浮出来
            showNoticeCenter = true
        }
        homeworkFocus = null
        homeworkAutoOpen = false
        homeworkFromNotice = false
        showHomework = false
    }

    // 取件码通知点开：落到快递页
    LaunchedEffect(com.aggapp.app.notify.ExpressOpenRequest.pending) {
        if (com.aggapp.app.notify.ExpressOpenRequest.pending) {
            com.aggapp.app.notify.ExpressOpenRequest.pending = false
            showExpress = true
        }
    }

    // 通知中心 / 课表长按的「直达某条作业」请求
    val pendingHomework by com.schedule.rachelding.ui.homework.HomeworkRequest.flow
        .collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(pendingHomework) {
        val req = pendingHomework ?: return@LaunchedEffect
        homeworkFocus = req.focusKey
        homeworkAutoOpen = req.autoOpen
        homeworkFromNotice = req.fromNoticeCenter
        showHomework = true
        com.schedule.rachelding.ui.homework.HomeworkRequest.consume()
    }
    /** 从常用应用点好友快捷入口时，要直接落在那个人的课表 */
    var pendingFriendId by remember { mutableStateOf<String?>(null) }
    /** 座位预约（学习通）覆盖层 */
    var showSeat by remember { mutableStateOf(false) }
    /** 空闲教室覆盖层：和座位/作业/快递同一套 OverlayRoute 进出场 */
    var showFreeClassroom by remember { mutableStateOf(false) }
    /** 外卖柜取件覆盖层 */
    var showMealLocker by remember { mutableStateOf(false) }
    /** 哈啰单车覆盖层；true 表示由「扫码骑车」快捷项进入，打开后直接调起扫码。 */
    var showHelloBike by remember { mutableStateOf(false) }
    var helloBikeStartScan by remember { mutableStateOf(false) }
    /** 「扫码骑车」先扫完码再进哈啰页：这里暂存扫到的车码 */
    var helloBikeScanCode by remember { mutableStateOf<String?>(null) }
    // 首页「扫码骑车」直接拉起扫码页（不再先开哈啰页）；扫到码后带着码进哈啰页走预检
    val hbScanLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        com.schedule.rachelding.ui.scan.ScanContract(),
    ) { raw ->
        if (!raw.isNullOrBlank()) {
            helloBikeScanCode = raw
            helloBikeStartScan = false
            showHelloBike = true
        }
    }
    /** 服务页当前在哪一栏（0 U净 / 1 外卖 / 2 快递 / 3 哈啰）；哈啰栏里不再叠一个状态岛 */
    var serviceSection by remember { mutableStateOf(0) }

    /** 常用应用 id → 动作（首页宫格与底栏右侧「常用功能」弹层共用） */
    val quickAction: (String) -> Unit = { id ->
        val Q = com.schedule.rachelding.data.local.QuickAppId
        when (id) {
            Q.TIMETABLE -> viewModel.setTab(0)
            Q.GRADES -> viewModel.openStudy(0)
            Q.EXAMS -> viewModel.openStudy(1)
            Q.BACK_HOME -> if (com.schedule.rachelding.data.local.DevFlagsState.showHome) showHomeCalendar = true
            Q.UJING -> viewModel.setTab(2)
            Q.NOTICES -> viewModel.requestOpenNotices()
            Q.FRIENDS -> showFriends = true
            Q.POWER -> showPower = true
            Q.SEAT -> showSeat = true
            Q.EXPRESS -> showExpress = true
            Q.FREE_CLASSROOM -> showFreeClassroom = true
            Q.MEAL_LOCKER -> showMealLocker = true
            Q.HELLOBIKE -> {
                helloBikeStartScan = false
                showHelloBike = true
            }
            Q.HELLOBIKE_SCAN -> {
                // 直接打开扫码页：扫完带码进哈啰页，中间不再先闪一下哈啰首页
                helloBikeScanCode = null
                helloBikeStartScan = false
                hbScanLauncher.launch(
                    com.schedule.rachelding.ui.scan.ScanContract.Request(
                        title = "扫哈啰车码",
                        hint = "对准车身上的二维码",
                        subHint = "哈啰单车",
                        manualDeviceNumber = true,
                    )
                )
            }
            Q.HOMEWORK -> {
                homeworkFocus = null
                homeworkAutoOpen = false
                homeworkFromNotice = false
                showHomework = true
            }
            else -> if (id.startsWith(Q.FRIEND_PREFIX)) {
                pendingFriendId = id.removePrefix(Q.FRIEND_PREFIX)
                showFriends = true
            }
        }
    }


    // 学习页的学校与账号：只服务成绩/考试，与课表来源分开。
    // 解密一次就够，key 变化（切学校、换账号）才重算。
    val studyKey = listOf(state.settings.studyBaseUrl, state.settings.baseUrl, state.settings.account,
        state.settings.passwordEnc, state.studyCredsEpoch, state.schedule?.baseUrl)
    var studyCreds by remember(studyKey) { mutableStateOf("" to "") }
    androidx.compose.runtime.LaunchedEffect(studyKey) {
        studyCreds = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { viewModel.studyCredsOf() }
    }
    val reportCache = remember(state.settings.baseUrl, state.settings.account) {
        val s = state.settings
        appContainer.scoreCache.forAccount(s.baseUrl, s.account)
    }

    // 好友页用的「我的本周课程」：与课程页同一套 EffectiveCourses 口径
    val friendWeek = remember(state.schedule, state.settings) {
        runCatching {
            com.schedule.rachelding.data.local.EffectiveCourses.currentWeek(state.settings)
        }.getOrDefault(0)
    }
    // 返回键：回首页，最后才交给系统退出。
    // 内层页（电费、好友课表、订单、笔记）自己的 BackHandler 会先响应，
    // 这里只兜住「停在某个 tab 里按返回」这一层。
    androidx.activity.compose.BackHandler(
        enabled = state.selectedTab != HOME_TAB,
    ) {
        viewModel.setTab(HOME_TAB)
    }

    // ★ 这两个回调要 remember：它们经 staticCompositionLocalOf 往下传，
    //   每次重组换一个 lambda 实例，整个 tab 页面子树都会跟着重组（跳过优化全失效）
    val setArrangeActive: (Boolean) -> Unit = remember { { on -> arrangeActive = on } }
    val setChromeHidden: (Boolean) -> Unit = remember { { hidden -> appChromeHidden = hidden } }

    // 底栏（与上方状态岛）是否显示：二级页、排课画布、沉浸页打开时都让位
    val chromeVisible = !arrangeActive && !appChromeHidden && !showProfile &&
        !showServiceAccounts && !showHomeCalendar && !showNoticeCenter
    val dockSelected = DockTabs.indexOfFirst { it.id == state.selectedTab }.coerceAtLeast(0)
    val dockGlyphs = com.schedule.rachelding.ui.common.rememberDockGlyphAnimator(DockTabs.size, dockSelected)

    Box(
        Modifier
            .fillMaxSize()
            .background(appBackground())
    ) {
        // 内容注册为玻璃折射源：底栏实时折射滚动的课程卡片
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
        ) {
            // 切 tab 自动归零底栏遮罩加深量，防止课表/今日页滚完切走残留
            LaunchedEffect(state.selectedTab) {
                com.schedule.rachelding.ui.common.GlassBarState.scrimBoost = 0f
            }
            AnimatedContent(
                targetState = state.selectedTab,
                // 切 tab：fade-through。旧页先用 100ms 淡出，新页稍后 240ms 淡入，
                // 两页不再同时半透明叠在一起（以前 200ms 交叉淡化，课表格子和首页卡片会糊成一片）。
                // 新页沿底栏方向轻移 6% 屏宽：点右边的 tab，内容从右边进来，与底栏透镜的走向一致。
                transitionSpec = {
                    val from = DockTabs.indexOfFirst { it.id == initialState }
                    val to = DockTabs.indexOfFirst { it.id == targetState }
                    val dir = if (from < 0 || to < 0) 0 else (to - from).sign
                    val rm = com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
                    val motion = com.schedule.rachelding.ui.theme.cds.CdsMotion
                    val inDelay = rm.scale(50)
                    val inDur = rm.scale(motion.durBase + 40)
                    val outDur = rm.scale(motion.durSnap - 20)
                    (
                        fadeIn(tween(inDur, delayMillis = inDelay, easing = motion.EaseOut)) +
                            slideInHorizontally(tween(inDur + inDelay, easing = motion.EaseOut)) { w ->
                                (w * 0.06f * dir).fastRoundToInt()
                            }
                    ) togetherWith (
                        fadeOut(tween(outDur, easing = motion.EaseInOut)) +
                            slideOutHorizontally(tween(outDur, easing = motion.EaseInOut)) { w ->
                                -(w * 0.03f * dir).fastRoundToInt()
                            }
                    )
                },
                label = "tab",
            ) { tab ->
                tabStateHolder.SaveableStateProvider(tab) {
                    CompositionLocalProvider(LocalPageActive provides (tab == state.selectedTab), LocalArrangeMode provides setArrangeActive, LocalAppChromeHidden provides setChromeHidden) {
                    when (tab) {
                        1 -> com.schedule.rachelding.ui.agenda.AgendaScreen(
                            viewModel = viewModel,
                            xuexitongModel = xuexitongModel,
                            // 常用应用的动作统一在 quickAction 里解释，工具栏共用同一个
                            onQuickAction = quickAction,
                            onOpenProfile = {
                                profileStart = com.schedule.rachelding.ui.profile.ProfileStartPage.HOME
                                showProfile = true
                            },
                            onOpenNoticeCenter = { showNoticeCenter = true },
                            onOpenExpress = { expressInitialTab = 1; showExpress = true },
                            onOpenExpressCode = { expressInitialTab = 0; showExpress = true },
                            onOpenPower = { showPower = true },
                            onOpenGrades = { viewModel.openStudy(0) },
                            onOpenExams = { viewModel.openStudy(1) },
                            onOpenWeather = { showWeatherDetail = true },
                            onOpenHomework = {
                                homeworkFocus = null
                                homeworkAutoOpen = false
                                homeworkFromNotice = false
                                showHomework = true
                            },
                        )
                        // 服务：U净（四小栏）+ 外卖 + 快递 + 哈啰，四栏都是页内嵌。ViewModel 用 Factory 注入自己的 Store，
                        // 与教务 / 学习通的状态完全隔离。
                        2 -> {
                            val req = state.ujingTabRequested
                            val ujingModel: com.schedule.rachelding.ui.ujing.UJingViewModel =
                                androidx.lifecycle.viewmodel.compose.viewModel(
                                    factory = com.schedule.rachelding.ui.ujing.UJingViewModel
                                        .Factory(appContainer.ujing),
                                )
                            androidx.compose.runtime.LaunchedEffect(req) {
                                if (req != null) {
                                    ujingModel.selectTab(
                                        if (req == "shower") com.schedule.rachelding.ui.ujing.UJingTab.Shower
                                        else com.schedule.rachelding.ui.ujing.UJingTab.Water,
                                    )
                                }
                            }
                            com.schedule.rachelding.ui.service.ServiceHubScreen(
                                ujing = ujingModel,
                                onSection = { serviceSection = it },
                                onOpenProfile = { showServiceAccounts = true },
                                requestedSection = if (req != null) {
                                    com.schedule.rachelding.ui.service.SERVICE_SECTION_UJING
                                } else null,
                                onSectionConsumed = { viewModel.consumeUJingTab() },
                            )
                        }
                        3 -> com.schedule.rachelding.ui.study.StudyScreen(
                            urp = appContainer.urp,
                            wzzy = appContainer.wzzy,
                            notes = appContainer.studyNotes,
                            cache = reportCache,
                            showHome = com.schedule.rachelding.data.local.DevFlagsState.showHome,
                            onOpenProfile = {
                                profileStart = com.schedule.rachelding.ui.profile.ProfileStartPage.TEACHING_ACCOUNT
                                showProfile = true
                            },
                            pickStore = appContainer.pickOverrides,
                            kaoyanRepo = appContainer.kaoyan,
                            kaoyanPlan = appContainer.kaoyanPlan,
                            kaoyanScore = appContainer.kaoyanScore,
                            kaoyanProfile = appContainer.kaoyanProfile,
                            settings = state.settings,
                            onChangeExam = appContainer.settings::changeManualExam,
                            onPickSchool = viewModel::setStudySchool,
                            focusSection = state.studySectionRequested,
                            studyBaseUrl = state.settings.studyBaseUrl.ifBlank { state.settings.baseUrl },
                            studyAccount = studyCreds.first,
                            studyPassword = studyCreds.second,
                            onSaveStudyCreds = viewModel::saveStudyCreds,
                            scheduleSourceBaseUrl = state.schedule?.baseUrl.orEmpty(),
                            onFixScheduleBaseUrl = viewModel::setBaseUrl,
                            keepAliveOn = state.settings.wzzyKeepAliveEnabled,
                            onToggleKeepAlive = viewModel::setWzzyKeepAliveEnabled,
                            wzzyPollStart = state.settings.wzzyPollStart,
                            wzzyPollEnd = state.settings.wzzyPollEnd,
                            onWzzyPollStartChange = viewModel::setWzzyPollStart,
                            onWzzyPollEndChange = viewModel::setWzzyPollEnd,
                            onFocusConsumed = viewModel::consumeStudySection,
                            heartbeatServiceOn = state.settings.urpHeartbeatServiceEnabled,
                            onToggleHeartbeatService = viewModel::setUrpHeartbeatServiceEnabled,
                            pollSettings = state.settings,
                            onPollStartChange = viewModel::setPollWindowStart,
                            onPollEndChange = viewModel::setPollWindowEnd,
                        )
                        else -> ScheduleScreen(
                            viewModel = viewModel,
                            xuexitongModel = xuexitongModel,
                            wzzy = appContainer.wzzy,
                            onOpenProfile = {
                                profileStart = com.schedule.rachelding.ui.profile.ProfileStartPage.HOME
                                showProfile = true
                            },
                        )
                    }
                    }
                }
            }
        }

        // 排课模式收起底栏：底部整块让给排课表单，避免两张卡叠在一起。
        // 进出场：下沉一半高度 + 淡出；回来时带一点过冲地浮上来（EaseOvershoot）。
        androidx.compose.animation.AnimatedVisibility(
            visible = chromeVisible,
            enter = dockEnter(),
            exit = dockExit(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    com.schedule.rachelding.ui.glass.FlClashLiquidGlassDock(
                        count = DockTabs.size,
                        selected = dockSelected,
                        onSelected = { idx ->
                            DockTabs.getOrNull(idx)?.let {
                                if (it.id != state.selectedTab) dockHaptic()
                                viewModel.setTab(it.id)
                            }
                        },
                        // 再点一次已选中的 tab：图标重播一遍（让「点到了」有回应）
                        onReselected = { idx -> dockGlyphs.reselect(idx) },
                        // 手指一按住 / 拖到某格就立刻开播，不等 setTab 的 StateFlow 回写那一两帧
                        onPress = { idx -> dockGlyphs.press(idx) },
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxWidth(),
                        barHeight = 62.dp,
                        barPadding = 4.dp,
                        lensGrowth = 8.dp,
                        lensOverhang = 10.dp,
                        accentTint = BrandGreen,
                        idleTint = InkDark,
                        scrimBoost = { com.schedule.rachelding.ui.common.GlassBarState.scrimBoost },
                    ) { idx, tint, scale ->
                        val tab = DockTabs.getOrNull(idx) ?: DockTabs.first()
                        DockTabContent(tab = tab, motion = dockGlyphs[idx], tint = tint, scale = scale)
                    }
                }
                Spacer(Modifier.width(10.dp))
                DockTrailingButton(
                    backdrop = backdrop,
                    open = quickOpen,
                    onClick = {
                        dockHaptic()
                        quickOpen = !quickOpen
                    },
                    onAnchor = { quickAnchor = it },
                )
            }
        }

        // 哈啰多会话状态岛：底栏上方、任何 tab 可见（对应财小通付款页的状态岛）
        androidx.compose.animation.AnimatedVisibility(
            // 已经在「服务 → 哈啰」里看同一个行程了，岛上再点一下又是整页盖上来，所以这一栏不显示
            visible = chromeVisible &&
                !(state.selectedTab == 2 && serviceSection == com.schedule.rachelding.ui.service.SERVICE_SECTION_HELLOBIKE),
            enter = fadeIn(tween(com.schedule.rachelding.ui.theme.cds.CdsReduceMotion.scale(com.schedule.rachelding.ui.theme.cds.CdsMotion.durBase))),
            exit = fadeOut(tween(com.schedule.rachelding.ui.theme.cds.CdsReduceMotion.scale(com.schedule.rachelding.ui.theme.cds.CdsMotion.durSnap))),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box(
                Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp),
                contentAlignment = Alignment.Center,
            ) {
                com.schedule.rachelding.hellobike.HellobikeStatusIsland(
                    onOpen = { showHelloBike = true },
                )
            }
        }

    }

    // ── 「常用功能」面板：放在 layerBackdrop 之外（根 Box 内），才能拿到主框架那份真实内容
    //    当玻璃折射源 —— 跟底栏同一份 backdrop，材质才会一致（透明、能透出下面的内容）。
    //    与底栏同级但排在底栏之后绑定 → 收起动画里那颗圆钮不会被面板盖住。
    com.schedule.rachelding.ui.common.QuickPanel(
        open = quickOpen,
        anchor = quickAnchor,
        ids = quickIds,
        onPick = { id ->
            quickOpen = false
            quickAction(id)
        },
        onDismiss = { quickOpen = false },
        backdrop = backdrop,
        onSaved = {
            // 抽屉自己那份改了：只刷新抽屉的 id，首页「常用应用」不受影响（两边独立）
            quickIds = runCatching {
                com.schedule.rachelding.ui.agenda.loadPanelQuickIds(context)
            }.getOrDefault(emptyList())
        },
    )

    com.schedule.rachelding.ui.common.OverlayRoute(visible = showFriends) {
        com.schedule.rachelding.ui.friends.FriendsScreen(
            // ★ 必须走 mergedCourses：手动添加的课程存在 settings.customCourses 里，
            //   不在教务课表缓存中。只传 schedule.courses 的话，
            //   「共同空闲」会漏掉自己手动加的那些课，算出来的空档是假的。
            myAllCourses = remember(state.schedule, state.settings.customCourses) {
                com.schedule.rachelding.data.local.mergedCourses(state.schedule, state.settings)
            },
            myPeriods = state.settings.periodTimes(),
            myAccount = state.settings.account,
            myBaseUrl = state.settings.baseUrl,
            myName = state.schedule?.student?.name.orEmpty(),
            myAdjustments = state.courseAdjustments,
            myHidden = state.settings.hiddenCourses,
            periodTimes = state.settings.periodTimes(),
            // weekStart 必须是本周一。以前直接传 LocalDate.now()，
            // 于是「今天」被当成周一画在表头第一列，后面的「二三四」跟着整体错位一天。
            weekStart = java.time.LocalDate.now()
                .minusDays((java.time.LocalDate.now().dayOfWeek.value - 1).toLong()),
            today = java.time.LocalDate.now(),
            week = friendWeek,
            termWeeks = state.settings.termWeeks,
            initialFriendId = pendingFriendId,
            onQuickAppsChanged = { viewModel.bumpQuickApps() },
            onBack = {
                showFriends = false
                pendingFriendId = null
            },
        )
    }

    com.schedule.rachelding.ui.common.OverlayRoute(visible = showSeat) {
        com.schedule.rachelding.ui.seat.SeatScreen(onBack = { showSeat = false })
    }

    if (showFreeClassroom) {
        // 侧滑/返回键 → 关闭覆盖层回上页，不退出 App
        androidx.activity.compose.BackHandler(enabled = true) { showFreeClassroom = false }
    }
    com.schedule.rachelding.ui.common.OverlayRoute(visible = showFreeClassroom) {
        com.schedule.rachelding.ui.freeclassroom.FreeClassroomScreen(
            urp = appContainer.urp,
            settings = state.settings,
            onBack = { showFreeClassroom = false },
        )
    }

    if (showWeatherDetail) {
        androidx.activity.compose.BackHandler(enabled = true) { showWeatherDetail = false }
    }
    com.schedule.rachelding.ui.common.OverlayRoute(visible = showWeatherDetail) {
        com.schedule.rachelding.ui.agenda.WeatherDetailScreen(
            settings = state.settings,
            onSaveCaiyunToken = viewModel::setCaiyunToken,
            onClose = { showWeatherDetail = false },
        )
    }

    if (showHomework) {
        // 返回先关作答页（HomeworkHost 内部的 BackHandler），再关整个覆盖层回到原处，
        // 而不是直接退到桌面。
        androidx.activity.compose.BackHandler(enabled = true) { closeHomework() }
    }
    com.schedule.rachelding.ui.common.OverlayRoute(visible = showHomework) {
        com.schedule.rachelding.ui.homework.HomeworkHost(
            focusKey = homeworkFocus,
            autoOpen = homeworkAutoOpen,
            onBack = closeHomework,
        )
    }

    com.schedule.rachelding.ui.common.OverlayRoute(visible = showExpress) {
        // 必须包一层 AggTheme：否则覆盖层用的是主 App 的 M3 配色，
        // 登录卡片会变成紫色系，和 CDS 不搭。
        com.aggapp.app.ui.theme.AggTheme {
            com.aggapp.app.ui.AggScaffold(
                initialTab = expressInitialTab,
                onExit = { showExpress = false },
            )
        }
    }

    com.schedule.rachelding.ui.common.OverlayRoute(visible = showPower) {
        com.schedule.rachelding.ui.power.PowerScreen(onBack = { showPower = false })
    }

    com.schedule.rachelding.ui.common.OverlayRoute(visible = showMealLocker) {
        com.schedule.rachelding.meal.MealLockerScreen(onClose = { showMealLocker = false })
    }

    com.schedule.rachelding.ui.common.OverlayRoute(visible = showHelloBike) {
        com.schedule.rachelding.hellobike.HellobikeScreen(
            startScan = helloBikeStartScan,
            initialCode = helloBikeScanCode,
            onClose = {
                showHelloBike = false
                helloBikeStartScan = false
                helloBikeScanCode = null
            },
        )
    }

    // ── 「我的」个人中心（全屏覆盖层，支持跟手侧滑预测性返回）
    com.schedule.rachelding.ui.common.SlideOverlay(
        visible = showProfile,
        onBack = { showProfile = false },
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            com.schedule.rachelding.ui.navigation.LocalPageActive provides showProfile,
        ) {
            ProfileScreen(
                viewModel,
                xuexitongModel,
                onClose = { showProfile = false },
                initialPage = profileStart,
            )
        }
    }

    // ── 「回家」日历覆盖层（入口在首页常用应用，高级设置里打开才出现）
    if (showHomeCalendar) {
        androidx.activity.compose.BackHandler(enabled = true) { showHomeCalendar = false }
    }
    com.schedule.rachelding.ui.common.OverlayRoute(visible = showHomeCalendar) {
        com.schedule.rachelding.ui.study.HomeCalendarPage(
            store = appContainer.pickOverrides,
            haptic = dockHaptic,
            onClose = { showHomeCalendar = false },
        )
    }

    // ── 校园服务账号管理覆盖层（服务页右上角「我的」，支持跟手侧滑返回）
    com.schedule.rachelding.ui.common.SlideOverlay(
        visible = showServiceAccounts,
        onBack = { showServiceAccounts = false },
    ) {
        com.schedule.rachelding.ui.profile.ServiceAccountsPage(
                onClose = { showServiceAccounts = false },
                onOpenTarget = { target ->
                    showServiceAccounts = false
                    when (target) {
                        com.schedule.rachelding.ui.profile.ServiceAccountTarget.UJING ->
                            serviceSection = com.schedule.rachelding.ui.service.SERVICE_SECTION_UJING
                        com.schedule.rachelding.ui.profile.ServiceAccountTarget.MEAL_LOCKER ->
                            serviceSection = com.schedule.rachelding.ui.service.SERVICE_SECTION_MEAL
                        com.schedule.rachelding.ui.profile.ServiceAccountTarget.EXPRESS ->
                            serviceSection = com.schedule.rachelding.ui.service.SERVICE_SECTION_EXPRESS
                        com.schedule.rachelding.ui.profile.ServiceAccountTarget.HELLOBIKE ->
                            serviceSection = com.schedule.rachelding.ui.service.SERVICE_SECTION_HELLOBIKE
                        com.schedule.rachelding.ui.profile.ServiceAccountTarget.XUEXITONG -> showProfile = true
                    }
                    viewModel.setTab(2)
                },
            )
    }

    // 学习通状态在进首页就拉起来：铃铛红点、消息中心都要用，不能等切到课程页才初始化
    LaunchedEffect(Unit) { xuexitongModel.enter() }
    // 点通知栏 / 小组件进通知中心：全 App 统一在这里消费
    LaunchedEffect(state.openNoticesRequested) {
        if (state.openNoticesRequested) {
            showNoticeCenter = true
            viewModel.consumeOpenNotices()
        }
    }
    LaunchedEffect(xuexitongState.loggedIn, xuexitongState.sessionExpired) {
        if (xuexitongState.loggedIn && !xuexitongState.sessionExpired) showXuexitongLogin = false
    }

    // ── 消息中心（学习通通知中心）：全屏二级页，支持跟手侧滑预测性返回
    com.schedule.rachelding.ui.common.SlideOverlay(
        visible = showNoticeCenter,
        onBack = { showNoticeCenter = false },
    ) {
        val xs = xuexitongState
        val noticeCourses = remember(state.schedule, state.settings, state.term) {
            runCatching {
                val spec = state.term
                    ?: state.schedule?.let {
                        com.schedule.rachelding.data.TermSpec(it.xnm, it.term)
                    }
                    ?: com.schedule.rachelding.data.TermSpec(
                        com.schedule.rachelding.data.TermCalculator.autoTerm().xnm,
                        com.schedule.rachelding.data.TermCalculator.autoTerm().term,
                    )
                com.schedule.rachelding.data.local.mergedCourses(
                    state.schedule, state.settings, state.settings.termStartFor(spec),
                )
            }.getOrDefault(emptyList())
        }
        val noticeNow by androidx.compose.runtime.produceState(
            initialValue = System.currentTimeMillis(),
        ) {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                value = System.currentTimeMillis()
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(
            com.schedule.rachelding.ui.navigation.LocalPageActive provides showNoticeCenter,
        ) {
        com.schedule.rachelding.ui.xuexitong.NoticeCenterScreen(
            notices = xs.notices,
            locallyReadIds = xs.locallyReadIds,
            archivedIds = xs.archivedIds,
            doneTaskKeys = xs.doneTaskKeys,
            unreadCount = xs.unreadCount,
            lastFetchAt = xs.lastFetchAt,
            loggedIn = xs.loggedIn,
            sessionExpired = xs.sessionExpired,
            busy = xs.busy,
            courses = noticeCourses,
            onBack = { showNoticeCenter = false },
            onRefresh = { xuexitongModel.refresh() },
            onMarkAllRead = { xuexitongModel.markAllRead() },
            onMarkRead = xuexitongModel::markRead,
            onArchive = xuexitongModel::archive,
            onUnarchive = xuexitongModel::unarchive,
            onArchiveRead = { xuexitongModel.archiveRead() },
            onTaskDone = { key, done -> xuexitongModel.setTaskDone(key, done) },
            onConnect = {
                showNoticeCenter = false
                showXuexitongLogin = true
            },
            now = noticeNow,
            onApplyChange = { change ->
                // 直接进课程页的画布排课：新时间作为幽灵块涂在课表上
                com.schedule.rachelding.ui.schedule.ScheduleChangeRequest.pending = change
                showNoticeCenter = false
                viewModel.setTab(0)
            },
        )
        }
    }

    // ── 学习通登录（消息中心里点「连接学习通」）
    if (showXuexitongLogin) {
        val xs = xuexitongState
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showXuexitongLogin = false },
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(
                skipPartiallyExpanded = true,
            ),
            containerColor = com.schedule.rachelding.ui.theme.SheetColor,
        ) {
            com.schedule.rachelding.ui.common.SyncSystemBarIcons()
            Column(Modifier.padding(horizontal = CdsSpace.lg).padding(bottom = 28.dp)) {
                com.schedule.rachelding.ui.xuexitong.XuexitongLogin(
                    state = xs,
                    model = xuexitongModel,
                    showHeading = true,
                    submitLabel = if (xs.sessionExpired) "重新登录学习通" else "登录学习通",
                )
                com.schedule.rachelding.ui.common.ServiceMessage(xs.message, xs.error)
            }
        }
    }

    // 抽屉「常用功能」的图标列表：打开面板时（以及首次）从抽屉自己的存储读
    LaunchedEffect(quickOpen) {
        if (quickOpen || quickIds.isEmpty()) {
            quickIds = runCatching {
                com.schedule.rachelding.ui.agenda.loadPanelQuickIds(context)
            }.getOrDefault(emptyList())
        }
    }

    // 检查更新（公开版生效）：冷启动 + 切回前台（1h 节流 + ETag 304）+ 断网恢复自动补查
    LaunchedEffect(Unit) { viewModel.autoCheckUpdate() }
    // 远程公告：同一时机拉一次（30 分钟节流），命中就弹一次
    LaunchedEffect(Unit) { viewModel.autoCheckNotice() }
    // 常驻后台不销毁时 LaunchedEffect 不会重跑；回到前台再查一次（1h 节流在 VM 里）
    val lcOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lcOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME) viewModel.autoCheckUpdate()
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME) viewModel.autoCheckNotice()
        }
        lcOwner.lifecycle.addObserver(obs)
        onDispose { lcOwner.lifecycle.removeObserver(obs) }
    }
    // 仅公开版：从无网恢复联网时触发一次节流保护下的热检查，不冷启动也能及时收到新版本
    if (com.schedule.rachelding.BuildConfig.UPDATE_MANIFEST_ENABLED) {
        androidx.compose.runtime.DisposableEffect(context) {
            val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
                as? android.net.ConnectivityManager
            var lostSeen = false
            val cb = object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onLost(network: android.net.Network) {
                    lostSeen = true
                }
                override fun onAvailable(network: android.net.Network) {
                    if (lostSeen) {
                        lostSeen = false
                        viewModel.autoCheckUpdate()
                    }
                }
            }
            val registered = cm != null && runCatching { cm.registerDefaultNetworkCallback(cb); true }.getOrDefault(false)
            onDispose {
                if (registered) runCatching { cm?.unregisterNetworkCallback(cb) }
            }
        }
    }
    state.notice?.let { n ->
        com.schedule.rachelding.ui.notice.NoticeDialog(
            notice = n,
            onClose = { viewModel.dismissNotice() },
        )
    }
    // 私有版公告控制台的回调：发完即弹、可强制检查
    androidx.compose.runtime.SideEffect {
        com.schedule.rachelding.ui.notice.NoticeAdminUi.onShow = { viewModel.showNoticeNow(it) }
        com.schedule.rachelding.ui.notice.NoticeAdminUi.onCheck = { viewModel.forceCheckNotice() }
    }
    state.updateAvailable?.let { info ->
        com.schedule.rachelding.ui.update.UpdateDialog(
            info = info,
            onDownload = {
                com.schedule.rachelding.ui.update.openUpdatePage(context, info)
                viewModel.dismissUpdatePrompt()
            },
            onLater = { viewModel.dismissUpdatePrompt() },
            onSkipVersion = { viewModel.skipUpdateVersion(info.version) },
        )
    }
}

/**
 * 液态玻璃底栏（AndroidLiquidGlass 官方 LiquidBottomTabs 交互）：
 * - 药丸可随手指在选项间无极拖动，松手回弹到最近档位，边缘经过时 lens 色散折射
 * - 手指按下时整体微微放大，药丸带阻尼压缩 + 速度挤压形变
 * - 高光跟随手指位置（AGSL 镜面反射）
 */




/** 底栏右侧独立圆形玻璃按钮：点开「常用功能」弹层（照财小通底栏右侧那颗独立钮） */
@Composable
private fun DockTrailingButton(
    backdrop: Backdrop,
    open: Boolean,
    onClick: () -> Unit,
    onAnchor: (androidx.compose.ui.geometry.Offset) -> Unit = {},
) {
    // ★ 必须 remember：以前每次重组都 new 一个 InteractionSource，按压状态会被丢掉，
    //   按下缩放偶发不回弹
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = androidx.compose.animation.core.spring(stiffness = 600f),
        label = "dockTrailingScale",
    )
    Box(
        Modifier
            .size(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .flClashLiquidGlass(
                backdrop = backdrop,
                style = FlClashGlassStyle.button(IsDark),
            )
            .onGloballyPositioned {
                onAnchor(
                    it.positionInRoot() +
                        androidx.compose.ui.geometry.Offset(it.size.width / 2f, it.size.height / 2f),
                )
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // 九宫格 ⇄ ✕：面板展开时收拢成关闭符号，带一点过冲的旋转
        com.schedule.rachelding.ui.common.DockAppsGlyph(
            open = open,
            tint = com.schedule.rachelding.ui.theme.InkDark,
            modifier = Modifier
                .size(24.dp)
                .semantics { contentDescription = if (open) "收起常用功能" else "常用功能" },
        )
    }
}

/**
 * 底栏 Tab 内容：动态图标在上（25dp）、11sp 文字在下，跟随透镜整体缩放（youwu 同款排版）。
 * 图标的动作与选中填充见 [com.schedule.rachelding.ui.common.DockGlyphIcon]。
 */
@Composable
private fun DockTabContent(
    tab: DockTab,
    motion: com.schedule.rachelding.ui.common.DockGlyphMotion,
    tint: Color,
    scale: Float,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        com.schedule.rachelding.ui.common.DockGlyphIcon(
            glyph = tab.glyph,
            motion = motion,
            tint = tint,
            modifier = Modifier.size(25.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            tab.label,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1,
        )
    }
}

/** 底栏一格：tab id（页面内容按 id 分支）+ 动态图标 + 文字 */
private class DockTab(
    val id: Int,
    val glyph: com.schedule.rachelding.ui.common.DockGlyph,
    val label: String,
)

/** 底栏顺序（位置 0..3）：今日 · 课程 · 服务 · 学习。切 tab 的方向感也按这个顺序算。 */
private val DockTabs = listOf(
    DockTab(1, com.schedule.rachelding.ui.common.DockGlyph.Today, "今日"),
    DockTab(0, com.schedule.rachelding.ui.common.DockGlyph.Course, "课程"),
    DockTab(2, com.schedule.rachelding.ui.common.DockGlyph.Service, "服务"),
    DockTab(3, com.schedule.rachelding.ui.common.DockGlyph.Study, "学习"),
)

/** 底栏回来：从下方浮上来，末端带一点过冲 */
private fun dockEnter(): androidx.compose.animation.EnterTransition {
    val rm = com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
    val motion = com.schedule.rachelding.ui.theme.cds.CdsMotion
    return fadeIn(tween(rm.scale(motion.durBase), easing = motion.EaseOut)) +
        androidx.compose.animation.slideInVertically(
            tween(rm.scale(motion.durSheet), easing = motion.EaseOvershoot),
        ) { it / 2 }
}

/** 底栏让位：下沉一半高度 + 淡出 */
private fun dockExit(): androidx.compose.animation.ExitTransition {
    val rm = com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
    val motion = com.schedule.rachelding.ui.theme.cds.CdsMotion
    return fadeOut(tween(rm.scale(motion.durSnap + 40), easing = motion.EaseInOut)) +
        androidx.compose.animation.slideOutVertically(
            tween(rm.scale(motion.durBase), easing = motion.EaseInOut),
        ) { it / 2 }
}
