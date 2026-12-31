package com.schedule.rachelding.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 一次更新检查的结果。 */
data class UpdateInfo(
    /** 去掉前缀 v 的版本号，如 2.1.17 */
    val version: String,
    /** 标题 */
    val title: String,
    /** 更新说明（Markdown / 纯文本） */
    val notes: String,
    /** 浏览器可打开的发布页 */
    val pageUrl: String,
    /** 直连 APK */
    val apkUrl: String?,
    /** 走国内加速的 APK 地址（GitHub 资源才有） */
    val mirrorApkUrl: String?,
    /** 是否比当前安装的版本新 */
    val newer: Boolean,
)

/**
 * 检查更新。
 *
 * 本项目的代码仓库是私有的，匿名读不到 Releases，所以「更新源」做成一个可配置的
 * JSON 地址（设置 → 高级设置 → 更新源）。两种格式都认：
 *
 *  A. 自定义清单（推荐，自己放 OSS / 对象存储 / 公开仓库 raw）：
 *     {"version":"2.1.17","url":"https://xxx/app.apk","notes":"修了什么","page":"https://xxx"}
 *
 *  B. GitHub Releases API 原样返回：
 *     {"tag_name":"v2.1.17","body":"...","html_url":"...","assets":[{"name":"x.apk","browser_download_url":"..."}]}
 *
 * 仓库将来转公开后，直接把更新源填成
 *   https://api.github.com/repos/<owner>/<repo>/releases/latest
 * 就能用 B 格式。
 */
