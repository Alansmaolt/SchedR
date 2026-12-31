package com.schedule.rachelding.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aggapp.app.di.AppGraph
import com.aggapp.core.model.Credential
import com.aggapp.core.model.Platform
import com.aggapp.core.model.PlatformLoginState
import com.schedule.rachelding.data.ujing.UJingStore
import com.schedule.rachelding.hellobike.HbStore
import com.schedule.rachelding.hellobike.displayPhone
import com.schedule.rachelding.meal.MealLockerStore
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.ujing.UJingViewModel
import com.schedule.rachelding.ui.xuexitong.XuexitongAccountPage
import com.schedule.rachelding.ui.xuexitong.XuexitongViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/**
 * 「服务」页右上角「我的」与「我的 → 校园服务账户」共用的跳转目标。
 *
 * 只含**非教务**账号：课表 / 成绩走教务系统，入口在「我的 → 教务系统账户」，不在这里。
 */
enum class ServiceAccountTarget { UJING, MEAL_LOCKER, EXPRESS, HELLOBIKE, XUEXITONG }

private enum class StatusTone { Ok, Warn, Off }

/** 破坏性操作（退出登录 / 解绑）先弹确认，别一点就没了。 */
private data class PendingConfirm(val title: String, val text: String, val action: () -> Unit)

/** AppGraph 还没初始化时用空流顶一下，绝不碰 lateinit 的 sessionRepo。 */
private val NoCredentials = MutableStateFlow<Map<Platform, Credential>>(emptyMap())
private val NoLoginStates = MutableStateFlow<Map<Platform, PlatformLoginState>>(emptyMap())

private const val KEY_UJING = "ujing"
private const val KEY_HELLOBIKE = "hellobike"
private const val KEY_LOCKER = "meal_locker"
private const val KEY_XUEXITONG = "xuexitong"
private fun expressKey(p: Platform): String = "express_" + p.name

/**
 * 账号管理页：列出除教务外的所有校园账号，可登录 / 退出 / 切换。
 *
 * 服务页右上角「我的」点开就是这一页。整页自带返回箭头与系统返回（都走 [onClose]），
 * 页面自己可滚动，外层不要再套滚动容器。
 *
 * @param onClose 关掉整页（返回箭头 / 系统返回 / 点面板外都走它）
 * @param onOpenTarget 跳到对应服务栏；传 null 时不显示「去 xx 页」这类跳转
 */
@Composable
fun ServiceAccountsPage(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenTarget: ((ServiceAccountTarget) -> Unit)? = null,
) {
    val xuexitongModel: XuexitongViewModel = viewModel()
    val xuexitong by xuexitongModel.state.collectAsStateWithLifecycle()
    var xuexitongOpen by remember { mutableStateOf(false) }

    SettingsTheme {
        Box(modifier.fillMaxSize()) {
            if (xuexitongOpen) {
                BackHandler { xuexitongOpen = false }
                SettingsPage("学习通账户", onBack = { xuexitongOpen = false }) {
                    XuexitongAccountPage(xuexitong, xuexitongModel)
                }
            } else {
                BackHandler { onClose() }
                SettingsPage("校园服务账户", onBack = onClose) {
                    ServiceAccountsList(
                        onOpenTarget = onOpenTarget,
                        onOpenXuexitong = { xuexitongOpen = true },
                    )
                }
            }
        }
    }
}

/**
 * 账号列表（「我的 → 校园服务账户」二级页与 [ServiceAccountsPage] 共用）。
 *
 * 版式照 youwu「校园服务账户」：白色圆角卡里每行 = 彩色图标 + 粗体标题 + 灰色副标题
 * + 状态胶囊 + 箭头，行间分割线从图标后起；点行展开操作区。
 *
 * @param onOpenTarget 跳到对应服务栏；传 null 时不显示「去 xx 页」这类跳转
 * @param onOpenXuexitong 学习通那一行点进去的回调（「我的」里传 `go(ProfilePage.XUEXITONG)`）；
 *        两个回调都没传时，学习通行点开就在列表下方直接铺开学习通账户页
 */
