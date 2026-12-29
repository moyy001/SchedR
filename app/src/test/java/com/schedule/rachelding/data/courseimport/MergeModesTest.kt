package com.schedule.rachelding.data.courseimport

import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CustomCourse
import com.schedule.rachelding.data.model.DayOverride
import org.junit.Assert.*
import org.junit.Test

class MergeModesTest {
    private val saved = CustomCourse("大学英语", "6303", "甲", 1, 1, 2, 1, 16, id = "english")
    private val base = AppSettings(year = 2026, termNumber = 1)
        .updateTerm { it.copy(courses = listOf(saved)) }
    private val english = ImportRow(2, "大学英语", "6303", "甲", 1, 1, 2, 1, 16)
    private val newCourse = ImportRow(3, "计算机网络", "B401", "乙", 2, 3, 4, 1, 16)

    private fun plan(
        vararg rows: ImportRow,
        state: AppSettings = base,
        mode: ImportMode = ImportMode.SMART,
        restore: Boolean = false,
        rules: List<CourseAdjustment> = emptyList(),
    ) = CourseImport.preview(rows.toList(), state, ImportFormat.EXCEL, mode, restore, rules)

    private fun rejects(action: () -> Unit) {
        assertTrue(runCatching { action() }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun smartChangesOnlyUniqueMetadataAndPreservesStableId() {
        val changed = english.copy(place = "6507", teacher = "丙")
        val p = plan(changed, changed, newCourse)
        assertEquals(1, p.duplicates)
        assertTrue(p.conflicts.isEmpty())
        val result = p.applyTo(base, false)
        assertEquals(2, result.customCourses.size)
        assertEquals(saved.copy(place = "6507", teacher = "丙"), result.customCourses.first())
        assertEquals(saved, base.customCourses.single())
        assertEquals(2, plan(changed, newCourse, state = result).duplicates)
    }

    @Test fun blankMetadataDoesNotEraseExistingTeacherOrRoom() {
        val placeOnly = plan(english.copy(teacher = "   ", place = "楼 102"))
        assertEquals(saved.copy(place = "楼 102"), placeOnly.accepted.single())
        val teacherOnly = plan(english.copy(teacher = "新教师", place = ""))
        assertEquals(saved.copy(teacher = "新教师"), teacherOnly.accepted.single())
        val blank = plan(english.copy(place = "", teacher = ""))
        assertEquals(1, blank.duplicates)
        assertFalse(blank.canSave(true))
    }

    @Test fun ambiguousExistingOrIncomingIdentityNeverRewritesAnotherId() {
        val second = saved.copy(id = "second", teacher = "丁")
        val parallel = base.updateTerm { it.copy(courses = listOf(saved, second)) }
        val changed = english.copy(place = "6507")
        val manyOld = plan(changed, state = parallel)
        assertFalse(manyOld.canSave(false))
        assertEquals(1, manyOld.conflicts.size)
        assertEquals(parallel.customCourses, manyOld.applyTo(parallel, true).customCourses.take(2))
        val manyIncoming = plan(changed, changed.copy(place = "6607"))
        assertEquals(2, manyIncoming.conflicts.size)
        assertEquals(saved, manyIncoming.applyTo(base, true).customCourses.first())
        val differentSlot = plan(english.copy(day = 4, place = "6407")).applyTo(base, false)
        assertEquals(saved, differentSlot.customCourses.first())
        assertEquals(2, differentSlot.customCourses.size)
    }

    @Test fun appendOnlyAddsAndDoesNotRestoreOrOverwriteAnExistingClassByAccident() {
        val p = plan(english, english.copy(place = "6507"), newCourse, mode = ImportMode.APPEND)
        assertEquals(1, p.duplicates)
        assertEquals(1, p.conflicts.size)
        val safe = p.applyTo(base, false)
        assertEquals(saved, safe.customCourses.first())
        assertEquals(newCourse.name, safe.customCourses.last().name)
        assertEquals(2, safe.customCourses.size)
        val both = p.applyTo(base, true)
        assertEquals(saved, both.customCourses.first())
        assertEquals(3, both.customCourses.map { it.id }.distinct().size)
    }

    @Test fun replacementRejectsPartialDataAndRequiresExplicitConflictConsent() {
        val invalid = plan(newCourse, english.copy(day = 9), mode = ImportMode.REPLACE)
        assertFalse(invalid.canSave(false))
        assertFalse(invalid.canSave(true))
        rejects { invalid.applyTo(base, true) }
        val other = newCourse.copy(name = "建筑史")
        val clash = plan(newCourse, other, mode = ImportMode.REPLACE)
        assertEquals(1, clash.conflicts.size)
        assertFalse(clash.canSave(false))
        rejects { clash.applyTo(base, false) }
        val replaced = clash.applyTo(base, true)
        assertEquals(listOf("计算机网络", "建筑史"), replaced.customCourses.map { it.name })
        assertFalse(plan(english, mode = ImportMode.REPLACE).canSave(true))
        assertEquals(saved, plan(english, newCourse, mode = ImportMode.REPLACE)
            .applyTo(base, false).customCourses.first())
    }

    @Test fun replacementOnlyChangesSelectedTermAndResetsItsHiddenFlags() {
        val second = base.copy(termNumber = 2).updateTerm { it.copy(courses = listOf(saved.copy(id = "other"))) }
        val state = second.copy(termNumber = 1, nickname = "test").updateTerm { it.copy(hidden = setOf(saved.id)) }
        val r = plan(newCourse, state = state, mode = ImportMode.REPLACE).applyTo(state, false)
        assertTrue(r.hiddenCourses.isEmpty())
        assertEquals("计算机网络", r.customCourses.single().name)
        assertEquals(second.semester, r.copy(termNumber = 2).semester)
        assertEquals(state.nickname, r.nickname)
        assertEquals(state.firstDay, r.firstDay)
    }

    @Test fun restoringHiddenRowsIsOptInAndNeverAppendsASecondCopy() {
        val state = base.updateTerm { it.copy(hidden = setOf(saved.id)) }
        for (mode in listOf(ImportMode.SMART, ImportMode.APPEND)) {
            val p = plan(english, newCourse, state = state, mode = mode)
            assertEquals(saved, p.hiddenMatches.single())
            val kept = p.applyTo(state, false)
            assertEquals(setOf(saved.id), kept.hiddenCourses)
            assertEquals(2, kept.customCourses.size)
            val restored = plan(english, state = state, mode = mode, restore = true)
                .applyTo(state, false)
            assertTrue(restored.hiddenCourses.isEmpty())
            assertEquals(saved, restored.customCourses.single())
        }
        val changed = plan(english.copy(place = "6507"), state = state, restore = true)
            .applyTo(state, false)
        assertEquals(saved.copy(place = "6507"), changed.customCourses.single())
    }

    @Test fun restoredRowsStillCheckConflicts() {
        val parallel = saved.copy(id = "other", name = "物理")
        val state = base.updateTerm { it.copy(courses = listOf(saved, parallel), hidden = setOf(saved.id)) }
        val p = plan(english, state = state, restore = true)
        assertEquals(saved, p.conflicts.single())
        assertFalse(p.canSave(false))
        assertTrue(p.applyTo(state, true).hiddenCourses.isEmpty())
    }

    @Test fun temporaryMoveAndSuspensionAffectOnlyActualWeek() {
        val rules = listOf(
            CourseAdjustment(saved.id, saved.name, 2, CourseAdjustment.KIND_MOVE, 2, 3, 4),
            CourseAdjustment(saved.id, saved.name, 3, CourseAdjustment.KIND_SUSPEND),
        )
        val fill = english.copy(name = "补课", fromWeek = 2, toWeek = 3)
        val occupied = newCourse.copy(fromWeek = 2, toWeek = 2)
        val p = plan(fill, occupied, fill.copy(fromWeek = 4, toWeek = 4), rules = rules)
        assertEquals("补课", p.accepted.single().name)
        assertEquals(2, p.conflicts.size)
        assertEquals(2, p.applyTo(base, false, rules).customCourses.size)
        rejects { p.applyTo(base, false, rules.drop(1)) }
    }

    @Test fun staleTimetableCalendarOrAdjustmentsAbortCommitButUnrelatedPrefsSurvive() {
        val p = plan(newCourse)
        rejects { p.applyTo(base.copy(termNumber = 2), false) }
        rejects { p.applyTo(base.updateTerm { it.copy(hidden = setOf(saved.id)) }, false) }
        val revised = base.campus.withOverride(base.firstDay, DayOverride(dayOff = true))
        rejects { p.applyTo(base.copy(campus = revised), false) }
        val rule = CourseAdjustment(saved.id, saved.name, 2, CourseAdjustment.KIND_SUSPEND)
        rejects { p.applyTo(base, false, listOf(rule)) }
        assertEquals("dark", p.applyTo(base.copy(themeMode = "dark"), false).themeMode)
    }
}
