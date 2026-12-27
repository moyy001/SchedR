package com.schedule.rachelding

import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WeekReportTest {
    private val book = CalendarFixture.fresh()

    @Test fun postedWinterChecksAndBellsAreIndependentFromDrillAttendance() {
        val start = LocalDate.of(2026, 11, 16)
        for (week in 13..19) {
            val monday = start.plusWeeks(week - 13L)
            val days = (0L..6L).map { book.plan(monday.plusDays(it)) }
            val odd = week % 2 == 1
            val mask = if (!odd) "0000000" else if (week == 17) "0111100" else "1111100"
            assertEquals(mask, days.joinToString("") { if (it.run) "1" else "0" })
            assertEquals("1111001", days.joinToString("") { if (it.study) "1" else "0" })
            days.forEach { p ->
                assertEquals(week, p.week)
                assertEquals(odd, p.runningWeek)
                assertEquals(if (p.run) listOf(400, 410) else emptyList(), p.runningArrival)
                assertEquals(if (odd) listOf(470, 480, 490) else listOf(450, 460, 470), p.morningArrival + p.morning)
                assertEquals(listOf(830, 840, 850), p.afternoonArrival + p.afternoon)
                if (p.study) assertEquals(listOf(1120, 1130, 1140), p.studyArrival + p.studyStart)
            }
        }
    }

    @Test fun editingStillWinsAndOnlyResetRestoresNewDefaults() {
        val monday = LocalDate.of(2026, 12, 21)
        val saved = book.campus.withTimes(BellRule.NORMAL_12, listOf(480, 525, 535, 580))
        val edited = book.copy(campus = saved)
        assertEquals(480, edited.plan(monday).morning)
        assertEquals(490, edited.plan(monday.minusWeeks(1)).morning)
        assertEquals(470, edited.copy(campus = saved.resetTimes()).plan(monday).morning)
    }
}
