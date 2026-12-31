package com.schedule.rachelding.data

import com.schedule.rachelding.data.model.CachedSchedule
import org.json.JSONArray
import org.json.JSONObject

/**
 * 将本地课表还原为 [WzzyCourses.diff] 使用的字段格式。
 */
fun CachedSchedule.toJsonForDiff(): String {
    val arr = JSONArray()
    courses.forEach { c ->
        arr.put(
            JSONObject()
                .put("course", c.name)
                .put("place", c.place)
                .put("teacher", c.teacher)
                .put("campus", c.campus)
                .put("week_day", c.dayOfWeek)
                .put("section", if (c.startPeriod == c.endPeriod) {
                    "${c.startPeriod}"
                } else {
                    "${c.startPeriod}-${c.endPeriod}"
                })
                .put("weeks_arr", JSONArray(c.weeks))
                .put("weeks_text", c.weeksText)
                .put("class_name", c.className)
        )
    }
    return JSONObject()
        .put("courses", arr)
        .put("username", student.name)
        .put("term", "$xnm-$term")
        .toString()
}