@Composable
internal fun ServiceAccountsList(
    modifier: Modifier = Modifier,
    onOpenTarget: ((ServiceAccountTarget) -> Unit)? = null,
    onOpenXuexitong: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val appCtx = remember(ctx) { ctx.applicationContext }

    // ── U净：与「服务」页共用同一个 ViewModel 实例（同一个 owner + 默认 key），
    //    这里退出登录，那边的账号卡立刻变未登录，不会出现「存里退了、页面还亮着」。
    val ujingStore = remember(appCtx) { UJingStore(appCtx) }
    val ujingModel: UJingViewModel = viewModel(factory = UJingViewModel.Factory(ujingStore))
    val ujing by ujingModel.state.collectAsStateWithLifecycle()

    val xuexitongModel: XuexitongViewModel = viewModel()
    val xuexitong by xuexitongModel.state.collectAsStateWithLifecycle()

    // ── 哈啰 / 外卖柜：Store 是同步读 SP（非响应式），页面自己维护刷新计数
    val hbStore = remember(appCtx) { HbStore(appCtx) }
    val lockerStore = remember(appCtx) { MealLockerStore(appCtx) }
    var tick by remember { mutableIntStateOf(0) }
    val hbAccounts = remember(tick) { runCatching { hbStore.accounts() }.getOrDefault(emptyList()) }
    val hbCurrent = hbAccounts.firstOrNull()
    // 与哈啰页同一套护栏：有进行中的骑行或待确认（未结清）订单时不让动账号。
    // 读失败按「忙」处理，宁可少给一个按钮，也不要绕过护栏把账号换掉。
    val hbBusy = remember(tick, hbCurrent?.userGuid) {
        val a = hbCurrent ?: return@remember false
        runCatching { hbStore.sessions(a.userGuid).any { !it.dismissible } }.getOrDefault(true)
    }
    val hbRegion = remember(tick) { runCatching { hbStore.region().label }.getOrDefault("") }
    val lockerBound = remember(tick) { runCatching { !lockerStore.token().isNullOrBlank() }.getOrDefault(false) }
    val lockerCount = remember(tick) { runCatching { lockerStore.cabinets().size }.getOrDefault(0) }

    // ── 快递：进程内单例的 StateFlow；AppGraph 没初始化就用空流
    val expressRepo = remember { if (AppGraph.ready) AppGraph.sessionRepo else null }
    val creds by (expressRepo?.credentials ?: NoCredentials).collectAsState()
    val loginStates by (expressRepo?.loginStates ?: NoLoginStates).collectAsState()
    val platforms = remember { Platform.entries.filter { it.enabled } }

    var expanded by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<PendingConfirm?>(null) }
    fun toggle(key: String) { expanded = if (expanded == key) null else key }

    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(CdsSpace.lg),
    ) {
        SettingsSection("校园服务账户") {
            // ── U净 ────────────────────────────────────────────────
            val ujingSubtitle = if (ujing.loggedIn) {
                listOfNotNull(
                    ujing.nick.takeIf { it.isNotBlank() },
                    ujing.college.takeIf { it.isNotBlank() },
                    maskAccount(ujing.mobile).takeIf { it.isNotBlank() },
                    balanceText(ujing.balanceFen),
                ).joinToString(" · ").ifBlank { "已登录" }
            } else {
                "未登录 · 饮水 / 洗浴 / 吹风 / 洗衣"
            }
            ServiceAccountRow(
                icon = CdsIcons.WaterDrop,
                tint = Color(0xFF0891B2),
                title = "U净",
                subtitle = ujingSubtitle,
                status = if (ujing.loggedIn) "已登录" else "未登录",
                tone = if (ujing.loggedIn) StatusTone.Ok else StatusTone.Off,
                expanded = expanded == KEY_UJING,
                onClick = { toggle(KEY_UJING) },
                divider = true,
            )
            if (expanded == KEY_UJING) {
                RowActions {
                    if (ujing.loggedIn) {
                        ActionChip("退出登录", danger = true) {
                            pending = PendingConfirm(
                                "退出 U净 账号？",
                                "退出后需要重新登录；本机保存的余额与设备状态会清空。",
                            ) { ujingModel.logout() }
                        }
                    }
                    onOpenTarget?.let { open ->
                        ActionChip("去 U净 页") { open(ServiceAccountTarget.UJING) }
                    }
                    if (!ujing.loggedIn && onOpenTarget == null) {
                        HintText("登录入口在「服务 → U净」里。")
                    }
                }
            }

            // ── 哈啰单车：只给「切换账号」和「去哈啰页处理」，不提供退出登录 ──────
            val hbSubtitle = when {
                hbCurrent == null -> "未登录 · 扫码骑车 / 骑行卡"
                hbRegion.isNotBlank() -> "${hbCurrent.displayPhone} · $hbRegion"
                else -> hbCurrent.displayPhone
            }
            ServiceAccountRow(
                icon = CdsIcons.DirectionsBike,
                tint = Color(0xFF2563EB),
                title = "哈啰单车",
                subtitle = hbSubtitle,
                status = if (hbCurrent != null) "已登录" else "未登录",
                tone = if (hbCurrent != null) StatusTone.Ok else StatusTone.Off,
                expanded = expanded == KEY_HELLOBIKE,
                onClick = { toggle(KEY_HELLOBIKE) },
                divider = true,
            )
            if (expanded == KEY_HELLOBIKE) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 64.dp, end = CdsSpace.lg, bottom = CdsSpace.md),
                    verticalArrangement = Arrangement.spacedBy(CdsSpace.xs),
                ) {
                    if (hbCurrent != null && hbBusy) {
                        Text(
                            "有进行中的骑行或待确认订单，请先在哈啰页处理。",
                            fontSize = CdsType.bodySm,
                            color = CdsRole.warning,
                        )
                    }
                    if (hbCurrent != null && !hbBusy) {
                        hbAccounts.distinctBy { it.userGuid }.forEach { a ->
                            val current = a.userGuid == hbCurrent.userGuid
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !current) {
                                        runCatching { hbStore.switchAccount(a.userGuid) }
                                        tick++
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    a.displayPhone,
                                    Modifier.weight(1f),
                                    fontSize = CdsType.body,
                                    color = InkDark,
                                )
                                Text(
                                    if (current) "当前" else "切换",
                                    fontSize = CdsType.bodySm,
                                    color = if (current) CdsRole.success else BrandGreen,
                                )
                            }
                        }
                    }
                    if (onOpenTarget != null) {
                        RowActions(modifier = Modifier) {
                            ActionChip(if (hbBusy) "去哈啰页处理" else "去哈啰页") {
                                onOpenTarget(ServiceAccountTarget.HELLOBIKE)
                            }
                        }
                    } else if (hbCurrent == null) {
                        HintText("登录入口在「服务 → 哈啰」里。")
                    }
                }
            }

            // ── 外卖柜：只有微信授权，没有账号名 / 手机号 ────────────────────
            val lockerSubtitle = if (lockerBound) {
                "已绑定微信授权" + if (lockerCount > 0) " · $lockerCount 个外卖柜" else ""
            } else {
                "未绑定 · 扫码取件"
            }
            ServiceAccountRow(
                icon = CdsIcons.TakeoutDining,
                tint = Color(0xFFE11D48),
                title = "外卖柜",
                subtitle = lockerSubtitle,
                status = if (lockerBound) "已绑定" else "未绑定",
                tone = if (lockerBound) StatusTone.Ok else StatusTone.Off,
                expanded = expanded == KEY_LOCKER,
                onClick = { toggle(KEY_LOCKER) },
                divider = true,
            )
            if (expanded == KEY_LOCKER) {
                RowActions {
                    if (lockerBound) {
                        ActionChip("解绑微信授权", danger = true) {
                            pending = PendingConfirm(
                                "解绑外卖柜？",
                                "解绑后取件需要重新微信授权；收藏的柜子列表会保留。",
                            ) {
                                runCatching { lockerStore.clearToken() }
                                tick++
                            }
                        }
                    }
                    onOpenTarget?.let { open ->
                        ActionChip("去外卖柜页") { open(ServiceAccountTarget.MEAL_LOCKER) }
                    }
                    if (!lockerBound && onOpenTarget == null) {
                        HintText("绑定入口在「服务 → 外卖」里。")
                    }
                }
            }

            // ── 学习通：点进去是完整的学习通账户页（登录 / 刷新 / 退出都在里面） ──────
            val xxtOk = xuexitong.loggedIn && !xuexitong.sessionExpired
            val xxtSubtitle = when {
                xuexitong.sessionExpired -> "登录已失效，请重新登录"
                xxtOk -> maskAccount(xuexitong.phone).ifBlank { if (xuexitong.webLogin) "网页登录" else "已登录" }
                else -> "未登录 · 作业、签到与课程公告"
            }
            ServiceAccountRow(
                icon = CdsIcons.MenuBook,
                tint = Color(0xFF7C3AED),
                title = "学习通",
                subtitle = xxtSubtitle,
                status = when {
                    xuexitong.sessionExpired -> "需重新登录"
                    xxtOk -> "已登录"
                    else -> "未登录"
                },
                tone = when {
                    xuexitong.sessionExpired -> StatusTone.Warn
                    xxtOk -> StatusTone.Ok
                    else -> StatusTone.Off
                },
                expanded = expanded == KEY_XUEXITONG,
                onClick = {
                    when {
                        onOpenXuexitong != null -> onOpenXuexitong()
                        onOpenTarget != null -> onOpenTarget(ServiceAccountTarget.XUEXITONG)
                        else -> toggle(KEY_XUEXITONG)
                    }
                },
                divider = false,
            )
        }

        // 学习通账户页：只在没有任何跳转回调时内嵌铺开（正常情况下是跳到二级页）
        if (expanded == KEY_XUEXITONG && onOpenXuexitong == null && onOpenTarget == null) {
            XuexitongAccountPage(xuexitong, xuexitongModel)
        }

        SettingsSection("快递平台") {
            platforms.forEachIndexed { index, p ->
                val cred = creds[p]
                val st = loginStates[p]
                val key = expressKey(p)
                val needRelogin = st?.needRelogin == true
                // 没探测过（st == null）就按「有没有凭据」判，避免刚进来全显示未登录
                val logged = st?.loggedIn ?: (cred != null)
                ServiceAccountRow(
                    icon = CdsIcons.Inventory2,
                    tint = expressTint(p),
                    title = p.label,
                    subtitle = when {
                        needRelogin -> "登录已失效，请重新登录"
                        logged -> "已登录 · 身份码与待取快递"
                        else -> "未登录"
                    },
                    status = when {
                        needRelogin -> "需重新登录"
                        logged -> "已登录"
                        else -> "未登录"
                    },
                    tone = when {
                        needRelogin -> StatusTone.Warn
                        logged -> StatusTone.Ok
                        else -> StatusTone.Off
                    },
                    expanded = expanded == key,
                    onClick = { toggle(key) },
                    divider = index < platforms.lastIndex,
                )
                if (expanded == key) {
                    RowActions {
                        if (cred != null) {
                            ActionChip("退出登录", danger = true) {
                                pending = PendingConfirm(
                                    "退出 ${p.label}？",
                                    "退出后需要重新登录才能查看身份码与待取快递。",
                                ) { runCatching { expressRepo?.clear(p) } }
                            }
                        }
                        onOpenTarget?.let { open ->
                            ActionChip("去快递页") { open(ServiceAccountTarget.EXPRESS) }
                        }
                        if (cred == null && onOpenTarget == null) {
                            HintText("登录入口在「服务 → 快递」里。")
                        }
                    }
                }
            }
            if (expressRepo != null) {
                RowActions {
                    ActionChip("刷新登录状态") {
                        runCatching { expressRepo.verifyAll(AppGraph.registry.adapters, force = true) }
                    }
                }
            }
        }

        SettingsHint("教务系统账户不在这里：课表与成绩用教务账号登录，在「我的 → 教务系统账户」里管理。")
        SettingsHint("各服务账号的凭据只保存在本机；退出其中一个不会影响其它账号。")
    }

    pending?.let { p ->
        AppAlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(p.title) },
            text = { Text(p.text) },
            confirmButton = {
                CdsDialogButton(
                    text = "确认",
                    variant = CdsButtonVariant.Danger,
                    onClick = {
                        pending = null
                        p.action()
                    },
                )
            },
            dismissButton = { CdsDialogButton(text = "取消", onClick = { pending = null }) },
        )
    }
}

