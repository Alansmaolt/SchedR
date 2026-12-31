package com.schedule.rachelding.cardcode

import com.schedule.rachelding.data.PowerApi
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/**
 * 校园卡认证码（authCode）接口层。
 *
 * 协议来自 `/plat/js/cardcode.657f7ce9.js`（2026-12-11 反混淆读出，并用真实账号实测通过）：
 *
 *   GET  /berserker-app/ykt/tsm/getCampusCards
 *        → data.card[]：account（卡号）、sno、expdate、lostflag …
 *
 *   GET  /berserker-app/ykt/tsm/batchGetBarCodeGet
 *        ?account=<卡号>&payacc=<卡号>&paytype=1&codeType=authCode
 *        → data.barcode：一次 10 个 20 位数字码；data.expires=17280（整批上限）
 *
 *   POST /berserker-app/ykt/tsm/barcodeDel  {barcode:<码>}
 *        离开页面时把没消耗的码作废
 *
 * 前端节奏：`setInterval(..., 1000 * codeRefreshTime)`，codeRefreshTime 默认 60 秒，
 * 也就是每 60 秒消耗一个码，10 个码够 10 分钟，用完再拉一批。
 *
 * 鉴权头与电费同一个：`synjones-auth: bearer <token>`。
 *
 * ★ 码等于卡：本层不落盘、不写日志、异常信息里也不带码。
 */
object CardCodeApi {

    private const val BASE = "http://wxykt.tiangong.edu.cn"
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36"

    data class Card(
        val account: String,
        val sno: String,
        val name: String,
        val cardName: String,
        val expdate: String,
        val lost: Boolean,
    )

    /** /berserker-base/user：卡面头像与学院信息 */
    data class User(val name: String, val avatar: String, val department: String)

    data class BarBatch(val codes: List<String>, val expires: Int)

    class ApiError(val code: Int, message: String) : Exception(message)

    private fun open(url: String, method: String, token: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/json, text/plain, */*")
            setRequestProperty("synjones-auth", "bearer $token")
            setRequestProperty("synAccessSource", "h5")
            setRequestProperty("Referer", "$BASE/plat/cardcode")
        }

    private fun read(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            ?: throw ApiError(conn.responseCode, "HTTP ${conn.responseCode}")
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun getJson(url: String, token: String): JSONObject {
        val text = read(open(url, "GET", token))
        val o = runCatching { JSONObject(text) }.getOrElse { throw ApiError(-1, "返回不是 JSON") }
        val code = o.optInt("code", -1)
        if (code != 200) {
            throw ApiError(code, o.optString("msg").ifBlank { "接口返回 code=$code" })
        }
        return o
    }

    /** 登录换 token（复用 PowerApi 的键位映射 + oauth 流程，实测有效期 69 天）。 */
    fun login(sno: String, password: String): String = PowerApi.login(sno, password).token

    fun cards(token: String): List<Card> {
        val o = getJson("$BASE/berserker-app/ykt/tsm/getCampusCards", token)
        val arr = o.optJSONObject("data")?.optJSONArray("card") ?: return emptyList()
        val out = ArrayList<Card>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            out += Card(
                account = c.optString("account"),
                sno = c.optString("sno"),
                name = c.optString("name"),
                cardName = c.optString("card_name").ifBlank { "校园卡" },
                expdate = c.optString("expdate"),
                lost = c.optString("lostflag") == "1" || c.optString("lostflag") == "true",
            )
        }
        return out
    }

    /** 卡面用的头像 / 学院；失败返回空，不影响出码。 */
    fun user(token: String): User = runCatching {
        val o = getJson("$BASE/berserker-base/user", token)
        val d = o.optJSONObject("data") ?: return@runCatching User("", "", "")
        User(
            name = d.optString("name"),
            avatar = d.optString("avatar"),
            department = d.optString("departmentName"),
        )
    }.getOrElse { User("", "", "") }

    fun barCodes(token: String, account: String): BarBatch {
        // 与官方 /plat/cardcode 完全一致（2026-12-11 实机验证可刷闸机）：
        //   account=卡号  payacc=###  paytype=1  codeType=authCode
        // # 必须编码：URL 里裸 # 之后全被当 fragment 丢掉
        val q = "account=" + URLEncoder.encode(account, "UTF-8") +
            "&payacc=" + URLEncoder.encode("###", "UTF-8") +
            "&paytype=1&codeType=authCode"
        val o = getJson("$BASE/berserker-app/ykt/tsm/batchGetBarCodeGet?$q", token)
        val data = o.optJSONObject("data") ?: throw ApiError(-1, "没有 data")
        val arr = data.optJSONArray("barcode") ?: throw ApiError(-1, "没有 barcode")
        val codes = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optString(i)
            if (v.isNotBlank()) codes += v
        }
        if (codes.isEmpty()) {
            throw ApiError(-1, data.optString("errmsg").ifBlank { "这批码是空的" })
        }
        return BarBatch(codes, data.optInt("expires", 0))
    }

    /** 注销一个没消耗的码；失败不影响主流程。 */
    fun deleteCode(token: String, code: String) {
        runCatching {
            val conn = open("$BASE/berserker-app/ykt/tsm/barcodeDel", "POST", token).apply {
                doOutput = true
                setRequestProperty("Content-Type", "application/json;charset=UTF-8")
            }
            conn.outputStream.use { it.write(JSONObject().put("barcode", code).toString().toByteArray()) }
            read(conn)
        }
    }
}
