package com.schedule.rachelding.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import kotlinx.coroutines.launch
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.schedule.rachelding.MainActivity
import com.schedule.rachelding.R
import com.schedule.rachelding.data.local.CourseNoteStore
import com.schedule.rachelding.data.model.CourseNote

/**
 * 课程笔记的提醒闹钟。
 *
 * 不用 WorkManager：它的最小周期是 15 分钟，而笔记提醒是「今晚 20:00」这种分钟级时刻，
 * 只能靠 AlarmManager 精确闹钟。每次笔记增删改都整批重排，只留最近一条未来提醒，
 * 到点后由 [NoteReminderReceiver] 发通知并把下一条排上。
 */
object NoteReminders {

    const val CHANNEL_ID = "note_reminders"
    const val ACTION_OPEN_NOTES = "com.schedule.rachelding.OPEN_COURSE_NOTES"
    const val EXTRA_COURSE = "com.schedule.rachelding.EXTRA_NOTE_COURSE"

    private const val RC_ALARM = 7301
    private const val NOTIFY_ID = 7302
    private const val RC_NOTIFY = 7303

    /** 取消旧闹钟，按「未完成 + 未到点」的最近一条重排。 */
    @Synchronized
    fun reschedule(context: Context, notes: List<CourseNote>? = null) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val list = notes ?: runCatching { CourseNoteStore(app).readStrict() }.getOrNull() ?: return
        val pi = alarmIntent(app)
        am.cancel(pi)
        val now = System.currentTimeMillis()
        val next = list
            .filter { !it.done && it.remindAt != null && it.remindAt > now }
            .minByOrNull { it.remindAt ?: Long.MAX_VALUE } ?: return
        val target = next.remindAt ?: return
        runCatching {
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pi)
            }
        }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(alarmIntent(app))
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "课程笔记提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "作业、考点与课堂笔记自己设定的提醒时间"
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** 到点发通知：单条给足正文，多条合并成一句。 */
    internal fun dueAt(notes: List<CourseNote>, now: Long, sent: Set<String>) = notes.filter {
        val at = it.remindAt
        !it.done && at != null && at <= now && "${it.id}|$at" !in sent
    }

    @Synchronized
    fun tick(app: Context) {
        val notes = CourseNoteStore(app).readStrict()
        val prefs = app.getSharedPreferences("note_deliveries", Context.MODE_PRIVATE)
        val keys = notes.map { "${it.id}|${it.remindAt}" }.toSet()
        val sent = prefs.getStringSet("sent", emptySet()).orEmpty().intersect(keys)
        val due = dueAt(notes, System.currentTimeMillis(), sent)
        if (notifyDue(app, due)) {
            prefs.edit().putStringSet("sent", sent + due.map { "${it.id}|${it.remindAt}" }).apply()
        }
        reschedule(app, notes)
    }

    fun notifyDue(context: Context, due: List<CourseNote>): Boolean {
        if (due.isEmpty() || !canNotify(context)) return false
        ensureChannel(context)
        val first = due.first()
        val title = if (due.size == 1) {
            "${first.course} · ${first.kind.label}提醒"
        } else {
            "${due.size} 条课程提醒"
        }
        val text = first.content.ifBlank { first.kind.label }.replace('\n', ' ')
        val bigText = due.take(3).joinToString("\n") { note ->
            "· ${note.course}：${note.content.ifBlank { note.kind.label }.replace('\n', ' ')}"
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_NOTES
            putExtra(EXTRA_COURSE, first.course)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            RC_NOTIFY,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        return runCatching { NotificationManagerCompat.from(context).notify(NOTIFY_ID, notification) }.isSuccess
    }

    private fun alarmIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_ALARM,
            Intent(context, NoteReminderReceiver::class.java)
                .setAction(NoteReminderReceiver.ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

/** 闹钟到点：先发现在该提醒的笔记，再把下一条排上。 */
class NoteReminderReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TICK = "com.schedule.rachelding.NOTE_REMINDER_TICK"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                if (intent.action == ACTION_TICK) NoteReminders.tick(app) else NoteReminders.reschedule(app)
            } catch (e: Exception) {
                android.util.Log.w("NoteReminder", "笔记提醒重排失败", e)
            } finally { pending.finish() }
        }
    }
}
