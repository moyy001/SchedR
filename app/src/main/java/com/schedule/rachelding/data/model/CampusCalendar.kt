package com.schedule.rachelding.data.model

import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.TermSpec
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.Serializable

/** Times are local wall-clock minutes. A missing bell is unknown, not midnight. */
const val MANUAL_PERIODS = 6
const val EXTENDED_PERIODS = 8
fun linkedPeriods(limit: Int) = limit == MANUAL_PERIODS || limit == EXTENDED_PERIODS
fun classStarts(limit: Int) = 1 until limit step 2
val CLASS_STARTS = classStarts(MANUAL_PERIODS)
fun pairedStart(period: Int, limit: Int = MANUAL_PERIODS): Int =
    (period.coerceIn(1, limit) - 1) / 2 * 2 + 1
const val SELF_STUDY = MANUAL_PERIODS + 1

fun clockText(value: Int): String {
    require(value in 0 until 1440)
    return "%02d:%02d".format(java.util.Locale.ROOT, value / 60, value % 60)
}

fun LocalTime.minuteOfDay() = hour * 60 + minute

data class DayPlan(
    val date: LocalDate,
    val week: Int,
    val inTerm: Boolean,
    val runningWeek: Boolean,
    val run: Boolean,
    val study: Boolean,
    val rest: Boolean,
    val timetableDay: Int,
    val bells: SchoolBells,
) {
    val am get() = if (runningWeek) MorningBells.RUNNING else MorningBells.REGULAR
    val season get() = SeasonBells.on(date)
    val morning get() = bells[am.first].first()
    val afternoon get() = bells[season.classes].first()
    val studyStart get() = bells[season.study].first()
    val studyEnd get() = bells[season.study].last()
    val afternoonArrival get() = bells[season.arrival].take(2)
    val morningArrival get() = bells[am.arrival].take(2)
    val runningArrival get() = if (run) bells[BellRule.DRILL].take(2) else emptyList()
    val studyArrival get() = if (study) bells[season.eveningArrival].take(2) else emptyList()
}

@Serializable
data class DayOverride(
    val dayOff: Boolean = false,
    val cancelRun: Boolean = false,
    val cancelStudy: Boolean = false,
    /** ISO weekday to borrow for manual classes only. Zero means no change. */
    val followDay: Int = 0,
)

