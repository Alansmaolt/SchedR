package com.schedule.rachelding.hellobike

import android.content.Context
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.conflate
import com.schedule.rachelding.data.local.Crypto
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 哈啰单车本机存储。
 *
 * 账号资料（手机号 / userGuid / ticket / 地区）与 token 都走 Android Keystore（复用 [Crypto]）加密，
 * 不再明文落 SharedPreferences。另存：ssid、当前骑行快照、待确认支付尝试、最近结束的骑行、
 * 待对账的预校验记录。骑行与支付记录保留是为了「杀进程后先对账」：下次打开先查服务端，
 * 而不是直接允许再开一辆车或重复下单。
 */
internal class HbStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("priv_hellobike", Context.MODE_PRIVATE)

    // ── 账号（支持多账号：按 userGuid 存，active 指向当前） ───────────────

    fun changes() = kotlinx.coroutines.flow.callbackFlow {
        val observer = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == KEY_ACTIVE || key == KEY_ACCOUNTS || key == KEY_SESSIONS || key == KEY_RIDE) trySend(Unit)
        }
        prefs.registerOnSharedPreferenceChangeListener(observer)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(observer) }
    }.conflate()

    private fun readAccounts(): MutableList<HbAccount> {
        val raw = prefs.getString(KEY_ACCOUNTS, null)?.let { Crypto.decryptOrNull(it) } ?: return mutableListOf()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return mutableListOf()
        val out = ArrayList<HbAccount>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val guid = o.str("userGuid").orEmpty()
            val token = o.str("tokenEnc")?.let { Crypto.decryptOrNull(it) }.orEmpty()
            if (guid.isBlank() || token.isBlank()) continue
            out += HbAccount(
                phone = o.str("phone").orEmpty(), token = token, userGuid = guid,
                ticket = o.str("ticket").orEmpty(),
                cityCode = o.str("cityCode").orEmpty(),
                adCode = o.str("adCode").orEmpty(),
                regionLabel = o.str("regionLabel").orEmpty(),
            )
        }
        return out
    }

    private fun writeAccounts(list: List<HbAccount>) {
        val arr = JSONArray()
        for (a in list) {
            arr.put(JSONObject()
                .put("phone", a.phone)
                .put("userGuid", a.userGuid)
                .put("tokenEnc", Crypto.encrypt(a.token))
                .put("ticket", a.ticket)
                .put("cityCode", a.cityCode)
                .put("adCode", a.adCode)
                .put("regionLabel", a.regionLabel))
        }
        prefs.edit().putString(KEY_ACCOUNTS, Crypto.encrypt(arr.toString())).apply()
    }

    /** 所有已保存的账号（当前账号在第一位） */
    fun accounts(): List<HbAccount> {
        val active = prefs.getString(KEY_ACTIVE, "").orEmpty()
        val all = readAccounts()
        val cur = all.firstOrNull { it.userGuid == active } ?: all.firstOrNull()
        if (cur == null) return emptyList()
        return listOf(cur) + all.filter { it.userGuid != cur.userGuid }
    }

    fun account(): HbAccount? = accounts().firstOrNull()

    fun saveAccount(acc: HbAccount) {
        val list = readAccounts().filterNot { it.userGuid == acc.userGuid }.toMutableList()
        list.add(0, acc)
        while (list.size > 5) list.removeAt(list.size - 1)
        writeAccounts(list)
        prefs.edit().putString(KEY_ACTIVE, acc.userGuid).apply()
    }

    fun switchAccount(guid: String) {
        if (readAccounts().any { it.userGuid == guid }) {
            prefs.edit().putString(KEY_ACTIVE, guid).apply()
        }
    }

    fun updateTicket(ticket: String) {
        if (ticket.isBlank()) return
        account()?.let { saveAccount(it.copy(ticket = ticket)) }
    }

    /** 退出当前账号（其他已保存账号保留） */
    fun clearAccount() {
        val cur = account() ?: return
        val rest = readAccounts().filterNot { it.userGuid == cur.userGuid }
        writeAccounts(rest)
        val next = rest.firstOrNull()?.userGuid.orEmpty()
        prefs.edit().putString(KEY_ACTIVE, next).apply()
    }

    /** 清掉全部账号（含旧版遗留加密 token） */
    fun clearAllAccounts() {
        prefs.edit().remove(KEY_ACCOUNTS).remove(KEY_ACTIVE).remove(KEY_TOKEN).remove(KEY_PROFILE).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    /** 登录用的 32 位十六进制 ssid（只生成一次、持久保存） */
    fun ssid(): String {
        val cur = prefs.getString(KEY_SSID, "").orEmpty()
        if (cur.matches(Regex("[a-f0-9]{32}"))) return cur
        val fresh = UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString(KEY_SSID, fresh).apply()
        return fresh
    }

    fun saveRegion(r: HbRegion, patchAccount: Boolean = true) {
        if (patchAccount) {
            account()?.let { saveAccount(it.copy(cityCode = r.cityCode, adCode = r.adCode, regionLabel = r.label)) }
        }
    }

    fun region(): HbRegion {
        val a = account()
        return HbRegion(
            cityCode = a?.cityCode.orEmpty(),
            adCode = a?.adCode.orEmpty(),
            label = a?.regionLabel.orEmpty(),
        )
    }

    /** 已购卡缓存：按当前账号隔离并加密，页面重进时先显示上次结果，再刷新服务端。 */
    fun userCards(ownerGuid: String): List<HbUserCard>? {
        if (ownerGuid.isBlank()) return null
        val raw = prefs.getString(walletCardsKey(ownerGuid), null)?.let { Crypto.decryptOrNull(it) } ?: return null
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                HbUserCard(
                    guid = o.str("guid").orEmpty(),
                    businessType = o.optIntOrNull("businessType") ?: 1,
                    name = o.str("name").orEmpty(),
                    remainDay = o.optIntOrNull("remainDay"),
                    status = o.optIntOrNull("status"),
                    expireSecond = o.optLongOrNull("expireSecond"),
                    desc = o.str("desc").orEmpty(),
                    renewable = o.optBoolean("renewable", false),
                    remainTimes = o.optIntOrNull("remainTimes"),
                    totalTimes = o.optIntOrNull("totalTimes"),
                )
            }.filter { it.guid.isNotBlank() }
        }.getOrNull()
    }

    fun saveUserCards(ownerGuid: String, cards: List<HbUserCard>) {
        if (ownerGuid.isBlank()) return
        val arr = JSONArray()
        cards.forEach { card ->
            arr.put(JSONObject()
                .put("guid", card.guid)
                .put("businessType", card.businessType)
                .put("name", card.name)
                .put("remainDay", card.remainDay ?: JSONObject.NULL)
                .put("status", card.status ?: JSONObject.NULL)
                .put("expireSecond", card.expireSecond ?: JSONObject.NULL)
                .put("desc", card.desc)
                .put("renewable", card.renewable)
                .put("remainTimes", card.remainTimes ?: JSONObject.NULL)
                .put("totalTimes", card.totalTimes ?: JSONObject.NULL))
        }
        prefs.edit().putString(walletCardsKey(ownerGuid), Crypto.encrypt(arr.toString())).apply()
    }

    private fun walletCardsKey(ownerGuid: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(ownerGuid.toByteArray())
        val suffix = digest.joinToString("") { "%02x".format(it) }
        return "wallet_cards_$suffix"
    }

    // ── 多会话（每条含 phase / settlement / 凭证时间；按账号保留最近 20 条） ──

    fun allSessions(): List<HbSession> = runCatching {
        val raw = prefs.getString(KEY_SESSIONS, null)?.let { Crypto.decryptOrNull(it) } ?: return emptyList()
        val arr = JSONArray(raw)
        val out = ArrayList<HbSession>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val guid = o.str("rideGuid") ?: continue
            out += HbSession(
                rideGuid = guid,
                ownerGuid = o.str("ownerGuid").orEmpty(),
                bikeNo = o.str("bikeNo").orEmpty(),
                phase = o.str("phase").orEmpty().ifBlank { PHASE_RIDING },
                settlement = o.str("settlement").orEmpty().ifBlank { SETTLE_UNKNOWN },
                startedAtWall = o.optLongOrNull("startedAtWall") ?: 0L,
                endedAtWall = o.optLongOrNull("endedAtWall") ?: 0L,
                priceRule = o.str("priceRule").orEmpty(),
                amount = o.str("amount").orEmpty(),
                seconds = o.optLongOrNull("seconds"),
                distance = o.str("distance").orEmpty(),
                cityCode = o.str("cityCode").orEmpty(),
                adCode = o.str("adCode").orEmpty(),
                regionLabel = o.str("regionLabel").orEmpty(),
                tempLocked = o.optBoolean("tempLocked", false),
                tempSupported = o.optBoolean("tempSupported", false),
                pendingClose = o.optBoolean("pendingClose", false),
                tempMaxSeconds = o.optIntOrNull("tempMaxSeconds") ?: 0,
                tempAction = o.str("tempAction"),
                tempProofAt = o.optLongOrNull("tempProofAt") ?: 0L,
                closeProofAt = o.optLongOrNull("closeProofAt") ?: 0L,
                unlockConfirmed = o.optBoolean("unlockConfirmed", false),
                uncertain = o.optBoolean("uncertain", false),
                tradeId = o.str("tradeId").orEmpty(),
            )
        }
        out
    }.getOrDefault(emptyList())

    private fun writeSessions(list: List<HbSession>) {
        val arr = JSONArray()
        for (s in list) {
            arr.put(
                JSONObject()
                    .put("rideGuid", s.rideGuid).put("ownerGuid", s.ownerGuid).put("bikeNo", s.bikeNo)
                    .put("phase", s.phase).put("settlement", s.settlement)
                    .put("startedAtWall", s.startedAtWall).put("endedAtWall", s.endedAtWall)
                    .put("priceRule", s.priceRule).put("amount", s.amount)
                    .put("seconds", s.seconds ?: JSONObject.NULL).put("distance", s.distance)
                    .put("cityCode", s.cityCode).put("adCode", s.adCode).put("regionLabel", s.regionLabel)
                    .put("tempLocked", s.tempLocked).put("tempSupported", s.tempSupported)
                    .put("pendingClose", s.pendingClose).put("tempMaxSeconds", s.tempMaxSeconds)
                    .put("tempAction", s.tempAction ?: JSONObject.NULL)
                    .put("tempProofAt", s.tempProofAt).put("closeProofAt", s.closeProofAt)
                    .put("unlockConfirmed", s.unlockConfirmed).put("uncertain", s.uncertain)
                    .put("tradeId", s.tradeId),
            )
        }
        prefs.edit().putString(KEY_SESSIONS, Crypto.encrypt(arr.toString())).apply()
    }

    private fun legacyRide(): HbSession? = runCatching {
        val raw = prefs.getString(KEY_RIDE, null)?.let { Crypto.decryptOrNull(it) } ?: return null
        val o = JSONObject(raw)
        HbSession(
            rideGuid = o.str("rideGuid").orEmpty(),
            bikeNo = o.str("bikeNo").orEmpty(),
            phase = o.str("phase").orEmpty().ifBlank { PHASE_RIDING },
            startedAtWall = o.optLongOrNull("startedAtWall") ?: 0L,
            priceRule = o.str("priceRule").orEmpty(),
            tempLocked = o.optBoolean("tempLocked", false),
            tempSupported = o.optBoolean("tempSupported", false),
            pendingClose = o.optBoolean("pendingClose", false),
            tempMaxSeconds = o.optIntOrNull("tempMaxSeconds") ?: 0,
        )
    }.getOrNull()

    /** 指定账号的全部会话（进行中的排最前，其余按时间倒序） */
    fun sessions(ownerGuid: String): List<HbSession> {
        var all = allSessions()
        if (all.isEmpty()) {
            val legacy = legacyRide()
            if (legacy != null && legacy.rideGuid.isNotBlank()) {
                val migrated = legacy.copy(ownerGuid = ownerGuid)
                writeSessions(listOf(migrated))
                prefs.edit().remove(KEY_RIDE).apply()
                all = listOf(migrated)
            }
        }
        val filtered = all.filter { ownerGuid.isBlank() || it.ownerGuid == ownerGuid || it.ownerGuid.isBlank() }
        return filtered.sortedWith(
            compareByDescending<HbSession> { it.riding }
                .thenByDescending { if (it.endedAtWall > 0) it.endedAtWall else it.startedAtWall },
        )
    }

    fun upsertSession(s: HbSession) {
        if (s.rideGuid.isBlank()) return
        val list = allSessions().toMutableList()
        val idx = list.indexOfFirst {
            it.rideGuid == s.rideGuid &&
                (it.ownerGuid == s.ownerGuid || it.ownerGuid.isBlank() || s.ownerGuid.isBlank())
        }
        if (idx >= 0) list[idx] = s else list.add(0, s)
        // 每个账号最多保留 20 条已结束会话；进行中的永不淘汰
        val kept = ArrayList<HbSession>()
        val counts = HashMap<String, Int>()
        for (x in list.sortedWith(compareByDescending<HbSession> { it.riding })) {
            val n = counts[x.ownerGuid] ?: 0
            if (x.riding || n < 20) {
                kept += x
                counts[x.ownerGuid] = n + 1
            }
        }
        writeSessions(kept)
    }

    fun clearOwnerSessions(ownerGuid: String) {
        if (ownerGuid.isBlank()) return
        writeSessions(allSessions().filterNot { it.ownerGuid == ownerGuid })
    }

    fun patchSession(rideGuid: String, ownerGuid: String = "", f: (HbSession) -> HbSession): HbSession? {
        if (rideGuid.isBlank()) return null
        val cur = allSessions().firstOrNull {
            it.rideGuid == rideGuid && (ownerGuid.isBlank() || it.ownerGuid == ownerGuid || it.ownerGuid.isBlank())
        } ?: return null
        val next = f(cur)
        upsertSession(next)
        return next
    }

    /** 当前进行中的骑行会话（由多会话表派生） */
    fun ride(): HBRideSnapshot? {
        val a = account() ?: return null
        return sessions(a.userGuid).firstOrNull { it.riding }
    }

    fun saveRide(r: HBRideSnapshot?) {
        if (r == null) return
        if (r.rideGuid.isBlank()) return
        val a = account()
        val owner = r.ownerGuid.ifBlank { a?.userGuid.orEmpty() }
        upsertSession(r.copy(ownerGuid = owner))
    }

    // ── 待对账的预校验（预校验成功即落盘，崩溃后可以 order.status 对账） ──────

    fun pendingPrecheck(): HbPendingPrecheck? = runCatching {
        val raw = prefs.getString(KEY_PENDING_PRECHECK, null)?.let { Crypto.decryptOrNull(it) } ?: return null
        val o = JSONObject(raw)
        HbPendingPrecheck(
            orderGuid = o.str("orderGuid").orEmpty(),
            bikeNo = o.str("bikeNo").orEmpty(),
            priceRule = o.str("priceRule").orEmpty(),
            savedAtWall = o.optLongOrNull("savedAtWall") ?: 0L,
            cityCode = o.str("cityCode").orEmpty(),
            adCode = o.str("adCode").orEmpty(),
            regionLabel = o.str("regionLabel").orEmpty(),
            lat = o.optDouble("lat", 0.0),
            lng = o.optDouble("lng", 0.0),
            accuracy = o.optDouble("accuracy", 0.0).toFloat(),
            ageMs = o.optLongOrNull("ageMs") ?: 0L,
            scanReqId = o.str("scanReqId").orEmpty(),
        )
    }.getOrNull()

    fun savePendingPrecheck(p: HbPendingPrecheck?) {
        if (p == null) {
            prefs.edit().remove(KEY_PENDING_PRECHECK).apply()
            return
        }
        val o = JSONObject().put("orderGuid", p.orderGuid).put("bikeNo", p.bikeNo)
            .put("priceRule", p.priceRule).put("savedAtWall", p.savedAtWall)
            .put("cityCode", p.cityCode).put("adCode", p.adCode).put("regionLabel", p.regionLabel)
            .put("lat", p.lat).put("lng", p.lng).put("accuracy", p.accuracy.toDouble())
            .put("ageMs", p.ageMs).put("scanReqId", p.scanReqId)
        prefs.edit().putString(KEY_PENDING_PRECHECK, Crypto.encrypt(o.toString())).apply()
    }

    // ── 最近结束的骑行 & 最近订单号 ─────────────────────────────────────

    fun lastEndedGuid(): String = prefs.getString(KEY_LAST_ENDED, "").orEmpty()

    fun setLastEnded(guid: String) {
        prefs.edit().putString(KEY_LAST_ENDED, guid).apply()
    }

    fun clearLastEnded() {
        prefs.edit().remove(KEY_LAST_ENDED).apply()
    }

    fun lastTradeId(): String = prefs.getString(KEY_LAST_TRADE_ID, "").orEmpty()

    fun setLastTradeId(id: String) {
        if (id.isBlank()) return
        prefs.edit().putString(KEY_LAST_TRADE_ID, id).apply()
    }

    fun endedRides(): List<HbEndedRide> = runCatching {
        val raw = prefs.getString(KEY_ENDED_LIST, null)?.let { Crypto.decryptOrNull(it) } ?: return emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val guid = o.str("guid") ?: return@mapNotNull null
            HbEndedRide(guid, o.str("bikeNo").orEmpty(), o.optLongOrNull("endedAt") ?: 0L,
                o.str("amount").orEmpty(), o.optBoolean("paid", false))
        }
    }.getOrDefault(emptyList())

    fun recordEnded(ride: HbEndedRide) {
        val list = endedRides().filterNot { it.guid == ride.guid }.toMutableList()
        list.add(0, ride)
        while (list.size > 10) list.removeAt(list.size - 1)
        val arr = JSONArray()
        for (r in list) {
            arr.put(JSONObject().put("guid", r.guid).put("bikeNo", r.bikeNo)
                .put("endedAt", r.endedAt).put("amount", r.amount).put("paid", r.paid))
        }
        prefs.edit().putString(KEY_ENDED_LIST, Crypto.encrypt(arr.toString())).apply()
    }

    fun markEndedPaid(guid: String, amount: String = "") {
        val list = endedRides().map {
            if (it.guid == guid) it.copy(paid = true, amount = amount.ifBlank { it.amount }) else it
        }
        val arr = JSONArray()
        for (r in list) {
            arr.put(JSONObject().put("guid", r.guid).put("bikeNo", r.bikeNo)
                .put("endedAt", r.endedAt).put("amount", r.amount).put("paid", r.paid))
        }
        prefs.edit().putString(KEY_ENDED_LIST, Crypto.encrypt(arr.toString())).apply()
    }

    // ── 待确认的支付尝试（先落盘再下单，防重复扣款；带确认粒度） ─────────

    private fun readPayOrders(arr: JSONArray?): List<HbPayOrder> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val x = arr.optJSONObject(i) ?: return@mapNotNull null
            val g = x.str("guid") ?: return@mapNotNull null
            HbPayOrder(guid = g, amount = x.str("amount").orEmpty(),
                orderId = x.str("orderId").orEmpty(), businessType = x.str("businessType") ?: "1")
        }
    }

    private fun writePayOrders(list: List<HbPayOrder>): JSONArray {
        val arr = JSONArray()
        for (x in list) {
            arr.put(JSONObject().put("guid", x.guid).put("amount", x.amount)
                .put("orderId", x.orderId).put("businessType", x.businessType))
        }
        return arr
    }

    fun pendingPay(): HbPendingPay? = runCatching {
        val raw = prefs.getString(KEY_PENDING_PAY, null)?.let { Crypto.decryptOrNull(it) } ?: return null
        val o = JSONObject(raw)
        val orders = readPayOrders(o.optJSONArray("orders"))
        if (orders.isEmpty()) return null
        val confirmed = LinkedHashSet<String>()
        o.optJSONArray("confirmedGuids")?.let { a ->
            for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let { confirmed += it }
        }
        val billed = o.optJSONArray("billedOrders")?.let { readPayOrders(it) } ?: emptyList()
        HbPendingPay(
            orders = orders,
            channel = o.str("channel").orEmpty(),
            businessType = o.str("businessType") ?: "1",
            amount = o.str("amount").orEmpty(),
            extension = o.optJSONObject("extension") ?: JSONObject(),
            createdAt = o.optLongOrNull("createdAt") ?: 0L,
            displayAmount = o.str("displayAmount").orEmpty(),
            confirmedGuids = confirmed,
            retryableExit = o.str("retryableExit"),
            billedOrders = billed,
        )
    }.getOrNull()

    fun savePendingPay(p: HbPendingPay?) {
        if (p == null) {
            prefs.edit().remove(KEY_PENDING_PAY).apply()
            return
        }
        val confirmed = JSONArray()
        for (g in p.confirmedGuids) confirmed.put(g)
        val o = JSONObject()
            .put("orders", writePayOrders(p.orders))
            .put("channel", p.channel)
            .put("businessType", p.businessType)
            .put("amount", p.amount)
            .put("extension", p.extension)
            .put("createdAt", p.createdAt)
            .put("displayAmount", p.displayAmount)
            .put("confirmedGuids", confirmed)
            .put("retryableExit", p.retryableExit ?: JSONObject.NULL)
            .put("billedOrders", writePayOrders(p.billedOrders))
        prefs.edit().putString(KEY_PENDING_PAY, Crypto.encrypt(o.toString())).apply()
    }

    /** 还车 firstOperate：同一订单同一操作首次 0，之后 1 */
    fun firstReturnOperate(orderGuid: String, operation: Int): Int {
        val lastOrder = prefs.getString(KEY_LAST_CLOSE_ORDER, "")
        val lastOp = prefs.getInt(KEY_LAST_CLOSE_OP, -1)
        val first = if (lastOrder == orderGuid && lastOp != operation) 1 else 0
        prefs.edit().putString(KEY_LAST_CLOSE_ORDER, orderGuid).putInt(KEY_LAST_CLOSE_OP, operation).apply()
        return first
    }

    companion object {
        const val PHASE_OPENING = "opening"
        const val PHASE_RIDING = "riding"
        const val PHASE_CLOSING = "closing"

        private const val KEY_TOKEN = "token_enc"
        private const val KEY_PROFILE = "profile_enc"
        private const val KEY_ACCOUNTS = "accounts_enc"
        private const val KEY_ACTIVE = "active_guid"
        private const val KEY_SSID = "ssid"
        private const val KEY_RIDE = "ride"
        private const val KEY_PENDING_PRECHECK = "pending_precheck"
        private const val KEY_PENDING_PAY = "pending_pay"
        private const val KEY_ENDED_LIST = "ended_list"
        private const val KEY_LAST_ENDED = "last_ended_guid"
        private const val KEY_LAST_TRADE_ID = "last_trade_id"
        private const val KEY_LAST_CLOSE_ORDER = "last_close_order"
        private const val KEY_LAST_CLOSE_OP = "last_close_op"
        private const val KEY_SESSIONS = "sessions_v2"
        // 旧版明文键（仅用于迁移读取）
        private const val KEY_GUID = "user_guid"
        private const val KEY_PHONE = "phone"
        private const val KEY_TICKET = "ticket"
        private const val KEY_CITY = "city_code"
        private const val KEY_AD = "ad_code"
        private const val KEY_REGION_LABEL = "region_label"
    }
}

