package com.schedule.rachelding.ui.xuexitong

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.xuexitong.NoticeCategory
import com.schedule.rachelding.data.xuexitong.NoticeFormat
import com.schedule.rachelding.data.xuexitong.XuexitongNotice
import com.schedule.rachelding.ui.theme.AccentAmber
import com.schedule.rachelding.ui.theme.CanvasBg
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.InkMuted
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.WellBg
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.paletteFor

/**
 * 通知中心 / 学习通通知的视觉令牌 —— 照抄 youwu 的 NoticeStyle。
 *
 * 全部走主题 getter（IsDark 翻转），所以深浅色、主题风格一换就跟着变；
 * 旧名字（NoticeBlue / NoticeCard / NoticeBg …）保留，其他页面还在用。
 */

/** 聚焦红：进行中 / 紧急 / 未读点（跟主题走，深色下是提亮的红） */
val NothingRed: Color get() = CdsRole.danger
val SignalSuccess: Color get() = CdsRole.success

/** 卡片底：半透明炭黑 / 纯白 */
val NoticeCardNothing: Color get() = if (IsDark) Color(0xE011141B) else Color(0xE4FFFFFF)
val NoticeCardDone: Color get() = if (IsDark) Color(0x8F181C24) else Color(0xA6F4F6FA)
val NoticeBorderNothing: Color get() = if (IsDark) Color(0x1AFFFFFF) else Color(0x180F172A)

/** 主操作按钮（标记完成 / 写入课表 / 连接学习通）：浅色黑底白字，深色白底黑字 */
val NoticeActionBg: Color get() = if (IsDark) Color(0xFFF4F5F7) else Color(0xFF111318)
val NoticeActionFg: Color get() = if (IsDark) Color(0xFF0F1115) else Color.White

val NoticeCapsule: Color get() = WellBg
val NoticeInk: Color get() = InkDark
val NoticeSub: Color get() = InkMid
val NoticeMeta: Color get() = InkGray
val NoticeFaint: Color get() = InkMuted

val NoticeDangerFg: Color get() = CdsRole.danger
val NoticeDangerBg: Color get() = if (IsDark) Color(0x28D71921) else Color(0x16D71921)
val NoticeDangerBorder: Color get() = if (IsDark) Color(0x5CD71921) else Color(0x4AD71921)

// ── 旧名字（SmartNoticeCard / 作业页 / 学习通登录页还在用）──────────────
val NoticeBlue: Color get() = CdsBrand.ink
val NoticeBlueSoft: Color get() = CdsBrand.soft
val NoticeBg: Color get() = CanvasBg
val NoticeCard: Color get() = NoticeCardNothing
val NoticeHairline: Color get() = Hairline
val NoticeNeutral: Color get() = WellBg

data class NoticeCourseVisual(
    val courseName: String,
    val base: Color,
    val pillBg: Color,
    val pillText: Color,
)

/** 与课表保持一致的 12 色联动色。 */
fun courseBaseColor(courseName: String): Color = when {
    courseName.isBlank() -> NoticeNeutral
    else -> paletteFor(courseName).container
}

fun noticeCourseVisual(notice: XuexitongNotice, courses: List<CourseBlock>): NoticeCourseVisual =
    noticeCourseVisual(notice, courses.map { it.name })

fun noticeCourseVisual(
    notice: XuexitongNotice,
    courseNames: List<String>,
    isDark: Boolean = IsDark,
): NoticeCourseVisual {
    val name = NoticeFormat.matchCourseName(
        notice.title,
        notice.content,
        courseNames,
    )
    val base = courseBaseColor(name)
    return NoticeCourseVisual(
        courseName = name,
        base = base,
        pillBg = if (isDark) lerp(base, Color.Black, 0.55f) else lerp(base, Color.White, 0.55f),
        pillText = if (isDark) lerp(base, Color.White, 0.40f) else lerp(base, Color.Black, 0.48f),
    )
}

data class CategoryStyle(val bg: Color, val fg: Color, val border: Color)

fun categoryStyle(category: NoticeCategory): CategoryStyle = when (category) {
    NoticeCategory.HOMEWORK -> CategoryStyle(NoticeDangerBg, NoticeDangerFg, NoticeDangerBorder)
    NoticeCategory.SIGNIN -> CategoryStyle(NoticeBlueSoft, NoticeBlue, NoticeBlue.copy(alpha = 0.35f))
    NoticeCategory.ANNOUNCEMENT -> CategoryStyle(NoticeCapsule, NoticeSub, NoticeHairline)
    NoticeCategory.OTHER -> CategoryStyle(NoticeCapsule, NoticeMeta, NoticeHairline)
}

val NoticeCardShape = RoundedCornerShape(CdsRadius.composer)
val NoticeSheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
