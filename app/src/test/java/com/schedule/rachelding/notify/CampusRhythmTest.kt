package com.schedule.rachelding.notify

import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CampusRhythmTest {
    private val day = LocalDate.of(2026, 12, 21)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val book = AppSettings(year = 2026, termNumber = 1, classReminderEnabled = true)
        .updateTerm { term ->
            term.copy(courses = listOf(
                CustomCourse("课程甲", "A101", "", 1, 1, 2, 1, 20, id = "a"),
                CustomCourse("课程乙", "B202", "", 1, 3, 4, 1, 20, id = "b"),
                CustomCourse("课程丙", "C303", "", 1, 5, 6, 1, 20, id = "c"),
                CustomCourse("课程丁", "D404", "", 2, 1, 2, 1, 20, id = "d"),
            ))
        }
    private fun at(t: String) = day.atTime(LocalTime.parse(t))
    private fun ms(t: String) = at(t).atZone(zone).toInstant().toEpochMilli()
    private fun plan(t: String, settings: AppSettings = book, dismissed: Set<String> = emptySet()) =
        smartClassPlan(at(t), settings, emptyList(), dismissed, zone)

    @Test fun wakeIncludesFirstActualLessonAndAdjustedRoom() {
        assertTrue(book.wakeCopy(day, emptyList(), "检查").startsWith("今日第一节 07:50 · 课程甲 · A101"))
        val first = book.coursesOn(day, emptyList()).first()
        val changes = listOf(CourseAdjustment(
            first.stableKey, first.name, book.plan(day).week, CourseAdjustment.KIND_SUSPEND,
        ))
        assertTrue(book.wakeCopy(day, changes, null).contains("09:50 · 课程乙 · B202"))
        assertFalse(CampusQuiet.active(book, at("08:00"), changes))
    }

    @Test fun classAndInternalBreakAreLiveButOnlyTheBeforeEdgeRings() {
        val before = plan("07:30").state!!
        assertTrue(before.shouldRing)
        assertEquals(ms("07:50"), before.untilMs)
        assertFalse(plan("07:31").state!!.shouldRing)
        val live = plan("07:50").state!!
        assertTrue(live.live)
        assertFalse(live.shouldRing)
        val pause = plan("08:35").state!!
        assertTrue(pause.body.contains("不用换教室"))
        assertFalse(pause.shouldRing)
        val change = plan("09:30").state!!
        assertTrue(change.body.contains("换教室：A101 → B202"))
        assertEquals("不用换教室", roomChange("A 101", "a101"))
        assertEquals("请核对教室", roomChange("", "B202"))
    }

    @Test fun suppressOrdinaryAlertsDuringClassLunchAndSleepWithoutDroppingNextBell() {
        for (t in listOf("00:25", "06:09", "08:00", "11:30", "12:15", "19:30", "20:40", "23:58")) {
            assertTrue(t, CampusQuiet.active(book, at(t)))
        }
        for (t in listOf("06:10", "09:35", "13:50", "15:50", "18:00")) {
            assertFalse(t, CampusQuiet.active(book, at(t)))
        }
        val lunch = plan("12:30")
        assertNull(lunch.state)
        assertTrue(ms("13:50") in lunch.wakeAtMs)
        val sleep = plan("22:45")
        assertNull(sleep.state)
        assertNull(sleep.brief)
        assertTrue(sleep.wakeAtMs.first() > ms("23:59"))
    }

    @Test fun oneBriefOnlyForActionableItemsWithinTheDismissalWindow() {
        assertNull(plan("15:49").brief)
        val brief = plan("15:50").brief!!
        assertEquals(CampusBrief.Type.AFTER_SCHOOL, brief.type)
        assertNull(brief.body { null })
        assertNull(brief.body { "  " })
        assertEquals("1 件待取 · 2 项待完成", brief.body { "1 件待取 · 2 项待完成" })
        assertTrue(brief.eligible(ms("15:51"), Long.MIN_VALUE))
        assertFalse(brief.eligible(ms("15:51"), day.toEpochDay()))
        assertFalse(brief.eligible(ms("16:00"), Long.MIN_VALUE))
        assertNull(plan("16:00").brief)
    }

    @Test fun beforeOnlyAndDismissedStillScheduleOneRealDismissalEdge() {
        assertEquals(ms("15:50"), plan("15:30", book.copy(classReminderOnStart = false)).briefAtMs)
        val key = plan("15:35").state!!.occurrenceKey
        val hidden = plan("15:35", dismissed = setOf(key))
        assertEquals(ms("15:50"), hidden.recoveryTarget())
        val running = plan("15:35")
        assertNull(running.briefAtMs)
        assertTrue(ms("15:50") in running.phaseAtMs)
    }

    @Test fun eveningPreviewRespectsTomorrowAndExpiresInsteadOfBecomingOvernightStandby() {
        val ending = plan("20:40")
        assertNull(ending.state)
        val brief = ending.brief!!
        assertEquals(CampusBrief.Type.REST, brief.type)
        assertTrue(brief.body { error("Do not access parcel or learning data") }!!.contains("07:50 · 课程丁 · D404"))
        assertNull(plan("20:50").brief)
        val off = book.copy(campus = book.campus.withOverride(day.plusDays(1), DayOverride(dayOff = true)))
        assertEquals("明天没有排课", plan("20:42", off).brief?.tomorrow)
        val noStudy = book.copy(campus = book.campus.withOverride(day, DayOverride(cancelStudy = true)))
        assertNull(plan("20:42", noStudy).brief)
    }

    @Test fun noOptInOrHolidayMeansNoBriefAndNoBriefAlarm() {
        val off = book.copy(campus = book.campus.withOverride(day, DayOverride(dayOff = true)))
        for (settings in listOf(
            off, book.copy(classReminderEnabled = false),
            book.copy(classReminderOnStart = false, classReminderBefore = false),
        )) {
            for (t in listOf("08:10", "15:50", "20:40")) {
                val state = plan(t, settings)
                assertNull(state.brief)
                assertNull(state.briefAtMs)
            }
        }
    }
}
