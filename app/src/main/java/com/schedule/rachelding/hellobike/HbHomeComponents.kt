package com.schedule.rachelding.hellobike

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.AccentAmber
import com.schedule.rachelding.ui.theme.AccentOnColor
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val HbAccount.displayPhone: String
    get() = if (phone.length >= 8) "${phone.take(3)}****${phone.takeLast(4)}" else "哈啰账号"

@Composable
internal fun HbHomeHeader(
    account: HbAccount?, location: String, canManage: Boolean,
    onManage: () -> Unit,
    /** 嵌在服务页里时大标题由服务页承担 */
    showTitle: Boolean = true,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (showTitle) {
                Text("哈啰", Modifier.weight(1f), fontSize = 28.sp, color = CdsText.primary, fontWeight = FontWeight.Bold)
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (account != null) {
                Row(Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = canManage, onClick = onManage,
                    onClickLabel = "管理哈啰账号").heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(account.displayPhone, fontSize = CdsType.bodySm, color = CdsText.secondary)
                    Icon(CdsIcons.ExpandMore, null, Modifier.size(18.dp), tint = CdsText.secondary)
                }
            }
        }
        if (account != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(CdsIcons.LocationOn, null, Modifier.size(16.dp), tint = CdsText.secondary)
                Text(location.ifBlank { "使用车辆时定位所在地区" }, color = CdsText.secondary,
                    fontSize = CdsType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun HbHomeHero(loggedIn: Boolean, busy: Boolean, scan: () -> Unit, manual: () -> Unit) {
    val top = if (IsDark) Color(0xFF192F49) else Color(0xFFE0EFFF)
    val short = LocalConfiguration.current.screenHeightDp < 680
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
        .background(Brush.verticalGradient(listOf(top, CdsSurface.s2)))) {
        Text(if (loggedIn) "准备出发" else "校园骑行", Modifier.padding(start = 20.dp, top = 18.dp),
            color = CdsText.primary, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text(if (loggedIn) "扫描车身二维码，确认计费规则后开锁" else "登录哈啰账号，扫码使用校园单车",
            Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = CdsText.secondary, fontSize = CdsType.bodySm)
        HbBikeScene(HbScene.Idle, Modifier.fillMaxWidth().height(if (short || !loggedIn) 120.dp else 160.dp))
        if (loggedIn) {
            CdsButton("扫码用车", scan, Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(),
                size = CdsButtonSize.LG, enabled = !busy, icon = CdsIcons.QrCodeScanner)
            CdsButton("手动输入车号", manual, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                variant = CdsButtonVariant.Ghost, enabled = !busy)
        }
    }
}

@Composable
internal fun HbHomeMessage(message: String, failure: Boolean) {
    if (message.isBlank()) return
    val color = if (failure) CdsRole.danger else CdsText.secondary
    Text(message, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
        .background(color.copy(alpha = .07f), RoundedCornerShape(14.dp)).padding(12.dp),
        color = color, fontSize = CdsType.bodySm)
}

@Composable
internal fun HbHomeWallet(cards: List<HbUserCard>?, enabled: Boolean, onOpen: () -> Unit) {
    val pass = cards?.firstOrNull { it.status == 0 }
    CdsCard(Modifier.fillMaxWidth(), padding = 14.dp, onClick = if (enabled) onOpen else null) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(CdsIcons.AccountBalanceWallet, null, Modifier.size(24.dp), tint = CdsText.primary)
            Column(Modifier.weight(1f)) {
                Text("我的骑行卡", color = CdsText.primary, fontWeight = FontWeight.SemiBold, fontSize = CdsType.body)
                Text(if (cards?.isEmpty() == true) "暂无骑行卡 · 查看校园套餐" else "学生认证 · 校园套餐 · 全部卡片",
                    fontSize = CdsType.caption, color = CdsText.secondary)
            }
            Icon(CdsIcons.ChevronRight, "进入骑行卡中心", tint = CdsText.secondary)
        }
        if (pass != null) {
            Spacer(Modifier.height(8.dp))
            HbWalletPass(pass)
        }
    }
}

/**
 * 账号卡正下方的骑行卡（嵌在服务页时用）。
 *
 * 与 [HbHomeWallet] 的区别：那张是「入口条 + 折叠在里面的卡」，要点进去才看得到权益；
 * 这里直接把卡面摊开 —— 剩余次数 / 剩余有效期 / 到期时间 / 状态 / 说明全摆在账号下面。
 * 多张卡左右滑动，生效中的排第一；整张卡点一下进骑行卡中心。
 *
 * 只画服务端真给出来的字段：拿不到的那一项就不画，不按卡名去猜。
 */
