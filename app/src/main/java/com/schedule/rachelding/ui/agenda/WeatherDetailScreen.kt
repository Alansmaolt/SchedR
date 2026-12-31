@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.schedule.rachelding.ui.agenda

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.WeatherRepository
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.common.CdsRollingText
import com.schedule.rachelding.ui.common.cdsPress
import com.schedule.rachelding.ui.common.cdsRefreshSpin
import com.schedule.rachelding.ui.common.rememberAppHaptics
import com.schedule.rachelding.ui.theme.AccentAmber
import com.schedule.rachelding.ui.theme.CardGlassTint
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.HeroDigitFamily
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.MonoTabularStyle
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsCard
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType
import java.text.SimpleDateFormat
import java.time.LocalTime
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * 成熟级校园天气详情页（彩云天气 v2.6 优先，自动兜底 Open-Meteo）：
 * - 实时大字温湿度 + 彩云 AI 短评 + 气象预警横幅
 * - 2 小时分钟级降水柱图
 * - 24 小时逐时预报 + 平滑气温曲线
 * - 未来 7 天温差进度条 + 点按手风琴详情
 * - 2 列气象指标 Bento 网格（AQI / 体感 / 湿度 / 风速风向 / 紫外线 / 日出日落太阳弧 / 能见度 / 气压）
 * - 生活指数建议 + 彩云 Token 自定义入口
 */
@Composable
fun WeatherDetailScreen(
    settings: AppSettings,
    onSaveCaiyunToken: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberAppHaptics()

    var weather by remember { mutableStateOf(WeatherRepository.peekCached()) }
    var busy by remember { mutableStateOf(false) }
    var sheenTick by remember { mutableIntStateOf(0) }
    var showTokenDialog by remember { mutableStateOf(false) }

    fun refresh(force: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val fresh = WeatherRepository.fetch(
                context = context,
                settings = settings,
                force = force,
            )
            busy = false
            if (fresh != null) {
                weather = fresh
                sheenTick++
            }
        }
    }

    LaunchedEffect(settings.weatherLat, settings.weatherLon, settings.weatherCity, settings.caiyunToken) {
        val current = weather
        if (current == null || current.hourly.isEmpty()) {
            refresh(force = current == null)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(appBackground()),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // ── 顶部栏
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(CardGlassTint)
                        .border(0.6.dp, Hairline, CircleShape)
                        .cdsPress(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = InkDark,
                        modifier = Modifier.size(19.dp),
                    )
                }

                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = AccentAmber,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = weather?.placeName?.ifBlank { settings.weatherCity }?.ifBlank { "当前位置" } ?: "校园天气",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val src = weather?.source.orEmpty()
                    if (src.isNotBlank()) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(CdsRadius.pill))
                                .background(AccentAmber.copy(alpha = 0.14f))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                src,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentAmber,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(CardGlassTint)
                        .border(0.6.dp, Hairline, CircleShape)
                        .cdsPress(onClick = { refresh(force = true) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "刷新",
                        tint = InkDark,
                        modifier = Modifier
                            .size(18.dp)
                            .cdsRefreshSpin(busy),
                    )
                }

                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(CardGlassTint)
                        .border(0.6.dp, Hairline, CircleShape)
                        .cdsPress(onClick = { showTokenDialog = true }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = "数据源设置",
                        tint = InkDark,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = busy,
                onRefresh = { refresh(force = true) },
                modifier = Modifier.fillMaxSize(),
            ) {
                val w = weather
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (w == null) {
                        Spacer(Modifier.height(60.dp))
                        CdsCard(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    if (busy) "正在获取最新天气…" else "暂未获取到天气数据",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = InkDark,
                                )
                                Text(
                                    "请授予位置权限，或在「设置 → 校园天气」中手动选择城市",
                                    fontSize = 12.sp,
                                    color = InkGray,
                                )
                            }
                        }
                    } else {
                        // 1. 气象预警（如有）
                        if (w.alerts.isNotEmpty()) {
                            WeatherAlertsCard(w.alerts)
                        }

                        // 2. 实时 Hero
                        WeatherHeroBlock(w, sheenTick)

                        // 3. 未来 2 小时降水（有雨或有分钟级数据时显示）
                        val hasRain = w.rain15m.any { it > 0.02f }
                        if (hasRain) {
                            MinutelyRainCard(w.rain15m, w.keypoint)
                        }

                        // 4. 24 小时逐时预报
                        if (w.hourly.isNotEmpty()) {
                            HourlyForecastCard(w.hourly, w.hourlyDesc)
                        }

                        // 5. 未来 7 天趋势
                        if (w.daily.isNotEmpty()) {
                            DailyForecastCard(
                                daily = w.daily,
                                currentTemp = w.temperature,
                                onTapDay = { haptics.tap() },
                            )
                        }

                        // 6. 实时气象指标 Bento 网格
                        WeatherMetricsGrid(w)

                        // 7. 生活指数建议
                        if (w.lifeTips.isNotEmpty()) {
                            LifeTipsCard(w.lifeTips)
                        }

                        // 8. 底部数据来源与更新时间
                        val timeText = remember(w.updatedAt) {
                            if (w.updatedAt <= 0L) "" else
                                SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(w.updatedAt))
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                buildString {
                                    append("数据来源：${w.source.ifBlank { "彩云天气" }}")
                                    if (timeText.isNotBlank()) append("  ·  更新于 $timeText")
                                },
                                fontSize = 11.5.sp,
                                color = InkGray,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTokenDialog) {
        CaiyunTokenDialog(
            currentToken = settings.caiyunToken,
            currentSource = weather?.source.orEmpty(),
            onSave = { token ->
                onSaveCaiyunToken(token)
                showTokenDialog = false
                refresh(force = true)
            },
            onDismiss = { showTokenDialog = false },
        )
    }
}

