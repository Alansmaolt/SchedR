package com.schedule.rachelding.ui.study

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.UrpRepository
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.BrandGreenSoft
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid

/**
 * 「服务器」分类页 —— 独立于轮询设置的一块。
 *
 * 原来服务器信息混在轮询面板里，信息一多就挤。
 * 现在拆成两个 tab：
 *   服务器 —— 教务延迟分段、OCR 服务健康、性能指标、配置清单
 *   日志   —— 只放运行日志与统计
 *
 * ── 性能指标的现状 ──────────────────────────────────────────────
 * 服务端目前只有 /health 与 /stats，没有 /metrics，
 * 所以 CPU / 内存 / 磁盘 / 网络 这几项显示「待接入」。
 * 一旦服务端加了接口，这里的卡片会自动填上真实数字，
 * 不需要改界面代码 —— 判断依据是 OcrStatus.perfAvailable。
 */
@Composable
internal fun ServerInfoPage(
    probing: Boolean,
    probe: UrpRepository.ServerProbe?,
    config: UrpRepository.ServerConfig?,
    ocr: UrpRepository.OcrStatus?,
    diag: String = "",
    /** 当前数据是否来自本地缓存（还没刷新完） */
    fromCache: Boolean = false,
    /** 缓存写入时间（ms） */
    cacheAt: Long = 0L,
    onRefresh: () -> Unit,
) {
    // ★ 不要在这里加 verticalScroll。
    //
    //   外层 ScorePollPage 的内容区已经是
    //       Column(Modifier.weight(1f).verticalScroll(...))
    //   如果这里再套一个 verticalScroll，内层滚动容器在测量时
    //   拿不到有界高度，子项会被裁掉 —— 表现就是「只显示一部分，
    //   下面大片空白」。
    //   滚动交给外层一个容器统一负责。
    Column(
        Modifier.fillMaxWidth(),
    ) {
        // ══ 数据来源提示 ══════════════════════════════════════════
        // 显示「缓存 / 实时」，让用户知道现在看到的是旧数据还是新的。
        // 没有这条，用户分不清「这是刚测的还是上次的」。
        if (fromCache && cacheAt > 0L) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x14174B8E))
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (probing) BrandGreen else InkGray)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    if (probing) {
                        "显示上次数据 · 正在刷新…"
                    } else {
                        "上次数据 · ${fmtTime(cacheAt)}"
                    },
                    fontSize = 10.sp,
                    color = BrandGreen,
                    modifier = Modifier.weight(1f),
                )
                if (!probing) {
                    Text(
                        "刷新",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = BrandGreen,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onRefresh() }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        // ══ 0. 诊断（仅在 Python 侧真的出错时出现）═══════════════
        // 这一段是给「全都显示不可达」这种情况用的：
        // 没有它，Chaquopy 起不来、模块导入失败、方法不存在
        // 在界面上长得一模一样，只能靠猜。
        if (diag.isNotBlank()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x14D14343))
                    .padding(12.dp),
            ) {
                Text(
                    "调用失败",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFD14343),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    diag.trim(),
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = InkMid,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.height(14.dp))
        }
        // ══ 1. 教务服务器 ═══════════════════════════════════════
        SectionHeader(
            icon = Icons.Outlined.Language,
            title = "教务服务器",
            subtitle = if (probing) "探测中…" else (probe?.server?.ifBlank { "未探测" } ?: "未探测"),
            status = when {
                probing -> StatusDot.BUSY
                probe?.ok == true -> StatusDot.GOOD
                probe == null -> StatusDot.IDLE
                else -> StatusDot.BAD
            },
            onRefresh = onRefresh,
        )
        Spacer(Modifier.height(8.dp))

        if (probe != null && probe.ok) {
            LatencyChart(probe)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                StatBox("状态", probe.status.toString(), "HTTP", Modifier.weight(1f))
                StatBox("响应", fmtBytes(probe.bytes), "大小", Modifier.weight(1f))
                StatBox("重定向", "${probe.hops}", "次", Modifier.weight(1f))
            }
        } else if (!probing) {
            EmptyBox(probe?.error?.ifBlank { "服务器不可达" } ?: "尚未探测")
        }

        Spacer(Modifier.height(16.dp))

        // ══ 2. OCR 服务 ═════════════════════════════════════════
        SectionHeader(
            icon = Icons.Outlined.Dns,
            title = "OCR 服务",
            subtitle = when {
                ocr == null -> "未探测"
                !ocr.reachable -> ocr.healthErr.ifBlank { "不可达" }
                else -> "${ocr.base} · ${ocr.healthMs}ms"
            },
            status = when {
                ocr == null -> StatusDot.IDLE
                ocr.reachable && ocr.healthOk -> StatusDot.GOOD
                else -> StatusDot.BAD
            },
        )
        Spacer(Modifier.height(8.dp))

        if (ocr != null && ocr.reachable) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                StatBox("样本", "${ocr.totalSamples}", "累计", Modifier.weight(1f))
                StatBox("今日", "${ocr.samplesToday}", "新增", Modifier.weight(1f))
                StatBox("识别率", "%.1f%%".format(ocr.ok4Rate), "4位全中", Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                StatBox("自动准确率", "%.1f%%".format(ocr.autoAccuracy), "${ocr.autoLabeled} 标注", Modifier.weight(1f))
                StatBox("手动准确率", "%.1f%%".format(ocr.manualAccuracy), "${ocr.manualLabeled} 标注", Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                StatBox("连接池", ocr.pool.ifBlank { "—" }, "keep-alive", Modifier.weight(1f))
                StatBox("会话", "${ocr.sessions}", "活跃", Modifier.weight(1f))
                StatBox("超时", "${ocr.timeout}s", "单次", Modifier.weight(1f))
            }
        } else if (ocr != null) {
            EmptyBox(ocr.healthErr.ifBlank { "OCR 服务不可达" })
        }

        Spacer(Modifier.height(16.dp))

        // ══ 3. 服务端性能（服务端未提供时显示待接入）════════════
        SectionHeader(
            icon = Icons.Outlined.Memory,
            title = "服务端性能",
            subtitle = if (ocr?.perfAvailable == true) "实时" else "待接入",
            status = when {
                ocr?.perfAvailable == true -> StatusDot.GOOD
                else -> StatusDot.IDLE
            },
        )
        Spacer(Modifier.height(8.dp))

        if (ocr?.perfAvailable == true) {
            // 有真实数据就画。
            // CPU 是「已用 / 限额」的百分比（限额可为 200% 表示 2 核）。
            // 内存/磁盘用自适应单位，避免 595293 MiB 这种难读的数字。
            val cpuUsed = ocr.cpuPercent ?: 0.0
            val cpuLimit = ocr.cpuLimitPercent?.takeIf { it > 0 } ?: 100.0
            GaugeRow(
                icon = Icons.Outlined.Memory,
                label = "CPU",
                used = cpuUsed,
                limit = cpuLimit,
                unit = "%",
                fraction = (cpuUsed / cpuLimit).toFloat(),
                digits = 2,
            )
            Spacer(Modifier.height(7.dp))

            val memUsed = ocr.memUsedMb ?: 0.0
            val memLimit = ocr.memLimitMb?.takeIf { it > 0 } ?: 1024.0
            val memScale = pickScale(memLimit)
            GaugeRow(
                icon = Icons.Outlined.Memory,
                label = "内存",
                used = memUsed / memScale.first,
                limit = memLimit / memScale.first,
                unit = memScale.second,
                fraction = (memUsed / memLimit).toFloat(),
                digits = 1,
            )
            Spacer(Modifier.height(7.dp))

            val diskUsed = ocr.diskUsedMb ?: 0.0
            val diskLimit = ocr.diskLimitMb?.takeIf { it > 0 } ?: 1024.0
            val diskScale = pickScale(diskLimit)
            GaugeRow(
                icon = Icons.Outlined.Storage,
                label = "磁盘",
                used = diskUsed / diskScale.first,
                limit = diskLimit / diskScale.first,
                unit = diskScale.second,
                fraction = (diskUsed / diskLimit).toFloat(),
                digits = 1,
            )
            Spacer(Modifier.height(7.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                StatBox("下行", fmtNet(ocr.netDownMb), "", Modifier.weight(1f))
                StatBox("上行", fmtNet(ocr.netUpMb), "", Modifier.weight(1f))
                StatBox("运行", fmtUptime(ocr.uptimeSeconds), "", Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                StatBox("版本", ocr.version.ifBlank { "—" }, "服务端", Modifier.weight(1f))
                StatBox(
                    "CPU 限额",
                    "%.1f 核".format((ocr.cpuLimitPercent ?: 100.0) / 100.0),
                    "",
                    Modifier.weight(1f),
                )
                StatBox(
                    "内存余量",
                    fmtNet(((ocr.memLimitMb ?: 0.0) - (ocr.memUsedMb ?: 0.0))),
                    "",
                    Modifier.weight(1f),
                )
            }
        } else {
            PendingBox(
                text = ocr?.perfErr?.ifBlank { "服务端未提供性能接口" }
                    ?: "服务端未提供性能接口",
                hint = "需要服务端新增 GET /metrics，返回 cpu_percent、mem_used_mb、" +
                    "mem_limit_mb、disk_used_mb、net_down_mb、uptime_seconds 等字段。",
            )
        }

        Spacer(Modifier.height(16.dp))

        // ══ 4. 配置清单 ═════════════════════════════════════════
        SectionHeader(
            icon = Icons.Outlined.Storage,
            title = "配置",
            subtitle = "",
            status = StatusDot.IDLE,
        )
        Spacer(Modifier.height(8.dp))

        if (config != null && config.error.isBlank()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(InkDark.copy(alpha = 0.035f))
                    .padding(12.dp),
            ) {
                ConfRow("教务地址", config.urpBase)
                ConfRow("验证码接口", "/img/captcha.jpg")
                ConfRow("登录接口", "/j_spring_security_check")
                ConfRow("成绩接口", stripBase(config.urpScore, config.urpBase))
                ConfRow("课表接口", stripBase(config.urpSchedule, config.urpBase))

                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Hairline))

                ConfRow("OCR 地址", ocr?.base?.ifBlank { config.ocrBase } ?: config.ocrBase)
                ConfRow("OCR Token", ocr?.tokenMasked?.ifBlank { config.ocrTokenMasked } ?: config.ocrTokenMasked)
                ConfRow("OCR 阈值", "置信度 ≥ %.2f".format(config.ocrMinConf))

                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Hairline))

                ConfRow("Python", config.pythonVersion)
                ConfRow("Cookie", if (config.hasCookies) "已落盘" else "无")
                ConfRow("会话 TTL", "${config.ttlMinutes} 分钟（固定超时）")
                ConfRow("时区", "${config.timezone} (${config.utcOffset})")

                if (ocr != null && ocr.serverTime.isNotBlank()) {
                    ConfRow("服务器时间", ocr.serverTime)
                }
            }
        } else if (config != null) {
            EmptyBox("读取配置失败：${config.error}")
        }
    }
}

