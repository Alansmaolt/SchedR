package com.schedule.rachelding.hellobike

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.*
import java.util.Locale
import kotlinx.coroutines.delay

private fun elapsedLabel(seconds: Long): String {
    val t = seconds.coerceAtLeast(0L)
    return if (t >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60)
    else String.format(Locale.ROOT, "%02d:%02d", t / 60, t % 60)
}

@Composable
private fun RideClock(since: Long) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val seconds by produceState(0L, since, lifecycle) {
        if (since > 0) while (true) {
            val elapsed = (System.currentTimeMillis() - since).coerceAtLeast(0)
            value = elapsed / 1000
            if (lifecycle != Lifecycle.State.RESUMED) break
            delay(1000 - elapsed % 1000)
        }
    }
    val small = LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.2f
    if (since > 0) {
        Text(elapsedLabel(seconds), color = CdsText.primary, fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum"), fontSize = when {
                small && seconds >= 3600 -> 30.sp
                small || seconds >= 3600 -> 39.sp
                else -> 52.sp
            })
        Text("本次骑行用时", color = CdsText.secondary, fontSize = CdsType.caption)
    }
}

@Composable
private fun ScenePanel(scene: HbScene, title: String, bikeNo: String, metric: @Composable ColumnScope.() -> Unit = {}) {
    val warm = scene == HbScene.Paused || scene == HbScene.Uncertain
    val sky = when {
        warm && IsDark -> Color(0xFF443022)
        warm -> Color(0xFFFFEBD2)
        IsDark -> Color(0xFF192F49)
        else -> Color(0xFFE0EFFF)
    }
    val accent = when {
        warm -> CdsRole.warning
        scene == HbScene.Riding || scene == HbScene.Done -> CdsRole.success
        else -> CdsText.primary
    }
    val short = LocalConfiguration.current.screenHeightDp < 690
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
        .background(Brush.verticalGradient(listOf(sky, CdsSurface.s2))).padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
            fontWeight = FontWeight.Bold, color = accent, fontSize = 18.sp, textAlign = TextAlign.Center)
        metric()
        HbBikeScene(scene, Modifier.fillMaxWidth().height(if (short) 112.dp else 150.dp))
        if (bikeNo.isNotBlank()) Text("车辆  $bikeNo", Modifier.padding(horizontal = 14.dp),
            fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = CdsText.primary,
            style = TextStyle(fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun RuleCard(rule: String, initiallyOpen: Boolean) {
    var expanded by remember(rule, initiallyOpen) { mutableStateOf(initiallyOpen) }
    CdsCard(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("计费规则", Modifier.weight(1f), color = CdsText.primary, fontWeight = FontWeight.SemiBold)
            Text(if (expanded) "收起" else "展开", color = CdsText.secondary, fontSize = CdsType.bodySm)
        }
        if (expanded) Text(rule.ifBlank { "暂无计费说明，请核实费用后再开锁。" },
            color = CdsText.secondary, fontSize = CdsType.bodySm)
    }
}

@Composable
internal fun HbCheckCard(pre: HbPrecheck, busy: Boolean, onOpen: () -> Unit, onChange: () -> Unit, onRecheck: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScenePanel(HbScene.Ready, "车辆已识别", pre.bikeNo)
        RuleCard(pre.priceRule, true)
        pre.notice?.takeIf { it.isNotBlank() }?.let { Text(it, color = CdsRole.warning, fontSize = CdsType.bodySm) }
        CheckActions(pre, busy, onOpen, onChange, onRecheck)
    }
}

