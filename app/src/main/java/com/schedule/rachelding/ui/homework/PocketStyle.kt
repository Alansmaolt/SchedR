package com.schedule.rachelding.ui.homework

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 口袋微工具箱的视觉规格。
 *
 * 全部照它编译后的 CSS 还原（`homework.wxss` / `homework-detail.wxss`）：
 * 尺寸单位是 `rpx`，规则是 750rpx = 屏幕宽度 —— 所以这里用屏幕宽换算，
 * 保证任何机型上的比例与它一致，而不是写死 dp。
 *
 * 色值逐个抄自它的样式表，不要自行「调好看一点」。
 */
object PocketColor {
    /** 主文字 #1a1d24 */
    val ink = Color(0xFF1A1D24)

    /** 正文 #2b3240 / #3d4654 */
    val text = Color(0xFF2B3240)
    val textStem = Color(0xFF3D4654)

    /** 次要 #5a6473 */
    val sub = Color(0xFF5A6473)

    /** 弱 #868f9e */
    val muted = Color(0xFF868F9E)

    /** 更弱 #a9b0bc */
    val faint = Color(0xFFA9B0BC)

    /** 空态 #b3b9c6 */
    val empty = Color(0xFFB3B9C6)

    /** 分组标题 #6b7483 */
    val groupTitle = Color(0xFF6B7483)

    /** 卡片描边 #e5e8ee */
    val line = Color(0xFFE5E8EE)

    /** 浅分隔 #eef1f5 */
    val lineSoft = Color(0xFFEEF1F5)

    /** 题目卡描边 #eaedf2 */
    val lineCard = Color(0xFFEAEDF2)

    /** 画布 #f7f8fa */
    val bg = Color(0xFFF7F8FA)

    /** 填充 #f2f4f7 */
    val fill = Color(0xFFF2F4F7)

    /** 选中底 #f7f8fa（题目选项） */
    val optionSelectedBg = Color(0xFFF7F8FA)

    val white = Color.White

    /** 主色 #1a73e8 */
    val blue = Color(0xFF1A73E8)

    /** 未交色条 #f5a623 */
    val barPending = Color(0xFFF5A623)

    /** 已过期色条 #f26969 */
    val barExpired = Color(0xFFF26969)

    /** 已交色条 #00b45a */
    val barDone = Color(0xFF00B45A)

    /** 警告 #f5a623（与未交色条同值） */
    val warn = Color(0xFFF5A623)

    /** 危险 #e5484d */
    val danger = Color(0xFFE5484D)

    /** 成功 #00b45a */
    val success = Color(0xFF00B45A)

    /** 成功浅底（tag-ongoing）#e7f6ee */
    val successSoft = Color(0xFFE7F6EE)

    /** 绿字 #27ae60 */
    val successText = Color(0xFF27AE60)

    /** 已答导航 #dcebfe / #2b7de9 */
    val navDoneBg = Color(0xFFDCEBFE)
    val navDoneText = Color(0xFF2B7DE9)

    /** 选项圆圈边框 #c9cfd9 */
    val keyBorder = Color(0xFFC9CFD9)

    /** 选项字母 #6b7483 */
    val keyText = Color(0xFF6B7483)
}

/**
 * `rpx` 换算：750rpx = 屏幕宽度。
 *
 * 小程序里所有尺寸都是 rpx，所以这里不写死 dp，按屏宽等比缩放，
 * 才能在不同手机上得到与它一致的视觉比例。
 */
@Composable
fun rpx(value: Float): Dp {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return (widthDp / 750f * value).dp
}

/** 整数版，便于写 `rpx(24)`。 */
@Composable
fun rpx(value: Int): Dp = rpx(value.toFloat())