// ────────────────────────────────────────────────────────────────────────

private enum class StatusDot { GOOD, WARN, BAD, BUSY, IDLE }

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    status: StatusDot,
    onRefresh: (() -> Unit)? = null,
) {
    val color = when (status) {
        StatusDot.GOOD -> Color(0xFF34A853)
        StatusDot.WARN -> Color(0xFFE8A33D)
        StatusDot.BAD -> Color(0xFFD14343)
        StatusDot.BUSY -> BrandGreen
        StatusDot.IDLE -> InkGray
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(BrandGreenSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = BrandGreen, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = InkDark)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    fontSize = 10.sp,
                    color = InkGray,
                    maxLines = 1,
                )
            }
        }
        if (status == StatusDot.BUSY) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.5.dp,
                color = color,
            )
        } else {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        }
        if (onRefresh != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                "刷新",
                fontSize = 11.sp,
                color = BrandGreen,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onRefresh() }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/**
 * 分段延迟图。
 *
 * 四段按真实毫秒等比画条，最后一行给合计。
 * 一眼能看出「慢在哪一段」：DNS 慢是运营商，首字节慢是教务服务端。
 */
@Composable
private fun LatencyChart(probe: UrpRepository.ServerProbe) {
    val segs = listOf(
        Triple("DNS", probe.dnsMs, BrandGreen),
        Triple("TCP", probe.tcpMs, Color(0xFF5B8DEF)),
        Triple("TLS", probe.tlsMs, Color(0xFF9C6ADE)),
        Triple("首字节", probe.ttfbMs, Color(0xFFE8A33D)),
    )
    val maxVal = segs.map { it.second }.filter { it > 0 }.maxOrNull() ?: 1L

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(InkDark.copy(alpha = 0.035f))
            .padding(12.dp),
    ) {
        segs.forEach { (label, ms, color) ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, fontSize = 9.sp, color = InkGray, modifier = Modifier.width(36.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(InkDark.copy(alpha = 0.05f)),
                ) {
                    if (ms > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth((ms.toFloat() / maxVal).coerceIn(0.03f, 1f))
                                .height(5.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(color)
                        )
                    }
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    if (ms >= 0) "${ms}ms" else "—",
                    fontSize = 9.sp,
                    color = InkMid,
                    modifier = Modifier.width(40.dp),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("合计", fontSize = 9.sp, color = InkGray, modifier = Modifier.width(36.dp))
            Spacer(Modifier.weight(1f))
            Text(
                "${probe.totalMs}ms",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
            )
        }
    }
}

