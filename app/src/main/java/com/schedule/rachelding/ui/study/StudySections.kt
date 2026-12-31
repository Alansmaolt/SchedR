package com.schedule.rachelding.ui.study

import com.schedule.rachelding.ui.theme.AccentOnColor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import com.schedule.rachelding.ui.common.CdsRollingText
import com.schedule.rachelding.ui.common.cdsPress
import com.schedule.rachelding.ui.common.cdsTopSpecular
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.schedule.rachelding.ui.theme.cds.CdsLayout
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.ScoreCache
import com.schedule.rachelding.data.ScorePollLog
import com.schedule.rachelding.data.ScorePollStatus
import com.schedule.rachelding.data.UrpRepository
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.StudyNoteStore
import com.schedule.rachelding.data.local.StudySection
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.BrandGreenSoft
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.paletteFor
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.SwitchDefaults

/**
 * 教务数据抓取的公共状态机。
 *
 * 抽出来是因为成绩区和考试区的失败路径完全一样：会话过期 → 弹验证码 → 登录 → 重抓。
 * 以前两边各写一份，needsLogin 时都只是原地重试，导致「点一下闪一下什么都没发生」。
 * 现在统一走 [start]，会话失效时弹验证码框，登录成功后再抓。
 */
internal class UrpLoader(
    val urp: UrpRepository?,
    private val scope: kotlinx.coroutines.CoroutineScope,
    /** 用来写轮询日志，可为 null（比如预览环境） */
    val appContext: android.content.Context? = null,
) {
    var loading by mutableStateOf(false)
    var captchaImage by mutableStateOf<ByteArray?>(null)
    var captchaVisible by mutableStateOf(false)
    var loginBusy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var note by mutableStateOf("")
    /** 是否已经成功抓过至少一次（决定空态显示「读取」还是「暂无」） */
    var loadedOnce by mutableStateOf(false)

    var fetchedAt = 0L
        private set
    var elapsedMs = 0L
        private set

    /** 上次页面触发自动登录的时间：防止「登录成功后仍被判失效」时反复刷 OCR。 */
    private var lastAutoLoginAt = 0L

    /**
     * 会话失效时**先**用后台那套自动登录（取图 → OCR → 提交）救一次，不弹验证码框。
     *
     * 私有版独占；公开版或私有版里 OCR 失败返回 false —— 调用方据此回落弹验证码框。
     * 60 秒内只放行一次：刚自动登录成功、抓取却仍被判失效时，不该无脑重复刷。
     */
    suspend fun autoLogin(): Boolean {
        val repo = urp ?: return false
        if (!com.schedule.rachelding.privonly.PrivBridge.keepAliveUnlocked()) return false
        val now = System.currentTimeMillis()
        if (lastAutoLoginAt > 0L && now - lastAutoLoginAt < 60_000L) return false
        lastAutoLoginAt = now
        val r = runCatching { com.schedule.rachelding.privonly.PrivBridge.keepAliveLogin(repo) }.getOrNull()
            ?: return false
        val ctx = appContext
        if (ctx != null) withContext(Dispatchers.IO) {
            if (r.ok) {
                ScorePollLog(ctx).info("登录成功 · 页面触发自动登录 · 耗时 ${r.ms}ms · 试码 ${r.attempts} 次")
                if (r.trail.isNotBlank()) ScorePollLog(ctx).info("登录轨迹：${r.trail}")
                ScorePollStatus.update(ctx) { st -> st.copy(
                    lastLoginAt = System.currentTimeMillis(),
                    lastLoginMode = "auto",
                    lastLoginMs = r.ms,
                    lastLoginAttempts = r.attempts,
                    loginCount = st.loginCount + 1,
                    sessionAlive = true,
                    failStreak = 0,
                ) }
            } else {
                ScorePollLog(ctx).warn("页面自动登录失败（${r.ms}ms，试码 ${r.attempts} 次）：${r.reason}")
            }
        }
        return r.ok
    }

    /**
     * 开始一次读取：会话不可用就先登录，可用就直接抓。
     *
     * 这里有个必须守住的不变式：**弹验证码期间 loading 必须为 false**。
     * 曾经写成 beginLogin() 之后又被外层重新置 true，结果「读取成绩」按钮闪一下、
     * 弹窗被整页 loading 覆盖掉，用户看到的就是「点了什么都不发生」。
     */
    fun start(
        fetch: suspend () -> UrpRepository.Result<*>,
        onItems: (List<*>) -> Unit,
    ) {
        if (urp == null) {
            error = "数据模块未初始化"
            return
        }
        if (loading || loginBusy || captchaVisible) return
        loading = true
        error = null
        scope.launch {
            try {
                // 成绩和考试接口本身会返回 needsLogin，避免依赖空闲教室的探活结果。
                doFetch(fetch, onItems)
            } finally {
                // 兜底复位：这个 Composable 会被 SaveableStateProvider 保活，
                // remember 的状态跨 Tab 保留。只要有任何一条异常路径漏了复位，
                // 用户切走再回来就会永远看到「正在读取教务系统…」。
                if (!captchaVisible) loading = false
            }
        }
    }

    private suspend fun doFetch(
        fetch: suspend () -> UrpRepository.Result<*>,
        onItems: (List<*>) -> Unit,
    ) {
        val started = System.nanoTime()
        var failure = "读取失败，请重试"
        suspend fun attempt(): UrpRepository.Result<*>? = try {
            fetch()
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            failure = when {
                e is java.net.SocketTimeoutException -> "教务连接超时，请稍后重试"
                e is java.io.IOException -> "无法连接教务系统，请检查网络"
                e is com.schedule.rachelding.data.ReportFormatException -> e.message.orEmpty()
                e is org.json.JSONException -> "教务数据格式异常（R03）"
                e.message?.startsWith("教务请求失败（HTTP ") == true -> e.message.orEmpty()
                else -> "读取失败，请重试"
            }
            null
        }
        // 登录后首次取数常因会话刚建立/TLS 抖动而失败，自动重试几次（间隔递增），不用用户手点
        var res: UrpRepository.Result<*>? = null
        val delays = longArrayOf(0L, 900L, 2000L)
        for (i in delays.indices) {
            if (delays[i] > 0) kotlinx.coroutines.delay(delays[i])
            res = attempt()
            if (res != null) break
        }
        if (res == null) {
            error = failure
            loading = false
            return
        }
        if (res.needsLogin) {
            // 私有版：会话过期先让后台那套自动登录救一次（OCR），成功就直接重抓，不弹验证码框
            if (autoLogin()) {
                res = attempt()
            }
            if (res == null || res.needsLogin) {
                loading = false
                beginLogin()
                return
            }
        }
        fetchedAt = res.fetchedAt
        elapsedMs = (System.nanoTime() - started) / 1_000_000
        onItems(res.items)
        note = res.note
        error = null
        loading = false
        loadedOnce = true
    }

    /** 取验证码图并弹框 */
    fun beginLogin() {
        if (urp == null || captchaVisible || loginBusy) return
        loading = false
        captchaVisible = true
        refreshCaptcha()
    }

    fun refreshCaptcha() {
        if (urp == null || loginBusy || !captchaVisible) return
        loginBusy = true
        captchaImage = null
        error = null
        scope.launch {
            try {
                captchaImage = urp.refreshCaptcha()
                if (captchaImage == null) error = "验证码获取失败，请检查网络后点击换一张"
            } finally {
                loginBusy = false
            }
        }
    }

    fun cancelLogin() {
        captchaVisible = false
        captchaImage = null
        loginBusy = false
        // 必须把 loading 一起复位：beginLogin 是从 loading=true 的状态里跳出来的，
        // 只关弹窗不复位的话页面会永远卡在「正在读取教务系统…」。
        loading = false
    }

    /** 提交验证码：登录成功后自动重抓一次 */
    fun submitCaptcha(
        code: String,
        fetch: suspend () -> UrpRepository.Result<*>,
        onItems: (List<*>) -> Unit,
    ) {
        if (urp == null) return
        if (loginBusy) return
        loginBusy = true
        scope.launch {
            val t0 = System.currentTimeMillis()
            when (val outcome = urp.login(code)) {
                is UrpRepository.LoginOutcome.Ok -> {
                    captchaVisible = false
                    captchaImage = null
                    loginBusy = false
                    loading = true
                    // 登录日志只记录状态和耗时。
                    withContext(Dispatchers.IO) {
                        val ctx = appContext
                        if (ctx != null) {
                            val ms = System.currentTimeMillis() - t0
                            ScorePollLog(ctx).info(
                                "登录成功 · 手动验证 · 耗时 ${ms}ms"
                            )
                            ScorePollStatus.update(ctx) { st -> st.copy(
                                lastLoginAt = System.currentTimeMillis(),
                                lastLoginMode = "manual",
                                lastLoginMs = ms,
                                lastLoginAttempts = 1,
                                loginCount = st.loginCount + 1,
                                sessionAlive = true,
                            ) }
                        }
                    }
                    doFetch(fetch, onItems)
                }
                is UrpRepository.LoginOutcome.NeedsCaptcha -> {
                    captchaImage = outcome.image
                    captchaVisible = true
                    loginBusy = false
                    error = "验证码已刷新，请重新输入"
                }
                is UrpRepository.LoginOutcome.Failed -> {
                    loginBusy = false
                    error = outcome.message
                    runCatching {
                        appContext?.let { ctx ->
                            ScorePollLog(ctx).warn("手动登录失败：${outcome.message}")
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────────────────────
// 成绩区
// ────────────────────────────────────────────────────────────────────────

/**
 * 成绩区。
 *
 * 交互契约（按主人要求定死）：
 *   1. **进页面不联网、不弹验证码** —— 直接渲染本地缓存。
 *   2. 只有用户点「读取成绩 / 刷新」才真的去抓。
 *   3. 抓的时候会话不可用**才**弹验证码框。
 *
 * 为什么改成这样：以前一进页面就 sessionState() 探测，探测失败立刻弹验证码，
 * 用户光切个 Tab 就被糊一脸验证码。缓存已经把「看数据」和「联网」解耦了，
 * 网络只该在用户明确要求时发生。
 */
@Composable
internal fun ScoreSection(
    urp: UrpRepository?,
    cache: ScoreCache?,
    haptic: () -> Unit,
    /** 是否已开启「后台保持登录」前台服务 */
    heartbeatServiceOn: Boolean = false,
    /** 切换「后台保持登录」 */
    onToggleHeartbeatService: (Boolean) -> Unit = {},
    /** 当前设置，轮询面板需要读时段配置 */
    pollSettings: AppSettings = AppSettings(),
    /** 改轮询开始时间 */
    onPollStartChange: (String) -> Unit = {},
    /** 改轮询结束时间 */
    onPollEndChange: (String) -> Unit = {},
) {
    val scope = androidx.compose.runtime.key(cache) { rememberCoroutineScope() }
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val loader = remember(urp, cache) { UrpLoader(urp, scope, appCtx) }
    var items by remember(cache) { mutableStateOf<List<UrpRepository.ScoreItem>>(emptyList()) }
    var status by remember(cache) { mutableStateOf(ReportStatus()) }
    /** 当前选中的学期；空串表示「跟着最新学期走」 */
    var selectedTerm by remember { mutableStateOf("") }

    // ── 轮询日志面板 ────────────────────────────────────────────────────
    // 开关左边那个按钮控制它。
    // 轮询是纯后台行为，用户看不见任何过程；没有这个面板，
    // 「成绩没更新」「通知没来」就只能靠猜。
    val ctx = LocalContext.current
    var showPollLog by remember { mutableStateOf(false) }

    // 私有版：解锁后台保持登录（开关可拨、齿轮进设置页）；
    // 公开版：不解锁，点开关/齿轮仍弹赞助说明（与之前一致）。
    val keepAliveUnlocked = com.schedule.rachelding.privonly.PrivBridge.keepAliveUnlocked()

    var showAuthDialog by remember { mutableStateOf(false) }

    if (showAuthDialog) {
        OcrAuthDialog(onClose = { showAuthDialog = false })
    }

    // 点齿轮进入整页设置（原来是弹窗，内容一多就变成细长滚动条）
    if (showPollLog) {
        ScorePollPage(
            context = ctx,
            urp = urp,
            settings = pollSettings,
            heartbeatOn = heartbeatServiceOn,
            onToggleHeartbeat = onToggleHeartbeatService,
            onStartTimeChange = onPollStartChange,
            onEndTimeChange = onPollEndChange,
            haptic = haptic,
            onBack = { showPollLog = false },
        )
        // 整页已接管屏幕，下面的成绩卡片不再绘制
        return
    }

    // 首帧只读缓存，不发任何网络请求。
    //
    // 同时强制复位 loader 的运行态：这个 Composable 被 SaveableStateProvider 保活，
    // remember 的状态会跨 Tab 保留。如果上次离开时协程被 rememberCoroutineScope
    // 取消在半路，loading 就永远停在 true，回来时会一直转圈。
    LaunchedEffect(cache) {
        loader.loading = false
        loader.loginBusy = false
        loader.captchaVisible = false
        val (cached, at) = withContext(Dispatchers.IO) { cache?.loadScores() } ?: (emptyList<UrpRepository.ScoreItem>() to 0L)
        if (at > status.at && !loader.loading) {
            items = cached
            status = ReportStatus(at)
            loader.loadedOnce = true
        }
    }

    val fetch: suspend () -> UrpRepository.Result<*> = { urp!!.fetchScores() }
    val apply: (List<*>) -> Unit = { raw ->
        @Suppress("UNCHECKED_CAST")
        val list = raw as List<UrpRepository.ScoreItem>
        status = status.refreshed(loader.fetchedAt, loader.elapsedMs, items != list)
        items = list
        // 部分学期结果仍与历史合并。明确的空结果独立记录，避免重开时把旧成绩标作刚查到的。
        val fetchedAt = status.at
        scope.launch(Dispatchers.IO) { cache?.saveScores(list, source = "manual", fetchedAt = fetchedAt) }
    }

    Column {
        StudyCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardSectionTitle(
                    icon = CdsIcons.EmojiEvents,
                    title = "成绩",
                    trailing = if (items.isNotEmpty()) "${items.size} 门" else "",
                )
                Spacer(Modifier.weight(1f))
                if (status.at > 0L) {
                    IconAction(
                        icon = CdsIcons.Refresh,
                        label = "刷新",
                        onClick = {
                            haptic()
                            loader.start(fetch = fetch, onItems = apply)
                        },
                    )
                }
            }

            ReportUpdateLine(status, loader.loading, loader.error != null, items.size, exam = false)

            Spacer(Modifier.height(CdsSpace.md))

            /*
             * 后台保持登录（现在真的会轮询成绩了）。
             *
             * 放在成绩卡片里而不是设置页：用户来查成绩时，如果会话过期，
             * 这里就是最直接的那个"为什么会过期 / 怎么避免"的答案。
             * 设置页里那一条要翻很久，跟查成绩这个场景也离得远。
             */
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(CdsPalette.studyScoreSectionBgBlue)
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // ── 设置按钮：轮询的全部设置与日志都在里面 ──
                // 放在开关左边（主人指定位置）。
                // 视觉：32dp 圆形热区 + 19dp 齿轮，颜色跟随开关状态，
                // 开着是品牌蓝（在跑），关着是灰（没跑）。
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic()
                            if (keepAliveUnlocked) showPollLog = true else showAuthDialog = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        CdsIcons.Settings,
                        contentDescription = "轮询设置与日志",
                        tint = if (heartbeatServiceOn) BrandGreen else InkMid,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(CdsSpace.sm))

                Text(
                    "后台保持登录",
                    fontSize = CdsType.bodySm,
                    fontWeight = FontWeight.Medium,
                    color = InkDark,
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.Switch(
                    checked = heartbeatServiceOn,
                    onCheckedChange = {
                        haptic()
                        if (keepAliveUnlocked) onToggleHeartbeatService(it) else showAuthDialog = true
                    },
                    modifier = Modifier.size(width = 52.dp, height = 32.dp),
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = BrandGreen,
                        checkedThumbColor = AccentOnColor,
                        checkedBorderColor = BrandGreen,
                    ),
                )
            }

            // 说明文字独占整行：原来和开关挤在同一行，被压成两行还显得乱。
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                if (heartbeatServiceOn)
                    "已开启：每小时检查新成绩，有更新会通知你"
                else
                    "开启后每小时检查一次新成绩，发布时通知你",
                fontSize = CdsType.caption,
                lineHeight = 16.sp,
                color = InkGray,
                modifier = Modifier.padding(horizontal = CdsSpace.md),
            )

            Spacer(Modifier.height(CdsSpace.md))

            if (!loader.loading && !loader.captchaVisible) {
                loader.error?.let { message ->
                    ErrorBanner(message) {
                        haptic()
                        loader.start(fetch = fetch, onItems = apply)
                    }
                    Spacer(Modifier.height(CdsSpace.md))
                }
            }
            when {
                loader.loading -> LoadingRow("正在读取教务系统…")

                items.isNotEmpty() -> {
                    // 按学期分组，但**只展示选中的那一个学期**。
                    //
                    // URP 的 zxjxjhh 形如 "2025-2026-1-1"：前三段是学年与学期，
                    // 末段是培养计划序号（同学期可能出现 1/2），所以分组只取前三段。
                    // 「未知」是 term 缺失时的兜底分组，必须垫底：
                    // 它的字符串在降序里会排到最前（U+672A > '2'），抢走 firstOrNull 的默认选中。
                    val grouped = items
                        .groupBy { termKey(it.term) }
                        .toList()
                        .sortedByDescending { group -> if (group.first == "未知") "" else group.first }

                    // 默认选最新学期；选中项已失效（如学期数据变化）时也回落到最新。
                    // 回落时再次排除「未知」，双保险：排序代理键万一被改动也不会选错。
                    val realTerms = grouped.map { it.first }.filter { it != "未知" }
                    val activeTerm = selectedTerm.takeIf { t -> grouped.any { it.first == t } }
                        ?.let { t -> t }
                        ?: realTerms.firstOrNull()
                        ?: grouped.firstOrNull()?.first.orEmpty()
                    val activeRows = grouped.firstOrNull { it.first == activeTerm }?.second
                        ?: emptyList()

                    // 学期切换 chip：横向可滚，避免学期多了挤成一行
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                    ) {
                        grouped.forEach { (term, rows) ->
                            TermChip(
                                label = termLabel(term),
                                selected = term == activeTerm,
                                onClick = {
                                    haptic()
                                    selectedTerm = term
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(CdsSpace.md))

                    // 概览只统计当前选中的学期，否则数字和下面的列表对不上
                    ScoreOverview(scoreStatsOf(activeRows))
                    Spacer(Modifier.height(CdsSpace.xs))
                    Text(
                        "${termLabel(activeTerm)} · ${activeRows.size} 门",
                        fontSize = CdsType.caption,
                        color = InkGray,
                    )
                    Spacer(Modifier.height(CdsSpace.sm))

                    Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
                    Spacer(Modifier.height(CdsSpace.xs))
                    activeRows.forEachIndexed { index, item ->
                        if (index > 0) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
                        }
                        ScoreRow(item)
                    }
                }

                else -> Column {
                    HintBlock(
                        title = if (loader.loadedOnce) "暂无成绩" else "读取成绩",
                        desc = when {
                            loader.error != null -> "上面是本次失败的原因，可以再试一次。"
                            loader.loadedOnce -> loader.note.ifBlank { "教务系统还没有发布本学期的成绩。" }
                            else -> "点一下会去教务系统取一次，成功后本地留存，下次打开直接显示。"
                        },
                        action = if (loader.error != null) "重新读取" else "读取成绩",
                        onAction = {
                            haptic()
                            loader.start(fetch = fetch, onItems = apply)
                        },
                    )
                }
            }
        }
    }

    if (loader.captchaVisible) {
        CaptchaDialog(
            image = loader.captchaImage,
            busy = loader.loginBusy,
            error = loader.error,
            onRefresh = { loader.refreshCaptcha() },
            onCancel = { loader.cancelLogin() },
            onSubmit = { code ->
                loader.submitCaptcha(code, fetch = fetch, onItems = apply)
            },
        )
    }
}

// ────────────────────────────────────────────────────────────────────────
// 考试区
// ────────────────────────────────────────────────────────────────────────

/**
 * 考试区。数据源是教务的考试安排页
 * （/student/examinationManagement/examPlan/index），按考试时间升序排。
 *
 * 与成绩区同一套交互契约：进页面只读缓存、不联网、不弹验证码，
 * 只有点「读取考试 / 刷新」才真的去抓。
 */
@Composable
internal fun ExamSection(
    urp: UrpRepository?,
    cache: ScoreCache?,
    notes: StudyNoteStore?,
    haptic: () -> Unit,
) {
    val scope = androidx.compose.runtime.key(cache) { rememberCoroutineScope() }
    val appCtx2 = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val loader = remember(urp, cache) { UrpLoader(urp, scope, appCtx2) }
    var items by remember(cache) { mutableStateOf<List<UrpRepository.ExamItem>>(emptyList()) }
    var status by remember(cache) { mutableStateOf(ReportStatus()) }

    LaunchedEffect(cache) {
        // 同成绩区：跨 Tab 保活时残留的运行态必须复位，否则会一直转圈
        loader.loading = false
        loader.loginBusy = false
        loader.captchaVisible = false
        val (cached, at) = withContext(Dispatchers.IO) { cache?.loadExams() } ?: (emptyList<UrpRepository.ExamItem>() to 0L)
        if (at > status.at && !loader.loading) {
            items = sortExams(cached)
            status = ReportStatus(at)
            loader.loadedOnce = true
        }
    }

    val fetch: suspend () -> UrpRepository.Result<*> = { urp!!.fetchExams() }
    val apply: (List<*>) -> Unit = { raw ->
        @Suppress("UNCHECKED_CAST")
        val list = sortExams(raw as List<UrpRepository.ExamItem>)
        status = status.refreshed(loader.fetchedAt, loader.elapsedMs, items != list)
        items = list
        val fetchedAt = status.at
        scope.launch(Dispatchers.IO) { cache?.saveExams(list, source = "manual", fetchedAt = fetchedAt) }
    }

    Column {
        StudyCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardSectionTitle(
                    icon = CdsIcons.School,
                    title = "考试安排",
                    trailing = if (items.isNotEmpty()) "${items.size} 场" else "",
                )
                Spacer(Modifier.weight(1f))
                if (status.at > 0L) {
                    IconAction(
                        icon = CdsIcons.Refresh,
                        label = "刷新",
                        onClick = {
                            haptic()
                            loader.start(fetch = fetch, onItems = apply)
                        },
                    )
                }
            }

            ReportUpdateLine(status, loader.loading, loader.error != null, items.size, exam = true)

            Spacer(Modifier.height(CdsSpace.md))

            if (!loader.loading && !loader.captchaVisible) {
                loader.error?.let { message ->
                    ErrorBanner(message) {
                        haptic()
                        loader.start(fetch = fetch, onItems = apply)
                    }
                    Spacer(Modifier.height(CdsSpace.md))
                }
            }
            when {
                loader.loading -> LoadingRow("正在读取教务系统…")

                items.isNotEmpty() -> {
                    items.forEachIndexed { index, item ->
                        if (index > 0) Spacer(Modifier.height(8.dp))
                        ExamRow(item)
                    }
                }

                loader.error != null -> Unit
                else -> Column {
                    HintBlock(
                        title = if (loader.loadedOnce) "暂无考试安排" else "读取考试安排",
                        desc = if (loader.loadedOnce) "教务系统还没有公布与你相关的考试信息。"
                            else "点击查询教务系统，成功后会保存在本机。",
                        action = if (loader.loadedOnce) "重新查询" else "读取考试",
                        onAction = {
                            haptic()
                            loader.start(fetch = fetch, onItems = apply)
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        StickyNoteWall(
            section = StudySection.EXAM,
            notes = notes,
            haptic = haptic,
            title = "考试便签",
            hint = "复习重点、要带的证件、找辅导员问的事…",
        )
    }

    if (loader.captchaVisible) {
        CaptchaDialog(
            image = loader.captchaImage,
            busy = loader.loginBusy,
            error = loader.error,
            onRefresh = { loader.refreshCaptcha() },
            onCancel = { loader.cancelLogin() },
            onSubmit = { code ->
                loader.submitCaptcha(code, fetch = fetch, onItems = apply)
            },
        )
    }
}

/** 考试排序：有时间的按时间升序在前，解析不出时间的排最后 */
private fun sortExams(list: List<UrpRepository.ExamItem>) = list.sortedWith(
    compareBy(
        { if (it.startAt > 0L) 0 else 1 },
        { it.startAt },
        { it.course },
    )
)

/** 顶部小图标动作（刷新） */
@Composable
private fun IconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(CdsRadius.panel))
            .clickable { onClick() }
            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = label, tint = InkMid, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(CdsSpace.xs))
        Text(label, fontSize = CdsType.bodySm, color = InkMid)
    }
}


// ────────────────────────────────────────────────────────────────────────
// 局部组件
// ────────────────────────────────────────────────────────────────────────

/** 学期键归一化：只取前三段，避免末段培养计划序号把同学期拆成两段 */
private fun termKey(raw: String): String {
    val parts = raw.split("-")
    return if (parts.size >= 3) parts.take(3).joinToString("-") else raw.ifBlank { "未知" }
}

/** 学期显示名：「2025-2026-1」→「25-26 第1学期」
 *
 * 学年压缩成后两位：完整写「2025-2026」时，两个 chip 加起来超过屏幕宽度，
 * 第二个会被裁掉一半（真机截图确认过）。短标签能一屏放下 3~4 个学期。
 */
private fun termLabel(term: String): String {
    val p = term.split("-")
    return if (p.size >= 3) {
        val a = p[0].takeLast(2)
        val b = p[1].takeLast(2)
        "$a-$b 第${p[2]}学期"
    } else term
}

/** 学期切换 chip：选中实心，未选中描边 */
@Composable
private fun TermChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(if (selected) BrandGreen else CardWhite)
            .clickable { onClick() }
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
    ) {
        Text(
            label,
            fontSize = CdsType.bodySm,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) AccentOnColor else InkMid,
        )
    }
}

