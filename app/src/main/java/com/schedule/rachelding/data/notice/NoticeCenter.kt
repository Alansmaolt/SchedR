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

/**
 * 远程公告取数中心。
 *
 * ── 为什么不用推送 ────────────────────────────────────────────────
 * 目标只是「我发一条，用户下次打开 App 时看到」，不是「随时戳醒用户」。
 * FCM 在国内不可靠、厂商通道要企业资质、自建长连接要常驻进程挨骂，
 * 全都不值当。启动时拉一个 200 字节的 JSON 就够。
 *
 * ── 为什么有三个源 ────────────────────────────────────────────────
 * 计划里云端是 Cloudflare Worker + KV，但 **workers.dev 域名在国内被 DNS 污染**
 * （实测 schedr-notice.hsf6dd2bd5.workers.dev 解析到 108.160.163.108 这种
 * 非 Cloudflare 地址，连接直接超时），所以真正的国内主通道退化成静态文件：
 *
 *   ① Gitee raw        —— 国内可直连，发布走 API 是秒级，不触发任何构建
 *   ② GitHub Pages     —— 自有域名 rachelding.dpdns.org，兜底
 *   ③ Cloudflare Worker —— 保留：将来挂上自有域名后可直接提到第一位
 *
 * 每个源单独 1.2 秒超时，失败或超时静默跳过；三个都失败就当没有公告。
 * 这条链跑在 IO 线程，绝不影响冷启动。
 *
 * ── 谁负责过滤 ────────────────────────────────────────────────────
 * Worker 那一侧会按 flavor / versionCode 过滤，但静态文件不会，
 * 所以**客户端自己必须再过滤一次**（audience / minVersionCode /
 * maxVersionCode / expireAt）。这里做的就是这个。
 */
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
        val flavor = if (pkg.endsWith(".priv")) "priv" else "public"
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
            val n = parse(text, flavor, vc) ?: continue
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

    /**
     * 已读上报（尽力而为）。
     *
     * 只打一个 `GET /v1/ack?id=xxx`，服务端在 KV 里把计数加一。
     * 三个约束：
     *   · 同一 id 只报一次（本地 acked_<id> 做闸）；
     *   · 1.2 秒超时，失败静默 —— 上报失败绝不能影响弹窗；
     *   · 不上报任何设备标识、账号、位置。只是「这条被看到了一次」。
     *
     * 注意：workers.dev 在国内被 DNS 污染，国内用户这一次上报基本都会失败，
     * 所以统计数字天然偏低。等 Worker 挂上自有域名才会准。
     */
    fun reportRead(context: Context, id: String) {
        if (id.isBlank()) return
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val ackKey = "acked_$id"
        if (prefs.getBoolean(ackKey, false)) return
        prefs.edit().putBoolean(ackKey, true).apply()

        runCatching {
            val url = "https://schedr-notice.hsf6dd2bd5.workers.dev/v1/ack?id=" +
                java.net.URLEncoder.encode(id, "UTF-8")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_MS
                readTimeout = READ_MS
                setRequestProperty("User-Agent", "SchedR-Notice")
            }
            try {
                conn.inputStream.use { ins ->
                    val buf = ByteArray(256)
                    ins.read(buf)
                }
            } finally {
                runCatching { conn.disconnect() }
            }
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

    internal fun parse(text: String, flavor: String, vc: Int): RemoteNotice? {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val id = o.optString("id").trim()
        val title = o.optString("title").trim()
        if (id.isEmpty() || title.isEmpty()) return null

        val audience = o.optString("audience").trim().ifBlank { "all" }
        if (audience != "all" && audience != flavor) return null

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
