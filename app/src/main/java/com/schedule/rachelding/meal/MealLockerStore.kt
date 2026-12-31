package com.schedule.rachelding.meal

import android.content.Context
import com.schedule.rachelding.data.local.Crypto
import org.json.JSONArray
import org.json.JSONObject

/** 收藏的柜机：code 是链接里的 cabCode，name 来自 devInfo.address（可为空） */
internal data class Cabinet(val code: String, val name: String = "")

/**
 * 餐柜取件的本机存储。
 *
 * token 走 Android Keystore（复用 [Crypto]）加密后存 SharedPreferences；
 * 换机/重装后解不开就是 null，界面回到授权页，不会把异常名甩给用户。
 * 收藏的柜机（多柜切换、可删除）存 JSON 字符串。
 */
internal class MealLockerStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("priv_meal_locker", Context.MODE_PRIVATE)

    var cabCode: String
        get() = prefs.getString(KEY_CAB, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_CAB
        set(value) = prefs.edit().putString(KEY_CAB, value.trim()).apply()

    fun token(): String? =
        prefs.getString(KEY_TOKEN, null)?.let { Crypto.decryptOrNull(it) }?.takeIf { it.isNotBlank() }

    fun saveToken(token: String) {
        prefs.edit().putString(KEY_TOKEN, Crypto.encrypt(token.trim())).apply()
    }

    fun clearToken() {
        prefs.edit().remove(KEY_TOKEN).apply()
    }

    /** 最近一次处理过的微信授权 code，避免剪贴板里同一个旧链接反复触发 */
    fun lastWxCode(): String = prefs.getString(KEY_LAST_CODE, "").orEmpty()

    fun markWxCode(code: String) {
        prefs.edit().putString(KEY_LAST_CODE, code).apply()
    }

    /** VPN 抓到的授权 code（一次性，取走即删） */
    @Synchronized
    fun writePendingCode(code: String) {
        prefs.edit().putString(KEY_PENDING_CODE, code).apply()
    }

    @Synchronized
    fun takePendingCode(): String? {
        val c = prefs.getString(KEY_PENDING_CODE, null)
        if (!c.isNullOrBlank()) prefs.edit().remove(KEY_PENDING_CODE).apply()
        return c?.takeIf { it.isNotBlank() }
    }

    @Synchronized
    fun clearPendingCode() {
        prefs.edit().remove(KEY_PENDING_CODE).apply()
    }

    /** 常用取件码（4 位，空串表示未设置） */
    fun favoriteCode(): String = prefs.getString(KEY_FAV_CODE, "").orEmpty()

    fun saveFavoriteCode(code: String) {
        prefs.edit().putString(KEY_FAV_CODE, code.filter { it.isDigit() }.take(4)).apply()
    }

    fun seedDone(): Boolean = prefs.getBoolean(KEY_SEEDED, false)

    fun markSeedDone() {
        prefs.edit().putBoolean(KEY_SEEDED, true).apply()
    }

    /**
     * 收藏的柜机列表。
     *
     * 首次（还没写过文件）内置两台：东门1号柜 SYA535E2VJ、东门2号柜 SYA535BVW3。
     * 它们只是普通收藏项，可长按删除；删空后存的是空数组，不会再被自动补回，
     * 之后可以再扫码添加。二维码带不带 &time= 都解析成同一个 cabCode，会去重。
     */
    fun cabinets(): List<Cabinet> = runCatching {
        val raw = prefs.getString(KEY_CABS, null) ?: return SEED_CABINETS
        val arr = JSONArray(raw)
        val out = ArrayList<Cabinet>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val code = o.optString("code").trim()
            if (code.isNotBlank()) out += Cabinet(code = code, name = o.optString("name").trim())
        }
        out
    }.getOrDefault(SEED_CABINETS)

    fun saveCabinets(list: List<Cabinet>) {
        runCatching {
            val arr = JSONArray()
            for (c in list) {
                arr.put(JSONObject().put("code", c.code).put("name", c.name))
            }
            prefs.edit().putString(KEY_CABS, arr.toString()).apply()
        }
    }

    companion object {
        /** 初始当前柜机 */
        const val DEFAULT_CAB = "SYA535E2VJ"

        /** 首次内置的收藏柜机（可删） */
        val SEED_CABINETS = listOf(
            Cabinet("SYA535E2VJ", "东门1号柜"),
            Cabinet("SYA535BVW3", "东门2号柜"),
        )

        private const val KEY_CAB = "cab_code"
        private const val KEY_TOKEN = "token_enc"
        private const val KEY_LAST_CODE = "last_wx_code"
        private const val KEY_SEEDED = "quick_app_seeded"
        private const val KEY_CABS = "cabinets"
        private const val KEY_PENDING_CODE = "pending_wx_code"
        private const val KEY_FAV_CODE = "favorite_code"
    }
}

/** 首次启动把「外卖柜」放进常用应用（只塞一次，用户删掉后不再补）。 */
fun seedMealLockerQuickAppIfNeeded(context: Context) {
    runCatching {
        val app = context.applicationContext
        val store = MealLockerStore(app)
        if (store.seedDone()) return
        val quick = com.schedule.rachelding.data.local.QuickAppsStore(app)
        val ids = quick.load().ids
        if (com.schedule.rachelding.data.local.QuickAppId.MEAL_LOCKER !in ids) {
            quick.save(ids + com.schedule.rachelding.data.local.QuickAppId.MEAL_LOCKER)
        }
        store.markSeedDone()
    }
}
