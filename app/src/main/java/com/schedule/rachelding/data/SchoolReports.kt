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
        "course" to "课程名称|课程名|考试科目|考试科目名称|考试课程|考试课程名称|课程|科目|courseName|examCourse|examCourseName|kcmc",
        "time_text" to "考试时间|考试日期时间|考试时间段|时间|考试日期|日期|examTime|examDate|kssj",
        "place" to "考场|考场名称|考场地点|考试地点|考试教室|教室名称|地点|教室|examPlace|examRoom|ksdd",
        "seat" to "座位|座位号|座号|seatNo|seat|zwh",
        "name" to "考试名称|考试批次|场次|批次|类型|考核方式|examName",
        "teacher" to "教师|任课教师|监考|监考教师|teacherName"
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
        // 页面上有考试时间轴卡片（有日期 + 考试时间）就不是空页：不能拿一句模板「暂无…」当成没考试
        if (exam && examTimeline(doc).length() > 0) return false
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

    /** 从 JSON 对象里按键名（忽略大小写/下划线/连字符）模糊找字段；仅考试 JSON 用 */
    private fun JSONObject.fuzzy(aliases: String): String {
        val names = aliases.split('|').map { it.lowercase().replace("_", "").replace("-", "") }
        val hit = keys().asSequence().firstOrNull { raw ->
            val k = raw.lowercase().replace("_", "").replace("-", "")
            k.isNotEmpty() && names.any { alias -> alias.isNotEmpty() && (k == alias || k.contains(alias) || alias.contains(k)) }
        } ?: return ""
        return optString(hit).trim()
    }

    /**
     * 取出 JSON 主体；不是 JSON 就返回 null。
     *
     * 只认两种：整段就是 `{...}` / `[...]`，或严格的 `callback({...})` 包裹。
     * 不能「从第一个 { 或 [ 截到最后一个 } 或 ]」——HTML 里的 IE 条件注释
     * `<!--[if lte IE 9]>` 就含 `[`，那样会把整页 HTML 误判成 JSON，
     * 解析失败又提前 return 空数组，时间轴/表格解析根本没机会跑（考试页 R05 的根因）。
     */
    private fun jsonBody(text: String): String? {
        val t = text.trimStart()
        if (t.startsWith("{") || t.startsWith("[")) return t
        val m = Regex("""^\s*[A-Za-z_$][\w$.]*\s*\(\s*([\[{][\s\S]*[\]}])\s*\)\s*;?\s*$""").find(text)
        return m?.groupValues?.get(1)
    }

    /**
     * URP 考试安排「时间轴」卡片解析。
     *
     * 真实页面（jwxs/URP）的考试页不是表格，是 #timeline-1 下的若干卡片：
     *   <div class="widget-box widget-color-blue"> … <h5 class="widget-title smaller">…</h5>
     *   … （课程号）课程名 … 考试时间：2026-12-26 14:00-15:00 … 考试地点：xxx … 座位号：12 … </div>
     * 所以按文本标签切分字段，标题取第一枚标签前的课程名（去掉（课程号）前缀）。
     * 没有任何卡片时返回空数组，仍走原有的表格/JSON 解析。
     */
    private fun examTimeline(doc: Document): JSONArray {
        val out = JSONArray()
        val labelRe = Regex("""(考试名称|考试类型|考试时间|考试日期|考试地点|地点|考场|座位号?|准考证号?|姓名|学号|考试提示信息|考试提示|备注)\s*[:：]""")
        val dateRe = Regex("""(20\d{2})\s*[-./年]\s*(\d{1,2})\s*[-./月]\s*(\d{1,2})""")
        val rangeRe = Regex("""(\d{1,2})\s*[:：]\s*(\d{2})\s*(?:[-~～—–－至]+)\s*(\d{1,2})\s*[:：]\s*(\d{2})""")
        val coursePrefix = Regex("""^[（(]\s*[\w.\-]+\s*[)）]\s*""")
        val ws = Regex("""\s+""")

        fun norm(v: String): String = v.replace('\u00A0', ' ').replace('\u3000', ' ').replace(ws, " ").trim()

        fun parseOne(raw: String, heading: String): JSONObject? {
            val t = norm(raw)
            val ms = labelRe.findAll(t).toList()
            if (ms.size < 2) return null
            val fields = mutableMapOf<String, String>()
            ms.forEachIndexed { i, m ->
                val key = m.groupValues[1].trimEnd(':', '：')
                val a = m.range.last + 1
                val b = ms.getOrNull(i + 1)?.range?.first ?: t.length
                if (b > a) fields.putIfAbsent(key, t.substring(a, b).trim())
            }
            val timeAll = listOf(fields["考试日期"].orEmpty(), fields["考试时间"].orEmpty())
                .filter { it.isNotBlank() }.joinToString(" ").ifBlank { t }
            val date = dateRe.find(timeAll)?.value ?: return null
            val range = rangeRe.find(timeAll) ?: return null
            val sHour = range.groupValues[1].toIntOrNull() ?: return null
            val sMin = range.groupValues[2].toIntOrNull() ?: return null
            val eHour = range.groupValues[3].toIntOrNull() ?: return null
            val eMin = range.groupValues[4].toIntOrNull() ?: return null
            if (sHour > 23 || eHour > 23 || sMin > 59 || eMin > 59) return null
            if (eHour * 60 + eMin <= sHour * 60 + sMin) return null
            val prefix = t.substring(0, ms.first().range.first).trim()
            val title = prefix.ifBlank { norm(heading) }.ifBlank { fields["考试名称"].orEmpty() }
            val course = title.replace(coursePrefix, "").trim().ifBlank { title }
            if (course.isBlank() || course in listOf("考试安排", "暂无", "暂无考试安排")) return null
            val timeText = "%s %02d:%02d-%02d:%02d".format(date, sHour, sMin, eHour, eMin)
            val place = listOf("考试地点", "地点", "考场").mapNotNull { fields[it] }.firstOrNull { it.isNotBlank() }.orEmpty()
            val seat = listOf("座位号", "座位").mapNotNull { fields[it] }.firstOrNull { it.isNotBlank() }.orEmpty()
            val name = listOf("考试名称", "考试类型").mapNotNull { fields[it] }.firstOrNull { it.isNotBlank() }.orEmpty()
            return JSONObject().apply {
                put("course", course)
                put("time_text", timeText)
                put("place", place)
                put("seat", seat)
                put("name", name)
                put("teacher", "")
                put("start_at", startAt(timeText))
            }
        }

        val blocks = doc.select(".timeline-item, .widget-box, .timeline-panel, .panel")
            .filter { "考试时间" in it.text() }
        // 只取最内层卡片（避免嵌套命中同一场考试）
        val leaves = blocks.filter { el -> blocks.none { other -> other !== el && other.parents().any { it === el } } }
        for (el in leaves) {
            val heading = el.selectFirst(".widget-title, .panel-title, .timeline-title, h4, h5")?.text().orEmpty()
            parseOne(el.text(), heading)?.let { out.put(it) }
        }
        if (out.length() > 0) return out
        // 没有上述容器类名时：按「考试时间：」切段兜底（每段到下一个标签块）
        val full = norm(doc.selectFirst(".page-content")?.text() ?: doc.body()?.text().orEmpty())
        if ("考试时间" in full) {
            val hs = labelRe.findAll(full).toList()
            val starts = hs.filter { it.groupValues[1] == "考试时间" }.map { it.range.first }
            for (i in starts.indices) {
                val from = if (i == 0) 0 else starts[i]
                val to = starts.getOrNull(i + 1) ?: full.length
                val chunk = if (i == 0) full.substring(0, to) else full.substring(maxOf(0, starts[i] - 40), to)
                parseOne(chunk, "")?.let { out.put(it) }
            }
        }
        return out
    }

    fun urp(text: String, exam: Boolean): JSONArray {
        val keys = if (exam) examKeys else scoreKeys
        val result = JSONArray()
        fun add(row: JSONObject, term: String = "") {
            val item = JSONObject()
            keys.forEach { (key, aliases) ->
                // 表格式解析出来的行用的是内部 key（time_text/place…）；JSON 字段名各部署不同
                // （examRoom / examCourseName / ksdd…），先认内部 key，再模糊找别名
                val v = if (exam) {
                    row.field(key).ifBlank { row.fuzzy(aliases) }
                } else row.field(key, *aliases.split('|').toTypedArray())
                item.put(key, v)
            }
            val course = item.field("course")
            if (course.isBlank() || course in listOf("课程","课程名称","合计","总计") ||
                course.startsWith("暂无") || course.startsWith("没有")) return
            if (exam) {
                val parts = listOf(
                    row.field("exam_day").ifBlank { row.fuzzy("exam_day|考试日期|examDate") },
                    item.field("time_text"),
                    row.field("exam_end").ifBlank { row.fuzzy("exam_end|结束时间|examEndTime") },
                ).filter { it.isNotBlank() }.distinct()
                val time = if (parts.isNotEmpty()) parts.joinToString(" ") else item.field("time_text")
                item.put("time_text", time).put("start_at", startAt(time))
            }
            else {
                if (term.isNotBlank()) item.put("term",term)
                item.put("score",item.field("score").removeSuffix(".0"))
                row.optJSONObject("id")?.field("courseNumber")?.takeIf { it.isNotBlank() }?.let { item.put("code",it) }
            }
            result.put(item)
        }
        val body = jsonBody(text)
        val root: Any? = body?.let { runCatching { JSONTokener(it).nextValue() }.getOrNull() }
        if (root != null) {
            if (root is JSONObject && (!root.optBoolean("success", true) || root.field("error").isNotBlank() ||
                pageError.containsMatchIn(root.field("message", "msg")))) throw failure(text)
            // 通用递归：不依赖固定字段名；带「课程名」类字段的对象视为一行，否则继续往下挖
            fun visit(value: Any?, term: String, depth: Int) {
                if (depth > 7) return
                when (value) {
                    is JSONArray -> for (i in 0 until value.length()) visit(value.opt(i), term, depth + 1)
                    is JSONObject -> {
                        val t = term.ifBlank { value.field("zxjxjhh", "xnm", "term") }
                        val courseish = if (exam) value.fuzzy(examKeys.getValue("course"))
                            else value.field("courseName", "coureName", "kcmc", "course_name", "kcmcName")
                        if (courseish.isNotBlank()) add(value, t)
                        else for (k in value.keys()) visit(value.opt(k), t, depth + 1)
                    }
                    else -> {}
                }
            }
            visit(root, "", 0)
            if (result.length() > 0) return result
        }
        val doc = document(text)
        if (doc.blocked()) throw failure(text)
        // URP 的考试安排页不是表格：是 #timeline-1 里一张张卡片（div.widget-box / .timeline-item / .panel），
        // 文字形如「(课程号)课程名 考试时间：… 考试地点：… 座位号：…」。先按卡片解析。
        if (exam) {
            val timeline = examTimeline(doc)
            if (timeline.length() > 0) return timeline
        }
        for (element in doc.select("table")) {
            if (element.select("table").size > 1) continue
            val grid = element.grid()
            var columns = emptyMap<String,Int>()
            // 兼容两行表头：按行扫描，遇到真正的列名行就认
            for (row in grid) {
                val header = mutableMapOf<String,Int>()
                keys.forEach { (key, pattern) ->
                    val aliases = pattern.split('|').map { it.replace(" ", "") }
                    val idx = row.indexOfFirst { cell ->
                        val c = cell.replace(" ", "")
                        if (c in aliases) true
                        else if (exam) aliases.any { a -> a.length >= 2 && c.isNotEmpty() && (c.contains(a) || a.contains(c)) }
                        else false
                    }
                    if (idx >= 0) header[key] = idx
                }
                if (exam && "course" in header) {
                    row.forEachIndexed { i, cell ->
                        val c = cell.replace(" ", "")
                        when {
                            c == "考试日期" || c == "日期" -> header["exam_day"] = i
                            c == "考试时间" || c == "时间" || c == "考试时段" || c == "开始时间" || c == "开考时间" -> header["time_text"] = i
                            c == "结束时间" -> header["exam_end"] = i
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
