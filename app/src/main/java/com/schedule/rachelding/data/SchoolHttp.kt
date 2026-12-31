package com.schedule.rachelding.data

import android.content.Context
import com.schedule.rachelding.data.local.Crypto
import com.schedule.rachelding.data.local.URP_BASE_URL
import com.schedule.rachelding.data.local.WZZY_BASE_URL
import okhttp3.Cookie
import okhttp3.Request
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

internal class LoginRequired : IllegalStateException("NEED_CAPTCHA")

/** Each school has an independent, lazy, app-private cookie jar. Guest lookups use memory only. */
internal class SchoolHttp(val base: String, private val storage: File? = null) : CookieJar {
    private val origin = base.toHttpUrl()
    private val jar = mutableListOf<Cookie>()
    private var loaded = false
    private var committed = false
    private val client = OkHttpClient.Builder().cookieJar(this)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(40, TimeUnit.SECONDS).build()

    fun resolve(path: String): HttpUrl {
        val u = requireNotNull(origin.resolve(path))
        require(u.scheme == origin.scheme && u.host == origin.host && u.port == origin.port &&
            u.username.isEmpty() && u.password.isEmpty()) { "教务链接超出当前学校范围" }
        return u
    }

    // 天津工大在会话过期时返回同主机的明文 /gotoLogin。只识别登录提示，
    // 不向该 HTTP 地址发请求。其他跳转仍走严格的同源校验。
    internal fun redirectTarget(next: HttpUrl, protectedPage: Boolean): HttpUrl {
        if (protectedPage && base == URP_BASE_URL && next.host == origin.host &&
            next.scheme == "http" && next.port == 80 && next.username.isEmpty() &&
            next.password.isEmpty() && next.isUrpLogin()) throw LoginRequired()
        val target = resolve(next.toString())
        if (protectedPage && target.isUrpLogin()) {
            throw LoginRequired()
        }
        return target
    }

    private fun HttpUrl.isUrpLogin(): Boolean =
        encodedPath.substringBefore(';').trimEnd('/').lowercase() in setOf("/gotologin", "/login")

    @Synchronized private fun load() {
        if (loaded) return
        loaded = true
        val file = storage ?: return
        if (!file.isFile) return
        runCatching {
            val arr = JSONArray(Crypto.decrypt(file.readText()))
            val parsed = (0 until arr.length()).mapNotNull { Cookie.parse(origin, arr.getString(it)) }
            jar.addAll(parsed.filter { it.expiresAt > System.currentTimeMillis() })
            committed = jar.isNotEmpty()
        }
    }

    @Synchronized fun commit() {
        loaded = true
        committed = true
        val file = storage ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(Crypto.encrypt(JSONArray(jar.map { it.toString() }).toString()))
            if (!tmp.renameTo(file)) tmp.delete()
        }
    }

    @Synchronized fun clear() {
        loaded = true
        committed = false
        jar.clear()
        storage?.delete()
    }

    @Synchronized fun signedIn(): Boolean {
        load()
        return committed && jar.any { it.expiresAt > System.currentTimeMillis() }
    }

    @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        load()
        for (c in cookies) {
            jar.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
            if (c.expiresAt > System.currentTimeMillis()) jar.add(c)
        }
        if (committed) commit()
    }

    @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> {
        load()
        return jar.filter { it.matches(url) && it.expiresAt > System.currentTimeMillis() }
            .sortedByDescending { it.path.length }
    }

    fun request(path: String, form: Map<String, String>? = null, ref: String = "",
                ajax: Boolean = false, follow: Boolean = true, protectedPage: Boolean = false, report: Boolean = false): Response {
        var target = resolve(if (path.startsWith("/")) base + path else path)
        var body = form?.let { FormBody.Builder().apply { it.forEach { (k,v) -> add(k,v) } }.build() }
        repeat(6) {
            val req = Request.Builder().url(target).apply {
                if (ref.isNotEmpty()) header("Referer", resolve(base + ref).toString())
                if (ajax) header("X-Requested-With", "XMLHttpRequest")
                if (report) {
                    header("Cache-Control", "no-cache")
                    if (ajax) header("Accept", "application/json, text/javascript, */*; q=0.01")
                }
                body?.let { post(it) }
            }.build()
            val r = client.newCall(req).execute()
            if (!r.isRedirect || !follow) return r
            r.use {
                if (it.code in listOf(307,308) && body != null) error("教务提交被重定向")
                val next = target.resolve(it.header("Location") ?: error("学校返回空跳转")) ?: error("无效跳转")
                target = redirectTarget(next, protectedPage)
                body = null
            }
        }
        error("教务页面跳转过多")
    }

    fun text(path: String, form: Map<String, String>? = null, ref: String = "", ajax: Boolean = false,
             publicPage: Boolean = false, report: Boolean = false): String =
        request(path, form, ref, ajax, protectedPage = !publicPage, report = report).use { r ->
        if (!publicPage && r.code in listOf(401,403)) throw LoginRequired()
        check(r.isSuccessful) { "教务请求失败（HTTP ${r.code}）" }
        val content = r.body?.let { body ->
            if (!report) return@let body.string()
            // 旧 JSP 可能只在 meta 标明 GBK，未声明时先按 UTF-8 读取。
            val bytes = body.bytes()
            val charset = body.contentType()?.charset()
            val utf8 = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            val legacy = charset?.name()?.lowercase() in setOf("gbk", "gb2312", "gb18030") ||
                Regex("""(?i)<meta\b[^>]*charset\s*=\s*["']?\s*(gbk|gb2312|gb18030)\b""")
                    .containsMatchIn(utf8.take(4096))
            when {
                legacy && '\uFFFD' in utf8 -> bytes.toString(java.nio.charset.Charset.forName("GB18030"))
                charset != null && charset.name().startsWith("UTF-16") -> bytes.toString(charset)
                else -> utf8
            }.removePrefix("\uFEFF")
        }.orEmpty()
        if (!publicPage && (r.request.url.isUrpLogin() ||
            r.request.url.encodedPath.endsWith("/cas/login.action") ||
            "j_spring_security_check" in content || "j_captcha" in content || "name=\"j_password\"" in content)) throw LoginRequired()
        content
    }
}

internal object SchoolServices {
    @Volatile private var urpClient: UrpClient? = null
    @Volatile private var wzClient: WzzyClient? = null
    fun urp(context: Context): UrpClient = urpClient ?: synchronized(this) {
        urpClient ?: UrpClient(SchoolHttp(URP_BASE_URL, File(context.noBackupFilesDir,"urp.enc"))).also { urpClient = it }
    }
    fun wzzy(context: Context): WzzyClient = wzClient ?: synchronized(this) {
        wzClient ?: WzzyClient(SchoolHttp(WZZY_BASE_URL)).also { wzClient = it }
    }
}

internal fun JSONObject.field(vararg names: String): String {
    for (name in names) if (!isNull(name)) optString(name).trim().takeIf { it.isNotEmpty() }?.let { return it }
    return ""
}

internal fun JSONArray.objects() = (0 until length()).mapNotNull { optJSONObject(it) }

internal fun jsonOf(vararg pairs: Pair<String,Any?>): JSONObject = JSONObject().apply {
    for ((key,value) in pairs) put(key,value)
}
