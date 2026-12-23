package com.schedule.rachelding.ui.agenda

import com.schedule.rachelding.data.local.SchoolMorning
import com.schedule.rachelding.data.local.checkText
import com.schedule.rachelding.data.model.BellRule
import com.schedule.rachelding.data.model.DayPlan
import com.schedule.rachelding.data.model.clockText
import com.schedule.rachelding.data.model.minuteOfDay
import java.time.LocalDate
import java.time.LocalTime

internal enum class LifePhase { SLEEP, WAKE, DRILL, READY, NOON, EVENING, REST }

internal data class LifeCard(
    val phase: LifePhase,
    val label: String,
    val title: String,
    val detail: String?,
    val note: String?,
    val date: LocalDate,
    val foldHistory: Boolean = false,
    val wakeLine: String? = null,
    val status: String? = null,
)

/** 正在上课和连堂课间仍归 NowCard；这里只接管原先缺失或离上课还很远的时段。 */
internal fun schoolLife(
    day: DayPlan,
    now: LocalTime,
    slots: List<TimelineSlot>,
    morning: SchoolMorning?,
    tomorrow: SchoolMorning?,
    wakeLabel: String,
): LifeCard? {
    if (!day.inTerm || slots.any { it.state == SlotState.ONGOING }) return null
    val m = now.minuteOfDay()
    val wake = day.bells[BellRule.WAKE].first()
    val lights = day.bells[day.season.lights].first()
    val date = day.date
    val next = slots.firstOrNull { it.state == SlotState.NEXT }
    val done = slots.isNotEmpty() && slots.all { it.state == SlotState.DONE }
    fun overnight(beforeDawn: Boolean, sleeping: Boolean): LifeCard {
        val target = if (beforeDawn) morning else tomorrow
        val whenText = if (beforeDawn) "今早" else "明早"
        val heading = when {
            beforeDawn -> "夜间休息"
            sleeping -> "${clockText(lights)} 已熄灯"
            slots.any { it.course.isStudy } -> "晚自习已结束"
            else -> "今天的课程已结束"
        }
        val title = when {
            beforeDawn -> "还早，再睡一会儿"
            sleeping -> "该睡觉了"
            else -> "休息一下吧"
        }
        val wakeLine = if (target == null) "${whenText}没有早课和跑操" else
            "$whenText ${clockText(target.wake)} 起床" + if (target.plan.run) " · 跑操" else ""
        val action = wakeLabel.takeIf { target != null }
        val detail = if (!sleeping) "${clockText(lights)} 宿舍熄灯" else null
        return LifeCard(if (sleeping) LifePhase.SLEEP else LifePhase.REST,
            heading, title, detail,
            if (target == null) wakeLine else listOfNotNull(target.firstCheck.checkText(
                if (target.plan.run) "跑操集合" else "到班"), target.lesson).joinToString("\n"),
            target?.plan?.date ?: if (beforeDawn) date else date.plusDays(1), foldHistory = done,
            wakeLine = wakeLine.takeIf { target != null }, status = action)
    }
    if (m < wake) return overnight(beforeDawn = true, sleeping = true)
    if (m >= lights && next == null) return overnight(beforeDawn = false, sleeping = true)
    if (day.rest) return null
    if (done && m >= day.studyEnd) return overnight(beforeDawn = false, sleeping = false)

    // 有跑操但没有早课时，仍然要提示集合。集合时间一过立即撤下跑操，不能挂到上课。
    if (morning != null && m < (morning.start?.minuteOfDay() ?: morning.drill.lastOrNull() ?: 0)) {
        val drill = morning.drill
        val running = drill.isNotEmpty() && m < drill.last()
        val checks = if (running) drill else morning.arrival
        val label = if (running) "早操" else "早晨"
        val end = checks.lastOrNull()
        if (end == null || m < end) {
            val early = m < wake + 20 && (checks.isEmpty() || m < checks.first())
            val title = when {
                early -> "该起床了"
                running -> "准备跑操"
                checks.isNotEmpty() -> "准备去教室"
                else -> "早上好"
            }
            val destination = if (running) "跑操集合" else "到班"
            val detail = when {
                checks.isEmpty() -> null
                m < checks.first() -> checks.checkText(destination)
                else -> "${clockText(checks.last())} 前$destination"
            }
            val phase = when { early -> LifePhase.WAKE; running -> LifePhase.DRILL; else -> LifePhase.READY }
            return LifeCard(phase, if (early) "${clockText(wake)} 起床" else label, title,
                detail, morning.lesson, date)
        }
    }
    if (next == null) {
        if (done) return LifeCard(LifePhase.REST, "今日课程已结束", "接下来是自由时间",
            "${clockText(lights)} 宿舍熄灯", null, date, foldHistory = true)
        return null
    }
    val nextStart = next.start ?: return null
    // 临近上课时让位给课前倒计时；未填时间的课不推算。
    if (nextStart.minuteOfDay() - m <= 20) return null
    val course = listOfNotNull(nextStart.toString(), next.course.name,
        next.course.place.takeIf(String::isNotBlank)).joinToString(" · ")
    val noon = day.bells[day.am.second].last()
    val afternoonEnd = day.bells[day.season.classes].last()
    return when {
        next.course.startPeriod in 5..6 && m in noon until day.afternoonArrival.first() ->
            LifeCard(LifePhase.NOON, "上午课程已结束", "午休时间",
                day.afternoonArrival.checkText("到班"), course, date)
        next.course.isStudy && day.study && m in afternoonEnd until day.studyArrival.first() ->
            LifeCard(LifePhase.EVENING, "晚自习前", "休息一下吧",
                day.studyArrival.checkText("到班"), course, date)
        else -> null
    }
}
