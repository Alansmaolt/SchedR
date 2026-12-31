package com.schedule.rachelding

import android.app.Application
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.schedule.rachelding.data.ScheduleRepository
import com.schedule.rachelding.data.ScoreCache
import com.schedule.rachelding.data.UrpRepository
import com.schedule.rachelding.data.WzzyRepository
import com.schedule.rachelding.data.local.ScheduleCache
import com.schedule.rachelding.data.local.BottomBarStore
import com.schedule.rachelding.data.local.IconStyleManager
import com.schedule.rachelding.data.local.CourseChangeStore
import com.schedule.rachelding.data.local.CourseNoteStore
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.data.local.StudyNoteStore
import com.schedule.rachelding.data.local.mergedCourses
import com.schedule.rachelding.data.xuexitong.XuexitongRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Duration

/** 手工依赖容器（规模小，不引入 Hilt） */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val settings = SettingsStore(appContext)
    internal val scheduleUpdates = com.schedule.rachelding.notify.ScheduleUpdates(appContext, settings)
    /** 底栏顺序与显隐配置 */
    val bottomBar = BottomBarStore(appContext)
    /** 桌面图标样式 */
    val iconStyle = IconStyleManager(appContext)
    val cache = ScheduleCache(appContext)
    val changes = CourseChangeStore(appContext)
    /** 调课 / 停课的本地规则（只影响指定那一周） */
    val notes = CourseNoteStore(appContext)
    val repository = ScheduleRepository(appContext, settings, cache, changes)
    val xuexitong = XuexitongRepository(appContext)
    /** 教务考试 / 成绩（复用落盘会话，不要求每次输验证码） */
    val urp = UrpRepository(appContext, settings)
    /** 梧州职业学院金智教务（无验证码，Kotlin 表单编码） */
    val wzzy = WzzyRepository(appContext, settings)
    /** 成绩 / 考试的本地缓存：页面秒开，只有用户点刷新才联网 */
    val scoreCache by lazy { ScoreCache(appContext) }
    /** 学习页笔记（考试备忘 / 六级 / 考研） */
    val studyNotes by lazy { StudyNoteStore(appContext) }
    /** 回家日历的手动覆盖（长按日期改状态） */
    val pickOverrides by lazy { com.schedule.rachelding.ui.study.PickOverrideStore(appContext) }
    /** 考研择校数据（内置资产，离线） */
    val kaoyan by lazy { com.schedule.rachelding.data.kaoyan.KaoyanRepository(appContext) }
    /** 考研备考规划（本地持久化） */
    val kaoyanPlan by lazy { com.schedule.rachelding.data.kaoyan.KaoyanPlanStore(appContext) }
    /** 考研择校推荐（内置示例数据集 + 冲稳保算法） */
    val kaoyanScore by lazy { com.schedule.rachelding.data.kaoyan.SchoolScoreRepository(appContext) }
    /** 择校画像（本科层次/专业/地区/倾向），持久化避免刷新丢失 */
    val kaoyanProfile by lazy { com.schedule.rachelding.data.kaoyan.KaoyanProfileStore(appContext) }
    /** U净 共享设备账号（独立 DataStore，与教务/学习通凭据互不干扰） */
    val ujing by lazy { com.schedule.rachelding.data.ujing.UJingStore(appContext) }
    // 展示本进程内最近的后台同步结果，不改变原任务或持久化结构。
    val backgroundSyncError = MutableStateFlow<String?>(null)
}

