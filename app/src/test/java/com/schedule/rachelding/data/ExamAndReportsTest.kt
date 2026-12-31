package com.schedule.rachelding.data

import com.schedule.rachelding.data.model.ManualExam
import com.schedule.rachelding.data.model.changed
import com.schedule.rachelding.data.model.inDays
import com.schedule.rachelding.ui.study.ReportStatus
import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ExamAndReportsTest {
    private fun MockWebServer.signedIn(): UrpClient {
        val client = UrpClient(SchoolHttp(url("/").toString().trimEnd('/')))
        enqueue(MockResponse().setHeader("Content-Type", "image/jpeg").setBody("image")
            .setHeader("Set-Cookie", "demo=value; Path=/"))
        enqueue(MockResponse().setBody("<input id='tokenValue' value='fixture'>"))
        enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/home"))
        enqueue(MockResponse().setBody("课表"))
        client.captcha()
        client.login("demo", "example", "abcd")
        repeat(4) { takeRequest() }
        return client
    }

    @Test fun freshScoreIndexAndCallbackOnEveryRefresh() {
        MockWebServer().use { server ->
            val client = server.signedIn()
            val base = "/student/integratedQuery/scoreQuery"
            for ((i, score) in listOf(81, 92, 92).withIndex()) {
                val callback = "$base/path$i/allPassingScores/callback"
                server.enqueue(MockResponse().setBody("<script>var url = '$callback';</script>"))
                server.enqueue(MockResponse().setBody("""{"lnList":[{"zxjxjhh":"2026-1","cjList":[{"courseName":"数学","cj":$score}]}]}"""))
                val result = JSONObject(client.report(false))
                assertEquals(score.toString(), result.getJSONArray("items").getJSONObject(0).getString("score"))
                assertTrue(result.getLong("fetched_at") > 0)
                val index = server.takeRequest()
                val request = server.takeRequest()
                assertEquals("$base/allPassingScores/index", index.path)
                assertEquals(callback, request.path)
                assertEquals(index.requestUrl.toString(), request.getHeader("Referer"))
                assertEquals("XMLHttpRequest", request.getHeader("X-Requested-With"))
                assertEquals("no-cache", request.getHeader("Cache-Control"))
            }
            assertEquals(10, server.requestCount)
        }
    }

    @Test fun examChangesAndConfirmedEmptyHaveTimestampsButErrorsFail() {
        MockWebServer().use { server ->
            val client = server.signedIn()
            for (place in listOf("A1", "A2")) {
                server.enqueue(MockResponse().setBody("""<table><tr><td><table>
                  <tr><th>课程名称</th><th>考试时间</th><th>考场</th></tr>
                  <tr><td>数学</td><td>2026-12-15 09:00</td><td>$place</td></tr></table></td></tr></table>"""))
                val items = JSONObject(client.report(true)).getJSONArray("items")
                assertEquals(1, items.length())
                assertEquals(place, items.getJSONObject(0).getString("place"))
                val request = server.takeRequest()
                assertEquals("/student/examinationManagement/examPlan/index", request.path)
                assertEquals("no-cache", request.getHeader("Cache-Control"))
            }
            for (html in listOf("<div class='alert alert-success'><button>×</button>还没有和你相关的考试信息！</div>",
                "<p>暂无考试安排</p>", "<table><tr><th>课程</th><th>考试时间</th></tr></table>", "[]")) {
                server.enqueue(MockResponse().setBody(html))
                val result = JSONObject(client.report(true))
                assertEquals(0, result.getJSONArray("items").length())
                assertTrue(result.getLong("fetched_at") > 0)
            }
            for (html in listOf("没有权限", "<script>var t='暂无数据'</script>", "", """{"success":false,"rows":[]}""")) {
                server.enqueue(MockResponse().setBody(html))
                assertThrows(IllegalStateException::class.java) { client.report(true) }
            }
        }
    }

    @Test fun urpEmptyAlertWithDismissControlAndHiddenErrorsIsSuccessOnlyWhenVisible() {
        val alert = """<div class="alert alert-success"><button data-dismiss="alert">× 关闭</button>
            还没&#8203;有和你&nbsp;相关的<strong>考试信息</strong>！</div>"""
        val page = """<html><head><meta charset="utf-8"></head><body>
            <nav>错误反馈</nav><div class="modal">请登录</div>
            <section style="display: none;">没有权限</section>
            <main><h2>考试安排</h2>$alert</main></body></html>"""
        MockWebServer().use { server ->
            val client = server.signedIn()
            server.enqueue(MockResponse().setBody(page))
            val result = JSONObject(client.report(true))
            assertEquals(0, result.getJSONArray("items").length())
            assertTrue(result.getLong("fetched_at") > 0)
            for (bad in listOf("<div style='display:none'>$alert</div>", "<nav>$alert</nav>",
                "<div hidden>$alert</div>", "<p>查询失败</p>$alert", "<input type=password>$alert",
                "<p>无权访问</p>$alert", "<div class='alert-danger'>$alert</div>")) {
                server.enqueue(MockResponse().setBody(bad))
                assertThrows(ReportFormatException::class.java) { client.report(true) }
            }
        }
    }

    @Test fun wuzhouDecodesChineseJspAndPrefersFinalScoreAcrossSplitHeaders() {
        val html = """<meta http-equiv="Content-Type" content="text/html; charset=GBK"><table>
            <tr><td colspan=4>成绩单</td></tr>
            <tr><th rowspan=2>课程编号</th><th rowspan=2>课　程<br>名 称</th><th colspan=2>考核结果</th></tr>
            <tr><th>平时成绩</th><th>总评</th></tr>
            <tr><td>004</td><td>高数</td><td>90</td><td>0</td></tr></table>"""
        MockWebServer().use { server ->
            val http = SchoolHttp(server.url("/").toString().trimEnd('/'))
            server.enqueue(MockResponse().setBody(okio.Buffer().write(html.toByteArray(charset("GBK")))))
            val result = WzzyClient(http).tableResult(http.text("/report", report = true), false)
            val header = result.getJSONArray("headers").let { a -> List(a.length()) { a.getString(it) } }
            val row = result.getJSONArray("rows").getJSONArray(0)
            assertEquals("高数", row.getString(SchoolReports.courseIndex(header)))
            assertEquals("0", row.getString(SchoolReports.scoreIndex(header)))
        }
    }

    @Test fun wuzhouStandaloneRowsAndExplicitEmptyMessages() {
        val c = WzzyClient()
        val rows = """<tr><td>科目</td><td>得分</td></tr><tr><td>英语</td><td>98</td></tr>"""
        assertEquals("98", c.tableResult(rows, false).getJSONArray("rows").getJSONArray(0).getString(1))
        for (text in listOf("未查询到相关成绩！", "没有检索到符合条件的记录。", "这段时间没有成绩")) {
            assertEquals(0, c.tableResult("<p>$text</p>", false).getJSONArray("rows").length())
        }
        for ((html, code) in listOf("" to "R01", "<div>没有权限</div>暂无成绩" to "R04",
            "<table><tr><td>测试</td></tr></table>" to "R05", "<iframe src='/private'></iframe>" to "R07",
            "<script>var note='暂无成绩';</script>" to "R08", "private-example" to "R09")) {
            val err = assertThrows(ReportFormatException::class.java) { c.tableResult(html, false) }
            assertTrue(err.message.orEmpty().contains(code))
            assertFalse(err.message.orEmpty().contains("private"))
        }
    }

    @Test fun wuzhouScoreFrameKeepsPrintScriptAndPagerSeparateFromResults() {
        val scripts = """<head><script>var pageNo=1;</script><script src="/Print.js"></script></head>"""
        val title = "<div class='title'>梧州职业学院学生成绩明细[有效]</div>"
        val empty = "<div>没有检索到记录!</div>"
        val pager = "<div class='pagination'><span class='bottom_page'>第  1  页    共  1  页</span></div>"
        fun frame(data: String) = """$scripts<body><div class="framework">
            <div class="content">$title$data</div>$pager</div></body>"""
        assertEquals(0, SchoolReports.wzzy(frame(empty), false).getJSONArray("rows").length())
        val data = "<table><tr><th>课程名称</th><th>总评</th></tr><tr><td>英语</td><td>93</td></tr></table>"
        assertEquals("93", SchoolReports.wzzy(frame(data), false).getJSONArray("rows").getJSONArray(0).getString(1))
        for (bad in listOf(scripts, frame(""), frame("<div hidden>$empty</div>"),
            frame(empty).replace("共  1", "共  3"), frame(empty).replace("共  1", "未开放"),
            frame(empty).replace("学生成绩明细[有效]", "申请缓考"))) {
            assertThrows(ReportFormatException::class.java) { SchoolReports.wzzy(bad, false) }
        }
        assertThrows(ReportFormatException::class.java) { SchoolReports.wzzy(frame(empty), true) }
    }

    @Test fun wuzhouEffectiveScoreDetailRecognizesOnlyItsOwnEmptyResult() {
        val client = WzzyClient()
        val title = "<h2>梧州职业学院学生成绩明细[有效]</h2>"
        val empty = "<center>没有检索到记录！</center>"
        assertEquals(0, client.tableResult(title + empty, false).getJSONArray("rows").length())
        assertThrows(ReportFormatException::class.java) { client.tableResult(title + empty, true) }
        for (bad in listOf(title, title + "<div hidden>$empty</div>", "<h2>申请缓考</h2>$empty",
            title + "<p>查询失败</p>$empty", "<template>$title$empty</template>")) {
            assertThrows(ReportFormatException::class.java) { client.tableResult(bad, false) }
        }
        val table = "<table><tr><th>课程名称</th><th>总评</th></tr><tr><td>英语</td><td>85</td></tr></table>"
        assertEquals("85", client.tableResult(title + table, false).getJSONArray("rows").getJSONArray(0).getString(1))
    }

    @Test fun wuzhouDoesNotConfuseOtherReportsWithExamResults() {
        val empty = "<table><tr><td>没有检索到记录！</td></tr></table>"
        val header = "<tr><th>课程名称</th><th>考试时间</th></tr>"
        val data = "<tr><td>英语</td><td>2026-12-28 09:00</td></tr>"
        for (wrong in listOf("<h2>申请缓考</h2>$empty", "<h2>梧州职业学院学生成绩明细[有效]</h2>$empty",
            "<h2>申请缓考</h2><table>$header$data</table>", "<table>$header</table>",
            "<h2>考试安排表</h2><p>private-example</p>", "<form><button>检索</button>$empty</form>")) {
            val err = assertThrows(ReportFormatException::class.java) { SchoolReports.wzzy(wrong, true) }
            assertFalse(err.message.orEmpty().contains("private"))
        }
        val report = "<h2>梧州职业学院学生考试安排表</h2>$empty"
        assertEquals(0, SchoolReports.wzzy(report, true).getJSONArray("rows").length())
        assertEquals(1, SchoolReports.wzzy("<table>$header$data</table>", true).getJSONArray("rows").length())
        val merged = "<table>$header<tr><td colspan='2'>没有检索到记录！</td></tr></table>"
        assertEquals(0, SchoolReports.wzzy(merged, true).getJSONArray("rows").length())
    }

    @Test fun wuzhouRecognizesFullScoreTitleButNotHiddenTemplatesOrQueryForms() {
        val title = "梧州职业学院学生成绩明细[有效]"
        val content = "<h2>$title</h2><center>没有检索到记录！</center>"
        val report = "<form><input type='hidden' name='xn' value='2026'>$content</form>"
        assertEquals(0, SchoolReports.wzzy(report, false).getJSONArray("rows").length())
        for (bad in listOf("<form><button>检索</button>$content</form>",
            "<div style='display:none'>$content</div>", "<script src='private-example'></script>",
            "<script>var template='$content';</script>", "<form>没有检索到记录！</form>")) {
            val err = assertThrows(ReportFormatException::class.java) { SchoolReports.wzzy(bad, false) }
            assertFalse(err.message.orEmpty().contains("private"))
        }
    }

    @Test fun wuzhouOnlyTrustsDirectEmptyNoticesForTheRightReport() {
        val c = WzzyClient()
        for (html in listOf("<script>alert('暂无成绩');</script>",
            """<script>parent.alert("\u6ca1\u6709检索到记录！");</script>""",
            "<h3>学生成绩查询</h3><p>未查询到符合条件的记录。</p>")) {
            assertEquals(0, c.tableResult(html, false).getJSONArray("rows").length())
        }
        for (bad in listOf("<script>if (false) alert('暂无成绩')</script>",
            "<script>function empty(){alert('暂无数据')}</script>",
            "<script>alert('暂无考试安排')</script>", "<script>var text='暂时没有成绩'</script>",
            "<div hidden>暂无成绩</div>", "<h1>其他栏目</h1><p>没有检索到记录</p>",
            "<p>未开放查询</p><script>alert('暂无成绩')</script>",
            "<script>alert('暂无成绩')</script><script>location.href='login'</script>")) {
            assertThrows(ReportFormatException::class.java) { c.tableResult(bad, false) }
        }
        assertFalse(SchoolReports.confirmedEmpty("<script>alert('暂无成绩')</script>", false))
    }

    @Test fun wuzhouLiteralOutputIsParsedButTemplatesAndExpressionsAreNot() {
        val c = WzzyClient()
        val html = """<script>document.write('<table><tr><td>课程名称</td><td>总评</td></tr>
            <tr><td>英语</td><td>85</td></tr></table>');</script>""".replace("\n", "")
        assertEquals("85", c.tableResult(html, false).getJSONArray("rows").getJSONArray(0).getString(1))
        assertEquals(0, c.tableResult("<h2>2026学年第一学期</h2><center>没有检索到记录！</center>", true)
            .getJSONArray("rows").length())
        for (bad in listOf("<script>document.write('暂无数据' + extra + '');</script>",
            "<script type='text/template'>alert('暂无成绩')</script>",
            "<template><script>alert('暂无成绩')</script></template>",
            "<script>if (!rows) document.write('暂无成绩')</script>")) {
            assertThrows(ReportFormatException::class.java) { c.tableResult(bad, false) }
        }
    }

    @Test fun wuzhouDoesNotEchoDynamicMessagesOrTreatRestrictionsAsEmpty() {
        val c = WzzyClient()
        for ((msg, code) in listOf("请重新登录" to "W01", "请先完成评教" to "W02",
            "尚未开放查询" to "W03", "未知提示" to "W05")) {
            val err = assertThrows(ReportFormatException::class.java) {
                c.tableResult("<script>alert('private-example $msg')</script>", false)
            }
            assertTrue(err.message.orEmpty().contains(code))
            assertFalse(err.message.orEmpty().contains("private"))
        }
    }

    @Test fun wuzhouDistinguishesEmptyReportsFromBadResponses() {
        val client = WzzyClient()
        for (exam in listOf(true, false)) {
            for (bad in listOf("", "维护中", "<table><tr><td>没有权限</td></tr></table>")) {
                assertThrows(IllegalStateException::class.java) { client.tableResult(bad, exam) }
            }
            for (empty in listOf("暂无数据", "没有检索到记录！")) {
                assertEquals(0, client.tableResult(empty, exam).getJSONArray("rows").length())
            }
        }
    }

    @Test fun errorsAndPartialTablesDoNotReplaceResults() {
        val partial = """<table><tr><td>课程名称</td><td>学分</td><td>总评</td></tr>
            <tr><td>英语</td><td>2</td><td>88</td></tr><tr><td>数学</td><td>3</td></tr></table>"""
        assertThrows(ReportFormatException::class.java) { WzzyClient().tableResult(partial, false) }
        assertThrows(ReportFormatException::class.java) { SchoolReports.urp("查询失败$partial", false) }
        assertThrows(ReportFormatException::class.java) {
            SchoolReports.urp("""{"success":false,"items":[{"course":"历史"}]}""", true)
        }
        assertFalse(SchoolReports.confirmedEmpty("""{"lnList":[]}""", true))
        assertFalse(SchoolReports.confirmedEmpty("""{"message":"没有权限","rows":[]}""", false))
    }

    @Test fun updateCaptionPreservesSecondsAndDistinguishesNetworkFromCache() {
        for (exam in listOf(true, false)) {
            val cached = ReportStatus(1_800_000_012_000L)
            val line = cached.caption(false, false, 0, exam)
            assertTrue(line.matches(Regex("""更新于 \d\d-\d\d \d\d:\d\d:12 · 本地缓存""")))
            val failure = cached.caption(false, true, 0, exam)
            assertEquals(line.substringBefore(" ·"), failure.substringBefore(" ·"))
            assertTrue(failure.contains("显示上次结果"))
            val same = cached.refreshed(cached.at + 1000, 45, false).caption(false, false, 0, exam)
            assertTrue(same.contains(":13 · 联网 45 ms · 0 " + (if (exam) "场" else "门") + " · 无变化"))
            assertTrue(cached.refreshed(cached.at + 1000, 70, true).caption(false, false, 2, exam).contains("有变化"))
        }
    }

    @Test fun manualExamsFollowTheSelectedWeekAndTodayAfterEditsAndRemoval() {
        val monday = LocalDate.of(2026, 12, 14)
        val sunday = monday.plusDays(6)
        val exam = ManualExam("one", "英语", sunday.toEpochDay(), 540, 660, "A1", "07")
        val another = exam.copy(id = "two", start = 480, end = 520)
        val added = listOf(exam).changed(another, false)
        assertEquals(added, Json.decodeFromString<List<ManualExam>>(Json.encodeToString(added)))
        assertEquals(listOf(another, exam), added.inDays(monday, 7))
        assertEquals(added.inDays(sunday), added.inDays(monday, 7))
        assertTrue(added.inDays(monday).isEmpty())
        assertEquals("09:00–11:00", exam.time)
        val moved = exam.copy(day = exam.day + 1, place = "B1")
        val edited = added.changed(moved, false)
        assertEquals(listOf(moved), edited.inDays(monday.plusWeeks(1), 7))
        assertEquals(listOf(another), edited.inDays(sunday))
        assertEquals(listOf(another), edited.changed(moved, true))
        assertThrows(IllegalArgumentException::class.java) { exam.copy(end = exam.start) }
        assertThrows(IllegalArgumentException::class.java) { exam.copy(course = " ") }
    }
}
