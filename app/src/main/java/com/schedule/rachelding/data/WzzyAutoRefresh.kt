package com.schedule.rachelding.data

import android.content.Context
import com.schedule.rachelding.data.local.CourseChangeStore
import com.schedule.rachelding.data.local.ScheduleCache
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.notify.CourseChangeNotifier

/**
 * 打开 App 时自动刷新课表（仅梧州后端）。
 *
 * 触发点：主界面首次显示或回到前台时。
 * 行为：
 *   1. 判断当前是不是梧州后端，不是就直接返回；
 *   2. 拉最新课表，与缓存快照比对；
 *   3. 有调课/取消/新增 → 写异动记录 + 推通知；
 *   4. 无变化 → 什么都不做（不打扰用户）。
 *
 * 为什么不用 WorkManager 定时轮询：
 *   教务课表变化是低频事件（一学期十几次），而每次抓取都要完整登录一次，
 *   定时轮询既费电又容易触发服务端风控。「打开 App 刷一次」足够覆盖实际需求。
 */
object WzzyAutoRefresh {

    /** 两次自动刷新之间的最小间隔，防止频繁切后台/前台反复请求教务 */
    private const val MIN_INTERVAL_MS = 10 * 60 * 1000L
    @Volatile private var lastRunAt = 0L
    @Volatile private var lastOwner = ""
    private val running = java.util.concurrent.atomic.AtomicBoolean()

    /**
     * 执行一次刷新。可安全重复调用（内部有间隔与并发保护）。
     *
     * @param force 忽略时间间隔限制（用户手动点刷新时用）
     */
    suspend fun run(
        context: Context,
        settings: SettingsStore,
        cache: ScheduleCache,
        changes: CourseChangeStore,
        force: Boolean = false,
    ) {
        val now = System.currentTimeMillis()
        if (!running.compareAndSet(false, true)) return
        try {
            val s = settings.first()
            if (s.account.isBlank() || s.passwordEnc.isBlank()) return

            val wzzy = WzzyRepository(context, settings)
            if (wzzy.backendOf(s.baseUrl) != "wzzy") return

            val owner = com.schedule.rachelding.data.local.courseOwner(s.baseUrl, s.account)
            if (!force && owner == lastOwner && now - lastRunAt in 0 until MIN_INTERVAL_MS) return
            lastOwner = owner
            lastRunAt = now

            // 先取旧缓存（基线），再抓新数据 —— 顺序不能反，否则基线被覆盖
            val target = TermCalculator.autoTerm()
            val cached = cache.load(s, target)
            val oldCached = cached?.takeIf { it.courses.isNotEmpty() && it.baseUrl == s.baseUrl && it.student.studentId == s.account }

            // refreshAndDiff 传入旧快照 JSON，Kotlin 端一次算完，避免抓两遍
            val oldJson = oldCached?.toJsonForDiff().orEmpty()
            val result = wzzy.refreshAndDiff(oldJson, target).getOrNull() ?: return
            val sch = result.schedule
            val current = settings.first()
            if (current.account != s.account || current.baseUrl != s.baseUrl || sch.student.studentId != s.account || sch.baseUrl != s.baseUrl) return
            if (sch.courses.isEmpty()) return

            // 首次同步只建立基线，不当作「变化」（否则会推「150 节新增」）
            val isLatest = cache.save(sch)
            if (!isLatest) return
            settings.setLastSync(sch.xnm, sch.term, System.currentTimeMillis(), s)
            if (oldCached == null) return
            if (!result.hasChange || result.changes.isEmpty()) return

            changes.save(result.changes)
            CourseChangeNotifier.notifyChanges(context, result.changes, result.summary)
        } catch (_: Throwable) {
            // 自动刷新失败静默处理：不打断用户，也不弹错误
        } finally {
            running.set(false)
        }
    }


}