// ================================================================ 1. 气象预警

@Composable
private fun WeatherAlertsCard(alerts: List<WeatherRepository.WeatherAlert>) {
    var expandedIdx by remember { mutableIntStateOf(-1) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        alerts.take(2).forEachIndexed { idx, alert ->
            val expanded = expandedIdx == idx
            CdsCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { expandedIdx = if (expanded) -1 else idx },
                ambientGlow = true,
                ambientGlowColor = CdsRole.warning,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = CdsRole.warning,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        alert.title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkDark,
                        modifier = Modifier.weight(1f),
                        maxLines = if (expanded) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (expanded) "收起" else "详情",
                        fontSize = 11.sp,
                        color = CdsRole.warning,
                        fontWeight = FontWeight.Medium,
                    )
                }
                AnimatedVisibility(
                    visible = expanded && alert.description.isNotBlank(),
                    enter = fadeIn(CdsMotion.base()) + expandVertically(CdsMotion.base()),
                    exit = fadeOut(CdsMotion.snap()) + shrinkVertically(CdsMotion.snap()),
                ) {
                    Text(
                        alert.description,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = InkMid,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

// ================================================================ 2. 实时 Hero

@Composable
private fun WeatherHeroBlock(w: WeatherRepository.WeatherNow, sheenTick: Int) {
    CdsCard(
        modifier = Modifier.fillMaxWidth(),
        radius = CdsRadius.xxl,
        sheenKey = sheenTick.takeIf { it > 0 },
        ambientGlow = true,
        ambientGlowColor = weatherToneColor(w.code),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    CdsRollingText(
                        text = "${w.temperature.roundToInt()}°",
                        style = TextStyle(
                            fontFamily = HeroDigitFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 68.sp,
                            lineHeight = 70.sp,
                            letterSpacing = (-2.0).sp,
                            color = InkDark,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        w.desc.ifBlank { "多云" },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkDark,
                    )
                    if (w.tempMax != null && w.tempMin != null) {
                        Text(
                            "最高 ${w.tempMax}°  最低 ${w.tempMin}°",
                            style = MonoTabularStyle.copy(fontSize = 12.5.sp, color = InkMid),
                        )
                    }
                }
                val subMeta = buildList {
                    w.apparentTemp?.let { add("体感 ${it.roundToInt()}°") }
                    if (w.aqiChn != null) {
                        add("空气${w.aqiDesc.ifBlank { "质量" }} ${w.aqiChn}")
                    }
                }
                if (subMeta.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        subMeta.joinToString("  ·  "),
                        fontSize = 12.sp,
                        color = InkGray,
                    )
                }
            }

            Box(
                Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(weatherToneColor(w.code).copy(alpha = if (IsDark) 0.16f else 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    weatherIconFor(w.code),
                    contentDescription = w.desc,
                    tint = weatherToneColor(w.code),
                    modifier = Modifier.size(38.dp),
                )
            }
        }

        if (w.keypoint.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.lg))
                    .background(if (IsDark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.04f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(AccentAmber),
                )
                Text(
                    w.keypoint,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = InkDark,
                )
            }
        }
    }
}

