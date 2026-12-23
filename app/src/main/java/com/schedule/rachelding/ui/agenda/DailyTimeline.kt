package com.schedule.rachelding.ui.agenda

import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.data.model.endClock
import com.schedule.rachelding.data.model.startClock
import java.time.Duration
import java.time.LocalTime

internal enum class SlotState { DONE, ONGOING, NEXT, LATER, UNTIMED }

internal data class TimelineSlot(
    val course: CourseBlock,
    val start: LocalTime?,
    val end: LocalTime?,
    val state: SlotState,
    val progress: Float = 0f,
    val phase: ClassPhase? = null,
)

internal data class ClassPhase(val number: Int, val count: Int, val until: LocalTime, val intermission: Boolean)

/** The whole linked block remains one course; the countdown follows the next actual bell. */
internal fun CourseBlock.phase(pts: List<PeriodTime>, now: LocalTime): ClassPhase? {
    val first = pts.getOrNull(startPeriod - 1) ?: return null
    val pause = first.pause
    val resume = first.resume
    if (isStudy && pause != null && resume != null) {
        val stop = LocalTime.ofSecondOfDay(pause * 60L)
        val restart = LocalTime.ofSecondOfDay(resume * 60L)
        return when {
            now < stop -> ClassPhase(1, 2, stop, false)
            now < restart -> ClassPhase(2, 2, restart, true)
            else -> ClassPhase(2, 2, first.end ?: return null, false)
        }
    }
    for (p in startPeriod..endPeriod) {
        val part = pts.getOrNull(p - 1) ?: return null
        val start = part.start ?: return null
        val end = part.end ?: return null
        if (now < end) return ClassPhase(
            p - startPeriod + 1, endPeriod - startPeriod + 1,
            if (now < start) start else end, now < start,
        )
    }
    return null
}

/**
 * 首页、课表状态栏和小组件共用同一条时间轴。按节次排序，而不是把未知时间排到
 * 午夜。只在所有小节时间都齐全时计算进度，不跳过待定课把晚自习标成「下一节」。
 */
internal fun dailyTimeline(
    courses: List<CourseBlock>,
    pts: List<PeriodTime>,
    now: LocalTime,
): List<TimelineSlot> {
    var canMarkNext = true
    return courses.sortedBy { it.startPeriod }.map { course ->
        val start = course.startClock(pts)
        val end = course.endClock(pts)
        if (start == null || end == null || start >= end ||
            course.startPeriod !in 1..course.endPeriod || course.endPeriod > pts.size ||
            (course.startPeriod..course.endPeriod).any { !pts[it - 1].valid }
        ) {
            canMarkNext = false
            return@map TimelineSlot(course, start, end, SlotState.UNTIMED)
        }
        val state = when {
            now >= end -> SlotState.DONE
            now >= start -> SlotState.ONGOING
            canMarkNext -> {
                canMarkNext = false
                SlotState.NEXT
            }
            else -> SlotState.LATER
        }
        val total = Duration.between(start, end).seconds
        val elapsed = Duration.between(start, now).seconds.coerceIn(0L, total)
        TimelineSlot(course, start, end, state, elapsed.toFloat() / total,
            if (state == SlotState.ONGOING) course.phase(pts, now) else null)
    }
}
