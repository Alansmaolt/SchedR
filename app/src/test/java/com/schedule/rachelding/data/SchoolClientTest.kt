package com.schedule.rachelding.data

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class SchoolClientTest {
    @Test fun formEncodingMatchesLegacyFixtures() {
        assertEquals("8CA7B8BBE6777CB1A2EF8B43832138F1", KingoCodec.encode("Test12","sample"))
        assertEquals("B86E70F5D5972F1EAAD63D3C7EB02D35", KingoCodec.encode("中文ABC","abcd"))
    }

    @Test fun groupedScoresPreserveZeroAndCourseNumber() {
        val result = SchoolReports.urp("""{"lnList":[{"zxjxjhh":"2025-1","cjList":[
            {"courseName":"数学","cj":"88.0","id":{"courseNumber":"010"},"gradePointScore":0},
            {"courseName":"英语","cj":"","zscj":0}]}]}""", false)
        assertEquals(2,result.length())
        val math = result.getJSONObject(0)
        assertEquals("010",math.field("code"))
        assertEquals("88",math.field("score"))
        assertEquals("0",math.field("gpa"))
        assertEquals("2025-1",math.field("term"))
        assertEquals("0",result.getJSONObject(1).field("score"))
    }

    @Test fun examDateIsInSchoolTimezone() {
        val result = SchoolReports.urp("""<table><tr><th>课程名称</th><th>考试时间</th><th>考场</th></tr>
            <tr><td>历史</td><td>2026-01-08 09:00-11:00</td><td>一教</td></tr>
            <tr><td>数学</td><td>2026年1月9日</td><td>三教</td></tr></table>""", true)
        assertEquals(Instant.parse("2026-01-08T01:00:00Z").toEpochMilli(),result.getJSONObject(0).getLong("start_at"))
        assertEquals(Instant.parse("2026-01-08T16:00:00Z").toEpochMilli(),result.getJSONObject(1).getLong("start_at"))
    }

    @Test fun wzzyMultipleCoursesInOnePeriod() {
        val parsed = WzzyCourses.parse("""<table><tr><td>1</td><td>数学 李(1-3 A1)<br>语文 陈(4 B2)</td></tr></table>""")
        val rows = parsed.getJSONArray("courses")
        assertEquals(2,rows.length())
        assertEquals("[1,2,3]",rows.getJSONObject(0).getJSONArray("weeks_arr").toString())
        assertEquals("B2",rows.getJSONObject(1).field("place"))
    }

    @Test fun mergedAndSplitPeriodsAreEquivalent() {
        val slot = """{"course":"数学","week_day":1,"section":"1","weeks_arr":[1,2]}"""
        val merged = """{"courses":[""" + slot.replace("\"1\"","\"1-2\"") + "]}"
        val split = """{"courses":[""" + slot + "," + slot.replace("\"1\"","\"2\"") + "]}"
        val empty = """{"courses":[]}"""
        assertEquals(0,WzzyCourses.diff(merged,split).length())
        assertEquals("removed",WzzyCourses.diff(split,empty).getJSONObject(0).field("type"))
        assertEquals("added",WzzyCourses.diff(empty,merged).getJSONObject(0).field("type"))
    }

    @Test fun noLoginWithoutManualInput() {
        MockWebServer().use { server ->
            val client = UrpClient(SchoolHttp(server.url("/").toString().trimEnd('/')))
            assertTrue(runCatching { client.schedule("demo","example","") }.exceptionOrNull() is LoginRequired)
            assertFalse(client.alive(true))
            assertEquals(0, server.requestCount)
        }
    }

    @Test fun mockSchoolLoginAndExpiry() {
        MockWebServer().use { server ->
            val client = UrpClient(SchoolHttp(server.url("/").toString().trimEnd('/')))
            server.enqueue(MockResponse().setHeader("Content-Type","image/jpeg").setBody("image")
                .setHeader("Set-Cookie","demo=value; Path=/"))
            server.enqueue(MockResponse().setBody("<input id='tokenValue' value='fixture'>"))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location","/home"))
            server.enqueue(MockResponse().setBody("课程"))
            server.enqueue(MockResponse().setResponseCode(401))
            assertEquals("image",String(client.captcha()))
            assertFalse(client.alive(false))
            client.login("demo","example","abcd")
            assertTrue(client.alive(false))
            assertFalse(client.alive(true))
            assertFalse(client.alive(false))
            assertEquals(5,server.requestCount)
        }
    }

    @Test fun rejectOffCampusRedirect() {
        MockWebServer().use { server ->
            val http = SchoolHttp(server.url("/").toString().trimEnd('/'))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location","https://example.invalid/"))
            assertTrue(runCatching { http.text("/start") }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(1,server.requestCount)
        }
    }
}
