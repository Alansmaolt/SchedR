package com.schedule.rachelding.data

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import androidx.core.content.FileProvider
import com.schedule.rachelding.BuildConfig
import com.schedule.rachelding.ui.MainUiState
import com.schedule.rachelding.ui.theme.ThemePreference
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 全局诊断日志收集与脱敏导出（供「应用设置 → 导出诊断日志」一键发送给开发者排查）。
 *
 * 收集范围：
 * 1. 应用版本、渠道、设备机型、系统版本、屏幕密度、主题/字体配置、网络状态；
 * 2. 各业务模块状态摘要（教务、成绩轮询、天气、更新检测）；
 * 3. 近期未捕获崩溃堆栈（`filesDir/diag/crash.log`）；
 * 4. 应用运行事件环形缓冲、成绩轮询日志、快递模块脱敏日志；
 * 5. 当前进程近期 logcat（仅本进程 PID，无需额外权限）。
 *
 * 隐私红线：所有文本在落盘与导出前均经过多层正则脱敏，绝不导出任何密码、Token、Cookie、验证码、学号或手机号。
 */
object AppDiagnosticLog {

    private const val MAX_EVENTS = 400
    private const val MAX_CRASH_BYTES = 64 * 1024
    private val events = ArrayDeque<String>(MAX_EVENTS)
    @Volatile private var installed = false

    private val bearerRegex = Regex("""(?i)(Bearer\s+)[A-Za-z0-9._\-+/=]+""")
    private val ghTokenRegex = Regex("""(github_pat_|gh[pousr]_)[A-Za-z0-9_]+""")
    private val caiyunUrlRegex = Regex("""(https://api\.caiyunapp\.com/v\d+(?:\.\d+)?/)[^/\s]+(/)""")
    private val kvSecretRegex = Regex(
        """(?i)\b(token|password|passwd|pwd|secret|cookie|cookie2|authorization|pt_key|jsessionid|session|yjy-auth|pddaccesstoken|access_token|refresh_token|api_key|caiyuntoken|captcha|verifycode|smscode)\b(\s*[:=]\s*["']?)([^\s&;,"'\}\]]+)""",
    )
    private val idFieldRegex = Regex(
        """(?i)\b(account|username|studentid|xh|学号|mobile|phone)\b(\s*[:=]\s*["']?)([A-Za-z0-9_]{5,24})""",
    )
    private val phoneRegex = Regex("""(?<!\d)(1[3-9]\d)\d{6}(\d{2})(?!\d)""")

