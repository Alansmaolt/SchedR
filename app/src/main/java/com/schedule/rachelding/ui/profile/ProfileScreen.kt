package com.schedule.rachelding.ui.profile

import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.cdsTopHighlight
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as composeViewModel
import com.schedule.rachelding.SyncScheduler
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.discover.DiscoverScreen
import com.schedule.rachelding.ui.xuexitong.XuexitongAccountPage
import com.schedule.rachelding.ui.xuexitong.XuexitongViewModel
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.navigation.PageStack
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant

/**
 * 「我的」打开时直接落在哪一页。
 *
 * [ProfilePage] 是 internal，不能出现在公开签名上（Kotlin 可见性泄漏会直接编不过），
 * 所以给外部一个公开枚举，名字与 [ProfilePage] 的条目一一对应。
 * 学习页右上角「我的」传 [TEACHING_ACCOUNT] 直达教务登录。
 */
enum class ProfileStartPage {
    HOME, TEACHING_ACCOUNT, SERVICES;

    internal fun resolve(): ProfilePage = ProfilePage.valueOf(name)
}

@Composable
fun ProfileScreen(
    viewModel: MainViewModel,
    xuexitongModel: XuexitongViewModel,
    /** 覆盖层方式打开时传入：个人中心首页左上角显示返回，退出覆盖层 */
    onClose: (() -> Unit)? = null,
    /** 打开时直接落在哪一页；默认「我的」首页 */
    initialPage: ProfileStartPage = ProfileStartPage.HOME,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val xuexitong by xuexitongModel.state.collectAsStateWithLifecycle()
    val infoModel: ProfileInfoViewModel = composeViewModel()
    val context = LocalContext.current
    val pageStateHolder = rememberSaveableStateHolder()
    var stack by rememberSaveable { mutableStateOf(listOf(initialPage.resolve().name)) }
    fun go(next: ProfilePage) { stack = pushProfilePage(stack, next) }
    fun back() { stack = popProfilePage(stack) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    /** 桌面图标当前样式（ViewModel 的独立 StateFlow，不在 state 里） */
    val currentIconStyle by viewModel.iconStyle.collectAsStateWithLifecycle()
    /** 减少动效开关的本地重组触发器 */
    var reduceMotionTick by remember { mutableIntStateOf(0) }
    // ── 闹钟列表弹窗
    //
    var alarmDialog by remember { mutableStateOf(false) }
    var alarmModePicker by remember { mutableStateOf(false) }
    var alarmModeMsg by remember { mutableStateOf<String?>(null) }
    var alarmRows by remember { mutableStateOf<List<com.schedule.rachelding.notify.ClassAlarm.Upcoming>>(emptyList()) }
    var alarmState by remember { mutableStateOf(com.schedule.rachelding.data.local.AlarmListStore.State()) }
    val alarmCtx = androidx.compose.ui.platform.LocalContext.current
    val alarmScope = androidx.compose.runtime.rememberCoroutineScope()

    val alarmEdits = remember { kotlinx.coroutines.sync.Mutex() }
    fun editAlarms(change: (com.schedule.rachelding.data.local.AlarmListStore) -> com.schedule.rachelding.data.local.AlarmListStore.State) {
        alarmScope.launch {
            alarmEdits.lock()
            try {
                alarmState = com.schedule.rachelding.notify.ClassAlarm.editList(alarmCtx, change)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                android.widget.Toast.makeText(alarmCtx, "闹钟更新失败，请重新打开列表确认", android.widget.Toast.LENGTH_LONG).show()
            } finally {
                alarmEdits.unlock()
            }
        }
    }
    LaunchedEffect(alarmDialog, state.settings, state.courseAdjustments) {
        if (!alarmDialog) return@LaunchedEffect
        alarmEdits.lock()
        try {
            val snapshot = withContext(kotlinx.coroutines.Dispatchers.IO) {
                val st = com.schedule.rachelding.data.local.SettingsStore(alarmCtx).first()
                val effective = com.schedule.rachelding.data.local.EffectiveCourses
                val rows = com.schedule.rachelding.notify.ClassAlarm.upcoming(st, effective.range(alarmCtx, st),
                    effective.currentWeek(st), days = 7,
                    holidays = com.schedule.rachelding.notify.ClassAlarm.holidayOffDates(alarmCtx, java.time.LocalDate.now()))
                rows to com.schedule.rachelding.notify.ClassAlarm.displayState(alarmCtx)
            }
            alarmRows = snapshot.first
            alarmState = snapshot.second
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            alarmDialog = false
            android.widget.Toast.makeText(alarmCtx, "闹钟列表读取失败", android.widget.Toast.LENGTH_LONG).show()
        } finally {
            alarmEdits.unlock()
        }
    }

    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    val s = state.settings
    val student = state.schedule?.student
    // 昵称优先：用户可在「个人信息」里自己改，改完首页问候语也跟着变
    val name = s.nickname.trim().takeIf { it.isNotBlank() }
        ?: student?.name?.takeIf { it.isNotBlank() }
        ?: s.account.ifBlank { "当前用户" }
    val studentId = student?.studentId?.takeIf { it.isNotBlank() } ?: s.account
    val term = state.term ?: TermCalculator.autoTerm()
    val start = viewModel.termStartOf(s, term)
    val today = TermCalculator.today()
    val week = TermCalculator.weekOf(start, today)
    val weekText = when {
        today.isBefore(start) -> "尚未开学 · 共 ${s.termWeeks} 周"
        week > s.termWeeks -> "学期已结束 · 共 ${s.termWeeks} 周"
        else -> "当前第 $week 周 · 共 ${s.termWeeks} 周"
    }
    var devUnlock by remember { mutableStateOf(false) }
    if (devUnlock) DevUnlockDialog { devUnlock = false }

    SettingsTheme {
        PageStack(stack, ::back) { key ->
        val page = ProfilePage.valueOf(key)
        if (page == ProfilePage.INSIGHTS) DiscoverScreen(viewModel, onBack = ::back)
        // 公告控制台：走同一个 PageStack（与「关于 / 应用设置」同一套进入/返回动画），
        // 不套 SettingsPage 的外壳 —— 它自带标题栏。
        else if (page == ProfilePage.ADMIN) {
            // 公告控制台是沉浸式二级页：进入时让 App 自己的玻璃底栏（含中央把手、状态岛）退场，
            // 退出（返回 / 切 tab / 页面销毁）时 onDispose 自动还原；其它页面行为不变。
            val setAppChromeHidden = com.schedule.rachelding.ui.LocalAppChromeHidden.current
            DisposableEffect(Unit) {
                setAppChromeHidden(true)
                onDispose { setAppChromeHidden(false) }
            }
            com.schedule.rachelding.privonly.PrivBridge.NoticeAdminScreen(onClose = ::back)
        }
        else pageStateHolder.SaveableStateProvider(page.name) {
        // 栈底那一页（打开时落在的那页）的返回箭头直接关掉「我的」；
        // 更深的页面才往回退一级。系统返回同理：PageStack 只在 stack.size > 1 时接管。
        SettingsPage(page.title, if (stack.size <= 1) onClose else ::back) {
            when (page) {
                ProfilePage.HOME -> {
                    Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(com.schedule.rachelding.ui.theme.cds.CdsRadius.xxl))
                        .background(CardWhite).cdsTopHighlight()
                        .border(
                            0.5.dp,
                            com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline,
                            RoundedCornerShape(com.schedule.rachelding.ui.theme.cds.CdsRadius.xxl),
                        )
                        .clickable { go(ProfilePage.ACCOUNT) }.padding(CdsSpace.lg), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
                        StudentAvatar(name)
                        Column(Modifier.weight(1f)) {
                            Text(name, color = InkDark, fontSize = CdsType.titleLg, fontWeight = FontWeight.Bold)
                            Text("学号 ${studentId.ifBlank { "暂无信息" }}", color = InkGray, fontSize = CdsType.bodySm, modifier = Modifier.padding(top = CdsSpace.xs))
                        }
                        Icon(CdsIcons.AutoMirroredKeyboardArrowRight, null, tint = InkGray)
                    }
                    SettingsSection("课程与同步") {
                        SettingsItem("课程表设置", CdsIcons.CalendarMonth, "学期、上课时间、显示设置", divider = true) { go(ProfilePage.SCHEDULE) }
                        SettingsItem("同步与数据", CdsIcons.Sync, "导入课表、课表数据") { go(ProfilePage.SYNC) }
                    }
                    SettingsSection("校园服务") {
                        SettingsItem("校园服务账户", CdsIcons.AccountCircle, "U净 · 哈啰 · 外卖柜 · 快递 · 学习通") { go(ProfilePage.SERVICES) }
                    }
                    SettingsSection("其他") {
                        SettingsItem(
                            "个性化设置",
                            CdsIcons.Palette,
                            "深浅色、主题风格、背景、字体、图标",
                            divider = true,
                        ) { go(ProfilePage.PERSONALIZE) }
                        SettingsItem("应用设置", CdsIcons.Settings, divider = true) { go(ProfilePage.APP) }
                        // 私有版独占：公告控制台。公开版 noticeAdminAvailable() 恒 false，整块不渲染。
                        if (com.schedule.rachelding.privonly.PrivBridge.noticeAdminAvailable()) {
                            SettingsItem(
                                "公告控制台",
                                CdsIcons.Notifications,
                                "发布 / 查看 / 撤回远程公告",
                                divider = true,
                            ) { go(ProfilePage.ADMIN) }
                        }
                        SettingsItem(
                            "关于",
                            CdsIcons.Info,
                            onLongClick = { devUnlock = true },
                        ) { go(ProfilePage.ABOUT) }
                    }
                }
                ProfilePage.ACCOUNT -> {
                    Column(Modifier.fillMaxWidth().padding(vertical = CdsSpace.sm), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                        StudentAvatar(name, large = true)
                        Text(name, fontSize = CdsType.display, fontWeight = FontWeight.Bold, color = InkDark)
                        Text("学号 ${studentId.ifBlank { "暂无信息" }}", color = InkGray, fontSize = CdsType.body)
                    }
                    SettingsSection {
                        SettingsItem("个人信息", CdsIcons.Person, divider = true) { go(ProfilePage.PERSONAL_INFO) }
                        SettingsItem("教务系统账户", CdsIcons.School) { go(ProfilePage.TEACHING_ACCOUNT) }
                    }
                    SettingsSection(danger = true) {
                        SettingsItem("退出当前用户", CdsIcons.AutoMirroredLogout, danger = true,
                            enabled = !state.syncing && !state.backgroundSyncing) { confirm = "user" }
                    }
                    if (state.syncing || state.backgroundSyncing) SettingsHint("正在同步，完成后可退出当前用户")
                }
                ProfilePage.PERSONAL_INFO -> {
                    SettingsSection("显示") {
                        SettingsItem(
                            "昵称",
                            CdsIcons.Badge,
                            s.nickname.ifBlank { "未设置 · 默认用教务姓名" },
                        ) { editor = "nickname" }
                        SettingsItem(
                            "天气位置",
                            CdsIcons.LocationOn,
                            if (s.weatherCity.isNotBlank()) s.weatherCity else "跟随设备定位",
                        ) { editor = "weather" }
                    }
                    SettingsSection {
                        SettingsValue("姓名", student?.name.orEmpty()); SettingsValue("学号", studentId)
                        SettingsValue("专业", student?.major.orEmpty()); SettingsValue("年级", student?.grade.orEmpty())
                        SettingsValue("学院", student?.department.orEmpty()); SettingsValue("班级", student?.className.orEmpty())
                    }
                    SettingsHint(if (student == null) "暂无学生信息，完成教务同步后会自动显示" else "个人信息来自教务系统，本页仅展示当前学生身份")
                }
                ProfilePage.TEACHING_ACCOUNT -> {
                    SettingsSection {
                        SettingsValue("账号", maskAccount(s.account)); SettingsValue("账户状态", if (state.loggedIn) "已绑定" else "未绑定")
                        SettingsValue("同步凭据", if (s.passwordEnc.isNotBlank()) "已加密保存" else "未保存")
                    }
                    SettingsHint("更换当前用户请返回个人账户退出后重新登录；学习通账户独立保存。")
                }
                ProfilePage.SCHEDULE -> {
                    SettingsSection {
                        SettingsItem("学期设置", CdsIcons.CalendarMonth, weekText, divider = true) { go(ProfilePage.TERM) }
                        SettingsItem(
                            "节假日设置",
                            CdsIcons.Event,
                            subtitle = "法定节假日与调休 · 自动识别",
                            divider = true,
                        ) { go(ProfilePage.HOLIDAY) }
                        SettingsItem("上课时间", CdsIcons.Schedule, divider = true) { go(ProfilePage.PERIODS) }
                        SettingsSwitchItem("显示周末", CdsIcons.DateRange, "在课程表中显示周六 / 周日", s.showWeekend, viewModel::setShowWeekend)
                    }
                    // 上课提醒从首页搬到这里：开关、三档提醒、提前分钟全都跟着过来，
                    // 首页那一整段由此空出来放常用应用。
                    ClassReminderSettings(viewModel)
                    SettingsSection("闹钟列表") {
                        SettingsItem(
                            "查看未来 7 天",
                            CdsIcons.Alarm,
                            subtitle = "逐条查看、删除，或临时加一条",
                            value = "打开",
                        ) {
                            alarmDialog = true
                        }
                    }
                    // ── 自动上课闹钟 ──
                    SettingsSection("自动闹钟") {
                        SettingsSwitchItem(
                            "早上按课表设闹钟",
                            CdsIcons.Alarm,
                            "自动找最近一个有早课的日子，提前设好闹钟",
                            s.autoAlarmEnabled,
                            { want ->
                                viewModel.setAutoAlarmEnabled(want)
                            },
                            divider = true,
                        )
                        if (s.autoAlarmEnabled) {
                            SettingsItem(
                                "第一大节有课时",
                                CdsIcons.Alarm,
                                subtitle = "当天第 1、2 小节有课就设这个时间",
                                value = s.alarmFirstTime,
                                divider = true,
                            ) { editor = "alarmFirst" }
                            SettingsItem(
                                "只有第二大节有课时",
                                CdsIcons.Alarm,
                                subtitle = "第一大节没课、第 3、4 小节有课才设",
                                value = s.alarmSecondTime,
                                divider = true,
                            ) { editor = "alarmSecond" }
                            SettingsItem(
                                "闹钟方式",
                                CdsIcons.Alarm,
                                subtitle = if (s.alarmMode == "clock") "写入系统「时钟」App，由系统负责响铃（需要 root）"
                                else "到点由 SchedR 发闹钟通知（默认）",
                                value = if (s.alarmMode == "clock") "系统时钟" else "应用通知",
                            ) { alarmModeMsg = null; alarmModePicker = true }
                        }
                    }
                    if (s.autoAlarmEnabled) {
                        if (!s.alarmExactPermissionOk && s.alarmMode != "clock") {
                            SettingsItem(
                                "开启精确闹钟权限",
                                CdsIcons.Warning,
                                subtitle = "未开启时闹钟可能延迟几分钟才响",
                                value = "去开启",
                                danger = false,
                            ) { viewModel.openExactAlarmSettings() }
                        }
                        SettingsHint(
                            if (s.alarmTodayNote.isBlank()) "正在计算下一个早课的闹钟…"
                            else s.alarmTodayNote
                        )
                        SettingsHint(
                            if (s.alarmMode == "clock") "闹钟会写入系统「时钟」App 的闹钟列表，由系统时钟负责响铃。此模式需要 root 权限。"
                            else "由 SchedR 在到点时发送闹钟通知。请允许通知并开启声音。"
                        )
                    }
                    SettingsSection { SettingsItem("管理已添加课程", CdsIcons.AutoMirroredList) { go(ProfilePage.COURSES) } }
                }
                ProfilePage.TERM -> {
                    SettingsSection {
                        SettingsValue("当前学期", term.label)
                        SettingsItem("第一周第一天", CdsIcons.Event, value = start.toString(), divider = true) { editor = "date" }
                        SettingsItem("学期周数", CdsIcons.DateRange, value = "${s.termWeeks} 周") { editor = "weeks" }
                    }
                    SettingsHint(weekText)
                }
                ProfilePage.HOLIDAY -> HolidaySettingsPage(s, viewModel)
                ProfilePage.PERIODS -> {
                    val preset = com.schedule.rachelding.data.model.PeriodPreset.ofName(s.periodPreset)
                        ?: com.schedule.rachelding.data.model.PeriodPreset.detect(s.periodTimes())
                        ?: com.schedule.rachelding.data.model.PeriodPreset.TGU
                    SettingsSection {
                        SettingsItem(
                            "作息方案",
                            CdsIcons.Schedule,
                            subtitle = "内置作息，选择后不支持逐节修改",
                            value = preset.label,
                            divider = true,
                        ) { editor = "periods" }
                        s.periodTimes().forEach { SettingsValue("第 ${it.period} 节", "${it.startText()} – ${it.endText()}") }
                    }
                    SettingsHint("两套内置作息：天津工业大学（12 节）与梧州职业学院（13 节）。")
                }
                ProfilePage.COURSES -> CourseManagement(state, viewModel)
                ProfilePage.SYNC -> {
                    SyncSummary(state, viewModel::refresh)
                    SettingsSection {
                        SettingsItem("教务同步设置", CdsIcons.School, divider = true) { go(ProfilePage.TEACHING_SYNC) }
                        SettingsItem("课程表洞察", CdsIcons.Insights, "课程异动 · 课表统计") { go(ProfilePage.INSIGHTS) }
                    }
                }
                ProfilePage.TEACHING_SYNC -> {
                    SettingsSection {
                        SettingsValue("同步账号", maskAccount(s.account)); SettingsValue("数据来源", "教务系统（URP）")
                        SettingsItem("教务系统地址", CdsIcons.Language, value = hostOf(s.baseUrl)) { editor = "url" }
                    }
                    SettingsHint("课表通过教务账户手动导入，导入后保存在本机。")
                    SettingsHint("当前适配 URP 教务系统。登录需要输入验证码，因此不提供后台自动同步，请在需要更新时手动导入。")
                }
                ProfilePage.SERVICES -> {
                    // 除教务外的所有账号；学习通那一行点进去仍是原来的学习通账户页
                    ServiceAccountsList(onOpenXuexitong = { go(ProfilePage.XUEXITONG) })
                }
                ProfilePage.XUEXITONG -> XuexitongAccountPage(xuexitong, xuexitongModel)
                ProfilePage.BACKUP -> BackupPage()
                ProfilePage.STORAGE -> StoragePage()
                ProfilePage.PERSONALIZE -> PersonalizePage(
                    settings = s,
                    model = viewModel,
                    currentIconStyle = currentIconStyle,
                )
                ProfilePage.APP -> {
                    var exportingLog by remember { mutableStateOf(false) }
                    SettingsSection {
                        SettingsItem("欢迎与初次设置", CdsIcons.WavingHand,
                            "账户连接、课表偏好", divider = true, onClick = viewModel::reopenWelcome)
                        SettingsItem(
                            "备份与恢复",
                            CdsIcons.Archive,
                            "课表、设置、收藏整包导出 / 还原，换机不怕",
                            divider = true,
                        ) { go(ProfilePage.BACKUP) }
                        SettingsItem("存储空间管理", CdsIcons.Archive, "查看占用、清理缓存和旧版残留", divider = true) {
                            go(ProfilePage.STORAGE)
                        }
                        SettingsItem(
                            "导出诊断日志",
                            CdsIcons.Description,
                            if (exportingLog) "正在收集并脱敏日志…" else "汇总近期错误与崩溃堆栈（自动脱敏），一键发送排查",
                            enabled = !exportingLog,
                            divider = true,
                        ) {
                            exportingLog = true
                            alarmScope.launch {
                                val res = runCatching {
                                    com.schedule.rachelding.data.AppDiagnosticLog.buildReportFile(context, state)
                                }
                                exportingLog = false
                                res.onSuccess { file ->
                                    runCatching {
                                        com.schedule.rachelding.data.AppDiagnosticLog.shareFile(context, file)
                                    }.onFailure {
                                        android.widget.Toast.makeText(
                                            context,
                                            "日志已保存到缓存：${file.name}",
                                            android.widget.Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                }.onFailure { err ->
                                    android.widget.Toast.makeText(
                                        context,
                                        "导出日志失败：${err.message ?: "未知错误"}",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }
                        SettingsItem("高级设置", CdsIcons.Settings) { go(ProfilePage.ADVANCED) }
                    }
                }
                ProfilePage.ADVANCED -> {
                    SettingsSection {
                        SettingsItem("教务连接设置", CdsIcons.Language, "地址与数据来源", divider = true) { go(ProfilePage.TEACHING_SYNC) }
                        // 更新检测：清单地址可配（私有仓库匿名读不到 Releases，所以做成可填）
                        SettingsItem(
                            "检查更新",
                            CdsIcons.SystemUpdate,
                            subtitle = when {
                                state.updateChecking -> "检查中…"
                                state.updateHint != null -> state.updateHint
                                else -> "当前 ${com.schedule.rachelding.BuildConfig.VERSION_NAME}"
                            },
                            divider = true,
                        ) { viewModel.checkUpdate(manual = true) }
                        SettingsItem(
                            "更新源",
                            CdsIcons.Cloud,
                            subtitle = s.updateManifestUrl.ifBlank { "未配置（点这里填 JSON 清单地址）" },
                        ) { editor = "updateUrl" }
                        // reduce-motion 第 2 轨：应用内开关。
                        // 系统级由 Theme 读 ANIMATOR_DURATION_SCALE，两轨任一命中即降级。
                        SettingsSwitchItem(
                            "减少动效",
                            CdsIcons.Animation,
                            "关闭过渡动画；系统已关闭动画时自动生效",
                            // 读一次 tick，让开关变化能触发整页重组
                            com.schedule.rachelding.ui.theme.cds.CdsReduceMotion.appLevelDisabled
                                .also { reduceMotionTick },
                            { on ->
                                com.schedule.rachelding.ui.theme.cds.CdsReduceMotion.setAppLevel(context, on)
                                reduceMotionTick++
                            },
                        )
                        // 开发者模式（关于页长按解锁）才出现的隐藏项
                        if (com.schedule.rachelding.data.local.DevFlagsState.devMode) {
                            SettingsSwitchItem(
                                "显示「回家」日历",
                                CdsIcons.Home,
                                "隐藏功能：开启后出现在首页「常用应用」（家长接送日历）",
                                com.schedule.rachelding.data.local.DevFlagsState.showHome,
                                { com.schedule.rachelding.data.local.DevFlagsState.updateShowHome(it) },
                            )
                        }
                    }
                    SettingsHint("连接设置与同步与数据使用同一份配置")
                }
                ProfilePage.ABOUT -> AboutPage(
                    openLicenses = { go(ProfilePage.LICENSES) },
                    state = state,
                    currentIcon = currentIconStyle,
                    onCheckUpdate = { viewModel.checkUpdate(manual = true) },
                    onOpenUpdate = { com.schedule.rachelding.ui.update.openUpdatePage(context, it) },
                )
                ProfilePage.LICENSES -> LicensesPage(infoModel)
                ProfilePage.INSIGHTS -> Unit
            }
        }
        }
        }
        ProfileEditors(editor, s, start, viewModel) { editor = null }
        if (alarmDialog) {
            AlarmListDialog(
                rows = alarmRows,
                state = alarmState,
                onSkip = { date -> editAlarms { it.skip(date) } },
                onUnskip = { date -> editAlarms { it.unskip(date) } },
                onSkipDow = { dow -> editAlarms { it.skipDow(dow) } },
                onUnskipDow = { dow -> editAlarms { it.unskipDow(dow) } },
                onAddManual = { at -> editAlarms { it.addManual(at) } },
                onRemoveManual = { at -> editAlarms { it.removeManual(at) } },
                onRetryManual = { editAlarms { it.load() } },
                onDismiss = { alarmDialog = false },
            )
        }
        if (alarmModePicker) {
            AppAlertDialog(
                onDismissRequest = { alarmModePicker = false },
                title = { Text("闹钟方式", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column {
                        AlarmModeOption(
                            title = "应用通知",
                            desc = "默认：到点由 SchedR 发闹钟通知，不需要 root",
                            selected = s.alarmMode != "clock",
                        ) {
                            alarmScope.launch {
                                viewModel.setAlarmMode("notification")
                                alarmModePicker = false
                                alarmModeMsg = null
                                android.widget.Toast.makeText(alarmCtx, "已切换到应用通知", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                        Spacer(Modifier.height(CdsSpace.sm))
                        AlarmModeOption(
                            title = "系统时钟",
                            desc = "写入系统「时钟」App，由系统负责响铃；需要 root 权限",
                            selected = s.alarmMode == "clock",
                        ) {
                            alarmScope.launch {
                                alarmModeMsg = "正在检查 root 权限…"
                                val ok = runCatching { viewModel.hasRootForClockAlarm() }.getOrDefault(false)
                                if (ok) {
                                    viewModel.setAlarmMode("clock")
                                    alarmModePicker = false
                                    alarmModeMsg = null
                                    android.widget.Toast.makeText(alarmCtx, "已切换到系统时钟", android.widget.Toast.LENGTH_SHORT).show()
                                } else {
                                    alarmModeMsg = "未检测到 root 权限：系统时钟模式需要 root 才能写入时钟。请先在 KernelSU / Magisk 里给 SchedR 授权，或继续使用应用通知。"
                                }
                            }
                        }
                        alarmModeMsg?.let {
                            Spacer(Modifier.height(CdsSpace.sm))
                            Text(it, fontSize = CdsType.caption, color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger)
                        }
                    }
                },
                confirmButton = {
                    CdsDialogButton(text = "关闭", onClick = { alarmModePicker = false })
                },
            )
        }
        confirm?.let { action ->
            val user = action == "user"
            val busy = state.syncing || state.backgroundSyncing
            AppAlertDialog(onDismissRequest = { confirm = null },
                title = { Text("确认退出当前用户？") },
                text = { Text("将清除本机保存的教务账号密码与课表缓存，之后需要重新登录。") },
                confirmButton = {
                    CdsDialogButton(
                        text = "退出",
                        variant = CdsButtonVariant.Danger,
                        enabled = !busy,
                        onClick = {
                            confirm = null
                            if (user) viewModel.logout()
                        },
                    )
                },
                dismissButton = { CdsDialogButton(text = "取消", onClick = { confirm = null }) },
            )
        }
    }
}

private fun hostOf(url: String) = runCatching { java.net.URI(url).host ?: url }.getOrDefault(url)

@Composable
private fun AlarmModeOption(
    title: String,
    desc: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.lg))
            .background(if (selected) BrandGreen.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
            if (selected) {
                Spacer(Modifier.width(CdsSpace.xs))
                Text("当前", fontSize = CdsType.caption, color = BrandGreen)
            }
        }
        Text(desc, fontSize = CdsType.caption, color = InkGray)
    }
}
