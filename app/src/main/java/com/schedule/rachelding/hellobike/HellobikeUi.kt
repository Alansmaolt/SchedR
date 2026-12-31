package com.schedule.rachelding.hellobike

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.schedule.rachelding.data.ujing.LocationProbe
import com.schedule.rachelding.ui.common.MainDockInset
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.service.ServiceAccountCard
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonSize
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsCard
import com.schedule.rachelding.ui.theme.cds.CdsField
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.math.roundToInt

/**
 * 哈啰单车。
 *
 * @param embedded 嵌在「服务」页里：不吃状态栏 / 导航栏，底部让出主底栏，
 *                 大标题让给服务页，账号改成和 U净 同一套账号模块。
 */
@Composable
fun HellobikeScreen(
    onClose: () -> Unit,
    startScan: Boolean = false,
    embedded: Boolean = false,
    /** 外部（首页「扫码骑车」）已经扫到的车码：进页后直接走开锁预检 */
    initialCode: String? = null,
) {
    HellobikeScreenImpl(startScan, onClose, embedded, initialCode)
}

private data class HomeRideBill(val owner: String, val guid: String, val detail: HbPayDetail)
private enum class HomePermission { Scan, Manual, Sms, Wallet }

private data class CloseProof(
    val checkedAtElapsed: Long,
    val region: HbRegion,
    val position: HbPosition,
    val detail: String?,
)

