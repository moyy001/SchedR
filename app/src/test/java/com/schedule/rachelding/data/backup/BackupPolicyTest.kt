package com.schedule.rachelding.data.backup

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class BackupPolicyTest {
    @Test fun previousReleaseOnlyAndOnlyItsKnownSchema() {
        val old = "com.schedule.rachelding.campus.share"
        val current = "com.schedule.rachelding.campus.pro"
        assertTrue(BackupPolicy.accepts(old, current, 1))
        assertTrue(BackupPolicy.accepts(current, current, 1))
        assertFalse(BackupPolicy.accepts(old, current, 0))
        assertFalse(BackupPolicy.accepts(old, current, 2))
        assertFalse(BackupPolicy.accepts(current, old, 1))
        assertFalse(BackupPolicy.accepts("another.app", current, 1))
        assertTrue(BackupPolicy.skip("icon_style.json"))
        assertTrue(BackupPolicy.skip("sp/account.xml"))
    }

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

    @Test fun omitTemporaryDataButKeepCourseAndNoteFiles() {
        for (name in listOf("chaquopy/stdlib.zip", "free_classroom_cache_1.json", "seat_debug/rooms.json",
            "score_poll_log.txt", "work_diag.log", "urp/old.lwp", "wzzy/session1.json")) {
            assertTrue(name, BackupPolicy.skip(name))
        }
        for (name in listOf("sp/account.xml", "datastore/other.preferences_pb", "notes/private.json")) {
            assertTrue(name, BackupPolicy.skip(name))
        }
        for (name in listOf("course_notes.json", "datastore/campus.preferences_pb",
            "course_adjustments.json", "notes/note_00000000-0000-0000-0000-000000000001.jpg")) {
            assertFalse(name, BackupPolicy.skip(name))
        }
    }
}
