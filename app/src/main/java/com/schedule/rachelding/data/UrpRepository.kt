package com.schedule.rachelding.data

import android.content.Context
import com.schedule.rachelding.data.local.Crypto
import com.schedule.rachelding.data.local.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import com.schedule.rachelding.data.local.URP_BASE_URL

/** 教务查询共用同一客户端，手动验证后可复用有效会话。 */
class UrpRepository(
    context: Context,
    private val settings: SettingsStore,
) {
    private val appContext = context.applicationContext
    private val client get() = SchoolServices.urp(appContext)

    /** 会话可用性：true 表示磁盘里的 cookie 真能拿到受保护页面，不必再弹验证码框。 */
    data class SessionState(
        val alive: Boolean,
        val restored: Boolean = false,
        val reason: String = "",
    )

    /** 登录结果：三种结局必须分开，UI 才知道该弹图、报错、还是刷新数据 */
    sealed interface LoginOutcome {
        data object Ok : LoginOutcome
        /** 服务端要求输入图形验证码，[image] 是 JPEG 字节 */
        data class NeedsCaptcha(val image: ByteArray?) : LoginOutcome
        data class Failed(val message: String) : LoginOutcome
    }

    /** 一条考试安排 */
    data class ExamItem(
        val course: String,
        /** 原始时间文本，如「2026-01-08 09:00-11:00」 */
        val timeText: String,
        val place: String,
        val seat: String,
        val name: String,
        val teacher: String,
        /** 毫秒时间戳；0 表示解析不出 */
        val startAt: Long,
    )

    /** 一条成绩 */
    data class ScoreItem(
        val course: String,
        val score: String,
        val credit: String,
        val gpa: String,
        val nature: String,
        val teacher: String,
        val term: String,
        val code: String,
    )

    /** 抓取结果统一封装：带 note 便于把「未登录 / 未发布 / 已解析到 N 条」区分开 */
    data class Result<T>(
        val items: List<T>,
        val note: String = "",
        val fetchedAt: Long = 0L,
        val needsLogin: Boolean = false,
    )

    /** 一间空闲教室 */
    data class FreeRoom(
        val classroom: String,
        val seats: String,
        val floor: String,
    )

    /** 一栋楼及其空闲教室 */
    data class FreeBuilding(
        val no: String,
        val name: String,
        val rooms: List<FreeRoom>,
    )

    /**
     * 教学楼坐标（只有编号与名字，不含教室）。
     *
     * ★ 懒加载的第一步：切校区时只拿这张表（约 70ms / 2KB），用户点开某栋再查教室。
     *   编号必须来自服务端（[fetchFreeClassroomBuildings]），不能自己拼：
     *   实测非法楼栋号与「该栋真的没有空闲教室」返回完全相同的 41B 空数组，事后无法区分。
     */
    data class FreeBuildingRef(val no: String, val name: String)

    // ── 会话 ─────────────────────────────────────────────────────────────

    /** 最近一次「探活成功」的时间戳（elapsedRealtime）；0 表示当前没有可用缓存。 */
    @Volatile
    private var probeOkAt = 0L

    private companion object {
        /**
         * 探活结果缓存有效期。
         *
         * ★ 只缓存 OK：NEED_LOGIN / ERROR 一律不缓存。否则用户输完验证码登录成功后，
         *   20 秒内探活仍返回旧的 NEED_LOGIN，会反复弹验证码形成死循环。
         * ★ 会话在 20 秒内过期也不怕：缓存说 OK 就继续抓，抓取自己会判出 needsLogin。
         */
        private const val PROBE_TTL_MS = 20_000L
    }

    suspend fun fetchHtml(url: String) = withContext(Dispatchers.IO) { client.page(url) }

    fun hasCookies(): Boolean = client.alive(false)

    suspend fun heartbeat(): SessionState = sessionState(true)

    suspend fun sessionState(probe: Boolean = true): SessionState = withContext(Dispatchers.IO) {
        val alive = client.alive(probe)
        SessionState(alive, alive, if (alive) "" else "请手动登录教务系统")
    }

    suspend fun discardSession() = withContext(Dispatchers.IO) {
        client.clear()
        SchoolServices.wzzy(appContext).clear()
        invalidateProbeCache()
    }

    suspend fun lastLoginLog() = client.lastResult

    /** 最近一次取验证码图失败的原因（成功时清空）；给轮询日志用，不吞异常信息。 */
    @Volatile var lastCaptchaError: String = ""
        private set

    suspend fun fetchCaptcha(): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { client.captcha() }.fold(
            onSuccess = { lastCaptchaError = ""; it },
            onFailure = {
                lastCaptchaError = it.message?.takeIf { m -> m.isNotBlank() } ?: it.javaClass.simpleName
                null
            },
        )
    }

    suspend fun refreshCaptcha(): ByteArray? = fetchCaptcha()

    suspend fun login(captcha: String? = null): LoginOutcome = withContext(Dispatchers.IO) {
        val s = settings.first()
        val account = s.account.trim()
        if (account.isBlank() || s.passwordEnc.isBlank()) {
            return@withContext LoginOutcome.Failed("尚未在 App 里登录过教务系统，请先到「我的」里登录")
        }
        val password = runCatching { Crypto.decrypt(s.passwordEnc) }.getOrNull()
            ?: return@withContext LoginOutcome.Failed("本地密码解密失败，请重新登录")

        if (captcha.isNullOrBlank()) {
            val image = fetchCaptcha()
            if (image == null || image.isEmpty()) {
                return@withContext LoginOutcome.Failed("验证码获取失败，请检查网络或教务系统地址")
            }
            return@withContext LoginOutcome.NeedsCaptcha(image)
        }

        runCatching {
            client.login(account, password, captcha.trim())
        }.map {
            invalidateProbeCache()      // 双保险：登录成功就清掉探活缓存，下次一定真的去探
            LoginOutcome.Ok
        }.getOrElse { e ->
            val msg = e.message.orEmpty()
            when {
                msg.contains("badCaptcha") || msg.contains("验证码错误") ->
                    LoginOutcome.Failed("验证码错误，请重新输入")
                msg.contains("badCredentials") || msg.contains("学号或密码错误") ->
                    LoginOutcome.Failed("学号或密码错误，请到「我的」里重新登录")
                msg.contains("NEED_CAPTCHA") -> LoginOutcome.NeedsCaptcha(fetchCaptcha())
                else -> LoginOutcome.Failed(msg.ifBlank { "登录失败" })
            }
        }
    }

    suspend fun probeServerDetail(): ServerProbe = withContext(Dispatchers.IO) {
        val start = System.nanoTime()
        runCatching {
            SchoolHttp(URP_BASE_URL).request("/login").use {
                ServerProbe(ok = it.isSuccessful, totalMs = (System.nanoTime() - start) / 1_000_000,
                    status = it.code, base = URP_BASE_URL, server = it.header("Server").orEmpty(),
                    contentType = it.header("Content-Type").orEmpty(), bytes = it.body?.contentLength() ?: 0)
            }
        }.getOrElse { ServerProbe(base = URP_BASE_URL, error = it.message.orEmpty()) }
    }

    suspend fun serverConfig() = withContext(Dispatchers.IO) {
        ServerConfig(urpBase = URP_BASE_URL, urpCaptcha = "$URP_BASE_URL/img/captcha.jpg",
            urpLogin = "$URP_BASE_URL/j_spring_security_check",
            urpScore = "$URP_BASE_URL/student/integratedQuery/scoreQuery/allPassingScores/index",
            urpSchedule = URP_BASE_URL + UrpClient.SCHEDULE, hasCookies = hasCookies())
    }
    data class ServerProbe(
        val ok: Boolean = false,
        val totalMs: Long = -1L,
        val dnsMs: Long = -1L,
        val tcpMs: Long = -1L,
        val tlsMs: Long = -1L,
        val ttfbMs: Long = -1L,
        val status: Int = 0,
        val bytes: Long = 0L,
        val server: String = "",
        val contentType: String = "",
        val hops: Int = 0,
        val base: String = "",
        val error: String = "",
    )

    /** 当前生效的服务器 配置。 */
    data class ServerConfig(
        val urpBase: String = "",
        val urpCaptcha: String = "",
        val urpLogin: String = "",
        val urpScore: String = "",
        val urpSchedule: String = "",
        val hasCookies: Boolean = false,
        val ttlMinutes: Int = 60,
        val timezone: String = "",
        val utcOffset: String = "",
        val nowLocal: String = "",
        val nowUtc: String = "",
        val error: String = "",
    )

    suspend fun probeServer(): Pair<Boolean, Long> = probeServerDetail().let { it.ok to it.totalMs }

    // ── 考试 ─────────────────────────────────────────────────────────────
    suspend fun fetchExams(): Result<ExamItem> = withContext(Dispatchers.IO) {
        val account = settings.first().account
        val raw = try {
            client.report(true)
        } catch (_: LoginRequired) {
            return@withContext Result(emptyList(), note = "需要登录教务系统", needsLogin = true)
        }
        run {
            val obj = JSONObject(raw)
            val arr = obj.getJSONArray("items")
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val course = o.optString("course").trim()
                    require(course.isNotBlank())
                    add(
                        ExamItem(
                            course = course,
                            timeText = o.optString("time_text").trim(),
                            place = o.optString("place").trim(),
                            seat = o.optString("seat").trim(),
                            name = o.optString("name").trim(),
                            teacher = o.optString("teacher").trim(),
                            startAt = o.optLong("start_at", 0L),
                        )
                    )
                }
            }
            val scheduled = list.mapNotNull {
                com.schedule.rachelding.data.model.ExamSchedule.parse(it.course, it.timeText, it.place, it.seat)
            }
            settings.replaceSchoolExams(URP_BASE_URL, account, scheduled)
            Result(
                items = list,
                note = obj.optString("note"),
                fetchedAt = obj.getLong("fetched_at"),
            )
        }
    }

    // ── 成绩 ─────────────────────────────────────────────────────────────

    suspend fun fetchScores(): Result<ScoreItem> = withContext(Dispatchers.IO) {
        val raw = try {
            client.report(false)
        } catch (_: LoginRequired) {
            return@withContext Result(emptyList(), note = "需要登录教务系统", needsLogin = true)
        }
        run {
            val obj = JSONObject(raw)
            val arr = obj.getJSONArray("items")
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val course = o.optString("course").trim()
                    require(course.isNotBlank())
                    add(
                        ScoreItem(
                            course = course,
                            score = o.optString("score").trim(),
                            credit = o.optString("credit").trim(),
                            gpa = o.optString("gpa").trim(),
                            nature = o.optString("nature").trim(),
                            teacher = o.optString("teacher").trim(),
                            term = o.optString("term").trim(),
                            code = o.optString("code").trim(),
                        )
                    )
                }
            }
            Result(
                items = list,
                note = obj.optString("note"),
                fetchedAt = obj.getLong("fetched_at"),
            )
        }
    }

    // ── 空闲教室 ─────────────────────────────────────────────────────────

    /**
     * 轻量探活的三种结论。
     *
     * ★ 为什么要分三种而不是 Boolean：旧版 `Boolean` 把「网络错误/超时」也算成
     *   `false`，调用方一律当「会话失效」去弹验证码框 —— 明明是教务连不上，
     *   用户却被要求输验证码，输完还是失败。现在只有明确被重定向到登录页
     *   才算 [NEED_LOGIN]，其余错误一律 [ERROR]：让抓取自己失败、走重试卡。
     */
    enum class ProbeState {
        /** 会话可用，可以放心去抓 */
        OK,

        /** 被重定向到登录页 / 返回登录页 HTML：会话真的失效了，该弹验证码 */
        NEED_LOGIN,

        /** 探活本身出错（网络、超时、返回不是 JSON）：结论未知 */
        ERROR,
    }

    /**
     * 轻量探活：3 秒内判断会话是否可用，避免为了弹验证码白等十几秒。
     *
     * [UrpClient.alive] 只 GET 一次空闲教室首页
     * （timeout=3），靠「有没有被打回登录页」判断会话死活：不取数据、不切校区、
     * 不解析 JSON，所以它比 [fetchFreeClassroom] 便宜一个数量级。
     *
     * ★ 探活自身异常（返回不是 JSON、调用超时）返回 [ProbeState.ERROR]，
     *   调用方按「结论未知，继续抓」处理：探活只是优化项，绝不能因为探活失败就误弹验证码框。
     *
     * ★ 20 秒内复用上一次的 OK：连点筛选会每次都来一发 3 秒探活，纯属白等。
     *   只缓存 OK —— NEED_LOGIN / ERROR 绝不缓存（见 [PROBE_TTL_MS] 的说明）。
     *   [force] = true 时跳过缓存，强制真的去探。
     */
    suspend fun probeFreeClassroom(force: Boolean = false): ProbeState = withContext(Dispatchers.IO) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && probeOkAt > 0L && now - probeOkAt < PROBE_TTL_MS) {
            return@withContext ProbeState.OK          // 20 秒内复用上次的成功结论
        }
        val state = try {
            if (client.alive(true)) ProbeState.OK else ProbeState.NEED_LOGIN
        } catch (_: Exception) {
            ProbeState.ERROR
        }
        // 只缓存 OK；失败一律清空，绝不缓存（否则会拿旧的 NEED_LOGIN 反复弹验证码）
        probeOkAt = if (state == ProbeState.OK) now else 0L
        state
    }

    /** 登录成功后清空探活缓存，确保下一次一定真的去探（与「只缓存 OK」互为双保险）。 */
    fun invalidateProbeCache() {
        probeOkAt = 0L
    }

    /**
     * 查某校区、某节次、某天的空闲教室。
     *
     * 校区必须由 客户端先 POST 进会话再 GET（GET 的 xqh 参数实测无效，
     * 页面前端只传 dayplus）。[sections] 形如 "1,2" 或 "1,2,3,4"；
     * [dayplus] 0=今天 1=明天 2=后天。会话失效时返回 needsLogin，由 UI 弹验证码。
     *
     * [buildingNo] 非空时只查这一栋：客户端把 POST 的 position 改成
     * 「校区号_楼栋号」，实测 188~246ms / 1.9~5KB（全量是 966ms 起）。
     * 该栋没有空闲教室时返回空列表而不是失败 —— UI 显示「该楼栋当前没有空闲教室」。
     */
    suspend fun fetchFreeClassroom(
        campusNo: String,
        campusName: String,
        sections: String,
        dayplus: Int,
        needSwitch: Boolean = true,
        buildingNo: String = "",
    ): Result<FreeBuilding> = withContext(Dispatchers.IO) {
        val raw = try {
            client.rooms(campusNo, campusName, sections, dayplus, buildingNo)
        } catch (_: LoginRequired) {
            null
        }
        if (raw.isNullOrBlank()) {
            return@withContext Result(emptyList(), note = "需要登录教务系统", needsLogin = true)
        }
        run {
            val obj = JSONObject(raw)
            val arr = obj.getJSONArray("spareroomObjList")
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val b = arr.getJSONObject(i)
                    val rArr = b.getJSONArray("claroom")
                    val rooms = buildList {
                        for (j in 0 until rArr.length()) {
                            val r = rArr.getJSONObject(j)
                            add(
                                FreeRoom(
                                    classroom = r.getString("classroom").trim().also { require(it.isNotBlank()) },
                                    seats = r.optString("classNumberOfSeats").trim(),
                                    floor = r.optString("szlc").trim(),
                                )
                            )
                        }
                    }
                    if (rooms.isNotEmpty()) {
                        add(
                            FreeBuilding(
                                no = b.optString("acmcBuilding").trim(),
                                name = b.optString("acmcBuildingName").trim(),
                                rooms = rooms,
                            )
                        )
                    }
                }
            }
            Result(
                items = list,
                note = obj.optString("curxqm"),
                fetchedAt = System.currentTimeMillis(),
            )
        }
    }

    /**
     * 取某校区的教学楼列表（不含教室，约 70ms / 2KB）。
     *
     * [UrpClient.buildings] 走
     * `GET .../queryCodeTeaBuildingList?xqh=<校区号>`，**不需要先 POST 切校区**
     * （xqh 在这个接口上直接生效），所以切校区先调它、点开某栋再调
     * [fetchFreeClassroom] 只查那一栋。
     *
     * 失败（会话失效、网络、返回不是 JSON）一律返回空表：调用方据此回落
     * 「直接拉全量」的老路径，而不是把用户丢在一个空列表上。
     */
    suspend fun fetchFreeClassroomBuildings(campusNo: String): List<FreeBuildingRef> =
        withContext(Dispatchers.IO) {
            runCatching { client.buildings(campusNo) }.getOrDefault(emptyList())
        }
}
