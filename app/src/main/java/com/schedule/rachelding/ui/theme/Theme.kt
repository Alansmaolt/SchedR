package com.schedule.rachelding.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import android.app.Activity
import android.content.Context

/**
 * ★ 必须是函数，不能是顶层 val。
 *
 *   InkDark / CardWhite / SageBg 这些 getter 读的是全局 themeDark，
 *   如果写成顶层 `val`，它只会初始化一次 —— 而且很可能在 themeDark
 *   还是 false 的
 *   首次组合里就初始化了，于是 onSurface 被固化成浅色主题的黑色，
 *   深色模式下输入框文字就是黑的（主人截图里那个）。
 *   改成函数后每次组合都按当前 themeDark 重新取色。
 */
private fun lightScheme() = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = BrandGreenSoft,
    onPrimaryContainer = BrandGreen,
    secondary = Color(0xFF5A6172),  // ux:ignore
    background = SageBg,
    onBackground = InkDark,
    surface = CardWhite,
    onSurface = InkDark,
    surfaceVariant = Color(0xFFE6ECFA),  // ux:ignore
    onSurfaceVariant = InkMid,
    outlineVariant = Color(0xFFD8E0F2),  // ux:ignore
    error = Color(0xFFD64541),  // ux:ignore
)

private fun darkScheme() = darkColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = BrandGreenSoft,
    onPrimaryContainer = Color(0xFFA8CFFF),  // ux:ignore
    secondary = Color(0xFF9AA1B0),  // ux:ignore
    background = SageBg,
    onBackground = InkDark,
    surface = CardWhite,
    onSurface = InkDark,
    surfaceVariant = Color(0xFF23262E),  // ux:ignore
    onSurfaceVariant = InkMid,
    outlineVariant = Color(0xFF2A2D36),  // ux:ignore
    error = Color(0xFFFF6B61),  // ux:ignore
)

private val AppTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 12.sp),
    labelSmall = TextStyle(fontSize = 11.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/** 外观模式：跟随系统 / 固定浅色 / 固定深色。 */
enum class ThemeMode(val stored: String, val label: String) {
    System("system", "跟随系统"),
    Light("light", "浅色"),
    Dark("dark", "深色");

    companion object {
        fun of(stored: String?): ThemeMode = entries.firstOrNull { it.stored == stored } ?: System
    }
}

/** 当前外观偏好，由设置页写入，TimetableTheme 读取。 */
object ThemePreference {
    var mode by mutableStateOf(ThemeMode.System)
    /** 主题风格跟随深浅自动切换（true = 自动，false = 用 manualBackdropTheme） */
    var useSystemDefaultTheme by mutableStateOf(true)
    var manualBackdropTheme by mutableStateOf(BackdropTheme.SwissInstrument)
    /** 背景纹理叠加 */
    var textureOverlay by mutableStateOf(true)
    var fontStyle by mutableStateOf(AppFontStyle.Normal)
    /** 自定义背景图片（应用私有目录里的绝对路径，空 = 不用） */
    var customBackdropPath by mutableStateOf("")
    var customBackdropRevision by mutableStateOf(0L)

    /** 当前生效的主题风格：自动时按深浅在两种主题间切，否则用用户手选的那套 */
    val backdropTheme: BackdropTheme
        get() = if (useSystemDefaultTheme) {
            if (themeDarkCurrent()) BackdropTheme.NothingDark else BackdropTheme.SwissInstrument
        } else {
            manualBackdropTheme
        }

    val isSwissTheme: Boolean
        get() = fontStyle != AppFontStyle.DotMatrix
}

/** 当前全局深浅（由 Colors.kt 的 themeDark 镜像，供 ThemePreference 读取） */
private fun themeDarkCurrent(): Boolean = com.schedule.rachelding.ui.theme.ThemeDarkRaw

/** 主题背景渲染出来的位图：appBackground() 用它当画布底（随主题/深浅/纹理/自定义图片重渲染） */
var appBackdropImage by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)

