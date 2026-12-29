package com.schedule.rachelding.data.courseimport

import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.slots
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CustomCourse
import com.schedule.rachelding.data.model.DayOverride
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportCalendarTest {
    private val term = AppSettings(year = 2026, termNumber = 1).updateTerm { it.copy(weeks = 4) }
    private val row = CustomCourse("高数", "A101", "老师", 1, 1, 2, 1, 4, id = "calc")
    private val move = CourseAdjustment(row.id, row.name, 2, CourseAdjustment.KIND_MOVE, 3, 3, 4)
    private val suspendRule = CourseAdjustment(row.id, row.name, 3, CourseAdjustment.KIND_SUSPEND)

    @Test fun occupiedTimesExcludePlaceholdersAndFollowCourseId() {
        val cal = ImportCalendar(term, listOf(move, suspendRule))
        val original = cal.slots(row)
        fun hits(week: Int, day: Int, period: Int) =
            cal.slots(row.copy(id = "other", startWeek = week, endWeek = week,
                dayOfWeek = day, startPeriod = period, endPeriod = period)).any { it in original }
        assertEquals(6, original.size)
        assertTrue(hits(1, 1, 1))
        assertTrue(!hits(2, 1, 1))
        assertTrue(hits(2, 3, 4))
        assertTrue(!hits(3, 1, 2))
        assertTrue(hits(4, 1, 2))
        assertEquals(original, cal.slots(row.copy(place = "B203")))
        assertEquals(8, cal.slots(row.copy(id = "other")).size)
    }

    @Test fun boundariesParityAndHiddenStateAreIndependent() {
        val s = term.updateTerm { it.copy(firstTeachingWeek = 2, lastTeachingDay = 5, hidden = setOf(row.id)) }
        val cal = ImportCalendar(s, emptyList())
        assertEquals(6, cal.slots(row).size)
        assertEquals(2, cal.slots(row.copy(oddOnly = true)).size)
        assertEquals(4, cal.slots(row.copy(evenOnly = true)).size)
        assertEquals(4, cal.slots(row.copy(dayOfWeek = 6)).size)
        assertTrue(cal.slots(row.copy(endWeek = 1)).isEmpty())
        assertTrue(cal.slots(row.copy(startWeek = 4, dayOfWeek = 7)).isEmpty())
        assertTrue(cal.slots(row.copy(endPeriod = 10)).isEmpty())
    }

    @Test fun holidaysAndBorrowedDaysMatchActualGridIncludingStudy() {
        val monday = term.firstDay
        val campus = term.campus
            .withOverride(monday, DayOverride(dayOff = true))
            .withOverride(monday.plusDays(5), DayOverride(followDay = 1))
            .withOverride(monday.plusDays(12), DayOverride(followDay = 3))
            .withOverride(monday.plusDays(21), DayOverride(cancelStudy = true))
        val settings = term.copy(campus = campus)
        val adjustments = listOf(move, suspendRule)
        val cal = ImportCalendar(settings, adjustments)
        assertEquals(8, cal.slots(row).size) // Sat, Wed + Sat, suspended, Mon
        for (c in listOf(row, row.copy(name = "晚自习", id = "manual-study"),
            row.copy(id = "sat", dayOfWeek = 6), row.copy(id = "sun", dayOfWeek = 7))) {
            val s = settings.updateTerm { it.copy(courses = listOf(c)) }
            val expected = mutableSetOf<Int>()
            for (week in 1..s.termWeeks) {
                for (slot in s.slots(week, adjustments)) {
                    val actual = slot.course
                    if (slot.isPlaceholder || actual.localId != c.id) continue
                    for (p in actual.startPeriod..actual.endPeriod) {
                        expected.add(((week - 1) * 7 + actual.dayOfWeek - 1) * (s.maxPeriod + 1) + p)
                    }
                }
            }
            assertEquals(expected, cal.slots(c))
        }
    }

    @Test fun invalidMoveCannotFreeTheOriginalOrOccupyAnOutOfBoundsTarget() {
        val noChange = ImportCalendar(term, emptyList()).slots(row)
        assertEquals(noChange, ImportCalendar(term, listOf(move.copy(targetEndPeriod = 99))).slots(row))
        assertEquals(noChange, ImportCalendar(term, listOf(move.copy(targetDayOfWeek = 9))).slots(row))
    }
}
