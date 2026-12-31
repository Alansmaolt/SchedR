package com.schedule.rachelding.data.local

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.schedule.rachelding.ui.theme.appIsDark
import java.io.File

/**
 * 可选的桌面图标方案。
 *
 * 旧版有 DEFAULT（经典）与 STAR（流星），已按新版图标方案删除；
 * 旧数据由 [IconStyleRules.parseStored] 安全迁移为 AUTO，不会反序列化失败。
 */
enum class AppIconStyle(val label: String, val desc: String) {
    /** 跟随 App 外观：浅色 01 朱砂书签 / 深色 04 黑曜切面 */
    AUTO("随外观", "浅色 01 朱砂书签 · 深色 04 黑曜切面"),

    /** 固定使用 03 薄荷回环，不随深浅切换 */
    MINT("薄荷回环", "03 薄荷回环 · 浅色深色都使用"),
}

/** 实际落到桌面图标 / 启动页上的三款图案（编号与设计稿一致）。 */
enum class AppIconVariant(val id: String, val number: String, val label: String) {
    BOOKMARK("bookmark", "01", "朱砂书签"),
    OBSIDIAN("obsidian", "04", "黑曜切面"),
    MINT("mint", "03", "薄荷回环"),
}

/**
 * 图标规则（纯函数，可单测）：选择 → 实际图案 → activity-alias。
 *
 * 别名固定为 4 条（见 AndroidManifest）：
 *   LauncherBookmark (01 / SplashLight)   LauncherObsidian (04 / SplashDark)
 *   LauncherMintLight (03 / SplashMintLight)   LauncherMintDark (03 / SplashMintDark)
 * 任一时刻只启用恰好一个，且它同时决定桌面图标与系统启动画面。
 */
object IconStyleRules {

    const val ALIAS_BOOKMARK = "com.schedule.rachelding.LauncherBookmark"
    const val ALIAS_OBSIDIAN = "com.schedule.rachelding.LauncherObsidian"
    const val ALIAS_MINT_LIGHT = "com.schedule.rachelding.LauncherMintLight"
    const val ALIAS_MINT_DARK = "com.schedule.rachelding.LauncherMintDark"

    /** Manifest 里默认 enabled 的那一条（其余三条默认 disabled）。 */
    const val ALIAS_DEFAULT_ENABLED = ALIAS_BOOKMARK

    fun allAliases(): List<String> = listOf(ALIAS_BOOKMARK, ALIAS_OBSIDIAN, ALIAS_MINT_LIGHT, ALIAS_MINT_DARK)

    /**
     * 解析 icon_style.json 的内容。
     *
     * - 旧值 `"DEFAULT"`、`"STAR"`（以及任何未知 / 坏值 / 空）→ [AppIconStyle.AUTO]。
     *   绝不把旧 STAR 当作新的 MINT —— 用户没有选过薄荷图标。
     * - `"MINT"` → [AppIconStyle.MINT]；`"AUTO"` → [AppIconStyle.AUTO]。
     */
    fun parseStored(raw: String?): AppIconStyle {
        val token = raw.orEmpty().trim().trim('"').trim().uppercase()
        return when (token) {
            "MINT" -> AppIconStyle.MINT
            else -> AppIconStyle.AUTO
        }
    }

    /** 落盘的新格式（与旧版 kotlinx JSON 字符串写法保持一致：带引号的枚举名）。 */
    fun canonicalJson(style: AppIconStyle): String = "\"${style.name}\""

    /** 选择 + App 实际深浅 → 实际图案。AUTO 浅 01 / 深 04；MINT 始终 03。 */
    fun resolve(style: AppIconStyle, dark: Boolean): AppIconVariant = when (style) {
        AppIconStyle.AUTO -> if (dark) AppIconVariant.OBSIDIAN else AppIconVariant.BOOKMARK
        AppIconStyle.MINT -> AppIconVariant.MINT
    }

    /** 选择 + App 实际深浅 → 应启用的 alias。 */
    fun aliasFor(style: AppIconStyle, dark: Boolean): String = when (resolve(style, dark)) {
        AppIconVariant.BOOKMARK -> ALIAS_BOOKMARK
        AppIconVariant.OBSIDIAN -> ALIAS_OBSIDIAN
        AppIconVariant.MINT -> if (dark) ALIAS_MINT_DARK else ALIAS_MINT_LIGHT
    }

    /** 未显式设置（COMPONENT_ENABLED_STATE_DEFAULT）时，Manifest 里谁默认启用。 */
    fun defaultEnabled(alias: String): Boolean = alias == ALIAS_DEFAULT_ENABLED
}

