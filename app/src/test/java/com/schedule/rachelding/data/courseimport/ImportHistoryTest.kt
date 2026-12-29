package com.schedule.rachelding.data.courseimport

import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CustomCourse
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ImportHistoryTest {
    private val old = CustomCourse("数学", "A207", "教师甲", 1, 1, 2, 1, 18)
    private val before = AppSettings(year = 2026, termNumber = 1)
        .updateTerm { it.copy(courses = listOf(old), hidden = setOf(old.id), weeks = 18) }
    private val after = before.updateTerm { it.copy(
        courses = listOf(old.copy(place = "B103")), hidden = emptySet()) }
    private val log = ImportHistory().push(before, after, ImportMode.SMART)

    @Test fun persistedSnapshotRestoresHiddenAndIdentityWithoutReplacingOtherSettings() {
        val saved = Json.decodeFromString<ImportHistory>(Json.encodeToString(log))
        val changed = after.copy(themeMode = "dark", nickname = "test")
        val (restored, remaining) = saved.undo(changed, saved.entries.first().id)
        assertEquals(before.copy(themeMode = "dark", nickname = "test"), restored)
        assertTrue(remaining.entries.isEmpty())
    }

    @Test fun noCrossTermOverwriteOrLossOfLaterEdits() {
        val id = log.entries.first().id
        assertTrue(runCatching { log.undo(after, "stale") }.isFailure)
        assertTrue(runCatching { log.undo(after.copy(termNumber = 2), id) }.isFailure)
        assertTrue(runCatching { log.undo(after.updateTerm { it.copy(hidden = setOf(old.id)) }, id) }.isFailure)
        assertTrue(runCatching { log.undo(before, id) }.isFailure)
    }

    @Test fun lastThreeWorkAsStack() {
        var current = after
        var history = log
        repeat(3) { i ->
            val next = current.updateTerm { it.copy(courses = listOf(old.copy(place = "X$i"))) }
            history = history.push(current, next, ImportMode.REPLACE)
            current = next
        }
        assertEquals(3, history.entries.size)
        repeat(3) {
            val (prior, rest) = history.undo(current, history.entries.first().id)
            current = prior
            history = rest
        }
        assertEquals(after, current)
        assertTrue(history.entries.isEmpty())
    }
}
