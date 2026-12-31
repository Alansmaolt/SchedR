package com.schedule.rachelding.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.Crypto
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.data.local.StudyAccountsStore
import com.schedule.rachelding.data.local.WZZY_BASE_URL
import com.schedule.rachelding.data.local.WzzyKeepAliveState
import com.schedule.rachelding.data.local.WzzyKeepAliveStore
import com.schedule.rachelding.notify.ScoreNotifier
import java.io.File
import java.time.Duration
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import com.schedule.rachelding.data.local.replaceTextAtomically
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 梧州「后台保持登录」= 每小时一轮：探活 → 抓成绩 → 比对 → 有变化就通知。
 *
 * ── 为什么先探活 ────────────────────────────────────────────────
 * 梧州每次抓取都要登录（没有只读接口）。会话活着时 `_session()` 会直接复用，
 * 一次请求就够；会话没了这里就**直接跳过本轮**，绝不自动重登 ——
 * 金智按连续密码错误次数锁号，后台替用户登录等于把锁号风险变成定时的。
 *
 * ── 首轮不通知 ──────────────────────────────────────────────────
 * 第一次抓到的全量成绩不能算「新增」，否则一开开关就弹一堆通知。
 * 首轮只写指纹。
 */
class WzzyKeepAliveWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = WzzyPollRules.gate.withLock { poll() }

    private suspend fun poll(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val settings = runCatching { SettingsStore(ctx).firstBlocking() }.getOrNull()
            ?: return@withContext Result.success()
        if (!settings.wzzyKeepAliveEnabled) return@withContext Result.success()

        val log = WzzyPollLog(ctx)
        val stateStore = WzzyKeepAliveStore(ctx)

        // 时段外不跑（与 URP 那套同一个语义：到点自动开、过了自动关）
        if (!settings.copy(urpHeartbeatServiceEnabled = true, pollWindowStart = settings.wzzyPollStart,
                pollWindowEnd = settings.wzzyPollEnd).shouldPollNow()) {
            log.append("不在轮询时段（${settings.wzzyPollStart}–${settings.wzzyPollEnd}），跳过")
            return@withContext Result.success()
        }

        val base = WZZY_BASE_URL
        val saved = runCatching { StudyAccountsStore(ctx).get(base) }.getOrNull()
        if (saved == null || saved.account.isBlank()) {
            log.append("还没有填梧州账号，跳过")
            stateStore.write(
                WzzyKeepAliveState(System.currentTimeMillis(), "no_account", "还没有填梧州的账号"),
            )
            return@withContext Result.success()
        }

        val settingsStore = SettingsStore(ctx)
        suspend fun active(): Boolean {
            val latest = settingsStore.first()
            return latest.wzzyKeepAliveEnabled && StudyAccountsStore(ctx).get(base) == saved &&
                latest.copy(urpHeartbeatServiceEnabled = true, pollWindowStart = latest.wzzyPollStart,
                    pollWindowEnd = latest.wzzyPollEnd).shouldPollNow()
        }
        val repo = WzzyRepository(ctx, settingsStore)

        val pwd = runCatching { Crypto.decrypt(saved.passwordEnc) }.getOrNull().orEmpty()

        // ① 保证有会话：能用就用，不能用就替用户登录一次
        val ensured = repo.ensureSession(base, saved.account, pwd)
        if (!active()) return@withContext Result.success()
        if (ensured.isFailure) {
            val msg = ensured.exceptionOrNull()?.message ?: "登录失败"
            log.append("登录失败：$msg")
            // 锁号 / 密码错：继续试只会把账号锁得更久，直接停掉开关并通知一次
            val fatal = msg.contains("锁定") || msg.contains("密码") ||
                msg.contains("LOGIN_FAILED") || msg.contains("不存在")
            if (fatal) {
                settingsStore.setWzzyKeepAliveEnabled(false)
                disable(ctx)
                log.append("已自动暂停后台保持登录（需要人工处理后重新开启）")
                runCatching { ScoreNotifier.notifyPollBroken(ctx, "梧州登录失败，已暂停：$msg") }
                stateStore.write(
                    WzzyKeepAliveState(System.currentTimeMillis(), "stopped", "已暂停：$msg"),
                )
            } else {
                stateStore.write(
                    WzzyKeepAliveState(System.currentTimeMillis(), "error", msg),
                )
            }
            return@withContext Result.success()
        }

        // ② 抓成绩
        val result = repo.fetchScores(
            mode = "sjxz1", baseUrl = base, account = saved.account, password = pwd,
        )
        if (!active()) return@withContext Result.success()
        val pair = result.getOrNull()
        if (pair == null) {
            val msg = result.exceptionOrNull()?.message ?: "抓取失败"
            log.append("抓取失败：$msg")
            stateStore.write(
                WzzyKeepAliveState(System.currentTimeMillis(), "error", msg),
            )
            return@withContext Result.success()
        }

        // ③ 比对
        val headers = pair.first
        val rows = pair.second
        val current = WzzyPollRules.fingerprintOf(headers, rows)
        com.schedule.rachelding.data.local.WzzyScoreCacheStore(ctx).put(
            WzzyPollRules.cacheKey(base, saved.account), headers, rows, System.currentTimeMillis())
        val store = WzzyScoreFingerprint(ctx, saved.account)
        val previous = store.load()

        val added = current.filterKeys { it !in previous }
        val changed = current.filter { (k, v) -> previous[k] != null && previous[k] != v }

        if (previous.isEmpty()) {
            log.append("首次抓取 ${current.size} 门成绩，已记录基线（本轮不通知）")
        } else if (added.isEmpty() && changed.isEmpty()) {
            log.append("本轮 ${current.size} 门，与上次一致")
        } else {
            val lines = buildList {
                added.forEach { (k, v) -> add("$k  $v（新增）") }
                changed.forEach { (k, v) -> add("$k  ${previous[k]} → $v") }
            }
            log.append("发现 ${added.size} 门新增、${changed.size} 门更新")
            runCatching { ScoreNotifier.notifyScoreLines(ctx, lines) }
        }

        if (current.isNotEmpty()) store.save(current)
        stateStore.write(
            WzzyKeepAliveState(
                System.currentTimeMillis(), "alive",
                "会话正常 · 共 ${current.size} 门成绩 · 本轮新增 ${added.size} 门",
            ),
        )
        Result.success()
    }

    companion object {
        const val WORK_NAME = "wzzy_keep_alive"
        /** 60 分钟一轮 */
        const val PERIOD_MINUTES = 60L

        fun enable(context: Context) {
            val request = PeriodicWorkRequestBuilder<WzzyKeepAliveWorker>(
                Duration.ofMinutes(PERIOD_MINUTES),
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun disable(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}

/** 读一次设置（DataStore 的 flow.first 是 suspend） */
private suspend fun SettingsStore.firstBlocking(): AppSettings = flow.first()

/** 每轮一行，保留最近 300 行 */
class WzzyPollLog(context: Context) {
    private val file = File(context.applicationContext.filesDir, "wzzy_poll_log.txt")

    @Synchronized
    fun append(line: String) {
        runCatching {
            val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                .format(java.util.Date())
            // 新的写在最上面：打开就是最近一轮，不用滚到底
            val all = ("[$stamp] $line" to readLines().take(299)).let { (new, old) ->
                listOf(new) + old
            }
            file.replaceTextAtomically(all.joinToString("\n"))
        }
    }

    fun read(): String = runCatching {
        if (!file.exists()) "" else file.readText()
    }.getOrDefault("")

    private fun readLines(): List<String> = runCatching {
        if (!file.exists()) emptyList() else file.readLines()
    }.getOrDefault(emptyList())
}

/** 梧州成绩基线：课名 → 成绩 */
class WzzyScoreFingerprint(context: Context, private val account: String) {
    private val owner = com.schedule.rachelding.data.local.courseOwner(WZZY_BASE_URL, account)
    private val file = File(context.applicationContext.filesDir, "wzzy_score_fingerprint.json")

    fun load(): Map<String, String> = runCatching {
        if (!file.exists()) return emptyMap()
        val root = JSONObject(file.readText())
        val obj = root.optJSONObject(owner) ?: root.optJSONObject(account) ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        obj.keys().forEach { k -> out[k] = obj.optString(k) }
        out
    }.getOrDefault(emptyMap())

    @Synchronized
    fun save(data: Map<String, String>) {
        runCatching {
            val root = if (file.exists()) runCatching { JSONObject(file.readText()) }
                .getOrDefault(JSONObject()) else JSONObject()
            val obj = JSONObject()
            data.forEach { (k, v) -> obj.put(k, v) }
            root.remove(account)
            root.put(owner, obj)
            file.replaceTextAtomically(root.toString())
        }
    }
}

internal object WzzyPollRules {
    val gate = kotlinx.coroutines.sync.Mutex()
    fun cacheKey(base: String, account: String, exam: Boolean = false, mode: String = "sjxz1") =
        com.schedule.rachelding.data.local.courseOwner(base, account) + "|$exam|$mode"

    /** 相同课名按学期、课程号和考试批次分组，保留重复成绩。 */
    fun fingerprintOf(headers: List<String>, rows: List<List<String>>): Map<String, String> {
        val ci = SchoolReports.courseIndex(headers)
        val si = SchoolReports.scoreIndex(headers)
        val identity = headers.indices.filter { i ->
            listOf("学期", "学年", "课程号", "课程代码", "考试类型", "考试时间", "考试性质").any { headers[i].contains(it) }
        }
        return rows.filter { it.getOrNull(ci)?.isNotBlank() == true }.groupBy { row ->
            (listOf(row[ci].trim()) + identity.map { row.getOrNull(it).orEmpty().trim() })
                .filter { it.isNotBlank() }.joinToString(" · ")
        }.mapValues { (_, records) -> records.map { it.getOrNull(si).orEmpty().trim() }.sorted().joinToString(" / ") }
    }
}
