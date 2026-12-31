package com.schedule.rachelding.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.schedule.rachelding.TimetableApp
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.notify.ScoreNotifier
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * 后台轮询成绩，发现新增就发通知。
 *
 * 只在已登录且会话有效时查询。失效后提示手动验证。
 *
 * ── 通知策略 ───────────────────────────────────────────────────────
 * 首次只建基线不通知（否则一开开关就被历史成绩刷屏）。
 * 之后只推「指纹集合里没有的」条目。
 */
class ScorePollWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    private companion object {
        val gate = kotlinx.coroutines.sync.Mutex()
    }

    override suspend fun doWork(): Result {
        gate.lock()
        return try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { poll() } } finally { gate.unlock() }
    }

    private suspend fun poll(): Result {
        val app = applicationContext as? TimetableApp ?: return Result.failure()
        val ctx = app.applicationContext
        val log = ScorePollLog(ctx)
        val repo = app.container.urp

        val settings = runCatching { app.container.settings.first() }.getOrNull()
        if (settings == null || !settings.urpHeartbeatServiceEnabled || settings.account.isBlank() ||
            SchoolBackend.detect(settings.baseUrl) != "urp") {
            log.info("轮询未启用或当前无匹配的教务账号")
            return Result.success()
        }

        // ★ 时段判断：不在 06:00–24:00 内就直接退出。
        //
        // 这一步放在 Worker 里而不是只靠外部调度，是因为：
        //   · WorkManager 的周期任务到点就会被系统唤醒，我们没法预先阻止；
        //   · 冷启动补排、一次性任务、用户改设置都可能触发执行；
        //   · 只有 Worker 自己查一次，才能保证「半夜真的不跑」。
        if (!settings.shouldPollNow()) {
            log.info(
                "当前不在轮询时段（${settings.pollWindowText()}），跳过"
            )
            return Result.success()
        }

        // 先记一次「本次开始运行」。
        //
        // 注意这里必须**立刻写盘**，不能只算出对象放在内存里：
        // 原写法 `val status = ScorePollStatus.load(ctx).copy(...)` 之后
        // 从未把它保存过，lastRunAt 永远停在 0，面板上就一直显示「从未运行」。
        // 而后面每一次 save 又都是基于「当时读到的旧值」，
        // 所以这个时间也永远不会被顺带写进去。
        val startedAt = System.currentTimeMillis()
        save(ctx) { st -> st.copy(enabled = true, lastRunAt = startedAt) }
        // 每轮开头一条分隔线：日志是最新在最上，没有分隔线时两次运行会连成一片，读起来像「一路报错」
        log.info("── 开始本轮检查 ──")

        suspend fun stillActive(): Boolean {
            val current = app.container.settings.first()
            return current.account == settings.account && current.baseUrl == settings.baseUrl &&
                current.passwordEnc == settings.passwordEnc && current.shouldPollNow()
        }
        try {
            // ── ① 探活：能复用就直接抓，省掉验证码 ──────────────────
            val state = repo.sessionState(probe = true)
            if (!stillActive()) return Result.success()
            if (!state.alive) {
                // 会话过期：私有版经 PrivBridge 自动重登；公开版返回 null → 仍走手动验证。
                val r = com.schedule.rachelding.privonly.PrivBridge.keepAliveLogin(repo)
                if (r == null) {
                    val message = "请打开教务页面手动验证"
                    log.warn(message)
                    save(ctx) { st -> st.copy(lastResult = "need_login", lastMessage = message,
                        sessionAlive = false, failStreak = st.failStreak + 1) }
                    return Result.success()
                }
                if (!stillActive()) return Result.success()
                if (r.ok) {
                    log.info("登录成功 · 耗时 ${r.ms}ms · 试码 ${r.attempts} 次")
                    if (r.trail.isNotBlank()) log.info("登录轨迹：${r.trail}")
                    save(ctx) { st -> st.copy(
                        lastLoginAt = System.currentTimeMillis(),
                        lastLoginMode = "auto",
                        lastLoginMs = r.ms,
                        lastLoginAttempts = r.attempts,
                        loginCount = st.loginCount + 1,
                        sessionAlive = true,
                        failStreak = 0,
                    ) }
                } else {
                    var streak = 0
                    save(ctx) { st ->
                        streak = st.failStreak + 1
                        st.copy(
                            lastResult = "need_login",
                            lastMessage = "自动登录失败：${r.reason}",
                            failStreak = streak,
                            sessionAlive = false,
                            lastLoginAttempts = r.attempts,
                        )
                    }
                    log.warn("自动登录失败，稍后自动重试（${r.ms}ms，试码 ${r.attempts} 次）：${r.reason}")
                    if (r.trail.isNotBlank()) log.warn("失败轨迹：${r.trail}")
                    // 连续 3 次失败就提示用户，之后不再打扰
                    if (streak == 3) {
                        ScoreNotifier.notifyPollBroken(
                            ctx,
                            "连续 3 次自动登录失败，成绩轮询已暂停。打开 App 手动登录一次即可恢复。",
                        )
                    }
                    return Result.retry()
                }
            }
            // ── ③ 抓成绩 ─────────────────────────────────────────
            // 注意：这里的 Result 是 UrpRepository.Result<T>（自定义类），
            // 不是 kotlin.Result，没有 isSuccess/getOrThrow。
            val result = repo.fetchScores()
            if (!stillActive()) return Result.success()
            val scope = ScoreCache.scopeOf(settings.baseUrl, settings.account)
            if (!result.needsLogin) {
                ScoreCache(app).apply { this.scope = scope }.saveScores(result.items, source = "poll",
                    fetchedAt = result.fetchedAt.takeIf { it > 0L } ?: System.currentTimeMillis())
            }
            if (result.needsLogin || result.items.isEmpty()) {
                // 会话在探活之后又失效了，或者教务确实没有成绩
                log.warn(
                    if (result.needsLogin) "读取成绩时会话失效（NEED_CAPTCHA）"
                    else "读取到 0 条成绩：${result.note.ifBlank { "教务可能还没发布" }}"
                )
                save(ctx) { st -> st.copy(
                    lastResult = if (result.needsLogin) "need_login" else "ok",
                    lastMessage = result.note.ifBlank { "0 条成绩" },
                    failStreak = if (result.needsLogin) st.failStreak + 1 else 0,
                    sessionAlive = !result.needsLogin,
                    serverReachable = true,
                ) }
                return Result.success()
            }

            val items = result.items
            log.info("读取到 ${items.size} 条成绩")

            // ── ④ 指纹比对 ───────────────────────────────────────
            val prev = ScoreFingerprint.load(ctx, scope)
            val nowKeys = items.map {
                ScoreFingerprint.keyOf(it.course, it.score, it.term)
            }.toSet()

            if (!prev.baselined) {
                // 首次只建基线
                ScoreFingerprint.save(ctx, ScoreFingerprint.State(
                    keys = nowKeys.toList(),
                    baselined = true,
                    updatedAt = System.currentTimeMillis(),
                ), scope)
                log.info("首次建立成绩基线（${nowKeys.size} 条），不发送通知")
                save(ctx) { st -> st.copy(
                    lastResult = "ok",
                    lastMessage = "已建立基线 ${nowKeys.size} 条",
                    failStreak = 0,
                    successCount = st.successCount + 1,
                    sessionAlive = true,
                    serverReachable = true,
                ) }
                return Result.success()
            }

            val prevKeys = prev.keys.toSet()
            val addedKeys = nowKeys - prevKeys
            val added = items.filter {
                ScoreFingerprint.keyOf(it.course, it.score, it.term) in addedKeys
            }

            if (!stillActive()) return Result.success()
            if (added.isNotEmpty()) {
                log.info("发现 ${added.size} 条新成绩：${added.take(3).joinToString("、") { it.course }}")
                ScoreNotifier.notifyNewScores(ctx, added)
            } else {
                log.info("无新增成绩")
            }

            ScoreFingerprint.save(ctx, ScoreFingerprint.State(
                keys = nowKeys.toList(),
                baselined = true,
                updatedAt = System.currentTimeMillis(),
            ), scope)

            save(ctx) { st -> st.copy(
                lastResult = "ok",
                lastMessage = if (added.isEmpty()) "无新增（共 ${items.size} 条）"
                              else "新增 ${added.size} 条",
                failStreak = 0,
                successCount = st.successCount + 1,
                lastNotifyAt = if (added.isEmpty()) st.lastNotifyAt else System.currentTimeMillis(),
                notifyCount = st.notifyCount + added.size,
                sessionAlive = true,
                serverReachable = true,
            ) }
            return Result.success()

        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!stillActive()) return Result.success()
            log.error("轮询异常：${e.javaClass.simpleName} ${e.message ?: ""}")
            save(ctx) { st -> st.copy(
                lastResult = "error",
                lastMessage = e.message ?: e.javaClass.simpleName,
                failStreak = st.failStreak + 1,
            ) }
            return if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }

    /**
     * 更新状态文件。
     *
     * ★ 必须「现读 → 改 → 写」，不能拿函数开头那个 status 快照来 copy。
     *
     * 原来的写法是 `save(ctx, status.copy(...))`，status 在 doWork 开头只读一次，
     * 之后所有保存都基于那份旧快照。结果：
     *   ① 登录成功时写入 lastLoginAt / loginCount
     *   ② 紧接着抓完成绩又 save 一次，用的是旧 status，
     *      lastLoginAt 被覆盖回 0 —— 面板上就显示「还没有登录记录」
     * 面板上「最近登录时间不对」看起来像时间算错，其实是字段被擦掉了。
     */
    private fun save(ctx: Context, mutate: (ScorePollStatus) -> ScorePollStatus) {
        runCatching {
            ScorePollStatus.update(ctx, mutate)
        }
    }
}

