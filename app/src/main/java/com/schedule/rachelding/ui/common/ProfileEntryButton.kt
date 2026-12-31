package com.schedule.rachelding.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.schedule.rachelding.ui.glass.FlClashGlassStyle
import com.schedule.rachelding.ui.glass.flClashElasticPress
import com.schedule.rachelding.ui.glass.flClashLiquidGlass
import com.schedule.rachelding.ui.glass.rememberFlClashTouchGlow
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.SkyInkPrimary
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsDotMode
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsStatusDot

/** 右上角「我的」入口圆钮（底栏已不放「我的」Tab，改由首页/课表右上角进入） */
@Composable
fun ProfileEntryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(CardWhite)
            .border(0.5.dp, CdsBorder.hairline, CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "我的" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(CdsIcons.Person, null, tint = InkDark, modifier = Modifier.size(20.dp))
    }
}

/**
 * 右上角玻璃圆钮本体（照抄 youwu 的 NativeGlassCircleButton）：
 *   · 44dp 正圆，液态玻璃（FlClash 着色器，折射 + 边缘高光）
 *   · 按压走 ElasticPress（Spring 311f / 0.593 回弹），并带触摸发光
 *   · 图标颜色用 SkyInkPrimary（天幕亮时用深字，暗时用亮字）
 *   · 点击先震一下（KEYBOARD_TAP，忽略系统触感总开关）
 */
@Composable
private fun GlassCircleCore(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    badgeDot: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val touchGlow = rememberFlClashTouchGlow(interaction, peakStrength = 0.24f)
    val haptic = rememberGlassHaptic()
    val isDark = com.schedule.rachelding.ui.theme.IsDark
    val style = remember(isDark) { FlClashGlassStyle.button(isDark) }
    val glowOffsetFn = remember(touchGlow) { { touchGlow.offsetState.value } }
    val glowStrengthFn = remember(touchGlow) { { touchGlow.strengthState.value } }
    // 有红点提醒时：进场或新到达轻摆一次（衰减摆动），绝不持续乱晃
    val swing = remember { Animatable(0f) }
    LaunchedEffect(badgeDot) {
        if (badgeDot && CdsReduceMotion.enabled) {
            swing.animateTo(11f, tween(90, easing = CdsMotion.EaseOut))
            swing.animateTo(-9f, tween(110, easing = CdsMotion.EaseInOut))
            swing.animateTo(5f, tween(100, easing = CdsMotion.EaseInOut))
            swing.animateTo(0f, tween(110, easing = CdsMotion.EaseOut))
        } else {
            swing.snapTo(0f)
        }
    }
    Box(
        modifier
            .size(44.dp)
            .flClashElasticPress(interaction, maxScaleDelta = 0.075f)
            .flClashLiquidGlass(
                backdrop = backdrop,
                style = style,
                glowOffsetPx = glowOffsetFn,
                glowStrength = glowStrengthFn,
                glowReachDp = 28f,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                haptic()
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            null,
            tint = SkyInkPrimary,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer {
                    rotationZ = swing.value
                    transformOrigin = TransformOrigin(0.5f, 0.15f)
                },
        )
        if (badgeDot) {
            CdsStatusDot(
                color = CdsRole.danger,
                size = 8.dp,
                mode = CdsDotMode.Breathing,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 8.dp),
            )
        }
    }
}

/** 右上角圆形「我的」按钮（你今日页 / 服务页 / 学习页 / 课表页共用这一颗） */
@Composable
fun GlassProfileButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    GlassCircleCore(
        icon = CdsIcons.Person,
        contentDescription = "我的",
        onClick = onClick,
        backdrop = backdrop,
        modifier = modifier,
    )
}

/** 右上角通用玻璃圆钮：消息中心（铃铛）/ 加号这类同级动作，与「我的」同尺寸同材质 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    badgeDot: Boolean = false,
) {
    GlassCircleCore(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        backdrop = backdrop,
        modifier = modifier,
        badgeDot = badgeDot,
    )
}

/**
 * 四个一级页共用的右上角顶栏槽位：固定 64dp 高，内容自动垂直居中，右上角放同一颗「我的」圆钮。
 *
 * ★ [trailing] 槽位固定占 44dp（没传也占位）：切页时「我的」不会因为少了一颗按钮往右挪，
 *   铃铛 / 加号也永远落在同一个位置。
 */
@Composable
fun PageTopBarSlot(
    backdrop: Backdrop,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { content() }
        Spacer(Modifier.width(6.dp))
        Box(Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp), contentAlignment = Alignment.Center) { trailing?.invoke() }
        Spacer(Modifier.width(8.dp))
        GlassProfileButton(onClick = onOpenProfile, backdrop = backdrop)
    }
}
