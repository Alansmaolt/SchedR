package com.schedule.rachelding.ui.agenda

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.common.rememberAppHaptics
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion

/**
 * 今日页可编辑模块：id、显示名。
 *
 * 顺序与显隐存在 SharedPreferences 里；长按任意模块进入编辑态：
 * 全部模块抖起来 + 右上角出现红「−」删除点，底部出现可添加的模块。
 */
object TodayModule {
    const val COURSE = "course"
    const val WEATHER = "weather"
    const val HOMEWORK = "homework"
    const val TERM = "term"
    const val EXPRESS = "express"
    const val POWER = "power"
    const val GRADES = "grades"
    const val EXAMS = "exams"

    val ALL = listOf(COURSE, WEATHER, HOMEWORK, TERM, EXPRESS, POWER, GRADES, EXAMS)

    fun label(id: String): String = when (id) {
        COURSE -> "今日课程"
        WEATHER -> "校园天气"
        HOMEWORK -> "待办作业"
        TERM -> "学期仪表盘"
        EXPRESS -> "快递"
        POWER -> "电费"
        GRADES -> "成绩"
        EXAMS -> "考试"
        else -> id
    }
}

/** 半宽模块（bento 小卡）：展示时相邻两张自动并排；编辑态并排也保留，但每张可单独拖。 */
fun isHalfWidthModule(id: String): Boolean = when (id) {
    TodayModule.WEATHER, TodayModule.HOMEWORK,
    TodayModule.GRADES, TodayModule.EXAMS -> true
    else -> false
}

private const val PREF = "today_modules"
private const val KEY_ORDER = "order"
private const val KEY_HIDDEN = "hidden"
private const val KEY_HERO_SPACER = "hero_spacer_dp"
private const val SEP = ","

/** 2.2.0 今日工作台一键布局预设 */
enum class TodayLayoutPreset(val label: String, val desc: String, val heroSpacerDp: Int) {
    /** 效率全览：全部模块紧凑排布 */
    Balanced("效率全览", "全模块一屏尽览", 0),
    /** 壁纸留白：顶部留出通透视窗欣赏背景主题，上滑展开卡片 */
    Wallpaper("壁纸留白", "顶部留白赏背景", 112),
    /** 极简专注：只留课程、天气、作业，极致安静 */
    Focus("极简专注", "仅留课程/天气/作业", 28),
}

data class TodayModuleState(
    val order: List<String>,
    val hidden: Set<String>,
    val heroSpacerDp: Int = 0,
)

fun applyTodayPreset(preset: TodayLayoutPreset): TodayModuleState = when (preset) {
    TodayLayoutPreset.Balanced -> TodayModuleState(
        order = TodayModule.ALL,
        hidden = emptySet(),
        heroSpacerDp = preset.heroSpacerDp,
    )
    TodayLayoutPreset.Wallpaper -> TodayModuleState(
        order = TodayModule.ALL,
        hidden = emptySet(),
        heroSpacerDp = preset.heroSpacerDp,
    )
    TodayLayoutPreset.Focus -> TodayModuleState(
        order = listOf(
            TodayModule.COURSE, TodayModule.WEATHER, TodayModule.HOMEWORK,
            TodayModule.EXPRESS, TodayModule.POWER, TodayModule.TERM,
            TodayModule.GRADES, TodayModule.EXAMS,
        ),
        hidden = setOf(TodayModule.TERM, TodayModule.EXPRESS, TodayModule.POWER, TodayModule.GRADES, TodayModule.EXAMS),
        heroSpacerDp = preset.heroSpacerDp,
    )
}

fun loadTodayModules(context: Context): TodayModuleState {
    val sp = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    val rawOrder = sp.getString(KEY_ORDER, null)
    val rawHidden = sp.getString(KEY_HIDDEN, null)
    val heroSpacer = sp.getInt(KEY_HERO_SPACER, 0).coerceIn(0, 180)
    val order = (rawOrder?.split(SEP)?.filter { it.isNotBlank() }.orEmpty())
        .filter { it in TodayModule.ALL }
        .let { it + TodayModule.ALL.filter { id -> id !in it } }
    val hidden = rawHidden?.split(SEP)?.filter { it.isNotBlank() }?.toSet().orEmpty()
        .filter { it in TodayModule.ALL }.toSet()
    return TodayModuleState(order, hidden, heroSpacer)
}

fun saveTodayModules(context: Context, state: TodayModuleState) {
    context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_ORDER, state.order.joinToString(SEP))
        .putString(KEY_HIDDEN, state.hidden.joinToString(SEP))
        .putInt(KEY_HERO_SPACER, state.heroSpacerDp)
        .apply()
}

/**
 * 单个模块的外壳：
 *   - 常态：直接显示内容；长按 → 进编辑态
 *   - 编辑态：按 iOS 图标那样左右微晃（±0.7°），右上角出现红「−」删除点
 */
@Composable
internal fun TodayModuleFrame(
    editing: Boolean,
    index: Int,
    onLongPress: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** 正在被拖动：停掉抖动、隐藏删除点（外壳自己放大 + 阴影） */
    dragging: Boolean = false,
    content: @Composable () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val shouldWiggle = editing && !dragging && CdsReduceMotion.enabled
    // 仅在编辑态未拖动且开启动效时挂载无限抖动，常态下零耗电
    val angle = if (shouldWiggle) {
        val transition = rememberInfiniteTransition(label = "wiggle-$index")
        val a by transition.animateFloat(
            initialValue = -0.65f,
            targetValue = 0.65f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 180 + (index % 3) * 30),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "angle",
        )
        a
    } else 0f

    val editScale by animateFloatAsState(
        targetValue = if (editing && !dragging) 0.965f else 1f,
        animationSpec = CdsMotion.base(),
        label = "module-edit-scale",
    )

    Box(modifier) {
        Box(
            Modifier
                .then(
                    if (!editing) {
                        Modifier.pointerInput(onLongPress) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val lp = awaitLongPressOrCancellation(down.id)
                                if (lp != null) {
                                    lp.consume()
                                    haptics.longPress()
                                    onLongPress()
                                }
                            }
                        }
                    } else Modifier
                )
                .graphicsLayer {
                    rotationZ = angle
                    val s = if (CdsReduceMotion.enabled) editScale else if (editing && !dragging) 0.965f else 1f
                    scaleX = s
                    scaleY = s
                },
        ) {
            content()
        }
        AnimatedVisibility(
            visible = editing && !dragging,
            enter = scaleIn(initialScale = 0.4f, animationSpec = CdsMotion.pop()) + fadeIn(CdsMotion.snap()),
            exit = scaleOut(targetScale = 0.4f, animationSpec = CdsMotion.fast()) + fadeOut(CdsMotion.fast()),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 6.dp, y = (-6).dp),
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(com.schedule.rachelding.ui.theme.cds.CdsRole.danger)
                    .clickable {
                        haptics.tap()
                        onDelete()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(CdsIcons.Close, null, tint = com.schedule.rachelding.ui.theme.AccentOnColor, modifier = Modifier.size(16.dp))
            }
        }
    }
}
