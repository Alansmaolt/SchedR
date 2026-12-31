package com.schedule.rachelding.hellobike

import android.content.Context
import android.webkit.WebSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 哈啰单车协议客户端（按官方 7.0.75 / H5 AppHelloMiniBrand 的接口整理重写）。
 *
 * 协议来源：第三方开源实现（Mercury000/HUEL-yktwx 的协议层 + tosasitill/hellobike 的流程约束），
 * 仅照协议重写，不复制其代码。所有接口都是 `{code, data, msg}` 信封；code==0 成功，
 * 103 / -10003 是登录态失效。登录链路：sendCodeV3 → (slideCaptcha 滑块) → login。
 */
class HbException(
    message: String,
    val loginExpired: Boolean = false,
    val officialRequired: Boolean = false,
    val code: Int? = null,
) : Exception(message)

/** 账号登录态（token 由 Store 加密保存） */
data class HbAccount(
    val phone: String,
    val token: String,
    val userGuid: String,
    val ticket: String = "",
    val cityCode: String = "",
    val adCode: String = "",
    val regionLabel: String = "",
)

data class HbRegion(val cityCode: String, val adCode: String, val label: String) {
    val valid: Boolean get() = cityCode.isNotBlank() && adCode.isNotBlank()
}

data class HbPosition(val lat: Double, val lng: Double, val accuracy: Float, val ageMs: Long)

data class HbSmsResult(val sliderRequired: Boolean = false, val challenge: String? = null)

class HbSlider(
    val background: ByteArray,
    val piece: ByteArray,
    val y: Int,
    val width: Int,
    val height: Int,
    val pieceWidth: Int,
    val pieceHeight: Int,
) {
    val maximum: Int get() = (width - pieceWidth).coerceAtLeast(1)
}

data class HbPrecheck(
    val bikeNo: String,
    val orderGuid: String,
    val priceRule: String,
    val notice: String? = null,
    val preparedAtElapsed: Long = 0L,
    val serverUnlockStarted: Boolean = false,
    val skipConfirmation: Boolean = false,
    val userConfirmContinueRide: Boolean = false,
    val scanReqId: String = "",
)

data class HbRide(
    val rideGuid: String,
    val bikeNo: String,
    /** 0 骑行 / 1 临时锁车 / 2 已结束 */
    val status: Int,
    val seconds: Long? = null,
    val temporaryLockSupported: Boolean = false,
)

data class HbOrderStatus(val rideStatus: Int?, val subStatus: Int?, val detail: String? = null) {
    val opening: Boolean get() = rideStatus == 20 && subStatus in setOf(22, 23)
    val unlocked: Boolean get() = rideStatus == 20 && subStatus !in setOf(22, 23)
    val ended: Boolean get() = rideStatus == 30
    /** 锁具卡住（subStatus=-12），开锁轮询里要放缓并提示 */
    val lockStuck: Boolean get() = !unlocked && subStatus == -12
}

data class HbCloseReading(
    val processing: Boolean,
    val ready: Boolean,
    val completed: Boolean = false,
    val skipConfirmation: Boolean = false,
    val detail: String? = null,
)

data class HbEndInfo(val settled: Boolean, val amount: String?, val durationSeconds: Int?, val distance: String?, val detail: String?)

/** 一笔待支付/已支付的账单（payNo 即 guid） */
data class HbPayOrder(val guid: String, val amount: String, val orderId: String = "", val businessType: String = "1")

/** 骑行账单（user.artemis.pay.page.order.detail） */
data class HbPayDetail(
    val rideGuid: String,
    val tradeId: String,
    val amount: String?,
    /** paid / closed / pending / unknown */
    val state: String,
    val orders: List<HbPayOrder>,
    val unsupported: String? = null,
)

/** 收银台渠道（com.alphapay.getPayChannel） */
data class HbPayOption(
    val channel: String,
    val name: String,
    val amount: String,
    val available: Boolean,
    val reason: String?,
    val defaultSelected: Boolean,
    val selectionId: String,
    val marketingActivityId: String?,
    val marketingType: String?,
    val channelOperationInfoExt: String?,
    val extension: JSONObject,
    val nativeFields: JSONObject,
)

/** 下单结果（com.alphapay.paymentOrder.pay）：payload 是支付宝 orderInfo 串（余额渠道为 null） */
data class HbPayResult(val channel: String, val orders: List<HbPayOrder>, val payload: String?, val extension: JSONObject)

data class HbStudentAudit(val authState: Int?, val userType: Int?) {
    val label: String get() = when (authState) {
        0 -> "未认证"
        1 -> "认证中，请耐心等待"
        2 -> when (userType) { 1 -> "学生认证已通过"; 2 -> "教职工认证已通过"; else -> "已认证" }
        3 -> "认证失败，请重新认证"
        else -> "认证状态暂未确认"
    }
}

data class HbUserCard(
    val guid: String,
    val businessType: Int,
    val name: String,
    val remainDay: Int?,
    val status: Int?,
    val expireSecond: Long?,
    val desc: String,
    val renewable: Boolean,
    /** 次卡剩余次数（接口字段名不固定，扫描 remain/left/surplus/… 命中的数字） */
    val remainTimes: Int? = null,
    /** 次卡总次数 */
    val totalTimes: Int? = null,
) {
    val statusLabel: String get() = when (status) {
        0 -> "生效中"; 10 -> "待启用"; 40 -> "冻结中"; 41 -> "待激活"
        50, 60, 70 -> "已失效"
        else -> status?.let { "状态 $it" } ?: "状态暂未返回"
    }
}

data class HbCardPage(val cards: List<HbUserCard>, val hasNext: Boolean)

/** 骑行卡 / 校园卡商品；raw 保留服务端原对象供 preOrder 使用 */
data class HbProduct(
    val key: String,
    val name: String,
    val price: String,
    val desc: String,
    val section: String,
    val campus: Boolean,
    val raw: JSONObject,
) {
    val purchasable: Boolean get() = campus || (raw.optIntOrNull("canBuy") ?: 0) <= 1
    val unavailableReason: String?
        get() = if (campus) null else when (raw.optIntOrNull("canBuy")) {
            2 -> "该账号已停止购卡"
            3 -> "骑行卡数量已达上限"
            else -> null
        }
    val signingRequired: Boolean get() = raw.optIntOrNull("paymentLimit") == 1
}

/** 骑行卡预下单结果（tw.standard.preOrder） */
data class HbCardPurchase(
    val name: String,
    val orders: List<HbPayOrder>,
    val amount: String,
    val businessType: String,
    val scene: String,
    val region: HbRegion?,
    /** 签约代扣（连续包月等）附加字段：非空时渠道固定走 102 支付宝 */
    val signingFields: JSONObject = JSONObject(),
)

internal object HbProtocol {
    /** 官方 APK 证书 SHA-256 的 Base64（含末尾换行），登录字段 apkSignHash */
    const val APK_SIGN_HASH = "zkrFhoDpIPlkKlif+uTNtL1EYctTSHr7vJ/GE641gE4=\n"
    const val LBS_APP_KEY = "oho_ride_mobile_page"
    const val LBS_SIGNING_KEY = "eabd21e6da6fa1c0f0d6621c2f498a7a"
    const val VERSION = "7.0.75"
    const val H5_VERSION = "7.0.70"
    const val CHANNEL = "a0010005"
}

internal class HbClient(private val ctx: Context) {

