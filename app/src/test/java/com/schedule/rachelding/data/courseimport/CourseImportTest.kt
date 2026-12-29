package com.schedule.rachelding.data.courseimport

import com.schedule.rachelding.data.local.AppSettings
import org.junit.Assert.*
import org.junit.Test

class CourseImportTest {
    private val base = AppSettings(year = 2026, termNumber = 1)
    private val a = ImportRow(2, "线性代数", "B207", "钟老师", 3, 1, 2, 1, 16, 1)
    private fun rows(vararg items: ImportRow) = CourseImport.preview(items.toList(), base, ImportFormat.EXCEL)

    @Test fun parseCsvThroughCommitAndReimport() {
        val csv = "\uFEFF课程名称,星期,开始节,结束节,开始周,结束周,单双周,教师,教室\r\n" +
            "线性代数,星期三,1,2,1,16,单周,钟老师,B207\r\n"
        fun read(state: AppSettings) = CourseImport.parse(csv.byteInputStream(), ImportFormat.EXCEL, state)
        val plan = read(base)
        val c = plan.accepted.single()
        assertEquals("线性代数", c.name)
        assertEquals("B207", c.place)
        assertEquals("钟老师", c.teacher)
        assertEquals((1..16 step 2).toList(), c.toCourseBlock().weeks)
        assertTrue(base.customCourses.isEmpty())
        val next = plan.applyTo(base, false)
        assertEquals(1, read(next).duplicates)
        assertEquals(0, read(next).accepted.size)
        assertTrue(runCatching { plan.applyTo(next, false) }.isFailure)
        assertTrue(runCatching { plan.applyTo(base.copy(termNumber = 2), false) }.isFailure)
        assertEquals(base.firstDay, next.firstDay)
    }

    @Test fun conflictingImportsAreOptInAndNeverOverwrite() {
        val original = rows(a).applyTo(base, false)
        val plan = CourseImport.preview(listOf(a, a.copy(name = "数理逻辑"), a.copy(parity = 2)),
            original, ImportFormat.EXCEL)
        assertEquals(1, plan.duplicates)
        assertEquals(1, plan.accepted.size)
        assertEquals("数理逻辑", plan.conflicts.single().name)
        assertEquals(2, plan.applyTo(original, false).customCourses.size)
        val all = plan.applyTo(original, true)
        assertEquals(original.customCourses.first(), all.customCourses.first())
        assertEquals(3, all.customCourses.size)
        assertEquals(3, all.customCourses.map { it.id }.distinct().size)
    }

    @Test fun mixedRowsIncludeSourceAndRespectLimits() {
        val p = rows(a, a.copy(start = 2, end = 3), a.copy(line = 5, day = 8),
            a.copy(line = 6, toWeek = 99), a.copy(line = 7, end = 99), a.copy(line = 8, parity = 2, toWeek = 1))
        assertEquals(1, p.conflicts.size)
        assertEquals(1, p.accepted.size)
        assertEquals(4, p.problems.size)
        assertTrue(p.problems.first().startsWith("第 5 行"))
        assertTrue(runCatching { rows(a.copy(day = 8)).applyTo(base, true) }.isFailure)
    }

    @Test fun rejectsEmptyAndOverLimitFiles() {
        for (n in listOf(0, 8 * 1024 * 1024 + 1)) {
            val result = runCatching { CourseImport.parse(ByteArray(n).inputStream(), ImportFormat.EXCEL, base) }
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        }
    }
}