// ================================================================ 3. 两小时降水

@Composable
private fun MinutelyRainCard(rain15m: List<Float>, keypoint: String) {
    val maxVal = (rain15m.maxOrNull() ?: 1f).coerceAtLeast(0.5f)
    val accent = CdsRole.info
    CdsCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.Umbrella, null, tint = accent, modifier = Modifier.size(16.dp))
            Text("未来 2 小时降水趋势", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
        }
        if (keypoint.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(keypoint, fontSize = 12.sp, color = InkMid)
        }
        Spacer(Modifier.height(14.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(64.dp),
        ) {
            val count = rain15m.size.coerceAtLeast(8)
            val gap = 8.dp.toPx()
            val barW = (size.width - gap * (count - 1)) / count
            for (i in 0 until count) {
                val v = rain15m.getOrElse(i) { 0f }
                val frac = (v / maxVal).coerceIn(0.06f, 1f)
                val h = if (v > 0.02f) size.height * frac else 4.dp.toPx()
                val left = i * (barW + gap)
                drawRoundRect(
                    color = if (v > 0.02f) accent.copy(alpha = 0.85f) else accent.copy(alpha = 0.16f),
                    topLeft = Offset(left, size.height - h),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("现在", "30分钟", "60分钟", "90分钟", "2小时").forEach {
                Text(it, fontSize = 10.5.sp, color = InkGray)
            }
        }
    }
}

// ================================================================ 4. 24 小时逐时预报

@Composable
private fun HourlyForecastCard(
    hourly: List<WeatherRepository.HourlyPoint>,
    description: String,
) {
    val minT = remember(hourly) { hourly.minOfOrNull { it.temp } ?: 0.0 }
    val maxT = remember(hourly) { hourly.maxOfOrNull { it.temp } ?: 1.0 }
    val span = (maxT - minT).coerceAtLeast(2.0)

    CdsCard(Modifier.fillMaxWidth(), padding = 0.dp) {
        Column(Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("24 小时预报", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                Text(
                    "${minT.roundToInt()}° ~ ${maxT.roundToInt()}°",
                    style = MonoTabularStyle.copy(fontSize = 12.sp, color = InkGray),
                )
            }
            if (description.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(description, fontSize = 12.sp, lineHeight = 17.sp, color = InkMid)
            }
            // 平滑温度趋势预览曲线（前 12 小时）
            val preview = remember(hourly) { hourly.take(12) }
            if (preview.size >= 3) {
                Spacer(Modifier.height(12.dp))
                val lineColor = AccentAmber
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp),
                ) {
                    val path = Path()
                    val stepX = size.width / (preview.size - 1)
                    val pts = preview.mapIndexed { i, p ->
                        val norm = ((p.temp - minT) / span).toFloat().coerceIn(0f, 1f)
                        Offset(i * stepX, size.height * (0.85f - norm * 0.7f))
                    }
                    path.moveTo(pts.first().x, pts.first().y)
                    for (i in 1 until pts.size) {
                        val prev = pts[i - 1]
                        val curr = pts[i]
                        val cx = (prev.x + curr.x) / 2f
                        path.cubicTo(cx, prev.y, cx, curr.y, curr.x, curr.y)
                    }
                    drawPath(
                        path = path,
                        brush = Brush.horizontalGradient(
                            listOf(lineColor.copy(alpha = 0.9f), lineColor.copy(alpha = 0.45f)),
                        ),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawCircle(
                        color = lineColor,
                        radius = 3.5.dp.toPx(),
                        center = pts.first(),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(hourly) { item ->
                val bg = if (item.isNow) AccentAmber.copy(alpha = if (IsDark) 0.18f else 0.12f)
                else if (IsDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.03f)
                val borderCol = if (item.isNow) AccentAmber.copy(alpha = 0.55f) else Hairline.copy(alpha = 0.5f)
                Column(
                    Modifier
                        .width(56.dp)
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .background(bg)
                        .border(0.6.dp, borderCol, RoundedCornerShape(CdsRadius.lg))
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        item.hourLabel,
                        fontSize = 11.sp,
                        fontWeight = if (item.isNow) FontWeight.Bold else FontWeight.Medium,
                        color = if (item.isNow) AccentAmber else InkMid,
                        maxLines = 1,
                    )
                    Icon(
                        weatherIconFor(item.code),
                        contentDescription = item.desc,
                        tint = weatherToneColor(item.code),
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        if (item.rainProb >= 10) "${item.rainProb}%" else item.desc.take(2),
                        fontSize = 10.sp,
                        color = if (item.rainProb >= 10) CdsRole.info else InkGray,
                        maxLines = 1,
                    )
                    Text(
                        "${item.temp.roundToInt()}°",
                        style = MonoTabularStyle.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkDark,
                        ),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

// ================================================================ 5. 未来 7 天预报

@Composable
private fun DailyForecastCard(
    daily: List<WeatherRepository.DailyPoint>,
    currentTemp: Double,
    onTapDay: () -> Unit,
) {
    val weekMin = remember(daily) { daily.minOfOrNull { it.tempMin } ?: 0 }
    val weekMax = remember(daily) { daily.maxOfOrNull { it.tempMax } ?: 1 }
    val weekSpan = (weekMax - weekMin).coerceAtLeast(1).toFloat()
    var expandedDate by remember { mutableStateOf<String?>(null) }

    CdsCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("未来 ${daily.size} 天预报", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            Text("点击展开当日详情", fontSize = 11.sp, color = InkGray)
        }
        Spacer(Modifier.height(10.dp))

        daily.forEachIndexed { idx, day ->
            val expanded = expandedDate == day.date
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.md))
                    .clickable {
                        onTapDay()
                        expandedDate = if (expanded) null else day.date
                    }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        day.dayLabel,
                        fontSize = 13.sp,
                        fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium,
                        color = if (idx == 0) AccentAmber else InkDark,
                        modifier = Modifier.width(66.dp),
                        maxLines = 1,
                    )
                    Icon(
                        weatherIconFor(day.code),
                        contentDescription = day.desc,
                        tint = weatherToneColor(day.code),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        if (day.rainProb >= 15) "${day.rainProb}%" else "",
                        fontSize = 10.5.sp,
                        color = CdsRole.info,
                        modifier = Modifier.width(28.dp),
                        maxLines = 1,
                    )
                    Text(
                        "${day.tempMin}°",
                        style = MonoTabularStyle.copy(fontSize = 12.5.sp, color = InkGray),
                        modifier = Modifier.width(30.dp),
                    )
                    // 温度区间进度条
                    val startFrac = ((day.tempMin - weekMin) / weekSpan).coerceIn(0f, 1f)
                    val endFrac = ((day.tempMax - weekMin) / weekSpan).coerceIn(startFrac + 0.06f, 1f)
                    val nowFrac = if (idx == 0) ((currentTemp.toFloat() - weekMin) / weekSpan).coerceIn(startFrac, endFrac) else null
                    val trackColor = if (IsDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
                    val coolColor = Color(0xFF56B4E9)
                    val warmColor = AccentAmber
                    Canvas(
                        Modifier
                            .weight(1f)
                            .height(8.dp),
                    ) {
                        val h = 5.dp.toPx()
                        val y = (size.height - h) / 2f
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(0f, y),
                            size = Size(size.width, h),
                            cornerRadius = CornerRadius(h / 2f, h / 2f),
                        )
                        val leftX = size.width * startFrac
                        val rightX = size.width * endFrac
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(coolColor, warmColor),
                                startX = 0f,
                                endX = size.width,
                            ),
                            topLeft = Offset(leftX, y),
                            size = Size((rightX - leftX).coerceAtLeast(h), h),
                            cornerRadius = CornerRadius(h / 2f, h / 2f),
                        )
                        if (nowFrac != null) {
                            drawCircle(
                                color = Color.White,
                                radius = 4.dp.toPx(),
                                center = Offset(size.width * nowFrac, size.height / 2f),
                            )
                            drawCircle(
                                color = AccentAmber,
                                radius = 2.2.dp.toPx(),
                                center = Offset(size.width * nowFrac, size.height / 2f),
                            )
                        }
                    }
                    Text(
                        "${day.tempMax}°",
                        style = MonoTabularStyle.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InkDark,
                        ),
                        modifier = Modifier.width(30.dp),
                    )
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(CdsMotion.base()) + expandVertically(CdsMotion.base()),
                    exit = fadeOut(CdsMotion.snap()) + shrinkVertically(CdsMotion.snap()),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(CdsRadius.md))
                            .background(if (IsDark) Color.White.copy(alpha = 0.045f) else Color.Black.copy(alpha = 0.03f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(day.desc, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = InkDark)
                        val meta = buildList {
                            if (day.rainProb > 0) add("降水 ${day.rainProb}%")
                            day.windSpeedKmh?.let { add("风速 ${WeatherRepository.beaufortScale(it)}") }
                            day.humidity?.let { add("湿度 ${it}%") }
                            if (day.sunrise.isNotBlank() && day.sunset.isNotBlank()) {
                                add("${day.sunrise}↑ ${day.sunset}↓")
                            }
                        }
                        Text(
                            meta.joinToString(" · ").ifBlank { "天气平稳" },
                            fontSize = 11.5.sp,
                            color = InkMid,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (idx < daily.lastIndex) {
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(Hairline.copy(alpha = 0.55f)))
            }
        }
    }
}

// ================================================================ 6. 气象指标 Bento 网格

private data class MetricCell(
    val title: String,
    val value: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val progress: Float? = null,
)

@Composable
private fun WeatherMetricsGrid(w: WeatherRepository.WeatherNow) {
    val cells = remember(w) {
        buildList {
            if (w.aqiChn != null) {
                val aqiColor = when {
                    w.aqiChn <= 50 -> CdsRole.success
                    w.aqiChn <= 100 -> Color(0xFFEAB308)
                    w.aqiChn <= 150 -> Color(0xFFF97316)
                    else -> CdsRole.danger
                }
                add(
                    MetricCell(
                        title = "空气质量 AQI",
                        value = "${w.aqiChn} ${w.aqiDesc}",
                        subtitle = w.pm25?.let { "PM2.5  ${it.roundToInt()} μg/m³" } ?: "国标空气质量指数",
                        icon = Icons.Rounded.Grain,
                        accent = aqiColor,
                        progress = (w.aqiChn / 200f).coerceIn(0.05f, 1f),
                    )
                )
            }
            w.apparentTemp?.let { at ->
                val diff = (at - w.temperature).roundToInt()
                add(
                    MetricCell(
                        title = "体感温度",
                        value = "${at.roundToInt()}°",
                        subtitle = when {
                            diff >= 2 -> "比实温偏暖 ${diff}°"
                            diff <= -2 -> "受风寒偏冷 ${-diff}°"
                            else -> "与实际气温相近"
                        },
                        icon = Icons.Rounded.Thermostat,
                        accent = AccentAmber,
                    )
                )
            }
            w.humidity?.let { hum ->
                add(
                    MetricCell(
                        title = "相对湿度",
                        value = "$hum%",
                        subtitle = when {
                            hum < 30 -> "空气干燥，注意补水"
                            hum <= 65 -> "湿度舒适宜人"
                            else -> "空气偏湿润"
                        },
                        icon = Icons.Rounded.WaterDrop,
                        accent = CdsRole.info,
                        progress = hum / 100f,
                    )
                )
            }
            w.windSpeedKmh?.let { ws ->
                add(
                    MetricCell(
                        title = "风速风向",
                        value = "${WeatherRepository.windDirectionLabel(w.windDirDeg)} ${WeatherRepository.beaufortScale(ws)}",
                        subtitle = "${String.format(Locale.US, "%.1f", ws)} km/h",
                        icon = Icons.Rounded.Air,
                        accent = Color(0xFF5EEAD4),
                    )
                )
            }
            if (w.uvIndex != null || w.uvDesc.isNotBlank()) {
                val uv = w.uvIndex ?: 0.0
                add(
                    MetricCell(
                        title = "紫外线指数",
                        value = if (w.uvIndex != null) "${uv.roundToInt()} ${w.uvDesc}" else w.uvDesc,
                        subtitle = when {
                            uv >= 6 -> "外出建议防晒"
                            uv >= 3 -> "中等强度，适度防护"
                            else -> "较弱，放心户外活动"
                        },
                        icon = Icons.Rounded.WbSunny,
                        accent = Color(0xFFF59E0B),
                        progress = if (w.uvIndex != null) (uv.toFloat() / 11f).coerceIn(0.06f, 1f) else null,
                    )
                )
            }
            w.visibilityKm?.let { vis ->
                add(
                    MetricCell(
                        title = "能见度",
                        value = "${String.format(Locale.US, "%.1f", vis)} km",
                        subtitle = if (vis >= 10) "视野非常通透" else if (vis >= 4) "视野良好" else "能见度偏低",
                        icon = Icons.Rounded.Visibility,
                        accent = InkMid,
                    )
                )
            }
            w.pressureHpa?.let { p ->
                add(
                    MetricCell(
                        title = "地面气压",
                        value = "$p hPa",
                        subtitle = if (p >= 1015) "气压偏高 · 天气稳定" else "常规气压区间",
                        icon = Icons.Rounded.Compress,
                        accent = InkMid,
                    )
                )
            }
        }
    }

    // 日出日落太阳弧卡（有数据时单独铺满宽行，视觉极具氛围感）
    if (w.sunrise.isNotBlank() && w.sunset.isNotBlank()) {
        SunArcCard(w.sunrise, w.sunset)
    }

    if (cells.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cells.chunked(2).forEach { pair ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { cell ->
                        MetricBentoCard(cell, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBentoCard(cell: MetricCell, modifier: Modifier = Modifier) {
    CdsCard(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(cell.icon, null, tint = cell.accent, modifier = Modifier.size(15.dp))
            Text(cell.title, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = InkMid, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            cell.value,
            style = MonoTabularStyle.copy(
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = InkDark,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (cell.progress != null) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(CdsRadius.pill))
                    .background(if (IsDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(cell.progress.coerceIn(0.05f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(CdsRadius.pill))
                        .background(cell.accent),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            cell.subtitle,
            fontSize = 11.sp,
            color = InkGray,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SunArcCard(sunrise: String, sunset: String) {
    val progress = remember(sunrise, sunset) {
        val riseMin = parseMinutes(sunrise)
        val setMin = parseMinutes(sunset)
        val nowMin = LocalTime.now().let { it.hour * 60 + it.minute }
        if (riseMin != null && setMin != null && setMin > riseMin) {
            ((nowMin - riseMin).toFloat() / (setMin - riseMin).toFloat()).coerceIn(0f, 1f)
        } else 0.5f
    }
    val sunColor = Color(0xFFF5A623)
    val horizonColor = Hairline

    CdsCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.WbTwilight, null, tint = sunColor, modifier = Modifier.size(16.dp))
                Text("日出与日落", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            }
            Text(
                when {
                    progress <= 0f -> "等待日出"
                    progress >= 1f -> "已日落"
                    else -> "日间 ${(progress * 100).roundToInt()}%"
                },
                style = MonoTabularStyle.copy(fontSize = 11.5.sp, color = InkGray),
            )
        }
        Spacer(Modifier.height(10.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(62.dp),
        ) {
            val padX = 16.dp.toPx()
            val baseY = size.height - 8.dp.toPx()
            val arcW = size.width - padX * 2f
            val arcH = size.height - 16.dp.toPx()
            // 地平线
            drawLine(
                color = horizonColor,
                start = Offset(0f, baseY),
                end = Offset(size.width, baseY),
                strokeWidth = 1.dp.toPx(),
            )
            // 完整半圆轨迹（弱）
            val fullPath = Path()
            val steps = 48
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val angle = PI * (1.0 - t)
                val x = padX + arcW * (0.5f + 0.5f * cos(angle).toFloat())
                val y = baseY - arcH * sin(angle).toFloat()
                if (i == 0) fullPath.moveTo(x, y) else fullPath.lineTo(x, y)
            }
            drawPath(
                path = fullPath,
                color = sunColor.copy(alpha = 0.22f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            // 已走过轨迹（高亮）
            if (progress > 0f) {
                val donePath = Path()
                val doneSteps = (steps * progress).roundToInt().coerceAtLeast(1)
                for (i in 0..doneSteps) {
                    val t = i.toFloat() / steps
                    val angle = PI * (1.0 - t)
                    val x = padX + arcW * (0.5f + 0.5f * cos(angle).toFloat())
                    val y = baseY - arcH * sin(angle).toFloat()
                    if (i == 0) donePath.moveTo(x, y) else donePath.lineTo(x, y)
                }
                drawPath(
                    path = donePath,
                    color = sunColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            // 当前太阳光点
            val curAngle = PI * (1.0 - progress)
            val sx = padX + arcW * (0.5f + 0.5f * cos(curAngle).toFloat())
            val sy = baseY - arcH * sin(curAngle).toFloat()
            drawCircle(color = sunColor.copy(alpha = 0.28f), radius = 9.dp.toPx(), center = Offset(sx, sy))
            drawCircle(color = sunColor, radius = 4.5.dp.toPx(), center = Offset(sx, sy))
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("日出 $sunrise", style = MonoTabularStyle.copy(fontSize = 12.sp, color = InkMid))
            Text("日落 $sunset", style = MonoTabularStyle.copy(fontSize = 12.sp, color = InkMid))
        }
    }
}

// ================================================================ 7. 生活指数

@Composable
private fun LifeTipsCard(tips: List<WeatherRepository.LifeTip>) {
    CdsCard(Modifier.fillMaxWidth()) {
        Text("生活建议", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tips.chunked(2).forEach { pair ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { tip ->
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(CdsRadius.lg))
                                .background(if (IsDark) Color.White.copy(alpha = 0.045f) else Color.Black.copy(alpha = 0.03f))
                                .padding(11.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(tip.title, fontSize = 11.5.sp, color = InkGray, maxLines = 1)
                                Text(
                                    tip.level,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AccentAmber,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                tip.detail,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = InkMid,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ================================================================ 8. 彩云 Token 设置弹窗

@Composable
private fun CaiyunTokenDialog(
    currentToken: String,
    currentSource: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(currentToken) { mutableStateOf(currentToken) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("天气数据源设置", color = InkDark, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "当前使用：${currentSource.ifBlank { "彩云天气" }}。留空时优先使用内置彩云测试源并在受限时自动切换 Open-Meteo；如需更稳定的分钟级降水与更高额度，可填入你在彩云开放平台（lbs.caiyunapp.com）申请的免费 Token。",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = InkMid,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .background(CdsSurface.s1)
                        .border(0.8.dp, CdsBorder.normal, RoundedCornerShape(CdsRadius.lg))
                        .padding(horizontal = CdsSpace.md),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (draft.isEmpty()) {
                        Text("可选：粘贴彩云天气 Token（留空用默认源）", fontSize = CdsType.bodySm, color = CdsText.disabled)
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        textStyle = TextStyle(color = CdsText.primary, fontSize = CdsType.bodySm),
                        cursorBrush = SolidColor(AccentAmber),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            CdsDialogButton("保存并刷新", onClick = { onSave(draft) }, variant = CdsButtonVariant.Primary)
        },
        dismissButton = {
            CdsDialogButton("取消", onClick = onDismiss)
        },
    )
}

private fun parseMinutes(hhmm: String): Int? {
    val parts = hhmm.split(":")
    if (parts.size < 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return h * 60 + m
}

private fun weatherIconFor(code: Int): ImageVector = when (code) {
    0 -> Icons.Rounded.WbSunny
    1, 2 -> Icons.Rounded.WbCloudy
    3, 45, 48 -> Icons.Rounded.Cloud
    in 51..67, in 80..82 -> Icons.Rounded.WaterDrop
    in 71..77, in 85..86 -> Icons.Rounded.Grain
    in 95..99 -> Icons.Rounded.Thunderstorm
    else -> Icons.Rounded.WbCloudy
}

private fun weatherToneColor(code: Int): Color = when (code) {
    0 -> Color(0xFFF5A623)
    1, 2 -> Color(0xFF7CA7E8)
    3, 45, 48 -> Color(0xFF9AA3B2)
    in 51..67, in 80..82 -> Color(0xFF4DA3FF)
    in 71..77, in 85..86 -> Color(0xFF9AD8FF)
    in 95..99 -> Color(0xFFA78BFA)
    else -> Color(0xFF7CA7E8)
}
