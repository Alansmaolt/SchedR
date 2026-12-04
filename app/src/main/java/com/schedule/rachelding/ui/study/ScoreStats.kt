package com.schedule.rachelding.ui.study

import com.schedule.rachelding.data.UrpRepository

/**
 * 成绩统计。放纯函数在这里，方便离线单测（见 _test_score_stats.py 对应的 Kotlin 逻辑）。
 *
 * 关键取舍：
 *   - 只统计**能解析成数字**的项。URP 里会出现「优秀/良好/合格/缓考/缺考」这类等级制，
 *     把它们当 0 分会把平均分拉垮，当 100 分又会虚高，所以整条排除在均分与及格率之外。
 *   - 加权绩点用「学分 × 绩点」求和再除以总学分，无学分的一律跳过（不能按 1 算）。
 *   - 及格线按 60，但「合格」这类等级制若无法换算，不计入及格率分母。
 */
data class ScoreStats(
    val count: Int = 0,
    /** 参与统计的总学分 */
    val totalCredit: Double = 0.0,
    /** 学分加权平均分 */
    val weightedAverage: Double = 0.0,
    /** 学分加权平均绩点；没有任何绩点数据时为 null */
    val weightedGpa: Double? = null,
    /** 算术平均分（不计学分时用） */
    val average: Double = 0.0,
    val passCount: Int = 0,
    val failCount: Int = 0,
    /** 有成绩字符串但无法解析成数字的条数（等级制/缓考等） */
    val unknownCount: Int = 0,
) {
    val passRate: Double
        get() {
            val judged = passCount + failCount
            return if (judged == 0) 0.0 else passCount * 100.0 / judged
        }

    val hasAny: Boolean get() = count > 0
}

fun scoreStatsOf(items: List<UrpRepository.ScoreItem>): ScoreStats {
    if (items.isEmpty()) return ScoreStats()

    var creditSum = 0.0
    var weightedScoreSum = 0.0
    var scoreSum = 0.0
    var scoreCount = 0
    var gpaCreditSum = 0.0
    var gpaWeightedSum = 0.0
    var pass = 0
    var fail = 0
    var unknown = 0

    for (item in items) {
        val score = item.score.toDoubleOrNull()
        val credit = item.credit.toDoubleOrNull()
        val gpa = item.gpa.toDoubleOrNull()

        if (score == null) {
            // 等级制 / 缓考 / 缺考：不进均分，也不进及格率
            unknown++
            continue
        }

        scoreCount++
        scoreSum += score
        if (score >= 60.0) pass++ else fail++

        if (credit != null && credit > 0) {
            creditSum += credit
            weightedScoreSum += credit * score
            if (gpa != null) {
                gpaCreditSum += credit
                gpaWeightedSum += credit * gpa
            }
        }
    }

    return ScoreStats(
        count = scoreCount,
        totalCredit = creditSum,
        weightedAverage = if (creditSum > 0) weightedScoreSum / creditSum else 0.0,
        weightedGpa = if (gpaCreditSum > 0) gpaWeightedSum / gpaCreditSum else null,
        average = if (scoreCount > 0) scoreSum / scoreCount else 0.0,
        passCount = pass,
        failCount = fail,
        unknownCount = unknown,
    )
}

/** 分数对应的档位文字，用于列表里的颜色与标签 */
fun scoreLevelOf(score: String): ScoreLevel {
    val v = score.toDoubleOrNull() ?: return ScoreLevel.Unknown
    return when {
        v >= 90 -> ScoreLevel.Excellent
        v >= 80 -> ScoreLevel.Good
        v >= 70 -> ScoreLevel.Middle
        v >= 60 -> ScoreLevel.Pass
        else -> ScoreLevel.Fail
    }
}

enum class ScoreLevel(val label: String) {
    Excellent("优秀"),
    Good("良好"),
    Middle("中等"),
    Pass("及格"),
    Fail("不及格"),
    Unknown("—"),
}
