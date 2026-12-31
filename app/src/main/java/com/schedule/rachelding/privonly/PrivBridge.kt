package com.schedule.rachelding.privonly

import android.content.Context
import androidx.compose.runtime.Composable
import com.schedule.rachelding.data.xuexitong.SeatRepository
import com.schedule.rachelding.data.xuexitong.SeatRoom

/**
 * 私有版独占功能的唯一入口。
 *
 * 三条规矩（动私有功能前先读，违反任一，同步公开版时必出事）：
 *   1. main sourceSet 只允许通过本对象访问独占能力。
 *      绝对不要直接 import app/src/priv/java 下的任何类 ——
 *      一 import，公开版就编译不过，同步时只能手工拆，必定漏。
 *   2. 独占实现写在 app/src/priv/java/.../PrivImpl.kt，
 *      公开版对应一份全空实现 app/src/public/java/.../PrivImpl.kt。
 *   3. 每加一条独占功能，去 docs/PRIV_ONLY.md 登记一行。
 *
 * isPriv 是编译期常量：公开版恒 false，R8 会把 false 分支整段删掉，
 * 所以公开版 APK 里连独占逻辑的字节都不会有。
 */
object PrivBridge {

    /** 私有版恒 true，公开版恒 false。 */
    val isPriv: Boolean = com.schedule.rachelding.BuildConfig.PRIV_ONLY

    /** 功能开关表：key 为功能名；公开版返回空表。 */
    fun flags(): Map<String, Boolean> = PrivImpl.flags()

    /**
     * 抢座面板（私有版独占）。
     *
     * 公开版渲染为空：一个 @Composable 空函数即可，不占布局高度。
     * main 侧只写这一行调用，实现全在 app/src/priv/java。
     */
    @Composable
    fun SeatGrabEntry(
        repo: SeatRepository,
        rooms: List<SeatRoom>,
        day: String,
        onDone: () -> Unit,
    ) = PrivImpl.SeatGrabEntry(repo, rooms, day, onDone)

    /** 公告控制台是否可用：公开版恒 false，入口整块不渲染。 */
    fun noticeAdminAvailable(): Boolean = PrivImpl.noticeAdminAvailable()

    /**
     * 公告控制台整页（私有版独占）。
     *
     * 公开版是空 @Composable，不占任何布局；main 侧只在入口处判断
     * [noticeAdminAvailable]，不要在 main 里写任何发布逻辑。
     */
    @Composable
    fun NoticeAdminScreen(onClose: () -> Unit) = PrivImpl.NoticeAdminScreen(onClose)

    /**
     * 「后台保持登录」是否已解锁：私有版恒 true，公开版恒 false（公开版点开关/齿轮仍是赞助说明）。
     */
    fun keepAliveUnlocked(): Boolean = PrivImpl.keepAliveUnlocked()

    /**
     * 会话过期时尝试自动重登：私有版返回结果，公开版返回 null（上层走「请手动验证」）。
     * 实现全部在 app/src/priv，main 只留这一行调用。
     */
    suspend fun keepAliveLogin(repo: com.schedule.rachelding.data.UrpRepository): KeepAliveLogin? =
        PrivImpl.keepAliveLogin(repo)

    /** 验证码服务探测（「服务器」页）：公开版返回 null。 */
    suspend fun captchaProbe(): CaptchaProbe? = PrivImpl.captchaProbe()

    /** 验证码服务地址 / 打码后的 token / 超时（「配置」区展示）：公开版返回 null。 */
    fun captchaEndpoint(): CaptchaEndpoint? = PrivImpl.captchaEndpoint()

}
