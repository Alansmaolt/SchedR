package com.schedule.rachelding.data.local

import android.content.Context
import com.schedule.rachelding.data.model.CachedSchedule
import com.schedule.rachelding.data.model.mergeContiguousCourses
import com.schedule.rachelding.data.TermSpec
import com.schedule.rachelding.data.TermCalculator
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 课表本地缓存（应用私有目录 JSON 文件），保证离线可看、秒开 */
class ScheduleCache(directory: File) {
    constructor(context: Context) : this(context.filesDir)

    private val file: File = File(directory, "schedule_cache.json")
    private val terms = File(directory, "schedule_terms")
    private val json = Json { ignoreUnknownKeys = true }

    private val pattern = Regex("(?:([0-9a-f]{32})_)?([0-9]{4})_([1-3])[.]json")
    private fun CachedSchedule.owner() = courseOwner(baseUrl, student.studentId)
    private fun path(schedule: CachedSchedule) = File(terms, "${schedule.owner()}_${schedule.xnm}_${schedule.term}.json")

    fun save(schedule: CachedSchedule): Boolean = synchronized(lock) {
        val prior = read(path(schedule))
        if (prior != null && prior.fetchedAt > schedule.fetchedAt) return@synchronized false
        val encoded = json.encodeToString(CachedSchedule.serializer(), schedule)
        read(file)?.let { previous ->
            if (!path(previous).exists()) writeAtomically(path(previous), json.encodeToString(CachedSchedule.serializer(), previous))
        }
        val latest = latest(schedule.owner())
        val replace = TermCalculator.shouldReplaceLatest(latest?.let { TermSpec(it.xnm, it.term) },
            TermSpec(schedule.xnm, schedule.term))
        writeAtomically(path(schedule), encoded)
        if (replace) writeAtomically(file, encoded)
        replace
    }

    fun load(settings: AppSettings, term: TermSpec? = null): CachedSchedule? = synchronized(lock) {
        val owner = courseOwner(settings.baseUrl, settings.account)
        if (term == null) return@synchronized latest(owner)
        val suffix = "${term.xnm}_${term.term}.json"
        listOf(File(terms, "${owner}_$suffix"), File(terms, suffix), file).firstNotNullOfOrNull { candidate ->
            read(candidate)?.takeIf { it.owner() == owner && it.xnm == term.xnm && it.term == term.term }
        }
    }

    private fun latest(owner: String): CachedSchedule? {
        val current = read(file)?.takeIf { it.owner() == owner }
        val minimum = current?.let { TermSpec(it.xnm, it.term).rank } ?: -1
        val candidates = terms.listFiles().orEmpty().mapNotNull { path ->
            val groups = pattern.matchEntire(path.name)?.groupValues ?: return@mapNotNull null
            if (groups[1].isNotEmpty() && groups[1] != owner) return@mapNotNull null
            val rank = TermSpec(groups[2].toInt(), groups[3].toInt()).rank
            if (rank < minimum || (rank == minimum && path.lastModified() <= file.lastModified())) null else rank to path
        }.sortedWith(compareByDescending<Pair<Int, File>> { it.first }.thenByDescending { it.second.name.length })
        return candidates.firstNotNullOfOrNull { (rank, path) -> read(path)?.takeIf {
            it.owner() == owner && TermSpec(it.xnm, it.term).rank == rank &&
                (rank > minimum || it.fetchedAt > (current?.fetchedAt ?: 0))
        } } ?: current
    }

    private fun read(target: File): CachedSchedule? = runCatching {
        if (!target.exists()) null else json.decodeFromString(CachedSchedule.serializer(), target.readText())
    }.getOrNull()?.let {
        // 老缓存里同一门课是同一天按单节拆开的，读出来先合并 ——
        // 这样升级后不用重新同步，课表立刻是一整块
        it.copy(courses = it.courses.mergeContiguousCourses())
    }

    private fun writeAtomically(target: File, text: String) {
        target.parentFile?.mkdirs()
        target.replaceTextAtomically(text)
    }

    fun clear(settings: AppSettings) = synchronized(lock) {
        val owner = courseOwner(settings.baseUrl, settings.account)
        (terms.listFiles().orEmpty().filter { pattern.matches(it.name) } + file).forEach {
            if (read(it)?.owner() == owner) it.delete()
        }
    }

    private companion object { val lock = Any() }
}

internal fun courseOwner(baseUrl: String, account: String): String {
    val school = baseUrl.trim().trimEnd('/').lowercase()
    val identity = "${school.length}:$school${account.trim()}"
    return java.util.UUID.nameUUIDFromBytes(identity.toByteArray()).toString().replace("-", "")
}
