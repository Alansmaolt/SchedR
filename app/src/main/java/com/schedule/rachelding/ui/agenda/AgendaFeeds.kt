package com.schedule.rachelding.ui.agenda

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.schedule.rachelding.data.ScoreCache
import com.schedule.rachelding.data.UrpRepository
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.PowerHistoryStore
import com.schedule.rachelding.data.local.PowerPoint
import com.schedule.rachelding.data.local.PowerStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

internal data class PowerCardData(
    val light: Double? = null, val air: Double? = null, val airBound: Boolean = false,
    val points: List<PowerPoint> = emptyList(), val airPoints: List<PowerPoint> = emptyList(),
)

internal data class ExpressCardData(
    val count: Int = -1,
    val at: Long = 0L,
    val partial: Boolean = false,
    val fromPage: Boolean = false,
    /** 待取件预览列表：Pair(驿站简称, 取件码)，最多 3 条供首页一键复制 */
    val previews: List<Pair<String, String>> = emptyList(),
)

@Composable internal fun rememberExpressCard(enabled: Boolean): ExpressCardData {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var data by remember { mutableStateOf(ExpressCardData()) }
    LaunchedEffect(enabled, context, lifecycle) {
        if (!enabled) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val prefs = withContext(Dispatchers.IO) {
                context.getSharedPreferences("agg_express_notify", Context.MODE_PRIVATE).also { it.getLong("pending_at", 0L) }
            }
            fun read() {
                val rawPreviews = prefs.getString("pending_preview_codes", "").orEmpty()
                val previews = rawPreviews.lineSequence()
                    .filter { it.isNotBlank() }
                    .mapNotNull { line ->
                        val parts = line.split("|", limit = 2)
                        if (parts.size == 2 && parts[1].isNotBlank()) parts[0] to parts[1] else null
                    }
                    .take(3)
                    .toList()
                data = ExpressCardData(
                    count = prefs.getInt("pending_count", -1),
                    at = prefs.getLong("pending_at", 0L),
                    partial = prefs.getBoolean("pending_partial", false),
                    fromPage = prefs.getBoolean("pending_from_page", false),
                    previews = previews,
                )
            }
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key.startsWith("pending_")) read()
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            try { read(); awaitCancellation() } finally { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
    }
    return data
}

@Composable internal fun rememberPowerCard(enabled: Boolean): PowerCardData {
    val context = LocalContext.current.applicationContext
    var value by remember { mutableStateOf(PowerCardData()) }
    if (enabled) {
        val revision by PowerStore.changes.collectAsStateWithLifecycle()
        LaunchedEffect(context, revision) {
            value = withContext(Dispatchers.IO) {
                val config = PowerStore.load(context)
                PowerCardData(config.battery.replace(",", "").trim().toDoubleOrNull(),
                    config.airMoney.replace(",", "").trim().toDoubleOrNull(), config.airBound,
                    PowerHistoryStore(context, PowerHistoryStore.LIGHT, config).load(),
                    PowerHistoryStore(context, PowerHistoryStore.AIR, config).load())
            }
        }
    }
    return value
}

internal data class StudyCards(
    val grades: List<UrpRepository.ScoreItem> = emptyList(),
    val exams: List<UrpRepository.ExamItem> = emptyList(),
)

@Composable internal fun rememberStudyCards(settings: AppSettings, hidden: Set<String>): StudyCards {
    val context = LocalContext.current.applicationContext
    val grades = TodayModule.GRADES !in hidden
    val exams = TodayModule.EXAMS !in hidden
    var value by remember(settings.account, settings.baseUrl) { mutableStateOf(StudyCards()) }
    if (settings.account.isNotBlank() && (grades || exams)) {
        val revision by ScoreCache.revisions.collectAsStateWithLifecycle()
        LaunchedEffect(settings.account, settings.baseUrl, revision, grades, exams) {
            value = withContext(Dispatchers.IO) {
                val cache = ScoreCache(context).forAccount(settings.baseUrl, settings.account)
                StudyCards(if (grades) cache.loadScores().first else emptyList(),
                    if (exams) cache.loadExams().first else emptyList())
            }
        }
    }
    return value
}
