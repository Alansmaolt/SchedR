package com.schedule.rachelding.data.model

/** Keep a teacher's exact weeks unless the user actually edits the week range. */
internal fun CourseBlock.editedCourse(name: String, place: String, teacher: String, campus: String,
                                     from: Int, to: Int): CustomCourse {
    val keep = weeks.takeIf { from == it.minOrNull() && to == it.maxOrNull() }
    return CustomCourse(name.trim(), place.trim(), teacher.trim(), dayOfWeek, startPeriod, endPeriod,
        from, to, oddOnly = weeks.size > 1 && weeks.all { it % 2 == 1 },
        evenOnly = weeks.size > 1 && weeks.all { it % 2 == 0 }, originalKey = stableKey,
        exactWeeks = keep, campus = campus.trim(), className = className)
}

internal fun canArrange(batch: List<CustomCourse>, occupied: List<CourseBlock>, weeks: Int, periods: Int): Boolean {
    if (batch.isEmpty()) return false
    val seen = occupied.toMutableList()
    for (item in batch) {
        if (item.name.isBlank() || item.dayOfWeek !in 1..7 || item.startPeriod !in 1..periods ||
            item.endPeriod !in item.startPeriod..periods || item.startWeek !in 1..weeks ||
            item.endWeek !in item.startWeek..weeks) return false
        val current = item.toCourseBlock()
        if (current.weeks.isEmpty() || seen.any { existing ->
            existing.dayOfWeek == current.dayOfWeek && existing.startPeriod <= current.endPeriod &&
                existing.endPeriod >= current.startPeriod && current.weeks.any(existing::coversWeek)
        }) return false
        seen.add(current)
    }
    return true
}
