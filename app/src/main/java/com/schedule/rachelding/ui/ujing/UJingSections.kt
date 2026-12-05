package com.schedule.rachelding.ui.ujing

import com.schedule.rachelding.ui.theme.Hairline
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

import kotlinx.coroutines.launch
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.Notifications
import com.schedule.rachelding.ui.common.emilTap
import com.schedule.rachelding.ui.common.rememberEmilEnter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.Shower
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.ujing.UJingApi
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.IsDark

// ── 饮水 ─────────────────────────────────────────────────────────────────

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.UJingWaterSection(
    s: UJingUiState,
    model: UJingViewModel,
) {
    if (!s.loggedIn) {
        UJingNeedLogin(model::openLogin)
        return
    }

    // 长按已绑定的格子 → 打开设备设置（改名 / 换位 / 解绑）
    var editingSlot by remember { mutableStateOf<WaterSlot?>(null) }

    // 设备选择
    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.WaterDrop, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            // 设备槽由扫码绑定，不再写死楼栋与机器
            Text("饮水机", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            Spacer(Modifier.weight(1f))
            UJingScanChip("扫码绑定") { model.requestScan(UJingTab.Water) }
        }
        Spacer(Modifier.height(12.dp))
        // 两格，空着就等扫码绑定；长按已绑的格子解除绑定
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            s.waterSlots.take(2).forEach { slot ->
                if (slot.cd.isBlank()) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else com.schedule.rachelding.ui.theme.FillSubtle)
                            .clickable { model.requestScan(UJingTab.Water) }
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Outlined.QrCodeScanner, null,
                            tint = UJingInk, modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("扫码绑定", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = UJingInk)
                        Text("扫码后绑定到这一格", fontSize = 10.sp, color = InkGray)
                    }
                } else {
                    val selected = slot.cd == s.waterSelectedCd
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) UJingSoft
                                else if (IsDark) Color.White.copy(alpha = 0.05f)
                                else com.schedule.rachelding.ui.theme.FillSubtle
                            )
                            .pointerInput(slot.cd) {
                                detectTapGestures(
                                    onTap = { model.selectWaterDevice(slot.cd) },
                                    onLongPress = { editingSlot = slot },
                                )
                            }
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            slot.label, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            color = if (selected) UJingInk else InkDark,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(slot.cd.takeLast(4), fontSize = 10.sp, color = InkGray)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("长按已绑定的格子可以解绑", fontSize = 10.sp, color = InkGray)
        Spacer(Modifier.height(14.dp))
        UJingPrimaryButton(
            text = if (s.waterBusy) "正在启动…" else "启动取水",
            busy = s.waterBusy,
            onClick = { model.startWater() },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "启动后接水即可，费用按实际取水量结算",
            fontSize = 11.sp, color = InkGray,
        )
    }

    editingSlot?.let { slot ->
        var name by remember(slot.cd) { mutableStateOf(slot.label) }
        val boundCount = s.waterSlots.count { it.cd.isNotBlank() }
        com.schedule.rachelding.ui.common.AppAlertDialog(
            onDismissRequest = { editingSlot = null },
            title = { Text("设备设置", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text("名称") },
                        supportingText = { Text("默认是设备编号，改成「楼下凉水」这种更好认") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    WaterSlotMenuRow(
                        title = "和另一格换位置",
                        subtitle = if (boundCount >= 2) "两个格子左右对调" else "先绑两台才有得换",
                        enabled = boundCount >= 2,
                    ) {
                        model.swapWaterSlots()
                        editingSlot = null
                    }
                    WaterSlotMenuRow(
                        title = "解绑这台设备",
                        subtitle = "从格子里移除，历史订单不受影响",
                        danger = true,
                    ) {
                        model.unbindWaterSlot(slot.cd)
                        editingSlot = null
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    model.renameWaterSlot(slot.cd, name)
                    editingSlot = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingSlot = null }) { Text("取消") }
            },
        )
    }

    if (s.waterStatusText.isNotBlank()) {
        Spacer(Modifier.height(12.dp))
        UJingCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, tint = UJingInk, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text(s.waterStatusText, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = InkDark)
            }
            if (s.waterResultText.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(s.waterResultText, fontSize = 12.sp, color = InkMid)
            }
            if (s.waterTiming.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                // 取水链路各段耗时：慢的时候一眼看出是切主体/下单/还是平台没回状态
                Text(s.waterTiming, fontSize = 10.sp, color = InkGray)
            }
            if (s.waterOrderId.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("订单号 ${s.waterOrderId}", fontSize = 10.sp, color = InkGray)
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    UJingHint("启动后直接接水即可，无需在设备上刷卡，也无需选择水温。")
    Spacer(Modifier.height(10.dp))
    UJingOrdersEntry(UJingTab.Water) { model.openOrders(UJingTab.Water) }
    UJingMessage(s.message)
}

