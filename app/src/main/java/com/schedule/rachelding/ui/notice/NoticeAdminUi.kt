package com.schedule.rachelding.ui.notice

import com.schedule.rachelding.data.notice.RemoteNotice

/**
 * 公告控制台对主界面 ViewModel 的回调。
 *
 * 控制台页面本身走「我的 → 公告控制台」（ProfilePage.ADMIN），与「关于 / 应用设置」
 * 同一套 PageStack 进入返回动画；只保留两条回调给发布/检查用。
 *
 * ★ onShow / onCheck 由 MainScaffold 在组合时挂上：
 *   · onShow(n)  —— 发布成功后本地立刻弹，不用等 30 分钟节流、也不用冷启动
 *   · onCheck()  —— 「立即检查」按钮，绕过节流强制拉一次
 *   控制台页面本身拿不到 ViewModel（私有实现不能依赖 UI 层），所以走这条回调。
 */
object NoticeAdminUi {
    var onShow: ((RemoteNotice) -> Unit)? = null
    var onCheck: (() -> Unit)? = null
}
