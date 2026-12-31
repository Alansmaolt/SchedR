package com.schedule.rachelding.privonly

import androidx.compose.runtime.Composable
import com.schedule.rachelding.data.xuexitong.SeatRepository
import com.schedule.rachelding.data.xuexitong.SeatRoom

/**
 * 公开版：所有独占功能一律空实现。
 *
 * ★ 这个文件只允许「什么都不做」。
 *   一旦往这里写实现，等于把独占功能推给公开版 —— docs/PRIV_ONLY.md 第一节禁止。
 */
internal object PrivImpl {

    fun flags(): Map<String, Boolean> = emptyMap()

    /** 抢座面板：公开版什么都不渲染。 */
    @Composable
    fun SeatGrabEntry(
        repo: SeatRepository,
        rooms: List<SeatRoom>,
        day: String,
        onDone: () -> Unit,
    ) {
        // intentionally empty
    }

    /** 公告控制台：公开版没有这条功能。 */
    fun noticeAdminAvailable(): Boolean = false

    @Composable
    fun NoticeAdminScreen(onClose: () -> Unit) {
        // intentionally empty
    }

    /** 后台保持登录：公开版不解锁（开关与齿轮仍弹赞助说明）。 */
    fun keepAliveUnlocked(): Boolean = false

    suspend fun keepAliveLogin(repo: com.schedule.rachelding.data.UrpRepository): KeepAliveLogin? = null

    suspend fun captchaProbe(): CaptchaProbe? = null

    fun captchaEndpoint(): CaptchaEndpoint? = null

}
