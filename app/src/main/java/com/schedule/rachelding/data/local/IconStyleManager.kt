package com.schedule.rachelding.data.local

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** 可选的桌面图标样式 */
@Serializable
enum class AppIconStyle(val label: String, val desc: String) {
    /** 原有 Tgu 图标 */
    DEFAULT("经典", "SchedR 默认图标"),

    /** 黄底流星 */
    STAR("流星", "黄底 · 白色拖尾星"),
}

/**
 * 桌面图标切换。
 *
 * ── 原理 ──────────────────────────────────────────────────────────
 * Android 的桌面图标由「声明了 MAIN/LAUNCHER 的组件」决定。
 * 所以 Manifest 里给 MainActivity 挂了两个 activity-alias
 * （LauncherDefault / LauncherStar），各自绑定一个 icon，
 * 运行时只 enable 其中一个 —— 桌面图标就换掉了。
 *
 * ── 为什么不直接改 application icon ────────────────────────────────
 * 那需要重新打包安装；alias 只是 enable/disable，**即时生效**。
 *
 * ── 代价（必须知道）─────────────────────────────────────────────────
 * 切换时组件状态变化会触发桌面的 图标重排，
 * 部分 ROM 上已放到桌面的快捷方式会短暂消失再出现，
 * 这是系统行为，App 侧无法避免。
 */
class IconStyleManager(context: Context) {

    private val app = context.applicationContext
    private val file = File(app.filesDir, "icon_style.json")
    private val json = Json { ignoreUnknownKeys = true }

    // ★ 两件事必须分清（实测 dumpsys 拿到的组件名）：
    //   · alias 的类名 = manifest namespace（com.schedule.rachelding.LauncherXxx）
    //   后来把类名也换成 .priv 又找不到组件。两段各用各的才对。
    private val pkg: String get() = app.packageName
    private val aliasDefault: String = "com.schedule.rachelding.LauncherDefault"
    private val aliasStar: String = "com.schedule.rachelding.LauncherStar"
    private val allAliases: List<String> get() = listOf(aliasDefault, aliasStar)

    private fun aliasFor(style: AppIconStyle): String = when (style) {
        AppIconStyle.DEFAULT -> aliasDefault
        AppIconStyle.STAR -> aliasStar
    }

    /** 先只记住选择（不立即改 alias），等 App 退到后台再真正切换，免得把人踢回桌面。 */
    fun select(style: AppIconStyle) {
        runCatching { file.writeText(json.encodeToString(style)) }
    }

    /** 退到后台时调用：把上次记住的选择落到 alias 上。 */
    fun applySelected(): Boolean = switchTo(load())

    fun load(): AppIconStyle = runCatching {
        if (!file.exists()) return@runCatching AppIconStyle.DEFAULT
        json.decodeFromString<AppIconStyle>(file.readText())
    }.getOrDefault(AppIconStyle.DEFAULT)

    /**
     * 切换到指定图标。
     *
     * @return true 表示系统接受了切换（desktop 会异步刷新）
     */
    fun switchTo(style: AppIconStyle): Boolean {
        val pm = app.packageManager
        val target = aliasFor(style)

        // 已经是这一条就什么都不做。
        // ★ 切 alias 会让桌面重排图标，主题每次重组都调一遍会被用户看见抖动。
        if (enabledAlias(pm) == target) {
            runCatching { file.writeText(json.encodeToString(style)) }
            return true
        }

        // 先开目标再关其它：反过来会有一瞬间「一个入口都没有」，图标直接消失
        var ok = setEnabled(pm, target, true)
        (allAliases - target).forEach { ok = setEnabled(pm, it, false) && ok }
        if (ok) {
            runCatching { file.writeText(json.encodeToString(style)) }
        }
        return ok
    }

    /** 当前启用的那个 alias（可能有多个，取第一个命中的） */
    private fun enabledAlias(pm: PackageManager): String? = allAliases.firstOrNull { cls ->
        runCatching {
            pm.getComponentEnabledSetting(ComponentName(app.packageName, cls)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }.getOrDefault(false)
    }

    private fun setEnabled(pm: PackageManager, cls: String, enabled: Boolean): Boolean {
        val state = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        return runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(app.packageName, cls),
                state,
                PackageManager.DONT_KILL_APP,
            )
            true
        }.getOrDefault(false)
    }

    /** 当前系统里实际启用的是哪个 alias（用于纠正本地记录与实际不一致） */
    fun currentEnabled(): AppIconStyle {
        val pm = app.packageManager
        fun enabled(cls: String): Boolean = runCatching {
            pm.getComponentEnabledSetting(ComponentName(app.packageName, cls)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }.getOrDefault(false)
        return if (enabled(aliasStar)) {
            AppIconStyle.STAR
        } else {
            AppIconStyle.DEFAULT
        }
    }
}