    fun install(app: Application) {
        if (installed) return
        installed = true
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { recordCrash(app, thread, throwable) }
            prev?.uncaughtException(thread, throwable)
        }
        i("APP", "startup v=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) priv=${BuildConfig.PRIV_ONLY}")
    }

    fun i(tag: String, msg: String) = append("I", tag, msg, null)
    fun w(tag: String, msg: String, err: Throwable? = null) = append("W", tag, msg, err)
    fun e(tag: String, msg: String, err: Throwable? = null) = append("E", tag, msg, err)

    private fun append(level: String, tag: String, msg: String, err: Throwable?) {
        val ts = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val raw = buildString {
            append(ts).append(' ').append(level).append('/').append(tag).append(": ").append(msg)
            if (err != null) {
                append(" !! ").append(err.javaClass.simpleName).append(": ").append(err.message.orEmpty())
            }
        }
        val safe = redact(raw)
        synchronized(events) {
            if (events.size >= MAX_EVENTS) events.removeFirst()
            events.addLast(safe)
        }
    }

    private fun recordCrash(context: Context, thread: Thread, throwable: Throwable) {
        val dir = File(context.applicationContext.filesDir, "diag").apply { mkdirs() }
        val file = File(dir, "crash.log")
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val entry = buildString {
            append("=== CRASH ").append(ts).append(" ===\n")
            append("Version: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
            append("Thread: ").append(thread.name).append('\n')
            append(sw.toString()).append("\n\n")
        }
        val safeEntry = redact(entry)
        val combined = if (file.exists()) {
            val prev = runCatching { file.readText() }.getOrDefault("")
            (prev + safeEntry).takeLast(MAX_CRASH_BYTES)
        } else {
            safeEntry.takeLast(MAX_CRASH_BYTES)
        }
        file.writeText(combined, Charsets.UTF_8)
    }

    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var s = runCatching { com.aggapp.platform.api.LogRedact.redact(input) }.getOrDefault(input)
        s = bearerRegex.replace(s, "$1<redacted>")
        s = ghTokenRegex.replace(s, "$1<redacted>")
        s = caiyunUrlRegex.replace(s, "$1<redacted>$2")
        s = kvSecretRegex.replace(s, "$1$2<redacted>")
        s = idFieldRegex.replace(s, "$1$2<redacted>")
        s = phoneRegex.replace(s, "$1******$2")
        return s
    }

    suspend fun buildReportFile(context: Context, uiState: MainUiState?): File = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val nowFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())
        val fileTs = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val dm = appCtx.resources.displayMetrics
        val s = uiState?.settings
        val pollStatus = ScorePollStatus.load(appCtx)
        val weatherCached = WeatherRepository.peekCached()

        val rawReport = buildString {
            append("==================================================\n")
            append("SchedR 诊断日志报告（已自动脱敏）\n")
            append("导出时间: ").append(nowFmt).append('\n')
            append("==================================================\n\n")

            append("[1. 应用与设备]\n")
            append("版本: ").append(BuildConfig.VERSION_NAME).append(" (code=").append(BuildConfig.VERSION_CODE).append(")\n")
            append("渠道: ").append(if (BuildConfig.PRIV_ONLY) "priv" else "public")
                .append(" | updateEnabled=").append(BuildConfig.UPDATE_MANIFEST_ENABLED).append('\n')
            append("设备: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" (Android ").append(Build.VERSION.RELEASE).append(" / API ").append(Build.VERSION.SDK_INT).append(")\n")
            append("屏幕: ").append(dm.widthPixels).append('x').append(dm.heightPixels)
                .append(" density=").append(String.format(Locale.US, "%.2f", dm.density)).append('\n')
            append("外观: theme=").append(ThemePreference.backdropTheme.stored)
                .append(" auto=").append(ThemePreference.useSystemDefaultTheme)
                .append(" mode=").append(ThemePreference.mode.stored)
                .append(" font=").append(ThemePreference.fontStyle.stored)
                .append(" customBg=").append(ThemePreference.customBackdropPath.isNotBlank())
                .append(" reduceMotion=").append(!CdsReduceMotion.enabled).append('\n')
            append("网络: ").append(networkSummary(appCtx)).append("\n\n")

            append("[2. 模块状态摘要]\n")
            if (s != null) {
                append("教务源: ").append(runCatching { java.net.URI(s.baseUrl).host ?: s.baseUrl }.getOrDefault("-"))
                    .append(" | 课程数=").append(uiState.schedule?.courses?.size ?: 0)
                    .append(" | 同步错误=").append(uiState.syncMessage ?: uiState.backgroundSyncError ?: "无").append('\n')
                append("天气: 定位权限=").append(WeatherRepository.hasLocationPermission(appCtx))
                    .append(" | 手动城市=").append(s.weatherCity.ifBlank { "未设置" })
                    .append(" | 自定义彩云Token=").append(if (s.caiyunToken.isNotBlank()) "已配置" else "默认")
                    .append(" | 当前源=").append(weatherCached?.source?.ifBlank { "-" } ?: "-")
                    .append('\n')
                append("更新检测: 上次成功=").append(fmtMs(s.lastUpdateCheckAt))
                    .append(" | 上次尝试=").append(fmtMs(s.lastUpdateAttemptAt))
                    .append(" | 跳过版本=").append(s.skippedUpdateVersion.ifBlank { "无" }).append('\n')
            }
            append("成绩轮询: enabled=").append(pollStatus.enabled)
                .append(" | lastResult=").append(pollStatus.lastResult.ifBlank { "-" })
                .append(" | failStreak=").append(pollStatus.failStreak)
                .append(" | sessionAlive=").append(pollStatus.sessionAlive)
                .append(" | msg=").append(pollStatus.lastMessage.ifBlank { "-" }).append("\n\n")

            append("[3. 近期崩溃堆栈 (crash.log)]\n")
            val crashFile = File(appCtx.filesDir, "diag/crash.log")
            val crashText = runCatching { if (crashFile.exists()) crashFile.readText() else "" }.getOrDefault("")
            append(if (crashText.isBlank()) "(无崩溃记录)\n\n" else "$crashText\n")

            append("[4. 应用运行事件]\n")
            val evSnapshot = synchronized(events) { events.toList() }
            if (evSnapshot.isEmpty()) append("(暂无)\n\n")
            else {
                evSnapshot.forEach { append(it).append('\n') }
                append('\n')
            }

            append("[5. 成绩轮询日志 (最近 120 行)]\n")
            val pollLog = ScorePollLog(appCtx).read().lineSequence().take(120).joinToString("\n")
            append(if (pollLog.isBlank()) "(暂无)\n\n" else "$pollLog\n\n")

            append("[6. 快递模块日志 (最近 200 行)]\n")
            val aggDump = runCatching {
                com.aggapp.platform.api.AppLog.dump().lines().takeLast(200).joinToString("\n")
            }.getOrDefault("")
            append(if (aggDump.isBlank()) "(暂无)\n\n" else "$aggDump\n\n")

            append("[7. 本进程近期 Logcat (最多 300 行)]\n")
            val logcatText = readOwnLogcat()
            append(if (logcatText.isBlank()) "(当前系统未返回进程日志)\n" else logcatText)
            append('\n')
        }

        val dir = File(appCtx.cacheDir, "diag").apply { mkdirs() }
        // 清理旧导出，只保留最近 5 份
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { runCatching { it.delete() } }
        val out = File(dir, "SchedR-diag-$fileTs.txt")
        out.writeText(redact(rawReport), Charsets.UTF_8)
        out
    }

    fun shareFile(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "SchedR 诊断日志 (${BuildConfig.VERSION_NAME})")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "发送诊断日志").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun readOwnLogcat(): String = runCatching {
        val pid = Process.myPid().toString()
        val proc = ProcessBuilder("logcat", "-d", "-v", "time", "-t", "300", "--pid=$pid")
            .redirectErrorStream(true)
            .start()
        val out = proc.inputStream.bufferedReader().use { it.readText() }
        proc.waitFor()
        out.takeLast(60_000)
    }.getOrDefault("")

    private fun networkSummary(context: Context): String = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "未知"
        val net = cm.activeNetwork ?: return "未联网"
        val caps = cm.getNetworkCapabilities(net) ?: return "未联网"
        buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("WiFi")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("移动网络")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) add("已验证可达")
        }.joinToString(" + ").ifBlank { "已连接" }
    }.getOrDefault("未知")

    private fun fmtMs(ms: Long): String {
        if (ms <= 0L) return "从未"
        return SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ms))
    }
}
