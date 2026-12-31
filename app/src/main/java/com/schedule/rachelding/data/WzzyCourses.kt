package com.schedule.rachelding.data

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

internal object WzzyCourses {
    private val times = listOf("08:00-08:40","08:50-09:30","09:50-10:30","10:40-11:20","11:30-12:10",
        "14:30-15:10","15:20-16:00","16:10-16:50","17:00-17:40","18:45-19:25","19:35-20:15","20:25-21:05","21:15-21:55")
    private val linePattern = Regex("""^(.+?)\s+([^\s(]+)\s*\(([^)]*?)\s+([^)]*)\)\s*$""")
    private fun weeks(expr: String): List<Int> {
        val out = sortedSetOf<Int>()
        for (part in expr.split(Regex("""[,，\s]+"""))) {
            val lo = part.substringBefore('-').toIntOrNull() ?: continue
            val hi = part.substringAfter('-').toIntOrNull() ?: continue
            if (lo in 1..520 && hi in lo..520) out.addAll(lo..hi)
        }
        return out.toList()
    }

    fun parse(html: String): JSONObject {
        val courses = JSONArray()
        val seen = mutableSetOf<List<Any>>()
        var term = ""
        for (row in Jsoup.parse(html).select("tr")) {
            val cells = row.children().filter { it.tagName()=="td" }
            if (cells.size == 1 && ("学期" in cells[0].text() || "学年" in cells[0].text())) term = cells[0].text()
            val col = cells.indexOfFirst { it.text().matches(Regex("""\d{1,2}""")) }
            if (col < 0) continue
            val period = cells[col].text().toInt()
            val hours = times.getOrNull(period-1).orEmpty()
            for (day in 1..7) {
                val cell = cells.getOrNull(col+day) ?: continue
                val text = cell.wholeText().replace('\u00a0',' ').replace("\u2002","")
                for (line in text.lines()) {
                    val clean = line.trim().replace(Regex("""[ \t]+""")," ")
                    if (clean.isEmpty() || !seen.add(listOf(period,day,clean))) continue
                    val g = linePattern.matchEntire(clean)?.groupValues
                    val expr = g?.get(3)?.trim().orEmpty()
                    val ws = weeks(expr)
                    courses.put(jsonOf("course" to (g?.get(1)?.trim() ?: clean),
                        "place" to g?.get(4)?.trim().orEmpty(),"teacher" to g?.get(2).orEmpty(),
                        "week_day" to day,"section" to period.toString(),"campus" to "本部校区",
                        "weeks_arr" to JSONArray(ws),"weeks_text" to if (expr.isBlank()) "" else expr+"周",
                        "class_name" to "", "is_one_off" to (ws.size==1 && '-' !in expr && ',' !in expr),
                        "start_time" to hours.substringBefore('-'),"end_time" to hours.substringAfter('-')))
                }
            }
        }
        val sections = times.mapIndexed { i,h ->
            jsonOf("period" to i+1,"start" to h.substringBefore('-'),"end" to h.substringAfter('-'))
        }
        return jsonOf("term" to term,"courses" to courses,
            "sections" to JSONArray(sections),"backend" to "wzzy","fetchedAt" to System.currentTimeMillis()/1000)
    }

    private data class Slot(val day: Int, val period: Int, val place: String, val weeks: List<Int>) {
        override fun toString() = "周"+"一二三四五六日"[day-1]+" 第"+period+"节 "+place.ifEmpty { "未填" }
    }

    private fun group(snapshot: String): Map<Pair<String,String>,Set<Slot>> {
        val groups = linkedMapOf<Pair<String,String>, MutableSet<Slot>>()
        for (c in JSONObject(snapshot).optJSONArray("courses")?.objects().orEmpty()) {
            val day = c.optInt("week_day")
            val range = c.field("section")
            val start = range.substringBefore('-').toIntOrNull() ?: continue
            val end = range.substringAfter('-').toIntOrNull() ?: continue
            if (day !in 1..7 || start !in 1..99 || end !in start..99) continue
            val ws = c.optJSONArray("weeks_arr") ?: continue
            val weeks = (0 until ws.length()).map { ws.optInt(it) }.distinct().sorted()
            if (weeks.isEmpty()) continue
            val group = groups.getOrPut(c.field("course") to c.field("teacher")) { linkedSetOf() }
            for (p in start..end) group.add(Slot(day,p,c.field("place"),weeks))
        }
        return groups
    }

    fun diff(oldJson: String, newJson: String): JSONArray {
        val result = JSONArray()
        if (oldJson.isBlank()) return result
        val old = group(oldJson)
        val fresh = group(newJson)
        val order = compareBy<Slot>({ it.day }, { it.period }, { it.place })
        for (key in old.keys + fresh.keys) {
            val before = old[key].orEmpty()
            val after = fresh[key].orEmpty()
            val gone = (before-after).sortedWith(order)
            val added = (after-before).sortedWith(order)
            for (i in 0 until maxOf(gone.size,added.size)) {
                val a = gone.getOrNull(i)
                val b = added.getOrNull(i)
                val (type,detail) = when {
                    a == null -> "added" to "新增 $b"
                    b == null -> "removed" to "取消了 $a"
                    else -> "changed" to "由 $a 调到 $b"
                }
                result.put(jsonOf("course" to key.first,"type" to type,"detail" to detail,
                    "detectedAt" to System.currentTimeMillis()))
            }
        }
        return result
    }

    fun notices(html: String): JSONArray {
        val out = JSONArray()
        val labels = setOf("周次","节次","地点","教师","授课方式","调课项目","调课前","调课后",
            "上课班级构成：","调课原因：","备注：","上课班号：")
        val prefix = Regex("""^\[[^]]*]""")
        val date = Regex("""\d{4}-\d{2}-\d{2}""")
        for (part in html.split("梧州职业学院调课通知").drop(1)) {
            val cells = Jsoup.parse("<table><tr>"+part+"</tr></table>").select("td,th")
                .filter { it.select("table").isEmpty() }.map { it.text().trim() }
            fun after(label: String, offset: Int = 1): String {
                val i = cells.indexOf(label)
                return if (i<0) "" else cells.getOrNull(i+offset)?.takeUnless { it in labels }.orEmpty()
            }
            val name = after("课程：").replace(prefix,"")
            if (name.isBlank()) continue
            val stamp = cells.firstOrNull { date.containsMatchIn(it) }.orEmpty()
            val kind = cells.take(12).firstOrNull { it in listOf("补课","调课","停课","调停","代课") } ?: "调课"
            out.put(jsonOf("kind" to kind,"course" to name,"classNo" to after("上课班号："),
                "weekBefore" to after("周次"),"weekAfter" to after("周次",2),
                "periodBefore" to after("节次"),"periodAfter" to after("节次",2),
                "roomBefore" to after("地点"),"roomAfter" to after("地点",2),
                "teacher" to after("教师").replace(prefix,""),"classes" to after("上课班级构成："),
                "reason" to after("调课原因：").substringBefore("备注").trim('：',':'),
                "noticeAt" to listOfNotNull(date.find(stamp)?.value, Regex("""\d\d:\d\d""").find(stamp)?.value).joinToString(" ")))
        }
        return out
    }
}
