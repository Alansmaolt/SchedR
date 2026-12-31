package com.schedule.rachelding.data.backup

import com.schedule.rachelding.data.local.StudyNote
import com.schedule.rachelding.data.local.courseOwner
import com.schedule.rachelding.data.local.mapPictures
import com.schedule.rachelding.data.model.CachedSchedule
import com.schedule.rachelding.data.model.CourseNote
import java.io.File
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

internal object ArchiveIO {
    const val LIMIT = 512L * 1024 * 1024
    const val IMPORT_LIMIT = LIMIT + 16L * 1024 * 1024

    fun copy(input: InputStream, output: OutputStream, limit: Long, entry: ZipEntry? = null): Long {
        val crc = if (entry != null) CRC32() else null
        val buffer = ByteArray(32 * 1024)
        var count = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            count += n
            check(count <= limit) { "备份超出容量限制，操作已取消" }
            output.write(buffer, 0, n)
            crc?.update(buffer, 0, n)
        }
        if (entry != null) check(count == entry.size && crc?.value == entry.crc) { "文件校验失败" }
        return count
    }

    fun manifest(zip: ZipFile, entry: ZipEntry): String {
        val bytes = java.io.ByteArrayOutputStream()
        zip.getInputStream(entry).use { copy(it, bytes, 128L * 1024, entry) }
        return bytes.toString("UTF-8")
    }

    /** 整包解压、校验结束后才开始写回。暂存区与目标同属应用数据分区。 */
    fun restore(
        zip: ZipFile, files: File, prefs: File, scratch: File, expected: Int, validateOnly: Boolean = false,
        includeAccounts: Boolean = true, hasCustomBackdrop: Boolean = false, preview: (String) -> Unit = {},
        beforeCommit: () -> Unit,
    ): Int {
        check(expected in 1..50000 && zip.size() <= 50001) { "备份文件数无效" }
        val dir = Files.createTempDirectory(scratch.toPath(), "restore-").toFile()
        try {
            val pending = linkedMapOf<File, File>()
            var count = 0
            var total = 0L
            for (entry in zip.entries()) {
                if (entry.isDirectory || entry.name == "manifest.json") continue
                count++
                val path = entry.name.replace('\\', '/')
                check(path.split('/').none { it == ".." || it == "." || it.isEmpty() }) { "无效文件名" }
                if (!BackupPolicy.include(path, includeAccounts)) continue
                val target = if (path.startsWith("sp/")) {
                    val name = path.removePrefix("sp/")
                    check('/' !in name && name.endsWith(".xml")) { "无效的偏好设置文件" }
                    File(prefs.canonicalFile, name)
                } else File(files.canonicalFile, path)
                check(target.canonicalFile == target.absoluteFile && (!target.exists() || target.isFile) &&
                    target !in pending) { "文件位置冲突" }
                val staged = File(dir, "new-$count")
                staged.outputStream().use { out ->
                    total += zip.getInputStream(entry).use { copy(it, out, LIMIT - total, entry) }
                    if (!validateOnly) out.fd.sync()
                }
                pending[target] = staged
            }
            check(count == expected && pending.isNotEmpty()) { "备份文件数与清单不一致或内容为空" }
            val root = files.canonicalFile
            val terms = File(root, "schedule_terms")
            val latest = File(root, "schedule_cache.json")
            val json = Json { ignoreUnknownKeys = true }
            val owners = mutableSetOf<String>()
            val semesters = sortedSetOf<String>()
            fun parse(source: File): CachedSchedule {
                check(source.length() <= 32L * 1024 * 1024) { "单个课表过大" }
                return json.decodeFromString(CachedSchedule.serializer(), source.readText())
            }
            fun CachedSchedule.owner() = courseOwner(baseUrl, student.studentId)
            for ((target, staged) in pending.toMap()) {
                if (target != latest && target.parentFile != terms) continue
                val data = parse(staged)
                val suffix = "${data.xnm}_${data.term}.json"
                val scoped = File(terms, "${data.owner()}_$suffix")
                check(data.xnm in 1900..2999 && data.term in 1..3 &&
                    (target == latest || target.name == suffix || target == scoped)) { "备份中的课表学期无效" }
                owners += data.owner()
                semesters += "${data.xnm} 学年第 ${data.term} 学期"
                // 旧版无归属文件也恢复为分账号的正式名，避免覆盖其他人的同学期文件。
                if (target != latest && target != scoped) {
                    check(scoped.canonicalFile == scoped && (!scoped.exists() || scoped.isFile))
                    pending.remove(target)
                    val previous = pending[scoped]
                    if (previous == null || parse(previous).fetchedAt < data.fetchedAt) pending[scoped] = staged
                }
            }
            val obsolete = mutableListOf<File>()
            var kept = 0
            if (owners.isNotEmpty()) {
                check(terms.canonicalFile == terms && latest.canonicalFile == latest)
                val local = if (!terms.exists()) emptyList() else checkNotNull(terms.listFiles()).filter {
                    it.isFile && BackupPolicy.dataOnly("schedule_terms/${it.name}")
                }
                for (path in local + latest) {
                    if (!path.isFile || path.canonicalFile != path) continue
                    val owner = runCatching { parse(path).owner() }.getOrNull()
                    if (owner in owners) {
                        if (path !in pending) obsolete += path
                    } else {
                        kept++
                        if (path == latest) pending.remove(latest)?.let { staged ->
                            val data = parse(staged)
                            val scoped = File(terms, "${data.owner()}_${data.xnm}_${data.term}.json")
                            check(scoped.canonicalFile == scoped && (!scoped.exists() || scoped.isFile))
                            if (pending[scoped]?.let { parse(it).fetchedAt > data.fetchedAt } != true) pending[scoped] = staged
                        }
                    }
                }
            }
            val pictures = mutableSetOf<String>()
            pending[File(root, "course_notes.json")]?.let { staged ->
                check(staged.length() <= 32L * 1024 * 1024) { "课程笔记过大" }
                val serializer = ListSerializer(CourseNote.serializer())
                val notes = json.decodeFromString(serializer, staged.readText()).map { it.mapPictures() }
                notes.forEach { pictures.addAll(it.images) }
                staged.writeText(json.encodeToString(serializer, notes))
            }
            pending[File(root, "study_notes.json")]?.let { staged ->
                check(staged.length() <= 32L * 1024 * 1024) { "学习笔记过大" }
                val serializer = ListSerializer(StudyNote.serializer())
                val notes = json.decodeFromString(serializer, staged.readText()).map { it.mapPictures() }
                notes.forEach { pictures.addAll(it.allImages + it.images) }
                staged.writeText(json.encodeToString(serializer, notes))
            }
            val missing = pictures.count { name ->
                !BackupPolicy.dataOnly(name) || File(root, name).let { it !in pending && !it.isFile }
            }
            val overwritten = pending.keys.count { it.exists() }
            preview(buildString {
                append("新增 ${pending.size - overwritten} 个，覆盖 $overwritten 个。")
                if (semesters.isNotEmpty()) {
                    append("恢复 ${semesters.joinToString("、", limit = 6)}。移除同账号旧课表 ${obsolete.size} 份，保留其他课表 $kept 份。")
                }
                append("其余未列入备份的数据保留。")
                if (missing > 0) append("缺少 $missing 张笔记图片，文字仍会恢复。")
                if (includeAccounts && hasCustomBackdrop && File(root, "backdrop_custom.img") !in pending) {
                    append("备份中缺少自定义背景，可能需要重新选择图片。")
                }
            })
            if (validateOnly) return pending.size
            beforeCommit()
            commit(pending, dir, obsolete)
            return pending.size
        } finally {
            if (!File(dir, JOURNAL).exists()) dir.deleteRecursively()
        }
    }

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private const val JOURNAL = "rollback.bin"

    /** 所有旧值备好之后才发布日志。进程退出后，下一次初始化先完成回退。 */
    internal fun commit(pending: Map<File, File>, dir: File, obsolete: List<File> = emptyList()) {
        val targets = (pending.keys + obsolete).distinct()
        val tmp = File(dir, "rollback.part")
        tmp.outputStream().use { raw ->
            val log = DataOutputStream(raw.buffered())
            log.writeInt(targets.size)
            targets.forEachIndexed { index, file ->
                val parent = checkNotNull(file.parentFile)
                check(parent.isDirectory || parent.mkdirs()) { "无法创建恢复目录" }
                val exists = file.exists()
                if (exists) File(dir, "old-$index").outputStream().use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    out.fd.sync()
                }
                log.writeUTF(file.absolutePath)
                log.writeBoolean(exists)
            }
            log.flush()
            raw.fd.sync()
        }
        val journal = File(dir, JOURNAL)
        move(tmp, journal)
        try {
            for (target in obsolete) check(target.delete()) { "无法替换旧学期" }
            for ((target, staged) in pending) move(staged, target)
            check(journal.delete()) { "无法确认恢复完成" }
        } catch (failure: Exception) {
            rollback(dir)
            throw failure
        }
    }

    private fun rollback(dir: File) {
        val journal = File(dir, JOURNAL)
        DataInputStream(journal.inputStream().buffered()).use { input ->
            val count = input.readInt()
            check(count >= 0)
            repeat(count) { index ->
                val target = File(input.readUTF())
                val existed = input.readBoolean()
                val prior = File(dir, "old-$index")
                // 已移回的文件无需重做，允许回退过程中再次中断。
                if (existed && prior.isFile) move(prior, target)
                else if (!existed) Files.deleteIfExists(target.toPath())
                else check(target.isFile) { "回退文件缺失" }
            }
        }
        check(journal.delete())
    }

    fun recover(scratch: File): Boolean {
        var rolledBack = false
        scratch.listFiles().orEmpty().filter {
            it.isDirectory && it.name.matches(Regex("restore-[0-9]+")) && !Files.isSymbolicLink(it.toPath())
        }.forEach { dir ->
            if (File(dir, JOURNAL).isFile) {
                rollback(dir)
                rolledBack = true
            }
            dir.deleteRecursively()
        }
        return rolledBack
    }
}
