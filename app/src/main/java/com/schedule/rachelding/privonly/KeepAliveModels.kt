package com.schedule.rachelding.privonly

/**
 * 「后台保持登录」相关的两版共用数据形状。
 *
 * 只放纯数据：不包含任何服务地址、密钥或实现细节。
 * 私有版由 [PrivBridge] 提供真实结果；公开版恒为 null / 空实现。
 */

/** 自动重登结果（写进轮询日志用）。 */
data class KeepAliveLogin(
    val ok: Boolean = false,
    val attempts: Int = 0,
    val ms: Long = 0L,
    val reason: String = "",
    val trail: String = "",
)

/** 验证码服务探测结果（「服务器」页展示）。 */
data class CaptchaProbe(
    val base: String = "",
    val reachable: Boolean = false,
    val ok: Boolean = false,
    val ms: Long = -1L,
    val detail: String = "",
)

/** 验证码服务配置（「配置」区展示；token 只给打码后的形态）。 */
data class CaptchaEndpoint(
    val base: String = "",
    val tokenMasked: String = "",
    val timeoutSec: Int = 0,
)
