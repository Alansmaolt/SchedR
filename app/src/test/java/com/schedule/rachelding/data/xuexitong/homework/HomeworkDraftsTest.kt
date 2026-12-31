package com.schedule.rachelding.data.xuexitong.homework

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HomeworkDraftsTest {
    @get:Rule val root = TemporaryFolder()

    @Test fun draftsAreScopedAndWaitForCompleteReadback() {
        val detail = HomeworkDetail(workId = "w", answerId = "a", questions = listOf(HomeworkQuestion(questionId = "q")))
        val first = HomeworkDrafts(root.root, "one")
        val second = HomeworkDrafts(root.root, "two")
        val draft = HomeworkDraft(mapOf("q" to "example"), awaitingCheck = true)
        first.save(detail, draft)
        assertEquals(draft, first.load(detail))
        assertNull(second.load(detail))
        assertNull(first.load(detail.copy(answerId = "new")))
        assertFalse(HomeworkReadback(checked = 2, matched = 1).allMatched)
        assertTrue(HomeworkReadback(checked = 2, matched = 2).allMatched)
        first.save(detail, null)
        assertNull(first.load(detail))
    }
}