@Composable
internal fun HbHomeRideCard(
    cards: List<HbUserCard>?,
    enabled: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    /** 嵌在服务页里：压成一条 64dp 的紧凑卡，只留卡名 / 次数 / 有效期 / 状态，扫码区才不会被挤出去 */
    compact: Boolean = false,
) {
    // 稳定排序：生效中的排前面，其余保持服务端原顺序
    val sorted = remember(cards) { cards.orEmpty().sortedBy { if (it.status == 0) 0 else 1 } }
    if (compact) {
        RideCompactCard(sorted.firstOrNull(), sorted.size, enabled, onOpen, modifier)
        return
    }
    if (sorted.isEmpty()) {
        CdsCard(modifier.fillMaxWidth(), padding = 14.dp, onClick = if (enabled) onOpen else null) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(CdsIcons.AccountBalanceWallet, null, Modifier.size(24.dp), tint = CdsText.primary)
                Column(Modifier.weight(1f)) {
                    Text("我的骑行卡", color = CdsText.primary, fontWeight = FontWeight.SemiBold, fontSize = CdsType.body)
                    Text(
                        if (cards == null) "学生认证 · 校园套餐 · 全部卡片" else "暂无骑行卡 · 点击查看校园套餐",
                        fontSize = CdsType.caption, color = CdsText.secondary,
                    )
                }
                Icon(CdsIcons.ChevronRight, "进入骑行卡中心", tint = CdsText.secondary)
            }
        }
        return
    }
    // 卡数变了就重建 pager 状态，免得 currentPage 落在新列表之外
    key(sorted.size) {
        val pager = rememberPagerState(initialPage = 0) { sorted.size }
        HorizontalPager(
            state = pager,
            modifier = modifier.fillMaxWidth(),
            pageSpacing = 10.dp,
        ) { page ->
            RidePassCard(
                card = sorted[page],
                index = page,
                total = sorted.size,
                enabled = enabled,
                onOpen = onOpen,
            )
        }
    }
}

