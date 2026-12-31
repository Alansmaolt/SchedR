package com.schedule.rachelding.data

import java.io.File
import java.nio.file.Files

/** 只统计应用自己的文件，清理范围比统计范围小。 */
internal class StoragePolicy(private val files: File, private val cache: File) {
    data class Usage(
        val other: Long, val backups: Long, val images: Long,
        val work: Long, val temporary: Long, val legacy: Long,
    ) {
        val reclaimable get() = work + temporary + legacy
        val total get() = other + backups + images + reclaimable
    }

    private fun regular(root: File) = root.walkTopDown()
        .onEnter { !Files.isSymbolicLink(it.toPath()) }
        .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }

    private fun temporary(file: File, now: Long): Boolean {
        val name = file.name
        if (file.parentFile == files && (name == "server_info_cache.json" ||
                name.startsWith("free_classroom_cache_") && name.endsWith(".json"))) return true
        if (now - file.lastModified() < 86_400_000L) return false
        return (file.parentFile == File(files, "study_notes") && name.endsWith(".part") &&
            (name.startsWith("import-") || name.startsWith("note-save-"))) ||
            (file.parentFile == File(files, "backups") && name.startsWith("snapshot-") && name.endsWith(".part")) ||
            (file.parentFile == cache && name.startsWith("import_backup-") && name.endsWith(".zip"))
    }

    private fun removable(file: File, now: Long): Boolean =
        file.startsWith(File(files, "chaquopy")) || file.startsWith(File(cache, "chaquopy")) ||
            temporary(file, now)

    fun scan(now: Long = System.currentTimeMillis()): Usage {
        var backups = 0L
        var images = 0L
        var work = 0L
        var temp = 0L
        var legacy = 0L
        var other = 0L
        for (f in regular(files) + regular(cache)) {
            val bytes = f.length()
            when {
                temporary(f, now) -> temp += bytes
                removable(f, now) -> legacy += bytes
                f.startsWith(File(files, "backups")) -> backups += bytes
                f.startsWith(File(files, "study_notes")) || f.startsWith(File(files, "notes")) -> images += bytes
                isWorkFile(f) -> work += bytes
                else -> other += bytes
            }
        }
        return Usage(other, backups, images, work, temp, legacy)
    }

    fun cleanTemporary(now: Long = System.currentTimeMillis()) {
        (regular(files) + regular(cache)).filter { removable(it, now) }.forEach { it.delete() }
    }

    private fun isWorkFile(file: File) = file.parentFile == File(files, "work_cache") &&
        file.extension == "json"

    // 作业缓存先按过期时间清理，再从最旧的开始清到上限。
    fun pruneWork(now: Long, maxAge: Long, budget: Long = 16L * 1024 * 1024): Set<String> {
        val entries = regular(File(files, "work_cache")).filter(::isWorkFile)
            .sortedByDescending { it.lastModified() }
        var remaining = budget
        val retained = mutableSetOf<String>()
        for (f in entries) {
            val size = f.length()
            if ((budget == 0L || now - f.lastModified() > maxAge || size > remaining) && f.delete()) continue
            retained += f.nameWithoutExtension
            remaining -= size
        }
        return retained
    }
}
