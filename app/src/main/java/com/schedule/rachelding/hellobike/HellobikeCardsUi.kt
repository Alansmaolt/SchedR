package com.schedule.rachelding.hellobike

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.schedule.rachelding.data.ujing.LocationProbe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import org.json.JSONObject
import kotlin.coroutines.resume

internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/**
 * 拉起支付宝 App 支付（orderInfo 串），返回支付宝 resultStatus：
 * 9000 成功 / 6001 取消 / 4000 失败 / 6002 网络或启动失败 / 其他
 */
private suspend fun alipayPayRaw(ctx: Context?, orderInfo: String): String =
    suspendCancellableCoroutine { cont ->
        val act = ctx?.findActivity()
        if (act == null) {
            if (cont.isActive) cont.resume("launch_failed")
            return@suspendCancellableCoroutine
        }
        val pool = Executors.newSingleThreadExecutor()
        pool.execute {
            val result = runCatching {
                com.alipay.sdk.app.PayTask(act).payV2(orderInfo, true)
            }.getOrNull()
            val status = result?.get("resultStatus") ?: "launch_failed"
            act.runOnUiThread {
                if (cont.isActive) cont.resume(status)
            }
            pool.shutdown()
        }
    }

/**
 * 轮询查单：返回已确认支付的订单 guid 集合（可部分确认）；最多等 [rounds] 轮。
 * 登录失效（103 / -10003）向上抛，不吞掉；其它网络/业务错误当作「本轮未确认」。
 */
private suspend fun pollPaidGuids(
    client: HbClient, acc: HbAccount, orders: List<HbPayOrder>, ext: org.json.JSONObject, rounds: Int = 12,
): Set<String> {
    val confirmed = LinkedHashSet<String>()
    repeat(rounds) { i ->
        if (i > 0) delay(1500)
        for (o in orders) {
            if (o.guid in confirmed) continue
            val paid = try {
                client.queryPayment(acc, o, ext)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: HbException) {
                if (e.loginExpired) throw e
                false
            } catch (_: Exception) {
                false
            }
            if (paid) confirmed += o.guid
        }
        if (confirmed.size == orders.size) return confirmed
    }
    return confirmed
}

// 旧存储只容纳一笔支付、没有账号标识。记录匿名关联键和时间戳，不另存账单、账号或支付参数。
private fun Context.walletAttemptKey(acc: HbAccount): String =
    java.util.UUID.nameUUIDFromBytes(("hb-payment:" + acc.userGuid).toByteArray()).toString()

private fun Context.walletAttemptPrefs() = applicationContext.getSharedPreferences("hb_payment_ui", Context.MODE_PRIVATE)

private fun Context.hasAttempt(acc: HbAccount, attempt: HbPendingPay): Boolean =
    attempt.createdAt > 0L && walletAttemptPrefs().getLong(walletAttemptKey(acc), -1L) == attempt.createdAt

/** 账单刷新回调：金额/优惠变化后重新取一份订单列表与金额 */
internal data class HbBillRefresh(val orders: List<HbPayOrder>, val amount: String)

/**
 * 哈啰收银台弹窗：
 *  - 打开先看有没有「未确认的支付尝试」（pending pay，落盘）；有就只查单、不再下单；
 *  - 支付尝试带确认粒度：confirmedGuids / billedOrders / retryableExit / displayAmount；
 *  - 加载渠道（支付宝 001 / 哈啰余额 003 / 银联 1201）→ 下单前先落盘 pending → 下单；
 *  - 下单返回 201/20000（金额/优惠变化）→ 提示并调用 [reloadBill] 刷新账单；
 *  - 支付宝结果分类：9000 成功 / 6001 取消 / 4000 失败 / 6002 网络；
 *  - 银联 1201 走 UnionPay SDK（HbUnionPayActivity 跳板），回调后仍以查单为准；
 *  - 签约代扣（102）先弹签约协议确认，再跳支付宝。
 */
