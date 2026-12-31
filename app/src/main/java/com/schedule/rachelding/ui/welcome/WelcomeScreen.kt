package com.schedule.rachelding.ui.welcome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import com.schedule.rachelding.ui.theme.cds.cdsTopHighlight
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSegmented
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.glass.liquidPress
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.schedule.rachelding.SyncScheduler
import kotlinx.coroutines.delay
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.ui.MainUiState
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.ServiceMessage
import com.schedule.rachelding.ui.login.TeachingLoginForm
import com.schedule.rachelding.ui.navigation.PageStack
import com.schedule.rachelding.ui.navigation.PageMotion
import com.schedule.rachelding.ui.profile.*
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.xuexitong.XuexitongLogin
import com.schedule.rachelding.ui.xuexitong.XuexitongNotificationPermissionEffect
import com.schedule.rachelding.ui.xuexitong.XuexitongViewModel

private enum class WelcomeStep(val label: String, val title: String, val subtitle: String) {
    INTRO("欢迎", "欢迎使用 SchedR", "课程、日程与提醒，一站搞定"),
    TEACHING("教务", "连接教务账户", "使用学校教务系统的学号和密码，导入本学期课表。"),
    SERVICES("服务", "连接校园服务", "连接 U净、学习通与哈啰账户，按需登录；不登录也能先用课表。"),
    PREFERENCES("偏好", "按你的习惯看课表", "调整常用设置，之后也能在“我的”里修改。"),
    READY("完成", "设置好了", "你的校园日常，准备就绪。"),
}

/** 顶栏进度只数真正要配置的 4 步：欢迎页不显示头部，进度条也不含欢迎页。 */
private val SetupSteps = listOf(
    WelcomeStep.TEACHING,
    WelcomeStep.SERVICES,
    WelcomeStep.PREFERENCES,
    WelcomeStep.READY,
)