@Serializable
data class CampusConfig(
    val oddWeeksRun: Boolean = true,
    val eveningEnd: Int = 20 * 60 + 40,
    val exceptions: Map<String, DayOverride> = emptyMap(),
    // Pre-2.1.90 optional overrides, retained for existing installations and backups.
    val regular: List<PeriodTime> = emptyList(),
    val running: List<PeriodTime> = emptyList(),
    val afternoon: List<PeriodTime> = emptyList(),
    val bellEdits: Map<String, List<Int>> = emptyMap(),
    val firstYear: Boolean = true,
) {
    val bells: SchoolBells by lazy { SchoolBells(this) }

    fun withTimes(rule: BellRule, values: List<Int>): CampusConfig {
        if (bells.error(rule, values) != null) return this
        return copy(bellEdits = bellEdits + (rule.name to values.toList()))
    }

    fun resetTimes() = copy(
        regular = emptyList(), running = emptyList(), afternoon = emptyList(),
        eveningEnd = 1240, bellEdits = emptyMap(),
    )

    fun runningWeek(week: Int) = (week % 2 == 1) == oddWeeksRun

    fun plan(termStart: LocalDate, termWeeks: Int, date: LocalDate): DayPlan {
        val week = TermCalculator.weekOf(termStart, date)
        val inTerm = !date.isBefore(termStart) && week in 1..termWeeks
        val day = date.dayOfWeek.value
        val change = exceptions[date.toString()] ?: DayOverride()
        val active = inTerm && !change.dayOff
        val runWeek = inTerm && runningWeek(week)
        // 本学期第 17 周周一免早操，整周仍按跑操周的铃声上课。不要套用到以后学期。
        val skipDrill = week == 17 && date == LocalDate.of(2026, 12, 14)
        return DayPlan(
            date, week, inTerm, runWeek,
            active && runWeek && day in 1..5 && !skipDrill && !change.cancelRun,
            active && firstYear && (day in 1..4 || day == 7) && !change.cancelStudy,
            change.dayOff, change.followDay.takeIf { it in 1..7 } ?: day,
            bells,
        )
    }

    fun withOverride(date: LocalDate, change: DayOverride): CampusConfig {
        val key = date.toString()
        return copy(exceptions = if (change == DayOverride()) exceptions - key else exceptions + (key to change))
    }

    fun periods(week: Int, season: SeasonBells, extraPair: Boolean = false): List<PeriodTime> =
        bells.periods(runningWeek(week), season, extraPair)

    /** A Sunday preview is a separate in-app hint, never an item in today's timeline. */
    fun preview(
        termStart: LocalDate,
        weeks: Int,
        today: LocalDate,
        now: LocalTime,
        seenMonday: Long,
        classesPending: Boolean,
    ): DayPlan? {
        if (today.dayOfWeek != DayOfWeek.SUNDAY || now.minuteOfDay() < bells[SeasonBells.on(today).study].last() || classesPending) return null
        val tomorrow = today.plusDays(1)
        if (seenMonday == tomorrow.toEpochDay()) return null
        return plan(termStart, weeks, tomorrow).takeIf { it.inTerm }
    }

    companion object {
        /** Legacy fallback only: never shift an existing manual schedule to the new template anchor. */
        fun defaultStart(term: TermSpec): LocalDate =
            if (term == TermSpec(2026, 1)) LocalDate.of(2026, 12, 21).minusWeeks(15)
            else TermCalculator.defaultTermStart(term.xnm, term.term)

        fun monday(date: LocalDate) = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
}

/** One source of truth for grid, home and home-screen widgets. Manual courses stay intact. */
fun CampusConfig.weekSlots(
    termStart: LocalDate,
    termWeeks: Int,
    week: Int,
    courses: List<CourseBlock>,
    adjustments: List<CourseAdjustment> = emptyList(),
    maxPeriod: Int = MANUAL_PERIODS,
): List<ScheduleSlot> {
    if (week !in 1..termWeeks) return emptyList()
    val monday = TermCalculator.weekStart(termStart, week)
    val campusMode = linkedPeriods(maxPeriod)
    val studyRow = maxPeriod + 1
    // Out-of-range records stay in the original semester for reassignment in course management.
    val actual = courses.filter { it.coversWeek(week) && it.schedulable(maxPeriod) }
    val safe = adjustments.filter { !it.isMove || (it.targetStartPeriod in 1..maxPeriod &&
        it.targetEndPeriod in it.targetStartPeriod..maxPeriod) }
    val adjusted = applyAdjustments(actual, safe, week)
    return buildList {
        for (day in 1..7) {
            val d = plan(termStart, termWeeks, monday.plusDays(day - 1L))
            if (d.rest) continue
            var manualStudy = false
            for (slot in adjusted) {
                val item = slot.course
                if (item.dayOfWeek != d.timetableDay) continue
                val namedStudy = campusMode && item.name.trim() == "晚自习"
                if (namedStudy && (d.timetableDay != day || !d.study || manualStudy)) continue
                if (namedStudy) manualStudy = true
                val moved = if (namedStudy) item.copy(startPeriod = studyRow, endPeriod = studyRow, studySlot = true)
                    else if (day == d.timetableDay) item else item.copy(dayOfWeek = day)
                add(slot.copy(course = moved))
            }
            if (campusMode && d.study && !manualStudy) {
                add(ScheduleSlot(CourseBlock(
                    name = "晚自习", place = "", teacher = "", campus = "",
                    dayOfWeek = day, startPeriod = studyRow, endPeriod = studyRow,
                    weeks = listOf(week), weeksText = "周一至周四、周日",
                    localId = "study:${d.date}",
                )))
            }
        }
    }
}

fun DayPlan.previewText(): String = when {
    rest -> "明天学校放假，按当天安排休息"
    run -> "明早跑操 · ${clockText(runningArrival.first())} 查滞留，${clockText(runningArrival.last())} 查迟到 · 上午 ${clockText(morning)} 上课"
    runningWeek -> "明早停操 · 上午 ${clockText(morning)} 上课"
    else -> "下周不跑操 · 上午 ${clockText(morning)} 上课"
}

fun CourseBlock.schedulable(maxPeriod: Int = MANUAL_PERIODS): Boolean =
    (linkedPeriods(maxPeriod) && name.trim() == "晚自习" && endPeriod <= maxPeriod + 1) ||
        (startPeriod in 1..maxPeriod && endPeriod in startPeriod..maxPeriod)

fun CourseBlock.startClock(periods: List<PeriodTime>): LocalTime? = periods.getOrNull(startPeriod - 1)?.start
fun CourseBlock.endClock(periods: List<PeriodTime>): LocalTime? = periods.getOrNull(endPeriod - 1)?.end
fun CourseBlock.onDate(date: LocalDate, week: Int, includeClass: Boolean = true): Boolean =
    includeClass && dayOfWeek == date.dayOfWeek.value && coversWeek(week)
fun CourseBlock.slotLabel(): String = when {
    isStudy -> "晚自习"
    startPeriod == endPeriod -> "第 $startPeriod 节"
    else -> "第 $startPeriod–$endPeriod 节"
}
