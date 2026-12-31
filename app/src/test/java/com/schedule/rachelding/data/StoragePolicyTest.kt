package com.schedule.rachelding.data

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoragePolicyTest {
    @get:Rule val temp = TemporaryFolder()
    private val files get() = File(temp.root, "files")
    private val cache get() = File(temp.root, "cache")
    private val policy get() = StoragePolicy(files, cache)

    private fun add(name: String, base: File = files) = File(base, name).apply {
        parentFile.mkdirs()
        writeText("1234")
    }

    @Test fun cleanupPreservesNotesSettingsAndArchives() {
        val protect = listOf("notes/a.jpg", "study_notes/b.png", "backups/auto-20261212-010101.zip",
            "datastore/prefs.pb", "schedule_cache.json", "bookmarks.json", "work_cache/custom.txt",
            "chaquopy-notes/data.json", "backups/snapshot-active.part").map { add(it) } +
            add("other.zip", cache)
        val remove = listOf(add("work_cache/h00.json"), add("chaquopy/stdlib.zip"),
            add("chaquopy/runtime/data", cache), add("free_classroom_cache_123.json"),
            add("import_backup-123.zip", cache).apply { setLastModified(10000) })
        val usage = policy.scan()
        assertEquals(20L, usage.reclaimable)
        assertEquals(8L, usage.images)
        assertEquals(60L, usage.total)
        policy.cleanTemporary()
        policy.pruneWork(System.currentTimeMillis(), 10000, 0)
        assertTrue(protect.all { it.readText() == "1234" })
        assertTrue(remove.none { it.exists() })
        assertEquals(0L, policy.scan().reclaimable)
    }

    @Test fun expiredAndOldestWorkEntriesAreRemovedFirst() {
        val now = System.currentTimeMillis()
        add("work_cache/t1.json").setLastModified(now - 100000)
        add("work_cache/t2.json").setLastModified(now - 20000)
        add("work_cache/t3.json").setLastModified(now)
        assertEquals(setOf("t2", "t3"), policy.pruneWork(now, 30000, 100))
        assertEquals(setOf("t3"), policy.pruneWork(now, 30000, 4))
    }

    @Test fun excludeWorkCacheIndexAndPartialImports() {
        val policy = com.schedule.rachelding.data.backup.BackupPolicy
        assertTrue(policy.skip("work_cache/t1.json"))
        assertTrue(policy.skip("sp/work_cache_index.xml"))
        assertTrue(policy.skip("study_notes/import-1.part"))
        assertFalse(policy.skip("study_notes/sn_1.jpg"))
    }
}
