package com.schedule.rachelding.data

import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.mergeContiguousCourses
import org.json.JSONArray

internal object ScheduleBlocks {
    fun parse(items: JSONArray): List<CourseBlock> {
        val courses = buildList<CourseBlock> {
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val name = item.optString("course").ifBlank { continue }
                val day = item.optString("week_day").toIntOrNull() ?: item.optInt("week_day", -1)
                if (day !in 1..7) continue
                val weeksArr = item.optJSONArray("weeks_arr") ?: JSONArray()
                val weeks = buildList {
                    for (w in 0 until weeksArr.length()) add(weeksArr.optInt(w))
                }.filter { it > 0 }.distinct().sorted()
                if (weeks.isEmpty()) continue
                val (start, end) = parseSection(item.optString("section").ifBlank { "1" })
                add(
                    CourseBlock(
                        name = name,
                        place = item.optString("place"),
                        teacher = item.optString("teacher"),
                        campus = item.optString("campus"),
                        dayOfWeek = day,
                        startPeriod = start,
                        endPeriod = end,
                        weeks = weeks,
                        weeksText = item.optString("weeks_text"),
                        className = item.optString("class_name"),
                        isOneOff = item.optBoolean("is_one_off", false),
                    )
                )
            }
        }.let { blocks ->
            // 同课程同时段条目合并周次
            val merged = LinkedHashMap<CourseBlock, CourseBlock>()
            for (b in blocks) {
                val key = b.copy(weeks = emptyList(), weeksText = "")
                val prev = merged[key]
                merged[key] = if (prev == null) b else prev.copy(
                    weeks = (prev.weeks + b.weeks).distinct().sorted(),
                )
            }
            merged.values.sortedWith(compareBy({ it.dayOfWeek }, { it.startPeriod }))
        }

        return courses.mergeContiguousCourses()
    }

    private fun parseSection(section: String): Pair<Int, Int> {
        val first = section.split(",", "，").firstOrNull { it.isNotBlank() } ?: "1"
        val nums = Regex("""\d+""").findAll(first).toList()
        return when {
            nums.isEmpty() -> 1 to 1
            nums.size == 1 -> {
                val v = nums[0].value.toIntOrNull() ?: 1
                v to v
            }
            else -> {
                val a = nums[0].value.toIntOrNull() ?: 1
                val b = nums[1].value.toIntOrNull() ?: a
                minOf(a, b) to maxOf(a, b)
            }
        }
    }
}
