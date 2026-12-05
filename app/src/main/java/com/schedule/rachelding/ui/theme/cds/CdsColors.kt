package com.schedule.rachelding.ui.theme.cds

import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.IsDark

/**
 * CDS 颜色令牌（对应 open-claude-ui 的 --cds-* 语义层）。
 *
 * ── 与 Claude 原版的差异（按主人决定 B 方案）──────────────────────
 * 原版品牌色是陶土橙 #d97757，本 App 保留深蓝 #174B8E 作为 brand，
 * **只借用 CDS 的结构**：Surface 四层阶梯、反相别名、双角色纪律、双层阴影。
 *
 * ── 核心机制：反相别名（inverting alias）──────────────────────────
 * 原版最关键的一条设计：正文色不写死黑/白，而是写 neutral-900，
 * 这个别名在明色指向黑、暗色指向白。于是同一行声明自动适配双模。
 * 这里用 [Neutral] 系列复刻同一机制。
 *
 * ── 双角色纪律 ────────────────────────────────────────────────────
 * brand 与 accent 是两种角色，不混用：
 *   brand  本 App 深蓝 #174B8E，明暗不变（用于主要操作）
 *   accent 蓝色 #2a78d6，明暗不变（用于链接、焦点环）
 */

// ── 1. 原始阶（raw ramp）：中性灰 35 级里取本 App 实际要用的档 ──
object Gray {
    val G0 = Color(0xFFFFFFFF)  // ux:ignore
    val G10 = Color(0xFFFBFBFC)  // ux:ignore
    val G20 = Color(0xFFF7F7F9)   // 微冷：与项目原画布同色相  // ux:ignore
    val G50 = Color(0xFFEFEFF2)   // 微冷：暗色模式正文色，避免发黄  // ux:ignore
    val G100 = Color(0xFFE7E7EA)  // 微冷：暗色模式次级文字  // ux:ignore
    val G200 = Color(0xFFC3C2B7)  // ux:ignore
    val G300 = Color(0xFFA5A49A)  // ux:ignore
    val G400 = Color(0xFF898781)  // ux:ignore
    val G500 = Color(0xFF6D6B67)  // ux:ignore
    val G600 = Color(0xFF52514E)  // ux:ignore
    val G800 = Color(0xFF20201F)  // ux:ignore
    val G830 = Color(0xFF1A1A19)  // ux:ignore
    val G850 = Color(0xFF151515)  // ux:ignore
    val G900 = Color(0xFF0B0B0B)  // ux:ignore
}

/** 品牌色相家族（本 App 深蓝，替代原版的 clay 陶土） */
object Blue {
    val B250 = Color(0xFF86B6EF)  // ux:ignore
    val B400 = Color(0xFF174B8E)   // 主品牌（原 BrandGreen）  // ux:ignore
    val B450 = Color(0xFF174B8E)  // ux:ignore
    val B500 = Color(0xFF2A78D6)   // accent  // ux:ignore
    val B600 = Color(0xFF132C4F)   // 深压暗面  // ux:ignore
}

/** 语义角色色（原版九色相里本 App 用到的那几个） */
object Role {
    val Red450 = Color(0xFFD03B3B)      // danger  // ux:ignore
    val Green450 = Color(0xFF009300)    // success  // ux:ignore
    val Yellow200 = Color(0xFFFAB219)   // warning  // ux:ignore
    val Violet450 = Color(0xFF7161E0)   // pro  // ux:ignore
}

// ── 2. 反相别名：明色指向深灰，暗色指向浅灰 ──
/** 正文色：明色近黑，暗色近白。这是整套系统的枢纽。 */
val Neutral900: Color get() = if (IsDark) Gray.G50 else Gray.G900
val Neutral800: Color get() = if (IsDark) Gray.G100 else Gray.G800
val Neutral600: Color get() = if (IsDark) Gray.G200 else Gray.G600
val Neutral400: Color get() = if (IsDark) Gray.G400 else Gray.G400

