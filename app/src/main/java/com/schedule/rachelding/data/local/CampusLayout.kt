package com.schedule.rachelding.data.local

import com.schedule.rachelding.data.model.CourseBlock
import kotlinx.serialization.Serializable

/** Purely visual options; never change course identity, reminders or exported data. */
@Serializable
data class GridDisplay(
    val title: Int = 0, val teacher: Int = 0, val room: Int = 0,
    val weight: Int = 0, val showTeacher: Boolean = true,
    val showRoom: Boolean = true, val offWeek: Boolean = false,
) {
    fun normalized() = copy(title = title.coerceIn(-1, 1), teacher = teacher.coerceIn(-1, 1),
        room = room.coerceIn(-1, 1), weight = weight.coerceIn(-1, 1))
}

@Serializable
data class HomeLayout(val order: List<String> = defaults, val hidden: Set<String> = emptySet()) {
    companion object {
        val defaults = listOf("focus", "day", "apps")
    }
    val sections: List<String> get() = (order.filter { it in defaults } + defaults).distinct()
    val visible: List<String> get() = sections.filterNot { it in hidden }.ifEmpty { listOf("focus") }
    fun move(id: String, by: Int): HomeLayout {
        val result = sections.toMutableList()
        val from = result.indexOf(id)
        if (from !in result.indices || from + by !in result.indices) return this
        result.removeAt(from)
        result.add(from + by, id)
        return copy(order = result)
    }
    fun show(id: String, value: Boolean): HomeLayout {
        if (id !in defaults || (!value && visible == listOf(id))) return this
        return copy(hidden = if (value) defaults.toSet() - (visible + id).toSet()
            else defaults.toSet() - (visible - id).toSet())
    }
}

/** Only parity gaps inside the active range, never a moved, cancelled or already occupied slot. */
internal fun AppSettings.offWeekCards(week: Int, actual: List<CourseBlock>): List<CourseBlock> {
    if (!gridDisplay.offWeek || week !in 1..termWeeks) return emptyList()
    val kept = mutableListOf<CourseBlock>()
    for (c in customCourses) {
        if (c.oddOnly == c.evenOnly || week !in c.startWeek..c.endWeek ||
            !semester.teaching(week, c.dayOfWeek) || c.endPeriod > maxPeriod) continue
        val row = c.toCourseBlock()
        if (row.stableKey in hiddenCourses || row.coversWeek(week) ||
            row.weeks.isEmpty() || row.isStudy || row.dayOfWeek !in 1..7 ||
            row.startPeriod !in 1..row.endPeriod) continue
        fun overlaps(other: CourseBlock) = row.dayOfWeek == other.dayOfWeek &&
            row.endPeriod >= other.startPeriod && row.startPeriod <= other.endPeriod
        if (actual.none(::overlaps) && kept.none(::overlaps)) kept += row
    }
    return kept
}
