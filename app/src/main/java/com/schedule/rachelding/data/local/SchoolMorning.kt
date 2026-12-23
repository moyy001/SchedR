package com.schedule.rachelding.data.local

import com.schedule.rachelding.data.model.BellRule
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.DayPlan
import com.schedule.rachelding.data.model.clockText
import com.schedule.rachelding.data.model.minuteOfDay
import com.schedule.rachelding.data.model.startClock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** 首页和系统通知共用实际日期，不用星期推测明天有没有课。 */
internal data class SchoolMorning(
    val plan: DayPlan,
    val first: CourseBlock?,
    val start: LocalTime?,
) {
    val wake = plan.bells[BellRule.WAKE].first()
    val at: LocalDateTime get() = plan.date.atStartOfDay().plusMinutes(wake.toLong())
    val lesson: String? get() = first?.let {
        listOfNotNull(start?.toString(), it.name, it.place.takeIf(String::isNotBlank)).joinToString(" · ")
    }
    val drill get() = plan.runningArrival
    // 上午只排了第 3–4 节的同学，不套用第 1 节的到场时间。
    val arrival get() = if (first?.startPeriod in 1..2) plan.morningArrival else emptyList()
    val firstCheck get() = drill.ifEmpty { arrival }
    val message: String get() = listOfNotNull(
        firstCheck.checkText(if (plan.run) "跑操集合" else "到班"), lesson,
    ).joinToString("\n")
}

internal fun List<Int>.checkText(destination: String): String? {
    if (size < 2) return null
    return "${clockText(first())} 前离宿 · ${clockText(last())} 前$destination"
}

internal fun AppSettings.schoolMorning(
    date: LocalDate, changes: List<CourseAdjustment>, resolved: List<CourseBlock>? = null,
): SchoolMorning? {
    if (!campusMode) return null
    val day = plan(date)
    if (!day.inTerm || day.rest) return null
    val first = (resolved ?: coursesOn(date, changes)).firstOrNull { !it.isStudy && it.startPeriod in 1..4 }
    if (!day.run && first == null) return null
    return SchoolMorning(day, first, first?.startClock(periodTimes(date)))
}

/** 单独预排下一个需要起床的早晨。设置变更、开机和时区变更都会重新计算。 */
internal fun AppSettings.nextWake(
    now: LocalDateTime, changes: List<CourseAdjustment>, lastNotified: Long,
): LocalDateTime? {
    if (!wakeReminderEnabled || !campusMode) return null
    val minute = campus.bells[BellRule.WAKE].first()
    val firstPossible = if (now.toLocalTime().minuteOfDay() < minute) now.toLocalDate()
        else now.toLocalDate().plusDays(1)
    var date = maxOf(firstPossible, firstDay)
    val end = firstDay.plusWeeks(termWeeks.toLong())
    while (date < end) {
        if (date.toEpochDay() != lastNotified) schoolMorning(date, changes)?.let { return it.at }
        date = date.plusDays(1)
    }
    return null
}

/** 已登记、同一天且仍在起床时段才提醒。重开、晚到、重设时间不能补响旧通知。 */
internal fun SchoolMorning.canNotify(now: LocalDateTime, registered: LocalDateTime?, lastNotified: Long): Boolean {
    if (registered != at || now.toLocalDate() != plan.date || plan.date.toEpochDay() == lastNotified) return false
    val minute = now.toLocalTime().minuteOfDay()
    val deadline = minOf(wake + 10, firstCheck.lastOrNull() ?: 1440, start?.minuteOfDay() ?: 1440)
    return minute in wake until deadline
}