// ── 洗浴 ─────────────────────────────────────────────────────────────────

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.UJingShowerSection(
    s: UJingUiState,
    model: UJingViewModel,
) {
    if (!s.loggedIn) {
        UJingNeedLogin(model::openLogin)
        return
    }

    val sh = s.shower
    var showPlaces by remember { mutableStateOf(false) }

    if (showPlaces) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showPlaces = false },
            title = { Text("选择浴室", fontWeight = FontWeight.SemiBold) },
            text = {
                // 全校 45 家：必须能滚，否则只露出前十几家
                Column(
                    Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    s.showerPlaces.forEach { place ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showPlaces = false
                                    model.selectShowerPlace(place.id)
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                place.name,
                                fontSize = 14.sp,
                                color = if (place.id == s.shower.storeId) UJingInk else InkDark,
                                fontWeight = if (place.id == s.shower.storeId) FontWeight.Medium else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (place.free >= 0) {
                                    "空闲 ${place.free}" + if (place.total > 0) " / 共 ${place.total}" else ""
                                } else "",
                                fontSize = 12.sp, color = InkGray,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPlaces = false }) { Text("关闭") }
            },
        )
    }

    // 状态卡
    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Shower, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text(
                if (sh.active) "洗浴进行中" else "未激活",
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = if (sh.active) UJingInk else InkDark,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "剩余 %d:%02d".format(sh.ttlSeconds / 60, sh.ttlSeconds % 60),
                fontSize = 12.sp, color = InkMid,
            )
        }
        // 浴室：官方 App 这里是「浴室列表」，我们也给一个可切换入口
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("浴室", fontSize = 11.sp, color = InkGray)
            Spacer(Modifier.width(8.dp))
            Text(
                s.shower.storeName.ifBlank { "未选择" },
                fontSize = 12.sp, fontWeight = FontWeight.Medium, color = InkDark,
                modifier = Modifier.weight(1f), maxLines = 1,
            )
            Text(
                if (s.showerPlaces.isEmpty()) "刷新" else "切换",
                fontSize = 12.sp, color = UJingInk,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        if (s.showerPlaces.isEmpty()) model.loadShower() else showPlaces = true
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        /*
         * 这里必须始终占位，不能条件渲染。
         *
         * 之前写的是 if (storeName.isNotBlank() || free+busy+fault > 0) { ... }，
         * 数据没回来时这段高度是 0，回来后突然撑高约 70dp，
         * 把下方「用水码」整块顶下去，滚动位置被重算，
         * 表现出来就是下滑时「回抽一下」。
         *
         * 现在改成常驻，数据未到时用占位符，高度基本稳定。
         */
        val loaded = sh.storeName.isNotBlank() || sh.free + sh.busy + sh.fault > 0
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UJingStatChip("空闲", if (loaded) sh.free.toString() else "—", UJingInk)
            UJingStatChip("使用中", if (loaded) sh.busy.toString() else "—", InkDark)
            UJingStatChip("故障", if (loaded) sh.fault.toString() else "—", InkGray)
        }
        Spacer(Modifier.height(8.dp))
        // 门店名也用固定高度占位，避免加载完成时二次跳动
        Text(
            sh.storeName.ifBlank { if (s.showerBusy) "正在获取门店…" else " " },
            fontSize = 11.sp,
            color = InkGray,
            maxLines = 1,
        )
        Spacer(Modifier.height(10.dp))
        UJingSecondaryButton("刷新状态") { model.loadShower() }
    }

    // 用水码
    Spacer(Modifier.height(12.dp))
    UJingCard {
        UJingSectionTitle("用水码")
        var input by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (IsDark) Color.White.copy(alpha = 0.06f) else com.schedule.rachelding.ui.theme.FillFaint)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    if (sh.code8.isNotBlank()) sh.code8 else "未设置",
                    fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = if (sh.code8.isNotBlank()) InkDark else InkGray,
                    letterSpacing = 3.sp,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "修改用水码（6 位数字，服务端会自动补齐 8 位）",
            fontSize = 11.sp, color = InkGray,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UJingCodeField(
                value = input,
                onValueChange = { input = it.filter(Char::isDigit).take(6) },
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.width(88.dp)) {
                UJingPrimaryButton("保存", enabled = input.length == 6 && !s.showerBusy) {
                    model.setShowerCode(input)
                    input = ""
                }
            }
        }
    }

    // 激活控制
    Spacer(Modifier.height(12.dp))
    UJingCard {
        UJingSectionTitle(if (sh.active) "已激活" else "激活洗浴")
        if (sh.active) {
            Text(
                "当前用水码已激活，剩余 %d 分钟".format(sh.ttlSeconds / 60),
                fontSize = 12.sp, color = InkMid,
            )
            Spacer(Modifier.height(12.dp))
            UJingPrimaryButton("取消激活", busy = s.showerBusy, color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger) {
                model.cancelShower()
            }
        } else {
            UJingPrimaryButton("激活 2 小时", busy = s.showerBusy) {
                model.activateShower(2)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "激活后到浴室输入用水码即可出水；这个学校的机器只认 2 小时一档",
                fontSize = 11.sp, color = InkGray,
            )
        }
    }

    // 余额不足时的充值入口。洗浴按小时预扣，余额常见瓶颈就在这里。
    Spacer(Modifier.height(12.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(UJingSoft)
            .clickable { model.openRecharge() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("余额充值", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = UJingInk)
            Text(
                if (s.balanceFen >= 0) "当前 ￥%.2f · 扫码支付即时到账".format(s.balanceFen / 100.0)
                else "扫码支付即时到账",
                fontSize = 10.sp, color = InkMid,
            )
        }
        Text("去充值", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = UJingInk)
    }

    Spacer(Modifier.height(10.dp))
    UJingOrdersEntry(UJingTab.Shower) { model.openOrders(UJingTab.Shower) }

    UJingMessage(s.message)
}