@Composable
fun WelcomeScreen(mainModel: MainViewModel) {
    val main by mainModel.state.collectAsStateWithLifecycle()
    // Same activity-scoped models as the bottom navigation and account settings.
    val xuexitongModel: XuexitongViewModel = viewModel()
    val xuexitong by xuexitongModel.state.collectAsStateWithLifecycle()
    val currentIcon by mainModel.iconStyle.collectAsStateWithLifecycle()
    // U净 与主界面共用同一个 Activity 级 ViewModel（同 key），登录态与「U净」页实时互通。
    val context = LocalContext.current
    // 哈啰账户（本机加密存储）：欢迎页服务步可直接登录 / 查看登录态
    val hbStore = remember(context) { com.schedule.rachelding.hellobike.HbStore(context.applicationContext) }
    var hbPhone by remember { mutableStateOf("") }
    var showHellobike by rememberSaveable { mutableStateOf(false) }
    fun refreshHbAccount() {
        hbPhone = runCatching { hbStore.account()?.phone.orEmpty() }.getOrDefault("")
    }
    LaunchedEffect(Unit) { refreshHbAccount() }
    val ujingFactory = remember(context) {
        com.schedule.rachelding.ui.ujing.UJingViewModel.Factory(
            com.schedule.rachelding.data.ujing.UJingStore(context.applicationContext),
        )
    }
    val ujingModel: com.schedule.rachelding.ui.ujing.UJingViewModel = viewModel(factory = ujingFactory)
    val ujing by ujingModel.state.collectAsStateWithLifecycle()
    XuexitongNotificationPermissionEffect(xuexitongModel)
    var step by rememberSaveable { mutableIntStateOf(main.settings.welcomeStep) }
    var service by rememberSaveable { mutableStateOf<String?>(null) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    val holder = rememberSaveableStateHolder()
    val keyboard = LocalSoftwareKeyboardController.current
    val busy = main.loginBusy || main.firstFetchActive || main.welcomeSaving ||
        xuexitong.busy || ujing.loginBusy

    fun go(next: Int) {
        keyboard?.hide()
        service = null
        step = next.coerceIn(0, WelcomeStep.entries.lastIndex)
        mainModel.setWelcomeStep(step)
    }
    fun back() {
        keyboard?.hide()
        if (!main.loginBusy && !main.firstFetchActive && !main.welcomeSaving) {
            if (service != null) service = null else go(step - 1)
        }
    }
    LaunchedEffect(xuexitong.loggedIn) {
        if (service == "xuexitong" && xuexitong.loggedIn) {
            service = null
        }
    }

    val pages = WelcomeStep.entries.take(step + 1).map { it.name } + listOfNotNull(service)
    WelcomeTheme {
            val isService = service != null
            val current = WelcomeStep.entries[step]
            val canContinue = !busy && (current != WelcomeStep.TEACHING ||
                (main.loggedIn && !main.firstFetchFailed))
            WelcomeLayout(
                step = current,
                onBack = if (current == WelcomeStep.INTRO) null else ::back,
                backEnabled = !main.loginBusy && !main.firstFetchActive && !main.welcomeSaving,
                onJumpStep = { target ->
                    // 只允许回跳已走过的配置步，且服务子页/保存中不动。
                    if (!busy && !isService && target < step) go(target)
                },
                nextLabel = when {
                    isService -> "返回账户列表"
                    current == WelcomeStep.INTRO -> "开始设置"
                    current == WelcomeStep.READY -> if (main.loggedIn) "开始使用" else "完成并去登录"
                    else -> "下一步"
                },
                nextEnabled = if (isService) !busy else canContinue,
                finishIcon = current == WelcomeStep.READY && main.loggedIn,
                saving = main.welcomeSaving,
                onNext = {
                    if (isService) { keyboard?.hide(); service = null }
                    else if (current == WelcomeStep.READY) mainModel.finishWelcome()
                    else go(current.ordinal + 1)
                },
                // 跳过：只越过当前这一步、停在下一步，不再一步跳完整段引导。
                // 只有最后一步才收尾（「完成并去登录」/「开始使用」）。
                skip = if (current != WelcomeStep.READY && !busy)
                    ({ go(current.ordinal + 1) }) else null,
                error = main.welcomeError,
                servicePage = isService,
            ) {
                PageStack(pages, ::back, motion = PageMotion.WELCOME) { page ->
                    holder.SaveableStateProvider(page) {
                        val current = if (page == "xuexitong") WelcomeStep.SERVICES else WelcomeStep.valueOf(page)
                        WelcomeBody(step = current,
                            title = when (page) {
                                "xuexitong" -> "登录学习通账户"
                                else -> current.title
                            },
                            subtitle = when (page) {
                                "xuexitong" -> "登录后自动汇总作业、签到与课程公告，课表页会显示通知卡片。"
                                else -> if (current == WelcomeStep.READY && !main.loggedIn)
                                    "偏好已保存，接下来登录教务账户即可查看课程。" else current.subtitle
                            },
                            isService = page == "xuexitong",
                        ) {
                            when (page) {
                                "xuexitong" -> {
                                    XuexitongLogin(xuexitong, xuexitongModel, showHeading = false, submitLabel = "登录学习通")
                                    ServiceMessage(xuexitong.message, xuexitong.error)
                                }
                                else -> when (current) {
                                    WelcomeStep.INTRO -> WelcomeIntro(currentIcon)
                                    WelcomeStep.TEACHING -> TeachingSetup(main, mainModel)
                                    WelcomeStep.SERVICES -> {
                                        SettingsSection {
                                            SetupAccountItem("U净账户", com.schedule.rachelding.ui.ujing.UJingIcon,
                                                if (ujing.loggedIn) maskAccount(ujing.mobile) else "手机号 + 验证码登录，饮水、洗浴、吹风与洗衣",
                                                ujing.loggedIn, ujing.loginBusy) { ujingModel.openLogin() }
                                            SetupAccountItem("学习通账户", CdsIcons.Notifications,
                                                if (xuexitong.loggedIn) maskAccount(xuexitong.phone).ifBlank { "网页登录" } else "自动汇总作业、签到与课程公告",
                                                xuexitong.loggedIn && !xuexitong.sessionExpired, xuexitong.busy) { service = "xuexitong" }
                                            SetupAccountItem("哈啰账户", CdsIcons.DirectionsBike,
                                                if (hbPhone.isNotBlank()) maskAccount(hbPhone) else "手机号 + 验证码登录，扫码骑行与骑行卡",
                                                hbPhone.isNotBlank(), false) { showHellobike = true }
                                        }
                                        SettingsHint("外卖柜（微信授权）、快递平台（拼多多 / 淘宝）也能登录，之后在「服务」页右上角「我的」里随时添加。")
                                    }
                                    WelcomeStep.PREFERENCES -> {
                                        SettingsSection("外观") {
                                            Column(Modifier.fillMaxWidth().padding(CdsSpace.lg),
                                                verticalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
                                                Text("主题风格", color = InkMid, fontSize = CdsType.bodySm)
                                                // 与个性化页同一套：自动（浅色瑞士仪器 / 深色纯黑工业）+ 10 套主题风格
                                                val autoTheme = com.schedule.rachelding.ui.theme.ThemePreference.useSystemDefaultTheme
                                                val curTheme = com.schedule.rachelding.ui.theme.ThemePreference.manualBackdropTheme
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(CdsSpace.xs),
                                                ) {
                                                    ThemeChip("自动", autoTheme) { mainModel.setBackdropTheme("") }
                                                    com.schedule.rachelding.ui.theme.BackdropTheme.entries.forEach { t ->
                                                        ThemeChip(t.zhTitle, !autoTheme && curTheme == t) {
                                                            mainModel.setBackdropTheme(t.stored)
                                                        }
                                                    }
                                                }
                                                Text("桌面图标", color = InkMid, fontSize = CdsType.bodySm)
                                                com.schedule.rachelding.ui.profile.IconStylePicker(
                                                    current = currentIcon,
                                                    onPick = { mainModel.setIconStyle(it) },
                                                )
                                                Text("点选即预览，返回桌面后生效", color = InkGray, fontSize = CdsType.caption)
                                            }
                                        }
                                        SettingsSection {
                                            SettingsSwitchItem("显示周末", CdsIcons.DateRange,
                                                "显示周六、周日", main.settings.showWeekend,
                                                mainModel::setShowWeekend, divider = true, subtitleColor = InkMid)
                                        }
                                        SettingsSection("学期与作息") {
                                            val term = main.term ?: TermCalculator.autoTerm()
                                            SettingsItem("第一周第一天", CdsIcons.Event,
                                                value = mainModel.termStartOf(main.settings, term).toString(), divider = true, valueColor = InkMid) { editor = "date" }
                                            SettingsItem("学期周数", CdsIcons.CalendarMonth,
                                                value = "${main.settings.termWeeks} 周", divider = true, valueColor = InkMid) { editor = "weeks" }
                                            SettingsItem("上课时间", CdsIcons.Schedule,
                                                "内置作息，可选不可改",
                                                value = (com.schedule.rachelding.data.model.PeriodPreset.ofName(main.settings.periodPreset)
                                                    ?: com.schedule.rachelding.data.model.PeriodPreset.detect(main.settings.periodTimes())
                                                    ?: com.schedule.rachelding.data.model.PeriodPreset.TGU).label) { editor = "periods" }
                                        }
                                        if (main.settings.passwordEnc.isBlank())
                                            SettingsHint("教务登录需要验证码，课表在登录时导入一次即可。")
                                    }
                                    WelcomeStep.READY -> {
                                        ReadyMark(currentIcon)
                                        SettingsSection("账户连接") {
                                            SetupStatus("教务账户", if (main.loggedIn) "已保存" else "稍后登录", main.loggedIn)
                                            SetupStatus("U净账户", if (ujing.loggedIn) "已登录" else "稍后登录", ujing.loggedIn)
                                            SetupStatus("学习通账户", if (xuexitong.loggedIn) "已登录" else "稍后登录", xuexitong.loggedIn && !xuexitong.sessionExpired)
                                            SetupStatus("哈啰账户", if (hbPhone.isNotBlank()) "已登录" else "稍后登录", hbPhone.isNotBlank())
                                        }
                                        SettingsSection("课表偏好") {
                                            SettingsValue("显示周末", if (main.settings.showWeekend) "开启" else "关闭", InkMid)
                                            SettingsValue("外观", run {
                                                val auto = com.schedule.rachelding.ui.theme.ThemePreference.useSystemDefaultTheme
                                                if (auto) "跟随系统"
                                                else com.schedule.rachelding.ui.theme.ThemePreference.manualBackdropTheme.zhTitle
                                            }, InkMid)
                                            SettingsValue("课表来源", "URP 教务系统", InkMid)
                                            SettingsValue("学期周数", "${main.settings.termWeeks} 周", InkMid)
                                        }
                                        SettingsHint("学习通通知可在课程页卡片中查看；教务课表在登录后导入一次。")
                                    }
                                }
                            }
                        }
                    }
                }
            }

        if (ujing.loginDialog) {
            com.schedule.rachelding.ui.ujing.UJingLoginDialog(ujing, ujingModel)
        }

        // 哈啰账户登录页：整页盖在欢迎流程上，返回 / 关闭后回到服务步并刷新登录态
        if (showHellobike) {
            com.schedule.rachelding.hellobike.HellobikeScreen(onClose = {
                showHellobike = false
                refreshHbAccount()
            })
        }

        ProfileEditors(editor, main.settings,
            mainModel.termStartOf(main.settings, main.term ?: TermCalculator.autoTerm()), mainModel) { editor = null }
    }
}

