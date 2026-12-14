package com.schedule.rachelding.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.Year

internal class ReportFormatException(reason: String) : IllegalStateException("无法识别教务报表：$reason")

internal object SchoolReports {
    private val scoreKeys = linkedMapOf(
        "course" to "课程名称|课程|科目|courseName|kcm|kcmc|name",
        "score" to "总成绩|最终成绩|总评成绩|成绩|cj|zscj|courseScore|grade",
        "credit" to "学分|xf", "gpa" to "绩点|学分绩点|GPA|gradePointScore|jd",
        "teacher" to "教师|任课教师|attendClassTeacher|jsmc", "code" to "课程号|课程代码|课程编号|courseNumber|kch",
        "nature" to "课程性质|性质|课程类别|类别|courseAttributeName|kcxz",
        "term" to "学期|开课学期|zxjxjhh|xq"
    )
    private val examKeys = linkedMapOf(
        "course" to "课程名称|考试科目|考试课程|考试课程名称|课程|科目|courseName|kcmc",
        "time_text" to "考试时间|时间|考试日期|日期|examTime|kssj",
        "place" to "考场|考场名称|考试地点|考试教室|地点|教室|examPlace|ksdd",
        "seat" to "座位|座位号|座号|seatNo|zwh",
        "name" to "考试名称|场次|批次|考试批次|类型|examName",
        "teacher" to "教师|任课教师|监考|teacherName"
    )
    private val date = Regex("""(?:(\d{4})[-/.年])?(\d{1,2})[-/.月](\d{1,2})日?(?:\s*(\d{1,2})[:：](\d{2}))?""")
    private fun startAt(value: String): Long = runCatching {
        val g = date.find(value)?.groupValues ?: return 0L
        LocalDateTime.of(g[1].toIntOrNull() ?: Year.now(ZoneId.of("Asia/Shanghai")).value, g[2].toInt(), g[3].toInt(),
            g[4].toIntOrNull() ?: 0, g[5].toIntOrNull() ?: 0).atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()
    }.getOrDefault(0L)

    private val hiddenStyle = Regex("""(?:^|;)\s*(?:display\s*:\s*none|visibility\s*:\s*hidden)\b""", RegexOption.IGNORE_CASE)
    private val pageError = Regex("失败|错误|异常|无权|没有权限|权限不足|维护中|请登录|请重新登录|登录超时|会话失效|访问受限")
    private fun String.compact() = filterNot { it.isWhitespace() || it.category == CharCategory.FORMAT }

    /** 只处理报表内容，不让菜单、关闭按钮和隐藏的错误提示参与判断。 */
    private fun document(html: String): Document = Jsoup.parse(html).apply {
        select("script,style,template,noscript,[hidden],[aria-hidden=true],.hidden,.d-none,.sr-only," +
            "nav,.navbar,.sidebar,[role=navigation],.modal:not(.show):not(.in),.alert button,.close,[data-dismiss=alert]").remove()
        select("[style]").filter { hiddenStyle.containsMatchIn(it.attr("style")) }.forEach { it.remove() }
    }

    private fun Document.blocked() = pageError.containsMatchIn(body().text().compact()) ||
        selectFirst("input[type=password],.alert-danger,.alert-error") != null

    /** 只提供固定原因，不把可能带个人信息的响应、URL 或异常原文交给界面。 */
    fun failure(html: String): ReportFormatException {
        val doc = document(html)
        val reason = when {
            html.isBlank() -> "返回内容为空（R01）"
            '\uFFFD' in html -> "网页编码异常（R02）"
            html.trimStart().first() in "[{" -> "数据字段不匹配（R03）"
            doc.blocked() -> "教务返回错误或访问受限（R04）"
            doc.selectFirst("table") != null -> "表头或数据行不匹配（R05）"
            doc.selectFirst(".alert,[role=alert]") != null -> "教务提示未识别（R06）"
            doc.selectFirst("frame,iframe") != null -> "仅收到报表框架（R07）"
            doc.body().text().isBlank() -> "页面没有可读内容（R08）"
            else -> "未找到报表或空记录提示（R09）"
        }
        return ReportFormatException(reason)
    }

    private fun Element.grid() = select("tr").mapNotNull { row ->
        row.children().filter { it.tagName() == "th" || it.tagName() == "td" }
            .map { it.text().trim() }.takeIf { it.isNotEmpty() }
    }

