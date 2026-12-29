package com.schedule.rachelding.notify

import android.content.Context
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.CourseAdjustmentStore
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.data.local.coursesOn
import com.schedule.rachelding.data.model.BellRule
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.endClock
import com.schedule.rachelding.data.model.minuteOfDay
import com.schedule.rachelding.data.model.startClock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException

/** Quiet applies to routine notifications, not explicitly scheduled wake-ups and class alerts. */
internal object CampusQuiet {
    suspend fun active(context: Context): Boolean = try {
        val app = context.applicationContext
        active(SettingsStore(app).first(), changes = CourseAdjustmentStore(app).load())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // A failed settings read should not turn a silent message into an interruption.
        true
    }

    fun active(
        settings: AppSettings, now: LocalDateTime = LocalDateTime.now(),
        changes: List<CourseAdjustment> = emptyList(),
    ): Boolean {
        val day = settings.plan(now.toLocalDate())
        val minute = now.toLocalTime().minuteOfDay()
        val wake = day.bells[BellRule.WAKE].first()
        if (minute < wake) return true
        val times = settings.periodTimes(day.date)
        // A dismissed live card is not a free period. Keep routine messages quiet
        // throughout the linked lesson, including its short internal break.
        if (settings.coursesOn(day.date, changes).any { row ->
            val start = row.startClock(times)?.minuteOfDay() ?: return@any false
            val end = row.endClock(times)?.minuteOfDay() ?: return@any false
            minute in start until end
        }) return true
        if (settings.campusMode) {
            return minute >= day.studyEnd ||
                minute in day.bells[day.am.second].last() until day.afternoonArrival.first()
        }
        val noon = times.mapNotNull { it.end?.minuteOfDay() }.lastOrNull { it < 13 * 60 }
        val afternoon = times.mapNotNull { it.start?.minuteOfDay() }.firstOrNull { it >= 13 * 60 }
        return minute >= (times.lastOrNull()?.end?.minuteOfDay() ?: 22 * 60) ||
            (noon != null && afternoon != null && minute in noon until afternoon)
    }
}

internal fun roomChange(from: String, to: String): String {
    fun normalized(value: String) = value.filterNot(Char::isWhitespace).uppercase()
    return when {
        from.isBlank() || to.isBlank() -> "请核对教室"
        normalized(from) == normalized(to) -> "不用换教室"
        else -> "换教室：${from.trim()} → ${to.trim()}"
    }
}

private fun AppSettings.firstLine(day: LocalDate, course: CourseBlock): String {
    val time = course.startClock(periodTimes(day))?.toString() ?: "时间待定"
    return "$time · ${course.name} · ${course.place.trim().ifEmpty { "教室待定" }}"
}

/** Wake eligibility and time stay with SchoolMorning. A drill-only morning can still
 * have an afternoon first lesson; do not use yesterday's timetable or a study placeholder. */
internal fun AppSettings.wakeCopy(
    day: LocalDate, changes: List<CourseAdjustment>, check: String?,
): String {
    val first = coursesOn(day, changes).firstOrNull { !it.isStudy }
    return listOfNotNull(first?.let { "今日第一节 " + firstLine(day, it) }, check)
        .joinToString("\n").ifBlank { "今天有早操，请按时集合" }
}

internal data class CampusBrief(
    val day: LocalDate,
    val type: Type,
    val at: Long,
    val expires: Long,
    val tomorrow: String? = null,
) {
    enum class Type { AFTER_SCHOOL, REST }
    val title get() = if (type == Type.AFTER_SCHOOL) "下午放学了" else "晚自习结束，休息一下吧"
    fun body(summary: () -> String?): String? =
        if (type == Type.REST) tomorrow else summary()?.trim()?.takeIf { it.isNotEmpty() }
    fun eligible(now: Long, lastDay: Long): Boolean =
        now in at until expires && lastDay != day.toEpochDay()
}

private const val MINUTE_MS = 60_000L

/** Keep the timetable's advance booking, but show standby information only in a short gap.
 * Never leave “tomorrow” on the lock screen all night. One-shot briefs expire on an
 * absolute deadline even after a delayed alarm or a cold start. */
internal fun smartClassPlan(
    now: LocalDateTime, settings: AppSettings, changes: List<CourseAdjustment>,
    dismissed: Set<String> = emptySet(), zone: ZoneId = ZoneId.systemDefault(),
): ClassNotice.Plan {
    val base = ClassNotice.plan(now, settings, changes, dismissed, zone)
    if (!settings.classReminderEnabled || (!settings.classReminderBefore && !settings.classReminderOnStart))
        return base
    val today = now.toLocalDate()
    val day = settings.plan(today)
    val ms = now.atZone(zone).toInstant().toEpochMilli()
    fun stamp(time: LocalTime) = today.atTime(time).atZone(zone).toInstant().toEpochMilli()
    val visible = base.state?.takeIf { state ->
        state.live || state.kind == ClassNotice.Kind.NEXT &&
            state.startAtMs - ms in 1L..30 * MINUTE_MS && !CampusQuiet.active(settings, now, changes)
    }
    val future = mutableListOf<Long>()
    var due: CampusBrief? = null
    if (day.inTerm && !day.rest) {
        val courses = settings.coursesOn(today, changes)
        val times = settings.periodTimes(today)
        // Do not fire prematurely if an extra 7–8 pair still has no configured bells.
        val lastAfternoon = courses.filterNot { it.isStudy }.lastOrNull { row ->
            if (settings.campusMode) row.endPeriod >= 5
            else row.startClock(times)?.hour in 13..17
        }
        lastAfternoon?.endClock(times)?.let { end ->
            val at = stamp(end)
            val limit = at + 10 * MINUTE_MS
            if (ms < at) future += at
            else if (ms < limit && !CampusQuiet.active(settings, now, changes)) {
                due = CampusBrief(today, CampusBrief.Type.AFTER_SCHOOL, at, limit)
            }
        }
        courses.lastOrNull { it.isStudy }?.endClock(times)?.let { end ->
            val at = stamp(end)
            val lights = stamp(LocalTime.ofSecondOfDay(day.bells[day.season.lights].first() * 60L))
            val limit = minOf(at + 10 * MINUTE_MS, lights)
            if (ms < at && at < limit) future += at
            else if (ms in at until limit) {
                val tomorrow = today.plusDays(1)
                val lessons = settings.coursesOn(tomorrow, changes).filterNot { it.isStudy }
                val preview = lessons.firstOrNull()?.let {
                    "明天共 ${lessons.size} 次课 · 第一节 " + settings.firstLine(tomorrow, it)
                } ?: "明天没有排课"
                due = CampusBrief(today, CampusBrief.Type.REST, at, limit, preview)
            }
        }
    }
    // Already armed course boundaries also run the brief decision. A separate slot is
    // needed for “before only” or a dismissed final lesson, never for a minute tick.
    val extra = future.minOrNull()?.takeUnless { it in base.wakeAtMs || it in base.phaseAtMs }
    val next = if (base.state != null && visible == null)
        (base.wakeAtMs + base.phaseAtMs).minOrNull() else base.nextAtMs
    return base.copy(
        state = visible,
        nextAtMs = next,
        briefAtMs = extra,
        brief = due.takeUnless { visible?.live == true },
    )
}
