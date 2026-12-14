package com.schedule.rachelding.data.backup

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object BackupPolicy {
    const val KEEP = 3
    private val archiveName = Regex("""(?:auto|backup)-\d{8}-\d{6}(?:-\d+)?\.zip""")
    private val transientFiles = setOf(
        "server_info_cache.json", "score_poll_log.txt", "wzzy_poll_log.txt", "work_diag.log",
        "seat_salt.txt", "seat_select.html", "seat_sign.txt", "seat_submit_req.txt",
        "seat_last_submit.json", "urp/ocr_token.json",
    )

    fun skip(path: String): Boolean =
        path.startsWith("work_cache/") || path == "sp/work_cache_index.xml" ||
            (path.startsWith("study_notes/") && path.endsWith(".part")) ||
            path in transientFiles || path.startsWith("chaquopy/") || path.startsWith("seat_debug/") ||
            (path.startsWith("free_classroom_cache_") && path.endsWith(".json")) ||
            (path.startsWith("wzzy/session") && path.endsWith(".json")) ||
            ((path.startsWith("urp/") || path.startsWith("wzzy/")) && path.endsWith(".lwp"))

    // 只清理由应用创建、已能读出清单的本地备份，排序与列表一致。
    fun prune(newestFirst: List<File>, justWritten: File? = null) {
        val valid = newestFirst.filter { archiveName.matches(it.name) }
        val ordered = if (justWritten != null && justWritten in valid)
            listOf(justWritten) + (valid - justWritten) else valid
        ordered.drop(KEEP).forEach { it.delete() }
    }

    // 写完并关闭 ZIP 后才在同一目录改名。写入异常不会覆盖旧包。
    fun publish(dir: File, auto: Boolean, now: Long, write: (File) -> Unit): File {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
        val prefix = (if (auto) "auto-" else "backup-") + stamp
        val tmp = File.createTempFile("snapshot-", ".part", dir)
        try {
            write(tmp)
            var out = File(dir, "$prefix.zip")
            var suffix = 0
            while (out.exists()) {
                suffix++
                out = File(dir, "$prefix-$suffix.zip")
            }
            check(tmp.renameTo(out)) { "无法保存备份文件" }
            return out
        } finally {
            tmp.delete()
        }
    }
}