    /** 只有明确的空结果才能覆盖缓存，脚本中的占位文案和错误页不算。 */
    fun confirmedEmpty(text: String, exam: Boolean): Boolean {
        if (text.trimStart().firstOrNull() in listOf('{', '[')) {
            return when (val root = JSONTokener(text).nextValue()) {
                is JSONArray -> root.length() == 0
                is JSONObject -> {
                    val keys = if (exam) listOf("rows", "items") else listOf("lnList", "cjList", "rows", "items")
                    val rows = keys.firstNotNullOfOrNull { root.optJSONArray(it) }
                    val empty = rows != null && (rows.length() == 0 || (!exam && root.has("lnList") &&
                        (0 until rows.length()).all { rows.optJSONObject(it)?.optJSONArray("cjList")?.length() == 0 }))
                    empty && root.optBoolean("success", true) && root.field("error").isEmpty() &&
                        !pageError.containsMatchIn(root.field("message", "msg")) &&
                        root.field("code", "status") in listOf("", "0", "200", "success")
                }
                else -> false
            }
        }
        return emptyPage(document(text), exam)
    }

    private fun emptyPage(doc: Document, exam: Boolean): Boolean {
        if (doc.blocked()) return false
        val kind = if (exam) "考试(?:安排|信息|记录)?" else "(?:课程|考试)?成绩(?:信息|记录|数据)?"
        val specific = if (exam) "还没有[和与][你您]相关的考试信息" else "这段时间没有成绩"
        val marker = Regex("(?:(?:温馨)?提示[:：])?(?:$specific|(?:本学期|本学年|这段时间)?(?:暂无|没有|无|未)" +
            "(?:能)?(?:检索到|查询到|查到|找到)?(?:任何|相关|可显示的|符合条件的)?(?:数据|记录|$kind))[！!。.]*")
        val body = doc.body()
        if (body.allElements.any { el ->
            val msg = el.text().compact().trim('×', '✕')
            marker.matches(msg) && (msg.contains(if (exam) "考试" else "成绩") ||
                el == body || el.tagName() == "td" || el.closest(".alert,[role=alert]") != null)
        }) return true
        return exam && doc.select("table").any { table ->
            val header = table.select("tr").singleOrNull() ?: return@any false
            val cells = header.children().map { it.text().compact() }
            cells.any { it in examKeys.getValue("course").split('|') } &&
                cells.any { it in examKeys.getValue("time_text").split('|') }
        }
    }

    // 名称、总评优先，不能按出现顺序误取课程代码、平时成绩或成绩性质。
    fun courseIndex(header: List<String>): Int = header.column("课程名称", "课程名", "科目", "课名", "课程", "考试名称")
    fun scoreIndex(header: List<String>): Int = header.column("总评", "最终成绩", "总成绩", "综合成绩", "成绩", "分数", "得分", "总分")

    private fun List<String>.column(vararg labels: String): Int {
        val names = map { it.compact() }
        for (label in labels) {
            val index = names.indexOfFirst { it == label || (label != "课程" && it.contains(label) &&
                !it.endsWith("性质") && !it.endsWith("类型") && !it.endsWith("标志")) }
            if (index >= 0) return index
        }
        return -1
    }

    /** 青果可返回 tr 片段、嵌套表格，或带跨行课程名与分组成绩的两层表头。 */
    fun wzzy(response: String, exam: Boolean): JSONObject {
        val html = WzzyReportNotice.writtenReport(response) ?: response
        val doc = document(if (html.contains("<tr", true) && !html.contains("<table", true)) "<table>$html</table>" else html)
        if (doc.blocked()) throw failure(html)
        WzzyReportNotice.checkSection(doc, exam)
        val headerRows = mutableListOf<Element>()
        val rows = doc.select("tr").filter { it.selectFirst("table") == null }
        var header = emptyList<String>()
        val body = JSONArray()
        var skip = -1
        var incomplete = false
        for ((i, tr) in rows.withIndex()) {
            if (i == skip) continue
            val cells = tr.children().filter { it.tagName() == "th" || it.tagName() == "td" }
            val values = cells.map { it.text().trim() }
            if (values.all(String::isBlank)) continue
            val labels = values.map { it.compact() }
            val course = courseIndex(labels)
            if (course >= 0 && cells.size >= 2) {
                var columns = labels
                if (cells.any { it.attr("rowspan") == "2" }) {
                    val sub = rows.getOrNull(i + 1)?.children()?.map { it.text().compact() }.orEmpty()
                    var j = 0
                    val expanded = cells.flatMapIndexed { n, cell ->
                        if (cell.attr("rowspan") == "2") listOf(labels[n])
                        else List((cell.attr("colspan").toIntOrNull() ?: 1).coerceIn(1, 64)) {
                            sub.getOrNull(j++).orEmpty().ifEmpty { labels[n] }
                        }
                    }
                    if (j > 0 && j == sub.size) {
                        columns = expanded
                        skip = i + 1
                    }
                }
                if (if (exam) columns.column("时间","考场","地点","日期","座位","时段") >= 0
                    else scoreIndex(columns) >= 0 || columns.column("绩点") >= 0) {
                    if (header.isNotEmpty() && header != columns) throw failure(html)
                    header = columns
                    headerRows.add(tr)
                    if (skip == i + 1) headerRows.add(rows[skip])
                    continue
                }
            }
            if (header.isEmpty()) continue
            val name = values.getOrNull(courseIndex(header)).orEmpty()
            if (values.size == 1 || name in listOf("合计","小计","总计")) {
                continue
            }
            if (name.isBlank() || values.size < header.size) {
                incomplete = true
                continue
            }
            body.put(JSONArray(values))
        }
        if (incomplete) throw failure(html)
        if (body.length() == 0) {
            // 表头本身不能证明结果为空。只移除已识别的表头，校验剩余整页而非任意单元格。
            headerRows.forEach { it.remove() }
            if (!WzzyReportNotice.empty(html, doc, exam)) throw failure(html)
        }
        return jsonOf("ok" to true, "headers" to JSONArray(header), "rows" to body)
    }

