package com.aggapp.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.aggapp.app.di.AppGraph
import com.aggapp.app.ui.theme.AggTheme
import com.aggapp.app.update.AppUpdateEffect
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.schedule.rachelding.ui.common.CdsSectionTransition
import com.schedule.rachelding.ui.common.GlassDockItem
import com.schedule.rachelding.ui.common.GlassSegmentedDock
import com.schedule.rachelding.ui.common.MenuGlyph
import com.schedule.rachelding.ui.common.MenuGlyphIcon
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.common.rememberGlassHaptic
import com.schedule.rachelding.ui.common.rememberMenuGlyphAnimator
import com.schedule.rachelding.ui.glass.FlClashLiquidGlassDock
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface

/**
 * 快递模块的宿主。
 *
 * 现在两种进入方式都能用：
 *   · 独立 Activity（历史入口，保留）；
 *   · SchedR 主界面里的覆盖层（走 OverlayRoute，动画与电费/座位一致）。
 * 两边都是 [AggScaffold]，状态栏沉浸与反色也在这里统一。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.schedule.rachelding.ui.theme.ThemeMirror.restore(this)
        setContent {
            AggTheme {
                SyncSystemBarIcons()
                AppUpdateEffect()
                AggScaffold(onExit = { finish() })
            }
        }
    }
}

/** 三个 tab：身份码 / 快递 / 我的。id 用 0..2。 */
private val AggTabs = listOf(
    Triple(0, Icons.Filled.QrCode2, "身份码"),
    Triple(1, Icons.Filled.LocalShipping, "快递"),
    Triple(2, Icons.Filled.Person, "我的"),
)

private val AggTabGlyphs = listOf(
    MenuGlyph.QrCode,
    MenuGlyph.Truck,
    MenuGlyph.Person,
)

private fun routeOf(id: Int): String = when (id) {
    0 -> "idcode"
    2 -> "mine"
    else -> "express"
}

@Composable
fun AggScaffold(
    /** 关闭整个快递界面（覆盖层里由主界面接管；独立 Activity 里就是 finish） */
    onExit: () -> Unit = {},
    /** 默认落在哪个 tab：0 身份码 / 1 快递 / 2 我的 —— 按需求默认快递 */
    initialTab: Int = 1,
    /**
     * 嵌在「服务」页里：三页改用顶部分段栏切换（和 U净 四小栏同一套），
     * 不画自己的底栏（主底栏已经在下面），背景跟服务页。
     */
    embedded: Boolean = false,
) {
    var tab by remember { mutableStateOf(initialTab) }
    val backdrop = rememberLayerBackdrop()
    val mainVm: MainViewModel = viewModel(factory = AppGraph.mainFactory())

    // 三个页面下按返回都退出整个界面，而不是回上一个 tab。
    // 嵌入服务页时没有「退出」：交回主界面（回首页）。
    androidx.activity.compose.BackHandler(enabled = !embedded) { onExit() }

    Box(Modifier.fillMaxSize().background(appBackground())) {
        if (embedded) {
            Column(Modifier.fillMaxSize()) {
                GlassSegmentedDock(
                    // 「身份码」3 字：GlassDockItem 默认只在 2 字以内显示图标，这里显式打开
                    items = AggTabs.mapIndexed { i, t ->
                        GlassDockItem(t.third, t.second, showIcon = true, glyph = AggTabGlyphs.getOrNull(i))
                    },
                    selected = tab,
                    onSelected = { tab = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.xs),
                    barHeight = 48.dp,
                    fontSize = 13.sp,
                    iconSize = 16.dp,
                )
                Spacer(Modifier.height(CdsSpace.xs))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AggPages(tab, mainVm, embedded) { platform ->
                        mainVm.select(platform)
                        tab = 0
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                AggPages(tab, mainVm, embedded) { platform ->
                    mainVm.select(platform)
                    tab = 0
                }
            }

            val selectedIdx = AggTabs.indexOfFirst { it.first == tab }.coerceAtLeast(0)
            val dockGlyphs = rememberMenuGlyphAnimator(AggTabs.size, selectedIdx)
            val dockHaptic = rememberGlassHaptic()
            FlClashLiquidGlassDock(
                count = AggTabs.size,
                selected = selectedIdx,
                onSelected = { idx ->
                    AggTabs.getOrNull(idx)?.let {
                        if (it.first != tab) dockHaptic()
                        tab = it.first
                    }
                },
                onReselected = { idx -> dockGlyphs.replay(idx) },
                backdrop = backdrop,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding()
                    .padding(bottom = CdsSpace.sm),
                barHeight = 62.dp,
                barPadding = 4.dp,
                lensGrowth = 8.dp,
                lensOverhang = 10.dp,
                accentTint = BrandGreen,
                idleTint = InkDark,
            ) { idx, tint, scale ->
                val t = AggTabs.getOrNull(idx) ?: AggTabs.first()
                val glyph = AggTabGlyphs.getOrNull(idx) ?: MenuGlyph.Truck
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    MenuGlyphIcon(
                        glyph = glyph,
                        motion = dockGlyphs[idx],
                        tint = tint,
                        modifier = Modifier
                            .size(25.dp)
                            .semantics { contentDescription = t.third },
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        t.third,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = tint,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 三页内容：身份码 / 快递 / 我的（方向感知平滑切换）。 */
@Composable
private fun AggPages(
    tab: Int,
    mainVm: MainViewModel,
    embedded: Boolean,
    onOpenPlatformCode: (com.aggapp.core.model.Platform) -> Unit,
) {
    CdsSectionTransition(
        targetIndex = tab,
        modifier = Modifier.fillMaxSize(),
        label = "agg-tab",
    ) { idx ->
        when (idx) {
            0 -> IdCodeScreen(mainVm, embedded)
            2 -> MineScreen(embedded = embedded)
            else -> ExpressScreen(onOpenPlatformCode = onOpenPlatformCode, embedded = embedded)
        }
    }
}
