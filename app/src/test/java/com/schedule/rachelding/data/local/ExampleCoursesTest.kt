package com.schedule.rachelding.data.local

import org.junit.Assert.*
import org.junit.Test

class ExampleCoursesTest {
    private val fresh = ExampleCourses.fresh().copy(year = 2026, termNumber = 1)
    @Test fun neverPreloadOrEnableNotices() {
        assertTrue(fresh.customCourses.isEmpty())
        assertFalse(fresh.classReminderEnabled)
        assertFalse(fresh.wakeReminderEnabled)
        assertFalse(fresh.campusGuideComplete)
    }
    @Test fun explicitImportRespectsCalendarAndIsIdempotent() {
        val start = fresh.updateTerm { it.copy(weeks = 12, firstMonday = 19000) }
        val added = ExampleCourses.add(start)
        assertEquals(12, added.customCourses.size)
        assertEquals(12, added.customCourses.map { it.id }.distinct().size)
        assertTrue(added.customCourses.all { it.endPeriod == it.startPeriod + 1 && it.endWeek == 12 })
        assertEquals(start.firstDay, added.firstDay)
        assertEquals(added, ExampleCourses.add(added))
        assertEquals(start, ExampleCourses.remove(added))
    }
    @Test fun rejectsLateDialogCommitAfterEdit() {
        val added = ExampleCourses.add(fresh)
        val changed = added.updateTerm { it.copy(courses = it.courses.map { row -> row.copy(teacher = "甲") }) }
        assertSame(changed, ExampleCourses.remove(changed))
        assertSame(changed, ExampleCourses.add(changed))
        val hidden = added.updateTerm { it.copy(hidden = setOf(it.courses.first().id)) }
        assertSame(hidden, ExampleCourses.remove(hidden))
        assertFalse(ExampleCourses.canAdd(fresh.copy(periodPreset = "WZZY")))
    }
}
