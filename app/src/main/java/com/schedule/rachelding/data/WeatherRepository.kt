package com.schedule.rachelding.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.schedule.rachelding.data.local.AppSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 天气数据仓库：
 * - 定位优先使用设备当前位置，未授权或无位置时回落到设置里的手动城市坐标。
 * - 数据源优先接入 **彩云天气 v2.6**（支持自定义 Token；留空时尝试官方公开测试 Token），
 *   返回实况、2 小时分钟级降水、24 小时逐时预报、7 天逐日预报、空气质量、生活指数与预警。
 * - 彩云不可用或超额时自动无缝降级到 **Open-Meteo** 完整逐时/逐日接口，保证详情页始终可用。
 */
object WeatherRepository {

    private const val CAIYUN_DEMO_TOKEN = "TAkhjf8d1nlSlspN"

    private val caiyunClient = OkHttpClient.Builder()
        .callTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private val fallbackClient = OkHttpClient.Builder()
        .callTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    data class HourlyPoint(
        val hourLabel: String,
        val temp: Double,
        val code: Int,
        val desc: String,
        val rainProb: Int = 0,
        val windSpeedKmh: Double? = null,
        val isNow: Boolean = false,
    )

    data class DailyPoint(
        val date: String,
        val dayLabel: String,
        val code: Int,
        val desc: String,
        val tempMin: Int,
        val tempMax: Int,
        val rainProb: Int = 0,
        val sunrise: String = "",
        val sunset: String = "",
        val windSpeedKmh: Double? = null,
        val humidity: Int? = null,
    )

    data class LifeTip(
        val title: String,
        val level: String,
        val detail: String,
    )

    data class WeatherAlert(
        val title: String,
        val level: String,
        val description: String,
        val source: String = "",
    )

    data class WeatherNow(
        val emoji: String,
        val line: String,
        val placeName: String = "",
        val temperature: Double = 0.0,
        /** WMO 兼容天气码：首页天气卡与小组件图标按它选 */
        val code: Int = 0,
        /** 当日最低 / 最高气温（℃），取不到时为 null */
        val tempMin: Int? = null,
        val tempMax: Int? = null,
        /** 未来 2 小时每 15 分钟降水量（mm/h 或 mm），最多 8 格 */
        val rain15m: List<Float> = emptyList(),
        // ---- 详情页扩展字段 ----
        val source: String = "",
        val desc: String = "",
        val keypoint: String = "",
        val hourlyDesc: String = "",
        val apparentTemp: Double? = null,
        val humidity: Int? = null,
        val windSpeedKmh: Double? = null,
        val windDirDeg: Double? = null,
        val pressureHpa: Int? = null,
        val visibilityKm: Double? = null,
        val uvIndex: Double? = null,
        val uvDesc: String = "",
        val aqiChn: Int? = null,
        val aqiDesc: String = "",
        val pm25: Double? = null,
        val sunrise: String = "",
        val sunset: String = "",
        val hourly: List<HourlyPoint> = emptyList(),
        val daily: List<DailyPoint> = emptyList(),
        val lifeTips: List<LifeTip> = emptyList(),
        val alerts: List<WeatherAlert> = emptyList(),
        val updatedAt: Long = 0L,
    )

    private val forecastLock = Mutex()
    private data class Forecast(
        val lat: Double,
        val lon: Double,
        val tokenHash: Int,
        val at: Long,
        val value: WeatherNow,
    )
    @Volatile private var cached: Forecast? = null
    private var lastLocation: Pair<Long, Location?>? = null

    fun invalidate() {
        cached = null
    }

    /** 立即读取内存缓存（用于打开详情页零延迟首帧渲染） */
    fun peekCached(): WeatherNow? = cached?.value

