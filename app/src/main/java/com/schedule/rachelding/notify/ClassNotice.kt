package com.schedule.rachelding.notify

import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.coursesOn
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.endClock
import com.schedule.rachelding.data.model.startClock
import com.schedule.rachelding.ui.agenda.phase
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Campus adaptation of SchedR 2.1.94 ClassNotice. All times come from the target
 * date, including after a change of teaching week, season or borrowed weekday.
 * A paired block owns one notification. Its internal break is not another lesson.
 */
internal object ClassNotice {
    enum class Kind { BEFORE, ONGOING, NEXT, IDLE }

    data class State(
        val kind: Kind,
        val title: String,
        val body: String,
        val occurrenceKey: String,
        val startAtMs: Long,
        val endAtMs: Long,
        val remainingMinutes: Int,
        val shortText: String = "",
        val untilMs: Long = 0,
        val progress: Float? = null,
        val alertDue: Boolean = false,
        val lessonName: String = "",
        val nextBellStartsClass: Boolean = false,
    ) {
        val live get() = kind == Kind.BEFORE || kind == Kind.ONGOING
        // alertDue marks the first minute of either edge; only the pre-class edge may ring.
        val shouldRing get() = kind == Kind.BEFORE && alertDue
    }

    // Real alert boundaries are separate from the optional minute-by-minute UI ticks.
    // Register two lessons ahead so a delayed tick or missed midnight is not the only
    // way the receiver can wake up for tomorrow. The receiver always reads a fresh plan.
    const val MAX_WAKE_ALARMS = 4
    // A linked class has up to three remaining edges: recess, resume, finish.
    // Keep these slots separate so they cannot evict the next two alert windows.
    const val MAX_PHASE_ALARMS = 3
    data class Plan(
        val state: State?,
        val nextAtMs: Long?,
        val wakeAtMs: List<Long> = emptyList(),
        val phaseAtMs: List<Long> = emptyList(),
        val briefAtMs: Long? = null,
        val brief: CampusBrief? = null,
    ) {
        val refreshAtMs get() = nextAtMs?.takeUnless { it in wakeAtMs || it in phaseAtMs || it == briefAtMs }
    }

    private data class Lesson(
        val course: CourseBlock,
        val start: LocalDateTime,
        val startMs: Long,
        val endMs: Long,
        val windowMs: Long,
        val key: String,
        val change: String?,
    ) {
        val place get() = course.place.trim().ifEmpty { "教室待定" }
    }

