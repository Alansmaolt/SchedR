package com.schedule.rachelding.ui.study

import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsBrand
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
 *   服务器显示连接情况与登录方式，日志显示运行记录。
 */
@Composable
internal fun ServerInfoPage(
    probing: Boolean,
    probe: UrpRepository.ServerProbe?,
    config: UrpRepository.ServerConfig?,
    /** 验证码服务探测结果（私有版有；公开版恒 null） */
    captcha: com.schedule.rachelding.privonly.CaptchaProbe? = null,
    /** 验证码服务配置：地址 / 打码 token / 超时（公开版恒 null） */
    captchaEndpoint: com.schedule.rachelding.privonly.CaptchaEndpoint? = null,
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
                    .clip(RoundedCornerShape(CdsRadius.panel))
                    .background(CdsBrand.fill.copy(alpha = 0.08f))
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (probing) BrandGreen else InkGray)
                )
                Spacer(Modifier.width(CdsSpace.sm))
                Text(
                    if (probing) {
                        "显示上次数据 · 正在刷新…"
                    } else {
                        "上次数据 · ${fmtTime(cacheAt)}"
                    },
                    fontSize = CdsType.caption,
                    color = BrandGreen,
                    modifier = Modifier.weight(1f),
                )
                if (!probing) {
                    Text(
                        "刷新",
                        fontSize = CdsType.caption,
                        fontWeight = FontWeight.Medium,
                        color = BrandGreen,
                        modifier = Modifier
                            .clip(RoundedCornerShape(CdsRadius.lg))
                            .clickable { onRefresh() }
                            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.hairline),
                    )
                }
            }
            Spacer(Modifier.height(CdsSpace.md))
        }
        // ══ 0. 诊断（仅在 教务请求真的出错时出现）═══════════════
        if (diag.isNotBlank()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(CdsPalette.studyErrorBannerBgRed.copy(alpha = 0.08f))
                    .padding(CdsSpace.md),
            ) {
                Text(
                    "调用失败",
                    fontSize = CdsType.caption,
                    fontWeight = FontWeight.SemiBold,
                    color = CdsPalette.studyCatalogCardFgRed,
                )
                Spacer(Modifier.height(CdsSpace.xs))
                Text(
                    diag.trim(),
                    fontSize = CdsType.caption,
                    lineHeight = 15.sp,
                    color = InkMid,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.height(CdsSpace.md))
        }
        // ══ 1. 教务服务器 ═══════════════════════════════════════
        SectionHeader(
            icon = CdsIcons.Language,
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
        Spacer(Modifier.height(CdsSpace.sm))

        if (probe != null && probe.ok) {
            ConfRow("总耗时", probe.totalMs.toString() + " ms")
            Spacer(Modifier.height(CdsSpace.sm))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
            ) {
                StatBox("状态", probe.status.toString(), "HTTP", Modifier.weight(1f))
                StatBox("响应", fmtBytes(probe.bytes), "大小", Modifier.weight(1f))
            }
        } else if (!probing) {
            EmptyBox(probe?.error?.ifBlank { "服务器不可达" } ?: "尚未探测")
        }

        Spacer(Modifier.height(CdsSpace.lg))

        // ══ 2. 验证码服务 ══════════════════════════════════════
        SectionHeader(
            icon = CdsIcons.Dns,
            title = "验证码服务",
            subtitle = when {
                captcha == null -> "未接入"
                !captcha.reachable -> captcha.detail.ifBlank { "不可达" }
                else -> "${captcha.base.removePrefix("https://").removePrefix("http://")} · ${captcha.ms}ms"
            },
            status = when {
                captcha == null -> StatusDot.IDLE
                captcha.reachable && captcha.ok -> StatusDot.GOOD
                else -> StatusDot.BAD
            },
            onRefresh = onRefresh,
        )
        Spacer(Modifier.height(CdsSpace.sm))

        if (captcha != null && captcha.reachable) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
            ) {
                StatBox("状态", if (captcha.ok) "正常" else "异常", "health", Modifier.weight(1f))
                StatBox("延迟", "${captcha.ms} ms", "往返", Modifier.weight(1f))
            }
            if (captcha.detail.isNotBlank()) {
                Spacer(Modifier.height(CdsSpace.xs))
                EmptyBox(captcha.detail)
            }
        } else if (captcha != null) {
            EmptyBox(captcha.detail.ifBlank { "验证码服务不可达" })
        } else {
            EmptyBox("未接入验证码服务")
        }

        Spacer(Modifier.height(CdsSpace.lg))

        // ══ 3. 服务端性能（服务端未提供时显示待接入）════════════
        SectionHeader(
            icon = CdsIcons.Memory,
            title = "服务端性能",
            subtitle = "待接入",
            status = StatusDot.IDLE,
        )
        Spacer(Modifier.height(CdsSpace.sm))
        EmptyBox("服务端未提供性能接口（需要 GET /metrics）")

        Spacer(Modifier.height(CdsSpace.lg))

        // ══ 4. 配置 ═════════════════════════════════════════════
        SectionHeader(
            icon = CdsIcons.Storage,
            title = "配置",
            subtitle = "",
            status = StatusDot.IDLE,
        )
        Spacer(Modifier.height(CdsSpace.sm))

        if (config != null && config.error.isBlank()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(InkDark.copy(alpha = 0.035f))
                    .padding(CdsSpace.md),
            ) {
                ConfRow("教务地址", config.urpBase)
                ConfRow("验证码接口", stripBase(config.urpCaptcha, config.urpBase))
                ConfRow("登录接口", stripBase(config.urpLogin, config.urpBase))
                ConfRow("成绩接口", stripBase(config.urpScore, config.urpBase))
                ConfRow("课表接口", stripBase(config.urpSchedule, config.urpBase))
                ConfRow("登录方式", if (captchaEndpoint != null) "自动识别验证码，失败回落手动" else "手动输入验证码")
                ConfRow("后台轮询", "会话过期时自动重新登录")
                if (captchaEndpoint != null) {
                    ConfRow("验证码服务", captchaEndpoint.base)
                    ConfRow("服务 Token", captchaEndpoint.tokenMasked)
                    ConfRow("超时", "${captchaEndpoint.timeoutSec} 秒")
                }
                ConfRow("Cookie", if (config.hasCookies) "已落盘" else "无")
                ConfRow("会话 TTL", "${config.ttlMinutes} 分钟（固定超时）")
                ConfRow("时区", "${config.timezone}（${config.utcOffset}）")
            }
        } else if (config != null) {
            EmptyBox("读取配置失败：${config.error}")
        } else {
            EmptyBox("尚未读取配置")
        }

    }
}

