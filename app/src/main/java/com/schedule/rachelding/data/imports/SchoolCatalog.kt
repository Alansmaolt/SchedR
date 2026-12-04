package com.schedule.rachelding.data.imports

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 学校库。
 *
 * 数据来源：星课程表公开接口
 *   /api/v1/timetable/school-list  → 2980 所学校名
 *   /api/v1/timetable/school-wall  → 有教务入口的学校（含 domain / uid）
 * 已合并成 assets/schools.json，首次读入后常驻内存。
 *
 * 字段刻意用单字母，2980 条压到 ~120KB；n=名称 d=域名 l=首字母 u=星课程表的规则 uid。
 */
@Serializable
data class SchoolEntry(
    val n: String,
    val d: String = "",
    val l: String = "#",
    val u: String = "",
) {
    /** 从域名猜教务系统，猜不出就是「自研」 */
    val system: ImportSystem
        get() {
            val x = d.lowercase()
            return when {
                x.isEmpty() -> ImportSystem.OTHER
                x.contains("jwglxt") || x.contains("xtgl") -> ImportSystem.ZHENGFANG
                x.contains("jsxsd") -> ImportSystem.QIANGZHI
                x.contains("jwapp") || x.contains("ehall") -> ImportSystem.JINZHI
                x.contains("eams") || x.contains("urp") -> ImportSystem.EAMS
                x.contains("kebiao") || x.contains("kb_stu") -> ImportSystem.CQUPT
                else -> ImportSystem.OTHER
            }
        }

    val hasDomain: Boolean get() = d.isNotBlank()
}

class SchoolCatalog(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    val all: List<SchoolEntry> by lazy {
        runCatching {
            context.assets.open("schools.json").bufferedReader().use { r ->
                json.decodeFromString<List<SchoolEntry>>(r.readText())
            }
        }.getOrDefault(emptyList())
    }

    /** 按首字母分组，A..Z 顺序，`#` 垫底；只有有学校的字母才出现 */
    val sections: List<Pair<String, List<SchoolEntry>>> by lazy {
        all.groupBy { it.l.ifBlank { "#" } }
            .toSortedMap(compareBy({ it == "#" }, { it }))
            .map { (k, v) -> k to v.sortedBy { it.n } }
    }

    val letters: List<String> by lazy { sections.map { it.first } }

    fun search(q: String): List<SchoolEntry> {
        val key = q.trim()
        if (key.isEmpty()) return emptyList()
        return all.asSequence()
            .filter { it.n.contains(key, ignoreCase = true) || it.d.contains(key, ignoreCase = true) }
            .take(60)
            .toList()
    }

    fun find(name: String): SchoolEntry? = all.firstOrNull { it.n == name }
}

/** 最近使用的学校名，最多 6 条，先进先出 */
class RecentSchools(private val context: Context) {
    private val sp = context.getSharedPreferences("import_recent_schools", Context.MODE_PRIVATE)

    fun list(): List<String> =
        sp.getString("names", "")?.split('\u0001')?.filter { it.isNotBlank() } ?: emptyList()

    fun push(name: String) {
        val cur = list().toMutableList()
        cur.remove(name)
        cur.add(0, name)
        while (cur.size > 6) cur.removeAt(cur.size - 1)
        sp.edit().putString("names", cur.joinToString("\u0001")).apply()
    }
}