    private val userAgent: String by lazy {
        runCatching { WebSettings.getDefaultUserAgent(ctx) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Mobile Safari/537.36"
    }

    // ── 入口：按 action 分派 host / path / 内容类型 ─────────────────────

    private fun endpoint(action: String): String = when {
        action == "user.account.login" -> "https://api.hellobike.com/auth"
        action == "user.account.sendCodeV3" || action == "user.account.slideCaptcha" ->
            "https://api.hellobike.com/api"
        action == "hello.lbs.code.regeo" ->
            "https://hello-location-based-services.hellobike.com/api?$action"
        action == "tw.end.module.info" -> "https://ebike.hellobike.com/api?$action"
        action == "user.ride.bikeCheck" -> "https://bike.hellobike.com/api"
        // 收银台（com.alphapay.*）必须走 api.hellobike.com；走 bike 会报「the xml config for route … is not set」
        action in PAY_ACTIONS -> "https://api.hellobike.com/api"
        else -> {
            val host = if (action.startsWith("user.tw.") || action == "user.ride.order.status") "ebike" else "bike"
            val path = when (action) {
                "user.ride.pre.ride", "tw.bike.unlock.page.basic.info" -> "/api/$action"
                "user.ride.create", "ride.hub.pre.close" -> "/api?$action"
                else -> "/api"
            }
            "https://$host.hellobike.com$path"
        }
    }

    private companion object {
        val PAY_ACTIONS = setOf(
            "com.alphapay.getPayChannel",
            "com.alphapay.paymentOrder.pay",
            "com.alphapay.facade.orderSingleQuery",
        )
    }

    private fun requestSync(
        action: String, fields: JSONObject, plainBody: Boolean = false,
        connectTimeoutMs: Int = 15_000, readTimeoutMs: Int = 20_000,
    ): JSONObject {
        val body = JSONObject(fields.toString())
        body.put("action", action)
        val conn = (URL(endpoint(action)).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("inner_action", action)
            setRequestProperty(
                "Content-Type",
                if (plainBody) "text/plain; charset=utf-8" else "application/json; charset=utf-8",
            )
        }
        val text: String
        val http: Int
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            http = conn.responseCode
            val stream = if (http in 200..299) conn.inputStream else conn.errorStream
            text = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
        } catch (e: Exception) {
            throw HbException("连接哈啰失败：${e.message ?: e.javaClass.simpleName}")
        } finally {
            conn.disconnect()
        }
        val env = runCatching { JSONObject(text) }.getOrNull()
            ?: throw HbException(if (http in 200..299) "哈啰返回内容异常" else "连接哈啰失败（HTTP $http）")
        return env
    }

    /** 解析信封：返回 data（可能为空对象）；失败抛 [HbException] */
    private fun unwrap(action: String, env: JSONObject): JSONObject {
        val code = env.optIntOrNull("code")
        // 收银台（com.alphapay.*）成功码在 resultStatus，不一定有 code
        val resultStatus = if (action.startsWith("com.alphapay.")) env.optIntOrNull("resultStatus") else null
        val msg = env.str("msg") ?: env.str("resultMessage")
        val dataObj = env.optJSONObject("data")
        val detail = msg?.takeIf { it.isNotBlank() }
            ?: dataObj?.let { hbMessage(it) }
            ?: "code=$code"
        if (code == 103 || code == -10003) throw HbException(detail, loginExpired = true)
        val errCode = code?.takeIf { it != 0 } ?: resultStatus?.takeIf { it != 0 }
        if (errCode != null) {
            val official = errCode in setOf(1204, 1235, 1231, 1109, 1115, 1420, 1421, 1215, 1130, 1136, 309, 1119, 1120, 30012)
            throw HbException(detail, officialRequired = official, code = errCode)
        }
        if (code == null && resultStatus == null) throw HbException(detail)
        return dataObj ?: JSONObject()
    }