@Composable
private fun UJingCodeField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = androidx.compose.ui.text.TextStyle(
            fontSize = 16.sp, color = InkDark, letterSpacing = 4.sp,
            fontWeight = FontWeight.Medium,
        ),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(UJingInk),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (IsDark) Color.White.copy(alpha = 0.06f) else com.schedule.rachelding.ui.theme.FillFaint)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text("输入 6 位数字", fontSize = 13.sp, color = InkGray)
                }
                inner()
            }
        },
    )
}

// ── 吹风 ─────────────────────────────────────────────────────────────────

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.UJingDryerSection(
    s: UJingUiState,
    model: UJingViewModel,
) {
    if (!s.loggedIn) {
        UJingNeedLogin(model::openLogin)
        return
    }

    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Air, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text("吹风机", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            Spacer(Modifier.weight(1f))
            UJingScanChip("扫码") { model.requestScan(UJingTab.Dryer) }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (s.dryerHubId.isBlank()) "还没绑定机柜，点上面扫码"
            else "机柜 ${s.dryerHubId.takeLast(6)} · 左右机同一个码",
            fontSize = 11.sp, color = InkGray,
        )
        Spacer(Modifier.height(12.dp))

        /*
         * 设备卡必须始终占位，不能「一行文字 → 两个大方块」切换。
         *
         * 之前加载中只渲染一行 12sp 文字（约 16dp），数据回来换成两个
         * padding 16dp 的设备卡（约 90dp），高度暴涨把下面内容顶走，
         * 滚动位置重算就表现为「回抽一下」。
         *
         * 现在加载中和加载完成都用同样布局的占位卡，高度基本不变。
         */
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val units = if (s.dryers.isEmpty()) {
                listOf(DryerUnit("", 1, "扫码绑定吹风机", -1, ""))
            } else {
                s.dryers
            }
            units.forEach { unit ->
                val placeholder = unit.subDeviceId.isBlank()
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                unit.busy -> if (IsDark) Color(0xFF2E2426) else Color(0xFFFBEDEC)
                                else -> if (IsDark) Color.White.copy(alpha = 0.05f) else com.schedule.rachelding.ui.theme.FillSubtle
                            }
                        )
                        .clickable(enabled = !s.dryerBusy) {
                            // 没绑机柜时，这块就是绑定入口；绑好之后才是「选设备启动」
                            if (placeholder) model.requestScan(UJingTab.Dryer)
                            else if (unit.idle) model.loadDryerModels(unit)
                        }
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        unit.name, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = when {
                            placeholder -> InkGray
                            unit.idle -> UJingInk
                            else -> InkMid
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when {
                            placeholder -> if (s.dryerBusy) "获取中…" else "左右机同一个码，扫一次即可"
                            // status==-1：这次没查到状态。最常见的原因是
                            // 不在设备附近（BLE 状态由设备上报）或网络抖动。
                            unit.status == -1 -> "状态未知"
                            // status=3 但 orderId=0：没人下单占用，只是状态没刷新。
                            // 不写「占用」——那会让人以为真有人在用。
                            unit.stuckBusy -> "状态待确认"
                            unit.busy -> "使用中"
                            unit.idle -> "空闲 · 点击启动"
                            else -> "不可用"
                        },
                        fontSize = 10.sp,
                        color = when {
                            placeholder -> InkGray
                            // 「状态待确认」只是没拿到最新值，不是故障，
                            // 所以用比正文更淡的中性灰，不用任何警示色。
                            unit.stuckBusy -> InkGray
                            unit.idle -> UJingInk
                            else -> InkGray
                        },
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        UJingSecondaryButton("刷新设备状态") { model.loadDryers() }

        // BLE 现场测试：默认折叠。
        //
        // 这两个按钮是开发期排查用的（确认能不能扫到机柜、握手/收帧是否正常），
        // 正常使用吹风机完全用不到；一直摆在主界面会让人以为是必须步骤。
        // 收到「设备诊断」折叠区里，需要时再展开。
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var showDiag by remember { mutableStateOf(false) }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { showDiag = !showDiag }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "设备诊断",
                fontSize = 11.sp,
                color = InkMid,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (showDiag) "收起" else "展开",
                fontSize = 11.sp,
                color = InkGray,
            )
        }

        if (showDiag) {
        UJingSecondaryButton("扫描附近蓝牙（测试）") { model.scanBleAround(ctx) }
        if (s.bleScanResult.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                s.bleScanResult,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                color = InkMid,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (IsDark) Color.White.copy(alpha = 0.05f) else com.schedule.rachelding.ui.theme.FillSubtle)
                    .padding(10.dp),
            )
        }

        // 全链路诊断：扫描→连接→握手→取帧→写入
        Spacer(Modifier.height(8.dp))
        UJingSecondaryButton("BLE 全链路诊断") { model.runBleDiagnose(ctx) }
        if (s.bleState.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(s.bleState, fontSize = 10.sp, color = UJingInk)
        }
        if (s.bleLog.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                s.bleLog,
                fontSize = 9.sp,
                lineHeight = 13.sp,
                color = InkMid,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (IsDark) Color.White.copy(alpha = 0.05f) else com.schedule.rachelding.ui.theme.FillSubtle)
                    .padding(10.dp),
            )
        }

        }   // end showDiag

        // 说明只在「确实查到状态、且该子设备残留占用」时出现。
        // 查不到状态（status==-1）不触发 —— 那种情况下这条说明纯属误导。
        val stuckUnits = s.dryers.filter { it.stuckBusy && it.status != -1 }
        if (stuckUnits.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            UJingHint(
                stuckUnits.joinToString("、") { it.name } +
                    " 的状态暂时读不到。机柜状态靠蓝牙实时上报，" +
                    "手机离得远时拿不到最新值，会停留在上次记录。" +
                    "走到设备旁边点「刷新设备状态」即可更新。"
            )
        }
    }

    if (s.dryerOrderId.isNotBlank()) {
        Spacer(Modifier.height(12.dp))
        UJingCard {
            Text(
                if (s.dryerPayOrderInfo.isNotBlank()) "等待支付" else "订单已创建",
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkDark,
            )
            Spacer(Modifier.height(4.dp))
            Text("订单号 ${s.dryerOrderId}", fontSize = 11.sp, color = InkGray)
            Text(
                if (s.dryerPayOrderInfo.isNotBlank()) "请在支付宝完成付款后返回"
                else "付款成功后即可启动设备",
                fontSize = 10.sp, color = InkGray,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }

    // 建单成功后自动拉起支付宝（与充值走同一套 PayTask）
    val dryCtx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(s.dryerPayOrderInfo) {
        if (s.dryerPayOrderInfo.isBlank()) return@LaunchedEffect
        val act = dryCtx as? android.app.Activity ?: return@LaunchedEffect
        UJingPay.payAlipay(act, s.dryerPayOrderInfo) { ok, msg ->
            model.onDryerPaid(ok, msg, dryCtx)
        }
    }

    // 启动过程日志（付款后连 BLE、取指令、写入设备）
    if (s.dryerLaunchLog.isNotBlank()) {
        Spacer(Modifier.height(10.dp))
        Text(
            s.dryerLaunchLog,
            fontSize = 9.sp,
            lineHeight = 13.sp,
            color = InkMid,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 200.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (IsDark) Color.White.copy(alpha = 0.05f) else com.schedule.rachelding.ui.theme.FillSubtle)
                .padding(10.dp),
        )
    }

    Spacer(Modifier.height(10.dp))
    UJingOrdersEntry(UJingTab.Dryer) { model.openOrders(UJingTab.Dryer) }

    UJingMessage(s.message)
}