@Composable
private fun WelcomeLayout(
    step: WelcomeStep, onBack: (() -> Unit)?, backEnabled: Boolean,
    onJumpStep: (Int) -> Unit,
    nextLabel: String, nextEnabled: Boolean, finishIcon: Boolean = false,
    saving: Boolean, onNext: () -> Unit,
    skip: (() -> Unit)?, error: String?, servicePage: Boolean, content: @Composable () -> Unit,
) {
    val showHeader = step != WelcomeStep.INTRO
    Column(Modifier.fillMaxSize().background(appBackground())
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        .navigationBarsPadding().imePadding()) {
        AnimatedVisibility(
            visible = showHeader,
            enter = fadeIn(tween(CdsMotion.durSnap)) + expandVertically(tween(CdsMotion.durSheet, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(CdsMotion.durFast)) + shrinkVertically(tween(CdsMotion.durFast, easing = FastOutSlowInEasing)),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg).height(48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        if (onBack != null) {
                            Box(
                                Modifier.size(38.dp).clip(CircleShape)
                                    .liquidPress(enabled = backEnabled, pressedScale = .90f, onClick = onBack),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(CdsIcons.AutoMirroredArrowBack, "上一步",
                                    tint = InkDark.copy(alpha = if (backEnabled) 1f else .4f))
                            }
                        }
                    }
                    Text(
                        text = if (servicePage) "服务账户连接" else "初次设置",
                        color = InkMid, fontSize = CdsType.body, fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    val setupIdx = step.ordinal.coerceIn(1, SetupSteps.size)
                    Text(
                        text = "$setupIdx / ${SetupSteps.size}",
                        color = InkMid, fontSize = CdsType.bodySm, fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(CdsRadius.lg))
                            .background(if (IsDark) Color.White.copy(alpha = .08f) else Color.Black.copy(alpha = .05f))
                            .padding(horizontal = CdsSpace.sm, vertical = 4.dp),
                    )
                }
                WelcomeProgressBar(step = step, interactive = !servicePage && backEnabled, onJumpStep = onJumpStep)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) { content() }

        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = CdsSpace.sm, bottom = CdsSpace.lg)) {
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error, fontSize = CdsType.bodySm,
                modifier = Modifier.padding(bottom = CdsSpace.sm))

            val buttonBg by animateColorAsState(
                targetValue = if (nextEnabled) BrandGreen else BrandGreen.copy(alpha = .36f),
                animationSpec = tween(CdsMotion.durFast), label = "welcome-button-bg",
            )
            val buttonFg = com.schedule.rachelding.ui.theme.AccentOnColor.copy(alpha = if (nextEnabled) 1f else .72f)
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(CdsRadius.xxl)).background(buttonBg)
                    .liquidPress(enabled = nextEnabled, pressedScale = .975f, onClick = onNext),
                contentAlignment = Alignment.Center,
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(20.dp), color = com.schedule.rachelding.ui.theme.AccentOnColor, strokeWidth = 2.dp)
                else {
                    AnimatedContent(
                        targetState = Triple(nextLabel, servicePage, finishIcon),
                        transitionSpec = { fadeIn(tween(CdsMotion.durSnap)) togetherWith fadeOut(tween(CdsMotion.durFast)) },
                        label = "welcome-action-label",
                    ) { (label, isBackAction, isFinish) ->
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                            if (isBackAction) Icon(CdsIcons.AutoMirroredArrowBack, null, tint = buttonFg, modifier = Modifier.size(18.dp))
                            Text(label, fontSize = CdsType.title, fontWeight = FontWeight.SemiBold, color = buttonFg)
                            if (!isBackAction) Icon(
                                if (isFinish) CdsIcons.Check else CdsIcons.AutoMirroredArrowForward,
                                null, tint = buttonFg, modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Box(Modifier.fillMaxWidth().height(42.dp), contentAlignment = Alignment.Center) {
                if (skip != null) {
                    Text(
                        text = "暂时跳过，先看后续设置",
                        color = InkMid, fontSize = CdsType.bodySm, fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(CdsRadius.md))
                            .liquidPress(pressedScale = .96f, onClick = skip)
                            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                    )
                } else {
                    val hint = when {
                        servicePage -> "连接成功后将自动返回，也可稍后再添"
                        step == WelcomeStep.INTRO -> "约 1 分钟完成 · 所有偏好随时可在「我的」修改"
                        step == WelcomeStep.SERVICES -> "全部可选，U净、学习通与哈啰页面内也能随时登录"
                        step == WelcomeStep.PREFERENCES -> "深浅与界面风格即时生效，随时可再调整"
                        step == WelcomeStep.READY -> "之后可在「我的 → 应用设置」重新打开本引导"
                        else -> null
                    }
                    if (hint != null) Text(hint, color = InkGray, fontSize = CdsType.bodySm, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun WelcomeProgressBar(step: WelcomeStep, interactive: Boolean, onJumpStep: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = CdsSpace.xl, vertical = CdsSpace.sm)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
            verticalAlignment = Alignment.CenterVertically) {
            SetupSteps.forEachIndexed { index, item ->
                val isActive = item == step
                val isCompleted = item.ordinal < step.ordinal
                val barColor by animateColorAsState(
                    targetValue = when {
                        isActive -> BrandGreen
                        isCompleted -> BrandGreen.copy(alpha = .42f)
                        else -> Hairline
                    },
                    animationSpec = tween(CdsMotion.durSheet), label = "stepBarColor",
                )
                Box(
                    Modifier.weight(1f).height(4.dp).clip(CircleShape).background(barColor)
                        .liquidPress(
                            enabled = interactive && index < step.ordinal,
                            pressedScale = .94f,
                            onClick = { onJumpStep(item.ordinal) },
                        ),
                )
            }
        }
    }
}

@Composable
private fun WelcomeBody(step: WelcomeStep, title: String, subtitle: String, isService: Boolean,
    content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val centered = !isService && step == WelcomeStep.INTRO
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
            .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.xl),
            verticalArrangement = Arrangement.spacedBy(20.dp, if (centered) Alignment.CenterVertically else Alignment.Top)) {
            if (step != WelcomeStep.INTRO) Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
                    Text(title, color = InkDark, fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    if (step == WelcomeStep.SERVICES && !isService) Text("可选", color = BrandGreen, fontSize = CdsType.bodySm,
                        modifier = Modifier.clip(RoundedCornerShape(CdsRadius.composer)).background(BrandGreenSoft).padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs))
                }
                Text(subtitle, color = InkMid, fontSize = CdsType.body, lineHeight = 22.sp)
            }
            content()
        }
    }
}

