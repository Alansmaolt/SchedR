package com.schedule.rachelding.data.xuexitong.homework

import com.schedule.rachelding.data.local.replaceTextAtomically
import java.io.File
import java.util.UUID
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 仅保存用户填写的答案。表单、凭据和页面内容不进入本机草稿或备份。 */
@Serializable
internal data class HomeworkDraft(
    val answers: Map<String, String>,
    val confirmed: Map<String, String>? = null,
    val awaitingCheck: Boolean = false,
)

internal class HomeworkDrafts(private val root: File, private val owner: String) {
    companion object {
        val io = java.util.concurrent.Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    }

    private fun path(detail: HomeworkDetail): File {
        require(owner.isNotBlank() && detail.workId.isNotBlank()) { "缺少作业标识" }
        val key = listOf(owner, detail.courseId, detail.classId, detail.workId, detail.answerId)
            .joinToString("") { "${it.length}:$it" }
        return File(File(root, "homework_drafts"), "${UUID.nameUUIDFromBytes(key.toByteArray())}.json")
    }

    fun load(detail: HomeworkDetail): HomeworkDraft? {
        if (owner.isBlank() || detail.workId.isBlank()) return null
        val file = path(detail)
        if (!file.isFile) return null
        val data = Json.decodeFromString(HomeworkDraft.serializer(), file.readText())
        val ids = detail.questions.map { it.questionId }.toSet()
        if (data.answers.keys.any { it !in ids }) return null
        return data
    }

    fun save(detail: HomeworkDetail, data: HomeworkDraft?) {
        val file = path(detail)
        if (data == null) {
            java.nio.file.Files.deleteIfExists(file.toPath())
            return
        }
        file.parentFile?.mkdirs()
        file.replaceTextAtomically(Json.encodeToString(HomeworkDraft.serializer(), data))
    }
}
