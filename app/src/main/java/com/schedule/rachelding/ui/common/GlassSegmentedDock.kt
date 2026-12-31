package com.schedule.rachelding.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.schedule.rachelding.ui.glass.FlClashLiquidGlassDock
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.appBackground

/** 全站统一的「物理按键」轻震薄包装（实现见 [rememberAppHaptics]）。 */
@Composable
fun rememberGlassHaptic(): () -> Unit {
    val haptics = rememberAppHaptics()
    return remember(haptics) { { haptics.tap() } }
}

/**
 * 主界面底栏占掉的高度。
 *
 * 62dp 玻璃栏 + 6dp 底距 + 选中滑块外溢（lensOverhang 10dp）+ 右侧圆钮阴影 ≈ 80dp，
 * 再留 24dp 呼吸 —— 2.1.101 实测 84dp 时最后一张卡仍被玻璃栏压住一截，所以抬到 104dp。
 *
 * 嵌进 Tab 内容区的页面，底部要留这么多，**并且要叠加 navigationBarsPadding()**
 * （底栏自己就坐在导航栏内边距之上，手势导航 / 三键导航两种都靠这一条对齐）。
 */
val MainDockInset = 104.dp

/**
 * @param showIcon 3 字以上的长标签默认只显示文字：四个字带图标会把整条栏挤满、字被截断
 *                 （学习页「空闲教室 / 座位预约」加「回家」后就是这样）。
 * @param glyph 动态图标字形（24 格手绘，描边↔实心双态）；为空时退回静态 [icon] 兼容兜底。
 */
data class GlassDockItem(
    val label: String,
    val icon: ImageVector,
    val showIcon: Boolean = label.length <= 2,
    val glyph: MenuGlyph? = null,
)

/**
 * youwu 同款液态玻璃分段菜单栏：
 * - 胶囊晶体托盘 + 选中滑块（凸透镜折射、果冻回弹）
 * - 选中换项时给一次轻震（由 [rememberGlassHaptic] 触发）
 * - 传入 [GlassDockItem.glyph] 时与底栏同款：换项播动作、再点已选中项重播、透镜内外同一帧
 */
@Composable
fun GlassSegmentedDock(
    items: List<GlassDockItem>,
    selected: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    barHeight: Dp = 46.dp,
    barPadding: Dp = 4.dp,
    lensGrowth: Dp = 5.dp,
    lensOverhang: Dp = 6.dp,
    accentTint: Color = BrandGreen,
    idleTint: Color = InkDark,
    fontSize: TextUnit = 13.sp,
    iconSize: Dp = 16.dp,
) {
    if (items.isEmpty()) return
    // 折射源：页面画布背景（youwu 的页内菜单栏采样的是氛围背景图，不是正在录制的页面内容，
    // 用主框架的 layerBackdrop 会递归把整页记进自己而栈溢出）。滚动卡片不参与菜单栏折射。
    val backdrop = rememberCanvasBackdrop {
        drawRect(brush = appBackground())
    }
    val haptic = rememberGlassHaptic()
    val latestSelected by rememberUpdatedState(selected.coerceIn(0, items.size - 1))
    val latestOnSelected by rememberUpdatedState(onSelected)
    val glyphs = rememberMenuGlyphAnimator(items.size, latestSelected)
    FlClashLiquidGlassDock(
        count = items.size,
        selected = latestSelected,
        onSelected = { idx ->
            if (idx != latestSelected) haptic()
            latestOnSelected(idx)
        },
        onReselected = { idx -> glyphs.reselect(idx) },
        onPress = { idx -> glyphs.press(idx) },
        backdrop = backdrop,
        modifier = modifier,
        barHeight = barHeight,
        barPadding = barPadding,
        lensGrowth = lensGrowth,
        lensOverhang = lensOverhang,
        accentTint = accentTint,
        idleTint = idleTint,
    ) { idx, tint, scale ->
        val item = items.getOrNull(idx) ?: items.first()
        Row(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.showIcon) {
                val glyph = item.glyph
                if (glyph != null) {
                    MenuGlyphIcon(
                        glyph = glyph,
                        motion = glyphs[idx],
                        tint = tint,
                        modifier = Modifier
                            .size(iconSize)
                            .semantics { contentDescription = item.label },
                    )
                } else {
                    Icon(item.icon, contentDescription = item.label, tint = tint, modifier = Modifier.size(iconSize))
                }
            }
            Text(
                text = item.label,
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                color = tint,
                maxLines = 1,
            )
        }
    }
}