@Composable
internal fun HbPayDialog(
    client: HbClient,
    acc: HbAccount,
    region: HbRegion?,
    store: HbStore,
    orders: List<HbPayOrder>,
    amount: String,
    businessType: String,
    scene: String,
    onDismiss: () -> Unit,
    onPaid: () -> Unit,
    reloadBill: (suspend () -> HbBillRefresh?)? = null,
    /** 签约代扣卡的附加字段（非空时渠道固定 102 支付宝） */
    signingFields: JSONObject = JSONObject(),
    /** 本次支付对应的骑行会话 rideGuid（回写会话结算；骑行卡购买为 null） */
    rideGuid: String? = null,
    /** 会话结算状态被改写后通知父界面刷新 */
    onSessionChanged: () -> Unit = {},
    itemName: String = "骑行账单",
    queryOnly: Boolean = false,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    // 银联 SDK 跳板回调：把 HbUnionPayActivity 返回的 pay_result 交回等待中的协程
    var unionDeferred by remember { mutableStateOf<CompletableDeferred<String>?>(null) }
    val unionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val st = res.data?.getStringExtra(HbUnionPayActivity.EXTRA_RESULT).orEmpty()
        unionDeferred?.complete(st)
    }

    suspend fun payWithUnionPay(tn: String): String {
        val d = CompletableDeferred<String>()
        unionDeferred = d
        unionLauncher.launch(
            Intent(ctx, HbUnionPayActivity::class.java).putExtra(HbUnionPayActivity.EXTRA_TN, tn),
        )
        return d.await()
    }

    var curOrders by remember { mutableStateOf(orders) }
    var curAmount by remember { mutableStateOf(amount) }

    var options by remember { mutableStateOf<List<HbPayOption>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<HbPayOption?>(null) }
    var pendingPay by remember { mutableStateOf<HbPendingPay?>(null) }
    var signConfirm by remember { mutableStateOf<HbPayOption?>(null) }
    // 查单轮询中（busy 已放开让「关闭」可点，但不能再点渠道/重发）
    var polling by remember { mutableStateOf(false) }

    var stale by remember { mutableStateOf(false) }

    fun patchSettlement(settlement: String) {
        val g = rideGuid
        if (g.isNullOrBlank()) return
        store.patchSession(g, acc.userGuid) { it.copy(settlement = settlement) }
        onSessionChanged()
    }

    /**
     * 外部支付（支付宝 / 云闪付）返回后的统一收尾：
     *  - 明确取消/失败（exit != null）：不查单，立刻落盘 retryableExit，把界面交还用户；
     *  - 明确成功（definiteSuccess）：查单 16 轮确认；
     *  - 结果不明：只查 4 轮，未确认就留 pending 让用户手动「查询支付结果」。
     * 查单阶段先清 busy，让「关闭」可点（离开弹窗只停轮询，pending 已落盘）。
     */
    suspend fun settleExternal(
        launched: HbPendingPay,
        payOrders: List<HbPayOrder>,
        ext: JSONObject,
        definiteSuccess: Boolean,
        exit: String?,
        exitMessage: String?,
        successUnknownMessage: String,
        successRounds: Int = 16,
    ) {
        // 一旦下单成功就把这次尝试挂到 pendingPay：渠道列表收起（不能二次点渠道下单），
        // 未确认时只允许查询；明确失败且没有部分付款时可重新选择。
        pendingPay = launched
        if (!definiteSuccess && exit != null) {
            val attempt = launched.copy(confirmedGuids = emptySet(), retryableExit = exit)
            store.savePendingPay(attempt)
            pendingPay = attempt
            patchSettlement(SETTLE_PENDING)
            error = exitMessage ?: "支付未完成，可重新发起"
            status = ""
            return
        }
        busy = false
        polling = true
        status = "正在确认支付结果…"
        try {
            val confirmed = pollPaidGuids(client, acc, payOrders, ext,
                rounds = if (definiteSuccess) successRounds else 4)
            status = ""
            if (confirmed.size == payOrders.size) {
                store.savePendingPay(null)
                patchSettlement(SETTLE_PAID)
                pendingPay = null
                done = true
                onPaid()
            } else {
                val attempt = launched.copy(confirmedGuids = confirmed,
                    retryableExit = if (definiteSuccess) null else exit)
                store.savePendingPay(attempt)
                pendingPay = attempt
                patchSettlement(SETTLE_PAYING)
                error = when {
                    confirmed.isNotEmpty() -> "部分订单已确认，其余尚未确认；请稍后查询"
                    definiteSuccess -> successUnknownMessage
                    else -> exitMessage ?: "支付结果尚未确认，请稍后重新打开账单查看"
                }
            }
        } finally {
            polling = false
        }
    }

    suspend fun loadChannels() {
        loading = true
        selected = null
        signConfirm = null
        options = emptyList()
        error = ""
        try {
            if (signingFields.length() > 0) {
                // 签约代扣卡：官方只有「102 支付宝」一个渠道
                options = listOf(
                    HbPayOption(
                        channel = "102", name = "支付宝（签约代扣）", amount = curAmount, available = true,
                        reason = null, defaultSelected = true, selectionId = "102",
                        marketingActivityId = null, marketingType = null, channelOperationInfoExt = null,
                        extension = JSONObject(), nativeFields = JSONObject(),
                    ),
                )
                return
            }
            val opts = client.payChannels(acc, region, curOrders, curAmount, businessType, scene)
            options = opts
            if (opts.isEmpty()) error = "服务端未返回可用支付渠道"
        } catch (e: Throwable) {
            error = e.message ?: e.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    // 账单号与实际支付订单号可能不同，部分确认后也可能只返回剩余的订单。
    fun matchesBill(p: HbPendingPay): Boolean {
        val ids = curOrders.map { it.guid }.toSet()
        val billed = p.billedOrders.map { it.guid }.toSet()
        val actual = p.orders.map { it.guid }.toSet()
        return ids.isNotEmpty() && (ids == billed || ids == actual ||
            (!p.canReselect && (billed.containsAll(ids) || actual.containsAll(ids))))
    }

    suspend fun queryPending(pd: HbPendingPay) {
        if (busy || polling || done || pd.orders.isEmpty()) return
        polling = true
        status = "正在查询支付结果…"
        error = ""
        notice = ""
        try {
            val confirmed = pollPaidGuids(client, acc, pd.orders, pd.extension, rounds = 4)
            val result = pd.copy(confirmedGuids = pd.confirmedGuids + confirmed)
            if (result.allConfirmed) {
                store.savePendingPay(null)
                patchSettlement(SETTLE_PAID)
                pendingPay = null
                done = true
                onPaid()
            } else {
                pendingPay = result
                store.savePendingPay(result)
                patchSettlement(if (result.canReselect) SETTLE_PENDING else SETTLE_PAYING)
                notice = if (result.canReselect) "上次支付已取消或明确失败，可重新选择支付方式。"
                    else "本次查询尚未确认全部订单。"
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.message ?: "查询失败，请稍后再试"
        } finally {
            polling = false
            status = ""
        }
    }

    LaunchedEffect(Unit) {
        val pd = store.pendingPay()
        when {
            curOrders.isEmpty() || curOrders.any { it.guid.isBlank() } -> {
                loading = false
                stale = true
                error = "订单信息不完整，请返回刷新账单。"
            }
            queryOnly && (pd == null || !ctx.hasAttempt(acc, pd) || pd.canReselect || !matchesBill(pd)) -> {
                loading = false
                stale = true
                notice = "这笔支付记录已变化，请返回核对。"
            }
            pd != null && matchesBill(pd) -> {
                pendingPay = pd
                loading = false
                queryPending(pd)
            }
            pd != null && !pd.canReselect -> {
                loading = false
                stale = true
                notice = "另有支付结果待确认，请返回原订单或骑行卡中心查询，切换过账号时请使用原账号。"
            }
            else -> loadChannels()
        }
    }

    fun doPay(opt: HbPayOption) {
        if (queryOnly || busy || done || polling || loading || stale || pendingPay != null ||
            selected !== opt || options.none { it === opt }) return
        if (store.pendingPay()?.canReselect == false) {
            stale = true
            notice = "另有支付结果待确认，请返回原订单或骑行卡中心查询，切换过账号时请使用原账号。"
            return
        }
        if (!opt.available) {
            error = opt.reason ?: "该支付方式不可用"
            return
        }
        busy = true
        error = ""
        notice = ""
        selected = opt
        status = "正在创建支付订单…"
        scope.launch {
            try {
                // 先把这次尝试落盘（billedOrders 存下单时的账单快照；只查不重下）
                patchSettlement(SETTLE_PAYING)
                val prepared = HbPendingPay(
                    orders = curOrders, channel = opt.channel, businessType = businessType,
                    amount = curAmount, extension = opt.extension, createdAt = System.currentTimeMillis(),
                    displayAmount = opt.amount.ifBlank { curAmount }, billedOrders = curOrders,
                )
                ctx.walletAttemptPrefs().edit().putLong(ctx.walletAttemptKey(acc), prepared.createdAt).apply()
                store.savePendingPay(prepared)
                pendingPay = prepared
                val result = try {
                    client.pay(acc, region, curOrders, opt, businessType, curAmount, signingFields)
                } catch (e: HbException) {
                    if (e.code == 201 || e.code == 20000) {
                        // 金额或优惠已变化：清 pending，回到待支付并重新拉账单
                        store.savePendingPay(null)
                        pendingPay = null
                        status = ""
                        selected = null
                        options = emptyList()
                        patchSettlement(SETTLE_UNKNOWN)
                        val fresh = reloadBill?.let { runCatching { it() }.getOrNull() }
                        if (fresh != null && fresh.orders.isNotEmpty() && fresh.orders.all { it.guid.isNotBlank() }) {
                            curOrders = fresh.orders
                            curAmount = fresh.amount
                            notice = "金额或优惠已变化，已为你刷新账单，请确认后再付款"
                            selected = null
                            loadChannels()
                        } else {
                            stale = true
                            notice = "金额或优惠已变化，请返回刷新后重试"
                        }
                        return@launch
                    }
                    throw e
                }
                val payOrders = result.orders
                // 下单成功：更新 pending（保留 billedOrders 快照与确认粒度）
                val launched = HbPendingPay(
                    orders = payOrders, channel = result.channel, businessType = businessType,
                    amount = curAmount, extension = result.extension, createdAt = prepared.createdAt,
                    displayAmount = prepared.displayAmount, confirmedGuids = emptySet(), retryableExit = null,
                    billedOrders = curOrders,
                )
                store.savePendingPay(launched)
                pendingPay = launched
                status = ""
                if (result.channel == "003") {
                    // 哈啰余额：直接扣款，查单确认
                    settleExternal(launched, payOrders, result.extension,
                        definiteSuccess = true, exit = null, exitMessage = null,
                        successUnknownMessage = "支付结果尚未确认，请稍后重新打开账单查看",
                        successRounds = 12)
                } else if (result.channel == "1201") {
                    val tn = result.payload
                    if (tn.isNullOrBlank()) {
                        error = "银联支付凭据尚未取得"
                    } else {
                        status = "正在唤起云闪付…"
                        val st = payWithUnionPay(tn)
                        val (ok, exit, msg) = when (st) {
                            "success" -> Triple(true, null, null)
                            "cancel" -> Triple(false, "cancelled", "已取消支付，可重新发起")
                            "fail" -> Triple(false, "failed", "银联支付失败，可重新发起")
                            "launch_failed" -> Triple(false, "launch_failed", "无法启动云闪付（未安装或被拦截）")
                            else -> Triple(false, null, null)
                        }
                        settleExternal(launched, payOrders, result.extension,
                            definiteSuccess = ok, exit = exit, exitMessage = msg,
                            successUnknownMessage = "云闪付已返回成功，但订单尚未确认；请稍后重新打开账单查看")
                    }
                } else if (result.channel == "001" || result.channel == "102") {
                    val payload = result.payload
                    if (payload.isNullOrBlank()) {
                        error = "支付凭据尚未取得"
                    } else {
                        status = "正在唤起支付宝…"
                        val rs = alipayPayRaw(ctx, payload)
                        val (ok, exit, msg) = when (rs) {
                            "9000" -> Triple(true, null, null)
                            "6001" -> Triple(false, "cancelled", "已取消支付，可重新发起")
                            "4000" -> Triple(false, "failed", "支付宝支付失败，可重新发起")
                            "6002" -> Triple(false, null, "网络连接异常，请查询支付结果")
                            "launch_failed" -> Triple(false, "launch_failed", "无法启动支付宝")
                            else -> Triple(false, null, "支付宝已返回（$rs），但订单尚未确认；请稍后重新打开账单查看")
                        }
                        settleExternal(launched, payOrders, result.extension,
                            definiteSuccess = ok, exit = exit, exitMessage = msg,
                            successUnknownMessage = "支付宝已返回成功，但订单尚未确认；请稍后重新打开账单查看")
                    }
                } else {
                    error = "服务端返回的支付方式需要在哈啰处理（${result.channel}）"
                }
            } catch (e: Throwable) {
                error = e.message ?: e.javaClass.simpleName
                status = ""
            } finally {
                busy = false
            }
        }
    }

    HbWalletCheckout(
        item = itemName, amount = curAmount, options = options, selected = selected, pending = pendingPay,
        signingFields = signingFields, signing = signConfirm, loading = loading, busy = busy, polling = polling,
        done = done, stale = stale, error = error, notice = notice, status = status,
        onSelect = { opt ->
            if (!busy && !polling && pendingPay == null && opt.available) {
                selected = opt
                error = ""
            }
        },
        onConfirm = { opt ->
            if (signingFields.length() > 0) signConfirm = opt else doPay(opt)
        },
        onSign = { signConfirm?.let { signConfirm = null; doPay(it) } },
        onCancelSign = { signConfirm = null },
        onQuery = { pendingPay?.let { pd -> scope.launch { queryPending(pd) } } },
        onReselect = {
            val pd = pendingPay
            if (!queryOnly && !busy && !polling && pd != null && pd.canReselect && matchesBill(pd)) {
                pendingPay = null
                notice = ""
                loading = true
                scope.launch { loadChannels() }
            }
        },
        onReload = {
            if (!queryOnly && !loading && !busy && !polling && pendingPay == null) {
                loading = true
                scope.launch { loadChannels() }
            }
        },
        onDismiss = { if (!busy) onDismiss() },
    )
}

/**
 * 哈啰骑行卡 / 学生认证弹窗：
 *  - 学生认证状态（student.audit.info）
 *  - 我的骑行卡（tw.ridecard.user.list，businessType 1 单车 + 2 助力车，都带定位）
 *  - 校园卡商品（student.card.get.v3）
 *  - 普通骑行卡商品（tw.ridecard.commodity，businessType 1/2，可展开）
 * 选择并确认商品 → tw.standard.preOrder 预下单 → 打开收银台。
 */
@Composable
internal fun HbCardsDialog(
    client: HbClient,
    acc: HbAccount,
    region: HbRegion,
    store: HbStore,
    onDismiss: () -> Unit,
    onCardsLoaded: (List<HbUserCard>) -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    var audit by remember { mutableStateOf<HbStudentAudit?>(null) }
    var cards by remember { mutableStateOf<List<HbUserCard>>(emptyList()) }
    var nextPages by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var campusTitle by remember { mutableStateOf("校园骑行卡") }
    var campus by remember { mutableStateOf<List<HbProduct>>(emptyList()) }
    var ordinary by remember { mutableStateOf<List<HbProduct>>(emptyList()) }
    var outstanding by remember(acc.userGuid) {
        mutableStateOf(store.pendingPay()?.takeIf { !it.canReselect && ctx.hasAttempt(acc, it) })
    }
    var queryAttempt by remember(acc.userGuid) { mutableStateOf<HbPendingPay?>(null) }
    var purchase by remember { mutableStateOf<HbCardPurchase?>(null) }
    var bought by remember { mutableStateOf("") }
    var pos by remember { mutableStateOf<HbPosition?>(null) }

    suspend fun locate(): HbPosition? {
        // 先用系统缓存点（毫秒级）；缓存点过期/无缓存时最多等 6 秒新点
        val quick = runCatching { LocationProbe.peek(ctx) }.getOrNull()
            ?.takeIf { it.ageMs <= 300_000 && !it.isMock }
        val fix = quick ?: runCatching {
            withTimeoutOrNull(6_000) { withContext(Dispatchers.IO) { LocationProbe.fix(ctx) } }
        }.getOrNull()
        val p = fix?.let { HbPosition(it.latitude, it.longitude, it.accuracyM, it.ageMs) }
        pos = p
        return p
    }

    suspend fun loadAll() {
        loading = true
        error = ""
        status = ""
        audit = null
        campus = emptyList()
        ordinary = emptyList()
        val p = locate()
        // ★ 地区（adCode/cityCode）要用「当前定位」重新反查：store 里的 region 可能是几天前
        //   在别处缓存下来的（比如家在宁河、现在人在西青），服务端按 adCode 下发校园卡分组时
        //   就会漏掉助力车那一组。反查失败再退回原来的 region。
        var regeoNote = "pos=null"
        var regeoReg: HbRegion? = null
        if (p != null) {
            val rr = runCatching { client.regeo(p) }
            regeoNote = rr.fold({ "ok ${it.cityCode}/${it.adCode}/${it.label}" }, { "err ${it.message ?: it.javaClass.simpleName}" })
            regeoReg = rr.getOrNull()?.takeIf { it.valid && it.adCode.isNotBlank() }
            regeoReg?.let { store.saveRegion(it) }
        }
        val reg = regeoReg ?: region
        // 诊断（不含凭据）：定位年龄/精度、反查结果、实际使用的地区码 —— 排查校园卡分组用
        runCatching {
            java.io.File(ctx.cacheDir, "hb_cards_debug.json").writeText(
                org.json.JSONObject()
                    .put("locAgeMs", p?.ageMs ?: -1)
                    .put("locAcc", p?.accuracy ?: -1f)
                    .put("regeo", regeoNote)
                    .put("usedReg", "${reg.cityCode}/${reg.adCode}/${reg.label}")
                    .toString()
            )
        }
        // 四类请求并发跑，别一个接一个等（原来 6 个串行请求 + 定位最坏 27 秒）
        coroutineScope {
            val auditJob = async { runCatching { client.studentAudit(acc) } }
            val cardsJob = async {
                runCatching {
                    val merged = ArrayList<HbUserCard>()
                    val next = HashMap<Int, Int>()
                    for (type in 1..2) {
                        val page = client.userCards(acc, reg, p, type, 0)
                        merged += page.cards
                        if (page.hasNext) next[type] = 1
                    }
                    merged.distinctBy { it.businessType to it.guid } to next
                }
            }
            val campusJob = async { runCatching { client.campusProducts(acc, reg, p) } }
            val ordinaryJob = async { runCatching { client.ordinaryProducts(acc, reg, p) } }
            auditJob.await().onSuccess { audit = it }.onFailure { error = it.message ?: "" }
            cardsJob.await().onSuccess { (list, next) -> cards = list; nextPages = next; onCardsLoaded(list) }
                .onFailure { error = it.message ?: it.javaClass.simpleName }
            campusJob.await().onSuccess { (t, list) -> campusTitle = t; campus = list }
                .onFailure { error = "校园套餐加载失败，请稍后刷新" }
            ordinaryJob.await().onSuccess { ordinary = it }
                .onFailure { error = "普通套餐加载失败，请稍后刷新" }
        }
        loading = false
    }

    LaunchedEffect(Unit) { loadAll() }

    fun loadMoreCards() {
        if (busy || nextPages.isEmpty()) return
        busy = true
        scope.launch {
            try {
                val merged = cards.toMutableList()
                val next = nextPages.toMutableMap()
                for ((type, index) in nextPages) {
                    val page = client.userCards(acc, region, pos, type, index)
                    merged += page.cards
                    if (page.hasNext) next[type] = index + 1 else next.remove(type)
                }
                cards = merged.distinctBy { it.businessType to it.guid }
                nextPages = next
                onCardsLoaded(cards)
            } catch (e: Throwable) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    fun buy(prod: HbProduct) {
        if (busy || loading || outstanding != null || purchase != null) return
        if (store.pendingPay()?.canReselect == false) {
            error = "上一笔支付尚未确认，请返回原订单查询。"
            return
        }
        if (!prod.purchasable) {
            error = prod.unavailableReason ?: "该商品当前不可购买"
            return
        }
        busy = true
        error = ""
        bought = ""
        status = "正在创建购卡订单…"
        scope.launch {
            try {
                purchase = client.preOrderCard(acc, prod, region, pos)
                status = ""
            } catch (e: Throwable) {
                error = e.message ?: e.javaClass.simpleName
                status = ""
            } finally {
                busy = false
            }
        }
    }

    val previous = queryAttempt
    if (previous != null) {
        HbPayDialog(
            client = client, acc = acc, region = region, store = store,
            orders = previous.orders, amount = previous.amount, businessType = previous.businessType,
            scene = "", itemName = "上次支付 · 仅查询结果", queryOnly = true,
            onDismiss = {
                outstanding = store.pendingPay()?.takeIf { !it.canReselect && ctx.hasAttempt(acc, it) }
                queryAttempt = null
            },
            onPaid = {
                outstanding = null
                queryAttempt = null
                loading = true
                scope.launch { loadAll(); status = "上次支付已确认，请查看最新权益或行程账单。" }
            },
        )
        return
    }
    val curPurchase = purchase
    if (curPurchase != null) {
        HbPayDialog(
            client = client, acc = acc, region = region, store = store,
            orders = curPurchase.orders, amount = curPurchase.amount,
            businessType = curPurchase.businessType, scene = curPurchase.scene,
            onDismiss = {
                val pd = store.pendingPay()
                outstanding = pd?.takeIf { !it.canReselect && ctx.hasAttempt(acc, it) }
                purchase = null
            },
            onPaid = {
                bought = curPurchase.name.ifBlank { "骑行卡" }
                purchase = null
                outstanding = null
                loading = true
                scope.launch { loadAll() }
            },
            signingFields = curPurchase.signingFields,
            itemName = curPurchase.name.ifBlank { "骑行卡" },
        )
        return
    }
    HbWalletCenter(
        cards = cards, audit = audit, campusTitle = campusTitle, campus = campus, ordinary = ordinary,
        loading = loading, busy = busy, bought = bought, status = status, error = error,
        more = nextPages.isNotEmpty(), onMore = { loadMoreCards() },
        onRefresh = { if (!busy && !loading) { loading = true; scope.launch { loadAll() } } },
        onBuy = { buy(it) },
        resumePayment = outstanding?.let { pending -> { queryAttempt = pending } },
        onDismiss = { if (!busy) onDismiss() },
    )
}
