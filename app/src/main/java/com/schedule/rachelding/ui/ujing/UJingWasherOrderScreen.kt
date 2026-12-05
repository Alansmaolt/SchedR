package com.schedule.rachelding.ui.ujing

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsRole
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.common.emilTap
import com.schedule.rachelding.ui.common.rememberEmilEnter
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.appBackground
import kotlinx.coroutines.delay

/**
 * 洗衣订单页。
 *
 * 版式口径（emil）：一张信息卡（细环 + 机器 + 状态胶囊），
 * 需要付款时才是「支付方式单选 + 一颗主按钮」，
 * 不该付款的时候页面上只剩真实可做的动作 —— 待支付时不再摆筒自洁和重启。
 *
 * 已挪走的元素：
 *   · 取消订单 / 重启机器 → 右上「⋯」菜单（危险动作不占主视觉）
 *   · 充值 → 小票余额那一行的胶囊（点了直接弹层，弹层现在能盖住这一页了）
 *   · 提示文案 → 带底色的提示条，不再是一行裸文字
 *
 * 数据：home/order/lastRunning｜控制：orders/{id}/control/{start|stop|continue|restart|selfClean}
 * 支付：payment/arguments（GET）→ payInfo.orderInfo → UJingPay（支付宝）／channel=ticketPay 扣小票余额
 */
