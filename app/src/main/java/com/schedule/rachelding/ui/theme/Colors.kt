package com.schedule.rachelding.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color

// ---------------- 动态主题状态（TimetableTheme 按 system dark 更新，全部组合期读取） ----------------
private var themeDark by mutableStateOf(false)
private var activeTheme by mutableStateOf(BackdropTheme.SwissInstrument)

fun updateThemeDark(dark: Boolean) {
    themeDark = dark
}

/** 只看外观开关本身的深浅（不含「全暗主题强制暗色」），给主题解析用 */
val ThemeDarkRaw: Boolean get() = themeDark

fun updateBackdropTheme(theme: BackdropTheme) {
    activeTheme = theme
}

/** 当前激活的主题风格（个性化设置里选的那一套） */
val CurrentTheme: BackdropTheme get() = activeTheme

/** 是否启用自定义背景图片 */
val HasCustomBackdrop: Boolean get() = ThemePreference.customBackdropPath.isNotBlank()

/**
 * 当前卡片是否处于暗色模式：全暗主题强制暗色，其余主题跟随外观设置；
 * 自定义图片时一律跟随外观设置。与 youwu 同一口径。
 */
val IsDark: Boolean get() = themeDark || (!HasCustomBackdrop && activeTheme.alwaysDarkCards)

/** 画布底色：随主题风格与深浅变化（照抄 youwu CanvasBg） */
val CanvasBg: Color
    get() = if (IsDark) {
        if (activeTheme.defaultDark) activeTheme.previewColors.first() else Color(0xFF0C0D10)
    } else {
        if (!activeTheme.defaultDark) activeTheme.previewColors.first() else Color(0xFFF3F3F0)
    }

/** 井底（次级填充） */
val WellBg: Color get() = if (IsDark) activeTheme.darkWellBg else activeTheme.lightWellBg

/** 强调色（品牌色）：随主题风格切换 */
val AccentAmber: Color get() = if (IsDark) activeTheme.darkAccent else activeTheme.lightAccent
val AccentGlow: Color get() = if (IsDark) activeTheme.darkAccentGlow else activeTheme.lightAccentGlow
val AccentAmberSoft: Color get() = if (IsDark) activeTheme.darkAccentSoft else activeTheme.lightAccentSoft

/** 强调色上的前景文字：按亮度自动取黑或白 */
val AccentOnColor: Color
    get() {
        val c = AccentAmber
        val luma = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
        return if (luma >= 0.48f) Color(0xFF111317) else Color.White
    }

/** 天幕直出文字令牌：顶部背景为深时用亮字，浅时用深字 */
val EffectiveSkyTopIsDark: Boolean
    get() {
        if (HasCustomBackdrop) return IsDark
        if (IsDark) return true
        if (activeTheme.adaptivePolarity) return false
        return activeTheme.skyTopIsDark
    }

val SkyInkPrimary: Color
    get() = if (EffectiveSkyTopIsDark) activeTheme.skyInkPrimary else activeTheme.lightInkDark
val SkyInkSecondary: Color
    get() = if (EffectiveSkyTopIsDark) activeTheme.skyInkSecondary else activeTheme.lightInkMid

/** 运行期 backdrop 亮度剖面（HorizonBackdrop 侧写回） */
internal data class BackdropLumaProfile(
    val theme: BackdropTheme,
    val isDark: Boolean,
    val showTexture: Boolean,
    val leftAxisBins: FloatArray,
    val headerLuma: Float,
    val customImagePath: String = "",
    val requestedCustomPath: String = customImagePath,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackdropLumaProfile) return false
        return theme == other.theme && isDark == other.isDark && showTexture == other.showTexture &&
            headerLuma == other.headerLuma && customImagePath == other.customImagePath &&
            requestedCustomPath == other.requestedCustomPath && leftAxisBins.contentEquals(other.leftAxisBins)
    }

    override fun hashCode(): Int {
        var r = theme.hashCode()
        r = 31 * r + isDark.hashCode()
        r = 31 * r + showTexture.hashCode()
        r = 31 * r + leftAxisBins.contentHashCode()
        r = 31 * r + headerLuma.hashCode()
        r = 31 * r + customImagePath.hashCode()
        r = 31 * r + requestedCustomPath.hashCode()
        return r
    }
}

