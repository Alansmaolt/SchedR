package com.schedule.rachelding.ui.profile

import com.schedule.rachelding.ui.theme.AccentOnColor

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.R
import com.schedule.rachelding.data.local.AppIconStyle
import com.schedule.rachelding.data.local.AppIconVariant
import com.schedule.rachelding.data.local.IconStyleRules
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsType

/**
 * 新版桌面图标预览 / 展示的小组件（01 朱砂书签、04 黑曜切面、03 薄荷回环）。
 *
 * 预览图来自 drawable-nodpi/icon_preview_*.png —— 由真实图标原稿裁成圆角方块，
 * 和桌面上看到的形状一致；不再用 adaptive-icon 直接 toBitmap（会抛异常）。
 */
@Composable
fun AppIconArt(
    variant: AppIconVariant,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    contentDescription: String? = null,
) {
    val res = when (variant) {
        AppIconVariant.BOOKMARK -> R.drawable.icon_preview_bookmark
        AppIconVariant.OBSIDIAN -> R.drawable.icon_preview_obsidian
        AppIconVariant.MINT -> R.drawable.icon_preview_mint
    }
    Image(
        painter = painterResource(res),
        contentDescription = contentDescription ?: "${variant.number} ${variant.label}",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}

/** 按「选择 + 当前 App 实际深浅」解析出实际图案。 */
@Composable
fun CurrentAppIcon(
    style: AppIconStyle,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    contentDescription: String? = null,
) {
    AppIconArt(
        variant = IconStyleRules.resolve(style, IsDark),
        modifier = modifier,
        size = size,
        contentDescription = contentDescription,
    )
}

/** 当前实际图案的强调色（欢迎页柔光 / 勾选等小面积点缀用）。 */
fun appIconAccent(variant: AppIconVariant): Color = when (variant) {
    AppIconVariant.BOOKMARK -> Color(0xFFE8552B)
    AppIconVariant.OBSIDIAN -> Color(0xFFB9CF3C)
    AppIconVariant.MINT -> Color(0xFF2F9D77)
}

/**
 * 桌面图标选择器。
 *
 * 两张卡：
 *   1. 「随外观」—— 默认。浅色用 01 朱砂书签、深色用 04 黑曜切面，预览跟随当前 App 主题；
 *   2. 「薄荷回环」—— 可选 03，选定后固定，不随深浅切换。
 *
 * 选中项用边框 + 勾选圆点 + 语义（RadioButton）三重表达，不只靠颜色。
 * 选 03 后下方出现「恢复随外观默认」，恢复后立即按当前 App 主题预览 01 / 04。
 */
@Composable
fun IconStylePicker(
    current: AppIconStyle,
    onPick: (AppIconStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = IsDark
    val autoVariant = IconStyleRules.resolve(AppIconStyle.AUTO, dark)

    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CdsSpace.md),
        ) {
            IconStyleCard(
                style = AppIconStyle.AUTO,
                previewVariant = autoVariant,
                selected = current == AppIconStyle.AUTO,
                title = "随外观",
                subtitle = "浅色 01 · 深色 04",
                onClick = { onPick(AppIconStyle.AUTO) },
            )
            IconStyleCard(
                style = AppIconStyle.MINT,
                previewVariant = AppIconVariant.MINT,
                selected = current == AppIconStyle.MINT,
                title = "薄荷回环",
                subtitle = "03 · 浅深色通用",
                onClick = { onPick(AppIconStyle.MINT) },
            )
        }
        Spacer(Modifier.height(CdsSpace.sm))
        if (current == AppIconStyle.MINT) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
            ) {
                Text(
                    "已固定为薄荷回环，不随深浅切换",
                    fontSize = CdsType.caption,
                    color = InkMid,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(CdsRadius.panel))
                        .clickable(onClick = { onPick(AppIconStyle.AUTO) })
                        .padding(horizontal = CdsSpace.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "恢复随外观默认",
                        fontSize = CdsType.bodySm,
                        fontWeight = FontWeight.SemiBold,
                        color = CdsBrand.ink,
                        textAlign = TextAlign.End,
                    )
                }
            }
        } else {
            Text(
                "当前外观（${if (dark) "深色" else "浅色"}）使用 ${autoVariant.number} ${autoVariant.label}",
                fontSize = CdsType.caption,
                color = InkMid,
                modifier = Modifier.padding(start = CdsSpace.xs),
            )
        }
    }
}

@Composable
private fun RowScope.IconStyleCard(
    style: AppIconStyle,
    previewVariant: AppIconVariant,
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.96f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 320f),
        label = "icon-scale-${style.name}",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 320f),
        label = "icon-border-${style.name}",
    )
    val shape = RoundedCornerShape(CdsRadius.xl)
    Column(
        Modifier
            .weight(1f)
            .scale(scale)
            .clip(shape)
            // ★ 深色模式：用 CDS Surface 1（明 #fbfbfc / 暗 #151515），随主题走
            .background(CdsSurface.s1)
            .border(borderWidth, if (selected) BrandGreen else CdsBorder.hairline, shape)
            .selectable(
                selected = selected,
                interactionSource = null,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = CdsSpace.md, horizontal = CdsSpace.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            AppIconArt(
                variant = previewVariant,
                size = 52.dp,
                contentDescription = "${title}：${previewVariant.number} ${previewVariant.label}",
            )
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(17.dp)
                        .clip(CircleShape)
                        .background(BrandGreen),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        CdsIcons.Check,
                        contentDescription = "已选中",
                        tint = AccentOnColor,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(CdsSpace.sm))
        Text(
            title,
            fontSize = CdsType.body,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = InkDark,
            maxLines = 1,
        )
        Text(
            subtitle,
            fontSize = 11.sp,
            color = InkGray,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