@Composable
private fun CheckActions(pre: HbPrecheck, busy: Boolean, onOpen: () -> Unit, onChange: () -> Unit, onRecheck: () -> Unit) {
    fun remaining() = (60L - (SystemClock.elapsedRealtime() - pre.preparedAtElapsed).coerceAtLeast(0) / 1000).coerceIn(0, 60)
    val left by produceState(remaining(), pre) {
        while (!pre.serverUnlockStarted) {
            value = remaining()
            if (value == 0L) break
            delay(250)
        }
    }
    val expired = !pre.serverUnlockStarted && left == 0L
    if (pre.serverUnlockStarted) {
        Text("车辆已开始开锁，请确认后继续。", color = CdsRole.warning)
    } else {
        val color = if (left <= 10) CdsRole.warning else CdsText.primary
        Text(if (expired) "确认已过期，请重新验证" else "确认有效期  ${elapsedLabel(left)}", color = color, fontSize = CdsType.bodySm)
        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(CdsSurface.s3)) {
            Box(Modifier.fillMaxWidth(left / 60f).fillMaxHeight().background(color))
        }
    }
    CdsButton(if (expired) "重新验证" else if (pre.serverUnlockStarted) "确认并继续" else "确认开锁",
        if (expired) onRecheck else onOpen, Modifier.fillMaxWidth(), enabled = !busy, loading = busy,
        size = CdsButtonSize.LG, icon = CdsIcons.LockOpen)
    CdsButton(if (pre.serverUnlockStarted) "返回并核实车辆状态" else "换一辆车", onChange,
        Modifier.fillMaxWidth(), variant = CdsButtonVariant.Ghost, enabled = !busy)
}

@Composable
internal fun HbRideDashboard(
    ride: HbSession, busy: Boolean, status: String, error: String,
    onTemp: (Boolean) -> Unit, onReturn: () -> Unit, onRefresh: () -> Unit,
) {
    val scene = ride.sceneState()
    val active = scene == HbScene.Riding || scene == HbScene.Paused
    val opening = ride.phase == HbStore.PHASE_OPENING
    val title = when {
        busy && ride.tempAction == "lock" -> "正在临时锁车"
        busy && ride.tempAction == "unlock" -> "正在恢复骑行"
        else -> scene.sceneTitle()
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScenePanel(scene, title, ride.bikeNo) {
            if (!opening) RideClock(ride.startedAtWall)
        }
        if (ride.tempLocked && !opening) {
            val max = ride.tempMaxSeconds
            val limit = if (max > 0) "临时锁车上限 ${elapsedLabel(max.toLong())}，到时可能自动开锁。" else ""
            Text("${limit}临时锁车不等于还车，仍按平台规则计费。", Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp)).background(CdsRole.warning.copy(alpha = .11f)).padding(14.dp),
                color = CdsText.primary, fontSize = CdsType.bodySm)
        }
        if (busy && error.isBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = CdsText.secondary)
                Text(status.ifBlank { title }, color = CdsText.primary, fontSize = CdsType.bodySm)
            }
        } else {
            HbHomeMessage(error.ifBlank { status }, error.isNotBlank())
            if (!active) Text(if (opening) "请核实车锁状态，不要重复开锁。" else "以平台确认结果为准，请刷新核实后再操作。",
                color = CdsText.secondary, fontSize = CdsType.bodySm)
        }
        if (active) {
            val pause = scene == HbScene.Paused
            val compact = LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.15f
            val tempButton: @Composable (Modifier) -> Unit = { mod ->
                CdsButton(if (pause) "继续骑行" else "临时锁车", { onTemp(pause) }, mod,
                    variant = if (pause) CdsButtonVariant.Primary else CdsButtonVariant.Secondary,
                    enabled = !busy, size = CdsButtonSize.LG)
            }
            val finishButton: @Composable (Modifier) -> Unit = { mod ->
                CdsButton("结束骑行", onReturn, mod, size = CdsButtonSize.LG, enabled = !busy,
                    variant = if (pause) CdsButtonVariant.Outline else CdsButtonVariant.Primary)
            }
            if (!pause && !ride.tempSupported) finishButton(Modifier.fillMaxWidth())
            else if (compact) {
                tempButton(Modifier.fillMaxWidth())
                finishButton(Modifier.fillMaxWidth())
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                tempButton(Modifier.weight(1f))
                finishButton(Modifier.weight(1f))
            }
        }
        CdsButton("刷新状态", onRefresh, Modifier.fillMaxWidth(), icon = CdsIcons.Refresh, enabled = !busy,
            variant = if (active) CdsButtonVariant.Ghost else CdsButtonVariant.Primary)
        if (ride.priceRule.isNotBlank()) RuleCard(ride.priceRule, false)
        val region = ride.regionLabel.takeIf { it.isNotBlank() }
        Text(listOfNotNull("订单尾号 ${ride.rideGuid.takeLast(8)}", region).joinToString("  ·  "),
            color = CdsText.secondary, fontSize = CdsType.caption)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HbCloseSheet(bikeNo: String, detail: String?, busy: Boolean, onConfirm: () -> Unit, onCancel: () -> Unit) {
    ModalBottomSheet(onDismissRequest = { if (!busy) onCancel() }, containerColor = CdsSurface.s2,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SyncSystemBarIcons()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("确认结束骑行？", fontSize = 23.sp, color = CdsText.primary, fontWeight = FontWeight.Bold)
            Text("车辆 ${bikeNo.ifBlank { "—" }} · 已通过还车位置校验", color = CdsRole.success)
            detail?.takeIf { it.isNotBlank() }?.let { Text(it, color = CdsText.primary) }
            Text("请先停稳车辆。确认后提交关锁，收到还车结果后再离开。", color = CdsText.secondary)
            CdsButton("确认还车", onConfirm, Modifier.fillMaxWidth(), size = CdsButtonSize.LG, enabled = !busy, icon = CdsIcons.Lock)
            CdsButton("取消", onCancel, Modifier.fillMaxWidth(), enabled = !busy, variant = CdsButtonVariant.Ghost)
        }
    }
}