/** 嵌入服务页用的紧凑骑行卡：高度约 64dp，一屏就能看见下面的扫码按钮 */
@Composable
private fun RideCompactCard(
    card: HbUserCard?,
    total: Int,
    enabled: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 骑行卡卡面统一跟主题强调色（不再用哈啰的蓝/紫）
    val colors = when {
        card == null || card.status == 50 || card.status == 60 || card.status == 70 ->
            listOf(AccentAmber.copy(alpha = 0.62f), AccentAmber.copy(alpha = 0.50f))
        else -> listOf(AccentAmber, AccentAmber.copy(alpha = 0.82f))
    }
    val onCard = AccentOnColor
    val left = card?.remainTimes?.takeIf { it >= 0 }
    val totalTimes = card?.totalTimes?.takeIf { it > 0 }
    val days = card?.remainDay?.takeIf { it >= 0 }
    val expireText = remember(card?.expireSecond) {
        card?.expireSecond?.takeIf { it > 0 }?.let {
            SimpleDateFormat("yyyy.MM.dd", Locale.CHINA).format(Date(it * 1000L))
        }
    }
    val detail = if (card == null) {
        "暂无骑行卡 · 点击查看校园套餐"
    } else {
        buildList<String> {
            if (left != null) add("剩余 ${left}" + (totalTimes?.let { " / $it" } ?: "") + " 次")
            if (days != null) add("剩余 $days 天")
            if (expireText != null) add("$expireText 到期")
            if (isEmpty() && card.desc.isNotBlank()) add(card.desc)
        }.joinToString(" · ").ifBlank { card.desc.ifBlank { "点击查看骑行卡" } }
    }
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(colors))
            .clickable(enabled = enabled, onClickLabel = "打开骑行卡中心", onClick = onOpen),
    ) {
        Canvas(Modifier.matchParentSize()) {
            for (i in 0..4) {
                drawCircle(
                    AccentOnColor.copy(alpha = .07f),
                    size.height * (.30f + .08f * i),
                    Offset(size.width * .96f, size.height * .92f),
                    style = Stroke(1.dp.toPx()),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
                    .background(AccentOnColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(CdsIcons.DirectionsBike, null, Modifier.size(20.dp), tint = onCard)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        card?.name?.ifBlank { "骑行卡" } ?: "我的骑行卡",
                        color = onCard,
                        fontSize = CdsType.body,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (card != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            card.statusLabel,
                            color = onCard,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .background(onCard.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    if (total > 1) {
                        Spacer(Modifier.width(6.dp))
                        Text("1 / $total", color = onCard.copy(alpha = .78f), fontSize = 10.sp)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    detail,
                    color = onCard.copy(alpha = .82f),
                    fontSize = CdsType.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(CdsIcons.ChevronRight, "进入骑行卡中心", tint = onCard.copy(alpha = .8f), modifier = Modifier.size(18.dp))
        }
    }
}

/** 单张骑行卡卡面：与骑行卡中心同一套深色渐变语言，收紧到 150~180dp，好让下面的扫码/订单区不被挤没 */
@Composable
private fun RidePassCard(
    card: HbUserCard,
    index: Int,
    total: Int,
    enabled: Boolean,
    onOpen: () -> Unit,
) {
    // 卡面统一跟主题强调色（不再用哈啰的蓝/紫）
    val colors = when {
        card.status == 50 || card.status == 60 || card.status == 70 ->
            listOf(AccentAmber.copy(alpha = 0.62f), AccentAmber.copy(alpha = 0.50f))
        else -> listOf(AccentAmber, AccentAmber.copy(alpha = 0.82f))
    }
    val onCard = AccentOnColor
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(colors))
            .clickable(enabled = enabled, onClickLabel = "打开骑行卡中心", onClick = onOpen),
    ) {
        Canvas(Modifier.matchParentSize()) {
            for (i in 0..5) {
                drawCircle(
                    AccentOnColor.copy(alpha = .08f),
                    size.width * (.22f + .041f * i),
                    Offset(size.width * .94f, size.height * .93f),
                    style = Stroke(1.dp.toPx()),
                )
            }
        }
        Icon(
            CdsIcons.DirectionsBike, null,
            Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 2.dp).size(92.dp),
            tint = AccentOnColor.copy(alpha = .08f),
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            // 业务类型 + 状态
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (card.businessType == 2) "哈啰 / 助力车" else "哈啰 / 单车") +
                        if (card.renewable) " · 可续费" else "",
                    Modifier.weight(1f),
                    color = onCard.copy(alpha = .82f),
                    fontSize = CdsType.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    card.statusLabel,
                    Modifier
                        .background(onCard.copy(alpha = .14f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    color = onCard,
                    fontSize = CdsType.caption,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                card.name.ifBlank { "骑行卡" },
                color = onCard,
                fontSize = CdsType.titleLg,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))

            val left = card.remainTimes?.takeIf { it >= 0 }
            val totalTimes = card.totalTimes?.takeIf { it > 0 }
            val days = card.remainDay?.takeIf { it >= 0 }
            val expire = card.expireSecond?.takeIf { it > 0 }
            val expireText = remember(expire) {
                expire?.let { SimpleDateFormat("yyyy.MM.dd", Locale.CHINA).format(Date(it * 1000L)) }
            }
            if (left != null || days != null || expireText != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (left != null) {
                        RideFigure(
                            left.toString() + (totalTimes?.let { " / $it" } ?: ""),
                            "剩余次数",
                            Modifier.weight(1f),
                        )
                    }
                    if (days != null) RideFigure("$days 天", "剩余有效期", Modifier.weight(1f))
                    // 日期比两个数字长，给它宽一点
                    if (expireText != null) RideFigure(expireText, "到期时间", Modifier.weight(1.3f))
                }
                if (left != null && totalTimes != null && left <= totalTimes) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(3.dp))
                            .background(onCard.copy(alpha = .18f)),
                    ) {
                        Box(
                            Modifier.fillMaxHeight().fillMaxWidth(left.toFloat() / totalTimes)
                                .background(Color(0xFFA8E9FF)),
                        )
                    }
                }
            }
            if (card.desc.isNotBlank() || total > 1) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text(
                        card.desc,
                        Modifier.weight(1f),
                        color = onCard.copy(alpha = .82f),
                        fontSize = CdsType.caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (total > 1) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${index + 1} / $total",
                            color = onCard.copy(alpha = .82f),
                            fontSize = CdsType.caption,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RideFigure(value: String, caption: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            value,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(caption, color = Color.White.copy(alpha = .82f), fontSize = CdsType.caption)
    }
}

@Composable
internal fun HbHomeOrders(
    history: List<HbSession>, enabled: Boolean, showRecent: Boolean,
    onSelect: (HbSession) -> Unit,
) {
    val (pending, recent) = history.partition { !it.dismissible }
    if (pending.isNotEmpty()) OrderGroup("待处理订单", pending, enabled, onSelect)
    if (showRecent && recent.isNotEmpty()) OrderGroup("最近骑行", recent, enabled, onSelect)
}

