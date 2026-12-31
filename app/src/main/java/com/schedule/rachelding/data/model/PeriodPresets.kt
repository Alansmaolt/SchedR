package com.schedule.rachelding.data.model

/**
 * 内置作息方案：只可选、不支持逐节修改。
 *
 * 两套都取自各校实际课表时间，不再让用户手动加/删节次。
 * - TGU：天津工业大学，12 节（08:20 起，晚课 18:30 / 19:25 / 20:15 / 21:05）
 * - WZZY：梧州职业学院，13 节（08:00 起，晚课 18:45 起；与 WzzyCourses 解析的节次时间一致）
 */
enum class PeriodPreset(val label: String, val note: String) {
    TGU("天津工业大学", "12 节 · 08:20 上课"),
    WZZY("梧州职业学院", "13 节 · 08:00 上课");

    fun times(): List<PeriodTime> = when (this) {
        TGU -> listOf(
            PeriodTime(1, 8, 20, 9, 5),
            PeriodTime(2, 9, 15, 10, 0),
            PeriodTime(3, 10, 20, 11, 5),
            PeriodTime(4, 11, 15, 12, 0),
            PeriodTime(5, 14, 0, 14, 45),
            PeriodTime(6, 14, 55, 15, 40),
            PeriodTime(7, 16, 0, 16, 45),
            PeriodTime(8, 16, 55, 17, 40),
            PeriodTime(9, 18, 30, 19, 15),
            PeriodTime(10, 19, 25, 20, 10),
            PeriodTime(11, 20, 15, 20, 55),
            PeriodTime(12, 21, 5, 21, 45),
        )
        WZZY -> listOf(
            PeriodTime(1, 8, 0, 8, 40),
            PeriodTime(2, 8, 50, 9, 30),
            PeriodTime(3, 9, 50, 10, 30),
            PeriodTime(4, 10, 40, 11, 20),
            PeriodTime(5, 11, 30, 12, 10),
            PeriodTime(6, 14, 30, 15, 10),
            PeriodTime(7, 15, 20, 16, 0),
            PeriodTime(8, 16, 10, 16, 50),
            PeriodTime(9, 17, 0, 17, 40),
            PeriodTime(10, 18, 45, 19, 25),
            PeriodTime(11, 19, 35, 20, 15),
            PeriodTime(12, 20, 25, 21, 5),
            PeriodTime(13, 21, 15, 21, 55),
        )
    }

    companion object {
        const val MAX_PERIODS = 13

        fun ofName(name: String?): PeriodPreset? = entries.firstOrNull { it.name == name }

        /** 按当前时间表反推属于哪套；都对不上返回 null。 */
        fun detect(times: List<PeriodTime>): PeriodPreset? {
            val sorted = times.sortedBy { it.period }
            return entries.firstOrNull { it.times() == sorted }
        }
    }
}