internal var runtimeBackdropLuma by mutableStateOf<BackdropLumaProfile?>(null)

// ══════════════════════════════════════════════════════════════════
// CDS 结构适配层（按 Claude Design System 的真实取值）
//
// 改造原则：令牌名保持不变，只把取值换成 CDS 的微对比阶梯。
// 这样全 App 1058 处引用无需改动，视觉结构性升级。
//
// ── 对比度校订（2026-11-27 手机实机反馈）─────────────────────
// 首版照抄 CDS 的 #f9f9f7，明度差只有 6.1 点 —— 手机上几乎看不出边界，
// 反馈是「灰色背景和白色框分界不明显，可读性差」。
//
// 原因：CDS 是桌面大屏 + 视网膜，6 点差在 27 吋上有余量；
// 手机 6.5 吋 + 户外光线下，这个差值被完全吃掉。
//
// 四次校订（两端收敛 + 边框定界）：
//   明 #ededf1 画布 / #fbfbfd 卡片 → 明度差 14
//   暗 #0b0b0b 画布 / #242426 卡片 → 明度差 26
//
// ── 为什么不再拉大色差 ────────────────────────────────────────
// 上一版画布 #e5e5e7（明度 229）+ 卡片 #ffffff（255），是「两端都到极值」：
//   画布灰得发闷，卡片白得刺眼，中间 26 点全靠色差硬撑。
// 实测反馈「背景灰、白的地方太显眼」就是这两端同时出问题。
//
// 现在的做法是**两端都往中间收**：
//   画布 229 → 237（退灰）
//   卡片 255 → 251（退白）
//   差值 26 → 14
// 边界不再靠色差硬撑，改由「0.5dp 发丝边 + 双层阴影」共同定义。
// 这也是 CDS 原本的思路：微对比 + 边界线，而不是大色差。
//
// ── 色温：从偏黄改成微冷 ──────────────────────────────────────
// CDS 原版的 #f9f9f7 是暖调（B 比 R 低 2），这是「陶土橙」品牌色系的延伸。
// 但本 App 的 brand 是深蓝 #174B8E，暖灰底配冷蓝主色会发脏，
// 实测反馈是「背景太黄」。
//
// 改成 #e5e5e7：R=G=229、B=231，B 比 R 高 2 的微冷中性。
// 与项目原本的 #F5F5F7（R245 G245 B247）同一色相，只是明度压低拿到对比度。
//
// ── 对比度：仍保持 26 点 ─────────────────────────────────────
// 不走回旧的 #F5F5F7（差 8 点太弱），也不回到硬对比。
// ══════════════════════════════════════════════════════════════════

/** 页面画布 = CDS Surface 0：明 #f9f9f7 / 暗 #0b0b0b */
val SageBg: Color get() = CanvasBg

/** 卡片 = CDS Surface 2：明 #ffffff / 暗 #1A1A19（不透明底，弹窗/浮层用） */
val CardWhite: Color get() = (if (IsDark) activeTheme.darkCardTint else activeTheme.lightCardTint).copy(alpha = 1f)  // ux:ignore

/**
 * 卡片微通透底色：按主题材质档位与自定义壁纸自动调节透明度（~90%–96%），
 * 透出底层星尘/极光/网点微光的同时严格守住正文对比度。
 */
val CardGlassTint: Color
    get() {
        val raw = if (IsDark) activeTheme.darkCardTint else activeTheme.lightCardTint
        val tier = if (HasCustomBackdrop) ThemeMaterialTier.Atmospheric else activeTheme.materialTier
        val alpha = when {
            HasCustomBackdrop -> if (IsDark) 0.86f else 0.88f
            tier == ThemeMaterialTier.Atmospheric -> if (IsDark) 0.90f else 0.92f
            tier == ThemeMaterialTier.Print -> if (IsDark) 0.93f else 0.94f
            else -> if (IsDark) 0.95f else 0.96f
        }
        return raw.copy(alpha = alpha)
    }

