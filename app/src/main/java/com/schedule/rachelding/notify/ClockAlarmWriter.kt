package com.schedule.rachelding.notify

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * 把上课闹钟写进系统「时钟」App（2.1.148 的旧行为），作为可选的「闹钟方式」。
 *
 * 只在设置里选了「系统时钟」时才会被调用；默认「应用通知」不碰这里。
 *
 * 实现来自 2.1.148 的 ClassAlarm：
 *   ① root 执行 `am start -a com.hihonor.deskclock.android.intent.action.SET_ALARM …`
 *      让时钟 App 自己建闹钟（界面、铃声、Next alarm 全部由它补全）；
 *   ② 建完用 content update 修 closeonce=0 / isautodelete=1 / alarmtime=目标时间；
 *   ③ root 不可用时退回 ContentProvider 直插，再不行退回 AlarmManager。
 *
 * 清理靠 `class_alarm_state` 里的 `owned_labels` 登记表认出本 App 建过的自动闹钟，
 * 旧版统一标签「上课提醒」永远算本 App 的；手动闹钟固定标签「手动闹钟」。
 */
object ClockAlarmWriter {

    private const val PREFS = "class_alarm_state"
    private const val OWNED_KEY = "owned_labels"
    private const val LEGACY_LABEL = "上课提醒"
    private const val MANUAL_LABEL = "手动闹钟"

    /** 已写入过的目标（日期|时分|标签）签名：相同就不再走 root 重建，避免每次重排都删了重设 */
    private const val SIGS_KEY = "clock_written_sigs"
    /** 上次确认「时钟里确实存在」的时间：这段时间内不再用 su 回查 */
    private const val VERIFIED_KEY = "clock_verified_at"
    private const val VERIFY_FRESH_MS = 10 * 60_000L

    /** 一次写入的结果：ok + 给设置页看的说明。 */
    data class WriteResult(val ok: Boolean, val note: String = "")