internal const val PHASE_ENDED = "ended"
internal const val SETTLE_UNKNOWN = "unknown"
internal const val SETTLE_PENDING = "pending"
internal const val SETTLE_PAYING = "paying"
internal const val SETTLE_PAID = "paid"
internal const val SETTLE_CLOSED = "closed"

/** 哈啰骑行会话（多会话状态机的一条；含阶段 / 结算 / 临时锁车与还车凭证时间 / 不确定标记） */
internal data class HbSession(
    val rideGuid: String,
    val ownerGuid: String = "",
    val bikeNo: String = "",
    val phase: String = HbStore.PHASE_RIDING,
    val settlement: String = SETTLE_UNKNOWN,
    val startedAtWall: Long = 0L,
    val endedAtWall: Long = 0L,
    val priceRule: String = "",
    val amount: String = "",
    val seconds: Long? = null,
    val distance: String = "",
    val cityCode: String = "",
    val adCode: String = "",
    val regionLabel: String = "",
    val tempLocked: Boolean = false,
    val tempSupported: Boolean = false,
    val pendingClose: Boolean = false,
    val tempMaxSeconds: Int = 0,
    /** 临时锁车/恢复骑行的动作（lock / unlock），null 表示无进行中的动作 */
    val tempAction: String? = null,
    /** 临时锁车凭证时间（elapsedRealtime） */
    val tempProofAt: Long = 0L,
    /** 还车位置校验凭证时间（elapsedRealtime） */
    val closeProofAt: Long = 0L,
    val unlockConfirmed: Boolean = false,
    /** 上次操作结果未确认（开锁/锁车/还车失败或超时） */
    val uncertain: Boolean = false,
    val tradeId: String = "",
) {
    val riding: Boolean get() = phase != PHASE_ENDED
    val settled: Boolean get() = phase == PHASE_ENDED && settlement == SETTLE_PAID
    val dismissible: Boolean get() = phase == PHASE_ENDED && (settlement == SETTLE_PAID || settlement == SETTLE_CLOSED)
}

