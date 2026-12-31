package com.schedule.rachelding.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.combinedClickable
import sh.calvin.reorderable.rememberReorderableLazyGridState
import sh.calvin.reorderable.ReorderableItem
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.schedule.rachelding.data.local.DevFlagsState
import com.schedule.rachelding.data.local.QuickAppId
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.agenda.QuickIconTile
import com.schedule.rachelding.ui.agenda.panelQuickAppsStore
import com.schedule.rachelding.ui.glass.FlClashGlassStyle
import com.schedule.rachelding.ui.glass.LocalGlassBackdrop
import com.schedule.rachelding.ui.glass.flClashLiquidGlass
import com.schedule.rachelding.ui.glass.rememberReduceMotion
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * 常用功能面板：液态玻璃、只有图标、从右下角圆钮「水滴式」展开。
 *
 * ── 为什么不用 ModalBottomSheet ───────────────────────────────────
 * 旧的「常用功能」弹层是 ModalBottomSheet：整屏压一层灰、还把底栏盖住，
 * 点别的 tab 得先收面板。现在这块玻璃只是浮在底栏上方的一片：
 *   · 不画全屏遮罩，界面其它地方颜色保持不变；
 *   · 面板底边停在底栏上沿，底栏那一条完全不拦点击，底栏照常能点；
 *   · 点面板外或按返回键收起。
 *
 * ── 水滴动效 ─────────────────────────────────────────────────────
 * 玻璃本体的位置和尺寸跟着两条进度走，起点是圆钮那颗 56dp 的圆：
 *   · near（右、下两条边，离按钮近）走快弹簧，几乎不抖；
 *   · far（左、上两条边，离按钮远）走慢弹簧，带一点过冲 —— 水滴先鼓出去再收回来。
 * 两条进度都在 layout / graphicsLayer 里读（延后读），动画期间不重组，
 * 所以图标上的手势不会被打断。
 *
 * @param open 面板是否展开
 * @param anchor 圆钮在屏幕上的位置（px，positionInRoot + 中心偏移）；传 [Offset.Zero] 时退回右下角
 * @param ids 当前常用应用 id 列表（已按用户排序）
 * @param onPick 点某个图标
 * @param onDismiss 点面板外 / 返回键收起
 * @param backdrop 可选：传主框架的 layerBackdrop 就能实时折射页面内容。
 *   **只有把面板放在那个 layerBackdrop 的 Box 外面（与底栏同级）才能传**，否则会递归录进自己而栈溢出；
 *   不传时退回到「画布背景」折射源（和页内菜单栏同一套做法）。
 */