/**
 * 外观偏好的轻量镜像（SharedPreferences）。
 *
 * 为什么需要：[ThemePreference.mode] 是进程内 Compose 状态，冷启动时在设置加载
 * 完成之前恒为 System —— 不能区分「用户选了跟随系统」和「还没读到」。
 * 桌面图标同步（IconStyleManager.applySelected）在 Application 启动阶段就要判断
 * App 实际深浅，所以每次设置加载 / 修改时把主题偏好同步写一份到这里。
 */
object ThemeMirror {
    private const val PREF = "appearance_mirror"
    private const val KEY_MODE = "theme_mode"
    private const val KEY_BACKDROP = "backdrop_theme"
    private const val KEY_FONT = "font_style"
    private const val KEY_TEXTURE = "texture_overlay"
    private const val KEY_CUSTOM = "custom_backdrop_path"

    fun write(context: Context, mode: ThemeMode) {
        writeAll(
            context,
            mode = mode,
            autoBackdrop = ThemePreference.useSystemDefaultTheme,
            manualBackdrop = ThemePreference.manualBackdropTheme,
            fontStyle = ThemePreference.fontStyle,
            textureOverlay = ThemePreference.textureOverlay,
            customBackdropPath = ThemePreference.customBackdropPath,
        )
    }

    /**
     * 显式写入全部外观偏好。
     *
     * ★ 为什么不再一律从 ThemePreference 取：Application 启动阶段 ThemePreference
     *   还没加载（全部是默认值），此时调用 [write] 会把镜像里的自定义背景等字段
     *   覆盖成空 —— 之后认证码 / 快递等独立 Activity 调 [restore] 就把它读回来，
     *   自定义背景当场消失。启动时和设置加载后都必须用这份「来自 Settings 的值」写。
     */
    fun writeAll(
        context: Context,
        mode: ThemeMode,
        autoBackdrop: Boolean,
        manualBackdrop: BackdropTheme,
        fontStyle: AppFontStyle,
        textureOverlay: Boolean,
        customBackdropPath: String,
    ) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MODE, mode.stored)
                .putString(KEY_BACKDROP, manualBackdrop.stored)
                .putBoolean(KEY_AUTO_BACKDROP, autoBackdrop)
                .putString(KEY_FONT, fontStyle.stored)
                .putBoolean(KEY_TEXTURE, textureOverlay)
                .putString(KEY_CUSTOM, com.schedule.rachelding.data.local.backdropFileName(customBackdropPath))
                .apply()
        }
    }

    private const val KEY_AUTO_BACKDROP = "auto_backdrop"

    fun read(context: Context): ThemeMode? = runCatching {
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_MODE, null)
    }.getOrNull()?.let { ThemeMode.of(it) }

    /**
     * 把镜像里的外观偏好恢复进全局状态。
     * 给不走 TimetableTheme 的独立 Activity 在 onCreate 里调一次，
     * 否则它们读到的 themeDark 还是默认浅色 —— 深色模式下整页变白。
     */
    fun restore(context: Context) {
        val app = context.applicationContext
        val sp = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val mode = read(app) ?: ThemeMode.System
        ThemePreference.mode = mode
        ThemePreference.useSystemDefaultTheme = sp.getBoolean(KEY_AUTO_BACKDROP, true)
        sp.getString(KEY_BACKDROP, null)?.let { stored ->
            runCatching { BackdropTheme.of(stored) }.getOrNull()?.let {
                ThemePreference.manualBackdropTheme = it
            }
        }
        ThemePreference.fontStyle = AppFontStyle.of(sp.getString(KEY_FONT, null))
        ThemePreference.textureOverlay = sp.getBoolean(KEY_TEXTURE, true)
        ThemePreference.customBackdropPath = com.schedule.rachelding.data.local.backdropPath(
            app, sp.getString(KEY_CUSTOM, "").orEmpty())
        val dark = appIsDark(app)
        updateThemeDark(dark)
        val theme = if (ThemePreference.useSystemDefaultTheme) {
            if (dark) BackdropTheme.NothingDark else BackdropTheme.SwissInstrument
        } else ThemePreference.manualBackdropTheme
        updateBackdropTheme(theme)
    }
}

