package com.schedule.rachelding

import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.ui.agenda.*
import com.schedule.rachelding.widget.WidgetData
import com.schedule.rachelding.widget.WidgetStatus
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CampusCalendarTest {
    private val s = AppSettings(year = 2026, termNumber = 1)
    private val even = LocalDate.of(2026, 12, 21)
    private val odd = even.plusWeeks(1)
    private val sunday = odd.minusDays(1)
    private val math = CustomCourse("高数", "A101", "王老师", 1, 1, 2, 1, 20)
    private val book = s.updateTerm { it.copy(courses = listOf(math)) }

    @Test fun week16and17CoverEveryWeekdayAndAllArrivalChecks() {
        assertEquals(LocalDate.of(2026, 9, 7), s.firstDay)
        assertTrue(s.termWeeks >= 17)
        for ((start, week) in listOf(even to 16, odd to 17)) {
            for (day in 1..7) {
                val p = s.plan(start.plusDays(day - 1L))
                val run = week == 17 && day <= 5
                val study = day <= 4 || day == 7
                assertEquals(week, p.week)
                assertTrue(p.inTerm)
                assertEquals(run, p.run)
                assertEquals(study, p.study)
                assertEquals(if (run) listOf("06:40", "06:50") else emptyList(), p.runningArrival.map(::clockText))
                assertEquals(if (week == 17) listOf("07:50","08:00","08:10") else listOf("07:30","07:40","07:50"),
                    (p.morningArrival + p.morning).map(::clockText))
                assertEquals(listOf("13:50","14:00","14:10"), (p.afternoonArrival + p.afternoon).map(::clockText))
                assertEquals(if (study) listOf("18:40","18:50") else emptyList(), p.studyArrival.map(::clockText))
                val timeline = s.coursesOn(p.date, emptyList())
                assertEquals(if (study) 1 else 0, timeline.size)
                if (study) {
                    val c = timeline.single()
                    assertEquals("晚自习", c.name)
                    assertEquals(LocalTime.of(19,0), c.startClock(s.periodTimes(week)))
                    assertEquals(LocalTime.of(20,40), c.endClock(s.periodTimes(week)))
                }
            }
        }
        assertTrue(s.plan(LocalDate.of(2027, 1, 1)).run)
        assertFalse(s.plan(odd.plusWeeks(1)).run)
        assertTrue(s.plan(odd.plusWeeks(2)).run)
    }

    @Test fun weekBeforeStartAndWeekAfterEndAreNeverActive() {
        for (d in listOf(s.firstDay.minusWeeks(1), s.firstDay.plusWeeks(s.termWeeks.toLong()))) {
            assertFalse(s.plan(d).inTerm)
            assertFalse(s.plan(d).run)
            assertFalse(s.plan(d).study)
            assertTrue(book.coursesOn(d, emptyList()).isEmpty())
        }
        assertTrue(book.slots(0, emptyList()).isEmpty())
        assertTrue(book.slots(21, emptyList()).isEmpty())
    }

    @Test fun manualOnceKeepsItsIdentityEvenIfFirstBellChanges() {
        val before = book.coursesOn(even, emptyList()).first()
        val after = book.coursesOn(odd, emptyList()).first()
        assertEquals(before, after)
        assertEquals(math.id, before.stableKey)
        assertEquals("07:50", before.startClock(s.periodTimes(16)).toString())
        assertEquals("08:10", after.startClock(s.periodTimes(17)).toString())
        assertEquals(LocalTime.of(9,30), before.endClock(s.periodTimes(16)))
        assertEquals(LocalTime.of(9,50), after.endClock(s.periodTimes(17)))
        assertTrue(s.periodTimes(17).all { it.valid })
        assertEquals(7, s.periodTimes(16).size)
        assertEquals(1, book.customCourses.size)
        assertEquals(book, Json.decodeFromString<AppSettings>(Json.encodeToString(book)))
    }

    @Test fun previewIsOncePerTargetMondayNotOnMondayOrDuringClass() {
        fun preview(d: LocalDate, time: String, seen: Long = Long.MIN_VALUE, pending: Boolean = false,
                    config: CampusConfig = s.campus) =
            config.preview(s.firstDay, s.termWeeks, d, LocalTime.parse(time), seen, pending)
        assertNull(preview(sunday, "20:39"))
        assertNull(preview(sunday, "20:40", pending = true))
        assertNull(preview(sunday, "23:59", seen = odd.toEpochDay()))
        assertNull(preview(odd, "20:45"))
        assertNull(preview(sunday.minusDays(1), "21:00"))
        assertNull(preview(s.firstDay.plusWeeks(20).minusDays(1), "21:00"))
        assertTrue(preview(sunday, "20:40")!!.run)
        assertEquals(odd, preview(sunday, "20:40")!!.date)
        assertFalse(preview(sunday.plusWeeks(1), "20:40", odd.toEpochDay())!!.run)
        val later = s.campus.copy(eveningEnd = 1260)
        assertNull(preview(sunday, "20:59", config = later))
        assertNotNull(preview(sunday, "21:00", config = later))
        val cancelled = s.campus.withOverride(sunday, DayOverride(cancelStudy = true))
        assertNull(preview(sunday, "19:00", config = cancelled))
        assertNotNull(preview(sunday, "20:40", config = cancelled))
    }

    @Test fun exceptionsAreIndependentAndNeverShiftRotation() {
        val config = s.campus.withOverride(odd, DayOverride(cancelRun = true))
            .withOverride(odd.plusDays(1), DayOverride(cancelStudy = true))
            .withOverride(odd.plusDays(2), DayOverride(dayOff = true))
        val local = book.copy(campus = config)
        assertFalse(local.plan(odd).run)
        assertTrue(local.plan(odd).study)
        assertEquals(490, local.plan(odd).morning)
        assertTrue(local.plan(odd.plusDays(1)).run)
        assertFalse(local.plan(odd.plusDays(1)).study)
        assertFalse(local.plan(odd.plusDays(2)).run)
        assertTrue(local.coursesOn(odd.plusDays(2), emptyList()).isEmpty())
        assertTrue(local.plan(odd.plusDays(3)).run)
        assertFalse(local.plan(odd.plusWeeks(1)).run)
        assertTrue(config.withOverride(odd, DayOverride()).plan(s.firstDay, s.termWeeks, odd).run)
        assertTrue(config.preview(s.firstDay, s.termWeeks, sunday, LocalTime.of(21,0), 0, false)!!
            .previewText().contains("停操"))
    }

    @Test fun followingAnotherDayBorrowsOnlyClasses() {
        val sat = odd.plusDays(5)
        val cfg = s.campus.withOverride(sat, DayOverride(followDay = 1))
        val local = book.copy(campus = cfg)
        val classOnSat = local.coursesOn(sat, emptyList()).single()
        assertEquals(math.id, classOnSat.stableKey)
        assertEquals(6, classOnSat.dayOfWeek)
        assertFalse(local.plan(sat).run)
        assertFalse(local.plan(sat).study)
        assertEquals(1, local.coursesOn(odd, emptyList()).first().dayOfWeek)
    }

    @Test fun sundayIsOneBlockEvenIfManualOrWeekendColumnsAreHidden() {
        val study = math.copy(name = "晚自习", dayOfWeek = 7, place = "教室")
        val local = s.copy(showWeekend = false).updateTerm { it.copy(courses = listOf(study)) }
        val single = local.coursesOn(sunday, emptyList()).single()
        assertTrue(single.isStudy)
        assertEquals("教室", single.place)
        assertEquals(study.id, single.stableKey)
        assertTrue(local.copy(campus = s.campus.withOverride(sunday, DayOverride(cancelStudy = true)))
            .coursesOn(sunday, emptyList()).isEmpty())
    }

    @Test fun oneOffChangesDoNotEditTheOtherWeek() {
        val rule = CourseAdjustment(math.id, math.name, 17, CourseAdjustment.KIND_MOVE, 5, 3, 4, "B202")
        assertTrue(book.slots(17, listOf(rule)).any { it.movedAway })
        assertTrue(book.coursesOn(odd, listOf(rule)).single().isStudy)
        assertEquals("B202", book.coursesOn(odd.plusDays(4), listOf(rule)).single().place)
        assertEquals(math.place, book.coursesOn(even, listOf(rule)).first().place)
        val stop = rule.copy(kind = CourseAdjustment.KIND_SUSPEND)
        assertTrue(book.coursesOn(odd, listOf(stop)).single().isStudy)
        assertEquals(math.id, book.coursesOn(odd, emptyList()).first().stableKey)
    }

    @Test fun agendaAndWidgetNeverSkipAnUntimedClassOrGuessItsDuration() {
        // Damaged or incomplete legacy bells must not turn into fabricated class states.
        val pts = book.periodTimes(17).toMutableList().apply { this[1] = PeriodTime(2, -1, -1, -1, -1) }
        val lessons = book.coursesOn(odd, emptyList())
        fun slots(h: Int, m: Int) = dailyTimeline(lessons, pts, LocalTime.of(h,m))
        fun snapshot(h: Int, m: Int) = WidgetData.snapshot(book, emptyList(), odd, LocalTime.of(h,m))
        assertEquals(listOf(SlotState.UNTIMED, SlotState.LATER), slots(8,20).map { it.state })
        assertEquals(WidgetStatus.Kind.COUNTDOWN, snapshot(8,0).status.kind)
        assertEquals("10", snapshot(8,0).status.bigNumber)
        assertEquals(LocalTime.of(8,10), snapshot(8,30).today.first().start)
        assertEquals(SlotState.ONGOING, slots(19,0).last().state)
        assertEquals(WidgetStatus.Kind.IN_CLASS, snapshot(20,39).status.kind)
        assertEquals(SlotState.DONE, slots(20,40).last().state)
        assertEquals(WidgetStatus.Kind.DAY_OVER, snapshot(20,40).status.kind)
    }

    @Test fun whenBellsBecomeAvailableOnlyTheirOwnWeekChanges() {
        // Synthetic test inputs, not defaults or actual school bells.
        val config = s.campus.copy(regular = listOf(PeriodTime(1,7,50,8,30), PeriodTime(2,8,40,9,20)))
        val times = config.periods(16, SeasonBells.WINTER)
        val classes = book.coursesOn(even, emptyList())
        assertEquals(SlotState.NEXT, dailyTimeline(classes,times,LocalTime.of(7,49)).first().state)
        assertEquals(SlotState.ONGOING, dailyTimeline(classes,times,LocalTime.of(7,50)).first().state)
        assertEquals(SlotState.DONE, dailyTimeline(classes,times,LocalTime.of(9,20)).first().state)
        assertEquals(SlotState.ONGOING, dailyTimeline(classes,config.periods(17, SeasonBells.WINTER),LocalTime.of(8,15)).first().state)
    }

    @Test fun widgetLooksAheadAcrossTheWeekBoundary() {
        val holiday = book.copy(campus = s.campus.withOverride(sunday, DayOverride(dayOff = true)))
        val snap = WidgetData.snapshot(holiday, emptyList(), sunday, LocalTime.of(21,0))
        assertTrue(snap.today.isEmpty())
        assertEquals(LocalTime.of(8,10), snap.tomorrow.first().start)
    }

    @Test fun navigationAndOldShortcutsAreSanitized() {
        assertEquals(listOf("首页","课程","快递","生活","我的"), BottomBarConfig().visible.map(TabId::label))
        val stale = listOf("xuexitong", "homework", "notices", "exam", "ujing", "seat", "power", "grades", "express", "express")
        assertEquals(listOf("express"), QuickAppsConfig.sanitize(stale))
        assertEquals(listOf("express"), SheetToolsConfig.sanitize(stale))
        val fixed = BottomBarConfig(visible = stale, hidden = listOf("xuexitong", "course")).sanitized()
        assertEquals(listOf("express", "profile"), fixed.visible)
        assertEquals(setOf("schedule", "course", "life"), fixed.hidden.toSet())
        assertEquals(listOf("timetable","campus_calendar","express","learning"), QuickAppsConfig.sanitize(listOf("homework")))
        assertEquals(listOf("course","schedule","life","profile"), BottomBarConfig(
            visible = listOf("course","xuexitong","schedule","profile"), schema=1).migrated().sanitized().visible)
    }
}
