package com.schedule.rachelding.data.backup

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object BackupPolicy {
    const val KEEP = 3
    private val archiveName = Regex("""(?:auto|backup)-\d{8}-\d{6}(?:-\d+)?\.zip""")
    private val transientFiles = setOf(
        "sp/class_alarm_state.xml", "sp/agg_express_notify.xml",
        "server_info_cache.json", "score_poll_log.txt", "wzzy_poll_log.txt", "work_diag.log",
        "seat_salt.txt", "seat_select.html", "seat_sign.txt", "seat_submit_req.txt",
        "seat_last_submit.json", "urp/ocr_token.json",
    )

    private val termFile = Regex("schedule_terms/(?:[0-9a-f]{32}_)?[0-9]{4}_[123][.]json")
    private val adjustment = Regex("course_adjustments_[0-9a-f]{32}_[0-9]{4}_[123][.]json")
    private val photo = Regex("(?:notes|study_notes)/[^/.]+[.](?:jpg|jpeg|webp|png|gif|heic)", RegexOption.IGNORE_CASE)
    private val preference = Regex("sp/[^/]+[.]xml")
    private val stored = Regex("datastore/[^/]+[.]preferences_pb")

    fun dataOnly(path: String): Boolean = path in setOf(
        "schedule_cache.json", "course_notes.json", "study_notes.json", "course_adjustments.json",
        "course_changes.json", "kaoyan_plan.json",
    ) || adjustment.matches(path) || termFile.matches(path) || photo.matches(path)

    fun include(path: String, accounts: Boolean): Boolean {
        if (skip(path)) return false
        if (dataOnly(path)) return true
        if (!accounts) return false
        return preference.matches(path) || stored.matches(path) ||
            path in setOf("icon_style.json", "bottom_bar_config.json", "quick_apps.json", "quick_panel_apps.json", "backdrop_custom.img", "school_badge.png",
                "power.json", "priv_card_login.json", "priv_card_avatar.jpg", "kaoyan_profile.json",
                "friends.json", "friend_code.txt", "pick_overrides.json", "seat_room_order.txt", "study_accounts.json",
                "study_lock.json", "ujing_washer_favs.json",
                "wzzy_change_read.json", "wzzy_lesson_changes.json", "wzzy_keepalive.json") ||
            path.matches(Regex("(?:power_history_[a-zA-Z0-9_-]+[.]json|free_classroom_order_[0-9]+[.]txt)"))
    }

    fun skip(path: String): Boolean =
        path.endsWith(".log.1") || path.endsWith(".bak") || path.endsWith("_debug.json") ||
            path.startsWith("hb_campus_") || path.endsWith("_last.html") ||
            path == "backup_meta.json" || path.endsWith(".tmp") || path.endsWith(".log") || path.endsWith(".part") ||
            path.substringAfterLast('/').endsWith("_dump.json") || path.startsWith("work_cache/") || path == "sp/work_cache_index.xml" ||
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
