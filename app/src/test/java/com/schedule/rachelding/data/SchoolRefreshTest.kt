package com.schedule.rachelding.data

import com.schedule.rachelding.data.local.URP_BASE_URL
import com.schedule.rachelding.data.local.WZZY_BASE_URL
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class SchoolRefreshTest {
    @Test fun tguLoginRedirectSignalsExpiryWithoutDowngrading() {
        val school = SchoolHttp(URP_BASE_URL)
        val login = "http://jwxs.tiangong.edu.cn/gotoLogin".toHttpUrl()
        for (url in listOf(login, login.newBuilder().addQueryParameter("from", "report").build(),
            "$URP_BASE_URL/login".toHttpUrl())) {
            assertThrows(LoginRequired::class.java) { school.redirectTarget(url, true) }
        }
        assertThrows(IllegalArgumentException::class.java) { school.redirectTarget(login, false) }
        assertThrows(IllegalArgumentException::class.java) { school.resolve(login.toString()) }
        for (url in listOf("http://jwxs.tiangong.edu.cn/student/index", "http://example.org/gotoLogin",
            "http://jwxs.tiangong.edu.cn:8080/gotoLogin", "https://example.org/login")) {
            assertThrows(IllegalArgumentException::class.java) { school.redirectTarget(url.toHttpUrl(), true) }
        }
        assertThrows(IllegalArgumentException::class.java) { SchoolHttp(WZZY_BASE_URL).redirectTarget(login, true) }
    }

    @Test fun classroomAndBothReportsStopAtLoginRedirect() {
        MockWebServer().use { server ->
            val client = UrpClient(SchoolHttp(server.url("/").toString().trimEnd('/')))
            server.enqueue(MockResponse().setHeader("Content-Type", "image/jpeg").setBody("image")
                .setHeader("Set-Cookie", "demo=value; Path=/"))
            server.enqueue(MockResponse().setBody("<input id='tokenValue' value='fixture'>"))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/home"))
            server.enqueue(MockResponse().setBody("课表"))
            client.captcha()
            client.login("demo", "example", "abcd")
            repeat(5) { server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/gotoLogin")) }
            assertThrows(LoginRequired::class.java) { client.report(false) }
            assertThrows(LoginRequired::class.java) { client.report(true) }
            assertThrows(LoginRequired::class.java) { client.rooms("1", "主校区", "1,2", 0, "1") }
            assertThrows(LoginRequired::class.java) { client.buildings("1") }
            assertFalse(client.alive(true))
            assertEquals(9, server.requestCount)
        }
    }

    @Test fun distinguishNetworkFailuresFromLoginForms() {
        MockWebServer().use { server ->
            val http = SchoolHttp(server.url("/").toString().trimEnd('/'))
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setBody("<input name='j_captcha'>"))
            server.enqueue(MockResponse().setBody("<input name='j_captcha'>"))
            assertFalse(runCatching { http.text("/scores") }.exceptionOrNull() is LoginRequired)
            assertThrows(LoginRequired::class.java) { http.text("/scores") }
            assertTrue(http.text("/login", publicPage = true).contains("j_captcha"))
        }
    }

    @Test fun wuzhouCanLoadScheduleScoresAndExamsWithoutCaptcha() {
        MockWebServer().use { server ->
            val client = WzzyClient(SchoolHttp(server.url("/wzzyjw").toString()))
            fun reply(text: String) = server.enqueue(MockResponse().setBody(text))
            fun student() = reply("var _loginid='demo'; var _userName='测试';")
            reply("入口")
            reply("var _sessionid='0123456789abcdef0123456789abcdef';")
            reply("sample")
            reply("123456")
            reply("""{"status":200,"result":"/wzzyjw/home"}""")
            reply("首页")
            student()
            reply("<table><tr><td>1</td><td>数学 李(1-3 A1)</td></tr></table>")
            student()
            reply("成绩查询")
            reply("<table><tr><th>课程</th><th>成绩</th></tr><tr><td>数学</td><td>88</td></tr></table>")
            student()
            reply("考试安排")
            reply("{}")
            reply("<table><tr><th>科目</th><th>考场</th></tr><tr><td>数学</td><td>A1</td></tr></table>")
            assertEquals(1, client.schedule("demo", "example").getJSONArray("courses").length())
            assertEquals("88", client.scores("demo", "example", "2026", "0", "sjxz1")
                .getJSONArray("rows").getJSONArray(0).getString(1))
            assertEquals("A1", client.exams("demo", "example", "2026,0")
                .getJSONArray("rows").getJSONArray(0).getString(1))
            assertEquals(15, server.requestCount)
            student()
            reply("""<form><input name="rxnj" value="2023"><select name="nj"><option selected value="2024">年级</option></select>
                <input type="hidden" name="menucode_current" value="S403">
                <input type="hidden" name="ysyx" value="">
                <input type="radio" name="ysyxS" id="yscj"><input type="radio" name="ysyxS" id="yxcj" checked>
                <input name="xn" value="2025"><select name="xq"><option selected value="1">第二学期</option></select></form>""")
            reply("""<script>window.alert("没有检索到记录！");</script>""")
            student()
            reply("考试安排")
            reply("""{"xnxq":"2025,1"}""")
            reply("<h2>考试安排表</h2><center><font>没有检索到记录！</font></center>")
            assertEquals(0, client.scores("demo", "example", "", "", "sjxz1").getJSONArray("rows").length())
            assertEquals(0, client.exams("demo", "example", "").getJSONArray("rows").length())
            assertEquals(22, server.requestCount)
            repeat(server.requestCount) { i ->
                val request = server.takeRequest()
                val path = request.path.orEmpty()
                if (i == 10 || i == 17) {
                    assertEquals("POST", request.method)
                    assertEquals("/wzzyjw/student/xscj.stuckcj_data.jsp", path)
                    val fields = request.body.clone().readUtf8().split("&")
                    assertTrue("ysyx=yxcj" in fields)
                    assertTrue("menucode_current=S403" in fields)
                    assertFalse(fields.any { it.startsWith("yxcj=") })
                    assertTrue("sjxz=sjxz1" in fields)
                }
                if (i == 17) {
                    val post = request.body.readUtf8()
                    assertTrue("rxnj=2023" in post && "nj=2024" in post)
                    assertTrue("xn=2025&xn1=2026&xq=1" in post && "sjxz=sjxz1" in post)
                }
                if (i == 21) {
                    val post = request.body.readUtf8()
                    assertTrue("xn=2025" in post && "xq=1" in post && "xnxq=2025%2C1" in post)
                }
                assertTrue(path.startsWith("/wzzyjw/"))
                assertFalse(path.contains("captcha", ignoreCase = true))
            }
        }
    }
}
