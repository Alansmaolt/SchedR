package com.schedule.rachelding

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.schedule.rachelding.ui.MainScaffold
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.login.FetchProgressScreen
import com.schedule.rachelding.ui.login.LoginScreen
import com.schedule.rachelding.ui.theme.SageBg
import com.schedule.rachelding.ui.theme.TimetableTheme
import com.schedule.rachelding.ui.welcome.WelcomeScreen
import com.schedule.rachelding.widget.WidgetClicks
import com.schedule.rachelding.widget.WidgetUpdater
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // 系统配置已包含 Android 12+ 的应用夜间模式。热启动直接用内存中的偏好。
        val dark = when (com.schedule.rachelding.ui.theme.ThemePreference.mode.stored) {
            "light" -> false
            "dark" -> true
            else -> (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(
                if (dark) 0xFF0B0B0B.toInt() else 0xFFEDEDF1.toInt()
            )
        )

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 首次启动把「外卖柜」放进常用应用（只塞一次，用户删掉后不再补）
        com.schedule.rachelding.meal.seedMealLockerQuickAppIfNeeded(this)
        if (savedInstanceState == null) handleWidgetIntent(intent)
        // 自动备份：一天最多一次，保留上限由 BackupManager 统一处理；失败静默，绝不挡主流程
        lifecycleScope.launch {
            kotlinx.coroutines.delay(2000)
            runCatching {
                com.schedule.rachelding.data.backup.BackupManager(this@MainActivity).autoBackupIfNeeded()
            }
        }
        setContent {
            TimetableTheme {
                AppRoot(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // 打开 App 即回写桌面 Widget（数据可能因同步/设置变化而过期）
        WidgetUpdater.requestUpdateAll(this)
        (application as TimetableApp).refreshForeground()
    }

    override fun onStop() {
        super.onStop()
        // 桌面图标延后到这里才真正切 alias：此时人已要离开，不会把正在用的界面踢掉。
        (application as TimetableApp).container.iconStyle.applyAfterStop()
    }

    /** 桌面 Widget / 学习通通知深链 */
    private fun handleWidgetIntent(intent: Intent?) {
        // 取件码通知被点开：让主界面直接落到快递页
        if (intent?.getBooleanExtra("open_express", false) == true) {
            com.aggapp.app.notify.ExpressOpenRequest.pending = true
            intent.removeExtra("open_express")
        }
        when (intent?.action) {
            WidgetClicks.ACTION_OPEN_COURSE -> {
                val key = intent.getStringExtra(WidgetClicks.EXTRA_COURSE_KEY)
                if (!key.isNullOrBlank()) viewModel.openCourseFromWidget(key)
            }
            com.schedule.rachelding.data.xuexitong.XuexitongNotifier.ACTION_OPEN_NOTICES ->
                viewModel.requestOpenNotices()
            com.schedule.rachelding.notify.NoteReminders.ACTION_OPEN_NOTES ->
                intent.getStringExtra(com.schedule.rachelding.notify.NoteReminders.EXTRA_COURSE)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { viewModel.openNotesForCourse(it) }
            WidgetClicks.ACTION_OPEN_UJING ->
                viewModel.openUJing(intent.getStringExtra(WidgetClicks.EXTRA_UJING_TAB).orEmpty())
            com.schedule.rachelding.data.update.UpdateCheckWorker.ACTION_OPEN_UPDATE ->
                viewModel.checkUpdate(manual = false)
        }
    }
}

@Composable
private fun AppRoot(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val backdropReady = com.schedule.rachelding.ui.theme.appBackdropImage != null
    com.schedule.rachelding.ui.theme.ColdStartMask(ready = state.bootstrapped && backdropReady) {
    when {
        !state.bootstrapped -> Box(
            Modifier.fillMaxSize().background(SageBg),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator(color = com.schedule.rachelding.ui.theme.BrandGreen) }

        !state.settings.welcomeCompleted -> WelcomeScreen(viewModel)

        // ★ 顺序很重要：进度页要排在登录页判定**之前**。
        //
        // doLogin 一开始就把 firstFetchActive 设为 true 来显示这个页面，
        // 但那时 loggedIn 还是 false（要等同步成功才置 true）。
        // 如果把 !loggedIn 放在前面，进度页永远轮不到显示，
        // 主人喜欢的那段「连接教务系统 → 解析课程数据」的加载过程就没了。
        //
        // 只有在「没有在同步、也不在失败待重试」时才回登录页。
        state.firstFetchActive || state.firstFetchFailed -> FetchProgressScreen(
            logs = state.fetchLogs,
            failed = state.firstFetchFailed,
            onRetry = viewModel::retryFirstFetch,
            // 登录成功但课表没取到 → 可以带缓存进入；
            // 登录本身失败（loggedIn=false）→ 只能回登录页改密码
            onSkip = if (state.loggedIn) viewModel::skipFirstFetch
                     else viewModel::backToLoginFromProgress,
            skipLabel = if (state.loggedIn) "跳过进入" else "返回登录",
        )

        !state.loggedIn && !state.guestMode -> LoginScreen(viewModel)

        else -> MainScaffold(viewModel)
    }
    }
}
