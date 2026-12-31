package com.schedule.rachelding.ui.agenda

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.local.FriendsStore
import com.schedule.rachelding.data.local.QuickAppId
import com.schedule.rachelding.data.local.QuickAppsConfig
import com.schedule.rachelding.data.local.QuickAppsStore
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.R
import androidx.compose.ui.res.vectorResource
import com.schedule.rachelding.ui.common.emilEnter
import com.schedule.rachelding.ui.common.emilTap
import com.schedule.rachelding.ui.common.rememberEmilEnter
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.BrandGreenSoft
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import android.content.Context
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp

/**
 * 首页「常用应用」。
 *
 * 布局：标题行（常用应用 ｜ 编辑）+ 四列宫格。
 * 编辑态不弹窗，就在原位把候选全铺开：点一下增减，按住格子拖动排序。
 *
 * 拖动排序直接用 [sh.calvin.reorderable]（Calvin-LL/Reorderable）的 LazyGrid 版：
 * 长按把手、拖起浮层、让位动画、边界滚动都由库实现，
 * 我们只在 onMove 回调里把「已选区」的两项换个位置。
 * 之前手写过两版都不跟手——这类手势状态机不适合现搓。
 */
@Composable
internal fun QuickAppsSection(
    viewModel: MainViewModel,
    /** 外部（好友页）改过常用应用时 +1，用来触发重新读文件 */
    epoch: Int,
    onAction: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val store = remember(ctx) { QuickAppsStore(ctx) }
    var ids by remember(store) { mutableStateOf(visibleQuickIds(ctx, store.load().ids)) }
    var editing by remember { mutableStateOf(false) }

    // 好友页加了「小文静」之后回到首页，这组格子还在组合里活着，
    // remember 不会重跑，所以靠 epoch 主动重读一次。
    LaunchedEffect(epoch) {
        if (!editing) ids = visibleQuickIds(ctx, store.load().ids)
    }

    // 好友快捷入口的显示名：friend:<id> → 昵称。
    // 每次进首页读一次就够，好友改名后重新进页面会刷新。
    val friendLabels = remember(epoch) {
        runCatching {
            FriendsStore(ctx).list().associate {
                QuickAppId.friendEntry(it.id) to it.nickname.ifBlank { it.account }
            }
        }.getOrDefault(emptyMap())
    }
    val labelOf: (String) -> String = { id -> friendLabels[id] ?: QuickAppId.label(id) }

    Column(Modifier.fillMaxWidth()) {
        if (editing) {
            // 编辑态才出现的提示行 + 「完成」（常态下没有标题、没有编辑按钮，长按图标进来）
            Row(
                Modifier.fillMaxWidth().padding(horizontal = CdsSpace.hairline, vertical = CdsSpace.hairline),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "点选增减 · 按住拖动排序",
                    fontSize = CdsType.caption,
                    color = InkGray,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        ids = QuickAppsConfig.sanitize(ids)
                        store.save(ids)
                        editing = false
                    },
                ) {
                    Text(
                        "完成",
                        fontSize = CdsType.bodySm,
                        fontWeight = FontWeight.SemiBold,
                        color = BrandGreen,
                    )
                }
            }
        }

        if (editing) {
            QuickAppsEditGrid(
                order = ids + QuickAppId.ALL
                    .filter { it !in ids.toSet() }
                    // 「回家」默认隐藏，开发者模式里打开才补进候选
                    .filter { it != QuickAppId.BACK_HOME ||
                        com.schedule.rachelding.data.local.DevFlagsState.showHome },
                selected = ids.toSet(),
                selectedCount = ids.size,
                labelOf = labelOf,
                onToggle = { id ->
                    // 「回家」是高级设置打开后自动补进来的：用户手动移除过就不再补
                    if (id == QuickAppId.BACK_HOME) {
                        ctx.getSharedPreferences(HOME_PREFS, android.content.Context.MODE_PRIVATE)
                            .edit().putBoolean(HOME_REMOVED_KEY, id in ids).apply()
                    }
                    ids = when {
                        id in ids -> ids - id
                        ids.size >= QuickAppsConfig.MAX -> ids
                        else -> ids + id
                    }
                },
                onReorder = { moved ->
                    // 只取「已选」那一段回写；未选区顺序不动
                    ids = QuickAppsConfig.sanitize(moved.take(ids.size))
                },
            )
        }
        if (!editing) {
            QuickAppsGrid(ids = ids, labelOf = labelOf, onTap = onAction, onLongPress = { editing = true })
        }
    }
}

