package com.schedule.rachelding.notify

import java.time.ZoneId

internal data class LessonCopy(val title: String, val body: String)

/**
 * Some OEM islands use the notification title rather than the system countdown.
 * Keep the semantic title (course + phase) visible and leave the exact countdown
 * to the chronometer/compact chip. Replacing the title with `HH:mm下课` made the
 * island look like a fixed end time and hid the current course on some ROMs.
 * Do not infer the course by splitting the title: course names can contain separators.
 */
internal fun lessonCopy(
    title: String, body: String, course: String, startsClass: Boolean,
    deadline: Long, now: Long, live: Boolean, plain: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
): LessonCopy {
    val name = course.trim()
    if (!live || plain || name.isEmpty() || deadline <= now) return LessonCopy(title, body)
    val details = when {
        body.isBlank() -> name
        body == name || body.startsWith("$name · ") -> body
        else -> "$name · $body"
    }
    return LessonCopy(title, details)
}
