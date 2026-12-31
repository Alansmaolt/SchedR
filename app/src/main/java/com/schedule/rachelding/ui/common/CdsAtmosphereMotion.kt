package com.schedule.rachelding.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastRoundToInt
import com.schedule.rachelding.ui.theme.AccentGlow
import com.schedule.rachelding.ui.theme.CurrentTheme
import com.schedule.rachelding.ui.theme.HasCustomBackdrop
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.ThemeMaterialTier
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.sign

/**
 * 逐位滚轮数字文本：
 * 只让发生变化的字符位做极克制的纵向滚动（120ms EaseSnap），未变化位与单位文字纹丝不动。
 * 遵循 [CdsReduceMotion]，关闭动效时直接渲染普通 [Text]。
 */
@Composable
fun CdsRollingText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    rollUp: Boolean = true,
) {
    val resolvedStyle = if (color != Color.Unspecified) style.copy(color = color) else style
    if (!CdsReduceMotion.enabled || text.length > 16) {
        Text(
            text = text,
            style = resolvedStyle,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
        return
    }
    val dir = if (rollUp) 1 else -1
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { idx, ch ->
            // 按「距右端位置」设 key：例如 10 → 9 位数变化时，个位始终对齐个位，不会整串乱跳
            val slotKey = text.length - idx
            key(slotKey) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        val dur = CdsReduceMotion.scale(CdsMotion.durSnap + 40)
                        (
                            slideInVertically(tween(dur, easing = CdsMotion.EaseSnap)) { h ->
                                (h * 0.42f * dir).fastRoundToInt()
                            } + fadeIn(tween(dur, easing = CdsMotion.EaseOut))
                        ) togetherWith (
                            slideOutVertically(tween(dur, easing = CdsMotion.EaseSnap)) { h ->
                                -(h * 0.36f * dir).fastRoundToInt()
                            } + fadeOut(tween((dur * 0.75f).toInt(), easing = CdsMotion.EaseInOut))
                        )
                    },
                    label = "cds-roll-$slotKey",
                ) { digit ->
                    Text(
                        text = digit.toString(),
                        style = resolvedStyle,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * 顶缘极细镜面高光条：画在内容之上、圆角裁切之内。
 * 随主题材质档位与深浅色自适应强度。
 */
fun Modifier.cdsTopSpecular(
    tint: Color? = null,
    alphaOverride: Float? = null,
): Modifier = this.drawWithContent {
    drawContent()
    val theme = CurrentTheme
    val dark = IsDark
    val tier = if (HasCustomBackdrop) ThemeMaterialTier.Atmospheric else theme.materialTier
    val baseAlpha = alphaOverride ?: when (tier) {
        ThemeMaterialTier.Atmospheric -> if (dark) 0.24f else 0.72f
        ThemeMaterialTier.Instrument -> if (dark) 0.16f else 0.60f
        ThemeMaterialTier.Print -> if (dark) 0.15f else 0.55f
    }
    if (baseAlpha <= 0.01f) return@drawWithContent
    val c = tint ?: if (dark && tier == ThemeMaterialTier.Atmospheric) {
        AccentGlow.copy(alpha = baseAlpha)
    } else {
        Color.White.copy(alpha = baseAlpha)
    }
    val y = 0.6.dp.toPx()
    val strokeW = 1.dp.toPx()
    drawLine(
        brush = Brush.horizontalGradient(
            listOf(Color.Transparent, c, c, Color.Transparent),
        ),
        start = Offset(size.width * 0.06f, y),
        end = Offset(size.width * 0.94f, y),
        strokeWidth = strokeW,
    )
}

/**
 * 事件型斜向微光扫过：
 * 仅在 [triggerKey] 变化（且非 null）时扫过一次（~650ms），扫完即止，绝不在后台空跑。
 */
fun Modifier.cdsCardSheen(
    triggerKey: Any?,
    tint: Color? = null,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled || triggerKey == null || !CdsReduceMotion.enabled) return@composed this
    val progress = remember { Animatable(1.5f) }
    LaunchedEffect(triggerKey) {
        progress.snapTo(-0.45f)
        progress.animateTo(
            targetValue = 1.45f,
            animationSpec = tween(durationMillis = 660, easing = FastOutSlowInEasing),
        )
    }
    val glowColor = tint ?: if (IsDark) AccentGlow else Color.White
    val peakAlpha = if (IsDark) 0.14f else 0.34f
    this.drawWithContent {
        drawContent()
        val p = progress.value
        if (p in -0.4f..1.4f) {
            val w = size.width
            val h = size.height
            val cx = w * p
            val band = (w * 0.36f).coerceAtLeast(80.dp.toPx())
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        glowColor.copy(alpha = peakAlpha * 0.45f),
                        glowColor.copy(alpha = peakAlpha),
                        glowColor.copy(alpha = peakAlpha * 0.45f),
                        Color.Transparent,
                    ),
                    start = Offset(cx - band, 0f),
                    end = Offset(cx + band * 0.45f, h),
                ),
            )
        }
    }
}

