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
    /** 底栏顺序与显隐配置 */
    val bottomBar = BottomBarStore(appContext)
    /** 桌面图标样式 */
    val iconStyle = IconStyleManager(appContext)
    val cache = ScheduleCache(appContext)
    val changes = CourseChangeStore(appContext)
    /** 调课 / 停课的本地规则（只影响指定那一周） */
    val adjustments = com.schedule.rachelding.data.local.CourseAdjustmentStore(appContext)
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

    private val startup = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        // 快递模块（码上取）的日志下沉 + 依赖容器
        com.aggapp.app.MsqBootstrap.install(this)
        super.onCreate()
        container = AppContainer(this)
        // 隐藏开关（开发者模式）要先读出来，界面才知道要不要显示「回家」
        com.schedule.rachelding.data.local.DevFlagsState.init(this)
        // 共用后台线程池和一份设置快照，任务互不阻塞首帧。
        startup.launch {
            val app = this@TimetableApp
            runCatching { com.schedule.rachelding.notify.NoteReminders.reschedule(app) }
            runCatching { container.settings.migrateClassReminderAdvanceTo20() }
            val settings = runCatching { container.settings.first() }.getOrNull() ?: return@launch
            if (settings.urpHeartbeatServiceEnabled) {
                runCatching { com.schedule.rachelding.data.ScorePollScheduler.ensure(app) }
            }
            runCatching {
                val courses = com.schedule.rachelding.data.local.EffectiveCourses.forWeek(app, settings)
                com.schedule.rachelding.notify.ClassReminders.reschedule(app, courses, settings)
            }
        }
        startup.launch {
            delay(1500)
            runCatching { com.schedule.rachelding.data.xuexitong.WorkCache(this@TimetableApp).trim() }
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
