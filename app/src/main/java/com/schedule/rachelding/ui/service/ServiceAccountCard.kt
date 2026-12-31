package com.schedule.rachelding.ui.service

import com.schedule.rachelding.ui.theme.AccentOnColor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.common.CdsRollingText
import com.schedule.rachelding.ui.common.cdsPress
import com.schedule.rachelding.ui.common.cdsTopSpecular
import com.schedule.rachelding.ui.theme.CardGlassTint
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsType

/**
 * 服务页各栏共用的「账号模块」。
 *
 * 一行说完：左边头像（首字或图标）+ 昵称 / 学校，中间不占地方，
 * 右边是这一栏最要紧的数字（U净 的余额）与一个主操作（充值 / 登录 / 切换）。
 * 点整张卡打开详情（账户弹层），不再像以前那样把下面的菜单栏往下顶。
 *
 * @param avatar 头像里的字（昵称首字）；为空时改画 [avatarIcon]
 * @param value 右侧数字；连同 [valueLabel] 一起为空时不画数字区
 * @param actionText 右侧实心小按钮的文字；[onAction] 为空时不画按钮
 */
@Composable
fun ServiceAccountCard(
    avatar: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    avatarIcon: ImageVector? = null,
    valueLabel: String? = null,
    value: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(CdsRadius.xxl)
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.cdsPress(enabled = enabled, onClick = onClick)
                else Modifier,
            )
            .clip(shape)
            .background(CardGlassTint)
            .cdsTopSpecular()
            .border(0.5.dp, CdsBorder.hairline, shape)
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(CdsBrand.soft),
            contentAlignment = Alignment.Center,
        ) {
            when {
                avatar.isNotBlank() -> Text(
                    avatar,
                    fontSize = CdsType.title,
                    fontWeight = FontWeight.Bold,
                    color = CdsBrand.ink,
                )
                avatarIcon != null -> Icon(
                    avatarIcon,
                    contentDescription = null,
                    tint = CdsBrand.ink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(CdsSpace.md))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = CdsType.title,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    fontSize = CdsType.caption,
                    color = InkGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!value.isNullOrBlank()) {
            Spacer(Modifier.width(CdsSpace.sm))
            Column(horizontalAlignment = Alignment.End) {
                if (!valueLabel.isNullOrBlank()) {
                    Text(valueLabel, fontSize = CdsType.caption, color = InkGray)
                }
                CdsRollingText(
                    text = value,
                    style = TextStyle(
                        fontSize = CdsType.title,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
        if (actionText != null && onAction != null) {
            Spacer(Modifier.width(CdsSpace.sm))
            Box(
                Modifier
                    .cdsPress(enabled = enabled, pressedScale = 0.96f, onClick = onAction)
                    .clip(RoundedCornerShape(CdsRadius.pill))
                    .background(CdsBrand.fill)
                    .padding(horizontal = CdsSpace.md, vertical = 6.dp),
            ) {
                Text(
                    actionText,
                    fontSize = CdsType.bodySm,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentOnColor,
                )
            }
        }
    }
}
