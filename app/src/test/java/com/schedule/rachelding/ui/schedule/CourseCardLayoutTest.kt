package com.schedule.rachelding.ui.schedule

import org.junit.Assert.*
import org.junit.Test

class CourseCardLayoutTest {
    @Test fun narrowAndShortCardsUseTheirOwnTypeScale() {
        assertEquals(CourseTitleFit.Standard, CourseTitleFit.forCell(false, false, false, false, 1f))
        assertEquals(CourseTitleFit.Roomy, CourseTitleFit.forCell(true, false, false, false, 1f))
        assertEquals(CourseTitleFit.Narrow, CourseTitleFit.forCell(true, true, false, false, 1f))
        assertEquals(CourseTitleFit.Compact, CourseTitleFit.forCell(false, false, true, false, 1f))
        assertEquals(CourseTitleFit.Compact, CourseTitleFit.forCell(true, false, false, true, 1f))
        assertEquals(CourseTitleFit.Standard, CourseTitleFit.forCell(true, false, false, false, 1.3f))
        for (fit in CourseTitleFit.entries) {
            assertTrue(fit.minimum >= 9.5f && fit.minimum <= fit.preferred && fit.preferred < fit.leading)
        }
    }

    @Test fun shortLessonsPrioritizeRoomAndKeepTeacherWhenThereIsSpace() {
        assertEquals(CourseFooter(false, 1), courseFooter(34f, true, true))
        assertEquals(CourseFooter(true, 1), courseFooter(34f, true, false))
        assertEquals(CourseFooter(true, 1), courseFooter(44f, true, true))
        assertEquals(CourseFooter(true, 1), courseFooter(60f, true, true))
        assertEquals(CourseFooter(false, 2), courseFooter(60f, false, true))
        assertEquals(CourseFooter(true, 2), courseFooter(94f, true, true))
    }
}