// ── 3. Surface 四层阶梯（原版核心：微对比而非大反差）──
object CdsSurface {
    /** 页面画布：明 #f9f9f7 / 暗 #0b0b0b */
    val s0: Color get() = if (IsDark) Gray.G900 else Gray.G20
    /** 侧栏、次级卡片：明 #fcfcfb / 暗 #151515 */
    val s1: Color get() = if (IsDark) Gray.G850 else Gray.G10
    /** 输入条、对话框背板：明 #ffffff / 暗 #1a1a19 */
    val s2: Color get() = if (IsDark) Gray.G830 else Gray.G0
    /** 悬浮层、激活态：明 #ffffff / 暗 #20201f */
    val s3: Color get() = if (IsDark) Gray.G800 else Gray.G0

    val panel: Color get() = s2
    val popover: Color get() = s3
}

// ── 4. 文字三档 ──
object CdsText {
    val primary: Color get() = Neutral900
    val secondary: Color get() = Neutral600
    /** 原版刻意的固定中性色：明暗同值，不随 neutral 翻转 */
    val muted: Color get() = Gray.G400
    val disabled: Color get() = alpha4
}

// ── 5. 透明度阶（原版用 hsl(from neutral-900) 实现，这里直接按 IsDark 分支）──
/** 5% 叠色：明色黑 5% / 暗色白 5% */
val alpha1: Color get() =
    if (IsDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.05f)
val alpha2: Color get() =
    if (IsDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f)
val alpha3: Color get() =
    if (IsDark) Color.White.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.20f)
val alpha4: Color get() =
    if (IsDark) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.35f)

// ── 6. Fill / Border ──
object CdsFill {
    /** 品牌填充：统一走 [CdsBrand.fill]，深色下自动抬亮 */
    val brand: Color get() = CdsBrand.fill
    val brandHover: Color get() = Blue.B450
    val onBrand: Color get() = Color.White

    /** 强调填充：蓝色，用于链接与焦点 */
    val accent: Color get() = Blue.B500

    val primary: Color get() = Neutral900
    val danger: Color get() = Role.Red450
    val success: Color get() = Role.Green450
    val warning: Color get() = Role.Yellow200
    val pro: Color get() = Role.Violet450
}

object CdsBorder {
    val normal: Color get() = alpha2
    val strong: Color get() = alpha3
    /** 发丝边：高分屏 0.5px 补偿 */
    // 发丝边：从 6% 提到 16%。
    // 因为画布与卡片改成「微对比」（差 14 点），边界主要靠这条线承担，
    // 6% 太淡看不出，16% 对卡片是 1.63:1，清晰但不生硬。
    val hairline: Color get() =
        if (IsDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.16f)
}

// ── 7. on-* 不是白色常量（原版明确警告）──
object CdsOn {
    val brand: Color get() = Color.White
    val accent: Color get() = Color.White
    /** 绿底压深字，否则对比度掉到 2:1 以下 */
    val success: Color get() = Gray.G900
    /** 黄底压深字 */
    val warning: Color get() = Gray.G900
    val danger: Color get() = Color.White
}

// ══════════════════════════════════════════════════════════════════
// 品牌角色（单一主色）
//
// 全 App 只允许一套主色：品牌深蓝 #174B8E。
// 之前各模块各写各的强调色（U净紫蓝 #4643CE、日程绿、课表 #2B6CB0），
// 页面一多就「谁都不像同一个 App」。现在凡是「主操作 / 选中态 / 强调数字」
// 一律走这里，模块不再自带主色。
//
// ★ ink 与 fill 分开的原因：#174B8E 在深色画布 #0B0B0B 上对比度只有 2.6:1，
//   直接当文字用会读不出来。深色下文字与图标改用提亮档 #8AB4F0（9.2:1），
//   实心填充（按钮底）仍用 #174B8E 配白字（8.5:1）。
// ══════════════════════════════════════════════════════════════════
object CdsBrand {
    /** 品牌文字 / 图标 / 链接：深色下自动提亮，保证 4.5:1 以上 */
    val ink: Color get() = if (IsDark) Color(0xFF8AB4F0) else Blue.B400  // ux:ignore

