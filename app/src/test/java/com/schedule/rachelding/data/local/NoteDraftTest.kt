package com.schedule.rachelding.data.local

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoteDraftTest {
    @get:Rule val temp = TemporaryFolder()
    private val store by lazy { StudyNoteStore(temp.root) }
    private fun StudyNoteStore.Draft.image() = add("image".byteInputStream(), "png")

    @Test fun discardRemovesOnlyNewImages() {
        val draft = store.Draft()
        val original = draft.image()
        val note = StudyNote(section = StudySection.EXAM, blocks = listOf(NoteBlock.Image(original)))
        assertTrue(store.upsert(note))
        draft.close()
        val edit = store.Draft()
        val added = edit.image()
        edit.close()
        assertTrue(File(original).exists())
        assertFalse(File(added).exists())
        assertEquals(listOf(original), store.all().single().allImages)
    }

    @Test fun saveKeepsSharedImagesUntilLastReferenceGoesAway() {
        val draft = store.Draft()
        val shared = draft.image()
        val unused = draft.image()
        val first = StudyNote(section = StudySection.SIX, images = listOf(shared))
        val second = first.copy(id = "second")
        assertTrue(store.upsert(first))
        assertTrue(store.upsert(second))
        draft.close()
        assertFalse(File(unused).exists())
        assertTrue(store.upsert(first.copy(images = emptyList())))
        assertTrue(File(shared).exists())
        assertTrue(store.delete(second.id))
        assertFalse(File(shared).exists())
    }

    @Test fun failedReadCannotOverwriteNotesOrRemoveImages() {
        val file = File(temp.root, "study_notes.json").apply { writeText("unreadable") }
        val draft = store.Draft()
        val path = draft.image()
        assertFalse(store.upsert(StudyNote(section = StudySection.EXAM, images = listOf(path))))
        draft.close()
        assertEquals("unreadable", file.readText())
        assertTrue(File(path).exists())
    }

    @Test fun closedDraftRejectsLateImageAndLeavesNoPartialFile() {
        val draft = store.Draft()
        draft.close()
        assertTrue(runCatching { draft.image() }.isFailure)
        assertTrue(File(temp.root, "study_notes").listFiles()!!.isEmpty())
    }
}