@Composable
private fun HellobikeScreenImpl(startScan: Boolean, onClose: () -> Unit, embedded: Boolean, initialCode: String? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { HbStore(ctx) }
    val client = remember { HbClient(ctx) }

    var account by remember { mutableStateOf(store.account()) }
    var region by remember { mutableStateOf(store.region()) }
    var sessions by remember { mutableStateOf(store.sessions(account?.userGuid.orEmpty())) }
    var ride by remember { mutableStateOf(sessions.firstOrNull { it.riding }) }
    var precheck by remember { mutableStateOf<HbPrecheck?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var startScanPending by remember { mutableStateOf(startScan) }
    /** 首页直接扫码带进来的车码：等账号就绪后直接走预检 */
    var codeSeed by remember { mutableStateOf(initialCode.orEmpty()) }

    // 登录
    var phone by remember { mutableStateOf(account?.phone.orEmpty()) }
    var smsCode by remember { mutableStateOf("") }
    var smsSent by remember { mutableStateOf(false) }
    var cd by remember { mutableStateOf(0) }
    var loginGuid by remember { mutableStateOf(UUID.randomUUID().toString()) }

    // 滑块
    var slider by remember { mutableStateOf<HbSlider?>(null) }
    var sliderChallenge by remember { mutableStateOf<String?>(null) }

    // 车号输入 / 还车确认
    var bikeInput by remember { mutableStateOf("") }
    var closeProof by remember { mutableStateOf<CloseProof?>(null) }
    // 服务端 skipConfirm：校验通过后自动提交关锁（财小通口径）
    var autoClose by remember { mutableStateOf(false) }
    var endedInfo by remember { mutableStateOf<HbEndInfo?>(null) }
    // 只在刚还车或用户主动选择历史记录时展开小票；不读全局上一单来推测账号。
    var receiptGuid by remember { mutableStateOf("") }
    var showManual by remember(account?.userGuid) { mutableStateOf(false) }
    var walletCards by remember(account?.userGuid) {
        mutableStateOf(account?.userGuid?.let(store::userCards))
    }
    var showCards by remember { mutableStateOf(false) }
    var showAccounts by remember { mutableStateOf(false) }
    var accounts by remember { mutableStateOf(store.accounts()) }
    var rideBillBusy by remember { mutableStateOf(false) }
    var checkout by remember { mutableStateOf<HomeRideBill?>(null) }

    LaunchedEffect(cd) {
        if (cd > 0) {
            delay(1000)
            cd -= 1
        }
    }

    /** 重新读多会话表（当前账号）：ride 取第一条进行中的会话 */
    fun reloadSessions() {
        val guid = account?.userGuid.orEmpty()
        val list = store.sessions(guid)
        sessions = list
        ride = list.firstOrNull { it.riding }
    }

    fun fail(e: Throwable) {
        if (e is HbException && e.loginExpired) {
            store.clearAccount()
            account = store.account()
            checkout = null
            receiptGuid = ""
            showAccounts = false
            showCards = false
            endedInfo = null
            closeProof = null
            autoClose = false
            accounts = store.accounts()
            ride = null
            precheck = null
            reloadSessions()
            error = "登录已失效，请重新登录：${e.message ?: ""}"
        } else {
            error = e.message ?: e.javaClass.simpleName
        }
    }

    suspend fun freshPosition(): HbPosition {
        // 先用系统缓存点（毫秒级，90 秒内可用）；过期/没有才等新点，最长 4 秒（之前最长 15~27 秒）
        val quick = runCatching { LocationProbe.peek(ctx) }.getOrNull()
            ?.takeIf { it.ageMs <= 90_000 && !it.isMock }
        val fix = quick ?: runCatching {
            withTimeoutOrNull(4_000) { withContext(Dispatchers.IO) { LocationProbe.fix(ctx) } }
        }.getOrNull() ?: throw HbException("获取定位失败：请检查定位权限与定位开关")
        if (fix.isMock) throw HbException("检测到模拟定位，请关闭虚拟定位后再试")
        // 与财小通一致：只要求坐标/精度数值有效（accuracy >= 0），不卡精度门槛；
        // 过旧的点（>90 秒）才拒（室内 GPS 精度常常 100 米上下，卡 80 米会直接发不出验证码）。
        if (fix.ageMs > 90_000) throw HbException("定位数据过旧（${fix.ageMs / 1000} 秒前），请到开阔处再试")
        return HbPosition(fix.latitude, fix.longitude, fix.accuracyM, fix.ageMs)
    }

    suspend fun ensureRegion(pos: HbPosition): HbRegion {
        val r = client.regeo(pos)
        store.saveRegion(r)
        region = r
        return r
    }

    fun applyRide(info: HbRide, prev: HBRideSnapshot?): HBRideSnapshot {
        val now = System.currentTimeMillis()
        val startedAt = prev?.let { p -> p.startedAtWall.takeIf { it > 0 && p.rideGuid == info.rideGuid } }
            ?: info.seconds?.let { now - it * 1000L }
            ?: now
        return HBRideSnapshot(
            rideGuid = info.rideGuid.ifBlank { prev?.rideGuid.orEmpty() },
            ownerGuid = prev?.ownerGuid?.ifBlank { account?.userGuid.orEmpty() } ?: account?.userGuid.orEmpty(),
            bikeNo = info.bikeNo.ifBlank { prev?.bikeNo.orEmpty() },
            phase = if (prev?.phase == HbStore.PHASE_CLOSING || prev?.pendingClose == true) HbStore.PHASE_CLOSING else HbStore.PHASE_RIDING,
            settlement = prev?.settlement ?: SETTLE_UNKNOWN,
            startedAtWall = startedAt,
            priceRule = prev?.priceRule.orEmpty(),
            tempLocked = info.status == 1,
            tempSupported = info.temporaryLockSupported,
            pendingClose = prev?.pendingClose == true,
            tempMaxSeconds = if (info.status == 1) (prev?.tempMaxSeconds ?: 0) else 0,
            cityCode = region.cityCode.ifBlank { prev?.cityCode.orEmpty() },
            adCode = region.adCode.ifBlank { prev?.adCode.orEmpty() },
            regionLabel = region.label.ifBlank { prev?.regionLabel.orEmpty() },
            unlockConfirmed = prev?.unlockConfirmed ?: true,
            uncertain = false,
        )
    }

    suspend fun finishRide(acc: HbAccount, guid: String) {
        val info = if (guid.isNotBlank()) {
            runCatching { client.endInfo(acc, guid) }.getOrNull()
        } else null
        endedInfo = info
        if (guid.isNotBlank()) {
            receiptGuid = guid
            store.setLastEnded(guid)
            val prev = ride?.takeIf { it.rideGuid == guid } ?: store.sessions(acc.userGuid).firstOrNull { it.rideGuid == guid }
            store.recordEnded(
                HbEndedRide(
                    guid = guid, bikeNo = prev?.bikeNo ?: ride?.bikeNo.orEmpty(),
                    endedAt = System.currentTimeMillis(), amount = info?.amount.orEmpty(), paid = false,
                ),
            )
            // 会话状态机：结束 → 已结束（结算未知，等待查账单）
            store.saveRide(
                HBRideSnapshot(
                    rideGuid = guid,
                    ownerGuid = acc.userGuid,
                    bikeNo = prev?.bikeNo ?: ride?.bikeNo.orEmpty(),
                    phase = PHASE_ENDED,
                    settlement = SETTLE_UNKNOWN,
                    startedAtWall = prev?.startedAtWall ?: 0L,
                    endedAtWall = System.currentTimeMillis(),
                    priceRule = prev?.priceRule.orEmpty(),
                    amount = info?.amount.orEmpty(),
                    seconds = info?.durationSeconds?.toLong(),
                    distance = info?.distance.orEmpty(),
                    cityCode = region.cityCode.ifBlank { prev?.cityCode.orEmpty() },
                    adCode = region.adCode.ifBlank { prev?.adCode.orEmpty() },
                    regionLabel = region.label.ifBlank { prev?.regionLabel.orEmpty() },
                    tradeId = prev?.tradeId.orEmpty(),
                ),
            )
        }
        store.savePendingPrecheck(null)
        ride = null
        precheck = null
        reloadSessions()
        closeProof = null
        status = if (info?.amount != null) "已还车，费用 ${info.amount} 元" else "已还车"
    }

    // 归属和订单在点按时绑定，后续请求及支付回调都使用同一笔会话。
    fun endedFor(owner: String, guid: String) = sessions.firstOrNull {
        owner.isNotBlank() && it.ownerGuid == owner && it.rideGuid == guid && it.phase == PHASE_ENDED
    }

    fun openRideBill(guid: String) {
        val acc = account ?: return
        val target = endedFor(acc.userGuid, guid)
        if (guid.isBlank() || target == null) {
            error = "还没有可查询的订单"
            return
        }
        if (busy || rideBillBusy || checkout != null) return
        rideBillBusy = true
        error = ""
        scope.launch {
            try {
                status = "正在获取账单…"
                val reg = region.takeIf { it.valid }
                val tradeId = target.tradeId
                for (i in 0 until 10) {
                    val st = runCatching { client.tradeStatus(acc, reg, guid, tradeId) }.getOrNull()
                    if (st != 10) break
                    delay(2000)
                }
                val detail = client.payDetail(acc, reg, guid, tradeId)
                if (account?.userGuid != acc.userGuid || endedFor(acc.userGuid, guid) == null) return@launch
                if (detail.rideGuid != guid) {
                    status = ""
                    error = "账单与当前行程不一致，请在哈啰核对"
                    return@launch
                }
                if (detail.tradeId.isNotBlank()) {
                    store.setLastTradeId(detail.tradeId)
                    store.patchSession(guid, acc.userGuid) { it.copy(tradeId = detail.tradeId) }
                }
                when (detail.state) {
                    "paid" -> {
                        store.markEndedPaid(guid, detail.amount.orEmpty())
                        store.patchSession(guid, acc.userGuid) {
                            it.copy(settlement = SETTLE_PAID, amount = detail.amount?.takeIf { a -> a.isNotBlank() } ?: it.amount)
                        }
                        reloadSessions()
                        status = "该笔骑行已支付"
                    }
                    "closed" -> {
                        store.patchSession(guid, acc.userGuid) { it.copy(settlement = SETTLE_CLOSED) }
                        reloadSessions()
                        status = "订单已关闭，请在哈啰查看费用记录"
                    }
                    "pending" -> {
                        store.patchSession(guid, acc.userGuid) {
                            it.copy(settlement = if (it.settlement == SETTLE_PAYING) SETTLE_PAYING else SETTLE_PENDING,
                                amount = detail.amount?.takeIf { a -> a.isNotBlank() } ?: it.amount)
                        }
                        reloadSessions()
                        checkout = HomeRideBill(acc.userGuid, guid, detail)
                        status = ""
                    }
                    else -> {
                        status = ""
                        error = detail.unsupported ?: "费用尚未生成，请稍后再试"
                    }
                }
            } catch (e: Throwable) {
                fail(e)
                status = ""
            } finally {
                rideBillBusy = false
            }
        }
    }

    /** 已结束未付会话的后台静默查单（15 秒一档）：只更新会话结算状态，不弹收银台 */
    suspend fun checkEndedBillQuiet(guid: String) {
        val acc = account ?: return
        if (guid.isBlank() || busy || rideBillBusy || ride != null || checkout != null || showCards) return
        kotlinx.coroutines.coroutineScope {
            val reg = region.takeIf { it.valid }
            val tradeId = endedFor(acc.userGuid, guid)?.tradeId ?: return@coroutineScope
            val detail = runCatching { client.payDetail(acc, reg, guid, tradeId) }.getOrNull() ?: return@coroutineScope
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (account?.userGuid != acc.userGuid || detail.rideGuid != guid || checkout != null || rideBillBusy ||
                busy || ride != null || showCards || endedFor(acc.userGuid, guid)?.dismissible != false) return@coroutineScope
            if (detail.tradeId.isNotBlank()) {
                store.setLastTradeId(detail.tradeId)
                store.patchSession(guid, acc.userGuid) { it.copy(tradeId = detail.tradeId) }
            }
            when (detail.state) {
                "paid" -> {
                    store.markEndedPaid(guid, detail.amount.orEmpty())
                    store.patchSession(guid, acc.userGuid) {
                        it.copy(settlement = SETTLE_PAID, amount = detail.amount?.takeIf { a -> a.isNotBlank() } ?: it.amount)
                    }
                    reloadSessions()
                }
                "closed" -> {
                    store.patchSession(guid, acc.userGuid) { it.copy(settlement = SETTLE_CLOSED) }
                    reloadSessions()
                }
                "pending" -> {
                    store.patchSession(guid, acc.userGuid) {
                        it.copy(settlement = if (it.settlement == SETTLE_PAYING) SETTLE_PAYING else SETTLE_PENDING,
                            amount = detail.amount?.takeIf { a -> a.isNotBlank() } ?: it.amount)
                    }
                    reloadSessions()
                }
            }
        }
    }

    /** 关锁已提交后轮询订单是否结束（20 秒） */
    suspend fun pollEnded(acc: HbAccount, guid: String) {
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline) {
            delay(1500)
            val st = runCatching { client.orderStatus(acc, guid) }.getOrNull()
            if (st?.ended == true) {
                finishRide(acc, guid)
                return
            }
            // 网络异常 ≠ 无进行中骑行：只有请求成功且明确没有 rideInfo / status==2 才收尾
            val infoRes = runCatching { client.ridingInfo(acc) }
            if (infoRes.isFailure) continue
            val info = infoRes.getOrNull()
            if (info == null || info.status == 2) {
                finishRide(acc, info?.rideGuid?.ifBlank { guid } ?: guid)
                return
            }
        }
        status = "还车结果尚未确认，请点刷新或在哈啰 App 核对"
    }

    /** 以服务端状态为准刷新（打开页面 / 回前台 / 点刷新 / 骑行中定时） */
    var silentSync by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun syncFromServer(silent: Boolean = false) {
        val acc = account ?: return
        if (busy || rideBillBusy || checkout != null || showCards) return
        busy = true
        if (!silent) error = ""
        val refresh = scope.launch {
            try {
                val prev = ride
                // bikeCheck 的 103/-10003 已在 unwrap 里抛 loginExpired；不再重复调 checkAccount
                val bc = client.bikeCheck(acc)
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (account?.userGuid != acc.userGuid) return@launch
                if (bc == null) {
                    // 没有进行中的骑行；看看有没有「预校验后崩溃」留下的待对账订单
                    var recovered = false
                    val pending = store.pendingPrecheck()
                    if (pending != null && pending.orderGuid.isNotBlank()) {
                        if (!region.valid && pending.cityCode.isNotBlank() && pending.adCode.isNotBlank()) {
                            val r = HbRegion(pending.cityCode, pending.adCode, pending.regionLabel)
                            store.saveRegion(r)
                            region = r
                        }
                        val st = runCatching { client.orderStatus(acc, pending.orderGuid) }.getOrNull()
                        if (st?.ended == true) {
                            finishRide(acc, pending.orderGuid)
                        } else if (st?.unlocked == true) {
                            val info = runCatching { client.ridingInfo(acc) }.getOrNull()
                            val snap = if (info != null && info.status != 2) applyRide(info, null)
                            else HBRideSnapshot(
                                rideGuid = pending.orderGuid, ownerGuid = acc.userGuid, bikeNo = pending.bikeNo,
                                phase = HbStore.PHASE_RIDING, startedAtWall = System.currentTimeMillis(),
                                priceRule = pending.priceRule,
                                cityCode = pending.cityCode.ifBlank { region.cityCode },
                                adCode = pending.adCode.ifBlank { region.adCode },
                                regionLabel = pending.regionLabel.ifBlank { region.label },
                                unlockConfirmed = true,
                            )
                            store.saveRide(snap)
                            store.savePendingPrecheck(null)
                            ride = snap
                            recovered = true
                            status = "已恢复骑行中的订单"
                        } else {
                            // 没开成：清掉待对账记录
                            store.savePendingPrecheck(null)
                        }
                    }
                    val curRide = ride
                    if (curRide != null && !recovered) {
                        // bikeCheck 为空但本地仍有进行中会话（在哈啰 App 里还了车 / 关锁响应丢失 / 网络抖动）：
                        // 先用 order.status 确认 ended 才 finish（财小通口径）；不是 ended 就保留会话，等下一轮。
                        val st2 = runCatching { client.orderStatus(acc, curRide.rideGuid) }.getOrNull()
                        if (st2?.ended == true) {
                            finishRide(acc, curRide.rideGuid)
                        } else if (!silent) {
                            status = "骑行状态尚未确认，请稍后刷新"
                        }
                    } else if (curRide == null) {
                        if (receiptGuid.isBlank() && precheck == null) {
                            status = if (prev != null) "当前没有进行中的骑行" else ""
                            endedInfo = null
                        }
                        closeProof = null
                        reloadSessions()
                    }
                } else {
                    val info = client.ridingInfo(acc)
                    if (info == null) {
                        // ridingInfo 偶发拿不到：按 order.status 对账，不清掉本地骑行
                        val st = runCatching { client.orderStatus(acc, bc.rideGuid) }.getOrNull()
                        if (st?.ended == true) {
                            finishRide(acc, bc.rideGuid)
                        } else if (st?.unlocked == true) {
                            val now = System.currentTimeMillis()
                            val base = prev?.takeIf { it.rideGuid == bc.rideGuid }
                            val snap = HBRideSnapshot(
                                rideGuid = bc.rideGuid,
                                bikeNo = bc.bikeNo.ifBlank { base?.bikeNo.orEmpty() },
                                phase = if (base?.phase == HbStore.PHASE_CLOSING) HbStore.PHASE_CLOSING else HbStore.PHASE_RIDING,
                                startedAtWall = base?.startedAtWall ?: now,
                                priceRule = base?.priceRule.orEmpty(),
                                tempLocked = bc.status == 1,
                                tempSupported = base?.tempSupported ?: false,
                                pendingClose = base?.pendingClose == true,
                                cityCode = region.cityCode, adCode = region.adCode, regionLabel = region.label,
                            )
                            store.saveRide(snap)
                            ride = snap
                        } else if (st?.opening == true) {
                            // 仍在开锁中，保留/建立开锁中快照
                            val now = System.currentTimeMillis()
                            val base = prev?.takeIf { it.rideGuid == bc.rideGuid }
                            val snap = HBRideSnapshot(
                                rideGuid = bc.rideGuid, bikeNo = bc.bikeNo.ifBlank { base?.bikeNo.orEmpty() },
                                phase = HbStore.PHASE_OPENING, startedAtWall = base?.startedAtWall ?: now,
                                priceRule = base?.priceRule.orEmpty(),
                            )
                            store.saveRide(snap)
                            ride = snap
                        } else if (st != null) {
                            // 状态未知：保留原样，不要误清
                            if (prev != null && !silent) status = "骑行状态未知，请稍后刷新"
                        }
                    } else if (info.status == 2) {
                        finishRide(acc, info.rideGuid.ifBlank { bc.rideGuid })
                    } else {
                        val snap = applyRide(info, prev)
                        store.saveRide(snap)
                        store.savePendingPrecheck(null)
                        ride = snap
                        if (snap.phase == HbStore.PHASE_CLOSING) {
                            // 关锁已提交，轮询直到结束
                            pollEnded(acc, snap.rideGuid)
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                fail(e)
            } finally {
                busy = false
            }
        }
        if (silent) silentSync = refresh
    }

    fun precheckBike(raw: String) {
        val acc = account ?: return
        val bike = HbBikeCode.parse(raw) ?: run {
            error = "请扫描哈啰车身二维码，或输入 10 位数字车号"
            return
        }
        if (busy) return
        busy = true
        error = ""
        precheck = null
        endedInfo = null
        scope.launch {
            try {
                status = "正在定位…"
                val pos = freshPosition()
                val reg = ensureRegion(pos)
                status = "正在确认车辆 $bike…"
                val pre = client.preRide(acc, reg, pos, bike, acc.userGuid)
                precheck = pre
                if (pre.orderGuid.isNotBlank()) {
                    store.savePendingPrecheck(
                        HbPendingPrecheck(
                            orderGuid = pre.orderGuid, bikeNo = pre.bikeNo, priceRule = pre.priceRule,
                            savedAtWall = System.currentTimeMillis(),
                            cityCode = reg.cityCode, adCode = reg.adCode, regionLabel = reg.label,
                            lat = pos.lat, lng = pos.lng, accuracy = pos.accuracy, ageMs = pos.ageMs,
                            scanReqId = pre.scanReqId,
                        ),
                    )
                }
                status = ""
            } catch (e: Throwable) {
                fail(e)
                status = ""
            } finally {
                busy = false
            }
        }
    }

    fun openBike() {
        val acc = account ?: return
        val pre = precheck ?: return
        if (busy) return
        val elapsed = android.os.SystemClock.elapsedRealtime()
        if (!pre.serverUnlockStarted && elapsed - pre.preparedAtElapsed > 60_000L) {
            precheck = null
            error = "车辆确认已过期，请重新扫码或输入车号"
            return
        }
        busy = true
        error = ""
        scope.launch {
            try {
                status = "正在获取定位…"
                val pos = freshPosition()
                val reg = ensureRegion(pos)
                status = "正在创建骑行订单…"
                val rideId = client.create(acc, reg, pos, pre)
                val guid = rideId.ifBlank { pre.orderGuid }
                precheck = null
                val snap = HBRideSnapshot(
                    rideGuid = guid, ownerGuid = acc.userGuid, bikeNo = pre.bikeNo, phase = HbStore.PHASE_OPENING,
                    startedAtWall = System.currentTimeMillis(), priceRule = pre.priceRule,
                    cityCode = reg.cityCode, adCode = reg.adCode, regionLabel = reg.label,
                )
                store.saveRide(snap)
                ride = snap
                status = "开锁请求已提交，正在确认…"
                var started = false
                val deadline = System.currentTimeMillis() + 35_000
                while (System.currentTimeMillis() < deadline) {
                    delay(1000)
                    val st = runCatching { client.orderStatus(acc, guid) }.getOrNull() ?: continue
                    if (st.lockStuck) {
                        status = "车辆锁具未响应，正在继续等待…"
                        continue
                    }
                    if (st.unlocked) {
                        val info = runCatching { client.ridingInfo(acc) }.getOrNull()
                        val confirmed = if (info != null && info.status != 2) {
                            applyRide(info, snap)
                        } else {
                            snap.copy(phase = HbStore.PHASE_RIDING)
                        }
                        store.saveRide(confirmed)
                        ride = confirmed
                        status = "开锁成功，开始骑行"
                        started = true
                        break
                    }
                    if (st.ended) {
                        finishRide(acc, guid)
                        started = true
                        break
                    }
                }
                if (!started) {
                    val cur0 = ride
                    if (cur0 != null && cur0.rideGuid == guid) {
                        val ns = cur0.copy(uncertain = true)
                        store.saveRide(ns)
                        ride = ns
                    }
                    status = "车辆响应较慢，结果尚未确认；请点「刷新」核对，不要重复开锁"
                }
            } catch (e: Throwable) {
                fail(e)
                status = ""
            } finally {
                busy = false
            }
        }
    }

    fun checkClose() {
        val acc = account ?: return
        val cur = ride ?: return
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                status = "正在定位并校验还车位置…"
                val pos = freshPosition()
                val reg = ensureRegion(pos)
                var first = store.firstReturnOperate(cur.rideGuid, 0)
                var r = client.preClose(
                    acc, reg, pos, cur.rideGuid, cur.bikeNo, poll = false, commit = false,
                    firstOperate = first,
                )
                var deadline = System.currentTimeMillis() + 20_000
                while (r.processing && System.currentTimeMillis() < deadline) {
                    delay(1500)
                    first = store.firstReturnOperate(cur.rideGuid, 0)
                    r = client.preClose(
                        acc, reg, pos, cur.rideGuid, cur.bikeNo, poll = true, commit = false,
                        firstOperate = first,
                    )
                }
                when {
                    r.completed -> {
                        finishRide(acc, cur.rideGuid)
                    }
                    r.ready -> {
                        closeProof = CloseProof(android.os.SystemClock.elapsedRealtime(), reg, pos, r.detail)
                        val stamped = cur.copy(
                            closeProofAt = android.os.SystemClock.elapsedRealtime(),
                            cityCode = reg.cityCode, adCode = reg.adCode, regionLabel = reg.label,
                        )
                        store.saveRide(stamped)
                        ride = stamped
                        if (r.skipConfirmation) {
                            autoClose = true
                            status = "还车校验通过，自动提交关锁…"
                        } else {
                            status = "还车位置校验通过，请确认关锁"
                        }
                    }
                    else -> {
                        status = "还车校验未完成，请重试"
                    }
                }
            } catch (e: Throwable) {
                fail(e)
                status = ""
            } finally {
                busy = false
            }
        }
    }

    fun commitClose() {
        val acc = account ?: return
        val cur = ride ?: return
        val proof = closeProof ?: return
        if (busy) return
        closeProof = null
        autoClose = false
        busy = true
        error = ""
        scope.launch {
            try {
                status = "正在提交关锁…"
                var pos = freshPosition()
                var reg = runCatching { ensureRegion(pos) }.getOrElse { proof.region }
                val closing = cur.copy(phase = HbStore.PHASE_CLOSING, pendingClose = true, uncertain = false)
                store.saveRide(closing)
                ride = closing
                val first = store.firstReturnOperate(cur.rideGuid, 2)
                var r = client.preClose(
                    acc, reg, pos, cur.rideGuid, cur.bikeNo, poll = true, commit = true, firstOperate = first,
                )
                // 财小通口径：commit 后服务端可能继续 processing（1101/1108），续调 preClose(commit=true)
                // 直到 completed，最长 40 秒；每轮刷新定位（拿不到就沿用上一个点）。
                val deadline = System.currentTimeMillis() + 40_000
                while (!r.completed) {
                    if (r.ready && !r.processing) {
                        // 服务端要求重新确认：回到骑行态并重现确认框
                        val back = cur.copy(phase = HbStore.PHASE_RIDING, pendingClose = false)
                        store.saveRide(back)
                        ride = back
                        closeProof = CloseProof(android.os.SystemClock.elapsedRealtime(), reg, pos, r.detail)
                        status = "还车位置校验通过，请确认关锁"
                        return@launch
                    }
                    if (!r.processing || System.currentTimeMillis() >= deadline) break
                    status = "关锁已提交，正在确认…"
                    delay(1000)
                    val p2 = runCatching { freshPosition() }.getOrNull() ?: pos
                    pos = p2
                    reg = runCatching { ensureRegion(pos) }.getOrNull() ?: reg
                    val f2 = store.firstReturnOperate(cur.rideGuid, 2)
                    r = client.preClose(
                        acc, reg, pos, cur.rideGuid, cur.bikeNo, poll = true, commit = true, firstOperate = f2,
                    )
                }
                if (r.completed) {
                    finishRide(acc, cur.rideGuid)
                } else {
                    status = "关锁已提交，正在确认…"
                    pollEnded(acc, cur.rideGuid)
                }
            } catch (e: Throwable) {
                fail(e)
                status = ""
            } finally {
                busy = false
            }
        }
    }

    fun temporaryLock(resume: Boolean) {
        val acc = account ?: return
        val cur = ride ?: return
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                var lastPauseSeconds = 0
                status = "正在定位…"
                val pos = freshPosition()
                val reg = ensureRegion(pos)
                val pending = cur.copy(
                    tempAction = if (resume) "unlock" else "lock",
                    uncertain = false,
                    cityCode = reg.cityCode, adCode = reg.adCode, regionLabel = reg.label,
                    tempProofAt = android.os.SystemClock.elapsedRealtime(),
                )
                store.saveRide(pending)
                ride = pending
                if (!resume) {
                    val canPause = client.pauseVerify(acc, reg, pos, cur.bikeNo)
                    if (canPause != null) {
                        lastPauseSeconds = canPause
                        status = "可临时锁车 ${canPause / 60} 分 ${canPause % 60} 秒，正在锁车…"
                    } else status = "正在临时锁车…"
                    client.pause(acc, reg, pos, cur.bikeNo, resume = false)
                    var ok = false
                    val deadline = System.currentTimeMillis() + 15_000
                    while (System.currentTimeMillis() < deadline) {
                        delay(1000)
                        val st = runCatching { client.tempLockStatus(acc, reg, pos) }.getOrNull() ?: continue
                        if (st == 1) { ok = true; break }
                    }
                    if (ok) {
                        val snap = cur.copy(
                            tempLocked = true, tempMaxSeconds = lastPauseSeconds, tempAction = null,
                            uncertain = false, tempProofAt = android.os.SystemClock.elapsedRealtime(),
                        )
                        store.saveRide(snap)
                        ride = snap
                        status = "已临时锁车（按平台规则继续计费）"
                    } else {
                        store.saveRide(pending.copy(uncertain = true, tempAction = null))
                        ride = pending.copy(uncertain = true, tempAction = null)
                        status = "临时锁车结果尚未确认，请刷新"
                    }
                } else {
                    status = "正在恢复骑行…"
                    client.pause(acc, reg, pos, cur.bikeNo, resume = true)
                    var ok = false
                    val deadline = System.currentTimeMillis() + 15_000
                    while (System.currentTimeMillis() < deadline) {
                        delay(1000)
                        val st = runCatching { client.tempLockStatus(acc, reg, pos) }.getOrNull() ?: continue
                        if (st == 0) { ok = true; break }
                    }
                    if (ok) {
                        val snap = cur.copy(tempLocked = false, tempAction = null, uncertain = false)
                        store.saveRide(snap)
                        ride = snap
                        status = "已恢复骑行"
                    } else {
                        store.saveRide(pending.copy(uncertain = true, tempAction = null))
                        ride = pending.copy(uncertain = true, tempAction = null)
                        status = "恢复骑行结果尚未确认，请刷新"
                    }
                }
            } catch (e: Throwable) {
                fail(e)
                status = ""
            } finally {
                busy = false
            }
        }
    }

    fun sendSms() {
        if (busy) return
        if (!Regex("1[0-9]{10}").matches(phone)) {
            error = "请输入 11 位手机号"
            return
        }
        busy = true
        error = ""
        scope.launch {
            try {
                status = "正在定位以确定城市/行政区…"
                val pos = freshPosition()
                val reg = ensureRegion(pos)
                status = "正在发送验证码…"
                val r = client.sendCode(phone, reg.cityCode, reg.adCode, store.ssid())
                if (r.sliderRequired) {
                    sliderChallenge = r.challenge
                    slider = client.slider(phone, reg.cityCode, reg.adCode, store.ssid())
                    status = "请拖动滑块完成验证"
                } else {
                    smsSent = true
                    cd = 60
                    status = "验证码已发送"
                }
            } catch (e: Throwable) {
                fail(e)
                status = ""
            } finally {
                busy = false
            }
        }
    }

    fun submitSlider(offset: Int) {
        val reg = region
        if (!reg.valid) { error = "缺少地区信息，请重新获取验证码"; return }
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                client.sendCode(
                    phone, reg.cityCode, reg.adCode, store.ssid(),
                    offset = offset, challenge = sliderChallenge,
                )
                slider = null
                sliderChallenge = null
                smsSent = true
                cd = 60
                status = "验证通过，验证码已发送"
            } catch (e: Throwable) {
                fail(e)
                // 滑块失败自动换一张
                runCatching { slider = client.slider(phone, reg.cityCode, reg.adCode, store.ssid()) }
            } finally {
                busy = false
            }
        }
    }

    fun doLogin() {
        if (busy) return
        val reg = region
        if (!reg.valid) {
            error = "缺少地区信息：请先点「获取验证码」完成定位"
            return
        }
        busy = true
        error = ""
        scope.launch {
            var loggedIn = false
            try {
                status = "正在登录…"
                val acc = client.login(phone, smsCode, reg.cityCode, reg.adCode, store.ssid(), loginGuid)
                val saved = acc.copy(regionLabel = reg.label.ifBlank { acc.regionLabel })
                store.saveAccount(saved)
                account = saved
                accounts = store.accounts()
                sessions = store.sessions(saved.userGuid)
                ride = sessions.firstOrNull { it.riding }
                if (startScan && ride == null) startScanPending = true
                smsCode = ""
                smsSent = false
                loginGuid = UUID.randomUUID().toString()
                status = "已登录，正在同步骑行状态…"
                loggedIn = true
            } catch (e: Throwable) {
                fail(e)
                status = ""
            } finally {
                busy = false
            }
            // 放在 finally 之后：syncFromServer 开头会检查 busy，不能还在 busy=true 时调用
            if (loggedIn) syncFromServer()
        }
    }

    fun resetForAccount() {
        val cur = store.account()
        account = cur
        region = store.region()
        sessions = store.sessions(cur?.userGuid.orEmpty())
        ride = sessions.firstOrNull { it.riding }
        receiptGuid = ""
        endedInfo = null
        checkout = null
        bikeInput = ""
        showCards = false
        showAccounts = false
        autoClose = false
        precheck = null
        closeProof = null
        error = ""
        accounts = store.accounts()
    }

    fun logout() {
        if (busy || ride != null || rideBillBusy || checkout != null || precheck != null) return
        val acc0 = account
        store.clearAccount()
        // 保留待对账的会话；全局支付记录可能属于另一个账号，不在退出时清除。
        if (acc0 != null && store.sessions(acc0.userGuid).none { !it.dismissible }) {
            store.clearOwnerSessions(acc0.userGuid)
        }
        phone = ""
        smsCode = ""
        smsSent = false
        status = if (acc0 != null) "已退出 ${acc0.phone.take(3)}****${acc0.phone.takeLast(4)}" else "已退出登录"
        resetForAccount()
        if (account != null) {
            status = "已退出，当前账号 ${account!!.phone.take(3)}****${account!!.phone.takeLast(4)}"
        }
    }

    fun switchTo(guid: String) {
        if (busy) return
        store.switchAccount(guid)
        status = "已切换账号"
        resetForAccount()
    }

    fun permissionGranted() =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    var hasLocation by remember { mutableStateOf(permissionGranted()) }
    var pendingPermission by remember { mutableStateOf<HomePermission?>(null) }
    var permissionOwner by remember { mutableStateOf<String?>(null) }
    var scanOwner by remember { mutableStateOf<String?>(null) }
    var pendingCode by remember { mutableStateOf<Pair<String, String>?>(null) }
    var checkedCode by remember(account?.userGuid) { mutableStateOf("") }
    val scanner = rememberLauncherForActivityResult(com.schedule.rachelding.ui.scan.ScanContract()) { raw ->
        val owner = scanOwner
        scanOwner = null
        if (!raw.isNullOrBlank() && owner != null && account?.userGuid == owner) {
            if (HbBikeCode.parse(raw) == null) error = "未识别到哈啰车码，请对准车身二维码重试"
            else pendingCode = owner to raw
        }
    }
    // 外部带进来的车码（首页「扫码骑车」已先扫完）：账号就绪后直接走同一套预检
    LaunchedEffect(account?.userGuid, codeSeed) {
        val raw = codeSeed
        val owner = account?.userGuid
        if (raw.isNotBlank() && owner != null) {
            codeSeed = ""
            if (HbBikeCode.parse(raw) == null) error = "未识别到哈啰车码，请对准车身二维码重试"
            else pendingCode = owner to raw
        }
    }
    // 扫码返回可能恰逢前台同步。等待同步完成，已有骑行时不再创建另一笔预检。
    LaunchedEffect(pendingCode, busy, account?.userGuid) {
        val (owner, raw) = pendingCode ?: return@LaunchedEffect
        if (busy) return@LaunchedEffect
        pendingCode = null
        if (owner == account?.userGuid && ride == null && checkout == null && !rideBillBusy && precheck == null) {
            checkedCode = raw
            receiptGuid = ""
            precheckBike(raw)
        }
    }

    fun continueAction(action: HomePermission) {
        when (action) {
            HomePermission.Sms -> if (account == null && !busy && cd == 0) sendSms()
            HomePermission.Scan -> {
                scanOwner = account?.userGuid ?: return
                scanner.launch(com.schedule.rachelding.ui.scan.ScanContract.Request(
                    title = "扫哈啰车码", hint = "对准车身上的二维码", subHint = "哈啰单车",
                    manualDeviceNumber = true,
                ))
            }
            HomePermission.Manual -> {
                val owner = account?.userGuid ?: return
                showManual = false
                pendingCode = owner to bikeInput
            }
            HomePermission.Wallet -> {
                if (account == null || busy) return
                if (region.valid) {
                    showCards = true
                } else {
                    busy = true
                    status = "正在定位骑行卡所在地区…"
                    scope.launch {
                        try {
                            val resolved = ensureRegion(freshPosition())
                            if (resolved.valid) showCards = true else error = "无法确定地区，请检查定位后重试"
                        } catch (e: Throwable) {
                            fail(e)
                        } finally {
                            busy = false
                            status = ""
                        }
                    }
                }
            }
        }
    }
    val locPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val requested = pendingPermission
        pendingPermission = null
        hasLocation = permissionGranted()
        if (requested != null && permissionOwner == account?.userGuid) {
            if (hasLocation) continueAction(requested) else {
                showManual = false
                error = "未获得定位权限，请在系统设置中允许定位后再试"
            }
        }
    }
    fun requestAction(action: HomePermission) {
        if (busy || rideBillBusy || checkout != null || pendingPermission != null) return
        error = ""
        status = ""
        hasLocation = permissionGranted()
        if (hasLocation || (action == HomePermission.Wallet && region.valid)) continueAction(action)
        else {
            permissionOwner = account?.userGuid
            pendingPermission = action
            locPermLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    // 页面挂载和启动对账完成后再扫码，避免同步骑行状态时把扫码请求丢掉。
    LaunchedEffect(startScanPending, account?.userGuid, busy, ride?.rideGuid, precheck?.orderGuid,
        checkout, rideBillBusy, pendingPermission) {
        if (!startScanPending) return@LaunchedEffect
        // 先进入哈啰并完成登录；登录成功后继续用户刚才发起的扫码。
        if (account == null) return@LaunchedEffect
        // 当前已有骑行/预检/账单，不再意外弹出第二次扫码。
        if (ride != null || precheck != null || checkout != null) {
            startScanPending = false
            return@LaunchedEffect
        }
        if (busy || rideBillBusy || pendingPermission != null) return@LaunchedEffect
        startScanPending = false
        requestAction(HomePermission.Scan)
    }

    // 回到前台时对账
    val lifeOwner = LocalLifecycleOwner.current
    DisposableEffect(lifeOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) {
                hasLocation = permissionGranted()
                if (account != null && !busy && !showCards && pendingPermission == null) syncFromServer()
            }
        }
        lifeOwner.lifecycle.addObserver(obs)
        onDispose { lifeOwner.lifecycle.removeObserver(obs) }
    }

    // 登录成功后立刻同步一次服务端状态（回到前台另有 ON_RESUME 同步）
    LaunchedEffect(account?.userGuid) {
        if (account != null) syncFromServer()
    }

    // 首页也主动同步已购卡，避免要先进入骑行卡中心才出现卡片预览。
    LaunchedEffect(account?.userGuid, region.cityCode, region.adCode) {
        val acc = account ?: return@LaunchedEffect
        // 优先使用新鲜缓存定位；有权限时才取定位，不主动申请权限。
        val pos = runCatching {
            val cached = LocationProbe.peek(ctx)?.takeIf { it.ageMs <= 120_000 && !it.isMock }
            when {
                cached != null -> HbPosition(cached.latitude, cached.longitude, cached.accuracyM, cached.ageMs)
                permissionGranted() -> freshPosition()
                else -> null
            }
        }.getOrNull()
        runCatching {
            val cards = (1..2).flatMap { type ->
                client.userCards(acc, region.takeIf { it.valid }, pos, type, 0).cards
            }.distinctBy { it.businessType to it.guid }
            if (account?.userGuid == acc.userGuid) {
                store.saveUserCards(acc.userGuid, cards)
                walletCards = cards
            }
        }
    }

    // 骑行中每 6 秒后台刷新一次（与官方 H5 的轮询节奏一致）
    val rideLifecycle by lifeOwner.lifecycle.currentStateAsState()
    val rideVisible = rideLifecycle.isAtLeast(Lifecycle.State.STARTED)
    LaunchedEffect(ride?.rideGuid, account?.userGuid, rideVisible) {
        if (!rideVisible) return@LaunchedEffect
        if (account == null || ride == null) return@LaunchedEffect
        try {
            while (true) {
                delay(6_000)
                if (!busy && ride != null) syncFromServer(silent = true)
            }
        } finally {
            if (!lifeOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) silentSync?.cancel()
        }
    }

    // 已结束未付会话每 15 秒静默查单（两档轮询：骑行中 6s / 已结束 15s）
    LaunchedEffect(account?.userGuid, ride?.rideGuid, rideVisible) {
        if (!rideVisible) return@LaunchedEffect
        if (account == null || ride != null) return@LaunchedEffect
        while (true) {
            delay(15_000)
            val acc = account ?: break
            if (ride != null || busy || rideBillBusy || checkout != null || showCards) continue
            val pending = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { store.sessions(acc.userGuid) }.filter {
                it.ownerGuid == acc.userGuid && it.phase == PHASE_ENDED && !it.dismissible && it.rideGuid.isNotBlank()
            }
            for (s in pending) checkEndedBillQuiet(s.rideGuid)
        }
    }

    // 服务端 skipConfirm：还车校验通过后自动提交关锁
    LaunchedEffect(autoClose, closeProof, busy) {
        if (autoClose && closeProof != null && !busy) {
            autoClose = false
            commitClose()
        }
    }

    val acc = account
    val currentRide = ride
    val verification = precheck
    // 旧版 endedRides() 不含账号字段，不能据此推断历史订单归属。
    val history = remember(sessions, acc?.userGuid) {
        sessions.filter { acc != null && acc.userGuid.isNotBlank() && it.ownerGuid == acc.userGuid &&
            it.phase == PHASE_ENDED && it.rideGuid.isNotBlank() }.distinctBy { it.rideGuid }
    }
    val receipt = history.firstOrNull { it.rideGuid == receiptGuid }
    val blocked = busy || rideBillBusy || checkout != null || pendingPermission != null || pendingCode != null
    fun hideReceipt() {
        receiptGuid = ""
        endedInfo = null
        status = ""
        error = ""
    }
    fun closePage() {
        if (receipt != null && currentRide == null && verification == null) {
            if (!rideBillBusy) hideReceipt()
        } else onClose()
    }
    // 嵌入服务页时没有「关掉整页」：只有小票开着才收小票，其余交回主界面（回首页）
    val canPopLocal = receipt != null && currentRide == null && verification == null
    BackHandler(enabled = !embedded || canPopLocal) { closePage() }
    val scroll = rememberScrollState()
    LaunchedEffect(acc?.userGuid, currentRide?.rideGuid, verification?.orderGuid, receipt?.rideGuid) {
        scroll.scrollTo(0)
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            // 整页时让出状态栏；两种形态都让出导航栏。嵌入服务页时不再截断视口，
            // 底部让位交给滚动内容末尾的留白（见下方滚动列）。
            .then(if (embedded) Modifier else Modifier.statusBarsPadding())
            .navigationBarsPadding()
            .imePadding(),
    ) {
        val locationLabel = acc?.regionLabel.orEmpty().ifBlank { region.label }
        val canManage = !blocked && verification == null && closeProof == null
        if (embedded && acc != null) {
            // 和 U净 同一套账号模块：头像 + 手机号 + 所在地区，点开是账号弹层
            ServiceAccountCard(
                avatar = acc.displayPhone.take(1),
                title = acc.displayPhone,
                subtitle = locationLabel.ifBlank { "使用车辆时定位所在地区" },
                actionText = "切换",
                onAction = { showAccounts = true },
                onClick = { showAccounts = true },
                enabled = canManage,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = CdsSpace.xs),
            )
            // 骑行卡紧跟账号卡（不进滚动区）：剩余次数 / 剩余有效期 / 到期时间一眼可见
            HbHomeRideCard(
                cards = walletCards,
                enabled = !blocked,
                onOpen = { requestAction(HomePermission.Wallet) },
                modifier = Modifier.padding(horizontal = 20.dp),
                compact = true,
            )
        } else {
            HbHomeHeader(
                acc,
                locationLabel,
                canManage = canManage,
                onManage = { showAccounts = true },
                showTitle = !embedded,
            )
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (acc == null) {
                HbHomeHero(false, busy, {}, {})
                CdsCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("登录哈啰账号", fontSize = CdsType.title, fontWeight = FontWeight.SemiBold, color = CdsText.primary)
                        CdsField(phone, { raw ->
                            val next = raw.filter { it in '0'..'9' }.take(11)
                            if (next != phone) {
                                phone = next
                                smsSent = false
                                smsCode = ""
                            }
                        }, "手机号", Modifier.fillMaxWidth(), enabled = !blocked,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            CdsField(smsCode, { smsCode = it.filter { c -> c in '0'..'9' }.take(8) }, "短信验证码",
                                Modifier.weight(1f), enabled = !blocked, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            CdsButton(if (cd > 0) "${cd}s" else "获取验证码", { requestAction(HomePermission.Sms) },
                                enabled = !blocked && cd == 0 && phone.length == 11, variant = CdsButtonVariant.Secondary)
                        }
                        Text(if (region.valid && region.label.isNotBlank()) "所在地区 · ${region.label}" else "获取验证码时将定位所在地区",
                            color = CdsText.secondary, fontSize = CdsType.caption)
                        HbHomeMessage(error.ifBlank { status }, error.isNotBlank())
                        CdsButton("登录", { doLogin() }, Modifier.fillMaxWidth(), enabled = !blocked && smsSent && smsCode.length >= 4,
                            size = CdsButtonSize.LG, loading = busy)
                        Text("登录凭证仅在本机加密保存", color = CdsText.secondary, fontSize = CdsType.caption)
                    }
                }
            } else {
                if (currentRide == null) HbHomeMessage(error.ifBlank { status }, error.isNotBlank())
                when {
                    currentRide != null -> HbRideDashboard(currentRide, blocked, status, error,
                        onTemp = { temporaryLock(it) }, onReturn = { checkClose() }, onRefresh = { syncFromServer() })
                    verification != null -> HbCheckCard(verification, blocked,
                        onOpen = { openBike() }, onChange = {
                            precheck = null
                            status = ""
                            error = ""
                            if (verification.serverUnlockStarted) syncFromServer()
                        },
                        onRecheck = { precheckBike(checkedCode.ifBlank { verification.bikeNo }) })
                    receipt != null -> HbRideReceipt(receipt, endedInfo, blocked,
                        onBill = { openRideBill(receipt.rideGuid) }, onDone = { if (!blocked) hideReceipt() })
                    else -> {
                        HbHomeHero(true, blocked, { requestAction(HomePermission.Scan) }, { showManual = true })
                        if (!hasLocation) Text("开锁与还车需要定位权限", fontSize = CdsType.caption, color = CdsRole.warning)
                        val (pending, recent) = history.partition { !it.dismissible }
                        val selectOrder: (HbSession) -> Unit = { order ->
                            if (!blocked) {
                                endedInfo = null
                                receiptGuid = order.rideGuid
                                error = ""
                                status = ""
                            }
                        }
                        HbHomeOrders(pending, !blocked, false, selectOrder)
                        // 嵌入服务页时骑行卡已经跟在账号卡下面了，这里不再重复
                        if (!embedded) HbHomeWallet(walletCards, !blocked) { requestAction(HomePermission.Wallet) }
                        HbHomeOrders(recent, !blocked, true, selectOrder)
                    }
                }
            }
            // 嵌在服务页里：滚动内容末尾留出底栏高度，最后一项能滚到玻璃栏上方
            Spacer(Modifier.height(if (embedded) MainDockInset + 6.dp else 6.dp))
        }
    }

    // ── 滑块验证弹窗 ────────────────────────────────────────────────────
    val s = slider
    if (s != null) {
        SliderDialog(
            slider = s,
            busy = busy,
            feedback = error,
            onCancel = { slider = null; sliderChallenge = null; status = "" },
            onSubmit = { offset -> submitSlider(offset) },
        )
    }

    val proof = closeProof
    val payment = checkout
    if (acc != null) {
        when {
            proof != null && !autoClose && currentRide != null -> HbCloseSheet(currentRide.bikeNo, proof.detail, busy,
                onConfirm = { commitClose() }, onCancel = { closeProof = null; autoClose = false; status = "" })
            payment != null && payment.owner == acc.userGuid -> key(payment.owner, payment.guid) {
                val bill = payment.detail
                val guid = payment.guid
                val owner = payment.owner
                var latest by remember(payment) { mutableStateOf(bill) }
                HbPayDialog(
                    client = client, acc = acc, region = region.takeIf { it.valid }, store = store,
                    orders = bill.orders, amount = bill.amount ?: bill.orders.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }.toString(),
                    businessType = "1", scene = "407", rideGuid = guid, itemName = "骑行账单 · ${guid.takeLast(8)}",
                    onDismiss = { if (checkout === payment) checkout = null },
                    onPaid = {
                        if (account?.userGuid == owner && checkout === payment) {
                            store.markEndedPaid(guid, latest.amount.orEmpty())
                            store.patchSession(guid, owner) {
                                it.copy(settlement = SETTLE_PAID, amount = latest.amount?.takeIf { a -> a.isNotBlank() } ?: it.amount)
                            }
                            reloadSessions()
                            status = "支付成功"
                            checkout = null
                        }
                    },
                    reloadBill = {
                        if (account?.userGuid != owner || checkout !== payment) null else {
                            val d = client.payDetail(acc, region.takeIf { it.valid }, guid, latest.tradeId)
                            if (account?.userGuid != owner || checkout !== payment || d.rideGuid != guid || d.state != "pending") null
                            else {
                                val refreshedAmount = d.amount?.takeIf { it.isNotBlank() }
                                    ?: d.orders.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }.toString()
                                latest = d.copy(amount = refreshedAmount, tradeId = d.tradeId.ifBlank { latest.tradeId })
                                if (d.tradeId.isNotBlank()) store.setLastTradeId(d.tradeId)
                                store.patchSession(guid, owner) { it.copy(tradeId = latest.tradeId, amount = refreshedAmount) }
                                reloadSessions()
                                HbBillRefresh(d.orders, refreshedAmount)
                            }
                        }
                    },
                    onSessionChanged = { if (account?.userGuid == owner) reloadSessions() },
                )
            }
            showCards && region.valid -> HbCardsDialog(client, acc, region, store,
                onDismiss = { showCards = false; reloadSessions() },
                onCardsLoaded = {
                    if (account?.userGuid == acc.userGuid) {
                        store.saveUserCards(acc.userGuid, it)
                        walletCards = it
                    }
                })
            showAccounts -> HbHomeAccountSheet(acc, accounts, blocked,
                logoutBlocked = currentRide != null || precheck != null,
                onSwitch = { showAccounts = false; switchTo(it) },
                onLogout = { showAccounts = false; logout() }, onDismiss = { showAccounts = false })
            showManual && currentRide == null && verification == null -> HbHomeVehicleSheet(bikeInput, blocked,
                onChange = { bikeInput = it }, onConfirm = { requestAction(HomePermission.Manual) }, onDismiss = { showManual = false })
        }
    }
}

