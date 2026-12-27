package com.schedule.rachelding.data.local

import com.schedule.rachelding.data.TermSpec
import com.schedule.rachelding.data.model.CustomCourse
import java.time.LocalDate

/** Synthetic timetable used solely to regression-test the scheduling engine. */
object CalendarFixture {
    const val label = "默认课表"
    val term = TermSpec(2026, 1)
    // 12/21 = week 18; 08/31 is the first teaching Monday (week 2).
    val monday: LocalDate = LocalDate.of(2026, 12, 21).minusWeeks(17)
    const val weeks = 21

    private fun pair(day: Int, p: Int, name: String, teacher: String, place: String = "教室1",
                     from: Int = 2, to: Int = weeks, odd: Boolean = false, even: Boolean = false) =
        CustomCourse(
            id = "fixture-term-$day-$p-$from-$to-" + when { odd -> "odd"; even -> "even"; else -> "all" },
            name = name, teacher = teacher, place = place, dayOfWeek = day,
            startPeriod = p, endPeriod = p + 1, startWeek = from, endWeek = to,
            oddOnly = odd, evenOnly = even,
        )

    val courses = listOf(
        pair(1, 1, "实验课1", "教师1"),
        pair(1, 3, "实验课2", "教师2"),
        pair(1, 5, "实验课3", "教师3"),
        pair(2, 1, "实验课4", "教师4"),
        pair(2, 3, "实验课5", "教师5", "教室3"),
        pair(2, 5, "实验课6", "教师6", "教室2"),
        // Consecutive ranges plus the usual parity flags: no hard-coded exceptions at render time.
        pair(3, 1, "实验课4", "教师4", to = 6),
        pair(3, 1, "实验课4", "教师4", from = 7, to = 14, odd = true),
        pair(3, 1, "实验课7", "教师7", from = 7, to = 14, even = true),
        pair(3, 1, "实验课4", "教师4", from = 15),
        pair(3, 3, "实验课8", "教师8", "教室2"),
        pair(3, 5, "实验课1", "教师1"),
        pair(4, 1, "实验课6", "教师6", "教室2"),
        pair(4, 3, "实验课9", "教师9", ""),
        pair(5, 1, "实验课2", "教师2"),
        pair(5, 3, "实验课10", "教师10", "教室4"),
        pair(5, 5, "实验课8", "教师8", "教室2"),
    )

    /** This hint describes the calendar, not whether the user has an extra afternoon class. */
    fun showCalendarHint(s: AppSettings): Boolean =
        s.campusMode && s.term == term && s.firstDay == monday && s.termWeeks == weeks &&
            s.semester.firstTeachingWeek == 2 && s.customCourses.any { row -> courses.any { it.id == row.id } }

    /** The guide may be revisited; it never runs the seed again. */
    fun fresh(): AppSettings = applyTo(
        AppSettings(campusGuideComplete = false, year = term.xnm, termNumber = term.term, showWeekend = false)
    )

    // A configured semester (even after deleting its last course) is never silently repopulated.
    fun upgrade(s: AppSettings): AppSettings {
        if (s.campusMode && s.term == term && s.semesters.isEmpty()) return applyTo(s)
        // This id is stable across imports. Protect every other term, manual duplicates
        // and even the smallest edit to the original (teacher, room, week range, ...).
        val key = "${term.xnm}/${term.term}"
        val sem = s.semesters[key] ?: return s
        val retired = pair(1, 7, "实验课11", "教师11", "教室5")
        if (retired !in sem.courses) return s
        val remaining = sem.courses - retired
        val next = sem.copy(
            courses = remaining,
            hidden = sem.hidden - retired.id,
            extraPair = sem.extraPair && remaining.any { it.endPeriod > 6 },
        )
        return s.copy(semesters = s.semesters + (key to next))
    }

    /** Explicit import fills gaps, not user-edited, hidden or overlapping slots. */
    fun additions(old: List<CustomCourse>): List<CustomCourse> = courses.filter { item ->
        old.none { saved ->
            saved.id == item.id || (saved.dayOfWeek == item.dayOfWeek &&
                saved.startPeriod <= item.endPeriod && saved.endPeriod >= item.startPeriod &&
                (maxOf(item.startWeek, saved.startWeek)..minOf(item.endWeek, saved.endWeek)).any { week ->
                    if (week % 2 == 0) !item.oddOnly && !saved.oddOnly else !item.evenOnly && !saved.evenOnly
                })
        }
    }

    fun applyTo(s: AppSettings): AppSettings {
        if (s.term != term || !s.campusMode) return s
        return s.updateTerm { sem ->
            sem.copy(
                firstMonday = monday.toEpochDay(), weeks = maxOf(weeks, sem.weeks),
                courses = sem.courses + additions(sem.courses),
                firstTeachingWeek = if (sem.courses.isEmpty()) 2 else sem.firstTeachingWeek,
                lastTeachingDay = if (sem.courses.isEmpty() && sem.weeks <= weeks) 5 else sem.lastTeachingDay,
            )
        }
    }
}
