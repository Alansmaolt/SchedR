package com.schedule.rachelding.ui.imports

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.schedule.rachelding.data.TermSpec
import com.schedule.rachelding.data.local.ScheduleCache
import com.schedule.rachelding.data.model.CachedSchedule
import com.schedule.rachelding.data.imports.ImportSystem
import com.schedule.rachelding.data.imports.ScheduleTableParser
import java.util.Calendar

/**
 * 强智教务（jsxsd）课表导入。
 *
 * 流程刻意做成「用户自己登录 + 一键抓取」，不内置账号密码：
 *  1. WebView 打开教务首页，用户像平时一样登录
 *  2. 点「抓取课表」，这里直接把页面导航到 /jsxsd/xskb/xskb_list.do（绕开框架页的 iframe）
 *  3. onPageFinished 取 outerHTML → QiangzhiParser 解析 → 写入 ScheduleCache
 *
 * 不自动填账号的原因：强智各校登录页字段名、RSA 公钥、验证码全不一样，
 * 自动填要维护一堆学校配置，还容易把密码留在日志里；手输一次反而稳。
 */
class QiangzhiImportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cache = ScheduleCache(this)
        val prefill = intent.getStringExtra(EXTRA_BASE_URL)?.trim().orEmpty()
            .ifEmpty { "http://jw.gxdlxy.com" }

        setContent {
            MaterialTheme {
                ImportScreen(
                    prefillUrl = prefill,
                    onSave = { courses, baseUrl, xnm, term ->
                        val saved = cache.save(
                            CachedSchedule(
                                xnm = xnm,
                                term = term,
                                fetchedAt = System.currentTimeMillis(),
                                courses = courses,
                                baseUrl = baseUrl,
                            )
                        )
                        Toast.makeText(
                            this,
                            if (saved) "已写入 ${courses.size} 条课程" else "已保存为历史学期（当前学期更新）",
                            Toast.LENGTH_LONG,
                        ).show()
                        setResult(RESULT_OK)
                        finish()
                    },
                )
            }
        }
    }

    companion object {
        const val EXTRA_BASE_URL = "base_url"
    }
}

private data class GrabState(
    val url: String = "",
    val status: String = "",
    val grabbing: Boolean = false,
    val webView: WebView? = null,
)

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportScreen(
    prefillUrl: String,
    onSave: (List<com.schedule.rachelding.data.model.CourseBlock>, String, Int, Int) -> Unit,
) {
    var baseUrl by remember { mutableStateOf(prefillUrl) }
    var state by remember { mutableStateOf(GrabState()) }
    var manualHtml by remember { mutableStateOf("") }

    fun scheduleUrl(base: String): String {
        val b = base.trim().trimEnd('/')
        return if (b.endsWith("/jsxsd")) "$b/xskb/xskb_list.do" else "$b/jsxsd/xskb/xskb_list.do"
    }

    fun handle(html: String, from: String) {
        val sys = ImportSystem.detect(from)
        val outcome = ScheduleTableParser.parse(html, sys)
        if (!outcome.ok) {
            state = state.copy(grabbing = false, status = outcome.warn)
            return
        }
        val (xnm, term) = guessTerm(html)
        state = state.copy(
            grabbing = false,
            status = "解析到 ${outcome.courses.size} 条课程 · $xnm 学年 第 $term 学期",
        )
        onSave(outcome.courses, from, xnm, term)
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("从教务导入课表", fontWeight = FontWeight.SemiBold) })
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize(),
        ) {
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("教务地址") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                supportingText = { Text("填到 /jsxsd 之前，例如 http://jw.gxdlxy.com") },
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        state = state.copy(grabbing = false)
                        state.webView?.loadUrl(baseUrl)
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("打开登录") }

                Button(
                    onClick = {
                        state = state.copy(grabbing = true, status = "正在跳转课表页…")
                        state.webView?.loadUrl(scheduleUrl(baseUrl))
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("抓取课表") }
            }

            if (state.status.isNotEmpty()) {
                Text(
                    state.status,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (!state.grabbing) return
                                view ?: return
                                val u = url ?: return
                                if (u.contains("/login", true) || u.endsWith("/jsxsd/")) {
                                    state = state.copy(
                                        grabbing = false,
                                        status = "还在登录页，先在下面输入账号密码登录，再点抓取",
                                    )
                                    return
                                }
                                view.evaluateJavascript(
                                    "(function(){return document.documentElement.outerHTML})()"
                                ) { raw ->
                                    val html = decodeJsString(raw)
                                    manualHtml = html
                                    handle(html, u)
                                }
                            }
                        }
                        state = state.copy(webView = this)
                        loadUrl(baseUrl)
                    }
                },
            )

            if (manualHtml.isNotEmpty() && state.status.isNotEmpty() && !state.grabbing) {
                TextButton(
                    onClick = { handle(manualHtml, baseUrl) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("再解析一次上次抓到的页面") }
            }
        }
    }
}

/** evaluateJavascript 返回的是 JSON 字符串字面量，反转义 */
private fun decodeJsString(raw: String): String {
    if (raw.isBlank() || raw == "null") return ""
    val s = raw.trim().removeSurrounding("\"")
    val sb = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length) {
            when (val n = s[i + 1]) {
                'n' -> sb.append('\n')
                'r' -> sb.append('\r')
                't' -> sb.append('\t')
                '"' -> sb.append('"')
                '\\' -> sb.append('\\')
                'u' -> {
                    if (i + 5 < s.length) {
                        runCatching { sb.append(s.substring(i + 2, i + 6).toInt(16).toChar()) }
                        i += 4
                    }
                }
                else -> sb.append(n)
            }
            i += 2
        } else {
            sb.append(c); i++
        }
    }
    return sb.toString()
}

/** 从页面里猜学年/学期，猜不到就按 9 月开学推算 */
private fun guessTerm(html: String): Pair<Int, Int> {
    Regex("""(\d{4})\s*[-—]\s*(\d{4})\s*学年""").find(html)?.let { m ->
        val xnm = m.groupValues[1].toIntOrNull()
        val term = Regex("""第\s*([12])\s*学期""").find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        if (xnm != null) return xnm to term
    }
    val now = Calendar.getInstance()
    val y = now.get(Calendar.YEAR)
    val m = now.get(Calendar.MONTH) + 1
    val startYear = if (m >= 9) y else y - 1
    val term = if (m in 9..12 || m == 1) 1 else 2
    return startYear to term
}
