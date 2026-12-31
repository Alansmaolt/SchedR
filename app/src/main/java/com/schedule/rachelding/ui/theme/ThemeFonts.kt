package com.schedule.rachelding.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.schedule.rachelding.R

/** 点阵大数字字体（Doto Bold） */
val DotoFamily = FontFamily(Font(R.font.doto_bold, FontWeight.Bold))

/** 瑞士精密仪器数字字体（Barlow Semi Condensed Bold） */
val BarlowFamily = FontFamily(Font(R.font.barlow_bold, FontWeight.Bold))

/** 等宽工业微标签字体（Space Mono） */
val SpaceMonoFamily = FontFamily(
    Font(R.font.space_mono_regular, FontWeight.Normal),
    Font(R.font.space_mono_bold, FontWeight.Bold),
)

/** 精密等宽辅助标签字体（IBM Plex Mono） */
val PlexMonoFamily = FontFamily(
    Font(R.font.plex_mono_medium, FontWeight.Normal),
    Font(R.font.plex_mono_medium, FontWeight.Bold),
)

/** 数字展示字体模式：点阵工业 / 瑞士仪器（照抄 youwu） */
enum class AppFontStyle(val stored: String, val label: String) {
    DotMatrix("dot", "点阵工业"),
    Normal("normal", "瑞士仪器");

    companion object {
        fun of(stored: String?): AppFontStyle = entries.firstOrNull { it.stored == stored } ?: Normal
    }
}

val MonoFamily: FontFamily
    get() = if (ThemePreference.isSwissTheme) PlexMonoFamily else SpaceMonoFamily

val MonoTabularStyle: TextStyle
    get() = TextStyle(fontFamily = MonoFamily, fontFeatureSettings = "tnum")

/** 动态展示数字字体：随用户「字体模式」偏好在点阵字体与瑞士工业数字间切换 */
val HeroDigitFamily: FontFamily
    get() = if (ThemePreference.fontStyle == AppFontStyle.DotMatrix) DotoFamily else BarlowFamily

/** 主题风格（BackdropTheme）在个性化设置里的可选列表项版本 */
enum class AtmosphereVariant {
    Hero, Calm, ServiceWater, ServiceShower
}
