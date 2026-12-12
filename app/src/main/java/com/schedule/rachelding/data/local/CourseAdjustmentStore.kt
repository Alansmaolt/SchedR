package com.schedule.rachelding.data.local

import android.content.Context
import com.schedule.rachelding.data.model.CourseAdjustment
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 调课 / 停课规则的本地存储。
 *
 * 存在 App 私有 filesDir 下的独立 JSON，不走 DataStore，也不进教务缓存：
 *
 *  · 不进教务缓存 —— 缓存每次同步全量覆盖，写进去等于白写；
 *  · 不走 DataStore —— 这类规则会随学期积累，条目数量和结构都可能变，
 *    独立文件更好迁移，出问题也能直接删掉重置。
 */
class CourseAdjustmentStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "course_adjustments.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val serializer = ListSerializer(CourseAdjustment.serializer())

    fun load(): List<CourseAdjustment> = synchronized(LOCK) {
        if (!file.exists()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString(serializer, file.readText()) }
                .getOrDefault(emptyList())
        }
    }

    fun save(list: List<CourseAdjustment>) {
        synchronized(LOCK) {
            runCatching {
                if (list.isEmpty()) {
                    file.delete()
                } else {
                    file.writeText(json.encodeToString(serializer, list))
                }
            }
        }
    }

    /**
     * 新增或替换一条规则。
     *
     * ★ 同一门课 + 同一周只保留一条：停课与调课互斥，后来的替换先前的。
     *   以前允许两条并存，课表渲染时又都画出来 → 出现「已停课」占位和
     *   「调过去的卡」同时存在的怪状。互斥以后只会剩最后那次操作。
     */
    fun upsert(item: CourseAdjustment) {
        synchronized(LOCK) {
            val cur = load()
            val next = cur.filterNot {
                it.courseKey == item.courseKey && it.week == item.week
            } + item
            save(next)
        }
    }

    fun remove(item: CourseAdjustment) {
        synchronized(LOCK) {
            save(
                load().filterNot {
                    it.courseKey == item.courseKey && it.week == item.week && it.kind == item.kind
                },
            )
        }
    }

    /** 某门课的全部调整（用于详情页展示「这门课有哪些周被调整过」）。 */
    fun forCourse(courseKey: String): List<CourseAdjustment> =
        load().filter { it.courseKey == courseKey }.sortedBy { it.week }

    /** 某一周生效的全部调整。 */
    fun forWeek(week: Int): List<CourseAdjustment> =
        load().filter { it.week == week }

    fun clear() {
        synchronized(LOCK) { runCatching { file.delete() } }
    }

    private companion object {
        /**
         * 所有读写串行化：撤销 + 新增会并发跑在 IO 线程，原来的 load→改→save
         * 各自为政、互相覆盖，会出现「删了调课又冒出一条停课」。一把全局锁保证一次只跑一个事务。
         */
        val LOCK = Any()
    }
}
