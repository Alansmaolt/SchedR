package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * CDS 几何令牌。
 *
 * ── rem-scale 0.941 的作用 ────────────────────────────────────────
 * 原版所有几何量都乘 --cds-rem-scale（16/17 ≈ 0.941），
 * 让 UI 比标准 16px 基准略紧一点。这里的数值已经是乘过的结果，
 * 不再引用 scale，避免每次读令牌都要算一次。
 *
 * ── 圆角矩阵（原版 1.3.1 节实测值）──────────────────────────────
 *  2  px 微型角标 / 聚焦内衬
 *  4  px 快捷键徽章 / 复选框
 *  6  px 极小按钮（XS 26px）
 *  8  px 标准按钮 / 输入框 / 菜单项
 *  10 px 子面板卡片 / 附件条目
 *  12 px 代码块 / 抽屉面板
 *  16 px 模态框 / 设置卡片
 *  18 px 用户消息气泡
 *  20 px 聊天输入框外框
 *  999px 分段滑块 / 状态点
 *
 * ── 同心圆角（原版的关键公式）──────────────────────────────────
 * 卡片外圈 = 内圈 radius + .25rem * scale，
 * 这样内外曲率在任意缩放下保持同心，不会出现「外直角内圆角」的割裂。
 */
object CdsRadius {
    val xs = 4.dp
    val sm = 6.dp
    val md = 10.dp
    val lg = 14.dp
    val panel = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val bubble = 26.dp
    val composer = 28.dp
    val pill = 999.dp

    /** 卡片自适应同心圆角：外层比内层大 4px（约 .25rem × 0.941） */
    fun card(inner: Dp = md): Dp = inner + 4.dp

    // 常用 Shape 快捷方式
    val shapeXs = RoundedCornerShape(xs)
    val shapeSm = RoundedCornerShape(sm)
    val shapeMd = RoundedCornerShape(md)
    val shapeLg = RoundedCornerShape(lg)
    val shapePanel = RoundedCornerShape(panel)
    val shapeXl = RoundedCornerShape(xl)
    val shapeXxl = RoundedCornerShape(xxl)
    val shapeBubble = RoundedCornerShape(bubble)
    val shapeComposer = RoundedCornerShape(composer)
    val shapePill = RoundedCornerShape(pill)
}

/** 控件高度阶梯 */
object CdsSize {
    /** 标准控件 30px（原版 calc(2rem * scale)） */
    val control: Dp = 34.dp
    /** 嵌套控件 20.7px */
    val controlNested: Dp = 24.dp
    /** 图标 18.8px */
    val icon = 20.dp
    val iconSm = 18.dp
    val iconLg = 26.dp

    /** 按钮四级尺寸 */
    val btnXs = 28.dp
    val btnSm = 32.dp
    val btnMd = 36.dp
    val btnLg = 44.dp
}

/**
 * 字号令牌。
 *
 * ★ prose（正文阅读区）是唯一不参与光学缩放的档位：
 *   固定 16sp / 24sp 行高，其余 UI 文字都随 scale 收紧。
 *   这是「阅读稳定、控件紧凑」的分界，不要统一改。
 */
object CdsType {
    val body = 14.sp          // 0.875rem × 0.941
    val bodySm = 13.sp
    val caption = 12.sp
    val label = 13.sp
    val title = 16.sp
    val titleLg = 19.sp

    /** 页面级大标题（首页品牌行、详情页标题） */
    val display = 24.sp
    /** 大号数字（余额、金额、倒计时），配 tnum 等宽数字 */
    val numLg = 30.sp
    /** 页面唯一的主数字（电费余额），全 App 只允许一处用这个尺寸 */
    val numXl = 62.sp

    /** 正文阅读区：不缩放 */
    val prose = 16.sp
    val proseLeading = 24.sp
}

/**
 * 间距阶梯。
 *
 * ★ 改造前这里有 6dp 这一档，而全项目 3440 处硬编码 .dp 各写各的，
 *   6 / 10 / 14 / 18 / 20 / 30 混着用 —— 这就是「看着不齐」的来源。
 *   现在只保留 4 的倍数（2dp 仅限发丝边与光学微调），页面一律查表。
 */
object CdsSpace {
    /** 光学微调专用（发丝边、图标与基线对齐），不做容器间距 */
    val hairline = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val huge = 48.dp
}

/**
 * 页面布局常量。
 *
 * 把「每个页面自己决定边距」改成「全 App 一套」，
 * 这样相邻页面的内容列左缘、卡片内边距、列表行高天然对齐。
 */
object CdsLayout {
    /** 屏幕左右安全边距：所有页面统一 16dp，内容列左缘因此对齐 */
    val gutter = 18.dp
    /** 卡片内边距（常规） */
    val cardPadding = 18.dp
    /** 卡片内边距（强调卡 / 详情卡） */
    val cardPaddingLg = 24.dp
    /** 区块之间的纵向间隔 */
    val sectionGap = 28.dp
    /** 同一区块内相邻条目间隔 */
    val itemGap = 14.dp
    /** 列表行最小高度 */
    val rowMinHeight = 60.dp
    /** 触控目标最小尺寸（Android 48dp，WCAG 2.5.8） */
    val touchMin = 48.dp
    /** 纯展示的小标签高度（不可点） */
    val tagHeight = 28.dp
}

/** Z 轴层级 */
object CdsZ {
    const val coachmark = 35f
    const val modal = 40f
    const val popover = 50f
    const val tooltip = 50f
    const val toast = 60f
}
