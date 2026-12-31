package com.schedule.rachelding.data

import org.json.JSONArray
import org.json.JSONObject

/** URP 原始课表转换成现有缓存层的课程字段。梧州及旧版桥接结果直接沿用。 */
internal object UrpCourseParser {
    private val number = Regex("""\p{Nd}+""")
    private val rangeMarker = Regex("[-~至]")

    fun coursesFromEnvelope(root: JSONObject): JSONArray {
        val data = root.optJSONObject("urp_schedule")
            ?: return root.optJSONArray("courses") ?: JSONArray()
        val result = JSONArray()
        for (course in groups(data)) {
            val name = course.text("courseName", "coureName", "course_name").trim()
            if (name.isEmpty()) continue
            val teacher = course.text("attendClassTeacher", "courseTeacher").replace('*', ' ').trim()
            val fallback = course.text("skzcs").trim()
            for (slot in course.objects("timeAndPlaceList")) {
                val day = slot.integer("classDay", "weekDay", "dayOfWeek") ?: continue
                if (day !in 1..7) continue
                val start = slot.integer("classSessions", "startUnit", "startSection") ?: 1
                val span = slot.integer("continuingSession", "continuingSessions", "step") ?: 1
                val end = start.toLong() + span.coerceAtLeast(1) - 1
                val bitmap = slot.text("classWeek")
                var weeks = bitmap.indices.filter { bitmap[it] == '1' }.map { it + 1 }
                var description = slot.text("weekDescription").trim()
                if (weeks.isEmpty()) {
                    description = clean(description.ifEmpty { fallback })
                    weeks = expand(description).ifEmpty { expand(clean(fallback)) }
                }
                if (weeks.isEmpty()) continue
                val room = slot.text("teachingBuildingName").trim() + slot.text("classroomName").trim()
                result.put(JSONObject().apply {
                    put("course", name)
                    put("place", room)
                    put("teacher", slot.text("courseTeacher").ifEmpty { teacher }.trim())
                    put("campus", slot.text("campusName").trim())
                    put("week_day", day)
                    put("section", "$start-$end")
                    put("weeks_text", description.ifEmpty { describe(weeks) })
                    put("weeks_arr", JSONArray(weeks))
                })
            }
        }
        return result
    }

    private fun JSONObject.objects(key: String): List<JSONObject> {
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    private fun groups(data: JSONObject): List<JSONObject> {
        val primary = data.objects("xkxx").flatMap { group ->
            group.keys().asSequence().mapNotNull { group.optJSONObject(it) }.toList()
        }
        return primary.ifEmpty { data.objects("dateList").flatMap { it.objects("selectCourseList") } }
    }

    private fun JSONObject.pick(keys: Array<out String>): Any? {
        for (key in keys) {
            val value = opt(key) ?: continue
            if (value === JSONObject.NULL || value == "" || (value is JSONArray && value.length() == 0)) continue
            return value
        }
        return null
    }

    private fun JSONObject.text(vararg keys: String) = pick(keys)?.toString().orEmpty()

    private fun JSONObject.integer(vararg keys: String): Int? = when (val v = pick(keys)) {
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull()
        else -> null
    }

    private fun clean(text: String) = text.replace('，', ',').replace('；', ';').replace(" ", "")

    private fun expand(text: String): List<Int> {
        val odd = '单' in text
        val even = '双' in text
        val result = sortedSetOf<Int>()
        for (chunk in text.split(',', ';')) {
            val values = number.findAll(chunk).toList().map { it.value.toIntOrNull() ?: return emptyList() }
            val weeks: Iterable<Int> = if (values.size >= 2 && rangeMarker.containsMatchIn(chunk)) {
                val lo = minOf(values[0], values[1])
                val hi = maxOf(values[0], values[1])
                // 避免把误传的日期或异常范围展开成巨型列表。
                if (hi - lo >= 520) return emptyList()
                lo..hi
            } else values
            for (w in weeks) {
                if (odd && w % 2 == 0 || even && w % 2 == 1) continue
                result.add(w)
            }
        }
        return result.toList()
    }

    // 只在位图有值且未提供周次文案时调用，输入已按周号升序排列。
    private fun describe(weeks: List<Int>): String {
        val parts = mutableListOf<String>()
        var first = weeks.first()
        for ((i, w) in weeks.withIndex()) {
            if (weeks.getOrNull(i + 1) == w + 1) continue
            parts.add(if (w == first) "$w" else "$first-$w")
            first = weeks.getOrNull(i + 1) ?: break
        }
        val suffix = when {
            weeks.size <= 3 -> ""
            weeks.all { it % 2 == 1 } -> "(单)"
            weeks.all { it % 2 == 0 } -> "(双)"
            else -> ""
        }
        return parts.joinToString(",") + "周" + suffix
    }
}