// ── 洗衣 ─────────────────────────────────────────────────────────────────

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.UJingWasherSection(
    s: UJingUiState,
    model: UJingViewModel,
) {
    if (!s.loggedIn) {
        UJingNeedLogin(model::openLogin)
        return
    }

    // ── 当前洗衣（有在跑的单才显示）：直达进度页
    if (s.washerRunning != null) {
        UJingCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.LocalLaundryService, null, tint = UJingInk, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Column(Modifier.weight(1f)) {
                    Text("洗衣进行中", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Text(
                        listOfNotNull(
                            s.washerRunning.storeName.ifBlank { null },
                            s.washerRunning.deviceNo.ifBlank { null },
                            s.washerRunning.workModel.ifBlank { null },
                        ).joinToString(" · "),
                        fontSize = 10.sp,
                        color = InkGray,
                    )
                }
                Text(
                    if (s.washerRunning.remainTime > 0)
                        "%d:%02d".format(s.washerRunning.remainTime / 60, s.washerRunning.remainTime % 60)
                    else s.washerRunning.statusRemark.ifBlank { "查看" },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = UJingInk,
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(UJingInk.copy(alpha = 0.10f))
                    .clickable { model.openWasherOrder() }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("查看进度 / 启动 / 取消", fontSize = 12.sp, color = UJingInk)
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    // ── 附近洗衣房：官方叫 store，按定位拉 2 公里内的店 ──
    val ctx = LocalContext.current
    // ★ 不再依赖定位：直接按楼栋枚举全校门店，定位只用来算显示用的距离
    val refreshNearby: () -> Unit = { model.loadCampusStores(force = true) }
    LaunchedEffect(Unit) {
        // 进页面不强制刷新：有缓存就直接铺，30 分钟内不发请求
        if (!s.washerStoresLoaded && !s.washerStoresBusy) model.loadCampusStores()
    }

    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.LocationOn, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text("全校洗衣房", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            Spacer(Modifier.weight(1f))
            if (s.washerStoresBusy) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = UJingInk)
            } else {
                Text(
                    "刷新",
                    fontSize = 12.sp,
                    color = UJingInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { refreshNearby() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (s.washerStores.isEmpty()) {
            UJingHint(
                if (s.washerLocating || s.washerStoresBusy) "正在拉取全校洗衣房…"
                else "点「刷新」拉取全校门店；长按可收藏，收藏会置顶",
            )
        } else {
            // 我们实际用的坐标：小字显示，方便和官方 App 对照
            if (s.washerLat != 0.0 && s.washerLon != 0.0) {
                Text(
                    "定位 %.5f, %.5f".format(s.washerLat, s.washerLon) +
                        if (s.washerLocationAccuracyM > 0) " · ±${s.washerLocationAccuracyM.toInt()}m" else "",
                    fontSize = 9.sp,
                    color = InkGray.copy(alpha = 0.75f),
                )
                Spacer(Modifier.height(4.dp))
            }

            // 定位质量提示：精度差 / 点太旧 / 只给了「大致位置」都直说
            val poorAccuracy = s.washerLocationAccuracyM > 120f
            val stale = s.washerLocationAgeMs > 5 * 60_000L
            if (poorAccuracy || stale) {
                Text(
                    buildString {
                        run {
                            append("定位")
                            if (s.washerLocationAccuracyM > 0) append(" ±${s.washerLocationAccuracyM.toInt()} 米")
                            if (stale) append("，取自 ${s.washerLocationAgeMs / 60_000} 分钟前")
                            append("，可能不准；到窗边点「刷新」再试")
                        }
                    },
                    fontSize = 10.sp,
                    color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger,
                    lineHeight = 14.sp,
                )
                Spacer(Modifier.height(6.dp))
            }
            // 楼栋筛选：店名前两个字就是楼栋（东苑 / 西苑 / 南苑 …）
            val blocks = s.washerStores.map { it.name.take(2) }.filter { it.isNotBlank() }.distinct()
            if (blocks.size > 1) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("全部" to "").plus(blocks.map { it to it }).forEach { (label, key) ->
                        val on = (s.washerStoreFilter.isEmpty() && key.isEmpty()) || s.washerStoreFilter == key
                        Text(
                            label,
                            fontSize = 11.sp,
                            color = if (on) Color.White else InkMid,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) UJingFill else Color.Transparent)
                                .border(
                                    0.5.dp,
                                    if (on) UJingInk else Hairline,
                                    RoundedCornerShape(50),
                                )
                                .clickable { model.setWasherStoreFilter(key) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            val favStores = s.washerStores.filter { it.id in s.washerFavs }
            // 距离可能不准（室内定位），所以普通列表按店名排序：
            // 同楼栋的会排在一起，东苑就在东苑那一段，不会因为错误的距离把西苑顶上来
            val otherStores = s.washerStores
                .filter { it.id !in s.washerFavs }
                .filter { s.washerStoreFilter.isEmpty() || it.name.startsWith(s.washerStoreFilter) }
                .sortedWith(compareBy({ it.name.take(2) }, { it.name }))
            // 默认折叠：只留收藏的店，不「先凑三家」。
            // 展开才显示其余全部 —— 折叠态本来就该是一份干净的常驻清单。
            // 铃铛状态存在 SharedPreferences，不在 Compose 里；
            // 用这个 tick 手动触发重组，切换后按钮能立刻变样
            var watchTick by remember { mutableStateOf(0) }
            val watchingStoreId = remember(watchTick) {
                com.schedule.rachelding.notify.WasherWatch.idleStoreId(ctx)
            }
            val haptic = LocalView.current
            val onLong: (String) -> Unit = { id ->
                runCatching {
                    haptic.performHapticFeedback(
                        android.view.HapticFeedbackConstants.LONG_PRESS,
                        android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
                    )
                }
                model.toggleWasherFav(id)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (favStores.isNotEmpty()) {
                    Text(
                        "收藏",
                        fontSize = 10.sp,
                        color = InkGray,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                    favStores.forEach { st ->
                        WasherStoreRow(
                            st = st, fav = true, showDistance = s.washerLat != 0.0,
                            watching = watchingStoreId == st.id,
                            onToggleWatch = {
                                if (watchingStoreId == st.id)
                                    com.schedule.rachelding.notify.WasherWatch.stop(ctx)
                                else com.schedule.rachelding.notify.WasherWatch.startIdleWatch(ctx, st.id, st.name, 1)
                                watchTick++
                            },
                            onLongClick = { onLong(st.id) },
                        ) {
                            model.openWasherStore(st)
                        }
                    }
                    if (otherStores.isNotEmpty()) Spacer(Modifier.height(2.dp))
                }

                // 折叠时不渲染其它店（只留上面的收藏）；
                // 展开才整段放进来，过渡动画保持不变。
                if (!s.washerStoresExpanded && favStores.isEmpty() && otherStores.isNotEmpty()) {
                    Text(
                        "长按洗衣房可收藏，收藏的会一直留在这",
                        fontSize = 11.sp,
                        color = InkGray,
                        modifier = Modifier.padding(start = 2.dp, top = 2.dp),
                    )
                }

                AnimatedVisibility(
                    visible = s.washerStoresExpanded && otherStores.isNotEmpty(),
                    enter = expandVertically(
                        animationSpec = tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durBase),
                    ) + fadeIn(tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durBase)),
                    exit = shrinkVertically(
                        animationSpec = tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durFast),
                    ) + fadeOut(tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durFast)),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        otherStores.forEach { st ->
                            WasherStoreRow(
                                st = st, fav = false, showDistance = s.washerLat != 0.0,
                                watching = watchingStoreId == st.id,
                                onToggleWatch = {
                                    if (watchingStoreId == st.id)
                                        com.schedule.rachelding.notify.WasherWatch.stop(ctx)
                                    else com.schedule.rachelding.notify.WasherWatch.startIdleWatch(ctx, st.id, st.name, 1)
                                    watchTick++
                                },
                                onLongClick = { onLong(st.id) },
                            ) {
                                model.openWasherStore(st)
                            }
                        }
                    }
                }

                if (otherStores.isNotEmpty()) {
                    Text(
                        if (s.washerStoresExpanded) "收起"
                        else "展开全部 ${otherStores.size} 家",
                        fontSize = 11.sp,
                        color = UJingInk,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { model.toggleWasherStoresExpanded() }
                            .padding(vertical = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                if (s.washerStoresMore) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !s.washerStoresLoadingMore) {
                                model.loadCampusStores(force = true)
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (s.washerStoresLoadingMore) "加载中…" else "加载更多",
                            fontSize = 11.sp,
                            color = UJingInk,
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(10.dp))

    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.LocalLaundryService, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text("洗衣机", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (s.washerDeviceId.isBlank()) "扫描洗衣机上的二维码开始"
            else "设备 ${s.washerDeviceId}",
            fontSize = 12.sp, color = if (s.washerDeviceId.isBlank()) InkGray else InkMid,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) {
                UJingOldStyleScanButton("扫描洗衣机二维码") { model.requestScan(UJingTab.Washer) }
            }
        }
        Spacer(Modifier.height(10.dp))
        UJingHint("洗衣机需扫描机身二维码；扫码后选择套餐并下单，再到机器上确认启动。")

        if (s.washerDeviceId.isNotBlank() && s.washerPrograms.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            UJingSectionTitle("选择套餐")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                s.washerPrograms.forEach { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else com.schedule.rachelding.ui.theme.FillSubtle)
                            .clickable(enabled = !s.washerBusy) { model.startWasher(p) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = InkDark)
                            Text("${p.minutes} 分钟", fontSize = 10.sp, color = InkGray)
                        }
                        Text(
                            "￥%.2f".format(p.basePriceFen / 100.0),
                            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = UJingInk,
                        )
                    }
                }
            }
        }
    }

    if (s.washerOrderId.isNotBlank()) {
        Spacer(Modifier.height(12.dp))
        UJingCard {
            Text("已下单", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            Spacer(Modifier.height(4.dp))
            Text("订单号 ${s.washerOrderId}", fontSize = 11.sp, color = InkGray)
        }
    }

    Spacer(Modifier.height(10.dp))
    UJingOrdersEntry(UJingTab.Washer) { model.openOrders(UJingTab.Washer) }

    UJingMessage(s.message)
}

/** 最近一次已知位置：三家 provider 里挑最新的一条，不主动唤醒 GPS */
private fun lastKnownLatLon(ctx: Context): Pair<Double, Double>? {
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    var best: android.location.Location? = null
    listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER,
    ).forEach { p ->
        val l = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: return@forEach
        if (best == null || l.time > best!!.time) best = l
    }
    return best?.let { it.latitude to it.longitude }
}

