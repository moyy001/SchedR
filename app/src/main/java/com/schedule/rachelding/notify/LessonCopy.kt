package com.schedule.rachelding.notify

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val bellClock = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

internal data class LessonCopy(val title: String, val body: String)

/**
 * Some OEM islands use the notification title rather than the system countdown.
 * Use the same phase boundary as the timer, not a minute string that can go stale.
 * Do not infer the course by splitting the title: course names can contain separators.
 */
internal fun lessonCopy(
    title: String, body: String, course: String, startsClass: Boolean,
    deadline: Long, now: Long, live: Boolean, plain: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
): LessonCopy {
    val name = course.trim()
    if (!live || plain || name.isEmpty() || deadline <= now) return LessonCopy(title, body)
    val time = bellClock.format(Instant.ofEpochMilli(deadline).atZone(zone))
    val details = when {
        body.isBlank() -> name
        body == name || body.startsWith("$name · ") -> body
        else -> "$name · $body"
    }
    return LessonCopy(time + (if (startsClass) "上课" else "下课"), details)
}
