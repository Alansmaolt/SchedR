package com.schedule.rachelding.data.qiangzhi

import com.schedule.rachelding.data.model.CourseBlock

/**
 * 强智教务（jsxsd）课表解析。
 *
 * 结构依据（星课程表 starschedule-parser.js 的 qiangzhi 分支 + 实际页面）：
 *  - 新版：`<table class="qz-weeklyTable">`，表头含「节次」
 *  - 经典：`<table id="timetable">`，每格 `div.kbcontent`，多门课之间 `<hr>` 分隔
 *
 * 解析顺序刻意做得「宽进」：宁可多认几行，也不因为一处结构差异整张表丢掉。
 */
object QiangzhiParser {

    data class Outcome(
        val courses: List<CourseBlock>,
        val weeksFromTable: String = "",
        val warn: String = "",
    ) {
        val ok: Boolean get() = courses.isNotEmpty()
    }

    private val tableRe = Regex(
        """<table\b[^>]*(?:id\s*=\s*["'](?:timetable|kbtable)["']|class\s*=\s*["'][^"']*qz-weeklyTable[^"']*["'])[\s\S]*?</table>""",
        RegexOption.IGNORE_CASE,
    )
    private val rowRe = Regex("""<tr\b[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val cellRe = Regex("""<t[dh]\b([^>]*)>([\s\S]*?)</t[dh]>""", RegexOption.IGNORE_CASE)
    private val rowspanRe = Regex("""rowspan\s*=\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
    private val colspanRe = Regex("""colspan\s*=\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
    private val brRe = Regex("""<br\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val tagRe = Regex("""<[^>]+>""")
    private val hrSplit = Regex("""<hr\b[^>]*>""", RegexOption.IGNORE_CASE)

    /** 页面里只有「本周」小组件时，表格会缩水成单行，用这个判出来 */
    private val periodRe = Regex("""第?\s*(\d{1,2})\s*[-－—~～]\s*(\d{1,2})\s*节|第?\s*(\d{1,2})\s*节""")
    private val weekExprRe = Regex("""(\d{1,2})(?:\s*[-－—~～]\s*(\d{1,2}))?\s*周(?!次表)""")
    private val placeHint = listOf("楼", "室", "馆", "场", "中心", "阶", "机房", "实验", "操场", "体育馆", "教学楼", "A区", "B区")

    fun parse(html: String): Outcome {
        val table = tableRe.find(html)?.value
            ?: return Outcome(emptyList(), warn = "页面里没找到强智课表表格（id=timetable / qz-weeklyTable），确认已经进入「学期理论课表」页面")

        if (isHomeWidget(table)) {
            return Outcome(emptyList(), warn = "这是首页的「本周课表」小组件，只有本周课程。请在教务里点开「学期理论课表」再抓一次")
        }

        val rows = rowRe.findAll(table).map { it.groupValues[1] }.toList()
        if (rows.size < 3) return Outcome(emptyList(), warn = "课表表格只有 ${rows.size} 行，结构不像学期课表")

        // rowspan 占位：skip[row][col] 表示这格被上方/左方的合并单元格占用
        val grid = ArrayList<MutableList<Cell?>>()
        rows.forEachIndexed { r, rowHtml ->
            if (grid.size <= r) grid.add(MutableList(9) { null })
            var col = 0
            for (m in cellRe.findAll(rowHtml)) {
                while (col < 9 && grid[r][col] != null) col++
                if (col >= 9) break
                val attrs = m.groupValues[1]
                val inner = m.groupValues[2]
                val rs = rowspanRe.find(attrs)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                val cs = colspanRe.find(attrs)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                val cell = Cell(inner, rs, cs)
                for (dr in 0 until rs) {
                    val rr = r + dr
                    while (grid.size <= rr) grid.add(MutableList(9) { null })
                    for (dc in 0 until cs) {
                        val cc = col + dc
                        if (cc < 9) grid[rr][cc] = cell
                    }
                }
                cell.ownerRow = r
                cell.ownerCol = col
                col += cs
            }
        }

        val courses = ArrayList<CourseBlock>()
        val seen = HashSet<String>()

        // 数据行：第一列是节次文字，后面 7 列是周一到周日
        for (r in grid.indices) {
            val cells = grid[r]
            val head = cells.getOrNull(0)?.inner ?: continue
            if (head.contains("节次") || head.contains("星期")) continue
            val headText = plain(head)
            val periodRange = parsePeriod(headText) ?: continue
            val (periodStart, periodEnd) = periodRange

            for (day in 1..7) {
                val cell = cells.getOrNull(day) ?: continue
                if (cell.inner.isBlank()) continue
                // 合并单元格只处理一次（左上角）
                if (cell.ownerRow != r || cell.ownerCol != day) continue

                for (chunk in splitChunks(cell.inner)) {
                    val block = toBlock(chunk, day, periodStart, periodEnd) ?: continue
                    val key = "${block.name}|${block.dayOfWeek}|${block.startPeriod}|${block.endPeriod}|${block.weeksText}"
                    if (seen.add(key)) courses.add(block)
                }
            }
        }

        if (courses.isEmpty()) {
            return Outcome(emptyList(), warn = "表格认出来了，但没能从格子里抽出课程——可能 HTML 结构变了，把课表页另存成文件发我")
        }
        val weekHint = run {
            val m = Regex("""第\s*(\d{1,2})\s*周""").find(html)
            m?.groupValues?.get(1)?.let { "第 $it 周" } ?: ""
        }
        return Outcome(courses, weekHint)
    }

    /** 首页小组件：表头第一格是「节次」但只有一两行，或者整表只有当周 */
    private fun isHomeWidget(table: String): Boolean {
        val firstTh = Regex("""<th\b[^>]*>([\s\S]*?)</th>""", RegexOption.IGNORE_CASE)
            .find(table)?.groupValues?.get(1)?.let(::plain) ?: ""
        if (!firstTh.contains("节次")) return false
        val tdCount = Regex("<td\\b", RegexOption.IGNORE_CASE).findAll(table).count()
        return tdCount in 1..20
    }

    private class Cell(val inner: String, val rowspan: Int, val colspan: Int) {
        var ownerRow = -1
        var ownerCol = -1
    }

    /** 把 `<hr>` 分开的多门课拆开；没有 hr 就是一门 */
    private fun splitChunks(inner: String): List<String> =
        hrSplit.split(inner).map { it.trim() }.filter { it.isNotEmpty() }

    /** 单门课：按 `<br>` 拆行，逐行归位 */
    private fun toBlock(chunk: String, day: Int, start: Int, end: Int): CourseBlock? {
        val lines = brRe.split(chunk)
            .map { plain(it) }
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "&nbsp;" }
        if (lines.isEmpty()) return null

        var name = ""
        var teacher = ""
        var place = ""
        var weeksText = ""

        for ((i, line) in lines.withIndex()) {
            when {
                weeksText.isEmpty() && looksLikeWeeks(line) -> weeksText = line
                place.isEmpty() && placeHint.any { line.contains(it) } -> place = line
                i == 0 -> name = line
                teacher.isEmpty() && looksLikeTeacher(line) -> teacher = line
                else -> if (name.isEmpty()) name = line
            }
        }
        if (name.isEmpty()) name = lines.first()
        if (name.isEmpty()) return null

        val weeks = parseWeeks(weeksText)
        return CourseBlock(
            name = name.ifEmpty { "未命名课程" },
            place = place,
            teacher = teacher,
            campus = "",
            dayOfWeek = day,
            startPeriod = start,
            endPeriod = end,
            weeks = weeks.ifEmpty { (1..20).toList() },
            weeksText = weeksText.ifEmpty { "1-20周" },
        )
    }

    private fun looksLikeWeeks(s: String): Boolean =
        s.contains("周") && weekExprRe.containsMatchIn(s) && !s.contains("星期")

    private fun looksLikeTeacher(s: String): Boolean {
        if (s.length > 12) return false
        if (placeHint.any { s.contains(it) }) return false
        if (s.contains("周")) return false
        return !s.any { it.isDigit() }
    }

    /** "1-16周" / "1-8,10-16周" / "1-16周(单)" / "5,7,9周" */
    fun parseWeeks(text: String): List<Int> {
        if (text.isBlank()) return emptyList()
        val single = text.contains("单") && !text.contains("双")
        val dual = text.contains("双") && !text.contains("单")
        val out = LinkedHashSet<Int>()
        for (m in weekExprRe.findAll(text)) {
            val a = m.groupValues[1].toIntOrNull() ?: continue
            val b = m.groupValues[2].toIntOrNull() ?: a
            if (a <= 0 || b < a || b > 40) continue
            for (w in a..b) out.add(w)
        }
        if (out.isEmpty()) {
            Regex("""\d{1,2}""").findAll(text).forEach { it.value.toIntOrNull()?.takeIf { v -> v in 1..40 }?.let(out::add) }
        }
        return out.toList().filter { w -> !(single && w % 2 == 0) && !(dual && w % 2 == 1) }.sorted()
    }

    private fun parsePeriod(text: String): Pair<Int, Int>? {
        val m = periodRe.find(text.replace(" ", "")) ?: return null
        val a = m.groupValues[3].toIntOrNull()?.let { it to it }
            ?: run {
                val s = m.groupValues[1].toIntOrNull() ?: return null
                val e = m.groupValues[2].toIntOrNull() ?: s
                if (e < s) null else s to e
            }
        return a?.takeIf { it.first in 1..20 && it.second in it.first..20 }
    }

    private fun plain(html: String): String =
        tagRe.replace(brRe.replace(html, "\n"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("""\s+"""), " ")
            .trim()
}
