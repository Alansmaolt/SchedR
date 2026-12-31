package com.schedule.rachelding.meal

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 校园餐柜（cs.guangeiot.com /meal/ 智能存取柜）接口封装。
 *
 * 协议来自 H5 前端（uni-app）还原：
 *   - 全部 POST/GET + JSON，响应 {code, msg, data}（200 成功 / 302 需支付 / 400 业务错 / 401 登录失效 / 500 异常）
 *   - 身份：请求头 MemberToken
 *   - 取件码开箱：openMark（拿 locker_id）→ takeCode（取件码查箱）→ takeOpen（按 orderid 开箱）
 *   - 取件记录：receiveList（分页）
 *
 * 这里只做取件相关，不碰支付/存餐。
 */
internal class TokenInvalidException(message: String = "登录已失效") : Exception(message)

internal data class LockerCard(
    /** takeOpen 要的 orderid */
    val id: String,
    val boxSn: String,
)

internal data class TakeCodeResult(
    val code: Int,
    val message: String,
    val cards: List<LockerCard>,
)

internal data class ReceiveRecord(
    val boxSn: String,
    val labelSn: String,
    /** 0 未取出 / 1 已取出 / 2 已锁定 */
    val status: Int,
    val time: String,
)

internal object MealLockerApi {

    private const val BASE = "https://cs.guangeiot.com"
    private const val CONNECT_TIMEOUT = 15_000
    private const val READ_TIMEOUT = 20_000

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun get(path: String): JSONObject {
        val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT
            readTimeout = READ_TIMEOUT
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "okhttp/3.11.0")
        }
        return readJson(conn)
    }

    private fun post(path: String, body: JSONObject, token: String? = null): JSONObject {
        val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = CONNECT_TIMEOUT
            readTimeout = READ_TIMEOUT
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "okhttp/3.11.0")
            if (!token.isNullOrBlank()) setRequestProperty("MemberToken", token)
        }
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        return readJson(conn)
    }

    private fun readJson(conn: HttpURLConnection): JSONObject {
        try {
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return runCatching { JSONObject(text) }
                .getOrElse { JSONObject().put("code", -1).put("msg", "响应异常") }
        } finally {
            conn.disconnect()
        }
    }

    /** 微信网页授权 code → MemberToken */
    suspend fun getUserToken(cabCode: String, wxCode: String): String {
        val j = get("/wechat/login/getUserToken?cabCode=${enc(cabCode)}&code=${enc(wxCode)}")
        val code = j.optInt("code")
        if (code != 200) throw IllegalStateException(j.optString("msg").ifBlank { "授权失败（$code）" })
        val token = j.optString("data")
        if (token.isBlank()) throw IllegalStateException("授权失败：响应里没有 token")
        return token
    }

    /** 取柜机当前会员上下文，返回 locker_id */
    suspend fun lockerId(token: String, cabCode: String): String {
        val j = post("/wechat/locker/openMark", JSONObject().put("cabCode", cabCode), token)
        val code = j.optInt("code")
        if (code == 401) throw TokenInvalidException(j.optString("msg").ifBlank { "登录已失效" })
        if (code != 200) throw IllegalStateException(j.optString("msg").ifBlank { "取柜机编号失败（$code）" })
        val data = j.optJSONObject("data")
        val id = data?.optString("locker_id").orEmpty()
        if (id.isBlank()) throw IllegalStateException("没有拿到 locker_id")
        return id
    }

    /** 取件码查柜门 */
    suspend fun takeCode(token: String, lockerId: String, code: String): TakeCodeResult {
        val body = JSONObject().put("locker_id", lockerId).put("code", code)
        val j = post("/wechat/locker/takeCode", body, token)
        val rc = j.optInt("code")
        val msg = j.optString("msg")
        if (rc == 401) throw TokenInvalidException(msg.ifBlank { "登录已失效" })
        val cards = ArrayList<LockerCard>()
        val arr = j.optJSONArray("data")
        if (rc == 200 && arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val boxSn = o.optString("box_sn").ifBlank { o.optString("boxSn") }
                if (id.isNotBlank()) cards += LockerCard(id = id, boxSn = boxSn)
            }
        }
        return TakeCodeResult(rc, msg, cards)
    }

    /** 开箱取件：成功返回空串，失败返回错误说明 */
    suspend fun takeOpen(token: String, lockerId: String, orderId: String): String {
        val body = JSONObject().put("locker_id", lockerId).put("orderid", orderId)
        val j = post("/wechat/locker/takeOpen", body, token)
        val rc = j.optInt("code")
        val msg = j.optString("msg")
        if (rc == 401) throw TokenInvalidException(msg.ifBlank { "登录已失效" })
        return if (rc == 200) "" else msg.ifBlank { "开箱失败（$rc）" }
    }

    /** 取柜机信息（名称/地址），失败返回空串 */
    suspend fun devInfo(token: String, cabCode: String): String {
        val j = post("/wechat/locker/devInfo", JSONObject().put("cabCode", cabCode), token)
        val rc = j.optInt("code")
        val msg = j.optString("msg")
        if (rc == 401) throw TokenInvalidException(msg.ifBlank { "登录已失效" })
        if (rc != 200) return ""
        val data = j.optJSONObject("data") ?: return ""
        return data.optString("address").trim()
    }

    /** 取件记录（第 page 页，limit 条） */
    suspend fun receiveList(token: String, page: Int = 1, limit: Int = 50): List<ReceiveRecord> {
        val body = JSONObject()
            .put("page", page)
            .put("limit", limit)
            .put("start_time", "")
            .put("end_time", "")
            .put("status", -1)
        val j = post("/wechat/locker/receiveList", body, token)
        val rc = j.optInt("code")
        val msg = j.optString("msg")
        if (rc == 401) throw TokenInvalidException(msg.ifBlank { "登录已失效" })
        if (rc != 200) throw IllegalStateException(msg.ifBlank { "取件记录查询失败（$rc）" })
        val data = j.optJSONObject("data") ?: return emptyList()
        val arr: JSONArray = data.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<ReceiveRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += ReceiveRecord(
                boxSn = o.optString("box_sn"),
                labelSn = o.optString("locker_label_sn"),
                status = o.optInt("status", 0),
                time = o.optString("receive_time"),
            )
        }
        return out
    }
}