/** 非编辑态：纯展示网格，四列固定，一行正好四个 */
@Composable
private fun QuickAppsGrid(
    ids: List<String>,
    labelOf: (String) -> String,
    onTap: (String) -> Unit,
    onLongPress: () -> Unit = {},
) {
    val rows = ids.chunked(4)
    Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
        for ((rowIdx, row) in rows.withIndex()) {
            Row(Modifier.fillMaxWidth()) {
                for ((col, id) in row.withIndex()) {
                    val index = rowIdx * 4 + col
                    key(id) {
                        QuickAppCell(
                            id = id,
                            labelOf = labelOf,
                            index = index,
                            orderLabel = 0,
                            dim = false,
                            editing = false,
                            dragging = false,
                            animationKey = false,
                            onTap = { onTap(id) },
                            onLongPress = onLongPress,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                // 末行不足四个时用等宽空位撑住，避免图标被拉宽
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * 编辑态网格：LazyVerticalGrid + Reorderable。
 *
 * 高度按行数算死、内部不滚动（外面就是首页那一层滚动），
 * 所以这里只需要拖动排序，不需要边界自动滚动。
 */
@Composable
private fun QuickAppsEditGrid(
    order: List<String>,
    selected: Set<String>,
    selectedCount: Int,
    labelOf: (String) -> String,
    onToggle: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val haptics = com.schedule.rachelding.ui.common.rememberAppHaptics()
    val limit = (selectedCount - 1).coerceAtLeast(0)

    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        // 只允许在「已选」那一段里挪，拖不进未选区
        if (from.index <= limit && to.index <= limit && from.index != to.index) {
            val moved = order.toMutableList().apply {
                add(to.index, removeAt(from.index))
            }
            onReorder(moved)
            haptics.longPress()
        }
    }

    val rows = ((order.size + 3) / 4).coerceAtLeast(1)
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = gridState,
        // 每格约 72dp + 行距 14dp；78 留了点余量，别让文字被裁
        modifier = Modifier
            .fillMaxWidth()
            .height((rows * 78 + (rows - 1) * 14).dp),
        userScrollEnabled = false,
        verticalArrangement = Arrangement.spacedBy(CdsSpace.md),
    ) {
        items(order, key = { it }) { id ->
            val isChosen = id in selected
            val label = if (isChosen) order.indexOf(id) + 1 else 0
            ReorderableItem(reorderState, key = id) { isDragging ->
                QuickAppCell(
                    id = id,
                    labelOf = labelOf,
                    index = order.indexOf(id),
                    orderLabel = label,
                    dim = !isChosen,
                    editing = true,
                    dragging = isDragging,
                    animationKey = true,
                    onTap = { onToggle(id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isChosen) {
                                Modifier.longPressDraggableHandle(
                                    onDragStarted = {
                                        haptics.longPress()
                                    },
                                )
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QuickAppCell(
    id: String,
    labelOf: (String) -> String,
    /** 本格在整组里的序号，用于 30ms 错峰入场 */
    index: Int,
    /** 编辑态里已选项的次序（1 起）；0 表示不显示 */
    orderLabel: Int,
    dim: Boolean,
    editing: Boolean,
    dragging: Boolean,
    animationKey: Any,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
) {
    // 错峰序号只在「进出编辑态」时定一次，拖动重排时不再重放入场
    val staggerOrder = remember(animationKey, id) { index }
    val enter = rememberEmilEnter(staggerOrder, animationKey)

    Column(
        modifier
            .graphicsLayer {
                if (dragging) {
                    scaleX = 1.06f
                    scaleY = 1.06f
                    alpha = 0.96f
                }
            }
            .emilEnter(enter)
            .then(
                if (onLongPress != null) {
                    Modifier.combinedClickable(onClick = onTap, onLongClick = onLongPress)
                } else {
                    Modifier.emilTap(onTap = onTap)
                }
            )
            .padding(vertical = CdsSpace.hairline),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            QuickIconTile(
                id = id,
                size = 48.dp,
                dim = dim,
                contentDescription = labelOf(id),
            )
            if (editing && !dim) {
                // 次序角标：行高压到字高，数字才落得正圆中心
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .size(15.dp)
                        .clip(CircleShape)
                        .background(BrandGreen),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$orderLabel",
                        fontSize = CdsType.caption,
                        lineHeight = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = com.schedule.rachelding.ui.theme.AccentOnColor,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Spacer(Modifier.height(CdsSpace.xs))
        Text(
            labelOf(id),
            fontSize = CdsType.caption,
            lineHeight = 14.sp,
            color = if (dim) InkGray else InkMid,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private const val HOME_PREFS = "quick_apps_ui"
private const val HOME_REMOVED_KEY = "home_removed"

/**
 * 高级设置里打开「回家」后，回家日历自动出现在常用应用里（学习页不再占一栏）。
 * 用户在编辑态手动移除过就尊重选择，不再自动补。
 */
private fun visibleQuickIds(ctx: android.content.Context, ids: List<String>): List<String> {
    if (!com.schedule.rachelding.data.local.DevFlagsState.showHome) return ids
    if (QuickAppId.BACK_HOME in ids) return ids
    val removed = ctx.getSharedPreferences(HOME_PREFS, android.content.Context.MODE_PRIVATE)
        .getBoolean(HOME_REMOVED_KEY, false)
    return if (removed) ids else ids + QuickAppId.BACK_HOME
}

/**
 * 常用功能图标规格：Phosphor Icons (fill) 的矢量 + 一枚主色。
 *
 * 2.1.103 起不再用高饱和渐变方块：统一改成「浅色同色系圆角底 + 同色系实心符号」，
 * 17 个入口 + 好友入口的符号互不重复，明暗模式自动适配。
 */
internal data class QuickIconSpec(
    val symbolRes: Int,
    val accent: Color,
    val accentDeep: Color,
)

private fun quickSpec(symbolRes: Int, accent: Long, accentDeep: Long) =
    QuickIconSpec(symbolRes, Color(accent), Color(accentDeep))

/** 好友快捷入口：同一个人物符号，颜色按 id 散列，列表里一眼能分清谁是谁 */
private val FriendPalette = listOf(
    0xFF0A84FF to 0xFF0055CC,
    0xFFFF375F to 0xFFC4143A,
    0xFF30B0C7 to 0xFF16788A,
    0xFFFF9F0A to 0xFFC46A00,
    0xFFAF52DE to 0xFF7A2EA6,
    0xFF34C759 to 0xFF1B8A3A,
)

/** 常用功能图标：首页宫格、编辑态、底栏玻璃面板共用这一份 */
internal fun quickIconOf(id: String): QuickIconSpec = when (id) {
    QuickAppId.TIMETABLE -> quickSpec(R.drawable.ic_quick_timetable, 0xFF3478F6, 0xFF1B4FB8)
    QuickAppId.GRADES -> quickSpec(R.drawable.ic_quick_grades, 0xFFFF9500, 0xFFB86200)
    QuickAppId.EXAMS -> quickSpec(R.drawable.ic_quick_exams, 0xFF5856D6, 0xFF3532A8)
    QuickAppId.HOMEWORK -> quickSpec(R.drawable.ic_quick_homework, 0xFF34C759, 0xFF1B8A3A)
    QuickAppId.UJING -> quickSpec(R.drawable.ic_quick_ujing, 0xFF30B0C7, 0xFF16788A)
    QuickAppId.BACK_HOME -> quickSpec(R.drawable.ic_quick_back_home, 0xFFFF6B35, 0xFFC4400F)
    QuickAppId.NOTICES -> quickSpec(R.drawable.ic_quick_notices, 0xFFFF3B30, 0xFFB8241B)
    QuickAppId.FRIENDS -> quickSpec(R.drawable.ic_quick_friends, 0xFF00C7BE, 0xFF008B84)
    QuickAppId.POWER -> quickSpec(R.drawable.ic_quick_power, 0xFFFFCC00, 0xFFB58900)
    QuickAppId.SEAT -> quickSpec(R.drawable.ic_quick_seat, 0xFF65C466, 0xFF2E8B30)
    QuickAppId.EXPRESS -> quickSpec(R.drawable.ic_quick_express, 0xFFA2845E, 0xFF6F5637)
    QuickAppId.FREE_CLASSROOM -> quickSpec(R.drawable.ic_quick_free_classroom, 0xFF8E8E93, 0xFF5A5A5F)
    QuickAppId.MEAL_LOCKER -> quickSpec(R.drawable.ic_quick_meal_locker, 0xFFE8A33D, 0xFFA96A14)
    QuickAppId.HELLOBIKE -> quickSpec(R.drawable.ic_quick_hellobike, 0xFF0A84FF, 0xFF0055CC)
    QuickAppId.HELLOBIKE_SCAN -> quickSpec(R.drawable.ic_quick_hellobike_scan, 0xFF3A3A3C, 0xFF1C1C1E)
    else -> if (QuickAppId.isFriendEntry(id)) {
        val (accent, deep) = FriendPalette[(id.hashCode() and 0x7FFFFFFF) % FriendPalette.size]
        quickSpec(R.drawable.ic_quick_friend, accent, deep)
    } else {
        quickSpec(R.drawable.ic_quick_free_classroom, 0xFF8E8E93, 0xFF5A5A5F)
    }
}

/**
 * 常用功能图标：浅色同色系圆角底 + 同色系实心符号（Phosphor fill 矢量）。
 *
 * @param dim 未选中的候选（编辑态）：整块褪成灰，符号仍看得清
 */
@Composable
internal fun QuickIconTile(
    id: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    dim: Boolean = false,
    contentDescription: String? = null,
) {
    val spec = remember(id) { quickIconOf(id) }
    val symbol = ImageVector.vectorResource(id = spec.symbolRes)
    // 与底栏 Tab 图标同一套简约单色矢量：没有彩色底板、没有渐变，只留图标本身
    val tint = if (dim) Color(0xFF9A9AA2) else com.schedule.rachelding.ui.theme.InkDark
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = symbol,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * 0.58f),
        )
    }
}

/** 底栏玻璃面板用的读取入口：已按用户排序、已清洗过的 id 列表 */
internal fun loadQuickIds(context: Context): List<String> =
    visibleQuickIds(context, QuickAppsStore(context.applicationContext).load().ids)

/**
 * 底栏抽屉「常用功能」的独立存储。
 *
 * 抽屉就是抽屉、首页就是首页：两边各存一份（quick_panel_apps.json / quick_apps.json），
 * 在抽屉里加减拖排序不会改首页「常用应用」，反之亦然。
 * 第一次创建时沿用首页当时那份顺序，之后独立。
 */
internal const val PANEL_QUICK_APPS_FILE = "quick_panel_apps.json"

internal fun panelQuickAppsStore(context: Context): QuickAppsStore {
    val ctx = context.applicationContext
    val store = QuickAppsStore(ctx, PANEL_QUICK_APPS_FILE)
    if (!store.exists()) {
        val seed = runCatching { QuickAppsStore(ctx).load().ids }.getOrDefault(emptyList())
        if (seed.isNotEmpty()) store.save(seed)
    }
    return store
}

/** 底栏抽屉「常用功能」读取入口 */
internal fun loadPanelQuickIds(context: Context): List<String> =
    visibleQuickIds(context, panelQuickAppsStore(context).load().ids)
