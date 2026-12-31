package com.aggapp.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.common.cdsTopSpecular
import com.schedule.rachelding.ui.common.rememberAppHaptics
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsFill
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsText

/**
 * 快递模块里的按钮 —— 统一 SchedR 玻璃微光体系（大圆角 + 顶缘高光 + 弹簧按压 + 轻触觉）。
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(CdsRadius.xl),
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: androidx.compose.material3.ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = rememberAppHaptics()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = CdsMotion.fast(),
        label = "aggBtnPress",
    )
    val btnShape = RoundedCornerShape(CdsRadius.xl)
    val bg = if (enabled) CdsBrand.fill else {
        if (IsDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    }
    Box(
        modifier
            .graphicsLayer {
                val s = if (CdsReduceMotion.enabled) scale else 1f
                scaleX = s
                scaleY = s
            }
            .heightIn(min = 46.dp)
            .clip(btnShape)
            .background(bg)
            .then(if (enabled) Modifier.cdsTopSpecular() else Modifier)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptics.tap()
                    onClick()
                },
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) CdsFill.onBrand else CdsText.disabled,
            LocalTextStyle provides LocalTextStyle.current.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) { content() }
        }
    }
}

@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(CdsRadius.xl),
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: androidx.compose.material3.ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = rememberAppHaptics()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.975f else 1f,
        animationSpec = CdsMotion.fast(),
        label = "aggOutlinePress",
    )
    val btnShape = RoundedCornerShape(CdsRadius.xl)
    Box(
        modifier
            .graphicsLayer {
                val s = if (CdsReduceMotion.enabled) scale else 1f
                scaleX = s
                scaleY = s
            }
            .heightIn(min = 44.dp)
            .clip(btnShape)
            .background(if (IsDark) Color.White.copy(alpha = 0.045f) else Color.Black.copy(alpha = 0.025f))
            .border(0.8.dp, if (enabled) CdsBorder.strong else CdsBorder.normal, btnShape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptics.tap()
                    onClick()
                },
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) CdsText.primary else CdsText.disabled,
            LocalTextStyle provides LocalTextStyle.current.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            ),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) { content() }
        }
    }
}

@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(CdsRadius.md),
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    elevation: androidx.compose.material3.ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = CdsMotion.fast(),
        label = "aggTextBtnPress",
    )
    Box(
        modifier
            .graphicsLayer {
                val s = if (CdsReduceMotion.enabled) scale else 1f
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(CdsRadius.md))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) CdsText.secondary else CdsText.disabled,
            LocalTextStyle provides LocalTextStyle.current.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) { content() }
        }
    }
}

val buttonTextOnBrand: Color get() = CdsFill.onBrand
val buttonTextSecondary: Color get() = CdsText.secondary
