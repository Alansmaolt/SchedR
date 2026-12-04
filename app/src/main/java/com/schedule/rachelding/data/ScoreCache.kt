package com.schedule.rachelding.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 成绩 / 考试的本地缓存。
 *
 * 为什么必须有：
 *   URP 登录要图形验证码，抓一次数据并不便宜；而成绩这种东西一天也变不了一次。
 *   没有缓存的话，每次点进学习页都要连一次教务、失败就一片空白 —— 这是主人
 *   明确点掉的体验。有了缓存，页面秒开旧数据，只在用户主动点「刷新」时才联网。
 *
 * 缓存的是**解析后的结构化条目**而不是 HTML：
 *   ScoreItem/ExamItem 只有几 KB，HTML 动辄几十 KB，而且换一版解析器旧 HTML
 *   就没用了，DTO 却还能直接渲染。
 *
 * 缓存不设 TTL：数据有效性由用户决定（点刷新即覆盖）。
 * 这一点和 WorkCache 不同 —— 作业会被老师批改所以有 6 小时 TTL，
 * 而成绩单不会在用户眼皮底下自己变化，更需要「立刻看到上次的值」。
 */
class ScoreCache(context: Context) {

    private val app = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    data class Snapshot(
        val items: List<Row> = emptyList(),
        /** 上次成功抓取的时间戳（ms） */
        val fetchedAt: Long = 0L,
        /** 抓取时使用的路径，便于排查是哪条候选生效 */
        val source: String = "",
    )

    @Serializable
    data class Row(
        val course: String = "",
        val score: String = "",
        val credit: String = "",
        val gpa: String = "",
        val nature: String = "",
        val teacher: String = "",
        val term: String = "",
        val code: String = "",
        // 考试独有
        val timeText: String = "",
        val place: String = "",
        val seat: String = "",
        val name: String = "",
        val startAt: Long = 0L,
    )

    /**
     * 缓存命名空间，按「教务地址 + 账号」派生。
     *
     * ★ 为什么需要
     *
     *   学习页的学校可以随时切。缓存如果只有一份，切到梧州再切回天津，
     *   天津那份成绩就被覆盖了。按学校分开存之后两边各留一份，
     *   来回切都能立刻看到上次的数据，不用重新抓。
     */
    @Volatile
    var scope: String = DEFAULT_SCOPE
        set(value) {
            val next = value.trim().takeIf { it.isNotBlank() } ?: DEFAULT_SCOPE
            if (next != field) field = next
        }

    private fun file(kind: String): File = File(
        app.filesDir,
        if (scope == DEFAULT_SCOPE) {
            // 老用户的历史文件，保持原名
            "urp_${kind}_cache.json"
        } else {
            "urp_${kind}_${scope}_cache.json"
        },
    )

    fun load(kind: String): Snapshot = runCatching {
        val f = file(kind)
        if (!f.exists()) return Snapshot()
        json.decodeFromString(Snapshot.serializer(), f.readText())
    }.getOrDefault(Snapshot())

    fun save(kind: String, snapshot: Snapshot) {
        runCatching {
            file(kind).writeText(json.encodeToString(Snapshot.serializer(), snapshot))
        }
    }

    fun clear(kind: String) {
        runCatching { file(kind).delete() }
    }

    /**
     * 清掉全部分类缓存（成绩 / 考试）。
     *
     * ★ 什么时候必须清
     *
     *   这两个文件名里没有账号 / 学校维度，就是「上一次登录的那所学校」的数据。
     *   切学校（改 baseUrl）之后不清，学习页会一直显示上一所学校的成绩单和考试安排 ——
     *   实测：切到梧州职业学院，成绩页还是天津工业大学那张表。
     */
    fun clearAll() {
        runCatching { file(KIND_SCORE).delete() }
        runCatching { file(KIND_EXAM).delete() }
    }

    // ── 成绩 DTO 互转 ────────────────────────────────────────────────────

    fun saveScores(items: List<UrpRepository.ScoreItem>, source: String = "") {
        save(
            KIND_SCORE,
            Snapshot(
                items = items.map {
                    Row(
                        course = it.course, score = it.score, credit = it.credit,
                        gpa = it.gpa, nature = it.nature, teacher = it.teacher,
                        term = it.term, code = it.code,
                    )
                },
                fetchedAt = System.currentTimeMillis(),
                source = source,
            )
        )
    }

    fun loadScores(): Pair<List<UrpRepository.ScoreItem>, Long> {
        val s = load(KIND_SCORE)
        return s.items.map {
            UrpRepository.ScoreItem(
                course = it.course, score = it.score, credit = it.credit,
                gpa = it.gpa, nature = it.nature, teacher = it.teacher,
                term = it.term, code = it.code,
            )
        } to s.fetchedAt
    }

    // ── 考试 DTO 互转 ────────────────────────────────────────────────────

    fun saveExams(items: List<UrpRepository.ExamItem>, source: String = "") {
        save(
            KIND_EXAM,
            Snapshot(
                items = items.map {
                    Row(
                        course = it.course, timeText = it.timeText, place = it.place,
                        seat = it.seat, name = it.name, teacher = it.teacher,
                        startAt = it.startAt,
                    )
                },
                fetchedAt = System.currentTimeMillis(),
                source = source,
            )
        )
    }

    fun loadExams(): Pair<List<UrpRepository.ExamItem>, Long> {
        val s = load(KIND_EXAM)
        return s.items.map {
            UrpRepository.ExamItem(
                course = it.course, timeText = it.timeText, place = it.place,
                seat = it.seat, name = it.name, teacher = it.teacher,
                startAt = it.startAt,
            )
        } to s.fetchedAt
    }

    /**
     * 成绩指纹：用来判断「有没有变动」。
     *
     * 只取课程名 + 成绩 + 绩点，不含抓取时间 —— 时间每次都变，带上就永远判定为不同。
     */
    fun scoreFingerprint(items: List<UrpRepository.ScoreItem>): String =
        items.map { "${it.course}|${it.score}|${it.gpa}|${it.credit}" }
            .sorted()
            .joinToString("\n")

    companion object {
        const val KIND_SCORE = "score"
        const val KIND_EXAM = "exam"
        const val DEFAULT_SCOPE = "default"

        /** 由教务地址 + 账号派生一个短而稳定的 id，用作缓存文件名后缀 */
        fun scopeOf(baseUrl: String, account: String): String {
            val raw = baseUrl.trimEnd('/').lowercase() + "|" + account.trim()
            if (raw == "|") return DEFAULT_SCOPE
            return runCatching {
                val md = java.security.MessageDigest.getInstance("MD5")
                md.digest(raw.toByteArray())
                    .joinToString("") { "%02x".format(it) }
                    .take(8)
            }.getOrDefault(DEFAULT_SCOPE)
        }
    }
}
