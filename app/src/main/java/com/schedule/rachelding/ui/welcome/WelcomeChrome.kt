package com.schedule.rachelding.ui.welcome

import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.cdsTopHighlight
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.SageBg
import com.schedule.rachelding.ui.theme.cds.CdsBrand

/**
 * 欢迎流程用的轻量主题与卡片容器。
 *
 * 欢迎流程自持的轻量主题与卡片容器。
 */
@Composable
internal fun WelcomeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = if (IsDark) CdsBrand.onSoft else com.schedule.rachelding.ui.theme.BrandGreen,
            surface = CardWhite,
            onSurface = InkDark,
            onSurfaceVariant = InkMid,
            background = SageBg,
            onBackground = InkDark,
        ),
        content = content,
    )
}

@Composable
internal fun WelcomeCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.composer))
            .background(CardWhite).cdsTopHighlight()
            .border(0.5.dp, com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(CdsRadius.composer))
            .padding(20.dp),
        content = content,
    )
}