/**
 * 低频角落柔光呼吸：
 * 仅在 [active] 为 true、动效开启且主题允许氛围光时才挂载 [rememberInfiniteTransition]，
 * 零后台空跑耗电。专供「正在上课 / 急件待办 / 低电费」等高优先级焦点卡。
 */
fun Modifier.cdsAmbientBreathing(
    active: Boolean,
    tint: Color? = null,
    topEnd: Boolean = true,
): Modifier = composed {
    val tier = if (HasCustomBackdrop) ThemeMaterialTier.Atmospheric else CurrentTheme.materialTier
    val allowGlow = tier != ThemeMaterialTier.Instrument || active
    if (!active || !allowGlow || !CdsReduceMotion.enabled) return@composed this
    val transition = rememberInfiniteTransition(label = "cds-ambient-glow")
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cds-ambient-pulse",
    )
    val baseColor = tint ?: AccentGlow
    val maxAlpha = when (tier) {
        ThemeMaterialTier.Atmospheric -> if (IsDark) 0.16f else 0.11f
        ThemeMaterialTier.Print -> if (IsDark) 0.12f else 0.08f
        ThemeMaterialTier.Instrument -> if (IsDark) 0.09f else 0.06f
    }
    this.drawBehind {
        val r = size.maxDimension * 0.72f
        val center = if (topEnd) Offset(size.width * 0.92f, size.height * 0.08f)
        else Offset(size.width * 0.10f, size.height * 0.18f)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    baseColor.copy(alpha = maxAlpha * pulse),
                    Color.Transparent,
                ),
                center = center,
                radius = r.coerceAtLeast(1f),
            ),
        )
    }
}

/**
 * 统一轻按微缩 + 触觉反馈（scroll-safe：底层走 combinedClickable，不与列表滚动抢手势）。
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.cdsPress(
    enabled: Boolean = true,
    pressedScale: Float = 0.985f,
    haptic: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = rememberAppHaptics()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = CdsMotion.fast(),
        label = "cds-press-scale",
    )
    this
        .graphicsLayer {
            val s = if (CdsReduceMotion.enabled) scale else 1f
            scaleX = s
            scaleY = s
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onLongClick = onLongClick?.let { cb ->
                {
                    if (haptic) haptics.longPress()
                    cb()
                }
            },
            onClick = {
                if (haptic) haptics.tap()
                onClick()
            },
        )
}

/**
 * 一次性错峰显影入场：
 * [trigger] 变为 true 时从 0 → 1 柔和上浮淡入，仅跑一次，不随重组重播。
 */
fun Modifier.cdsStaggerReveal(
    visible: Boolean,
    index: Int,
    stepMs: Int = 36,
    maxIndex: Int = 6,
    riseDp: Dp = 10.dp,
): Modifier = composed {
    if (!CdsReduceMotion.enabled) return@composed this
    val progress = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (visible && progress.value < 1f) {
            val delayMs = (index.coerceIn(0, maxIndex) * stepMs).toLong()
            if (delayMs > 0L) delay(delayMs)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = CdsReduceMotion.scale(CdsMotion.durBase + 60),
                    easing = CdsMotion.EaseOut,
                ),
            )
        }
    }
    val risePx = with(LocalDensity.current) { riseDp.toPx() }
    this.graphicsLayer {
        val p = progress.value.coerceIn(0f, 1f)
        alpha = p
        translationY = (1f - p) * risePx
        val s = 0.985f + 0.015f * p
        scaleX = s
        scaleY = s
    }
}