@Composable
internal fun UJingWasherOrderScreen(s: UJingUiState, model: UJingViewModel) {
    androidx.activity.compose.BackHandler(enabled = true) { model.closeWasherOrder() }

    val ctx = LocalContext.current
    LaunchedEffect(s.washerPayOrderInfo) {
        if (s.washerPayOrderInfo.isBlank()) return@LaunchedEffect
        val act = ctx as? android.app.Activity ?: return@LaunchedEffect
        UJingPay.payAlipay(act, s.washerPayOrderInfo) { ok, msg ->
            if (ok) model.onWasherPaid() else model.onWasherPayFailed(msg)
        }
    }
    // 洗衣的支付宝走的是「授权页链接」（alipays://platformapi/...），
    // 不是 App 支付签名串：直接交给系统打开，支付宝会接住。
    LaunchedEffect(s.washerPayUrl) {
        if (s.washerPayUrl.isBlank()) return@LaunchedEffect
        runCatching {
            ctx.startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(s.washerPayUrl),
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        model.consumeWasherPayUrl()
    }

    LaunchedEffect(Unit) {
        // 进来先刷一次小票余额，「小票余额」那行要显示付不付得起
        model.refreshBalance()
        while (true) {
            delay(30_000)
            model.loadWasherRunning()
        }
    }

    val run = s.washerRunning
    val unpaid = run != null && run.payFlag != 1
    var menu by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding(),
    ) {
        // ── 顶栏
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).emilTap(onTap = model::closeWasherOrder),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.ArrowBack, "返回", tint = InkDark, modifier = Modifier.size(19.dp))
            }
            Text(
                "洗衣订单",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            Box(
                Modifier.size(48.dp).clip(CircleShape).emilTap(
                    enabled = !s.washerRunningBusy,
                    onTap = { model.loadWasherRunning() },
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (s.washerRunningBusy) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.6.dp, color = InkGray)
                } else {
                    Icon(Icons.Outlined.Refresh, "刷新", tint = InkGray, modifier = Modifier.size(17.dp))
                }
            }
            // 「⋯」：危险动作与低频动作都收在这里
            Box {
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .emilTap(enabled = !s.washerBusy, onTap = { menu = true }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.MoreHoriz, "更多", tint = InkGray, modifier = Modifier.size(19.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("刷新状态", fontSize = 14.sp) },
                        onClick = { menu = false; model.loadWasherRunning() },
                    )
                    if (unpaid) {
                        DropdownMenuItem(
                            text = { Text("取消订单", fontSize = 14.sp, color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger) },
                            onClick = { menu = false; model.cancelWasherOrder() },
                        )
                    } else if (run != null) {
                        DropdownMenuItem(
                            text = { Text("重新启动这台机器", fontSize = 14.sp) },
                            onClick = { menu = false; model.washerControl("restart") },
                        )
                    }
                }
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            if (run == null) {
                EmptyOrderState(onExplore = model::closeWasherOrder)
            } else {
                Spacer(Modifier.height(10.dp))

                // ── 主卡：细环 + 机器信息 + 状态胶囊
                val enterCard = rememberEmilEnter(0, key = run.orderId)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = enterCard
                            val sc = 0.98f + 0.02f * enterCard
                            scaleX = sc
                            scaleY = sc
                        }
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (IsDark) Color.White.copy(alpha = 0.05f) else CardWhite)
                        .border(0.5.dp, Hairline, RoundedCornerShape(22.dp))
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RemainRing(
                            remainSec = run.remainTime,
                            running = run.status == "1",
                            caption = ringCaption(run),
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    listOfNotNull(
                                        run.deviceTypeName.ifBlank { null },
                                        run.deviceNo.ifBlank { null },
                                    ).joinToString(" ").ifBlank { "洗衣机" },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = InkDark,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(Modifier.width(8.dp))
                                StatusPill(statusText(run), statusTint(run.status))
                            }
                            Spacer(Modifier.height(5.dp))
                            if (run.storeName.isNotBlank()) {
                                Text(run.storeName, fontSize = 12.sp, color = InkGray, maxLines = 1)
                            }
                            if (run.workModel.isNotBlank()) {
                                Text("套餐 · ${run.workModel}", fontSize = 12.sp, color = InkGray, maxLines = 1)
                            }
                            val amount = run.payPrice
                            if (unpaid && amount != null) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "￥%.2f".format(amount),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UJingInk,
                                )
                            }
                        }
                    }
                }

                // ── 待支付：支付方式单选 + 单一主按钮
                if (unpaid) {
                    Spacer(Modifier.height(12.dp))
                    val enterPay = rememberEmilEnter(1, key = run.orderId)
                    Column(
                        Modifier.graphicsLayer {
                            alpha = enterPay
                            val sc = 0.98f + 0.02f * enterPay
                            scaleX = sc
                            scaleY = sc
                        },
                    ) {
                        PaymentCard(
                            s = s,
                            onPick = model::selectWasherPayMethod,
                            onRecharge = model::openRecharge,
                        )
                        Spacer(Modifier.height(10.dp))

                        val amount = run.payPrice
                        val byTicket = s.washerPayMethod == "ticket"
                        val noBalance = byTicket && s.balanceFen == 0L
                        val enabled = !s.washerBusy && !noBalance
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(UJingFill.copy(alpha = if (enabled) 1f else 0.35f))
                                .emilTap(enabled = enabled, onTap = {
                                    if (byTicket) model.payWasherByTicket()
                                    else model.fetchWasherPayArgs(run.orderId.toString())
                                })
                                .padding(vertical = 15.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (amount != null) "支付 ￥%.2f".format(amount) else "支付",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                        if (noBalance) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "小票余额不足，先充值或用支付宝",
                                fontSize = 11.sp,
                                color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                } else {
                    // ── 已支付：只有真实能做的动作
                    Spacer(Modifier.height(12.dp))
                    val enterActions = rememberEmilEnter(1, key = run.orderId)
                    Column(
                        Modifier.graphicsLayer {
                            alpha = enterActions
                            val sc = 0.98f + 0.02f * enterActions
                            scaleX = sc
                            scaleY = sc
                        },
                    ) {
                        when {
                            run.status == "1" -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SecondaryAction("暂停", Modifier.weight(1f), enabled = !s.washerBusy) {
                                    model.washerControl("stop")
                                }
                                SecondaryAction("继续", Modifier.weight(1f), enabled = !s.washerBusy) {
                                    model.washerControl("continue")
                                }
                            }
                            run.status == "0" || run.status.isBlank() -> PrimaryAction(
                                text = "启动洗衣",
                                enabled = !s.washerBusy,
                            ) { model.washerControl("start") }
                            else -> PrimaryAction(
                                text = "重新启动",
                                enabled = !s.washerBusy,
                            ) { model.washerControl("restart") }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryAction("筒自洁", Modifier.weight(1f), enabled = !s.washerBusy) {
                                model.washerControl("selfClean")
                            }
                            SecondaryAction("小票余额", Modifier.weight(1f), enabled = !s.washerBusy) {
                                model.openRecharge()
                            }
                        }
                    }
                }

                // ── 提示条
                val hint = s.message
                if (!hint.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    HintBar(hint)
                }

                // ── 洗完提醒
                Spacer(Modifier.height(12.dp))
                var watching by remember {
                    mutableStateOf(com.schedule.rachelding.notify.WasherWatch.isOrderWatching(ctx))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (IsDark) Color.White.copy(alpha = 0.05f) else CardWhite)
                        .border(0.5.dp, Hairline, RoundedCornerShape(16.dp))
                        .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("洗完提醒我", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = InkDark)
                        Text("后台盯这单，洗完推一条通知", fontSize = 10.sp, color = InkGray)
                    }
                    Switch(
                        checked = watching,
                        onCheckedChange = { on ->
                            if (on) com.schedule.rachelding.notify.WasherWatch.startOrderWatch(ctx)
                            else com.schedule.rachelding.notify.WasherWatch.stop(ctx)
                            watching = on
                        },
                    )
                }
            }
            Spacer(Modifier.height(60.dp))
        }
    }
}

