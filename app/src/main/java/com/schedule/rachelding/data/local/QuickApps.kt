package com.schedule.rachelding.data.local

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 首页「常用应用」。
 *
 * ── 为什么值得做 ──────────────────────────────────────────────
 * 五个 tab 里真正每天点的就那么两三个，其余的要点进去再点一次。
 * 常用应用把「跨 tab 的两跳」压成一次点击：成绩、考试、U净、调课通知
 * 都能从首屏直达，而且是用户自己排的。
 *
 * ── 只存 id ─────────────────────────────────────────────────
 * 和底栏配置同一套思路：id 稳定，动作由 MainScaffold 解释。
 * 存的是 id 列表，不存页面对象，升级加新入口不会破坏旧配置。
 *
 * 默认常用入口；新增入口时会通过一次性迁移追加到已有自定义列表。
 */
@Serializable
data class QuickAppsConfig(
    val ids: List<String> = DEFAULT_IDS,
) {
    companion object {
        /** 常用应用不设上限（原来 8 个，主人要求无限制） */
        const val MAX = Int.MAX_VALUE

        /** 一屏一行四个，和宫格的视觉节奏一致 */
        const val DEFAULT_COUNT = 4

        val DEFAULT_IDS = listOf(
            QuickAppId.TIMETABLE,
            QuickAppId.GRADES,
            QuickAppId.EXAMS,
            QuickAppId.UJING,
            QuickAppId.HELLOBIKE_SCAN,
        )

        /** 清洗：丢掉未知 id、去重、截断到上限；空则回落到默认 */
        fun sanitize(ids: List<String>): List<String> {
            val seen = LinkedHashSet<String>()
            for (id in ids) {
                // 固定入口 + 好友快捷入口（friend:<id>）都算合法
                if (id in QuickAppId.ALL || QuickAppId.isFriendEntry(id)) seen += id
                if (seen.size >= MAX) break
            }
            return if (seen.isEmpty()) DEFAULT_IDS else seen.toList()
        }
    }
}

/** 常用应用的稳定标识。加新入口时同步补 [label] 与 MainScaffold 的动作分支。 */
object QuickAppId {
    /**
     * 好友快捷入口：`friend:<好友 id>`。
     *
     * 好友是动态数据，不能写进 [ALL] 当固定候选，
     * 所以只约定前缀，昵称与头像由好友列表提供。
     */
    const val FRIEND_PREFIX = "friend:"

    fun friendEntry(friendId: String): String = FRIEND_PREFIX + friendId

    fun isFriendEntry(id: String): Boolean = id.startsWith(FRIEND_PREFIX)

    const val TIMETABLE = "timetable"   // 课程表
    const val GRADES = "grades"         // 成绩
    const val EXAMS = "exams"           // 考试
    const val HOMEWORK = "homework"      // 学习通作业
    const val UJING = "ujing"           // U净
    const val BACK_HOME = "back_home"   // 回家
    const val NOTICES = "notices"       // 调课通知
    const val FRIENDS = "friends"       // 好友课表 / 共同空闲
    const val POWER = "power"           // 电费（照明 + 空调余额）
    const val SEAT = "seat"             // 座位预约（学习通）
    // 快递：4 个取件入口（拼多多/淘宝身份码与待取）并成这一个，内含多平台身份码与包裹聚合
    const val EXPRESS = "express"
    /** 空闲教室（教务受保护页，WebView 打开） */
    const val FREE_CLASSROOM = "free_classroom"
    /** 校园外卖柜取件 */
    const val MEAL_LOCKER = "meal_locker"
    /** 哈啰单车：扫码开锁 / 骑行 / 还车 */
    const val HELLOBIKE = "hellobike"
    /** 直接打开哈啰扫码骑车 */
    const val HELLOBIKE_SCAN = "hellobike_scan"

    val ALL = listOf(
        TIMETABLE, GRADES, EXAMS, HOMEWORK, UJING, POWER, SEAT, BACK_HOME, NOTICES, FRIENDS,
        EXPRESS, FREE_CLASSROOM, MEAL_LOCKER, HELLOBIKE, HELLOBIKE_SCAN,
    )

    fun label(id: String): String {
        if (isFriendEntry(id)) return "好友"
        return when (id) {
            TIMETABLE -> "课程表"
            GRADES -> "成绩"
            EXAMS -> "考试"
            HOMEWORK -> "作业"
            UJING -> "U净"
            BACK_HOME -> "回家"
            NOTICES -> "调课通知"
            FRIENDS -> "好友课表"
            POWER -> "电费"
            SEAT -> "座位预约"
            EXPRESS -> "快递"
            FREE_CLASSROOM -> "空闲教室"
            MEAL_LOCKER -> "外卖柜"
            HELLOBIKE -> "哈啰"
            HELLOBIKE_SCAN -> "扫码骑车"
            else -> id
        }
    }
}

/** 常用应用的本地存储（files/quick_apps.json） */
class QuickAppsStore(
    context: Context,
    /** 存储文件名：首页「常用应用」= quick_apps.json；底栏抽屉「常用功能」= quick_panel_apps.json（两边互不影响） */
    fileName: String = "quick_apps.json",
) {

    private val file = File(context.applicationContext.filesDir, fileName)
    private val scanShortcutMigration = File(context.applicationContext.filesDir, "${fileName}.scan_v1_migrated")

    fun exists(): Boolean = file.exists()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Synchronized
    fun load(): QuickAppsConfig {
        val loaded = if (!file.exists()) QuickAppsConfig() else runCatching {
            QuickAppsConfig(QuickAppsConfig.sanitize(json.decodeFromString<QuickAppsConfig>(file.readText()).ids))
        }.getOrElse { return QuickAppsConfig() }
        // 老用户保留自己的排序与选择，只追加一次新入口；之后用户仍可在编辑里移除。
        val migrateExisting = file.exists() && !scanShortcutMigration.exists()
        val ids = QuickAppsConfig.sanitize(
            loaded.ids + if (migrateExisting) listOf(QuickAppId.HELLOBIKE_SCAN) else emptyList()
        )
        if (migrateExisting) save(ids)
        return QuickAppsConfig(ids)
    }

    @Synchronized
    fun save(ids: List<String>) {
        runCatching {
            val fixed = QuickAppsConfig(QuickAppsConfig.sanitize(ids))
            file.replaceTextAtomically(json.encodeToString(fixed))
            scanShortcutMigration.replaceTextAtomically("1")
        }
    }
}