/** 成绩概览：四个数字并排，模仿查成绩小程序的头部 */
@Composable
private fun ScoreOverview(stats: ScoreStats) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(com.schedule.rachelding.ui.theme.FillSubtle)
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        OverviewCell(
            value = if (stats.requiredWeightedAverage > 0) format1(stats.requiredWeightedAverage) else "—",
            label = "必修均分",
        )
        OverviewCell(
            value = stats.requiredGpa?.let { format2(it) } ?: "—",
            label = "必修绩点",
        )
        OverviewCell(
            value = if (stats.totalCredit > 0) format1(stats.totalCredit) else "—",
            label = "总学分",
        )
        OverviewCell(
            value = if (stats.passCount + stats.failCount > 0) {
                "${stats.passCount}/${stats.passCount + stats.failCount}"
            } else "—",
            label = "通过",
        )
    }
    if (stats.unknownCount > 0) {
        Spacer(Modifier.height(CdsSpace.sm))
        Text(
            "另有 ${stats.unknownCount} 门为等级制或缓考，未计入均分",
            fontSize = CdsType.caption,
            color = InkGray,
        )
    }
    if (stats.unclassifiedCount > 0) {
        Spacer(Modifier.height(CdsSpace.sm))
        Text(
            "另有 ${stats.unclassifiedCount} 门课程性质未识别，未计入必修绩点",
            fontSize = CdsType.caption,
            color = InkGray,
        )
    }
}

