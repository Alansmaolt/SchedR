package com.aggapp.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.common.MainDockInset
import com.schedule.rachelding.ui.common.emilEnter
import com.schedule.rachelding.ui.common.rememberEmilEnter
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsText

/** 底部液态玻璃栏占位：留足高度让最后一张卡完整滚出玻璃底栏上方。 */
val AggBottomInset = 114.dp

/**
 * 快递模块三页共用的页面骨架。
 * 独立模式继承全 App 背景主题（由 AggScaffold 底层绘制，此处透明透出），嵌入服务页时共用顶部分段栏。
 */
@Composable
fun AggPage(
    title: String,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    embedded: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    val enter = rememberEmilEnter(0, title)
    Column(
        Modifier
            .fillMaxSize()
            .then(
                if (embedded) Modifier.navigationBarsPadding()
                else Modifier.background(Color.Transparent).statusBarsPadding(),
            ),
    ) {
        if (embedded) {
            if (action != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(end = CdsSpace.md, top = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) { action() }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = CdsSpace.xl, end = CdsSpace.lg, top = CdsSpace.md, bottom = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .emilEnter(enter, riseDp = 6f),
                ) {
                    Text(
                        title,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = CdsText.primary,
                    )
                    if (subtitle != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            subtitle,
                            fontSize = 13.sp,
                            color = CdsText.secondary,
                        )
                    }
                }
                if (action != null) action()
            }
        }
        content(PaddingValues(bottom = if (embedded) MainDockInset + 8.dp else AggBottomInset))
    }
}