/** 数值块：大数字 + 小标签。 */
@Composable
private fun StatBox(label: String, value: String, caption: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(InkDark.copy(alpha = 0.035f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(label, fontSize = 9.sp, color = InkGray, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkDark, maxLines = 1)
        if (caption.isNotBlank()) {
            Text(caption, fontSize = 9.sp, color = InkGray, maxLines = 1)
        }
    }
}

/** 带进度条的指标行。 */
@Composable
private fun GaugeRow(
    icon: ImageVector,
    label: String,
    used: Double,
    limit: Double,
    unit: String,
    fraction: Float,
    digits: Int = 1,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(InkDark.copy(alpha = 0.035f))
            .padding(horizontal = 11.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = InkGray, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 10.sp, color = InkMid, modifier = Modifier.weight(1f))
            Text(
                "%.${digits}f / %.${digits}f %s".format(used, limit, unit),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = InkDark,
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(InkDark.copy(alpha = 0.06f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0.005f, 1f))
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        when {
                            fraction > 0.85f -> Color(0xFFD14343)
                            fraction > 0.6f -> Color(0xFFE8A33D)
                            else -> BrandGreen
                        }
                    )
            )
        }
    }
}

/** 「待接入」提示框。 */
@Composable
private fun PendingBox(text: String, hint: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(InkDark.copy(alpha = 0.025f))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(InkGray))
            Spacer(Modifier.width(7.dp))
            Text(text, fontSize = 11.sp, color = InkMid)
        }
        Spacer(Modifier.height(5.dp))
        Text(hint, fontSize = 9.sp, lineHeight = 13.sp, color = InkGray)
    }
}