internal typealias HBRideSnapshot = HbSession

internal data class HbPendingPrecheck(
    val orderGuid: String,
    val bikeNo: String,
    val priceRule: String,
    val savedAtWall: Long,
    val cityCode: String = "",
    val adCode: String = "",
    val regionLabel: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val accuracy: Float = 0f,
    val ageMs: Long = 0L,
    val scanReqId: String = "",
)

internal data class HbEndedRide(
    val guid: String,
    val bikeNo: String,
    val endedAt: Long,
    val amount: String,
    val paid: Boolean,
)

internal data class HbPendingPay(
    val orders: List<HbPayOrder>,
    val channel: String,
    val businessType: String,
    val amount: String,
    val extension: JSONObject,
    val createdAt: Long,
    /** 用户看到的下单金额（与 billedOrders 对应） */
    val displayAmount: String = "",
    /** 已查单确认的订单 guid（可部分确认） */
    val confirmedGuids: Set<String> = emptySet(),
    /** 明确可重试的退出原因：cancelled / failed / launch_failed */
    val retryableExit: String? = null,
    /** 下单时的账单订单快照（金额/优惠变化时用于对比） */
    val billedOrders: List<HbPayOrder> = emptyList(),
) {
    val allConfirmed: Boolean get() = orders.isNotEmpty() && orders.all { it.guid in confirmedGuids }
}