@Composable
private fun TicketLine(label: String, value: String, color: Color = CdsText.primary) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = CdsText.secondary, fontSize = CdsType.bodySm)
        Text(value, Modifier.weight(1f).padding(start = 10.dp), color = color, textAlign = TextAlign.End,
            fontWeight = FontWeight.Medium, fontSize = CdsType.body)
    }
}

@Composable
internal fun HbRideReceipt(session: HbSession, info: HbEndInfo?, busy: Boolean, onBill: () -> Unit, onDone: () -> Unit) {
    val amount = session.amount.ifBlank { info?.amount.orEmpty() }
    val duration = session.seconds ?: info?.durationSeconds?.toLong()
    val distance = session.distance.ifBlank { info?.distance.orEmpty() }
    val (label, action) = when (session.settlement) {
        SETTLE_PAID -> "已支付" to ""
        SETTLE_CLOSED -> "订单已关闭" to ""
        SETTLE_PAYING -> "支付结果待确认" to "查询支付结果"
        SETTLE_PENDING -> "待支付" to "查看账单并支付"
        else -> "费用待确认" to "查询账单"
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScenePanel(HbScene.Done, "已成功还车", session.bikeNo)
        CdsCard(Modifier.fillMaxWidth(), radius = 24.dp) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (amount.isNotBlank()) {
                    Text("本次费用", color = CdsText.secondary, fontSize = CdsType.caption)
                    Text("¥$amount", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
                }
                if (duration != null) TicketLine("骑行时长", elapsedLabel(duration))
                if (distance.isNotBlank()) TicketLine("骑行距离", "$distance 公里")
                val stroke = CdsText.muted.copy(alpha = .5f)
                Canvas(Modifier.fillMaxWidth().height(1.dp)) {
                    drawLine(stroke, Offset.Zero, Offset(size.width, 0f), strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
                }
                TicketLine("订单尾号", session.rideGuid.takeLast(8))
                TicketLine("结算状态", label, when (session.settlement) {
                    SETTLE_PAID -> CdsRole.success
                    SETTLE_CLOSED -> CdsText.secondary
                    else -> CdsRole.warning
                })
                if (action.isNotEmpty()) CdsButton(action, onBill, Modifier.fillMaxWidth(), enabled = !busy, size = CdsButtonSize.LG)
            }
        }
        CdsButton("返回骑行首页", onDone, Modifier.fillMaxWidth(), enabled = !busy, variant = CdsButtonVariant.Outline)
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun RideDashboardPreview() {
    HbRideDashboard(HbSession("preview", bikeNo = "0000000000", tempSupported = true,
        startedAtWall = System.currentTimeMillis() - 756000), false, "", "", {}, {}, {})
}

@Preview(showBackground = true, widthDp = 320, fontScale = 1.3f)
@Composable
private fun RideReceiptPreview() {
    HbRideReceipt(HbSession("preview", phase = PHASE_ENDED, settlement = SETTLE_PAYING,
        amount = "2.00", seconds = 756, distance = "2.35"), null, false, {}, {})
}