    /** 同一地点共享一份 15 分钟预报。桌面小组件只需要坐标，不需要反查地名。 */
    suspend fun fetch(
        context: Context,
        settings: AppSettings,
        allowLocation: Boolean = true,
        needName: Boolean = true,
        force: Boolean = false,
    ): WeatherNow? = withContext(Dispatchers.IO) {
        val started = android.os.SystemClock.elapsedRealtime()
        forecastLock.withLock {
            val now = android.os.SystemClock.elapsedRealtime()
            val loc = if (allowLocation && hasLocationPermission(context)) {
                val previous = lastLocation
                if (!force && previous != null && now - previous.first in 0L until 60_000L) previous.second
                else lastKnownLocation(context).also { lastLocation = now to it }
            } else null
            val lat = loc?.latitude ?: settings.weatherLat
            val lon = loc?.longitude ?: settings.weatherLon
            if (loc == null && (lat == 0.0 || lon == 0.0)) return@withLock null
            val tokenHash = settings.caiyunToken.hashCode()
            val prior = cached?.takeIf {
                it.lat == lat && it.lon == lon && it.tokenHash == tokenHash && now - it.at in 0L until 900_000L
            }
            val fresh = if (prior != null && (!force || prior.at >= started)) prior else {
                val token = settings.caiyunToken.trim().ifBlank { CAIYUN_DEMO_TOKEN }
                val result = runCatching { requestCaiyun(lat, lon, token) }.getOrNull()
                    ?: runCatching { requestOpenMeteo(lat, lon) }.getOrNull()
                    ?: return@withLock null
                Forecast(lat, lon, tokenHash, android.os.SystemClock.elapsedRealtime(), result)
            }
            cached = fresh
            when {
                !needName -> fresh.value
                loc == null -> fresh.value.copy(placeName = settings.weatherCity)
                fresh.value.placeName.isNotBlank() -> fresh.value
                else -> fresh.value.copy(placeName = reverseGeocode(context, lat, lon))
                    .also { cached = fresh.copy(value = it) }
            }
        }
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @Suppress("MissingPermission")
    private fun lastKnownLocation(context: Context): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
        var best: Location? = null
        for (p in providers) {
            val loc = runCatching { manager.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) best = loc
        }
        return best
    }

    private fun reverseGeocode(context: Context, lat: Double, lon: Double): String =
        runCatching {
            if (!Geocoder.isPresent()) return ""
            @Suppress("DEPRECATION")
            val list = Geocoder(context, Locale.CHINA).getFromLocation(lat, lon, 1)
            val address = list?.firstOrNull() ?: return ""
            address.locality ?: address.subAdminArea ?: address.adminArea ?: ""
        }.getOrDefault("")

    // ================================================================ 彩云天气 v2.6

    private fun requestCaiyun(lat: Double, lon: Double, token: String): WeatherNow? {
        val (gcjLat, gcjLon) = wgs84ToGcj02(lat, lon)
        val lonStr = String.format(Locale.US, "%.4f", gcjLon)
        val latStr = String.format(Locale.US, "%.4f", gcjLat)
        val url = "https://api.caiyunapp.com/v2.6/$token/$lonStr,$latStr/weather.json" +
            "?dailysteps=7&hourlysteps=24&alert=true&lang=zh_CN&unit=metric"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "SchedR-Android")
            .build()
        caiyunClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val root = json.decodeFromString(CaiyunResp.serializer(), body)
            if (root.status != "ok") return null
            val res = root.result ?: return null
            val rt = res.realtime ?: return null

            val (code, emoji, desc) = mapSkycon(rt.skycon)

            // 2 小时分钟级降水（120 分钟 → 每 15 分钟取峰值，最多 8 格）
            val minutely2h = res.minutely?.precipitation_2h.orEmpty()
            val rain15m: List<Float> = if (minutely2h.isNotEmpty()) {
                (0 until 8).map { slot ->
                    val from = slot * 15
                    val to = minOf(minutely2h.size, from + 15)
                    if (from >= to) 0f
                    else minutely2h.subList(from, to).maxOrNull()?.toFloat() ?: 0f
                }
            } else {
                // 无分钟级权限时，用未来 2 小时降水值填充 8 格
                val hPrecip = res.hourly?.precipitation.orEmpty().take(2)
                if (hPrecip.isEmpty()) emptyList()
                else List(8) { idx -> hPrecip.getOrNull(idx / 4)?.value?.toFloat() ?: 0f }
            }

            // 逐小时预报（24 小时）
            val hTemps = res.hourly?.temperature.orEmpty()
            val hSkys = res.hourly?.skycon.orEmpty()
            val hPrecs = res.hourly?.precipitation.orEmpty()
            val hWinds = res.hourly?.wind.orEmpty()
            val hourly = hTemps.take(24).mapIndexed { idx, item ->
                val sky = hSkys.getOrNull(idx)?.value ?: rt.skycon
                val (hCode, _, hDesc) = mapSkycon(sky)
                val prob = hPrecs.getOrNull(idx)?.probability?.roundToInt() ?: 0
                val wind = hWinds.getOrNull(idx)?.speed
                HourlyPoint(
                    hourLabel = if (idx == 0) "现在" else formatHour(item.datetime),
                    temp = item.value,
                    code = hCode,
                    desc = hDesc,
                    rainProb = prob.coerceIn(0, 100),
                    windSpeedKmh = wind,
                    isNow = idx == 0,
                )
            }