/** 一行账号：彩色图标 + 粗体标题 + 灰色副标题 + 状态胶囊 + 箭头（点开是操作区）。 */
@Composable
private fun ServiceAccountRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    status: String,
    tone: StatusTone,
    expanded: Boolean,
    onClick: () -> Unit,
    divider: Boolean,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 68.dp)
            .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CdsSpace.md),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = CdsType.titleLg,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                fontSize = CdsType.body,
                color = InkGray,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        StatusPill(status, tone)
        Icon(
            if (expanded) CdsIcons.ExpandMore else CdsIcons.AutoMirroredKeyboardArrowRight,
            null,
            tint = InkGray,
            modifier = Modifier.size(18.dp),
        )
    }
    if (divider) HorizontalDivider(Modifier.padding(start = 64.dp), thickness = 0.5.dp, color = Hairline)
}

/** 状态胶囊：已登录浅蓝底蓝字（youwu 口径），需重新登录走警示色，未登录灰。 */
@Composable
private fun StatusPill(text: String, tone: StatusTone) {
    val fg = when (tone) {
        StatusTone.Ok -> CdsRole.info
        StatusTone.Warn -> CdsRole.warning
        StatusTone.Off -> InkGray
    }
    Text(
        text,
        fontSize = CdsType.caption,
        color = fg,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(CdsRadius.pill))
            .background(fg.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** 行内操作区：默认缩进到图标后面，和上面的分割线对齐。 */
@Composable
private fun RowActions(
    modifier: Modifier = Modifier.padding(start = 64.dp, end = CdsSpace.lg, bottom = CdsSpace.md),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun ActionChip(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val fg = if (danger) CdsRole.danger else BrandGreen
    Box(
        Modifier
            .clip(RoundedCornerShape(CdsRadius.pill))
            .background(fg.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, fontSize = CdsType.body, color = fg, maxLines = 1)
    }
}

@Composable
private fun HintText(text: String) {
    Text(text, fontSize = CdsType.bodySm, color = InkGray)
}

/** 余额（分）；-1 表示未知 / 没拉过，不显示。 */
private fun balanceText(fen: Long): String? =
    if (fen >= 0) "余额 ¥" + String.format(Locale.US, "%.2f", fen / 100.0) else null

private fun expressTint(p: Platform): Color = when (p) {
    Platform.PDD -> Color(0xFFDC2626)
    Platform.TAOBAO -> Color(0xFFEA580C)
    Platform.JD -> Color(0xFF991B1B)
    Platform.SF -> Color(0xFF374151)
    Platform.RYLL -> Color(0xFF0F766E)
}
