package com.schedule.rachelding.data.imports

import com.schedule.rachelding.data.model.CourseBlock

/**
 * 教务课表表格解析（多系统共用一套）。
 *
 * 依据星课程表 starschedule-parser.js 里各系统的 primary 选择器：
 *  · 强智 qiangzhi：`table#timetable`、`table.qz-weeklyTable`
 *  · 正方 zhengfang：`table#kblist_table`、`table#kbtable`、`table#kbgrid_table_0`
 *  · 青果 ntss：`table.fc-agenda-days`（另行处理）
 *
 * 这几个系统的格子结构高度相似：`<td>` 里一个或多个 `div.kbcontent`，
 * 用 `<br>` 分行、`<hr>` 分多门课。所以表格骨架解析共用，只有表头与
 * 节次写法不同。
 */
object ScheduleTableParser {

    data class Result(
        val courses: List<CourseBlock>,
        val system: ImportSystem,
        val warn: String = "",
    ) {
        val ok: Boolean get() = courses.isNotEmpty()
    }

    private val tableRes = listOf(
        ImportSystem.QIANGZHI to Regex(
            """<table\b[^>]*(?:id\s*=\s*["'](?:timetable|kbtable)["']|class\s*=\s*["'][^"']*qz-weeklyTable[^"']*["'])[\s\S]*?</table>""",
            RegexOption.IGNORE_CASE,
        ),
        ImportSystem.ZHENGFANG to Regex(
            """<table\b[^>]*(?:id\s*=\s*["'](?:kblist_table|kbtable|kbgrid_table_0)["']|class\s*=\s*["'][^"']*kblist_table[^"']*["'])[\s\S]*?</table>""",
            RegexOption.IGNORE_CASE,
        ),
    )

    private val rowRe = Regex("""<tr\b[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val cellRe = Regex("""<t[dh]\b([^>]*)>([\s\S]*?)</t[dh]>""", RegexOption.IGNORE_CASE)
    private val rowspanRe = Regex("""rowspan\s*=\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
    private val colspanRe = Regex("""colspan\s*=\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
    private val brRe = Regex("""<br\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val hrSplit = Regex("""<hr\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val tagRe = Regex("""<[^>]+>""")

    /** "第1节" / "1-2节" / "第一大节(01,02节)" / "1,2节" 都认 */
    private val periodRe = Regex(
        """第?\s*(\d{1,2})\s*[-－—~～,，]\s*(\d{1,2})\s*节|第?\s*(\d{1,2})\s*节|\(\s*(\d{1,2})\s*[,，]\s*(\d{1,2})\s*节\s*\)""",
        RegexOption.IGNORE_CASE,
    )
    private val weekExprRe = Regex("""(\d{1,2})(?:\s*[-－—~～]\s*(\d{1,2}))?\s*周""")
    private val placeHint = listOf(
        "楼", "室", "馆", "场", "中心", "阶", "机房", "实验", "操场", "体育馆", "教学楼", "校区",
    )

    fun parse(html: String, hint: ImportSystem = ImportSystem.OTHER): Result {
        for ((sys, re) in tableRes) {
            if (hint != ImportSystem.OTHER && sys != hint) continue
            val table = re.find(html)?.value ?: continue
            val courses = extract(table, sys)
            if (courses.isNotEmpty()) return Result(courses, sys)
            return Result(emptyList(), sys, warn = "认出了 ${sys.label} 的课表表格，但一格课都没抽出来，可能页面还在加载")
        }
        // 提示系统没命中时，两套都试一遍
        for ((sys, re) in tableRes) {
            val table = re.find(html)?.value ?: continue
            val courses = extract(table, sys)
            if (courses.isNotEmpty()) return Result(courses, sys)
        }
        return Result(
            emptyList(), hint,
            warn = "没找到课表表格。请确认已经进入「学期理论课表」页面（强智 /jsxsd/xskb/xskb_list.do，正方「信息查询 → 学生课表查询」）",
        )
    }

    private class Cell(val inner: String, val rowspan: Int, val colspan: Int) {
        var ownerRow = -1
        var ownerCol = -1
    }

    private fun extract(table: String, sys: ImportSystem): List<CourseBlock> {
        val rows = rowRe.findAll(table).map { it.groupValues[1] }.toList()
        if (rows.size < 3) return emptyList()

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

        val out = ArrayList<CourseBlock>()
        val seen = HashSet<String>()
        for (r in grid.indices) {
            val cells = grid[r]
            val headText = plain(cells.getOrNull(0)?.inner ?: continue)
            if (headText.contains("节次") || headText.contains("星期") || headText.contains("时间")) continue
            val range = parsePeriod(headText) ?: continue
            for (day in 1..7) {
                val cell = cells.getOrNull(day) ?: continue
                if (cell.inner.isBlank()) continue
                if (cell.ownerRow != r || cell.ownerCol != day) continue
                for (chunk in hrSplit.split(cell.inner)) {
                    val block = toBlock(chunk, day, range.first, range.second) ?: continue
                    val key = "${block.name}|${block.dayOfWeek}|${block.startPeriod}|${block.endPeriod}|${block.weeksText}"
                    if (seen.add(key)) out.add(block)
                }
            }
        }
        return out
    }

    private fun toBlock(chunk: String, day: Int, start: Int, end: Int): CourseBlock? {
        val lines = brRe.split(chunk).map { plain(it) }.filter { it.isNotEmpty() && it != "&nbsp;" }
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
            name = name,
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
            Regex("""\d{1,2}""").findAll(text)
                .forEach { it.value.toIntOrNull()?.takeIf { v -> v in 1..40 }?.let(out::add) }
        }
        return out.toList().filter { w -> !(single && w % 2 == 0) && !(dual && w % 2 == 1) }.sorted()
    }

    private fun parsePeriod(text: String): Pair<Int, Int>? {
        val t = text.replace(" ", "")
        val m = periodRe.find(t) ?: return null
        val g = m.groupValues
        val pair = when {
            g[1].isNotEmpty() -> g[1].toIntOrNull()?.let { it to (g[2].toIntOrNull() ?: it) }
            g[3].isNotEmpty() -> g[3].toIntOrNull()?.let { it to it }
            g[4].isNotEmpty() -> g[4].toIntOrNull()?.let { it to (g[5].toIntOrNull() ?: it) }
            else -> null
        } ?: return null
        return pair.takeIf { it.first in 1..20 && it.second in it.first..20 }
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
