package com.aggapp.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aggapp.app.di.AppGraph
import com.aggapp.app.ui.dedupeByTrackingNo
import com.aggapp.app.ui.pendingPickup
import com.aggapp.app.ui.rememberCodes
import com.aggapp.app.ui.EXPRESS_PAGES
import com.aggapp.app.ui.EXPRESS_PAGE_SIZE
import com.aggapp.app.ui.EXPRESS_PLATFORMS
import com.aggapp.app.ui.PickupCounts
import com.schedule.rachelding.R
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * 取件码巡检。
 *
 * 口径（与主人确认过）：
 *   · **只有出现新取件码才通知**，同一个码不重复响；数量变化不通知；
 *   · 间隔 60 分钟，带 ±8 分钟随机抖动 —— 固定整点打点是最容易被风控记住的特征；
 *   · 00:00–07:00 不跑，直接顺延到早上（这个时段不会去取件，白撞风控）；
 *   · 平台列表与页面共用分页上限，不读取短信和手动追踪项。
 *   · 连续 3 轮所有平台都失败后退避 6 小时，提示网络问题或重新登录。
 *
 * 调度改成「一次跑完自己排下一次」的 OneTime 链，才能做出抖动与退避；
 * 周期任务（PeriodicWork）间隔写死，做不到这些。
 */
class ExpressNotifyWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val startedAt = System.currentTimeMillis()

        // 「我的」页把提醒关掉后就不再自排，也不再请求
        if (!com.aggapp.app.ExpressSettings.notifyEnabled(ctx)) return Result.success()

        // ── 1. 夜间不跑，顺延到 07:05 附近 ──
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour in NIGHT_FROM until NIGHT_TO) {
            val nowMinutes = hour * 60 + Calendar.getInstance().get(Calendar.MINUTE)
            val untilMorning = (NIGHT_TO * 60 + 5 - nowMinutes).coerceAtLeast(15).toLong()
            schedule(ctx, untilMorning)
            return Result.success()
        }

        if (!AppGraph.ready) {
            schedule(ctx, NORMAL_INTERVAL)
            return Result.success()
        }
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) {
            schedule(ctx, NORMAL_INTERVAL)
            return Result.success()
        }

        val creds = AppGraph.sessionRepo.credentials.value
            .filter { it.key in EXPRESS_PLATFORMS && it.value.token.isNotBlank() }
        if (creds.isEmpty()) {
            schedule(ctx, NORMAL_INTERVAL)
            return Result.success()
        }

        val recent = runCatching { prefs.getString("seen_order", null)?.let { raw ->
            val arr = org.json.JSONArray(raw)
            List(arr.length()) { arr.getString(it) }
        } }.getOrNull() ?: prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty().toList()
        val known = recent.toSet()
        val current = linkedSetOf<String>()
        val fresh = ArrayList<String>()
        val items = mutableListOf<com.aggapp.core.model.ExpressItem>()
        val refreshed = mutableSetOf<String>()
        var okPlatforms = 0
        var failedPlatforms = 0
        var needsLogin = false
        for ((platform, cred) in creds) {
            val adapter = AppGraph.registry.adapters[platform] ?: continue
            try {
                val batch = mutableListOf<com.aggapp.core.model.ExpressItem>()
                for (page in 1..EXPRESS_PAGES) {
                    val part = adapter.fetchExpressList(cred, page)
                    batch += part
                    if (part.size < EXPRESS_PAGE_SIZE) break
                }
                items += batch
                refreshed += platform.name
                okPlatforms++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is com.aggapp.core.model.PlatformError.NeedRelogin) needsLogin = true
                failedPlatforms++
            }
        }
        if (creds != AppGraph.sessionRepo.credentials.value.filter { it.key in EXPRESS_PLATFORMS && it.value.token.isNotBlank() }) {
            schedule(ctx, NORMAL_INTERVAL)
            return Result.success()
        }
        val picked = ctx.getSharedPreferences("express_tracked", Context.MODE_PRIVATE)
            .getStringSet("picked_overrides", emptySet()).orEmpty().map { it.substringBeforeLast('|') }.toSet()
        val pending = dedupeByTrackingNo(items).filter { it.pendingPickup(picked) }
        val pendingCount = pending.size
        for (item in pending) {
            val code = item.pickupCode?.takeIf { it.isNotBlank() } ?: continue
            val key = item.platform.name + "|" + item.id + "|" + code
            if (current.add(key) && key !in known) fresh += item.platform.label + "：" + code
        }

        PickupCounts.publish(ctx, if (okPlatforms > 0) pendingCount else -1, startedAt,
            partial = failedPlatforms > 0 || okPlatforms < creds.size, fromPage = false)

        // ── 2. 失败退避：连续 3 轮全失败就停 6 小时，并提示一次 ──
        val failRounds = if (okPlatforms == 0 && failedPlatforms > 0) {
            prefs.getInt(KEY_FAIL_ROUNDS, 0) + 1
        } else {
            0
        }
        prefs.edit().putInt(KEY_FAIL_ROUNDS, failRounds).apply()

        if (failRounds >= FAIL_LIMIT) {
            prefs.edit().putInt(KEY_FAIL_ROUNDS, 0).apply()
            notifyCheckFailed(ctx, needsLogin)
            schedule(ctx, BACKOFF_INTERVAL)
            return Result.success()
        }

        if (fresh.isNotEmpty()) notifyNewCodes(ctx, fresh)
        // 某个平台暂时离线时保留上轮记录，避免恢复连接后整批重报。
        if (okPlatforms < creds.size) {
            val missing = creds.keys.map { it.name }.toSet() - refreshed
            recent.filterTo(current) { it.substringBefore('|') in missing }
        }
        if (current.isNotEmpty()) {
            prefs.edit().putString("seen_order", org.json.JSONArray(rememberCodes(recent, current)).toString())
                .remove(KEY_SEEN).apply()
        }

        schedule(ctx, NORMAL_INTERVAL)
        return Result.success()
    }

    // ── 通知 ────────────────────────────────────────────────

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "快递取件码",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "有新包裹取件码、或登录态失效时提醒"
            setShowBadge(true)
        }
        manager.createNotificationChannel(ch)
    }

    private fun tapIntent(ctx: Context, tag: String): PendingIntent {
        val intent = Intent().apply {
            setClassName(ctx, "com.schedule.rachelding.MainActivity")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_express", true)
            data = Uri.parse("schedr://express/" + tag)
        }
        return PendingIntent.getActivity(
            ctx,
            7,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notifyNewCodes(ctx: Context, codes: List<String>) {
        ensureChannel(ctx)
        val shown = codes.take(3).joinToString("\n")
        val more = if (codes.size > 3) "\n…共 ${codes.size} 个新取件码" else ""
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle("有 ${codes.size} 个新取件码")
            .setContentText(codes.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(shown + more))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(tapIntent(ctx, System.currentTimeMillis().toString()))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIFY_NEW, n) }
    }

    private fun notifyCheckFailed(ctx: Context, needsLogin: Boolean) {
        ensureChannel(ctx)
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle(if (needsLogin) "快递平台需要重新登录" else "暂时无法更新快递")
            .setContentText("请检查网络或平台登录状态，稍后将自动重试")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(tapIntent(ctx, "expired"))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIFY_EXPIRED, n) }
    }

    companion object {
        private const val CHANNEL_ID = "express_pickup_code"
        private const val NOTIFY_NEW = 0x5C01
        private const val NOTIFY_EXPIRED = 0x5C02
        private const val PREFS = "agg_express_notify"
        private const val KEY_SEEN = "seen_codes"
        private const val KEY_FAIL_ROUNDS = "fail_rounds"
        private const val KEY_PENDING_COUNT = "pending_count"
        private const val KEY_PENDING_AT = "pending_at"
        private const val WORK_NAME = "express-pickup-code-check"

        /** 正常轮询间隔（分钟） */
        private const val NORMAL_INTERVAL = 60L
        /** 全失败后的退避（分钟） */
        private const val BACKOFF_INTERVAL = 360L
        /** 连续几轮全失败才算登录态失效 */
        private const val FAIL_LIMIT = 3
        /** 夜间不跑：00:00 – 07:00 */
        private const val NIGHT_FROM = 0
        private const val NIGHT_TO = 7
        /** 抖动幅度（分钟） */
        private const val JITTER = 8L

        /**
         * 排下一次巡检。
         *
         * 用 OneTime + 自我重排而不是 PeriodicWork：周期任务的间隔是写死的，
         * 做不出抖动、夜间顺延和失败退避。
         */
        fun schedule(context: Context, delayMinutes: Long = NORMAL_INTERVAL, keepExisting: Boolean = false) {
            if (!com.aggapp.app.ExpressSettings.notifyEnabled(context)) return
            val jitter = Random.nextLong(-JITTER, JITTER + 1)
            val delay = (delayMinutes + jitter).coerceAtLeast(15L)
            val req = OneTimeWorkRequestBuilder<ExpressNotifyWorker>()
                .setInitialDelay(delay, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    WORK_NAME,
                    if (keepExisting) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.APPEND_OR_REPLACE,
                    req,
                )
            }
        }
    }
}
