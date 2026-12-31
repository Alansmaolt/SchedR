package com.schedule.rachelding.ui.study

import com.schedule.rachelding.data.SchoolReports
import com.schedule.rachelding.data.local.StudySection
import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.cdsTopHighlight
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.border
import com.schedule.rachelding.ui.common.emilTap
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.WzzyRepository
import com.schedule.rachelding.ui.glass.liquidPress
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.material3.SwitchDefaults
import com.schedule.rachelding.ui.theme.AccentOnColor
import com.schedule.rachelding.ui.theme.BrandGreen

/**
 * 梧州（青果）成绩列表。
 *
 * 跟 URP 那套完全分开：那边有缓存、轮询、验证码补齐，这边是报表直出，
 * 每次点开重新查一次就够，不做后台轮询（青果的会话是按次重建的）。
 *
 * 列名各校不同，所以按关键字找列，找不到就退化成「前几列」。
 */
private val MODES = listOf(
    "sjxz1" to "入学以来",
    "sjxz2" to "按学年",
    "sjxz3" to "按学期",
)

/** 锁定提示：把「什么时候解锁」写清楚，别只丢一句"被锁了" */
private fun lockText(until: Long): String {
    val whenText = if (until > 0) {
        java.time.Instant.ofEpochMilli(until)
            .atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("M月d日 HH:mm"))
    } else {
        "24 小时后"
    }
    return "账号已被学校锁定，$whenText 之后自动解锁，或联系教务手工解锁。\n" +
        "在此之前不会再尝试登录 —— 反复刷新只会继续累加错误次数。"
}