object ScorePollScheduler {

    const val WORK_NAME = "score_poll"
    private const val WORK_ONCE = "score_poll_once"
    private const val WORK_RESUME = "score_poll_resume"

    /**
     * 轮询周期。
     *
     * WorkManager 的周期任务下限是 15 分钟，写更小的值会被强行拉到 15。
     * 成绩不是实时系统，一小时一次足够；想更频繁就刷页面手动读。
     */
    const val PERIOD_MINUTES = 60L

    /**
     * 开启或确认轮询任务存在。
     *
     * 用 KEEP 而不是 UPDATE：
     *   UPDATE 每次调用都会把计时器重置到「从现在开始再等一小时」。
     *   冷启动、切 Tab、改设置都会调到这里，用 UPDATE 的话
     *   周期任务永远等不到第一次执行——用户看到的就是「开了但从来不跑」。
     *   KEEP 保留已在排期的任务，只有不存在时才新建。
     */
    fun ensure(context: Context) {
        runCatching {
            val request = PeriodicWorkRequestBuilder<ScorePollWorker>(
                Duration.ofMinutes(PERIOD_MINUTES),
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                // 失败退避：成绩接口不是实时系统，失败后等久一点再试，避免撞风控
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }

    /**
     * 彻底关闭轮询。
     *
     * 三件事都要做，少一件就关不干净：
     *   ① 取消周期任务
     *   ② 取消「立刻跑一次」的一次性任务
     *      —— 只取消周期任务的话，刚打开开关时排的那次仍会在几十秒后跑起来，
     *         用户看到的就是「关了还在跑」。
     *   ③ 落盘 enabled=false，Worker 开头也会再查一次开关，双保险
     */
    fun cancel(context: Context) {
        runCatching {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(WORK_NAME)
            wm.cancelUniqueWork(WORK_ONCE)
            wm.cancelUniqueWork(WORK_RESUME)
        }
    }

    /**
     * 立刻跑一次（用户刚打开开关时用），不影响周期任务的排期。
     *
     * 用 KEEP 而不是 REPLACE：用户快速点两下开关时，
     * REPLACE 会取消正在执行的那次并重排，两边的状态文件互相覆盖；
     * KEEP 保证同一时刻只有一个一次性任务。
     */
    fun runNow(context: Context) {
        runCatching {
            val req = OneTimeWorkRequestBuilder<ScorePollWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_ONCE, ExistingWorkPolicy.KEEP, req)
        }
    }

    /**
     * 按当前时段决定「排上」还是「排到下次开始时刻再执行」。
     *
     * ── 为什么不能简单 cancel ──────────────────────────────────────
     * 时段外如果只 cancel，任务就永久消失了；
     * WorkManager 不会自己回来，第二天 06:00 也不会自动开。
     *
     * ── 做法 ─────────────────────────────────────────────────────
     * 时段外：排一个一次性任务，延迟到「下次进入时段」的时刻。
     *   例：现在 02:30，时段 06:00–24:00 → 延迟 3.5 小时执行一次，
     *       那次执行完会重新排周期任务，于是第二天就正常跑起来了。
     *
     * 时段内：确保周期任务在排期 + 立刻跑一次。
     *
     * 这样「自动开 / 自动关」就闭环了，不依赖任何常驻服务。
     */
    fun applyWindow(context: Context, settings: AppSettings, log: ScorePollLog) {
        runCatching {
            if (!settings.urpHeartbeatServiceEnabled) {
                cancel(context)
                return
            }

            // 时段内 → 排上周期任务
            if (settings.shouldPollNow()) {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_RESUME)
                ensure(context)
                return
            }

            // 时段外保留周期任务，另排「下次开始时刻」的一次性唤醒
            val delayMinutes = minutesUntilNextWindow(settings)
            val wm = WorkManager.getInstance(context)
            // Keep the periodic worker alive. The one-time request only shortens wake-up latency.
            ensure(context)

            val resume = OneTimeWorkRequestBuilder<ScorePollWorker>()
                .setInitialDelay(Duration.ofMinutes(delayMinutes))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()

            wm.enqueueUniqueWork(WORK_RESUME, ExistingWorkPolicy.REPLACE, resume)
            log.info(
                "当前不在轮询时段（${settings.pollWindowText()}），" +
                    "已排定 ${delayMinutes} 分钟后（约 ${formatMinutes(delayMinutes)}）自动恢复"
            )
        }.onFailure { e ->
            log.warn("应用轮询时段失败：${e.javaClass.simpleName} ${e.message.orEmpty().take(60)}")
        }
    }