class UpdateChecker(
    private val currentVersion: String,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
) {

    companion object {
        /** 进程内轻量 ETag 缓存：命中 HTTP 304 直接复用上次结果，近乎零流量与零解析开销 */
        private val etagCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, UpdateInfo>>()

        /** 默认公开版更新检查源（Gitee 优先、GitHub 次之、静态清单与自定义源兜底） */
        fun defaultSources(primary: String): List<String> = listOf(
            "https://gitee.com/api/v5/repos/A3238267611/SchedR/releases/latest",
            "https://api.github.com/repos/Alansmaolt/SchedR/releases/latest",
            "https://gitee.com/A3238267611/SchedR/raw/main/update.json",
            primary.trim(),
        ).filter { it.isNotBlank() }.distinct()

        /** GitHub 资源在国内经常拉不动，这两个前缀是常用的反代 */
        private val MIRRORS = listOf("https://gh-proxy.com/", "https://ghproxy.net/")

        fun mirrorFor(url: String?): String? {
            if (url.isNullOrBlank()) return null
            if (!url.contains("github.com") && !url.contains("githubusercontent.com")) return null
            return MIRRORS.firstOrNull()?.plus(url)
        }

        /** 语义化比较：2.1.10 > 2.1.9（按数字段比，不是字符串比） */
        fun compare(a: String, b: String): Int {
            val pa = a.trim().removePrefix("v").split(".", "-").map { it.toIntOrNull() ?: 0 }
            val pb = b.trim().removePrefix("v").split(".", "-").map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(pa.size, pb.size)) {
                val x = pa.getOrElse(i) { 0 }
                val y = pb.getOrElse(i) { 0 }
                if (x != y) return x.compareTo(y)
            }
            return 0
        }
    }

    /** 到达统一期限后保留先完成的结果，取消仍在下载的请求。 */
    suspend fun best(sources: List<String>, deadlineMs: Long = 10_000L): Result<UpdateInfo> {
        val results = java.util.concurrent.ConcurrentHashMap<String, Result<UpdateInfo>>()
        withTimeoutOrNull(deadlineMs) {
            sources.distinct().forEach { source -> launch { results[source] = check(source) } }
        }
        val bySource = sources.mapNotNull { results[it] }
        val winner = bySource.mapNotNull { it.getOrNull() }.maxWithOrNull { a, b -> compare(a.version, b.version) }
        return if (winner != null) Result.success(winner)
        else Result.failure(bySource.firstNotNullOfOrNull { it.exceptionOrNull() } ?: IOException("检查更新超时"))
    }

    suspend fun check(manifestUrl: String): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        try {
            if (manifestUrl.isBlank()) throw IOException("还没有配置更新源")
            val cached = etagCache[manifestUrl]
            val reqBuilder = Request.Builder().url(manifestUrl)
                .header("Accept", "application/json")
                .header("User-Agent", "SchedR-android/$currentVersion")
            if (cached != null) {
                reqBuilder.header("If-None-Match", cached.first)
            }
            val request = reqBuilder.build()
            suspendCancellableCoroutine<Result<UpdateInfo>> { continuation ->
                val call = http.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: IOException) {
                        continuation.resume(Result.failure(e))
                    }
                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                        continuation.resume(runCatching {
                            response.use {
                                if (it.code == 304 && cached != null) {
                                    return@use cached.second.copy(
                                        newer = compare(cached.second.version, currentVersion) > 0,
                                    )
                                }
                                if (!it.isSuccessful) throw IOException("更新源返回 HTTP ${it.code}")
                                val source = it.body?.source() ?: throw IOException("更新源为空")
                                if (source.request(1024L * 1024 + 1)) throw IOException("更新清单过大")
                                parse(source.readUtf8(), manifestUrl).also { info ->
                                    require(info.version.matches(Regex("[0-9]+(?:[.][0-9]+)*(?:[-+][A-Za-z0-9.-]+)?"))) { "更新源版本号无效" }
                                    val etag = it.header("ETag")?.trim()
                                    if (!etag.isNullOrBlank()) {
                                        etagCache[manifestUrl] = etag to info
                                    }
                                }
                            }
                        })
                    }
                })
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }

    private fun parse(body: String, manifestUrl: String): UpdateInfo {
        val o = JSONObject(body)
        // ── B. GitHub Releases
        if (o.has("tag_name")) {
            val version = o.optString("tag_name").removePrefix("v")
            val apk = o.optJSONArray("assets")?.let { arr ->
                (0 until arr.length())
                    .mapNotNull { arr.optJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                    ?.optString("browser_download_url")
            }?.takeIf { it.isNotBlank() }
            return UpdateInfo(
                version = version,
                title = o.optString("name").ifBlank { "新版本 $version" },
                notes = o.optString("body"),
                pageUrl = o.optString("html_url").ifBlank {
                    // Gitee API 不返回 html_url，从 API 地址推导出发布页
                    if (manifestUrl.contains("gitee.com/api/v5/repos/")) {
                        manifestUrl.replace("/api/v5/repos/", "/")
                            .removeSuffix("/releases/latest") + "/releases"
                    } else manifestUrl
                },
                apkUrl = apk,
                mirrorApkUrl = mirrorFor(apk),
                newer = compare(version, currentVersion) > 0,
            )
        }
        // ── A. 自定义清单
        val version = o.optString("version").removePrefix("v")
        if (version.isBlank()) throw IOException("更新源格式不对（缺 version）")
        val apk = o.optString("url").takeIf { it.isNotBlank() }
        return UpdateInfo(
            version = version,
            title = o.optString("title").ifBlank { "新版本 $version" },
            notes = o.optString("notes"),
            pageUrl = o.optString("page").ifBlank { apk ?: manifestUrl },
            apkUrl = apk,
            mirrorApkUrl = mirrorFor(apk),
            newer = compare(version, currentVersion) > 0,
        )
    }
}

internal fun updateDue(now: Long, success: Long, attempted: Long): Boolean {
    // 方案 1：成功节流由 12h 缩至 1h（配合 ETag 304 轻量缓存），热切回前台无需冷启动也能及时收到新版本
    if (success > 0 && now - success in 0L until 1 * 60 * 60 * 1000L) return false
    return attempted <= 0 || now - attempted !in 0L until 15 * 60 * 1000L
}
