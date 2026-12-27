package com.schedule.rachelding

import com.schedule.rachelding.data.TermSpec
import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.notify.ClassNotice
import com.schedule.rachelding.notify.classNotificationExpiry
import com.schedule.rachelding.ui.agenda.*
import com.schedule.rachelding.ui.schedule.*
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CalendarFixtureTest {
    private val s = CalendarFixture.fresh()
    private val m = LocalDate.of(2026, 12, 21)
    private val enabled = s.copy(classReminderEnabled = true)
    private fun AppSettings.day(d: LocalDate) = coursesOn(d, emptyList())
    private fun AppSettings.at(d: LocalDate, t: String) =
        ClassNotice.plan(d.atTime(LocalTime.parse(t)), this, emptyList()).state
    private fun roundTrip(x: AppSettings) = CalendarFixture.upgrade(Json.decodeFromString<AppSettings>(Json.encodeToString(x)))

    @Test fun guideNamesOurClassIndependentlyOfTheRetiredExtraPeriod() {
        assertTrue(CalendarFixture.showCalendarHint(s))
        assertTrue(CalendarFixture.showCalendarHint(roundTrip(legacy(original))))
        assertTrue(CalendarFixture.showCalendarHint(legacy(original.copy(name = "选修"))))
        assertFalse(CalendarFixture.showCalendarHint(s.copy(year = 2027)))
        assertFalse(CalendarFixture.showCalendarHint(s.updateTerm { it.copy(courses = emptyList()) }))
        assertFalse(CalendarFixture.showCalendarHint(s.updateTerm { it.copy(firstMonday = m.toEpochDay()) }))
    }

    @Test fun stableTemplateHasTheRightAnchorAndTeachingWindow() {
        assertFalse(s.classReminderEnabled)
        assertFalse(s.campusGuideComplete)
        assertEquals(21, s.termWeeks)
        assertEquals(18, s.todayWeek(m))
        assertEquals(LocalDate.of(2026, 8, 24), s.firstDay)
        assertEquals(17, s.customCourses.size)
        assertEquals(6, s.maxPeriod)
        assertFalse(s.semester.extraPair)
        assertEquals(s.customCourses.size, s.customCourses.map { it.id }.distinct().size)
        assertEquals(s, CalendarFixture.fresh())
        assertTrue(s.day(s.firstDay).isEmpty())
        assertEquals("实验课1", s.day(LocalDate.of(2026, 8, 31)).first().name)
        assertEquals(3, s.day(LocalDate.of(2027, 1, 15)).size)
        assertFalse(s.plan(LocalDate.of(2027, 1, 17)).inTerm)
        assertTrue(s.day(LocalDate.of(2027, 1, 17)).isEmpty())
        assertTrue(s.slots(22, emptyList()).isEmpty())
    }

    @Test fun everyCellOfTheWeekMatchesTheSheet() {
        val week = listOf(
            listOf("实验课1@教室1","实验课2@教室1","实验课3@教室1"),
            listOf("实验课4@教室1","实验课5@教室3","实验课6@教室2"),
            listOf("实验课4@教室1","实验课8@教室2","实验课1@教室1"),
            listOf("实验课6@教室2","实验课9@"),
            listOf("实验课2@教室1","实验课10@教室4","实验课8@教室2"),
            emptyList(),emptyList()
        )
        week.forEachIndexed { i, expected ->
            val day = s.day(m.plusDays(i.toLong()))
            val actual = day.filterNot { it.isStudy }
            assertEquals(expected,actual.map { it.name+"@"+it.place })
            assertEquals(i in 0..3 || i == 6, day.any { it.isStudy })
            actual.forEachIndexed { j, c ->
                assertEquals(j*2+1, c.startPeriod)
                assertEquals(j*2+2, c.endPeriod)
                assertTrue(c.teacher.isNotBlank())
            }
        }
    }

    @Test fun onlyFourWednesdayLessonsChangeAndNoneOverlap() {
        for (week in 2..21) {
            val courses = s.slots(week, emptyList()).map { it.course }.filterNot { it.isStudy }
            assertEquals(14,courses.size)
            assertEquals(14,courses.distinctBy { it.dayOfWeek to it.startPeriod }.size)
            val wed = courses.single { it.dayOfWeek == 3 && it.startPeriod == 1 }
            val policy = week in listOf(8,10,12,14)
            assertEquals(if (policy) "实验课7" else "实验课4",wed.name)
            assertEquals(if (policy) "教师7" else "教师4",wed.teacher)
            assertEquals("教室1",wed.place)
        }
    }

    @Test fun notificationWatchdogCannotCancelThePromotedCardAtTheAlarmBoundary() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        fun millis(t: String) = m.atTime(LocalTime.parse(t)).atZone(zone).toInstant().toEpochMilli()
        for ((time,boundary) in listOf("07:29:50" to "07:30", "07:49:50" to "07:50", "09:29:50" to "09:30")) {
            val plan = ClassNotice.plan(m.atTime(LocalTime.parse(time)),enabled,emptyList(),zone=zone)
            val alarm = requireNotNull(plan.nextAtMs)
            assertEquals(millis(boundary),alarm)
            assertEquals(alarm + 15_000L,classNotificationExpiry(alarm))
            val next = enabled.at(m,boundary)
            assertTrue(next?.live == true)
            assertTrue(next?.alertDue == true)
        }
    }

    private val original = CustomCourse(
        "实验课11", "教室5", "教师11", 1, 7, 8, 2, 21, id="fixture-term-1-7-2-21-all",
    )
    private fun legacy(vararg extras: CustomCourse) = s.updateTerm { sem ->
        sem.copy(courses=sem.courses + extras.toList(), extraPair=true)
    }
    private val extended = legacy(original.copy(name="社团活动",id="my-extra"))

    @Test fun freshAndUpgradedTermSkipTheRetiredPairButKeepEveningStudy() {
        val before = legacy(original).updateTerm { it.copy(hidden=setOf(original.id)) }
        val after = roundTrip(before)
        assertEquals(s, after)
        assertEquals(after, roundTrip(after))
        assertEquals(after, CalendarFixture.applyTo(after))
        assertEquals(listOf(1,3,5,7), after.day(m).map { it.startPeriod })
        assertTrue(after.day(m).last().isStudy)
        assertEquals("19:00", after.day(m).last().startClock(after.periodTimes(m)).toString())
        assertEquals("下一节 · 晚自习",enabled.at(m,"16:05")?.title)
        assertFalse(after.day(m).any { it.name.contains("原选修") })
        val another = before.copy(year=2027,semesters=mapOf("2027/1" to before.semester))
        assertEquals(another, roundTrip(another))
        val switched=legacy(original).copy(year=2027)
        assertEquals(s.semester, roundTrip(switched).semesters["2026/1"])
    }

    @Test fun upgradedTermKeepsUserEditedOrManuallyDuplicatedClasses() {
        for (course in listOf(original.copy(place="B301"), original.copy(teacher="老师"),
            original.copy(name="选修"), original.copy(startWeek=6), original.copy(id="user"))) {
            val settings = legacy(course)
            assertEquals(settings, roundTrip(settings))
        }
        val manual=original.copy(id="manual")
        val result=roundTrip(legacy(original, manual))
        assertEquals(8,result.maxPeriod)
        assertEquals(manual,result.customCourses.last())
        assertEquals(1,result.customCourses.count { it.name==original.name })
    }

    @Test fun pendingCustomPairDoesNotMoveStudyOrInventATimeOrAnAlarm() {
        val s = extended
        val enabled = s.copy(classReminderEnabled=true)
        val day = s.day(m)
        val pts = s.periodTimes(m)
        assertEquals((1..9).toList(),pts.map { it.period })
        assertNull(pts[6].start)
        assertNull(pts[7].end)
        assertEquals(9,day.last().startPeriod)
        assertEquals("19:00",day.last().startClock(pts).toString())
        assertEquals("20:40",day.last().endClock(pts).toString())
        val line = dailyTimeline(day,pts,LocalTime.of(16,10))
        assertEquals(SlotState.UNTIMED,line[3].state)
        for (minute in 950..1119 step 5) {
            val status=enabled.at(m,LocalTime.ofSecondOfDay(minute*60L).toString())
            assertNotEquals(true,status?.live)
            assertFalse(status?.title.orEmpty().contains("社团活动"))
        }
        assertEquals("即将上课 · 晚自习",enabled.at(m,"18:40")?.title)
        assertTrue(enabled.at(m,"19:50")!!.title.contains("课间休息"))
        assertFalse(s.copy(campus=s.campus.copy(firstYear=false)).day(m).any { it.isStudy })
    }

    @Test fun editingExtraBellsImmediatelyEnablesTheRightReminderThenCanBeCleared() {
        val s = extended
        val enabled = s.copy(classReminderEnabled=true)
        val winter=BellRule.WINTER_78
        val bells=listOf(960,1005,1015,1060)
        val configured=roundTrip(enabled.copy(campus=s.campus.withTimes(winter,bells)))
        assertEquals("16:00",configured.periodTimes(m)[6].startText())
        assertEquals("17:40",configured.periodTimes(m)[7].endText())
        assertEquals("19:00",configured.periodTimes(m)[8].startText())
        assertEquals("即将上课 · 社团活动",configured.at(m,"15:51")?.title)
        assertTrue(configured.at(m,"16:45")!!.body.contains("还有 10 分钟上第 2 节"))
        assertTrue(configured.at(m,"16:56")!!.body.contains("第 2/2 节"))
        assertNull(configured.periodTimes(LocalDate.of(2026,9,7))[6].start)
        assertNull(configured.copy(campus=configured.campus.withTimes(winter,emptyList())).periodTimes(m)[6].start)
        assertEquals(s.customCourses,configured.customCourses)
        assertTrue(configured.campus.bells.error(winter,listOf(960,970))!=null)
        assertTrue(configured.campus.bells.error(winter,listOf(930,975,985,1030))!=null)
        assertTrue(configured.campus.bells.error(winter,listOf(1020,1065,1075,1121))!=null)
        assertTrue(configured.campus.bells.error(BellRule.WINTER_56,listOf(850,895,905,965))!=null)
    }

    @Test fun drillAndClassPhaseComeFromSameWeek() {
        for ((date,start) in listOf(m to "07:50", m.plusWeeks(1) to "08:10")) {
            val expectedRun = date != m
            for (i in 0L..6L) {
                val d=date.plusDays(i)
                assertEquals(i < 5 && expectedRun,s.plan(d).run)
            }
            val at=LocalTime.parse(start)
            assertEquals(at,s.periodTimes(date).first().start)
            assertNull(s.at(date, start))
            val pre=enabled.at(date, at.minusMinutes(20).toString())!!
            assertEquals(ClassNotice.Kind.BEFORE,pre.kind)
            assertTrue(pre.title.contains("实验课1") && pre.body.contains("教室1") && pre.alertDue)
            assertTrue(enabled.at(date,start)!!.alertDue)
            val pause=enabled.at(date, at.plusMinutes(45).toString())!!
            assertTrue(pause.title.contains("课间休息"))
            assertFalse(pause.alertDue)
            val second=enabled.at(date,at.plusMinutes(55).toString())!!
            assertEquals(pre.occurrenceKey, second.occurrenceKey)
            assertFalse(second.alertDue)
            assertTrue(second.body.contains("第 2/2 节"))
        }
    }

    @Test fun existingDataEditsDeletionsAndOtherTermsSurviveUpgrade() {
        val existing=AppSettings(year=2026,termNumber=1).updateTerm {
            it.copy(courses=listOf(s.customCourses.first().copy(name="原课程",id="user")))
        }
        assertEquals(existing,roundTrip(existing))
        assertEquals(6,roundTrip(existing).maxPeriod)
        val merged=CalendarFixture.applyTo(existing)
        assertEquals("原课程",merged.day(m).first().name)
        assertEquals(1,merged.day(m).count { it.startPeriod==1 })
        assertEquals(merged,CalendarFixture.applyTo(merged))
        val edited=s.customCourses.first().copy(name="英语精读",place="B202",teacher="甲",dayOfWeek=4,startPeriod=5,endPeriod=6)
        val saved=s.updateTerm { it.copy(courses=listOf(edited)) }
        assertEquals(edited,roundTrip(saved).customCourses.single())
        assertTrue(roundTrip(saved.updateTerm { it.copy(courses=emptyList()) }).customCourses.isEmpty())
        val other=s.copy(termNumber=2)
        assertTrue(roundTrip(other).customCourses.isEmpty())
        assertEquals(other,CalendarFixture.applyTo(other))
        assertEquals(6,other.maxPeriod)
        assertEquals(13,s.copy(periodPreset="WZZY").maxPeriod)
        assertEquals(TermSpec(2026,1),s.term)
    }

    @Test fun eighthRowSnapsToSevenAndNeverCollidesWithStudy() {
        val s = extended
        assertEquals(ArrangeSlot(1,7,8),linkedSlot(1,8,s.maxPeriod))
        val draft=ArrangeState(emptyList(),21,visibleWeek=18,maxPeriod=8)
        draft.onGesture(GridGesture.Down(1,8,null,ArrangeDragMode.NEW))
        draft.onGesture(GridGesture.Up)
        assertEquals(ArrangeSlot(1,7,8),draft.active)
        val cards=cardPositions(s.day(m),9)
        assertEquals(6f,cards.single { it.course.startPeriod==7 }.top)
        assertEquals(8f,cards.single { it.course.isStudy }.top)
        assertTrue(cards.all { it.lanes==1 })
    }

    @Test fun extendedRowsFitWhileLargeFontAndOrdinarySemestersKeepTheirSpacing() {
        assertEquals(40f,scheduleRowHeight(8,1f).value,0f)
        assertEquals(50f,scheduleRowHeight(8,1.3f).value,0f)
        assertTrue(scheduleRowHeight(8,1.6f).value >= 60f)
        for (count in listOf(6,12,13)) assertEquals(50f,scheduleRowHeight(count,1f).value,0f)
    }

    @Test fun hidingAClassAndMovingItOnceNeverMakesItReappearByName() {
        val s = extended
        val custom=s.day(m).single { it.startPeriod==7 }
        val moved=CourseAdjustment(custom.stableKey,custom.name,18,CourseAdjustment.KIND_MOVE,
            targetDayOfWeek=4,targetStartPeriod=7,targetEndPeriod=8)
        assertFalse(s.coursesOn(m,listOf(moved)).any { it.stableKey==custom.stableKey })
        assertTrue(s.coursesOn(m.plusDays(3),listOf(moved)).any { it.stableKey==custom.stableKey })
        assertTrue(s.coursesOn(m.plusWeeks(1),listOf(moved)).any { it.stableKey==custom.stableKey })
        val hidden=roundTrip(s.updateTerm { it.copy(hidden=setOf(custom.stableKey)) })
        assertFalse(CalendarFixture.applyTo(hidden).day(m).any { it.stableKey==custom.stableKey })
        assertTrue(hidden.day(m).any { it.isStudy })
    }
}
