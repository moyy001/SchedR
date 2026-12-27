package com.schedule.rachelding

import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.notify.ClassNotice
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ReminderEdgeTest {
    private val day = LocalDate.of(2026, 12, 21)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val book = CalendarFixture.fresh().copy(classReminderEnabled = true)
    private fun ms(t: String) = day.atTime(LocalTime.parse(t)).atZone(zone).toInstant().toEpochMilli()
    private fun AppSettings.plan(t: String, muted: Set<String> = emptySet()) =
        ClassNotice.plan(day.atTime(LocalTime.parse(t)), this, emptyList(), muted, zone)

    @Test fun startDoesNotDependOnThePreviousTickOrTheWindow() {
        val early = book.plan("07:01")
        assertEquals(listOf("07:30","07:50","09:30","09:50").map { ms(it) }, early.wakeAtMs)
        assertNull(early.refreshAtMs)
        val before = book.plan("07:30")
        assertEquals(ms("07:31"), before.refreshAtMs)
        assertEquals(listOf("07:50","09:30","09:50").map { ms(it) }, before.wakeAtMs)
        val lateTick = book.plan("07:49")
        assertNull(lateTick.refreshAtMs)
        assertEquals(ms("07:50"), lateTick.wakeAtMs.first())
        val ongoing = book.plan("07:50")
        assertEquals(ms("07:51"), ongoing.refreshAtMs)
        assertEquals(ms("09:30"), ongoing.wakeAtMs.first())
        assertTrue(ongoing.state!!.alertDue)
        assertFalse(book.plan("08:45").state!!.alertDue)
        assertFalse(book.plan("08:35").wakeAtMs.contains(ms("08:45")))
    }

    @Test fun schedulesRespectTogglesEditsAndDismissals() {
        val off = book.copy(classReminderEnabled = false)
        assertTrue(off.plan("07:10").wakeAtMs.isEmpty())
        val startOnly = book.copy(classReminderBefore = false)
        assertEquals(listOf(ms("07:50"),ms("09:50")), startOnly.plan("07:15").wakeAtMs)
        val beforeOnly = book.copy(classReminderOnStart = false, classReminderAdvanceMinutes = 5)
        assertEquals(listOf(ms("07:45"),ms("09:45")), beforeOnly.plan("07:15").wakeAtMs)
        val muted = setOf(book.plan("07:30").state!!.occurrenceKey)
        assertEquals(ms("09:30"), book.plan("07:32", muted).wakeAtMs.first())
        val edited = book.copy(campus = book.campus.withTimes(
            com.schedule.rachelding.data.model.BellRule.NORMAL_12, listOf(475, 520, 530, 575)))
        assertEquals(listOf(ms("07:35"), ms("07:55")), edited.plan("07:10").wakeAtMs.take(2))
    }

    @Test fun midnightIsNotRequiredToPlanTomorrowsFirstLesson() {
        val evening = day.minusDays(1).atTime(21, 30)
        val plan = ClassNotice.plan(evening, book, emptyList(), zone = zone)
        assertEquals(ms("00:00"), plan.refreshAtMs)
        assertEquals(listOf(ms("07:30"), ms("07:50")), plan.wakeAtMs.take(2))
    }

    @Test fun lastClassBeforeWeekendDoesNotRelyOnItsFinalRefresh() {
        val friday = day.plusDays(4).atTime(14, 30)
        val plan = ClassNotice.plan(friday, book, emptyList(), zone = zone)
        assertEquals(ClassNotice.Kind.ONGOING, plan.state!!.kind)
        val sun = day.plusDays(6)
        assertEquals(sun.atTime(18, 40).atZone(zone).toInstant().toEpochMilli(), plan.wakeAtMs.first())
        val secondYear = book.copy(campus = book.campus.copy(firstYear = false))
        val noStudy = ClassNotice.plan(friday, secondYear, emptyList(), zone = zone)
        assertEquals(day.plusWeeks(1).atTime(7, 50).atZone(zone).toInstant().toEpochMilli(), noStudy.wakeAtMs.first())
        assertEquals(day.plusWeeks(1).atTime(8, 10).atZone(zone).toInstant().toEpochMilli(), noStudy.wakeAtMs[1])
    }

    @Test fun forceStopEvidenceMustPostdateThisTestEvenWithRedactedPid() {
        fun matches(start: Long?, pid: Int) = com.schedule.rachelding.notify.matchesProbeLaunch(100, 200, start, pid, 42)
        assertTrue(matches(110, 0))
        assertFalse(matches(100, 0))
        assertFalse(matches(90, 42))
        assertFalse(matches(220, 42))
        assertFalse(matches(null, 0))
        assertFalse(matches(null, 17))
        assertTrue(matches(null, 42))
    }
}
