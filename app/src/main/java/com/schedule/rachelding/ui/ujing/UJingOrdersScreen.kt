package com.schedule.rachelding.ui.ujing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.Shower
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.navigation.LocalPredictiveBack

/**
 * U净 订单页。
 *
 * 四个业务共用一套列表，顶部用四栏切换。
 * 时间统一在 [UJingTime] 里从 UTC 转本地时区 —— 服务端返回的是带 Z 的 UTC，
 * 直接截字符串会差 8 小时（这是之前显示 11:01 实际应为 19:01 的原因）。
 */
@Composable
internal fun UJingOrdersScreen(s: UJingUiState, model: UJingViewModel) {
    // 订单页是 U净 内部的一层，不是独立 Activity。
    // 不拦返回键的话，侧滑会被系统当成退出 Activity 直接回桌面；
    // 这里拦下来退回业务页（订单页从哪个业务打开就回哪个业务）。
    val predictive = LocalPredictiveBack.current
    androidx.activity.compose.BackHandler(enabled = !predictive) { model.closeOrders() }
    androidx.activity.compose.PredictiveBackHandler(enabled = predictive) { events ->
        try {
            events.collect { /* 跟随手势进度，无需额外渲染 */ }
            model.closeOrders()
        } catch (_: kotlinx.coroutines.CancellationException) {
            // 手势取消，什么都不做
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding(),
    ) {
        // ── 标题行
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { model.closeOrders() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "返回",
                    tint = InkDark,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            Text("我的订单", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = InkDark)
            Spacer(Modifier.weight(1f))
            Text(
                when (s.ordersTab) {
                    UJingTab.Water -> "饮水"
                    UJingTab.Shower -> "洗浴"
                    UJingTab.Dryer -> "吹风"
                    UJingTab.Washer -> "洗衣"
                } + "记录",
                fontSize = 11.sp,
                color = InkGray,
            )
        }

        // ── 四栏切换
        UJingOrderTabs(s.ordersTab, model::switchOrdersTab)

        // ── 列表
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                s.ordersBusy && s.orders.isEmpty() -> LoadingBox("正在加载订单…")
                s.ordersError != null -> EmptyBox(s.ordersError, "重试") {
                    model.loadOrders(s.ordersTab)
                }
                s.ordersLoaded && s.orders.isEmpty() -> EmptyBox(
                    emptyText(s.ordersTab),
                    "刷新",
                ) { model.loadOrders(s.ordersTab) }
                else -> LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { Spacer(Modifier.height(4.dp)) }
                    items(s.orders, key = { o -> o.kind.name + o.orderId + o.timeText }) { order ->
                        OrderRow(order)
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }
}

private fun emptyText(tab: UJingTab): String = when (tab) {
    UJingTab.Water -> "暂无饮水记录"
    UJingTab.Shower -> "暂无洗浴记录"
    UJingTab.Dryer -> "暂无吹风机记录"
    UJingTab.Washer -> "暂无洗衣记录"
}

@Composable
private fun UJingOrderTabs(current: UJingTab, onSelect: (UJingTab) -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    val haptic = {
        view.performHapticFeedback(
            android.view.HapticFeedbackConstants.KEYBOARD_TAP,
            android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (IsDark) Color.White.copy(alpha = 0.06f) else Color(0xFFEFEFF4))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        UJingTab.entries.forEach { tab ->
            val on = tab == current
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) UJingFill else Color.Transparent)
                    .clickable {
                        if (!on) {
                            haptic()
                            onSelect(tab)
                        }
                    }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    when (tab) {
                        UJingTab.Water -> Icons.Outlined.WaterDrop
                        UJingTab.Shower -> Icons.Outlined.Shower
                        UJingTab.Dryer -> Icons.Outlined.Air
                        UJingTab.Washer -> Icons.Outlined.LocalLaundryService
                    },
                    null,
                    tint = if (on) Color.White else InkMid,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    tab.label,
                    fontSize = 12.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) Color.White else InkDark,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun OrderRow(order: UJingOrder) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .border(0.5.dp, com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左侧业务图标
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(UJingSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when (order.kind) {
                    UJingTab.Water -> Icons.Outlined.WaterDrop
                    UJingTab.Shower -> Icons.Outlined.Shower
                    UJingTab.Dryer -> Icons.Outlined.Air
                    UJingTab.Washer -> Icons.Outlined.LocalLaundryService
                },
                null,
                tint = UJingInk,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(11.dp))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    order.whereText.ifBlank { order.orderId },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkDark,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(order.timeText, fontSize = 11.sp, color = InkGray)
                // 洗浴额外给出用水量与时长
                if (order.waterMl > 0) {
                    Text(" · ", fontSize = 11.sp, color = InkGray)
                    Text(UJingTime.volume(order.waterMl), fontSize = 11.sp, color = InkMid)
                }
                if (order.durationText.isNotBlank()) {
                    Text(" · ", fontSize = 11.sp, color = InkGray)
                    Text(order.durationText, fontSize = 11.sp, color = InkMid)
                }
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            if (order.amountText.isNotBlank()) {
                Text(
                    order.amountText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = UJingInk,
                )
            }
            if (order.statusText.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(order.statusText, fontSize = 10.sp, color = InkGray)
            }
        }
    }
}

@Composable
private fun LoadingBox(text: String) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = UJingInk)
        Spacer(Modifier.height(10.dp))
        Text(text, fontSize = 12.sp, color = InkGray)
    }
}

@Composable
private fun EmptyBox(text: String?, actionText: String, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text ?: "暂无记录",
            fontSize = 13.sp,
            color = InkGray,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 40.dp),
        )
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(UJingSoft)
                .clickable(onClick = onAction)
                .padding(horizontal = 18.dp, vertical = 8.dp),
        ) {
            Text(actionText, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = UJingInk)
        }
    }
}
