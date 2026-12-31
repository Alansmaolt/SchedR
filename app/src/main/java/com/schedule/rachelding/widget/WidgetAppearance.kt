package com.schedule.rachelding.widget

import android.content.Context

import com.schedule.rachelding.R

/**
 * 小组件外观设置：**只有深浅**。
 *
 * 为什么小组件需要独立的深浅色设置：
 * 小组件用 RemoteViews + `@color/xxx` 资源引用取色，`values-night` 只跟随
 * **系统**夜间模式。App 内那个「外观：深色/浅色」是本地开关，对 RemoteViews
 * 完全无效 —— 所以「App 设成深色、桌面小组件还是白的」是必然结果。
 *
 * 关于透明度：一度做过三档不透明度，但已移除。原因：
 *  - RemoteViews 无法模糊背景，壁纸会**清晰透出**，观感比纯色差；
 *  - 为做透明必须替换卡片背景 drawable，会破坏布局自带的 28dp 圆角与
 *    values-night 自动变色链路，导致「浅色小组件与源仓库不一致」。
 *
 * 现在所有颜色都由 App 自己按 [WidgetColors] 显式写进 RemoteViews，
 * 不再依赖桌面进程对 `@color` / `@drawable` 的夜间解析（那条链路只认系统夜间模式）。
 */
enum class WidgetDarkMode(val stored: String, val label: String) {
    /** 跟随 App 外观（App 跟随系统时就是跟随系统夜间模式；默认，存量行为不变） */
    System("system", "跟随 App 外观"),

    /** 强制浅色 */
    Light("light", "浅色"),

    /** 强制深色 */
    Dark("dark", "深色"),
    ;

    companion object {
        fun of(stored: String?): WidgetDarkMode =
            entries.firstOrNull { it.stored == stored } ?: System
    }
}

/** 小组件外观的完整快照，渲染时一次性读完 */
data class WidgetAppearance(
    val darkMode: WidgetDarkMode = WidgetDarkMode.System,
) {
    /** 实际是否走深色（跟随 App 外观时由 App 当前深浅决定） */
    fun isDark(appDark: Boolean): Boolean = when (darkMode) {
        WidgetDarkMode.System -> appDark
        WidgetDarkMode.Light -> false
        WidgetDarkMode.Dark -> true
    }
}

/**
 * 小组件外观设置的轻量镜像（SharedPreferences）。
 *
 * DataStore 是 suspend 读，widget 的 onUpdate / 渲染链路是同步调用，
 * 所以设置变更时顺手镜像一份到普通 SharedPreferences，渲染时同步读。
 */
object WidgetAppearanceStore {
    private const val PREF = "widget_appearance"
    private const val KEY_MODE = "dark_mode"

    fun write(context: Context, mode: WidgetDarkMode) {
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, mode.stored).apply()
    }

    fun read(context: Context): WidgetDarkMode {
        val sp = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return WidgetDarkMode.of(sp.getString(KEY_MODE, null))
    }

    /** 当前小组件实际是否走深色：跟随 App 外观（默认）/ 强制浅色 / 强制深色 */
    fun effectiveDark(context: Context): Boolean {
        val mode = read(context)
        if (mode == WidgetDarkMode.Light) return false
        if (mode == WidgetDarkMode.Dark) return true
        return com.schedule.rachelding.ui.theme.appIsDark(context)
    }
}

/**
 * 小组件取色（显式 ARGB）。
 *
 * 以前渲染代码里有的颜色走 `context.color(R.color.w_xxx)`（App 进程配置 → 跟 App 深浅），
 * 有的留在布局 XML 的 `@color` / `@drawable`（桌面进程解析 → 只跟系统夜间模式），
 * 两边对不上就出现「App 深色 + 系统浅色 → 白底白字」或「App 浅色 + 系统深色 → 黑底黑字」。
 * 现在统一由这里出，全部显式 set 进 RemoteViews。
 */
data class WidgetColors(val dark: Boolean) {
    val card: Int get() = if (dark) 0xFF0D0D0F.toInt() else 0xFFFFFFFF.toInt()
    val text: Int get() = if (dark) 0xFFFFFFFF.toInt() else 0xFF111216.toInt()
    val text2: Int get() = if (dark) 0xFFB8BCC4.toInt() else 0xFF4A5260.toInt()
    val text3: Int get() = if (dark) 0xFF707580.toInt() else 0xFF8A8F99.toInt()
    val btnBg: Int get() = if (dark) 0xFFFFFFFF.toInt() else 0xFF111216.toInt()
    val btnFg: Int get() = if (dark) 0xFF0D0D0F.toInt() else 0xFFFFFFFF.toInt()
    val nothingRed: Int get() = 0xFFD71921.toInt()
    val dotOff: Int get() = if (dark) 0xFF2D2F36.toInt() else 0xFFDCDFE6.toInt()
    val dotPast: Int get() = if (dark) 0xFFFFFFFF.toInt() else 0xFF111216.toInt()
    val divider: Int get() = if (dark) 0xFF2C2D31.toInt() else 0xFFF0F1F4.toInt()

    /** 卡片底 / 按钮底 的显式 drawable 资源（不随系统夜间模式变） */
    val cardBgRes: Int get() = if (dark) R.drawable.w_card_bg_dk else R.drawable.w_card_bg_lt
    val btnSolidRes: Int get() = if (dark) R.drawable.w_btn_solid_dk else R.drawable.w_btn_solid_lt
    val btnGhostRes: Int get() = if (dark) R.drawable.w_btn_ghost_dk else R.drawable.w_btn_ghost_lt
    val dotIdleRes: Int get() = if (dark) R.drawable.w_dot_idle_dk else R.drawable.w_dot_idle_lt
}