    /**
     * 品牌实心填充（主按钮底、选中胶囊底）。
     *
     * ★ 深色下不能直接用 #174B8E：它对 #0B0B0B 画布只有 2.25:1，
     *   实心按钮的边界会糊进背景。深色抬到 #2A5FA8（3.06:1 边界、
     *   配白字 6.4:1），浅色仍是品牌原色。
     */
    val fill: Color get() = if (IsDark) Color(0xFF2A5FA8) else Blue.B400  // ux:ignore

    /** 实心填充上的前景 */
    val onFill: Color get() = Color.White

    /** 品牌淡底（次级按钮、选中行底、徽章底） */
    val soft: Color get() = if (IsDark) Blue.B600 else Color(0xFFE8EDF4)  // ux:ignore

    /** 淡底上的前景 */
    val onSoft: Color get() = if (IsDark) Color(0xFFA8CFFF) else Blue.B400  // ux:ignore

    /** 品牌描边（选中态边框、焦点环） */
    val border: Color get() = if (IsDark) Color(0xFF2E5AAC) else Color(0xFFBBD0EA)  // ux:ignore
}

// ══════════════════════════════════════════════════════════════════
// 语义状态色
//
// 改造前 UI 层散着 5 种危险红（#D8402F / #D64541 / #D2483F / #C53030 / #D93B3B）
// 和 3 种蓝，同一个「出错」在不同页面长得不一样。这里收敛成四个角色，
// 每个角色给「文字色 + 淡底」两档，明暗各一套。
//
// 取值按 WCAG 2.2 AA 校过：文字档对白底 / 深色画布都 ≥ 4.5:1。
//   danger  明 #C53030（5.5:1） 暗 #FF6B61（7.1:1）
//   success 明 #007A00（5.6:1） 暗 #4ADE80（9.9:1）
//   warning 明 #9A6700（4.8:1） 暗 #FAB219（11.4:1）
//   info    明 #1F66C0（5.6:1） 暗 #8AB4F0（9.2:1）
// ══════════════════════════════════════════════════════════════════
object CdsRole {
    val danger: Color get() = if (IsDark) Color(0xFFFF6B61) else Color(0xFFC53030)  // ux:ignore
    val dangerSoft: Color get() = if (IsDark) Color(0xFF3A1E1E) else Color(0xFFFDECEC)  // ux:ignore

    val success: Color get() = if (IsDark) Color(0xFF4ADE80) else Color(0xFF007A00)  // ux:ignore
    val successSoft: Color get() = if (IsDark) Color(0xFF15301F) else Color(0xFFE4F7EF)  // ux:ignore

    val warning: Color get() = if (IsDark) Color(0xFFFAB219) else Color(0xFF9A6700)  // ux:ignore
    val warningSoft: Color get() = if (IsDark) Color(0xFF3A2E14) else Color(0xFFFEF3E0)  // ux:ignore

    val info: Color get() = if (IsDark) Color(0xFF8AB4F0) else Color(0xFF1F66C0)  // ux:ignore
    val infoSoft: Color get() = if (IsDark) Color(0xFF15263A) else Color(0xFFEBF8FF)  // ux:ignore
}