/** 把 URL 里的基址部分去掉，只留路径（配置清单更紧凑）。 */
private fun stripBase(url: String, base: String): String {
    if (base.isNotBlank() && url.startsWith(base)) return url.removePrefix(base)
    val u = url.removePrefix("http://").removePrefix("https://")
    val slash = u.indexOf('/')
    return if (slash >= 0) u.substring(slash) else u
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
        StatusDot.GOOD -> CdsPalette.studyPollWindowSectFgGreen
        StatusDot.WARN -> CdsPalette.studyPollWindowSectFgAmber
        StatusDot.BAD -> CdsPalette.studyCatalogCardFgRed
        StatusDot.BUSY -> BrandGreen
        StatusDot.IDLE -> InkGray
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(CdsRadius.panel))
                .background(BrandGreenSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = BrandGreen, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(CdsSpace.sm))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = CdsType.body, fontWeight = FontWeight.Medium, color = InkDark)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(CdsSpace.hairline))
                Text(
                    subtitle,
                    fontSize = CdsType.caption,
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
            Spacer(Modifier.width(CdsSpace.sm))
            Text(
                "刷新",
                fontSize = CdsType.caption,
                color = BrandGreen,
                modifier = Modifier
                    .clip(RoundedCornerShape(CdsRadius.lg))
                    .clickable { onRefresh() }
                    .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.hairline),
            )
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, caption: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(CdsRadius.panel))
            .background(InkDark.copy(alpha = 0.035f))
            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.sm),
    ) {
        Text(label, fontSize = CdsType.caption, color = InkGray, maxLines = 1)
        Spacer(Modifier.height(CdsSpace.hairline))
        Text(value, fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark, maxLines = 1)
        if (caption.isNotBlank()) {
            Text(caption, fontSize = CdsType.caption, color = InkGray, maxLines = 1)
        }
    }
}

@Composable
private fun EmptyBox(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(InkDark.copy(alpha = 0.035f))
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
    ) {
        Text(text, fontSize = CdsType.caption, color = InkGray)
    }
}

@Composable
private fun ConfRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = CdsSpace.hairline), verticalAlignment = Alignment.Top) {
        Text(label, fontSize = CdsType.caption, color = InkGray, modifier = Modifier.width(78.dp))
        Text(value, fontSize = CdsType.caption, lineHeight = 14.sp, color = InkMid, modifier = Modifier.weight(1f))
    }
}

// ── 小工具 ───────────────────────────────────────────────────────────────

private fun fmtBytes(b: Long): String = when {
    b <= 0 -> "—"
    b < 1024 -> "${b}B"
    b < 1024 * 1024 -> "%.1fKB".format(b / 1024.0)
    else -> "%.1fMB".format(b / (1024.0 * 1024.0))
}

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
            .clip(RoundedCornerShape(CdsRadius.md))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.hairline),
    ) {
        Text(text, fontSize = CdsType.caption, color = color, fontWeight = FontWeight.Medium)
    }
}