@Composable
private fun OverviewCell(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CdsRollingText(
            text = value,
            style = androidx.compose.ui.text.TextStyle(
                fontSize = CdsType.display,
                fontWeight = FontWeight.Bold,
                color = InkDark,
                fontFeatureSettings = "tnum",
            ),
        )
        Spacer(Modifier.height(CdsSpace.hairline))
        Text(label, fontSize = CdsType.caption, color = InkGray)
    }
}


/** 成绩一行：课名 + 成绩，点击原地展开完整明细（性质/学分/绩点/教师/分数条） */
@Composable
private fun ScoreRow(item: UrpRepository.ScoreItem) {
    val level = scoreLevelOf(item.score)
    var expanded by remember(item.course, item.term) { mutableStateOf(false) }
    val numScore = item.score.trim().toDoubleOrNull()
    val accent = levelColor(level)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.lg))
            .cdsPress(pressedScale = 0.99f, onClick = { expanded = !expanded })
            .animateContentSize(CdsMotion.formSlide())
            .padding(vertical = CdsSpace.md, horizontal = CdsSpace.xs),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(width = 3.dp, height = 34.dp)
                    .clip(RoundedCornerShape(CdsRadius.xs))
                    .background(accent),
            )
            Spacer(Modifier.width(CdsSpace.md))

            Column(Modifier.weight(1f)) {
                Text(
                    item.course,
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.Medium,
                    color = InkDark,
                    maxLines = if (expanded) 3 else 2,
                )
                val meta = buildList {
                    if (item.nature.isNotBlank()) add(item.nature)
                    if (item.credit.isNotBlank()) add("${item.credit} 学分")
                    if (item.gpa.isNotBlank()) add("绩点 ${item.gpa}")
                    if (item.teacher.isNotBlank()) add(item.teacher)
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(CdsSpace.hairline))
                    Text(meta, fontSize = CdsType.caption, color = InkGray, maxLines = if (expanded) 2 else 1)
                }
            }

            Spacer(Modifier.width(CdsSpace.md))
            Column(horizontalAlignment = Alignment.End) {
                CdsRollingText(
                    text = item.score.ifBlank { "—" },
                    style = androidx.compose.ui.text.TextStyle(
                        fontSize = CdsType.titleLg,
                        fontWeight = FontWeight.Bold,
                        color = if (level == ScoreLevel.Fail) CdsPalette.studyCatalogCardFgRed else InkDark,
                        fontFeatureSettings = "tnum",
                    ),
                )
                if (level != ScoreLevel.Unknown) {
                    Spacer(Modifier.height(CdsSpace.hairline))
                    Text(level.label, fontSize = CdsType.caption, color = accent)
                }
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(CdsMotion.formSlide()) + fadeIn(CdsMotion.base()),
            exit = shrinkVertically(CdsMotion.snap()) + fadeOut(CdsMotion.fast()),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 15.dp, top = CdsSpace.sm),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (numScore != null) {
                    val frac = (numScore / 100.0).toFloat().coerceIn(0f, 1f)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(frac)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(accent),
                        )
                    }
                }
                val details = buildList {
                    if (item.term.isNotBlank()) add("学期 ${item.term}")
                    if (item.nature.isNotBlank()) add("属性 ${item.nature}")
                    if (item.credit.isNotBlank()) add("学分 ${item.credit}")
                    if (item.gpa.isNotBlank()) add("绩点 ${item.gpa}")
                }.joinToString("  ·  ")
                if (details.isNotBlank()) {
                    Text(details, fontSize = CdsType.caption, color = InkMid)
                }
            }
        }
    }
}

