package com.schedule.rachelding.data

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.security.MessageDigest

internal fun String.legacyMd5(): String = MessageDigest.getInstance("MD5")
    .digest(toByteArray()).joinToString("") { "%02x".format(it) }

/** Normal user-initiated sign-in. The displayed image and the form belong to the same client. */
internal class UrpClient(private val http: SchoolHttp) {
    private val index = "/student/courseSelect/thisSemesterCurriculum/index"
    private val classroom = "/student/teachingResources/freeClassroom"
    private var pendingToken: String? = null
    @Volatile var lastResult = ""
        private set

    @Synchronized fun clear() {
        pendingToken = null
        lastResult = ""
        http.clear()
    }

    @Synchronized fun captcha(): ByteArray {
        clear()
        val image = http.request("/img/captcha.jpg",ref="/login",follow=false).use {
            check(it.isSuccessful && it.header("Content-Type").orEmpty().startsWith("image/")) { "验证码加载失败" }
            requireNotNull(it.body?.bytes()?.takeIf { bytes -> bytes.isNotEmpty() })
        }
        val login = Jsoup.parse(http.text("/login", publicPage=true))
        pendingToken = login.selectFirst("#tokenValue, input[name=tokenValue]")?.attr("value").orEmpty()
        return image
    }

    @Synchronized fun login(account: String, password: String, captcha: String) {
        val token = pendingToken ?: throw LoginRequired()
        if (captcha.isBlank()) throw LoginRequired()
        pendingToken = null
        val form = mapOf("j_username" to account.trim(), "lang" to "zh", "tokenValue" to token,
            "j_captcha" to captcha.trim(), "j_password" to
                ((password+"{Urp602019}").legacyMd5().legacyMd5()+"*"+password.legacyMd5().legacyMd5()))
        http.request("/j_spring_security_check", form, "/login", follow=false).use {
            val location = it.header("Location").orEmpty()
            val body = it.body?.string().orEmpty()
            lastResult = "教务登录 HTTP " + it.code
            when {
                "badCaptcha" in location || "badCaptcha" in body -> error("验证码错误，请重新输入")
                "badCredentials" in location || "badCredentials" in body -> error("学号或密码错误")
                !it.isSuccessful && !it.isRedirect -> error(lastResult)
                "/login" in location || "j_spring_security_check" in body -> error("登录未通过，请刷新验证码")
            }
        }
        http.text(index)
        http.commit()
        check(http.signedIn()) { "登录未建立有效会话" }
    }

    @Synchronized fun alive(probe: Boolean): Boolean {
        if (!http.signedIn()) return false
        if (probe) try { http.text("$classroom/index") } catch (_: LoginRequired) {
            clear()
            return false
        }
        return true
    }

    @Synchronized fun schedule(account: String, password: String, code: String): JSONObject {
        if (code.isBlank()) throw LoginRequired()
        login(account,password,code)
        val source = JSONObject(http.text(SCHEDULE, ref=index,ajax=true))
        return jsonOf("username" to account, "class_name" to "", "term_start" to "",
            "urp_schedule" to source, "backend" to "urp")
    }

    @Synchronized fun page(path: String): String {
        if (!http.signedIn()) throw LoginRequired()
        return http.text(http.resolve(path).toString())
    }

    @Synchronized fun report(exam: Boolean): String {
        if (!http.signedIn()) throw LoginRequired()
        val pages = if (exam) listOf("/student/examinationManagement/examPlan/index")
            else listOf("allPassingScores","schemeScores","thisTermScores").map {
                "/student/integratedQuery/scoreQuery/$it/index"
            }
        var parsed = JSONArray()
        var empty = false
        var failure: Exception? = null
        for (path in pages) {
            try {
                val html = http.text(path, report = true)
                val callback = Regex("""["'](/student/integratedQuery/scoreQuery/[^"']*?/callback[^"']*)["']""")
                    .find(html)?.groupValues?.get(1)
                val content = if (!exam && callback != null) http.text(callback, ref = path, ajax = true, report = true) else html
                parsed = SchoolReports.urp(content, exam)
                if (parsed.length() > 0) break
                if (SchoolReports.confirmedEmpty(content, exam)) empty = true
                else failure = SchoolReports.failure(content)
            } catch (e: LoginRequired) { throw e }
              catch (e: Exception) { failure = e }
        }
        if (parsed.length() == 0 && (!empty || failure != null)) throw failure ?: IllegalStateException("无法识别教务报表，已保留本地数据")
        return jsonOf("items" to parsed, "note" to if (parsed.length()==0) "暂无记录" else "",
            "fetched_at" to System.currentTimeMillis()).toString()
    }

    @Synchronized fun buildings(campus: String): List<UrpRepository.FreeBuildingRef> {
        if (!http.signedIn()) throw LoginRequired()
        val url = http.resolve(http.base+"$classroom/queryCodeTeaBuildingList").newBuilder()
            .addQueryParameter("xqh",campus).build()
        return JSONArray(http.text(url.toString(), ref="$classroom/index", ajax=true)).objects().mapNotNull {
            val no = it.optJSONObject("id")?.field("teachingBuildingNumber").orEmpty()
            if (no.isBlank()) null else UrpRepository.FreeBuildingRef(no,it.field("teachingBuildingName"))
        }.distinctBy { it.no }
    }

    // 校区选择与结果查询必须在同一临界区，不能让另一个筛选请求插队。
    @Synchronized fun rooms(campus: String, name: String, sections: String, day: Int, building: String): String {
        if (!http.signedIn()) throw LoginRequired()
        require(Regex("""\d+(,\d+)*""").matches(sections))
        val ref = "$classroom/index"
        val position = campus.trim()+"_"+building.trim().ifEmpty { "n" }
        if (campus.isNotBlank()) http.text("$classroom/today",mapOf("position" to position,"xqm" to name),ref)
        val obj = JSONObject(http.text("$classroom/today/$sections?dayplus=$day",ref=ref,ajax=true))
        check(obj.optJSONArray("spareroomObjList") != null) { "教室数据格式异常" }
        val actual = obj.field("curxqm")
        if (name.isNotEmpty() && actual.isNotEmpty() && !actual.contains(name) && !name.contains(actual))
            error("教务返回的校区与选择不符，请刷新")
        return obj.toString()
    }

    companion object {
        const val SCHEDULE = "/student/courseSelect/thisSemesterCurriculum/ajaxStudentSchedule/callback"
    }
}
