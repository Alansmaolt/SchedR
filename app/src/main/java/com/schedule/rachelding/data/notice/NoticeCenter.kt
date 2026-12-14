package com.schedule.rachelding.data.notice

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime

/**
 * 一条远程公告。
 *
 * 只承载「要不要告诉用户一句话」这一件事，不做遥测、不回传任何用户数据。
 */
data class RemoteNotice(
    val id: String,
    val title: String,
    val body: String = "",
    /** info / update / warn，仅影响文案语气，不参与业务判断 */
    val level: String = "info",
    val buttonText: String = "知道了",
    /** 只接受 https://，其它协议一律丢弃 */
    val actionUrl: String = "",
)

/** 只读取公告，已读状态保存在本机。 */
object NoticeCenter {

    private const val PREF = "notice"
    private const val KEY_LAST = "last_seen_id"

    private const val CONNECT_MS = 1200
    private const val READ_MS = 1200
    private const val MAX_BYTES = 8 * 1024

    private val SOURCES = listOf(
        "https://gitee.com/A3238267611/SchedR/raw/main/notice.json",
        "https://rachelding.dpdns.org/notice.json",
        "https://schedr-notice.hsf6dd2bd5.workers.dev/v1/notice",
    )

    /**
     * 拉一条该弹的公告；没有可弹的返回 null。
     *
     * 阻塞调用，必须在 IO 线程里跑。
     *
     * @param vcOverride 测试用，传 0 表示按安装包实际 versionCode
     */
    fun fetch(context: Context, vcOverride: Int = 0): RemoteNotice? {
        val app = context.applicationContext
        val pkg = app.packageName
        val flavor = "public"
        val vc = vcOverride.takeIf { it > 0 } ?: runCatching {
            @Suppress("DEPRECATION")
            app.packageManager.getPackageInfo(pkg, 0).versionCode
        }.getOrDefault(0)

        val lastSeen = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_LAST, "") ?: ""

        for (base in SOURCES) {
            val ts = System.currentTimeMillis()
            val url = if (base.contains("/v1/notice")) {
                // 带 flavor / vc 时 Worker 会自己筛；带 t 是为了绕开 CDN 缓存
                "$base?flavor=$flavor&vc=$vc&t=$ts"
            } else {
                "$base?t=$ts"
            }
            val text = httpGet(url) ?: continue
            val n = parse(text, vc) ?: continue
            // 同一条只弹一次：用户在弹窗上点过任何按钮都算已读
            if (n.id == lastSeen) return null
            return n
        }
        return null
    }

    /** 记为已读，之后同 id 不再弹。 */
    fun markSeen(context: Context, id: String) {
        if (id.isBlank()) return
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putString(KEY_LAST, id).apply()
        }
    }

    private fun httpGet(url: String): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_MS
            readTimeout = READ_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "SchedR-Notice")
        }
        try {
            if (conn.responseCode != 200) return null
            // 不用 readNBytes：那是 API 33 才有的，minSdk 是 26
            val buf = ByteArray(MAX_BYTES)
            var len = 0
            conn.inputStream.use { ins ->
                while (len < MAX_BYTES) {
                    val n = ins.read(buf, len, MAX_BYTES - len)
                    if (n <= 0) break
                    len += n
                }
            }
            String(buf, 0, len, Charsets.UTF_8)
        } finally {
            runCatching { conn.disconnect() }
        }
    }.getOrNull()

    internal fun parse(text: String, vc: Int): RemoteNotice? {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val id = o.optString("id").trim()
        val title = o.optString("title").trim()
        if (id.isEmpty() || title.isEmpty()) return null

        val audience = o.optString("audience").trim().ifBlank { "all" }
        if (audience != "all" && audience != "public") return null

        val min = o.optInt("minVersionCode", 0)
        val max = o.optInt("maxVersionCode", 0)
        if (min > 0 && vc > 0 && vc < min) return null
        if (max > 0 && vc > max) return null

        val expireAt = o.optString("expireAt").trim()
        if (expireAt.isNotEmpty() && expired(expireAt)) return null

        return RemoteNotice(
            id = id,
            title = title,
            body = o.optString("body").trim(),
            level = o.optString("level").trim().ifBlank { "info" },
            buttonText = o.optString("buttonText").trim().ifBlank { "知道了" },
            actionUrl = o.optString("actionUrl").trim()
                .takeIf { it.startsWith("https://") } ?: "",
        )
    }

    /** 过期时间解析不出来就当作没过期 —— 宁可多弹一次，也别把公告全吞掉。 */
    private fun expired(iso: String): Boolean = runCatching {
        OffsetDateTime.parse(iso).toInstant().toEpochMilli() < System.currentTimeMillis()
    }.getOrDefault(false)
}