/** 附近洗衣房的一行：店名 / 校区 / 空闲胶囊 / 距离；长按收藏 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@androidx.compose.runtime.Composable
private fun WasherStoreRow(
    st: WasherStore,
    fav: Boolean,
    showDistance: Boolean = true,
    watching: Boolean = false,
    onToggleWatch: () -> Unit = {},
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    // emil：入场 0.98→1 + 淡入，收藏/展开时新出现的行不会硬蹦出来
    val enter = rememberEmilEnter(0, key = st.id)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = enter
                val sc = 0.98f + 0.02f * enter
                scaleX = sc
                scaleY = sc
            }
            .clip(RoundedCornerShape(14.dp))
            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else com.schedule.rachelding.ui.theme.FillSubtle)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (fav) {
                    Text("★", fontSize = 10.sp, color = Color(0xFFE0A02E))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    st.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkDark,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(st.campus, fontSize = 10.sp, color = InkGray, maxLines = 1)
                st.tags.forEach { t -> StoreTagChip(t) }
            }
        }
        if (showDistance) {
            Spacer(Modifier.width(8.dp))
            Text("${"%.2f".format(st.distanceKm)}km", fontSize = 11.sp, color = InkGray)
        }
        // 盯这家：空出机器就通知（前台服务，最多 2 小时）
        Box(
            Modifier
                .size(28.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (watching) UJingInk.copy(alpha = 0.12f) else Color.Transparent)
                .emilTap(onTap = onToggleWatch),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                androidx.compose.material.icons.Icons.Outlined.Notifications,
                "盯这家",
                tint = if (watching) UJingInk else InkGray.copy(alpha = 0.7f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

/** 空闲/总数小胶囊：有闲机用品牌色描边，没有就灰掉 */
@androidx.compose.runtime.Composable
private fun StoreTagChip(t: WasherStoreTag) {
    val ink = if (t.idle > 0) UJingInk else InkGray
    Text(
        "${t.name} ${t.idle}/${t.total}",
        fontSize = 9.sp,
        color = ink,
        maxLines = 1,
        modifier = Modifier
            .border(0.5.dp, ink.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** 设备设置弹窗里的一行动作：整行可点，按下有 emil 的轻微回弹 */
@Composable
private fun WaterSlotMenuRow(
    title: String,
    subtitle: String,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .emilTap(enabled = enabled, onTap = onClick)
            .padding(vertical = 10.dp),
    ) {
        Text(
            title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = when {
                !enabled -> InkGray
                danger -> com.schedule.rachelding.ui.theme.cds.CdsRole.danger
                else -> InkDark
            },
        )
        Spacer(Modifier.height(2.dp))
        Text(subtitle, fontSize = 11.sp, color = InkGray, lineHeight = 15.sp)
    }
}