/** 发丝边 = CDS hairline：高分屏 0.5dp 补偿，比原来淡得多 */
val Hairline: Color get() = if (IsDark) activeTheme.darkHairline else activeTheme.lightHairline  // ux:ignore

// ── 文字三档：明色指深灰、暗色指浅灰（反相别名机制）──

/** 正文 = neutral-900：明 #0b0b0b / 暗 #f0efec */
val InkDark: Color get() = if (IsDark) Color(0xFFF5F5F2) else activeTheme.lightInkDark  // ux:ignore

/** 次级 = neutral-600：明 #52514e / 暗 #c3c2b7 */
val InkMid: Color get() = if (IsDark) Color(0xFFB4B7C0) else activeTheme.lightInkMid  // ux:ignore

/** 三级 = gray-400：明暗同值 #898781（CDS 刻意钉死的中性占位色） */
val InkGray: Color get() = if (IsDark) Color(0xFF878B94) else Color(0xFF6E727B)  // ux:ignore
val InkMuted: Color get() = if (IsDark) Color(0xFF878B94) else Color(0xFF6E727B)  // ux:ignore

// ---------------- Tgu 主强调色：RGB 23 / 75 / 142 ----------------
val BrandGreen: Color get() = AccentAmber  // ux:ignore
val BrandGreenSoft: Color get() = AccentAmberSoft  // ux:ignore

// ---------------- 玻璃材质分层（亮：白系；暗：深灰 tile 系） ----------------
val GlassSurfaceColor: Color get() = if (IsDark) Color(0xC21A1A19) else Color.White.copy(alpha = 0.72f)  // ux:ignore
val GlassControlColor: Color get() = if (IsDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.44f)
val GlassElevatedColor: Color get() = if (IsDark) Color(0xF020201F) else Color.White.copy(alpha = 0.88f)  // ux:ignore
val GlassSelectedColor: Color get() = if (IsDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.84f)
val GlassEdge: Color get() = if (IsDark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.55f)
val SheetColor: Color get() = if (IsDark) Color(0xF61A1A19) else Color.White.copy(alpha = 0.97f)  // ux:ignore

// 底栏遮罩（亮：白 42%；暗：黑 30%，滚动联动由 GlassBarState 再加深）
val BarScrim: Color get() = if (IsDark) Color.Black.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.42f)
val BarCenterVeil: Color get() = if (IsDark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.14f)

/** 底栏顶缘高光条颜色（1~2dp，白 15%） */
val BarTopGlint: Color get() = if (IsDark) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.15f)

/** 玻璃高光描边（三段：顶亮 / 中弱 / 底亮） */
fun glassRim(): Brush = if (IsDark)
    Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.08f),
            Color.White.copy(alpha = 0.22f),
        )
    )
else
    Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.95f),
            Color.White.copy(alpha = 0.25f),
            Color.White.copy(alpha = 0.55f),
        )
    )

/** 主题背景位图缓存（同一张图只建一次 Shader） */
private var backdropBrushFor: androidx.compose.ui.graphics.ImageBitmap? = null
private var backdropBrushCache: Brush? = null

/**
 * 应用画布：主题风格渲染出的背景位图（youwu HorizonBackdrop 同款），1:1 铺屏
 * （低分辨率主题位图在 Theme 里先放大到屏幕像素，避免 Clamp 拉伸成横条纹）。
 * 位图还没渲染好时退回纯色 CanvasBg。
 */