@Composable
private fun WelcomeIntro(icon: com.schedule.rachelding.data.local.AppIconStyle) {
    val variant = com.schedule.rachelding.data.local.IconStyleRules.resolve(icon, IsDark)
    val accent = com.schedule.rachelding.ui.profile.appIconAccent(variant)
    IntroReveal(0, scale = true) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // 图标背后的柔光晕：取当前图标自身的强调色，深色下更亮一点
            Box(
                Modifier.size(156.dp).clip(CircleShape).background(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = if (IsDark) .22f else .13f), Color.Transparent),
                    ),
                ),
            )
            com.schedule.rachelding.ui.profile.AppIconArt(
                variant = variant,
                size = 104.dp,
                modifier = Modifier
                    .shadow(16.dp, RoundedCornerShape(24.dp),
                        ambientColor = accent.copy(alpha = .26f), spotColor = accent.copy(alpha = .26f))
                    .clip(RoundedCornerShape(24.dp)),
                contentDescription = "SchedR App 图标",
            )
        }
    }
    IntroReveal(70) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
            Text(
                text = "校园课表与生活助手",
                color = BrandGreen, fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(CdsRadius.pill))
                    .background(BrandGreenSoft).padding(horizontal = CdsSpace.md, vertical = CdsSpace.xs),
            )
            Text(WelcomeStep.INTRO.title, color = InkDark, fontSize = 29.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text(WelcomeStep.INTRO.subtitle, color = InkMid, fontSize = CdsType.body, lineHeight = 22.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
    }
    IntroReveal(150) {
        SettingsSection {
            WelcomeFeature("课表与日程", "教务自动同步，课前提醒与桌面微件跟着走", CdsIcons.CalendarMonth, divider = true)
            WelcomeFeature("校园生活", "U净洗衣饮水、宿舍电费、座位预约一个入口", CdsIcons.WaterDrop, divider = true)
            WelcomeFeature("学习与通知", "学习通作业公告、空教室与成绩查询", CdsIcons.School, divider = true)
            WelcomeFeature("个性外观", "10 套主题风格、背景纹理与桌面微件随心配", CdsIcons.Palette)
        }
    }
}