class TimetableApp : Application() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            com.schedule.rachelding.ui.theme.HorizonBitmapCache.clear()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        com.schedule.rachelding.ui.theme.HorizonBitmapCache.clear()
    }


    private val startup = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))

    lateinit var container: AppContainer
        private set

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        val backups = com.schedule.rachelding.data.backup.BackupManager(base)
        runCatching { backups.applyBeforeStartup() }.onFailure { backups.reportStartupFailure() }
    }

    override fun onCreate() {
        // 快递模块（码上取）的日志下沉 + 依赖容器
        com.aggapp.app.MsqBootstrap.install(this)
        super.onCreate()
        // 全局崩溃捕获与脱敏诊断日志初始化
        com.schedule.rachelding.data.AppDiagnosticLog.install(this)
        // 为内置图片主题提供 Application 级 Resources 兜底，避免任意预热路径回退纯黑
        com.schedule.rachelding.ui.theme.HorizonBitmapCache.appResources = resources
        container = AppContainer(this)
        container.scheduleUpdates.start(startup)
        // 公开版 6 小时低耗电后台更新巡检（私有版自动取消，零开销）
        runCatching { com.schedule.rachelding.data.update.UpdateCheckWorker.schedule(this) }
        // 隐藏开关（开发者模式）要先读出来，界面才知道要不要显示「回家」
        com.schedule.rachelding.data.local.DevFlagsState.init(this)
        // 应用内「减少动效」开关：首帧之前读回，避免第一屏按「开动效」播一遍
        com.schedule.rachelding.ui.theme.cds.CdsReduceMotion.init(this)
        // 共用后台线程池和一份设置快照，任务互不阻塞首帧。
        startup.launch {
            val app = this@TimetableApp
            runCatching { com.schedule.rachelding.notify.NoteReminders.reschedule(app) }
            runCatching { container.settings.migrateClassReminderAdvanceTo20() }
            val settings = runCatching { container.settings.first() }.getOrNull() ?: return@launch
            // 小组件外观设置的镜像（widget 渲染链路同步读）
            runCatching {
                com.schedule.rachelding.widget.WidgetAppearanceStore.write(
                    app,
                    com.schedule.rachelding.widget.WidgetDarkMode.of(settings.widgetDarkMode),
                )
            }
            if (settings.urpHeartbeatServiceEnabled) {
                runCatching { com.schedule.rachelding.data.ScorePollScheduler.ensure(app) }
            }

        }
        startup.launch {
            // 节假日缓存预热（本年 + 次年）：自动闹钟靠它跳过放假日，缓存缺了就只能当普通日子处理
            runCatching {
                val y = java.time.LocalDate.now().year
                com.schedule.rachelding.data.local.HolidayRepo.load(this@TimetableApp, y)
                com.schedule.rachelding.data.local.HolidayRepo.load(this@TimetableApp, y + 1)
            }
        }
        startup.launch {
            delay(1500)
            runCatching { com.schedule.rachelding.data.xuexitong.WorkCache(this@TimetableApp).trim() }
        }
        // 桌面图标：冷启动补一次 alias 校正（旧选择迁移、主题变化后上次没来得及落、升级后首次启动）。
        // 先把持久化的外观偏好写进 ThemeMirror（Application 阶段 ThemePreference 还没加载），
        // 再按「图标选择 + App 实际深浅」把 alias 落到唯一正确的那一条。
        startup.launch {
            runCatching {
                val s = container.settings.first()
                val mode = com.schedule.rachelding.ui.theme.ThemeMode.of(s.themeMode)
                // ★ 必须用 Settings 里的值写镜像：Application 阶段 ThemePreference 还没加载，
                //   用 ThemeMirror.write(...) 会把自定义背景等字段覆盖成空（认证码页一进一出背景就没了）
                val stored = s.backdropTheme
                val auto = stored.isBlank() || stored == com.schedule.rachelding.ui.theme.BackdropTheme.AUTO_STORED
                com.schedule.rachelding.ui.theme.ThemeMirror.writeAll(
                    context = this@TimetableApp,
                    mode = mode,
                    autoBackdrop = auto,
                    manualBackdrop = if (auto) com.schedule.rachelding.ui.theme.BackdropTheme.SwissInstrument
                        else com.schedule.rachelding.ui.theme.BackdropTheme.of(stored),
                    fontStyle = com.schedule.rachelding.ui.theme.AppFontStyle.of(s.fontStyle),
                    textureOverlay = s.textureOverlay,
                    customBackdropPath = s.customBackdropPath,
                )
            }
            runCatching {
                val before = container.iconStyle.currentAlias()
                container.iconStyle.applySelected()
                // 入口 alias 变了：小组件里的打开 / 课程深链 PendingIntent 要跟着重建
                if (container.iconStyle.currentAlias() != before) {
                    com.schedule.rachelding.widget.WidgetUpdater.requestUpdateAll(this@TimetableApp)
                }
            }
        }
    }

    // 仅真正进入前台才同步课表，后台闹钟唤醒进程时不发请求。
    fun refreshForeground() {
        startup.launch {
            com.schedule.rachelding.data.WzzyAutoRefresh.run(
                this@TimetableApp, container.settings, container.cache, container.changes,
            )
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // 深浅模式切换：玻璃底图按新配置重绘（进程存活时立即生效）
        com.schedule.rachelding.widget.WidgetUpdater.requestUpdateAll(this)
        com.schedule.rachelding.widget.UJingWidgetEngine.requestUpdateAll(this)
    }
}


object SyncScheduler {
    /**
     * 不再注册任何周期任务。
     *
     * URP 教务登录需要图形验证码，后台定时登录不可能成功，因此课表只由用户
     * 在登录页手动导入一次。保留该对象是为了不牵动既有调用点。
     */
    fun ensure(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork("timetable_periodic_sync")
    }
}
