package com.schedule.rachelding.widget

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Widget 天气：与课程信息解耦的辅助模块（icon + 23°），15 分钟缓存；
 * 拉取失败静默隐藏，绝不阻塞主渲染。
 */
object WidgetWeather {

    data class Info(
        /** Open-Meteo weather_code（渲染器据此选点阵图标） */
        val code: Int,
        val temp: Int,
        val tempMin: Int? = null,
        val tempMax: Int? = null,
        /** 未来 2 小时每 15 分钟降水量（mm），最多 8 格 */
        val rain15m: List<Float> = emptyList(),
    )

    private const val PREFS = "widget_weather_cache"
    private const val KEY_JSON = "json"
    private const val KEY_TS = "ts"
    private const val FRESH_MS = 15 * 60 * 1000L
    private const val RETRY_COOLDOWN_MS = 2 * 60 * 1000L

    @Volatile private var memInfo: Info? = null
    @Volatile private var memLoaded = false
    @Volatile private var memTs = 0L
    @Volatile private var lastFailTs = 0L
    private val refreshLock = Mutex()
    private val revision = java.util.concurrent.atomic.AtomicLong()

    fun cached(context: Context): Info? {
        if (memLoaded) return memInfo
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        memTs = sp.getLong(KEY_TS, 0L)
        val raw = sp.getString(KEY_JSON, null)
        memInfo = raw?.let { runCatching { fromJson(JSONObject(it)) }.getOrNull() }
        memLoaded = true
        return memInfo
    }

    fun isFresh(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val ts = if (memLoaded) memTs else {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_TS, 0L).also { memTs = it }
        }
        val elapsed = nowMs - ts
        return ts > 0L && elapsed in 0L until FRESH_MS
    }

    /** 清掉缓存（改天气位置 / 换学校后调用，否则旧城市天气还会显示 15 分钟） */
    @Synchronized fun invalidate(context: Context) {
        revision.incrementAndGet()
        memLoaded = false
        memInfo = null
        memTs = 0L
        lastFailTs = 0L
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY_JSON).remove(KEY_TS).apply()
        }
    }

    private fun store(context: Context, info: Info) {
        val now = System.currentTimeMillis()
        memInfo = info
        memTs = now
        memLoaded = true
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_JSON, toJson(info).toString())
                .putLong(KEY_TS, now)
                .apply()
        }
    }

    /** 协程版后台拉取（带并发去重与失败冷却），供 Compose 与 WidgetUpdater 共用 */
    suspend fun refresh(context: Context, force: Boolean = false): Info? = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        refreshLock.withLock {
            val now = System.currentTimeMillis()
            if ((!force || memTs >= started) && isFresh(context, now)) return@withLock cached(context)
            if (!force && lastFailTs > 0L && now - lastFailTs in 0L until RETRY_COOLDOWN_MS) return@withLock null
            val generation = revision.get()
            val fresh = try { fetch(context.applicationContext, force) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
            synchronized(this@WidgetWeather) {
                if (revision.get() != generation) return@synchronized null
                if (fresh != null) {
                    store(context.applicationContext, fresh)
                    lastFailTs = 0L
                } else lastFailTs = System.currentTimeMillis()
                fresh
            }
        }
    }

    private fun toJson(i: Info) = JSONObject()
        .put("c", i.code)
        .put("t", i.temp)
        .apply {
            if (i.tempMin != null) put("tmin", i.tempMin)
            if (i.tempMax != null) put("tmax", i.tempMax)
            if (i.rain15m.isNotEmpty()) {
                put("r15", org.json.JSONArray(i.rain15m.map { it.toDouble() }))
            }
        }

    private fun fromJson(o: JSONObject): Info {
        val arr = o.optJSONArray("r15")
        val rain = buildList {
            if (arr != null) {
                for (idx in 0 until arr.length()) {
                    add(arr.optDouble(idx, 0.0).toFloat())
                }
            }
        }
        return Info(
            code = o.optInt("c", 3),
            temp = o.optInt("t", 0),
            tempMin = if (o.has("tmin")) o.optInt("tmin") else null,
            tempMax = if (o.has("tmax")) o.optInt("tmax") else null,
            rain15m = rain,
        )
    }

    private suspend fun fetch(context: Context, force: Boolean): Info? {
        val settings = com.schedule.rachelding.notify.SettingsStoreHolder.load(context) ?: return null
        val weather = com.schedule.rachelding.data.WeatherRepository.fetch(
            context, settings, needName = false, force = force,
        ) ?: return null
        return Info(weather.code, weather.temperature.roundToInt(), weather.tempMin, weather.tempMax, weather.rain15m)
    }
}