    /** 探 root：`su -c id -u` 返回 "0" 才算授权（KernelSU 未授权会返回非 0 / 空）。 */
    fun hasRoot(): Boolean = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id -u"))
        val done = p.waitFor(5, TimeUnit.SECONDS)
        if (!done) {
            p.destroy()
            return@runCatching false
        }
        val out = p.inputStream.bufferedReader().readText().trim()
        val err = runCatching { p.errorStream.bufferedReader().readText() }.getOrDefault("")
        out == "0" && !err.contains("Permission denied", ignoreCase = true)
    }.getOrDefault(false)

    /** 写入一条自动闹钟；目标时间/课程没变且在时钟里还在，就跳过，不重复删建。 */
    fun writeAuto(context: Context, at: LocalDateTime, label: String): WriteResult {
        val app = context.applicationContext
        val safe = label.ifBlank { LEGACY_LABEL }
        rememberOwnedLabel(app, safe)
        val sig = autoSig(at, safe)
        if (stillInClock(app, sig, at.hour, at.minute, safe)) {
            return WriteResult(true, noteOf(at))
        }
        purgeAuto(app)
        val res = createClockAlarm(app, at, safe, manual = false)
        if (res.ok) markWritten(app, autoSig(at, safe))
        return res
    }

    /** 写入一条手动闹钟（独立标签，不参与自动闹钟的清理）；已写过且还在就跳过。 */
    fun writeManual(context: Context, at: LocalDateTime): Boolean {
        val app = context.applicationContext
        val sig = manualSig(at)
        if (stillInClock(app, sig, at.hour, at.minute, MANUAL_LABEL)) return true
        val ok = createClockAlarm(app, at, MANUAL_LABEL, manual = true).ok
        if (ok) markWritten(app, sig)
        return ok
    }

    private fun noteOf(at: LocalDateTime) =
        "已写入系统时钟 ${at.monthValue}/${at.dayOfMonth} %02d:%02d".format(at.hour, at.minute)

    private fun autoSig(at: LocalDateTime, label: String) =
        "auto|${at.toLocalDate()}|${at.hour}:${at.minute}|$label"

    private fun manualSig(at: LocalDateTime) =
        "manual|${at.toLocalDate()}|${at.hour}:${at.minute}"

    /**
     * 这个签名是否已经写过、并且现在确实还在系统时钟里。
     *
     * - 签名不在记录里 → false（没写过）
     * - 签名在、且 10 分钟内刚确认过存在 → true（不发 su）
     * - 签名在、确认已过期 → 用一次 content query 回查时钟；还在就刷新确认时间并返回 true，
     *   不在了（被用户删了/响过自删了）→ false，需要重建
     */
    private fun stillInClock(context: Context, sig: String, hour: Int, minute: Int, message: String): Boolean {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sigs = sp.getStringSet(SIGS_KEY, null) ?: return false
        if (sig !in sigs) return false
        val verifiedAt = sp.getLong(VERIFIED_KEY, 0L)
        if (System.currentTimeMillis() - verifiedAt in 0 until VERIFY_FRESH_MS) return true
        val exists = readClockRows(context).any {
            it.hour == hour && it.minutes == minute && it.message == message
        }
        if (!exists) {
            sp.edit().putStringSet(SIGS_KEY, sigs - sig).remove(VERIFIED_KEY).apply()
            return false
        }
        sp.edit().putLong(VERIFIED_KEY, System.currentTimeMillis()).apply()
        return true
    }

    private fun markWritten(context: Context, sig: String) {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // 只保留最近 40 个签名：自动闹钟旧日期的不再参与比对，避免无限增长
        val cur = (sp.getStringSet(SIGS_KEY, null).orEmpty() + sig).toList().takeLast(40).toSet()
        sp.edit().putStringSet(SIGS_KEY, cur)
            .putLong(VERIFIED_KEY, System.currentTimeMillis())
            .apply()
    }

    /** 删掉本 App 写的自动闹钟（手动的不动）。 */
    fun purgeAuto(context: Context) {
        val app = context.applicationContext
        val ids = ownClockRows(app).map { it.id }
        if (ids.isNotEmpty()) deleteClockRows(app, ids)
    }

    /** 按钟点删掉一条手动闹钟。 */
    fun removeManualAt(context: Context, at: LocalDateTime): Boolean {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(SIGS_KEY, app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(SIGS_KEY, null).orEmpty() - manualSig(at)).apply()
        val ids = readClockRows(app)
            .filter { it.message == MANUAL_LABEL && it.hour == at.hour && it.minutes == at.minute }
            .map { it.id }
        if (ids.isEmpty()) return false
        deleteClockRows(app, ids)
        return true
    }

    /** 切回「应用通知」时清场：本 App 写的自动闹钟 + 全部手动闹钟。 */
    fun clearAll(context: Context) {
        val app = context.applicationContext
        purgeAuto(app)
        val manualIds = readClockRows(app).filter { it.message == MANUAL_LABEL }.map { it.id }
        if (manualIds.isNotEmpty()) deleteClockRows(app, manualIds)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(OWNED_KEY).remove("last_signature")
            .remove(SIGS_KEY).remove(VERIFIED_KEY).apply()
    }

    // ── 写入 ────────────────────────────────────────────────────────────────

    private fun createClockAlarm(
        context: Context,
        at: LocalDateTime,
        label: String,
        manual: Boolean,
    ): WriteResult {
        // ① 首选：root 执行 am，让时钟 App 自己建闹钟
        val rootRes = insertViaRootAm(context, at, label)
        if (rootRes.ok) return rootRes

        // ② 兜底：直接插 provider（荣耀上通常 SecurityException，其他 ROM 可能成功）
        if (insertViaProvider(context, at, label)) {
            return WriteResult(true, "root 不可用，已直接写入时钟数据库（界面可能显示为仅一次）")
        }

        // ③ 最后：AlarmManager（时钟列表里看不到，到点走本 App 通知）
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        if (am != null) {
            val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val ok = runCatching {
                val pi = fireIntent(context, at, label, manual)
                if (canScheduleExact(am)) {
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(millis, openAppIntent(context)), pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
                }
                true
            }.getOrDefault(false)
            if (ok) return WriteResult(true, "root 不可用，已改用系统级唤醒（时钟列表里看不到）")
        }
        return WriteResult(false, rootRes.note.ifBlank { "写入系统时钟失败" })
    }

    private fun fireIntent(context: Context, at: LocalDateTime, label: String, manual: Boolean): PendingIntent {
        val intent = Intent(context, ClassAlarmReceiver::class.java)
            .setAction(ClassAlarm.ACTION_FIRE)
            .putExtra("title", label)
            .putExtra("scheduled_at", at.toString())
        if (manual) intent.data = Uri.parse(ClassAlarm.manualKey(at))
        return PendingIntent.getBroadcast(
            context, ClassAlarm.REQ_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, ClassAlarm.REQ_CODE,
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(context, com.schedule.rachelding.MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun canScheduleExact(am: AlarmManager): Boolean =
        if (Build.VERSION.SDK_INT >= 31) am.canScheduleExactAlarms() else true

    @SuppressLint("MissingPermission")
    private fun insertViaRootAm(context: Context, at: LocalDateTime, label: String): WriteResult {
        val safeLabel = label.replace("'", "").replace("$", "").replace("`", "")
        val cmd = buildString {
            append("am start -a com.hihonor.deskclock.android.intent.action.SET_ALARM")
            append(" --ei android.intent.extra.alarm.HOUR ${at.hour}")
            append(" --ei android.intent.extra.alarm.MINUTES ${at.minute}")
            append(" --es android.intent.extra.alarm.MESSAGE '$safeLabel'")
            append(" --ez android.intent.extra.alarm.SKIP_UI true")
        }
        return runCatching {
            // 先探 root：KernelSU 对未授权 App 会静默成功，必须看 id -u 的返回值
            if (!hasRoot()) {
                return@runCatching WriteResult(
                    false,
                    "root 未授权给本应用。请在 KernelSU / Magisk 管理器里给 SchedR 开启 root 权限后重试。",
                )
            }
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            val finished = proc.waitFor(8, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroy()
                return@runCatching WriteResult(false, "su am 超时")
            }
            val exit = proc.exitValue()
            val out = runCatching { proc.inputStream.bufferedReader().readText() }.getOrDefault("")
            val err = runCatching { proc.errorStream.bufferedReader().readText() }.getOrDefault("")
            if (exit != 0) {
                return@runCatching WriteResult(false, "su am exit=$exit ${err.take(80)}")
            }
            // 时钟 App 收到 SET_ALARM 后异步写 provider，等它落库
            Thread.sleep(1200)
            // am 建出来的记录 closeonce=1、没有目标日期，这里修成普通的一次性闹钟
            fixFields(context, at, safeLabel)
            WriteResult(true, "已写入系统时钟 ${at.monthValue}/${at.dayOfMonth} %02d:%02d".format(at.hour, at.minute))
        }.getOrElse { e ->
            WriteResult(false, "su 不可用：${e.javaClass.simpleName}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun insertViaProvider(context: Context, at: LocalDateTime, label: String): Boolean {
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val values = ContentValues().apply {
            put("hour", at.hour)
            put("minutes", at.minute)
            put("enabled", 1)
            put("vibrate", 1)
            put("message", label)
            put("daysofweek", 0)
            put("alarmtime", millis)
            put("deleteafteruse", 1)
            put("alert", "content://settings/system/alarm_alert")
        }
        val uris = listOf(
            "content://com.android.deskclock/alarm",
            "content://com.hihonor.deskclock/alarm",
            "content://com.huawei.deskclock/alarm",
            "content://com.android.deskclock/alarms",
        )
        for (u in uris) {
            val r = runCatching { context.contentResolver.insert(Uri.parse(u), values) }
            if (r.isSuccess && r.getOrNull() != null) return true
        }
        return false
    }

    // ── 修正 / 查询 / 删除（root + content 命令） ────────────────────────────

    /** 把 am 建出来的记录修成正常闹钟：closeonce=0、isautodelete=1、alarmtime=目标时间。 */
    private fun fixFields(context: Context, at: LocalDateTime, safeLabel: String) {
        val idCmd = "content query --uri content://com.android.deskclock/alarm " +
            "--where 'hour=${at.hour} AND minutes=${at.minute} AND message=\"$safeLabel\"'"
        val id = (1..3).firstNotNullOfOrNull { attempt ->
            runCatching {
                val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", idCmd))
                proc.waitFor(6, TimeUnit.SECONDS)
                val out = proc.inputStream.bufferedReader().readText()
                Regex("""_id=(\d+)""").find(out)?.groupValues?.get(1)
            }.getOrNull().also { if (it == null && attempt < 3) Thread.sleep(500) }
        } ?: return
        val targetMs = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val updCmd = "content update --uri content://com.android.deskclock/alarm/$id " +
            "--bind closeonce:i:0 --bind isautodelete:i:1 --bind alarmtime:l:$targetMs"
        runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", updCmd))
            proc.waitFor(6, TimeUnit.SECONDS)
            proc.inputStream.bufferedReader().readText()
        }
    }

    private data class ClockRow(
        val id: Long,
        val hour: Int,
        val minutes: Int,
        val alarmtime: Long,
        val message: String,
    )

    private fun ownedLabels(context: Context): Set<String> {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = sp.getStringSet(OWNED_KEY, null)?.toSet() ?: emptySet()
        return saved + LEGACY_LABEL
    }

    private fun rememberOwnedLabel(context: Context, message: String) {
        if (message.isBlank() || message == MANUAL_LABEL) return
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cur = sp.getStringSet(OWNED_KEY, null)?.toMutableSet() ?: mutableSetOf()
        if (cur.add(message)) sp.edit().putStringSet(OWNED_KEY, cur).apply()
    }

    private fun ownClockRows(context: Context): List<ClockRow> {
        val owned = ownedLabels(context)
        return readClockRows(context).filter { it.message in owned }
    }

    /** 读时钟全表，一次 su；message 里可能有中文/空格，全部按 key=value 本地抠。 */
    private fun readClockRows(context: Context): List<ClockRow> = runCatching {
        val script = File(context.cacheDir, "alarm_all.sh")
        script.writeText("content query --uri content://com.android.deskclock/alarm\n")
        script.setExecutable(true, false)
        val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "sh " + script.absolutePath))
        proc.waitFor(8, TimeUnit.SECONDS)
        val out = proc.inputStream.bufferedReader().readText()
        out.lineSequence().mapNotNull { parseClockRow(it) }.toList()
    }.getOrDefault(emptyList())

    private fun parseClockRow(line: String): ClockRow? {
        val t = line.trim()
        if (!t.startsWith("Row:")) return null
        val id = Regex("""(?:^|\s)_id=(\d+)""").find(t)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val hour = Regex("""(?:^|[,\s])hour=(\d+)""").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val minutes = Regex("""(?:^|[,\s])minutes=(\d+)""").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val at = Regex("""\balarmtime=(-?\d+)""").find(t)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val message = Regex("""\bmessage=(.*?)(?=,\s*[A-Za-z_]+=|$)""")
            .find(t)?.groupValues?.get(1)?.trim().orEmpty()
        return ClockRow(id, hour, minutes, at, message)
    }

    private fun deleteClockRows(context: Context, ids: Collection<Long>): Int {
        if (ids.isEmpty()) return 0
        return runCatching {
            val script = File(context.cacheDir, "alarm_del_ids.sh")
            val sb = StringBuilder()
            ids.forEach {
                sb.append("content delete --uri content://com.android.deskclock/alarm --where '_id=")
                    .append(it).append("'\n")
            }
            script.writeText(sb.toString())
            script.setExecutable(true, false)
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "sh " + script.absolutePath))
            proc.waitFor(10, TimeUnit.SECONDS)
            proc.inputStream.bufferedReader().readText()
            ids.size
        }.getOrDefault(0)
    }

    /** 给列表/调试用：把毫秒转成本地时间（保留给将来展示系统时钟里实际存在的条目）。 */
    internal fun toLocal(ms: Long): LocalDateTime =
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()
}
