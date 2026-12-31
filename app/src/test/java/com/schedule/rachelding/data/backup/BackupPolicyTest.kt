package com.schedule.rachelding.data.backup

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class BackupPolicyTest {
    @get:Rule val folder = TemporaryFolder()

    private fun snapshot(index: Int) = BackupPolicy.publish(folder.root, index % 2 == 0, 1000L * index) {
        it.writeText(index.toString())
    }

    @Test fun upgradeKeepsNewestThreeAcrossBothKinds() {
        val files = (1..8).map(::snapshot)
        val unrelated = folder.newFile("external.zip")
        BackupPolicy.prune(files.reversed() + unrelated)
        assertEquals(files.takeLast(3), files.filter { it.exists() })
        assertTrue(unrelated.exists())
    }

    @Test fun sameSecondDoesNotOverwrite() {
        val first = snapshot(1)
        val next = BackupPolicy.publish(folder.root, false, 1000L) { it.writeText("second") }
        assertNotEquals(first, next)
        assertEquals("1", first.readText())
        assertEquals("second", next.readText())
    }

    @Test fun preserveJustWrittenArchiveAfterClockChange() {
        val files = (1..4).map(::snapshot)
        BackupPolicy.prune(files.reversed(), files.first())
        assertEquals(listOf(files[0], files[2], files[3]), files.filter { it.exists() })
    }

    @Test fun failedWriteLeavesPreviousArchivesIntact() {
        val files = (1..3).map(::snapshot)
        val error = runCatching {
            BackupPolicy.publish(folder.root, true, 2000L) {
                it.writeText("partial")
                throw IOException("disk full")
            }
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(files.toSet(), folder.root.listFiles()!!.toSet())
        assertEquals("2", files[1].readText())
    }

    @Test fun onlyOfficialDataCanEnterEitherBackup() {
        for (name in listOf("aggapp.log.1", "hb_cards_dump.json", "schedule_terms/2026_1.json.tmp",
            "schedule_terms/unknown.json", "notes/stale.part", "study_notes/temp.dat", "unrelated.json")) {
            assertFalse(name, BackupPolicy.include(name, true))
            assertFalse(name, BackupPolicy.include(name, false))
        }
        for (name in listOf("power.json", "sp/settings.xml", "datastore/timetable_settings.preferences_pb", "icon_style.json")) {
            assertTrue(name, BackupPolicy.include(name, true))
            assertFalse(name, BackupPolicy.include(name, false))
        }
        assertTrue(BackupPolicy.include("schedule_terms/2026_1.json", false))
    }

    @Test fun omitTemporaryDataButKeepCourseAndNoteFiles() {
        for (name in listOf("chaquopy/stdlib.zip", "free_classroom_cache_1.json", "seat_debug/rooms.json",
            "score_poll_log.txt", "work_diag.log", "urp/old.lwp", "wzzy/session1.json")) {
            assertTrue(name, BackupPolicy.skip(name))
        }
        for (name in listOf("free_classroom_order_1.txt", "schedule_cache.json", "notes/1.jpg",
            "study_notes/1.png", "schedule_terms/term.json", "seat_room_order.txt")) {
            assertFalse(name, BackupPolicy.skip(name))
        }
    }
}
