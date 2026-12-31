package com.schedule.rachelding.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UrpCourseParserTest {
    private fun normalized(slot: String, fallback: String = "1-8周") =
        UrpCourseParser.coursesFromEnvelope(JSONObject("""
           {"urp_schedule":{"xkxx":[{"c":{"courseName":"数学","skzcs":"$fallback",
             "attendClassTeacher":"张*李","timeAndPlaceList":[$slot]}}]}}
        """))

    @Test fun schoolRouting() {
        assertEquals("urp", SchoolBackend.detect(""))
        assertEquals("wzzy", SchoolBackend.detect(" WZZY.EDU.CN "))
    }

    @Test fun bitmapWins() {
        val row = normalized("""{"classDay":2,"classWeek":"1010101","classSessions":"3","step":2}""").getJSONObject(0)
        assertEquals("1,3,5,7周(单)", row.getString("weeks_text"))
        assertEquals("3-4", row.getString("section"))
        assertEquals("张 李", row.getString("teacher"))
    }

    @Test fun fallbackWeeks() {
        val row = normalized("""{"weekDay":"7","classWeek":"000"}""", "8至1双周，2").getJSONObject(0)
        assertEquals("[2,4,6,8]", row.getJSONArray("weeks_arr").toString())
    }

    @Test fun invalidSlotIsSkipped() {
        assertEquals(0, normalized("""{"classDay":8},{"classDay":0},null""").length())
        assertEquals(0, normalized("""{"classDay":2}""", "").length())
    }

    @Test fun rangeLimit() {
        assertEquals(0, normalized("""{"classDay":3}""", "1-2147483647").length())
    }

    @Test fun alternativeGroupingAndKeys() {
        val root = JSONObject("""{"urp_schedule":{"xkxx":[{}],"dateList":[{"selectCourseList":[{
          "coureName":"英语","timeAndPlaceList":[{"dayOfWeek":3,"weekDescription":"2~4周",
          "startUnit":5,"step":0,"teachingBuildingName":"A","classroomName":"102"}]}]}]}}""")
        val row = UrpCourseParser.coursesFromEnvelope(root).getJSONObject(0)
        assertEquals("A102", row.getString("place"))
        assertEquals("5-5", row.getString("section"))
        assertEquals("[2,3,4]", row.getJSONArray("weeks_arr").toString())
    }

    @Test fun legacyCoursesPassThrough() {
        val existing = JSONArray().put(JSONObject().put("course","体育"))
        assertSame(existing, UrpCourseParser.coursesFromEnvelope(JSONObject().put("courses", existing)))
    }
}