/**
 * 分段栏内容切换容器（服务四大栏 / U净四小栏 / 学习四栏 / 通知中心三栏共用）：
 * 带方向感的 fade-through + 4% 横向轻移，与顶部液态玻璃滑块走向一致。
 */
@Composable
fun CdsSectionTransition(
    targetIndex: Int,
    modifier: Modifier = Modifier,
    label: String = "cds-section",
    content: @Composable (Int) -> Unit,
) {
    AnimatedContent(
        targetState = targetIndex,
        modifier = modifier,
        transitionSpec = {
            if (!CdsReduceMotion.enabled) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                val dir = (targetState - initialState).sign
                val inDelay = CdsReduceMotion.scale(35)
                val inDur = CdsReduceMotion.scale(CdsMotion.durBase + 20)
                val outDur = CdsReduceMotion.scale(CdsMotion.durSnap)
                (
                    fadeIn(tween(inDur, delayMillis = inDelay, easing = CdsMotion.EaseOut)) +
                        slideInHorizontally(tween(inDur + inDelay, easing = CdsMotion.EaseOut)) { w ->
                            (w * 0.045f * dir).fastRoundToInt()
                        }
                ) togetherWith (
                    fadeOut(tween(outDur, easing = CdsMotion.EaseInOut)) +
                        slideOutHorizontally(tween(outDur, easing = CdsMotion.EaseInOut)) { w ->
                            -(w * 0.025f * dir).fastRoundToInt()
                        }
                )
            }
        },
        label = label,
    ) { idx ->
        content(idx)
    }
}

/**
 * 同步 [ScrollState] 滚动到主底栏液态玻璃遮罩（[GlassBarState.scrimBoost]）。
 * 离开页面时自动归零，避免残留到别的 Tab。
 */
@Composable
fun SyncGlassBarScrim(scrollState: ScrollState) {
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.isScrollInProgress || scrollState.value > 24 }
            .collectLatest { boosted ->
                val target = if (boosted) 1f else 0f
                if (!CdsReduceMotion.enabled) {
                    GlassBarState.scrimBoost = target
                } else {
                    androidx.compose.animation.core.animate(
                        initialValue = GlassBarState.scrimBoost,
                        targetValue = target,
                        animationSpec = tween(if (boosted) 160 else 280),
                    ) { v, _ -> GlassBarState.scrimBoost = v }
                }
            }
    }
    DisposableEffect(scrollState) {
        onDispose { GlassBarState.scrimBoost = 0f }
    }
}

/** [LazyListState] 版的底栏液态玻璃遮罩联动。 */
@Composable
fun SyncGlassBarScrim(listState: LazyListState) {
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.isScrollInProgress ||
                listState.firstVisibleItemIndex > 0 ||
                listState.firstVisibleItemScrollOffset > 24
        }.collectLatest { boosted ->
            val target = if (boosted) 1f else 0f
            if (!CdsReduceMotion.enabled) {
                GlassBarState.scrimBoost = target
            } else {
                androidx.compose.animation.core.animate(
                    initialValue = GlassBarState.scrimBoost,
                    targetValue = target,
                    animationSpec = tween(if (boosted) 160 else 280),
                ) { v, _ -> GlassBarState.scrimBoost = v }
            }
        }
    }
    DisposableEffect(listState) {
        onDispose { GlassBarState.scrimBoost = 0f }
    }
}

/**
 * 刷新图标旋转修饰符：仅在 [spinning] 为 true 且动效开启时挂载无限旋转，停止时零耗电。
 */
fun Modifier.cdsRefreshSpin(spinning: Boolean): Modifier = composed {
    if (!spinning || !CdsReduceMotion.enabled) return@composed this
    val transition = rememberInfiniteTransition(label = "cds-refresh-spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = LinearEasing),
        ),
        label = "cds-refresh-angle",
    )
    this.graphicsLayer { rotationZ = angle }
}
