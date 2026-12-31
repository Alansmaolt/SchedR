package com.schedule.rachelding.hellobike

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.rachelding.ui.theme.cds.*
import org.json.JSONObject

internal val HbPendingPay.canReselect: Boolean
    get() = confirmedGuids.isEmpty() && (retryableExit == "cancelled" || retryableExit == "failed" || retryableExit == "launch_failed")

private fun signingNotice(fields: JSONObject): String {
    val rule = runCatching { JSONObject(fields.optString("periodRuleParams")) }.getOrNull()
    val unit = when (rule?.optString("period_type")) {
        "DAY" -> "天"
        "WEEK" -> "周"
        "MONTH" -> "个月"
        "YEAR" -> "年"
        else -> null
    }
    val period = rule?.optInt("period", 0) ?: 0
    val amount = rule?.optString("single_amount")?.toBigDecimalOrNull()
    val terms = if (period > 0 && unit != null && amount != null) {
        "每 $period $unit 自动续费，单次最高扣款 ¥${amount.toPlainString()}。"
    } else "请在支付宝核对扣款周期和金额上限。"
    return terms + "继续后将跳转支付宝签署自动续费协议并付款。"
}

private fun payHint(option: HbPayOption): String = option.reason?.takeIf { it.isNotBlank() } ?: when {
    !option.available -> "暂不可用"
    option.channel == "003" -> "确认后直接从哈啰余额扣款"
    option.channel == "1201" -> "跳转云闪付 App"
    option.channel == "102" -> "签约自动续费并付款"
    option.channel == "001" -> "跳转支付宝 App"
    else -> ""
}

