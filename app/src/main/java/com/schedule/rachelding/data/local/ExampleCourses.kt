package com.schedule.rachelding.data.local

import com.schedule.rachelding.data.model.CustomCourse

/** Never seed the store. Example rows are normal local courses, only added by a confirmed action. */
internal object ExampleCourses {
    fun fresh() = AppSettings(campusGuideComplete = false, showWeekend = false)

    private fun rows(s: AppSettings): List<CustomCourse> {
        fun pair(day: Int, start: Int, title: String, place: String) = CustomCourse(
            id = "example-v1-$day-$start", name = title, place = place, dayOfWeek = day,
            startPeriod = start, endPeriod = start + 1,
            startWeek = 1, endWeek = s.termWeeks,
        )
        return listOf(
            pair(1, 1, "大学英语", "A201"),
            pair(1, 3, "微积分", "B303"),
            pair(1, 5, "视觉设计", "艺 105"),
            pair(2, 1, "程序设计", "机房 2"),
            pair(2, 5, "大学物理", "理 301"),
            pair(3, 1, "微积分", "B303"),
            pair(3, 3, "大学英语", "A201"),
            pair(3, 5, "摄影基础", "艺 101"),
            pair(4, 3, "数据结构", "机房 1"),
            pair(4, 5, "体育", "田径场"),
            pair(5, 1, "视觉设计", "艺 105"),
            pair(5, 3, "程序设计", "机房 2"),
        )
    }

    fun canAdd(s: AppSettings) = s.campusMode && s.customCourses.isEmpty() && s.hiddenCourses.isEmpty()
    fun add(s: AppSettings): AppSettings {
        if (!canAdd(s)) return s
        return s.updateTerm { it.copy(courses = rows(s)) }
    }

    // Don't delete anything a user edited, hid, moved or replaced, even on a late dialog click.
    fun pristine(s: AppSettings) = s.customCourses == rows(s) && s.hiddenCourses.isEmpty()
    fun remove(s: AppSettings): AppSettings =
        if (pristine(s)) s.updateTerm { it.copy(courses = emptyList()) } else s
}
