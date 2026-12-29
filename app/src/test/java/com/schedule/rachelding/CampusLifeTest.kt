package com.schedule.rachelding

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.notify.ClassNotice
import com.schedule.rachelding.ui.agenda.*
import com.schedule.rachelding.ui.schedule.fittedRowHeight
import com.schedule.rachelding.ui.schedule.CourseDetailFit
import com.schedule.rachelding.ui.schedule.teacherInk
import com.schedule.rachelding.ui.schedule.courseDetailInk
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CampusLifeTest {
    private val tue = LocalDate.of(2026, 12, 22) // 18 周
    private val wed = tue.plusDays(1)
    private val fri = tue.plusDays(3)
    private val s = CalendarFixture.fresh()
    private val on = s.copy(wakeReminderEnabled = true)
    private val none = emptyList<CourseAdjustment>()
    private val never = Long.MIN_VALUE

    private fun AppSettings.at(time: String, date: LocalDate = tue): LifeCard? {
        val now = LocalTime.parse(time)
        val slots = dailyTimeline(coursesOn(date, none), periodTimes(date), now)
        return schoolLife(plan(date), now, slots, schoolMorning(date, none),
            schoolMorning(date.plusDays(1), none), if (wakeReminderEnabled) "开" else "关")
    }

    @Test fun at2147TheStudentSeesTonightAndTheRealFirstClassTomorrow() {
        val life = s.at("21:47")!!
        assertEquals(LifePhase.SLEEP, life.phase)
        assertEquals("21:40 已熄灯", life.label)
        assertTrue(life.title.contains("睡觉"))
        assertEquals("明早 06:10 起床", life.wakeLine)
        assertEquals("关", life.status)
        assertTrue(life.foldHistory)
        assertEquals(wed, life.date)
        for (v in listOf("07:30", "07:40", "07:50", "实验课4", "教室1"))
            assertTrue(v, life.note!!.contains(v))
        assertFalse(life.note!!.contains("跑操"))
        assertEquals("开", on.at("21:47")!!.status)
    }

    @Test fun ordinaryDayCoversTheBellBoundariesWithoutTakingOverClass() {
        for (time in listOf("07:40","07:49","07:50","08:35","08:44","08:45","09:30",
            "11:29","13:50","14:10","14:55","15:49","18:40","19:00","19:45","19:55","20:39"))
            assertNull(time, s.at(time))
        assertEquals(LifePhase.NOON, s.at("11:30")!!.phase)
        assertTrue(s.at("13:49")!!.detail!!.contains("13:50"))
        assertEquals(LifePhase.EVENING, s.at("15:50")!!.phase)
        assertTrue(s.at("18:39")!!.detail!!.contains("18:50"))
        assertEquals(LifePhase.REST, s.at("20:40")!!.phase)
        assertEquals("晚自习已结束", s.at("21:39")!!.label)
        assertEquals(LifePhase.SLEEP, s.at("21:40")!!.phase)
        assertEquals(LifePhase.SLEEP, s.at("23:59")!!.phase)
    }

    @Test fun midnightUsesTodayAndDoesNotPretendTomorrowIsTheDayAfter() {
        for (t in listOf("00:00","05:59","06:09")) {
            val life = s.at(t, wed)!!
            assertEquals(LifePhase.SLEEP, life.phase)
            assertEquals(wed, life.date)
            assertEquals("今早 06:10 起床", life.wakeLine)
        }
        assertEquals(LifePhase.WAKE, s.at("06:10", wed)!!.phase)
        assertEquals(LifePhase.READY, s.at("06:30", wed)!!.phase)
        assertFalse(s.at("07:30", wed)!!.detail!!.contains("离宿"))
        assertNull(s.at("07:40", wed))
    }

    @Test fun oddWeeksAndTheOneOffExemptionUseTheActualTargetDate() {
        val m17 = tue.minusDays(8)
        assertFalse(on.schoolMorning(m17, none)!!.plan.run)
        assertTrue(on.at("06:10", m17)!!.detail!!.contains("07:50"))
        val t17 = m17.plusDays(1)
        val before = on.at("21:47", m17)!!
        assertTrue(before.wakeLine!!.contains("跑操"))
        assertTrue(before.note!!.contains("06:40"))
        val drill = on.at("06:30", t17)!!
        assertEquals(LifePhase.DRILL, drill.phase)
        assertTrue(drill.detail!!.contains("06:50"))
        assertTrue(drill.note!!.contains("08:10"))
        assertFalse(on.at("06:50", t17)!!.detail!!.contains("跑操"))
        assertNull(on.at("08:10", t17))
        val changed = on.copy(campus = on.campus.withOverride(t17, DayOverride(cancelRun = true)))
        assertFalse(changed.at("06:30", t17)!!.detail!!.contains("跑操"))
        assertTrue(changed.at("06:30", t17)!!.note!!.contains("08:10"))
    }

    @Test fun switchesAreIndependentAndMigrateAsOff() {
        assertFalse(Json.decodeFromString<AppSettings>("{}").wakeReminderEnabled)
        assertFalse(s.wakeReminderEnabled)
        assertNull(s.nextWake(tue.atTime(21,47), none, never))
        assertNull(s.copy(classReminderEnabled = true).nextWake(tue.atTime(21,47), none, never))
        assertFalse(on.classReminderEnabled)
        assertTrue(Json.decodeFromString<AppSettings>(Json.encodeToString(on)).wakeReminderEnabled)
        assertEquals(wed.atTime(6,10), on.nextWake(tue.atTime(21,47), none, never))
        assertNull(ClassNotice.plan(tue.atTime(7,35), on, none).state)
        assertEquals(ClassNotice.Kind.BEFORE,
            ClassNotice.plan(tue.atTime(7,35), on.copy(classReminderEnabled = true), none).state!!.kind)
    }

    @Test fun noWakeForHolidaysEveningOnlySundayEmptyTermsOrOtherSchools() {
        assertNull(on.schoolMorning(fri.plusDays(1), none))
        assertNull(on.schoolMorning(fri.plusDays(2), none))
        assertTrue(on.coursesOn(fri.plusDays(2), none).single().isStudy)
        assertEquals(fri.plusDays(3).atTime(6,10), on.nextWake(fri.atTime(20,30), none, never))
        val closed = on.copy(campus = on.campus.withOverride(wed, DayOverride(dayOff = true)))
        assertNull(closed.schoolMorning(wed, none))
        assertEquals(wed.plusDays(1).atTime(6,10), closed.nextWake(tue.atTime(22,0), none, never))
        assertNull(closed.at("21:47")!!.wakeLine)
        assertNull(on.nextWake(LocalDate.of(2027, 1, 15).atTime(20,40), none, never))
        assertNull(on.at("21:47", LocalDate.of(2027, 1, 16)))
        for (preset in PeriodPreset.entries) {
            val other = on.copy(periodPreset = preset.name)
            assertNull(other.schoolMorning(tue, none))
            assertNull(other.nextWake(tue.atStartOfDay(), none, never))
        }
    }

    @Test fun borrowedDaysAndSuspensionsRecomputeTheNextRealWake() {
        val sat = fri.plusDays(1)
        val borrowed = on.copy(campus = on.campus.withOverride(sat, DayOverride(followDay = 1)))
        assertEquals(sat.atTime(6,10), borrowed.nextWake(fri.atTime(22,0), none, never))
        assertTrue(borrowed.schoolMorning(sat, none)!!.lesson!!.contains("实验课1"))
        val suspendAll = on.coursesOn(wed, none).filter { it.startPeriod in 1..4 }.map {
            CourseAdjustment(it.stableKey, it.name, 18, CourseAdjustment.KIND_SUSPEND)
        }
        assertNull(on.schoolMorning(wed, suspendAll))
        assertEquals(wed.plusDays(1).atTime(6,10), on.nextWake(tue.atTime(22,0), suspendAll, never))
    }

    @Test fun editedTimesNotHardcodedAndNoLateOrDuplicateDelivery() {
        val edited = on.copy(campus = on.campus.withTimes(BellRule.WAKE, listOf(383))
            .withTimes(BellRule.WINTER_OUT, listOf(1325)))
        assertEquals(LifePhase.REST, edited.at("21:47")!!.phase)
        assertEquals(LifePhase.SLEEP, edited.at("22:05")!!.phase)
        assertEquals(LifePhase.SLEEP, edited.at("06:22")!!.phase)
        assertEquals(LifePhase.WAKE, edited.at("06:23")!!.phase)
        val at = tue.atTime(6,23)
        assertEquals(at, edited.nextWake(tue.atTime(6,10), none, never))
        assertEquals(wed.atTime(6,23), edited.nextWake(at, none, never))
        assertEquals(wed.atTime(6,23), edited.nextWake(tue.atTime(5,59), none, tue.toEpochDay()))
        val wake = edited.schoolMorning(tue, none)!!
        assertTrue(wake.canNotify(at, at, never))
        assertFalse(wake.canNotify(at, null, never))
        assertFalse(wake.canNotify(at.minusSeconds(1), at, never))
        assertFalse(wake.canNotify(at.plusMinutes(10), at, never))
        assertFalse(wake.canNotify(at, at, tue.toEpochDay()))
        assertFalse(wake.canNotify(at, tue.atTime(6,10), never))
        assertFalse(wake.canNotify(at.plusDays(1), at, never))
    }

    @Test fun summerAndGradeBoundariesUseTheRightBells() {
        val summer = LocalDate.of(2026, 9, 8)
        assertEquals(LifePhase.REST, s.at("21:45", summer)!!.phase)
        assertEquals(LifePhase.SLEEP, s.at("21:50", summer)!!.phase)
        val secondYear = on.copy(campus = on.campus.copy(firstYear = false))
        assertEquals(LifePhase.REST, secondYear.at("15:50")!!.phase)
        assertFalse(secondYear.at("21:20")!!.label.contains("晚自习"))
        assertEquals(LifePhase.SLEEP, secondYear.at("21:47")!!.phase)
        assertEquals(LifePhase.REST, s.at("19:40", fri)!!.phase)
    }

    @Test fun visibleRowsShareAvailablePixelsWithoutChangingOtherTemplates() {
        with(Density(1.75f)) {
            assertEquals(148, fittedRowHeight(6, 7, 1040).roundToPx())
            assertEquals(173, fittedRowHeight(6, 6, 1040).roundToPx())
            assertEquals(88, fittedRowHeight(6, 7, 260).roundToPx())
            assertEquals(50.dp, fittedRowHeight(6, 0, 0))
            assertEquals(104.dp, fittedRowHeight(6, 6, 2080))
            assertEquals(40.dp, fittedRowHeight(8, 9, 1500))
            for (n in 12..13) assertEquals(50.dp, fittedRowHeight(n, n, 2300))
        }
        with(Density(3.5f, 1.6f)) {
            assertEquals(96.dp, fittedRowHeight(6, 7, 900))
        }
    }

    @Test fun courseDetailsHaveLegibleDefaultsAndBoundedSmallLayouts() {
        val wide = CourseDetailFit.forCell(roomy = true, narrow = false, compact = false)
        assertEquals(12f, wide.preferred, 0f)
        assertEquals(10f, wide.minimum, 0f)
        assertEquals(CourseDetailFit.Narrow, CourseDetailFit.forCell(true, true, false))
        assertEquals(CourseDetailFit.Compact, CourseDetailFit.forCell(false, true, true))
        for (size in CourseDetailFit.entries) {
            assertTrue(size.minimum >= 9.5f && size.minimum <= size.preferred)
            assertTrue(size.leading >= size.preferred + 2f)
        }
    }

    @Test fun teacherAndRoomKeepContrastOnCourseFooters() {
        fun contrast(a: Color, b: Color): Float =
            (maxOf(a.luminance(), b.luminance()) + .05f) / (minOf(a.luminance(), b.luminance()) + .05f)
        for (hue in 0 until 360 step 5) for (dark in listOf(false, true)) {
            val body = if (dark) Color.hsl(hue.toFloat(), .58f, .78f)
                else Color.hsl(hue.toFloat(), .62f, .25f)
            val tile = if (dark) Color.hsl(hue.toFloat(), .52f, .21f)
                else Color.hsl(hue.toFloat(), .78f, .92f)
            val background = if (dark) Color(0xFF1D2435).copy(alpha = .30f).compositeOver(tile)
                else Color.White.copy(alpha = .38f).compositeOver(tile)
            val teacher = teacherInk(body).compositeOver(background)
            val place = courseDetailInk(body, dark)
            assertTrue(contrast(teacher, background) >= 4.5f)
            assertTrue(contrast(place, background) > contrast(teacher, background))
        }
    }

    @Test fun courseDetailsGainContrastInBothThemesAndKeepTheirHue() {
        for (hue in 0 until 360 step 5) {
            val pale = Color.hsl(hue.toFloat(), .62f, .25f)
            val night = Color.hsl(hue.toFloat(), .58f, .78f)
            val dayText = courseDetailInk(pale, dark = false)
            val nightText = courseDetailInk(night, dark = true)
            assertTrue(dayText.luminance() < pale.luminance())
            assertTrue(nightText.luminance() > night.luminance())
            assertTrue(dayText != Color.Black && nightText != Color.White)
        }
    }
}
