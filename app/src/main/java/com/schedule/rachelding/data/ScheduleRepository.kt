package com.schedule.rachelding.data

import android.content.Context
import com.schedule.rachelding.data.local.CourseChangeStore
import com.schedule.rachelding.data.local.Crypto
import com.schedule.rachelding.data.local.ScheduleCache
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.data.model.ChangeType
import com.schedule.rachelding.data.model.CourseChange
import com.schedule.rachelding.data.model.CachedSchedule
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.StudentInfo
import com.schedule.rachelding.data.model.mergeContiguousCourses
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * 课表仓库：通过 Kotlin 客户端完成「登录 → 拉取课表」，解析后写入本地缓存。
 *
 * 当前适配 URP 教务系统（urpSoft），登录需要图形验证码：
 * 首次调用会以 NEED_CAPTCHA 结束，由 UI 取图、用户输入后再带 captcha 重试。
 */
class ScheduleRepository(
    private val context: Context,
    private val settings: SettingsStore,
    private val cache: ScheduleCache,
    private val changes: CourseChangeStore,
) {
    private val urp get() = SchoolServices.urp(context)
    private val fetchMutex = Mutex()

    /** 梧州金智仓库：只在 baseUrl 命中梧州时才真正用到 */
    private val wzzy = WzzyRepository(context, settings)

    sealed interface SyncOutcome {
        data class Success(val schedule: CachedSchedule) : SyncOutcome
        data class Failure(val message: String) : SyncOutcome
        /** 教务系统需要验证码：UI 取图并让用户输入后带 captcha 重试 */
        data object NeedsCaptcha : SyncOutcome
    }

    /**
     * 同步课表。onLog：阶段性进度日志（供登录后的获取进度页展示）。
     * 自动模式（requested == null）下会附带抓取教务系统校历，首次自动填入「第一周的第一天」。
     */
    suspend fun sync(
        requested: TermSpec? = null,
        captcha: String? = null,
        inputPassword: String? = null,
        onLog: (String) -> Unit = {},
    ): SyncOutcome = withContext(Dispatchers.IO) {
        val s = settings.first()
        if (s.account.isBlank()) return@withContext SyncOutcome.Failure("尚未绑定账号")
        val password = inputPassword ?: runCatching { Crypto.decrypt(s.passwordEnc) }.getOrNull()
            ?: return@withContext SyncOutcome.Failure("本地密码解密失败，请重新登录")

        onLog("启动获取引擎…")

        // 梧州金智按请求学期取数
        if (wzzy.backendOf(s.baseUrl) == "wzzy") {
            return@withContext syncWzzy(password, requested ?: TermCalculator.autoTerm(), onLog)
        }


        // Saved lastXnm is the last *successful* semester, not the current one. A stale
        // value must never redirect automatic sync to a previous semester.
        val calendarTerm = TermCalculator.autoTerm()
        if (requested != null && requested != calendarTerm) return@withContext SyncOutcome.Failure("教务仅支持当前学期，请查看本地历史缓存")
        if (captcha.isNullOrBlank()) return@withContext SyncOutcome.NeedsCaptcha
        val target = calendarTerm
        var lastError = ""
        for (candidate in listOf(target)) {
            val wantTermStart = requested == null && candidate == target
            onLog("获取 ${candidate.xnm}-${candidate.xnm + 1} 学年第 ${candidate.term} 学期课表…")
            try {
                val raw = fetchMutex.withLock {
                    urp.schedule(s.account, password, captcha.orEmpty()).toString()
                }
                if (raw.isBlank()) throw IllegalStateException("教务系统返回了空课表")
                onLog("解析课程数据…")
                val schedule = parseBridgeJson(raw, s.account, candidate)
                    ?: throw IllegalStateException("课表解析失败")
                if (schedule.courses.isEmpty()) {
                    throw IllegalStateException("该学期暂无课表数据，已保留上次成功获取的课程")
                }

                // 校历开学日期：仅自动模式 + 尚未手动设置过时自动填入「第一周的第一天」
                if (wantTermStart) {
                    val termStartText = runCatching {
                        JSONObject(raw).optString("term_start")
                    }.getOrNull().orEmpty()
                    // 校历文本可能为单数字月/日（如 2026-9-7），分段解析
                    val parts = termStartText.split("-").mapNotNull { it.trim().toIntOrNull() }
                    if (parts.size == 3 && parts.all { it > 0 }) {
                        val day = runCatching {
                            java.time.LocalDate.of(parts[0], parts[1], parts[2]).toEpochDay()
                        }.getOrNull()
                        if (day != null && !s.hasTermStartFor(target)) {
                            settings.setTermStartEpochDay(day, target, s)
                            onLog("从校历自动填入开学日期 $termStartText")
                        }
                    }
                }

                onLog("检测课程异动并写入缓存…")
                val now = System.currentTimeMillis()
                // 课程异动检测：同一学期且有旧课表时，对比新旧课表记录变化
                val oldCached = cache.load(s, candidate)
                val detected = if (oldCached != null &&
                    oldCached.xnm == schedule.xnm && oldCached.term == schedule.term &&
                    oldCached.baseUrl == s.baseUrl && oldCached.student.studentId == s.account &&
                    oldCached.courses.isNotEmpty()
                ) {
                    diffSchedule(oldCached, schedule, now)
                } else {
                    emptyList()
                }
                val current = settings.first()
            check(current.account == s.account && current.baseUrl == s.baseUrl) { "账号已切换，忽略旧结果" }
            val isLatest = cache.save(schedule.copy(baseUrl = s.baseUrl))
                if (isLatest) {
                    changes.save(detected)
                    settings.setLastSync(candidate.xnm, candidate.term, now, s)
                }
                onLog("完成：共 ${schedule.courses.size} 门课程")
                return@withContext SyncOutcome.Success(schedule.copy(baseUrl = s.baseUrl))
            } catch (e: Exception) {
                val message = e.message ?: e.javaClass.simpleName
                if (message.contains("NEED_CAPTCHA")) {
                    onLog("该教务系统需要图形验证码")
                    return@withContext SyncOutcome.NeedsCaptcha
                }
                lastError = message
                onLog("该学期获取失败：$lastError")
            }
        }
        SyncOutcome.Failure(lastError.ifBlank { "同步失败，请稍后重试" })
    }

    /**
     * 梧州金智的同步流程。
     *
     * 与 URP 的差异：
     *   · 没有图形验证码，登录一次到底；
     *   · 按学年和学期转换为学校使用的参数；
     *   · 已调课的课在教务侧 skzs 就是单周值，解析阶段已标 is_one_off。
     */
    private suspend fun syncWzzy(password: String, target: TermSpec, onLog: (String) -> Unit): SyncOutcome {
        return try {
            onLog("连接梧州职业学院教务…")
            val s = settings.first()
            val account = s.account

            onLog("登录教务系统…")
            val loginRaw = wzzy.loginRaw(account, password)
            if (!loginRaw.optBoolean("ok", false)) {
                return SyncOutcome.Failure(loginRaw.optString("message").ifBlank { "登录失败" })
            }
            onLog("已登录：${loginRaw.optString("userName")}（${loginRaw.optString("termDesc")}）")

            onLog("拉取全学期课表…")
            val raw = wzzy.fetchSchedule(0, password, target).getOrElse { e ->
                val msg = e.message ?: e.javaClass.simpleName
                return SyncOutcome.Failure(msg)
            }
            if (raw.isBlank()) return SyncOutcome.Failure("教务返回了空课表")

            onLog("解析课程数据…")
            val schedule = parseBridgeJson(raw, account, target)
                ?: return SyncOutcome.Failure("课表解析失败")
            if (schedule.courses.isEmpty()) {
                return SyncOutcome.Failure("该学期暂无课表数据")
            }

            // 仅提供该学期的推算起点，已设置的校历优先。
            val epochDay = runCatching {
                TermCalculator.defaultTermStart(target.xnm, target.term).toEpochDay()
            }.getOrNull()
            if (epochDay != null && !s.hasTermStartFor(target)) {
                settings.setTermStartEpochDay(epochDay, target, s)
                onLog("已按学期推算开学日期，请核对校历")
            }

            onLog("检测课程异动并写入缓存…")
            val now = System.currentTimeMillis()
            val oldCached = cache.load(s, target)
            val detected = if (oldCached != null &&
                oldCached.xnm == schedule.xnm && oldCached.term == schedule.term &&
                    oldCached.baseUrl == s.baseUrl && oldCached.student.studentId == s.account &&
                oldCached.courses.isNotEmpty()
            ) {
                diffSchedule(oldCached, schedule, now)
            } else {
                emptyList()
            }
            val current = settings.first()
            check(current.account == s.account && current.baseUrl == s.baseUrl) { "账号已切换，忽略旧结果" }
            val isLatest = cache.save(schedule.copy(baseUrl = s.baseUrl))
            if (isLatest) {
                changes.save(detected)
                settings.setLastSync(schedule.xnm, schedule.term, now, s)
            }
            val oneOff = schedule.courses.count { it.isOneOff }
            onLog("完成：${schedule.courses.size} 门课程（其中单周调课 $oneOff 条）")
            SyncOutcome.Success(schedule.copy(baseUrl = s.baseUrl))
        } catch (e: Exception) {
            SyncOutcome.Failure(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * SDK 归一化字段：course/place/teacher/campus/weeks_text/week_day/section/weeks_arr
     */
    private fun parseBridgeJson(raw: String, account: String, term: TermSpec): CachedSchedule? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val items = UrpCourseParser.coursesFromEnvelope(root)
        val courses = ScheduleBlocks.parse(items)
        val student = StudentInfo(
            name = root.optString("username"),
            studentId = account,
            className = root.optString("class_name"),
        )
        return CachedSchedule(
            xnm = term.xnm,
            term = term.term,
            fetchedAt = System.currentTimeMillis(),
            student = student,
            courses = courses,
        )
    }


    /** 按配置识别学校。UI 用它决定是否显示验证码输入。 */
    fun backendOf(baseUrl: String): String = SchoolBackend.detect(baseUrl)

    fun fetchCaptcha(baseUrl: String): ByteArray? = runCatching { urp.captcha() }.getOrNull()

    fun resetCaptcha(baseUrl: String) = urp.clear()
    /** "1-2" → (1,2)；"3" → (3,3)；"1-2,5-6" 取第一段 */

}

/** 课程异动对比：按课名匹配，检测 新增 / 取消 / 调整（上课时间或教室变化） */
internal fun diffSchedule(old: CachedSchedule, new: CachedSchedule, now: Long): List<CourseChange> {
    fun key(c: CourseBlock) = listOf(c.dayOfWeek, c.startPeriod, c.endPeriod, c.place,
        c.weeks.distinct().sorted(), c.teacher, c.className, c.campus)
    // 对比前先连堂合并，否则升级后第一次同步会把「1-1 + 2-2」判成「2-2 被取消」
    val oldByName = old.courses.mergeContiguousCourses().groupBy { it.name }
    val newByName = new.courses.mergeContiguousCourses().groupBy { it.name }
    val out = mutableListOf<CourseChange>()
    fun dowName(d: Int) = "周${"一二三四五六日"[d - 1]}"
    fun CourseBlock.slotDesc() = listOf(dowName(dayOfWeek) + " 第$startPeriod-${endPeriod}节", place.ifBlank { "待定" },
        "第" + weeks.distinct().sorted().joinToString(",") + "周", teacher, className, campus).filter { it.isNotBlank() }.joinToString(" · ")

    for ((name, newList) in newByName) {
        val oldList = oldByName[name]
        when {
            oldList == null -> out += CourseChange(
                type = ChangeType.ADDED, course = name,
                detail = "新增 ${newList.minByOrNull { it.startPeriod }!!.slotDesc()}",
                detectedAt = now,
            )
            oldList.groupingBy(::key).eachCount() != newList.groupingBy(::key).eachCount() -> {
                val remaining = oldList.toMutableList()
                val added = newList.filter { entry ->
                    val i = remaining.indexOfFirst { key(it) == key(entry) }
                    if (i < 0) true else { remaining.removeAt(i); false }
                }
                fun describe(rows: List<CourseBlock>) = rows.joinToString("；") { it.slotDesc() }.ifBlank { "无" }
                out += CourseChange(
                    type = ChangeType.CHANGED, course = name,
                    detail = describe(remaining) + " → " + describe(added),
                    detectedAt = now,
                )
            }
        }
    }
    for ((name, oldList) in oldByName) {
        if (name !in newByName) {
            out += CourseChange(
                type = ChangeType.REMOVED, course = name,
                detail = "取消 ${oldList.minByOrNull { it.startPeriod }!!.slotDesc()}",
                detectedAt = now,
            )
        }
    }
    // 排序：调整 > 新增 > 取消，同类按课名
    val order = mapOf(ChangeType.CHANGED to 0, ChangeType.ADDED to 1, ChangeType.REMOVED to 2)
    return out.sortedWith(compareBy({ order[it.type] ?: 3 }, { it.course }))
}

