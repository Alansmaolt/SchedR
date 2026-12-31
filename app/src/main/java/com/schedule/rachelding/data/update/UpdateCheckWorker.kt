package com.schedule.rachelding.data.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.schedule.rachelding.BuildConfig
import com.schedule.rachelding.MainActivity
import com.schedule.rachelding.R
import com.schedule.rachelding.data.AppDiagnosticLog
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.ui.update.cleanNotes
import java.util.concurrent.TimeUnit

/**
 * 公开版后台低耗电定期更新巡检（WorkManager，每 6 小时一次）。
 *
 * - 仅在公开版（`BuildConfig.UPDATE_MANIFEST_ENABLED == true`）注册；私有版直接取消，零后台开销。
 * - 绑定 `CONNECTED + requiresBatteryNotLow` 约束，由系统合并到 Doze 维护窗口执行，不额外唤醒休眠设备。
 * - 发现更高版本且未被跳过、未通知过时，发送一条系统通知（同一版本号仅提醒一次，点击直接进 App 弹更新窗）。
 */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!BuildConfig.UPDATE_MANIFEST_ENABLED) return Result.success()
        val settingsStore = SettingsStore(applicationContext)
        val settings = runCatching { settingsStore.first() }.getOrNull() ?: return Result.success()
        val checker = UpdateChecker(BuildConfig.VERSION_NAME)
        val sources = UpdateChecker.defaultSources(settings.updateManifestUrl)
        val result = checker.best(sources)
        val info = result.getOrNull()
        runCatching { settingsStore.recordUpdateCheck(System.currentTimeMillis(), info != null) }

        if (info == null) {
            AppDiagnosticLog.w("UPDATE_BG", "background check failed: ${result.exceptionOrNull()?.message}")
            return Result.success()
        }
        if (!info.newer) return Result.success()
        if (info.version == settings.skippedUpdateVersion || info.version == settings.notifiedUpdateVersion) {
            return Result.success()
        }

        if (postNotification(applicationContext, info)) {
            runCatching { settingsStore.recordNotifiedUpdateVersion(info.version) }
            AppDiagnosticLog.i("UPDATE_BG", "notified new version ${info.version}")
        }
        return Result.success()
    }

    private fun postNotification(context: Context, info: UpdateInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val ok = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!ok) return false
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "版本更新提醒",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "公开版后台检测到新版本时发送一次提醒"
            }
            nm.createNotificationChannel(ch)
        }

        val launch = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_UPDATE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            NOTIF_ID,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val summary = cleanNotes(info.notes)
            .lineSequence()
            .firstOrNull()
            ?.take(80)
            ?.ifBlank { null }
            ?: "点击查看更新内容并下载新版本"

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle("发现新版本 ${info.version}")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID, notification)
            true
        }.getOrDefault(false)
    }

    companion object {
        private const val WORK_NAME = "schedr_public_update_check"
        private const val CHANNEL_ID = "schedr_app_update"
        private const val NOTIF_ID = 41088
        const val ACTION_OPEN_UPDATE = "com.schedule.rachelding.ACTION_OPEN_UPDATE"

        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!BuildConfig.UPDATE_MANIFEST_ENABLED) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