    private fun hbMessage(d: JSONObject): String? {
        val out = ArrayList<String>()
        d.optJSONArray("notices")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                o.str("warnTitle")?.let { out += it }
                o.str("warnContent")?.let { out += it }
            }
        }
        d.optJSONObject("popup")?.let { p ->
            p.str("title")?.let { out += it }
            p.str("subTitle")?.let { out += it }
        }
        listOf("cause", "causeContent", "causeDesc").forEach { k -> d.str(k)?.let { out += it } }
        val distinct = out.distinct()
        return distinct.takeIf { it.isNotEmpty() }?.joinToString("\n")
            ?: d.str("msg") ?: d.str("resultMessage")
    }

    private suspend fun post(
        action: String, fields: JSONObject, plainBody: Boolean = false,
        connectTimeoutMs: Int = 15_000, readTimeoutMs: Int = 20_000,
    ): JSONObject = withContext(Dispatchers.IO) {
        unwrap(action, requestSync(action, fields, plainBody, connectTimeoutMs, readTimeoutMs))
    }

    // ── 登录 ──────────────────────────────────────────────────────────

    private fun authFields(phone: String, cityCode: String, adCode: String): JSONObject =
        JSONObject().apply {
            put("mobile", phone)
            put("systemCode", "62")
            put("version", HbProtocol.VERSION)
            put("clientId", "")
            put("cityCode", cityCode)
            put("adCode", adCode)
            put("intlAreaCode", "86")
            put("locale", "zh-CN")
        }

    suspend fun sendCode(
        phone: String,
        cityCode: String,
        adCode: String,
        ssid: String,
        offset: Int? = null,
        challenge: String? = null,
    ): HbSmsResult {
        if (!Regex("1[0-9]{10}").matches(phone)) throw HbException("请输入正确的手机号")
        val fields = authFields(phone, cityCode, adCode).put("source", 0)
        if (offset != null) fields.put("captcha", offset.toString())
        if (!challenge.isNullOrBlank()) fields.put("challenge", challenge)
        val data = post("user.account.sendCodeV3", fields)
        if (offset == null && data.optIntOrNull("captchaType") == 1) {
            return HbSmsResult(sliderRequired = true, challenge = data.str("challenge"))
        }
        if (data.optBoolean("ok", false)) return HbSmsResult()
        throw HbException(hbMessage(data) ?: "短信发送未被服务端确认")
    }

    suspend fun slider(phone: String, cityCode: String, adCode: String, ssid: String): HbSlider {
        val data = post("user.account.slideCaptcha", authFields(phone, cityCode, adCode).put("source", 0))
        fun decode(key: String): Pair<ByteArray, Pair<Int, Int>> {
            val raw = data.str(key)?.takeIf { it.isNotBlank() } ?: throw HbException("验证图片无效，请刷新")
            val b64 = if (raw.startsWith("data:image/")) raw.substringAfter(',') else raw
            val bytes = runCatching { android.util.Base64.decode(b64, android.util.Base64.DEFAULT) }
                .getOrElse { throw HbException("验证图片无效，请刷新") }
            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) throw HbException("验证图片无效，请刷新")
            return bytes to (opts.outWidth to opts.outHeight)
        }
        val (bg, bgDim) = decode("bigImage")
        val (piece, pieceDim) = decode("smallImage")
        val y = data.optIntOrNull("locationY") ?: throw HbException("验证图片缺少位置信息")
        if (pieceDim.first >= bgDim.first || y < 0 || y + pieceDim.second > bgDim.second) {
            throw HbException("验证图片不匹配，请刷新")
        }
        return HbSlider(bg, piece, y, bgDim.first, bgDim.second, pieceDim.first, pieceDim.second)
    }

    suspend fun login(
        phone: String,
        code: String,
        cityCode: String,
        adCode: String,
        ssid: String,
        loginGuid: String,
    ): HbAccount {
        if (!Regex("[0-9]{4,8}").matches(code)) throw HbException("请输入短信验证码")
        val fields = authFields(phone, cityCode, adCode)
            .put("ssid", ssid)
            .put("code", code)
            .put("appChannel", HbProtocol.CHANNEL)
            .put("loginGuid", loginGuid)
            .put("apkSignHash", HbProtocol.APK_SIGN_HASH)
        val data = post("user.account.login", fields)
        val token = data.str("token")?.takeIf { it.isNotBlank() } ?: throw HbException("登录响应缺少 token")
        val guid = data.str("guid")?.takeIf { it.isNotBlank() } ?: throw HbException("登录响应缺少 guid")
        return HbAccount(
            phone = phone, token = token, userGuid = guid,
            ticket = data.str("ticket").orEmpty(), cityCode = cityCode, adCode = adCode,
        )
    }

    /** 逆地理：返回城市/行政区编码（WGS84 坐标字节内部转 GCJ02 后送入） */
    suspend fun regeo(pos: HbPosition): HbRegion {
        val (lat, lng) = HbGeo.toGcj02(pos.lat, pos.lng)
        val ts = System.currentTimeMillis()
        val arg0 = "{\"locations\":[{\"lat\":$lat,\"lng\":$lng}],\"extensions\":\"all\"}"
        val signature = md5Hex(arg0 + ts + HbProtocol.LBS_SIGNING_KEY)
        val arg1 = JSONObject()
            .put("appKey", HbProtocol.LBS_APP_KEY)
            .put("signature", signature)
            .put("src", "SMALL_PROGRAM")
            .put("timestamp", ts)
        val fields = JSONObject()
            .put("appName", "AppHelloBikeMainH5")
            .put("version", "7.0.30")
            .put("releaseVersion", "7.0.30")
            .put("from", "h5")
            .put("systemCode", "62")
            .put("arg0", arg0)
            .put("method", "reGeoCodingSearch")
            .put("arg1", arg1)
        val data = post("hello.lbs.code.regeo", fields, plainBody = true)
        val comp = data.optJSONObject("data")
            ?.optJSONArray("reGeoCodesList")
            ?.optJSONObject(0)
            ?.optJSONObject("addressComponent")
            ?: throw HbException("暂时无法确认所在地区，请稍后重试")
        val cityCode = comp.str("cityCode").orEmpty()
        val adCode = comp.str("adCode").orEmpty()
        val label = listOfNotNull(
            comp.str("city")?.takeIf { it.isNotBlank() } ?: comp.str("province"),
            comp.str("district")?.takeIf { it.isNotBlank() },
        ).joinToString(" ")
        val region = HbRegion(cityCode, adCode, label)
        // cityCode 3~6 位、adCode 6 位（直辖市 adCode 也可能 6 位）
        if (cityCode.length !in 2..6 || adCode.length != 6) throw HbException("定位未返回有效地区，请稍后重试")
        return region
    }

    // ── 骑行接口 ──────────────────────────────────────────────────────

    private fun rideFields(acc: HbAccount, extra: JSONObject = JSONObject()): JSONObject {
        val o = JSONObject()
        o.put("token", acc.token)
        if (acc.ticket.isNotBlank()) o.put("ticket", acc.ticket)
        o.put("systemCode", "62")
        o.put("version", HbProtocol.VERSION)
        o.put("h5Version", HbProtocol.H5_VERSION)
        o.put("appName", "AppHelloMiniBrand")
        o.put("from", "h5")
        o.put("sourceMarkup", "ohoSaaS")
        extra.keys().forEach { k -> o.put(k, extra.get(k)) }
        return o
    }

    private fun locFields(acc: HbAccount, region: HbRegion, pos: HbPosition): JSONObject =
        JSONObject().apply {
            val (lat, lng) = HbGeo.toGcj02(pos.lat, pos.lng)
            put("lat", lat.toString())
            put("lng", lng.toString())
            put("cityCode", region.cityCode)
            put("adCode", region.adCode)
        }

    /**
     * 账户有效性检测（user.ride.bikeCheck 的信封语义）：
     * 只有信封 code 为 103 / -10003 才视为登录失效并抛出；其它非 0 业务码
     * （例如「当前没有进行中的骑行」）只说明账号有效但无单，不当作登录问题。
     */
    suspend fun checkAccount(acc: HbAccount) {
        val f = JSONObject().apply {
            put("token", acc.token)
            if (acc.ticket.isNotBlank()) put("ticket", acc.ticket)
            put("systemCode", "62")
            put("version", HbProtocol.VERSION)
            put("clientId", "")
        }
        val env = withContext(Dispatchers.IO) { requestSync("user.ride.bikeCheck", f) }
        val code = env.optIntOrNull("code")
        if (code == 103 || code == -10003) {
            val msg = env.str("msg") ?: env.str("resultMessage") ?: "登录已失效，请重新登录"
            throw HbException(msg, loginExpired = true, code = code)
        }
    }

    /** user.ride.bikeCheck：查当前骑行中订单（无单返回 null） */
    suspend fun bikeCheck(acc: HbAccount): HbRide? {
        val f = JSONObject().apply {
            put("token", acc.token)
            if (acc.ticket.isNotBlank()) put("ticket", acc.ticket)
            put("systemCode", "62")
            put("version", HbProtocol.VERSION)
            put("clientId", "")
        }
        // bikeCheck 在「没有骑行订单」时可能回非 0 code 或空 data（官方也是按无单处理）；
        // 只有 103/-10003 才当登录失效
        val data = try {
            post("user.ride.bikeCheck", f)
        } catch (e: HbException) {
            if (e.loginExpired) throw e
            return null
        }
        val o = data.optJSONObject("ride")?.optJSONObject("order") ?: return null
        val guid = o.str("orderGuid") ?: o.str("rideGuid") ?: return null
        return HbRide(
            rideGuid = guid,
            bikeNo = o.str("bikeNo").orEmpty(),
            status = o.optIntOrNull("status") ?: 0,
        )
    }

    /** user.tw.ride.check：骑行页状态（rideInfo/bikeInfo） */
    suspend fun ridingInfo(acc: HbAccount): HbRide? {
        val data = post("user.tw.ride.check", rideFields(acc, JSONObject().put("bizType", 0)))
        val info = data.optJSONObject("rideInfo")?.takeIf { it.length() > 0 } ?: return null
        val guid = info.str("originGuid") ?: info.str("rideGuid").orEmpty()
        val status = info.optIntOrNull("rideStatus") ?: 0
        val seconds = info.optLongOrNull("rideTimeInSeconds").let { if (it != null && it >= 0) it else null }
        val bikeNo = data.optJSONObject("bikeInfo")?.str("bikeNo").orEmpty()
        val lockSupported = data.optJSONArray("rideFunctionSettings")?.let { arr ->
            (0 until arr.length()).any { arr.optJSONObject(it)?.optIntOrNull("type") == 0 }
        } ?: false
        return HbRide(guid, bikeNo, status, seconds, lockSupported)
    }

    suspend fun inspect(acc: HbAccount, region: HbRegion, pos: HbPosition, bikeNo: String): String? {
        val f = locFields(acc, region, pos).put("bikeNo", bikeNo).put("bikeShowNo", bikeNo)
            .put("businessType", 0).put("pageVersion", 2)
        val (lat, lng) = HbGeo.toGcj02(pos.lat, pos.lng)
        f.put("userLat", lat).put("userLng", lng)
        val data = post("tw.bike.unlock.page.basic.info", rideFields(acc, f))
        return data.optJSONObject("ridePriceInfo")?.str("priceRule")
    }

    suspend fun preRide(acc: HbAccount, region: HbRegion, pos: HbPosition, bikeNo: String, userGuid: String): HbPrecheck {
        val ts = System.currentTimeMillis()
        val scanId = "${userGuid}_${bikeNo}_${ts}_mini_${(0..9999).random().toString().padStart(4, '0')}"
        val f = locFields(acc, region, pos)
            .put("bikeNo", bikeNo)
            .put("isHandleTag", true)
            .put("scanReqId", scanId)
            .put("scan_req_id", scanId)
            .put("model", 0)
            .put("force", 1)
            .put("platform", 0)
            .put("scanEntrance", 1)
            .put("openBluetooth", 1)
            .put("bleStatus", 0)
            .put("locationStatus", 1)
            .put("pageVersion", 2)
            .put("mode", 0)
            .put("bizType", 0)
            .put("userConfirmContinueRide", false)
        val pre = post("user.ride.pre.ride", rideFields(acc, f))
        val notice = hbMessage(pre)
        val skip = pre.optJSONObject("skipConfirmResult")
        val skipConfirmation = skip?.optBoolean("canSkip") == true
        val serverUnlock = skipConfirmation && skip.optIntOrNull("executor") == 1
        val order = if (serverUnlock) pre.str("rideGuid") else pre.str("orderGuid")
        if (serverUnlock) {
            return HbPrecheck(
                bikeNo = pre.str("bikeNo") ?: bikeNo,
                orderGuid = order.orEmpty(),
                priceRule = pre.str("priceRule").orEmpty(),
                notice = notice,
                preparedAtElapsed = android.os.SystemClock.elapsedRealtime(),
                serverUnlockStarted = true,
                skipConfirmation = true,
                scanReqId = scanId,
            )
        }
        val cause = pre.optIntOrNull("causeType")
        // 需要去官方 App 处理的交互：人脸、风控、推荐、弹窗、禁停/调度提示等
        val needsOfficial = (pre.optIntOrNull("canFaceRecognition") ?: 0) != 0 ||
            pre.optBoolean("canFaceRecognition", false) ||
            (cause ?: -1) in setOf(1420, 1421, 1215, 1204, 1235, 1231, 1109, 1115) ||
            pre.optIntOrNull("popupPromptType") == 3 ||
            (!skipConfirmation && (
                pre.optJSONObject("directGoto") != null ||
                    pre.optJSONObject("recommendProperties") != null ||
                    pre.optJSONArray("popups")?.length()?.let { it > 0 } == true ||
                    pre.optJSONArray("notices")?.let { arr ->
                        (0 until arr.length()).any { (arr.optJSONObject(it)?.optIntOrNull("warnType") ?: -1) in setOf(1429, 1213, 1227, 1237) }
                    } == true ||
                    (!pre.optBoolean("result", false) && (cause ?: -1) in setOf(1130, 1136, 309, 1119, 1120, 30012))
                ))
        if (needsOfficial) {
            throw HbException(notice ?: "需要到哈啰官方 App 完成对应操作", officialRequired = true)
        }
        if (!pre.optBoolean("result", false) && !skipConfirmation) {
            throw HbException(notice ?: "预校验未通过（causeType=${cause ?: "?"}）")
        }
        val priceRule = pre.str("priceRule").orEmpty()
        val page = runCatching { inspect(acc, region, pos, bikeNo) }.getOrNull()
        return HbPrecheck(
            bikeNo = pre.str("bikeNo") ?: bikeNo,
            orderGuid = order.orEmpty(),
            priceRule = priceRule.ifBlank { page.orEmpty() },
            notice = notice,
            preparedAtElapsed = android.os.SystemClock.elapsedRealtime(),
            skipConfirmation = skipConfirmation,
            userConfirmContinueRide = pre.optBoolean("result", false) && (pre.optIntOrNull("unpaidEntranceMode") ?: -1) in setOf(2, 3),
            scanReqId = scanId,
        )
    }

    suspend fun create(acc: HbAccount, region: HbRegion, pos: HbPosition, pre: HbPrecheck): String {
        if (pre.serverUnlockStarted) return pre.orderGuid
        val f = locFields(acc, region, pos)
            .put("bikeNo", pre.bikeNo)
            .put("model", 0)
            .put("mode", 0)
            .put("force", 1)
            .put("rideLicenseforce", 1)
            .put("platform", 2)
            .put("connectBluetooth", false)
            .put("insurePlanType", -1)
            .put("userConfirmContinueRide", pre.userConfirmContinueRide)
        val data = post("user.ride.create", rideFields(acc, f))
        return data.str("rideId").orEmpty()
    }

    suspend fun orderStatus(acc: HbAccount, rideGuid: String): HbOrderStatus {
        val f = JSONObject().apply {
            put("rideGuid", rideGuid.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            put("bizType", 1)
        }
        val data = post("user.ride.order.status", rideFields(acc, f))
        return HbOrderStatus(data.optIntOrNull("rideStatus"), data.optIntOrNull("subStatus"), hbMessage(data))
    }

    // ── 临时锁车 ───────────────────────────────────────────────────────

    suspend fun pauseVerify(acc: HbAccount, region: HbRegion, pos: HbPosition, bikeNo: String): Int? {
        val f = locFields(acc, region, pos).put("bikeNo", bikeNo)
        val data = post("user.ride.pause.verify", rideFields(acc, f))
        return when (data.optIntOrNull("result")) {
            0 -> data.optIntOrNull("canPauseTime")?.takeIf { it > 0 }
            1 -> throw HbException(hbMessage(data) ?: "临时锁车次数已用完")
            2 -> throw HbException(hbMessage(data) ?: "禁停区内无法临时锁车")
            else -> throw HbException(hbMessage(data) ?: "暂时无法确认能否临时锁车，请重试")
        }
    }

    suspend fun pause(acc: HbAccount, region: HbRegion, pos: HbPosition, bikeNo: String, resume: Boolean) {
        val f = locFields(acc, region, pos).put("bikeNo", bikeNo)
        post(if (resume) "user.ride.resume" else "user.ride.pause", rideFields(acc, f))
    }

    suspend fun tempLockStatus(acc: HbAccount, region: HbRegion, pos: HbPosition): Int {
        val f = locFields(acc, region, pos).put("bizType", 0)
        val data = post("user.tw.order.check", rideFields(acc, f))
        return data.optIntOrNull("rideStatus") ?: throw HbException("临时锁车状态尚未确认，请重新查询")
    }

    // ── 还车 ───────────────────────────────────────────────────────────

    suspend fun preClose(
        acc: HbAccount,
        region: HbRegion,
        pos: HbPosition,
        orderGuid: String,
        bikeNo: String,
        poll: Boolean,
        commit: Boolean,
        firstOperate: Int,
        onProcessing: suspend () -> Unit = {},
    ): HbCloseReading {
        val f = locFields(acc, region, pos)
            .put("orderGuid", orderGuid)
            .put("bikeNo", bikeNo)
            .put("operateType", if (commit) 2 else 0)
            .put("firstOperate", firstOperate)
            .put("poll", if (poll) 1 else 0)
            .put("hasIllegalEdu", false)
            .put("locRepTime", System.currentTimeMillis())
        val data = post("ride.hub.pre.close", rideFields(acc, f))
        val cause = data.optIntOrNull("causeType") ?: throw HbException("还车结果尚未确认，请刷新订单")
        val cloudMessage = hbMessage(data)
        val processing = cause in setOf(1101, 1108)
        if (cause == 1100) return HbCloseReading(processing = false, ready = false, completed = true, detail = cloudMessage)
        if (commit && processing) return HbCloseReading(true, false, detail = cloudMessage)
        if (processing) return HbCloseReading(true, false, detail = cloudMessage)
        val unsupported = data.optIntOrNull("type")?.let { it != 1 } == true
        if (unsupported) throw HbException(cloudMessage ?: "还车需在哈啰官方 App 处理", officialRequired = true)
        if (cause in setOf(1102, 1103)) {
            return HbCloseReading(
                processing = false, ready = true,
                skipConfirmation = data.optBoolean("skipConfirm", false),
                detail = cloudMessage,
            )
        }
        val detail = cloudMessage ?: "还车未通过（causeType=$cause）"
        throw HbException(detail, officialRequired = cause !in setOf(1104, 1105, 1106, 1107))
    }

    /** tw.end.module.info：结算/金额 */
    suspend fun endInfo(acc: HbAccount, orderGuid: String): HbEndInfo? {
        val data = post("tw.end.module.info", rideFields(acc, JSONObject().put("rideGuid", orderGuid).put("bizType", 0)))
        val trade = data.optJSONObject("tradeRegionInfo") ?: return null
        val orderStatus = trade.optIntOrNull("orderStatus")
        val details = trade.optJSONObject("orderInfo")
        val region = data.optJSONObject("rideRegionInfo")
        return HbEndInfo(
            settled = orderStatus == 2,
            amount = details?.str("payAmount"),
            durationSeconds = region?.optIntOrNull("rideDuration"),
            distance = region?.str("rideDistance"),
            detail = hbMessage(data),
        )
    }

    // ── 支付：账单 / 渠道 / 下单 / 查单 ─────────────────────────────────

    private fun nativePaymentFields(acc: HbAccount, withSdk: Boolean = true): JSONObject =
        JSONObject().apply {
            put("token", acc.token)
            if (acc.ticket.isNotBlank()) put("ticket", acc.ticket)
            put("systemCode", "62")
            put("version", HbProtocol.VERSION)
            put("clientId", "")
            if (withSdk) {
                put("currentSdkOS", "Android")
                put("currentSdkVersion", "1.55.0")
            }
        }

    private fun billFields(acc: HbAccount, region: HbRegion?, rideGuid: String, tradeId: String): JSONObject {
        val o = rideFields(acc)
        o.put("cityCode", region?.cityCode.orEmpty())
        o.put("rideGuid", rideGuid)
        o.put("tradeId", tradeId)
        return o
    }

    /** tw.bike.finish.trade.status.check：10 准备中 / 20 就绪 */
    suspend fun tradeStatus(acc: HbAccount, region: HbRegion?, rideGuid: String, tradeId: String): Int? {
        val f = billFields(acc, region, rideGuid, tradeId)
            .put("adCode", region?.adCode.orEmpty())
            .put("tenantId", "t_cn_hb")
        val data = post("tw.bike.finish.trade.status.check", f)
        return data.optIntOrNull("status")
    }

    /** user.artemis.pay.page.order.detail：骑行账单（金额、未付明细、支付状态） */
    suspend fun payDetail(acc: HbAccount, region: HbRegion?, rideGuid: String, tradeId: String): HbPayDetail {
        val data = post("user.artemis.pay.page.order.detail", billFields(acc, region, rideGuid, tradeId))
        val info = data.optJSONObject("orderInfo") ?: throw HbException("费用信息尚未生成，请稍后刷新")
        val amount = info.str("payAmount")
        val payStatus = info.str("payStatus")
        val state = when (payStatus) {
            "SUCCESS" -> "paid"; "CLOSED" -> "closed"; else -> "unknown"
        }
        val base = HbPayDetail(
            rideGuid = data.str("rideGuid") ?: rideGuid,
            tradeId = data.str("tradeId").orEmpty(),
            amount = amount, state = state, orders = emptyList(),
        )
        if (state != "unknown") return base
        val bizType = data.optIntOrNull("bizType")
        if (bizType != null && bizType != 0) {
            return base.copy(unsupported = hbMessage(data) ?: "暂不支持该费用业务类型（bizType=$bizType），请在哈啰 App 支付")
        }
        val list = info.optJSONArray("unpaidPayList") ?: return base.copy(unsupported = "费用信息不完整，请在哈啰核对")
        val orders = ArrayList<HbPayOrder>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            if (item.str("payStatus") in setOf("SUCCESS", "CLOSED")) continue
            val guid = item.str("payNo") ?: throw HbException("费用缺少付款标识，请在哈啰核对")
            val price = item.str("payPrice")?.let { money(it) } ?: throw HbException("付款金额异常，请在哈啰核对")
            orders += HbPayOrder(guid, price)
        }
        if (orders.isEmpty()) return base
        return base.copy(state = "pending", orders = orders)
    }

    /** com.alphapay.getPayChannel：可用支付渠道（001 支付宝 / 003 哈啰余额 / 1201 银联），含余额是否充足 */
    suspend fun payChannels(
        acc: HbAccount, region: HbRegion?, orders: List<HbPayOrder>,
        amount: String?, businessType: String, scene: String,
    ): List<HbPayOption> {
        val single = orders.singleOrNull()
        val f = nativePaymentFields(acc).apply {
            put("businessType", businessType)
            put("scene", scene)
            put("adCode", region?.adCode.orEmpty())
            put("cityCode", region?.cityCode.orEmpty())
            put("amount", "")
            if (single != null) {
                put("waitPayGuid", single.guid)
                if (single.orderId.isNotBlank()) put("orderId", single.orderId)
            } else {
                put("voucherNos", JSONArray(orders.map { it.guid }))
            }
            put("alipayInstallFlag", if (alipayInstalled(ctx)) "1" else "0")
            put("clientStyleType", "")
            put("locale", "zh-CN")
            put("actionOrigin", "StandardCashier")
            put("tenantId", "t_cn_hb")
        }
        val data = post("com.alphapay.getPayChannel", f)
        // 展平 subChannelList，只留认识的渠道
        val leaves = ArrayList<JSONObject>()
        fun collect(item: JSONObject) {
            val sub = item.optJSONArray("subChannelList")
            if (sub != null && sub.length() > 0) {
                for (i in 0 until sub.length()) sub.optJSONObject(i)?.let { collect(it) }
            } else leaves += item
        }
        data.optJSONArray("channelList")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { collect(it) }
        }
        val options = ArrayList<HbPayOption>()
        for ((idx, entry) in leaves.withIndex()) {
            val code = entry.str("channelCode") ?: continue
            if (code !in setOf("001", "003", "1201")) continue
            val name = when (code) { "001" -> "支付宝"; "003" -> "哈啰余额"; else -> "银联" }
            val optAmount = entry.str("realAmount")?.let { money(it) } ?: amount ?: continue
            val balanceEnough = when {
                entry.has("balanceEnough") && !entry.isNull("balanceEnough") -> entry.optBoolean("balanceEnough")
                else -> {
                    val bal = entry.str("accountBalance")?.toBigDecimalOrNull()
                    bal != null && bal >= optAmount.toBigDecimalOrNull()
                }
            }
            val reason = if (code == "003" && !balanceEnough) {
                entry.str("balanceText")?.takeIf { it.isNotBlank() } ?: hbMessage(entry) ?: "哈啰余额不足"
            } else null
            val nativeFields = JSONObject()
            for (k in listOf(
                "promoType", "payProjectGuid", "frontPageId", "hasBundleSaleInfo", "creditModel",
                "alipayOperationInfo", "preConsultId", "channelComposeInfo", "composeInfo", "businessLineCode",
            )) {
                val v = if (entry.has(k)) entry.opt(k) else data.opt(k)
                if (v != null && v !== JSONObject.NULL) nativeFields.put(k, v)
            }
            options += HbPayOption(
                channel = code, name = name, amount = optAmount,
                available = reason == null, reason = reason,
                defaultSelected = entry.optBoolean("enableSelect", false),
                selectionId = code,
                marketingActivityId = entry.str("marketingActivityId"),
                marketingType = entry.str("marketingType"),
                channelOperationInfoExt = entry.str("channelOperationInfoExt"),
                extension = entry.optJSONObject("extension") ?: JSONObject(),
                nativeFields = nativeFields,
            )
        }
        // 默认渠道：extraInfos.defaultChannelSetting.defaultChannel → enableSelect → 第一个可用
        val def = data.optJSONObject("extraInfos")?.opt("defaultChannelSetting").let { v ->
            when (v) {
                is JSONObject -> v.str("defaultChannel")
                is String -> runCatching { JSONObject(v).str("defaultChannel") }.getOrNull()
                else -> null
            }
        }
        val available = options.filter { it.available }
        val initial = available.firstOrNull { it.channel == def }
            ?: available.firstOrNull { it.defaultSelected }
            ?: available.firstOrNull()
        return options.map { it.copy(defaultSelected = it === initial) }
    }

    /** com.alphapay.paymentOrder.pay：下单；001 返回支付宝 orderInfo 串，003 无需凭据（直接查单） */
    suspend fun pay(
        acc: HbAccount, region: HbRegion?, orders: List<HbPayOrder>, option: HbPayOption,
        businessType: String, amount: String,
        signingFields: JSONObject = JSONObject(),
    ): HbPayResult {
        if (!option.available) throw HbException(option.reason ?: "该支付方式当前不可用")
        if (signingFields.length() > 0 && option.channel != "102") {
            throw HbException("该订单为签约代扣订单，支付渠道应为 102")
        }
        val ordersJson = JSONArray()
        for (o in orders) {
            val e = JSONObject()
                .put("guid", o.guid)
                .put("amount", o.amount.toBigDecimalOrNull() ?: o.amount)
                .put("type", "1")
                .put("businessType", o.businessType)
            if (o.orderId.isNotBlank()) e.put("orderId", o.orderId)
            ordersJson.put(e)
        }
        val f = nativePaymentFields(acc).apply {
            val nf = option.nativeFields
            for (k in nf.keys()) put(k, nf.get(k))
            put("amount", amount.toBigDecimalOrNull() ?: amount)
            put("channel", option.channel)
            put("businessType", businessType)
            put("combinedWith", "[]")
            put("clientIP", "")
            put("locale", "zh-CN")
            put("orders", ordersJson.toString())
            put("adCode", region?.adCode.orEmpty())
            put("cityCode", region?.cityCode.orEmpty())
            put("actionOrigin", "StandardCashier")
            option.marketingActivityId?.let { put("marketingActivityId", it) }
            option.marketingType?.let { put("marketingType", it) }
            option.channelOperationInfoExt?.let { put("channelOperationInfoExt", it) }
            put("extension", option.extension)
            // 签约代扣字段放最后（actionOrigin 等会被覆盖成 RidecardBuying）
            for (k in signingFields.keys()) put(k, signingFields.get(k))
        }
        val data = post("com.alphapay.paymentOrder.pay", f)
        val returned = ArrayList<HbPayOrder>()
        data.optJSONArray("orders")?.let { arr ->
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val guid = e.str("guid") ?: continue
                val orig = orders.firstOrNull { it.guid == guid }
                returned += HbPayOrder(
                    guid = guid,
                    amount = e.str("amount")?.let { money(it) } ?: orig?.amount ?: "",
                    orderId = e.str("orderId") ?: orig?.orderId.orEmpty(),
                    businessType = e.str("businessType") ?: orig?.businessType ?: businessType,
                )
            }
        }
        val channel = data.str("channel") ?: throw HbException("付款渠道尚未确认，请查询结果")
        val payload = data.optJSONObject("credential")?.str("params")?.takeIf { it.length <= 262_144 }
        return HbPayResult(
            channel = channel,
            orders = returned.ifEmpty { orders },
            payload = payload,
            extension = data.optJSONObject("extension") ?: option.extension,
        )
    }

    /** com.alphapay.facade.orderSingleQuery：查单，payStatus==1 视为已支付 */
    suspend fun queryPayment(acc: HbAccount, order: HbPayOrder, extension: JSONObject): Boolean {
        // 财小通口径：带 currentSdkOS=Android，但不带 currentSdkVersion；查单超时压到 5/6 秒
        val f = nativePaymentFields(acc, withSdk = true).apply {
            remove("currentSdkVersion")
            put("guid", order.guid)
            if (order.orderId.isNotBlank()) put("orderId", order.orderId)
            put("businessType", order.businessType)
            put("extension", extension)
        }
        val data = post("com.alphapay.facade.orderSingleQuery", f, connectTimeoutMs = 5_000, readTimeoutMs = 6_000)
        return data.optIntOrNull("payStatus") == 1
    }

    // ── 骑行卡 / 学生认证 / 余额 ─────────────────────────────────────────

    private fun cardFields(acc: HbAccount, myCards: Boolean = false, studentAudit: Boolean = false): JSONObject =
        JSONObject().apply {
            put("token", acc.token)
            if (acc.ticket.isNotBlank()) put("ticket", acc.ticket)
            put("from", "h5")
            put("version", if (myCards) "7.0.75" else "7.0.65")
            put("systemCode", if (studentAudit) 63 else 62)
            if (!myCards) put("osSystemCode", 62)
            put("platform", if (myCards) 4 else "0")
            if (myCards) put("os", "Android")
        }

    private fun cardLocation(region: HbRegion?, pos: HbPosition?): JSONObject = JSONObject().apply {
        put("cityCode", region?.cityCode.orEmpty())
        put("adCode", region?.adCode.orEmpty())
        put("lat", pos?.let { HbGeo.toGcj02(it.lat, it.lng).first.toString() }.orEmpty())
        put("lng", pos?.let { HbGeo.toGcj02(it.lat, it.lng).second.toString() }.orEmpty())
    }

    /** student.audit.info：学生认证状态 */
    suspend fun studentAudit(acc: HbAccount): HbStudentAudit {
        val data = post("student.audit.info", cardFields(acc, studentAudit = true).put("userNewId", 0))
        return HbStudentAudit(data.optIntOrNull("authState"), data.optIntOrNull("userType"))
    }

    /** tw.ridecard.user.list：我的骑行卡（businessType 1=单车 2=电单车） */
    suspend fun userCards(acc: HbAccount, region: HbRegion?, pos: HbPosition?, businessType: Int, page: Int): HbCardPage {
        val f = cardFields(acc, myCards = true)
        val loc = cardLocation(region, pos)
        for (k in loc.keys()) f.put(k, loc.get(k))
        f.put("businessType", businessType).put("pageStart", page).put("pageSize", 2).put("originTag", 1)
        val data = post("tw.ridecard.user.list", f)
        // 调试：把「我的卡」原始响应落到应用私有目录（不含任何凭据，仅卡信息），便于核对字段名
        runCatching { java.io.File(ctx.cacheDir, "hb_cards_dump.json").writeText(data.toString()) }
        val cards = ArrayList<HbUserCard>()
        data.optJSONArray("rideCards")?.let { arr ->
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val guid = c.str("cardGuid") ?: continue
                val (remainTimes0, totalTimes0) = c.scanCardTimes()
                val descText = c.str("desc").orEmpty()
                // 接口没有「总次数」字段时，从说明文本里取：「限用10次 / 共10次 / 含10次」
                val descTotal = if (totalTimes0 == null)
                    Regex("(?:限用|共|总计|含)\\s*(\\d+)\\s*次").find(descText)?.groupValues?.get(1)?.toIntOrNull()
                else null
                val totalTimes = totalTimes0 ?: descTotal
                val remainTimes = remainTimes0 ?: totalTimes
                cards += HbUserCard(
                    guid = guid,
                    businessType = c.optIntOrNull("businessType") ?: businessType,
                    name = c.str("name").orEmpty(),
                    remainDay = c.optIntOrNull("remainDay"),
                    status = c.optIntOrNull("status"),
                    expireSecond = c.optLongOrNull("expireSecond"),
                    desc = descText,
                    renewable = c.optIntOrNull("status") == 0 && (c.optIntOrNull("canOperateType") ?: 0) != 0 &&
                        data.optBoolean(if (businessType == 1) "hasBikePackage" else "hasEvBikePackage", false),
                    remainTimes = remainTimes,
                    totalTimes = totalTimes,
                )
            }
        }
        return HbCardPage(cards, data.optBoolean("hasNext", false))
    }

    /**
     * student.card.get.v3：校园卡商品（学生认证后可见）。
     *
     * 单车（101088）和普通卡一样在同一个 cardInfoList 里按 tabTitle 分组；
     * 服务端默认只回单车分组，「助力车」分组要带 businessType / channelCode 才会出，
     * 这里把几个候选参数都拉一遍（只读查询），有就合并、没有就算了。
     */
    suspend fun campusProducts(acc: HbAccount, region: HbRegion?, pos: HbPosition?): Pair<String, List<HbProduct>> {
        val f = cardFields(acc)
        val loc = cardLocation(region, pos)
        for (k in loc.keys()) f.put(k, loc.get(k))
        f.put("needOptPromo", true)
        fun variant(tag: String, extra: (JSONObject) -> Unit): JSONObject {
            val ff = JSONObject(f.toString())
            extra(ff)
            return ff
        }
        val probes = listOf(
            "base" to variant("base") {},
            "biz2" to variant("biz2") { it.put("businessType", 2) },
            "ev_ch" to variant("ev_ch") { it.put("channelCodes", JSONArray(listOf(102000))) },
            "ev_ch_biz" to variant("ev_ch_biz") { it.put("channelCodes", JSONArray(listOf(102000))).put("businessType", 2) },
        )
        val results = coroutineScope {
            probes.map { (tag, fields) ->
                async(Dispatchers.IO) {
                    runCatching { post("student.card.get.v3", fields) }.also { r ->
                        r.onSuccess { runCatching { java.io.File(ctx.cacheDir, "hb_campus_$tag.json").writeText(it.toString()) } }
                    }
                }
            }.map { it.await() }
        }
        val base = results.firstOrNull()?.getOrNull()
        val out = ArrayList<HbProduct>()
        var title: String? = null
        results.forEachIndexed { pi, result ->
            val data = result.getOrNull() ?: return@forEachIndexed
            if (title == null) title = data.str("moduleTitle")
            data.optJSONArray("cardInfoList")?.let { groups ->
                for (gi in 0 until groups.length()) {
                    val group = groups.optJSONObject(gi) ?: continue
                    val section = group.str("tabTitle") ?: group.str("headTitle").orEmpty()
                    group.optJSONArray("packages")?.let { pkgs ->
                        for (i in 0 until pkgs.length()) {
                            val item = pkgs.optJSONObject(i) ?: continue
                            val price = (item.optJSONObject("actualPrice")?.str("finalPrice") ?: item.str("purchasePrice"))
                                ?.let { money(it) } ?: continue
                            val words = ArrayList<String>()
                            item.optJSONArray("marketingWords")?.let { mw ->
                                for (j in 0 until mw.length()) mw.optJSONObject(j)?.str("wordsValue")?.let { words += it }
                            }
                            val desc = (listOfNotNull(item.str("commodityDesc")) + words).distinct().joinToString("\n")
                            out += HbProduct("$pi:$gi:$i", item.str("showName").orEmpty(), price, desc, section, true, item)
                        }
                    }
                }
            }
        }
        if (base == null && out.isEmpty()) throw HbException("校园卡商品查询失败")
        return (title ?: base?.str("moduleTitle") ?: "校园骑行卡") to out.distinctBy { Triple(it.name, it.price, it.section) }
    }

    /** tw.ridecard.commodity：普通骑行卡商品（单车 + 助力车，channelCodes 101000 / 102000 各拉一次） */
    suspend fun ordinaryProducts(acc: HbAccount, region: HbRegion?, pos: HbPosition?): List<HbProduct> {
        val f = cardFields(acc)
        val loc = cardLocation(region, pos)
        for (k in loc.keys()) f.put(k, loc.get(k))
        f.put("version", "7.0.75")
        f.put("channelCodes", JSONArray(listOf(101000)))
        f.put("needOptPromo", true)
        f.put("filterParams", JSONObject().put("filterCoBranded", true))
        fun parse(data: JSONObject, tag: String): List<HbProduct> {
            val out = ArrayList<HbProduct>()
            data.optJSONArray("packageGroups")?.let { groups ->
                for (gi in 0 until groups.length()) {
                    val group = groups.optJSONObject(gi) ?: continue
                    val biz = group.optIntOrNull("businessType") ?: 1
                    // 1=单车 2=助力车（电单车），其他业务不展示
                    if (biz != 1 && biz != 2) continue
                    val section = if (biz == 2) "助力车" else ""
                    group.optJSONArray("packages")?.let { pkgs ->
                        for (i in 0 until pkgs.length()) {
                            val item = pkgs.optJSONObject(i) ?: continue
                            val actual = item.optJSONObject("actualPrice")
                            val priceRaw = if (actual == null) item.str("purchasePrice")
                                else (actual.str("finalPrice") ?: "0")
                            val price = priceRaw?.let { money(it) } ?: continue
                            // 合并分组字段，供 preOrder 取 channelCode/businessType/canBuy
                            val raw = JSONObject(item.toString())
                            raw.put("channelCode", group.opt("channelCode") ?: JSONObject.NULL)
                            raw.put("businessType", group.opt("businessType") ?: JSONObject.NULL)
                            raw.put("canBuy", group.opt("canBuy") ?: JSONObject.NULL)
                            out += HbProduct("ordinary:$tag:$gi:$i", item.str("showName").orEmpty(), price,
                                item.str("commodityDesc").orEmpty(), section, false, raw)
                        }
                    }
                }
            }
            return out
        }
        val data = post("tw.ridecard.commodity", f)
        runCatching { java.io.File(ctx.cacheDir, "hb_ordinary_dump.json").writeText(data.toString()) }
        val out = ArrayList<HbProduct>(parse(data, "b1"))
        // 助力车普通卡：同一接口 channelCodes 换 102000 再拉一次（服务端有就合并，没有就算了）
        val fEv = JSONObject(f.toString()).put("channelCodes", JSONArray(listOf(102000)))
        val dataEv = runCatching { post("tw.ridecard.commodity", fEv) }.getOrNull()
        runCatching { java.io.File(ctx.cacheDir, "hb_ordinary_ev_dump.json").writeText(dataEv?.toString() ?: "null") }
        if (dataEv != null) out += parse(dataEv, "b2")
        return out.distinctBy { it.name to it.price }
    }

    /** tw.standard.preOrder：骑行卡预下单，返回待支付订单（businessType/businessScene/totalAmount/orderGoPayList） */
    suspend fun preOrderCard(acc: HbAccount, product: HbProduct, region: HbRegion?, pos: HbPosition?): HbCardPurchase {
        if (!product.purchasable) throw HbException(product.unavailableReason ?: "商品信息不完整，请刷新商品")
        val item = product.raw
        val actual = item.optJSONObject("actualPrice") ?: throw HbException("商品价格信息不完整，请刷新商品")
        val packageGuid = item.str("packageGuid") ?: throw HbException("商品标识不完整，请刷新商品")
        val pkg = JSONObject()
            .put("category", 1)
            .put("packageGuid", packageGuid)
            .put("actualPrice", actual)
            .put("sendAccount", "")
        item.optJSONArray("pendingInfos")?.let { pkg.put("pendingInfos", it) }
        // 财小通口径：校园卡带 payChannelDiscountInfo={}，普通卡不带该键
        if (product.campus) pkg.put("payChannelDiscountInfo", JSONObject())
        val biz = JSONObject()
        item.optIntOrNull("channelCode")?.let { biz.put("channelCode", it) }
        item.optIntOrNull("businessType")?.let { biz.put("businessType", it) }
        biz.put("totalPrice", actual.str("finalPrice") ?: product.price)
        biz.put("packageList", JSONArray().put(pkg))
        val f = cardFields(acc)
        if (!product.campus) f.put("fromTwoWheel", true)
        f.put("bizContent", biz)
        f.put("packagePlatform", "0")
        f.put("adCode", region?.adCode.orEmpty())
        f.put("cityCode", region?.cityCode.orEmpty())
        val g = JSONObject()
        if (pos != null) {
            val (lat, lng) = HbGeo.toGcj02(pos.lat, pos.lng)
            g.put("lat", lat); g.put("lng", lng)
        }
        f.put("location", g)
        val env = withContext(Dispatchers.IO) { requestSync("tw.standard.preOrder", f) }
        runCatching {
            val safeReq = JSONObject(f.toString()).apply { remove("token"); remove("ticket") }
            java.io.File(ctx.cacheDir, "hb_preorder_dump.json").writeText(
                JSONObject().put("request", safeReq.toString()).put("response", env.toString()).toString(),
            )
        }
        val data = unwrap("tw.standard.preOrder", env)
        val business = data.str("businessType") ?: throw HbException("预下单响应缺少 businessType，请在哈啰核对订单")
        val scene = data.str("businessScene") ?: throw HbException("预下单响应缺少 businessScene，请在哈啰核对订单")
        val amount = data.str("totalAmount")?.let { money(it) } ?: throw HbException("预下单响应缺少有效金额，请在哈啰核对订单")
        val orders = ArrayList<HbPayOrder>()
        data.optJSONArray("orderGoPayList")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val payNo = o.str("payNo") ?: throw HbException("预下单响应缺少 payNo，请在哈啰核对订单")
                val price = o.str("payPrice")?.let { money(it) } ?: throw HbException("预下单响应缺少 payPrice，请在哈啰核对订单")
                orders += HbPayOrder(payNo, price, o.str("paymentId").orEmpty(), o.str("businessType") ?: business)
            }
        }
        if (orders.isEmpty()) throw HbException("预下单响应缺少付款订单，请在哈啰核对订单")
        val signingFields = if (product.signingRequired) {
            val period = if (data.optIntOrNull("paySignType") == 1 &&
                data.has("periodType") && data.has("periodNum") && data.has("maxDeductAmount")
            ) {
                JSONObject()
                    .put("period_type", data.opt("periodType"))
                    .put("period", data.opt("periodNum"))
                    .put("single_amount", data.opt("maxDeductAmount"))
                    .toString()
            } else null
            JSONObject().apply {
                put("creditModel", "normal")
                put("actionOrigin", "RidecardBuying")
                if (period != null) put("periodRuleParams", period)
                put("returnUrl", "schedr://hellobike-pay/paysign/success")
                put("requestFromUrl", "schedr://hellobike-pay/paysign/fail")
            }
        } else JSONObject()
        return HbCardPurchase(product.name, orders, amount, business, scene, region, signingFields)
    }

    /** 骑行卡收银台渠道：签约代扣卡只有一个「102 支付宝」渠道，其它走普通收银台 */
    suspend fun cardPayChannels(acc: HbAccount, purchase: HbCardPurchase): List<HbPayOption> =
        if (purchase.signingFields.length() > 0) listOf(
            HbPayOption(
                channel = "102", name = "支付宝", amount = purchase.amount, available = true,
                reason = null, defaultSelected = true, selectionId = "102",
                marketingActivityId = null, marketingType = null, channelOperationInfoExt = null,
                extension = JSONObject(), nativeFields = JSONObject(),
            ),
        ) else payChannels(acc, purchase.region, purchase.orders, purchase.amount, purchase.businessType, purchase.scene)
}

