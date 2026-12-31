package com.schedule.rachelding.data.model

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.math.abs

/** 教务时间不完整的记录仍留在考试页，不能猜一个时间给用户设闹钟。 */
internal object ExamSchedule {
    private val datePattern = Regex("""(?<!\d)(?:(\d{4})[-./年])?(\d{1,2})[-./月](\d{1,2})日?(?!\d)""")
    private val clock = Regex("""(?<!\d)([01]?\d|2[0-3])[:：]([0-5]\d)(?:[:：]\d{2})?(?!\d)""")

    fun parse(course: String, text: String, place: String, seat: String,
              today: LocalDate = LocalDate.now(ZoneId.of("Asia/Shanghai"))): ManualExam? {
        val name = course.trim().ifEmpty { return null }
        val match = datePattern.find(text) ?: return null
        val (year, month, day) = match.destructured
        val years = year.toIntOrNull()?.let { listOf(it) } ?: (today.year - 1..today.year + 1)
        val date = years.mapNotNull { runCatching { LocalDate.of(it, month.toInt(), day.toInt()) }.getOrNull() }
            .minByOrNull { abs(it.toEpochDay() - today.toEpochDay()) } ?: return null
        val times = clock.findAll(text.removeRange(match.range)).map {
            it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt()
        }.toList()
        if (times.size != 2 || times[0] >= times[1]) return null
        val id = UUID.nameUUIDFromBytes("$name|$date|$times".toByteArray())
        return ManualExam("school-$id", name, date.toEpochDay(), times[0], times[1], place.trim(), seat.trim())
    }

    fun fromTable(headers: List<String>, rows: List<List<String>>): List<ManualExam> {
        val columns = headers.map { it.filterNot(Char::isWhitespace) }
        return rows.mapNotNull { row ->
            fun field(vararg names: String): String = names.firstNotNullOfOrNull { key ->
                row.getOrNull(columns.indexOfFirst { key in it })?.takeIf(String::isNotBlank)
            }.orEmpty()
            val time = columns.indices.filter { Regex("日期|时间|时段|开考|结束").containsMatchIn(columns[it]) }
                .mapNotNull(row::getOrNull).distinct().joinToString(" ")
            parse(field("课程名", "科目", "课名", "考试名称", "课程"), time,
                field("考试地点", "教室", "考场", "地点"), field("座位", "座号"))
        }
    }
}

internal fun List<PeriodTime>.examMinutes(span: IntRange): Pair<Int, Int> {
    val a = this[span.first - 1]
    val b = this[span.last - 1]
    return a.startHour * 60 + a.startMinute to b.endHour * 60 + b.endMinute
}

internal fun examPeriods(start: Int, end: Int, periods: List<PeriodTime>): IntRange {
    val hits = periods.indices.filter { i ->
        val p = periods[i]
        p.startHour * 60 + p.startMinute < end && p.endHour * 60 + p.endMinute > start
    }
    val first = hits.firstOrNull() ?: periods.indices.minByOrNull { i ->
        val p = periods[i]
        minOf(abs(start - p.endHour * 60 - p.endMinute), abs(end - p.startHour * 60 - p.startMinute))
    } ?: 0
    return first + 1..(hits.lastOrNull() ?: first) + 1
}

internal fun ManualExam.asCourse(termStart: LocalDate, periods: List<PeriodTime>): CourseBlock {
    val week = if (date < termStart) 0 else ((day - termStart.toEpochDay()) / 7).toInt() + 1
    val span = examPeriods(start, end, periods)
    return CourseBlock("考试·$course", location, "", "", date.dayOfWeek.value, span.first,
        span.last, listOf(week), date.toString(), exam = this)
}

internal fun CourseBlock.startClock(periods: List<PeriodTime>): LocalTime? =
    exam?.let { LocalTime.ofSecondOfDay(it.start * 60L) }
        ?: periods.getOrNull(startPeriod - 1)?.let { LocalTime.of(it.startHour, it.startMinute) }

internal fun CourseBlock.endClock(periods: List<PeriodTime>): LocalTime? =
    exam?.let { LocalTime.ofSecondOfDay(it.end * 60L) }
        ?: periods.getOrNull(endPeriod - 1)?.let { LocalTime.of(it.endHour, it.endMinute) }

internal fun CourseBlock.onDate(date: LocalDate, week: Int, includeClass: Boolean = true): Boolean =
    exam?.let { it.day == date.toEpochDay() }
        ?: (includeClass && dayOfWeek == date.dayOfWeek.value && (week <= 0 || coversWeek(week)))
