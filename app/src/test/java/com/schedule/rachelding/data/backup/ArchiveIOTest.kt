package com.schedule.rachelding.data.backup

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveIOTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun fullSizePhotoAndPreferencesRoundTrip() {
        val zip = temp.newFile("test.zip")
        val size = 9 * 1024 * 1024
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("notes/note_00000000-0000-0000-0000-000000000001.jpg"))
            ArchiveIO.copy(ByteArray(size) { 42 }.inputStream(), out, ArchiveIO.LIMIT)
            out.closeEntry()
            out.putNextEntry(ZipEntry("datastore/campus.preferences_pb"))
            out.write("settings".toByteArray())
        }
        val files = temp.newFolder("files")
        val prefs = temp.newFolder("prefs")
        var saved = false
        ZipFile(zip).use {
            assertEquals(2, ArchiveIO.restore(it, files, prefs, temp.root, 2) {
                assertFalse(File(files, "notes/note_00000000-0000-0000-0000-000000000001.jpg").exists())
                saved = true
            })
        }
        assertTrue(saved)
        assertEquals(size.toLong(), File(files, "notes/note_00000000-0000-0000-0000-000000000001.jpg").length())
        assertEquals("settings", File(files, "datastore/campus.preferences_pb").readText())
    }

    @Test fun sizeLimitCancelsPublication() {
        val previous = temp.newFile("prior.zip")
        assertTrue(runCatching {
            BackupPolicy.publish(temp.root, false, 1000L) { tmp ->
                tmp.outputStream().use { ArchiveIO.copy("12345".byteInputStream(), it, 4) }
            }
        }.isFailure)
        assertEquals(listOf(previous), temp.root.listFiles()!!.toList())
    }

    @Test fun incompleteOrUnbackedRestoreLeavesOriginalUntouched() {
        val file = temp.newFile("quick_apps.json").apply { writeText("old") }
        val zip = temp.newFile("test.zip")
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry("quick_apps.json"))
            it.write("updated".toByteArray())
        }
        for (count in 1..2) {
            var attempted = false
            ZipFile(zip).use {
                assertTrue(runCatching {
                    ArchiveIO.restore(it, temp.root, temp.root, temp.root, count) {
                        attempted = true
                        error("cannot save safety copy")
                    }
                }.isFailure)
            }
            assertEquals(count == 1, attempted)
            assertEquals("old", file.readText())
        }
    }

    @Test fun failedCommitRestoresExistingAndRemovesNewFile() {
        val original = temp.newFile("first").apply { writeText("old") }
        val added = File(temp.root, "second")
        val changes = linkedMapOf(
            original to temp.newFile("staged1").apply { writeText("new") },
            added to temp.newFile("staged2"),
            File(temp.root, "third") to File(temp.root, "missing"),
        )
        assertTrue(runCatching { ArchiveIO.commit(changes, temp.root) }.isFailure)
        assertEquals("old", original.readText())
        assertFalse(added.exists())
    }
}