/**
 * 桌面图标切换。
 *
 * ── 原理 ──────────────────────────────────────────────────────────
 * Android 的桌面图标由「声明了 MAIN/LAUNCHER 的组件」决定。
 * Manifest 里给 MainActivity 挂了四个 activity-alias，各自绑定
 * 图标 + 启动主题（SplashLight / SplashDark / SplashMintLight / SplashMintDark），
 * 运行时只 enable 其中一个 —— 桌面图标与系统启动画面就一起换掉了。
 *
 * ── 什么时候切 ─────────────────────────────────────────────────────
 * 选择只先记在 icon_style.json（[select]），真正的 alias 切换留到 App 退到后台
 * （MainActivity.onStop → [applySelected]），避免把正在使用的界面踢回桌面。
 * 冷启动时 TimetableApp 也会补一次 [applySelected]，把「主题变了但上次没来得及落」
 * 或旧版迁移后的 alias 纠正过来。
 *
 * ── 失败处理 ──────────────────────────────────────────────────────
 * 先开目标、再关其它；目标开不起来就保持现状（若发现一个都没有则兜底开 01），
 * 绝不出现「一个入口都没有」的瞬间。
 */
class IconStyleManager(context: Context) {

    private val app = context.applicationContext
    private val file = File(app.filesDir, "icon_style.json")
    private val queue = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var selected: AppIconStyle? = null

    fun applyAfterStop() {
        queue.execute {
            runCatching {
                val before = currentAlias()
                applySelected()
                if (currentAlias() != before) com.schedule.rachelding.widget.WidgetUpdater.requestUpdateAll(app)
            }
        }
    }

    /** 先只记住选择（不立即改 alias），等 App 退到后台再真正切换。 */
    @Synchronized
    fun select(style: AppIconStyle) {
        selected = style
        queue.execute { runCatching { file.replaceTextAtomically(IconStyleRules.canonicalJson(style)) } }
    }

    /**
     * 读取选择。兼容旧数据：
     *   · 旧文件里的 `"DEFAULT"` / `"STAR"` → AUTO，并回写新格式；
     *   · 文件不存在 / 损坏 → AUTO。
     */
    fun load(): AppIconStyle {
        selected?.let { return it }
        val raw = runCatching { if (file.isFile) file.readText() else null }.getOrNull()
            ?: return AppIconStyle.AUTO
        val style = IconStyleRules.parseStored(raw)
        val canonical = IconStyleRules.canonicalJson(style)
        if (raw.trim() != canonical) {
            queue.execute { if (selected == null) runCatching { file.replaceTextAtomically(canonical) } }
        }
        return selected ?: style
    }

    /** 退到后台时调用：按「记住的选择 + App 当前实际深浅」落到唯一正确的 alias。 */
    fun applySelected(): Boolean {
        val style = load()
        val dark = runCatching { appIsDark(app) }.getOrDefault(false)
        return switchTo(IconStyleRules.aliasFor(style, dark))
    }

    /** 当前实际生效的 alias（没有则 null），用于诊断与纠正。 */
    fun currentAlias(): String? = enabledAliases(app.packageManager).firstOrNull()

    /**
     * 切换到指定 alias。
     *
     * @return true 表示系统接受了切换且最终恰好只有目标启用
     */
    fun switchTo(target: String): Boolean {
        if (target !in IconStyleRules.allAliases()) return false
        val pm = app.packageManager
        if (enabledAliases(pm) == listOf(target)) return true

        // 先开目标，再关其它：反过来会有一瞬间「一个入口都没有」，桌面图标直接消失
        if (!setEnabled(pm, target, true)) {
            // 目标没能启用：至少别让桌面入口清零
            if (enabledAliases(pm).isEmpty()) {
                runCatching { setEnabled(pm, IconStyleRules.ALIAS_DEFAULT_ENABLED, true) }
            }
            return false
        }
        var clean = true
        for (cls in IconStyleRules.allAliases()) {
            if (cls != target && isEffectivelyEnabled(pm, cls)) {
                if (!setEnabled(pm, cls, false)) clean = false
            }
        }
        return clean && enabledAliases(pm) == listOf(target)
    }

    private fun enabledAliases(pm: PackageManager): List<String> =
        IconStyleRules.allAliases().filter { isEffectivelyEnabled(pm, it) }

    private fun isEffectivelyEnabled(pm: PackageManager, cls: String): Boolean {
        val state = runCatching {
            pm.getComponentEnabledSetting(ComponentName(app.packageName, cls))
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        return when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> IconStyleRules.defaultEnabled(cls)
            else -> false
        }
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
}
