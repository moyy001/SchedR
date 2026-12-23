package com.schedule.rachelding

import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.ui.agenda.*
import com.schedule.rachelding.ui.schedule.computeCourseStatus
import com.schedule.rachelding.widget.WidgetData
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SchoolBellsTest {
    private val even = LocalDate.of(2026, 12, 21)
    private val odd = even.plusWeeks(1)
    private val cfg = CampusConfig()
    private val courses = CLASS_STARTS.map { n ->
        CustomCourse("连堂$n", dayOfWeek = 1, startPeriod = n, endPeriod = n + 1, startWeek = 1, endWeek = 20)
    }
    private val s = AppSettings(year = 2026, termNumber = 1).updateTerm { it.copy(courses = courses) }

    @Test fun allSixBellsAndEveningUseOneTimeSource() {
        assertEquals(6, MANUAL_PERIODS)
        val normal = listOf("07:50–08:35","08:45–09:30","09:50–10:35","10:45–11:30")
        val run = listOf("08:10–08:55","09:05–09:50","10:10–10:55","11:05–11:50")
        val winter = listOf("14:10–14:55","15:05–15:50","19:00–20:40")
        val summer = listOf("14:40–15:25","15:35–16:20","19:10–20:50")
        for (w in 16..19) for (pm in SeasonBells.entries) {
            val pts = cfg.periods(w, pm)
            assertEquals((1..7).toList(), pts.map { it.period })
            val expected = (if (w % 2 == 0) normal else run) + (if (pm == SeasonBells.WINTER) winter else summer)
            assertEquals(expected, pts.map { "${it.startText()}–${it.endText()}" })
            assertEquals(10, pts.last().resume!! - pts.last().pause!!)
        }
        for (row in BellRule.entries) assertNull(row.name, cfg.bells.error(row, row.defaults))
    }

    @Test fun oneDayHasThreePairsAndOneOptionalEveningNotSixCourseCards() {
        for (day in listOf(even, odd)) {
            val dayCourses = s.coursesOn(day, emptyList())
            assertEquals(4, dayCourses.size)
            assertEquals(listOf("第 1–2 节","第 3–4 节","第 5–6 节","晚自习"), dayCourses.map { it.slotLabel() })
            assertEquals(courses.map { it.id }, dayCourses.dropLast(1).map { it.stableKey })
            val older = s.copy(campus = cfg.copy(firstYear = false))
            assertEquals(3, older.coursesOn(day, emptyList()).size)
            assertTrue(older.coursesOn(day.plusDays(6), emptyList()).isEmpty())
            assertEquals(s.plan(day).run, older.plan(day).run)
        }
    }

    @Test fun winterAfternoonAndSummerAfternoonMayChangeInsideOneWeek() {
        val spring = s.copy(termNumber = 2).updateTerm { semester ->
            semester.copy(firstMonday = LocalDate.of(2027, 4, 26).toEpochDay(), courses = listOf(
                courses.last().copy(dayOfWeek = 5), courses.last().copy(dayOfWeek = 6)))
        }
        val fri = spring.firstDay.plusDays(4)
        val sat = fri.plusDays(1)
        assertEquals("2027-04-30", fri.toString())
        assertEquals(spring.todayWeek(fri), spring.todayWeek(sat))
        assertEquals("14:10", spring.periodTimes(fri)[4].startText())
        assertEquals("14:40", spring.periodTimes(sat)[4].startText())
        assertEquals(spring.periodTimes(1, 6), spring.periodTimes(sat))
        assertEquals(listOf(860,870), spring.plan(sat).afternoonArrival)
        assertEquals(listOf(1130,1140), spring.plan(sat.plusDays(1)).studyArrival)
        assertEquals("20:50", spring.periodTimes(sat).last().endText())
        assertEquals("14:40", WidgetData.snapshot(spring, emptyList(), sat, LocalTime.NOON).today.single().startText)
        assertEquals("14:40", s.periodTimes(LocalDate.of(2026,9,30))[4].startText())
        assertEquals("14:10", s.periodTimes(LocalDate.of(2026,10,1))[4].startText())
    }

    @Test fun minuteInputAndChronologicalGuardsRejectImpossibleTimes() {
        for (i in 0..1439) assertEquals(i, parseBell(clockText(i)))
        assertEquals(485, parseBell("0805"))
        assertEquals(485, parseBell("805"))
        assertEquals(485, parseBell("8：05"))
        for (value in listOf("", "7:", "060", "24:00", "18:70", "-001", "80:5", "1:9", "oops")) {
            assertNull(value, parseBell(value))
        }
        for (bad in listOf(emptyList(), listOf(-1, 200, 300, 450), listOf(480, 480, 535, 580),
            listOf(480, 540, 535, 580), listOf(480, 525, 535, 601), listOf(450, 525, 535, 580),
            listOf(480, 525, 535, 1440))) {
            assertNotNull(cfg.bells.error(BellRule.NORMAL_12, bad))
            assertEquals(cfg, cfg.withTimes(BellRule.NORMAL_12, bad))
        }
        assertNotNull(cfg.bells.error(BellRule.NORMAL_IN, listOf(455, 450, 470)))
        assertNotNull(cfg.bells.error(BellRule.WINTER_56, listOf(830, 875, 895, 945)))
        assertNotNull(cfg.bells.error(BellRule.WAKE, listOf(410)))
        assertNotNull(cfg.bells.error(BellRule.SUMMER_OUT, listOf(1020)))
        val damaged = cfg.copy(bellEdits = mapOf("DRILL" to listOf(398, 1500), "NO_ROW" to listOf(-5)))
        assertEquals(BellRule.DRILL.defaults, damaged.bells[BellRule.DRILL])
    }

    @Test fun editOneProfilePersistsAcrossSerializationAndNeverMovesChecksImplicitly() {
        val moved = s.copy(campus = cfg.withTimes(BellRule.NORMAL_12, listOf(485, 530, 540, 585)))
        val decoded = Json.decodeFromString<AppSettings>(Json.encodeToString(moved))
        assertEquals(moved, decoded)
        assertEquals(485, decoded.plan(even).morning)
        assertEquals(listOf(450,460), decoded.plan(even).morningArrival)
        assertEquals("08:05", decoded.periodTimes(even).first().startText())
        assertEquals("09:45", decoded.periodTimes(even)[1].endText())
        assertEquals("08:10", decoded.periodTimes(odd).first().startText())
        assertEquals(s.customCourses, decoded.customCourses)
        val courses = decoded.coursesOn(even, emptyList())
        val now = LocalTime.of(8, 2)
        assertEquals(SlotState.NEXT, dailyTimeline(courses, decoded.periodTimes(even), now).first().state)
        assertEquals("08:05–09:45", computeCourseStatus(courses, decoded.periodTimes(even), now)?.timeText)
        assertEquals("08:05", WidgetData.snapshot(decoded, emptyList(), even, now).today.first().startText)
    }

    @Test fun previewUsesEditedChecksAndTheCorrectSundayEnd() {
        val sunday = odd.minusDays(1)
        val config = cfg.withTimes(BellRule.DRILL, listOf(397, 408, 410))
            .withTimes(BellRule.RUN_12, listOf(495, 540, 550, 595))
            .withTimes(BellRule.WINTER_EVE, listOf(1140, 1180, 1190, 1235))
        fun preview(d: LocalDate, now: String) =
            config.preview(s.firstDay, 20, d, LocalTime.parse(now), 0, false)
        assertNull(preview(sunday, "20:34"))
        val text = preview(sunday, "20:35")!!.previewText()
        for (v in listOf("06:37", "06:48","08:15")) assertTrue(text, text.contains(v))
        val autumn = LocalDate.of(2026,9,13)
        assertNull(preview(autumn, "20:49"))
        assertTrue(preview(autumn, "20:50")!!.previewText().contains("07:50"))
        assertEquals("20:35", config.periods(16, SeasonBells.WINTER).last().endText())
        assertEquals("20:50", config.periods(16, SeasonBells.SUMMER).last().endText())
    }

    @Test fun breakUsesItsOwnBellWithoutDuplicatingTheCourse() {
        val pts = s.periodTimes(even)
        val day = s.coursesOn(even, emptyList())
        fun snap(text: String) = WidgetData.snapshot(s, emptyList(), even, LocalTime.parse(text))
        for ((time, next) in listOf("08:35" to "08:45", "14:58" to "15:05", "19:45" to "19:55")) {
            val now = LocalTime.parse(time)
            val current = dailyTimeline(day, pts, now).single { it.state == SlotState.ONGOING }
            val phase = requireNotNull(current.phase)
            assertTrue(phase.intermission)
            assertEquals(next, phase.until.toString())
            assertEquals(2, phase.number)
            assertEquals("课间休息", snap(time).status.label)
        }
        assertEquals("1", snap("14:54").status.cardMain)
        assertEquals("7", snap("14:58").status.cardMain)
        assertEquals("45", snap("15:05").status.cardMain)
        assertEquals("正在上课", snap("15:05").status.label)
        assertEquals("连堂5", snap("15:49").status.title)
        assertEquals(4, snap("15:49").today.size)
        assertEquals(SlotState.DONE, dailyTimeline(day, pts, LocalTime.of(15,50))[2].state)
    }

    @Test fun allEditableGroupsRoundTripAndResetOnlyAffectsBells() {
        val base = cfg.copy(oddWeeksRun = false, firstYear = false).withOverride(even, DayOverride(dayOff = true))
        for (row in BellRule.entries) {
            val times = row.defaults.map { it + 1 }
            assertNull(row.name, base.bells.error(row, times))
            val edited = base.withTimes(row, times)
            assertEquals(times, Json.decodeFromString<CampusConfig>(Json.encodeToString(edited)).bells[row])
            assertEquals(base, edited.resetTimes())
        }
        assertFalse(base.plan(s.firstDay,20,even).run)
        assertTrue(base.plan(s.firstDay,20,even.plusDays(1)).run)
    }

    @Test fun oldSemesterAndCustomizedEndAreNotReplacedAtUpgrade() {
        val old = Json.decodeFromString<CampusConfig>(
            "{\"oddWeeksRun\":true,\"eveningEnd\":1260,\"exceptions\":{},\"regular\":[],\"running\":[],\"afternoon\":[]}"
        )
        assertEquals(1260, old.plan(s.firstDay,20,even).studyEnd)
        assertEquals(470, old.plan(s.firstDay,20,even).morning)
        assertEquals(490, old.plan(s.firstDay,20,odd).morning)
        assertEquals(1240, old.resetTimes().plan(s.firstDay,20,even).studyEnd)
        val legacy = courses.first().copy(startPeriod = 7, endPeriod = 8)
        val altered = s.updateTerm { it.copy(courses = it.courses + legacy) }
        assertEquals(4, altered.customCourses.size)
        assertEquals(s.coursesOn(even, emptyList()), altered.coursesOn(even, emptyList()))
        assertFalse(legacy.toCourseBlock().isStudy)
    }
}