// ── 小工具 ─────────────────────────────────────────────────────────

/** 在卡 JSON 里扫「剩余次数 / 总次数」类字段（接口字段名不固定，按名字关键词 + 数值判定） */
private fun JSONObject.scanCardTimes(): Pair<Int?, Int?> {
    var remain: Int? = null
    var total: Int? = null
    fun isCountName(lk: String) = lk.contains("time") || lk.contains("count") || lk.contains("num")
    fun scan(o: JSONObject, depth: Int) {
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val lk = k.lowercase()
            if (lk.contains("day") || lk.contains("second") || lk.contains("amount") || lk.contains("price")) continue
            val v = o.opt(k)
            val n: Int? = when (v) {
                is Number -> v.toInt()
                is String -> v.toIntOrNull()
                else -> null
            }
            if (n != null && isCountName(lk)) {
                val isTotal = lk.contains("total")
                val isRemain = lk.contains("remain") || lk.contains("left") || lk.contains("surplus") ||
                    lk.contains("rest") || lk.contains("usable") || lk.contains("available") || lk.contains("balance")
                if (isTotal) total = total ?: n
                else if (isRemain) remain = remain ?: n
            } else if (v is JSONObject && depth < 2) scan(v, depth + 1)
        }
    }
    scan(this, 0)
    return remain to total
}

