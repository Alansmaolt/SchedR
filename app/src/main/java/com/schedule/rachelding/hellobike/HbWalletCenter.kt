package com.schedule.rachelding.hellobike

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.rachelding.ui.theme.cds.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 仅展示服务端返回的权益；不要根据卡名推断能否抵扣当前行程。 */
@Composable
internal fun HbWalletPass(card: HbUserCard) {
    val colors = when {
        card.status == 50 || card.status == 60 || card.status == 70 -> listOf(Color(0xFF414956), Color(0xFF56677B))
        card.status != 0 -> listOf(Color(0xFF314965), Color(0xFF4F6C88))
        card.businessType == 2 -> listOf(Color(0xFF262F72), Color(0xFF4B50B2))
        else -> listOf(Color(0xFF123764), Color(0xFF1467AC))
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(colors))) {
        Canvas(Modifier.matchParentSize()) {
            for (i in 0..5) {
                drawCircle(Color.White.copy(alpha = .08f), size.width * (.22f + .041f * i),
                    Offset(size.width * .94f, size.height * .93f), style = Stroke(1.dp.toPx()))
            }
        }
        Icon(CdsIcons.DirectionsBike, null, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp).size(110.dp),
            tint = Color.White.copy(alpha = .09f))
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (card.businessType == 2) "哈啰  /  助力车" else "哈啰  /  单车",
                    Modifier.weight(1f), color = Color.White, fontSize = 13.sp)
                Text(card.statusLabel, Modifier.background(Color.White.copy(alpha = .13f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White, fontSize = 12.sp)
            }
            Text(card.name.ifBlank { "骑行卡" }, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            val left = card.remainTimes?.takeIf { it >= 0 }
            val total = card.totalTimes?.takeIf { it > 0 }
            val days = card.remainDay?.takeIf { it >= 0 }
            if (left != null || days != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (left != null) PassFigure(left.toString() + (total?.let { " / $it" } ?: ""), "剩余次数")
                    if (days != null) PassFigure("$days 天", "剩余有效期")
                }
            }
            if (left != null && total != null && left <= total) {
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = .18f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(left.toFloat() / total).background(Color(0xFFA8E9FF)))
                }
            }
            card.expireSecond?.takeIf { it > 0 }?.let { sec ->
                val date = remember(sec) { SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.CHINA).format(Date(sec * 1000L)) }
                Text("$date 到期", color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun RowScope.PassFigure(value: String, caption: String) {
    Column(Modifier.weight(1f)) {
        Text(value, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 24.sp)
        Text(caption, color = Color.White.copy(alpha = .9f), fontSize = 12.sp)
    }
}

@Composable
private fun WalletTabs(values: List<String>, current: String, enabled: Boolean, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (label in values) {
            val active = label == current
            val bg by animateColorAsState(if (active) CdsFill.brand.copy(alpha = .14f) else Color.Transparent,
                label = "wallet-tab")
            Box(Modifier.clip(RoundedCornerShape(14.dp)).background(bg)
                .selectable(active, enabled = enabled, role = Role.Tab, onClick = { onSelect(label) })
                .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                Text(label, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    color = if (active) CdsText.primary else CdsText.secondary, fontSize = CdsType.body)
            }
        }
    }
}

