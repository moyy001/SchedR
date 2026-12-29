package com.schedule.rachelding.notify

import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CustomCourse
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class LessonCopyTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val date = LocalDate.of(2026, 12, 21)
    private val name = "大学生心理健康教育"
    private val lesson = CustomCourse(name, "6303", "", 1, 5, 6, 1, 20, id = "long")
    private val settings = AppSettings(year = 2026, termNumber = 1)
        .updateTerm { it.copy(courses = listOf(lesson)) }
        .copy(classReminderEnabled = true)

    private fun stamp(time: String) = date.atTime(LocalTime.parse(time)).atZone(zone).toInstant().toEpochMilli()

    @Test fun fifteenFortySixUsesShortAbsoluteTimeAndKeepsDetails() {
        val copy = lessonCopy("正在上课 · $name", "6303 · 第 2/2 节", name, false,
            stamp("15:50"), stamp("15:46"), true, false, zone)
        assertEquals("15:50下课", copy.title)
        assertEquals("$name · 6303 · 第 2/2 节", copy.body)
        assertEquals(7, copy.title.length)
    }

    @Test fun plannerAndRendererFollowTheSameBellAcrossBreakAndResume() {
        val course = lesson.copy(startPeriod = 1, endPeriod = 2)
        val s = settings.updateTerm { it.copy(courses = listOf(course)) }
        for ((now, expected) in listOf("07:42" to "07:50上课", "07:57" to "08:35下课",
            "08:40" to "08:45上课", "09:02" to "09:30下课")) {
            val state = ClassNotice.plan(date.atTime(LocalTime.parse(now)), s, emptyList(), zone = zone).state!!
            val text = lessonCopy(state.title, state.body, state.lessonName, state.nextBellStartsClass,
                state.untilMs, stamp(now), state.live, false, zone)
            assertEquals(expected, text.title)
            assertTrue(text.body.startsWith("$name · "))
            assertTrue(text.body.endsWith(state.body))
            assertTrue(text.body.contains("6303"))
            assertNull(chipOverride(state.shortText, state.untilMs, stamp(now)))
            assertTrue(state.title.contains(name))
        }
    }

    @Test fun normalNotificationsAndExpiredPhasesAreNotRewritten() {
        val original = LessonCopy("原始标题", "原始正文")
        fun make(live: Boolean = true, plain: Boolean = false, at: Long = 3, course: String = name) =
            lessonCopy(original.title, original.body, course, false, at, 2, live, plain, zone)
        assertEquals(original, make(live = false))
        assertEquals(original, make(plain = true))
        assertEquals(original, make(at = 2))
        assertEquals(original, make(at = 0))
        assertEquals(original, make(course = " "))
    }

    @Test fun demoAndNamesWithSeparatorsAreNotDuplicatedOrCut() {
        val course = "高数 · 选修（演示）"
        for (body in listOf("A101", "$course · A101")) {
            assertEquals("$course · A101", lessonCopy("即将上课", body, course, true, stamp("07:50"),
                stamp("07:30"), true, false, zone).body)
        }
    }
}
