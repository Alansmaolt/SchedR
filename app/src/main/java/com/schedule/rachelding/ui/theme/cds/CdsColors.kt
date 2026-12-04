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
    val G0 = Color(0xFFFFFFFF)
    val G10 = Color(0xFFFBFBFC)
    val G20 = Color(0xFFF7F7F9)   // 微冷：与项目原画布同色相
    val G50 = Color(0xFFEFEFF2)   // 微冷：暗色模式正文色，避免发黄
    val G100 = Color(0xFFE7E7EA)  // 微冷：暗色模式次级文字
    val G200 = Color(0xFFC3C2B7)
    val G300 = Color(0xFFA5A49A)
    val G400 = Color(0xFF898781)
    val G500 = Color(0xFF6D6B67)
    val G600 = Color(0xFF52514E)
    val G800 = Color(0xFF20201F)
    val G830 = Color(0xFF1A1A19)
    val G850 = Color(0xFF151515)
    val G900 = Color(0xFF0B0B0B)
}

/** 品牌色相家族（本 App 深蓝，替代原版的 clay 陶土） */
object Blue {
    val B250 = Color(0xFF86B6EF)
    val B400 = Color(0xFF174B8E)   // 主品牌（原 BrandGreen）
    val B450 = Color(0xFF174B8E)
    val B500 = Color(0xFF2A78D6)   // accent
    val B600 = Color(0xFF132C4F)   // 深压暗面
}

/** 语义角色色（原版九色相里本 App 用到的那几个） */
object Role {
    val Red450 = Color(0xFFD03B3B)      // danger
    val Green450 = Color(0xFF009300)    // success
    val Yellow200 = Color(0xFFFAB219)   // warning
    val Violet450 = Color(0xFF7161E0)   // pro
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
    /** 品牌填充：本 App 深蓝，明暗不变 */
    val brand: Color get() = Blue.B400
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
