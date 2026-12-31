package com.schedule.rachelding.data

import com.schedule.rachelding.data.local.WZZY_BASE_URL
import org.json.JSONObject
import org.jsoup.Jsoup
import java.time.Year
import java.util.Base64

/** 梧州教务。实例只服务一个当前账号，切换用户时重新建立连接。 */
internal class WzzyClient(private val http: SchoolHttp = SchoolHttp(WZZY_BASE_URL)) {
    private var user = ""
    private var name = ""
    private fun userInfo(): JSONObject {
        val text = http.text("/frame/home/js/SetMainInfo.jsp")
        val out = JSONObject()
        for (field in listOf("loginid","usertype","schoolCode","userName")) {
            val match = Regex("""_$field\s*=\s*['"]([^'"]*)['"]""").find(text)
            out.put(field,match?.groupValues?.get(1).orEmpty())
        }
        return out
    }

    @Synchronized fun clear() {
        user = ""
        name = ""
        http.clear()
    }

    @Synchronized fun alive(account: String): Boolean {
        if (account.isBlank() || account != user) return false
        val id = try { userInfo().field("loginid") } catch (_: LoginRequired) { clear(); return false }
        return id.isNotBlank() && id !in setOf("kingo.guest","游客")
    }

    @Synchronized fun login(account: String, password: String): JSONObject {
        require(account.isNotBlank() && password.isNotBlank()) { "账号和密码不能为空" }
        clear()
        val entry = "/cas/login.action"
        http.text(entry, publicPage=true)
        val page = http.text(entry, publicPage=true)
        val id = Regex("""_sessionid\s*=\s*["']([a-fA-F0-9]{32})["']""").find(page)?.groupValues?.get(1)
            ?: error("未能加载梧州教务登录页，请检查网络")
        val key = http.text("/frame/homepage?method=getTempDeskey",publicPage=true).trim()
        val stamp = http.text("/frame/homepage?method=getTempNowtime",publicPage=true).trim()
        check(key.length in 1..128 && stamp.isNotBlank()) { "教务登录参数无效" }
        fun encoded(value: String) = Base64.getEncoder().encodeToString(value.toByteArray())
        val input = "_u="+encoded(account+";;"+id)+"&_p="+(password.legacyMd5()+"".legacyMd5()).legacyMd5()+
            "&randnumber=&isPasswordPolicy=true&txt_mm_expression=&txt_mm_length=&txt_mm_userzh=&hid_flag=1&hidlag=1&hid_dxyzm="
        val form = mapOf("params" to encoded(KingoCodec.encode(input,key)),
            "token" to (input.legacyMd5()+stamp.legacyMd5()).legacyMd5(),
            "timestamp" to stamp,"deskey" to key,"ssessionid" to id)
        val result = JSONObject(http.text("/cas/logon.action",form,entry,ajax=true,publicPage=true))
        check(result.field("status")=="200") { result.field("message").ifBlank { "教务登录失败" } }
        val portal = result.field("result")
        check(portal.isNotEmpty()) { "教务门户地址缺失" }
        http.text(http.resolve(portal).toString())
        val info = userInfo()
        check(info.field("loginid") !in listOf("", "游客","kingo.guest")) { "登录未生效，请重新登录" }
        user = account
        name = info.field("userName")
        return info.put("ok",true).put("termFirstMonday", TermCalculator.autoTerm().let { TermCalculator.defaultTermStart(it.xnm, it.term).toString() })
    }

    private fun active(account: String, password: String) {
        if (user != account || account.isEmpty() || !alive(account)) login(account,password)
    }

    @Synchronized fun schedule(account: String, password: String, week: Int = 0, target: TermSpec = TermCalculator.autoTerm()): JSONObject {
        require(target.term in 1..2) { "仅支持第一、第二学期" }
        active(account,password)
        val html = http.text("/frame/desk/showLessonScheduleDetail.action",
            mapOf("weeks" to (if (week>0) week.toString() else ""), "xnxq" to (target.xnm.toString() + "," + (target.term - 1))))
        val result = WzzyCourses.parse(html)
            .put("term_start", TermCalculator.defaultTermStart(target.xnm, target.term).toString())
        val desc = result.optString("term")
        val year = Regex("20[0-9]{2}").find(desc)?.value?.toIntOrNull()
        val number = Regex("第 *([12一二]) *学期").find(desc)?.groupValues?.get(1)
        check((year == null || year == target.xnm) && (number == null ||
            (if (number in listOf("1", "一")) 1 else 2) == target.term)) { "教务返回了其他学期，未写入缓存" }
        check(result.getJSONArray("courses").objects().any { it.optJSONArray("weeks_arr")?.length() ?: 0 > 0 }) {
            "该学期暂无可用课表，保留上次数据"
        }
        return result.put("username",name).put("account",account).put("week",week)
    }