private fun alipayInstalled(ctx: Context): Boolean = runCatching {
    ctx.packageManager.getPackageInfo("com.eg.android.AlipayGphone", 0) != null
}.getOrDefault(false)

internal fun JSONObject.str(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return when (val v = opt(key)) {
        is String -> v
        // 哈啰不少响应把 businessType / totalAmount / payPrice 等给成 JSON 数字，
        // 与财小通 hbText（取 JsonPrimitive.content）口径一致：数字/布尔按文本返回
        is Number, is Boolean -> v.toString()
        else -> null
    }
}

internal fun JSONObject.optIntOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return when (val v = opt(key)) {
        is Number -> v.toInt()
        is String -> v.toIntOrNull()
        else -> null
    }
}

internal fun JSONObject.optLongOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    return when (val v = opt(key)) {
        is Number -> v.toLong()
        is String -> v.toLongOrNull()
        else -> null
    }
}

/** 金额统一保留 2 位以上小数（服务端金额可能是 "1.5"/"2"） */
internal fun money(raw: String): String {
    val v = raw.toBigDecimalOrNull() ?: return raw
    val scale = maxOf(2, v.scale())
    return v.setScale(scale).toPlainString()
}

internal fun md5Hex(s: String): String {
    val d = MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8))
    return d.joinToString("") { "%02x".format(it) }
}

