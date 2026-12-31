package com.schedule.rachelding.data.xuexitong.homework

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 学习通课程（与教务课表无关，是超星自己的课）。 */
data class HomeworkCourse(
    val courseId: String = "",
    val classId: String = "",
    val cpi: String = "",
    val name: String = "",
    val teacher: String = "",
)

/**
 * 作业仓库：把「课程 → 凭证 → 清单」串起来，并做聚合与缓存。
 *
 * 设计上的两个刻意选择：
 *   1. **串行拉课程**，每门课之间延迟 400ms。并发拉 10 门课会立刻触发风控，
 *      而作业本来就是低频操作，多等两秒没有任何损失。
 *   2. **部分成功也算成功**：某门课失败不抛弃已有结果，把第一处错误带回去，
 *      UI 显示旧列表 + 顶部一条提示，而不是整页白掉。
 */
class HomeworkRepository(
    private val api: HomeworkApi,
    private val store: HomeworkStore,
) {

    private var courseCache: List<HomeworkCourse> = emptyList()
    private var courseCacheAt = 0L

    private data class CourseList(val rows: List<HomeworkCourse>, val complete: Boolean)

    /** 拉学习通课程列表。课程自带 cpi，省掉一次 interaction 请求。 */
    fun courses(): List<HomeworkCourse> = readCourses().rows

    private fun readCourses(): CourseList {
        val now = System.currentTimeMillis()
        if (courseCache.isNotEmpty() && now - courseCacheAt in 0L until COURSE_TTL_MS) {
            return CourseList(courseCache, complete = true)
        }
        HomeworkGuard.ensure()
        val raw = session().get(COURSE_URL, referer = "$BASE/")
        val err = HomeworkGuard.classify(raw.code, raw.body)
        if (err != HomeworkError.NONE) {
            HomeworkGuard.onFailure(err)
            throw HomeworkException(
                "课程列表拉取失败", err,
                detail = "code=${raw.code} len=${raw.body.length}",
            )
        }
        val root = runCatching { JSONObject(raw.body) }.getOrNull()
            ?: throw HomeworkException(
                "课程接口返回的不是 JSON。",
                HomeworkError.STRUCTURE,
                detail = raw.body.take(140),
            )
        if (root.optInt("result", 0) != 1) {
            val locked = root.optString("locked_ip")
            if (locked.isNotBlank()) {
                throw HomeworkException(
                    "超星要求在这个网络下输入验证码（IP 风控）。请用浏览器打开一次超星过掉验证再回来。",
                    HomeworkError.CAPTCHA,
                    detail = "locked_ip=$locked",
                )
            }
            throw HomeworkException(
                "课程接口没有正常应答（result=${root.optInt("result", -1)}）。",
                HomeworkError.STRUCTURE,
                detail = root.optString("msg").take(120),
            )
        }

        val out = ArrayList<HomeworkCourse>()
        var malformed = false
        val channels = root.optJSONArray("channelList")
            ?: throw HomeworkException("课程列表结构不完整", HomeworkError.STRUCTURE)
        for (i in 0 until channels.length()) {
            val content = channels.optJSONObject(i)?.optJSONObject("content")
            if (content == null || content.optInt("state", -1) < 0) {
                malformed = true
                continue
            }
            if (content.optInt("state") != 0) continue
            val course = content.optJSONObject("course")?.optJSONArray("data")?.optJSONObject(0)
            val courseId = course?.optString("id").orEmpty()
            val classId = content.optString("id")
            if (course == null || courseId.isBlank() || courseId == "null" || classId.isBlank() || classId == "null") {
                malformed = true
                continue
            }
            out += HomeworkCourse(
                courseId = courseId,
                classId = classId,
                cpi = content.optString("cpi"),
                name = course.optString("name").ifBlank { "未命名课程" },
                teacher = course.optString("teacherfactor"),
            )
        }
        if (out.isEmpty() && malformed) {
            throw HomeworkException("无法确认课程列表，已保留上次快照", HomeworkError.STRUCTURE)
        }
        HomeworkGuard.onSuccess()
        val rows = out.distinctBy { it.courseId to it.classId }
        if (!malformed) {
            courseCache = rows
            courseCacheAt = System.currentTimeMillis()
        }
        return CourseList(rows, complete = !malformed)
    }

    private data class Partial(
        val courses: List<HomeworkCourse>, val items: List<HomeworkItem>, val total: Int,
        val at: Long, val completeList: Boolean,
    )
    private var partial: Partial? = null

    /** 全量刷新，或只重试上一次尚未查完的课程。 */
    suspend fun refresh(
        force: Boolean = false, retryMissing: Boolean = false,
        onProgress: suspend (HomeworkSnapshot) -> Unit = {},
    ): HomeworkSnapshot = withContext(Dispatchers.IO) {
        val resume = partial?.takeIf { retryMissing && System.currentTimeMillis() - it.at in 0L..300_000L }
        if (!force && resume == null) {
            store.loadSnapshot()?.let { return@withContext it }
        }

        val started = System.currentTimeMillis()
        var firstError = HomeworkError.NONE
        var firstMessage = ""
        var firstDetail = ""
        var firstCaptcha: CaptchaChallenge? = null
        val collected = ArrayList<HomeworkItem>(resume?.items.orEmpty())
        val deadline = android.os.SystemClock.elapsedRealtime() + 30_000L

        // ① 先走「全部作业」聚合页：和小程序同一个数据源，只含**进行中课程**的作业，
        //    已结课课程（高数这种）不会混进来。
        var aggregateOk = false
        if (resume == null) {
            try {
                val items = api.listAll()
                coroutineContext.ensureActive()
                aggregateOk = true
                if (items.isNotEmpty()) collected += items
            } catch (e: HomeworkException) {
                if (firstError == HomeworkError.NONE) {
                    firstError = e.kind
                    firstMessage = e.message.orEmpty()
                    firstDetail = e.detail
                    firstCaptcha = e.captcha
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                if (firstError == HomeworkError.NONE) {
                    firstError = HomeworkError.OFFLINE
                    firstMessage = e.message.orEmpty()
                }
            }
        }

        // ② 聚合页没拿到（被挡 / 结构变了）才退回按课程翻页
        if (aggregateOk || firstError == HomeworkError.NEED_LOGIN) {
            val snapshot = HomeworkSnapshot(
                // 保持接口原始顺序（小程序也是这样）；分组内的排序交给界面
                items = collected,
                summary = summarizeHomework(collected),
                error = firstError,
                message = firstMessage,
                detail = firstDetail,
                captcha = firstCaptcha,
                fetchedAt = System.currentTimeMillis(),
            )
            if (aggregateOk) {
                partial = null
                if (!store.saveSnapshot(snapshot)) {
                    store.clearSnapshot()
                    return@withContext snapshot.copy(message = "已刷新，未能保存离线快照")
                }
            }
            return@withContext snapshot
        }

        coroutineContext.ensureActive()
        if (android.os.SystemClock.elapsedRealtime() >= deadline) {
            return@withContext (store.loadSnapshot(HomeworkStore.TTL_MS * 4) ?: HomeworkSnapshot()).copy(
                error = HomeworkError.OFFLINE, message = "作业查询超时，请稍后重试",
            )
        }
        val courseList = resume?.let { CourseList(it.courses, it.completeList) } ?: try {
            readCourses()
        } catch (e: HomeworkException) {
            // 课程都拉不到：有缓存就给缓存，没有就把错误抛上去
            val cached = store.loadSnapshot(HomeworkStore.TTL_MS * 4)
            if (cached != null && cached.hasItems) {
                return@withContext cached.copy(
                    error = e.kind,
                    message = e.message.orEmpty(),
                    detail = e.detail,
                    fromCache = true,
                )
            }
            return@withContext HomeworkSnapshot(
                error = e.kind,
                message = e.message.orEmpty(),
                detail = e.detail,
                fetchedAt = started,
            )
        }

        firstError = HomeworkError.NONE
        firstMessage = ""
        firstDetail = ""
        firstCaptcha = null
        val remaining = courseList.rows.toMutableSet()
        var completeList = courseList.complete
        val total = resume?.total ?: remaining.size
        for ((index, course) in courseList.rows.withIndex()) {
            coroutineContext.ensureActive()
            if (index > 0) {
                val budget = (deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                delay(minOf(COURSE_INTERVAL_MS, budget))
            }
            if (android.os.SystemClock.elapsedRealtime() >= deadline) {
                firstError = HomeworkError.OFFLINE
                firstMessage = "查询超时，当前只显示部分课程，请稍后重试"
                break
            }
            try {
                val cred = api.credential(course.courseId, course.classId, course.cpi)
                coroutineContext.ensureActive()
                val page = listAllPages(cred, deadline)
                coroutineContext.ensureActive()
                if (!page.complete) completeList = false
                collected += page.rows.map { it.copy(courseName = it.courseName.ifBlank { course.name }) }
                remaining.remove(course)
                if (remaining.isNotEmpty()) {
                    val batch = collected.toList()
                    onProgress(HomeworkSnapshot(items = batch, summary = summarizeHomework(batch),
                        message = "已查询 ${total - remaining.size}/$total 门课程", fetchedAt = started))
                }
            } catch (e: HomeworkException) {
                if (firstError == HomeworkError.NONE) {
                    firstError = e.kind
                    firstMessage = e.message.orEmpty()
                    firstDetail = "${course.name}：${e.detail}"
                    firstCaptcha = e.captcha
                }
                // 验证码/登录失效属于全局问题，继续打其他课没意义，直接停
                if (e.kind == HomeworkError.CAPTCHA || e.kind == HomeworkError.NEED_LOGIN) break
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                if (firstError == HomeworkError.NONE) {
                    firstError = HomeworkError.OFFLINE
                    firstMessage = e.message.orEmpty()
                    firstDetail = course.name
                }
            }
        }

        val snapshot = HomeworkSnapshot(
            items = collected,
            summary = summarizeHomework(collected),
            error = firstError,
            message = firstMessage,
            detail = firstDetail,
            captcha = firstCaptcha,
            fetchedAt = System.currentTimeMillis(),
        )

        coroutineContext.ensureActive()
        if (remaining.isNotEmpty()) {
            partial = Partial(remaining.toList(), collected.toList(), total, resume?.at ?: started, completeList)
            snapshot.copy(message = "已查询 ${total - remaining.size}/$total 门，${remaining.size} 门未完成。$firstMessage",
                remainingCourses = remaining.size)
        } else if (!completeList) {
            partial = null
            snapshot.copy(error = HomeworkError.STRUCTURE,
                message = "课程列表或作业分页不完整，仅显示已查到的内容，已保留上次完整快照")
        } else {
            partial = null
            if (store.saveSnapshot(snapshot)) snapshot else {
                store.clearSnapshot()
                snapshot.copy(message = "已刷新，未能保存离线快照")
            }
        }
    }

    /**
     * 打开作答页。
     *
     * 聚合页（stu-work）给的链接里没有 cpi，而作答页必须带它才不是 9010，
     * 所以这里按 courseId + classId 从课程列表里补一次（课程列表有 10 分钟缓存）。
     */
    suspend fun detail(item: HomeworkItem, cpiFallback: String = ""): HomeworkDetail =
        withContext(Dispatchers.IO) {
            var cpi = item.cpi.ifBlank { cpiFallback }
            if (cpi.isBlank()) {
                cpi = runCatching {
                    courses().firstOrNull {
                        it.courseId == item.courseId && it.classId == item.classId
                    }?.cpi.orEmpty()
                }.getOrDefault("")
            }
            // 先按聚合页给的信息直接开；被 9010 / 结构问题挡住时，
            // 退回「课程凭证 → 该课作业清单 → 取那条真正的 enc」再开一次。
            try {
                return@withContext api.detail(item.copy(cpi = cpi), cpi)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (first: Exception) {
                val cred = runCatching {
                    api.credential(item.courseId, item.classId, cpi)
                }.getOrNull() ?: throw first
                val hit = runCatching {
                    val list = api.list(cred)
                    // 聚合页给的 workId 有时是空的或和课程列表对不上：
                    // 已有 workId 必须精确匹配，只有缺少编号时才尝试同课唯一同名项。
                    list.firstOrNull {
                        it.workId.isNotBlank() && it.workId == item.workId && it.encTask.isNotBlank()
                    } ?: list.singleOrNull {
                        item.workId.isBlank() && item.name.isNotBlank() && it.workId.isNotBlank() &&
                            it.encTask.isNotBlank() && it.name.trim() == item.name.trim()
                    }
                }.getOrNull() ?: throw first
                api.detail(
                    item.copy(
                        workId = item.workId.ifBlank { hit.workId },
                        cpi = cpi.ifBlank { hit.cpi },
                        encTask = hit.encTask,
                        answerId = item.answerId.ifBlank { hit.answerId },
                        classId = item.classId.ifBlank { hit.classId },
                    ),
                    cpi.ifBlank { hit.cpi },
                )
            }
        }

    /** 提交/暂存。默认暂存，正式交卷必须显式传 true。 */
    suspend fun submit(
        detail: HomeworkDetail,
        answers: Map<String, String>,
        submit: Boolean = false,
    ): HomeworkSubmitResult = withContext(Dispatchers.IO) {
        val result = api.submit(detail, answers, submit)
        // 正式交卷才回读：暂存本来就允许后续修改，比对没有意义
        if (result.ok && submit) {
            val readback = runCatching { api.readback(detail, answers) }.getOrNull()
            result.copy(readback = readback)
        } else {
            result
        }
    }

    suspend fun checkAnswers(detail: HomeworkDetail, answers: Map<String, String>) = withContext(Dispatchers.IO) {
        api.readback(detail, answers)
    }

    /** 上传图片，返回可直接嵌进答案的 URL。 */
    suspend fun uploadImage(
        ticket: HomeworkUploadTicket,
        bytes: ByteArray,
        fileName: String = "answer.jpg",
        contentType: String = "image/jpeg",
    ): HomeworkUploadResult = withContext(Dispatchers.IO) {
        api.uploadImage(ticket, bytes, fileName, contentType)
    }

    /** 上传附件。 */
    suspend fun uploadFile(
        ticket: HomeworkUploadTicket,
        bytes: ByteArray,
        fileName: String,
        contentType: String = "application/octet-stream",
    ): HomeworkUploadResult = withContext(Dispatchers.IO) {
        api.uploadFile(ticket, bytes, fileName, contentType)
    }

    /** 取一张作业图片（答案图/题干图），带会话与 Referer。 */
    suspend fun image(url: String): ByteArray = withContext(Dispatchers.IO) {
        runCatching { session().getBytes(url, referer = "$BASE/mooc2/work/list") }
            .getOrDefault(ByteArray(0))
    }

    /** 下载验证码图片。 */
    suspend fun captchaImage(challenge: CaptchaChallenge): ByteArray =
        withContext(Dispatchers.IO) { api.loadCaptchaImage(challenge) }

    /** 提交验证码。 */
    suspend fun submitCaptcha(challenge: CaptchaChallenge, code: String): Boolean =
        withContext(Dispatchers.IO) { api.submitCaptcha(challenge, code) }

    /** 重做（老师允许时）。 */
    suspend fun redo(item: HomeworkItem): Boolean = withContext(Dispatchers.IO) {
        api.redo(item)
    }

    fun cached(): HomeworkSnapshot? = store.loadSnapshot()

    fun clearCache() = store.clear()

    // ── 内部 ──────────────────────────────────────────────────────

    private data class CourseItems(val rows: List<HomeworkItem>, val complete: Boolean)

    /** 重复页和满五页仍未见末页时，显示可用条目，但不把它们存成完整快照。 */
    private suspend fun listAllPages(cred: HomeworkCredential, deadline: Long): CourseItems {
        val all = linkedMapOf<String, HomeworkItem>()
        for (page in 1..MAX_PAGES) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (page > 1) {
                val budget = (deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                delay(minOf(PAGE_INTERVAL_MS, budget))
            }
            if (android.os.SystemClock.elapsedRealtime() >= deadline) {
                throw java.io.IOException("作业列表查询超时")
            }
            val next = api.list(cred, page = page)
            val before = all.size
            for (item in next) all[item.key] = item
            if (next.isNotEmpty() && before == all.size) break
            if (next.size < PAGE_FULL) return CourseItems(all.values.toList(), complete = true)
        }
        return CourseItems(all.values.toList(), complete = false)
    }

    private lateinit var sessionRef: () -> HomeworkSession

    /** 会话由调用方注入，避免仓库自己去摸 Context 或单例。 */
    fun attachSession(provider: () -> HomeworkSession) {
        sessionRef = provider
    }

    private fun session(): HomeworkSession = sessionRef.invoke()

    /**
     * 顶部汇总，口径对齐小程序：
     *   todo    = 未交且**未截止**（已截止的不算没交，只是过期了）
     *   today   = 未交且 24 小时内到期
     *   done    = 已交
     *   expired = 未交但已截止
     */
    companion object {
        /** 课程列表 10 分钟内复用：它变化极慢，重复拉只会白送风控计数 */
        private const val COURSE_TTL_MS = 10L * 60 * 1000
        private const val COURSE_INTERVAL_MS = 400L
        private const val PAGE_INTERVAL_MS = 300L
        private const val PAGE_FULL = 15
        private const val MAX_PAGES = 5

        const val BASE = HomeworkApi.BASE
        const val COURSE_URL =
            "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&getTchClazzType=1&mcode="
    }
}

internal fun summarizeHomework(items: List<HomeworkItem>): HomeworkSummary {
    val expired = items.filter { !it.isDone && (it.isClosed || it.leftMinutes == 0) }
    val todo = items.filter {
        !it.isDone && !it.isClosed && it.leftMinutes > 0
    }
    val today = todo.filter { it.leftMinutes in 1..(24 * 60) }
    val nearest = todo.minOfOrNull { it.leftMinutes } ?: Int.MAX_VALUE
    return HomeworkSummary(
        courseCount = items.map { it.courseName }.filter { it.isNotBlank() }.distinct().size,
        todoCount = todo.size,
        todayCount = today.size,
        doneCount = items.count { it.isDone },
        expiredCount = expired.size,
        nearestMinutes = nearest,
    )
}