            // 未来 7 天逐日预报
            val dTemps = res.daily?.temperature.orEmpty()
            val dSkys = res.daily?.skycon.orEmpty()
            val dAstros = res.daily?.astro.orEmpty()
            val dPrecs = res.daily?.precipitation.orEmpty()
            val dWinds = res.daily?.wind.orEmpty()
            val dHums = res.daily?.humidity.orEmpty()
            val daily = dTemps.take(7).mapIndexed { idx, t ->
                val sky = dSkys.getOrNull(idx)?.value ?: rt.skycon
                val (dCode, _, dDesc) = mapSkycon(sky)
                val astro = dAstros.getOrNull(idx)
                val prob = dPrecs.getOrNull(idx)?.probability?.roundToInt() ?: 0
                val wind = dWinds.getOrNull(idx)?.avg?.speed
                val hum = dHums.getOrNull(idx)?.avg?.let { (it * 100).roundToInt().coerceIn(0, 100) }
                val dateStr = t.date.take(10)
                DailyPoint(
                    date = dateStr,
                    dayLabel = formatDayLabel(dateStr, idx),
                    code = dCode,
                    desc = dDesc,
                    tempMin = t.min.roundToInt(),
                    tempMax = t.max.roundToInt(),
                    rainProb = prob.coerceIn(0, 100),
                    sunrise = astro?.sunrise?.time.orEmpty(),
                    sunset = astro?.sunset?.time.orEmpty(),
                    windSpeedKmh = wind,
                    humidity = hum,
                )
            }

            // 生活指数
            val life = res.daily?.life_index
            val lifeTips = buildList {
                life?.dressing?.firstOrNull()?.let {
                    add(LifeTip("穿衣建议", it.desc.ifBlank { "适宜" }, dressingDetail(it.desc)))
                }
                life?.ultraviolet?.firstOrNull()?.let {
                    add(LifeTip("紫外线", it.desc.ifBlank { "中等" }, uvDetail(it.desc)))
                }
                life?.comfort?.firstOrNull()?.let {
                    add(LifeTip("舒适度", it.desc.ifBlank { "舒适" }, comfortDetail(it.desc)))
                }
                life?.coldRisk?.firstOrNull()?.let {
                    add(LifeTip("感冒风险", it.desc.ifBlank { "较易发" }, coldDetail(it.desc)))
                }
                life?.carWashing?.firstOrNull()?.let {
                    add(LifeTip("户外/出行", it.desc.ifBlank { "适宜" }, outingDetail(it.desc)))
                }
            }

            // 预警
            val alerts = res.alert?.content.orEmpty().map { a ->
                WeatherAlert(
                    title = a.title.ifBlank { "气象预警" },
                    level = a.code.takeLast(2),
                    description = a.description.trim(),
                    source = a.source,
                )
            }

            val firstRain = rain15m.indexOfFirst { it > 0.05f }
            val advice = when {
                firstRain == 0 -> "记得带伞"
                firstRain > 0 -> "约${firstRain * 15}分钟后有雨"
                else -> ""
            }
            val line = listOf("$emoji ${rt.temperature.roundToInt()}°", desc, advice)
                .filter { it.isNotBlank() }
                .joinToString(" · ")

            val today = daily.firstOrNull()
            val uvVal = rt.life_index?.ultraviolet?.index
            val uvDesc = rt.life_index?.ultraviolet?.desc
                ?: life?.ultraviolet?.firstOrNull()?.desc.orEmpty()