internal object HbGeo {
    /** WGS84 → GCJ02（官方 H5 同款近似转换） */
    fun toGcj02(lat: Double, lng: Double): Pair<Double, Double> {
        if (lng !in 72.004..137.8347 || lat !in 0.8293..55.8271) return lat to lng
        val x = lng - 105.0
        val y = lat - 35.0
        var dLat = -100.0 + 2 * x + 3 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * kotlin.math.sqrt(kotlin.math.abs(x))
        dLat += (20 * kotlin.math.sin(6 * x * Math.PI) + 20 * kotlin.math.sin(2 * x * Math.PI)) * 2 / 3
        dLat += (20 * kotlin.math.sin(y * Math.PI) + 40 * kotlin.math.sin(y / 3 * Math.PI)) * 2 / 3
        dLat += (160 * kotlin.math.sin(y / 12 * Math.PI) + 320 * kotlin.math.sin(y * Math.PI / 30)) * 2 / 3
        var dLng = 300.0 + x + 2 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * kotlin.math.sqrt(kotlin.math.abs(x))
        dLng += (20 * kotlin.math.sin(6 * x * Math.PI) + 20 * kotlin.math.sin(2 * x * Math.PI)) * 2 / 3
        dLng += (20 * kotlin.math.sin(x * Math.PI) + 40 * kotlin.math.sin(x / 3 * Math.PI)) * 2 / 3
        dLng += (150 * kotlin.math.sin(x / 12 * Math.PI) + 300 * kotlin.math.sin(x / 30 * Math.PI)) * 2 / 3
        val rad = lat / 180.0 * Math.PI
        val ee = 0.00669342162296594323
        val a = 6378245.0
        val magic = 1 - ee * kotlin.math.sin(rad) * kotlin.math.sin(rad)
        val root = kotlin.math.sqrt(magic)
        return (lat + dLat * 180 / (a * (1 - ee) / (magic * root) * Math.PI)) to
            (lng + dLng * 180 / (a / root * kotlin.math.cos(rad) * Math.PI))
    }
}