@Composable
private fun ProductTile(p: HbProduct, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val bg by animateColorAsState(if (selected) CdsFill.brand.copy(alpha = .10f) else CdsSurface.s2,
        label = "wallet-product")
    Column(modifier.clip(shape).background(bg)
        .border(if (selected) 1.5.dp else .5.dp, if (selected) CdsFill.brand else CdsBorder.hairline, shape)
        .selectable(selected, enabled = enabled && p.purchasable, role = Role.RadioButton, onClick = onClick)
        .padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.name.ifBlank { "骑行卡" }, Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                color = CdsText.primary, fontSize = CdsType.body)
            if (selected) Icon(CdsIcons.CheckCircle, null, Modifier.size(20.dp), tint = CdsFill.brand)
        }
        Text("¥${p.price}", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
        if (p.signingRequired) Text("需签约自动续费", color = CdsRole.warning, fontSize = CdsType.bodySm)
        if (!p.purchasable) Text(p.unavailableReason ?: "当前不可购买", color = CdsText.secondary, fontSize = CdsType.bodySm)
        else if (p.desc.isNotBlank()) Text(p.desc, color = CdsText.secondary, fontSize = CdsType.bodySm,
            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** 与支付面板互斥挂载，不在旧 Dialog 上叠第二个 Dialog。 */
@Composable
internal fun HbWalletCenter(
    cards: List<HbUserCard>, audit: HbStudentAudit?, campusTitle: String, campus: List<HbProduct>,
    ordinary: List<HbProduct>, loading: Boolean, busy: Boolean, bought: String, status: String, error: String,
    more: Boolean, onMore: () -> Unit, onRefresh: () -> Unit, onBuy: (HbProduct) -> Unit,
    resumePayment: (() -> Unit)?, onDismiss: () -> Unit,
) {
    val enabled = !busy && !loading
    val scroll = rememberScrollState()
    val config = LocalConfiguration.current
    val singleColumn = config.screenWidthDp < 350 || config.fontScale >= 1.25f
    var ordinaryTab by remember(campus, ordinary) { mutableStateOf(campus.isEmpty() && ordinary.isNotEmpty()) }
    val groups = remember(ordinaryTab, campusTitle, campus, ordinary) {
        (if (ordinaryTab) ordinary else campus).groupBy { p -> p.section.ifBlank { if (p.campus) campusTitle else "单车" } }
    }
    var section by remember(ordinaryTab, groups) { mutableStateOf(groups.keys.firstOrNull().orEmpty()) }
    val products = groups[section].orEmpty()
    var choice by remember(ordinaryTab, section, products, loading) { mutableStateOf<HbProduct?>(null) }
    val picked = choice
    LaunchedEffect(picked?.key) { if (picked != null) scroll.animateScrollTo(scroll.maxValue) }
    LaunchedEffect(bought) { if (bought.isNotBlank()) scroll.scrollTo(0) }
    Dialog(onDismissRequest = { if (!busy) onDismiss() }, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false,
    )) {
        com.schedule.rachelding.ui.common.DialogWindowMotion()
        Column(Modifier.fillMaxSize().background(CdsSurface.s0).safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 700.dp).fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss, enabled = !busy) { Icon(CdsIcons.AutoMirroredArrowBack, "返回", tint = CdsText.primary) }
                Text("骑行卡中心", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = CdsText.primary)
                IconButton(onClick = onRefresh, enabled = enabled) { Icon(CdsIcons.Refresh, "刷新", tint = CdsText.secondary) }
            }
            Column(Modifier.weight(1f).widthIn(max = 700.dp).fillMaxWidth().verticalScroll(scroll).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (loading) Text("正在更新骑行卡…", color = CdsText.secondary)
                if (bought.isNotBlank()) Text("已购买：$bought", color = CdsRole.success)
                if (resumePayment != null) CdsButton("查询上次支付结果", resumePayment, Modifier.fillMaxWidth(), enabled = enabled)
                if (cards.isNotEmpty()) {
                    val pager = rememberPagerState { cards.size }
                    HorizontalPager(state = pager, pageSpacing = 12.dp, modifier = Modifier.fillMaxWidth()) { i -> HbWalletPass(cards[i]) }
                    val index = pager.currentPage.coerceIn(cards.indices)
                    val shown = cards[index]
                    if (cards.size > 1) Text("${index + 1} / ${cards.size}   左右滑动查看其他卡",
                        fontSize = CdsType.caption, color = CdsText.secondary, modifier = Modifier.align(Alignment.CenterHorizontally))
                    if (shown.desc.isNotBlank()) Text(shown.desc, fontSize = CdsType.bodySm, color = CdsText.secondary)
                    if (shown.renewable && shown.businessType == 1 && ordinary.any { it.section.isBlank() || it.section == "单车" }) {
                        CdsButton("续费 · 选择普通单车卡", {
                            ordinaryTab = true
                            choice = null
                            section = ordinary.firstOrNull { it.section.isBlank() || it.section == "单车" }?.section.orEmpty().ifBlank { "单车" }
                        }, variant = CdsButtonVariant.Secondary, enabled = enabled)
                    }
                } else if (!loading) Text(if (error.isBlank()) "暂无骑行卡" else "暂无可展示的骑行卡", color = CdsText.secondary)
                if (more) CdsButton("加载更多骑行卡", onMore, Modifier.fillMaxWidth(), enabled = enabled, variant = CdsButtonVariant.Outline)
                CdsCard(Modifier.fillMaxWidth(), padding = 16.dp) {
                    Text("学生认证", color = CdsText.secondary, fontSize = CdsType.caption)
                    Text(audit?.label ?: if (loading) "正在查询…" else "暂无认证信息", color = CdsText.primary, fontWeight = FontWeight.SemiBold)
                }
                if (!loading && (campus.isNotEmpty() || ordinary.isNotEmpty())) {
                    Text("购买骑行卡", fontSize = CdsType.titleLg, fontWeight = FontWeight.Bold, color = CdsText.primary)
                    if (campus.isNotEmpty() && ordinary.isNotEmpty()) {
                        WalletTabs(listOf("校园专享", "普通骑行卡"), if (ordinaryTab) "普通骑行卡" else "校园专享", enabled) {
                            ordinaryTab = it == "普通骑行卡"
                        }
                    }
                    if (!ordinaryTab && campusTitle.isNotBlank() && campusTitle != section) Text(campusTitle, color = CdsText.secondary, fontSize = CdsType.bodySm)
                    if (groups.size > 1) WalletTabs(groups.keys.toList(), section, enabled) { section = it }
                    else if (section.isNotBlank()) Text(section, color = CdsText.secondary, fontSize = CdsType.bodySm)
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (pair in products.chunked(if (singleColumn) 1 else 2)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { p -> ProductTile(p, p == picked, enabled, Modifier.weight(1f)) { choice = p } }
                                if (!singleColumn && pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    if (picked != null) {
                        CdsCard(Modifier.fillMaxWidth(), padding = 16.dp) {
                            Text(picked.name.ifBlank { "套餐详情" }, color = CdsText.primary, fontWeight = FontWeight.SemiBold)
                            if (picked.desc.isNotBlank()) Text(picked.desc, color = CdsText.secondary, fontSize = CdsType.bodySm)
                            if (picked.signingRequired) Text("本套餐需签约自动续费，支付前请核对扣款规则。", color = CdsRole.warning)
                        }
                    }
                } else if (!loading) Text("暂无可展示的套餐", color = CdsText.secondary)
                if (status.isNotBlank()) Text(status, color = CdsText.secondary)
                if (error.isNotBlank()) Text(error, color = CdsRole.danger)
            }
            if (picked != null && !loading) {
                Box(Modifier.fillMaxWidth().background(CdsSurface.s2).padding(horizontal = 18.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center) {
                    CdsButton("确认购买  ¥${picked.price}", { onBuy(picked) }, Modifier.widthIn(max = 664.dp).fillMaxWidth(),
                        enabled = enabled && picked.purchasable && resumePayment == null, loading = busy, size = CdsButtonSize.LG)
                }
            }
        }
    }
}

@Preview(widthDp = 360, showBackground = true)
@Composable
private fun WalletPreview() {
    HbWalletPass(HbUserCard("demo", 2, "助力车 30 天 10 次卡", 29, 0, null, "", false, 9, 10))
}
