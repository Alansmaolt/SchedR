package com.schedule.rachelding.data.xuexitong.homework

/**
 * 超星风控的识别与冷却。
 *
 * 阈值全部照抄口袋微工具箱（它是拿真号试出来的）：
 *   · 403 Forbidden       → 冷却 2 分钟；连续两次失败 → 冷却 10 分钟
 *   · 9010 图片验证码      → 冷却 1 小时（要人去网页过验证，程序无法自动过）
 *   · 访问过于频繁         → 冷却 2 分钟
 *
 * 冷却期内**不发任何请求**，直接返回带原因的错误。这不是保守，
 * 是为了避免「越急越封」—— 风控计数只会因为你继续打而上涨。
 */
object HomeworkGuard {

    const val COOL_FORBIDDEN_MS = 2L * 60 * 1000
    const val COOL_HARD_MS = 10L * 60 * 1000
    const val COOL_CAPTCHA_MS = 60L * 60 * 1000
    const val COOL_FREQ_MS = 2L * 60 * 1000

    /** 连续失败达到这个次数就升级成长时间冷却。 */
    private const val MAX_STREAK = 2

    private var blockUntil = 0L          // 频率/403 冷却
    private var captchaUntil = 0L        // 9010 冷却
    private var streak = 0               // 连续失败次数
    private var lastFailAt = 0L

    /** 当前是否处在冷却期；返回剩余毫秒，0 表示没冷却。 */
    @Synchronized
    fun remainingMs(now: Long = System.currentTimeMillis()): Long {
        val until = maxOf(blockUntil, captchaUntil)
        return if (until > now) until - now else 0L
    }

    @Synchronized
    fun isCaptchaCooling(now: Long = System.currentTimeMillis()): Boolean =
        captchaUntil > now

    /**
     * 请求前检查。冷却中直接抛，调用方连网络都不用碰。
     */
    @Synchronized
    fun ensure(now: Long = System.currentTimeMillis()) {
        val left = remainingMs(now)
        if (left <= 0) return
        val minutes = (left + 59_999) / 60_000
        val kind = if (isCaptchaCooling(now)) HomeworkError.CAPTCHA else HomeworkError.COOLING
        val hint = if (kind == HomeworkError.CAPTCHA) {
            "超星要求输入图片验证码（9010），已暂停 $minutes 分钟。" +
                "请用浏览器或学习通 App 打开一次作业页面完成验证，完成后再刷新。"
        } else {
            "超星刚刚拒绝了请求，已暂停 $minutes 分钟自动重试（可用下拉刷新立即重试）。"
        }
        throw HomeworkException(hint, kind, detail = "left=${left}ms")
    }

    /**
     * 识别一次响应属于哪类问题。
     *
     * @param code HTTP 状态码
     * @param body 响应正文
     * @param looksLikeList 正文里是否含作业列表骨架（goTask / enc_task）。
     *        含骨架时不做「短页面」判定，避免把正常页误判成风控页。
     */
    fun classify(code: Int, body: String, looksLikeList: Boolean = false): HomeworkError {
        val text = body
        if (code == 403 || text.contains("403 Forbidden") || text.contains("<title>403")) {
            return HomeworkError.FORBIDDEN
        }
        // ★ 只有「页面里真的有验证码图」才算 CAPTCHA。
        //   之前只要出现 9010 + 验证码/操作异常 就判定成验证码页，
        //   但超星对「操作异常」也回 9010 编号，页面只有几 KB 且没有图，
        //   误判后会把用户锁在 1 小时冷却里，还提示去浏览器过验证 —— 全错。
        val hasCaptchaImage = Regex(
            "<img[^>]+src=[\"'][^\"']*(code|captcha|verify|valid|yzm|imgcode)[^\"']*",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(text)
        if ((text.contains("captchaCaptchaId") || hasCaptchaImage) && !looksLikeList) {
            return HomeworkError.CAPTCHA
        }
        if (!looksLikeList) {
            if (text.contains("访问过于频繁") || text.contains("请求过于频繁") ||
                text.contains("操作太频繁") || text.contains("系统繁忙") ||
                text.contains("安全验证") || text.contains("访问异常")
            ) {
                return HomeworkError.FREQ
            }
            if (text.contains("passport2.chaoxing.com/login") ||
                text.contains("请先登录") || text.contains("fanyalogin")
            ) {
                return HomeworkError.NEED_LOGIN
            }
        }
        return HomeworkError.NONE
    }

    /** 一次请求成功后调用：清掉连续失败计数。 */
    @Synchronized
    fun onSuccess() {
        streak = 0
    }

    /** 一次请求失败后调用：按类型写冷却时间。 */
    @Synchronized
    fun onFailure(kind: HomeworkError, now: Long = System.currentTimeMillis()) {
        when (kind) {
            HomeworkError.CAPTCHA -> {
                captchaUntil = now + COOL_CAPTCHA_MS
                streak = 0
            }
            HomeworkError.FORBIDDEN, HomeworkError.FREQ -> {
                // 短时间内第二次撞墙 → 升级成 10 分钟，别跟风控硬顶
                streak = if (now - lastFailAt <= COOL_FORBIDDEN_MS) streak + 1 else 1
                lastFailAt = now
                blockUntil = now + if (streak >= MAX_STREAK) COOL_HARD_MS else COOL_FORBIDDEN_MS
            }
            else -> Unit
        }
    }

    /** 手动清空（重新登录后调用，会话换了一个人，旧计数没有意义）。 */
    @Synchronized
    fun reset() {
        blockUntil = 0L
        captchaUntil = 0L
        streak = 0
        lastFailAt = 0L
    }
}