    fun plan(
        now: LocalDateTime,
        settings: AppSettings,
        adjustments: List<CourseAdjustment>,
        dismissed: Set<String> = emptySet(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Plan {
        val before = settings.classReminderBefore
        val during = settings.classReminderOnStart
        if (!settings.classReminderEnabled || (!before && !during)) return Plan(null, null)
        fun LocalDateTime.ms() = atZone(zone).toInstant().toEpochMilli()
        val clock = now.ms()
        val today = now.toLocalDate()
        val tomorrow = today.plusDays(1)
        val midnight = tomorrow.atStartOfDay().ms()
        val advance = settings.classReminderAdvanceMinutes.takeIf { it in 5..30 && it % 5 == 0 } ?: 20
        val advanceMs = advance * 60_000L
        fun remaining(deadline: Long) = ((deadline - clock + 59_999L) / 60_000L).coerceAtLeast(0L).toInt()
        fun tick(deadline: Long) = minOf(deadline, (clock / 60_000L + 1L) * 60_000L)
        // A late permission grant, restart or manual edit mid-lesson must not ring out of the blue.
        fun inAlertMinute(at: Long) = clock - at in 0L until 60_000L
        fun lessons(start: Int, end: Int): Sequence<Lesson> = sequence {
            for (offset in start..end) {
                val date = today.plusDays(offset.toLong())
                val times = settings.periodTimes(date)
                var previousEnd = Long.MIN_VALUE
                var previousRoom = ""
                for (course in settings.coursesOn(date, adjustments)) {
                    val startTime = date.atTime(course.startClock(times) ?: continue)
                    val startMs = startTime.ms()
                    val endMs = date.atTime(course.endClock(times) ?: continue).ms()
                    if (endMs <= startMs) continue
                    // An earlier class occupies its entire block. Even if it was dismissed
                    // or live progress was turned off, do not sound another bell during it.
                    val window = minOf(startMs, maxOf(startMs - advanceMs, previousEnd))
                    val change = if (previousEnd in (startMs - 45 * 60_000L)..startMs)
                        roomChange(previousRoom, course.place) else null
                    if (endMs > previousEnd) {
                        previousEnd = endMs
                        previousRoom = course.place
                    }
                    if (endMs <= clock) continue
                    val key = "$date|${course.stableKey}|$startMs"
                    if (key in dismissed) continue
                    yield(Lesson(course, startTime, startMs, endMs, window, key, change))
                }
            }
        }

        // Only two dates are needed for live states, even with a custom 00:xx first period.
        val candidates = lessons(0, 1).sortedBy { it.startMs }.toList()
        val current = candidates.firstOrNull { clock >= it.startMs }
        // The last lecture before a weekend/holiday must also reserve the next teaching
        // day's alarm. Its visual refresh may be deferred until the screen wakes up.
        val last = settings.firstDay.plusWeeks(settings.termWeeks.toLong()).minusDays(1)
        val horizon = (last.toEpochDay() - today.toEpochDay()).coerceIn(0, 215).toInt()
        val upcoming = (candidates.asSequence().filter { it.startMs > clock } + lessons(2, horizon))
            .take(2).toList()
        // Ask the very same phase function as the UI at each successive boundary.
        // This also handles evening study (a pause inside one period), custom bells
        // and templates with more than two periods. A late callback skips old edges.
        fun phaseEdges(lesson: Lesson): List<Long> = buildList {
            val date = lesson.start.toLocalDate()
            val times = settings.periodTimes(date)
            var cursor = maxOf(now, lesson.start)
            repeat(MAX_PHASE_ALARMS) {
                val next = lesson.course.phase(times, cursor.toLocalTime())?.until
                    ?.let { date.atTime(it) }?.takeIf { it > cursor }
                val edge = minOf(next?.ms() ?: lesson.endMs, lesson.endMs)
                if (edge <= (lastOrNull() ?: clock)) return@buildList
                add(edge)
                if (edge == lesson.endMs || next == null) return@buildList
                cursor = next
            }
        }

        fun scheduled(state: State?, nextAt: Long, liveLesson: Lesson? = null): Plan {
            val wake = buildList {
                upcoming.forEach { lesson ->
                    if (before && lesson.windowMs < lesson.startMs && lesson.windowMs > clock) add(lesson.windowMs)
                    if (during && lesson.startMs > clock) add(lesson.startMs)
                }
            }.distinct().sorted().take(MAX_WAKE_ALARMS)
            val transitions = when {
                liveLesson == null -> emptyList()
                // A before-only card still needs to be removed when the bell rings.
                !during -> listOf(liveLesson.startMs)
                else -> phaseEdges(liveLesson)
            }.filterNot { it in wake }
            return Plan(state, nextAt, wake, transitions)
        }
        if (during && current != null) {
            val phase = current.course.phase(settings.periodTimes(today), now.toLocalTime())
            val deadline = phase?.let { today.atTime(it.until).ms() } ?: current.endMs
            val left = remaining(deadline)
            val intermission = phase?.intermission == true
            val number = phase?.number ?: 1
            val count = phase?.count ?: 1
            val label = if (count == 1) "上课中" else "第 $number/$count 节"
            var detail = if (intermission)
                "下一节继续本课 · ${roomChange(current.course.place, current.course.place)} · 还有 $left 分钟上第 $number 节"
                else "$label · 还有 $left 分钟本节下课"
            val nextLine = upcoming.firstOrNull()?.let {
                "\u4e0b\u4e00\u8282：${it.course.name} · ${it.start.toLocalTime()} · ${it.place}"
            }
            detail = listOfNotNull(detail, nextLine).joinToString(" · ")
            val progress = ((clock - current.startMs).toFloat() / (current.endMs - current.startMs)).coerceIn(0f, 1f)
            return scheduled(
                State(
                    Kind.ONGOING,
                    (if (intermission) "课间休息" else "正在上课") + " · " + current.course.name,
                    "${current.place} · $detail", current.key, current.startMs, current.endMs, left,
                    if (intermission) "课间" else label, deadline, progress, inAlertMinute(current.startMs),
                    lessonName = current.course.name, nextBellStartsClass = intermission,
                ),
                tick(deadline), current,
            )
        }
        val future = candidates.firstOrNull { it.startMs > clock }
        if (before && future != null && clock >= future.windowMs) {
            val left = remaining(future.startMs)
            val nextLine = upcoming.dropWhile { it.key == future.key }.firstOrNull()?.let {
                "\u4e0b\u4e00\u8282：${it.course.name} · ${it.start.toLocalTime()} · ${it.place}"
            }
            return scheduled(
                State(
                    Kind.BEFORE, "即将上课 · ${future.course.name}",
                    listOfNotNull(future.start.toLocalTime().toString(), future.place,
                        future.change?.let { if (nextLine == null) it else "$it · $nextLine" } ?: nextLine,
                        "还有 $left 分钟").joinToString(" · "),
                    future.key, future.startMs, future.endMs, left, "${left}分后", future.startMs,
                    ((clock - future.windowMs).toFloat() / (future.startMs - future.windowMs)).coerceIn(0f, 1f),
                    inAlertMinute(future.windowMs),
                    lessonName = future.course.name, nextBellStartsClass = true,
                ),
                tick(future.startMs), future,
            )
        }

        // If there is no nearby lesson, schedule the next real event, not a perpetual polling alarm.
        if (future == null && today > last) return Plan(null, null)
        val next = upcoming.firstOrNull()
        if (next == null) {
            return if (today.isBefore(settings.firstDay.minusDays(1))) {
                Plan(null, settings.firstDay.minusDays(1).atStartOfDay().ms())
            } else Plan(null, null)
        }
        val event = if (before) next.windowMs else next.startMs
        val date = next.start.toLocalDate()
        if (current != null || date > tomorrow) return scheduled(null, event)
        val sameDay = date == today
        // After “知道了”, stay quiet until the next real lesson, including on app resume.
        if (dismissed.any { it.startsWith("$today|") }) return scheduled(null, event)
        val state = State(
            if (sameDay) Kind.NEXT else Kind.IDLE,
            if (sameDay) "下一节 · ${next.course.name}" else "今天没有课了",
            (if (sameDay) "" else "明天 · ${next.course.name} · ") +
                listOfNotNull(next.start.toLocalTime().toString(), next.place, next.change).joinToString(" · "),
            next.key, next.startMs, next.endMs, remaining(next.startMs),
        )
        return scheduled(state, minOf(event, midnight))
    }
}
