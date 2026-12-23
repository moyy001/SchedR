package com.schedule.rachelding.ui.schedule

import com.schedule.rachelding.data.model.CampusConfig
import com.schedule.rachelding.data.model.CustomCourse
import com.schedule.rachelding.data.model.MANUAL_PERIODS
import com.schedule.rachelding.data.model.SeasonBells
import com.schedule.rachelding.data.model.SELF_STUDY
import com.schedule.rachelding.data.model.weekSlots
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class ManualScheduleTest {
    private val termStart = LocalDate.of(2026, 9, 7)
    private val config = CampusConfig()
    private val manual = CustomCourse("语文", dayOfWeek = 1, startPeriod = 1, endPeriod = 2,
        startWeek = 1, endWeek = 20).toCourseBlock()
    private val evening = config.weekSlots(termStart, 20, 17, emptyList())
        .single { it.course.dayOfWeek == 1 }.course

    @Test fun oneNewCourseCoversBothSchedulesByDefault() {
        val draft = buildArrangeState(emptyList(), 20, 17)
        draft.name = "语文"
        draft.onGesture(GridGesture.Down(1, 1, null, ArrangeDragMode.NEW))
        val block = draft.build().single().toCourseBlock()
        assertEquals((1..20).toList(), block.weeks)
        assertEquals(17, draft.visibleWeek)
        assertEquals("07:50", config.periods(16, SeasonBells.WINTER)[block.startPeriod - 1].startText())
        assertEquals("08:10", config.periods(17, SeasonBells.WINTER)[block.startPeriod - 1].startText())
    }

    @Test fun eitherHalfSelectsTheSameCourseAndDraggingNeverEntersEvening() {
        val draft = ArrangeState(emptyList(), 20, visibleWeek = 17)
        for (p in 1..6) {
            val a = if (p <= 2) 1 else if (p <= 4) 3 else 5
            draft.onGesture(GridGesture.Down(1, p, null, ArrangeDragMode.NEW))
            draft.onGesture(GridGesture.Up)
            assertEquals(ArrangeSlot(1, a, a + 1), draft.active)
        }
        draft.onGesture(GridGesture.Down(1, 6, 0, ArrangeDragMode.MOVE))
        draft.onGesture(GridGesture.Drag(2, 4))
        assertEquals(ArrangeSlot(2, 3, 4), draft.active)
        draft.onGesture(GridGesture.Drag(4, SELF_STUDY))
        assertEquals(ArrangeSlot(4, 5, MANUAL_PERIODS), draft.active)
        draft.onGesture(GridGesture.Up)
        draft.onGesture(GridGesture.Drag(1, 1))
        assertEquals(ArrangeSlot(4, 5, 6), draft.active)
    }

    @Test fun addSlotDoesNotDuplicateActiveAndWeekSelectionCanRestart() {
        val draft = ArrangeState(emptyList(), 20, visibleWeek = 17)
        draft.addSlot()
        assertEquals(listOf(ArrangeSlot(1, 1, 2), ArrangeSlot(1, 3, 4)), draft.slots)
        draft.pickWeek(17)
        draft.pickWeek(16)
        assertEquals(setOf(16, 17), draft.weekSet)
        draft.pickWeek(18)
        assertEquals(setOf(18), draft.weekSet)
    }

    @Test fun compactEveningPositionLeavesTheDomainPeriodUnchanged() {
        val cards = cardPositions(listOf(manual, evening), studyRow = 7)
        val card = cards.single { it.course.isAutoStudy }
        assertEquals(6f, card.top, 0f)
        assertEquals(7f, card.bottom, 0f)
        assertEquals(SELF_STUDY, card.course.startPeriod)
        val rows = config.periods(17, SeasonBells.WINTER)
        assertNotNull(nowLineY(rows, 64f, 8 * 60 + 12))
        assertNull(nowLineY(rows, 64f, 16 * 60))
        assertEquals(6.5f * 64f, nowLineY(rows, 64f, 19 * 60 + 50)!!, 0.01f)
    }

    @Test fun bothHalvesAndTheBreakShareOneCourseAndEveningIsSeparate() {
        val list = listOf(manual, evening)
        val periods = config.periods(17, SeasonBells.WINTER)
        assertEquals("语文", computeCourseStatus(list, periods, LocalTime.of(8, 12))?.name)
        assertTrue(computeCourseStatus(list, periods, LocalTime.of(9, 0))!!.title.contains("课间休息"))
        assertEquals("语文", computeCourseStatus(list, periods, LocalTime.of(9, 5))?.name)
        assertTrue(computeCourseStatus(list, periods, LocalTime.of(19, 50))!!.title.contains("课间休息"))
        val active = computeCourseStatus(list, periods, LocalTime.of(19, 10))
        assertEquals("晚自习", active?.name)
        assertTrue(active?.autoFocus == true)
        assertNull(computeCourseStatus(list, periods, LocalTime.of(20, 40)))
    }
}
