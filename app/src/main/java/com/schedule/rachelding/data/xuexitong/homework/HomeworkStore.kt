package com.schedule.rachelding.data.xuexitong.homework

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 作业快照的本地缓存。
 *
 * 只缓存「列表 + 汇总」，不缓存作答页 HTML —— HTML 体积大且带签名，
 * 存下来既占地方又容易过期误导人。作答页每次现拉，失败时给明确错误。
 *
 * 用 org.json 手写而不是 @Serializable：模型里含 `List<Pair<String,String>>`，
 * 序列化器对它支持不好，手写一份反而更省事、也更好排查。
 */
class HomeworkStore(context: Context) {
    private val owner = com.schedule.rachelding.data.xuexitong.XuexitongStore(context)
    val scope = owner.homeworkScope()
    fun current() = scope == owner.homeworkScope()
    private val snapshotKey get() = "${KEY_SNAPSHOT}_$scope"
    private val prefs = context.getSharedPreferences("xxt_homework", Context.MODE_PRIVATE)
    fun clearSnapshot() = prefs.edit().remove(snapshotKey).remove(KEY_SNAPSHOT).commit()

    fun saveSnapshot(snapshot: HomeworkSnapshot): Boolean {
        if (!current() || scope.isBlank() || snapshot.error != HomeworkError.NONE) return false
        val root = JSONObject().put("owner", scope)
        root.put("fetchedAt", snapshot.fetchedAt)
        val summary = JSONObject()
            .put("courseCount", snapshot.summary.courseCount)
            .put("todoCount", snapshot.summary.todoCount)
            .put("todayCount", snapshot.summary.todayCount)
            .put("doneCount", snapshot.summary.doneCount)
            .put("expiredCount", snapshot.summary.expiredCount)
            .put("nearestMinutes", snapshot.summary.nearestMinutes)
        root.put("summary", summary)
        val arr = JSONArray()
        snapshot.items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("key", item.key)
                    .put("name", item.name)
                    .put("courseName", item.courseName)
                    .put("courseId", item.courseId)
                    .put("classId", item.classId)
                    .put("workId", item.workId)
                    .put("encTask", item.encTask)
                    .put("cpi", item.cpi)
                    .put("answerId", item.answerId)
                    .put("statusText", item.statusText)
                    .put("leftText", item.leftText)
                    .put("isDone", item.isDone)
                    .put("isClosed", item.isClosed)
                    .put("leftMinutes", item.leftMinutes)
                    .put("deadlineAt", if (item.leftMinutes in 1 until Int.MAX_VALUE) snapshot.fetchedAt + item.leftMinutes * 60_000L else 0L)
                    .put("kind", item.kind.name)
                    .put("href", item.href),
            )
        }
        root.put("items", arr)
        if (!current()) return false
        val ok = prefs.edit().putString(snapshotKey, root.toString()).remove(KEY_SNAPSHOT).commit()
        if (!ok) prefs.edit().remove(snapshotKey).apply()
        return ok
    }

    fun loadSnapshot(maxAgeMs: Long = TTL_MS): HomeworkSnapshot? {
        val raw = prefs.getString(snapshotKey, null) ?: prefs.getString(KEY_SNAPSHOT, null) ?: return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (scope.isBlank() || !current() || root.optString("owner") != scope) return null
        val at = root.optLong("fetchedAt", 0L)
        if (at <= 0L) return null
        val elapsed = System.currentTimeMillis() - at
        if (elapsed !in 0L..maxAgeMs) return null

        val items = ArrayList<HomeworkItem>()
        val arr = root.optJSONArray("items") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val original = o.optInt("leftMinutes", Int.MAX_VALUE)
            val deadline = o.optLong("deadlineAt", if (original in 1 until Int.MAX_VALUE) at + original * 60_000L else 0L)
            val left = if (deadline > 0) ((deadline - (at + elapsed) + 59_999L) / 60_000L)
                .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt() else original
            items += HomeworkItem(
                key = o.optString("key"),
                name = o.optString("name"),
                courseName = o.optString("courseName"),
                courseId = o.optString("courseId"),
                classId = o.optString("classId"),
                workId = o.optString("workId"),
                encTask = o.optString("encTask"),
                cpi = o.optString("cpi"),
                answerId = o.optString("answerId"),
                statusText = o.optString("statusText"),
                leftText = if (left == original) o.optString("leftText") else if (left == 0) "已截止" else "约剩 $left 分钟",
                isDone = o.optBoolean("isDone"),
                isClosed = o.optBoolean("isClosed") || left == 0,
                leftMinutes = left,
                kind = runCatching { HomeworkKind.valueOf(o.optString("kind")) }
                    .getOrDefault(HomeworkKind.HOMEWORK),
                href = o.optString("href"),
            )
        }
        return HomeworkSnapshot(
            items = items,
            summary = summarizeHomework(items),
            fetchedAt = at,
            fromCache = true,
        )
    }

    fun clear() = clearSnapshot()

    companion object {
        private const val KEY_SNAPSHOT = "snapshot_v1"

        /** 列表缓存 6 小时：作业状态变化不会比老师发新作业更快。 */
        const val TTL_MS = 6L * 60 * 60 * 1000
    }
}

/**
 * 一次刷新结果。
 *
 * [error] 不是 null 时 [items] 可能是上一次的缓存（[fromCache] = true），
 * UI 应当「显示旧数据 + 顶部提示」，而不是清空成白屏。
 */
data class HomeworkSnapshot(
    val items: List<HomeworkItem> = emptyList(),
    /** 命中 9010 时带出来的验证码挑战；UI 原地弹验证。 */
    val captcha: CaptchaChallenge? = null,
    val summary: HomeworkSummary = HomeworkSummary(),
    val error: HomeworkError = HomeworkError.NONE,
    val message: String = "",
    val detail: String = "",
    val fetchedAt: Long = 0L,
    val fromCache: Boolean = false,
    val remainingCourses: Int = 0,
) {
    val hasItems: Boolean get() = items.isNotEmpty()
}
