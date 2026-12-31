package com.schedule.rachelding.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Only scheduling inputs belong here. Writing back an alarm status must not start another pass. */
internal fun AppSettings.scheduleInputs() = listOf(
    baseUrl, account, courseScope, lastXnm, lastTerm, lastSyncAt, termStartXnm, termStartTerm,
    termStartEpochDay, termWeeks, periodTimesJson, periodPreset, hiddenCourses, customCourses,
    schoolExams, manualExams, autoAlarmEnabled, alarmFirstTime, alarmSecondTime, alarmMode,
    classReminderEnabled, classReminderBefore, classReminderOnStart, classReminderOnEnd,
    classReminderAdvanceMinutes,
)

internal class ScheduleUpdates(private val app: Context, private val store: SettingsStore) {
    private val pending = Channel<Unit>(Channel.CONFLATED)

    fun start(scope: CoroutineScope) {
        scope.launch {
            store.flow.map { it.scheduleInputs() }.distinctUntilChanged().collect { request() }
        }
        scope.launch {
            store.flow.map { it.nameOverrides to it.fontStyle }.distinctUntilChanged()
                .collect { WidgetUpdater.requestUpdateAll(app) }
        }
        scope.launch {
            for (signal in pending) {
                delay(120)
                pending.tryReceive()
                runCatching { ClassAlarm.reschedule(app, store) }
                    .onFailure { AlarmRepairWorker.enqueue(app) }
                runCatching { ClassLiveScheduler.syncNow(app) }
                WidgetUpdater.requestUpdateAll(app)
            }
        }
    }

    /** Adjustment records live outside DataStore. Call after a successful file transaction. */
    fun request() { pending.trySend(Unit) }
}

class AlarmRepairWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ok = runCatching {
            ClassAlarm.reschedule(applicationContext, SettingsStore(applicationContext), retry = false)
        }.getOrDefault(false)
        return when {
            ok -> Result.success()
            runAttemptCount < 2 -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        fun enqueue(context: Context) {
            runCatching {
                val work = OneTimeWorkRequestBuilder<AlarmRepairWorker>()
                    .setInitialDelay(30, TimeUnit.SECONDS).build()
                WorkManager.getInstance(context).enqueueUniqueWork("schedr_alarm_repair", ExistingWorkPolicy.KEEP, work)
            }
        }
    }
}