fun appBackground(): Brush {
    val img = appBackdropImage
    if (img != null) {
        if (img === backdropBrushFor && backdropBrushCache != null) return backdropBrushCache!!
        val brush = androidx.compose.ui.graphics.ShaderBrush(
            androidx.compose.ui.graphics.ImageShader(
                img,
                androidx.compose.ui.graphics.TileMode.Clamp,
                androidx.compose.ui.graphics.TileMode.Clamp,
            ),
        )
        backdropBrushFor = img
        backdropBrushCache = brush
        return brush
    }
    return SolidColor(CanvasBg)
}

/** Shared icon surfaces use the same solid brand color as the SVG. */
fun brandGradient(): Brush = SolidColor(BrandGreen)

// ---------------- 课程色（Apple 系统色降饱和 50%，明暗通用） ----------------
data class CoursePalette(
    val container: Color,
    val title: Color,
    val body: Color,
    val dot: Color,
    /** 课表小卡的外框色（youwu 的 rim）：默认跟 dot 同色 */
    val bar: Color = dot,
)

/**
 * 课程卡配色：明暗各一套。
 *
 * ── 深色模式为什么必须另做一套 ────────────────────────────────
 * 原来只有浅色一套：container 亮度 0.90（很淡的马卡龙色）。
 * 放在深色画布（#0b0b0b）上，这个亮度会刺眼 —— 实测反馈是「课程有点亮」。
 *
 * 深色的正解不是把浅色压暗，而是**反过来**：
 *   浅色：淡底（L .90）+ 深字（L .36）
 *   深色：暗底（L .22）+ 亮字（L .75）
 * 用高饱和度补偿低亮度，色相辨识度才保得住。
 *
 * 饱和度也做了区分：深色底用 0.42（比浅色的 0.68 低），
 * 因为深色下高饱和会「发光」。
 */
private fun macaronLight(h: Float) = CoursePalette(
    container = Color.hsl(h, 0.48f, 0.92f),
    title = Color.hsl(h, 0.45f, 0.24f),
    body = Color.hsl(h, 0.34f, 0.36f),
    dot = Color.hsl(h, 0.52f, 0.38f),
    bar = Color.hsl(h, 0.56f, 0.52f),
)

private fun macaronDark(h: Float) = CoursePalette(
    container = Color.hsl(h, 0.24f, 0.16f),
    title = Color.hsl(h, 0.20f, 0.92f),
    body = Color.hsl(h, 0.16f, 0.72f),
    dot = Color.hsl(h, 0.58f, 0.64f),
    bar = Color.hsl(h, 0.56f, 0.60f),
)

private fun macaron(h: Float) = if (IsDark) macaronDark(h) else macaronLight(h)

/**
 * 课程卡配色色相。
 *
 * ── 为什么不是均匀 12 等分 ────────────────────────────────────
 * 原来用 0/25/50/85/... 其中 0-60° 有 3 个暖色（红/橙/黄），
 * 12 门课时会有 1/4 的卡片偏黄，整体画面发暖。
 *
 * 改成冷色为主：暖色只留 30°（橙）一个，其余分布在青蓝紫绿区间。
 * 这样多门课时画面偏冷静，与深蓝 brand 同调。
 */
private val COURSE_HUES = listOf(4f, 26f, 48f, 92f, 142f, 174f, 200f, 224f, 262f, 294f, 328f, 348f)

/**
 * 课程配色表。
 *
 * ★ 必须是 getter 而不是 val：
 *   原来用 val 会在首次读取时求值并缓存，之后切深浅色不会重算，
 *   深色模式会一直显示浅色的淡底 —— 这是「切深色课程还是很亮」的根因之一。
 */
val CoursePalettes: List<CoursePalette> get() = COURSE_HUES.map { macaron(it) }

/**
 * 按学期课程表分配颜色：同一周内出现的两门不同课程绝不撞色（贪心选第一个不冲突色）。
 * 排序保证分配结果稳定，同名课跨页面/周次同色。
 */