@Composable
fun QuickPanel(
    open: Boolean,
    anchor: Offset,
    ids: List<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onSaved: () -> Unit = {},
    backdrop: Backdrop? = null,
) {
    val ctx = LocalContext.current
    // 抽屉自己那份存储（和首页「常用应用」互不影响）
    val store = remember(ctx) { panelQuickAppsStore(ctx) }
    val haptic = rememberGlassHaptic()
    var editing by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(ids) }
    var candidates by remember { mutableStateOf(ids) }
    // 面板里图标下面要不要显示名称：默认隐藏；编辑页那个开关切换并记住选择
    val uiPrefs = remember(ctx) { ctx.getSharedPreferences(PANEL_PREFS, android.content.Context.MODE_PRIVATE) }
    var showLabels by remember { mutableStateOf(uiPrefs.getBoolean(KEY_SHOW_LABELS, false)) }

    fun candidatePool(current: List<String>): List<String> {
        val fixed = QuickAppId.ALL.filter { it != QuickAppId.BACK_HOME || DevFlagsState.showHome }
        val friends = current.filter { QuickAppId.isFriendEntry(it) }
        return (current + fixed + friends).distinct()
    }
    fun saveAndExit() {
        store.save(working)
        editing = false
        candidates = candidatePool(working)
        onSaved()
    }

    LaunchedEffect(open) {
        if (open) {
            editing = false
            working = ids
            candidates = candidatePool(ids)
        }
    }
    LaunchedEffect(ids) {
        if (!editing && ids != working) {
            working = ids
            candidates = candidatePool(ids)
        }
    }
    // 收起动效跑完之前不能卸载，否则「缩回按钮」那一下看不见
    var alive by remember { mutableStateOf(open) }
    val near = remember { Animatable(0f) }
    val far = remember { Animatable(0f) }
    val reduceMotion = rememberReduceMotion() || !CdsReduceMotion.enabled

    LaunchedEffect(open) {
        if (open) {
            alive = true
            if (reduceMotion) {
                near.snapTo(1f)
                far.snapTo(1f)
            } else {
                coroutineScope {
                    launch { near.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 620f)) }
                    // 慢弹簧 + 一点过冲：水滴鼓出去再收回来
                    launch { far.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 300f)) }
                }
            }
        } else if (alive) {
            if (reduceMotion) {
                near.snapTo(0f)
                far.snapTo(0f)
            } else {
                val closing = tween<Float>(CdsMotion.durBase, easing = CdsMotion.EaseInOut)
                coroutineScope {
                    launch { near.animateTo(0f, closing) }
                    launch { far.animateTo(0f, closing) }
                }
            }
            alive = false
        }
    }

    if (!alive) return

    BackHandler(enabled = open) {
        if (editing) saveAndExit() else onDismiss()
    }

    val density = LocalDensity.current
    val isDark = IsDark
    // 与底栏同一套液态玻璃样式（不再用自调参数，材质才能一致）
    val style = remember(isDark) { FlClashGlassStyle.dock(isDark) }
    val canvasBackdrop = rememberCanvasBackdrop { drawRect(brush = appBackground()) }
    val glassBackdrop = backdrop ?: LocalGlassBackdrop.current ?: canvasBackdrop
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 本层在屏幕里的位置：anchor 传的是屏幕坐标，量到之后减掉它
    var origin by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // anchor 是屏幕坐标（positionInRoot），这里换算成本层坐标：外面套了别的容器也不会错位
            .onGloballyPositioned { origin = it.positionInRoot() }
    ) {
        val screenW = if (maxWidth.value.isFinite()) maxWidth else 360.dp
        val screenH = if (maxHeight.value.isFinite()) maxHeight else 800.dp

        // 窄屏 4 列，常规 5 列；超过 5 行内部滚动（常用应用没有数量上限）
        val columns = if (screenW >= 340.dp) 5 else 4
        val displayIds = if (editing) working + candidates.filter { it !in working } else working
        val rows = ceil(displayIds.size / columns.toFloat()).toInt().coerceAtLeast(1)
        // 编辑态拖动排序（和首页「常用应用」同一个库、同一套限制：只能在「已选」那一段里挪）
        val gridState = rememberLazyGridState()
        val panelHaptics = rememberAppHaptics()
        val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
            if (!editing) return@rememberReorderableLazyGridState
            val limit = (working.size - 1).coerceAtLeast(0)
            if (from.index <= limit && to.index <= limit && from.index != to.index) {
                val moved = working.toMutableList().apply {
                    add(to.index, removeAt(from.index))
                }
                working = moved
                panelHaptics.longPress()
            }
        }
        val shownRows = rows.coerceAtMost(MaxRows)
        // 显示名称时格子加高（图标 46 + 间距 2 + 名称一行 ~14 = 62，留到 72 不挤）
        val cellH = if (showLabels) CellSizeWithLabel else CellSize
        val panelW = (PanelPadding * 2 + CellSize * columns + CellGap * (columns - 1))
            .coerceAtMost(screenW - 24.dp)
        val panelH = PanelPadding * 2 + cellH * shownRows + CellGap * (shownRows - 1) +
            if (editing) EditHeaderHeight else 0.dp

        val screenWpx = with(density) { screenW.toPx() }
        val screenHpx = with(density) { screenH.toPx() }
        val panelWpx = with(density) { panelW.toPx() }
        val panelHpx = with(density) { panelH.toPx() }
        val panelLeft = screenWpx - with(density) { PanelMarginEnd.toPx() } - panelWpx
        val panelTop = screenHpx - with(density) { (navBottom + PanelAboveDock).toPx() } - panelHpx

        // 水滴起点：圆钮那颗圆（56dp）。anchor 没量到就退回右下角
        val r0 = with(density) { DropRadius.toPx() }
        val fallback = Offset(
            x = screenWpx - with(density) { 44.dp.toPx() },
            y = screenHpx - with(density) { (navBottom + 37.dp).toPx() },
        )
        val a = if (anchor.x > 0f || anchor.y > 0f) anchor - origin else fallback

        // 图标错峰：整组占 0.24 的进度，最后一个也一定在进度到 1 之前落定
        val step = if (displayIds.size > 1) (0.24f / (displayIds.size - 1)).coerceAtMost(0.03f) else 0f

        // 点面板外收起：只盖到底栏上沿为止，底栏那一条不拦点击
        Box(
            Modifier
                .fillMaxWidth()
                .height((screenH - navBottom - DockZone).coerceAtLeast(0.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { if (editing) saveAndExit() else onDismiss() },
                )
        )

        // 玻璃本体：位置和尺寸跟着水滴进度走，折射边缘始终贴着当前轮廓
        Box(
            Modifier
                .layout { measurable, _ ->
                    val pNear = near.value
                    val pFar = far.value
                    val left = lerp(a.x - r0, panelLeft, pFar)
                    val top = lerp(a.y - r0, panelTop, pFar)
                    val right = lerp(a.x + r0, panelLeft + panelWpx, pNear)
                    val bottom = lerp(a.y + r0, panelTop + panelHpx, pNear)
                    val w = (right - left).coerceAtLeast(1f).roundToInt()
                    val h = (bottom - top).coerceAtLeast(1f).roundToInt()
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) { placeable.place(left.roundToInt(), top.roundToInt()) }
                }
                // 收起最后几帧淡出，别盖住底栏圆钮
                .graphicsLayer { alpha = if (open) 1f else ((near.value - 0.15f) / 0.35f).coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(PanelCorner))
                .flClashLiquidGlass(backdrop = glassBackdrop, style = style, corner = PanelCorner)
                // 面板空白处吞掉点击：只有打开时才吞，收起过程不挡圆钮
                .then(
                    if (open) Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ) else Modifier
                )
        ) {
            // 内容永远按最终尺寸排版，靠外层裁剪做出「长出来」的效果
            // ★ 编辑工具条放到网格外面：以前它是网格里的一个 header item，
            //   把每一格的下标整体顶了 1；reorder 的 onMove 拿到的是网格下标，
            //   直接拿去挪 working 列表就永远挪错项 —— 表现就是「按住拖不动」。
            Column(
                Modifier
                    .requiredSize(panelW, panelH)
                    .graphicsLayer {
                        alpha = ((far.value - 0.30f) / 0.45f).coerceIn(0f, 1f)
                    },
            ) {
                AnimatedVisibility(
                    visible = editing,
                    enter = expandVertically(CdsMotion.formSlide()) + fadeIn(CdsMotion.base()),
                    exit = shrinkVertically(CdsMotion.snap()) + fadeOut(CdsMotion.fast()),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PanelPadding)
                            .height(EditHeaderHeight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                            Text(
                                "点选增减 · 按住拖动排序",
                                fontSize = 12.sp,
                                color = InkDark.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "显示名称",
                                fontSize = 12.sp,
                                color = InkDark.copy(alpha = 0.72f),
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = showLabels,
                                onCheckedChange = { want ->
                                    showLabels = want
                                    uiPrefs.edit().putBoolean(KEY_SHOW_LABELS, want).apply()
                                    haptic()
                                },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = com.schedule.rachelding.ui.theme.BrandGreen,
                                    checkedThumbColor = com.schedule.rachelding.ui.theme.AccentOnColor,
                                    checkedBorderColor = com.schedule.rachelding.ui.theme.BrandGreen,
                                ),
                                modifier = Modifier.scale(SwitchScale),
                            )
                        }
                    }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(PanelPadding),
                    horizontalArrangement = Arrangement.spacedBy(CellGap),
                    verticalArrangement = Arrangement.spacedBy(CellGap),
                    userScrollEnabled = rows > MaxRows,
                ) {
                itemsIndexed(displayIds, key = { _, id -> id }) { index, id ->
                    val selected = id in working
                    val dimmed = editing && !selected
                    // 编辑态：已选的图标按住可拖动排序（只允许在「已选」那一段里挪），和首页「常用应用」同一套
                    if (editing) {
                        val chosenIndex = working.indexOf(id)
                        val limit = (working.size - 1).coerceAtLeast(0)
                        ReorderableItem(reorderState, key = id) { isDragging ->
                            val dragLiftScale by animateFloatAsState(
                                targetValue = if (isDragging) 1.09f else 1f,
                                animationSpec = CdsMotion.dragRelease(),
                                label = "panel-drag-scale",
                            )
                            Box(
                                Modifier
                                    .size(width = CellSize, height = cellH)
                                    .graphicsLayer {
                                        if (isDragging) {
                                            scaleX = dragLiftScale
                                            scaleY = dragLiftScale
                                            alpha = 0.96f
                                        } else {
                                            val appear =
                                                ((far.value - 0.40f - index * step) / 0.34f).coerceIn(0f, 1f)
                                            alpha = appear
                                            val sc = (0.6f + 0.4f * appear) * dragLiftScale
                                            scaleX = sc
                                            scaleY = sc
                                        }
                                    }
                                    .then(
                                        if (selected) Modifier.longPressDraggableHandle(
                                            onDragStarted = { panelHaptics.longPress() },
                                        ) else Modifier,
                                    )
                                    .pointerInput(id, editing) {
                                        detectTapGestures(
                                            onTap = {
                                                working = if (id in working) working - id else working + id
                                            },
                                            onLongPress = {
                                                // 已选项的长按交给拖动把手；未选中的长按不做事
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    QuickIconTile(
                                        id = id,
                                        size = TileSize,
                                        dim = !selected,
                                        contentDescription = QuickAppId.label(id),
                                    )
                                    if (showLabels) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            QuickAppId.label(id),
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp,
                                            color = if (selected) InkDark else Color(0xFF9A9AA2),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.width(CellSize),
                                        )
                                    }
                                }
                                if (selected) {
                                    // 次序角标：拖动时数字跟着换，用户立刻知道排第几
                                    Box(
                                        Modifier.align(Alignment.TopEnd).size(16.dp).clip(RoundedCornerShape(50))
                                            .background(com.schedule.rachelding.ui.theme.BrandGreen),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "${chosenIndex + 1}",
                                            fontSize = 9.sp,
                                            lineHeight = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = com.schedule.rachelding.ui.theme.AccentOnColor,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Box(
                            Modifier
                                .size(width = CellSize, height = cellH)
                                .graphicsLayer {
                                    val appear =
                                        ((far.value - 0.40f - index * step) / 0.34f).coerceIn(0f, 1f)
                                    alpha = appear
                                    val sc = 0.6f + 0.4f * appear
                                    scaleX = sc
                                    scaleY = sc
                                }
                                .pointerInput(id, editing) {
                                    detectTapGestures(
                                        onTap = { onPick(id) },
                                        onLongPress = {
                                            haptic()
                                            editing = true
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                QuickIconTile(
                                    id = id,
                                    size = TileSize,
                                    dim = false,
                                    contentDescription = QuickAppId.label(id),
                                )
                                if (showLabels) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        QuickAppId.label(id),
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        color = InkDark,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.width(CellSize),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

/** 面板圆角（与玻璃折射的圆角一致） */
private val PanelCorner = 28.dp

/** 面板内边距 */
private val PanelPadding = 14.dp

/** 单格命中区（图标 46dp + 四周留白） */
private val CellSize = 56.dp

/** 显示名称时每格的高度（图标 46 + 间距 2 + 一行 10sp 名称） */
private val CellSizeWithLabel = 72.dp

/** 编辑页开关的缩放：标准 Switch 有点大，压到 0.8 刚好放进工具条一行 */
private const val SwitchScale = 0.8f

/** 图标底板 */
private val TileSize = 46.dp

/** 格间距 */
private val CellGap = 6.dp

/** 面板离屏幕右缘 */
private val PanelMarginEnd = 16.dp

/** 底栏那一条（导航栏内边距之上再往上 72dp）：面板不拦它的点击 */
private val DockZone = 72.dp

/** 面板底边离屏幕底（不含导航栏内边距）：底栏 6+62dp 之上再留 12dp */
private val PanelAboveDock = 80.dp

/** 水滴起点的半径 = 圆钮 56dp 的一半 */
private val DropRadius = 28.dp
private val EditHeaderHeight = 48.dp

/** 面板自己的界面偏好（目前只有「显示名称」开关） */
private const val PANEL_PREFS = "quick_panel_ui"
private const val KEY_SHOW_LABELS = "show_labels"

/** 超过这么多行就内部滚动 */
private const val MaxRows = 5