            return WeatherNow(
                emoji = emoji,
                line = line,
                placeName = "",
                temperature = rt.temperature,
                code = code,
                tempMin = today?.tempMin,
                tempMax = today?.tempMax,
                rain15m = rain15m,
                source = "彩云天气",
                desc = desc,
                keypoint = res.forecast_keypoint?.trim().orEmpty().ifBlank { res.hourly?.description.orEmpty() },
                hourlyDesc = res.hourly?.description?.trim().orEmpty(),
                apparentTemp = rt.apparent_temperature,
                humidity = rt.humidity?.let { (it * 100.0).roundToInt().coerceIn(0, 100) },
                windSpeedKmh = rt.wind?.speed,
                windDirDeg = rt.wind?.direction,
                pressureHpa = rt.pressure?.let { (it / 100.0).roundToInt() },
                visibilityKm = rt.visibility,
                uvIndex = uvVal,
                uvDesc = uvDesc,
                aqiChn = rt.air_quality?.aqi?.chn?.roundToInt(),
                aqiDesc = rt.air_quality?.description?.chn.orEmpty(),
                pm25 = rt.air_quality?.pm25,
                sunrise = today?.sunrise.orEmpty(),
                sunset = today?.sunset.orEmpty(),
                hourly = hourly,
                daily = daily,
                lifeTips = lifeTips,
                alerts = alerts,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    // ================================================================ Open-Meteo 完整兜底

    private fun requestOpenMeteo(lat: Double, lon: Double): WeatherNow? {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,wind_direction_10m,surface_pressure" +
            "&hourly=temperature_2m,weather_code,precipitation_probability,wind_speed_10m,visibility" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_probability_max,wind_speed_10m_max" +
            "&minutely_15=precipitation&forecast_minutely_15=8" +
            "&forecast_days=7&forecast_hours=24&timezone=auto"
        fallbackClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val w = json.decodeFromString(OpenMeteoResp.serializer(), body)
            val cur = w.current ?: return null
            val (emoji, desc) = describeWmo(cur.weather_code)
            val slots = w.minutely_15?.precipitation.orEmpty().take(8).map { it.toFloat() }
            val firstRain = slots.indexOfFirst { it > 0.05f }
            val advice = when {
                firstRain == 0 -> "记得带伞"
                firstRain > 0 -> "约${firstRain * 15}分钟后有雨"
                else -> ""
            }
            val line = listOf("$emoji ${cur.temperature_2m.roundToInt()}°", desc, advice)
                .filter { it.isNotBlank() }
                .joinToString(" · ")

            val hTimes = w.hourly?.time.orEmpty()
            val hTemps = w.hourly?.temperature_2m.orEmpty()
            val hCodes = w.hourly?.weather_code.orEmpty()
            val hProbs = w.hourly?.precipitation_probability.orEmpty()
            val hWinds = w.hourly?.wind_speed_10m.orEmpty()
            val hourly = hTimes.take(24).mapIndexed { idx, t ->
                val c = hCodes.getOrNull(idx) ?: cur.weather_code
                val (_, hDesc) = describeWmo(c)
                HourlyPoint(
                    hourLabel = if (idx == 0) "现在" else formatHour(t),
                    temp = hTemps.getOrNull(idx) ?: cur.temperature_2m,
                    code = c,
                    desc = hDesc,
                    rainProb = (hProbs.getOrNull(idx) ?: 0).coerceIn(0, 100),
                    windSpeedKmh = hWinds.getOrNull(idx),
                    isNow = idx == 0,
                )
            }

            val dTimes = w.daily?.time.orEmpty()
            val dCodes = w.daily?.weather_code.orEmpty()
            val dMax = w.daily?.temperature_2m_max.orEmpty()
            val dMin = w.daily?.temperature_2m_min.orEmpty()
            val dRise = w.daily?.sunrise.orEmpty()
            val dSet = w.daily?.sunset.orEmpty()
            val dProb = w.daily?.precipitation_probability_max.orEmpty()
            val dWind = w.daily?.wind_speed_10m_max.orEmpty()
            val daily = dTimes.take(7).mapIndexed { idx, dateStr ->
                val c = dCodes.getOrNull(idx) ?: cur.weather_code
                val (_, dDesc) = describeWmo(c)
                DailyPoint(
                    date = dateStr,
                    dayLabel = formatDayLabel(dateStr, idx),
                    code = c,
                    desc = dDesc,
                    tempMin = (dMin.getOrNull(idx) ?: cur.temperature_2m).roundToInt(),
                    tempMax = (dMax.getOrNull(idx) ?: cur.temperature_2m).roundToInt(),
                    rainProb = (dProb.getOrNull(idx) ?: 0).coerceIn(0, 100),
                    sunrise = dRise.getOrNull(idx)?.substringAfter('T')?.take(5).orEmpty(),
                    sunset = dSet.getOrNull(idx)?.substringAfter('T')?.take(5).orEmpty(),
                    windSpeedKmh = dWind.getOrNull(idx),
                )
            }

            val today = daily.firstOrNull()
            val uvMax = w.daily?.uv_index_max?.firstOrNull()
            val uvDesc = when {
                uvMax == null -> ""
                uvMax < 3 -> "弱"
                uvMax < 6 -> "中等"
                uvMax < 8 -> "较强"
                uvMax < 11 -> "强"
                else -> "极强"
            }
            val keypoint = when {
                firstRain == 0 -> "当前有降水，出门请记得携带雨具"
                firstRain > 0 -> "预计约 ${firstRain * 15} 分钟后开始降雨，注意防范"
                (today?.rainProb ?: 0) >= 50 -> "今日降水概率较高（${today?.rainProb}%），建议备伞"
                else -> "未来两小时无明显降水，适合正常出行"
            }
            val visKm = w.hourly?.visibility?.firstOrNull()?.let { it / 1000.0 }
            val tips = buildList {
                val t = cur.temperature_2m
                add(
                    LifeTip(
                        "穿衣建议",
                        when {
                            t >= 28 -> "清凉短袖"
                            t >= 21 -> "轻薄舒适"
                            t >= 14 -> "长袖薄外套"
                            t >= 6 -> "保暖厚外套"
                            else -> "羽绒御寒"
                        },
                        when {
                            t >= 28 -> "天气炎热，建议穿透气轻薄衣物并注意补水"
                            t >= 21 -> "体感温和，单衣或薄衬衫即可"
                            t >= 14 -> "早晚微凉，建议备一件防风薄外套"
                            t >= 6 -> "气温偏低，注意颈部与早晚保暖"
                            else -> "天气寒冷，外出请穿厚羽绒服或大衣"
                        },
                    )
                )
                if (uvDesc.isNotBlank()) {
                    add(LifeTip("紫外线", uvDesc, uvDetail(uvDesc)))
                }
                val maxProb = hourly.take(12).maxOfOrNull { it.rainProb } ?: 0
                add(
                    LifeTip(
                        "带伞指数",
                        if (maxProb >= 40 || firstRain >= 0) "建议带伞" else "无需带伞",
                        if (maxProb >= 40 || firstRain >= 0) "近 12 小时最高降水概率 $maxProb%，出行请备雨具"
                        else "近期降水概率低，放心轻装出门",
                    )
                )
                val wind = cur.wind_speed_10m ?: 0.0
                add(
                    LifeTip(
                        "户外体感",
                        if (wind >= 25) "风力较大" else "微风适宜",
                        if (wind >= 25) "阵风偏强，骑行与户外活动注意防风"
                        else "风力温和，适宜散步与课间户外活动",
                    )
                )
            }

            return WeatherNow(
                emoji = emoji,
                line = line,
                placeName = "",
                temperature = cur.temperature_2m,
                code = cur.weather_code,
                tempMin = today?.tempMin,
                tempMax = today?.tempMax,
                rain15m = slots,
                source = "Open-Meteo",
                desc = desc,
                keypoint = keypoint,
                hourlyDesc = "未来 24 小时温度区间 ${hourly.minOfOrNull { it.temp.roundToInt() } ?: "--"}° ~ ${hourly.maxOfOrNull { it.temp.roundToInt() } ?: "--"}°",
                apparentTemp = cur.apparent_temperature,
                humidity = cur.relative_humidity_2m?.roundToInt()?.coerceIn(0, 100),
                windSpeedKmh = cur.wind_speed_10m,
                windDirDeg = cur.wind_direction_10m,
                pressureHpa = cur.surface_pressure?.roundToInt(),
                visibilityKm = visKm,
                uvIndex = uvMax,
                uvDesc = uvDesc,
                sunrise = today?.sunrise.orEmpty(),
                sunset = today?.sunset.orEmpty(),
                hourly = hourly,
                daily = daily,
                lifeTips = tips,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    // ================================================================ 辅助映射

    private fun mapSkycon(skycon: String): Triple<Int, String, String> = when (skycon) {
        "CLEAR_DAY", "CLEAR_NIGHT" -> Triple(0, "☀️", "晴")
        "PARTLY_CLOUDY_DAY", "PARTLY_CLOUDY_NIGHT" -> Triple(2, "⛅", "多云")
        "CLOUDY" -> Triple(3, "☁️", "阴")
        "LIGHT_HAZE" -> Triple(45, "🌫️", "轻度雾霾")
        "MODERATE_HAZE" -> Triple(45, "🌫️", "中度雾霾")
        "HEAVY_HAZE" -> Triple(45, "🌫️", "重度雾霾")
        "LIGHT_RAIN" -> Triple(61, "🌦️", "小雨")
        "MODERATE_RAIN" -> Triple(63, "🌧️", "中雨")
        "HEAVY_RAIN" -> Triple(65, "🌧️", "大雨")
        "STORM_RAIN" -> Triple(95, "⛈️", "暴雨")
        "FOG" -> Triple(45, "🌫️", "雾")
        "LIGHT_SNOW" -> Triple(71, "🌨️", "小雪")
        "MODERATE_SNOW" -> Triple(73, "❄️", "中雪")
        "HEAVY_SNOW" -> Triple(75, "❄️", "大雪")
        "STORM_SNOW" -> Triple(75, "❄️", "暴雪")
        "DUST" -> Triple(45, "🌫️", "浮尘")
        "SAND" -> Triple(45, "🌫️", "沙尘")
        "WIND" -> Triple(2, "🌬️", "大风")
        else -> Triple(2, "⛅", "多云")
    }

    private fun describeWmo(code: Int): Pair<String, String> = when (code) {
        0 -> "☀️" to "晴"
        1 -> "🌤️" to "晴间多云"
        2 -> "⛅" to "多云"
        3 -> "☁️" to "阴"
        45, 48 -> "🌫️" to "雾"
        in 51..57 -> "🌦️" to "毛毛雨"
        in 61..67, in 80..82 -> "🌧️" to "雨"
        in 71..77, in 85..86 -> "❄️" to "雪"
        in 95..99 -> "⛈️" to "雷雨"
        else -> "⛅" to "多云"
    }

    private fun formatHour(raw: String): String {
        val parsed = runCatching {
            OffsetDateTime.parse(raw).format(DateTimeFormatter.ofPattern("HH:00"))
        }.getOrNull()
        if (parsed != null) return parsed
        val afterT = raw.substringAfter('T', raw)
        return afterT.take(5).ifBlank { raw.takeLast(5) }
    }

    private fun formatDayLabel(dateStr: String, index: Int): String {
        if (index == 0) return "今天"
        if (index == 1) return "明天"
        val d = runCatching { LocalDate.parse(dateStr.take(10)) }.getOrNull() ?: return dateStr.takeLast(5)
        val wk = when (d.dayOfWeek) {
            DayOfWeek.MONDAY -> "周一"
            DayOfWeek.TUESDAY -> "周二"
            DayOfWeek.WEDNESDAY -> "周三"
            DayOfWeek.THURSDAY -> "周四"
            DayOfWeek.FRIDAY -> "周五"
            DayOfWeek.SATURDAY -> "周六"
            DayOfWeek.SUNDAY -> "周日"
        }
        return "$wk ${d.monthValue}/${d.dayOfMonth}"
    }

    fun windDirectionLabel(deg: Double?): String {
        if (deg == null) return "微风"
        val dirs = arrayOf("北风", "东北风", "东风", "东南风", "南风", "西南风", "西风", "西北风")
        val idx = (((deg % 360.0) + 360.0) % 360.0 / 45.0).roundToInt() % 8
        return dirs[idx]
    }

    fun beaufortScale(speedKmh: Double?): String {
        if (speedKmh == null) return "--"
        val level = when {
            speedKmh < 1 -> 0
            speedKmh < 6 -> 1
            speedKmh < 12 -> 2
            speedKmh < 20 -> 3
            speedKmh < 29 -> 4
            speedKmh < 39 -> 5
            speedKmh < 50 -> 6
            speedKmh < 62 -> 7
            speedKmh < 75 -> 8
            else -> 9
        }
        return "${level}级"
    }

    private fun dressingDetail(level: String): String = when {
        "极热" in level || "炎热" in level -> "酷热难耐，穿透气短袖并减少午间暴晒"
        "热" in level -> "体感偏热，短袖短裤最为清爽"
        "暖" in level || "舒适" in level -> "温度宜人，薄长袖或 T 恤即可"
        "凉" in level -> "微有凉意，建议搭一件卫衣或风衣"
        "冷" in level -> "天气偏冷，外出需要厚外套或毛衣保暖"
        else -> "根据早晚温差灵活增减衣物"
    }

    private fun uvDetail(level: String): String = when {
        "极强" in level || "很强" in level -> "紫外线极强，避免正午户外直晒，做好防晒"
        "强" in level -> "建议涂抹防晒霜或佩戴遮阳帽/太阳镜"
        "中等" in level -> "适当物理防晒，午间户外可备遮阳帽"
        else -> "紫外线温和，无需额外防晒措施"
    }

    private fun comfortDetail(level: String): String = when {
        "舒适" in level -> "温湿度平衡，体感非常宜人"
        "闷热" in level || "热" in level -> "空气偏热，注意室内通风与及时补水"
        "冷" in level || "寒冷" in level -> "体感较冷，出门注意防风保暖"
        else -> "体感适中，适宜日常学习与出行"
    }

    private fun coldDetail(level: String): String = when {
        "极易" in level || "易" in level -> "昼夜温差或湿度波动较大，注意及时添衣"
        "较易" in level -> "早晚注意保暖，室内保持适当通风"
        else -> "气候稳定，感冒风险较低"
    }

    private fun outingDetail(level: String): String = when {
        "不宜" in level -> "天气欠佳，户外出行建议做好防护或缩短停留"
        "较不宜" in level -> "可能有风沙或降水，出门前留意临近预报"
        else -> "气象条件良好，适合户外活动与校园出行"
    }

    /** 轻量 WGS-84 → GCJ-02（仅在中国大陆区域内转换，供彩云定位精准对齐） */
    private fun wgs84ToGcj02(lat: Double, lon: Double): Pair<Double, Double> {
        if (lon < 72.004 || lon > 137.8347 || lat < 0.8293 || lat > 55.8271) return lat to lon
        val a = 6378245.0
        val ee = 0.00669342162296594323
        fun transformLat(x: Double, y: Double): Double {
            var r = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
            r += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
            r += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
            r += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
            return r
        }
        fun transformLon(x: Double, y: Double): Double {
            var r = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
            r += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
            r += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
            r += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
            return r
        }
        var dLat = transformLat(lon - 105.0, lat - 35.0)
        var dLon = transformLon(lon - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - ee * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((a * (1 - ee)) / (magic * sqrtMagic) * PI)
        dLon = (dLon * 180.0) / (a / sqrtMagic * cos(radLat) * PI)
        return (lat + dLat) to (lon + dLon)
    }

    // ================================================================ 彩云 JSON 模型

    @Serializable
    private data class CaiyunResp(
        val status: String = "",
        val result: CaiyunResult? = null,
    )

    @Serializable
    private data class CaiyunResult(
        val realtime: CaiyunRealtime? = null,
        val minutely: CaiyunMinutely? = null,
        val hourly: CaiyunHourly? = null,
        val daily: CaiyunDaily? = null,
        val alert: CaiyunAlertWrap? = null,
        @Suppress("PropertyName") val forecast_keypoint: String? = null,
    )

    @Serializable
    private data class CaiyunRealtime(
        val temperature: Double = 0.0,
        @Suppress("PropertyName") val apparent_temperature: Double? = null,
        val humidity: Double? = null,
        val skycon: String = "",
        val visibility: Double? = null,
        val pressure: Double? = null,
        val wind: CaiyunWind? = null,
        @Suppress("PropertyName") val air_quality: CaiyunAirQuality? = null,
        @Suppress("PropertyName") val life_index: CaiyunRtLife? = null,
    )

    @Serializable
    private data class CaiyunWind(
        val speed: Double = 0.0,
        val direction: Double = 0.0,
    )

    @Serializable
    private data class CaiyunAirQuality(
        val pm25: Double? = null,
        val aqi: CaiyunAqi? = null,
        val description: CaiyunAqiDesc? = null,
    )

    @Serializable
    private data class CaiyunAqi(val chn: Double? = null)

    @Serializable
    private data class CaiyunAqiDesc(val chn: String = "")

    @Serializable
    private data class CaiyunRtLife(
        val ultraviolet: CaiyunRtLifeItem? = null,
    )

    @Serializable
    private data class CaiyunRtLifeItem(
        val index: Double? = null,
        val desc: String = "",
    )

    @Serializable
    private data class CaiyunMinutely(
        @Suppress("PropertyName") val precipitation_2h: List<Double> = emptyList(),
    )

    @Serializable
    private data class CaiyunHourly(
        val description: String = "",
        val temperature: List<CaiyunTimeDouble> = emptyList(),
        val skycon: List<CaiyunTimeString> = emptyList(),
        val precipitation: List<CaiyunHourlyPrecip> = emptyList(),
        val wind: List<CaiyunHourlyWind> = emptyList(),
    )

    @Serializable
    private data class CaiyunTimeDouble(val datetime: String = "", val value: Double = 0.0)

    @Serializable
    private data class CaiyunTimeString(val datetime: String = "", val value: String = "")

    @Serializable
    private data class CaiyunHourlyPrecip(
        val datetime: String = "",
        val value: Double = 0.0,
        val probability: Double = 0.0,
    )

    @Serializable
    private data class CaiyunHourlyWind(
        val datetime: String = "",
        val speed: Double = 0.0,
        val direction: Double = 0.0,
    )

    @Serializable
    private data class CaiyunDaily(
        val astro: List<CaiyunAstro> = emptyList(),
        val temperature: List<CaiyunDailyTemp> = emptyList(),
        val skycon: List<CaiyunDailySkycon> = emptyList(),
        val precipitation: List<CaiyunDailyPrecip> = emptyList(),
        val wind: List<CaiyunDailyWind> = emptyList(),
        val humidity: List<CaiyunDailyHumidity> = emptyList(),
        @Suppress("PropertyName") val life_index: CaiyunDailyLife? = null,
    )

    @Serializable
    private data class CaiyunAstro(
        val date: String = "",
        val sunrise: CaiyunSunTime? = null,
        val sunset: CaiyunSunTime? = null,
    )

    @Serializable
    private data class CaiyunSunTime(val time: String = "")

    @Serializable
    private data class CaiyunDailyTemp(
        val date: String = "",
        val max: Double = 0.0,
        val min: Double = 0.0,
    )

    @Serializable
    private data class CaiyunDailySkycon(
        val date: String = "",
        val value: String = "",
    )

    @Serializable
    private data class CaiyunDailyPrecip(
        val date: String = "",
        val probability: Double = 0.0,
    )

    @Serializable
    private data class CaiyunDailyWind(
        val date: String = "",
        val avg: CaiyunWind? = null,
    )

    @Serializable
    private data class CaiyunDailyHumidity(
        val date: String = "",
        val avg: Double = 0.0,
    )

    @Serializable
    private data class CaiyunDailyLife(
        val ultraviolet: List<CaiyunLifeEntry> = emptyList(),
        val carWashing: List<CaiyunLifeEntry> = emptyList(),
        val dressing: List<CaiyunLifeEntry> = emptyList(),
        val comfort: List<CaiyunLifeEntry> = emptyList(),
        val coldRisk: List<CaiyunLifeEntry> = emptyList(),
    )

    @Serializable
    private data class CaiyunLifeEntry(
        val index: String = "",
        val desc: String = "",
    )

    @Serializable
    private data class CaiyunAlertWrap(
        val content: List<CaiyunAlertItem> = emptyList(),
    )

    @Serializable
    private data class CaiyunAlertItem(
        val title: String = "",
        val code: String = "",
        val description: String = "",
        val source: String = "",
    )

    // ================================================================ Open-Meteo JSON 模型

    @Serializable
    private data class OpenMeteoResp(
        val current: OmCurrent? = null,
        val hourly: OmHourly? = null,
        val daily: OmDaily? = null,
        @Suppress("PropertyName") val minutely_15: OmMinutely? = null,
    )

    @Serializable
    private data class OmCurrent(
        val temperature_2m: Double = 0.0,
        val apparent_temperature: Double? = null,
        val relative_humidity_2m: Double? = null,
        val weather_code: Int = 0,
        val wind_speed_10m: Double? = null,
        val wind_direction_10m: Double? = null,
        val surface_pressure: Double? = null,
    )

    @Serializable
    private data class OmHourly(
        val time: List<String> = emptyList(),
        val temperature_2m: List<Double> = emptyList(),
        val weather_code: List<Int> = emptyList(),
        val precipitation_probability: List<Int> = emptyList(),
        val wind_speed_10m: List<Double> = emptyList(),
        val visibility: List<Double> = emptyList(),
    )

    @Serializable
    private data class OmDaily(
        val time: List<String> = emptyList(),
        val weather_code: List<Int> = emptyList(),
        val temperature_2m_max: List<Double> = emptyList(),
        val temperature_2m_min: List<Double> = emptyList(),
        val sunrise: List<String> = emptyList(),
        val sunset: List<String> = emptyList(),
        val uv_index_max: List<Double> = emptyList(),
        val precipitation_probability_max: List<Int> = emptyList(),
        val wind_speed_10m_max: List<Double> = emptyList(),
    )

    @Serializable
    private data class OmMinutely(
        val precipitation: List<Double> = emptyList(),
    )
}
