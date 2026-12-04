package com.schedule.rachelding.data.imports

/**
 * 教务系统类型。
 *
 * 类型清单对着星课程表 starschedule-parser.js 的 11 个 systemId 抄，
 * 每个都带「识别特征」——因为学校名不一定可靠（有的学校换了系统没改名），
 * 真正判断用 URL 特征 + 页面结构。
 */
enum class ImportSystem(
    val id: String,
    val label: String,
    /** 登录页路径提示，用来把用户填的裸域名拼成可登录的地址 */
    val loginHint: String,
    /** 课表页路径提示 */
    val scheduleHint: String,
    val urlFeatures: List<String>,
) {
    ZHENGFANG("zhengfang", "正方", "/jwglxt/xtgl/login_slogin.html", "/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html",
        listOf("/jwglxt/", "/xtgl/", "xsMain.do", "xskbcx")),

    QIANGZHI("qiangzhi", "强智", "/jsxsd/", "/jsxsd/xskb/xskb_list.do",
        listOf("/jsxsd/", "/jsxsd")),

    JINZHI("jinzhi", "金智", "/jwapp/", "/jwapp/sys/wdkb/",
        listOf("/jwapp/", "#/xskcb", "ehall")),

    QINGGUO("ntss", "青果", "/", "/xsgrkbcx!getDataList.action",
        listOf("xsgrkbcx!", "/ntss/", "fc-agenda")),

    EAMS("eams", "EAMS", "/", "/",
        listOf("/eams/", "eams", "urp")),

    CXJW("cxjw", "超星", "/", "/admin/pkgl/xskb/queryKbForXsd",
        listOf("/admin/pkgl", "chaoxing", "xskb")),

    JEDU("jedu", "JEDU", "/", "/",
        listOf("/jedu/", "jedu")),

    CQUPT("cqupt", "重邮", "/kebiao/kb_stu.php", "/kebiao/kb_stu.php",
        listOf("kb_stu.php", "jwzx.cqupt.edu.cn")),

    HUBS("hubs", "HUBS", "/", "/",
        listOf("hubs", "hust")),

    KBAPP("kbapp", "课表", "/jwapp/sys/kbapp/", "/jwapp/sys/kbapp/",
        listOf("/jwapp/sys/kbapp/")),

    OTHER("other", "自研", "/", "/",
        emptyList());

    /** 裸域名 → 可打开的首页 */
    fun homeUrl(domain: String): String {
        val d = domain.trim().trimEnd('/')
        if (d.startsWith("http://") || d.startsWith("https://")) return d
        // 教育网内多数已上 https，但老系统证书经常不对，先走 http
        return "http://$d"
    }

    fun scheduleUrl(domain: String): String {
        val home = homeUrl(domain)
        return when (this) {
            QIANGZHI -> "$home/jsxsd/xskb/xskb_list.do"
            ZHENGFANG -> "$home/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html"
            else -> "$home$scheduleHint"
        }
    }

    companion object {
        fun detect(url: String): ImportSystem {
            val u = url.lowercase()
            for (s in entries) {
                if (s == OTHER) continue
                if (s.urlFeatures.any { u.contains(it.lowercase()) }) return s
            }
            return OTHER
        }

        fun byId(id: String?): ImportSystem =
            entries.firstOrNull { it.id == id } ?: OTHER
    }
}