    internal fun tableResult(html: String, exam: Boolean): JSONObject = SchoolReports.wzzy(html, exam)

    @Synchronized fun scores(account: String, password: String, xn: String, xq: String, mode: String): JSONObject {
        active(account,password)
        val page = "/student/xscj.stuckcj.jsp?menucode=S40303"
        val query = Jsoup.parse(http.text(page, report = true))
        // 入学年份、当前年级和检索学年不是同一个字段。只取表单明确指定的年份。
        fun field(key: String) = query.selectFirst(
            "input[name=$key],select[name=$key] option[selected]"
        )?.attr("value")?.trim()
        fun yearField(key: String) = field(key)?.takeIf { it.matches(Regex("(?:19|20)[0-9]{2}")) }
        val current = TermCalculator.autoTerm()
        val entry = yearField("rxnj") ?: yearField("nj") ?: current.xnm.toString()
        val grade = yearField("nj") ?: entry
        val year = xn.ifBlank { yearField("xn") ?: current.xnm.toString() }
        val semester = xq.ifBlank { field("xq")?.takeIf { it == "0" || it == "1" } ?: (current.term - 1).toString() }
        // 页面入口是 S40303，提交时用表单的菜单组 S403。检索按钮把有效成绩单选框的
        // id 写入隐藏域 ysyx；yxcj 是该域的值，不是另一个表单字段。
        val menu = field("menucode_current")?.takeIf { it == "S403" || it == "S40303" } ?: "S403"
        val fields = mapOf("sjxz" to mode,"ysyx" to "yxcj","zx" to "1","fx" to "1","wz" to "0",
            "rxnj" to entry,"nj" to grade,"xn" to year,"xn1" to year.toIntOrNull()?.plus(1)?.toString().orEmpty(),
            "xq" to semester,"ysyxS" to "on","sjxzS" to "on","zxC" to "on","fxC" to "on","xsjd" to "1",
            "menucode_current" to menu)
        return tableResult(http.text("/student/xscj.stuckcj_data.jsp", fields, page, report = true), exam = false)
    }

    @Synchronized fun exams(account: String, password: String, term: String): JSONObject {
        active(account,password)
        val page = "/student/ksap.ksapb.html"
        val query = Jsoup.parse(http.text(page, report = true))
        val init = http.text("/STU_DynamicInitDataAction.do?classPath=examArrangeInfo",emptyMap(),page)
        val current = term.ifBlank {
            val selected = query.selectFirst("select[name=xnxq] option[selected],input[name=xnxq]")?.attr("value")
            val initial = if (init.trimStart().startsWith("{")) runCatching {
                JSONObject(init).field("xnxq")
            }.getOrNull() else null
            listOfNotNull(initial, selected).firstOrNull { it.matches(Regex("20[0-9]{2},[01]")) }
                ?: TermCalculator.autoTerm().let { "${it.xnm},${it.term - 1}" }
        }
        return tableResult(http.text("/student/ksap.ksapb_date.jsp",mapOf(
            "xn" to current.substringBefore(','),"xq" to current.substringAfter(',',"0"),
            "title" to "考试安排表","xnxq" to current,"kslc" to "1"), page, report = true), exam = true)
    }

    @Synchronized fun changes(account: String, password: String): JSONObject {
        active(account,password)
        val page = "/student/jxap.jxaptzxx.html"
        val year = Year.now()
        http.text(page)
        val html = http.text("/student/jxap.jxaptzxx_rpt.jsp",mapOf("xh" to account,
            "xn" to year.toString(),"xn1" to year.plusYears(1).toString(),"xq" to "0","_xq" to "0"), page)
        return jsonOf("ok" to true,"items" to WzzyCourses.notices(html))
    }
}
