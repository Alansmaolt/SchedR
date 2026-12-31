package com.schedule.rachelding.data.local

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * 学习页笔记：考试 / 六级 / 考研三块的自由记录。
 *
 * 为什么不复用 [CourseNoteStore]：那是「某门课下的作业/笔记/考点」，
 * 主键是课程名；学习页的内容挂不到具体课程上（六级、考研压根不是课），
 * 塞进去会把 schedule 页的笔记列表污染成杂物堆。所以独立一份文件，
 * 用 [StudySection] 分区，各区互不干扰。
 */
@Serializable
enum class StudySection(val key: String, val label: String) {
    EXAM("exam", "考试备忘"),
    SIX("six", "六级备考"),
    KAOYAN("kaoyan", "考研备考"),
}

@Serializable
data class StudyNote(
    val id: String = UUID.randomUUID().toString(),
    val section: StudySection,
    val title: String = "",
    val content: String = "",
    /** 图片的本地绝对路径（复制到 files/study_notes/ 后存，原图被删也没影响） */
    val images: List<String> = emptyList(),
    /**
     * 正文的块序列：文字与图片可以交替排列。
     *
     * 为什么加这个：原来只有「一个 content + 一个 images 列表」，
     * 渲染时图片只能整体堆在正文末尾，用户没法「图下面接着写字」。
     * 现在把正文拆成有序块，图片插在哪就渲染在哪。
     *
     * 兼容旧数据：blocks 为空时，用 content + images 现场拼出一份
     * （见 [resolvedBlocks]），老便签打开照常显示，不需要迁移脚本。
     */
    val blocks: List<NoteBlock> = emptyList(),
    val done: Boolean = false,
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    /**
     * 取实际用于渲染的块序列。
     *
     * 优先用 blocks；为空则回落到「整段文字 + 末尾图片」的旧布局，
     * 这样历史便签不用动数据也能继续打开。
     */
    val resolvedBlocks: List<NoteBlock>
        get() {
            if (blocks.isNotEmpty()) return blocks
            val out = mutableListOf<NoteBlock>()
            if (content.isNotBlank()) out += NoteBlock.Para(content)
            images.forEach { out += NoteBlock.Image(it) }
            return out
        }

    /** 纯文字部分（给搜索、字数统计用） */
    val plainText: String
        get() = resolvedBlocks.filterIsInstance<NoteBlock.Para>()
            .joinToString("\n") { it.text }

    /** 全部图片（给分享、删除时清理用） */
    val allImages: List<String>
        get() = resolvedBlocks.filterIsInstance<NoteBlock.Image>().map { it.path }
}

/**
 * 一个正文块。
 *
 * 只做两种：文字、图片。刻意不引入标题/列表/引用等富文本——
 * 便签的定位是「随手记」，层级一多就变成了编辑器，
 * 反而拖慢输入、也难在手机上排版。
 */
@Serializable
sealed class NoteBlock {
    @Serializable
    @kotlinx.serialization.SerialName("para")
    data class Para(val text: String = "") : NoteBlock()

    @Serializable
    @kotlinx.serialization.SerialName("image")
    data class Image(val path: String = "") : NoteBlock()
}


class StudyNoteStore internal constructor(private val root: File) {
    private companion object {
        val lock = Any()
    }
    constructor(context: Context) : this(context.applicationContext.filesDir)
    private val file = File(root, "study_notes.json")
    private val imageDir = File(root, "study_notes")
    private val json = Json { ignoreUnknownKeys = true }

    internal inner class Draft : AutoCloseable {
        private val added = mutableSetOf<String>()
        private var closed = false

        fun add(input: java.io.InputStream, ext: String): String {
            require(ext in setOf("jpg", "png", "webp", "gif", "heic"))
            imageDir.mkdirs()
            val target = File(imageDir, "sn_" + UUID.randomUUID() + ".$ext")
            val tmp = File.createTempFile("import-", ".part", imageDir)
            try {
                tmp.outputStream().buffered().use { input.copyTo(it) }
                synchronized(this) {
                    check(!closed && tmp.length() > 0 && tmp.renameTo(target))
                    added += target.absolutePath
                }
                return target.absolutePath
            } finally {
                tmp.delete()
            }
        }

        @Synchronized override fun close() {
            if (closed) return
            closed = true
            if (added.isNotEmpty()) synchronized(lock) { runCatching { removeUnused(added, read()) } }
        }
    }

    private fun read(): List<StudyNote> = if (java.nio.file.Files.notExists(file.toPath())) emptyList()
        else json.decodeFromString(ListSerializer(StudyNote.serializer()), file.readText()).map { it.mapPictures(root) }

    fun all(): List<StudyNote> = runCatching { read() }.getOrDefault(emptyList())

    private fun removeUnused(candidates: Collection<String>, notes: List<StudyNote>) {
        val used = notes.flatMap { it.allImages + it.images }.toSet()
        for (path in candidates) {
            val f = File(path)
            if (path !in used && f.parentFile == imageDir && f.name.startsWith("sn_")) f.delete()
        }
    }

    fun forSection(section: StudySection): List<StudyNote> =
        all().filter { it.section == section }.sortedWith(
            compareBy<StudyNote>(
                // 置顶的在前，然后未完成的在前，最后按更新时间倒序
                { if (it.pinned) 0 else 1 },
                { if (it.done) 1 else 0 },
                { -it.updatedAt },
            )
        )

    private fun replace(id: String, note: StudyNote?): Boolean = synchronized(lock) {
        runCatching {
            val next = read().toMutableList()
            val before = next.firstOrNull { it.id == id }
            next.removeAll { it.id == id }
            if (note != null) next += note.copy(updatedAt = System.currentTimeMillis())
            val encoded = json.encodeToString(ListSerializer(StudyNote.serializer()), next.map { it.mapPictures() })
            file.replaceTextAtomically(encoded)
            if (before != null) runCatching { removeUnused(before.allImages + before.images, next) }
            true
        }.getOrDefault(false)
    }

    fun upsert(note: StudyNote) = replace(note.id, note)
    fun delete(id: String) = replace(id, null)

    fun setDone(id: String, done: Boolean) = update(id) { it.copy(done = done) }

    fun setPinned(id: String, pinned: Boolean) = update(id) { it.copy(pinned = pinned) }

    private fun update(id: String, transform: (StudyNote) -> StudyNote) = synchronized(lock) {
        val note = all().firstOrNull { it.id == id } ?: return@synchronized
        upsert(transform(note))
        Unit
    }
}
