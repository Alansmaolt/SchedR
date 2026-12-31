package com.schedule.rachelding.data.notice

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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
 * 三个源并行拉，单源 3 秒连接 / 2.5 秒读；谁先给出合法公告就用谁，全部失败才用上次缓存兜底。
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
    /** 上次成功拿到的公告原文（全部源都超时时的兜底，仍会照常过 audience / 过期 / 已读） */
    private const val KEY_CACHE = "cached_json"

    /**
     * 单源超时。
     *
     * ★ 以前是 1.2 秒 —— 实测国内到 Gitee 一次 TLS 握手就要 1.3~2.5 秒（Gitee raw 还会
     *   先 302 跳到 raw.giteeusercontent.com，等于连两次），1.2 秒几乎必定超时，
     *   公开版因此长期收不到公告（私有版是发完本地直接弹，才看起来正常）。
     */
    private const val CONNECT_MS = 3000
    private const val READ_MS = 2500
    /** 三个源并行，整体最多等这么久 */
    private const val TOTAL_WAIT_MS = 4500L
    private const val MAX_BYTES = 8 * 1024

    private val SOURCES = listOf(
        // ① Gitee open API：一次请求直出内容（base64 包一层），不走 302。
        //    ★ 实测手机网络上 raw.giteeusercontent.com 的 TLS 握手会被重置，
        //      Gitee raw 那条 302 跳到头就是断，所以 API 这条必须排第一。
        "https://gitee.com/api/v5/repos/A3238267611/SchedR/contents/notice.json?ref=main",
        "https://gitee.com/A3238267611/SchedR/raw/main/notice.json",
        "https://rachelding.dpdns.org/notice.json",
        "https://schedr-notice.hsf6dd2bd5.workers.dev/v1/notice",
    )

    /** Gitee open API 把文件内容 base64 包了一层，这里拆回原始 notice.json 文本 */
    private fun unwrap(text: String): String {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return text
        if (o.optString("encoding") != "base64") return text
        val content = o.optString("content")
        if (content.isBlank()) return text
        return runCatching {
            String(android.util.Base64.decode(content, android.util.Base64.DEFAULT), Charsets.UTF_8)
        }.getOrDefault(text)
    }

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
        val flavor = if (com.schedule.rachelding.BuildConfig.PRIV_ONLY) "priv" else "public"
        val vc = vcOverride.takeIf { it > 0 } ?: runCatching {
            @Suppress("DEPRECATION")
            app.packageManager.getPackageInfo(pkg, 0).versionCode
        }.getOrDefault(0)

        val prefs = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val lastSeen = prefs.getString(KEY_LAST, "") ?: ""

        // 三个源并行：谁先给出合法公告就用谁，整体最多等 TOTAL_WAIT_MS。
        // 串行时三个源各自超时会把等待叠成好几秒，而且第一个慢就把整条链拖死。
        val pool = Executors.newFixedThreadPool(SOURCES.size) { r ->
            Thread(r, "notice-fetch").apply { isDaemon = true }
        }
        val done = ExecutorCompletionService<Pair<RemoteNotice, String>>(pool)
        try {
            for (base in SOURCES) {
                done.submit(Callable {
                    val ts = System.currentTimeMillis()
                    val url = if (base.contains("/v1/notice")) {
                        // 带 flavor / vc 时 Worker 会自己筛；带 t 是为了绕开 CDN 缓存
                        "$base?flavor=$flavor&vc=$vc&t=$ts"
                    } else {
                        val sep = if (base.contains("?")) "&" else "?"
                        "$base${sep}t=$ts"
                    }
                    val text = httpGet(url) ?: return@Callable null
                    val body = unwrap(text)
                    val n = parse(body, flavor, vc) ?: return@Callable null
                    n to body
                })
            }
            val deadline = System.currentTimeMillis() + TOTAL_WAIT_MS
            while (System.currentTimeMillis() < deadline) {
                val left = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
                val f = done.poll(left, TimeUnit.MILLISECONDS) ?: break
                val r = runCatching { f.get() }.getOrNull() ?: continue
                // 同一条只弹一次：用户在弹窗上点过任何按钮都算已读
                if (r.first.id != lastSeen) {
                    runCatching { prefs.edit().putString(KEY_CACHE, r.second).apply() }
                    return r.first
                }
            }
        } finally {
            pool.shutdownNow()
        }

        // 全部超时 / 失败：用上次成功的原文兜底（expireAt / audience / 已读 都照常过一遍）
        val cached = prefs.getString(KEY_CACHE, null)
        if (!cached.isNullOrBlank()) {
            val n = parse(cached, flavor, vc)
            if (n != null && n.id != lastSeen) return n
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
        val min = o.optInt("minVersionCode", 0)
        val max = o.optInt("maxVersionCode", 0)
        if (!noticeApplies(audience, flavor, vc, min, max)) return null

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

internal fun noticeApplies(audience: String, flavor: String, code: Int, min: Int, max: Int) =
    (audience == "all" || audience == flavor) && (min <= 0 || code <= 0 || code >= min) &&
        (max <= 0 || code <= max)
