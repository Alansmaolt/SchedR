package com.schedule.rachelding.data.local

import android.content.Context
import com.schedule.rachelding.data.model.CourseNote
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * 课程笔记（作业 / 笔记 / 考点）与配图。
 *
 * 配图从相册选进来后立刻复制到 `files/notes/`：系统给的是临时 content:// 授权，
 * 进程重启或原图被删就会失效，直接存 URI 会让笔记变成一堆破图。
 */
class CourseNoteStore internal constructor(
    private val dir: File,
    private val commit: (File, String) -> Unit = { file, text -> file.replaceTextAtomically(text) },
) {
    constructor(context: Context) : this(context.applicationContext.filesDir)
    private companion object {
        val lock = Any()
    }
    private val file = File(dir, "course_notes.json")
    private val imageDir = File(dir, "notes")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = ListSerializer(CourseNote.serializer())

    fun readStrict(): List<CourseNote> = synchronized(lock) {
        if (java.nio.file.Files.notExists(file.toPath())) emptyList()
        else json.decodeFromString(serializer, file.readText()).map { it.mapPictures(dir) }
    }

    fun all(): List<CourseNote> = runCatching { readStrict() }.getOrDefault(emptyList())

    fun forCourse(course: String): List<CourseNote> =
        all().filter { it.course == course }.sortedWith(
            compareBy<CourseNote>(
                // 有提醒且未完成的排前面：那才是「要办的事」
                { if (!it.done && it.remindAt != null) 0 else 1 },
                { it.remindAt ?: Long.MAX_VALUE },
                { -it.updatedAt },
            )
        )

    private fun mutate(change: (List<CourseNote>) -> List<CourseNote>) = synchronized(lock) {
        val before = readStrict()
        val next = change(before)
        commit(file, json.encodeToString(serializer, next.map { it.mapPictures() }))
        // Garbage collection is best effort and cannot turn a committed edit into a failure.
        runCatching { prune(before.flatMap { it.images }, next) }
        Unit
    }

    private fun prune(candidates: Collection<String>, saved: List<CourseNote>) {
        val keep = saved.flatMap { it.images }.map { File(it).canonicalFile }.toSet()
        val root = imageDir.canonicalFile
        candidates.forEach { path ->
            val image = File(path)
            if (image.name.startsWith("note_") && image.canonicalFile.parentFile == root &&
                image.canonicalFile !in keep && image.isFile) image.delete()
        }
    }

    fun discardDraft(paths: List<String>) = synchronized(lock) { prune(paths, readStrict()) }

    fun upsert(note: CourseNote) = mutate { old ->
        if (old.any { it.id == note.id }) old.map { if (it.id == note.id) note else it } else old + note
    }

    fun delete(id: String) = mutate { old -> old.filterNot { it.id == id } }

    fun setDone(id: String, done: Boolean) = mutate { old ->
        old.map { if (it.id == id) it.copy(done = done, updatedAt = System.currentTimeMillis()) else it }
    }

    fun addImageBytes(bytes: ByteArray): String? = runCatching {
        imageDir.mkdirs()
        val target = File(imageDir, "note_${UUID.randomUUID()}.jpg")
        val tmp = File.createTempFile("import-", ".part", imageDir)
        try {
            require(bytes.isNotEmpty())
            tmp.writeBytes(bytes)
            check(tmp.renameTo(target))
            target.absolutePath
        } finally { tmp.delete() }
    }.getOrNull()
}
