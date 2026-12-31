package com.schedule.rachelding.data.local

import com.schedule.rachelding.data.model.CourseNote
import java.io.File

/** JSON 中保存相对路径，只在交给界面时拼接当前安装目录。兼容旧包里的绝对路径。 */
internal fun notePath(path: String, folder: String, base: File? = null): String {
    val old = File(path)
    if (old.parentFile?.name != folder || old.name in setOf("", ".", "..")) return path
    val relative = "$folder/${old.name}"
    return if (base == null) relative else File(base, relative).absolutePath
}

internal fun CourseNote.mapPictures(base: File? = null) = copy(images = images.map { notePath(it, "notes", base) })

internal fun StudyNote.mapPictures(base: File? = null) = copy(
    images = images.map { notePath(it, "study_notes", base) },
    blocks = blocks.map {
        if (it is NoteBlock.Image) it.copy(path = notePath(it.path, "study_notes", base)) else it
    },
)
