package com.schedule.rachelding

import com.schedule.rachelding.data.LoginSite
import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.notify.ClassNotice
import com.schedule.rachelding.notify.ClassNotice.Kind
import com.schedule.rachelding.ui.schedule.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class Campus94Test {
    private val even = LocalDate.of(2026, 12, 21)
    private val odd = even.plusWeeks(1)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val math = CustomCourse("高数", "A101", "王老师", 1, 1, 2, 1, 20, id = "math")
    private val book = AppSettings(year = 2026, termNumber = 1).updateTerm { it.copy(courses = listOf(math)) }
    private val enabled = book.copy(classReminderEnabled = true)
    private fun AppSettings.at(
        time: String, day: LocalDate = even, changes: List<CourseAdjustment> = emptyList(),
        muted: Set<String> = emptySet(),
    ) = ClassNotice.plan(day.atTime(LocalTime.parse(time)), this, changes, muted, zone)

    private fun ms(day: LocalDate, time: String) =
        day.atTime(LocalTime.parse(time)).atZone(zone).toInstant().toEpochMilli()

    @Test fun legacyPreferencesAndUnknownTemplateAreSafe() {
        val old = Json.decodeFromString<AppSettings>("""{"termNumber":1,"year":2026}""")
        assertTrue(old.campusGuideComplete)
        assertFalse(old.classReminderEnabled)
        assertEquals(6, old.maxPeriod)
        assertTrue(old.copy(periodPreset = "unknown").campusMode)
        assertEquals(ClassNotice.Plan(null, null), book.at("07:50"))
        assertEquals(ClassNotice.Plan(null, null),
            enabled.copy(classReminderBefore = false, classReminderOnStart = false).at("08:10"))
    }

    @Test fun switchingDoesNotRewriteCoursesOrBells() {
        val thirteen = math.copy(id = "last", name = "选修", startPeriod = 13, endPeriod = 13)
        val original = book.updateTerm { it.copy(courses = listOf(math, thirteen)) }
            .copy(campus = book.campus.copy(bellEdits = mapOf("NORMAL_12" to listOf(481, 526, 536, 581))))
        assertEquals("08:01", original.periodTimes(even).first().startText())
        val w = original.copy(periodPreset = "WZZY")
        assertEquals(13, w.maxPeriod)
        assertEquals(listOf("高数","选修"), w.coursesOn(even, emptyList()).map { it.name })
        assertFalse(w.plan(odd).study)
        assertFalse(w.plan(odd).run)
        assertFalse(w.plan(odd).runningWeek)
        assertEquals(w.periodTimes(even), w.periodTimes(odd))
        val restored = Json.decodeFromString<AppSettings>(Json.encodeToString(w)).copy(periodPreset = "")
        assertEquals(original, restored)
        assertEquals(listOf("高数", "晚自习"), restored.coursesOn(even, emptyList()).map { it.name })
        assertEquals(2, restored.customCourses.size)
        assertEquals("08:01", restored.periodTimes(even).first().startText())
    }

    @Test fun upstreamTimetablesHaveRealLastRowsAndNoStudySubstitution() {
        for (preset in PeriodPreset.entries) {
            val tgu = preset == PeriodPreset.TGU
            val last = if (tgu) 12 else 13
            val a = math.copy(name = "晚自习", startPeriod = 7, endPeriod = 7)
            val b = math.copy(id = "last", name = "选修", startPeriod = last, endPeriod = last)
            val s = enabled.copy(periodPreset = preset.name).updateTerm { it.copy(courses = listOf(a, b)) }
            val times = s.periodTimes(odd)
            assertEquals(last, times.size)
            assertEquals(if (tgu) "08:20" else "08:00", times.first().startText())
            assertEquals(if (tgu) "21:45" else "21:55", times.last().endText())
            assertEquals(preset, PeriodPreset.detect(times))
            assertTrue(times.zipWithNext().all { (p, q) -> p.valid && q.valid && p.end!! <= q.start!! })
            val first = s.coursesOn(odd, emptyList()).first()
            assertFalse(first.isStudy)
            assertEquals("第 7 节", first.slotLabel())
            val live = s.at("21:20", odd).state!!
            assertEquals(Kind.ONGOING, live.kind)
            assertTrue(live.title.contains("选修"))
            assertEquals(ms(odd, times.last().endText()), live.endAtMs)
            assertEquals(Kind.BEFORE, s.at("21:00", odd).state?.kind)
            assertTrue(s.coursesOn(odd.plusDays(1), emptyList()).isEmpty())
        }
    }

    @Test fun evenOddWeeksUseActualTeachingDayAndAlertOncePerBoundary() {
        val early = enabled.at("07:29").state!!
        assertEquals(Kind.NEXT, early.kind)
        assertEquals(ms(even, "07:30"), enabled.at("07:29").nextAtMs)
        assertFalse(early.alertDue)
        for ((date, clock, bell) in listOf(Triple(even, "07:30", "07:50"), Triple(odd, "07:50", "08:10"))) {
            val plan = enabled.at(clock, date)
            val before = plan.state!!
            assertEquals(Kind.BEFORE, before.kind)
            assertTrue(before.alertDue)
            assertEquals(20, before.remainingMinutes)
            assertEquals(ms(date, bell), before.untilMs)
            assertEquals(ms(date, clock) + 60_000L, plan.nextAtMs)
            assertEquals(Kind.ONGOING, enabled.at(bell, date).state?.kind)
            assertTrue(enabled.at(bell, date).state!!.alertDue)
            assertEquals(before.occurrenceKey, enabled.at(bell, date).state?.occurrenceKey)
        }
        assertFalse(enabled.at("07:31").state!!.alertDue)
        assertFalse(enabled.at("07:51").state!!.alertDue)
        assertEquals(Kind.NEXT, enabled.at("07:49", odd).state?.kind)
    }

    @Test fun linkedLectureAndStudyTrackEachBellNotJustTheEndOfTheBlock() {
        val first = enabled.at("08:30").state!!
        assertEquals(5, first.remainingMinutes)
        val pause = enabled.at("08:35").state!!
        assertEquals("课间", pause.shortText)
        assertEquals(10, pause.remainingMinutes)
        assertEquals(first.occurrenceKey, pause.occurrenceKey)
        assertTrue(pause.progress!! > first.progress!!)
        assertEquals("第 2/2 节", enabled.at("08:45").state?.shortText)
        assertFalse(enabled.at("08:45").state!!.alertDue)
        assertEquals(Kind.NEXT, enabled.at("09:30").state?.kind)
        val sunday = odd.minusDays(1)
        assertEquals("课间", enabled.at("19:46", sunday).state?.shortText)
        assertEquals(ms(sunday, "19:55"), enabled.at("19:46", sunday).state?.untilMs)
        assertEquals("第 2/2 节", enabled.at("20:30", sunday).state?.shortText)
        assertEquals(Kind.IDLE, enabled.at("20:40", sunday).state?.kind)
        assertEquals(ms(odd, "08:10"), enabled.at("20:40", sunday).state?.startAtMs)
        assertNull(enabled.at("19:20", even.plusDays(4)).state)
        assertFalse(enabled.copy(campus = book.campus.copy(firstYear = false)).at("19:15").state?.live == true)
    }

    @Test fun permissionFlagsAndAdvanceAreIndependent() {
        val beforeOnly = enabled.copy(classReminderOnStart = false)
        assertEquals(Kind.BEFORE, beforeOnly.at("07:45").state?.kind)
        assertNull(beforeOnly.at("08:01").state)
        val duringOnly = enabled.copy(classReminderBefore = false)
        assertEquals(Kind.NEXT, duringOnly.at("07:45").state?.kind)
        assertEquals(ms(even, "07:50"), duringOnly.at("07:45").nextAtMs)
        assertEquals(Kind.ONGOING, duringOnly.at("08:01").state?.kind)
        for (minutes in 5..30 step 5) {
            val custom = enabled.copy(classReminderAdvanceMinutes = minutes)
            assertEquals(ms(even, "07:50") - minutes * 60_000, custom.at("07:00").nextAtMs)
        }
        assertEquals(ms(even, "07:30"), enabled.copy(classReminderAdvanceMinutes = -1).at("07:00").nextAtMs)
    }

    @Test fun dismissedLessonStaysQuietThroughResumeAndBreak() {
        val muted = setOf(enabled.at("07:45").state!!.occurrenceKey)
        for (t in listOf("07:46", "08:00", "08:50", "09:39", "09:40")) {
            val mutedPlan = enabled.at(t, muted = muted)
            assertNull(mutedPlan.state)
            assertEquals(ms(even, "18:40"), mutedPlan.nextAtMs)
        }
        assertEquals(Kind.BEFORE, enabled.at("18:40", muted = muted).state?.kind)
        assertEquals(Kind.BEFORE, enabled.at("07:50", odd, muted = muted).state?.kind)
    }

    @Test fun respectsHolidaysHiddenSuspendedMovedAndBorrowedWeekdays() {
        val holiday = enabled.copy(campus = book.campus.withOverride(even, DayOverride(dayOff = true)))
        assertNotEquals(Kind.BEFORE, holiday.at("07:41").state?.kind)
        val move = CourseAdjustment(math.id, math.name, 16, CourseAdjustment.KIND_MOVE, 5, 3, 4, "B202")
        assertNotEquals(Kind.BEFORE, enabled.at("07:41", changes = listOf(move)).state?.kind)
        val moved = enabled.at("09:41", even.plusDays(4), listOf(move)).state!!
        assertEquals(Kind.BEFORE, moved.kind)
        assertTrue(moved.body.contains("B202"))
        assertNotEquals(Kind.BEFORE, enabled.at("07:42", changes = listOf(move.copy(kind = CourseAdjustment.KIND_SUSPEND))).state?.kind)
        val hidden = enabled.updateTerm { it.copy(hidden = setOf(math.id)) }
        assertNotEquals(Kind.BEFORE, hidden.at("07:42").state?.kind)
        val sat = odd.plusDays(5)
        val borrowed = enabled.copy(campus = book.campus.withOverride(sat, DayOverride(followDay = 1)))
        assertEquals(ms(sat,"08:10"), borrowed.at("07:59", sat).state?.startAtMs)
        assertEquals(ClassNotice.Plan(null, null), enabled.at("08:00", book.firstDay.plusWeeks(book.termWeeks.toLong())))
    }

    @Test fun gesturesMatchLinkedCampusAndOriginalResizableTemplates() {
        for (max in listOf(6, 12, 13)) {
            val state = ArrangeState(emptyList(), 20, visibleWeek = 16, maxPeriod = max)
            state.onGesture(GridGesture.Down(3, max, null, ArrangeDragMode.NEW))
            state.onGesture(GridGesture.Up)
            assertEquals(ArrangeSlot(3, if (max == 6) 5 else max, max), state.active)
            state.onGesture(GridGesture.Down(3, max, 0, ArrangeDragMode.TOP))
            state.onGesture(GridGesture.Drag(3, max - 2))
            state.onGesture(GridGesture.Up)
            assertEquals(if (max == 6) 3 else max - 2, state.active.start)
            assertEquals(if (max == 6) 4 else max, state.active.end)
            state.onGesture(GridGesture.Down(5, 2, null, ArrangeDragMode.NEW))
            state.onGesture(GridGesture.Drag(5, 5))
            state.onGesture(GridGesture.Up)
            assertEquals(if (max == 6) ArrangeSlot(5, 5, 6) else ArrangeSlot(5, 2, 5), state.active)
            assertTrue(state.build().all { it.startPeriod in 1..max && it.endPeriod in it.startPeriod..max })
        }
    }

    @Test fun eachPairPreservesItsNameAndHasOneSilentIntermission() {
        val names = listOf("高数", "英语", "程序设计")
        val classes = names.mapIndexed { i, name ->
            math.copy(name = name, id = "linked-$i", startPeriod = i*2+1, endPeriod = i*2+2)
        }
        val s = enabled.updateTerm { it.copy(courses = classes) }
        for (monday in listOf(even, odd)) {
            val pts = s.periodTimes(monday)
            for (i in names.indices) {
                val first = pts[i*2]
                val second = pts[i*2+1]
                val live = s.at(first.startText(), monday).state!!
                val pause = s.at(first.endText(), monday).state!!
                val resumed = s.at(second.startText(), monday).state!!
                assertEquals(1, listOf(live, pause, resumed).map { it.occurrenceKey }.distinct().size)
                assertTrue(listOf(live, pause, resumed).all { it.title.contains(names[i]) })
                assertTrue(live.body.contains("第 1/2 节"))
                assertTrue(pause.title.contains("课间休息"))
                assertTrue(pause.body.contains("还有 10 分钟上第 2 节"))
                assertTrue(resumed.body.contains("第 2/2 节"))
                assertTrue(live.alertDue)
                assertFalse(pause.alertDue)
                assertFalse(resumed.alertDue)
                assertTrue(live.progress!! < pause.progress!! && pause.progress < resumed.progress!!)
            }
        }
    }

    @Test fun webViewsStayOnChosenServiceAndRejectLookalikes() {
        val s = LoginSite.PDD
        assertTrue(LoginSite.TAOBAO.accepts("https://login.m.taobao.com/login.htm"))
        assertTrue(LoginSite.PDD.accepts("https://mobile.yangkeduo.com/"))
        for (url in listOf("http://mobile.yangkeduo.com/", "https://notyangkeduo.com/",
            "https://mobile.yangkeduo.com.example.invalid/", "https://mobile.yangkeduo.com:9000/",
            "https://other.invalid@mobile.yangkeduo.com/", "file:///login", "https://taobao.com/")) {
            assertFalse(url, s.accepts(url))
        }
    }
}