    /**
     * 距离下次进入轮询时段还有多少分钟。
     *
     * 时段为 06:00–24:00、现在 02:30 → 返回 210（3.5 小时）。
     * 支持跨午夜时段（如 22:00–06:00）。
     */
    private fun minutesUntilNextWindow(settings: AppSettings): Long {
        val now = java.time.LocalTime.now()
        val nowMin = now.hour * 60 + now.minute
        val s = settings.pollStartMinute
        val e = settings.pollEndMinute

        // 起止相同视为全天，不该走到这里
        if (s == e) return 1L

        return if (s < e) {
            // 普通时段。时段外只有两种情况：早于 s 或晚于等于 e
            if (nowMin < s) {
                (s - nowMin).toLong()
            } else {
                // 已过结束时间，等明天的开始
                (24 * 60 - nowMin + s).toLong()
            }
        } else {
            // 跨午夜时段 22:00–06:00：时段外是 [e, s)
            if (nowMin >= e && nowMin < s) {
                (s - nowMin).toLong()
            } else {
                1L
            }
        }.coerceAtLeast(1L)
    }

    private fun formatMinutes(m: Long): String {
        val h = m / 60
        val mm = m % 60
        return when {
            h <= 0 -> "${mm} 分钟"
            mm == 0L -> "${h} 小时"
            else -> "${h} 小时 ${mm} 分"
        }
    }

    /**
     * 轮询是否真的在排期（供界面确认按钮生效）。
     *
     * 读 WorkManager 的真实状态，而不是读设置里的开关值：
     * 开关值是「用户想开」，这个是「系统里真的排上了」。
     */
    fun isScheduled(context: Context, onResult: (Boolean) -> Unit) {
        runCatching {
            // Operation 是 ListenableFuture<List<WorkInfo>>，
            // addListener 的 Runnable 没有参数，必须显式取 future 再 get()。
            // 原来写成 `it.get()`，lambda 没有参数所以 it 解析不到 —— 编译报
            // "Unresolved reference 'it'"。
            val future = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WORK_NAME)
            future.addListener(
                {
                    runCatching {
                        val infos = future.get()
                        val active = infos?.any { info ->
                            info.state == androidx.work.WorkInfo.State.ENQUEUED ||
                                info.state == androidx.work.WorkInfo.State.RUNNING ||
                                info.state == androidx.work.WorkInfo.State.BLOCKED
                        } ?: false
                        onResult(active)
                    }.onFailure { onResult(false) }
                },
                androidx.core.content.ContextCompat.getMainExecutor(context),
            )
        }.onFailure { onResult(false) }
    }
}
