package com.schedule.rachelding.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser

/** 仅用于青果的报表响应。只读固定文本，不执行脚本，也不把原始内容写入日志或提示。 */
internal object WzzyReportNotice {
    private val popup = Regex(
        """(?:window\.|parent\.|top\.)?(?:alert|showMessage|showMsg|layer\.msg|layer\.alert)\s*\(\s*(['"])([^'"]{1,400})\1\s*\)\s*;?"""
    )
    private val write = Regex("""(?:window\.)?document\.write(?:ln)?\s*\(\s*(['"])(.*?)\1\s*\)\s*;?""", RegexOption.DOT_MATCHES_ALL)
    private val unicode = Regex("""\\u([0-9A-Fa-f]{4})""")
    private val prefix = Regex("""^(?:(?:温馨|系统|友情|信息)?提示[:：])?(?:很抱歉[，,！!])?""")
    private val search = Regex(
        """(?:没有|未|没能|未能)(?:检索|查询|查找|查|搜索|找)到(?:任何|相关的?|符合(?:查询|检索)?条件的?|符合要求的)?(?:数据|记录)(?:信息)?"""
    )
    private val examEmpty = Regex("""(?:本学期|当前学期|这段时间|目前)?(?:暂无|没有|尚无|无|未查询到|未检索到)(?:相关的?|任何)?考试(?:安排|信息|记录|安排信息)?""")
    private val scoreEmpty = Regex("""(?:本学期|当前学期|这段时间|目前)?(?:暂无|没有|尚无|无|未查询到|未检索到)(?:相关的?|任何)?(?:课程|考试)?成绩(?:信息|数据|记录)?""")
    private val genericEmpty = Regex("""(?:本学期|本学年|这段时间)?(?:暂无|无|没有)(?:任何|相关|可显示的)?(?:数据|记录)""")
    private val redirects = Regex("""(?:location(?:\.href)?\s*=|location\.(?:replace|assign)\s*\(|\.submit\s*\()""")

    private fun String.clean() = filterNot { it.isWhitespace() || it.category == CharCategory.FORMAT }
        .trim('！', '!', '。', '.', '×')

    private fun noRecords(text: String, exam: Boolean): Boolean {
        val message = text.clean().replaceFirst(prefix, "")
        return genericEmpty.matches(message) || search.matches(message) ||
            (if (exam) examEmpty else scoreEmpty).matches(message)
    }

    private fun refuse(text: String) {
        val reason = when {
            Regex("请.*登录|登录.*(?:超时|失效|过期)|会话.*(?:失效|过期)").containsMatchIn(text) ->
                "登录已失效，请重新登录（W01）"
            "评教" in text || "教学评价" in text -> "教务返回评教提示，请到学校网页确认（W02）"
            Regex("未开放|尚未开放|不在.*时间|暂停查询|未到.*时间|不允许查询").containsMatchIn(text) ->
                "教务提示当前不能查询，请在学校网页确认开放时间（W03）"
            Regex("失败|错误|异常|无权|没有权限|维护|受限|禁止").containsMatchIn(text) ->
                "教务返回错误或访问受限（R04）"
            else -> return
        }
        throw ReportFormatException(reason)
    }

    /** 只接受独立命令的单个字面量，不解释表达式、变量、条件或外部脚本。 */
    private fun literal(js: String, pattern: Regex): String? {
        val command = js.removePrefix("<!--").removeSuffix("-->").trim()
        val match = pattern.matchEntire(command) ?: return null
        val value = match.groupValues[2]
        if (match.groupValues[1] in value) return null
        return unicode.replace(value) { it.groupValues[1].toInt(16).toChar().toString() }
            .replace("\\n", "\n").replace("\\r", "\r").replace("\\/", "/")
    }

    private fun inline(raw: Document): List<String> = raw.select("script:not([src])")
        .filter { it.closest("template,noscript,[hidden]") == null &&
            it.attr("type").lowercase() in setOf("", "text/javascript", "application/javascript") }
        .map { it.data().trim() }.filter { it.isNotEmpty() }

    fun writtenReport(html: String): String? {
        if (!html.contains("document.write") || html.length > 1_000_000) return null
        val raw = Jsoup.parse(html)
        if (raw.body().text().isNotBlank() || raw.selectFirst("table,form,iframe,script[src]") != null) return null
        val scripts = inline(raw)
        if (scripts.isEmpty()) return null
        val content = scripts.map { literal(it, write) ?: return null }.joinToString("")
        return content.takeUnless { it.contains("<script", ignoreCase = true) }
    }