@Composable
private fun OrderGroup(title: String, orders: List<HbSession>, enabled: Boolean, onSelect: (HbSession) -> Unit) {
    var expanded by remember(title) { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("MM-dd  HH:mm", Locale.CHINA) }
    CdsCard(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("$title · ${orders.size}", Modifier.weight(1f), color = CdsText.primary,
                fontSize = CdsType.body, fontWeight = FontWeight.SemiBold)
            if (orders.size > 2) CdsButton(if (expanded) "收起" else "全部", { expanded = !expanded },
                variant = CdsButtonVariant.Ghost, size = CdsButtonSize.SM)
        }
        for (s in if (expanded) orders else orders.take(2)) {
            val label = when (s.settlement) {
                SETTLE_PENDING -> "待支付"
                SETTLE_PAYING -> "支付待确认"
                SETTLE_PAID -> "已支付"
                SETTLE_CLOSED -> "已关闭"
                else -> "费用待确认"
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .clickable(enabled = enabled, onClickLabel = "查看订单") { onSelect(s) }
                .heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(if (s.bikeNo.isNotBlank()) "车辆 ${s.bikeNo}" else "订单 ${s.rideGuid.takeLast(8)}",
                        color = CdsText.primary, fontSize = CdsType.bodySm)
                    if (s.endedAtWall > 0) Text(fmt.format(Date(s.endedAtWall)), fontSize = CdsType.caption, color = CdsText.secondary)
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (s.amount.isNotBlank()) Text("¥${s.amount}", color = CdsText.primary, fontSize = CdsType.body)
                    Text(label, fontSize = CdsType.caption, color = when (s.settlement) {
                        SETTLE_PAID -> CdsRole.success
                        SETTLE_CLOSED -> CdsText.secondary
                        else -> CdsRole.warning
                    })
                }
                Icon(CdsIcons.ChevronRight, null, Modifier.size(16.dp), tint = CdsText.secondary)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HbHomeSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CdsSurface.s2, contentColor = CdsText.primary) {
        SyncSystemBarIcons()
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), color = CdsText.primary, fontWeight = FontWeight.Bold, fontSize = CdsType.titleLg)
                IconButton(onClick = onDismiss) { Icon(CdsIcons.Close, "关闭", tint = CdsText.primary) }
            }
            content()
        }
    }
}

@Composable
internal fun HbHomeVehicleSheet(value: String, busy: Boolean, onChange: (String) -> Unit, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    HbHomeSheet("输入车号", onDismiss) {
        val focus = remember { FocusRequester() }
        Text("请输入车身上的 10 位数字编号", fontSize = CdsType.bodySm, color = CdsText.secondary)
        CdsField(value, { onChange(it.filter { c -> c in '0'..'9' }.take(10)) }, "10 位车号",
            Modifier.fillMaxWidth().focusRequester(focus), enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        LaunchedEffect(Unit) { focus.requestFocus() }
        CdsButton("确认车号", onConfirm, Modifier.fillMaxWidth(), size = CdsButtonSize.LG,
            enabled = !busy && value.length == 10 && value.all { it in '0'..'9' })
    }
}

@Composable
internal fun HbHomeAccountSheet(
    current: HbAccount, accounts: List<HbAccount>, busy: Boolean, logoutBlocked: Boolean,
    onSwitch: (String) -> Unit, onLogout: () -> Unit, onDismiss: () -> Unit,
) {
    var confirm by remember(current.userGuid) { mutableStateOf(false) }
    HbHomeSheet(if (confirm) "退出当前账号？" else "账号管理", onDismiss) {
        if (confirm) {
            Text("退出 ${current.displayPhone} 后需重新登录。待核对的行程和支付记录会保留在本机。", color = CdsText.secondary, fontSize = CdsType.body)
            CdsButton("确认退出", onLogout, Modifier.fillMaxWidth(), enabled = !busy && !logoutBlocked, variant = CdsButtonVariant.Danger)
            CdsButton("取消", { confirm = false }, Modifier.fillMaxWidth(), variant = CdsButtonVariant.Ghost)
        } else {
            for (a in (listOf(current) + accounts).distinctBy { it.userGuid }) {
                val selected = a.userGuid == current.userGuid
                Row(Modifier.fillMaxWidth().clickable(enabled = !selected && !busy) { onSwitch(a.userGuid) }
                    .heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.displayPhone, Modifier.weight(1f), fontSize = CdsType.body, color = CdsText.primary)
                    if (selected) Text("当前", fontSize = CdsType.bodySm, color = CdsRole.success)
                }
            }
            if (logoutBlocked) Text("有进行中的骑行或待确认订单，请处理后再退出。", color = CdsRole.warning, fontSize = CdsType.bodySm)
            CdsButton("退出当前账号", { confirm = true }, Modifier.fillMaxWidth(),
                enabled = !busy && !logoutBlocked, variant = CdsButtonVariant.Outline)
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun HbHomePreview() {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HbHomeHero(true, false, {}, {})
        HbHomeWallet(null, true) {}
    }
}