/** 滑块验证弹窗：背景图 + 缺口拼图，拖动后提交偏移像素 */
@Composable
private fun SliderDialog(
    slider: HbSlider,
    busy: Boolean,
    feedback: String,
    onCancel: () -> Unit,
    onSubmit: (Int) -> Unit,
) {
    val bgBmp = remember(slider) {
        runCatching { BitmapFactory.decodeByteArray(slider.background, 0, slider.background.size) }.getOrNull()
    }
    val pieceBmp = remember(slider) {
        runCatching { BitmapFactory.decodeByteArray(slider.piece, 0, slider.piece.size) }.getOrNull()
    }
    var offsetPx by remember(slider) { mutableStateOf(0f) }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (!busy) onCancel() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        SyncSystemBarIcons()
        Column(
            Modifier
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(CdsSurface.s2)
                .border(0.5.dp, CdsBorder.hairline, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("安全验证", fontSize = CdsType.titleLg, fontWeight = FontWeight.SemiBold, color = CdsText.primary)
            Text("拖动拼图到缺口位置", fontSize = CdsType.bodySm, color = CdsText.secondary)
            HbHomeMessage(feedback, true)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val density = LocalDensity.current
                val wPx = constraints.maxWidth
                val scale = if (slider.width > 0) wPx.toFloat() / slider.width else 1f
                val maxPx = (slider.maximum * scale).coerceAtLeast(1f)
                val hDp = with(density) { (slider.height * scale).roundToInt().toDp() }
                val pieceWDp = with(density) { (slider.pieceWidth * scale).toDp() }
                val pieceHDp = with(density) { (slider.pieceHeight * scale).toDp() }
                val submitOffset = if (scale > 0f) (offsetPx / scale).roundToInt() else 0
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(hDp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CdsSurface.s1)
                            .pointerInput(slider, scale) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    offsetPx = (offsetPx + drag.x).coerceIn(0f, maxPx)
                                }
                            },
                    ) {
                        if (bgBmp != null) {
                            Image(
                                bitmap = bgBmp.asImageBitmap(),
                                contentDescription = "验证背景",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (pieceBmp != null) {
                            Image(
                                bitmap = pieceBmp.asImageBitmap(),
                                contentDescription = "拼图",
                                modifier = Modifier
                                    .offset { IntOffset(offsetPx.roundToInt(), (slider.y * scale).roundToInt()) }
                                    .size(width = pieceWDp, height = pieceHDp),
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CdsButton(
                            text = "取消",
                            onClick = onCancel,
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            variant = CdsButtonVariant.Outline,
                        )
                        CdsButton(
                            text = "提交验证",
                            onClick = { onSubmit(submitOffset) },
                            enabled = !busy,
                            loading = busy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
