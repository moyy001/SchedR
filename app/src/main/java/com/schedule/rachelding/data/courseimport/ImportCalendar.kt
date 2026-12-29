package com.schedule.rachelding.data.courseimport

import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CustomCourse
import com.schedule.rachelding.data.model.linkedPeriods
import com.schedule.rachelding.data.model.schedulable
import com.schedule.rachelding.data.model.weekSlots

/** One immutable calendar per preview. The caller decides which hidden courses to restore. */
internal class ImportCalendar(
    settings: AppSettings,
    adjustments: List<CourseAdjustment>,
) {
    private val first = settings.firstDay
    private val weeks = settings.termWeeks
    private val semester = settings.semester
    private val campus = settings.campus
    private val limit = settings.maxPeriod
    private val rules = adjustments.groupBy { it.courseKey }
    private val exceptional = BooleanArray(weeks + 1) { week ->
        if (week == 0 || campus.exceptions.isEmpty()) false else {
            val monday = TermCalculator.weekStart(first, week)
            (0L..6L).any { monday.plusDays(it).toString() in campus.exceptions }
        }
    }

    fun slots(course: CustomCourse): Set<Int> {
        val start = course.startWeek.coerceAtLeast(1)
        val end = course.endWeek.coerceAtMost(weeks)
        if (course.dayOfWeek !in 1..7 || start > end) return emptySet()
        val block = course.copy(startWeek = start, endWeek = end).toCourseBlock()
        if (!block.schedulable(limit)) return emptySet()
        val changes = rules[block.stableKey].orEmpty()
        val study = linkedPeriods(limit) && block.name.trim() == "晚自习"
        val result = mutableSetOf<Int>()
        fun occupy(week: Int, day: Int, periods: IntRange) {
            if (!semester.teaching(week, day)) return
            // Use the actual day, not the borrowed timetable day. Row limit+1 is evening study.
            val offset = ((week - 1) * 7 + day - 1) * (limit + 1)
            for (period in periods) result.add(offset + period)
        }

        for (week in block.weeks) {
            // Most weeks have no overrides. Do not build the entire campus grid for every row.
            if (!study && !exceptional[week] && changes.none { it.week == week }) {
                occupy(week, block.dayOfWeek, block.startPeriod..block.endPeriod)
                continue
            }
            // Delegate day swaps, holidays, suspensions, moves and evening rules to the grid.
            val projected = campus.weekSlots(first, weeks, week, listOf(block), changes, limit)
            for (slot in projected) {
                val actual = slot.course
                if (slot.isPlaceholder || actual.localId != course.id) continue
                occupy(week, actual.dayOfWeek, actual.startPeriod..actual.endPeriod)
            }
        }
        return result
    }
}