/**
 * 车号解析：
 *  - 手动输入：10 位数字直接当车号；
 *  - 车身贴纸扫码：官方短链 c3x.me，车号在 n / u / e 参数里
 *    （实车贴纸内容为 http://c3x.me/?e=7010391949&f，e 就是车身印的 10 位车号）；
 *  - 带 m / x / s / c / p 的链接是官方其它业务码（活动、支付等），不拿来当车号。
 */
internal object HbBikeCode {
    fun parse(raw: String): String? {
        val v = raw.trim()
        if (v.isEmpty() || v.length > 4096) return null
        if (Regex("[0-9]{10}").matches(v)) return v
        val uri = runCatching { java.net.URI(v) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host?.lowercase() != "c3x.me") return null
        val query = uri.rawQuery ?: return null
        val pairs = query.split('&').filter { it.isNotEmpty() }.map {
            val p = it.split('=', limit = 2)
            runCatching { java.net.URLDecoder.decode(p[0], "UTF-8") }.getOrDefault(p[0]) to
                (p.getOrNull(1)?.let { s -> runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s) } ?: "")
        }
        if (pairs.any { it.first.lowercase() in setOf("m", "x", "s", "c", "p") }) return null
        val bike = pairs.filter { it.first.lowercase() in setOf("n", "u", "e") }
        if (bike.isEmpty()) return null
        val values = bike.map { it.second }.distinct()
        if (values.size != 1) return null
        val no = values[0]
        if (no.isEmpty() || no.length > 128 || no.any { c -> c.isWhitespace() || c.isISOControl() }) return null
        // e 参数只在值是纯数字车号时才认（贴纸上 e=10 位车号），避免把其它业务串当车号
        if (bike.any { it.first.equals("e", ignoreCase = true) } && !Regex("[0-9]{6,16}").matches(no)) return null
        return no
    }
}