@Composable
internal fun HbWalletCheckout(
    item: String, amount: String, options: List<HbPayOption>, selected: HbPayOption?,
    pending: HbPendingPay?, signingFields: JSONObject, signing: HbPayOption?,
    loading: Boolean, busy: Boolean, polling: Boolean, done: Boolean, stale: Boolean,
    error: String, notice: String, status: String, onSelect: (HbPayOption) -> Unit,
    onConfirm: (HbPayOption) -> Unit, onSign: () -> Unit, onCancelSign: () -> Unit,
    onQuery: () -> Unit, onReselect: () -> Unit, onReload: () -> Unit, onDismiss: () -> Unit,
) {
    val choice = options.firstOrNull { it === selected && it.available }
    val shown = pending?.displayAmount?.takeIf { it.isNotBlank() }
        ?: choice?.amount?.takeIf { it.isNotBlank() } ?: amount
    val enabled = !loading && !busy && !polling && !done && !stale
    val title = when {
        done -> "支付成功"
        stale -> "请重新核对账单"
        signing != null -> "确认自动续费"
        busy -> "正在处理"
        polling -> "正在核对支付结果"
        pending?.canReselect == true -> "支付未完成"
        pending != null -> "支付结果待确认"
        else -> "确认支付"
    }
    val close: () -> Unit = { if (!busy) { if (signing != null) onCancelSign() else onDismiss() } }
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false,
    )) {
        com.schedule.rachelding.ui.common.DialogWindowMotion()
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().fillMaxHeight(.94f), verticalArrangement = Arrangement.Bottom) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .background(CdsSurface.s2).verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 21.sp, color = CdsText.primary)
                        IconButton(onClick = close, enabled = !busy) {
                            Icon(CdsIcons.Close, if (signing == null) "关闭" else "返回支付方式", tint = CdsText.secondary)
                        }
                    }
                    Text(item, fontSize = CdsType.body, color = CdsText.secondary)
                    if (!stale) Text("¥$shown", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
                    if (!stale && pending == null && choice != null && shown.toBigDecimalOrNull()?.compareTo(amount.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) != 0) {
                        Text("账单 ¥$amount · ${choice.name}渠道实付 ¥$shown", color = CdsText.secondary, fontSize = CdsType.bodySm)
                    }
                    if (notice.isNotBlank()) Text(notice, fontSize = CdsType.bodySm, color = CdsText.secondary)
                    if (error.isNotBlank()) Text(error, fontSize = CdsType.bodySm, color = CdsRole.danger)
                    if (status.isNotBlank()) Text(status, fontSize = CdsType.body, color = CdsText.secondary)
                    when {
                        done || stale -> CdsButton(if (done) "完成" else "返回", onDismiss, Modifier.fillMaxWidth(), enabled = !busy)
                        busy || polling || loading -> {
                            if (loading) Text("正在获取支付方式…", color = CdsText.secondary)
                            if (polling) CdsButton("稍后查询", onDismiss, Modifier.fillMaxWidth(), variant = CdsButtonVariant.Secondary)
                        }
                        pending != null -> {
                            val channel = when (pending.channel) {
                                "001" -> "支付宝"
                                "003" -> "哈啰余额"
                                "1201" -> "云闪付"
                                "102" -> "支付宝签约"
                                else -> "其他支付方式"
                            }
                            Text("支付方式 · $channel", color = CdsText.secondary, fontSize = CdsType.body)
                            if (!pending.canReselect) {
                                if (pending.confirmedGuids.isNotEmpty()) Text("已确认 ${pending.confirmedGuids.size} / ${pending.orders.size} 笔",
                                    color = CdsText.primary, fontWeight = FontWeight.SemiBold)
                                Text("请先查询支付结果，勿重复付款。如长时间未确认，请在哈啰核对订单。", color = CdsText.secondary)
                            }
                            CdsButton("查询支付结果", onQuery, Modifier.fillMaxWidth(), enabled = enabled, size = CdsButtonSize.LG)
                            if (pending.canReselect) CdsButton("重新选择支付方式", onReselect, Modifier.fillMaxWidth(),
                                enabled = enabled, variant = CdsButtonVariant.Outline)
                            CdsButton("稍后处理", onDismiss, Modifier.fillMaxWidth(), variant = CdsButtonVariant.Ghost)
                        }
                        signing != null -> {
                            Text("自动续费协议", color = CdsText.primary, fontWeight = FontWeight.SemiBold)
                            Text(signingNotice(signingFields), color = CdsText.secondary)
                            CdsButton("同意签约并支付 ¥$shown", onSign, Modifier.fillMaxWidth(), size = CdsButtonSize.LG, enabled = enabled)
                            CdsButton("取消签约", onCancelSign, Modifier.fillMaxWidth(), variant = CdsButtonVariant.Outline)
                        }
                        else -> {
                            if (signingFields.length() > 0) Text("此套餐需签约自动续费", color = CdsRole.warning)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("支付方式", Modifier.weight(1f), color = CdsText.primary, fontWeight = FontWeight.SemiBold)
                                IconButton(onClick = onReload, enabled = enabled) { Icon(CdsIcons.Refresh, "刷新支付方式", tint = CdsText.secondary) }
                            }
                            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (option in options) {
                                    val active = choice === option
                                    val shape = RoundedCornerShape(16.dp)
                                    Row(Modifier.fillMaxWidth().clip(shape)
                                        .background(if (active) CdsFill.brand.copy(alpha = .08f) else Color.Transparent)
                                        .border(if (active) 1.5.dp else .5.dp, if (active) CdsFill.brand else CdsBorder.hairline, shape)
                                        .selectable(active, enabled = enabled && option.available, role = Role.RadioButton,
                                            onClick = { onSelect(option) })
                                        .heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        RadioButton(selected = active, enabled = enabled && option.available, onClick = null)
                                        Column(Modifier.weight(1f)) {
                                            Text(option.name, fontSize = CdsType.body, color = if (option.available) CdsText.primary else CdsText.muted)
                                            val hint = payHint(option)
                                            if (hint.isNotBlank()) Text(hint, color = CdsText.secondary, fontSize = CdsType.caption)
                                        }
                                        Text("¥${option.amount}", color = CdsText.secondary)
                                    }
                                }
                            }
                            CdsButton(if (signingFields.length() > 0) "下一步 · 核对签约" else "确认支付 ¥$shown",
                                { if (choice != null) onConfirm(choice) }, Modifier.fillMaxWidth(),
                                enabled = enabled && choice != null, size = CdsButtonSize.LG)
                        }
                    }
                }
            }
        }
    }
}