private fun levelColor(level: ScoreLevel): Color = when (level) {
    ScoreLevel.Excellent -> CdsPalette.studylevelColorToneGreen
    ScoreLevel.Good -> CdsPalette.studylevelColorToneBlue
    ScoreLevel.Middle -> CdsPalette.studylevelColorToneViolet
    ScoreLevel.Pass -> CdsPalette.studylevelColorToneAmber
    ScoreLevel.Fail -> CdsPalette.sharedFriendMenuDialToneRed
    ScoreLevel.Unknown -> CdsPalette.studylevelColorToneGray
}

private fun format1(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
private fun format2(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

private val examDateShort = DateTimeFormatter.ofPattern("M月d日 E", Locale.CHINA)
private val examDateFull = DateTimeFormatter.ofPattern("yyyy年M月d日 E", Locale.CHINA)
private val examTimeRange = Regex("(\\d{1,2}:\\d{2})\\s*[-–~至]\\s*(\\d{1,2}:\\d{2})")

/**
 * 考试卡片：与「我的考试」同一套蓝底圆角卡片（[CdsBrand.soft]），只读不带编辑按钮，
 * 右侧空位放距考天数。
 */
@Composable
private fun ExamRow(item: UrpRepository.ExamItem) {
    val today = LocalDate.now()
    val date = if (item.startAt > 0L)
        Instant.ofEpochMilli(item.startAt).atZone(ZoneId.systemDefault()).toLocalDate() else null
    val head = buildList {
        if (date != null) add(date.format(if (date.year == today.year) examDateShort else examDateFull))
        val range = examTimeRange.find(item.timeText)?.let { "${it.groupValues[1]}–${it.groupValues[2]}" }
        add(range ?: item.timeText)
    }.filter { it.isNotBlank() }.joinToString("  ·  ")
    val placeText = buildList {
        if (item.place.isNotBlank()) add(item.place)
        if (item.seat.isNotBlank()) add("${item.seat} 号")
    }.joinToString(" ")
    val days = date?.let { ChronoUnit.DAYS.between(today, it) }

    // 课程色（与课表 / 今日页同一套）：深色下是暗彩色底 + 亮彩色字，不再灰底一片
    val pal = paletteFor(item.course)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.lg))
            .background(pal.container)
            .cdsTopSpecular(alphaOverride = if (IsDark) 0.14f else 0.40f),
    ) {
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(pal.title),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (head.isNotBlank()) {
                    Text(head, color = pal.title, fontSize = CdsType.caption, fontWeight = FontWeight.Medium)
                }
                Text(
                    item.course,
                    color = CdsText.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (placeText.isNotBlank()) {
                    Text(placeText, color = CdsText.secondary, fontSize = CdsType.bodySm, maxLines = 2)
                }
                if (item.name.isNotBlank()) {
                    Text(item.name, color = CdsText.secondary, fontSize = CdsType.caption, maxLines = 1)
                }
                if (com.schedule.rachelding.data.model.ExamSchedule.parse(item.course, item.timeText, item.place, item.seat) == null) {
                    Text(
                        "未识别完整时间，暂未排入课表",
                        color = CdsText.secondary,
                        fontSize = CdsType.caption,
                        maxLines = 2,
                    )
                }
            }
            if (days != null) {
                Spacer(Modifier.width(CdsSpace.sm))
                if (days > 0L) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("距考试", color = pal.title.copy(alpha = 0.85f), fontSize = CdsType.caption)
                        CdsRollingText(
                            text = "$days 天",
                            style = androidx.compose.ui.text.TextStyle(
                                color = pal.title,
                                fontSize = CdsType.body,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    }
                } else {
                    Text(
                        if (days == 0L) "今天" else "已结束",
                        color = pal.title,
                        fontSize = CdsType.bodySm,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingRow(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = CdsSpace.lg),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = BrandGreen,
        )
        Spacer(Modifier.width(CdsSpace.sm))
        Text(text, fontSize = CdsType.bodySm, color = InkMid)
    }
}

@Composable
internal fun HintBlock(
    title: String,
    desc: String,
    action: String,
    onAction: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = CdsSpace.sm)
    ) {
        Text(title, fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
        Spacer(Modifier.height(CdsSpace.xs))
        Text(desc, fontSize = CdsType.bodySm, lineHeight = 19.sp, color = InkMid)
        Spacer(Modifier.height(CdsSpace.md))
        Row(
            Modifier
                .clip(RoundedCornerShape(CdsRadius.panel))
                .background(BrandGreen)
                .clickable { onAction() }
                .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
        ) {
            Text(action, fontSize = CdsType.bodySm, color = AccentOnColor, fontWeight = FontWeight.Medium)
        }
    }
}


