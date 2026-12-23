package com.schedule.rachelding.data.model

import kotlinx.serialization.Serializable
import java.time.LocalTime
import java.util.UUID

@Serializable
data class CourseBlock(
    val name: String,
    val place: String,
    val teacher: String,
    val campus: String,
    val dayOfWeek: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: List<Int>,
    val weeksText: String,
    val className: String = "",
    val isOneOff: Boolean = false,
    val localId: String = "",
    // A regular 7th lesson in a fixed preset is never a synthetic study slot.
    val studySlot: Boolean = false,
) {
    fun coversWeek(week: Int): Boolean = week in weeks
    val stableKey: String get() = localId.ifBlank {
        listOf(name, dayOfWeek, startPeriod, endPeriod, teacher, className).joinToString("|")
    }
    val isStudy: Boolean get() = studySlot || isAutoStudy
    val isAutoStudy: Boolean get() = localId.startsWith("study:")
}

@Serializable
data class PeriodTime(
    val period: Int,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    /** A single evening card has an internal break; regular periods have their own rows. */
    val pause: Int? = null,
    val resume: Int? = null,
) {
    val start: LocalTime? get() = time(startHour, startMinute)
    val end: LocalTime? get() = time(endHour, endMinute)
    val valid: Boolean get() = start != null && end != null && start!! < end!!
    fun startText(): String = start?.toString() ?: "—"
    fun endText(): String = end?.toString() ?: "—"

    private fun time(h: Int, m: Int): LocalTime? =
        if (h in 0..23 && m in 0..59) LocalTime.of(h, m) else null
}

@Serializable
data class CustomCourse(
    val name: String,
    val place: String = "",
    val teacher: String = "",
    val dayOfWeek: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val startWeek: Int,
    val endWeek: Int,
    val oddOnly: Boolean = false,
    val evenOnly: Boolean = false,
    val id: String = UUID.randomUUID().toString(),
) {
    fun toCourseBlock(): CourseBlock {
        val weeks = (startWeek..endWeek).filter {
            if (oddOnly) it % 2 == 1 else if (evenOnly) it % 2 == 0 else true
        }
        return CourseBlock(
            name = name, place = place, teacher = teacher, campus = "",
            dayOfWeek = dayOfWeek, startPeriod = startPeriod, endPeriod = endPeriod,
            weeks = weeks, weeksText = "", localId = id,
        )
    }
}

/**
 * 课程笔记：一门课下用户自己记的东西。
 *
 * 三种类型（作业 / 笔记 / 考点）用同一张表，只是 kind 不同——
 * 用户心里「这门课要交什么、老师讲了什么、考什么」本来就是同一处翻。
 */
@Serializable
data class CourseNote(
    val id: String,
    /** 归属课程名，与 CourseBlock.name 对齐 */
    val course: String,
    val kind: NoteKind = NoteKind.NOTE,
    val content: String = "",
    /** 图片的本地绝对路径（复制到 files/notes 后再存，原图被删也不影响） */
    val images: List<String> = emptyList(),
    val done: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
enum class NoteKind(val label: String) {
    HOMEWORK("作业"),
    NOTE("笔记"),
    POINT("考点"),
}