fun paletteMapForCourses(courses: List<com.schedule.rachelding.data.model.CourseBlock>): Map<String, CoursePalette> {
    val byName = courses.groupBy { it.name }
    val result = linkedMapOf<String, CoursePalette>()
    byName.keys.sorted().forEach { name ->
        val weeks = byName[name]!!.fold(emptySet<Int>()) { a, b -> a + b.weeks }
        val used = mutableSetOf<Int>()
        result.forEach { (other, pal) ->
            val otherWeeks = byName[other]!!.fold(emptySet<Int>()) { a, b -> a + b.weeks }
            if (otherWeeks.intersect(weeks).isNotEmpty()) used += CoursePalettes.indexOf(pal)
        }
        val fallback = ((byName.keys.sorted().indexOf(name) % CoursePalettes.size) + CoursePalettes.size) % CoursePalettes.size
        val idx = (0 until CoursePalettes.size).firstOrNull { it !in used } ?: fallback
        result[name] = CoursePalettes[idx]
    }
    return result
}

/** 按索引直接取色（星期图例、环形图等固定顺序场景） */
fun paletteAt(index: Int): CoursePalette {
    val idx = ((index % CoursePalettes.size) + CoursePalettes.size) % CoursePalettes.size
    return CoursePalettes[idx]
}

/**
 * 为一批课程名分配互不相同的颜色（≤12 门时绝不撞色；超出按名排序循环）。
 * 排序保证同一门课在不同页面/周次颜色稳定。
 */
fun paletteMapFor(names: Collection<String>): Map<String, CoursePalette> =
    names.distinct().sorted().mapIndexed { i, n -> n to paletteAt(i) }.toMap()

fun paletteFor(name: String): CoursePalette {
    val idx = ((name.hashCode() % CoursePalettes.size) + CoursePalettes.size) % CoursePalettes.size
    return CoursePalettes[idx]
}


// ══════════════════════════════════════════════════════════════════
// 语义辅助色（深色模式适配用）
//
// 为什么需要：全项目有 100 处写死的浅色（#F6F6F9、#FDECEC 等），
// 这些在浅色模式下是「淡底」，在深色模式下会变成刺眼的白块。
//
// 这里给出按语义分组的双模替代，UI 侧替换硬编码即可。
// ══════════════════════════════════════════════════════════════════

/** 次级填充：列表项、输入框底、内嵌小卡片 */
val FillSubtle: Color get() = WellBg  // ux:ignore

/** 三级填充：比 FillSubtle 再浅一档，用于纯装饰的色块 */
val FillFaint: Color get() = if (IsDark) Color(0xFF151517) else Color(0xFFF2F2F7)  // ux:ignore

/** 填充凸起：在卡片内需要「更亮一点」的区域 */
val FillRaised: Color get() = if (IsDark) Color(0xFF242427) else Color(0xFFF4F4F8)  // ux:ignore

/** 危险淡底：错误提示条、撞课格 */
val TintDanger: Color get() = if (IsDark) Color(0xFF3A1E1E) else Color(0xFFFDECEC)  // ux:ignore

/** 危险淡底（更浅）：删除按钮的 hover 态 */
val TintDangerSoft: Color get() = if (IsDark) Color(0xFF301A1A) else Color(0xFFFFF1F0)  // ux:ignore

/** 成功淡底 */
val TintSuccess: Color get() = if (IsDark) Color(0xFF15301F) else Color(0xFFE4F7EF)  // ux:ignore

/** 警告淡底 */
val TintWarning: Color get() = if (IsDark) Color(0xFF3A2E14) else Color(0xFFFEF3E0)  // ux:ignore

/** 信息淡底 */
val TintInfo: Color get() = if (IsDark) Color(0xFF15263A) else Color(0xFFEBF8FF)  // ux:ignore

/** 品牌淡底 */
val TintBrand: Color get() = if (IsDark) Color(0xFF15263A) else Color(0xFFE8EDF4)  // ux:ignore

/** 中性淡底：卡片内的分隔块、图表背景 */
val TintNeutral: Color get() = if (IsDark) Color(0xFF1E1E20) else Color(0xFFEFF0F3)  // ux:ignore
