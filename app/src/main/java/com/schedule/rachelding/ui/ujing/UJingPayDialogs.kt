package com.schedule.rachelding.ui.ujing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.common.SyncSystemBarIcons

/**
 * 充值（店铺小票）弹窗。
 *
 * 官方 App / 支付宝小程序里这一页叫「店铺小票」：
 *   · 选面额档位（服务端下发）
 *   · 选支付渠道（支付宝当面付 / 银联 / 抖音 / 微信）
 *   · 下单后跳收银台
 *
 * 余额与档位单位都是【分】，展示时统一除以 100。
 */
@Composable
internal fun UJingRechargeDialog(s: UJingUiState, model: UJingViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val activity = ctx as? android.app.Activity

    // 下单成功后自动唤起支付宝。
    // 支付宝用 orderInfo 签名串（PayTask），微信渠道已移除。
    androidx.compose.runtime.LaunchedEffect(s.rechargePayUrl) {
        if (activity == null) return@LaunchedEffect
        if (s.rechargePayChannel == "alipay" && s.rechargePayUrl.isNotBlank()) {
            UJingPay.payAlipay(activity, s.rechargePayUrl) { ok, msg ->
                model.onPayResult(ok, msg)
            }
        }
    }

    Dialog(
        onDismissRequest = { model.closeRecharge() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        SyncSystemBarIcons()
        Column(
            Modifier
                .fillMaxWidth(0.9f)
                .wrapContentHeight()
                .clip(RoundedCornerShape(20.dp))
                .background(CardWhite)
                .border(0.5.dp, com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(20.dp))
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("充值", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkDark)
                Spacer(Modifier.width(6.dp))
                Text(
                    "店铺小票",
                    fontSize = 10.sp, color = UJingInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(UJingSoft)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (s.balanceFen >= 0) "当前 ￥%.2f".format(s.balanceFen / 100.0) else "当前 --",
                    fontSize = 11.sp, color = InkMid,
                )
            }

            Spacer(Modifier.height(14.dp))

            if (s.rechargeBusy && s.rechargeItems.isEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = UJingInk)
                    Spacer(Modifier.width(8.dp))
                    Text("正在获取档位…", fontSize = 12.sp, color = InkGray)
                }
            } else {
                Text("选择面额", fontSize = 11.sp, color = InkGray, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                // 3 列网格，档位来自服务端
                val rows = s.rechargeItems.chunked(3)
                rows.forEach { row ->
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { item ->
                            val on = item.id == s.rechargeItemId
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        when {
                                            on -> UJingFill
                                            IsDark -> Color.White.copy(alpha = 0.06f)
                                            else -> com.schedule.rachelding.ui.theme.FillRaised
                                        }
                                    )
                                    .clickable { model.selectRechargeItem(item.id) }
                                    .padding(vertical = 11.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "￥${item.yuan}",
                                    fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                    color = if (on) Color.White else InkDark,
                                )
                                if (item.giftFen > 0) {
                                    Text(
                                        "赠 %.2f".format(item.giftFen / 100.0),
                                        fontSize = 9.sp,
                                        color = if (on) Color.White.copy(alpha = 0.85f) else UJingInk,
                                    )
                                }
                            }
                        }
                        // 补空位，保持等宽
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text("支付方式", fontSize = 11.sp, color = InkGray, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                // 只有支付宝一个渠道，直接做成静态说明，不再给单选控件
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(UJingSoft)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "支付宝",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UJingInk,
                    )
                    Spacer(Modifier.weight(1f))
                    Text("点击下方按钮唤起支付宝", fontSize = 10.sp, color = InkMid)
                }
            }

            s.rechargeMessage?.let { msg ->
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(UJingSoft)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.CheckCircle, null, tint = UJingInk, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(msg, fontSize = 11.sp, color = InkDark)
                }
            }

            Spacer(Modifier.height(16.dp))
            // ── 账单：只显示充值记录 ──
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("充值账单", fontSize = 11.sp, color = InkGray, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text(
                    "刷新",
                    fontSize = 11.sp,
                    color = UJingInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { model.loadBills() }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            when {
                s.billsBusy && s.bills.isEmpty() -> Row(
                    Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = UJingInk)
                    Spacer(Modifier.width(8.dp))
                    Text("加载中…", fontSize = 11.sp, color = InkGray)
                }
                s.billsLoaded && s.bills.isEmpty() -> Text(
                    "暂无充值记录",
                    fontSize = 11.sp, color = InkGray,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    textAlign = TextAlign.Center,
                )
                else -> Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (IsDark) Color.White.copy(alpha = 0.04f) else Color(0xFFF8F8FB))
                        .padding(vertical = 4.dp)
                        // 最多展示最近 5 条，避免弹窗过高
                        .heightIn(max = 190.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    s.bills.take(5).forEach { bill ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    bill.channelName.ifBlank { "店铺小票" },
                                    fontSize = 12.sp, color = InkDark, maxLines = 1,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(bill.timeText, fontSize = 10.sp, color = InkGray)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "+${bill.amountText}",
                                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = UJingInk,
                                )
                                if (bill.giftFen > 0) {
                                    Text(
                                        "赠 ${fenToYuan(bill.giftFen)}",
                                        fontSize = 9.sp, color = InkGray,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (IsDark) Color.White.copy(alpha = 0.07f) else Color(0xFFF1F1F5))
                        .clickable { model.closeRecharge() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("关闭", fontSize = 13.sp, color = InkMid)
                }
                Box(
                    Modifier
                        .weight(1.4f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(UJingFill)
                        .clickable(enabled = !s.rechargeBusy && s.rechargeItemId != 0) {
                            model.buyRecharge()
                            // 下单后由 LaunchedEffect 接管拉起，见下方 payLauncher
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (s.rechargeBusy) {
                        CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Text("立即支付", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "小票到账后可直接用于饮水、洗浴、吹风、洗衣，按实际用量扣费。",
                fontSize = 10.sp, color = InkGray, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.PayChannelChip(
    label: String,
    channel: String,
    s: UJingUiState,
    model: UJingViewModel,
) {
    val on = s.rechargePayChannel == channel
    Box(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    on -> UJingSoft
                    IsDark -> Color.White.copy(alpha = 0.05f)
                    else -> com.schedule.rachelding.ui.theme.FillRaised
                }
            )
            .clickable { model.selectPayChannel(channel) }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            color = if (on) UJingInk else InkMid,
        )
    }
}

/**
 * 吹风机档位选择。
 *
 * 官方 placeOrder 页面的三档由 `/controlBox/devices/<sub>/model` 下发：
 * 快速 3 分钟 0.2 元 / 普通 5 分钟 0.4 元 / 超长 10 分钟 0.7 元（实测值，随门店变动）。
 */
@Composable
internal fun DryerModelPicker(unit: DryerUnit?, s: UJingUiState, model: UJingViewModel) {
    Dialog(
        onDismissRequest = { model.dismissDryerModels() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        SyncSystemBarIcons()
        Column(
            Modifier
                .fillMaxWidth(0.88f)
                .wrapContentHeight()
                .clip(RoundedCornerShape(20.dp))
                .background(CardWhite)
                .border(0.5.dp, com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(20.dp))
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Air, null, tint = UJingInk, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "${unit?.name ?: "吹风机"} · 选择时长",
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, color = InkDark,
                )
            }
            Spacer(Modifier.height(12.dp))

            if (s.dryerModelsBusy) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = UJingInk)
                    Spacer(Modifier.width(8.dp))
                    Text("正在获取档位…", fontSize = 12.sp, color = InkGray)
                }
            } else if (s.dryerModels.isEmpty()) {
                Text("该设备暂无可用档位", fontSize = 12.sp, color = InkGray)
                Spacer(Modifier.height(12.dp))
            } else {
                s.dryerModels.forEach { m ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else com.schedule.rachelding.ui.theme.FillRaised)
                            .clickable(enabled = !s.dryerBusy) { model.startDryer(unit ?: return@clickable, m) }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                            Text("${m.minutes} 分钟", fontSize = 10.sp, color = InkGray)
                        }
                        Text(
                            "￥%.2f".format(m.priceYuan),
                            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = UJingInk,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (IsDark) Color.White.copy(alpha = 0.07f) else Color(0xFFF1F1F5))
                    .clickable { model.dismissDryerModels() }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("取消", fontSize = 13.sp, color = InkMid)
            }
        }
    }
}