/**
 * 工具条左侧的同步状态文案（学习页里「空教室 / 图书馆」两页共用）。
 *
 * - 加载中：「同步中…」
 * - 成功：当天「更新于 HH:mm」，跨天「更新于 MM-dd HH:mm」
 * - 失败：「同步失败 · 下拉重试」
 */
internal fun syncStatusText(updatedAtMs: Long, loading: Boolean, failed: Boolean): String = when {
    loading -> "同步中…"
    failed -> "同步失败 · 下拉重试"
    updatedAtMs > 0L -> {
        val zone = ZoneId.of("Asia/Shanghai")
        val at = Instant.ofEpochMilli(updatedAtMs).atZone(zone)
        val pattern = if (at.toLocalDate() == LocalDate.now(zone)) "HH:mm" else "MM-dd HH:mm"
        "更新于 " + at.format(DateTimeFormatter.ofPattern(pattern))
    }
    else -> "同步中…"
}

/**
 * 胶囊菜单正下方的工具条：左边一句话说明「这页什么时候更新的」，右边放本页唯一的操作。
 *
 * 两页（座位预约 / 空闲教室）结构一致，用户学一次就够。工具条放在滚动列表之外，
 * 列表滚动时它和胶囊菜单一起吸顶。
 */
@Composable
internal fun SyncToolbar(
    status: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = CdsLayout.gutter, vertical = CdsSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            status,
            fontSize = CdsType.caption,
            color = InkGray,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(Modifier.width(CdsSpace.sm))
            trailing()
        }
    }
}
