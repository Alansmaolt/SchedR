package com.schedule.rachelding.ui.service

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.common.CdsSectionTransition
import com.schedule.rachelding.ui.common.GlassDockItem
import com.schedule.rachelding.ui.common.GlassSegmentedDock
import com.schedule.rachelding.ui.common.MenuGlyph
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.ujing.UJingIcon
import com.schedule.rachelding.ui.ujing.UJingScreen
import com.schedule.rachelding.ui.ujing.UJingViewModel

/** 服务页四栏：U净 / 外卖 / 快递 / 哈啰。 */
const val SERVICE_SECTION_UJING = 0
const val SERVICE_SECTION_MEAL = 1
const val SERVICE_SECTION_EXPRESS = 2
const val SERVICE_SECTION_HELLOBIKE = 3

/**
 * 服务页：四大栏 U净 / 外卖 / 快递 / 哈啰。
 *
 * 四栏都是**页内嵌**（和 U净 一样）：点栏位只是在下面换内容，不再整页盖上来。
 * U净 内部仍分 饮水 / 洗浴 / 吹风 / 洗衣 四小栏；快递内部仍分 身份码 / 快递 / 我的。
 * 底部让出主底栏的高度（各嵌入页自己留 [com.schedule.rachelding.ui.common.MainDockInset]）。
 *
 * @param onSection 换栏时回调（主界面用它判断要不要收起哈啰状态岛）
 */
@Composable
fun ServiceHubScreen(
    ujing: UJingViewModel,
    onSection: (Int) -> Unit = {},
    /** 右上角「我的」：打开校园服务账号管理 */
    onOpenProfile: () -> Unit = {},
    /** 一次性请求：跳到指定栏（例如喝水/洗澡小组件点进来） */
    requestedSection: Int? = null,
    onSectionConsumed: () -> Unit = {},
) {
    var section by rememberSaveable { mutableIntStateOf(SERVICE_SECTION_UJING) }
    androidx.compose.runtime.LaunchedEffect(requestedSection) {
        if (requestedSection != null) {
            section = requestedSection
            onSection(requestedSection)
            onSectionConsumed()
        }
    }
    // 右上角圆钮的玻璃折射源：页内自绘背景（和菜单栏同一套）
    val pageBackdrop = com.kyant.backdrop.backdrops.rememberCanvasBackdrop {
        drawRect(brush = appBackground())
    }
    val subtitle = when (section) {
        SERVICE_SECTION_UJING -> "校园共享设备 · 饮水 / 洗浴 / 吹风 / 洗衣"
        SERVICE_SECTION_MEAL -> "外卖柜 · 取件码开箱"
        SERVICE_SECTION_EXPRESS -> "快递 · 包裹动态与取件码"
        else -> "哈啰单车 · 扫码骑行"
    }
    // 换栏时保留各栏的 rememberSaveable 状态（输入的取件码、筛选条件等）
    val stateHolder = rememberSaveableStateHolder()
    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding(),
    ) {
        com.schedule.rachelding.ui.common.PageTopBarSlot(
            backdrop = pageBackdrop,
            onOpenProfile = onOpenProfile,
        ) {
            Column {
                Text(
                    "服务",
                    fontSize = CdsType.numLg,
                    fontWeight = FontWeight.Bold,
                    color = InkDark,
                )
                Spacer(Modifier.height(CdsSpace.hairline))
                AnimatedContent(
                    targetState = subtitle,
                    transitionSpec = { fadeIn(CdsMotion.base()) togetherWith fadeOut(CdsMotion.snap()) },
                    label = "service-subtitle",
                ) { text ->
                    Text(
                        text,
                        fontSize = CdsType.caption,
                        color = InkGray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(CdsSpace.sm))
        GlassSegmentedDock(
            items = listOf(
                GlassDockItem("U净", UJingIcon, glyph = MenuGlyph.UJing),
                GlassDockItem("外卖", CdsIcons.TakeoutDining, glyph = MenuGlyph.Takeout),
                GlassDockItem("快递", CdsIcons.LocalShipping, glyph = MenuGlyph.Truck),
                GlassDockItem("哈啰", CdsIcons.DirectionsBike, glyph = MenuGlyph.Bike),
            ),
            selected = section,
            onSelected = {
                section = it
                onSection(it)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CdsSpace.lg),
            barHeight = 48.dp,
            fontSize = 13.sp,
            iconSize = 17.dp,
        )
        CdsSectionTransition(
            targetIndex = section,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            label = "service-hub-section",
        ) { target ->
            stateHolder.SaveableStateProvider(target) {
                when (target) {
                    SERVICE_SECTION_UJING -> UJingScreen(model = ujing, embedded = true)
                    SERVICE_SECTION_MEAL -> com.schedule.rachelding.meal.MealLockerScreen(
                        onClose = {},
                        embedded = true,
                    )
                    SERVICE_SECTION_EXPRESS -> com.aggapp.app.ui.theme.AggTheme {
                        com.aggapp.app.ui.AggScaffold(onExit = {}, embedded = true)
                    }
                    else -> com.schedule.rachelding.hellobike.HellobikeScreen(
                        onClose = {},
                        embedded = true,
                    )
                }
            }
        }
    }
}