    private val examTitle = Regex("^(?:梧州职业学院)?(?:学生|个人)?考试安排(?:表|查询)?[:：]?")
    private val scoreTitle = Regex("""^(?:梧州职业学院学生成绩明细\[有效\]|(?:学生|个人)?(?:课程)?成绩(?:查询|表|单)?)[:：]?""")
    private val semester = Regex("""^20\d{2}(?:[-~—至]20\d{2})?学年(?:第?[一二12]学期)?""")

    fun checkSection(doc: Document, exam: Boolean) {
        val headings = doc.select("h1,h2,h3,caption").map { it.text().clean() } +
            listOf(doc.title().clean(), doc.body().text().clean().take(64))
        if (headings.any {
                val heading = it.replaceFirst(semester, "")
                heading.startsWith("申请缓考") || heading.startsWith("缓考申请") ||
                    (if (exam) heading.startsWith("梧州职业学院学生成绩明细") || heading.startsWith("学生成绩查询")
                     else examTitle.containsMatchIn(heading))
            }) throw ReportFormatException("教务返回了其他栏目，未更新数据（W09）")
    }

    /** 收紧空结果证据：整页只允许标题和明确空提示，不能把普通脚本里的占位文字算作查询结果。 */
    fun empty(html: String, doc: Document, exam: Boolean): Boolean {
        if (html.isBlank() || '\uFFFD' in html || doc.selectFirst("iframe,frame,input[type=password]") != null)
            return false
        // 梧州成绩报表在 .content 之外另放页码。只排除单页空报表的纯页码，
        // 不丢弃其他文字、限制提示或多页数据。考试页不使用此结构。
        if (!exam && doc.selectFirst(".framework > .content > .title")?.text()?.clean() ==
            "梧州职业学院学生成绩明细[有效]") {
            val pager = doc.select(".framework > .pagination").singleOrNull()
            if (pager != null && pager.selectFirst(".bottom_page") != null &&
                pager.text().clean().matches(Regex("第[01]页共[01]页"))) pager.remove()
        }
        val visible = doc.body().text().clean()
        refuse(visible)
        val raw = Jsoup.parse(html)
        val scripts = inline(raw)
        val messages = scripts.mapNotNull { js ->
            literal(js, popup)?.let { Parser.unescapeEntities(it, false).clean() }
        }
        messages.forEach(::refuse)
        if (scripts.any(redirects::containsMatchIn))
            throw ReportFormatException("教务要求页面跳转，未返回报表（W04）")
        val title = if (exam) examTitle else scoreTitle
        val content = visible.replaceFirst(title, "").replaceFirst(semester, "").replaceFirst(title, "")
        if (doc.selectFirst("form") != null && (!title.containsMatchIn(visible.replaceFirst(semester, "")) ||
                doc.selectFirst("button,select,textarea,input:not([type=hidden])") != null)) {
            throw ReportFormatException("教务返回查询表单，未收到结果（W10）")
        }
        if (messages.isNotEmpty()) {
            if (messages.size == scripts.size && content.isEmpty() && messages.all { noRecords(it, exam) }) return true
            throw ReportFormatException("教务弹窗内容未识别，请查看学校网页提示（W05）")
        }
        if (noRecords(content, exam)) return true
        if (visible.isEmpty()) {
            val detail = when {
                doc.selectFirst("table") != null -> "报表缺少数据或空记录提示（R05）"
                raw.selectFirst("table") != null -> "页面只含隐藏表格（W06）"
                scripts.any { "document.write" in it || "innerHTML" in it } -> "报表需要网页动态生成（W07）"
                scripts.any { "alert(" in it || "showMsg(" in it } -> "网页包含条件弹窗（W08）"
                raw.body().text().isNotBlank() -> "教务只返回了隐藏内容（W11）"
                raw.selectFirst("script[src]") != null -> "仅收到网页脚本，未收到报表（W12）"
                scripts.isNotEmpty() -> "页面没有可读内容，仅含脚本（R08）"
                else -> return false
            }
            throw ReportFormatException(detail)
        }
        if (content.isEmpty() && visible.isNotEmpty())
            throw ReportFormatException("教务只返回了报表标题（W13）")
        return false
    }
}