@Composable
private fun EmptyBox(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(InkDark.copy(alpha = 0.035f))
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Text(text, fontSize = 11.sp, color = InkGray)
    }
}

@Composable
private fun ConfRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
        Text(label, fontSize = 10.sp, color = InkGray, modifier = Modifier.width(78.dp))
        Text(value, fontSize = 10.sp, lineHeight = 14.sp, color = InkMid, modifier = Modifier.weight(1f))
    }
}

// ── 小工具 ───────────────────────────────────────────────────────────────

private fun fmtBytes(b: Long): String = when {
    b <= 0 -> "—"
    b < 1024 -> "${b}B"
    b < 1024 * 1024 -> "%.1fKB".format(b / 1024.0)
    else -> "%.1fMB".format(b / (1024.0 * 1024.0))
}

private fun fmtUptime(sec: Double?): String {
    if (sec == null || sec < 0) return "—"
    val s = sec.toLong()
    val h = s / 3600
    val m = (s % 3600) / 60
    return when {
        h > 24 -> "${h / 24}天${h % 24}h"
        h > 0 -> "${h}h${m}m"
        m > 0 -> "${m}m${s % 60}s"
        else -> "${s}s"
    }
}

/**
 * 按量级选单位。
 *
 * 服务端给的都是 MiB，但磁盘 595293 MiB 直接显示会难以阅读。
 * 这里统一换算：< 1024 用 MiB，< 1024*1024 用 GiB，更大用 TiB。
 * 返回 (除数, 单位名)。
 */
private fun pickScale(mb: Double): Pair<Double, String> = when {
    mb < 1024 -> 1.0 to "MiB"
    mb < 1024.0 * 1024 -> 1024.0 to "GiB"
    else -> (1024.0 * 1024) to "TiB"
}

/** 网络流量自适应单位（输入 MiB）。 */
private fun fmtNet(mb: Double?): String {
    if (mb == null || mb < 0) return "—"
    return when {
        mb < 1 -> "%.0f KiB".format(mb * 1024)
        mb < 1024 -> "%.1f MiB".format(mb)
        mb < 1024.0 * 1024 -> "%.2f GiB".format(mb / 1024)
        else -> "%.2f TiB".format(mb / (1024.0 * 1024))
    }
}

private fun stripBase(full: String, base: String): String =
    if (base.isNotBlank() && full.startsWith(base)) full.removePrefix(base) else full

/** 时间戳 → 「MM-dd HH:mm」，用于「上次数据」标注。 */
private fun fmtTime(ts: Long): String = runCatching {
    java.time.Instant.ofEpochMilli(ts)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"))
}.getOrDefault("—")

/** 小圆角徽章（本文件自用）。 */
@Composable
private fun Badge(text: String, color: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, fontSize = 9.sp, color = color, fontWeight = FontWeight.Medium)
    }
}
