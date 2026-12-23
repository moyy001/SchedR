package com.schedule.rachelding.data.local

import com.schedule.rachelding.data.model.*
import java.time.LocalDate

fun AppSettings.manualCourses(): List<CourseBlock> =
    customCourses.map { it.toCourseBlock() }.filter { it.schedulable(maxPeriod) && it.stableKey !in hiddenCourses }

fun AppSettings.slots(week: Int, adjustments: List<CourseAdjustment>): List<ScheduleSlot> =
    campus.weekSlots(firstDay, termWeeks, week, manualCourses(), adjustments, maxPeriod)
        .filter { semester.teaching(week, it.course.dayOfWeek) }

fun AppSettings.coursesOn(date: LocalDate, adjustments: List<CourseAdjustment>): List<CourseBlock> {
    val d = plan(date)
    if (!d.inTerm || d.rest) return emptyList()
    return slots(d.week, adjustments).filterNot { it.isPlaceholder }
        .map { it.course }.filter { it.dayOfWeek == date.dayOfWeek.value }
        .sortedWith(compareBy({ it.startPeriod }, { it.endPeriod }))
}
