package com.aggapp.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsFill
import com.schedule.rachelding.ui.theme.cds.CdsOn
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText

/**
 * 配色整体交给 CDS：颜色令牌是动态 get()，明暗自动翻转，
 * 所以这里只需要一套 scheme，不用再写 Light/Dark 两份。
 *
 * ★ 必须是函数，不能是顶层 val —— CdsText.primary / CdsSurface.s2 这些 getter
 *   读的是当时的主题极性，写成 val 只在类加载时求值一次（那时还是浅色），
 *   深色模式下全页文字就成了纯黑、按钮底成了白块（快递「我的」页实测）。
 */
private fun cdsScheme() = lightColorScheme(
    primary = CdsBrand.fill,
    onPrimary = CdsBrand.onFill,
    primaryContainer = CdsBrand.soft,
    onPrimaryContainer = CdsBrand.onSoft,
    secondary = CdsFill.accent,
    onSecondary = com.schedule.rachelding.ui.theme.AccentOnColor,
    secondaryContainer = CdsBrand.soft,
    onSecondaryContainer = CdsBrand.onSoft,
    tertiary = CdsRole.warning,
    onTertiary = CdsOn.warning,
    tertiaryContainer = CdsRole.warningSoft,
    error = CdsRole.danger,
    errorContainer = CdsRole.dangerSoft,
    background = CdsSurface.s0,
    onBackground = CdsText.primary,
    surface = CdsSurface.s2,
    onSurface = CdsText.primary,
    surfaceVariant = CdsSurface.s1,
    onSurfaceVariant = CdsText.secondary,
    outline = CdsText.muted,
    // M3 1.4 的 Card / Surface 默认取 surfaceContainer*，不补这些会从 primary 派生出发紫的底
    surfaceContainerLowest = CdsSurface.s0,
    surfaceContainerLow = CdsSurface.s1,
    surfaceContainer = CdsSurface.s1,
    surfaceContainerHigh = CdsSurface.s2,
    surfaceContainerHighest = CdsSurface.s3,
    surfaceDim = CdsSurface.s0,
    surfaceBright = CdsSurface.s3,
    inverseSurface = CdsText.primary,
    inverseOnSurface = CdsSurface.s0,
)

/** 重构后圆角体系：大卡 24dp，中卡 16dp，胶囊 full */
val CardShapeLarge = RoundedCornerShape(24.dp)
val CardShapeMedium = RoundedCornerShape(16.dp)

@Composable
fun AggTheme(content: @Composable () -> Unit) {
    // 配色与圆角都跟 SchedR 的 CDS 走（明暗由 CDS 的 IsDark 决定，跟主 App 设置一致）
    MaterialTheme(
        colorScheme = cdsScheme(),
        shapes = MaterialTheme.shapes.copy(
            large = RoundedCornerShape(CdsRadius.xl),
            medium = RoundedCornerShape(CdsRadius.md),
        ),
    ) {
        // 这些页面外层是 Box 不是 Surface，没有地方给 LocalContentColor：
        // 不显式提供的话，所有「没写 color 的 Text」会继承 Compose 默认的纯黑，
        // 深色模式下就是黑字配黑底（「取件码提醒」那几行就是这么来的）。
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides CdsText.primary,
            content = content,
        )
    }
}
