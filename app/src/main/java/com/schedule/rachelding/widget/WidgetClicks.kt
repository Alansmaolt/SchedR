package com.schedule.rachelding.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent


/** Widget 点击链路：根区域打开 App；课程区打开课程详情（deep link extras） */
object WidgetClicks {

    const val ACTION_OPEN_COURSE = "com.schedule.rachelding.widget.OPEN_COURSE"
    const val EXTRA_COURSE_KEY = "com.schedule.rachelding.widget.EXTRA_COURSE_KEY"

    private const val RC_OPEN_APP = 1001
    private const val RC_OPEN_COURSE_BASE = 2000

    private val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    /**
     * 打开课程表 App（默认即定位当前日期）。
     *
     * ★ 必须解析「当前启用的 launcher 组件」而不是写死 MainActivity：
     *   从桌面图标启动时，系统是通过 activity-alias（LauncherBookmark / LauncherObsidian /
     *   LauncherMintLight / LauncherMintDark）进入的，会走完整的 SplashScreen 与对应图标；
     *   而小组件用 PendingIntent 直达 MainActivity，跳过了 alias，系统就退回 applicationInfo.icon。
     *   这里查一下当前真正启用的 launcher 组件，让小组件也走同一个入口，
     *   两条路径的启动画面与图标就一致了。
     */
    fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_OPEN_APP,
            Intent()
                .setComponent(resolveLauncherComponent(context))
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            FLAGS,
        )

    /**
     * 找到当前启用的 launcher 入口组件。
     *
     * 依次尝试四个 alias（与 IconStyleManager 的映射一致），哪个 enabled 就用哪个；
     * 都不可用时回退 MainActivity（仍能打开 App，只是启动画面走 Theme.Timetable 默认）。
     * 默认值以 Manifest 为准：LauncherBookmark enabled=true，其余 false。
     */
    private fun resolveLauncherComponent(context: Context): android.content.ComponentName {
        val pkg = context.packageName
        // ★ 类名不能用 packageName 拼：applicationIdSuffix（私有版 .priv）只改包名，
        //   类名仍留在原命名空间。用 MainActivity 的全名反推命名空间，两个变体才对得上。
        val ns = com.schedule.rachelding.MainActivity::class.java.name.removeSuffix(".MainActivity")
        val candidates = listOf(
            "$ns.LauncherBookmark" to true,
            "$ns.LauncherObsidian" to false,
            "$ns.LauncherMintLight" to false,
            "$ns.LauncherMintDark" to false,
        )
        val pm = context.packageManager
        for ((cls, defaultOn) in candidates) {
            val state = runCatching {
                pm.getComponentEnabledSetting(android.content.ComponentName(pkg, cls))
            }.getOrDefault(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val usable = state == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                // DEFAULT 时按 Manifest 的默认 enabled 判定
                (state == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && defaultOn)
            if (usable) return android.content.ComponentName(pkg, cls)
        }
        return android.content.ComponentName(pkg, "$ns.MainActivity")
    }

    /** 打开指定课程详情 */
    fun openCourse(context: Context, courseKey: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_OPEN_COURSE_BASE + (courseKey.hashCode().and(0x7FFFFFFF) % 100000),
            Intent()
                .setComponent(resolveLauncherComponent(context))
                .setAction(ACTION_OPEN_COURSE)
                .putExtra(EXTRA_COURSE_KEY, courseKey)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            FLAGS,
        )

    const val ACTION_OPEN_UJING = "com.schedule.rachelding.widget.OPEN_UJING"
    const val EXTRA_UJING_TAB = "com.schedule.rachelding.widget.EXTRA_UJING_TAB"

    /** 喝水/洗澡组件点进来 → 服务页 U净 的对应栏 */
    fun openUJing(context: Context, tab: String): PendingIntent {
        val rc = 3100 + (if (tab == "shower") 1 else 0)
        return PendingIntent.getActivity(
            context,
            rc,
            Intent()
                .setComponent(resolveLauncherComponent(context))
                .setAction(ACTION_OPEN_UJING)
                .putExtra(EXTRA_UJING_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            FLAGS,
        )
    }
}
