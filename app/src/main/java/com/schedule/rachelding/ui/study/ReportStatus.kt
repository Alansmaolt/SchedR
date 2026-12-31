package com.schedule.rachelding.ui.study

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.cds.CdsType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val reportClock = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss", Locale.CHINA)

/** 只记录成功的教务查询，读取缓存时还原原始时间。 */
internal data class ReportStatus(val at: Long = 0, val elapsedMs: Long? = null, val changed: Boolean? = null) {
    fun refreshed(time: Long, ms: Long, different: Boolean) =
        ReportStatus(time, ms, different.takeIf { at > 0 })

    fun caption(loading: Boolean, failed: Boolean, count: Int, exam: Boolean): String {
        val time = if (at > 0) "更新于 " + reportClock.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())) else ""
        val detail = when {
            loading -> "正在联网查询…"
            failed -> if (at > 0) "刷新失败，显示上次结果" else "查询失败，尚无成功记录"
            at <= 0 -> "尚未查询"
            elapsedMs == null -> "本地缓存"
            else -> {
                val unit = if (exam) "场" else "门"
                val change = when (changed) { true -> " · 有变化"; false -> " · 无变化"; null -> "" }
                "联网 $elapsedMs ms · $count $unit$change"
            }
        }
        return if (time.isEmpty()) detail else "$time · $detail"
    }
}

@Composable
internal fun ReportUpdateLine(status: ReportStatus, loading: Boolean, failed: Boolean, count: Int, exam: Boolean) {
    Text(status.caption(loading, failed, count, exam), fontSize = CdsType.caption, color = InkGray)
}
