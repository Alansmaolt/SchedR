package com.schedule.rachelding.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 天津工业大学 URP 考试安排页（jwxs / examPlan/index）的真实结构回归。
 *
 * 这一页不是表格：是 #timeline-1 下的 .timeline-item → .widget-box 卡片，
 * 文字形如「（10750222-01）大学英语高级技能训练 / 考试名称: 期末集中考试 /
 * 考试时间: 20周 2027-01-11 星期一 14:00-15:40 / 地点: 东区 第二公共教学楼 A215 /
 * 座位号: 准考证号: 考试提示信息： 无」。
 * 之前只认 <table> 表头，结果被判定为「表头或数据行不匹配（R05）」，App 里看不到考试。
 */
class ExamTimelineTest {

    private val html = """
        <!DOCTYPE html>
        <html><head>
        <!--[if lte IE 9]>
            <link rel="stylesheet" href="/assets/css/ace-part2.min.css"/>
        <![endif]-->
        <script>function f(){ if (a) { b(); } }</script>
        </head><body>
        <div class="row"><div class="col-xs-12" style="height:calc(100vh - 180px);overflow:auto;">
        <div id="timeline-1"><div class="row"><div class="col-xs-12 col-sm-10 col-sm-offset-1">
          <div class="timeline-container">
            <div class="timeline-label"><span class="label label-primary arrowed-in-right label-lg"><b>2026-2027学年秋</b></span></div>
            <div class="timeline-items">

              <div class="timeline-item clearfix">
                <div class="timeline-info">
                  <i class="timeline-indicator ace-icon fa fa-calendar btn btn-primary no-hover"></i>
                  <font size="1" color="blue">20270111</font>
                </div>
                <div class="widget-box widget-color-blue">
                  <div class="widget-header widget-header-small">
                    <h5 class="widget-title smaller">（10750222-01）大学英语高级技能训练</h5>
                  </div>
                  <div class="widget-body"><div class="widget-main" style="position: relative;">
                    考试名称:&nbsp;期末集中考试<br>
                    考试时间:&nbsp;
                        20周&nbsp;
                        2027-01-11
                        &nbsp;
                        星期一
                        &nbsp;14:00-15:40
                    <br>
                    地点:&nbsp;东区&nbsp;第二公共教学楼&nbsp;A215<br>
                    座位号:&nbsp;<br> 准考证号:&nbsp;
                    <br>
                    <span style="color: red;">考试提示信息：&nbsp;无</span>
                  </div></div>
                </div>
              </div>

              <div class="timeline-item clearfix">
                <div class="timeline-info">
                  <i class="timeline-indicator ace-icon fa fa-calendar btn btn-primary no-hover"></i>
                  <font size="1" color="blue">20270114</font>
                </div>
                <div class="widget-box widget-color-blue">
                  <div class="widget-header widget-header-small">
                    <h5 class="widget-title smaller">（10330283-01）理论力学</h5>
                  </div>
                  <div class="widget-body"><div class="widget-main" style="position: relative;">
                    考试名称:&nbsp;期末集中考试<br>
                    考试时间:&nbsp;
                        20周&nbsp;
                        2027-01-14
                        &nbsp;
                        星期四
                        &nbsp;10:30-12:10
                    <br>
                    地点:&nbsp;东区&nbsp;第二公共教学楼&nbsp;A219<br>
                    座位号:&nbsp;<br> 准考证号:&nbsp;
                    <br>
                    <span style="color: red;">考试提示信息：&nbsp;无</span>
                  </div></div>
                </div>
              </div>

            </div>
          </div>
        </div></div></div>
        </div></div>
        </body></html>
    """.trimIndent()

    @Test fun parsesUrpTimelineCards() {
        val items = SchoolReports.urp(html, true)
        assertEquals(2, items.length())

        val a = items.getJSONObject(0)
        assertEquals("大学英语高级技能训练", a.getString("course"))
        assertEquals("2027-01-11 14:00-15:40", a.getString("time_text"))
        assertEquals("东区 第二公共教学楼 A215", a.getString("place"))
        assertEquals("期末集中考试", a.getString("name"))
        assertTrue(a.getLong("start_at") > 0L)

        val b = items.getJSONObject(1)
        assertEquals("理论力学", b.getString("course"))
        assertEquals("2027-01-14 10:30-12:10", b.getString("time_text"))
        assertEquals("东区 第二公共教学楼 A219", b.getString("place"))
        assertTrue(b.getLong("start_at") > a.getLong("start_at"))
    }

    @Test fun pageStartingWithIeConditionalCommentIsNotTreatedAsJson() {
        // 真实页面开头有 <!--[if lte IE 9]>（含 [），曾被 jsonBody 从第一个 [ 截到最后一个 } 误判成 JSON，
        // 解析失败直接返回空数组 → 报 R05。这里必须仍能解析出 2 场。
        val items = SchoolReports.urp(html, true)
        assertEquals(2, items.length())
    }

    @Test fun timelinePageIsNotEmptyEvenWhenPageHasTemplateWords() {
        // 页面模板里有「暂无 / 没有」之类的字样，但确实解析出了考试：不能判成空
        assertTrue(!SchoolReports.confirmedEmpty(html, true))
    }
}