// ══════════════════════════════════════════════════════════════════
// 扩展调色板（本轮从屏幕层收敛上来的取值）
//
// 这些颜色原本散落在各屏幕里写死。值**原样保留**，所以视觉零变化；
// 收敛到这里是为了让「改一处、全局生效」成立，并且不再有屏幕直接写 ARGB。
// 命名是按色系 + 明度自动生成的占位名，后续应按业务语义重命名
// （例如 seatTaken / chartSeries2），并给深色模式补对应档位。
// ══════════════════════════════════════════════════════════════════
object CdsPalette {
    /** #92400e */
    val amber31: Color get() = Color(0xFF92400E)  // ux:ignore
    /** #b06a2e */
    val amber44: Color get() = Color(0xFFB06A2E)  // ux:ignore
    /** #c8701e */
    val amber45: Color get() = Color(0xFFC8701E)  // ux:ignore
    /** #c8701e */
    val amber45_2: Color get() = Color(0xFFC8701E)  // ux:ignore
    /** #e8890c */
    val amber48: Color get() = Color(0xFFE8890C)  // ux:ignore
    /** #e8890c */
    val amber48_2: Color get() = Color(0xFFE8890C)  // ux:ignore
    /** #c8a03a */
    val amber51: Color get() = Color(0xFFC8A03A)  // ux:ignore
    /** #f5a623 */
    val amber55: Color get() = Color(0xFFF5A623)  // ux:ignore
    /** #e8a33d */
    val amber57: Color get() = Color(0xFFE8A33D)  // ux:ignore
    /** #e8a33d */
    val amber57_2: Color get() = Color(0xFFE8A33D)  // ux:ignore
    /** #e8a33d */
    val amber57_3: Color get() = Color(0xFFE8A33D)  // ux:ignore
    /** #e8a33d */
    val amber57_4: Color get() = Color(0xFFE8A33D)  // ux:ignore
    /** 浅 #fff43f5e / 深 #ffff93a8 */
    val amber62_amber79: Color get() = if (IsDark) Color(0xFFFFFF93A8) else Color(0xFFFFF43F5E)  // ux:ignore
    /** 浅 #ffd43c3c / 深 #fff19994 */
    val amber62_amber80: Color get() = if (IsDark) Color(0xFFFFF19994) else Color(0xFFFFD43C3C)  // ux:ignore
    /** 浅 #ffd43c3c / 深 #fff19994 */
    val amber62_amber80_2: Color get() = if (IsDark) Color(0xFFFFF19994) else Color(0xFFFFD43C3C)  // ux:ignore
    /** #f5c451 */
    val amber64: Color get() = Color(0xFFF5C451)  // ux:ignore
    /** #ffd666 */
    val amber70: Color get() = Color(0xFFFFD666)  // ux:ignore
    /** #ffd666 */
    val amber70_2: Color get() = Color(0xFFFFD666)  // ux:ignore
    /** #ffc96b */
    val amber71: Color get() = Color(0xFFFFC96B)  // ux:ignore
    /** #ffc96b */
    val amber71_2: Color get() = Color(0xFFFFC96B)  // ux:ignore
    /** 浅 #fffeb2b2 / 深 #ff7c3a3a */
    val amber85_amber61: Color get() = if (IsDark) Color(0xFFFF7C3A3A) else Color(0xFFFFFEB2B2)  // ux:ignore
    /** #2b3441 */
    val blue21: Color get() = Color(0xFF2B3441)  // ux:ignore
    /** #1560bd */
    val blue41: Color get() = Color(0xFF1560BD)  // ux:ignore
    /** #1d4ed8 */
    val blue48: Color get() = Color(0xFF1D4ED8)  // ux:ignore
    /** #3a54d4 */
    val blue53: Color get() = Color(0xFF3A54D4)  // ux:ignore
    /** #5b5bb8 */
    val blue54: Color get() = Color(0xFF5B5BB8)  // ux:ignore
    /** #4a7bc8 */
    val blue54_2: Color get() = Color(0xFF4A7BC8)  // ux:ignore
    /** #4a90d9 */
    val blue57: Color get() = Color(0xFF4A90D9)  // ux:ignore
    /** #4e6ef2 */
    val blue63: Color get() = Color(0xFF4E6EF2)  // ux:ignore
    /** #4e6ef2 */
    val blue63_2: Color get() = Color(0xFF4E6EF2)  // ux:ignore
    /** #4e6ef2 */
    val blue63_3: Color get() = Color(0xFF4E6EF2)  // ux:ignore
    /** #4e6ef2 */
    val blue63_4: Color get() = Color(0xFF4E6EF2)  // ux:ignore
    /** #9aa3b2 */
    val blue65: Color get() = Color(0xFF9AA3B2)  // ux:ignore
    /** #5b8def */
    val blue65_2: Color get() = Color(0xFF5B8DEF)  // ux:ignore
    /** #8ec3f0 */
    val blue75: Color get() = Color(0xFF8EC3F0)  // ux:ignore
    /** #93a8f6 */
    val blue77: Color get() = Color(0xFF93A8F6)  // ux:ignore
    /** #c9d4fb */
    val blue89: Color get() = Color(0xFFC9D4FB)  // ux:ignore
    /** #000000 */
    val gray0: Color get() = Color(0xFF000000)  // ux:ignore
    /** 浅 #ffffffff / 深 #ff1c1c20 */
    val gray100_red55: Color get() = if (IsDark) Color(0xFFFF1C1C20) else Color(0xFFFFFFFFFF)  // ux:ignore
    /** 浅 #ffffffff / 深 #ff1c1c20 */
    val gray100_red55_2: Color get() = if (IsDark) Color(0xFFFF1C1C20) else Color(0xFFFFFFFFFF)  // ux:ignore
    /** 浅 #ffffffff / 深 #ff1c1c20 */
    val gray100_red55_3: Color get() = if (IsDark) Color(0xFFFF1C1C20) else Color(0xFFFFFFFFFF)  // ux:ignore
    /** #9a9aa0 */
    val gray62: Color get() = Color(0xFF9A9AA0)  // ux:ignore
    /** #b0b0b8 */
    val gray71: Color get() = Color(0xFFB0B0B8)  // ux:ignore
    /** #047857 */
    val green24: Color get() = Color(0xFF047857)  // ux:ignore
    /** #00a87a */
    val green33: Color get() = Color(0xFF00A87A)  // ux:ignore
    /** #2e9e5b */
    val green40: Color get() = Color(0xFF2E9E5B)  // ux:ignore
    /** #34a853 */
    val green43: Color get() = Color(0xFF34A853)  // ux:ignore
    /** #34a853 */
    val green43_2: Color get() = Color(0xFF34A853)  // ux:ignore
    /** #2ebe86 */
    val green46: Color get() = Color(0xFF2EBE86)  // ux:ignore
    /** #2ebe86 */
    val green46_2: Color get() = Color(0xFF2EBE86)  // ux:ignore
    /** #8fdcc0 */
    val green71: Color get() = Color(0xFF8FDCC0)  // ux:ignore
    /** #8fdcc0 */
    val green71_2: Color get() = Color(0xFF8FDCC0)  // ux:ignore
    /** #8fdcc0 */
    val green71_3: Color get() = Color(0xFF8FDCC0)  // ux:ignore
    /** 浅 #ff11644b / 深 #ff7fd9bc */
    val pink53_pink75: Color get() = if (IsDark) Color(0xFFFF7FD9BC) else Color(0xFFFF11644B)  // ux:ignore
    /** 浅 #ff179669 / 深 #ff7fdca8 */
    val pink55_pink75: Color get() = if (IsDark) Color(0xFFFF7FDCA8) else Color(0xFFFF179669)  // ux:ignore
    /** 浅 #ff179669 / 深 #ff7fdca8 */
    val pink55_pink75_2: Color get() = if (IsDark) Color(0xFFFF7FDCA8) else Color(0xFFFF179669)  // ux:ignore
    /** 浅 #ff2563eb / 深 #ff7fb2ff */
    val pink57_pink75: Color get() = if (IsDark) Color(0xFFFF7FB2FF) else Color(0xFFFF2563EB)  // ux:ignore
    /** #e9b8d2 */
    val pink82: Color get() = Color(0xFFE9B8D2)  // ux:ignore
    /** 浅 #ffe6faf3 / 深 #ff12332b */
    val pink95_red54: Color get() = if (IsDark) Color(0xFFFF12332B) else Color(0xFFFFE6FAF3)  // ux:ignore
    /** 浅 #ffedf2f7 / 深 #ff2a2d36 */
    val pink96_red58: Color get() = if (IsDark) Color(0xFFFF2A2D36) else Color(0xFFFFEDF2F7)  // ux:ignore
    /** 浅 #ffeff6ff / 深 #ff16324f */
    val pink97_red54: Color get() = if (IsDark) Color(0xFFFF16324F) else Color(0xFFFFEFF6FF)  // ux:ignore
    /** 浅 #fff0f4f8 / 深 #ff2c2f37 */
    val pink97_red59: Color get() = if (IsDark) Color(0xFFFF2C2F37) else Color(0xFFFFF0F4F8)  // ux:ignore
    /** #2a1a1a */
    val red13: Color get() = Color(0xFF2A1A1A)  // ux:ignore
    /** #c03a3a */
    val red49: Color get() = Color(0xFFC03A3A)  // ux:ignore
    /** #e94814 */
    val red50: Color get() = Color(0xFFE94814)  // ux:ignore
    /** #e94814 */
    val red50_2: Color get() = Color(0xFFE94814)  // ux:ignore
    /** #d14343 */
    val red54: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_10: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_11: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_12: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_13: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_14: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_15: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_16: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_17: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_18: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_19: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_2: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_20: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_21: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_22: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_3: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_4: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_5: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_6: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_7: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_8: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d14343 */
    val red54_9: Color get() = Color(0xFFD14343)  // ux:ignore
    /** #d64545 */
    val red55: Color get() = Color(0xFFD64545)  // ux:ignore
    /** #d64545 */
    val red55_2: Color get() = Color(0xFFD64545)  // ux:ignore
    /** 浅 #ff1a202c / 深 #fff0f1f5 */
    val red55_red97: Color get() = if (IsDark) Color(0xFFFFF0F1F5) else Color(0xFFFF1A202C)  // ux:ignore
    /** 浅 #ff1f2430 / 深 #ffeff0f3 */
    val red56_red97: Color get() = if (IsDark) Color(0xFFFFEFF0F3) else Color(0xFFFF1F2430)  // ux:ignore
    /** 浅 #ff1f2430 / 深 #ffeff0f3 */
    val red56_red97_2: Color get() = if (IsDark) Color(0xFFFFEFF0F3) else Color(0xFFFF1F2430)  // ux:ignore
    /** 浅 #ff3a54d4 / 深 #ffa8bdf8 */
    val red61_red83: Color get() = if (IsDark) Color(0xFFFFA8BDF8) else Color(0xFFFF3A54D4)  // ux:ignore
    /** #f25757 */
    val red65: Color get() = Color(0xFFF25757)  // ux:ignore
    /** 浅 #ff6b4bd4 / 深 #ffbba6f5 */
    val red65_red83: Color get() = if (IsDark) Color(0xFFFFBBA6F5) else Color(0xFFFF6B4BD4)  // ux:ignore
    /** 浅 #ff4a5568 / 深 #ffc3c8d2 */
    val red65_red88: Color get() = if (IsDark) Color(0xFFFFC3C8D2) else Color(0xFFFF4A5568)  // ux:ignore
    /** 浅 #ff4a5568 / 深 #ffc3c8d2 */
    val red65_red88_2: Color get() = if (IsDark) Color(0xFFFFC3C8D2) else Color(0xFFFF4A5568)  // ux:ignore
    /** 浅 #ff5b6472 / 深 #ffa9b0bc */
    val red68_red83: Color get() = if (IsDark) Color(0xFFFFA9B0BC) else Color(0xFFFF5B6472)  // ux:ignore
    /** 浅 #ff5b6472 / 深 #ffa9b0bc */
    val red68_red83_2: Color get() = if (IsDark) Color(0xFFFFA9B0BC) else Color(0xFFFF5B6472)  // ux:ignore
    /** 浅 #ff667085 / 深 #ff98a0ae */
    val red70_red80: Color get() = if (IsDark) Color(0xFFFF98A0AE) else Color(0xFFFF667085)  // ux:ignore
    /** #ff9b95 */
    val red79: Color get() = Color(0xFFFF9B95)  // ux:ignore
    /** #f3a0a0 */
    val red79_2: Color get() = Color(0xFFF3A0A0)  // ux:ignore
    /** 浅 #ff9aa3b2 / 深 #ff828a9a */
    val red80_red75: Color get() = if (IsDark) Color(0xFFFF828A9A) else Color(0xFFFF9AA3B2)  // ux:ignore
    /** 浅 #ff9aa3b2 / 深 #ff828a9a */
    val red80_red75_2: Color get() = if (IsDark) Color(0xFFFF828A9A) else Color(0xFFFF9AA3B2)  // ux:ignore
    /** 浅 #ffa0aec0 / 深 #ff737b89 */
    val red81_red73: Color get() = if (IsDark) Color(0xFFFF737B89) else Color(0xFFFFA0AEC0)  // ux:ignore
    /** #f2c6b6 */
    val red83: Color get() = Color(0xFFF2C6B6)  // ux:ignore
    /** #f4b8b8 */
    val red84: Color get() = Color(0xFFF4B8B8)  // ux:ignore
    /** 浅 #ffc2c9d6 / 深 #ff5a6170 */
    val red88_red68: Color get() = if (IsDark) Color(0xFFFF5A6170) else Color(0xFFFFC2C9D6)  // ux:ignore
    /** 浅 #ffcbd5e1 / 深 #ff3a3f4b */
    val red90_red61: Color get() = if (IsDark) Color(0xFFFF3A3F4B) else Color(0xFFFFCBD5E1)  // ux:ignore
    /** 浅 #ffcbd5e0 / 深 #ff56606e */
    val red90_red67: Color get() = if (IsDark) Color(0xFFFF56606E) else Color(0xFFFFCBD5E0)  // ux:ignore
    /** 浅 #ffd7dce5 / 深 #ff3a3e4a */
    val red92_red61: Color get() = if (IsDark) Color(0xFFFF3A3E4A) else Color(0xFFFFD7DCE5)  // ux:ignore
    /** 浅 #ffe2e2e8 / 深 #ff303037 */
    val red94_red59: Color get() = if (IsDark) Color(0xFFFF303037) else Color(0xFFFFE2E2E8)  // ux:ignore
    /** 浅 #ffe3e7ef / 深 #ff2a2d36 */
    val red95_red58: Color get() = if (IsDark) Color(0xFFFF2A2D36) else Color(0xFFFFE3E7EF)  // ux:ignore
    /** 浅 #ffededf0 / 深 #ff26262b */
    val red96_red57: Color get() = if (IsDark) Color(0xFFFF26262B) else Color(0xFFFFEDEDF0)  // ux:ignore
    /** 浅 #ffeceefe / 深 #ff232a45 */
    val red96_red57_2: Color get() = if (IsDark) Color(0xFFFF232A45) else Color(0xFFFFECEEFE)  // ux:ignore
    /** 浅 #fff0ecfd / 深 #ff292348 */
    val red96_red57_3: Color get() = if (IsDark) Color(0xFFFF292348) else Color(0xFFFFF0ECFD)  // ux:ignore
    /** 浅 #ffedf0f5 / 深 #ff2a2d36 */
    val red96_red58: Color get() = if (IsDark) Color(0xFFFF2A2D36) else Color(0xFFFFEDF0F5)  // ux:ignore
    /** 浅 #fff2f4f8 / 深 #ff2a2d36 */
    val red97_red58: Color get() = if (IsDark) Color(0xFFFF2A2D36) else Color(0xFFFFF2F4F8)  // ux:ignore
    /** 浅 #fff2f5f9 / 深 #ff2a2d36 */
    val red97_red58_2: Color get() = if (IsDark) Color(0xFFFF2A2D36) else Color(0xFFFFF2F5F9)  // ux:ignore
    /** 浅 #fff7f8fa / 深 #ff0a0a0d */
    val red98_red52: Color get() = if (IsDark) Color(0xFFFF0A0A0D) else Color(0xFFFFF7F8FA)  // ux:ignore
    /** 浅 #fff7f7f9 / 深 #ff16161a */
    val red98_red54: Color get() = if (IsDark) Color(0xFFFF16161A) else Color(0xFFFFF7F7F9)  // ux:ignore
    /** 浅 #fff4f6f9 / 深 #ff1d1d22 */
    val red98_red56: Color get() = if (IsDark) Color(0xFFFF1D1D22) else Color(0xFFFFF4F6F9)  // ux:ignore
    /** 浅 #fff6f7f9 / 深 #ff23252b */
    val red98_red57: Color get() = if (IsDark) Color(0xFFFF23252B) else Color(0xFFFFF6F7F9)  // ux:ignore
    /** #805ad5 */
    val violet59: Color get() = Color(0xFF805AD5)  // ux:ignore
    /** #9c6ade */
    val violet64: Color get() = Color(0xFF9C6ADE)  // ux:ignore
    /** #8b6cf0 */
    val violet68: Color get() = Color(0xFF8B6CF0)  // ux:ignore
    /** #9b8ae6 */
    val violet72: Color get() = Color(0xFF9B8AE6)  // ux:ignore
}
