package com.schedule.rachelding.ui.schedule

import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.CustomCourse
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class CampusLayoutTest {
    private val lesson = CustomCourse("排课", "综合楼 205", "教师", 1, 1, 2, 1, 8, oddOnly = true, id = "alpha")
    private val cfg = AppSettings(gridDisplay = GridDisplay(offWeek = true))
        .updateTerm { it.copy(courses = listOf(lesson)) }

    @Test fun legacyPreferencesKeepExistingTypographyAndCalendar() {
        val s = Json.decodeFromString<AppSettings>("{}")
        assertEquals(GridDisplay(), s.gridDisplay)
        assertEquals(HomeLayout.defaults, s.homeLayout.visible)
        assertTrue(cfg.copy(gridDisplay = GridDisplay()).offWeekCards(2, emptyList()).isEmpty())
    }
    @Test fun visualOnlyParityGaps() {
        assertEquals("alpha", cfg.offWeekCards(2, emptyList()).single().stableKey)
        assertTrue(cfg.offWeekCards(1, emptyList()).isEmpty())
        assertTrue(cfg.offWeekCards(10, emptyList()).isEmpty())
        assertEquals(cfg.copy(gridDisplay = GridDisplay()).slots(2, emptyList()), cfg.slots(2, emptyList()))
        assertTrue(cfg.slots(2, emptyList()).none { it.course.stableKey == "alpha" })
    }
    @Test fun doNotCoverActiveOrHiddenCourses() {
        val collision = lesson.copy(id = "beta", startPeriod = 2, endPeriod = 3, oddOnly = false)
        assertTrue(cfg.offWeekCards(2, listOf(collision.toCourseBlock())).isEmpty())
        assertTrue(cfg.updateTerm { it.copy(hidden = setOf("alpha")) }.offWeekCards(2, emptyList()).isEmpty())
        assertTrue(cfg.updateTerm { it.copy(firstTeachingWeek = 4) }.offWeekCards(2, emptyList()).isEmpty())
    }
    @Test fun orderAndHiddenSurviveStorage() {
        val layout = HomeLayout().move("apps", -2).show("study", false)
        assertEquals(listOf("apps","focus","day"),layout.visible)
        val s = cfg.copy(homeLayout = layout, gridDisplay = GridDisplay(room = 1, teacher = -1, weight = 1))
        assertEquals(s, Json.decodeFromString<AppSettings>(Json.encodeToString(s)))
    }
    @Test fun invalidDisplayPreferencesAreBounded() {
        assertEquals(GridDisplay(1,-1,0,1), GridDisplay(88,-12,0,4).normalized())
        assertEquals(9.5f, shiftedFit(10f, 9.5f, -1, true).floor)
        assertEquals(13f, shiftedFit(12f, 10f, 1, false).preferred)
    }
    @Test fun lastSectionAlwaysVisible() {
        val layout = HomeLayout(listOf("apps", "apps", "invalid"))
        assertEquals(listOf("apps","focus","day"),layout.sections)
        val one = layout.sections.fold(layout) { h, id -> h.show(id, false) }
        assertEquals(listOf("day"),one.visible)
        assertEquals(one, one.move("day", 1))
        assertEquals(listOf("focus","day"),one.show("focus", true).visible)
    }
}
