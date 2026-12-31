package com.schedule.rachelding.data.backup

import android.content.ClipData
import android.content.Context
import com.schedule.rachelding.data.local.replaceTextAtomically
import android.content.Intent
import androidx.core.content.FileProvider
import com.schedule.rachelding.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** 手动与自动备份共用文件清单，恢复在下一次存储初始化之前提交。 */
class BackupManager(private val context: Context) {

    companion object {
        /** 备份包格式版本。加字段不用动它，改语义才需要 +1 */
        const val SCHEMA_VERSION = 1

        private const val DIR_NAME = "backups"
        private const val MANIFEST = "manifest.json"
        private const val META_FILE = "backup_meta.json"
        /** 最多留几份，超了从最旧的删 */
        const val KEEP = BackupPolicy.KEEP
        /** 自动备份间隔 */
        private const val AUTO_INTERVAL_MS = 24L * 60 * 60 * 1000

        private val archiveLock = Mutex()
        @Volatile private var startupProblem: String? = null

        fun formatTime(ms: Long): String =
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(ms))

        fun formatSize(bytes: Long): String = when {
            bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
            bytes >= 1024 -> "%d KB".format(bytes / 1024)
            else -> "$bytes B"
        }
    }

    /** 列表项：名称、时间、大小、来源版本、是否含账户 */
    data class Entry(
        val file: File,
        val createdAt: Long,
        val sizeBytes: Long,
        val appVersion: String,
        val schemaVersion: Int,
        val fileCount: Int,
        val includesAccounts: Boolean,
        val auto: Boolean,
    ) {
        val title: String get() = if (auto) "自动备份" else "手动备份"
    }

    data class Result(val ok: Boolean, val message: String, val needRestart: Boolean = false, val review: File? = null)

    private val dir: File get() = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    // ── 读列表 ────────────────────────────────────────────────────────────

    fun list(): List<Entry> = dir.listFiles { f -> f.isFile && f.name.endsWith(".zip") }
        ?.mapNotNull { readEntry(it) }
        ?.sortedByDescending { it.createdAt }
        .orEmpty()

    private fun readEntry(file: File): Entry? = runCatching {
        ZipFile(file).use { zip ->
            val e = zip.getEntry(MANIFEST) ?: return@use null
            val o = JSONObject(ArchiveIO.manifest(zip, e))
            Entry(
                file = file,
                createdAt = o.optLong("createdAt", file.lastModified()),
                sizeBytes = file.length(),
                appVersion = o.optString("appVersionName"),
                schemaVersion = o.optInt("schemaVersion", 0),
                fileCount = o.optInt("fileCount", 0),
                includesAccounts = o.optBoolean("includesAccounts", true),
                auto = o.optBoolean("auto", false),
            )
        }
    }.getOrNull()

    // ── 备份 ──────────────────────────────────────────────────────────────

    /**
     * 生成一份备份。
     *
     * @param auto           自动备份（名称前缀 auto-，界面上单独标记）
     * @param includeAccounts 是否包含 files/datastore（设置、教务/学习通/U净的登录态）
     */
    suspend fun create(auto: Boolean = false, includeAccounts: Boolean? = null): Result =
        withContext(Dispatchers.IO) {
            archiveLock.withLock { createCurrent(auto, includeAccounts ?: readIncludeAccounts()) }
        }

    // 仅常规备份读取设置。启动前的安全副本不能提前打开 DataStore。
    private suspend fun createCurrent(auto: Boolean, includeAccounts: Boolean): Result {
        val backdrop = if (!includeAccounts) false else try {
            com.schedule.rachelding.data.local.SettingsStore(context).first().customBackdropPath.isNotBlank()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result(false, "无法读取外观设置，已取消备份")
        }
        return createLocked(auto, includeAccounts, hasCustomBackdrop = backdrop)
    }

    private fun createLocked(
        auto: Boolean, includeAccounts: Boolean, rotate: Boolean = true, hasCustomBackdrop: Boolean? = null,
    ): Result =
        runCatching {
            var count = 0
            var total = 0L
            val out = BackupPolicy.publish(dir, auto, System.currentTimeMillis()) { tmp ->
                ZipOutputStream(tmp.outputStream().buffered()).use { zos ->
                    collect(includeAccounts).forEach { (rel, file) ->
                        check(count < 50000) { "备份文件数过多，已取消" }
                        zos.putNextEntry(ZipEntry(rel))
                        total += file.inputStream().use { ArchiveIO.copy(it, zos, ArchiveIO.LIMIT - total) }
                        zos.closeEntry()
                        count++
                    }
                    check(count > 0) { "没有可备份的数据" }
                    val manifest = JSONObject()
                        .put("schemaVersion", SCHEMA_VERSION)
                        .put("createdAt", System.currentTimeMillis())
                        .put("appVersionName", BuildConfig.VERSION_NAME)
                        .put("appVersionCode", BuildConfig.VERSION_CODE)
                        .put("fileCount", count)
                        .put("includesAccounts", includeAccounts)
                        .put("auto", auto)
                    if (hasCustomBackdrop != null) manifest.put("hasCustomBackdrop", hasCustomBackdrop)
                    zos.putNextEntry(ZipEntry(MANIFEST))
                    zos.write(manifest.toString().toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                check(readEntry(tmp) != null) { "备份清单校验失败" }
            }
            if (rotate) prune(out)
            Result(true, "已备份 $count 个文件 · ${formatSize(out.length())}")
        }.getOrElse { Result(false, "备份失败：${it.message}") }

    /** 只收集业务数据，文件大小由写入流程统一检查。 */
    private fun collect(includeAccounts: Boolean): List<Pair<String, File>> {
        val root = context.filesDir
        val out = ArrayList<Pair<String, File>>()
        root.walkTopDown()
            .onEnter { it == root || (it.parentFile == root && it.name in setOf("schedule_terms", "notes", "study_notes", "datastore") && !java.nio.file.Files.isSymbolicLink(it.toPath())) }
            .onFail { _, error -> throw error }
            .filter { it.isFile }
            .forEach { f ->
                val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
                if (!BackupPolicy.include(rel, includeAccounts) || java.nio.file.Files.isSymbolicLink(f.toPath())) return@forEach
                out += rel to f
            }
        // ★ SharedPreferences 在 dataDir/shared_prefs，不在 filesDir ——
        //   学习通 cookie、开发者开关这些都存这儿，只打 filesDir 会漏掉。
        //   包里统一放 sp/ 前缀，恢复时按前缀写回原位置。
        val spDir = File(context.dataDir, "shared_prefs")
        if (includeAccounts && spDir.exists()) {
            val entries = checkNotNull(spDir.listFiles()) { "无法读取偏好设置" }
            entries.filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) && BackupPolicy.include("sp/" + it.name, true) }.forEach { f ->
                out += ("sp/" + f.name) to f
            }
        }
        return out
    }

    // ── 恢复 ──────────────────────────────────────────────────────────────

    suspend fun restore(file: File): Result = withContext(Dispatchers.IO) {
        archiveLock.withLock {
            runCatching {
                check(!pending.exists()) { "已有待恢复备份，请先冷启动应用或取消恢复" }
                val tmp = File.createTempFile("review-", ".part", context.noBackupFilesDir)
                try {
                    tmp.outputStream().use { out ->
                        file.inputStream().use { ArchiveIO.copy(it, out, ArchiveIO.IMPORT_LIMIT) }
                        out.fd.sync()
                    }
                    val checked = restoreLocked(tmp, validateOnly = true)
                    check(checked.ok) { checked.message }
                    checked.copy(review = tmp)
                } catch (e: Throwable) {
                    tmp.delete()
                    throw e
                }
            }.getOrElse { Result(false, it.message ?: "无法准备恢复") }
        }
    }

    suspend fun finishReview(review: File, accept: Boolean) = withContext(Dispatchers.IO) {
        archiveLock.withLock {
            check(review.parentFile == context.noBackupFilesDir && review.name.startsWith("review-") && review.name.endsWith(".part"))
            when {
                !accept -> { review.delete(); Result(true, "已取消恢复") }
                pending.exists() || !review.renameTo(pending) -> {
                    review.delete()
                    Result(false, "无法安排恢复，请检查待恢复状态")
                }
                else -> Result(true, "下次冷启动时恢复", needRestart = true)
            }
        }
    }

    private val pending get() = File(context.noBackupFilesDir, "pending-restore.zip")
    private val active get() = File(context.noBackupFilesDir, "active-restore.zip")
    private val outcome get() = File(context.noBackupFilesDir, "restore-result.txt")

    suspend fun cancelPending() = withContext(Dispatchers.IO) { archiveLock.withLock { pending.delete() } }
    fun pendingRestore() = pending.isFile
    fun lastRestore() = startupProblem ?: runCatching { outcome.readText() }.getOrDefault("")

    internal fun reportStartupFailure() {
        val message = "启动时无法完成恢复，请检查可用空间和安全副本，再重新启动应用。"
        startupProblem = message
        runCatching { outcome.replaceTextAtomically(message) }
    }

    // Called from attachBaseContext, before providers, DataStore, workers or application repositories open.
    internal fun applyBeforeStartup() {
        val reverted = ArchiveIO.recover(context.noBackupFilesDir)
        context.noBackupFilesDir.listFiles().orEmpty().filter {
            it.isFile && it.name.startsWith("review-") && it.name.endsWith(".part")
        }.forEach { it.delete() }
        if (active.isFile || reverted) {
            outcome.replaceTextAtomically(if (reverted) "上次恢复中断，已自动恢复原数据。" else "上次恢复中断，请检查恢复结果及安全副本。")
            active.delete()
            return
        }
        if (!pending.isFile) return
        check(pending.renameTo(active)) { "无法打开待恢复备份" }
        val result = restoreLocked(active)
        outcome.replaceTextAtomically(result.message)
        active.delete()
    }

    private fun restoreLocked(file: File, validateOnly: Boolean = false): Result =
        runCatching {
            var appVersion = ""
            var count = 0
            var summary = ""
            ZipFile(file).use { zip ->
                val me = zip.getEntry(MANIFEST)
                    ?: return@runCatching Result(false, "这不是本 App 的备份（缺 manifest）")
                val meta = JSONObject(ArchiveIO.manifest(zip, me))
                val schema = meta.optInt("schemaVersion", 0)
                appVersion = meta.optString("appVersionName")
                check(schema > 0) { "无效的备份格式" }
                if (schema > SCHEMA_VERSION) {
                    return@runCatching Result(
                        false,
                        "备份来自更新的版本（schema $schema），当前只支持到 $SCHEMA_VERSION",
                    )
                }
                count = ArchiveIO.restore(
                    zip, context.filesDir, File(context.dataDir, "shared_prefs"),
                    context.noBackupFilesDir, meta.getInt("fileCount"), validateOnly,
                    includeAccounts = meta.optBoolean("includesAccounts", true),
                    hasCustomBackdrop = meta.optBoolean("hasCustomBackdrop", false),
                    preview = { summary = it },
                ) {
                    if (collect(true).isNotEmpty()) {
                        val safety = createLocked(auto = true, includeAccounts = true, rotate = false)
                        check(safety.ok) { "无法保存当前数据，恢复已取消。" + safety.message }
                    }
                }
            }
            // 源文件读完并关闭之后才轮换。
            if (validateOnly) return@runCatching Result(true, summary)
            runCatching { prune() }
            Result(
                true,
                "已恢复 $count 个文件（备份版本 ${appVersion.ifBlank { "未知" }}）。$summary",
            )
        }.getOrElse { Result(false, "恢复失败：${it.message}") }

    // ── 删除 / 清理 / 分享 ─────────────────────────────────────────────────

    suspend fun delete(file: File): Boolean = withContext(Dispatchers.IO) {
        archiveLock.withLock { runCatching { file.delete() }.getOrDefault(false) }
    }

    private fun prune(justWritten: File? = null) {
        BackupPolicy.prune(list().map { it.file }, justWritten)
    }

    /** 分享到微信/QQ/网盘，用已有的 FileProvider 授权 */
    fun shareIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    // ── 自动备份 ──────────────────────────────────────────────────────────

    private val metaFile: File get() = File(context.filesDir, META_FILE)

    private fun readAutoEnabled(): Boolean = runCatching {
        if (!metaFile.exists()) true
        else JSONObject(metaFile.readText()).optBoolean("autoEnabled", true)
    }.getOrDefault(true)

    private fun lastAutoAt(): Long = runCatching {
        if (!metaFile.exists()) 0L
        else JSONObject(metaFile.readText()).optLong("lastAutoAt", 0L)
    }.getOrDefault(0L)

    suspend fun autoBackupEnabled(): Boolean = withContext(Dispatchers.IO) {
        archiveLock.withLock { readAutoEnabled() }
    }

    private fun readIncludeAccounts(): Boolean = runCatching {
        !metaFile.exists() || JSONObject(metaFile.readText()).optBoolean("includeAccounts", true)
    }.getOrDefault(false)

    suspend fun includeAccounts() = withContext(Dispatchers.IO) { readIncludeAccounts() }

    suspend fun setIncludeAccounts(value: Boolean): Boolean = withContext(Dispatchers.IO) {
        archiveLock.withLock {
            runCatching {
                val o = if (metaFile.exists()) JSONObject(metaFile.readText()) else JSONObject()
                metaFile.replaceTextAtomically(o.put("includeAccounts", value).toString())
            }.isSuccess
        }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        archiveLock.withLock {
            runCatching {
                val o = if (metaFile.exists()) JSONObject(metaFile.readText()) else JSONObject()
                o.put("autoEnabled", enabled)
                metaFile.replaceTextAtomically(o.toString())
            }.isSuccess
        }
    }

    /** 一天最多一次；App 启动时调用，失败静默（备份不该挡住主流程） */
    suspend fun autoBackupIfNeeded(): Result? = withContext(Dispatchers.IO) {
        archiveLock.withLock {
            val now = System.currentTimeMillis()
            if (startupProblem != null) return@withLock null
            if (!readAutoEnabled() || now - lastAutoAt() < AUTO_INTERVAL_MS) {
                // 升级后即使今天已备份或关闭自动备份，也应用新的保留上限。
                if ((dir.listFiles()?.size ?: 0) > KEEP) prune()
                return@withLock null
            }
            val result = createCurrent(auto = true, includeAccounts = readIncludeAccounts())
            if (result.ok) {
                runCatching {
                    val o = if (metaFile.exists()) JSONObject(metaFile.readText()) else JSONObject()
                    o.put("lastAutoAt", now)
                    metaFile.replaceTextAtomically(o.toString())
                }
            }
            result
        }
    }
}