    fun urp(text: String, exam: Boolean): JSONArray {
        val keys = if (exam) examKeys else scoreKeys
        val result = JSONArray()
        fun add(row: JSONObject, term: String = "") {
            val item = JSONObject()
            keys.forEach { (key, aliases) ->
                val v = row.field(key, *aliases.split('|').toTypedArray())
                item.put(key, v)
            }
            val course = item.field("course")
            if (course.isBlank() || course in listOf("课程","课程名称","合计","总计") ||
                course.startsWith("暂无") || course.startsWith("没有")) return
            if (exam) {
                val time = listOf(row.field("exam_day", "考试日期", "examDate"), item.field("time_text"),
                    row.field("exam_end", "结束时间", "examEndTime"))
                    .filter { it.isNotBlank() }.distinct().joinToString(" ")
                item.put("time_text", time).put("start_at", startAt(time))
            }
            else {
                if (term.isNotBlank()) item.put("term",term)
                item.put("score",item.field("score").removeSuffix(".0"))
                row.optJSONObject("id")?.field("courseNumber")?.takeIf { it.isNotBlank() }?.let { item.put("code",it) }
            }
            result.put(item)
        }
        if (text.trimStart().firstOrNull() in listOf('{','[')) {
            fun visit(value: Any?, term: String = "", depth: Int = 0) {
                if (depth > 5) return
                when (value) {
                    is JSONArray -> value.objects().forEach { visit(it,term,depth+1) }
                    is JSONObject -> {
                        val field = listOf("lnList","cjList","rows","data","list","result","items","xkxx")
                            .firstOrNull { value.opt(it) is JSONArray || value.opt(it) is JSONObject }
                        if (field != null) visit(value.opt(field),value.field("zxjxjhh").ifEmpty {term}, depth+1)
                        else add(value, term)
                    }
                }
            }
            val root = JSONTokener(text).nextValue()
            if (root is JSONObject && (!root.optBoolean("success", true) || root.field("error").isNotBlank() ||
                pageError.containsMatchIn(root.field("message", "msg")))) throw failure(text)
            visit(root)
            return result
        }
        val doc = document(text)
        if (doc.blocked()) throw failure(text)
        for (element in doc.select("table")) {
            if (element.select("table").size > 1) continue
            val grid = element.grid()
            var columns = emptyMap<String,Int>()
            for (row in grid) {
                val header = mutableMapOf<String,Int>()
                keys.forEach { (key, pattern) ->
                    val idx = row.indexOfFirst { it.replace(" ","") in pattern.split('|') }
                    if (idx >= 0) header[key] = idx
                }
                if (exam && "course" in header) {
                    row.forEachIndexed { i, cell ->
                        when (cell.replace(" ", "")) {
                            "考试日期", "日期" -> header["exam_day"] = i
                            "考试时间", "时间", "考试时段", "开始时间", "开考时间" -> header["time_text"] = i
                            "结束时间" -> header["exam_end"] = i
                        }
                    }
                }
                if ("course" in header && header.size >= 2) {
                    columns = header
                } else if (columns.isNotEmpty() && row.size > 1) {
                    val obj = JSONObject()
                    columns.forEach { (key,i) -> obj.put(key,row.getOrNull(i).orEmpty()) }
                    add(obj)
                }
            }
        }
        return result
    }
}
