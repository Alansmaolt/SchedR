package com.schedule.rachelding.ui.xuexitong

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 学习通网页登录的 Cookie 采集与注入。
 *
 * 网页登录页（passport2）在 WebView 里完成扫码 / 短信 / 单位账号登录后，
 * Cookie 只存在 WebView 的 CookieManager 里；这里按超星每个子域分别读出来，
 * 交给仓库侧 XuexitongCookieJar.importWebCookies 做 hostOnly / 父域分流，
 * 再让 OkHttp 拿同一份 Cookie 去验通知接口。
 */
object XuexitongWebCookies {

    const val LOGIN_ENTRY_URL =
        "https://passport2.chaoxing.com/login?fid=&refer=https%3A%2F%2Fi.chaoxing.com"

    private val COOKIE_HOSTS = listOf(
        "passport2.chaoxing.com",
        "i.chaoxing.com",
        "mooc1.chaoxing.com",
        "mooc2-ans.chaoxing.com",
        "notice.chaoxing.com",
    )

    /** 从 WebView CookieManager 按超星子域分别读取当前 Cookie（`k=v; k=v`）。 */
    fun harvestFromWebView(extraUrl: String? = null): Map<String, String> {
        val manager = runCatching { CookieManager.getInstance() }.getOrNull() ?: return emptyMap()
        runCatching { manager.flush() }
        val hosts = LinkedHashSet(COOKIE_HOSTS)
        extraUrl?.toHttpUrlOrNull()?.host?.takeIf { it.isNotBlank() }?.let { hosts += it }

        val out = LinkedHashMap<String, String>()
        for (host in hosts) {
            val raw = runCatching { manager.getCookie("https://$host") }.getOrNull().orEmpty().trim()
            if (raw.isNotEmpty()) out[host] = raw
        }
        return out
    }

    /**
     * 把超星自己的明文 http 链接抬成 https。
     *
     * 登录成功后服务端会跳到 `http://i.chaoxing.com/base?ws=1&t=…`；主 manifest 没有
     * 给 chaoxing 开 cleartext，WebView 会直接报 ERR_CLEARTEXT_NOT_PERMITTED 的
     * 拦截页。i / mooc1 等子域都支持 https，重写协议头即可正常落到首页。
     */
    fun forceHttps(url: String): String {
        if (!url.startsWith("http://", ignoreCase = true)) return url
        val host = url.substringAfter("://").substringBefore("/").substringBefore(":").lowercase()
        if (host == "chaoxing.com" || host.endsWith(".chaoxing.com")) {
            return "https://" + url.substring("http://".length)
        }
        return url
    }

    /** 退出学习通时清掉 WebView 里的历史会话，防止切号串号。 */
    fun clearWebViewCookies() {
        runCatching {
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }
    }

    /** 把已保存的 Cookie 注入 WebView（给后续免登录打开学习通页面用）。 */
    fun injectToWebView(targetUrl: String, cookies: List<Cookie>): Int {
        if (cookies.isEmpty()) return 0
        val manager = runCatching { CookieManager.getInstance() }.getOrNull() ?: return 0
        val targetHost = targetUrl.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
        runCatching { manager.setAcceptCookie(true) }

        var written = 0
        for (cookie in cookies) {
            val domain = cookie.domain.trimStart('.').lowercase()
            if (domain.isBlank()) continue
            val relevant = domain == "chaoxing.com" || domain.endsWith(".chaoxing.com") ||
                (targetHost.isNotEmpty() && (targetHost == domain || targetHost.endsWith(".$domain")))
            if (!relevant) continue

            val origin = "https://$domain"
            val header = buildString {
                append(cookie.name).append('=').append(cookie.value)
                append("; Path=").append(cookie.path.ifBlank { "/" })
                if (!cookie.hostOnly) append("; Domain=.").append(domain)
                if (cookie.secure) append("; Secure")
            }
            if (runCatching { manager.setCookie(origin, header) }.isSuccess) written++
        }
        runCatching { manager.flush() }
        return written
    }
}