/** 主题风格小胶囊（选中实心强调色，未选描边） */
@Composable
private fun ThemeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(CdsRadius.pill))
            .background(if (selected) BrandGreen else CardWhite)
            .border(
                0.5.dp,
                if (selected) BrandGreen else com.schedule.rachelding.ui.theme.Hairline,
                RoundedCornerShape(CdsRadius.pill),
            )
            .clickable { onClick() }
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
    ) {
        Text(
            label,
            fontSize = CdsType.bodySm,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) AccentOnColor else InkMid,
        )
    }
}

@Composable
private fun WelcomeFeature(title: String, detail: String, icon: ImageVector, divider: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(CdsRadius.md)).background(BrandGreenSoft),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = BrandGreen, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = InkDark, fontSize = CdsType.title, fontWeight = FontWeight.SemiBold)
            Text(detail, color = InkMid, fontSize = CdsType.bodySm, lineHeight = 18.sp)
        }
    }
    if (divider) HorizontalDivider(Modifier.padding(start = 68.dp), thickness = .5.dp, color = Hairline)
}

@Composable
private fun IntroReveal(delayMillis: Long, scale: Boolean = false, content: @Composable () -> Unit) {
    var appeared by rememberSaveable { mutableStateOf(false) }
    val reveal = remember { Animatable(if (appeared) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!appeared) {
            appeared = true
            delay(delayMillis)
            reveal.animateTo(1f, tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durSheet, easing = FastOutSlowInEasing))
        }
    }
    Box(Modifier.fillMaxWidth().graphicsLayer {
        alpha = reveal.value
        translationY = (1f - reveal.value) * 16.dp.toPx()
        scaleX = if (scale) .96f + .04f * reveal.value else 1f
        scaleY = scaleX
    }) { content() }
}