/**
 * App 当前实际解析出的深浅 —— 与 TimetableTheme 的 targetDark 同一口径：
 *   Light → 浅色；Dark → 深色；System → 资源的夜间限定符。
 * Android 12+ 已通过 applyApplicationNightMode 把 App 主题告诉系统，
 * 资源限定符跟 App 走；更低版本只能跟系统（与主题注释里说的一致）。
 */
fun appIsDark(context: Context): Boolean {
    val app = context.applicationContext
    val mode = ThemeMirror.read(app) ?: ThemePreference.mode
    return when (mode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System ->
            (app.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
    }
}

/**
 * 把 App 内的主题偏好告诉系统（Android 12+）。
 *
 * ★ 这是让「启动遮罩跟随 App 内主题」的正解，Eta 就是这么做的。
 *
 *   系统在 App 进程起来之前就要画启动窗口，那时只能用 manifest 主题 + 系统 uiMode。
 *   但 `UiModeManager.setApplicationNightMode()` 会在 system_server 侧给**这个包**
 *   记一个夜间模式，之后该包的资源解析（包括启动窗口的 values / values-night 选择）
 *   都按这个值走 —— 于是 App 内选浅色，splash 就是浅色；选深色，splash 就是深色，
 *   与系统设置无关。
 *
 *   Android 11 及以下没有这个 API，只能继续按系统走。
 */
fun applyApplicationNightMode(context: Context, mode: ThemeMode) {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return
    runCatching {
        val um = context.getSystemService(android.app.UiModeManager::class.java) ?: return
        um.setApplicationNightMode(
            when (mode) {
                ThemeMode.Light -> android.app.UiModeManager.MODE_NIGHT_NO
                ThemeMode.Dark -> android.app.UiModeManager.MODE_NIGHT_YES
                ThemeMode.System -> android.app.UiModeManager.MODE_NIGHT_AUTO
            },
        )
    }
}

@Composable
fun TimetableTheme(content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val targetDark = when (ThemePreference.mode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> systemDark
    }
    // ── 主题/深浅切换平滑过渡：不再闪黑/闪白 ─────────────────────────
    // 极性变化时轻柔收敛到 0.35 再淡回 1；同极性换主题时微吸一口气（0.88 → 1），
    // 让 15 套主题切换像柔光溶图，系统关掉动效时直接瞬时切换。
    var appliedDark by remember { mutableStateOf(targetDark) }
    val fade = remember { Animatable(1f) }
    val targetThemePreview = if (ThemePreference.useSystemDefaultTheme) {
        if (targetDark) BackdropTheme.NothingDark else BackdropTheme.SwissInstrument
    } else {
        ThemePreference.manualBackdropTheme
    }
    var lastThemeKey by remember { mutableStateOf(targetThemePreview) }
    LaunchedEffect(targetDark, targetThemePreview) {
        val darkChanged = targetDark != appliedDark
        val themeChanged = targetThemePreview != lastThemeKey
        if (!darkChanged && !themeChanged) return@LaunchedEffect
        lastThemeKey = targetThemePreview
        if (!com.schedule.rachelding.ui.theme.cds.CdsReduceMotion.enabled) {
            appliedDark = targetDark
            fade.snapTo(1f)
            return@LaunchedEffect
        }
        if (darkChanged) {
            fade.animateTo(0.32f, tween(130, easing = FastOutSlowInEasing))
            appliedDark = targetDark
            fade.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        } else {
            fade.animateTo(0.88f, tween(90, easing = FastOutSlowInEasing))
            fade.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        }
    }
    val dark = appliedDark
    val view = LocalView.current
    val context = LocalContext.current

    // ★ 必须在构造配色之前把 themeDark 同步过来。
    //   InkDark / CardWhite / SageBg 这些 getter 读的就是它，
    //   晚一步（比如只在 LaunchedEffect 里更新）会让首次组合拿到上一轮的颜色。
    //   这里同步写是幂等的：值相等时不会触发重组。
    updateThemeDark(dark)
    // 主题风格：自动时按深浅选（深 → NothingDark，浅 → SwissInstrument），否则用用户手选的
    val resolvedTheme = if (ThemePreference.useSystemDefaultTheme) {
        if (dark) BackdropTheme.NothingDark else BackdropTheme.SwissInstrument
    } else {
        ThemePreference.manualBackdropTheme
    }
    updateBackdropTheme(resolvedTheme)

    // ── 纹理背景位图（youwu HorizonBackdrop）：主题/深浅/纹理开关/自定义图片一变就重渲染 ──
    val backdropTexture = ThemePreference.textureOverlay
    val backdropCustom = ThemePreference.customBackdropPath
    val dm = context.resources.displayMetrics
    val backdropDensity = dm.density
    // 位图按屏幕真实像素渲染：ImageShader 不会自动缩放，尺寸不对就只铺到上半屏
    val backdropW = dm.widthPixels.coerceAtLeast(1)
    val backdropH = dm.heightPixels.coerceAtLeast(1)
    LaunchedEffect(dark, resolvedTheme, backdropTexture, backdropCustom, ThemePreference.customBackdropRevision,
        backdropDensity, backdropW, backdropH) {
        val dispatcher = if (backdropCustom.isNotBlank() || resolvedTheme.drawableResId != null) {
            kotlinx.coroutines.Dispatchers.IO
        } else {
            kotlinx.coroutines.Dispatchers.Default
        }
        val entry = kotlinx.coroutines.withContext(dispatcher) {
            runCatching {
                HorizonBitmapCache.getOrRender(
                    widthPx = backdropW,
                    heightPx = backdropH,
                    theme = resolvedTheme,
                    isDark = IsDark,
                    showTexture = backdropTexture,
                    density = backdropDensity,
                    customImagePath = backdropCustom,
                    resources = context.resources,
                )
            }.getOrNull()
        }
        if (entry != null) {
            runtimeBackdropLuma = entry.lumaProfile
            // 星尘微光这类位图内部按 ≤360 宽低清渲染（再放大会糊成横条），
            // 这里统一放大到屏幕像素，1:1 铺屏才和 youwu 的 drawImage 缩放效果一致。
            val raw: ImageBitmap = entry.image
            appBackdropImage = if (raw.width < backdropW || raw.height < backdropH) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching<ImageBitmap> {
                    val up = android.graphics.Bitmap.createScaledBitmap(
                        raw.asAndroidBitmap(),
                        backdropW,
                        backdropH,
                        true,
                    )
                    up.asImageBitmap()
                }.getOrDefault(raw) }
            } else raw
        }
    }

    // ── reduce-motion 双轨：第 1 轨读系统动画缩放 ──────────────────
    // Settings.Global.ANIMATOR_DURATION_SCALE 为 0 表示用户在开发者选项
    // 或无障碍设置里关掉了动画。原版明确要求「系统设置」与「应用内开关」
    // 两条都要看，只做一条会在「系统没开但用户在本应用关了」时漏降级。
    val animScale = remember {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    }
    LaunchedEffect(animScale) {
        com.schedule.rachelding.ui.theme.cds.CdsReduceMotion.systemDisabled = animScale == 0f
    }

    LaunchedEffect(dark, resolvedTheme) {
        updateThemeDark(dark)
        // 强制浅色/深色时同步系统栏图标明暗，避免深色页面配深色状态栏文字。
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val effDark = IsDark
    LaunchedEffect(effDark) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !(EffectiveSkyTopIsDark)
            isAppearanceLightNavigationBars = !effDark
        }
    }
    MaterialTheme(
        colorScheme = if (effDark) darkScheme() else lightScheme(),
        typography = AppTypography,
        shapes = AppShapes,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(CanvasBg),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = fade.value },
            ) {
                // 根节点是 Box 不是 Surface：不提供 LocalContentColor 的话，
                // 所有没写 color 的 Text 都会继承 Compose 默认纯黑（深色下黑字黑底）。
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides InkDark,
                ) {
                    content()
                }
            }
        }
    }
}