/** 支付方式卡片：两行单选，小票那行带「充值」胶囊 */
@Composable
private fun PaymentCard(
    s: UJingUiState,
    onPick: (String) -> Unit,
    onRecharge: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else CardWhite)
            .border(0.5.dp, Hairline, RoundedCornerShape(18.dp))
            .padding(vertical = 6.dp),
    ) {
        Text(
            "支付方式",
            fontSize = 11.sp,
            color = InkGray,
            modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 2.dp),
        )
        PayOption(
            selected = s.washerPayMethod == "alipay",
            title = "支付宝",
            subtitle = "拉起支付宝付款",
            onClick = { onPick("alipay") },
        )
        PayOption(
            selected = s.washerPayMethod == "ticket",
            title = "店铺小票余额",
            subtitle = when {
                s.balanceFen < 0 -> "余额查询中…"
                s.balanceFen == 0L -> "余额不足"
                else -> "余额 ￥%.2f".format(s.balanceFen / 100.0)
            },
            warn = s.balanceFen == 0L,
            onClick = { onPick("ticket") },
            trailing = { RechargeChip(onRecharge) },
        )
    }
}

@Composable
private fun PayOption(
    selected: Boolean,
    title: String,
    subtitle: String,
    warn: Boolean = false,
    onClick: () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().emilTap(onTap = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.5.dp, if (selected) UJingInk else Hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(UJingInk))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkDark)
            Text(
                subtitle,
                fontSize = 11.sp,
                color = if (warn) com.schedule.rachelding.ui.theme.cds.CdsRole.danger else InkGray,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
private fun RechargeChip(onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(UJingInk.copy(alpha = 0.10f))
            .emilTap(onTap = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text("充值", fontSize = 12.sp, color = UJingInk, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun HintBar(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(UJingInk.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Info, null, tint = UJingInk, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 12.sp, color = InkDark, lineHeight = 17.sp)
    }
}

@Composable
private fun StatusPill(text: String, tint: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(text, fontSize = 10.sp, color = tint, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** 剩余时间环：72dp，细描边 + 转动的弧，静止时只留底环 */
@Composable
private fun RemainRing(remainSec: Int, running: Boolean, caption: String) {
    val spin = rememberInfiniteTransition(label = "ring")
    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "ringAngle",
    )
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(72.dp)) {
            val stroke = 4.dp.toPx()
            drawArc(
                color = UJingInk.copy(alpha = 0.12f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (running) {
                drawArc(
                    color = UJingInk,
                    startAngle = angle,
                    sweepAngle = 78f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                    topLeft = androidx.compose.ui.geometry.Offset(0f, 0f),
                    size = Size(size.width, size.height),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                fmtRemain(remainSec),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
            )
            Text(caption, fontSize = 9.sp, color = InkGray, maxLines = 1)
        }
    }
}

@Composable
private fun PrimaryAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(UJingFill.copy(alpha = if (enabled) 1f else 0.4f))
            .emilTap(enabled = enabled, onTap = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun SecondaryAction(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .border(0.5.dp, UJingInk.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .emilTap(enabled = enabled, onTap = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = UJingInk.copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

@Composable
private fun EmptyOrderState(onExplore: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 90.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("这台机器上没有在跑的订单", fontSize = 14.sp, color = InkMid)
        Spacer(Modifier.height(6.dp))
        Text("回洗衣房挑一台空闲机器下单", fontSize = 12.sp, color = InkGray)
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .border(0.5.dp, UJingInk.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                .emilTap(onTap = onExplore)
                .padding(horizontal = 22.dp, vertical = 11.dp),
        ) {
            Text("返回洗衣房", fontSize = 13.sp, color = UJingInk, fontWeight = FontWeight.Medium)
        }
    }
}

/** 环里的标签：别把「预约剩余」写成「03:00」旁边那个孤零零的时间 */
private fun ringCaption(run: WasherRunning): String = when (run.status) {
    "1" -> "剩余"
    "3" -> "已暂停"
    "2" -> "已完成"
    "4" -> "已取消"
    "" , "0" -> "预约剩余"
    else -> statusText(run)
}

private fun statusTint(status: String): Color = when (status) {
    "1" -> UJingInk
    "2" -> com.schedule.rachelding.ui.theme.cds.CdsRole.success
    "3" -> com.schedule.rachelding.ui.theme.cds.CdsRole.warning
    "4" -> Color(0xFF9A9AA0)
    "0", "" -> com.schedule.rachelding.ui.theme.cds.CdsRole.warning
    else -> UJingInk
}

/** 服务端状态是字符串枚举，能翻成中文就翻，翻不了直接显示原文 */
private fun statusText(run: WasherRunning): String {
    if (run.statusRemark.isNotBlank()) return run.statusRemark
    return when (run.status) {
        "0" -> "待启动"
        "1" -> "运行中"
        "2" -> "已完成"
        "3" -> "已暂停"
        "4" -> "已取消"
        "" -> "已预约"
        else -> run.status
    }
}

/** 秒 → mm:ss */
private fun fmtRemain(sec: Int): String {
    if (sec <= 0) return "--:--"
    val m = sec / 60
    val s = sec % 60
    return "%02d:%02d".format(m, s)
}