@Composable
private fun TeachingSetup(state: MainUiState, model: MainViewModel) {
    when {
        state.firstFetchActive -> WelcomeCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
                CircularProgressIndicator(Modifier.size(22.dp), color = BrandGreen, strokeWidth = 2.dp)
                Text("正在登录并同步课程", color = InkDark, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(CdsSpace.md))
            Text(state.fetchLogs.lastOrNull() ?: "正在连接教务系统…", color = InkMid, fontSize = CdsType.body, lineHeight = 20.sp)
        }
        state.loggedIn && !state.firstFetchFailed -> {
            WelcomeCard {
                Icon(CdsIcons.CheckCircle, null, tint = BrandGreen, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(CdsSpace.md))
                Text(if (state.schedule != null) "教务账户已连接" else "教务账户已保存",
                    color = InkDark, fontSize = CdsType.display, fontWeight = FontWeight.Bold)
                Text(state.schedule?.student?.name?.takeIf { it.isNotBlank() } ?: maskAccount(state.settings.account),
                    color = InkMid, modifier = Modifier.padding(top = CdsSpace.xs))
                Text(if (state.schedule != null) "课表已同步，点击下一步继续设置。" else "稍后可在“我的 → 同步与数据”中获取课程。",
                    color = InkGray, fontSize = CdsType.bodySm, lineHeight = 18.sp, modifier = Modifier.padding(top = CdsSpace.sm))
            }
        }
        else -> {
            if (state.firstFetchFailed) WelcomeCard {
                Text("课表暂未获取成功", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
                Text(state.fetchLogs.lastOrNull() ?: "请检查网络和教务账户后重试", color = InkMid, fontSize = CdsType.bodySm,
                    lineHeight = 18.sp, modifier = Modifier.padding(top = CdsSpace.sm))
                Row {
                    TextButton(onClick = model::retryFirstFetch) { Text("重试同步") }
                    TextButton(onClick = model::skipFirstFetch) { Text("稍后同步") }
                }
            }
            TeachingLoginForm(model, if (state.firstFetchFailed) "重新登录并同步" else "登录并同步课表")
            SettingsHint("账户信息加密保存在本机，课表直连学校教务系统。")
        }
    }
}

