package com.schedule.rachelding.ui.learning

import com.schedule.rachelding.ui.agenda.StudyEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLearningTest {
    @Test fun dueSoonIsTheNext24HoursAndNeverLegacyOrDone() {
        val now = 900000000L
        val task = StudyEntry(title = "作业", deadline = now + 60_000, platform = "学习通")
        val rows = listOf(task, task.copy(deadline = now + 86_400_000, exam = true),
            task.copy(deadline = now), task.copy(deadline = now + 86_400_001),
            task.copy(done = true), task.copy(platform = ""), task.copy(deadline = now - 1))
        assertEquals(2, dueSoonCount(rows, now))
        assertEquals(0, dueSoonCount(rows, now + 86_400_002))
    }
}
