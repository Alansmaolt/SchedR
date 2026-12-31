package com.schedule.rachelding.ui.agenda

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.common.rememberAppHaptics
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * 今日页模块编辑态的拖动排序板（半宽卡两两并排，但每张卡独立拖）。
 *
 * 做法参考开源实现：
 *  - 位移动画用 Compose 1.10 的 [LookaheadScope] + [animateBounds]（spring），
 *    父布局只负责算「目标槽位」，被挤开的卡片由框架自动从旧位置弹到新位置；
 *  - 拖拽判定借 sh.calvin.reorderable（Calvin-LL/Reorderable）的思路：
 *    不是手指一碰到邻卡就换位，而是拖起的卡片中心进入邻卡槽位（内缩一点）才换位，
 *    并带滞回锁防止在边界抖动来回换；
 *  - 拖动中的卡片脱离槽位、跟着手指走（缩放 + 阴影），松手用 spring 弹回最终槽位。
 */
@Composable
internal fun ReorderBoard(
    ids: List<String>,
    modifier: Modifier = Modifier,
    gap: Dp = 14.dp,
    onOrderChange: (List<String>) -> Unit,
    onDragActiveChange: (Boolean) -> Unit = {},
    onDrop: () -> Unit = {},
    card: @Composable (id: String, dragging: Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val haptics = rememberAppHaptics()
    val gapPx = with(density) { gap.roundToPx() }
    val swapSlop = with(density) { 12.dp.toPx() }
    val dragScale = 1.045f
    val dragShape = remember { RoundedCornerShape(24.dp) }
    val dragShadow = with(density) { 18.dp.toPx() }
    val scope = rememberCoroutineScope()
    val dragLift = remember { Animatable(0f) }

    val latestIds by rememberUpdatedState(ids)
    val latestOnOrderChange by rememberUpdatedState(onOrderChange)
    val latestOnDragActiveChange by rememberUpdatedState(onDragActiveChange)
    val latestOnDrop by rememberUpdatedState(onDrop)

    var draggingId by remember { mutableStateOf<String?>(null) }
    /** 拖动中卡片左上角在板坐标系里的位置（只给拖拽层读，不触发重组） */
    val dragPos = remember { mutableStateOf(Offset.Zero) }
    var swapLock by remember { mutableStateOf<String?>(null) }

    // 布局目标槽位（板坐标）：拖拽命中测试用
    val slots = remember { HashMap<String, Rect>() }
    val sizes = remember { HashMap<String, IntSize>() }

    val boundsTransform = remember {
        BoundsTransform { _, _ ->
            spring<Rect>(
                dampingRatio = 0.82f,
                stiffness = 460f,
                visibilityThreshold = Rect.VisibilityThreshold,
            )
        }
    }

    /** 松手：把卡片 spring 弹到当前槽位，同时弹簧落下阴影与缩放 */
    fun settle(id: String) {
        if (draggingId != id) return
        val to = slots[id]?.topLeft ?: dragPos.value
        haptics.gestureEnd()
        scope.launch {
            launch {
                if (CdsReduceMotion.enabled) {
                    dragLift.animateTo(0f, CdsMotion.reorderSettle())
                } else {
                    dragLift.snapTo(0f)
                }
            }
            if (CdsReduceMotion.enabled) {
                animate(
                    typeConverter = Offset.VectorConverter,
                    initialValue = dragPos.value,
                    targetValue = to,
                    animationSpec = spring(
                        dampingRatio = 0.8f,
                        stiffness = 520f,
                        visibilityThreshold = Offset.VisibilityThreshold,
                    ),
                ) { value, _ -> dragPos.value = value }
            }
            dragPos.value = to
            draggingId = null
            swapLock = null
            latestOnDragActiveChange(false)
            latestOnDrop()
        }
    }

    LookaheadScope {
        val lookahead = this
        Layout(
            modifier = modifier,
            content = {
                ids.forEach { id ->
                    key(id) {
                        val dragging = draggingId == id
                        Box(
                            Modifier
                                .then(
                                    // 被拖的卡片不走缓存位移动画：它直接跟手，
                                    // 放在这里（而不是外层 Layout）是为了让 animateBounds 只管其它卡。
                                    if (dragging) Modifier else Modifier.animateBounds(
                                        lookaheadScope = lookahead,
                                        boundsTransform = boundsTransform,
                                    )
                                )
                                .pointerInput(id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            if (draggingId == null) {
                                                val rect = slots[id]
                                                if (rect != null) {
                                                    draggingId = id
                                                    swapLock = null
                                                    dragPos.value = rect.topLeft
                                                    haptics.tick()
                                                    scope.launch {
                                                        if (CdsReduceMotion.enabled) {
                                                            dragLift.animateTo(1f, CdsMotion.dragRelease())
                                                        } else {
                                                            dragLift.snapTo(1f)
                                                        }
                                                    }
                                                    latestOnDragActiveChange(true)
                                                }
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            if (draggingId == id) {
                                                change.consume()
                                                dragPos.value = dragPos.value + dragAmount
                                                val sz = sizes[id]
                                                if (sz != null) {
                                                    val center = dragPos.value +
                                                        Offset(sz.width / 2f, sz.height / 2f)
                                                    val order = latestIds
                                                    var hit: String? = null
                                                    for (other in order) {
                                                        if (other == id) continue
                                                        val r = slots[other] ?: continue
                                                        if (center.x >= r.left + swapSlop && center.x <= r.right - swapSlop &&
                                                            center.y >= r.top + swapSlop && center.y <= r.bottom - swapSlop
                                                        ) {
                                                            hit = other
                                                            break
                                                        }
                                                    }
                                                    if (hit == null) {
                                                        swapLock = null
                                                    } else if (hit != swapLock) {
                                                        val from = order.indexOf(id)
                                                        val to = order.indexOf(hit)
                                                        if (from >= 0 && to >= 0 && from != to) {
                                                            val next = order.toMutableList()
                                                            next.removeAt(from)
                                                            next.add(to, id)
                                                            swapLock = hit
                                                            haptics.tick()
                                                            latestOnOrderChange(next)
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        onDragEnd = { settle(id) },
                                        onDragCancel = { settle(id) },
                                    )
                                },
                        ) {
                            card(id, dragging)
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val halfWidth = ((width - gapPx) / 2).coerceAtLeast(0)
            val currentIds = ids
            val placeables = measurables.mapIndexed { index, measurable ->
                val id = currentIds.getOrNull(index)
                val w = if (id != null && isHalfWidthModule(id)) halfWidth else width
                measurable.measure(Constraints(minWidth = w, maxWidth = w))
            }

            // 槽位：相邻两张半宽卡并排占一行，整宽卡独占一行（与常态展示同一套配对规则）
            val positions = HashMap<String, IntOffset>()
            sizes.clear()
            var y = 0
            var i = 0
            while (i < placeables.size) {
                val id = currentIds.getOrNull(i) ?: break
                val p = placeables[i]
                if (isHalfWidthModule(id) && i + 1 < placeables.size && isHalfWidthModule(currentIds[i + 1])) {
                    val id2 = currentIds[i + 1]
                    val p2 = placeables[i + 1]
                    positions[id] = IntOffset(0, y)
                    positions[id2] = IntOffset(halfWidth + gapPx, y)
                    sizes[id] = IntSize(p.width, p.height)
                    sizes[id2] = IntSize(p2.width, p2.height)
                    y += max(p.height, p2.height) + gapPx
                    i += 2
                } else {
                    positions[id] = IntOffset(0, y)
                    sizes[id] = IntSize(p.width, p.height)
                    y += p.height + gapPx
                    i += 1
                }
            }
            val totalHeight = (y - gapPx).coerceAtLeast(0)

            layout(width, totalHeight) {
                slots.clear()
                for (j in placeables.indices) {
                    val id = currentIds.getOrNull(j) ?: continue
                    val pos = positions[id] ?: continue
                    val sz = sizes[id] ?: IntSize(placeables[j].width, placeables[j].height)
                    slots[id] = Rect(
                        pos.x.toFloat(), pos.y.toFloat(),
                        (pos.x + sz.width).toFloat(), (pos.y + sz.height).toFloat(),
                    )
                }
                val activeId = draggingId
                // 先放普通卡（animateBounds 负责它们从旧槽位弹到新槽位）
                for (j in placeables.indices) {
                    val id = currentIds.getOrNull(j) ?: continue
                    if (id == activeId) continue
                    val pos = positions[id] ?: continue
                    placeables[j].place(pos.x, pos.y)
                }
                // 再放被拖的卡：最后放置 + zIndex 保证盖在最上层，translation 跟手
                if (activeId != null) {
                    val j = currentIds.indexOf(activeId)
                    val pos = positions[activeId]
                    if (j in placeables.indices && pos != null) {
                        placeables[j].placeWithLayer(pos.x, pos.y, zIndex = 10f) {
                            val lift = dragLift.value.coerceIn(0f, 1.15f)
                            translationX = dragPos.value.x - pos.x
                            translationY = dragPos.value.y - pos.y
                            val sc = 1f + (dragScale - 1f) * lift
                            scaleX = sc
                            scaleY = sc
                            shape = dragShape
                            shadowElevation = dragShadow * lift.coerceIn(0f, 1f)
                            clip = false
                        }
                    }
                }
            }
        }
    }
}