@Composable
private fun SetupAccountItem(title: String, icon: ImageVector, subtitle: String,
    connected: Boolean, busy: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = !connected && !busy, onClick = onClick).padding(CdsSpace.lg),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
        Icon(icon, null, tint = BrandGreen, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
            Text(title, color = InkDark, fontSize = CdsType.title, fontWeight = FontWeight.Medium)
            Text(subtitle, color = InkMid, fontSize = CdsType.body, lineHeight = 20.sp)
        }
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else if (connected) Icon(CdsIcons.CheckCircle, "已登录", tint = BrandGreen, modifier = Modifier.size(22.dp))
        else Text("登录", color = BrandGreen, fontSize = CdsType.body, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ReadyMark(icon: com.schedule.rachelding.data.local.AppIconStyle) {
    Box(Modifier.fillMaxWidth().padding(vertical = CdsSpace.sm), contentAlignment = Alignment.Center) {
        Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
            com.schedule.rachelding.ui.profile.CurrentAppIcon(
                style = icon,
                size = 64.dp,
                contentDescription = "SchedR App 图标",
            )
            Icon(CdsIcons.CheckCircle, "设置完成", tint = BrandGreen,
                modifier = Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape).background(CardWhite).cdsTopHighlight())
        }
    }
}

@Composable
private fun SetupStatus(title: String, status: String, connected: Boolean) {
    Row(Modifier.fillMaxWidth().padding(CdsSpace.lg), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = InkDark, fontSize = CdsType.body, modifier = Modifier.weight(1f))
        Text(status, color = if (connected) BrandGreen else InkMid, fontSize = CdsType.body)
    }
}