@Composable
fun WzzyScoreSection(
    repo: WzzyRepository?,
    /** true = 考试安排表（没有「入学以来/学年/学期」这组口径） */
    exam: Boolean = false,
    /**
     * 学习页当前学校与那所学校的账号。
     *
     * 不传时（null）保持原行为：用课表那套账号与地址。
     * 学习页切到别的学校时会显式传进来，否则就是「用天津学号去梧州 CAS 登录」。
     */
    baseUrl: String? = null,
    account: String? = null,
    password: String? = null,
    /** 换一个账号：锁定后唯一的出路，直接开学习页的账号对话框 */
    onChangeAccount: () -> Unit = {},
    /** 梧州「后台保持登录」开关 */
    keepAliveEnabled: Boolean = false,
    onToggleKeepAlive: (Boolean) -> Unit = {},
    /** 轮询时段 */
    pollStart: String = "07:00",
    pollEnd: String = "23:00",
    onPollStartChange: (String) -> Unit = {},
    onPollEndChange: (String) -> Unit = {},
    /** 考试便签：和天津一样挂在考试页下面 */
    notes: com.schedule.rachelding.data.local.StudyNoteStore? = null,
    haptic: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (repo == null) {
        Box(modifier.fillMaxWidth().padding(CdsSpace.xl), contentAlignment = Alignment.Center) {
            Text("成绩模块不可用", fontSize = CdsType.body, color = InkGray)
        }
        return
    }

    val scope = androidx.compose.runtime.key(baseUrl, account, exam) { rememberCoroutineScope() }

    // 锁定态要在 error 之前准备好：error 的初值依赖「这个账号锁到什么时候」
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val lockStore = remember { com.schedule.rachelding.data.local.StudyLockStore(ctx) }
    // 落盘缓存：切学校、切 tab、隔几分钟回来都能直接上屏，不必重新登录
    val scoreCache = remember {
        com.schedule.rachelding.data.local.WzzyScoreCacheStore(ctx)
    }
    // 口径要跨「切 tab / 切学校」记住：否则切回来重置成默认口径，
    // 缓存 key 跟着变，明明有缓存也会 miss，又去登录一次。
    var mode by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf("sjxz1")
    }
    var loading by remember(baseUrl, account, exam) { mutableStateOf(false) }
    var error by remember(baseUrl, account) {
        mutableStateOf<String?>(null)
    }
    val cacheKey = com.schedule.rachelding.data.WzzyPollRules.cacheKey(baseUrl.orEmpty(), account.orEmpty(), exam, mode)
    val legacyCacheKey = "${baseUrl.orEmpty()}|${account.orEmpty()}|$exam|$mode"
    var headers by remember(cacheKey) { mutableStateOf<List<String>>(emptyList()) }
    var rows by remember(cacheKey) { mutableStateOf<List<List<String>>>(emptyList()) }
    var status by remember(cacheKey) { mutableStateOf(ReportStatus()) }
    /**
     * 账号被锁定后停止自动查询。
     *
     * 金智是按「连续密码错误次数」锁号的（24 小时内 5 次以上），
     * 而每次抓成绩都是一次新的 CAS 登录 —— 用户在报错页反复点刷新，
     * 等于一直在往锁上撞，还会延长解锁时间。所以一旦命中锁定就short-circuit，
     * 只保留一句说明，直到用户换账号或重开应用。
     */
    var locked by remember(baseUrl, account) { mutableStateOf(false) }
    /** 保活设置页（齿轮） */
    var showKeepAlivePage by remember { mutableStateOf(false) }

    fun load(force: Boolean = false) {
        if (loading) return
        if (locked) return          // 锁号期间不再发任何登录请求
        loading = true
        error = null
        scope.launch {
            val (until, hit) = withContext(Dispatchers.IO) {
                lockStore.until(baseUrl.orEmpty(), account.orEmpty()) to
                    (if (force) null else scoreCache.readOrMigrate(cacheKey, legacyCacheKey))
            }
            if (hit != null) {
                headers = hit.headers
                rows = hit.rows
                status = ReportStatus(hit.at)
            }
            if (until > 0L) {
                locked = true
                error = lockText(until)
                loading = false
                return@launch
            }
            if (hit != null && System.currentTimeMillis() - hit.at in 0L..com.schedule.rachelding.data.local.WzzyScoreCacheConfig.TTL_MS) {
                loading = false
                return@launch
            }
            val started = System.nanoTime()
            val r = if (exam) {
                repo.fetchExams(baseUrl = baseUrl, account = account, password = password)
            } else {
                repo.fetchScores(mode = mode, baseUrl = baseUrl, account = account, password = password)
            }
            r.onSuccess { (h, body) ->
                status = status.refreshed(System.currentTimeMillis(), (System.nanoTime() - started) / 1_000_000,
                    headers != h || rows != body)
                val savedAt = status.at
                withContext(Dispatchers.IO) { scoreCache.put(cacheKey, h, body, savedAt) }
                headers = h
                rows = body
            }.onFailure {
                val msg = when (it) {
                    is org.json.JSONException -> "教务数据格式异常（R03）"
                    is com.schedule.rachelding.data.ReportFormatException -> {
                        val report = if (exam) "考试安排" else "成绩"
                        "本次未能获取$report：" + it.message.orEmpty().removePrefix("无法识别教务报表：")
                    }
                    else -> it.message ?: it.javaClass.simpleName
                }
                val isLock = msg.contains("锁定") || msg.contains("已锁") ||
                    msg.contains("locked", ignoreCase = true)
                locked = isLock
                error = if (isLock) withContext(Dispatchers.IO) {
                    var until = lockStore.until(baseUrl.orEmpty(), account.orEmpty())
                    if (until <= 0L) {
                        lockStore.lock(baseUrl.orEmpty(), account.orEmpty())
                        until = lockStore.until(baseUrl.orEmpty(), account.orEmpty())
                    }
                    lockText(until)
                } else {
                    msg
                }
            }
            loading = false
        }
    }

    if (showKeepAlivePage) {
        WzzyPollPage(
            repo = repo,
            baseUrl = baseUrl.orEmpty(),
            account = account.orEmpty(),
            password = password.orEmpty(),
            enabled = keepAliveEnabled,
            onToggle = onToggleKeepAlive,
            pollStart = pollStart,
            pollEnd = pollEnd,
            onStartChange = onPollStartChange,
            onEndChange = onPollEndChange,
            onBack = { showKeepAlivePage = false },
            // 关掉设置页并立刻查一次：这一步才会真正登录、建立会话
            onGoLogin = {
                showKeepAlivePage = false
                load(force = true)
            },
        )
        return
    }

    LaunchedEffect(cacheKey) { load() }

    Column(modifier) {
        Column(
            Modifier
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(CdsRadius.xxl))
            .background(CardWhite)
            .cdsTopHighlight()
            .border(
                0.5.dp,
                com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline,
                RoundedCornerShape(CdsRadius.xxl),
            )
            .padding(CdsSpace.lg),
    ) {
        // 标题行：和天津的 StudyCard + CardSectionTitle 对齐，
        // 刷新按钮缩到 30dp 塞在标题右侧，不再单独占一行 48dp 的空白。
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardSectionTitle(
                icon = if (exam) CdsIcons.School else CdsIcons.EmojiEvents,
                title = if (exam) "考试安排" else "成绩",
                trailing = if (rows.isNotEmpty()) "${rows.size} ${if (exam) "场" else "门"}" else "",
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(CdsRadius.panel))
                    .liquidPress(pressedScale = 0.985f) {
                        if (!locked && !loading) load(force = true)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    CdsIcons.Refresh,
                    if (locked) "已锁定" else "刷新",
                    tint = when {
                        locked -> InkGray.copy(alpha = 0.4f)
                        loading -> InkGray.copy(alpha = 0.5f)
                        else -> InkMid
                    },
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        ReportUpdateLine(status, loading, error != null, rows.size, exam)

        Spacer(Modifier.height(CdsSpace.md))

        // 保活只服务「查成绩」：考试页不轮询成绩，整块不显示。
        if (!exam) {
            // ── 后台保持登录（复刻天津那张卡：齿轮 + 标题 + 说明 + 开关）
            // 尺寸严格对齐天津：齿轮 32dp、外层不再加 vertical padding、
            // 底色用同一支浅蓝。之前 48dp 的齿轮把整行撑高了一截，看着就"大一圈"。
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(
                        if (keepAliveEnabled) CdsPalette.studyloadBgGreen.copy(alpha = 0.10f)
                        else CdsPalette.studyScoreSectionBgBlue
                    )
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(50))
                        .emilTap(onTap = { showKeepAlivePage = true }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        CdsIcons.Settings,
                        contentDescription = "保活设置",
                        tint = if (keepAliveEnabled) com.schedule.rachelding.ui.theme.BrandGreen else InkMid,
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
                    checked = keepAliveEnabled,
                    onCheckedChange = { onToggleKeepAlive(it) },
                    modifier = Modifier.size(width = 52.dp, height = 32.dp),
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = BrandGreen,
                        checkedThumbColor = AccentOnColor,
                        checkedBorderColor = BrandGreen,
                    ),
                )
            }
            // 说明文字移到卡片外，和天津那张卡一致
            Text(
                if (keepAliveEnabled) "已开启：每小时检查一次新成绩，会话过期会自动重登"
                else "开启后每小时检查一次新成绩，发布时通知你",
                fontSize = CdsType.caption,
                lineHeight = 14.sp,
                color = InkGray,
                modifier = Modifier.padding(top = CdsSpace.xs),
            )
        }

        error?.let {
            Text(
                it,
                fontSize = CdsType.bodySm,
                color = CdsRole.danger,
                lineHeight = 18.sp,
                modifier = Modifier.padding(vertical = CdsSpace.xs),
            )
            // 报错时也给一个能点的出口：锁号要换账号，凭据解不开（备份带来的）
            // 要重新输一次密码 —— 没按钮时用户只能看到一行红字，无处下手。
            val needCred = it.contains("无法解密") || it.contains("重新输入密码") ||
                it.contains("登录") || it.contains("会话")
            if (locked || needCred) {
                // 锁着的时候刷新按钮是废的，唯一有意义的两件事：换账号 / 等。
                Text(
                    if (locked) "换一个账号" else "重新登录",
                    fontSize = CdsType.bodySm,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    modifier = Modifier
                        .padding(start = 20.dp, top = CdsSpace.hairline)
                        .clip(RoundedCornerShape(50))
                        .background(CdsBrand.fill)
                        .emilTap(onTap = onChangeAccount)
                        .padding(horizontal = CdsSpace.md, vertical = CdsSpace.xs),
                )
            }
        }

        when {
            loading && rows.isEmpty() -> Box(
                Modifier.fillMaxWidth().padding(top = 40.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = InkMid) }

            rows.isEmpty() && error == null -> HintBlock(
                title = if (status.at > 0L) {
                    if (exam) "暂无考试安排" else "暂无成绩"
                } else if (exam) "读取考试安排" else "读取成绩",
                desc = if (status.at > 0L) "教务系统在本次查询范围内没有检索到记录。" else if (exam) "点一下会去教务系统取一次，成功后本地留存，下次打开直接显示。"
                       else "点一下会去教务系统取一次成绩，成功后本地留存，下次打开直接显示。",
                action = if (exam) "读取考试" else "读取成绩",
                onAction = {
                    haptic()
                    load(force = true)
                },
            )

            else -> {
                val nameIdx = SchoolReports.courseIndex(headers)
                val creditIdx = colIndex(headers, "学分")
                val scoreIdx = if (exam) colIndex(headers, "时间", "日期", "场次")
                               else SchoolReports.scoreIndex(headers)
                val gpaIdx = if (exam) colIndex(headers, "地点", "教室", "考场")
                             else colIndex(headers, "绩点", "学分绩")
                val termIdx = if (exam) colIndex(headers, "座位", "形式")
                              else colIndex(headers, "学期", "学年")

                Column {
                    rows.forEachIndexed { i, row ->
                        if (i == 0) Spacer(Modifier.height(CdsSpace.xs))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CdsRadius.xl))
                                .background(CardWhite).cdsTopHighlight()
                                .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    row.getOrNull(nameIdx)?.ifBlank { "—" } ?: row.firstOrNull().orEmpty(),
                                    fontSize = CdsType.body,
                                    color = InkDark,
                                    fontWeight = FontWeight.Medium,
                                )
                                val sub = listOfNotNull(
                                    row.getOrNull(creditIdx)?.takeIf { it.isNotBlank() }
                                        ?.let { "$it 学分" },
                                    row.getOrNull(termIdx)?.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Spacer(Modifier.height(CdsSpace.xs))
                                    Text(sub, fontSize = CdsType.caption, color = InkGray)
                                }
                            }
                            val score = row.getOrNull(scoreIdx).orEmpty()
                            if (score.isNotBlank()) {
                                Text(
                                    score,
                                    fontSize = CdsType.titleLg,
                                    fontWeight = FontWeight.Bold,
                                    color = scoreColor(score),
                                )
                            }
                            val gpa = row.getOrNull(gpaIdx).orEmpty()
                            if (gpa.isNotBlank()) {
                                Text(
                                    gpa,
                                    fontSize = CdsType.caption,
                                    color = InkGray,
                                    modifier = Modifier.padding(start = CdsSpace.sm),
                                )
                            }
                        }
                        if (i != rows.lastIndex) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = CdsSpace.md)
                                    .height(1.dp)
                                    .background(Hairline),
                            )
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }
        }

        }   // 白卡结束

        if (exam) {
            Spacer(Modifier.height(20.dp))
            StickyNoteWall(
                section = StudySection.EXAM,
                notes = notes,
                haptic = haptic,
                title = "考试便签",
                hint = "复习重点、要带的证件、找辅导员问的事…",
            )
        }
    }
}

private fun colIndex(headers: List<String>, vararg keys: String): Int {
    if (headers.isEmpty()) return -1
    val hit = headers.indexOfFirst { h -> keys.any { k -> h.contains(k) } }
    return hit
}

private fun scoreColor(score: String): Color {
    val v = score.toDoubleOrNull() ?: return InkDark
    return when {
        v < 60 -> CdsRole.danger
        v < 75 -> CdsRole.warning
        else -> InkDark
    }
}
