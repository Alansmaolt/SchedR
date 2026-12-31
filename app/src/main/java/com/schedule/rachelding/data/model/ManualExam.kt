package com.schedule.rachelding.data.model

import com.schedule.rachelding.data.local.URP_BASE_URL
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable

/** 按自然日保存，不依赖教务缓存、上课节次或学期编号。 */
@Serializable
data class ManualExam(
    val id: String,
    val course: String,
    val day: Long,
    val start: Int,
    val end: Int,
    val place: String = "",
    val seat: String = "",
    /** 仅手动记录使用；旧版未存学校，按原天津工大记录读取，不跟随升级时打开的页面。 */
    val manualSchool: String = URP_BASE_URL,
) {
    init {
        require(id.isNotBlank() && course.isNotBlank())
        require(start in 0..1439 && end in 0..1439 && end > start)
        LocalDate.ofEpochDay(day)
    }

    val date: LocalDate get() = LocalDate.ofEpochDay(day)
    val time: String get() = "${LocalTime.ofSecondOfDay(start * 60L)}–${LocalTime.ofSecondOfDay(end * 60L)}"
    val location: String get() = listOf(place, seat.takeIf { it.isNotBlank() }?.let { "座位 $it" })
        .filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
}

internal fun List<ManualExam>.forSchool(base: String): List<ManualExam> {
    val school = base.trim().trimEnd('/')
    return filter { it.manualSchool.trim().trimEnd('/').equals(school, ignoreCase = true) }
}

internal fun List<ManualExam>.inDays(first: LocalDate, days: Long = 1): List<ManualExam> =
    filter { it.day in first.toEpochDay() until first.toEpochDay() + days }
        .sortedWith(compareBy(ManualExam::day, ManualExam::start))

internal fun List<ManualExam>.changed(exam: ManualExam, remove: Boolean): List<ManualExam> {
    val others = filterNot { it.id == exam.id && it.manualSchool == exam.manualSchool }
    return if (remove) others else others + exam
}
