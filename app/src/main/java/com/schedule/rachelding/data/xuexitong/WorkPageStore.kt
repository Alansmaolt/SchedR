package com.schedule.rachelding.data.xuexitong

import android.content.Context

/**
 * 作答页表单字段的本地暂存。
 *
 * 为什么单独存：交卷需要的 token / totalQuestionNum / answerwqbid /
 * uploadUid / uploadEnc 这些值，只有作答页 HTML 里才有，
 * 而且和作业一一对应、交一次就失效。
 *
 * 存的是**原始 HTML**，不做序列化 —— 原因：
 *   · 字段会随学习通改版增减，硬编码 DTO 会静默丢字段；
 *   · 需要排查时能直接把原始页面捞出来看，比对着十几个字段猜快得多；
 *   · HTML 只有几十 KB，按作业分开存完全可接受。
 *
 * 解析交给 [WorkPage.parse]，每次读取时现解，保证用的是最新逻辑。
 */
class WorkPageStore(context: Context) {

    private val dir: java.io.File by lazy {
        java.io.File(
            context.applicationContext.getExternalFilesDir(null)
                ?: context.applicationContext.filesDir,
            "work_pages",
        ).apply { mkdirs() }
    }

    /** 存一份作答页 HTML。 */
    fun saveHtml(workId: String, html: String) {
        if (workId.isBlank() || html.length < 500) return
        runCatching { java.io.File(dir, "$workId.html").writeText(html) }
    }

    /** 这份作业的作答页 HTML 是否已经存过。 */
    fun exists(workId: String): Boolean {
        if (workId.isBlank()) return false
        val f = java.io.File(dir, "$workId.html")
        return f.exists() && f.length() > 500
    }

    /** 读出并解析成 [WorkPage]；没有或解析失败返回 null。 */
    fun load(workId: String, pageUrl: String): WorkPage? {
        if (workId.isBlank()) return null
        val f = java.io.File(dir, "$workId.html")
        if (!f.exists()) return null
        return runCatching {
            WorkPage.parse(f.readText(), pageUrl)
        }.getOrNull()
    }
    /** 交卷成功或签名过期时清掉，下次重新从页面抄。 */
    fun clear(workId: String) {
        runCatching { java.io.File(dir, "$workId.html").delete() }
    }
}
