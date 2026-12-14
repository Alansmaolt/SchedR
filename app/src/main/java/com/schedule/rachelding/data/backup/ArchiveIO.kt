package com.schedule.rachelding.data.backup

import java.io.File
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
        zip: ZipFile, files: File, prefs: File, scratch: File, expected: Int,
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
                if (BackupPolicy.skip(path) || path.startsWith("backups/")) continue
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
                }
                pending[target] = staged
            }
            check(count == expected && pending.isNotEmpty()) { "备份文件数与清单不一致或内容为空" }
            beforeCommit()
            commit(pending, dir)
            return pending.size
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    internal fun commit(pending: Map<File, File>, dir: File) {
        // 预先复制旧值。复制阶段即使空间不足，也不影响正在使用的数据。
        val old = pending.keys.withIndex().associate { (i, file) ->
            val parent = checkNotNull(file.parentFile)
            check(parent.isDirectory || parent.mkdirs()) { "无法创建恢复目录" }
            file to if (file.exists()) file.copyTo(File(dir, "old-$i")) else null
        }
        val changed = mutableListOf<File>()
        try {
            for ((target, staged) in pending) {
                move(staged, target)
                changed += target
            }
        } catch (failure: Exception) {
            var failed = false
            for (target in changed.asReversed()) {
                runCatching {
                    val previous = old[target]
                    if (previous != null) move(previous, target) else check(target.delete())
                }.onFailure { failed = true }
            }
            check(!failed) { "部分文件无法回退，请用恢复前的安全备份还原" }
            throw failure
        }
    }
}
